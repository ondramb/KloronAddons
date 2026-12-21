package cz.kloron.addons.guide

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import cz.kloron.addons.KloronAddons
import cz.kloron.addons.config.Config
import cz.kloron.addons.slayer.GummyBear
import cz.kloron.addons.storage.StorageCache
import cz.kloron.addons.util.BuffWarnings
import cz.kloron.addons.util.Hypixel
import cz.kloron.addons.util.Hypixel.stripFormatting
import cz.kloron.addons.util.Prices
import cz.kloron.addons.util.SkyBlockEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.ItemStack
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Checklists for a part of the game (/ka guide): what to have, ticked off by the player, with the
 * stat it adds up to. The mod brings its own; guides by players come from guides.json on GitHub, where
 * each one is approved by the mod's author first. Detection is opt-in and only reads what is on your screen
 * or already in the storage cache.
 */
object Guides {
    /** [max] is what it adds at most (0 = only a tick), in steps of [step] (0 = all or nothing). */
    class Item(
        val name: String, val max: Double, val step: Double, val note: String, val detect: String?,
        /** Multiplies everything that isn't [flat], in percent. */
        val percent: Double = 0.0,
        /** Conditional: the stats menu doesn't show it, so [percent] doesn't raise it. */
        val flat: Boolean = false,
        /** Not there all the time (a mayor, an event): part of the maximum only while it is ticked. */
        val extra: Boolean = false,
        /** The variants (slayers) it counts for, empty = all. */
        val only: List<String> = emptyList(),
        /** Ticked for each variant on its own. */
        val perVariant: Boolean = false,
    )
    class Group(val name: String, val items: List<Item>)
    class Guide(val id: String, val title: String, val area: String, val author: String, val stat: String, val groups: List<Group>, val variants: List<String> = emptyList()) {
        val allItems = groups.flatMap { it.items }
        fun counts(item: Item) = item.only.isEmpty() || variantOf(this) in item.only
        val items get() = allItems.filter { counts(it) }
        /** Whether it adds up to a number, or is only a list of ticks. */
        val adds = allItems.any { it.max > 0 }
    }

    private fun sum(items: List<Item>, value: (Item) -> Double): Double {
        val factor = 1 + items.sumOf { if (value(it) > 0) it.percent else 0.0 } / 100
        return items.sumOf { if (it.max > 0) value(it) * (if (it.flat) 1.0 else factor) else 0.0 }
    }
    fun total(g: Guide) = sum(g.items) { valueOf(g, it) }
    /** The most you can have: things that come and go count once they are ticked, or all of them with [extras]. */
    fun best(g: Guide, extras: Boolean = false) = sum(g.items.filter { !it.extra || extras || valueOf(g, it) > 0 }) { full(it) }

    private const val COMMUNITY = "https://raw.githubusercontent.com/ondramb/KloronAddons/main/guides.json"
    const val SUBMIT = "https://github.com/ondramb/KloronAddons/issues/new?template=guide.yml"

    private val own: List<Guide> by lazy {
        parse(Guides::class.java.getResourceAsStream("/kloronaddons/guides.json")!!.reader().use { it.readText() }, trusted = true)
    }
    @Volatile private var community: List<Guide> = emptyList()
    @Volatile var communityState = ""
        private set
    private var loadedAt = 0L
    val all get() = own + if (Config.guideCommunity.value) community else emptyList()

    /** Reads guides; ones from the internet ([trusted] false) are cut to sane sizes and can't detect anything. */
    fun parse(json: String, trusted: Boolean): List<Guide> {
        fun JsonObject.text(key: String, max: Int) = (get(key)?.takeIf { it.isJsonPrimitive }?.asString ?: "").stripFormatting().filter { !it.isISOControl() }.trim().take(max)
        fun JsonObject.number(key: String) = (get(key)?.takeIf { it.isJsonPrimitive }?.asDouble ?: 0.0).takeIf { it.isFinite() }?.coerceIn(0.0, 100_000.0) ?: 0.0
        fun JsonObject.flag(key: String) = get(key)?.asBoolean == true
        fun JsonObject.names(key: String) = getAsJsonArray(key)?.take(12)?.map { it.asString.stripFormatting().take(20) } ?: emptyList()
        return JsonParser.parseString(json).asJsonObject.getAsJsonArray("guides").take(200).mapNotNull { e ->
            // one broken guide doesn't take the others with it
            runCatching {
                val o = e.asJsonObject
                Guide(o.text("id", 40), o.text("title", 60), o.text("area", 30), o.text("author", 40), o.text("stat", 30), o.getAsJsonArray("groups").take(20).map { g ->
                    Group(g.asJsonObject.text("name", 40), g.asJsonObject.getAsJsonArray("items").take(60).map { it.asJsonObject }.map { i ->
                        Item(i.text("name", 80), i.number("max"), i.number("step"), i.text("note", 200), i.get("detect")?.asString?.takeIf { trusted },
                            i.number("percent"), i.flag("flat"), i.flag("extra"), i.names("only"), i.flag("perVariant"))
                    }.filter { it.name.isNotEmpty() })
                }, o.names("variants")).takeIf { it.id.isNotEmpty() && it.title.isNotEmpty() && it.allItems.isNotEmpty() }
            }.getOrNull()
        }.distinctBy { it.id }
    }

    /** Downloads the approved guides of other players, at most every 10 minutes. */
    fun loadCommunity() {
        val now = System.currentTimeMillis()
        if (!Config.guideCommunity.value || now - loadedAt < 600_000L) return
        loadedAt = now
        communityState = "Loading..."
        Thread({
            communityState = try {
                community = parse(Prices.get(COMMUNITY), trusted = false)
                if (community.isEmpty()) "No community guides yet" else ""
            } catch (e: Exception) {
                KloronAddons.LOGGER.warn("Could not load community guides: {}", e.toString())
                loadedAt = 0L
                "Could not load them, try again later"
            }
        }, "KloronAddons-Guides").apply { isDaemon = true }.start()
    }

    // ---- what you have ------------------------------------------------------------------------
    private val file = FabricLoader.getInstance().configDir.resolve("kloronaddons/guides.json")
    /** guide id -> item name -> how much of it you have (1 for a tick without a value). */
    private val have: MutableMap<String, MutableMap<String, Double>> by lazy {
        val out = HashMap<String, MutableMap<String, Double>>()
        try {
            if (Files.exists(file)) JsonParser.parseString(Files.readString(file)).asJsonObject.entrySet().forEach { (id, items) ->
                out[id] = items.asJsonObject.entrySet().associateTo(HashMap()) { (k, v) -> k to v.asDouble }
            }
        } catch (e: Exception) { KloronAddons.LOGGER.warn("Could not read your guides: {}", e.toString()) }
        out
    }
    /** Buffs and mayor perks on right now (detection): they come and go, so they are not saved. */
    private val live = HashMap<String, Double>()

    private const val VARIANT = "@variant"
    fun variantOf(g: Guide): String = g.variants.getOrNull(have[g.id]?.get(VARIANT)?.toInt() ?: 0) ?: ""
    fun pickVariant(g: Guide, index: Int) { have.getOrPut(g.id) { HashMap() }[VARIANT] = index.toDouble(); save() }
    private fun key(g: Guide, item: Item) = if (item.perVariant) "${item.name}@${variantOf(g)}" else item.name

    private fun full(item: Item) = if (item.max > 0) item.max else 1.0
    fun valueOf(guide: Guide, item: Item): Double = maxOf(have[guide.id]?.get(key(guide, item)) ?: 0.0, if (Config.guideDetect.value) live[item.detect] ?: 0.0 else 0.0).coerceAtMost(full(item))
    fun isLive(item: Item) = Config.guideDetect.value && item.detect != null && live[item.detect] != null

    fun set(guide: Guide, item: Item, value: Double) {
        val map = have.getOrPut(guide.id) { HashMap() }
        val v = value.coerceIn(0.0, full(item))
        if (v == 0.0) map.remove(key(guide, item)) else map[key(guide, item)] = v
        save()
    }

    fun toggle(guide: Guide, item: Item) = set(guide, item, if (valueOf(guide, item) > 0) 0.0 else full(item))
    fun step(guide: Guide, item: Item, by: Int) = set(guide, item, valueOf(guide, item) + by * item.step)
    fun clear(guide: Guide) { have[guide.id]?.keys?.removeIf { it != VARIANT }; save() }

    private fun save() {
        try {
            val root = JsonObject()
            have.toSortedMap().forEach { (id, items) -> root.add(id, JsonObject().apply { items.toSortedMap().forEach { (k, v) -> addProperty(k, v) } }) }
            Files.createDirectories(file.parent)
            val tmp = file.resolveSibling("guides.json.tmp")
            Files.writeString(tmp, GsonBuilder().setPrettyPrinting().create().toJson(root))
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) { KloronAddons.LOGGER.warn("Could not save your guides: {}", e.toString()) }
    }

    // ---- detection ----------------------------------------------------------------------------
    /**
     * What a guide item's "detect" says about these items: "item:ID" = you own it, "stat:ID" = you own it
     * and it adds as much as its own "Magic Find: +2" line. IDs match by their start (talisman, ring, artifact).
     */
    fun ownedValue(item: Item, stat: String, stacks: List<ItemStack>): Double {
        val (kind, id) = item.detect?.split(":", limit = 2)?.takeIf { it.size == 2 && it[0] in setOf("item", "stat") } ?: return 0.0
        val mine = stacks.filter { (it.get(DataComponents.CUSTOM_DATA)?.copyTag()?.getStringOr("id", "") ?: "").startsWith(id) }
        if (mine.isEmpty()) return 0.0
        if (kind == "item") return full(item)
        val line = Regex("^${Regex.escape(stat)}: \\+([\\d.]+)")
        return mine.maxOf { s -> s.get(DataComponents.LORE)?.lines()?.firstNotNullOfOrNull { line.find(it.string.stripFormatting().trim())?.groupValues?.get(1)?.toDoubleOrNull() } ?: 0.0 }.coerceAtMost(full(item))
    }

    private fun remember(stacks: List<ItemStack>) {
        for (g in own) for (i in g.allItems) {
            val v = ownedValue(i, g.stat, stacks)
            // only ever adds: an item it can't see now may be in a bag you haven't opened
            if (v > (have[g.id]?.get(key(g, i)) ?: 0.0)) set(g, i, v)
        }
    }

    private var checkAt = 0L
    /** Once a second while a guide is open; your accessory bag much more often, so no page is missed when you flip through it. */
    fun tick() {
        val now = System.currentTimeMillis()
        val mc = Minecraft.getInstance()
        val screen = mc.gui.screen()
        val bag = screen is ContainerScreen && screen.title.string.contains("Accessory Bag")
        if (!Config.guideDetect.value || !Hypixel.inSkyblock || now - checkAt < (if (bag) 100L else 1000L)) return
        checkAt = now
        if (screen is ContainerScreen && bag) {
            val menu = screen.menu
            return remember(menu.slots.take((menu.slots.size - 36).coerceAtLeast(0)).map { it.item }.filter { !it.isEmpty })
        }
        if (screen !is GuideScreen) return
        Prices.ensureMayor(60 * 60_000L)
        val buffs = BuffWarnings.active()
        val today = SkyBlockEvents.dayAt(now)
        for (i in own.flatMap { it.allItems }) {
            val d = i.detect ?: continue
            val on = when {
                d == "gummy" -> GummyBear.endsAt > now
                d.startsWith("buff:") -> buffs.any { it.first.contains(d.substringAfter(':'), ignoreCase = true) }
                d.startsWith("perk:") -> today.perk(d.substringAfter(':')) != null
                else -> continue
            }
            if (on) live[d] = full(i) else live.remove(d)
        }
        StorageCache.ensureLoaded(Hypixel.profileId)
        val inventory = mc.player?.inventory
        remember(StorageCache.pages.values.filterNotNull().flatten() + (0..40).mapNotNull { inventory?.getItem(it) })
    }

    /** Self-check (dev runs). */
    fun check() {
        val g = own.first { it.id == "mf-slayers" }
        // matches the maximums seen on real drops (the game cuts the .5): 150, 155, 165, 145, 145
        val had = have[g.id]
        val most = g.variants.indices.map { i -> have[g.id] = hashMapOf(VARIANT to i.toDouble()); g.variants[i] to best(g) }
        check(most == listOf("Zombie" to 150.5, "Spider" to 155.5, "Wolf" to 165.5, "Ender" to 145.5, "Blaze" to 145.5, "Vampire" to 61.0)) { "guide maximums $most" }
        have[g.id] = hashMapOf(VARIANT to 4.0, "Booster Cookie" to 10.0, "Wolf Fur Mixin" to 5.0, "Jerry: Statspocalypse" to 1.0, "Your slayer's level@Wolf" to 10.0)
        check(kotlin.math.abs(total(g) - 16.0) < 1e-6 && kotlin.math.abs(best(g, extras = true) - 202.55) < 1e-6) { "guide sums ${total(g)} ${best(g, true)}" }
        have[g.id] = hashMapOf(VARIANT to 4.0, "Aatrox: Pathfinder" to 40.0)
        check(best(g) == 185.5) { "guide with Aatrox ${best(g)}" }
        have[g.id] = hashMapOf(VARIANT to 2.0, "Four-leaf Clover" to 4.0)
        check(best(g) == 169.5) { "guide Sven with the clover ${best(g)}" }
        if (had == null) have.remove(g.id) else have[g.id] = had
        fun stack(id: String, vararg lore: String) = ItemStack(net.minecraft.world.item.Items.PAPER).apply {
            set(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(net.minecraft.nbt.CompoundTag().apply { putString("id", id) }))
            set(DataComponents.LORE, net.minecraft.world.item.component.ItemLore(lore.map { net.minecraft.network.chat.Component.literal(it) }))
        }
        fun v(name: String, vararg s: ItemStack) = ownedValue(g.allItems.first { it.name == name }, g.stat, s.toList())
        check(v("Pulse Heirloom", stack("PULSE_RING", "Magic Find: +1.5")) == 1.5 && v("Pulse Heirloom", stack("ROCK")) == 0.0) { "stat detection" }
        check(v("Beastslayer's Codex", stack("BEASTSLAYERS_CODEX", "Strength: +5")) == 0.0 && v("Four-leaf Clover", stack("FOUR_LEAF_CLOVER")) == 4.0) { "item detection" }
        check(v("Anguish Artifact", stack("PULSE_RING", "Magic Find: +2"), stack("ANGUISH_ARTIFACT", "True Defense: +1.5", "Magic Find: +1.5")) == 1.5 &&
            v("Beastslayer's Codex", stack("BEASTSLAYERS_CODEX", "Magic Find: +1", "Tracking: +2")) == 1.0 && v("PhD Grimoire", stack("PHD_GRIMOIRE")) == 4.0) { "accessory detection" }
        val web = parse("""{"guides":[{"id":"a","title":"§cT","groups":[{"name":"G","items":[{"name":"X","max":1e999,"detect":"item:X"},{"name":"Y","max":3}]}]},{"id":"b"},5]}""", trusted = false)
        check(web.size == 1 && web[0].title == "T" && web[0].items.all { it.detect == null } && best(web[0]) == 3.0) { "community guides" }
    }
}

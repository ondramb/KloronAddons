package cz.kloron.addons.slayer

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import cz.kloron.addons.KloronAddons
import cz.kloron.addons.config.Config
import cz.kloron.addons.ui.Access
import cz.kloron.addons.util.Hypixel.stripFormatting
import cz.kloron.addons.util.Msg
import cz.kloron.addons.util.Prices
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponents
import net.minecraft.world.entity.EquipmentSlot
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The "Double or Nothing" helmet: every drop it doubles or deletes, valued at today's prices, by
 * where it came from (the helmet's sources), for this session (since the game started or your
 * last reset) or in total.
 */
object DoubleOrNothing {
    /** How often each item was doubled and deleted (counting stack sizes). */
    class Tally(var doubled: Int = 0, var deleted: Int = 0)

    // "JACKPOT! You just DOUBLED a Enchanted Blaze Powder!", "WOMP WOMP! You just DELETED a Tungsten Key x4!"
    private val regex = Regex("^(?:JACKPOT! You just (DOUBLED)|WOMP WOMP! You just DELETED) an? (.+?)(?: x(\\d+))?!$")

    /** Where a drop came from, as the helmet's lore lists them. OTHER: counted before sources were kept. */
    enum class Source { SLAYER, MOBS, DUNGEON, KUUDRA, EXPERIMENTS, CORPSES, DYES, OTHER }

    /** The trackers you can switch between ("Tracker" in Slayers, or the button under the panel). */
    val views = listOf("All", "Slayer", "Mob drops", "Dungeon chests", "Kuudra chests", "Experiments", "Frozen corpses", "Dyes")
    private fun sourcesOf(view: Int): Set<Source> = when (view) {
        0 -> Source.entries.toSet()
        1 -> setOf(Source.SLAYER)
        2 -> setOf(Source.SLAYER, Source.MOBS) // slayer drops are mob drops too
        else -> setOf(Source.entries[view - 1]) // views 3.. are DUNGEON..DYES
    }

    private val dungeonChests = setOf("Wood Chest", "Gold Chest", "Diamond Chest", "Emerald Chest", "Obsidian Chest", "Bedrock Chest")

    /**
     * The source of a drop, from its name, the menu you have open and the area on the sidebar ("⏣ The Catacombs (F7)").
     * shortcut: guessed from where you are (the message doesn't say); upgrade if Hypixel adds the source to it.
     */
    fun sourceOf(name: String, area: String, screen: String, slaying: Boolean): Source = when {
        name.endsWith(" Dye") -> Source.DYES
        listOf("Superpairs", "Chronomatron", "Ultrasequencer", "Experiment").any { it in screen } -> Source.EXPERIMENTS
        "Kuudra" in area || screen == "Paid Chest" || screen == "Free Chest" -> Source.KUUDRA
        "Catacombs" in area || screen in dungeonChests -> Source.DUNGEON
        "Mineshaft" in area -> Source.CORPSES
        slaying -> Source.SLAYER
        else -> Source.MOBS
    }

    /** The last menu you had open and when it closed: rewards can be announced right after you close it. */
    private var lastScreen = ""
    private var screenClosed = 0L

    fun tick(mc: Minecraft) {
        val title = mc.gui.screen()?.title?.string?.stripFormatting()?.trim()
        if (title != null) { lastScreen = title; screenClosed = 0L }
        else if (screenClosed == 0L) screenClosed = System.currentTimeMillis()
    }

    private fun newMaps() = java.util.EnumMap<Source, HashMap<String, Tally>>(Source::class.java).apply { Source.entries.forEach { put(it, HashMap()) } }
    private val session = newMaps()
    private val file = FabricLoader.getInstance().configDir.resolve("kloronaddons/helmet_stats.json")
    private val total by lazy { load() }

    /** The helmet you last wore, for the panel's icon and name. */
    private var helmet: net.minecraft.world.item.ItemStack? = null

    /** Wearing the helmet now (its lore names the ability). */
    val worn: Boolean
        get() {
            val head = Minecraft.getInstance().player?.getItemBySlot(EquipmentSlot.HEAD) ?: return false
            val on = head.get(DataComponents.LORE)?.lines()?.any { it.string.contains("Ability: Double or Nothing") } == true
            if (on) helmet = head
            return on
        }

    fun onChat(text: String) {
        if (!Config.helmetPanel.value) return
        val (doubled, name, n) = parse(text.stripFormatting().trim()) ?: return
        val area = Slayer.sidebarLines().firstOrNull { it.trimStart().startsWith("⏣") || it.trimStart().startsWith("ф") } ?: ""
        val screen = if (screenClosed == 0L || System.currentTimeMillis() - screenClosed < 3000L) lastScreen else ""
        val src = sourceOf(name, area, screen, Slayer.type != null)
        for (maps in listOf(session, total)) maps.getValue(src).getOrPut(name) { Tally() }.let { if (doubled) it.doubled += n else it.deleted += n }
        save()
        Prices.ensure()
    }

    /** (doubled, item name, count) of a helmet message, null for any other line. */
    fun parse(text: String): Triple<Boolean, String, Int>? {
        val m = regex.matchEntire(text) ?: return null
        return Triple(m.groupValues[1].isNotEmpty(), Prices.clean(m.groupValues[2]), m.groupValues[3].toIntOrNull() ?: 1)
    }

    fun resetSession() {
        session.values.forEach { it.clear() }
        Msg.chat("Double or Nothing session reset.")
    }

    /** Summary of [map]: coins won and lost, and the most valuable doubled and deleted drop. */
    class Summary(val doubled: Int, val deleted: Int, val won: Double, val lost: Double, val best: Pair<String, Double>?, val worst: Pair<String, Double>?) {
        val profit get() = won - lost
    }

    fun summary(map: Map<String, Tally>): Summary {
        var won = 0.0; var lost = 0.0
        var best: Pair<String, Double>? = null; var worst: Pair<String, Double>? = null
        for ((name, t) in map) {
            val p = Prices.of(name) ?: 0.0
            won += p * t.doubled; lost += p * t.deleted
            if (t.doubled > 0 && (best == null || p > best.second)) best = name to p
            if (t.deleted > 0 && (worst == null || p > worst.second)) worst = name to p
        }
        return Summary(map.values.sumOf { it.doubled }, map.values.sumOf { it.deleted }, won, lost, best, worst)
    }

    /** The tally of the chosen tracker: its sources merged, this session or in total. */
    private fun shown(): Map<String, Tally> {
        val out = HashMap<String, Tally>()
        val maps = if (Config.helmetView.value == 1) total else session
        for (src in sourcesOf(Config.helmetSource.value)) for ((name, t) in maps.getValue(src))
            out.getOrPut(name) { Tally() }.let { it.doubled += t.doubled; it.deleted += t.deleted }
        return out
    }

    /** Shown only while you wear the helmet. */
    fun panelRows(): List<Slayer.Row> {
        if (!Config.helmetPanel.value || !worn) return emptyList()
        Prices.ensure()
        val s = summary(shown())
        val good = Access.goodColor(); val bad = Access.badColor()
        val out = ArrayList<Slayer.Row>()
        out += Slayer.Row.Title(helmet?.hoverName?.string?.stripFormatting() ?: "Double or Nothing", 0xFFFFAA00.toInt(), helmet)
        out += Slayer.Row.Stat(views[Config.helmetSource.value], Config.helmetView.label, 0xFF9CA3AF.toInt())
        out += Slayer.Row.Stat("Doubled", "${s.doubled}  ${if (s.won > 0) "+" else ""}${coins(s.won)}", good)
        out += Slayer.Row.Stat("Deleted", "${s.deleted}  ${if (s.lost > 0) "-" else ""}${coins(s.lost)}", bad)
        // always the same rows, so the panel (and the buttons under it) keep their place when you switch
        out += Slayer.Row.Stat("Profit", if (Prices.loaded) signed(s.profit) else "loading prices...", if (s.profit >= 0) good else bad)
        out += Slayer.Row.Stat("Best doubled", s.best?.let { "${it.first} ${coins(it.second)}" } ?: "-", good)
        out += Slayer.Row.Stat("Worst deleted", s.worst?.let { "${it.first} ${coins(it.second)}" } ?: "-", bad)
        return out
    }

    fun samplePanel(): List<Slayer.Row> = listOf(
        Slayer.Row.Title("High Class Archfiend Helmet", 0xFFFFAA00.toInt(), helmet ?: net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_HELMET)),
        Slayer.Row.Stat("Slayer", "Session", 0xFF9CA3AF.toInt()),
        Slayer.Row.Stat("Doubled", "14  +62.4M", Access.goodColor()),
        Slayer.Row.Stat("Deleted", "11  -33.1M", Access.badColor()),
        Slayer.Row.Stat("Profit", "+29.3M", Access.goodColor()),
        Slayer.Row.Stat("Best doubled", "Soul of the Omega 140M", Access.goodColor()),
        Slayer.Row.Stat("Worst deleted", "High Class Archfiend Dice 31M", Access.badColor()),
    )

    private fun signed(v: Double) = (if (v >= 0) "+" else "-") + coins(kotlin.math.abs(v))

    fun coins(v: Double): String = when {
        v >= 1e9 -> String.format(java.util.Locale.ROOT, "%.2fB", v / 1e9)
        v >= 1e6 -> String.format(java.util.Locale.ROOT, "%.1fM", v / 1e6)
        v >= 1e3 -> String.format(java.util.Locale.ROOT, "%.1fk", v / 1e3)
        else -> String.format(java.util.Locale.ROOT, "%.0f", v)
    }

    private fun load(): java.util.EnumMap<Source, HashMap<String, Tally>> {
        val out = newMaps()
        fun read(o: JsonObject, into: HashMap<String, Tally>) = o.entrySet().forEach { (k, v) ->
            val a = v.asJsonArray
            into[k] = Tally(a[0].asInt, a[1].asInt)
        }
        try {
            if (Files.exists(file)) {
                val root = JsonParser.parseString(Files.readString(file)).asJsonObject
                val sources = root.getAsJsonObject("sources")
                // 1.7.0 and older: one list without sources
                if (sources == null) read(root, out.getValue(Source.OTHER))
                else for (src in Source.entries) sources.getAsJsonObject(src.name)?.let { read(it, out.getValue(src)) }
            }
        } catch (e: Exception) {
            KloronAddons.LOGGER.warn("Could not read helmet stats: {}", e.toString())
        }
        return out
    }

    private fun save() {
        try {
            val sources = JsonObject()
            for ((src, map) in total) if (map.isNotEmpty()) sources.add(src.name, JsonObject().apply {
                map.toSortedMap().forEach { (k, t) -> add(k, JsonArray().apply { add(t.doubled); add(t.deleted) }) }
            })
            val root = JsonObject().apply { add("sources", sources) }
            Files.createDirectories(file.parent)
            val tmp = file.resolveSibling("helmet_stats.json.tmp")
            Files.writeString(tmp, GsonBuilder().setPrettyPrinting().create().toJson(root))
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) {
            KloronAddons.LOGGER.warn("Could not save helmet stats: {}", e.toString())
        }
    }
}

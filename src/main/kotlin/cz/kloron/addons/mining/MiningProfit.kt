package cz.kloron.addons.mining

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import cz.kloron.addons.KloronAddons
import cz.kloron.addons.config.Config
import cz.kloron.addons.dungeon.Dungeons
import cz.kloron.addons.session.Sessions
import cz.kloron.addons.slayer.DoubleOrNothing
import cz.kloron.addons.slayer.Slayer
import cz.kloron.addons.slayer.SlayerHud
import cz.kloron.addons.ui.Access
import cz.kloron.addons.ui.HudLayout
import cz.kloron.addons.util.Hypixel
import cz.kloron.addons.util.Hypixel.stripFormatting
import cz.kloron.addons.util.Msg
import cz.kloron.addons.util.Prices
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale

/**
 * Profit of frozen corpses (minus the key each one took) and of Crystal Nucleus runs (minus what you handed in
 * for the crystals). The loot comes from [cz.kloron.addons.drops.DropLog], which reads the reward lines.
 */
object MiningProfit {
    const val NUCLEUS = "Crystal Nucleus"
    /** Each corpse and its key; Lapis ones need none. */
    private val keys = linkedMapOf("Vanguard Corpse" to "Skeleton Key", "Tungsten Corpse" to "Tungsten Key", "Umber Corpse" to "Umber Key", "Lapis Corpse" to null)

    class Tally {
        var count = 0
        /** Keys the Resourceful perk gave back. */
        var saved = 0
        /** Time between one and the next ([timed] of them), breaks left out. */
        var ms = 0L; var timed = 0
        val items = HashMap<String, Int>(); val doubled = HashMap<String, Int>(); val deleted = HashMap<String, Int>()
        /** Keys, or what a nucleus run took. */
        val used = HashMap<String, Int>()
        val maps get() = listOf("items" to items, "doubled" to doubled, "deleted" to deleted, "used" to used)

        fun add(o: Tally) {
            count += o.count; saved += o.saved; ms += o.ms; timed += o.timed
            for ((into, from) in maps.zip(o.maps)) for ((k, v) in from.second) into.second.merge(k, v, Int::plus)
        }
        val profit get() = worth(items) + worth(doubled) - worth(deleted) - worth(used)
        /** Coins an hour at your pace, null until there are 10 minutes to go by. */
        val perHour get() = if (ms >= 600_000L && count > 0) profit / count * 3_600_000.0 / (ms / timed) else null
    }

    private val session = HashMap<String, Tally>()
    private var file = FabricLoader.getInstance().configDir.resolve("kloronaddons/mining_runs.json")
    private var loaded: HashMap<String, Tally>? = null
    private val total get() = loaded ?: load().also { loaded = it }

    private fun on(source: String) = Config.sessions.value || (if (source == NUCLEUS) Config.nucleusProfit else Config.corpseProfit).value

    /** An apparatus or egg may have no price of its own: its parts, or the cheapest egg, are what it costs you. */
    private fun price(name: String): Double = when (name) {
        "Precursor Apparatus" -> Prices.of(name) ?: parts.sumOf(Dungeons::price)
        // shortcut: the King takes any egg and chat doesn't say which, so the cheapest; read the held item if that is ever off by much
        EGG -> eggs.mapNotNull(Prices::of).minOrNull() ?: 0.0
        else -> Dungeons.price(name)
    }
    private fun worth(items: Map<String, Int>) = items.entries.sumOf { (name, n) -> price(name) * n }

    private inline fun record(source: String, change: (Tally) -> Unit) {
        for (m in listOf(session, total)) change(m.getOrPut(source) { Tally() })
        save()
        Prices.ensure()
    }

    // ---- loot -----------------------------------------------------------------------------------
    private class Claim(val source: String, val at: Long) { val tally = Tally().apply { count = 1 } }
    private var claim: Claim? = null
    /** What the helmet did and when: said around the rewards, before or after them. */
    private val helmet = ArrayList<Pair<Long, Triple<Boolean, String, Int>>>()
    private var savedAt = 0L
    /** When the last corpse or nucleus run was. */
    private val last = HashMap<Boolean, Long>()
    private const val BREAK_MS = 20 * 60_000L

    /** The title of a corpse's or the nucleus' rewards. */
    fun onTitle(source: String, now: Long = System.currentTimeMillis()) {
        if (!on(source)) return
        claim?.let(::finish)
        claim = Claim(source, now).also { c ->
            val gap = now - (last.put(source == NUCLEUS, now) ?: 0L)
            if (gap < BREAK_MS) { c.tally.ms = gap; c.tally.timed = 1 }
        }
    }

    fun onItem(source: String, name: String, n: Int) {
        val c = claim?.takeIf { it.source == source } ?: return
        if (!name.endsWith(" Powder")) c.tally.items.merge(name, n, Int::plus)
    }

    private fun finish(c: Claim) {
        claim = null
        val t = c.tally
        for ((at, what) in helmet) {
            val (doubled, name, n) = what
            val key = t.items.keys.firstOrNull { DoubleOrNothing.same(it, name) }
            if (kotlin.math.abs(c.at - at) < 3000L && key != null) (if (doubled) t.doubled else t.deleted).merge(key, n, Int::plus)
        }
        helmet.clear()
        keys[c.source]?.let { if (kotlin.math.abs(c.at - savedAt) < 3000L) t.saved = 1 else t.used[it] = 1 }
        savedAt = 0L
        record(c.source) { it.add(t) }
        val key = if (c.source == NUCLEUS) Sessions.NUCLEUS else c.source.removeSuffix(" Corpse")
        Sessions.one(key, if (c.source == NUCLEUS) t.ms else 0L); Sessions.active(key, t.ms)
        Sessions.priced { Sessions.coins(key, t.profit) }
    }

    fun tick() { claim?.let { if (System.currentTimeMillis() - it.at > 1500L) finish(it) } }

    // ---- what a nucleus run takes ------------------------------------------------------------------
    private const val EGG = "Goblin Egg"
    private val eggs = listOf(EGG, "Green Goblin Egg", "Red Goblin Egg", "Yellow Goblin Egg", "Blue Goblin Egg")
    private val parts = setOf("Control Switch", "Electron Transmitter", "FTX 3070", "Robotron Reflector", "Superlite Motor", "Synthetic Heart")
    private val given = HashSet<String>()
    private val part = Regex("me the (.+)! Bring me (?:\\d|one) more")

    fun onChat(text: String) {
        if (!on(NUCLEUS) && !Config.corpseProfit.value || !Hypixel.inSkyblock) return
        val now = System.currentTimeMillis()
        for (raw in text.stripFormatting().split('\n')) {
            val line = raw.trim()
            if (line == "LUCKY! Your Resourceful perk saved your key from being consumed!") savedAt = now
            DoubleOrNothing.parse(line)?.let { helmet.removeIf { h -> now - h.first > 3000L }; helmet += now to it }
            if (on(NUCLEUS) && line.startsWith("[NPC] ")) onNpc(line.removePrefix("[NPC] "))
        }
    }

    private fun onNpc(line: String) {
        fun use(name: String) {
            record(NUCLEUS) { it.used.merge(name, 1, Int::plus) }
            Sessions.priced { Sessions.coins(Sessions.NUCLEUS, -price(name), next = true) }
        }
        when {
            line.startsWith("Kalhuiki Door Guardian: A Jungle Key!") -> use("Jungle Key")
            line.startsWith("King Yolkar: I'm covering you in my foul stench") -> use(EGG)
            !line.startsWith("Professor Robot: ") -> {}
            "Wait a minute. This will work just fine." in line -> { given.clear(); use("Precursor Apparatus") }
            // the last part isn't named: the one still missing
            "You've brought me all" in line -> { (parts - given).singleOrNull()?.let(::use); given.clear() }
            else -> part.find(line)?.groupValues?.get(1)?.let { if (it in parts && given.add(it)) use(it) }
        }
    }

    // ---- panel --------------------------------------------------------------------------------------
    private fun time(ms: Long) = "%dm %02ds".format(Locale.ROOT, ms / 60_000, ms / 1000 % 60)
    private fun tallies(view: Int = Config.miningView.value) = if (view == 1) total else session
    private fun sum(m: Map<String, Tally>, corpses: Boolean) = Tally().also { s -> for ((k, t) in m) if ((k != NUCLEUS) == corpses) s.add(t) }

    private fun rows(corpses: Boolean, m: Map<String, Tally>, view: String): List<Slayer.Row> {
        val good = Access.goodColor(); val bad = Access.badColor(); val t = sum(m, corpses); val out = ArrayList<Slayer.Row>()
        fun profit(label: String, v: Double) { out += Slayer.Row.Stat(label, Dungeons.signed(v), if (v >= 0) good else bad) }
        fun cost(label: String, v: Double) { out += Slayer.Row.Stat(label, "-" + DoubleOrNothing.coins(v), bad) }
        out += if (corpses) Slayer.Row.Title("Frozen corpses", 0xFF7DD3FC.toInt(), ItemStack(Items.PACKED_ICE)) else Slayer.Row.Title("Nucleus runs", 0xFFE879F9.toInt(), ItemStack(Items.AMETHYST_SHARD))
        out += Slayer.Row.Stat(if (corpses) "Opened" else "Runs", "${t.count}  $view")
        if (t.count == 0 && t.used.isEmpty()) return out
        if (!Prices.loaded) return out + Slayer.Row.Note("Loading prices...", 0xFF9CA3AF.toInt())
        if (corpses) for (c in keys.keys) m[c]?.let { out += Slayer.Row.Item("${it.count}x", c.removeSuffix(" Corpse"), 0, Dungeons.signed(it.profit), if (it.profit >= 0) good else bad) }
        if (corpses && t.used.isNotEmpty()) cost("Incl. keys x${t.used.values.sum()}", worth(t.used))
        if (t.saved > 0) out += Slayer.Row.Stat("Keys saved", "${t.saved}", good)
        if (!corpses) {
            out += Slayer.Row.Stat("Items", "+" + DoubleOrNothing.coins(worth(t.items)), good)
            for ((name, n) in t.used.toSortedMap()) cost("$name x$n", price(name) * n)
        }
        // the line of each corpse has them in it already
        val incl = if (corpses) "Incl. d" else "D"
        if (t.doubled.isNotEmpty()) out += Slayer.Row.Stat("${incl}oubled x${t.doubled.values.sum()}", "+" + DoubleOrNothing.coins(worth(t.doubled)), good)
        if (t.deleted.isNotEmpty()) cost("${incl}eleted x${t.deleted.values.sum()}", worth(t.deleted))
        if (!corpses && t.timed > 0) out += Slayer.Row.Stat("Average run", time(t.ms / t.timed))
        if (t.count > 0) profit(if (corpses) "Per corpse" else "Per run", t.profit / t.count)
        t.perHour?.let { profit("Per hour", it) }
        profit("Profit", t.profit)
        return out
    }

    /** Which one belongs where you are: nucleus runs in the Hollows, corpses in shafts, and at base camp once you have opened one. */
    private fun shown(): Boolean? = when (Mining.area()) {
        "Crystal Hollows" -> if (Config.nucleusProfit.value) false else null
        "Mineshaft" -> if (Config.corpseProfit.value) true else null
        "Dwarven Mines" -> if (Config.corpseProfit.value && session.keys.any { it != NUCLEUS }) true else null
        else -> null
    }

    fun pieces(sample: Boolean): List<SlayerHud.Piece> {
        if (sample) return listOf(SlayerHud.panel(rows(true, mapOf(
            "Vanguard Corpse" to Tally().apply { count = 2; used["Skeleton Key"] = 1; saved = 1; items["Skeleton Key"] = 1; ms = 600_000; timed = 2 },
            "Lapis Corpse" to Tally().apply { count = 9; items["Fine Peridot Gemstone"] = 12; ms = 900_000; timed = 9 },
        ), "Session"), HudLayout.miningProfit))
        if (!Hypixel.inSkyblock || !Config.corpseProfit.value && !Config.nucleusProfit.value) return emptyList()
        val corpses = shown() ?: return emptyList()
        Prices.ensure()
        val rows = rows(corpses, tallies(), Config.miningView.label)
        // with its buttons shown, as tall as the longer of session and total: they stay put when you switch
        val tallest = if (Minecraft.getInstance().gui.screen() !is InventoryScreen) 0 else maxOf(rows(corpses, session, "").size, rows(corpses, total, "").size)
        return listOf(SlayerHud.panel(rows + List((tallest - rows.size).coerceAtLeast(0)) { Slayer.Row.Note("", 0) }, HudLayout.miningProfit))
    }

    /** /ka mining: a line per corpse type and one for nucleus runs. */
    fun print() {
        val m = tallies()
        if (m.isEmpty()) return Msg.chat("No corpses or nucleus runs yet (${Config.miningView.label.lowercase()}). The trackers are in /ka > Mining.")
        Prices.ensure()
        Msg.chat("Mining, ${Config.miningView.label.lowercase()}:")
        for (source in keys.keys + NUCLEUS) m[source]?.let { t ->
            Msg.chat("$source: ${t.count}" + (if (t.saved > 0) ", ${t.saved} key${if (t.saved == 1) "" else "s"} saved" else "") +
                if (Prices.loaded && t.count > 0) ", ${Dungeons.signed(t.profit / t.count)} each, ${Dungeons.signed(t.profit)} in all" else "")
        }
    }

    fun copyTotal() = total.mapValues { (_, t) -> Tally().apply { add(t) } }

    fun resetSession() { session.clear(); last.clear(); Sessions.end(); Msg.chat("Mining session reset.") }
    fun clearTotal() { total.clear(); save(); Msg.chat("Total mining profit reset.") }

    private var resetAskedAt = 0L
    /** Needs the command twice within 10 seconds: the total can't be brought back. */
    fun resetTotal() {
        val now = System.currentTimeMillis()
        if (now - resetAskedAt > 10_000L) {
            resetAskedAt = now
            return Msg.chat("This deletes your total corpse and nucleus profit for good. Run /ka mining resettotal again within 10 seconds to confirm.", ChatFormatting.YELLOW)
        }
        resetAskedAt = 0L
        clearTotal()
    }

    /** Self-check (dev runs), with lines as Hypixel sends them. */
    fun check() {
        val hadFile = file; val had = loaded; val hadSession = HashMap(session); val hadLast = HashMap(last); val c = Config.corpseProfit.value; val n = Config.nucleusProfit.value
        file = file.resolveSibling("mining_runs.check.json"); loaded = HashMap(); session.clear(); last.clear(); Config.corpseProfit.set(true); Config.nucleusProfit.set(true)
        val lucky = "LUCKY! Your Resourceful perk saved your key from being consumed!"
        fun open(source: String, vararg items: String, after: String? = null) { onTitle(source); items.forEach { onItem(source, it, 1) }; after?.let(::onChat); claim?.let(::finish) }
        try {
            onChat(lucky); open("Vanguard Corpse", "Shattered Locket", "Glacite Powder")
            open("Vanguard Corpse", "Skeleton Key"); open("Vanguard Corpse", after = lucky)
            onChat("Guild > Someone: $lucky"); onChat("JACKPOT! You just DOUBLED a Umber Plate!"); open("Tungsten Corpse", "Umber Plate"); open("Lapis Corpse", "Goblin Egg")
            val v = session.getValue("Vanguard Corpse")
            check(v.count == 3 && v.saved == 2 && v.used == mapOf("Skeleton Key" to 1) && v.items == mapOf("Shattered Locket" to 1, "Skeleton Key" to 1)) { "vanguard ${v.count} ${v.saved} ${v.used} ${v.items}" }
            check(session.getValue("Tungsten Corpse").let { it.used == mapOf("Tungsten Key" to 1) && it.doubled == mapOf("Umber Plate" to 1) } && session.getValue("Lapis Corpse").used.isEmpty()) { "keys of other corpses" }
            onTitle("Lapis Corpse"); onItem("Lapis Corpse", "Enchanted Book (Ice Cold I)", 1); onChat("WOMP WOMP! You just DELETED a Ice Cold I!"); claim?.let(::finish)
            check(session.getValue("Lapis Corpse").deleted == mapOf("Enchanted Book (Ice Cold I)" to 1)) { "deleted after the loot" }
            check(DoubleOrNothing.same("Lvl 1] Hound", "Hound Pet") && DoubleOrNothing.same("Spirit", "Spirit Pet (EPIC)") && !DoubleOrNothing.same("Umber Plate", "Umber Key")) { "helmet names" }
            onChat("§e[NPC] §6Kalhuiki Door Guardian§f: §rA §5Jungle Key§r! I will open the door for you.")
            onChat("[NPC] King Yolkar: You need my foul stench again? Bring me a Goblin Egg of any type!"); onChat("[NPC] King Yolkar: I'm covering you in my foul stench as we speak. It won't last long before it dissipates!")
            onChat("[NPC] Professor Robot: That's not one of the compon-"); onChat("[NPC] Professor Robot: Wait a minute. This will work just fine.")
            for (p in parts.take(5)) onChat("[NPC] Professor Robot: Thanks for bringing me the $p! Bring me 2 more components."); onChat("[NPC] Professor Robot: You've brought me all of the components!")
            open(NUCLEUS, "Helix Fossil", "Mithril Powder")
            check(session.getValue(NUCLEUS).let { it.count == 1 && it.used == (parts + "Jungle Key" + EGG + "Precursor Apparatus").associateWith { 1 } }) { "nucleus costs ${session.getValue(NUCLEUS).used}" }
            check(load().getValue("Vanguard Corpse").let { it.saved == 2 && it.items == v.items && it.used == v.used && it.timed == v.timed }) { "saved mining profit" }
        } finally {
            Files.deleteIfExists(file)
            file = hadFile; loaded = had; session.clear(); session.putAll(hadSession); last.clear(); last.putAll(hadLast); given.clear(); Config.corpseProfit.set(c); Config.nucleusProfit.set(n)
        }
    }

    // ---- saved ---------------------------------------------------------------------------------------
    private fun load(): HashMap<String, Tally> {
        val out = HashMap<String, Tally>()
        try {
            if (Files.exists(file)) for ((source, e) in JsonParser.parseString(Files.readString(file)).asJsonObject.entrySet()) {
                val o = e.asJsonObject
                out[source] = Tally().apply {
                    count = o.get("count").asInt; saved = o.get("saved").asInt; ms = o.get("ms").asLong; timed = o.get("timed").asInt
                    for ((key, map) in maps) o.getAsJsonObject(key)?.entrySet()?.forEach { (k, v) -> map[k] = v.asInt }
                }
            }
        } catch (e: Exception) {
            KloronAddons.LOGGER.warn("Could not read mining profit: {}", e.toString())
            // the next save would overwrite it
            try { Files.copy(file, file.resolveSibling("mining_runs.broken.json"), StandardCopyOption.REPLACE_EXISTING) } catch (_: Exception) {}
        }
        return out
    }

    private fun save() {
        try {
            val root = JsonObject()
            for ((source, t) in total.toSortedMap()) root.add(source, JsonObject().apply {
                addProperty("count", t.count); addProperty("saved", t.saved); addProperty("ms", t.ms); addProperty("timed", t.timed)
                for ((key, map) in t.maps) add(key, JsonObject().apply { map.toSortedMap().forEach { (k, v) -> addProperty(k, v) } })
            })
            Files.createDirectories(file.parent)
            val tmp = file.resolveSibling("mining_runs.json.tmp")
            Files.writeString(tmp, GsonBuilder().setPrettyPrinting().create().toJson(root))
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) { KloronAddons.LOGGER.warn("Could not save mining profit: {}", e.toString()) }
    }
}

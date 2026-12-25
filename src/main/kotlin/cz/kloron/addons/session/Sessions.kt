package cz.kloron.addons.session

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import cz.kloron.addons.KloronAddons
import cz.kloron.addons.config.Config
import cz.kloron.addons.dungeon.Dungeons
import cz.kloron.addons.mining.MiningProfit
import cz.kloron.addons.util.Prices
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * Every session you played: how many of each boss, floor, corpse and nucleus run, how long and what it brought.
 * One file per session, so only the running one is ever written again. Coins are what things were worth back then.
 */
object Sessions {
    /** One boss, run or corpse: when (seconds since 1970), how long it took (0 = not known) and its profit. */
    class One(val at: Long, var ms: Int, var profit: Double)
    /** One kind of thing in a session. Its numbers can be edited, so they are kept next to the single ones. */
    class Act {
        var n = 0; var profit = 0.0
        /** Time spent on it, breaks left out. */
        var ms = 0L
        val ones = ArrayList<One>()
    }
    class Session(val id: Long, val start: Long) {
        var name = ""; var end = start
        val acts = LinkedHashMap<String, Act>()
        /** The sessions this one was merged from, to split it again. */
        var parts: List<JsonObject> = emptyList()
    }
    class Sum {
        var n = 0; var profit = 0.0; var ms = 0L
        /** Only what has a time: the rest would spoil the averages per hour. */
        private var timedN = 0; private var timedProfit = 0.0
        fun add(a: Act) { n += a.n; profit += a.profit; ms += a.ms; if (a.ms > 0) { timedN += a.n; timedProfit += a.profit } }
        val each get() = if (n > 0) profit / n else 0.0
        val coinsPerHour get() = if (ms > 0) timedProfit / ms * HOUR else null
        val countPerHour get() = if (ms > 0) timedN.toDouble() / ms * HOUR else null
    }

    private const val HOUR = 3_600_000.0
    private const val IDLE_MS = 30 * 60_000L
    private const val BREAK_MS = 20 * 60_000L

    val corpses = listOf("Vanguard", "Tungsten", "Umber", "Lapis")
    val floors = listOf("F7", "M1", "M2", "M3", "M4", "M5", "M6", "M7")
    const val NUCLEUS = "Nucleus"
    val groups = listOf("Slayers", "Dungeons", "Corpses", NUCLEUS)
    private val floor = Regex("E|[FM][1-7]")
    fun groupOf(key: String) = when {
        key in corpses -> "Corpses"
        key == NUCLEUS -> NUCLEUS
        floor.matches(key) -> "Dungeons"
        else -> "Slayers"
    }

    private var dir: Path = FabricLoader.getInstance().configDir.resolve("kloronaddons/sessions")
    /** Newest first. */
    val all = ArrayList<Session>()
    /** What the dungeon and mining trackers had counted before sessions existed: only part of the total. */
    private var before: Session? = null
    /** Goes up with every change, so the windows only work things out again when they must. */
    var version = 0
        private set
    var loaded = false
        private set
    private var loading = false
    private var current: Session? = null
    private var lastEvent = 0L
    private var dirty = false
    private var savedAt = 0L

    val on get() = Config.sessions.value

    // ---- recording ----------------------------------------------------------------------------------
    /** Waits for the next one: coins (spawn costs, mob drops before the first boss) and time. */
    private val owed = HashMap<String, Double>()
    private val owedMs = HashMap<String, Long>()
    private val lastOf = HashMap<String, Long>()
    /** What came before the prices were loaded. */
    private val unpriced = ArrayList<() -> Unit>()
    /** Runs [body] once things have a price. */
    fun priced(body: () -> Unit) { if (on) if (Prices.ready) body() else unpriced += body }

    private fun live() = current?.takeIf { System.currentTimeMillis() - lastEvent < IDLE_MS }
    private fun act(key: String): Act {
        val now = System.currentTimeMillis()
        val s = live() ?: Session(now, now).also { saveNow(); current = it; all.add(0, it) }
        // going back would lose what comes in now
        undo = null
        lastEvent = now; s.end = now; changed()
        return s.acts.getOrPut(key) { Act() }
    }
    private fun changed() { dirty = true; version++ }

    /** Another boss, run or corpse. */
    fun one(key: String, ms: Long = 0) {
        if (!on) return
        val a = act(key); val profit = owed.remove(key) ?: 0.0
        a.n++; a.profit += profit; a.ms += owedMs.remove(key) ?: 0L
        a.ones += One(System.currentTimeMillis() / 1000, ms.toInt(), profit)
    }

    /** The run going on is over. */
    fun finished(key: String, ms: Long) {
        if (!on) return
        val o = live()?.acts?.get(key)?.ones?.lastOrNull()
        if (o == null || o.ms > 0) one(key, ms) else { o.ms = ms.toInt(); changed() }
    }

    /** Coins for the last one, or with [next] for the one to come. [alone]: they count without one (a chest of an older run). */
    fun coins(key: String, v: Double, next: Boolean = false, alone: Boolean = false) {
        if (!on || v == 0.0) return
        Goal.earn(v)
        val a = live()?.acts?.get(key)
        if (next || a == null && !alone) { owed.merge(key, v, Double::plus); return }
        val t = act(key)
        t.profit += v; t.ones.lastOrNull()?.let { it.profit += v }
    }

    /** Time spent on [key]. */
    fun active(key: String, ms: Long) {
        if (!on || ms <= 0) return
        val a = live()?.acts?.get(key)
        if (a == null) owedMs.merge(key, ms, Long::plus) else { a.ms += ms; dirty = true }
    }

    /** Something happened in [key]: the time since the last such thing in its group counts, unless it was a break. */
    fun passed(key: String) {
        val now = System.currentTimeMillis()
        val gap = now - (lastOf.put(groupOf(key), now) ?: 0L)
        if (gap < BREAK_MS) active(key, gap)
    }

    /** The next thing starts a new session (you reset a tracker). */
    fun end() { saveNow(); current = null; lastOf.clear(); owed.clear(); owedMs.clear() }

    fun tick() {
        if (!on) return
        if (!loaded) return load()
        if (Prices.ready && unpriced.isNotEmpty()) { val l = unpriced.toList(); unpriced.clear(); l.forEach { it() } }
        snapshot()
        if (dirty && System.currentTimeMillis() - savedAt > 10_000L) saveNow()
    }

    // ---- sums -----------------------------------------------------------------------------------------
    /** Everything there is, for the total. The old totals (id 0) come last. */
    fun everything() = all + listOfNotNull(before?.takeIf { it.acts.isNotEmpty() })
    fun sum(sessions: List<Session>, wanted: (String) -> Boolean) = Sum().also { s -> for (x in sessions) for ((k, a) in x.acts) if (wanted(k)) s.add(a) }
    /** Averages of a boss, floor, "Corpses" or "Nucleus" over everything, null when there are none yet. */
    fun average(key: String): Sum? = sum(everything()) { it == key || key == "Corpses" && groupOf(it) == key }.takeIf { it.n > 0 }

    /** The middle one: what a usual boss or run brings, whatever a rare drop was worth. */
    fun typical(v: List<Double>) = if (v.isEmpty()) 0.0 else v.sorted().let { (it[(it.size - 1) / 2] + it[it.size / 2]) / 2 }
    /** What rare drops brought on top of a usual one (one worth over 10 usual ones), 0 when there are too few to tell. */
    fun rare(a: Act): Double {
        val t = typical(a.ones.map { it.profit })
        return if (a.ones.size < 10 || t <= 0) 0.0 else a.ones.sumOf { if (it.profit > t * 10) it.profit - t else 0.0 }
    }

    // ---- changing them ----------------------------------------------------------------------------------
    /** Takes the last change back, null when there is none. */
    var undo: (() -> Unit)? = null
        private set

    /** Puts [into] in the place of [out]. New files are written before old ones go, so nothing is lost in between. */
    private fun swap(out: List<Session>, into: List<Session>) {
        saveNow()
        // the old totals leave an empty file: without one they would be taken over from the trackers again
        val old = into.firstOrNull { it.id == 0L } ?: if (out.any { it.id == 0L }) Session(0L, 0L) else null
        if (!(into.filter { it.id != 0L } + listOfNotNull(old)).all(::write)) return
        if (old != null) before = old
        for (s in out) if (s.id != 0L) if (into.none { it.id == s.id }) try { Files.deleteIfExists(fileOf(s)) } catch (e: Exception) { KloronAddons.LOGGER.warn("Could not delete a session: {}", e.toString()) }
        if (current in out) current = into.firstOrNull { it.id == current?.id }
        all.removeAll(out.toSet()); all += into.filter { it.id != 0L }; sort()
        version++
        undo = { swap(into, out); undo = null }
    }

    fun copy(s: Session) = read(json(s))
    /** Takes [keys] out of [from]; a session with nothing left goes away. */
    fun remove(from: List<Session>, keys: Set<String>) {
        val out = from.filter { s -> s.acts.keys.any { it in keys } }
        swap(out, out.map { s -> copy(s).also { it.acts.keys.removeAll(keys); it.parts = emptyList() } }.filter { it.acts.isNotEmpty() })
    }
    /** [edited]: a changed [copy] of [s]. */
    fun edit(s: Session, edited: Session) { edited.parts = emptyList(); swap(listOf(s), listOf(edited)) }
    fun split(s: Session) = swap(listOf(s), s.parts.map(::read))

    fun merge(list: List<Session>): Session {
        val first = list.minBy { it.start }
        val m = Session(System.currentTimeMillis(), first.start)
        m.name = if (first.name.isEmpty()) "" else first.name + " and later"; m.end = list.maxOf { it.end }; m.parts = list.map(::json)
        for (s in list) for ((k, a) in s.acts) m.acts.getOrPut(k) { Act() }.let { it.n += a.n; it.profit += a.profit; it.ms += a.ms; it.ones += a.ones }
        for (a in m.acts.values) a.ones.sortBy { it.at }
        swap(list, listOf(m))
        return m
    }

    private fun sort() = all.sortByDescending { it.end }

    private val day = java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH)
    private val hour = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
    fun title(s: Session): String {
        if (s.name.isNotEmpty()) return s.name
        if (s.id == 0L) return "Older data, before sessions"
        val t = java.time.Instant.ofEpochMilli(s.start).atZone(java.time.ZoneId.systemDefault())
        return (if (t.toLocalDate() == java.time.LocalDate.now()) "Today" else day.format(t)) + " " + hour.format(t) + if (s.parts.isNotEmpty()) " and later" else ""
    }

    // ---- files ------------------------------------------------------------------------------------------
    private fun fileOf(s: Session) = dir.resolve(if (s.id == 0L) "before.json" else "${s.id}.json")

    private fun json(s: Session) = JsonObject().apply {
        addProperty("id", s.id); addProperty("start", s.start); addProperty("end", s.end)
        if (s.name.isNotEmpty()) addProperty("name", s.name)
        add("acts", JsonObject().apply {
            for ((k, a) in s.acts) add(k, JsonObject().apply {
                addProperty("n", a.n); addProperty("profit", Math.round(a.profit)); addProperty("ms", a.ms)
                // [when, ms, profit, when, ms, profit, ...]
                add("ones", JsonArray(a.ones.size * 3).apply { for (o in a.ones) { add(o.at); add(o.ms); add(Math.round(o.profit)) } })
            })
        })
        if (s.parts.isNotEmpty()) add("parts", JsonArray().apply { s.parts.forEach(::add) })
    }

    private fun read(o: JsonObject) = Session(o.get("id").asLong, o.get("start").asLong).apply {
        end = o.get("end").asLong; name = o.get("name")?.asString ?: ""
        for ((k, e) in o.getAsJsonObject("acts").entrySet()) acts[k] = Act().apply {
            val a = e.asJsonObject
            n = a.get("n").asInt; profit = a.get("profit").asDouble; ms = a.get("ms").asLong
            val l = a.getAsJsonArray("ones")
            for (i in 0 until l.size() / 3) ones += One(l[i * 3].asLong, l[i * 3 + 1].asInt, l[i * 3 + 2].asDouble)
        }
        parts = o.getAsJsonArray("parts")?.map { it.asJsonObject } ?: emptyList()
    }

    private fun write(s: Session): Boolean = try {
        Files.createDirectories(dir)
        val f = fileOf(s); val tmp = f.resolveSibling(f.fileName.toString() + ".tmp")
        Files.writeString(tmp, json(s).toString())
        Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING)
        true
    } catch (e: Exception) { KloronAddons.LOGGER.warn("Could not save a session: {}", e.toString()); false }

    fun saveNow() {
        if (!dirty) return
        savedAt = System.currentTimeMillis(); dirty = false
        current?.let(::write)
        Goal.save()
    }

    /** All old sessions, read in the background: a thousand files would stop the game for a moment. */
    private fun load() {
        if (loading) return
        loading = true
        Thread({
            val read = ArrayList<Session>()
            try {
                if (Files.isDirectory(dir)) Files.newDirectoryStream(dir, "*.json").use { files ->
                    for (f in files) try { read += read(JsonParser.parseString(Files.readString(f)).asJsonObject) }
                    catch (e: Exception) { KloronAddons.LOGGER.warn("Could not read session {}: {}", f.fileName, e.toString()) } // the others still load
                }
            } catch (e: Exception) { KloronAddons.LOGGER.warn("Could not read the sessions: {}", e.toString()) }
            Minecraft.getInstance().execute {
                before = read.firstOrNull { it.id == 0L }
                all += read.filter { r -> r.id != 0L && all.none { it.id == r.id } }
                sort(); loaded = true; loading = false; version++
            }
        }, "KloronAddons-Sessions").apply { isDaemon = true }.start()
    }

    private var olds: Pair<Map<String, Dungeons.Tally>, Map<String, MiningProfit.Tally>>? = null
    /** Once: what the trackers knew before the first session, as soon as it can be priced. */
    private fun snapshot() {
        if (before != null) return
        val (dungeons, mining) = olds ?: (Dungeons.copyTotal() to MiningProfit.copyTotal()).also { olds = it }
        if (!Prices.ready) return
        before = Session(0L, 0L).also { s ->
            for ((k, t) in dungeons) s.acts[k] = Act().apply { n = t.runs; profit = t.profit; if (t.finished > 0) ms = t.seconds * 1000 / t.finished * t.runs }
            for ((k, t) in mining) s.acts[if (k == MiningProfit.NUCLEUS) NUCLEUS else k.removeSuffix(" Corpse")] = Act().apply { n = t.count; profit = t.profit; ms = t.ms }
            write(s)
        }
        olds = null; version++
    }

    /** Self-check (dev runs): recording, merging and back, editing, removing, files. */
    fun check() {
        val hadDir = dir; val hadAll = ArrayList(all); val hadCurrent = current; val hadOn = on; val hadUndo = undo; val hadLast = lastEvent; val hadBefore = this.before
        dir = dir.resolveSibling("sessions.check"); all.clear(); current = null; Config.sessions.set(true); undo = null
        fun files() = Files.newDirectoryStream(dir, "*").use { it.count() }
        try {
            check(listOf("Blaze IV", "M7", "F7", "Umber", NUCLEUS).map(::groupOf) == listOf("Slayers", "Dungeons", "Dungeons", "Corpses", NUCLEUS)) { "session groups" }
            coins("Blaze IV", -100.0, next = true); active("Blaze IV", 30_000L)
            check(all.isEmpty()) { "a session began without a boss" }
            one("Blaze IV", 20_000L); coins("Blaze IV", 600.0); one("Blaze IV", 24_000L); coins("Blaze IV", 300.0); active("Blaze IV", 30_000L)
            one("M7"); finished("M7", 300_000L); coins("F7", 50.0, alone = true)
            val a = all.single(); val b = a.acts.getValue("Blaze IV")
            check(b.n == 2 && b.profit == 800.0 && b.ones.map { it.profit } == listOf(500.0, 300.0) && b.ms == 60_000L && a.acts.getValue("M7").let { it.n == 1 && it.ones[0].ms == 300_000 } && a.acts.getValue("F7").let { it.n == 0 && it.profit == 50.0 }) { "recorded session" }
            check(sum(all) { it == "Blaze IV" }.let { it.coinsPerHour == 48_000.0 && it.countPerHour == 120.0 }) { "averages per hour" }
            check(typical(listOf(3.0, 1.0, 100.0, 2.0)) == 2.5 && rare(Act().also { r -> repeat(11) { r.ones += One(0, 0, 10.0) }; r.ones += One(0, 0, 500.0) }) == 490.0 && rare(b) == 0.0) { "rare drops" }
            end(); Thread.sleep(20); one("Blaze IV", 18_000L); one("Umber"); saveNow()
            check(all.size == 2 && files() == 2) { "second session" }
            val before = all.map { json(it).toString() }.toSet()
            Thread.sleep(20); val m = merge(all.toList())
            check(all.single() === m && files() == 1 && m.acts.getValue("Blaze IV").let { it.n == 3 && it.ones.size == 3 } && read(JsonParser.parseString(Files.readString(fileOf(m))).asJsonObject).parts.size == 2) { "merged" }
            split(m); check(files() == 2 && all.map { json(it).toString() }.toSet() == before) { "split again" }
            undo!!(); check(all.size == 1 && files() == 1) { "undo of a split" }
            split(all[0]); val s = all[0]; val c = copy(s); c.name = "Test"; c.acts.values.first().n = 9
            edit(s, c); check(all.any { it.name == "Test" } && files() == 2) { "edited" }
            undo!!(); check(all.map { json(it).toString() }.toSet() == before && undo == null) { "undo of an edit" }
            remove(listOf(all[0]), all[0].acts.keys.toSet()); check(all.size == 1 && files() == 1) { "removed" }; undo!!(); check(files() == 2) { "undo of a removal" }
            this.before = Session(0L, 0L).also { it.acts["M7"] = Act().apply { n = 17 }; it.acts["M1"] = Act().apply { n = 1 } }
            fun left(key: String) = sum(everything()) { it == key }.n
            remove(listOf(this.before!!), setOf("M7")); check(left("M7") == 1 && left("M1") == 1) { "old runs removed" }; undo!!(); check(left("M7") == 18) { "old runs back" }
            remove(everything(), setOf("M7", "M1")); check(left("M7") == 0 && left("Blaze IV") == 3 && everything().none { it.id == 0L } && Files.exists(dir.resolve("before.json"))) { "a floor removed everywhere" }
            undo!!(); check(left("M7") == 18 && left("M1") == 1) { "a floor back" }
        } finally {
            if (Files.isDirectory(dir)) Files.newDirectoryStream(dir, "*").use { l -> l.forEach(Files::delete) }; Files.deleteIfExists(dir)
            dir = hadDir; all.clear(); all += hadAll; current = hadCurrent; Config.sessions.set(hadOn); undo = hadUndo; this.before = hadBefore; lastEvent = hadLast; dirty = false; owed.clear(); owedMs.clear(); version++
        }
    }
}

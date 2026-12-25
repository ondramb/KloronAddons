package cz.kloron.addons.session

import cz.kloron.addons.config.Config
import cz.kloron.addons.dungeon.Dungeons
import cz.kloron.addons.ui.Access
import cz.kloron.addons.ui.Draw
import cz.kloron.addons.ui.TextInput
import cz.kloron.addons.ui.Theme
import cz.kloron.addons.ui.inRect
import net.minecraft.client.gui.GuiGraphicsExtractor
import java.util.Locale

/** /ka sessions: what you played, session by session or all together. /ka times ([graph]): the same as graphs. */
class SessionScreen(private var graph: Boolean = false) : Window("Sessions") {
    private class Line(val session: Sessions.Session?, val title: String, val detail: String, val acts: List<Pair<String, Sessions.Act>>, val profit: Double, val ms: Long) {
        val perHour by lazy { Sessions.Sum().also { m -> acts.forEach { m.add(it.second) } }.coinsPerHour ?: 0.0 }
        /** The same without rare drops, null when there were none. */
        val usual by lazy { acts.sumOf { (_, a) -> if (a.ms > 0) Sessions.rare(a) else 0.0 }.takeIf { it > 0 && ms > 0 }?.let { perHour - it / ms * 3_600_000.0 } }
    }

    /** Choosing a session for the graph. */
    private var picking = false
    private val filter get() = filters[if (picking) 2 else if (graph) 1 else 0]
    private var cat: String get() = filter[0]; set(v) { filter[0] = v }
    private var sub: String get() = filter[1]; set(v) { filter[1] = v }
    private var open: Any? = null
    /** What a first click on a remove button was on. */
    private var armed: Any? = null; private var armedUntil = 0L
    private val ticked = HashSet<Long>(); private var ticking = false
    private var note = ""; private var noteUntil = 0L
    private fun say(s: String) { note = s; noteUntil = System.currentTimeMillis() + 5000L }

    private fun subs(c: String) = when (c) {
        "Dungeons" -> Sessions.floors
        "Corpses" -> Sessions.corpses
        "Slayers" -> Sessions.everything().flatMap { it.acts.keys }.filter { Sessions.groupOf(it) == c }.distinct().sorted()
        else -> emptyList()
    }
    private fun wanted(key: String) = (cat == ALL || Sessions.groupOf(key) == cat) && (sub == ALL || key == sub)

    // ---- the list, worked out again only when something changed ------------------------------------------
    private var stamp: Any? = null
    private var lines = emptyList<Line>(); private var chips = emptyList<String>(); private var sum = 0.0
    private fun refresh() {
        val now = listOf(Sessions.version, total && !picking, cat, sub, java.time.LocalDate.now())
        if (now == stamp) return
        stamp = now
        chips = subs(cat)
        if (sub != ALL && sub !in chips) sub = ALL
        lines = if (total && !picking) Sessions.groups.mapNotNull { group ->
            val acts = LinkedHashMap<String, Sessions.Act>()
            for (s in Sessions.everything()) for ((k, a) in s.acts) if (Sessions.groupOf(k) == group && wanted(k)) acts.getOrPut(k) { Sessions.Act() }.let { it.n += a.n; it.profit += a.profit; it.ms += a.ms; it.ones += a.ones }
            if (acts.isEmpty()) null else line(null, group, acts.toList())
        } else (if (picking) Sessions.all else Sessions.everything()).mapNotNull { s -> s.acts.filterKeys(::wanted).toList().takeIf { it.isNotEmpty() }?.let { line(s, Sessions.title(s) + if (s.parts.isNotEmpty()) " (merged)" else "", it) } }
        sum = lines.sumOf { it.profit }
    }
    private fun line(s: Sessions.Session?, title: String, acts: List<Pair<String, Sessions.Act>>): Line {
        val sorted = acts.sortedWith(compareBy({ Sessions.groups.indexOf(Sessions.groupOf(it.first)) }, { order(it.first) }))
        // single floors or bosses when you look at one kind, else a word per kind
        val detail = if (cat != ALL && cat != "Corpses" || sub != ALL || s == null) sorted.joinToString(", ") { "${it.first} x${num(it.second.n)}" }
            else sorted.groupBy { Sessions.groupOf(it.first) }.entries.joinToString(", ") { (g, l) -> "$g x${num(l.sumOf { it.second.n })}" }
        return Line(s, title, detail, sorted, acts.sumOf { it.second.profit }, acts.sumOf { it.second.ms })
    }
    private fun order(key: String) = (Sessions.floors + Sessions.corpses).indexOf(key)

    private fun num(n: Int) = "%,d".format(Locale.ROOT, n)
    private fun signed(v: Double) = Dungeons.signed(v)
    private fun color(v: Double) = if (v < 0) Access.badColor() else Access.goodColor()
    private fun time(ms: Long) = (ms / 60_000).let { if (it >= 60) "${it / 60}h ${it % 60}m" else "${it}m" }
    /** One kind of corpse has no time of its own (you open different ones in the same shaft); a time of only a few of many would mislead. */
    private fun timed(l: Line) = l.ms >= 60_000 && l.acts.sumOf { (_, a) -> if (a.ms > 0) a.n else -a.n } >= 0 && !(cat == "Corpses" && sub != ALL)

    override fun paint(g: GuiGraphicsExtractor) {
        if (!Sessions.on) return message(g, "Turn on \"Sessions and graphs\" in /ka > Drops first.")
        if (!Sessions.loaded) return message(g, "Loading your sessions...")
        if (editing != null) paintEdit(g) else if (graph && !picking) paintGraph(g) else paintList(g)
    }
    private fun message(g: GuiGraphicsExtractor, s: String) = Draw.centered(g, Draw.ellipsize(s, pw - 16), px + pw / 2, py + ph / 2 - 4, Theme.TEXT_MUTED)

    /** The same three buttons at the top of every page. */
    private fun nav(g: GuiGraphicsExtractor): Int {
        val w = (right - left - 6) / 3; var x = left
        val at = if (graph) "Graphs" else if (total) "Total" else "Sessions"
        for (t in listOf("Sessions", "Total", "Graphs")) x = button(g, t, x, py + 8, t == at, w = w) {
            graph = t == "Graphs"; total = t == "Total"
            ticking = false; ticked.clear(); open = null; scroll = 0
            if (graph) settle()
        }
        return py + 28
    }
    /** The top of a page you opened from another one. */
    private fun backBar(g: GuiGraphicsExtractor, title: String, label: String): Int {
        val x = button(g, "< $label", left, py + 8, on = true) { back() }
        Draw.text(g, Draw.ellipsize(title, right - x - 6), x + 6, py + 12, Theme.TEXT)
        return py + 28
    }
    override fun back(): Boolean {
        if (editing != null) editing = null else if (picking) leavePicking() else return false
        return true
    }

    private fun paintList(g: GuiGraphicsExtractor) {
        refresh()
        var y = if (picking) backBar(g, "Choose a session for the graph", "Back to graph") else nav(g)
        y = tabs(g, y, listOf(ALL) + Sessions.groups, cat) { cat = it; sub = ALL; scroll = 0 }
        if (chips.size > 1) y = choices(g, y, listOf(ALL) + chips, sub) { sub = it; scroll = 0 }
        // what the columns are, and all of them together
        val what = if (total && !picking) "Everything together: " else "${num(lines.size)} ${if (lines.size == 1) "session" else "sessions"}, together "
        Draw.text(g, what, left + 4, y, Theme.TEXT_MUTED); Draw.text(g, signed(sum), left + 4 + Draw.width(what), y, color(sum))
        Draw.text(g, "Time", right - 68 - Draw.width("Time"), y, Theme.TEXT_MUTED)
        Draw.text(g, "Profit", right - 6 - Draw.width("Profit"), y, Theme.TEXT_MUTED)
        y += 12
        val end = if (picking) bottom else bottom - 19
        if (lines.isEmpty()) Draw.centered(g, "No ${if (sub != ALL) sub else if (cat != ALL) cat.lowercase() else "sessions"} here yet.", px + pw / 2, y + 20, Theme.TEXT_MUTED)
        else scrolled(g, y, end, lines.sumOf(::heightOf)) { top ->
            var ly = top
            for (l in lines) { val h = heightOf(l); if (ly + h > y && ly < end) paintLine(g, l, ly); ly += h }
        }
        if (!picking) paintBar(g)
    }

    private fun key(l: Line): Any = l.session?.id ?: l.title
    private fun isOpen(l: Line) = !picking && open == key(l)
    private fun heightOf(l: Line) = ROW + if (isOpen(l)) 8 + 11 * (l.acts.size + 1) + (if (timed(l)) 14 + (if (l.usual != null) 11 else 0) else 0) + 19 + 4 else 0

    private fun paintLine(g: GuiGraphicsExtractor, l: Line, y: Int) {
        val s = l.session; val end = right - 6; var x = left + 4
        g.fill(left, y, right, y + 1, Theme.SURFACE_BORDER)
        val hover = hit(l.title, left, y + 1, right - left, ROW - 1) {
            armed = null
            if (picking && s != null) pick(s) else open = if (isOpen(l)) null else key(l)
        }
        if (hover) g.fill(left, y + 1, right, y + ROW, Theme.SURFACE)
        if (ticking && s != null && s.id != 0L) {
            val on = s.id in ticked
            hit("Tick " + l.title, left, y + 1, 18, ROW - 1) { if (!ticked.remove(s.id)) ticked += s.id }
            Draw.roundBordered(g, x, y + 8, 9, 9, if (on) Theme.accent else Theme.FIELD, if (on) Theme.accent else Theme.TEXT_MUTED); x += 15
        }
        if (!picking) { Draw.text(g, if (isOpen(l)) "-" else "+", x, y + 9, Theme.TEXT_MUTED); x += 10 }
        val profit = signed(l.profit)
        Draw.text(g, profit, end - Draw.width(profit), y + 9, color(l.profit))
        val t = if (timed(l)) time(l.ms) else ""
        Draw.text(g, t, end - 62 - Draw.width(t), y + 9, Theme.TEXT_MUTED)
        Draw.text(g, Draw.ellipsize(l.title, end - 112 - x), x, y + 4, if (picking && s?.id == chosen) Theme.accent else Theme.TEXT)
        Draw.text(g, Draw.ellipsize(l.detail, end - 112 - x), x, y + 14, Theme.TEXT_MUTED)
        if (!isOpen(l)) return

        val h = heightOf(l) - ROW - 4; var dy = y + ROW + 4
        Draw.round(g, left + 2, y + ROW, right - left - 4, h, Theme.SURFACE)
        fun row(a: String, b: String, c: String, d: String, ca: Int, cd: Int) {
            Draw.text(g, a, left + if (l.acts.size > 1) 18 else 8, dy, ca)
            for ((text, at) in listOf(b to end - 130, c to end - 66)) Draw.text(g, text, at - Draw.width(text), dy, Theme.TEXT_DIM)
            Draw.text(g, d, end - 2 - Draw.width(d), dy, cd); dy += 11
        }
        row("", "Count", "Each", "Profit", 0, Theme.TEXT_DIM)
        for ((k, a) in l.acts) {
            // one boss, floor or corpse of several
            if (l.acts.size > 1) {
                val what = key(l) to k
                val hover = hit("Remove $k", left + 6, dy - 1, 11, 11) { remove(l, what, setOf(k), k) }
                Draw.text(g, "x", left + 8, dy, if (hover || sure(what)) Access.badColor() else Theme.TEXT_MUTED)
            }
            row(k, num(a.n), if (a.n > 0) signed(a.profit / a.n) else "-", signed(a.profit), if (sure(key(l) to k)) Access.badColor() else Theme.TEXT, color(a.profit))
        }
        if (timed(l)) {
            dy += 3
            row("Per hour", "", "", signed(l.perHour), Theme.TEXT_DIM, color(l.perHour))
            l.usual?.let { row("Per hour without rare drops", "", "", signed(it), Theme.TEXT_DIM, color(it)) }
        }
        dy += 1; x = left + 8
        if (s != null) x = button(g, "Edit", x, dy) { edit(s) }
        if (s != null && s.id != 0L) x = button(g, "Graph", x, dy) { openGraph(s) }
        x = button(g, "Copy", x, dy) { minecraft.keyboardHandler.clipboard = text(l); say("Copied, paste it into Discord.") }
        if (s != null && s.parts.isNotEmpty()) x = button(g, "Split", x, dy) { Sessions.split(s); open = null; say("Split again.") }
        button(g, if (sure(key(l))) "Click again to remove" else "Remove", x, dy, color = Access.badColor()) { remove(l, key(l), l.acts.map { it.first }.toSet(), l.title) }
    }

    private fun sure(what: Any) = armed == what && System.currentTimeMillis() < armedUntil
    /** On the second click: [keys] go from this session, or in the total from everywhere. */
    private fun remove(l: Line, what: Any, keys: Set<String>, name: String) {
        if (!sure(what)) {
            armed = what; armedUntil = System.currentTimeMillis() + 4000L
            return say(if (l.session == null) "Click again: $name goes from every session too." else "Click again to remove $name.")
        }
        armed = null
        Sessions.remove(l.session?.let(::listOf) ?: Sessions.everything(), keys)
        say("$name removed.")
    }

    private fun text(l: Line) = "**${l.title}**" + (if (l.ms >= 60_000) " (${time(l.ms)})" else "") + "\n" + l.acts.joinToString("\n") { (k, a) -> "$k x${num(a.n)}: ${signed(a.profit)}" } + "\nProfit: ${signed(l.profit)}"

    private fun paintBar(g: GuiGraphicsExtractor) {
        val y = bottom - 15; var x = left
        if (!total) x = button(g, if (ticking) "Cancel" else "Select", x, y) { ticking = !ticking; ticked.clear(); if (ticking) say("Tick the sessions to merge.") }
        if (ticking) x = button(g, "Merge", x, y) {
            val list = Sessions.all.filter { it.id in ticked }
            if (list.size < 2) say("Tick at least two sessions.")
            else { open = Sessions.merge(list).id; ticking = false; ticked.clear(); say("Merged. Split takes them apart again.") }
        }
        val undo = Sessions.undo; var end = right
        if (undo != null) { end -= Draw.width("Undo") + 10; button(g, "Undo", end, y) { undo(); open = null; say("Undone.") }; end -= 5 }
        if (System.currentTimeMillis() < noteUntil) { val t = Draw.ellipsize(note, end - x - 4); Draw.text(g, t, end - Draw.width(t), y + 4, Theme.TEXT_DIM) }
    }

    // ---- editing one --------------------------------------------------------------------------------------
    private var editing: Sessions.Session? = null
    private val name = TextInput(40); private val count = TextInput(9); private val coins = TextInput(12)
    private var editKey = ""; private var wrong = ""
    private val typedIn = HashMap<String, Pair<Int, Double>>()

    private fun edit(s: Sessions.Session) {
        editing = s; typedIn.clear(); name.value = Sessions.title(s); wrong = ""
        editKey = s.acts.keys.first(::wanted); show(s)
    }
    private fun show(s: Sessions.Session) {
        val a = s.acts.getValue(editKey); val (n, p) = typedIn[editKey] ?: (a.n to a.profit)
        count.value = n.toString(); coins.value = Goal.text(p)
    }
    /** Keeps what the fields say for the kind shown; false when it makes no sense. */
    private fun keep(s: Sessions.Session): Boolean {
        val a = s.acts.getValue(editKey); val n = count.value.trim().toIntOrNull(); val p = Goal.coins(coins.value)
        if (name.value.isBlank() || n == null || n < 0 || p == null) { wrong = "Needs a name, a whole count and a profit like 71.2m."; return false }
        wrong = ""
        // the field is rounded: only a changed one replaces the exact number
        val profit = if (coins.value == Goal.text(typedIn[editKey]?.second ?: a.profit)) typedIn[editKey]?.second ?: a.profit else p
        if (n != a.n || profit != a.profit) typedIn[editKey] = n to profit else typedIn.remove(editKey)
        return true
    }
    private fun save() {
        val s = editing ?: return
        if (!keep(s)) return
        editing = null
        if (s !in Sessions.everything() || typedIn.isEmpty() && name.value.trim() == Sessions.title(s)) return
        val c = Sessions.copy(s)
        if (name.value.trim() != Sessions.title(s)) c.name = name.value.trim()
        for ((k, v) in typedIn) c.acts.getValue(k).let { it.n = v.first; it.profit = v.second }
        Sessions.edit(s, c); say("Saved.")
    }
    override fun enter() = save()

    private fun paintEdit(g: GuiGraphicsExtractor) {
        val s = editing!!; var y = backBar(g, "Edit ${Sessions.title(s)}", "Back") + 4
        field(g, "Name", name, left, y, right - left); y += 36
        y = choices(g, y, s.acts.keys.toList(), editKey) { if (keep(s)) { editKey = it; show(s) } } + 3
        val half = (right - left - 6) / 2
        field(g, "$editKey count", count, left, y, half); field(g, "$editKey profit (71.2m, 1.4b)", coins, left + half + 6, y, half); y += 32
        Draw.text(g, wrong, left, y, Access.badColor()); y += 14
        if (s.parts.isNotEmpty()) { Draw.text(g, Draw.ellipsize("A merged session you change can't be split any more (Undo still works).", right - left), left, y, Theme.TEXT_MUTED); y += 14 }
        val x = button(g, "Save", left, y, on = true) { save() }
        button(g, "Cancel", x, y) { editing = null }
    }

    // ---- graphs -------------------------------------------------------------------------------------------
    private class Bar(val v: Double, val label: String)
    private class Chart(val bars: List<Bar>, val each: Int, val count: Int, val average: Double, /** What the bars are measured against: a rare drop would pull the average above nearly all of them. */ val middle: Double, val best: Double, val bestBar: Double)
    private var chart: Chart? = null; private var chartStamp: Any? = null

    private fun source() = Sessions.all.firstOrNull { it.id == chosen }?.let(::listOf) ?: Sessions.all.toList()
    private fun has(from: List<Sessions.Session>, key: String) = from.any { it.acts[key]?.ones?.isNotEmpty() == true }

    /** The graph starts with what the list was filtered to. */
    private fun openGraph(s: Sessions.Session) { val (c, k) = filter; picking = false; graph = true; chosen = s.id; if (c != ALL) { cat = c; sub = k }; scroll = 0; settle() }
    private fun pick(s: Sessions.Session) = openGraph(s)
    private fun leavePicking() { picking = false; scroll = 0; settle() }
    /** A graph shows one boss or floor at a time: averages of different ones would mean nothing. [stay]: on the tab you clicked, also when it is empty. */
    private fun settle(stay: Boolean = false) {
        val from = source()
        val keys = from.flatMap { it.acts.keys }.distinct()
        if (cat == ALL || !stay && keys.none { Sessions.groupOf(it) == cat }) { cat = keys.firstOrNull { has(from, it) }?.let(Sessions::groupOf) ?: if (cat == ALL) "Slayers" else cat; sub = ALL }
        if (cat != "Corpses" && (sub == ALL || !has(from, sub))) sub = subs(cat).let { l -> l.firstOrNull { has(from, it) } ?: l.firstOrNull() } ?: ALL
    }

    private fun build() {
        val byTime = times && cat != "Corpses"
        val now = listOf(Sessions.version, chosen, cat, sub, byTime, lastOnly)
        if (now == chartStamp) return
        chartStamp = now
        var ones = source().flatMap { s -> s.acts.filterKeys { Sessions.groupOf(it) == cat && (sub == ALL || it == sub) }.values.flatMap { it.ones } }.sortedBy { it.at }
        if (byTime) ones = ones.filter { it.ms > 0 }
        val before = if (lastOnly) (ones.size - 50).coerceAtLeast(0) else 0
        val v = ones.drop(before).map { if (byTime) it.ms.toDouble() else it.profit }
        if (v.isEmpty()) { chart = null; return }
        // never more than BARS of them, however much you played
        val each = if (lastOnly) 1 else (v.size + BARS - 1) / BARS
        val bars = v.chunked(each).mapIndexed { i, l -> val from = before + i * each + 1; Bar(l.average(), if (l.size > 1) "$from-${from + l.size - 1}" else "$from") }
        fun best(l: List<Double>) = if (byTime) l.min() else l.max()
        chart = Chart(bars, each, v.size, v.average(), if (byTime) v.average() else Sessions.typical(v), best(v), best(bars.map { it.v }))
    }

    private fun value(v: Double) = if (!times || cat == "Corpses") signed(v) else if (v < 60_000) "%.1fs".format(Locale.ROOT, v / 1000) else "${(v / 1000).toInt() / 60}m %02ds".format(Locale.ROOT, (v / 1000).toInt() % 60)
    private fun unit(n: Int) = when (cat) { "Slayers" -> if (n == 1) "boss" else "bosses"; "Corpses" -> if (n == 1) "corpse" else "corpses"; else -> if (n == 1) "run" else "runs" }

    private fun paintGraph(g: GuiGraphicsExtractor) {
        if (cat == ALL || sub == ALL && cat != "Corpses" && subs(cat).isNotEmpty()) settle(stay = true)
        var y = nav(g)
        val now = Sessions.all.firstOrNull { it.id == chosen }
        val row = left + 36
        fun label(text: String) = Draw.text(g, text, left, y + 4, Theme.TEXT_MUTED)
        // which sessions: all, the latest ones (or the one you picked), any other
        label("Show")
        val shown = (listOfNotNull(now?.takeIf { it !in Sessions.all.take(3) }) + Sessions.all.take(3)).take(3)
        var x = button(g, ALL, row, y, now == null) { chosen = null; settle(stay = true) }
        val other = "Other..."; val room = (right - x - Draw.width(other) - 13) / 3 - 3
        for (s in shown) x = Draw.ellipsize(Sessions.title(s), room - 10).let { t -> button(g, t, x, y, s === now, w = minOf(room, Draw.width(t) + 10)) { chosen = s.id; settle(stay = true) } }
        if (Sessions.all.size > 3) button(g, other, x, y) { picking = true; cat = ALL; sub = ALL; scroll = 0 }
        y = tabs(g, y + 20, Sessions.groups, cat) { cat = it; sub = ALL; settle(stay = true) }
        // only what there is a graph of
        val from = source(); val chips = subs(cat).filter { it == sub || has(from, it) }
        if (chips.size > 1) { label(if (cat == "Slayers") "Boss" else if (cat == "Dungeons") "Floor" else "Type"); y = choices(g, y, (if (cat == "Corpses") listOf(ALL) else emptyList()) + chips, sub, row) { sub = it } }
        label("Value"); x = row
        if (cat != "Corpses") for (t in listOf("Time", "Profit")) x = button(g, t, x, y, times == (t == "Time")) { times = t == "Time" }
        else x = button(g, "Profit", x, y, true) {}
        x += 10
        for (t in listOf("Last 50", "All")) x = button(g, t, x, y, lastOnly == (t == "Last 50")) { lastOnly = t == "Last 50" }
        y += 21
        build()
        val c = chart ?: return Draw.centered(g, "$cat: nothing ${if (now == null) "recorded yet" else "in this session"}.", px + pw / 2, y + 30, Theme.TEXT_MUTED)
        // in words what the bars are
        val name = if (sub != ALL) sub else if (cat == "Corpses") "All corpses" else cat
        Draw.text(g, Draw.ellipsize("$name: ${if (times && cat != "Corpses") "time" else "profit"} per ${unit(1)}, ${if (now == null) "all sessions" else Sessions.title(now)}", right - left), left, y, Theme.TEXT); y += 12
        x = left
        for ((a, b, col) in listOfNotNull(if (times && cat != "Corpses") null else Triple("Typical ", value(c.middle), Theme.TEXT), Triple("Average ", value(c.average), Theme.TEXT), Triple("Best ", value(c.best), GOLD), Triple("Count ", num(c.count), Theme.TEXT))) {
            Draw.text(g, a, x, y, Theme.TEXT_MUTED); x += Draw.width(a); Draw.text(g, b, x, y, col); x += Draw.width(b) + 12
        }
        val top = y + 14; val end = bottom - 14; val h = end - top
        // one rare drop would leave all other bars flat: far higher ones are cut off
        val most = c.bars.map { it.v }.sorted()[(c.bars.size - 1) * 9 / 10] * 2; val top1 = c.bars.maxOf { it.v }
        val cut = most > 0 && top1 > most * 2
        val hi = maxOf(0.0, if (cut) most else top1); val lo = minOf(0.0, c.bars.minOf { it.v }); val range = (hi - lo).takeIf { it > 0 } ?: 1.0
        fun at(v: Double) = end - ((v.coerceAtMost(hi) - lo) / range * (h - 4)).toInt()
        val slots = maxOf(c.bars.size, 12); val w = (right - left).toDouble() / slots
        val byTime = times && cat != "Corpses"; var under: Bar? = null
        c.bars.forEachIndexed { i, b ->
            val bx = left + (i * w).toInt(); val bw = ((i + 1) * w).toInt() - (i * w).toInt() - if (w >= 4) 2 else 1
            val a = minOf(at(b.v), at(0.0)); val z = maxOf(at(b.v), at(0.0)).coerceAtLeast(a + 1)
            val hover = inRect(mx, my, bx, top, bw + 2, h); if (hover) { under = b; g.fill(bx, top, bx + bw, end, Theme.SURFACE_HOVER) }
            g.fill(bx, a, bx + bw, z, if (b.v == c.bestBar) GOLD else if (b.v < 0) Access.badColor() else if (if (byTime) b.v <= c.middle else b.v >= c.middle) Access.goodColor() else Theme.TEXT_MUTED)
            if (b.v > hi) g.fill(bx, a + 6, bx + bw, a + 8, 0xFF101014.toInt())
        }
        g.fill(left, at(0.0), right, at(0.0) + 1, Theme.SURFACE_BORDER)
        for (dx in left until right step 6) g.fill(dx, at(c.middle), minOf(dx + 3, right), at(c.middle) + 1, Theme.TEXT)
        val u = under
        Draw.text(g, if (u != null) "${unit(if (c.each > 1) 2 else 1)} ${u.label}${if (c.each > 1) ", average" else ""}: ${value(u.v)}" else "Gold = best, dashed = ${if (byTime) "average" else "typical"}${if (cut) ", gap = cut off" else ""}", left, end + 5, if (u != null) Theme.TEXT else Theme.TEXT_MUTED)
        val per = if (c.each > 1) "1 bar = ${c.each} ${unit(2)}" else "1 bar = 1 ${unit(1)}"
        Draw.text(g, per, right - Draw.width(per), end + 5, Theme.TEXT_MUTED)
    }

    companion object {
        private const val ALL = "All"
        private const val ROW = 25
        private const val BARS = 40
        private val GOLD = 0xFFFFB02E.toInt()
        // kept while the game runs
        private var total = false
        /** The list, the graph and choosing a session each keep their own filter. */
        private val filters = Array(3) { arrayOf(ALL, ALL) }
        private var chosen: Long? = null; private var times = true; private var lastOnly = true
    }
}

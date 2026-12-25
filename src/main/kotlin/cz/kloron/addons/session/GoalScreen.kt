package cz.kloron.addons.session

import cz.kloron.addons.slayer.DoubleOrNothing
import cz.kloron.addons.ui.Access
import cz.kloron.addons.ui.Draw
import cz.kloron.addons.ui.TextInput
import cz.kloron.addons.ui.Theme
import cz.kloron.addons.util.Prices
import net.minecraft.client.gui.GuiGraphicsExtractor
import java.util.Locale

/** /ka goal: the item you save for, the coins you start with and what you do for it. [wanted]: the item typed after the command. */
class GoalScreen(wanted: String? = null) : Window("Item goal") {
    private val item = TextInput(60).apply { value = wanted ?: Goal.item; focused = wanted != null || Goal.item.isEmpty() }
    private val own = TextInput(12).apply { if (wanted == null && Goal.ownPrice > 0) value = Goal.text(Goal.ownPrice) }
    private val start = TextInput(12).apply { value = Goal.text(Goal.start) }
    private var itemTyped = wanted != null; private var error = ""

    private var form = false; private var way: Goal.Way? = null
    private var picked: String? = null; private var auto = false
    private val name = TextInput(30); private val each = TextInput(12); private val perHour = TextInput(8)

    private fun saveItem() {
        val own = if (own.value.isBlank()) 0.0 else Goal.coins(own.value)?.takeIf { it > 0 } ?: run { error = "A price looks like 1.4b or 300m."; return }
        val found = if (own > 0) Prices.search(item.value).firstOrNull() ?: item.value.trim() else Prices.search(item.value).firstOrNull()
        if (found.isNullOrBlank()) { error = if (Prices.ready) "No price for that item. Type its name or your own price." else "Prices are still loading, try again in a moment."; return }
        error = ""; itemTyped = false; item.value = found; Goal.setItem(found, own)
    }
    private fun saveStart() {
        val v = Goal.coins(start.value)
        if (v == null || v < 0) error = "Starting coins look like 300m or 1.2b." else { error = ""; Goal.setStart(v) }
    }
    override fun back() = form.also { if (it) { form = false; error = "" } }
    override fun enter() { if (form) saveWay() else { if (itemTyped) saveItem(); if (Goal.coins(start.value) != Goal.start) saveStart() } }
    override fun typed() { if (form) { if (each.focused || perHour.focused) auto = false } else if (item.focused || own.focused) itemTyped = true }

    override fun paint(g: GuiGraphicsExtractor) {
        if (!Sessions.on) return Draw.centered(g, Draw.ellipsize("Turn on \"Sessions and graphs\" in /ka > Drops first.", pw - 16), px + pw / 2, py + ph / 2 - 4, Theme.TEXT_MUTED)
        if (form) return paintForm(g)
        var y = py + 8; val gold = 0xFFFFB02E.toInt()
        val w = Goal.chosen; val price = Goal.price
        val time = if (Goal.item.isEmpty() || price <= 0) "" else if (Goal.missing == 0.0) "You can buy it!" else w?.hours?.let { "about ${Goal.time(it)} of ${w.name}" } ?: ""
        Draw.text(g, Draw.ellipsize(if (Goal.item.isEmpty()) "What are you saving for?" else "Goal: ${Goal.item}", right - left - Draw.width(time) - 8), left, y, gold)
        Draw.text(g, time, right - Draw.width(time), y, Theme.TEXT); y += 13
        if (Goal.item.isNotEmpty() && price > 0) {
            Draw.round(g, left, y, right - left, 6, Theme.FIELD)
            val f = ((right - left) * (Goal.have / price).coerceIn(0.0, 1.0)).toInt(); if (f > 0) Draw.round(g, left, y, f, 6, gold)
            y += 10
            Draw.text(g, "${DoubleOrNothing.coins(Goal.have)} / ${DoubleOrNothing.coins(price)} (earned since start ${cz.kloron.addons.dungeon.Dungeons.signed(Goal.earned)})", left, y, Theme.TEXT_DIM)
            val m = "missing ${DoubleOrNothing.coins(Goal.missing)}"; Draw.text(g, m, right - Draw.width(m), y, Theme.TEXT_DIM); y += 16
        }
        val wide = if (Goal.item.isEmpty()) 0 else 53
        val third = (right - left - 60 - wide) / 5
        val matches = Prices.search(item.value); val match = matches.firstOrNull()
        field(g, "Item", item, left, y, third * 3)
        field(g, "Price", own, left + third * 3 + 5, y, third * 2, match?.let { Prices.of(it) }?.let { "market " + DoubleOrNothing.coins(it) } ?: "market price")
        button(g, "Set", right - 50 - wide, y + 11, on = itemTyped, w = 50) { saveItem() }
        if (wide > 0) button(g, "Reset", right - 50, y + 11, color = Access.badColor(), w = 50) { Goal.reset(); item.value = ""; own.value = ""; itemTyped = false; error = ""; item.focused = true }
        y += 29
        if (error.isNotEmpty()) Draw.text(g, Draw.ellipsize(error, right - left), left, y, Access.badColor())
        else if (itemTyped && match != null) {
            val names = matches.associateBy { "$it  ${DoubleOrNothing.coins(Prices.of(it) ?: 0.0)}" }
            y = choices(g, y + 1, names.keys.toList(), names.keys.first()) { own.value = ""; item.value = names.getValue(it); saveItem() } - 10
        } else if (itemTyped && item.value.trim().length > 1) Draw.text(g, if (Prices.ready) "Nothing with a price found. You can type your own price." else "Loading prices...", left, y, Theme.TEXT_MUTED)
        y += 12
        field(g, "Starting coins (with your bank)", start, left, y, right - left - 145)
        button(g, "Use my purse", right - 140, y + 11, w = 85) { Goal.purse()?.let { start.value = Goal.text(it); error = ""; Goal.setStart(it) } ?: run { error = "Can't see your purse here." } }
        button(g, "Set", right - 50, y + 11, on = Goal.coins(start.value) != Goal.coins(Goal.text(Goal.start)), w = 50) { saveStart() }
        y += 32
        Draw.text(g, "Ways to get there, fastest first", left, y + 4, Theme.TEXT_DIM)
        button(g, "Add activity", right - Draw.width("Add activity") - 10, y) { edit(null) }
        y += 19
        val ways = Goal.ways.sortedBy { it.hours ?: Double.MAX_VALUE }
        if (ways.isEmpty()) return Draw.centered(g, "Add what you do for coins to see how long it takes.", px + pw / 2, y + 12, Theme.TEXT_MUTED)
        scrolled(g, y, bottom, ways.size * 25) { top -> ways.forEachIndexed { i, a -> paintWay(g, a, top + i * 25, a === w) } }
    }

    private fun paintWay(g: GuiGraphicsExtractor, a: Goal.Way, y: Int, on: Boolean) {
        g.fill(left, y, right, y + 1, Theme.SURFACE_BORDER)
        if (hit(a.name, left, y + 1, right - left, 24) { Goal.way = a.name; Goal.save() } || on) g.fill(left, y + 1, right, y + 25, Theme.SURFACE)
        val ew = Draw.width("Edit") + 10; val end = right - ew - 12
        button(g, "Edit", right - ew - 6, y + 5) { edit(a) }
        val h = a.hours
        val t = if (h == null) "no profit yet" else if (Goal.missing == 0.0) "done" else Goal.time(h)
        Draw.text(g, t, end - Draw.width(t), y + 4, if (h == null) Theme.TEXT_MUTED else Theme.TEXT)
        if (h != null) { val r = "+${DoubleOrNothing.coins(a.coinsPerHour)}/h, ${"%,.0f".format(Locale.ROOT, kotlin.math.ceil(Goal.missing / a.eachNow))}x"; Draw.text(g, r, end - Draw.width(r), y + 14, Access.goodColor()) }
        Draw.text(g, a.name, left + 4, y + 4, if (on) Theme.accent else Theme.TEXT)
        Draw.text(g, if (a.auto) "from your sessions" else "own numbers", left + 4, y + 14, Theme.TEXT_MUTED)
    }

    // ---- one activity ---------------------------------------------------------------------------------------
    private fun edit(a: Goal.Way?) {
        form = true; way = a; error = ""; scroll = 0; picked = a?.name; name.value = ""
        auto = a?.auto ?: false; each.value = a?.let { Goal.text(it.eachNow) } ?: ""; perHour.value = a?.let { Goal.plain(it.perHourNow) } ?: ""
    }
    private fun import(key: String): Boolean {
        val s = Sessions.average(key); val h = s?.countPerHour
        auto = s != null && h != null && h > 0
        if (s != null) each.value = Goal.text(s.each)
        if (auto) perHour.value = Goal.plain(h!!)
        return auto
    }
    private fun saveWay() {
        val n = way?.name ?: picked ?: name.value.trim(); val e = Goal.coins(each.value); val h = perHour.value.trim().replace(',', '.').toDoubleOrNull()
        error = if (n.isEmpty()) "Pick an activity or type a name." else if (way == null && Goal.ways.any { it.name.equals(n, true) }) "That one is in the list already."
            else if (!auto && (e == null || e <= 0 || h == null || !h.isFinite() || h <= 0)) "Needs a profit like 1.2m and how many you do per hour." else ""
        if (error.isNotEmpty()) return
        val made = Goal.Way(n, auto, e ?: 0.0, h ?: 0.0)
        way?.let { Goal.ways[Goal.ways.indexOf(it)] = made } ?: Goal.ways.add(made)
        Goal.way = n; Goal.save(); form = false
    }

    private fun paintForm(g: GuiGraphicsExtractor) {
        var y = py + 8; val a = way
        Draw.text(g, if (a == null) "Add activity" else "Edit ${a.name}", left, y, Theme.TEXT); y += 16
        if (a == null) {
            val list = Goal.known.filter { k -> Goal.ways.none { it.name == k } }
            y = choices(g, y, list + OTHER, picked ?: OTHER) { picked = it.takeIf { it != OTHER }; error = ""; each.value = ""; perHour.value = ""; auto = false; picked?.let(::import) }
            val p = picked
            if (p == null) { field(g, "Its name", name, left, y, right - left); y += 32 }
            else if (Sessions.average(p) == null) { Draw.text(g, Draw.ellipsize("Not played yet: type your own numbers.", right - left), left, y, Theme.TEXT_MUTED); y += 13 }
        }
        val key = a?.name ?: picked
        val x = button(g, "My own numbers", left, y, !auto) { auto = false; each.focused = true }
        button(g, "Import from sessions", x, y, auto) { error = if (key != null && import(key)) "" else "No time recorded for this yet: type how many you do per hour." }
        y += 20
        val half = (right - left - 6) / 2
        field(g, "Profit per one (700k, 4.6m)", each, left, y, half); field(g, "How many per hour", perHour, left + half + 6, y, half); y += 31
        if (auto) Draw.text(g, Draw.ellipsize("Keeps following your averages as you play.", right - left), left, y, Theme.TEXT_MUTED)
        if (error.isNotEmpty()) Draw.text(g, Draw.ellipsize(error, right - left), left, y, Access.badColor())
        y += 14
        var bx = button(g, "Save", left, y, on = true) { saveWay() }
        bx = button(g, "Cancel", bx, y) { form = false; error = "" }
        if (a != null) button(g, "Remove", bx, y, color = Access.badColor()) { Goal.ways.remove(a); Goal.save(); form = false; error = "" }
    }

    private companion object { const val OTHER = "Something else" }
}

package cz.kloron.addons.replay

import cz.kloron.addons.session.Window
import cz.kloron.addons.ui.Access
import cz.kloron.addons.ui.Draw
import cz.kloron.addons.ui.Theme
import net.minecraft.client.gui.GuiGraphicsExtractor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The list of your replays: watch, save, star, delete, and filters. */
class LibraryScreen : Window("Replays") {
    private var tab = "All"
    private var boss: String? = null
    private var asked: Library.Entry? = null
    private var longest = false

    override fun init() {}

    private fun list() = Library.entries.filter {
        when (tab) { "Starred" -> it.star; "Saved" -> it.saved; "Not saved" -> !it.saved; else -> true }
    }

    override fun paint(g: GuiGraphicsExtractor) {
        Draw.text(g, "Replays", left, py + 9, Theme.TEXT)
        val disk = String.format(Locale.ROOT, "%.1f MB saved", Library.entries.filter { it.saved }.sumOf { it.size } / 1e6)
        Draw.text(g, disk, right - Draw.width(disk), py + 9, Theme.TEXT_MUTED)
        var y = tabs(g, py + 24, listOf("All", "Starred", "Saved", "Not saved"), tab) { tab = it; asked = null; scroll = 0 }
        val inTab = list()
        val bosses = inTab.map { it.title }.distinct().sorted()
        if (boss !in bosses) boss = null
        if (bosses.size > 1) y = choices(g, y, listOf("Every boss") + bosses, boss ?: "Every boss") { boss = it.takeIf { b -> b != "Every boss" }; scroll = 0 }
        y = choices(g, y, listOf("Newest", "Longest"), if (longest) "Longest" else "Newest") { longest = it == "Longest"; scroll = 0 }
        val rows = inTab.filter { boss == null || it.title == boss }.let { l -> if (longest) l.sortedByDescending { it.ticks } else l }
        if (rows.isEmpty()) {
            Draw.centered(g, if (Library.entries.isEmpty()) "No replays yet - turn on \"Boss replay\" in /ka > Slayers" else "Nothing here", width / 2, y + 40, Theme.TEXT_MUTED)
            return
        }
        scrolled(g, y, bottom - 12, rows.size * ROW) { top -> rows.forEachIndexed { i, e -> val at = top + i * ROW; if (at > y - ROW && at < bottom) row(g, e, at) } }
        Draw.text(g, "The last 10 you don't save are gone when you close the game.", left, bottom - 7, Theme.TEXT_MUTED)
    }

    private fun row(g: GuiGraphicsExtractor, e: Library.Entry, y: Int) {
        val end = right - 4
        Draw.roundBordered(g, left, y, end - left, ROW - 3, Theme.SURFACE, Theme.SURFACE_BORDER)
        val over = hit("star ${e.id}", left + 2, y + 2, 18, ROW - 7) { Library.star(e) }
        Draw.centered(g, if (e.star) "★" else "☆", left + 11, y + 9, if (e.star) 0xFFFFC83D.toInt() else if (over) Theme.TEXT else Theme.TEXT_MUTED)
        val sure = asked === e
        val del = if (sure) "Sure?" else "Delete"
        val wDel = Draw.width(del) + 10; val wSave = Draw.width("Saved") + 10; val wWatch = Draw.width("Watch") + 10
        button(g, del, end - 5 - wDel, y + 6, color = if (sure) Access.badColor() else 0) { if (sure) { Library.delete(e); asked = null } else asked = e }
        val xSave = end - 8 - wDel - wSave
        if (e.saved) Draw.centered(g, "Saved", xSave + wSave / 2, y + 10, Theme.TEXT_MUTED) else button(g, "Save", xSave, y + 6, w = wSave) { Library.save(e) }
        val xWatch = xSave - 3 - wWatch
        button(g, "Watch", xWatch, y + 6) { Replay.watch(e, this) }
        val room = xWatch - left - 28
        val title = e.title + String.format(Locale.ROOT, "  %.1fs", e.ticks / 20f) + if (e.kill) "" else "  no kill"
        Draw.text(g, Draw.ellipsize(title, room), left + 24, y + 5, Theme.TEXT)
        Draw.text(g, Draw.ellipsize((listOf(day(e.id)) + e.drops).joinToString("  "), room), left + 24, y + 16, if (e.drops.isEmpty()) Theme.TEXT_MUTED else Theme.TEXT_DIM)
    }

    private fun day(t: Long): String {
        val days = SimpleDateFormat("yyyyMMdd", Locale.ROOT)
        return SimpleDateFormat(if (days.format(Date(t)) == days.format(Date())) "'Today' HH:mm" else "d MMM yyyy HH:mm", Locale.ENGLISH).format(Date(t))
    }

    private companion object { const val ROW = 31 }
}

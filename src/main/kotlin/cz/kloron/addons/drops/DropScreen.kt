package cz.kloron.addons.drops

import com.mojang.blaze3d.platform.InputConstants
import cz.kloron.addons.config.Config
import cz.kloron.addons.slayer.DoubleOrNothing
import cz.kloron.addons.ui.Access
import cz.kloron.addons.ui.Draw
import cz.kloron.addons.ui.Theme
import cz.kloron.addons.ui.inRect
import cz.kloron.addons.util.Prices
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** /ka drops: every rare drop, newest first, or how long ago you last had each of them. */
class DropScreen : Screen(Component.literal("Drop history")) {
    private var scroll = 0

    private val pw get() = (width - 24).coerceAtMost(460)
    private val ph get() = (height - 24).coerceAtMost(320)
    private val px get() = (width - pw) / 2
    private val py get() = (height - ph) / 2
    private val top get() = py + 44
    private val bottom get() = py + ph - 8

    private class Row(val drop: DropLog.Drop, val right: String, val detail: String)
    private var rows = emptyList<Row>()
    private var summary = ""

    private fun rebuild() {
        val drops = DropLog.drops.filter { from == 0 || it.from == from }
        summary = "${drops.size} drop${if (drops.size == 1) "" else "s"}" + if (Prices.loaded) " · ${DoubleOrNothing.coins(drops.sumOf { it.value })}" else ""
        rows = if (view == 0) DropLog.withLast().filter { from == 0 || it.first.from == from }.map { (d, last) ->
            val n = d.count - (last?.count ?: 0)
            val took = "$n ${DropLog.unit(d.source, n)}"
            Row(d, if (Prices.loaded) DoubleOrNothing.coins(d.value) else "", "${d.source} · ${date.format(Instant.ofEpochMilli(d.at))} · " + if (last == null) "first one, after $took" else "after $took")
        }.reversed() else drops.groupBy { it.name to it.source }.values.map { all ->
            val d = all.last()
            val n = (DropLog.done(d.source) - d.count).coerceAtLeast(0)
            Triple(d, n, all.size)
        }.sortedByDescending { it.second }.map { (d, n, times) -> Row(d, "$n ${DropLog.unit(d.source, n)}", "${d.source} · last ${date.format(Instant.ofEpochMilli(d.at))} · dropped ${times}x") }
        scroll = scroll.coerceIn(0, maxScroll())
    }
    private fun maxScroll() = (rows.size * ROW - (bottom - top)).coerceAtLeast(0)

    override fun isPauseScreen() = false
    override fun init() { Prices.ensure(); rebuild() }
    override fun tick() = rebuild()
    override fun extractBackground(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) = g.fill(0, 0, width, height, Theme.backdrop())

    /** Two groups of buttons: what is listed, and from where. */
    private fun eachButton(body: (label: String, on: Boolean, x: Int, w: Int, run: () -> Unit) -> Unit) {
        val w = (pw - 16 - 8 - 3 * 4) / 6
        var x = px + 8
        listOf("History", "Since last").forEachIndexed { i, s -> body(s, view == i, x, w) { view = i }; x += w + 3 }
        x += 8
        listOf("All", "Slayers", "Dungeons", "Mining").forEachIndexed { i, s -> body(s, from == i, x, w) { from = i }; x += w + 3 }
    }

    override fun extractRenderState(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) {
        super.extractRenderState(g, mouseX, mouseY, a)
        Theme.useMenu()
        Draw.roundBordered(g, px, py, pw, ph, Theme.PANEL, Theme.PANEL_BORDER)
        Draw.text(g, "Drop history", px + 8, py + 8, Theme.TEXT)
        Draw.text(g, summary, px + pw - 8 - Draw.width(summary), py + 8, Theme.accent)
        eachButton { label, on, x, w, _ ->
            val hover = inRect(mouseX, mouseY, x, py + 23, w, 15)
            Draw.roundBordered(g, x, py + 23, w, 15, if (on || hover) Theme.SURFACE_HOVER else Theme.SURFACE, if (on) Theme.accent else Theme.SURFACE_BORDER)
            Draw.centered(g, Draw.ellipsize(label, w - 4), x + w / 2, py + 27, if (on) Theme.TEXT else Theme.TEXT_DIM)
        }
        if (rows.isEmpty()) {
            val text = if (Config.dropLog.value) "No rare drops yet." else "Turn on \"Drop history\" in /ka > Drops first."
            return Draw.centered(g, Draw.ellipsize(text, pw - 16), px + pw / 2, top + 20, Theme.TEXT_MUTED)
        }
        g.enableScissor(px + 8, top, px + pw - 8, bottom)
        rows.forEachIndexed { i, r ->
            val y = top + i * ROW - scroll
            if (y + ROW < top || y > bottom) return@forEachIndexed
            Draw.round(g, px + 8, y, pw - 22, ROW - 2, Theme.SURFACE)
            val d = r.drop
            val rx = px + pw - 20 - Draw.width(r.right)
            Draw.text(g, r.right, rx, y + 8, if (view == 1) Theme.TEXT else if (d.helmet == "deleted") Access.badColor() else Access.goodColor())
            val name = d.name.removePrefix("Enchanted Book (").let { if (it != d.name) it.removeSuffix(")") else it } + (if (d.amount > 1) " x${d.amount}" else "") + if (view == 0 && d.helmet.isNotEmpty()) " (${d.helmet})" else ""
            Draw.text(g, Draw.ellipsize(name, rx - px - 22), px + 14, y + 3, if (d.color != 0) d.color else Theme.TEXT)
            Draw.text(g, Draw.ellipsize(r.detail, rx - px - 22), px + 14, y + 14, Theme.TEXT_MUTED)
        }
        g.disableScissor()
        val max = maxScroll()
        if (max > 0) {
            val h = bottom - top
            val th = (h * h / (h + max)).coerceAtLeast(12)
            Draw.round(g, px + pw - 11, top + (h - th) * scroll / max, 3, th, Theme.TEXT_MUTED)
        }
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(event, doubleClick)
        eachButton { _, _, x, w, run -> if (inRect(event.x(), event.y(), x, py + 23, w, 15)) { run(); scroll = 0 } }
        rebuild()
        return true
    }

    override fun mouseScrolled(x: Double, y: Double, scrollX: Double, scrollY: Double): Boolean {
        scroll = (scroll - (scrollY * ROW).toInt()).coerceIn(0, maxScroll())
        return true
    }

    companion object {
        private const val ROW = 27
        private var view = 0
        private var from = 0
        private val date = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH).withZone(ZoneId.systemDefault())
    }
}

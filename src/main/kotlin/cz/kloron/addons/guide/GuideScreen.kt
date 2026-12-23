package cz.kloron.addons.guide

import com.mojang.blaze3d.platform.InputConstants
import cz.kloron.addons.config.Config
import cz.kloron.addons.ui.Access
import cz.kloron.addons.ui.Draw
import cz.kloron.addons.ui.Theme
import cz.kloron.addons.ui.inRect
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.ConfirmLinkScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import java.net.URI

/** /ka guide: the guides on the left, the checklist of the picked one on the right. */
class GuideScreen : Screen(Component.literal("Guides")) {
    private var picked = lastPicked
    private var scroll = 0
    private var listScroll = 0

    private val pw get() = (width - 24).coerceAtMost(520)
    private val ph get() = (height - 24).coerceAtMost(330)
    private val px get() = (width - pw) / 2
    private val py get() = (height - ph) / 2
    private val listW get() = (pw * 3 / 10).coerceIn(80, 150)
    private val cx get() = px + listW + 8
    private val cw get() = px + pw - 8 - cx
    private val chips get() = guide.variants
    private val top get() = py + (if (chips.isEmpty()) 44 else 62)
    private val bottom get() = py + ph - 30
    private val guide get() = Guides.all.let { all -> all.firstOrNull { it.id == picked } ?: all.first() }

    /** One line of the checklist: a group's name or an item. */
    private class Line(val group: Guides.Group, val item: Guides.Item?)
    private fun lines(g: Guides.Guide) = Guides.shownGroups(g).flatMap { gr -> listOf(Line(gr, null)) + gr.items.filter { g.counts(it) }.map { Line(gr, it) } }
    private fun eachChip(body: (Int, String, Int, Int) -> Unit) {
        val w = (cw - (chips.size - 1) * 3) / chips.size.coerceAtLeast(1)
        chips.forEachIndexed { i, name -> body(i, name, cx + i * (w + 3), w) }
    }
    private fun maxScroll() = (lines(guide).size * ROW - (bottom - top)).coerceAtLeast(0)

    override fun isPauseScreen() = false
    override fun init() { Guides.loadCommunity(); scroll = scroll.coerceIn(0, maxScroll()) }
    override fun extractBackground(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) = g.fill(0, 0, width, height, Theme.backdrop())

    private class Button(val text: String, val tip: String, val on: Boolean, val run: () -> Unit)
    private fun buttons() = listOf(
        Button("Detect: ${if (Config.guideDetect.value) "on" else "off"}", "Ticks what the mod can see: buffs in the tab list, the mayor, your Gummy Bear, items in your inventory and storage, your Accessory Bag once you open it, and the Flat Bonuses of a stat in the stats menu (/stats). Loads the current mayor from Hypixel.", Config.guideDetect.value) { Config.guideDetect.set(!Config.guideDetect.value); Config.save() },
        Button("Community: ${if (Config.guideCommunity.value) "on" else "off"}", "Guides by other players, each approved by the mod's author. Loads the list from GitHub.", Config.guideCommunity.value) { Config.guideCommunity.set(!Config.guideCommunity.value); Config.save(); Guides.loadCommunity() },
        Button("Submit yours", "Opens a form on GitHub (needs a GitHub account). Your guide shows up for everyone once it is approved.", false) { ConfirmLinkScreen.confirmLinkNow(this, URI.create(Guides.SUBMIT)) },
    ) + if (guide.info) emptyList() else listOf(Button("Untick all", "Clears this guide.", false) { Guides.clear(guide) })
    private fun eachButton(body: (Button, Int, Int) -> Unit) {
        val all = buttons()
        val w = (pw - 16 - (all.size - 1) * 4) / all.size
        all.forEachIndexed { i, b -> body(b, px + 8 + i * (w + 4), w) }
    }

    private fun num(v: Double) = if (v == Math.rint(v)) v.toLong().toString() else String.format(java.util.Locale.ROOT, "%.2f", v).trimEnd('0')

    override fun extractRenderState(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) {
        super.extractRenderState(g, mouseX, mouseY, a)
        Theme.useMenu()
        val gd = guide
        var tip: String? = null
        Draw.roundBordered(g, px, py, pw, ph, Theme.PANEL, Theme.PANEL_BORDER)

        // the guides
        Draw.text(g, "Guides", px + 8, py + 8, Theme.TEXT)
        g.enableScissor(px + 6, py + 22, px + listW, bottom)
        Guides.all.forEachIndexed { i, x ->
            val y = py + 22 + i * LIST_ROW - listScroll
            val hover = inRect(mouseX, mouseY, px + 6, y, listW - 6, LIST_ROW - 3) && mouseY in py + 22 until bottom
            Draw.roundBordered(g, px + 6, y, listW - 6, LIST_ROW - 3, if (hover || x === gd) Theme.SURFACE_HOVER else Theme.SURFACE, if (x === gd) Theme.accent else Theme.SURFACE_BORDER)
            Draw.text(g, Draw.ellipsize(x.title, listW - 16), px + 11, y + 4, Theme.TEXT)
            Draw.text(g, Draw.ellipsize("${x.area} · ${x.author}", listW - 16), px + 11, y + 15, Theme.TEXT_MUTED)
            if (hover) tip = "${x.title} (by ${x.author})"
        }
        if (Config.guideCommunity.value && Guides.communityState.isNotEmpty())
            Draw.text(g, Draw.ellipsize(Guides.communityState, listW - 10), px + 8, py + 26 + Guides.all.size * LIST_ROW - listScroll, Theme.TEXT_MUTED)
        g.disableScissor()

        // what it adds up to
        val items = gd.items
        val done = items.count { Guides.valueOf(gd, it) > 0 }
        val total = Guides.total(gd); val best = Guides.best(gd); val withExtras = Guides.best(gd, extras = true)
        val sum = if (gd.info) "" else if (gd.adds) "${num(total)} / ${num(best)} ${gd.stat}".trim() else "$done / ${items.size}"
        Draw.text(g, sum, cx + cw - Draw.width(sum), py + 8, Theme.accent)
        Draw.text(g, Draw.ellipsize(gd.title, cw - Draw.width(sum) - 8), cx, py + 8, Theme.TEXT)
        Draw.text(g, Draw.ellipsize((if (gd.info) "The years ahead change if Hypixel adds a dye" else "$done of ${items.size} ticked") + if (withExtras > best) "  ·  up to ${num(withExtras)} with the extras" else "", cw), cx, py + 21, Theme.TEXT_MUTED)
        if (!gd.info) Draw.round(g, cx, py + 34, cw, 4, Theme.SURFACE)
        val f = if (gd.info) 0.0 else (if (gd.adds) total / best else done.toDouble() / items.size).coerceIn(0.0, 1.0)
        if (f > 0) Draw.round(g, cx, py + 34, (cw * f).toInt().coerceAtLeast(2), 4, Theme.accent)

        eachChip { _, name, x, w ->
            val on = name == Guides.variantOf(gd)
            val hover = inRect(mouseX, mouseY, x, py + 43, w, 14)
            Draw.roundBordered(g, x, py + 43, w, 14, if (on || hover) Theme.SURFACE_HOVER else Theme.SURFACE, if (on) Theme.accent else Theme.SURFACE_BORDER)
            Draw.centered(g, Draw.ellipsize(name, w - 4), x + w / 2, py + 46, if (on) Theme.TEXT else Theme.TEXT_DIM)
        }

        // the checklist
        scroll = scroll.coerceIn(0, maxScroll())
        g.enableScissor(cx, top, cx + cw, bottom)
        val inList = mouseY in top until bottom
        val shown = Guides.shownGroups(gd)
        lines(gd).forEachIndexed { n, line ->
            val y = top + n * ROW - scroll
            if (y + ROW < top || y > bottom) return@forEachIndexed
            val item = line.item
            if (item == null) {
                Draw.text(g, Draw.ellipsize(line.group.name, cw - 44), cx, y + 5, Theme.accent)
                if (gd.info) return@forEachIndexed
                val x = cx + cw - 10
                if (line.group !== shown.first()) stepButton(g, x - 24, y, "↑", mouseX, mouseY, inList)
                if (line.group !== shown.last()) stepButton(g, x - 11, y, "↓", mouseX, mouseY, inList)
                if (inList && inRect(mouseX, mouseY, x - 24, y + 2, 24, 12)) tip = "Move this category up or down"
                return@forEachIndexed
            }
            val v = Guides.valueOf(gd, item)
            val hover = inList && inRect(mouseX, mouseY, cx, y, cw - 6, ROW)
            if (hover) { Draw.round(g, cx, y, cw - 6, ROW, Theme.SURFACE_HOVER); if (!gd.info) tip = item.note.ifEmpty { null }?.let { "${item.name}: $it" } ?: item.name }
            if (gd.info || item.info) {
                val right = if (gd.info) item.note else "+${num(item.max)}"
                val noteX = cx + cw - 10 - Draw.width(right)
                Draw.text(g, right, noteX, y + 4, Theme.TEXT_DIM)
                return@forEachIndexed Draw.text(g, Draw.ellipsize(item.name, noteX - cx - 12), cx + 6, y + 4, Theme.TEXT)
            }
            Draw.roundBordered(g, cx + 3, y + 3, 10, 10, if (v > 0) Theme.accent else Theme.FIELD, if (v > 0) Theme.accent else Theme.TEXT_MUTED)
            if (v > 0) Draw.text(g, "✔", cx + 5, y + 4, if (cz.kloron.addons.ui.Colors.luminance(Theme.accent) > 0.5f) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
            val value = if (item.percent > 0) "+${num(item.percent)}%" else if (item.max == 0.0) "" else if (v > 0 && v < item.max) "+${num(v)} / ${num(item.max)}" else "+${num(item.max)}"
            val right = cx + cw - 10
            if (item.step > 0) { stepButton(g, right - 24, y, "-", mouseX, mouseY, inList); stepButton(g, right - 11, y, "+", mouseX, mouseY, inList) }
            val vx = right - 30 - Draw.width(value)
            Draw.text(g, value, vx, y + 4, if (v > 0) Access.goodColor() else Theme.TEXT_MUTED)
            val auto = if (Guides.isLive(item)) " (active)" else ""
            Draw.text(g, Draw.ellipsize(item.name + auto, vx - cx - 24), cx + 18, y + 4, if (v > 0) Theme.TEXT else Theme.TEXT_DIM)
        }
        g.disableScissor()
        val max = maxScroll()
        if (max > 0) {
            val h = bottom - top
            val th = (h * h / (h + max)).coerceAtLeast(12)
            Draw.round(g, cx + cw - 3, top + (h - th) * scroll / max, 3, th, Theme.TEXT_MUTED)
        }

        eachButton { b, x, w ->
            val hover = inRect(mouseX, mouseY, x, py + ph - 24, w, 17)
            Draw.roundBordered(g, x, py + ph - 24, w, 17, if (hover) Theme.SURFACE_HOVER else Theme.SURFACE, if (b.on || hover) Theme.accent else Theme.SURFACE_BORDER)
            val t = Draw.ellipsize(b.text, w - 6)
            Draw.centered(g, t, x + w / 2, py + ph - 20, Theme.TEXT)
            if (hover) tip = b.tip
        }
        tip?.let { g.setTooltipForNextFrame(font, font.split(Component.literal(it), 220), mouseX, mouseY) }
    }

    private fun stepButton(g: GuiGraphicsExtractor, x: Int, y: Int, text: String, mx: Int, my: Int, inList: Boolean) {
        val hover = inList && inRect(mx, my, x, y + 2, 11, 12)
        Draw.roundBordered(g, x, y + 2, 11, 12, Theme.FIELD, if (hover) Theme.accent else Theme.SURFACE_BORDER)
        Draw.centered(g, text, x + 6, y + 4, Theme.TEXT)
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(event, doubleClick)
        val mx = event.x(); val my = event.y()
        var hit = false
        eachButton { b, x, w -> if (!hit && inRect(mx, my, x, py + ph - 24, w, 17)) { hit = true; b.run() } }
        if (hit || my < py + 22 || my >= bottom) return true
        if (inRect(mx, my, px + 6, py + 22, listW - 6, bottom - py - 22)) {
            Guides.all.getOrNull(((my - py - 22 + listScroll) / LIST_ROW).toInt())?.let { picked = it.id; lastPicked = it.id; scroll = 0 }
            return true
        }
        eachChip { i, _, x, w -> if (inRect(mx, my, x, py + 43, w, 14)) { Guides.pickVariant(guide, i); scroll = scroll.coerceIn(0, maxScroll()) } }
        if (my < top || !inRect(mx, my, cx, top, cw - 6, bottom - top)) return true
        val gd = guide
        if (gd.info) return true
        val line = lines(gd).getOrNull(((my - top + scroll) / ROW).toInt()) ?: return true
        val right = cx + cw - 10
        val item = line.item
        if (item == null) {
            if (mx >= right - 24 && mx < right) Guides.moveGroup(gd, line.group, if (mx >= right - 12) 1 else -1)
            return true
        }
        if (item.info) return true
        if (item.step > 0 && mx >= right - 24) Guides.step(gd, item, if (mx >= right - 12) 1 else -1) else Guides.toggle(gd, item)
        return true
    }

    override fun mouseScrolled(x: Double, y: Double, scrollX: Double, scrollY: Double): Boolean {
        val by = (scrollY * ROW).toInt()
        if (x < cx) listScroll = (listScroll - by).coerceIn(0, (Guides.all.size * LIST_ROW - (bottom - py - 22)).coerceAtLeast(0))
        else scroll = (scroll - by).coerceIn(0, maxScroll())
        return true
    }

    companion object {
        private const val ROW = 16
        private const val LIST_ROW = 30
        private var lastPicked = ""
    }
}

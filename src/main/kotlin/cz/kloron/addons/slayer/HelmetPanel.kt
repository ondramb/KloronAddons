package cz.kloron.addons.slayer

import cz.kloron.addons.compat.TrackerReiPriority
import cz.kloron.addons.config.Config
import cz.kloron.addons.ui.Access
import cz.kloron.addons.ui.Colors
import cz.kloron.addons.ui.Draw
import cz.kloron.addons.ui.HudLayout
import cz.kloron.addons.ui.Theme
import cz.kloron.addons.ui.inRect
import cz.kloron.addons.util.Hypixel.stripFormatting
import cz.kloron.addons.util.Prices
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen

/**
 * The Double or Nothing tracker in your inventory: one panel you can use with the mouse. Pick the
 * source from a list, switch Session / Total and Both / Doubled / Deleted, and scroll through every
 * doubled and deleted item (the HUD outside the inventory shows only the top few). It sits where the
 * helmet panel is in the HUD editor.
 */
object HelmetPanel {
    private const val W = 204
    private const val ROW = 11
    private const val H = 14
    private const val CONTROLS = 24
    private const val SOURCE_W = 100

    private var sourcesOpen = false
    /** First shown row of the doubled [0] and deleted [1] list. */
    private val offsets = IntArray(2)

    private class Drop(val name: String, val count: Int, val coins: Double)
    private class Group(val index: Int, val label: String, val drops: List<Drop>, val total: Double, val top: Int, val slots: Int) {
        val body get() = top + ROW + 1
        val bottom get() = body + slots * ROW
        val maxScroll get() = (drops.size - slots).coerceAtLeast(0)
    }
    private class Layout(val x: Int, val y: Int, val scale: Float, val h: Int, val groups: List<Group>, val summary: DoubleOrNothing.Summary) {
        fun local(mx: Double, my: Double) = (mx - x) / scale to (my - y) / scale
        val zone get() = intArrayOf(x, y, (W * scale).toInt(), (h * scale).toInt())
    }

    fun shown(s: AbstractContainerScreen<*>) = s is InventoryScreen && Config.helmetPanel.value && DoubleOrNothing.worn

    private fun showDoubled() = Config.helmetListShow.value != 2
    private fun showDeleted() = Config.helmetListShow.value != 1

    private fun layout(s: AbstractContainerScreen<*>): Layout? {
        if (!shown(s)) return null
        Prices.ensure()
        val tally = DoubleOrNothing.shownTally()
        val summary = DoubleOrNothing.summary(tally)
        fun drops(doubled: Boolean) = tally.mapNotNull { (name, t) ->
            val n = if (doubled) t.doubled else t.deleted
            if (n > 0) Drop(name, n, (Prices.of(name) ?: 0.0) * n) else null
        }.sortedWith(compareByDescending<Drop> { it.coins }.thenByDescending { it.count }.thenBy { it.name })

        val e = HudLayout.helmet
        val lists = (if (showDoubled()) 1 else 0) + (if (showDeleted()) 1 else 0)
        var y = CONTROLS + 2 * (H + 3) + ROW * lists + 4
        // as many rows as you set ("items listed", at least 3), fewer when the panel would not fit on the screen
        val room = ((s.height / e.scale).toInt() - 4 - y - lists * (ROW + 6) - ROW - 4) / (lists.coerceAtLeast(1) * ROW)
        val slots = Config.helmetDrops.value.coerceAtLeast(3).coerceAtMost(room).coerceAtLeast(1)
        val groups = ArrayList<Group>()
        if (showDoubled()) groups += Group(0, "Doubled", drops(true), summary.won, y, slots).also { y = it.bottom + 5 }
        if (showDeleted()) groups += Group(1, "Deleted", drops(false), summary.lost, y, slots).also { y = it.bottom + 5 }
        val h = y + ROW + 4
        val (ox, oy) = e.origin(W, h, s.width, s.height)
        return Layout(ox, oy, e.scale, h, groups, summary)
    }

    val reiLoaded by lazy { net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("roughlyenoughitems") }

    fun draw(g: GuiGraphicsExtractor, s: AbstractContainerScreen<*>, mouseX: Int, mouseY: Int) = drawPanel(g, s, mouseX, mouseY, false)
    fun drawBehindRei(g: GuiGraphicsExtractor, s: AbstractContainerScreen<*>, mouseX: Int, mouseY: Int) =
        drawPanel(g, s, mouseX, mouseY, true)

    private fun drawPanel(g: GuiGraphicsExtractor, s: AbstractContainerScreen<*>, mouseX: Int, mouseY: Int, behindRei: Boolean) {
        val l = layout(s) ?: return
        val (lx, ly) = l.local(mouseX.toDouble(), mouseY.toDouble())
        val mx = lx.toInt(); val my = ly.toInt()
        val o = HudLayout.helmet.opacity / 100f * Config.hudOpacity.value / 100f
        // light themes like the other panels: dark text without shadow, pale colours darkened
        val light = Theme.isLight && o >= 0.7f
        val shadow = !light
        fun ink(c: Int) = if (light && Colors.luminance(c) > 0.35f) Colors.lerp(c, 0xFF000000.toInt(), 0.5f) else c
        val good = ink(Access.goodColor()); val bad = ink(Access.badColor()); val dim = Theme.TEXT_DIM
        val titleColor = ink(Config.panelColorOf(HudLayout.helmet) ?: 0xFFFFAA00.toInt())
        val pose = g.pose()
        pose.pushMatrix()
        pose.translate(l.x.toFloat(), l.y.toFloat())
        pose.scale(l.scale, l.scale)

        Draw.roundBordered(g, 0, 0, W, l.h, Colors.alpha(Theme.PANEL, o), Colors.alpha(Theme.PANEL_BORDER, o))
        if (Config.hudEdge.value && HudLayout.helmet.edge) g.fill(0, 2, 2, l.h - 2, titleColor)
        DoubleOrNothing.helmetStack?.let { g.item(it, 5, 2) }
        val name = DoubleOrNothing.helmetStack?.hoverName?.string?.stripFormatting() ?: "Double or Nothing"
        Draw.text(g, Draw.ellipsize(name, W - 32), 25, 6, titleColor, shadow)
        g.fill(6, 20, W - 6, 21, Theme.SURFACE_BORDER)

        if (!behindRei) controls(g, mx, my)

        var y = CONTROLS + 2 * (H + 3)
        val sum = l.summary
        if (showDoubled()) { line(g, "Best doubled", sum.best, y, good); y += ROW }
        if (showDeleted()) { line(g, "Worst deleted", sum.worst, y, bad); y += ROW }

        for (gr in l.groups) {
            val color = if (gr.index == 0) good else bad
            val sign = if (gr.index == 0) "+" else "-"
            val off = offsets[gr.index].coerceIn(0, gr.maxScroll).also { offsets[gr.index] = it }
            // "12 items", or where you are when the list scrolls: "5-9 of 12"
            val range = if (gr.maxScroll > 0) "${off + 1}-${off + gr.slots} of ${gr.drops.size}" else "${gr.drops.size} item${if (gr.drops.size == 1) "" else "s"}"
            Draw.text(g, gr.label, 6, gr.top, color, shadow)
            Draw.text(g, range, 10 + Draw.width(gr.label), gr.top, dim, false)
            right(g, if (Prices.loaded) sign + DoubleOrNothing.coins(gr.total) else "...", gr.top, color)
            g.fill(6, gr.body - 1, W - 6, gr.body, Theme.SURFACE_BORDER)
            if (gr.drops.isEmpty()) Draw.text(g, "No drops yet", 8, gr.body + 2, dim, false)
            for (i in 0 until gr.slots) {
                val d = gr.drops.getOrNull(off + i) ?: break
                val ry = gr.body + i * ROW
                if (i % 2 == 1) g.fill(6, ry, W - 9, ry + ROW, Colors.alpha(Theme.SURFACE, o * 0.6f))
                // click a drop to edit or remove it (the same menu as the slayer profit)
                if (!sourcesOpen && inRect(mx, my, 6, ry, W - 15, ROW)) g.fill(6, ry, W - 9, ry + ROW, Colors.withAlpha(Theme.accent, 60))
                val amount = count(d.count) + "x"
                Draw.text(g, amount, 8, ry + 2, dim, false)
                val value = sign + DoubleOrNothing.coins(d.coins)
                val nameX = 8 + Draw.width("9,999x") + 3
                Draw.text(g, Draw.ellipsize(d.name, W - 14 - nameX - Draw.width(value) - 4), nameX, ry + 2, ink(SlayerProfit.colorOf(d.name)), shadow)
                right(g, value, ry + 2, color, W - 11)
            }
            // scrollbar: where you are in a long list
            if (!behindRei && gr.maxScroll > 0) drawScrollbar(g, gr, color)
        }

        g.fill(6, l.h - ROW - 6, W - 6, l.h - ROW - 5, Theme.SURFACE_BORDER)
        Draw.text(g, "Profit", 6, l.h - ROW - 2, Theme.TEXT, shadow)
        right(g, if (Prices.loaded) signedCoins(sum.profit) else "loading prices...", l.h - ROW - 2, if (sum.profit >= 0) good else bad)

        if (!behindRei) dropdown(g, mx, my)
        pose.popMatrix()
    }

    fun drawControlsAboveRei(g: GuiGraphicsExtractor, s: AbstractContainerScreen<*>, x: Int, y: Int) {
        val l = layout(s) ?: return
        val (lx, ly) = l.local(x.toDouble(), y.toDouble())
        val pose = g.pose()
        pose.pushMatrix()
        try {
            pose.translate(l.x.toFloat(), l.y.toFloat())
            pose.scale(l.scale, l.scale)
            controls(g, lx.toInt(), ly.toInt())
            for (gr in l.groups) if (gr.maxScroll > 0) drawScrollbar(g, gr, if (gr.index == 0) Access.goodColor() else Access.badColor())
            dropdown(g, lx.toInt(), ly.toInt())
        } finally { pose.popMatrix() }
    }

    private fun controls(g: GuiGraphicsExtractor, mx: Int, my: Int) {
        // controls: source list, Session / Total, Both / Doubled / Deleted
        chip(g, 6, CONTROLS, SOURCE_W, DoubleOrNothing.views[Config.helmetSource.value] + " ▼", sourcesOpen || inRect(mx, my, 6, CONTROLS, SOURCE_W, H))
        segmented(g, 6 + SOURCE_W + 4, CONTROLS, W - 12 - SOURCE_W - 4, listOf("Session", "Total"), Config.helmetView.value, mx, my)
        segmented(g, 6, CONTROLS + H + 3, W - 12, Config.helmetListShow.labels, Config.helmetListShow.value, mx, my)
    }

    private fun dropdown(g: GuiGraphicsExtractor, mx: Int, my: Int) {
        val dim = Theme.TEXT_DIM
        // the source list opens over everything under it
        if (sourcesOpen) {
            val top = CONTROLS + H + 1
            val views = DoubleOrNothing.views
            Draw.roundBordered(g, 6, top, SOURCE_W, views.size * 12 + 4, Colors.withAlpha(Theme.PANEL, 255), Theme.accent)
            for ((i, v) in views.withIndex()) {
                val iy = top + 2 + i * 12
                val hover = inRect(mx, my, 6, iy, SOURCE_W, 12)
                if (hover) g.fill(7, iy, 6 + SOURCE_W - 1, iy + 12, Colors.withAlpha(Theme.accent, 90))
                Draw.text(g, v, 11, iy + 2, if (i == Config.helmetSource.value) Theme.accent else if (hover) Theme.TEXT else dim, false)
            }
        }
    }

    private fun drawScrollbar(g: GuiGraphicsExtractor, gr: Group, color: Int) {
        val trackH = gr.slots * ROW
        val thumbH = (trackH * gr.slots / gr.drops.size).coerceAtLeast(6)
        val off = offsets[gr.index].coerceIn(0, gr.maxScroll)
        val thumbY = gr.body + (trackH - thumbH) * off / gr.maxScroll
        g.fill(W - 8, gr.body, W - 6, gr.bottom, Colors.alpha(Theme.SURFACE_BORDER, 0.6f))
        g.fill(W - 8, thumbY, W - 6, thumbY + thumbH, color)
    }

    fun mouseClicked(s: AbstractContainerScreen<*>, x: Double, y: Double): Boolean {
        val l = layout(s) ?: return false
        val (lx, ly) = l.local(x, y)
        val mx = lx.toInt(); val my = ly.toInt()
        if (sourcesOpen) {
            sourcesOpen = false
            val top = CONTROLS + H + 1
            if (inRect(mx, my, 6, top + 2, SOURCE_W, DoubleOrNothing.views.size * 12)) {
                Config.helmetSource.set((my - top - 2) / 12); Config.save(); offsets.fill(0)
            }
            return inRect(mx, my, 6, top, SOURCE_W, DoubleOrNothing.views.size * 12 + 4)
        }
        if (lx < 0 || ly < 0 || lx >= W || ly >= l.h) return false
        when {
            inRect(mx, my, 6, CONTROLS, SOURCE_W, H) -> sourcesOpen = true
            inRect(mx, my, 6 + SOURCE_W + 4, CONTROLS, W - 16 - SOURCE_W, H) -> {
                Config.helmetView.set(segment(mx, 6 + SOURCE_W + 4, W - 16 - SOURCE_W, 2)); Config.save(); offsets.fill(0)
            }
            inRect(mx, my, 6, CONTROLS + H + 3, W - 12, H) -> {
                Config.helmetListShow.set(segment(mx, 6, W - 12, 3)); Config.save(); offsets.fill(0)
            }
            else -> {
                // REI's grid spans its whole area, empty space too: give the click to REI only over one of its items
                if (TrackerReiPriority.reiHasItem()) return false
                // a drop row: the Edit / Remove menu next to it
                for (gr in l.groups) {
                    if (my < gr.body || my >= gr.bottom || mx < 6 || mx >= W - 9) continue
                    val i = (my - gr.body) / ROW
                    val d = gr.drops.getOrNull(offsets[gr.index] + i) ?: break
                    val ry = gr.body + i * ROW
                    SessionButton.openHelmetDrop(s, d.name, gr.index == 0,
                        intArrayOf(l.x, (l.y + ry * l.scale).toInt(), (W * l.scale).toInt(), (ROW * l.scale).toInt()))
                    break
                }
                return true // a click on the panel itself never reaches the inventory under it
            }
        }
        return true
    }

    /** Scrolls the list under the mouse. */
    @JvmStatic
    fun mouseScrolled(s: AbstractContainerScreen<*>, x: Double, y: Double, dy: Double): Boolean {
        val l = layout(s) ?: return false
        val (lx, ly) = l.local(x, y)
        if (lx < 0 || ly < 0 || lx >= W || ly >= l.h || dy == 0.0) return false
        val gr = l.groups.firstOrNull { ly >= it.top && ly < it.bottom && it.maxScroll > 0 } ?: return false
        if ((lx < W - 10 || lx >= W - 5) && TrackerReiPriority.reiHasItem()) return false
        offsets[gr.index] = (offsets[gr.index] - kotlin.math.sign(dy).toInt()).coerceIn(0, gr.maxScroll)
        return true
    }

    private fun segment(mx: Int, x: Int, w: Int, n: Int) = ((mx - x) * n / w).coerceIn(0, n - 1)

    private fun count(n: Int) = String.format(java.util.Locale.ROOT, "%,d", n)
    private fun signedCoins(v: Double) = (if (v >= 0) "+" else "-") + DoubleOrNothing.coins(kotlin.math.abs(v))

    private fun right(g: GuiGraphicsExtractor, text: String, y: Int, color: Int, edge: Int = W - 6) =
        Draw.text(g, text, edge - Draw.width(text), y, color, !Theme.isLight)

    private fun line(g: GuiGraphicsExtractor, label: String, drop: Pair<String, Double>?, y: Int, color: Int) {
        Draw.text(g, label, 6, y, Theme.TEXT_DIM, false)
        if (drop == null) return right(g, "-", y, color)
        // a long name is cut, never its price
        val price = " " + DoubleOrNothing.coins(drop.second)
        right(g, Draw.ellipsize(drop.first, W - 18 - Draw.width(label) - Draw.width(price)) + price, y, color)
    }

    private fun chip(g: GuiGraphicsExtractor, x: Int, y: Int, w: Int, text: String, hover: Boolean) {
        Draw.roundBordered(g, x, y, w, H, Colors.withAlpha(Theme.PANEL, 255), if (hover) Theme.accent else Theme.SURFACE_BORDER)
        Draw.text(g, Draw.ellipsize(text, w - 8), x + 5, y + 3, Theme.TEXT, false)
    }

    private fun segmented(g: GuiGraphicsExtractor, x: Int, y: Int, w: Int, labels: List<String>, value: Int, mx: Int, my: Int) {
        val n = labels.size
        for ((i, label) in labels.withIndex()) {
            val hx = x + i * w / n
            val hw = (i + 1) * w / n - i * w / n - 1
            val on = value == i
            Draw.roundBordered(g, hx, y, hw, H, Colors.withAlpha(Theme.PANEL, 255), if (on || inRect(mx, my, hx, y, hw, H)) Theme.accent else Theme.SURFACE_BORDER)
            if (on) g.fill(hx + 1, y + 1, hx + hw - 1, y + H - 1, Colors.withAlpha(Theme.accent, 90))
            Draw.text(g, label, hx + (hw - Draw.width(label)) / 2, y + 3, if (on) Theme.TEXT else Theme.TEXT_DIM, false)
        }
    }
}

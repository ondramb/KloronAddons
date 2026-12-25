package cz.kloron.addons.slayer

import cz.kloron.addons.config.Config
import cz.kloron.addons.dungeon.Dungeons
import cz.kloron.addons.mining.MiningProfit
import cz.kloron.addons.mining.Mining
import cz.kloron.addons.ui.Colors
import cz.kloron.addons.ui.Draw
import cz.kloron.addons.ui.Theme
import cz.kloron.addons.ui.inRect
import cz.kloron.addons.ui.HudLayout
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.sounds.SoundEvents

/**
 * Two buttons right under the slayer panel, shown while your inventory is open and the panel is
 * shown (the mouse is free then; a hidden panel is changed from the settings or with commands): "Pause" / "Continue" and "Reset". Reset asks again on the first click, so a stray click
 * can't wipe the session. The dungeon panel has "Session | Total" and a reset for each, also in the menus of
 * dungeon chests. They follow the panel wherever you put it in the HUD editor.
 */
object SessionButton {
    private var armedUntil = 0L
    private const val H = 14
    private const val GAP = 3

    private fun activeFor(s: AbstractContainerScreen<*>) =
        s is InventoryScreen && Config.slayers.value && Config.slayerHud.value && Slayer.active

    private fun pauseLabel() = if (Slayer.manuallyPaused) "Continue" else "Pause"
    private fun resetLabel() = if (System.currentTimeMillis() < armedUntil) "Click again" else "Reset"

    /**
     * x, y, w of the space for [rows] buttons of width [w] right under [element]'s panel (above it when
     * the panel sits at the bottom of the screen), on the panel's anchored side so they don't move when
     * the panel gets wider or narrower; null when that panel isn't shown or this isn't your inventory.
     */
    private fun under(s: AbstractContainerScreen<*>, element: HudLayout.Element, rows: Int, w: Int): IntArray? {
        if (s !is InventoryScreen && !(element === HudLayout.dungeon && Dungeons.menuOpen)) return null
        val panel = SlayerHud.pieces(sample = false).firstOrNull { it.element === element } ?: return null
        val (ox, oy) = element.origin(panel.w, panel.h, s.width, s.height)
        val pw = (panel.w * element.scale).toInt()
        val ph = (panel.h * element.scale).toInt()
        val need = rows * H + (rows - 1) * GAP
        val y = if (oy + ph + 3 + need <= s.height) oy + ph + 3 else oy - need - 3
        return intArrayOf(if (element.x > 0.5f) ox + pw - w else ox, y, w)
    }

    private fun button(g: GuiGraphicsExtractor, b: IntArray, text: String, hover: Boolean, warn: Boolean) {
        val (x, y, w, h) = b
        Draw.roundBordered(g, x, y, w, h, Theme.PANEL, if (warn) 0xFFF87171.toInt() else if (hover) Theme.accent else Theme.SURFACE_BORDER)
        Draw.text(g, text, x + (w - Draw.width(text)) / 2, y + 3, if (warn) 0xFFF87171.toInt() else if (hover) Theme.TEXT else Theme.TEXT_DIM)
    }

    // solid, so the scoreboard or chat behind doesn't show through the labels
    private fun solid() = Colors.withAlpha(Theme.PANEL, 255)

    /** "Session | Total": two halves, the shown one filled with the accent colour. */
    private fun sessionTotal(g: GuiGraphicsExtractor, x: Int, y: Int, w: Int, value: Int, mx: Int, my: Int) =
        segmented(g, x, y, w, listOf("Session", "Total"), value, mx, my)

    /** Side-by-side choices; the chosen one is tinted in the accent colour. */
    private fun segmented(g: GuiGraphicsExtractor, x: Int, y: Int, w: Int, labels: List<String>, value: Int, mx: Int, my: Int) {
        val n = labels.size
        for ((i, label) in labels.withIndex()) {
            val hx = x + i * w / n
            val hw = (i + 1) * w / n - i * w / n - 1
            val on = value == i
            Draw.roundBordered(g, hx, y, hw, H, solid(), if (on || inRect(mx, my, hx, y, hw, H)) Theme.accent else Theme.SURFACE_BORDER)
            if (on) g.fill(hx + 1, y + 1, hx + hw - 1, y + H - 1, Colors.withAlpha(Theme.accent, 90))
            Draw.text(g, label, hx + (hw - Draw.width(label)) / 2, y + 3, if (on) Theme.TEXT else Theme.TEXT_DIM)
        }
    }

    private fun profitArea(s: AbstractContainerScreen<*>) = under(s, HudLayout.slayerProfit, 1, Draw.width("Session") * 2 + 24)
    private fun slayerArea(s: AbstractContainerScreen<*>) =
        if (activeFor(s)) under(s, HudLayout.slayerPanel, 1, Draw.width("Continue") + Draw.width("Click again") + 28 + GAP) else null




    /** Dungeon and mining panels: "Session | Total" and a reset for each. */
    private class Panel(val element: HudLayout.Element, val view: Config.Choice, val resets: List<() -> Unit>)
    private val panels = listOf(
        Panel(HudLayout.dungeon, Config.dungeonView, listOf(Dungeons::resetSession, Dungeons::clearTotal)),
        Panel(HudLayout.miningProfit, Config.miningView, listOf(MiningProfit::resetSession, MiningProfit::clearTotal)),
    )
    private fun area(s: AbstractContainerScreen<*>, p: Panel) = under(s, p.element, 2, (Draw.width("Reset session") + 10) * 2 + GAP)
    /** The reset clicked once (0 session, 1 total). Its second click within 3 s does it. */
    private var panelArmed: Pair<Panel, Int>? = null
    private var panelArmedUntil = 0L
    private fun armed(p: Panel, i: Int) = panelArmed == p to i && System.currentTimeMillis() < panelArmedUntil

    private fun drawPanels(g: GuiGraphicsExtractor, s: AbstractContainerScreen<*>, mx: Int, my: Int) {
        for (p in panels) {
            val (x, y, w) = area(s, p) ?: continue
            sessionTotal(g, x, y, w, p.view.value, mx, my)
            val half = (w - GAP) / 2
            for ((i, label) in listOf("Reset session", "Reset total").withIndex()) {
                val r = intArrayOf(x + i * (half + GAP), y + H + GAP, half, H)
                button(g, r, if (armed(p, i)) "Click again" else label, inRect(mx, my, r[0], r[1], half, H), armed(p, i))
            }
        }
    }

    private fun clickPanels(s: AbstractContainerScreen<*>, mx: Double, my: Double): Boolean {
        for (p in panels) {
            val (x, y, w) = area(s, p) ?: continue
            if (inRect(mx, my, x, y, w, H)) { panelArmedUntil = 0L; p.view.set(if (mx < x + w / 2) 0 else 1); Config.save(); return true }
            val half = (w - GAP) / 2
            for (i in 0..1) if (inRect(mx, my, x + i * (half + GAP), y + H + GAP, half, H)) {
                if (armed(p, i)) { panelArmedUntil = 0L; p.resets[i]() }
                else { panelArmed = p to i; panelArmedUntil = System.currentTimeMillis() + 3000L }
                return true
            }
        }
        panelArmedUntil = 0L
        return false
    }

    // ---- click a drop in the profit panel: Edit / Remove, each confirmed --------------------
    private class Btn(val label: String, val rect: IntArray, val warn: Boolean, val run: () -> Unit)
    private class Popup(val x: Int, val y: Int, val w: Int, val h: Int, val lines: List<Pair<String, Int>>, val buttons: List<Btn>)

    /** A profit panel whose drops can be clicked: slayer or mining. */
    private class Tracker(
        val element: HudLayout.Element, val shown: () -> Boolean, val rows: () -> List<Slayer.Row>,
        val session: () -> Map<String, Int>, val total: () -> Map<String, Int>, val onTotal: () -> Boolean,
        val remove: (String) -> Unit, val set: (String, Int) -> Unit, val tag: String = "",
    )
    private val trackers = listOf(
        Tracker(HudLayout.slayerProfit, { Slayer.profitShown }, { Slayer.profitRows() },
            { SlayerProfit.session.items }, { SlayerProfit.total.items }, { SlayerProfit.shown === SlayerProfit.total },
            SlayerProfit::removeDrop, SlayerProfit::setDrop),
    )
    private var dropTracker: Tracker? = null

    /** The drop being edited: its name, where its row is on screen, the step and the new amount. */
    private var dropName: String? = null
    private var dropRow: IntArray? = null
    private var step = 0 // 0 choose, 1 edit amount, 2 confirm remove, 3 confirm amount
    private var amount = 0
    private var dropScreen: AbstractContainerScreen<*>? = null
    private const val POP_W = 156

    private fun closeDrop() { dropName = null; dropRow = null; dropScreen = null; dropTracker = null }

    /** A drop of the Double or Nothing panel in your inventory was clicked: the same Edit / Remove menu, for its doubled or deleted count. */
    fun openHelmetDrop(s: AbstractContainerScreen<*>, name: String, doubled: Boolean, row: IntArray) {
        dropTracker = Tracker(HudLayout.helmet, { true }, { emptyList() },
            { mapOf(name to DoubleOrNothing.countOf(name, doubled, false)) }, { mapOf(name to DoubleOrNothing.countOf(name, doubled, true)) },
            { Config.helmetView.value == 1 }, { DoubleOrNothing.removeDrop(it, doubled) }, { n, a -> DoubleOrNothing.setDrop(n, doubled, a) },
            if (doubled) " (doubled)" else " (deleted)")
        dropName = name; dropRow = row; step = 0; dropScreen = s
    }

    /** The drop row of the profit panel under the mouse: its name and its rectangle on screen. */
    private fun dropAt(s: AbstractContainerScreen<*>, mx: Double, my: Double): Triple<Tracker, String, IntArray>? {
        if (s !is InventoryScreen) return null
        for (t in trackers) dropAt(s, t, mx, my)?.let { (n, r) -> return Triple(t, n, r) }
        return null
    }

    private fun dropAt(s: InventoryScreen, t: Tracker, mx: Double, my: Double): Pair<String, IntArray>? {
        if (!t.shown()) return null
        val p = SlayerHud.pieces(sample = false).firstOrNull { it.element === t.element } ?: return null
        val e = p.element
        val (ox, oy) = e.origin(p.w, p.h, s.width, s.height)
        val pw = (p.w * e.scale).toInt()
        if (!inRect(mx, my, ox, oy, pw, (p.h * e.scale).toInt())) return null
        val ly = (my - oy) / e.scale
        var y = SlayerHud.PAD
        for (r in t.rows()) {
            val h = SlayerHud.height(r)
            if (r is Slayer.Row.Item && r.count.isNotEmpty() && ly >= y - 1 && ly < y + h - 1)
                return r.name to intArrayOf(ox, (oy + (y - 1) * e.scale).toInt(), pw, (h * e.scale).toInt())
            y += h
        }
        return null
    }

    private fun popup(s: AbstractContainerScreen<*>): Popup? {
        val name = dropName ?: return null
        val row = dropRow ?: return null
        val t = dropTracker ?: return null
        if (s !== dropScreen) { closeDrop(); return null }
        val shownItems = if (t.onTotal()) t.total() else t.session()
        val tally = if (t.onTotal()) "total" else "session"
        val grey = Theme.TEXT_DIM
        val lines = ArrayList<Pair<String, Int>>()
        lines += (Draw.ellipsize(name, POP_W - 12 - Draw.width(t.tag)) + t.tag) to SlayerProfit.colorOf(name).let { if (it == 0) Theme.TEXT else if (Theme.isLight && Colors.luminance(it) > 0.35f) Colors.lerp(it, 0xFF000000.toInt(), 0.5f) else it }
        when (step) {
            0 -> lines += "Session ${t.session()[name] ?: 0}  ·  Total ${t.total()[name] ?: 0}" to grey
            1 -> lines += "Amount in the $tally:" to grey
            2 -> { lines += "Remove it from the session" to 0xFFF87171.toInt(); lines += "and the total? Can't be undone." to 0xFFF87171.toInt() }
            3 -> lines += "Set the $tally to $amount?" to Theme.TEXT
        }
        val bodyH = 6 + lines.size * 11 + (if (step == 1) 18 else 0)
        val h = bodyH + H + 6
        val left = t.element.x > 0.5f
        val x = (if (left) row[0] - POP_W - 4 else row[0] + row[2] + 4).coerceIn(2, s.width - POP_W - 2)
        val y = row[1].coerceIn(2, s.height - h - 2)
        val by = y + bodyH
        fun row3(vararg b: Triple<String, Boolean, () -> Unit>): List<Btn> {
            val n = b.size
            val inner = POP_W - 12
            return b.mapIndexed { i, (label, warn, run) ->
                val bx = x + 6 + i * (inner + GAP) / n
                Btn(label, intArrayOf(bx, by, (inner + GAP) / n - GAP, H), warn, run)
            }
        }
        val buttons = when (step) {
            0 -> row3(Triple("Edit", false) { amount = shownItems[name] ?: 0; step = 1 }, Triple("Remove", true) { step = 2 }, Triple("Cancel", false) { closeDrop() })
            1 -> {
                val ay = y + 6 + lines.size * 11
                val small = listOf(-10, -1, 1, 10).mapIndexed { i, v ->
                    val bw = 24
                    val bx = if (i < 2) x + 6 + i * (bw + GAP) else x + POP_W - 6 - (4 - i) * (bw + GAP) + GAP
                    Btn(if (v > 0) "+$v" else "$v", intArrayOf(bx, ay, bw, H), false) { amount = (amount + v).coerceAtLeast(0) }
                }
                small + row3(Triple("Save", false) { step = 3 }, Triple("Cancel", false) { closeDrop() })
            }
            2 -> row3(Triple("Yes, remove", true) { t.remove(name); closeDrop() }, Triple("Cancel", false) { closeDrop() })
            else -> row3(Triple("Yes, save", false) { t.set(name, amount); closeDrop() }, Triple("Back", false) { step = 1 })
        }
        return Popup(x, y, POP_W, h, lines, buttons)
    }

    private fun drawDrops(g: GuiGraphicsExtractor, s: AbstractContainerScreen<*>, mx: Int, my: Int) {
        val pop = popup(s)
        if (pop == null) {
            // the drop under the mouse lights up: it can be clicked
            dropAt(s, mx.toDouble(), my.toDouble())?.let { (_, _, r) -> g.fill(r[0] + 2, r[1], r[0] + r[2] - 2, r[1] + r[3], Colors.withAlpha(Theme.accent, 60)) }
            return
        }
        dropRow?.let { r -> g.fill(r[0] + 2, r[1], r[0] + r[2] - 2, r[1] + r[3], Colors.withAlpha(Theme.accent, 60)) }
        Draw.roundBordered(g, pop.x, pop.y, pop.w, pop.h, solid(), Theme.accent)
        var ty = pop.y + 6
        for ((t, c) in pop.lines) { Draw.text(g, t, pop.x + 6, ty, c); ty += 11 }
        if (step == 1) Draw.text(g, "$amount", pop.x + (pop.w - Draw.width("$amount")) / 2, ty + 3, Theme.TEXT)
        for (b in pop.buttons) button(g, b.rect, b.label, inRect(mx, my, b.rect[0], b.rect[1], b.rect[2], b.rect[3]), b.warn)
    }

    /** Where our panels and their buttons are in [s] (x, y, w, h): kept free of other mods' overlays (REI). */
    fun zones(s: AbstractContainerScreen<*>): List<IntArray> {
        val out = ArrayList<IntArray>()
        for (b in panels) area(s, b)?.let { (x, y, w) ->
            out += intArrayOf(x, y, w, H * 2 + GAP)
            SlayerHud.pieces(sample = false).firstOrNull { it.element === b.element }?.let { p ->
                val (ox, oy) = p.element.origin(p.w, p.h, s.width, s.height)
                out += intArrayOf(ox, oy, (p.w * p.element.scale).toInt(), (p.h * p.element.scale).toInt())
            }
        }
        if (s !is InventoryScreen) return out
        for (p in SlayerHud.pieces(sample = false)) {
            val e = p.element
            if ((e === HudLayout.helmet || e === HudLayout.helmetDrops) && HelmetPanel.shown(s)) continue
            if (e !== HudLayout.helmet && e !== HudLayout.helmetDrops && (!Slayer.active || e !== HudLayout.slayerPanel) && (!Slayer.profitShown || e !== HudLayout.slayerProfit)) continue
            val (ox, oy) = e.origin(p.w, p.h, s.width, s.height)
            out += intArrayOf(ox, oy, (p.w * e.scale).toInt(), (p.h * e.scale).toInt())
        }
        // The helmet tracker is composited above REI and takes its own input. Do not reserve space.
        popup(s)?.let { out += intArrayOf(it.x, it.y, it.w, it.h) }
        cz.kloron.addons.ui.Music.zone()?.let { out += it }
        profitArea(s)?.let { (x, y, w) -> out += intArrayOf(x, y, w, H) }
        slayerArea(s)?.let { (x, y, w) -> out += intArrayOf(x, y, w, H) }
        return out
    }

    @JvmStatic
    fun draw(g: GuiGraphicsExtractor, s: AbstractContainerScreen<*>, mouseX: Int, mouseY: Int) {
        if (s !is InventoryScreen) {
            if (!Dungeons.menuOpen) return
            SlayerHud.drawOnScreen(g, HudLayout.dungeon)
            Theme.useMenu()
            return drawPanels(g, s, mouseX, mouseY)
        }
        SlayerHud.drawOnScreen(g)
        Theme.useMenu()
        drawPanels(g, s, mouseX, mouseY)
        profitArea(s)?.let { (x, y, w) -> sessionTotal(g, x, y, w, Config.profitView.value, mouseX, mouseY) }
        slayerArea(s)?.let { (x, y, w) ->
            val w1 = (w - GAP) / 2
            button(g, intArrayOf(x, y, w1, H), pauseLabel(), inRect(mouseX, mouseY, x, y, w1, H), false)
            val rx = x + w1 + GAP
            button(g, intArrayOf(rx, y, w - w1 - GAP, H), resetLabel(), inRect(mouseX, mouseY, rx, y, w - w1 - GAP, H), System.currentTimeMillis() < armedUntil)
        }
        // its source list opens over the other buttons (with REI: after REI, see [drawHelmetAboveRei])
        if (!HelmetPanel.reiLoaded) HelmetPanel.draw(g, s, mouseX, mouseY)
        // last: the Edit / Remove menu of a clicked drop stays on top of the panels
        drawDrops(g, s, mouseX, mouseY)
    }

    /** Late controls stay clickable; if REI did not draw the panel underneath, render it here in full. */
    @JvmStatic
    fun drawHelmetAboveRei(g: GuiGraphicsExtractor, s: InventoryScreen, mouseX: Int, mouseY: Int) {
        val full = cz.kloron.addons.compat.TrackerReiPriority.allowLateTracker()
        if (!HelmetPanel.reiLoaded || !HelmetPanel.shown(s)) return
        g.nextStratum()
        Theme.useMenu()
        if (full) HelmetPanel.draw(g, s, mouseX, mouseY)
        else HelmetPanel.drawControlsAboveRei(g, s, mouseX, mouseY)
    }

    /** The mouse wheel over the profit panel in your inventory scrolls its drops. */
    @JvmStatic
    fun mouseScrolled(s: AbstractContainerScreen<*>, mx: Double, my: Double, dy: Double): Boolean {
        if (s !is InventoryScreen || !Slayer.profitShown || dy == 0.0) return false
        val p = SlayerHud.pieces(sample = false).firstOrNull { it.element === HudLayout.slayerProfit } ?: return false
        val e = p.element
        val (ox, oy) = e.origin(p.w, p.h, s.width, s.height)
        if (!inRect(mx, my, ox, oy, (p.w * e.scale).toInt(), (p.h * e.scale).toInt())) return false
        val max = Config.panelDrops.value
        val count = SlayerProfit.dropCount(SlayerProfit.shown)
        if (max == 0 || count <= max) return true
        SlayerProfit.scroll = (SlayerProfit.scroll - kotlin.math.sign(dy).toInt()).coerceIn(0, count - max)
        return true
    }

    @JvmStatic
    fun mouseClicked(s: AbstractContainerScreen<*>, mx: Double, my: Double): Boolean {
        // an open drop menu takes its own clicks first, even over the inventory; a click elsewhere closes it
        popup(s)?.let { pop ->
            pop.buttons.firstOrNull { inRect(mx, my, it.rect[0], it.rect[1], it.rect[2], it.rect[3]) }?.let {
                it.run()
                Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f))
                return true
            }
            if (inRect(mx, my, pop.x, pop.y, pop.w, pop.h)) return true
            closeDrop()
        }
        // where the buttons lie over the inventory (small windows), clicks stay with the inventory
        if (inRect(mx, my, s.leftPos, s.topPos, s.imageWidth, s.imageHeight)) return false
        dropAt(s, mx, my)?.let { (t, name, r) ->
            dropTracker = t; dropName = name; dropRow = r; step = 0; dropScreen = s
            Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f))
            return true
        }
        val now = System.currentTimeMillis()
        fun click(): Boolean {
            if (clickPanels(s, mx, my)) return true
            if (cz.kloron.addons.ui.Music.click(mx, my)) return true
            if (HelmetPanel.mouseClicked(s, mx, my)) return true
            profitArea(s)?.let { (x, y, w) ->
                if (inRect(mx, my, x, y, w, H)) { Config.profitView.set(if (mx < x + w / 2) 0 else 1); Config.save(); return true }
            }
            slayerArea(s)?.let { (x, y, w) ->
                val w1 = (w - GAP) / 2
                if (inRect(mx, my, x, y, w1, H)) { armedUntil = 0L; Slayer.togglePause(); return true }
                if (inRect(mx, my, x + w1 + GAP, y, w - w1 - GAP, H)) {
                    if (now < armedUntil) { armedUntil = 0L; Slayer.resetSession() } else armedUntil = now + 3000L
                    return true
                }
            }
            armedUntil = 0L
            return false
        }
        if (!click()) return false
        Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f))
        return true
    }
}

package cz.kloron.addons.slayer

import cz.kloron.addons.config.Config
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
 * can't wipe the session. They follow the panel wherever you put it in the HUD editor.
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
        if (s !is InventoryScreen) return null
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




    /** Where our panels and their buttons are in [s] (x, y, w, h): kept free of other mods' overlays (REI). */
    fun zones(s: InventoryScreen): List<IntArray> {
        val out = ArrayList<IntArray>()
        for (p in SlayerHud.pieces(sample = false)) {
            val e = p.element
            if ((e === HudLayout.helmet || e === HudLayout.helmetDrops) && HelmetPanel.shown(s)) continue
            if (e !== HudLayout.helmet && e !== HudLayout.helmetDrops && (!Slayer.active || e !== HudLayout.slayerPanel) && (!Slayer.profitShown || e !== HudLayout.slayerProfit)) continue
            val (ox, oy) = e.origin(p.w, p.h, s.width, s.height)
            out += intArrayOf(ox, oy, (p.w * e.scale).toInt(), (p.h * e.scale).toInt())
        }
        HelmetPanel.zone(s)?.let { out += it }
        profitArea(s)?.let { (x, y, w) -> out += intArrayOf(x, y, w, H) }
        slayerArea(s)?.let { (x, y, w) -> out += intArrayOf(x, y, w, H) }
        return out
    }

    @JvmStatic
    fun draw(g: GuiGraphicsExtractor, s: AbstractContainerScreen<*>, mouseX: Int, mouseY: Int) {
        if (s !is InventoryScreen) return
        SlayerHud.drawOnScreen(g)
        Theme.useMenu()
        profitArea(s)?.let { (x, y, w) -> sessionTotal(g, x, y, w, Config.profitView.value, mouseX, mouseY) }
        slayerArea(s)?.let { (x, y, w) ->
            val w1 = (w - GAP) / 2
            button(g, intArrayOf(x, y, w1, H), pauseLabel(), inRect(mouseX, mouseY, x, y, w1, H), false)
            val rx = x + w1 + GAP
            button(g, intArrayOf(rx, y, w - w1 - GAP, H), resetLabel(), inRect(mouseX, mouseY, rx, y, w - w1 - GAP, H), System.currentTimeMillis() < armedUntil)
        }
        // last: its source list opens over the other buttons (with REI: after REI, see [drawHelmetAboveRei])
        if (!HelmetPanel.reiLoaded) HelmetPanel.draw(g, s, mouseX, mouseY)
    }

    /** With REI: the helmet panel is drawn after REI's overlay, so REI's items and tooltips never cover it. */
    @JvmStatic
    fun drawHelmetAboveRei(g: GuiGraphicsExtractor, s: InventoryScreen, mouseX: Int, mouseY: Int) {
        if (!HelmetPanel.reiLoaded || !HelmetPanel.shown(s)) return
        g.nextStratum()
        Theme.useMenu()
        HelmetPanel.draw(g, s, mouseX, mouseY)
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
        // where the buttons lie over the inventory (small windows), clicks stay with the inventory
        if (inRect(mx, my, s.leftPos, s.topPos, s.imageWidth, s.imageHeight)) return false
        val now = System.currentTimeMillis()
        fun click(): Boolean {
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

package cz.kloron.addons.slayer

import cz.kloron.addons.config.Config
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

    private fun activeFor(s: AbstractContainerScreen<*>) =
        s is InventoryScreen && Config.slayers.value && Config.slayerHud.value && Slayer.active

    private fun pauseLabel() = if (Slayer.manuallyPaused) "Continue" else "Pause"
    private fun resetLabel() = if (System.currentTimeMillis() < armedUntil) "Click again" else "Reset"

    /** x, y, w, h of the pause button and of the reset button, or null when the panel isn't shown. */
    private fun boxes(s: AbstractContainerScreen<*>): Pair<IntArray, IntArray>? {
        val panel = SlayerHud.pieces(sample = false).firstOrNull { it.element === HudLayout.slayerPanel } ?: return null
        val e = HudLayout.slayerPanel
        val (ox, oy) = e.origin(panel.w, panel.h, s.width, s.height)
        val pw = (panel.w * e.scale).toInt()
        val ph = (panel.h * e.scale).toInt()
        val h = 14
        val gap = 3
        val w = maxOf(pw, Draw.width("Continue") + Draw.width("Click again") + 28 + gap)
        val w1 = (w - gap) / 2
        // under the panel, or above it when the panel sits at the bottom of the screen
        val y = if (oy + ph + 3 + h <= s.height) oy + ph + 3 else oy - h - 3
        return intArrayOf(ox, y, w1, h) to intArrayOf(ox + w1 + gap, y, w - w1 - gap, h)
    }

    private fun button(g: GuiGraphicsExtractor, b: IntArray, text: String, hover: Boolean, warn: Boolean) {
        val (x, y, w, h) = b
        Draw.roundBordered(g, x, y, w, h, Theme.PANEL, if (warn) 0xFFF87171.toInt() else if (hover) Theme.accent else Theme.SURFACE_BORDER)
        Draw.text(g, text, x + (w - Draw.width(text)) / 2, y + 3, if (warn) 0xFFF87171.toInt() else if (hover) Theme.TEXT else Theme.TEXT_DIM)
    }

    @JvmStatic
    fun draw(g: GuiGraphicsExtractor, s: AbstractContainerScreen<*>, mouseX: Int, mouseY: Int) {
        if (!activeFor(s)) return
        val (p, r) = boxes(s) ?: return
        Theme.useMenu()
        button(g, p, pauseLabel(), inRect(mouseX, mouseY, p[0], p[1], p[2], p[3]), false)
        button(g, r, resetLabel(), inRect(mouseX, mouseY, r[0], r[1], r[2], r[3]), System.currentTimeMillis() < armedUntil)
    }

    @JvmStatic
    fun mouseClicked(s: AbstractContainerScreen<*>, mx: Double, my: Double): Boolean {
        if (!activeFor(s)) return false
        val (p, r) = boxes(s) ?: return false
        // where the buttons lie over the inventory (small windows), clicks stay with the inventory
        if (inRect(mx, my, s.leftPos, s.topPos, s.imageWidth, s.imageHeight)) return false
        val now = System.currentTimeMillis()
        when {
            inRect(mx, my, p[0], p[1], p[2], p[3]) -> {
                armedUntil = 0L
                Slayer.togglePause()
            }
            inRect(mx, my, r[0], r[1], r[2], r[3]) -> {
                if (now < armedUntil) { armedUntil = 0L; Slayer.resetSession() } else armedUntil = now + 3000L
            }
            else -> { armedUntil = 0L; return false }
        }
        Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f))
        return true
    }

}

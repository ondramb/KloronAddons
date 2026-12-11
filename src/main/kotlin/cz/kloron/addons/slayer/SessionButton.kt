package cz.kloron.addons.slayer

import cz.kloron.addons.config.Config
import cz.kloron.addons.ui.Draw
import cz.kloron.addons.ui.Theme
import cz.kloron.addons.ui.inRect
import cz.kloron.addons.util.Hypixel
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.sounds.SoundEvents

/**
 * Two buttons under your inventory: "Pause session" / "Continue session" and "Reset session".
 * Reset asks again on the first click, so a stray click can't wipe the session.
 */
object SessionButton {
    private var armedUntil = 0L

    private fun activeFor(s: AbstractContainerScreen<*>) =
        s is InventoryScreen && Config.slayers.value && Config.slayerHud.value && Hypixel.inSkyblock

    private fun pauseLabel() = if (Slayer.manuallyPaused) "Continue session" else "Pause session"

    private fun label(): String {
        if (System.currentTimeMillis() < armedUntil) return "Click again to reset"
        val n = Slayer.sessionKillCount
        return "Reset session" + if (n > 0) " ($n ${if (n == 1) "boss" else "bosses"})" else ""
    }

    /** x, y, w, h of the pause button and then of the reset button. */
    private fun boxes(s: AbstractContainerScreen<*>): Pair<IntArray, IntArray> {
        val h = 14
        val w1 = Draw.width(pauseLabel()) + 14
        val w2 = Draw.width(label()) + 14
        val x = s.leftPos + (s.imageWidth - (w1 + 4 + w2)) / 2
        val y = s.topPos + s.imageHeight + 4
        return intArrayOf(x, y, w1, h) to intArrayOf(x + w1 + 4, y, w2, h)
    }

    private fun box(s: AbstractContainerScreen<*>) = boxes(s).second

    private fun button(g: GuiGraphicsExtractor, b: IntArray, text: String, hover: Boolean, warn: Boolean) {
        val (x, y, w, h) = b
        Draw.roundBordered(g, x, y, w, h, Theme.PANEL, if (warn) 0xFFF87171.toInt() else if (hover) Theme.accent else Theme.SURFACE_BORDER)
        Draw.text(g, text, x + 7, y + 3, if (warn) 0xFFF87171.toInt() else if (hover) Theme.TEXT else Theme.TEXT_DIM)
    }

    @JvmStatic
    fun draw(g: GuiGraphicsExtractor, s: AbstractContainerScreen<*>, mouseX: Int, mouseY: Int) {
        if (!activeFor(s)) return
        Theme.useMenu()
        val (p, r) = boxes(s)
        button(g, p, pauseLabel(), inRect(mouseX, mouseY, p[0], p[1], p[2], p[3]), false)
        button(g, r, label(), inRect(mouseX, mouseY, r[0], r[1], r[2], r[3]), System.currentTimeMillis() < armedUntil)
    }

    @JvmStatic
    fun mouseClicked(s: AbstractContainerScreen<*>, mx: Double, my: Double): Boolean {
        if (!activeFor(s)) return false
        val (p, r) = boxes(s)
        val now = System.currentTimeMillis()
        when {
            inRect(mx, my, p[0], p[1], p[2], p[3]) -> {
                armedUntil = 0L
                if (Slayer.manuallyPaused) Slayer.continueSession() else Slayer.pauseSession()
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

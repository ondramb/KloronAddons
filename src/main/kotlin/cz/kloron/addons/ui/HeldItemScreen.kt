package cz.kloron.addons.ui

import com.mojang.blaze3d.platform.InputConstants
import cz.kloron.addons.config.Config
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.HumanoidArm

/**
 * Held item editor (/ka helditem, or from the HUD editor): the game stays visible, drag anywhere to
 * move the item in your hand, scroll to make it bigger or smaller, right-click to reset.
 */
class HeldItemScreen(private val parent: Screen?) : Screen(Component.literal("Held item")) {
    companion object {
        fun open() {
            val mc = net.minecraft.client.Minecraft.getInstance()
            mc.gui.setScreen(HeldItemScreen(mc.gui.screen()))
        }
    }

    // drags move by fractions of a step: kept here so slow drags still add up
    private var x = Config.heldItemX.value.toDouble()
    private var y = Config.heldItemY.value.toDouble()

    override fun isPauseScreen() = false

    override fun onClose() {
        Config.save()
        minecraft.gui.setScreen(parent)
    }

    // no dimming or blur: you need to see the item itself
    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) {}

    override fun extractRenderState(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) {
        Theme.useMenu()
        val help = "Drag to move the item  ·  Scroll to resize  ·  Right-click to reset  ·  Esc when done"
        val values = "Size ${Config.heldItemSize.value}%   Sideways ${Config.heldItemX.value}   Up ${Config.heldItemY.value}"
        val w = maxOf(Draw.width(help), Draw.width(values)) + 16
        val bx = (width - w) / 2
        Draw.roundBordered(g, bx, 16, w, 28, Theme.PANEL, Theme.PANEL_BORDER)
        Draw.text(g, help, (width - Draw.width(help)) / 2, 20, Theme.TEXT_MUTED)
        Draw.text(g, values, (width - Draw.width(values)) / 2, 31, Theme.TEXT)
        val title = "Held item"
        Draw.text(g, title, (width - Draw.width(title)) / 2, 5, 0xFFFFFFFF.toInt(), true)
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            Config.heldItemSize.set(100); Config.heldItemX.set(0); Config.heldItemY.set(0)
            x = 0.0; y = 0.0
        }
        return true
    }

    override fun mouseDragged(event: MouseButtonEvent, dx: Double, dy: Double): Boolean {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseDragged(event, dx, dy)
        // "towards the middle" is to the left for a right hand: a drag to the right moves it right either way
        val rightHand = minecraft.options.mainHand().get() == HumanoidArm.RIGHT
        val k = 300.0 / width
        x = (x + (if (rightHand) -dx else dx) * k).coerceIn(-100.0, 100.0)
        y = (y - dy * k).coerceIn(-100.0, 100.0)
        Config.heldItemX.set(Math.round(x).toInt())
        Config.heldItemY.set(Math.round(y).toInt())
        return true
    }

    override fun mouseScrolled(mx: Double, my: Double, scrollX: Double, scrollY: Double): Boolean {
        Config.heldItemSize.set(Config.heldItemSize.value + if (scrollY > 0) 5 else -5)
        return true
    }
}

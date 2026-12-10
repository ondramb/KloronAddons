package cz.kloron.addons.storage

import cz.kloron.addons.ui.Theme
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/**
 * Shown for the few milliseconds between Hypixel closing one storage page and opening the next,
 * so the overlay does not blink and the mouse is not re-centred. It only draws; it sends nothing.
 */
class TransitionScreen : Screen(Component.literal("Storage")) {
    override fun isPauseScreen() = false
    override fun isInGameUi() = true

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) {
        graphics.fill(0, 0, width, height, Theme.backdrop())
    }

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) {
        StorageOverlay.view.render(graphics, null, width, height, mouseX, mouseY)
    }
}

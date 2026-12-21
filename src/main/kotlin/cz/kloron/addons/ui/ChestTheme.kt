package cz.kloron.addons.ui

import cz.kloron.addons.config.Config
import cz.kloron.addons.storage.StorageOverlay
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.locale.Language
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText

/**
 * "Themed chest menus": draws ordinary chest menus (every Hypixel menu is one) in the
 * KloronAddons theme. Only the background, slot squares and labels change; slots stay exactly
 * where vanilla put them, so clicking is untouched.
 */
object ChestTheme {
    @JvmStatic
    fun enabled(screen: ContainerScreen): Boolean = Config.themedMenus.value && StorageOverlay.activeFor(screen) == null

    private fun use() = if (Config.themedMenusSource.value == 0) Theme.useStorage() else Theme.useMenu()

    @JvmStatic
    fun drawBackground(g: GuiGraphicsExtractor, screen: ContainerScreen) {
        use()
        val x = screen.leftPos; val y = screen.topPos
        Draw.roundBordered(g, x, y, screen.imageWidth, screen.imageHeight, Theme.PANEL, Theme.PANEL_BORDER)
        val style = Config.storageSlotStyle.value
        for (slot in screen.menu.slots) {
            if (!slot.isActive) continue
            val sx = x + slot.x - 1; val sy = y + slot.y - 1
            when (style) {
                1 -> Draw.round(g, sx, sy, 18, 18, Theme.SLOT)
                2 -> Draw.roundBordered(g, sx, sy, 18, 18, 0, Theme.SLOT_BORDER)
                else -> {
                    g.fill(sx, sy, sx + 18, sy + 18, Theme.SLOT_BORDER)
                    g.fill(sx + 1, sy + 1, sx + 17, sy + 17, Theme.SLOT)
                }
            }
        }
    }

    /** Coordinates are relative to the menu (vanilla has already moved the drawing origin there). */
    @JvmStatic
    fun drawLabels(g: GuiGraphicsExtractor, font: Font, width: Int, title: Component, tx: Int, ty: Int, inventory: Component, ix: Int, iy: Int) {
        use()
        // vanilla lets a long title run out of the window
        val room = width - 2 * tx
        if (font.width(title) <= room) g.text(font, title, tx, ty, Theme.TEXT, false)
        else g.text(font, Language.getInstance().getVisualOrder(FormattedText.composite(font.substrByWidth(title, room - font.width("…")), Component.literal("…"))), tx, ty, Theme.TEXT, false)
        g.text(font, inventory, ix, iy, Theme.TEXT_MUTED, false)
    }
}

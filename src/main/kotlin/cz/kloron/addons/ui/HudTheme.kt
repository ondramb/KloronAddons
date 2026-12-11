package cz.kloron.addons.ui

import cz.kloron.addons.config.Config
import cz.kloron.addons.util.Hypixel
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component

/** Themed scoreboard and tooltips, short numbers. Only changes how things are drawn. */
object HudTheme {
    @JvmStatic
    fun themedScoreboard() = Config.themedScoreboard.value

    /** Replaces the two plain boxes of the sidebar: [title] = the header row. */
    @JvmStatic
    fun scoreboardBox(g: GuiGraphicsExtractor, x1: Int, y1: Int, x2: Int, y2: Int, title: Boolean) {
        Theme.useMenuForServerText()
        if (title) {
            g.fill(x1, y1, x2, y2, Colors.alpha(Theme.SURFACE, 0.92f))
            g.fill(x1, y2 - 1, x2, y2, Theme.accent)
        } else {
            g.fill(x1, y1, x2, y2, Colors.alpha(Theme.PANEL, 0.82f))
            g.fill(x1, y2 - 1, x2, y2, Theme.PANEL_BORDER)
        }
    }

    /** Tooltip background: returns true when the themed one was drawn instead of vanilla's. */
    @JvmStatic
    fun tooltip(g: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int): Boolean {
        if (!Config.themedTooltips.value) return false
        Theme.useMenuForServerText()
        Draw.roundBordered(g, x - 4, y - 4, w + 8, h + 8, Colors.withAlpha(Theme.PANEL, 0xF2), Theme.accent)
        return true
    }

    @JvmStatic
    fun scoreLine(line: Component): Component =
        if (Config.shortNumbers.value >= 1 && Hypixel.onHypixel) Texts.shortNumbers(line) else line

    fun tooltipLine(line: Component): Component =
        if (Config.shortNumbers.value >= 2 && Hypixel.onHypixel) Texts.shortNumbers(line) else line
}

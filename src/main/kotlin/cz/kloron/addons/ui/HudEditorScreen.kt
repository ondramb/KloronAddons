package cz.kloron.addons.ui

import com.mojang.blaze3d.platform.InputConstants
import cz.kloron.addons.config.Config
import cz.kloron.addons.slayer.SlayerHud
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * HUD editor (/ka hud): every KloronAddons HUD element is shown with example content.
 * Drag to move, scroll to resize, right-click to reset. Saved when the editor is closed.
 */
class HudEditorScreen(private val parent: Screen?) : Screen(Component.literal("KloronAddons HUD")) {
    companion object {
        private const val SNAP = 4

        /** Opens the editor; closing it returns to the screen that was open (e.g. the settings). */
        fun open() {
            val mc = net.minecraft.client.Minecraft.getInstance()
            mc.gui.setScreen(HudEditorScreen(mc.gui.screen()))
        }
    }

    private var dragging: HudLayout.Element? = null
    private var grabX = 0.0
    private var grabY = 0.0
    private var snapX = false
    private var snapY = false
    private var resetArmedUntil = 0L

    /** Element boxes on screen (scaled), topmost last. */
    private data class Box(val piece: SlayerHud.Piece, val x: Int, val y: Int, val w: Int, val h: Int)

    private fun boxes(): List<Box> = SlayerHud.pieces(sample = true).map { p ->
        val (x, y) = p.element.origin(p.w, p.h, width, height)
        Box(p, x, y, (p.w * p.element.scale).roundToInt(), (p.h * p.element.scale).roundToInt())
    }

    private fun boxAt(mx: Double, my: Double) =
        boxes().lastOrNull { mx >= it.x - 2 && mx < it.x + it.w + 2 && my >= it.y - 2 && my < it.y + it.h + 2 }

    private val BAR_Y = 16

    override fun isPauseScreen() = false

    override fun onClose() {
        Config.save()
        minecraft.gui.setScreen(parent)
    }

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) {
        graphics.fill(0, 0, width, height, 0x50000000)
    }

    override fun extractRenderState(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) {
        Theme.useMenu()
        val accent = Theme.accent

        // centre guides while a dragged element snaps to them
        if (dragging != null && snapX) g.fill(width / 2, 0, width / 2 + 1, height, Colors.alpha(accent, 0.6f))
        if (dragging != null && snapY) g.fill(0, height / 2, width, height / 2 + 1, Colors.alpha(accent, 0.6f))

        val hovered = if (dragging == null) boxAt(mouseX.toDouble(), mouseY.toDouble())?.piece?.element else dragging
        for (b in boxes()) {
            val e = b.piece.element
            val active = e == hovered
            g.fill(b.x - 2, b.y - 2, b.x + b.w + 2, b.y + b.h + 2, if (active) Colors.alpha(accent, 0.18f) else 0x30FFFFFF)
            outline(g, b.x - 2, b.y - 2, b.w + 4, b.h + 4, if (active) accent else 0x90FFFFFF.toInt())
            HudLayout.place(g, e, b.piece.w, b.piece.h) { b.piece.draw(g) }
            // name tag above the box (below it when there is no room)
            var label = if (e.scale != 1f) "${e.name}  ${(e.scale * 100).roundToInt()}%" else e.name
            if (e.opacity != 100) label += "  bg ${e.opacity}%"
            val ly = if (b.y - 14 >= 0) b.y - 13 else b.y + b.h + 4
            val lw = Draw.width(label) + 6
            val lx = b.x.coerceAtMost(width - lw)
            g.fill(lx, ly - 1, lx + lw, ly + 10, if (active) accent else 0xC0000000.toInt())
            Draw.text(g, label, lx + 3, ly + 1, if (active) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
        }

        // help bar at the bottom
        val help = "Drag to move  ·  Scroll to resize  ·  Shift+scroll: see-through  ·  Right-click to reset  ·  Esc"
        val resetLabel = if (System.currentTimeMillis() < resetArmedUntil) "Click again to reset all" else "Reset all"
        val barW = Draw.width(help) + Draw.width(resetLabel) + 34
        val bx = (width - barW) / 2
        // at the top, under the title: at the bottom it would cover the hotbar
        val by = BAR_Y
        Draw.roundBordered(g, bx, by, barW, 16, Theme.PANEL, Theme.PANEL_BORDER)
        Draw.text(g, help, bx + 8, by + 4, Theme.TEXT_MUTED)
        val rx = bx + barW - Draw.width(resetLabel) - 8
        val resetHover = mouseX >= rx - 4 && mouseX < bx + barW && mouseY >= by && mouseY < by + 16
        Draw.text(g, resetLabel, rx, by + 4, if (resetHover) accent else Theme.TEXT)
        // the item in your hand is no HUD element: its own editor, from the corner
        val held = heldButton()
        val heldHover = mouseX >= held[0] && mouseX < held[0] + held[2] && mouseY >= held[1] && mouseY < held[1] + 16
        Draw.roundBordered(g, held[0], held[1], held[2], 16, Theme.PANEL, if (heldHover) accent else Theme.PANEL_BORDER)
        Draw.text(g, HELD, held[0] + 8, held[1] + 4, if (heldHover) accent else Theme.TEXT)
        // drawn over the game world, so always white with a shadow (a dark theme text colour would vanish there)
        val title = "KloronAddons HUD"
        Draw.text(g, title, (width - Draw.width(title)) / 2, 5, 0xFFFFFFFF.toInt(), true)
    }

    private fun outline(g: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, c: Int) {
        g.fill(x, y, x + w, y + 1, c); g.fill(x, y + h - 1, x + w, y + h, c)
        g.fill(x, y + 1, x + 1, y + h - 1, c); g.fill(x + w - 1, y + 1, x + w, y + h - 1, c)
    }

    private val HELD = "Held item..."
    private fun heldButton() = intArrayOf(width - Draw.width(HELD) - 22, height - 22, Draw.width(HELD) + 16)

    private fun resetAllHit(mx: Double, my: Double): Boolean {
        val help = "Drag to move  ·  Scroll to resize  ·  Shift+scroll: see-through  ·  Right-click to reset  ·  Esc"
        val resetLabel = if (System.currentTimeMillis() < resetArmedUntil) "Click again to reset all" else "Reset all"
        val barW = Draw.width(help) + Draw.width(resetLabel) + 34
        val bx = (width - barW) / 2
        val rx = bx + barW - Draw.width(resetLabel) - 8
        return mx >= rx - 4 && mx < bx + barW && my >= BAR_Y && my < BAR_Y + 16
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        val mx = event.x(); val my = event.y()
        val held = heldButton()
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && mx >= held[0] && mx < held[0] + held[2] && my >= held[1] && my < held[1] + 16) {
            Config.save()
            minecraft.gui.setScreen(HeldItemScreen(this))
            return true
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && resetAllHit(mx, my)) {
            if (System.currentTimeMillis() < resetArmedUntil) {
                HudLayout.all.forEach { it.reset() }
                resetArmedUntil = 0
                Config.save()
            } else resetArmedUntil = System.currentTimeMillis() + 3000
            return true
        }
        val box = boxAt(mx, my) ?: return super.mouseClicked(event, doubleClick)
        when (event.button()) {
            InputConstants.MOUSE_BUTTON_LEFT -> {
                dragging = box.piece.element
                grabX = mx - box.x
                grabY = my - box.y
            }
            InputConstants.MOUSE_BUTTON_RIGHT -> { box.piece.element.reset(); Config.save() }
        }
        return true
    }

    override fun mouseDragged(event: MouseButtonEvent, dx: Double, dy: Double): Boolean {
        val e = dragging ?: return super.mouseDragged(event, dx, dy)
        val box = boxes().firstOrNull { it.piece.element == e } ?: return true
        val freeW = width - box.w
        val freeH = height - box.h
        var left = (event.x() - grabX).coerceIn(0.0, freeW.coerceAtLeast(0).toDouble())
        var top = (event.y() - grabY).coerceIn(0.0, freeH.coerceAtLeast(0).toDouble())
        // snap the element's centre to the screen's centre lines
        snapX = abs(left + box.w / 2.0 - width / 2.0) <= SNAP
        snapY = abs(top + box.h / 2.0 - height / 2.0) <= SNAP
        if (snapX) left = freeW / 2.0
        if (snapY) top = freeH / 2.0
        e.x = if (freeW > 0) (left / freeW).toFloat().coerceIn(0f, 1f) else 0.5f
        e.y = if (freeH > 0) (top / freeH).toFloat().coerceIn(0f, 1f) else 0.5f
        return true
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        if (dragging != null) {
            dragging = null; snapX = false; snapY = false
            Config.save()
            return true
        }
        return super.mouseReleased(event)
    }

    override fun mouseScrolled(x: Double, y: Double, scrollX: Double, scrollY: Double): Boolean {
        val e = (dragging ?: boxAt(x, y)?.piece?.element) ?: return false
        if (minecraft.hasShiftDown()) {
            e.opacity = (e.opacity + if (scrollY > 0) 10 else -10).coerceIn(0, 100)
            return true
        }
        val step = if (scrollY > 0) 0.1f else -0.1f
        e.scale = ((e.scale + step) * 10).roundToInt().div(10f).coerceIn(HudLayout.MIN_SCALE, HudLayout.MAX_SCALE)
        return true
    }
}

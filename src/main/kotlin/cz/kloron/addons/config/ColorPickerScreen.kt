package cz.kloron.addons.config

import com.mojang.blaze3d.platform.InputConstants
import cz.kloron.addons.ui.*
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

/** Any colour for a [Config.ColorOption]: saturation/brightness square, hue bar and a hex field. */
class ColorPickerScreen(private val parent: Screen?, private val option: Config.ColorOption) : Screen(Component.literal(option.name)) {
    private companion object {
        const val W = 196; const val H = 150; const val SQ = 100
    }

    private var hue = 0f; private var sat = 0f; private var bright = 1f
    private var dragging = 0 // 1 square, 2 hue bar
    private lateinit var hex: EditBox
    private var px = 0; private var py = 0
    private val sqX get() = px + 10
    private val sqY get() = py + 24
    private val barX get() = sqX + SQ + 6

    // exact as typed or saved; only dragging changes it through hue/saturation/brightness (that would round "7A00FF" to "7900FF")
    private var color = option.value or 0xFF000000.toInt()

    init { setHsv(color) }

    private fun setHsv(argb: Int) {
        val r = (argb shr 16 and 255) / 255f; val g = (argb shr 8 and 255) / 255f; val b = (argb and 255) / 255f
        val max = maxOf(r, g, b); val d = max - minOf(r, g, b)
        bright = max
        sat = if (max == 0f) 0f else d / max
        if (d > 0f) hue = when (max) {
            r -> ((g - b) / d / 6f + 1f) % 1f
            g -> ((b - r) / d + 2f) / 6f
            else -> ((r - g) / d + 4f) / 6f
        }
    }

    private fun hexText() = "%06X".format(color and 0xFFFFFF)

    override fun init() {
        px = (width - W) / 2; py = (height - H) / 2
        hex = EditBox(font, barX + 18, sqY + 57, 54, 14, Component.literal("Hex")).apply {
            setMaxLength(7)
            value = hexText()
            setResponder { s ->
                val h = s.removePrefix("#")
                if (h.matches(Regex("[0-9a-fA-F]{6}"))) { color = h.toInt(16) or 0xFF000000.toInt(); setHsv(color) }
            }
        }
        addRenderableWidget(hex)
        setInitialFocus(hex)
    }

    override fun isPauseScreen() = false
    override fun onClose() { minecraft.gui.setScreen(parent) }

    private fun okRect() = intArrayOf(barX + 18, py + H - 24, 54, 14)
    private fun cancelRect() = intArrayOf(barX + 18, py + H - 42, 54, 14)

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) {
        graphics.fill(0, 0, width, height, Theme.backdrop())
    }

    override fun extractRenderState(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) {
        Theme.useMenu()
        Draw.roundBordered(g, px - 1, py - 1, W + 2, H + 2, Theme.PANEL, Theme.PANEL_BORDER)
        Draw.text(g, option.name, px + 10, py + 9, Theme.TEXT)

        // square: saturation left to right, brightness top to bottom
        for (i in 0 until SQ) g.fillGradient(sqX + i, sqY, sqX + i + 1, sqY + SQ, Colors.hsv(hue, i / (SQ - 1f), 1f), 0xFF000000.toInt())
        val cx = sqX + (sat * (SQ - 1)).toInt(); val cy = sqY + ((1 - bright) * (SQ - 1)).toInt()
        g.fill(cx - 2, cy - 2, cx + 3, cy + 3, 0xFFFFFFFF.toInt()); g.fill(cx - 1, cy - 1, cx + 2, cy + 2, color)

        // hue bar
        for (i in 0 until SQ) g.fill(barX, sqY + i, barX + 10, sqY + i + 1, Colors.hsv(i / SQ.toFloat(), 1f, 1f))
        val hy = sqY + (hue * (SQ - 1)).toInt()
        g.fill(barX - 2, hy - 1, barX + 12, hy + 2, 0xFFFFFFFF.toInt())

        // new over current
        val vx = barX + 18
        Draw.text(g, "new", vx, sqY - 1, Theme.TEXT_MUTED)
        g.fill(vx, sqY + 9, vx + 54, sqY + 25, color)
        g.fill(vx, sqY + 25, vx + 54, sqY + 41, Colors.live(option.value) or 0xFF000000.toInt())
        Draw.text(g, "current", vx, sqY + 43, Theme.TEXT_MUTED)
        Draw.text(g, "#", vx - 6, sqY + 60, Theme.TEXT_MUTED)

        for ((r, label, main) in listOf(Triple(cancelRect(), "Cancel", false), Triple(okRect(), "OK", true))) {
            val hovered = inside(mouseX.toDouble(), mouseY.toDouble(), r)
            Draw.roundBordered(g, r[0], r[1], r[2], r[3], if (hovered) Theme.SURFACE_HOVER else Theme.SURFACE, if (main) Theme.accent else Theme.SURFACE_BORDER)
            Draw.centered(g, label, r[0] + r[2] / 2, r[1] + 3, Theme.TEXT)
        }
        super.extractRenderState(g, mouseX, mouseY, a)
    }

    private fun inside(mx: Double, my: Double, r: IntArray) = mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]

    private fun pick(mx: Double, my: Double) {
        val t = ((my - sqY) / (SQ - 1)).toFloat().coerceIn(0f, 1f)
        if (dragging == 1) { sat = ((mx - sqX) / (SQ - 1)).toFloat().coerceIn(0f, 1f); bright = 1 - t }
        if (dragging == 2) hue = t.coerceAtMost(0.999f)
        color = Colors.hsv(hue, sat, bright)
        hex.value = hexText()
    }

    private fun confirm() {
        option.set(color or 0xFF000000.toInt()); Config.save(); onClose()
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        val mx = event.x(); val my = event.y()
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            when {
                inside(mx, my, okRect()) -> { confirm(); return true }
                inside(mx, my, cancelRect()) -> { onClose(); return true }
                inside(mx, my, intArrayOf(sqX, sqY, SQ, SQ)) -> { dragging = 1; pick(mx, my); return true }
                inside(mx, my, intArrayOf(barX - 2, sqY, 14, SQ)) -> { dragging = 2; pick(mx, my); return true }
            }
        }
        return super.mouseClicked(event, doubleClick)
    }

    override fun mouseDragged(event: MouseButtonEvent, dx: Double, dy: Double): Boolean {
        if (dragging != 0) { pick(event.x(), event.y()); return true }
        return super.mouseDragged(event, dx, dy)
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        dragging = 0
        return super.mouseReleased(event)
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) { confirm(); return true }
        return super.keyPressed(event)
    }
}

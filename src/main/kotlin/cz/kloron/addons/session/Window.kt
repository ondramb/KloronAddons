package cz.kloron.addons.session

import com.mojang.blaze3d.platform.InputConstants
import cz.kloron.addons.ui.Draw
import cz.kloron.addons.ui.TextInput
import cz.kloron.addons.ui.Theme
import cz.kloron.addons.ui.inRect
import cz.kloron.addons.util.Prices
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents

/** Base of the sessions and goal windows: what is drawn as a button is a button, without a second layout for clicks. */
abstract class Window(title: String) : Screen(Component.literal(title)) {
    class Hit(val label: String, val x: Int, val y: Int, val w: Int, val h: Int, val run: () -> Unit)
    val hits = ArrayList<Hit>()
    private val fields = LinkedHashSet<TextInput>()
    protected var mx = 0; protected var my = 0
    protected var scroll = 0
    protected var maxScroll = 0
    /** Buttons outside of it are neither drawn as hovered nor clickable (a scrolled list). */
    private var clip = Int.MIN_VALUE..Int.MAX_VALUE

    protected open val pw get() = (width - 24).coerceAtMost(440)
    protected open val ph get() = (height - 24).coerceAtMost(330)
    protected val px get() = (width - pw) / 2
    protected open val py get() = (height - ph) / 2
    protected val left get() = px + 8
    protected val right get() = px + pw - 8
    protected val bottom get() = py + ph - 8

    abstract fun paint(g: GuiGraphicsExtractor)

    override fun isPauseScreen() = false
    override fun init() = Prices.ensure()
    override fun extractBackground(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) = g.fill(0, 0, width, height, Theme.backdrop())
    override fun extractRenderState(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) {
        super.extractRenderState(g, mouseX, mouseY, a)
        mx = mouseX; my = mouseY; hits.clear(); fields.clear()
        Theme.useMenu()
        Draw.roundBordered(g, px, py, pw, ph, Theme.PANEL, Theme.PANEL_BORDER)
        paint(g)
    }

    protected fun hit(label: String, x: Int, y: Int, w: Int, h: Int, run: () -> Unit): Boolean {
        val top = maxOf(y, clip.first); val end = minOf(y + h, clip.last)
        if (end <= top) return false
        hits += Hit(label, x, top, w, end - top, run)
        return inRect(mx, my, x, top, w, end - top)
    }

    /** Returns where the next one starts. */
    protected fun button(g: GuiGraphicsExtractor, label: String, x: Int, y: Int, on: Boolean = false, color: Int = 0, w: Int = Draw.width(label) + 10, run: () -> Unit): Int {
        val hover = hit(label, x, y, w, 15, run)
        Draw.roundBordered(g, x, y, w, 15, if (on || hover) Theme.SURFACE_HOVER else Theme.SURFACE, if (on) Theme.accent else Theme.SURFACE_BORDER)
        Draw.centered(g, Draw.ellipsize(label, w - 4), x + w / 2, y + 4, if (color != 0) color else if (on) Theme.TEXT else Theme.TEXT_DIM)
        return x + w + 3
    }

    /** Buttons in rows as wide as the window; returns the y under them. */
    protected fun choices(g: GuiGraphicsExtractor, y: Int, labels: List<String>, chosen: String?, start: Int = left, pick: (String) -> Unit): Int {
        var x = start; var cy = y
        for (l in labels) {
            val w = Draw.width(l) + 10
            if (x + w > right && x > start) { x = start; cy += 18 }
            x = button(g, l, x, cy, l == chosen) { pick(l) }
        }
        return cy + 19
    }

    /** Tabs: only text, the open one underlined. */
    protected fun tabs(g: GuiGraphicsExtractor, y: Int, labels: List<String>, chosen: String, pick: (String) -> Unit): Int {
        var x = left
        for (l in labels) {
            val w = Draw.width(l) + 12
            val hover = hit(l, x, y, w, 14) { pick(l) }
            Draw.centered(g, l, x + w / 2, y + 2, if (l == chosen) Theme.TEXT else if (hover) Theme.TEXT_DIM else Theme.TEXT_MUTED)
            g.fill(x, y + 13, x + w, y + 14, if (l == chosen) Theme.accent else Theme.SURFACE_BORDER)
            x += w
        }
        g.fill(x, y + 13, right, y + 14, Theme.SURFACE_BORDER)
        return y + 19
    }

    protected fun field(g: GuiGraphicsExtractor, label: String, input: TextInput, x: Int, y: Int, w: Int, hint: String = "") {
        fields += input
        Draw.text(g, label, x, y, Theme.TEXT_DIM)
        val hover = hit(label, x, y + 11, w, 16) { input.focused = true }
        Draw.roundBordered(g, x, y + 11, w, 16, Theme.FIELD, if (input.focused) Theme.accent else if (hover) Theme.TEXT_MUTED else Theme.SURFACE_BORDER)
        val caret = if (input.focused && System.currentTimeMillis() / 500 % 2 == 0L) "_" else ""
        if (input.value.isEmpty() && !input.focused) Draw.text(g, Draw.ellipsize(hint, w - 10), x + 5, y + 15, Theme.TEXT_MUTED)
        else {
            var t = input.value // the end of a long text is where you type
            while (t.isNotEmpty() && Draw.width(t) > w - 16) t = t.drop(1)
            Draw.text(g, t + caret, x + 5, y + 15, Theme.TEXT)
        }
    }

    /** Draws a list of [height] pixels between [top] and [end] at the scrolled place. */
    protected inline fun scrolled(g: GuiGraphicsExtractor, top: Int, end: Int, height: Int, body: (Int) -> Unit) {
        maxScroll = (height - (end - top)).coerceAtLeast(0)
        scroll = scroll.coerceIn(0, maxScroll)
        g.enableScissor(px + 1, top, px + pw - 1, end); clipTo(top, end)
        body(top - scroll)
        g.disableScissor(); clipTo(Int.MIN_VALUE, Int.MAX_VALUE)
        if (maxScroll > 0) {
            val h = end - top; val th = (h * h / height).coerceAtLeast(12)
            Draw.round(g, px + pw - 6, top + (h - th) * scroll / maxScroll, 3, th, Theme.TEXT_MUTED)
        }
    }
    @PublishedApi internal fun clipTo(a: Int, b: Int) { clip = a..b }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(event, doubleClick)
        for (f in fields) f.focused = false
        val h = hits.lastOrNull { inRect(event.x(), event.y(), it.x, it.y, it.w, it.h) } ?: return true
        minecraft.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f))
        h.run()
        return true
    }

    override fun mouseScrolled(x: Double, y: Double, scrollX: Double, scrollY: Double): Boolean {
        scroll = (scroll - (scrollY * 24).toInt()).coerceIn(0, maxScroll)
        return true
    }

    override fun charTyped(event: CharacterEvent): Boolean = fields.firstOrNull { it.focused }?.let { it.charTyped(event); typed(); true } ?: super.charTyped(event)
    override fun keyPressed(event: KeyEvent): Boolean {
        val f = fields.firstOrNull { it.focused }
        if (event.isEscape() && back()) return true
        if (f == null || event.isEscape()) return super.keyPressed(event)
        if (event.key() == InputConstants.KEY_TAB) { f.focused = false; fields.toList().let { it[(it.indexOf(f) + 1) % it.size].focused = true } }
        else if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) { f.focused = false; enter() }
        else { f.keyPressed(event); typed() }
        return true
    }
    /** Escape: true when it only went one step back inside the window. */
    protected open fun back() = false
    /** A text field changed / Enter was pressed in one. */
    protected open fun typed() {}
    protected open fun enter() {}
}

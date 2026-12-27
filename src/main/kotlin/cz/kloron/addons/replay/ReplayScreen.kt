package cz.kloron.addons.replay

import com.mojang.blaze3d.platform.InputConstants
import cz.kloron.addons.session.Window
import cz.kloron.addons.slayer.Slayer
import cz.kloron.addons.ui.Draw
import cz.kloron.addons.ui.Theme
import cz.kloron.addons.ui.inRect
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.world.phys.Vec3
import java.util.Locale

/** The controls of a [Replay]; the fight itself is drawn behind them, with its origin at [stage]. Closing goes back to [back]. */
class ReplayScreen(val clip: Clip, val stage: Vec3, private val back: Screen?) : Window("Boss replay") {
    val cast = Cast()
    /** Where the camera stays while you aren't on the recording (dead). */
    var lastEyes: Vec3 = clip.frames.firstNotNullOfOrNull { it.byId[clip.me] }?.pos?.add(0.0, 1.62, 0.0) ?: Vec3(8.0, 8.0, 8.0)
    private val world = net.minecraft.client.Minecraft.getInstance().level
    override val pw get() = (width - 16).coerceAtMost(520)
    override val ph get() = 66
    override val py get() = height - ph - 8

    private val end = clip.frames.size - 1
    private var time = 0f
    private var speed = 1f
    private var running = true
    private var lastNano = 0L
    private var scrubbing = false
    var view = Replay.View.FREE; private set
    var paths = true; private set
    var yaw = clip.frames[0].yaw + 35f; private set
    var pitch = 25f; private set
    var distance = 6.0; private set
    private val health = net.minecraft.client.Minecraft.getInstance().player?.health ?: 0f

    val frame get() = time.toInt().coerceIn(0, end)
    /** The tick being shown, the next one, and how far between them it is. */
    fun now() = Triple(clip.frames[frame], clip.frames[(frame + 1).coerceAtMost(end)], time - frame)

    override fun init() {}
    override fun extractBackground(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) {}

    override fun tick() {
        // the live world goes on behind it: back to it when something hits you or the next boss comes
        val p = minecraft.player
        if (p == null || p.level() !== world || p.health < health - p.maxHealth * 0.1f || Slayer.phase == Slayer.Phase.BOSS) minecraft.gui.setScreen(null)
    }
    override fun onClose() = minecraft.gui.setScreen(back)

    private fun advance() {
        val n = System.nanoTime()
        if (running && !scrubbing && lastNano != 0L) time += (n - lastNano) / 5e7f * speed
        lastNano = n
        if (time >= end) { time = end.toFloat(); running = false }
    }

    private fun play() { if (time >= end) time = 0f; running = !running }
    private fun jump(t: Float) { time = t.coerceIn(0f, end.toFloat()) }
    private fun xOf(f: Int) = left + (right - left) * f / end.coerceAtLeast(1)
    private fun scrub(x: Double) = jump(((x - left) / (right - left) * end).toFloat())

    override fun paint(g: GuiGraphicsExtractor) {
        advance()
        // names of the events, moved left when they would overlap: the drops at the end stay
        var free = right
        for (e in clip.events.asReversed()) {
            val w = Draw.width(e.name) + 8; val x = (xOf(e.at) - w / 2).coerceAtLeast(left).coerceAtMost(free - w)
            g.fill(xOf(e.at), py + 21, xOf(e.at) + 1, py + 26, Theme.TEXT)
            if (x < left) continue
            button(g, e.name, x, py + 5, w = w) { jump(e.at.toFloat()) }
            free = x - 2
        }
        val bar = py + 26
        g.fill(left, bar, right, bar + 7, Theme.FIELD)
        var i = 0
        while (i <= end) { // one stretch of the same attunement at a time
            var j = i; while (j <= end && clip.frames[j].color == clip.frames[i].color) j++
            clip.frames[i].color.takeIf { it != 0 }?.let { g.fill(xOf(i), bar, xOf(j.coerceAtMost(end)), bar + 7, it) }
            i = j
        }
        val at = left + ((right - left) * time / end).toInt()
        g.fill(at - 1, bar - 3, at + 1, bar + 10, 0xFF000000.toInt()); g.fill(at, bar - 3, at + 1, bar + 10, 0xFFFFFFFF.toInt())

        val y = py + 44
        var x = button(g, if (running) "Pause" else "Play", left, y, w = 38) { play() }
        val clock = String.format(Locale.ROOT, "%.1fs", time / 20)
        Draw.text(g, clock, x + 2, y + 4, Theme.TEXT_DIM); x += Draw.width("00.0s") + 8
        for (s in listOf(0.25f, 0.5f, 1f, 2f)) x = button(g, "${if (s < 1) s.toString() else s.toInt().toString()}x", x, y, speed == s) { speed = s }
        x += 6
        for (v in Replay.View.entries) x = button(g, v.label, x, y, view == v) { view = v }
        x += 6
        button(g, "Paths", x, y, paths) { paths = !paths }

        clip.events.lastOrNull { it.at <= time && time - it.at < 50 }?.let { e ->
            val w = Draw.width(e.text) + 14
            Draw.roundBordered(g, (width - w) / 2, py - 22, w, 16, Theme.PANEL, Theme.PANEL_BORDER)
            Draw.centered(g, e.text, width / 2, py - 18, Theme.TEXT)
        }
        val w = Draw.width(clip.title) + 14
        Draw.roundBordered(g, 8, 8, w, 16, Theme.PANEL, Theme.PANEL_BORDER)
        Draw.text(g, clip.title, 15, 12, Theme.TEXT)
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && inRect(event.x(), event.y(), left - 3, py + 23, right - left + 6, 14)) { scrubbing = true; scrub(event.x()); return true }
        return super.mouseClicked(event, doubleClick)
    }
    override fun mouseReleased(event: MouseButtonEvent): Boolean { scrubbing = false; return super.mouseReleased(event) }
    override fun mouseDragged(event: MouseButtonEvent, dx: Double, dy: Double): Boolean {
        if (scrubbing) scrub(event.x())
        else if (event.y() < py) { yaw += (dx * 0.6).toFloat(); pitch = (pitch + (dy * 0.6).toFloat()).coerceIn(-85f, 85f) }
        return true
    }
    override fun mouseScrolled(x: Double, y: Double, scrollX: Double, scrollY: Double): Boolean { distance = (distance - scrollY).coerceIn(2.0, 14.0); return true }

    override fun keyPressed(event: KeyEvent): Boolean {
        when (event.key()) {
            InputConstants.KEY_SPACE -> play()
            InputConstants.KEY_LEFT -> { running = false; jump(time - 1) }
            InputConstants.KEY_RIGHT -> { running = false; jump(time + 1) }
            else -> return super.keyPressed(event)
        }
        return true
    }
}

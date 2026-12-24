package cz.kloron.addons.ui

import cz.kloron.addons.config.Config
import cz.kloron.addons.ui.DyeDrop.ramp
import cz.kloron.addons.ui.DyeDrop.rnd
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.resources.Identifier
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import org.joml.Matrix3x2f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** /praytorng: a blue Star of David spins on your screen for 10 seconds, to Hava Nagila (a traditional tune) on note blocks. */
object Pray {
    private const val LENGTH = 10f
    private const val BLUE = 0xFF2F6BFF.toInt()
    private const val PALE = 0xFFBFD4FF.toInt()
    /** Ticks per eighth note: twice through the 4 bars takes 9.6 s. */
    private const val EIGHTH = 3
    private const val BEAT = EIGHTH * 2 / 20f

    class Note(val event: SoundEvent, val note: Int, val volume: Float)

    /** Tick to what plays on it. Notes are note block notes (0-24). */
    val score: Map<Int, List<Note>> = buildList {
        val root = 3
        // half steps above the root to length in eighths
        val tune = listOf(
            0 to 2, 0 to 3, 4 to 1, 1 to 1, 0 to 1,
            4 to 2, 4 to 3, 7 to 1, 5 to 1, 4 to 1,
            5 to 2, 5 to 3, 8 to 1, 7 to 1, 5 to 1,
            4 to 2, 1 to 1, 1 to 1, 0 to 4,
        )
        val chords = listOf(listOf(0, 4, 7), listOf(0, 4, 7), listOf(5, 8, 12), listOf(0, 4, 7))
        for (round in 0..1) {
            var at = round * 32
            for ((step, length) in tune) {
                add(at to Note(SoundEvents.NOTE_BLOCK_HARP.value(), root + step + 12 * round, 0.8f))
                add(at to Note(SoundEvents.NOTE_BLOCK_FLUTE.value(), root + step, 0.45f))
                at += length
            }
            for (bar in 0..3) for (beat in 0..3) {
                val on = round * 32 + bar * 8 + beat * 2
                val chord = chords[bar]
                add(on to Note(SoundEvents.NOTE_BLOCK_BASS.value(), root + chord[if (beat % 2 == 0) 0 else 2], 0.7f))
                add(on to Note(SoundEvents.NOTE_BLOCK_BASEDRUM.value(), 10, 0.35f))
                for (n in chord) add(on + 1 to Note(SoundEvents.NOTE_BLOCK_GUITAR.value(), root + n, 0.3f))
                add(on + 1 to Note(SoundEvents.NOTE_BLOCK_HAT.value(), 14, 0.25f))
            }
        }
        for (n in listOf(0, 4, 7, 12)) add(64 to Note(SoundEvents.NOTE_BLOCK_HARP.value(), root + n, 0.6f))
    }.groupBy({ it.first * EIGHTH }, { it.second })

    private var startedAt = 0L
    private var tick = -1

    fun start() {
        startedAt = System.currentTimeMillis()
        tick = 0
    }

    fun tick() {
        if (tick < 0) return
        for (n in score[tick].orEmpty()) Minecraft.getInstance().soundManager.play(DyeDrop.sound(n.event, 2f.pow((n.note - 12) / 12f), n.volume))
        if (++tick > score.keys.max()) tick = -1
    }

    fun init() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("kloronaddons", "pray")) { g, _ -> draw(g) }
    }

    /** 1 unit = the screen's height, the origin is the middle of the big star. */
    private fun draw(g: GuiGraphicsExtractor) {
        val t = (System.currentTimeMillis() - startedAt) / 1000f
        if (t >= LENGTH) return
        val h = g.guiHeight().toFloat()
        val calm = Config.reduceMotion.value
        val fade = min(ramp(t, 0f, 0.3f), 1 - ramp(t, LENGTH - 0.3f, LENGTH))
        val pose = g.pose()
        pose.pushMatrix()
        pose.translate(g.guiWidth() / 2f, h * 0.3f)
        pose.scale(h, h)
        DyeDrop.Mesh(Matrix3x2f(pose), ScreenRectangle(0, 0, g.guiWidth(), g.guiHeight())).apply {
            rays(if (calm) 0f else t * 0.35f, fade)
            if (!calm) rising(t, g.guiWidth() / h / 2, fade)
            // turns around its upright axis like a coin, one turn in 2 s, and swells a little on every beat
            val beat = if (calm) 0f else 1 - t % BEAT / BEAT
            star(0f, 0f, 0.16f * (1 + 0.07f * beat * beat), if (calm) 1f else cos(t * PI.toFloat()), Colors.alpha(BLUE, fade))
        }.submit(g)
        pose.popMatrix()
    }

    /** A soft glow and slowly turning light rays behind the star. */
    private fun DyeDrop.Mesh.rays(turn: Float, fade: Float) {
        val none = Colors.alpha(BLUE, 0f)
        fun wedge(from: Float, to: Float, r: Float, c: Int) =
            quad(0f, 0f, cos(from) * r, sin(from) * r, cos(to) * r, sin(to) * r, 0f, 0f, c, none, none, c)
        val step = 2 * PI.toFloat() / 24
        for (i in 0 until 24) wedge(i * step, (i + 1) * step, 0.26f, Colors.alpha(BLUE, 0.4f * fade))
        for (i in 0 until 12) wedge(turn + i * 2 * step, turn + (i * 2 + 0.8f) * step, if (i % 2 == 0) 0.48f else 0.36f, Colors.alpha(PALE, 0.4f * fade))
    }

    /** Small stars that rise and spin over the whole screen. */
    private fun DyeDrop.Mesh.rising(t: Float, half: Float, fade: Float) {
        for (i in 0 until 26) {
            val clock = t / (3f + 2f * rnd(i, 1)) + rnd(i, 2)
            val p = clock - clock.toInt()
            val seed = i * 31 + clock.toInt()
            val x = (rnd(seed, 3) * 2 - 1) * half + 0.02f * sin(t * 2 + i)
            val a = 0.7f * min(ramp(p, 0f, 0.15f), 1 - ramp(p, 0.6f, 1f)) * fade
            star(x, 0.75f - 1.1f * p, 0.014f + 0.018f * rnd(seed, 4), cos(t * (2 + 2 * rnd(i, 5)) + i), Colors.alpha(Colors.lerp(BLUE, PALE, rnd(seed, 6)), a))
        }
    }

    /** Two crossed triangles; [turn] is how much of its width you see, both sides look the same. */
    private fun DyeDrop.Mesh.star(cx: Float, cy: Float, r: Float, turn: Float, c: Int) {
        val wide = max(0.04f, abs(turn))
        for (up in listOf(-1f, 1f)) for (i in 0..2) {
            val a = i * 2.0944f; val b = a + 2.0944f
            fun x(angle: Float, k: Float) = cx + sin(angle) * r * k * wide
            fun y(angle: Float, k: Float) = cy + cos(angle) * r * k * up
            quad(x(a, 1f), y(a, 1f), x(b, 1f), y(b, 1f), x(b, 0.75f), y(b, 0.75f), x(a, 0.75f), y(a, 0.75f), c)
        }
    }

    fun check() {
        check(score.keys.max() / 20f < LENGTH)
        check(score.values.flatten().all { it.note in 0..24 })
    }
}

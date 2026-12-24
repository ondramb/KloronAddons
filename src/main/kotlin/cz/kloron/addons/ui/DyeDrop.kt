package cz.kloron.addons.ui

import com.mojang.blaze3d.vertex.VertexConsumer
import cz.kloron.addons.config.Config
import cz.kloron.addons.slayer.DoubleOrNothing
import cz.kloron.addons.util.Hypixel
import cz.kloron.addons.util.Hypixel.stripFormatting
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.state.gui.GuiElementRenderState
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.client.resources.sounds.SoundInstance
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import org.joml.Matrix3x2f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A big reveal when you drop a dye: a plate in the dye's colour turns white, bursts into the spinning dye with
 * a ring and shards, then "YOU FOUND" and its name. Only your own dyes. The jingle is
 * in tune and in time with the sound Hypixel plays itself (D, E, then F# major at 3.5 s).
 * It replaces an RNG drop's reveal, and has a second act too when Double or Nothing doubled or deleted the dye.
 */
object DyeDrop {
    private const val LENGTH = 6.7f
    /** When the plate bursts into the dye. */
    private const val BURST = 1.0f

    // "WOW! [MVP+] Player found a Necron Dye!" goes to the whole lobby, so the name decides whose it is
    private val wow = Regex("^WOW! (?:\\[[^]]+] )?(\\w+) found an? ((?:[A-Z]\\w* )+Dye)\\b.*$")

    private val jingle = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("kloronaddons", "dye_drop"))
    private var playing: SimpleSoundInstance? = null

    /** Hypixel's own dye sound, for the preview only: tick to pling notes (0-24). Three runs, each into a chord. */
    private val hypixel: Map<Int, List<Int>> = buildList {
        for (k in 0..11) { add(k to k); add(k to 12 + k); add(23 + k to 12 - k); add(23 + k to 24 - k) }
        for (k in 0..24) { add(47 + k to k); add(47 + k to 24 - k) }
        for (k in listOf(0, 3, 6)) { for (n in listOf(8, 12, 15)) add(13 + k to n); for (n in listOf(10, 14, 17)) add(36 + k to n) }
        for (k in listOf(0, 3, 5, 7, 11)) for (n in listOf(0, 4, 7, 16, 19, 24)) add(71 + k to n)
    }.groupBy({ it.first }, { it.second })
    private var previewTick = -1

    private var name = ""
    private var startedAt = 0L
    private var texture: Identifier? = null
    private var color = WHITE
    /** True when Double or Nothing doubled it, false when it deleted it. */
    private var helmet: Boolean? = null
    private var twisted = false
    /** What the helmet said about a dye whose own line isn't here yet: when, doubled, name. */
    private var said: Triple<Long, Boolean, String>? = null
    private val seconds get() = (System.currentTimeMillis() - startedAt) / 1000f
    private val length get() = if (helmet == null) LENGTH else RngDrop.TWIST_LENGTH

    /** Playing, or about to: chat and the mod's panels stay hidden. */
    val running get() = name.isNotEmpty() && seconds < length || said?.let { System.currentTimeMillis() - it.first < 1500L } == true

    fun stop() {
        playing?.let(Minecraft.getInstance().soundManager::stop)
        playing = null; name = ""; previewTick = -1
    }

    /** The dye in a chat line when [player] dropped it, else null. */
    fun dyeIn(text: String, player: String): String? {
        val (who, dye) = wow.matchEntire(text)?.destructured ?: return null
        return dye.takeIf { who == player && it != "Chocolate Dye" } // that one is sold in a shop
    }

    fun onChat(text: String) {
        if (!Config.dyeDrop.value || !Hypixel.inSkyblock) return
        val plain = text.stripFormatting().trim()
        val now = System.currentTimeMillis()
        DoubleOrNothing.parse(plain)?.let { (doubled, dye, _) ->
            if (dye == name && helmet == null && seconds < RngDrop.TWIST - 0.2f) helmet = doubled
            else if (dye.endsWith(" Dye")) said = Triple(now, doubled, dye)
            return
        }
        val dye = dyeIn(plain, Minecraft.getInstance().user.name) ?: return
        play(dye, said?.takeIf { it.third == dye && now - it.first < 3000L }?.second)
    }

    /** The animation the way it is on Hypixel, with the notes the server plays on a real drop. */
    fun preview(helmet: Boolean? = null) {
        play("Celadon Dye", helmet)
        previewTick = 0
    }

    fun tick() {
        if (name.isNotEmpty() && helmet != null && !twisted && seconds >= RngDrop.TWIST) {
            twisted = true
            jingle(RngDrop.Kind.NUCLEUS.let { if (helmet == true) it.doubled else it.deleted })
        }
        if (previewTick < 0) return
        for (note in hypixel[previewTick].orEmpty())
            Minecraft.getInstance().soundManager.play(sound(SoundEvents.NOTE_BLOCK_PLING.value(), 2f.pow((note - 12) / 12f), 0.5f))
        if (++previewTick > hypixel.keys.max()) previewTick = -1
    }

    /** Like forUI, but only the master volume counts: many players keep the "UI" sounds very low. */
    fun sound(event: SoundEvent, pitch: Float, volume: Float) = SimpleSoundInstance(
        event.location(), SoundSource.MASTER, volume, pitch, SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.NONE, 0.0, 0.0, 0.0, true
    )

    private fun jingle(event: SoundEvent) {
        val sounds = Minecraft.getInstance().soundManager
        playing?.let(sounds::stop)
        playing = if (Config.dyeDropVolume.value > 0) sound(event, 1f, Config.dyeDropVolume.value / 100f).also { sounds.play(it) } else null
    }

    private fun play(dye: String, doubled: Boolean?) {
        RngDrop.stop()
        previewTick = -1
        name = dye
        helmet = doubled
        twisted = false
        said = null
        startedAt = System.currentTimeMillis()
        texture = null
        color = WHITE
        jingle(jingle)
        val id = dye.uppercase().replace(' ', '_')
        val profile = VanillaItems.head("DYE_" + id.removeSuffix("_DYE")) ?: VanillaItems.head(id) ?: return
        Minecraft.getInstance().playerSkinRenderCache().lookup(profile).thenAcceptAsync({ info ->
            if (name != dye) return@thenAcceptAsync
            val skin = info.orElse(null)?.playerSkin()?.body()?.texturePath() ?: return@thenAcceptAsync
            texture = skin
            color = colorOf(skin)
        }, Minecraft.getInstance())
    }

    /** The dye's own colour: the middle of its front side, made bright enough to read. */
    private fun colorOf(skin: Identifier): Int {
        val image = (Minecraft.getInstance().textureManager.getTexture(skin) as? DynamicTexture)?.pixels ?: return WHITE
        var r = 0; var g = 0; var b = 0
        for (x in 10..13) for (y in 10..13) { val p = image.getPixel(x, y); r += p shr 16 and 255; g += p shr 8 and 255; b += p and 255 }
        val c = (0xFF shl 24) or (r / 16 shl 16) or (g / 16 shl 8) or (b / 16)
        val top = max(r, max(g, b)) / 16
        if (top < 40) return 0xFFB8B8C4.toInt() // black dyes
        val k = 225f / top
        fun ch(shift: Int) = ((c shr shift and 255) * k).toInt().coerceAtMost(255)
        return Colors.lerp((0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0), WHITE, 0.18f)
    }

    fun init() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("kloronaddons", "dye_drop")) { g, _ -> draw(g) }
    }

    // ---- drawing: 1 unit = the screen's height, x = 0 is the middle -----------------------------

    fun ramp(t: Float, from: Float, to: Float) = ((t - from) / (to - from)).coerceIn(0f, 1f)
    private fun smooth(t: Float, from: Float, to: Float) = ramp(t, from, to).let { it * it * (3 - 2 * it) }
    /** 0 to 1, a bit over, back to 1. */
    private fun pop(t: Float, from: Float, to: Float) = ramp(t, from, to).let { val u = it - 1; 1 + 2.7f * u * u * u + 1.7f * u * u }
    /** A fixed "random" number 0..1, so every frame draws the same shards. */
    fun rnd(i: Int, salt: Int): Float { val v = sin(i * 127.1 + salt * 311.7) * 43758.5453; return (v - kotlin.math.floor(v)).toFloat() }

    /** Free quads with a colour per corner; the vanilla helpers only draw upright rectangles. */
    class Mesh(val pose: Matrix3x2f, val screen: ScreenRectangle) : GuiElementRenderState {
        private val xy = ArrayList<Float>()
        private val colors = ArrayList<Int>()
        fun quad(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float, c0: Int, c1: Int = c0, c2: Int = c0, c3: Int = c0) {
            // back faces are culled: always wind the same way as vanilla's rectangles
            val area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0) + (x2 - x0) * (y3 - y0) - (x3 - x0) * (y2 - y0)
            if (area <= 0) { xy += listOf(x0, y0, x1, y1, x2, y2, x3, y3); colors += listOf(c0, c1, c2, c3) }
            else { xy += listOf(x0, y0, x3, y3, x2, y2, x1, y1); colors += listOf(c0, c3, c2, c1) }
        }
        fun triangle(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, c: Int) = quad(x0, y0, x1, y1, x2, y2, x2, y2, c)
        fun line(x0: Float, y0: Float, x1: Float, y1: Float, w: Float, c0: Int, c1: Int = c0) {
            val len = sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0)).coerceAtLeast(1e-5f)
            val nx = -(y1 - y0) / len * w / 2; val ny = (x1 - x0) / len * w / 2
            quad(x0 + nx, y0 + ny, x0 - nx, y0 - ny, x1 - nx, y1 - ny, x1 + nx, y1 + ny, c0, c0, c1, c1)
        }
        fun submit(g: GuiGraphicsExtractor) { if (colors.isNotEmpty()) g.guiRenderState.addGuiElement(this) }

        override fun buildVertices(out: VertexConsumer) {
            for (i in colors.indices) out.addVertexWith2DPose(pose, xy[i * 2], xy[i * 2 + 1]).setColor(colors[i])
        }
        override fun pipeline() = RenderPipelines.GUI
        override fun textureSetup(): TextureSetup = TextureSetup.noTexture()
        override fun scissorArea(): ScreenRectangle? = null
        override fun bounds() = screen
    }

    private fun draw(g: GuiGraphicsExtractor) {
        if (name.isEmpty()) return
        val t = seconds
        if (t >= length) return
        val twist = helmet?.takeIf { t >= RngDrop.TWIST }
        // the words make room for the second act
        val fade = 1 - (if (helmet == null) ramp(t, LENGTH - 0.2f, LENGTH) else ramp(t, RngDrop.TWIST, RngDrop.TWIST + 0.2f))
        val h = g.guiHeight().toFloat()
        val screen = ScreenRectangle(0, 0, g.guiWidth(), g.guiHeight())
        val pose = g.pose()
        pose.pushMatrix()
        pose.translate(g.guiWidth() / 2f, 0f)
        // once everything was read it shrinks towards the top, out of the way
        val zoom = if (helmet == null) 1 - 0.32f * smooth(t, 4.1f, 4.7f) else 1f
        pose.scale(h * zoom, h * zoom)
        fun mesh(build: Mesh.() -> Unit) = Mesh(Matrix3x2f(pose), screen).apply(build).submit(g)

        val pale = Colors.lerp(color, WHITE, 0.6f)
        val cy = 0.236f
        if (t < BURST) plate(t, cy, pale, ::mesh)
        else {
            val calm = Config.reduceMotion.value
            mesh { beams(t, cy, pale, fade) }
            word(g, t, cy, pale, fade)
            mesh { frame(0f, cy, 0.093f, 0.07f, pale, fade * ramp(t, BURST + 0.12f, BURST + 0.2f), 0.006f) }
            val size = 0.127f * (0.25f + 0.75f * pop(t, BURST, BURST + 0.22f))
            // spins fast out of the burst and comes to rest with a corner to the front
            val spin = 1 - ramp(t, BURST, BURST + 1.1f)
            if (twist == null) cube(g, cy, size, (PI / 4).toFloat() + (if (calm) 0f else 7f * spin * spin * spin), fade)
            mesh { sparkles(t, cy, fade) }
            band(t, fade, ::mesh)
            texts(g, t, fade)
            if (helmet == null) mesh { ornaments(t, pale, fade) }
            if (!calm) mesh { ring(t, cy, pale); shards(t, cy, pale) }
            if (twist != null) {
                val end = 1 - ramp(t, length - 0.45f, length)
                RngDrop.dyeTwist(g, name, twist, t, cy, color, end) { x, y, wide, tall, s, turn ->
                    pose.pushMatrix(); pose.translate(x, y); pose.scale(wide, max(0.01f, tall)); cube(g, 0f, s, turn, end); pose.popMatrix()
                }
            }
        }
        pose.popMatrix()
    }

    /** The swaying plate before the burst: grows, whitens, then a streak of light. */
    private fun plate(t: Float, cy: Float, pale: Int, mesh: (Mesh.() -> Unit) -> Unit) = mesh {
        val a = ramp(t, 0f, 0.12f)
        val white = smooth(t, 0.65f, 0.95f)
        val calm = if (Config.reduceMotion.value) 0f else 1f
        val half = 0.08f * (0.8f + 0.2f * a + 0.25f * white)
        val turn = 0.14f * sin(t * 8f) * calm
        val lean = 0.12f * sin(t * 5.5f + 1f) * calm
        val y = cy + 0.02f * (1 - a)
        fun p(sx: Float, sy: Float, s: Float): Pair<Float, Float> {
            // a little perspective: the side that turns away gets shorter
            val x0 = sx * s; val y0 = sy * s * (1 + lean * sx)
            return x0 * cos(turn) - y0 * sin(turn) to y + x0 * sin(turn) + y0 * cos(turn)
        }
        fun square(s: Float, top: Int, bottom: Int) {
            val (ax, ay) = p(-1f, -1f, s); val (bx, by) = p(-1f, 1f, s); val (cx, cy2) = p(1f, 1f, s); val (dx, dy) = p(1f, -1f, s)
            quad(ax, ay, bx, by, cx, cy2, dx, dy, top, bottom, bottom, top)
        }
        val dark = Colors.lerp(color, 0xFF101014.toInt(), 0.55f)
        square(half * 1.12f, Colors.alpha(Colors.lerp(pale, WHITE, white), a), Colors.alpha(Colors.lerp(pale, WHITE, white), a))
        val gap = Colors.alpha(Colors.lerp(dark, WHITE, white * 0.5f), a)
        square(half * 1.07f, gap, gap)
        square(half * 0.97f, Colors.alpha(Colors.lerp(Colors.lerp(color, dark, 0.35f), WHITE, white), a), Colors.alpha(Colors.lerp(Colors.lerp(color, WHITE, 0.25f), WHITE, white), a))
        // a glint, like on glass
        if (white < 1f) for ((from, to) in listOf(0.45f to 0.8f, 0.7f to 0.85f)) {
            val (ax, ay) = p(from, 0.85f, half); val (bx, by) = p(0.85f, 0.85f - (to - from) * 1.2f, half)
            line(ax, ay, bx, by, 0.003f, Colors.alpha(WHITE, 0.7f * a * (1 - white)))
        }
        val streak = smooth(t, 0.85f, BURST)
        if (streak > 0f) {
            val c = Colors.alpha(WHITE, streak); val end = Colors.alpha(WHITE, 0f)
            line(0f, cy, -0.32f * streak, cy, 0.018f, c, end); line(0f, cy, 0.32f * streak, cy, 0.018f, c, end)
        }
    }

    private fun Mesh.frame(x: Float, y: Float, half: Float, turn: Float, c: Int, a: Float, w: Float) {
        val col = Colors.alpha(c, a)
        val pts = listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f).map { (sx, sy) -> x + half * (sx * cos(turn) - sy * sin(turn)) to y + half * (sx * sin(turn) + sy * cos(turn)) }
        for (i in 0..3) { val (ax, ay) = pts[i]; val (bx, by) = pts[(i + 1) % 4]; line(ax, ay, bx, by, w, col) }
    }

    /** Light rays that fan out upwards from behind the dye. */
    private fun Mesh.beams(t: Float, cy: Float, pale: Int, fade: Float) {
        val a = 0.6f * ramp(t, 1.25f, 1.6f) * (1 - ramp(t, 2.9f, 3.5f)) * fade
        if (a <= 0f) return
        for (i in 0 until 7) {
            val angle = (i - 3) * 0.17f + 0.03f * sin(t * 1.5f + i)
            val len = 0.24f + 0.05f * rnd(i, 1)
            val dx = sin(angle); val dy = -cos(angle)
            val near = 0.006f; val far = 0.014f + 0.01f * rnd(i, 2)
            val x0 = dx * 0.05f; val y0 = cy + dy * 0.05f; val x1 = dx * len; val y1 = cy + dy * len
            val from = Colors.alpha(Colors.lerp(color, pale, 0.5f), a); val to = Colors.alpha(color, 0f)
            quad(x0 - near, y0, x1 - far, y1, x1 + far, y1, x0 + near, y0, from, to, to, from)
        }
    }

    /** The dye's first words, huge and see-through, drifting behind it. */
    private fun word(g: GuiGraphicsExtractor, t: Float, cy: Float, pale: Int, fade: Float) {
        val a = 0.75f * ramp(t, 2.35f, 2.7f) * (1 - ramp(t, 4.6f, 4.95f)) * fade
        val drift = if (Config.reduceMotion.value) 0f else (t - 3.6f) * 0.083f
        centered(g, Component.literal(name.removeSuffix(" Dye").uppercase()).withStyle(ChatFormatting.BOLD), drift, cy, 0.0175f, pale, a, false)
    }

    private fun band(t: Float, fade: Float, mesh: (Mesh.() -> Unit) -> Unit) = mesh {
        val a = 0.6f * ramp(t, 1.65f, 1.85f) * fade
        val c = Colors.alpha(0xFF000000.toInt(), a); val none = Colors.alpha(0xFF000000.toInt(), 0f)
        for (side in listOf(-1f, 1f)) {
            quad(0f, 0.33f, 0f, 0.475f, side * 0.3f, 0.475f, side * 0.3f, 0.33f, c)
            quad(side * 0.3f, 0.33f, side * 0.3f, 0.475f, side * 0.6f, 0.475f, side * 0.6f, 0.33f, c, c, none, none)
        }
    }

    private fun texts(g: GuiGraphicsExtractor, t: Float, fade: Float) {
        centered(g, Component.literal("YOU FOUND"), 0f, 0.373f, 0.0057f * (1.2f - 0.2f * smooth(t, 1.68f, 1.88f)), WHITE, ramp(t, 1.65f, 1.78f) * fade, true)
        val big = 1 + 0.16f * smooth(t, 1.8f, 1.92f) * (1 - smooth(t, 1.98f, 2.08f))
        centered(g, title(), 0f, 0.431f, 0.0067f * big, color, ramp(t, 1.8f, 1.9f) * fade, true)
    }

    private fun title() = Component.literal(name.uppercase()).withStyle(ChatFormatting.BOLD)

    private fun centered(g: GuiGraphicsExtractor, text: Component, x: Float, y: Float, scale: Float, c: Int, a: Float, shadow: Boolean) {
        if (a < 0.02f) return
        val font = Minecraft.getInstance().font
        val pose = g.pose()
        pose.pushMatrix()
        pose.translate(x, y)
        pose.scale(scale, scale)
        pose.translate(-font.width(text) / 2f, -3.5f)
        g.text(font, text, 0, 0, Colors.alpha(c, a), shadow)
        pose.popMatrix()
    }

    /** Spikes that slide in from both sides when it shrinks. */
    private fun Mesh.ornaments(t: Float, pale: Int, fade: Float) {
        val inn = smooth(t, 4.25f, 4.75f)
        val a = inn * fade
        if (a <= 0f) return
        // long names push them outwards
        val tip = max(0.312f, Minecraft.getInstance().font.width(title()) * 0.0067f / 2 + 0.03f) + 0.3f * (1 - inn)
        val light = Colors.alpha(Colors.lerp(pale, WHITE, 0.4f), a); val edge = Colors.alpha(color, a); val none = Colors.alpha(color, 0f)
        for (s in listOf(-1f, 1f)) {
            // the bar and its barb
            quad(s * (tip + 0.06f), 0.321f, s * (tip + 0.06f), 0.341f, s * (tip + 0.4f), 0.341f, s * (tip + 0.4f), 0.321f, edge, edge, none, none)
            quad(s * (tip + 0.06f), 0.325f, s * (tip + 0.06f), 0.337f, s * (tip + 0.4f), 0.337f, s * (tip + 0.4f), 0.325f, light, light, none, none)
            triangle(s * tip, 0.292f, s * (tip + 0.065f), 0.318f, s * (tip + 0.045f), 0.343f, edge)
            triangle(s * (tip + 0.012f), 0.300f, s * (tip + 0.062f), 0.321f, s * (tip + 0.047f), 0.338f, light)
            // two slashes under it
            for ((off, len) in listOf(0.02f to 1f, 0.065f to 0.72f)) {
                val x0 = s * (tip + off + 0.09f); val x1 = s * (tip + off + 0.09f - 0.085f * len); val y1 = 0.385f + 0.105f * len
                quad(x0, 0.385f, x1, y1, x1 + s * 0.028f, y1, x0 + s * 0.036f, 0.385f, edge)
                quad(x0 + s * 0.006f, 0.388f, x1 + s * 0.006f, y1 - 0.003f, x1 + s * 0.021f, y1 - 0.003f, x0 + s * 0.028f, 0.388f, light)
            }
            val x = s * (tip + 0.035f)
            triangle(x, 0.392f, x + s * 0.013f, 0.412f, x + s * 0.002f, 0.424f, Colors.alpha(WHITE, a))
        }
    }

    private fun Mesh.ring(t: Float, cy: Float, pale: Int) {
        val p = ramp(t, BURST, BURST + 0.32f)
        if (p >= 1f) return
        val mid = 0.03f + 0.95f * p * p.let { 0.4f + 0.6f * it }
        val w = 0.045f + 0.05f * p
        val a = 1 - smooth(p, 0.6f, 1f)
        val core = Colors.alpha(Colors.lerp(pale, WHITE, 0.7f), a); val none = Colors.alpha(pale, 0f)
        val n = 64
        for (i in 0 until n) {
            val a0 = (2 * PI * i / n).toFloat(); val a1 = (2 * PI * (i + 1) / n).toFloat()
            fun part(r0: Float, r1: Float, c0: Int, c1: Int) = quad(cos(a0) * r0, cy + sin(a0) * r0, cos(a0) * r1, cy + sin(a0) * r1, cos(a1) * r1, cy + sin(a1) * r1, cos(a1) * r0, cy + sin(a1) * r0, c0, c1, c1, c0)
            val inner = max(0f, mid - w); val solid = max(0f, mid - w * 0.45f)
            part(inner, solid, none, core); part(solid, mid + w * 0.45f, core, core); part(mid + w * 0.45f, mid + w, core, none)
        }
    }

    /** Triangles that fly out of the burst, tumble and fall. */
    private fun Mesh.shards(t: Float, cy: Float, pale: Int) {
        val s = t - BURST - 0.05f
        if (s <= 0f || s > 1.5f) return
        for (i in 0 until 90) {
            val life = 0.6f + 0.9f * rnd(i, 1)
            if (s > life) continue
            val angle = rnd(i, 2) * 2 * PI.toFloat()
            val reach = (0.15f + 0.95f * rnd(i, 3)) * (1 - (1 - min(1f, s / 0.5f)).let { it * it * it })
            val x = cos(angle) * reach * 1.25f
            val y = cy + sin(angle) * reach * 0.8f + 0.22f * s * s
            val r = (0.013f + 0.021f * rnd(i, 4)) * (1 - ramp(s, life - 0.35f, life))
            val turn = rnd(i, 5) * 6f + s * (rnd(i, 6) - 0.5f) * 12f
            // flips over as it falls: its width swings
            val flat = 0.35f + 0.65f * abs(cos(s * 7f * rnd(i, 7) + i))
            fun px(k: Int) = x + r * flat * cos(turn + k * 2.094f)
            fun py(k: Int) = y + r * sin(turn + k * 2.094f)
            triangle(px(0), py(0), px(1), py(1), px(2), py(2), Colors.lerp(pale, WHITE, rnd(i, 8)))
        }
    }

    /** Small stars that twinkle around the dye. */
    private fun Mesh.sparkles(t: Float, cy: Float, fade: Float) {
        if (t < 1.4f) return
        for (i in 0 until 9) {
            val clock = t / 0.9f + rnd(i, 1)
            val round = clock.toInt(); val p = clock - round
            val seed = i * 31 + round
            val angle = rnd(seed, 2) * 2 * PI.toFloat(); val dist = 0.11f + 0.06f * rnd(seed, 3)
            val x = cos(angle) * dist; val y = cy + sin(angle) * dist
            val r = 0.009f * sin(p * PI.toFloat()) * (0.4f + 0.6f * rnd(seed, 4))
            val c = Colors.alpha(WHITE, fade * ramp(t, 1.4f, 1.8f))
            val turn = rnd(seed, 5)
            for (k in 0..1) { val b = turn + k * PI.toFloat() / 2; line(x - cos(b) * r, y - sin(b) * r, x + cos(b) * r, y + sin(b) * r, 0.002f, c) }
        }
    }

    /**
     * The dye's head block turned by [yaw]. Seen without perspective every side is a slanted rectangle, so the
     * skin's 8x8 sides can be drawn as they are.
     */
    private fun cube(g: GuiGraphicsExtractor, cy: Float, size: Float, yaw: Float, fade: Float) {
        val skin = texture ?: return
        val tilt = 0.52f
        // a point of the cube (x right, y down, z to you) on the screen
        fun sx(x: Float, z: Float) = x * cos(yaw) + z * sin(yaw)
        fun depth(x: Float, z: Float) = z * cos(yaw) - x * sin(yaw)
        fun sy(x: Float, y: Float, z: Float) = y * cos(tilt) + depth(x, z) * sin(tilt)
        for (layer in 0..1) {
            val s = size / 2 * (if (layer == 0) 1f else 1.0625f)
            // corner, direction of the texture's x and y, place on the skin
            fun side(o: FloatArray, u: FloatArray, v: FloatArray, tu: Int, tv: Int, light: Float) {
                val m = Matrix3x2f(
                    sx(u[0], u[2]) * s / 4, sy(u[0], u[1], u[2]) * s / 4, sx(v[0], v[2]) * s / 4, sy(v[0], v[1], v[2]) * s / 4,
                    sx(o[0], o[2]) * s, cy + sy(o[0], o[1], o[2]) * s,
                )
                if (m.determinant() <= 1e-9f) return // turned away
                val pose = g.pose()
                pose.pushMatrix()
                pose.mul(m)
                val l = (light * 255).toInt()
                g.blit(RenderPipelines.GUI_TEXTURED, skin, 0, 0, tu + layer * 32f, tv.toFloat(), 8, 8, 64, 64, Colors.withAlpha((l shl 16) or (l shl 8) or l, (fade * 255).toInt()))
                pose.popMatrix()
            }
            // lit from the left, like items in the inventory
            fun lit(nx: Float, nz: Float) = 0.78f - 0.14f * sx(nx, nz)
            side(floatArrayOf(-1f, -1f, 1f), floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 1f, 0f), 8, 8, lit(0f, 1f))
            side(floatArrayOf(1f, -1f, 1f), floatArrayOf(0f, 0f, -1f), floatArrayOf(0f, 1f, 0f), 16, 8, lit(1f, 0f))
            side(floatArrayOf(1f, -1f, -1f), floatArrayOf(-1f, 0f, 0f), floatArrayOf(0f, 1f, 0f), 24, 8, lit(0f, -1f))
            side(floatArrayOf(-1f, -1f, -1f), floatArrayOf(0f, 0f, 1f), floatArrayOf(0f, 1f, 0f), 0, 8, lit(-1f, 0f))
            side(floatArrayOf(-1f, -1f, -1f), floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 0f, 1f), 8, 0, 1f)
        }
    }

    private const val WHITE = -1

    fun check() {
        check(dyeIn("WOW! [MVP+] Kloron found a Necron Dye!", "Kloron") == "Necron Dye")
        check(dyeIn("WOW! Kloron found an Emerald Dye #12!", "Kloron") == "Emerald Dye")
        check(dyeIn("WOW! [MVP+] Other found a Holly Dye!", "Kloron") == null)
        check(dyeIn("WOW! Kloron found a Wild Strawberry Dye!", "Kloron") == "Wild Strawberry Dye")
        for (no in listOf("WOW! [MVP+] Kloron found a Chocolate Dye!", "You bought Chocolate Dye!", "RARE DROP! Necron Dye", "Guild > [VIP] Kloron: WOW! Kloron found a Necron Dye!")) check(dyeIn(no, "Kloron") == null) { no }
    }
}

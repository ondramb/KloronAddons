package cz.kloron.addons.ui

import cz.kloron.addons.config.Config
import cz.kloron.addons.drops.DropLog
import cz.kloron.addons.dungeon.Dungeons
import cz.kloron.addons.slayer.DoubleOrNothing
import cz.kloron.addons.slayer.Slayer
import cz.kloron.addons.ui.DyeDrop.ramp
import cz.kloron.addons.ui.DyeDrop.rnd
import cz.kloron.addons.util.Hypixel
import cz.kloron.addons.util.Hypixel.stripFormatting
import cz.kloron.addons.util.Prices
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import org.joml.Matrix3x2f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * A reveal for drops worth a lot, with a look and a jingle per part of the game: a beam and a rune circle for dungeon
 * chests, the slain boss' head for slayers, a ride in a mine cart for corpses, the five crystals circling a core for the nucleus. Chat and the
 * mod's panels hide meanwhile, so nothing tells you the drop first. The jingles are timed to the drawing below.
 * When the Double or Nothing helmet doubled or deleted the drop, a second act shows it.
 */
object RngDrop {
    private const val LENGTH = 6.5f
    private const val WHITE = -1
    private const val BLACK = 0xFF000000.toInt()
    private const val PURPLE = 0xFFB044FF.toInt()
    private const val VIOLET = 0xFF5A189A.toInt()
    private const val GOLD = 0xFFFFC02E.toInt()
    private const val TAU = (2 * PI).toFloat()

    private fun ease(t: Float, a: Float, b: Float) = ramp(t, a, b).let { it * it * (3 - 2 * it) }
    private fun out(t: Float, a: Float, b: Float) = 1 - (1 - ramp(t, a, b)).pow(3)
    private fun pop(t: Float, a: Float, b: Float) = ramp(t, a, b).let { val u = it - 1; 1 + 2.7f * u * u * u + 1.7f * u * u }
    private fun al(c: Int, a: Float) = Colors.alpha(c, a.coerceIn(0f, 1f))

    private class Canvas(val g: GuiGraphicsExtractor) {
        /** [scale] or less, so long names stay on the screen. */
        fun fit(s: String, scale: Float) = min(scale, half * 1.85f / Minecraft.getInstance().font.width(Component.literal(s).withStyle(ChatFormatting.BOLD)).coerceAtLeast(1))
        val half = g.guiWidth() / g.guiHeight().toFloat() / 2
        fun mesh(build: DyeDrop.Mesh.() -> Unit) = DyeDrop.Mesh(Matrix3x2f(g.pose()), ScreenRectangle(0, 0, g.guiWidth(), g.guiHeight())).apply(build).submit(g)
        fun dim(a: Float) = mesh { quad(-half, 0f, -half, 1f, half, 1f, half, 0f, al(BLACK, a)) }
        fun flash(c: Int, a: Float) { if (a > 0.01f && !Config.reduceMotion.value) mesh { quad(-half, 0f, -half, 1f, half, 1f, half, 0f, al(c, a)) } }
        fun text(s: String, x: Float, y: Float, scale: Float, c: Int, a: Float, bold: Boolean = true) {
            if (a < 0.03f) return
            val f = Minecraft.getInstance().font; val comp = Component.literal(s).also { if (bold) it.withStyle(ChatFormatting.BOLD) }
            val p = g.pose(); p.pushMatrix(); p.translate(x, y); p.scale(scale, scale); p.translate(-f.width(comp) / 2f, -4f)
            g.text(f, comp, 0, 0, al(c, a), true); p.popMatrix()
        }
        /** Every letter on its own: [at] gives its (dx, dy, scale, alpha). */
        fun letters(s: String, y: Float, scale: Float, c: Int, space: Float = 0f, at: (Int) -> FloatArray) {
            val f = Minecraft.getInstance().font
            fun w(ch: Char) = f.width(Component.literal(ch.toString()).withStyle(ChatFormatting.BOLD)) * scale + space
            var x = -s.sumOf { w(it).toDouble() }.toFloat() / 2
            s.forEachIndexed { i, ch -> val (dx, dy, k, a) = at(i); text(ch.toString(), x + w(ch) / 2 + dx, y + dy, scale * k, c, a); x += w(ch) }
        }
    }

    private fun DyeDrop.Mesh.disc(x: Float, y: Float, rx: Float, ry: Float, inner: Int, outer: Int, n: Int = 48) {
        for (i in 0 until n) { val a = i * TAU / n; val b = (i + 1) * TAU / n; quad(x, y, x + cos(a) * rx, y + sin(a) * ry, x + cos(b) * rx, y + sin(b) * ry, x, y, inner, outer, outer, inner) }
    }
    private fun DyeDrop.Mesh.ring(x: Float, y: Float, rx: Float, ry: Float, w: Float, c: Int, from: Float = 0f, to: Float = TAU, n: Int = 64) {
        val none = al(c, 0f); val top = c
        for (i in 0 until n) {
            val a = from + (to - from) * i / n; val b = from + (to - from) * (i + 1) / n
            fun px(t: Float, k: Float) = x + cos(t) * (rx + k)
            fun py(t: Float, k: Float) = y + sin(t) * (ry + k * ry / rx)
            quad(px(a, -w), py(a, -w), px(a, 0f), py(a, 0f), px(b, 0f), py(b, 0f), px(b, -w), py(b, -w), none, top, top, none)
            quad(px(a, 0f), py(a, 0f), px(a, w), py(a, w), px(b, w), py(b, w), px(b, 0f), py(b, 0f), top, none, none, top)
        }
    }
    private fun DyeDrop.Mesh.rays(x: Float, y: Float, r: Float, turn: Float, c: Int, n: Int = 14) {
        val none = al(c, 0f)
        for (i in 0 until n) { val a = turn + i * TAU / n; val b = a + TAU / n * 0.45f; val k = r * (0.7f + 0.3f * rnd(i, 3)); quad(x, y, x + cos(a) * k, y + sin(a) * k, x + cos(b) * k, y + sin(b) * k, x, y, c, none, none, c) }
    }
    /** A crystal growing out of (x, y) along [a]: three facets and a pointed end. */
    private fun DyeDrop.Mesh.crystal(x: Float, y: Float, a: Float, len: Float, w: Float, c: Int, alpha: Float) {
        val dx = cos(a); val dy = sin(a)
        fun px(l: Float, s: Float) = x + dx * l - dy * s
        fun py(l: Float, s: Float) = y + dy * l + dx * s
        val body = len * 0.74f; val base = Colors.lerp(c, BLACK, 0.62f)
        val sides = floatArrayOf(-w, -w * 0.3f, w * 0.45f, w)
        val tones = intArrayOf(Colors.lerp(c, WHITE, 0.65f), c, Colors.lerp(c, BLACK, 0.4f))
        for (k in 0..2) {
            val s = sides[k]; val e = sides[k + 1]; val hi = al(tones[k], alpha); val lo = al(Colors.lerp(base, tones[k], 0.25f), alpha)
            quad(px(0f, s * 0.6f), py(0f, s * 0.6f), px(0f, e * 0.6f), py(0f, e * 0.6f), px(body, e), py(body, e), px(body, s), py(body, s), lo, lo, hi, hi)
            triangle(px(body, s), py(body, s), px(body, e), py(body, e), px(len, -w * 0.1f), py(len, -w * 0.1f), al(Colors.lerp(tones[k], WHITE, 0.3f), alpha))
        }
        line(px(0f, -w * 0.18f), py(0f, -w * 0.18f), px(body, -w * 0.3f), py(body, -w * 0.3f), w * 0.09f, al(WHITE, 0f), al(WHITE, 0.8f * alpha))
    }
    private fun DyeDrop.Mesh.star(x: Float, y: Float, r: Float, c: Int, a: Float) { diamond(x, y, r * 0.16f, al(c, a), 6f); quad(x - r, y, x, y + r * 0.16f, x + r, y, x, y - r * 0.16f, al(c, a)) }
    private fun DyeDrop.Mesh.diamond(x: Float, y: Float, r: Float, c: Int, tall: Float = 1f) = quad(x, y - r * tall, x - r, y, x, y + r * tall, x + r, y, c)

    enum class Kind(val label: String, sound: String) {
        DUNGEON("RNG DROP", "rng_dungeon"), SLAYER("SLAYER RNG DROP", "rng_slayer"), CORPSE("CORPSE RNG DROP", "rng_corpse"), NUCLEUS("NUCLEUS RNG DROP", "rng_nucleus");
        val jingle = event(sound); val doubled = event(sound + "_double"); val deleted = event(sound + "_nothing")
        private fun event(sound: String): SoundEvent = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("kloronaddons", sound))
    }

    /** [name] as in chat; [helmet]: true when Double or Nothing doubled it, false when it deleted it. */
    private class Show(val kind: Kind, val name: String, val title: String, val about: String, val stack: ItemStack, val value: Double, val boss: Boss, var helmet: Boolean? = null) {
        val askedAt = System.currentTimeMillis(); var startedAt = 0L; var twisted = false
        val info = if (value > 0) about + "  ·  " + DoubleOrNothing.coins(value) else about
        val length get() = if (helmet == null) LENGTH else TWIST_LENGTH
    }
    private var show: Show? = null
    private var playing: SimpleSoundInstance? = null
    private val seconds get() = show?.let { if (it.startedAt == 0L) 0f else (System.currentTimeMillis() - it.startedAt) / 1000f } ?: LENGTH

    /** Playing, or about to (the helmet can speak before the drop): chat and the mod's panels stay hidden. */
    @JvmStatic val running get() = show?.let { seconds < it.length } == true || said?.let { System.currentTimeMillis() - it.at < 1500L && it.big } == true || DyeDrop.running

    /** A dye takes over: its own reveal plays instead. */
    fun stop() {
        playing?.let(Minecraft.getInstance().soundManager::stop)
        playing = null; show = null; said = null
    }

    private class Said(val at: Long, val doubled: Boolean, val name: String, val big: Boolean)
    private var said: Said? = null
    /** Pets and books have more after the name in the drop's own line. */
    private fun Said.about(drop: String) = (drop.startsWith(name) || DoubleOrNothing.same(drop, name)) && System.currentTimeMillis() - at < 3000L

    /** A full RNG meter names the slayer drop 1-2 s before its own line: play it then, or you would read it in chat first. */
    private val meter = Regex("^RNG METER! Reselected the (.+) for \\w+ Slayer!.*")
    /** Started by the meter: the drop's own line still has to bring the amount and the boss count. */
    private var early: Show? = null

    /** "JACKPOT! ..." or "WOMP WOMP! ...", right before the drop's line or right after it. Chat draws later, so it can't tell first. */
    fun onChat(text: String) {
        if (!Config.rngDrop.value) return
        val plain = text.stripFormatting().trim()
        meter.matchEntire(plain)?.let { m ->
            if (Slayer.slayingNow) { val before = show; onDrop(Kind.SLAYER, m.groupValues[1], 1, Slayer.questName ?: return); if (show !== before) early = show }
            return
        }
        val (doubled, name, n) = DoubleOrNothing.parse(plain) ?: return
        val now = Said(System.currentTimeMillis(), doubled, name, special(name, Dungeons.price(name) * n))
        val s = show
        if (s != null && s.helmet == null && (s.name.startsWith(name) || DoubleOrNothing.same(s.name, name)) && seconds < TWIST - 0.2f && now.at - s.askedAt < 8000L) s.helmet = doubled else said = now
    }

    private val minimum = listOf(25e6, 50e6, 100e6, 250e6)
    /** The chase drops of each place: these always play, whatever they cost now. */
    private val always = setOf(
        "Necron's Handle", "Dark Claymore", "Implosion", "Wither Shield", "Shadow Warp", "Fifth Master Star", "Fourth Master Star", "Giant's Sword",
        "Warden Heart", "Primordial Eye", "Shriveled Wasp", "Judgement Core", "High Class Archfiend Dice", "Sharpness VII", "The One IV",
        "Nature Spirit", "Pointy Eye", "Soul of the Omega", "Plasma Nucleus",
        "Shattered Locket", "Divan's Alloy",
    )
    private fun special(name: String, value: Double) = value >= minimum[Config.rngDropMin.value] || plain(name).removePrefix("Shiny ").removeSuffix(" Bundle") in always
    /** "Enchanted Book (Sharpness VII)" -> "Sharpness VII". */
    private fun plain(name: String) = name.removePrefix("Enchanted Book (").let { if (it != name) it.removeSuffix(")") else it }
    private fun on(kind: Kind) = Config.rngDrop.value && when (kind) { Kind.DUNGEON -> Config.rngDropDungeons; Kind.SLAYER -> Config.rngDropSlayers; else -> Config.rngDropMining }.value

    private val chances = listOf(0, 50, 20, 10)
    private var rollWon = false
    private var rolledFor = ""
    private var rolledAt = 0L
    /** Once per corpse or nucleus run (its lines come together): whether it plays for whatever was the best in there. */
    private fun roll(kind: Kind, source: String): Boolean {
        val now = System.currentTimeMillis(); val chance = chances[Config.rngDropRandom.value]
        // you see the loot of a chest or a boss before it could play
        if (kind == Kind.DUNGEON || kind == Kind.SLAYER) return false
        if (now - rolledAt > 3000L || rolledFor != source) { rolledAt = now; rolledFor = source; rollWon = chance > 0 && Random.nextInt(chance) == 0 }
        return rollWon
    }

    /** Call it before the drop goes into the history: it tells how many bosses or runs came since the last one. */
    fun onDrop(kind: Kind, name: String, amount: Int, source: String, shownSource: String = source) {
        if (!on(kind) || DyeDrop.running) return
        val value = Dungeons.price(name) * amount
        val begun = show?.takeIf { it === early && plain(it.name) == plain(name) }
        // two in one chest: the better one
        if (begun == null && (!special(name, value) && !(roll(kind, shownSource) && value > 0) || show?.let { seconds < it.length && value <= it.value } == true)) return
        val n = DropLog.since(name, source)
        val title = plain(name).replace(petTier, " Pet") + if (amount > 1) " x$amount" else ""
        val helmet = said?.takeIf { it.about(name) }?.also { said = null }?.doubled
        val next = Show(kind, name, title.uppercase(), listOfNotNull(shownSource, if (n > 0) "after $n ${DropLog.unit(source, n)}" else null).joinToString("  ·  "), stackOf(name), value, bossOf(source), helmet)
        if (begun != null) show = next.also { it.startedAt = begun.startedAt; it.twisted = begun.twisted; it.helmet = helmet ?: begun.helmet } else play(next)
    }

    private val petTier = Regex(" Pet \\(\\w+\\)$")
    private val book = Regex("^Enchanted Book .*|.* [IVX]+$")
    private fun stackOf(name: String): ItemStack = VanillaItems.stack(Prices.idOf(name))
        ?: petTier.find(name)?.let { m -> (4 downTo 3).firstNotNullOfOrNull { VanillaItems.stack(name.removeSuffix(m.value).uppercase().replace(' ', '_') + ";$it") } }
        ?: ItemStack(if (book.matches(name)) Items.ENCHANTED_BOOK else Items.NETHER_STAR)

    fun preview(kind: Kind, helmet: Boolean? = null) {
        val (name, info, id) = when (kind) {
            Kind.DUNGEON -> Triple("NECRON'S HANDLE", "M7 Bedrock Chest", "NECRON_HANDLE")
            Kind.SLAYER -> Triple("JUDGEMENT CORE", "Voidgloom Seraph IV", "JUDGEMENT_CORE")
            Kind.CORPSE -> Triple("SHATTERED LOCKET", "Vanguard Corpse", "SHATTERED_PENDANT")
            Kind.NUCLEUS -> Triple("DIVAN'S ALLOY", "Crystal Nucleus", "DIVAN_ALLOY")
        }
        play(Show(kind, name, name, "$info  ·  preview", VanillaItems.stack(id) ?: ItemStack(Items.NETHER_STAR), 0.0, bossOf(info), helmet))
    }

    private fun play(s: Show) {
        DyeDrop.stop()
        playing?.let(Minecraft.getInstance().soundManager::stop)
        playing = null
        show = s
        // heads show a default face until their skin is there
        s.stack.get(DataComponents.PROFILE)?.let { Minecraft.getInstance().playerSkinRenderCache().lookup(it) }
        tick()
    }

    private var ticks = 0
    fun tick() {
        if (ticks++ % 20 == 0 && Config.rngDrop.value && Hypixel.inSkyblock) Prices.ensure()
        val s = show ?: return
        if (s.startedAt != 0L) {
            if (seconds >= s.length) show = null
            else if (s.helmet != null && !s.twisted && seconds >= TWIST) { s.twisted = true; jingle(if (s.helmet == true) s.kind.doubled else s.kind.deleted) }
            return
        }
        // a chest is still open in front of it: wait, but not forever
        val now = System.currentTimeMillis()
        if (Minecraft.getInstance().gui.screen() is AbstractContainerScreen<*> && now - s.askedAt < 4000L) return
        s.startedAt = now
        jingle(s.kind.jingle)
    }
    private fun jingle(sound: SoundEvent) {
        val manager = Minecraft.getInstance().soundManager
        playing?.let(manager::stop)
        if (Config.rngDropVolume.value > 0) playing = DyeDrop.sound(sound, 1f, Config.rngDropVolume.value / 100f).also(manager::play)
    }

    fun init() = HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("kloronaddons", "rng_drop")) { g, _ -> show?.let { if (it.startedAt != 0L) draw(g, it, seconds) } }

    /** The face of a slayer boss in its texture (64 wide), and its glow. */
    private class Boss(val name: String, texture: String, val height: Int, val u: Int, val v: Int, val size: Int, val glow: Int, eyes: String? = null) {
        val layers = listOfNotNull(texture, eyes).map { Identifier.withDefaultNamespace("textures/entity/$it.png") }
    }
    private val bosses = listOf(
        Boss("Voidgloom", "enderman/enderman", 32, 8, 8, 8, 0xFFE04DFF.toInt(), "enderman/enderman_eyes"),
        Boss("Inferno", "blaze/blaze", 32, 8, 8, 8, 0xFFFFA033.toInt()),
        Boss("Sven", "wolf/wolf_angry", 32, 4, 4, 6, 0xFF7FD4FF.toInt()),
        Boss("Tarantula", "spider/spider", 32, 40, 12, 8, 0xFFFF5A5A.toInt(), "spider/spider_eyes"),
        Boss("Horror", "zombie/zombie", 64, 8, 8, 8, 0xFF6BE36B.toInt()),
        Boss("", "skeleton/wither_skeleton", 32, 8, 8, 8, 0xFFFF6B7A.toInt()),
    )
    private fun bossOf(source: String) = bosses.first { it.name in source }

    private fun draw(g: GuiGraphicsExtractor, s: Show, t: Float) {
        if (t >= s.length) return
        val p = g.pose(); p.pushMatrix(); p.translate(g.guiWidth() / 2f, 0f); p.scale(g.guiHeight().toFloat(), g.guiHeight().toFloat())
        val fade = 1 - ramp(t, s.length - 0.45f, s.length)
        Canvas(g).run { when (s.kind) { Kind.DUNGEON -> beam(s, t, fade); Kind.SLAYER -> slain(s, t, fade); Kind.CORPSE -> ride(s, t, fade); Kind.NUCLEUS -> atom(s, t, fade) }; question(s, t, if (s.kind == Kind.DUNGEON) 0.785f else 0.735f, fade) }
        p.popMatrix()
    }

    private fun Canvas.item(s: ItemStack, x: Float, y: Float, size: Float, turn: Float = 0f, wide: Float = 1f) {
        if (size < 0.004f) return
        val p = g.pose(); p.pushMatrix(); p.translate(x, y); p.rotate(turn); p.scale(size / 16 * max(0.05f, abs(wide)), size / 16); p.translate(-8f, -8f); g.item(s, 0, 0); p.popMatrix()
    }

    /** Slayers: the boss' head looms under a blood moon, three cuts, it bursts and drops the item. */
    private fun Canvas.slain(show: Show, t: Float, fade: Float) {
        val cuts = floatArrayOf(0.8f, 1.02f, 1.3f); val burst = 1.62f; val cy = 0.39f; val red = 0xFFFF2B45.toInt(); val boss = show.boss; val glow = boss.glow
        val hurt = cuts.maxOf { if (t < it) 0f else 1 - ramp(t, it, it + 0.16f) }
        val stamp = burst + 0.75f; val shake = if (Config.reduceMotion.value) 0f else 0.012f * hurt + (if (show.twisting(t)) 0.02f * kick(t, VERDICT, 0.35f) else 0f) + 0.014f * (if (t < stamp + 0.12f) 0f else 1 - ramp(t, stamp + 0.12f, stamp + 0.4f)) + 0.02f * (if (t < burst) 0f else 1 - ramp(t, burst, burst + 0.35f))
        dim((0.55f + 0.2f * ease(t, 0f, 0.5f)) * ease(t, 0f, 0.35f) * fade)
        val p = g.pose(); p.pushMatrix(); p.translate(shake * sin(t * 97f), shake * cos(t * 83f))
        val rise = out(t, 0f, 0.9f); val my = cy + 0.35f * (1 - rise)
        mesh { // blood moon with its halo, craters and drifting mist
            disc(0f, my, 0.62f, 0.62f, al(red, 0.38f * rise * fade), al(red, 0f), 64)
            disc(0f, my, 0.29f, 0.29f, al(show.tint(t, 0xFFC8102E.toInt(), bad = 0xFF3A0410.toInt()), rise * fade), al(show.tint(t, 0xFF5E0616.toInt(), 0xFFA85A00.toInt(), 0xFF120104.toInt()), rise * fade), 64)
            for ((x, y, r) in listOf(Triple(-0.15f, -0.13f, 0.045f), Triple(0.17f, -0.08f, 0.03f), Triple(0.12f, 0.17f, 0.05f), Triple(-0.19f, 0.09f, 0.028f), Triple(0.02f, -0.23f, 0.022f))) disc(x, my + y, r, r, al(0xFF43030F.toInt(), 0.75f * rise * fade), al(0xFF7A0A1E.toInt(), 0.3f * rise * fade), 24)
            ring(0f, my, 0.29f, 0.29f, 0.006f, al(0xFFFF8090.toInt(), 0.8f * rise * fade))
            for (i in 0 until 9) { val x = ((rnd(i, 1) + t * (0.02f + 0.03f * rnd(i, 2))) % 1f - 0.5f) * 2.1f; val y = 0.58f + 0.16f * rnd(i, 3); disc(x, y, 0.42f, 0.05f, al(0xFF20040A.toInt(), 0.55f * rise * fade), al(0xFF20040A.toInt(), 0f), 32) }
        }
        // the head, 8 x 8 texels, each flying off on its own in the end
        val cell = 0.272f / boss.size * (0.55f + 0.45f * out(t, 0.1f, 0.75f)); val seen = ramp(t, 0.1f, 0.4f); val s = max(0f, t - burst)
        if (s < 1.3f) {
            val k = 1 - ramp(s, 0.5f, 1.3f); val eyes = 0.6f + 0.4f * sin(t * 9f)
            if (s == 0f) mesh { disc(0f, cy, cell * 9, cell * 8, al(BLACK, 0.6f * seen), al(BLACK, 0f)) }
            for (i in 0 until boss.size * boss.size) {
                val u = i % boss.size; val v = i / boss.size; val mid = (boss.size - 1) / 2f
                val a = rnd(i, 1) * TAU; val sp = 0.35f + 0.75f * rnd(i, 2)
                // cut pieces slide a little apart before it bursts
                val side = if (v - u * 0.7f > 1f) 1 else -1; val gap = 0.008f * side * ramp(t, cuts[2], cuts[2] + 0.1f)
                val x = (u - mid) * cell + gap + ((u - mid) * 0.12f + cos(a) * 0.5f) * sp * s; val y = cy + (v - mid) * cell + gap + (sin(a) * 0.5f - 0.35f) * sp * s + 1.1f * s * s
                p.pushMatrix(); p.translate(x, y); p.rotate(s * (rnd(i, 3) - 0.5f) * 14); p.scale(cell * 1.02f * k, cell * 1.02f * k); p.translate(-0.5f, -0.5f)
                for ((k2, layer) in boss.layers.withIndex()) g.blit(RenderPipelines.GUI_TEXTURED, layer, 0, 0, boss.u.toFloat() + u, boss.v.toFloat() + v, 1, 1, 64, boss.height, al(if (k2 == 0) Colors.lerp(WHITE, red, 0.75f * hurt) else WHITE, seen))
                p.popMatrix()
            }
            if (s == 0f && boss.layers.size > 1) mesh { for (e in listOf(-1f, 1f)) disc(e * cell * 2.5f, cy + cell * 0.5f, cell * 2.6f, cell * 1.5f, al(glow, 0.5f * eyes * seen), al(glow, 0f), 24) }
        }
        // the cuts: a blade of light that runs across and leaves a glowing wound
        val lines = listOf(floatArrayOf(-0.62f, -0.24f, 0.6f, 0.27f), floatArrayOf(0.6f, -0.27f, -0.58f, 0.25f), floatArrayOf(-0.16f, -0.44f, 0.12f, 0.46f))
        mesh { for ((i, c) in lines.withIndex()) {
            if (t < cuts[i]) continue
            val run = out(t, cuts[i], cuts[i] + 0.1f); val stay = (1 - ramp(t, cuts[i] + 0.12f, cuts[i] + 0.35f)) + 0.4f * (1 - ramp(t, burst, burst + 0.2f))
            val a = min(1f, stay); val x1 = c[0] + (c[2] - c[0]) * run; val y1 = cy + c[1] + (c[3] - c[1]) * run; val mx = (c[0] + x1) / 2; val yy = cy + c[1]; val m = (yy + y1) / 2
            val len = max(0.001f, kotlin.math.hypot(x1 - c[0], y1 - yy)); val nx = -(y1 - yy) / len; val ny = (x1 - c[0]) / len
            for ((w, col) in listOf(0.03f to al(red, 0.6f * a), 0.011f to al(WHITE, a))) quad(c[0], yy, mx + nx * w, m + ny * w, x1, y1, mx - nx * w, m - ny * w, al(col, 0f), col, al(col, a), col)
            for (k in 0 until 16) { val b = rnd(k + i * 20, 1); val q = ramp(t, cuts[i] + 0.1f * b, cuts[i] + 0.1f * b + 0.45f); if (q <= 0f || q >= 1f) continue
                val side = if (k % 2 == 0) 1f else -1f; val x = c[0] + (c[2] - c[0]) * b + nx * side * 0.16f * q * rnd(k, 5); val y = yy + (c[3] - c[1]) * b + ny * side * 0.16f * q * rnd(k, 5) + 0.12f * q * q
                diamond(x, y, 0.007f * (1 - q), al(red, 1f), 1.6f) }
        } }
        if (t >= burst) {
            mesh {
                rays(0f, cy, 0.62f, t * 0.2f, al(show.tint(t, red), 0.3f * show.left(t) * ramp(t, burst, burst + 0.5f) * fade), 12)
                val q = ramp(t, burst, burst + 0.7f); if (q < 1) ring(0f, cy, 0.05f + 0.9f * out(q, 0f, 1f), 0.05f + 0.9f * out(q, 0f, 1f), 0.03f * (1 - q) + 0.004f, al(0xFFFF9AA8.toInt(), 1 - q))
                disc(0f, cy, 0.2f, 0.2f, al(0xFF1A0208.toInt(), 0.75f * fade), al(0xFF1A0208.toInt(), 0f)); disc(0f, cy, 0.17f, 0.17f, al(glow, 0.45f * fade), al(glow, 0f))
                // souls leave the boss, winding upwards
                for (i in 0 until 11) { val c = (t - burst) * (0.22f + 0.12f * rnd(i, 1)) + rnd(i, 2) * 0.9f; val v = c % 1f; if (c < rnd(i, 2) * 0.9f + 0.02f) continue
                    for (k in 0 until 9) { val w = v - k * 0.012f; if (w < 0) break; val x = (rnd(i, 3) - 0.5f) * 0.95f + 0.035f * sin(w * 16 + i); val y = 0.72f - 0.72f * w; val r = 0.014f * (1 - k / 9f); disc(x, y, r, r, al(if (k == 0) 0xFFFFE1FF.toInt() else glow, 0.7f * (1 - k / 9f) * min(1f, v * 6) * (1 - v) * fade), al(glow, 0f), 10) } }
            }
            if (show.twisting(t)) slayerTwist(show, t, cy, fade)
            else item(show.stack, 0f, cy + 0.008f * sin(t * 2.2f), 0.27f * pop(t, burst, burst + 0.45f) * (1 - ramp(t, show.length - 0.35f, show.length)))
            val hit = ramp(t, stamp, stamp + 0.12f)
            text(show.title, 0f, 0.745f, fit(show.title, 0.0105f) * (3f - 2f * hit * hit), red, hit * fade * show.ink(t))
            mesh { val w = 0.42f * out(t, stamp + 0.12f, stamp + 0.35f); quad(-w, 0.8f, 0f, 0.8045f, w, 0.8f, 0f, 0.7955f, al(0xFFFF9AA8.toInt(), fade * show.ink(t))) }
            text(show.kind.label, 0f, 0.678f, 0.0042f, 0xFFFFB3BD.toInt(), ramp(t, stamp + 0.3f, stamp + 0.5f) * fade * show.ink(t))
            text(show.info, 0f, 0.84f, 0.0037f, 0xFFE5E7EB.toInt(), ramp(t, stamp + 0.5f, stamp + 0.8f) * fade * show.ink(t), false)
        }
        p.popMatrix()
        flash(0xFFFFD0D6.toInt(), 0.55f * (if (t < burst) 0f else 1 - ramp(t, burst, burst + 0.3f)))
    }
    private val gems = intArrayOf(0xFF3BE36B.toInt(), 0xFFFF9A2E.toInt(), 0xFFB45CFF.toInt(), 0xFF38B6FF.toInt(), 0xFFFFE03B.toInt())
    private val ices = intArrayOf(0xFF7FE3FF.toInt(), 0xFF4DB8F0.toInt(), 0xFFB9F3FF.toInt(), 0xFF5FCBF5.toInt(), 0xFF8AD8FF.toInt())


    /** Letters grow in one after another; a shine runs over them again and again. */
    private fun Canvas.gemLetters(s: String, y: Float, scale: Float, cs: IntArray, t: Float, from: Float, fade: Float) {
        val f = Minecraft.getInstance().font
        fun w(ch: Char) = f.width(Component.literal(ch.toString()).withStyle(ChatFormatting.BOLD)) * scale
        var x = -s.sumOf { w(it).toDouble() }.toFloat() / 2; val shine = ((t - from) * 14f) % 34f; var n = 0
        s.forEachIndexed { i, ch -> val a = from + i * 0.04f; val near = max(0f, 1 - abs(shine - i) / 2.2f)
            text(ch.toString(), x + w(ch) / 2, y, scale * pop(t, a, a + 0.3f).coerceAtLeast(0f), Colors.lerp(cs[n % cs.size], WHITE, 0.25f + 0.75f * near), ramp(t, a, a + 0.1f) * fade); x += w(ch); if (ch.isLetter()) n++ }
    }

    /** Dungeons: the sky opens, a beam strikes a rune circle and the item rises out of it. */
    private fun Canvas.beam(show: Show, t: Float, fade: Float) {
        dim(0.62f * ease(t, 0f, 0.5f) * fade)
        val hit = 0.6f; val floor = 0.64f
        val on = ramp(t, hit - 0.08f, hit)
        // sparks run together where it will strike
        if (t < hit) mesh { for (i in 0 until 40) { val a = rnd(i, 1) * TAU; val r = 0.5f * (1 - out(t, 0f, hit)) * (0.4f + rnd(i, 2)); diamond(cos(a) * r, floor + sin(a) * r * 0.4f, 0.005f, al(PURPLE, ramp(t, 0f, 0.2f))) } }
        mesh {
            // doubled: the circle and its beam come apart; deleted: the beam goes out and the circle becomes a hole
            val v = t - VERDICT; val won = show.won(t); val lost = show.lost(t); val hue = show.tint(t, PURPLE); val far = if (won) 0.27f * out(v, 0f, 0.55f) else 0f; val part = if (won) 1 - 0.42f * out(v, 0f, 0.55f) else 1f
            val shut = if (lost) 1 - ease(v, 1.5f, 1.8f) else 1f
            for (x in if (won) listOf(-far, far) else listOf(0f)) {
            // rune circle lying on the floor
            val grow = out(t, hit, hit + 0.7f) * part * shut
            if (grow > 0) {
                disc(x, floor, 0.44f * grow, 0.115f * grow, al(hue, 0.45f * fade), al(hue, 0f))
                for ((r, w) in listOf(0.36f to 0.006f, 0.30f to 0.003f, 0.17f to 0.004f)) ring(x, floor, r * grow, r * 0.26f * grow, w, al(show.tint(t, 0xFFD9A6FF.toInt()), 0.9f * fade))
                val spun = if (show.twisting(t)) 2.5f * (t - TWIST).pow(2) / 1.5f else 0f
                for (k in 0 until 24) {
                    val a = k * TAU / 24 + t * 0.5f + spun; val c = al(show.tint(t, 0xFFE9C8FF.toInt()), fade * min(1f, grow * 1.6f)); val long = if (k % 3 == 0) 0.045f else 0.02f
                    line(x + cos(a) * 0.31f * grow, floor + sin(a) * 0.31f * 0.26f * grow, x + cos(a) * (0.31f + long) * grow, floor + sin(a) * (0.31f + long) * 0.26f * grow, 0.004f, c)
                }
                // a square star inside, turning the other way
                for (s in 0..1) for (k in 0..3) { val a = -t * 0.7f - spun + s * TAU / 8 + k * TAU / 4; val b = a + TAU / 4; line(x + cos(a) * 0.28f * grow, floor + sin(a) * 0.28f * 0.26f * grow, x + cos(b) * 0.28f * grow, floor + sin(b) * 0.28f * 0.26f * grow, 0.003f, al(hue, 0.9f * fade)) }
                if (lost) { val h = 0.27f * out(v, 0f, 0.3f) * shut; disc(0f, floor, h, h * 0.26f, al(BLACK, 1f), al(0xFF12020A.toInt(), 1f)); ring(0f, floor, h, h * 0.26f, 0.01f, al(0xFFFF2B45.toInt(), fade)) }
            }
            // the beam: wide when it strikes, then a calm column
            if (on > 0) {
                val w = (0.16f - 0.09f * ease(t, hit, hit + 1.2f)) * on * (if (won) 0.75f + 1.2f * kick(v, 0f, 0.4f) else if (show.twisting(t)) 1 - 0.55f * tension(t) else 1f) * (1 + 0.05f * sin(t * 17f)) * (0.3f + 0.7f * fade)
                val a = (1 - 0.45f * ease(t, 1.4f, 2.6f)) * fade * (if (lost) 1 - ramp(v, 0f, 0.15f) else 1f)
                for (s in listOf(-1f, 1f)) {
                    quad(x, 0f, x, floor, x + s * w * 1.9f, floor, x + s * w * 1.9f, 0f, al(hue, 0.55f * a), al(hue, 0.55f * a), al(show.tint(t, VIOLET), 0f), al(show.tint(t, VIOLET), 0f))
                    quad(x, 0f, x, floor, x + s * w * 0.55f, floor, x + s * w * 0.55f, 0f, al(WHITE, 0.85f * a), al(WHITE, 0.85f * a), al(hue, 0f), al(hue, 0f))
                }
            }
            }
            // embers rising in it
            if (t > hit) for (i in 0 until 60) {
                val clock = t * (0.35f + 0.4f * rnd(i, 1)) + rnd(i, 2); val q = clock % 1f
                val x = (rnd(i, 3) - 0.5f) * 0.62f * (1 - 0.5f * q) + 0.02f * sin(t * 3 + i)
                diamond(if (won) x * 0.6f + (if (i % 2 == 0) -far else far) else x, floor - (if (lost) 1 - q else q) * 0.62f, 0.002f + 0.005f * rnd(i, 4), al(if (i % 3 == 0 && !lost) GOLD else show.tint(t, 0xFFD9A6FF.toInt()), shut * min(q * 6, 1f) * (1 - q) * fade * ramp(t, hit, hit + 0.4f)), 1.8f)
            }
        }
        val up = out(t, hit + 0.15f, 2.1f)
        val y = floor - 0.05f - 0.28f * up + 0.008f * sin(t * 2.2f)
        val spin = (1 - out(t, hit + 0.15f, 2.6f)) * 5 * PI.toFloat()
        mesh { disc(0f, y, 0.2f, 0.2f, al(show.tint(t, PURPLE), 0.6f * up * fade * show.left(t) * (if (show.won(t)) 1 - ramp(t, VERDICT, VERDICT + 0.4f) else 1f)), al(PURPLE, 0f)) }
        if (show.twisting(t)) dungeonTwist(show, t, y, floor, fade)
        else item(show.stack, 0f, y, 0.23f * (0.3f + 0.7f * up) * ramp(t, hit + 0.1f, hit + 0.3f) * (1 - ramp(t, show.length - 0.35f, show.length)), 0f, cos(spin))
        text(show.kind.label, 0f, 0.762f, 0.0045f, 0xFFD9A6FF.toInt(), ramp(t, 1.9f, 2.1f) * fade * show.ink(t))
        letters(show.title, 0.825f, fit(show.title, 0.0098f), PURPLE) { i -> val s = 2.0f + i * 0.82f / show.title.length; floatArrayOf(0f, -0.04f * (1 - out(t, s, s + 0.2f)), 1 + 0.6f * (1 - out(t, s, s + 0.2f)), ramp(t, s, s + 0.1f) * fade * show.ink(t)) }
        text(show.info, 0f, 0.895f, 0.0036f, 0xFFD1D5DB.toInt(), ramp(t, 3.1f, 3.4f) * fade * show.ink(t), false)
        flash(0xFFE9C8FF.toInt(), 0.75f * on * (1 - ramp(t, hit, hit + 0.35f)))
        if (show.twisting(t)) flash(if (show.helmet == true) 0xFFFFF0B8.toInt() else 0xFF7A0A1E.toInt(), 0.5f * kick(t, VERDICT, 0.35f))
    }

    private val lampC = 0xFFFFE9B0.toInt(); private val amberC = 0xFFFFB347.toInt(); private val ironHi = 0xFFC6D2DB.toInt(); private val ironLo = 0xFF2D363F.toInt()
    private val cold = 0xFF6FDCFF.toInt(); private val pale = 0xFFD8F6FF.toInt()
    private fun quiet(v: Float) = if (Config.reduceMotion.value) 0f else v
    /** 1 at [at], gone [d] later. */
    private fun kick(t: Float, at: Float, d: Float) = if (t < at) 0f else 1 - ramp(t, at, at + d)
    private fun Canvas.ending(show: Show, t: Float, at: Float, fade: Float, c: IntArray = intArrayOf(cold)) {
        text(show.kind.label, 0f, 0.678f, 0.0042f, Colors.lerp(c[0], WHITE, 0.5f), ramp(t, at, at + 0.25f) * fade * show.ink(t))
        gemLetters(show.title, 0.75f, fit(show.title, 0.0102f), c, t, at + 0.1f, fade * show.ink(t))
        text(show.info, 0f, 0.825f, 0.0037f, 0xFFE5E7EB.toInt(), ramp(t, at + 0.9f, at + 1.2f) * fade * show.ink(t), false)
    }
    private fun DyeDrop.Mesh.snow(t: Float, half: Float, a: Float, n: Int, wind: Float, fall: Float) {
        for (i in 0 until n) { val d = 0.3f + 0.7f * rnd(i, 4); val w = half * 2 + 0.2f
            val x = ((rnd(i, 2) * w + t * wind * d) % w + w) % w - half - 0.1f; val y = (rnd(i, 1) + t * fall * d + 0.015f * sin(t * 2 + i)) % 1f
            val l = 0.012f + abs(wind) * 0.03f * d
            if (abs(wind) > 0.3f) line(x, y, x - l * wind, y - l * fall, 0.0035f * d, al(WHITE, 0.75f * a * d), al(WHITE, 0f)) else diamond(x, y, 0.0045f * d, al(WHITE, a * d)) }
    }
    private fun Canvas.prize(show: Show, t: Float, y: Float, q: Float, fade: Float, size: Float = 0.27f) {
        mesh { rays(0f, y, 0.6f, t * 0.2f, al(show.tint(t, cold), 0.42f * q * fade * show.left(t)), 14); disc(0f, y, 0.28f, 0.28f, al(cold, 0.55f * q * fade * show.left(t)), al(cold, 0f)); disc(0f, y, 0.15f, 0.15f, al(WHITE, 0.45f * q * fade * show.left(t)), al(cold, 0f)) }
        if (show.twisting(t)) corpseTwist(show, t, y, fade)
        else item(show.stack, 0f, y + 0.007f * sin(t * 2), size * (1 - ramp(t, show.length - 0.35f, show.length)))
        if (!show.twisting(t)) mesh { for (i in 0 until 12) { val c = (t * 0.7f + rnd(i, 4)) % 1f; val b = rnd(i, 5) * TAU; star(cos(b) * 0.21f, y + sin(b) * 0.18f, 0.027f * sin(c * PI.toFloat()), WHITE, sin(c * PI.toFloat()) * q * fade * show.left(t)) } }
    }

    // a tunnel in perspective: (X, Y) at distance z
    private val vy = 0.33f
    /** Walls and timber frames from far to near; [way] is how far the camera went, [bend] curves it. */
    private fun Canvas.tunnel(way: Float, bend: Float, a: Float) = mesh {
        fun ox(z: Float) = bend * z * z * 0.01f
        fun X(x: Float, z: Float) = (x + ox(z)) / z
        fun Y(y: Float, z: Float) = vy + y / z
        val step = 1.3f; val first = kotlin.math.floor(way / step).toInt()
        quad(-half, 0f, -half, 1f, half, 1f, half, 0f, al(0xFF04080D.toInt(), a))
        for (i in first + 13 downTo first) {
            val z0 = (i * step - way).coerceAtLeast(0.13f); val z1 = (i + 1) * step - way; if (z1 <= 0.14f) continue
            fun shade(z: Float) = (0.35f + 0.65f * ramp(z, 0.3f, 1.8f)) / (1 + 0.1f * z * z)
            fun rock(k: Float, z: Float) = al(Colors.lerp(0xFF04080D.toInt(), Colors.lerp(0xFF2A3A4C.toInt(), 0xFF4A5F75.toInt(), k), shade(z)), a)
            val w = 0.86f; val top = -0.5f; val low = 0.3f
            for (e in listOf(-1f, 1f)) { val k = 0.7f * rnd(i + 300, if (e > 0) 1 else 2); val mid = -0.12f + 0.12f * rnd(i + 300, 6)
                quad(X(e * w, z0), Y(top, z0), X(e * w, z1), Y(top, z1), X(e * (w + 0.06f), z1), Y(mid, z1), X(e * (w + 0.06f), z0), Y(mid, z0), rock(k, z0), rock(k, z1), rock(k + 0.3f, z1), rock(k + 0.3f, z0))
                quad(X(e * (w + 0.06f), z0), Y(mid, z0), X(e * (w + 0.06f), z1), Y(mid, z1), X(e * w, z1), Y(low, z1), X(e * w, z0), Y(low, z0), rock(k + 0.2f, z0), rock(k + 0.2f, z1), rock(k * 0.4f, z1), rock(k * 0.4f, z0)) }
            quad(X(-w, z0), Y(top, z0), X(w, z0), Y(top, z0), X(w, z1), Y(top, z1), X(-w, z1), Y(top, z1), rock(0f, z0), rock(0f, z0), rock(0f, z1), rock(0f, z1))
            quad(X(-w, z0), Y(low, z0), X(w, z0), Y(low, z0), X(w, z1), Y(low, z1), X(-w, z1), Y(low, z1), rock(0.15f, z0), rock(0.15f, z0), rock(0.15f, z1), rock(0.15f, z1))
            for (q in 0..3) { val z = i * step - way + q * step / 4; if (z < 0.16f) continue; val c = al(Colors.lerp(0xFF04080D.toInt(), 0xFF7A5433.toInt(), shade(z)), a); quad(X(-0.24f, z), Y(low, z), X(0.24f, z), Y(low, z), X(0.24f, z + 0.12f), Y(low, z + 0.12f), X(-0.24f, z + 0.12f), Y(low, z + 0.12f), c) }
            for (e in listOf(-0.16f, 0.16f)) { val c0 = al(Colors.lerp(0xFF04080D.toInt(), ironHi, shade(z0)), a); val c1 = al(Colors.lerp(0xFF04080D.toInt(), ironHi, shade(z1)), a); quad(X(e - 0.012f, z0), Y(low - 0.01f, z0), X(e + 0.012f, z0), Y(low - 0.01f, z0), X(e + 0.012f, z1), Y(low - 0.01f, z1), X(e - 0.012f, z1), Y(low - 0.01f, z1), c0, c0, c1, c1) }
            if (i % 2 == 0) for (e in listOf(-1f, 1f)) { val z = z0 + 0.5f; for (q in -1..1) crystal(X(e * w, z), Y(low - 0.05f, z), -PI.toFloat() / 2 - e * (0.5f + 0.35f * q), (0.2f + 0.1f * rnd(i + 300 + q, 7)) / z, 0.03f / z, Colors.lerp(0xFF04080D.toInt(), 0xFF56BDF0.toInt(), shade(z)), a) }
            val z = i * step - way
            if (z > 0.2f) { // the frame, thicker towards you
                val c = al(Colors.lerp(0xFF04080D.toInt(), 0xFF8A5F3A.toInt(), shade(z)), a); val d = al(Colors.lerp(0xFF04080D.toInt(), 0xFF4A3220.toInt(), shade(z)), a)
                for (e in listOf(-1f, 1f)) { quad(X(e * 0.78f, z), Y(-0.46f, z), X(e * 0.66f, z), Y(-0.46f, z), X(e * 0.66f, z), Y(low, z), X(e * 0.78f, z), Y(low, z), d, c, c, d); quad(X(e * 0.66f, z), Y(-0.3f, z), X(e * 0.66f, z), Y(-0.22f, z), X(e * 0.44f, z), Y(-0.4f, z), X(e * 0.5f, z), Y(-0.42f, z), d) }
                quad(X(-0.84f, z), Y(-0.5f, z), X(0.84f, z), Y(-0.5f, z), X(0.84f, z), Y(-0.39f, z), X(-0.84f, z), Y(-0.39f, z), c, c, d, d)
                if (i % 2 != 0) { line(X(0f, z), Y(-0.39f, z), X(0f, z), Y(-0.33f, z), 0.008f / z, d); disc(X(0f, z), Y(-0.29f, z), 0.4f / z, 0.4f / z, al(amberC, 0.4f * a * shade(z * 0.6f)), al(amberC, 0f), 28); quad(X(-0.022f, z), Y(-0.33f, z), X(0.022f, z), Y(-0.33f, z), X(0.028f, z), Y(-0.27f, z), X(-0.028f, z), Y(-0.27f, z), al(lampC, a)) }
            }
        }
    }

    /** Corpses: you sit in a mine cart, race through the bends and break through a wall of ice into a crystal cave. */
    private fun Canvas.ride(show: Show, t: Float, fade: Float) {
        val hit = 2.05f; val s = t - hit; val a = ease(t, 0f, 0.3f) * fade; val cy = 0.36f
        val way = 3f * t + 2.1f * t * t; val total = 3f * hit + 2.1f * hit * hit; val bend = 5.5f * sin(t * 2.6f) * (1 - ease(t, 1.45f, 1.9f))
        val p = g.pose(); p.pushMatrix(); val sh = quiet(0.006f + 0.02f * kick(t, hit, 0.4f)) * (if (s < 0.4f) 1f else 0f) + (if (show.twisting(t)) quiet(0.018f) * kick(t, VERDICT, 0.35f) else 0f)
        if (s < 0) {
            p.pushMatrix(); p.translate(sh * sin(t * 61f), sh * cos(t * 83f) + 0.36f); p.rotate(quiet(-0.022f) * bend); p.scale(1.12f, 1.12f); p.translate(0f, -0.36f)
            tunnel(way, bend, a)
            val z = total - way + 0.25f; val k = 1 / z // the wall of ice at the end
            if (z < 12) mesh { val x = bend * z * 0.01f; val e = ramp(12 - z, 0f, 5f) * a; val w = 0.86f * k; quad(x - w, vy - 0.5f * k, x - w, vy + 0.3f * k, x + w, vy + 0.3f * k, x + w, vy - 0.5f * k, al(0xFFCDF1FF.toInt(), e), al(0xFF4AA5D6.toInt(), e), al(0xFF6FC3EC.toInt(), e), al(0xFFE8FAFF.toInt(), e))
                fun ex(b: Float) = x + (cos(b) / max(abs(cos(b)), abs(sin(b)))) * w
                fun ey(b: Float) = vy - 0.1f * k + (sin(b) / max(abs(cos(b)), abs(sin(b)))) * 0.4f * k
                val turns = List(13) { it * TAU / 12 + PI.toFloat() / 4 + (if (it % 3 == 0) 0f else 0.25f * (rnd(it, 4) - 0.5f)) }
                for (i in 0 until 12) { val m = 0.35f + 0.25f * rnd(i, 5); val n = 0.35f + 0.25f * rnd((i + 1) % 12, 5); val c = vy - 0.1f * k
                    fun q(b: Float, m: Float) = Pair(x + (ex(b) - x) * m, c + (ey(b) - c) * m)
                    val (ax, ay) = q(turns[i], m); val (bx, by) = q(turns[i + 1], n)
                    triangle(x, c, ax, ay, bx, by, al(Colors.lerp(0xFF7CCDF2.toInt(), 0xFFF2FCFF.toInt(), rnd(i, 6)), e)); quad(ax, ay, ex(turns[i]), ey(turns[i]), ex(turns[i + 1]), ey(turns[i + 1]), bx, by, al(Colors.lerp(0xFF3F9CCF.toInt(), 0xFFBDEBFF.toInt(), rnd(i, 7)), e)) }
                for (i in 0 until 9) { val b = i * TAU / 9; line(x, vy - 0.1f * k, x + cos(b) * w * 0.9f, vy - 0.1f * k + sin(b) * 0.36f * k, 0.012f * k, al(WHITE, 0.7f * e), al(WHITE, 0f)) }
                disc(x, vy - 0.1f * k, 1.3f * k, 0.9f * k, al(cold, 0.45f * e), al(cold, 0f)) }
            mesh { for (i in 0 until 46) { val q = (rnd(i, 1) + t * (1.1f + rnd(i, 3))) % 1f; val b = rnd(i, 2) * TAU; val d = 0.08f + 0.95f * q * q; val l = 0.12f * q; line(cos(b) * d, vy + sin(b) * d * 0.8f, cos(b) * (d + l), vy + sin(b) * (d + l) * 0.8f, 0.004f * q, al(WHITE, 0f), al(pale, 0.6f * q * a)) } }
            p.popMatrix()
        } else {
            p.translate(sh * sin(t * 61f), sh * cos(t * 83f))
            mesh { // the cave: crystals from all sides point at the item
                quad(-half, 0f, -half, 1f, half, 1f, half, 0f, al(0xFF07121D.toInt(), fade * 0.96f)); disc(0f, cy, 0.95f, 0.75f, al(0xFF2C86B8.toInt(), 0.65f * fade), al(0xFF07121D.toInt(), 0f), 56)
                for (layer in 0..1) for (i in 0 until 30) { val b = i * TAU / 30 + layer * 0.1f + 0.06f * (rnd(i, 5) - 0.5f); val bx = cos(b) * (half + 0.12f); val by = 0.5f + sin(b) * 0.66f; val dir = kotlin.math.atan2(cy - by, -bx) + 0.35f * (rnd(i, 6 + layer) - 0.5f); val grow = 0.7f + 0.3f * pop(s, 0.02f * (i % 7), 0.5f + 0.02f * (i % 7))
                    val low = by > 0.75f && abs(bx) < 0.75f; crystal(bx, by, dir, (0.36f - 0.1f * layer + 0.14f * rnd(i, 8 + layer)) * grow * (if (low) 0.55f else 1f), 0.036f, Colors.lerp(ices[(i + layer) % 5], BLACK, if (layer == 0) 0.45f else 0.15f), fade) }
            }
            val q = out(s, 0f, 0.8f); prize(show, t, cy, ramp(s, 0.05f, 0.6f), fade, 0.06f + 0.23f * q)
            mesh { for (i in 0 until 90) { val b = rnd(i, 1) * TAU; val sp = 0.5f + 1.5f * rnd(i, 2); val d = 0.05f + sp * s * (1 + s); val z = (0.01f + 0.035f * rnd(i, 3)) * (1 + 2.2f * s); val c = rnd(i, 4) * 6 + s * 6; val x = cos(b) * d; val y = cy + sin(b) * d * 0.8f + 0.25f * s * s; val v = 0.9f * (1 - ramp(s, 0.35f, 0.95f)); if (v <= 0) break
                triangle(x + cos(c) * z, y + sin(c) * z, x + cos(c + 2.2f) * z, y + sin(c + 2.2f) * z, x + cos(c + 4f) * z, y + sin(c + 4f) * z, al(Colors.lerp(cold, WHITE, rnd(i, 7)), v)) }; snow(t, half, 0.7f * fade, 50, 0.04f, 0.05f) }
        }
        // the front of your cart, down and out after the crash
        val down = 0.5f * ease(s, 0.15f, 0.75f) - 0.03f * kick(t, hit, 0.3f) + quiet(0.006f) * sin(t * 47f) * (if (s < 0) 1f else 0f)
        if (down < 0.48f) { p.pushMatrix(); p.translate(quiet(0.012f) * bend, 0.74f + down); p.rotate(quiet(-0.012f) * bend)
            mesh { disc(0f, -0.02f, 0.5f, 0.2f, al(lampC, 0.35f * a), al(amberC, 0f))
                for (i in 0 until 15) crystal((i - 7) * 0.062f, 0.11f, -PI.toFloat() / 2 + (i - 7) * 0.05f, 0.12f + 0.06f * rnd(i, 1), 0.026f, ices[i % 5], a)
                quad(-0.56f, 0.02f, -0.66f, 0.3f, 0.66f, 0.3f, 0.56f, 0.02f, al(0xFF8797A4.toInt(), a), al(ironLo, a), al(ironLo, a), al(0xFF8797A4.toInt(), a)); quad(-0.585f, -0.01f, -0.58f, 0.04f, 0.58f, 0.04f, 0.585f, -0.01f, al(WHITE, a), al(0xFF74838F.toInt(), a), al(0xFF74838F.toInt(), a), al(ironHi, a))
                for (i in -5..5) { disc(i * 0.105f, 0.075f, 0.01f, 0.01f, al(WHITE, a), al(0xFF62717E.toInt(), a), 12); triangle(i * 0.105f - 0.06f, 0.038f, i * 0.105f - 0.035f, 0.038f, i * 0.105f - 0.047f, 0.06f + 0.04f * rnd(i + 9, 2), al(pale, 0.9f * a)) } }
            p.popMatrix() }
        ending(show, t, hit + 0.65f, fade); p.popMatrix(); flash(0xFFEFFBFF.toInt(), 0.85f * kick(t, hit - 0.02f, 0.45f) + (if (show.twisting(t)) 0.5f * kick(t, VERDICT, 0.35f) else 0f))
    }

    private val mauve = 0xFFE58CFF.toInt()
    /** A cut gem turning around its long axis, [h] half its height. Only the faces towards you are drawn. */
    private fun DyeDrop.Mesh.gem(x: Float, y: Float, h: Float, c: Int, a: Float, spin: Float, tilt: Float = 0f, glow: Float = 0.5f) {
        if (h < 0.003f || a < 0.02f) return
        val w = h * 0.5f; if (glow > 0) disc(x, y, h * 2.1f, h * 2.1f, al(c, glow * a), al(c, 0f), 28)
        val co = cos(tilt); val si = sin(tilt); val ex = FloatArray(4); val ey = FloatArray(4)
        fun put(i: Int, px: Float, py: Float) { ex[i] = x + px * co - py * si; ey[i] = y + px * si + py * co }
        for (i in 0 until 6) { val b = spin + i * TAU / 6; val e = b + TAU / 6; val m = (b + e) / 2; if (cos(m) < 0.02f) continue
            val x0 = sin(b) * w; val x1 = sin(e) * w; val lit = 0.5f - 0.5f * sin(m + 0.35f)
            fun tone(k: Float) = al(if (k > 0.5f) Colors.lerp(c, WHITE, (k - 0.5f) * 1.5f) else Colors.lerp(Colors.lerp(c, BLACK, 0.55f), c, k * 2), a)
            put(0, x0, -h * 0.42f); put(1, x1, -h * 0.42f); put(2, x1, h * 0.3f); put(3, x0, h * 0.3f)
            quad(ex[0], ey[0], ex[1], ey[1], ex[2], ey[2], ex[3], ey[3], tone(lit * 0.9f + 0.1f), tone(lit * 0.9f + 0.1f), tone(lit * 0.7f), tone(lit * 0.7f))
            put(2, 0f, -h); triangle(ex[0], ey[0], ex[1], ey[1], ex[2], ey[2], tone(min(1f, lit * 0.8f + 0.35f)))
            put(0, x0, h * 0.3f); put(1, x1, h * 0.3f); put(2, 0f, h); triangle(ex[0], ey[0], ex[1], ey[1], ex[2], ey[2], tone(lit * 0.5f)) }
    }
    private fun DyeDrop.Mesh.dust(t: Float, half: Float, a: Float, n: Int = 60) { for (i in 0 until n) { val d = rnd(i, 4); diamond((rnd(i, 2) - 0.5f) * 2.1f * half + 0.03f * sin(t * 1.3f + i), (rnd(i, 1) - t * (0.03f + 0.07f * d) + 2f) % 1f, 0.002f + 0.0035f * d, al(gems[i % 5], (0.25f + 0.55f * d) * a), 1.4f) } }
    /** Light in the five colours, then the item. */
    private fun Canvas.reveal(show: Show, t: Float, s: Float, y: Float, fade: Float, size: Float = 0.27f) {
        if (s <= 0) return
        mesh { for (i in 0 until 20) { val a = t * 0.18f + i * TAU / 20; val b = a + TAU / 20 * 0.55f; val r = 0.72f * out(s, 0f, 0.6f) * (0.7f + 0.3f * rnd(i, 3)); val c = al(gems[i % 5], 0.42f * fade * show.left(t)); val n = al(gems[i % 5], 0f); quad(0f, y, cos(a) * r, y + sin(a) * r, cos(b) * r, y + sin(b) * r, 0f, y, c, n, n, c) }
            disc(0f, y, 0.23f, 0.23f, al(WHITE, 0.55f * fade * show.left(t) * (if (show.won(t)) 0f else 1f)), al(mauve, 0f)) }
        if (show.twisting(t)) nucleusTwist(show, t, y, fade)
        else item(show.stack, 0f, y + 0.007f * sin(t * 2), size * pop(s, 0f, 0.5f).coerceAtLeast(0f) * (1 - ramp(t, show.length - 0.35f, show.length)))
        if (!show.twisting(t)) mesh { for (i in 0 until 14) { val c = t * 0.7f + rnd(i, 4); val v = c % 1f; val b = rnd(i + 20 * c.toInt(), 5) * TAU; star(cos(b) * 0.21f, y + sin(b) * 0.18f, 0.028f * sin(v * PI.toFloat()), WHITE, sin(v * PI.toFloat()) * ramp(s, 0.3f, 0.7f) * fade) } }
    }
    /** Five rings of colour and splinters. */
    private fun DyeDrop.Mesh.nova(s: Float, y: Float, fade: Float, floor: Float = 2f) {
        if (s <= 0) return
        for (i in 0 until 5) { val q = ramp(s, i * 0.07f, 0.75f + i * 0.07f); if (q <= 0 || q >= 1) continue; val r = 0.04f + 1.15f * out(q, 0f, 1f); ring(0f, y, r, r * 0.92f, 0.026f * (1 - q) + 0.003f, al(gems[i], (1 - q) * fade)) }
        if (s < 1.6f) for (i in 0 until 90) { val a = rnd(i, 1) * TAU; val sp = 0.3f + 1f * rnd(i, 2); val x = cos(a) * sp * s; val yy = y + sin(a) * sp * s - 0.15f * s + 0.8f * s * s; if (yy > floor) continue; val z = (0.006f + 0.012f * rnd(i, 3)) * (1 - ramp(s, 0.7f, 1.6f)); val b = rnd(i, 4) * 6 + s * 8
            triangle(x + cos(b) * z, yy + sin(b) * z, x + cos(b + 2.3f) * z, yy + sin(b + 2.3f) * z, x + cos(b + 4f) * z, yy + sin(b + 4f) * z, al(Colors.lerp(gems[i % 5], WHITE, 0.5f * rnd(i, 5)), fade)) }
    }

    /** Nucleus: the five crystals circle a core like an atom, faster and faster, until it collapses. */
    private fun Canvas.atom(show: Show, t: Float, fade: Float) {
        val burst = 2.45f; val s = t - burst; val a = ease(t, 0f, 0.4f) * fade; val cy = 0.36f
        dim(0.84f * a); val p = g.pose(); p.pushMatrix(); val sh = quiet(0.007f * ramp(t, 1.3f, 2.3f) * (if (s < 0) 1f else 0f) + 0.024f * kick(t, burst, 0.45f) + (if (show.twisting(t)) 0.022f * kick(t, VERDICT, 0.4f) else 0f)); p.translate(sh * sin(t * 91f), sh * cos(t * 77f))
        val suck = ease(t, 2.02f, 2.36f); val v = t - VERDICT; val size = if (s < 0) (1 - suck) else if (show.won(t)) 0.75f - 0.13f * ramp(v, 0f, 0.5f) else if (show.lost(t)) 0.75f * (1 - ease(v, 0.1f, 1f)) else pop(s, 0.05f, 0.7f) * (if (show.twisting(t)) 1 - 0.25f * tension(t) else 1f); val far = if (show.won(t)) 0.29f * out(v, 0f, 0.6f) else 0f; val rx = 0.345f * size; val ry = 0.105f * size
        // how far they went round: slow, wild, and calm again after the burst
        fun phase(q: Float) = if (q < burst) 1.6f * q + 1.05f * q * q * q else 1.6f * burst + 1.05f * burst * burst * burst + 1.7f * (q - burst) + (if (show.twisting(q)) 5f * min(q - TWIST, 1.5f).pow(2) + (if (show.lost(q)) 18f * (q - VERDICT) else 0f) else 0f)
        fun seen(i: Int) = ramp(t, 0.2f + 0.26f * i, 0.45f + 0.26f * i)
        fun DyeDrop.Mesh.orbits(front: Boolean) { for (cx in if (far > 0) listOf(-far, far) else listOf(0f)) for (i in 0 until 5) { val c = gems[i]; val e = seen(i); if (e <= 0 || size < 0.03f) continue; val lean = i * PI.toFloat() / 5 + 0.15f * sin(t * 0.7f); val away = 1 + 1.6f * (1 - out(t, 0.2f + 0.26f * i, 0.75f + 0.26f * i))
            fun X(b: Float) = cx + (cos(b) * rx * cos(lean) - sin(b) * ry * sin(lean)) * away
            fun Y(b: Float) = cy + (cos(b) * rx * sin(lean) + sin(b) * ry * cos(lean)) * away
            for (q in 0 until 24) { val b = (if (front) 0f else PI.toFloat()) + q * PI.toFloat() / 24; val b2 = b + PI.toFloat() / 24; line(X(b), Y(b), X(b2), Y(b2), 0.0035f, al(c, (if (front) 0.5f else 0.25f) * e * a)) }
            val b = phase(t) + i * 2.4f; val speed = if (s < 0) 0.35f + 0.5f * ramp(t, 0.6f, 2f) else 0.3f
            for (q in 14 downTo 1) { val v = b - q * speed * 0.14f; if ((sin(v) > 0) == front) disc(X(v), Y(v), 0.026f * (1 - q / 16f) * size, 0.026f * (1 - q / 16f) * size, al(c, 0.5f * (1 - q / 15f) * e * a), al(c, 0f), 12) }
            if ((sin(b) > 0) == front) gem(X(b), Y(b), 0.05f * (0.4f + 0.6f * size) * (1 + 0.22f * sin(b)), c, e * a, t * 3 + i, 0.25f * cos(b), 0.6f) } }
        mesh { dust(t, half, a, 90); disc(0f, cy, 0.6f, 0.5f, al(0xFF6A3A9A.toInt(), 0.4f * a), al(0xFF6A3A9A.toInt(), 0f)); orbits(false) }
        if (s < 0) mesh { // the core: a dark ball with a glowing edge, taking in light
            val e = ramp(t, 0.05f, 0.5f); val k = ramp(t, 0.6f, 2.0f); val r = (0.075f + 0.02f * k + 0.004f * sin(t * (12 + 20 * k))) * e * (1 - 0.93f * suck)
            disc(0f, cy, r * 3.4f, r * 3.4f, al(Colors.lerp(0xFF7A3FD0.toInt(), WHITE, 0.6f * k), (0.45f + 0.4f * k) * a), al(mauve, 0f)); disc(0f, cy, r, r, al(Colors.lerp(0xFF1A0B2E.toInt(), WHITE, k * k), a), al(Colors.lerp(0xFF6D35C4.toInt(), 0xFFF3D9FF.toInt(), k), a)); ring(0f, cy, r, r, 0.008f, al(Colors.lerp(mauve, WHITE, 0.4f), a))
            for (i in 0 until 5) { if (seen(i) < 0.9f || suck > 0.6f) continue; val jag = (t * 14).toInt() + i * 50; if (rnd(jag, 3) > 0.35f + 0.5f * k) continue; val b = rnd(jag, 1) * TAU; var x = cos(b) * r; var y = cy + sin(b) * r; for (q in 1..4) { val d = r + (0.05f + 0.04f * k) * q; val w = b + (rnd(jag + q * 7, 2) - 0.5f) * 0.7f; val nx = cos(w) * d; val ny = cy + sin(w) * d; line(x, y, nx, ny, 0.005f, al(Colors.lerp(gems[i], WHITE, 0.5f), (1 - q / 5f) * a)); x = nx; y = ny } }
            for (i in 0 until 50) { val q = 1 - (t * (0.6f + k) + rnd(i, 1)) % 1f; val b = rnd(i, 2) * TAU + q * 1.5f; val l = 0.03f + 0.05f * k; line(cos(b) * 0.7f * q, cy + sin(b) * 0.55f * q, cos(b) * (0.7f * q + l), cy + sin(b) * (0.55f * q + l), 0.003f, al(gems[i % 5], (1 - q) * k * a), al(gems[i % 5], 0f)) } }
        else reveal(show, t, s, cy, fade, 0.25f)
        mesh { orbits(true); nova(s, cy, fade) }
        // everything goes dark for a blink before it blows
        if (t in 2.3f..burst) mesh { val q = ramp(t, 2.3f, 2.38f); quad(-half, 0f, -half, 1f, half, 1f, half, 0f, al(BLACK, 0.55f * q)); star(0f, cy, 0.03f + 0.3f * ramp(t, 2.38f, burst), WHITE, q) }
        ending(show, t, burst + 0.6f, fade, gems); p.popMatrix(); flash(WHITE, 0.85f * kick(t, burst - 0.01f, 0.45f) + (if (show.won(t)) 0.7f * kick(t, VERDICT, 0.4f) else 0f))
    }

    // ---- Double or Nothing: a second act once the helmet doubled or deleted the drop ----------------
    const val TWIST = 4.5f
    const val VERDICT = 6f
    const val TWIST_LENGTH = 9.6f
    private val lucky = 0xFF4DFF88.toInt()
    /** The scene's own words make room for the question. */
    private fun Show.ink(t: Float) = if (helmet == null) 1f else 1 - ramp(t, TWIST, TWIST + 0.2f)
    private fun Show.twisting(t: Float) = helmet != null && t >= TWIST
    private fun Show.lost(t: Float) = helmet == false && t >= VERDICT
    private fun Show.won(t: Float) = helmet == true && t >= VERDICT
    /** 1 until the item is gone. */
    private fun Show.left(t: Float) = if (lost(t)) 1 - ramp(t, VERDICT, VERDICT + 0.5f) else 1f
    private fun tension(t: Float) = ease(t, TWIST, VERDICT)
    /** [base] wavers between luck and loss, slower than three times a second, and settles on what it became. */
    private fun Show.tint(t: Float, base: Int, good: Int = GOLD, bad: Int = 0xFFFF2B45.toInt()): Int = when {
        !twisting(t) -> base
        t >= VERDICT -> Colors.lerp(base, if (helmet == true) good else bad, 0.4f + 0.6f * ramp(t, VERDICT, VERDICT + 0.3f))
        else -> Colors.lerp(base, if (Config.reduceMotion.value || sin((t - TWIST) * 14f) > 0) good else bad, 0.65f * tension(t) * abs(sin((t - TWIST) * 14f)))
    }
    /** A part of the item, in sixteenths of it. */
    private fun Canvas.slice(s: ItemStack, x: Float, y: Float, size: Float, x0: Int, y0: Int, x1: Int, y1: Int) {
        if (size < 0.02f) return
        val p = g.pose(); p.pushMatrix(); p.translate(x, y); p.scale(size / 16, size / 16); p.translate(-8f, -8f); g.enableScissor(x0, y0, x1, y1); g.item(s, 0, 0); g.disableScissor(); p.popMatrix()
    }
    /** "DOUBLE OR NOTHING": the wrong half falls off. Then what it means for the drop. */
    private fun Canvas.question(show: Show, t: Float, y: Float, fade: Float) {
        if (!show.twisting(t)) return
        val won = show.helmet == true; val v = t - VERDICT; val words = "DOUBLE OR NOTHING"; val scale = fit(words, 0.0092f); val f = Minecraft.getInstance().font
        fun w(ch: Char) = f.width(Component.literal(ch.toString()).withStyle(ChatFormatting.BOLD)) * scale
        val keep = if (won) 0..5 else 10..16; val total = words.sumOf { w(it).toDouble() }.toFloat(); val slide = ease(v, 0.1f, 0.45f); val red = 0xFFFF3B4E.toInt()
        var before = 0f; for (i in 0 until keep.first) before += w(words[i]); var mid = 0f; for (i in keep) mid += w(words[i])
        val to = -(before + mid / 2 - total / 2); var x = -total / 2; val hit = kick(t, VERDICT + 0.45f, 0.25f)
        words.forEachIndexed { i, ch -> val half = w(ch) / 2; val cx = x + half; x += w(ch); if (ch == ' ') return@forEachIndexed
            val come = pop(t, TWIST + 0.1f + i * 0.02f, TWIST + 0.35f + i * 0.02f).coerceAtLeast(0f); val side = if (i < 7) lucky else if (i > 9) red else 0xFFE5E7EB.toInt()
            // the two words take turns until it is decided
            val beat = 0.5f + 0.5f * sin((t - TWIST) * 14f) * (if (i < 7) 1 else -1); val live = if (i in 7..8) 0.6f else 0.45f + 0.55f * beat
            if (v < 0) text(ch.toString(), cx, y + quiet(0.004f) * tension(t) * sin(t * 50 + i * 2), scale * come * (1 + 0.12f * beat * tension(t)), Colors.lerp(side, WHITE, 0.35f * beat), live * fade * come.coerceAtMost(1f))
            else if (i in keep) { val big = 1 + 0.35f * slide + 0.25f * hit; text(ch.toString(), (cx + to * slide) + (cx - (before + mid / 2 - total / 2)) * (big - 1) * slide, y, scale * big, Colors.lerp(side, WHITE, 0.6f * hit), fade) }
            else { val u = max(0f, v - 0.03f * rnd(i, 1)); text(ch.toString(), cx + (rnd(i, 2) - 0.5f) * 0.25f * u, y - 0.12f * u + 1.3f * u * u, scale, side, (1 - ramp(u, 0.3f, 0.65f)) * fade) } }
        val a = ramp(v, 0.6f, 0.85f) * fade; val name = if (won) "2X ${show.title}" else show.title
        text(name, 0f, y + 0.074f, fit(name, 0.0062f), if (won) GOLD else 0xFF9CA3AF.toInt(), a)
        if (!won) mesh { val l = f.width(Component.literal(name).withStyle(ChatFormatting.BOLD)) * fit(name, 0.0062f) / 2 + 0.02f; val q = 2 * l * out(v, 0.95f, 1.2f); quad(-l, y + 0.071f, -l, y + 0.077f, -l + q, y + 0.077f, -l + q, y + 0.071f, al(red, fade)) }
        text(show.about + (if (show.value > 0) "  ·  " + (if (won) DoubleOrNothing.coins(show.value * 2) else "-" + DoubleOrNothing.coins(show.value)) else ""), 0f, y + 0.117f, 0.0036f, if (won) 0xFFE5E7EB.toInt() else 0xFFFFB3BD.toInt(), ramp(v, 0.9f, 1.2f) * fade, false)
    }
    /** Two of them, side by side. */
    private fun Canvas.pair(show: Show, t: Float, y: Float, apart: Float, size: Float, grow: Float = 1f) {
        val gone = 1 - ramp(t, show.length - 0.35f, show.length)
        for (e in listOf(-1f, 1f)) item(show.stack, e * apart, y + 0.008f * sin(t * 2.2f + e), size * grow * gone)
        mesh { for (i in 0 until 16) { val c = t * 0.7f + rnd(i, 4); val v = c % 1f; val b = rnd(i + 20 * c.toInt(), 5) * TAU; star((if (i % 2 == 0) -apart else apart) + cos(b) * size * 0.75f, y + sin(b) * size * 0.65f, 0.026f * sin(v * PI.toFloat()), if (i % 3 == 0) GOLD else WHITE, sin(v * PI.toFloat()) * ramp(t, VERDICT + 0.4f, VERDICT + 0.8f) * gone) } }
    }
    private fun DyeDrop.Mesh.shock(v: Float, x: Float, y: Float, c: Int, r: Float = 0.8f) { val q = ramp(v, 0f, 0.7f); if (v > 0 && q < 1) ring(x, y, 0.04f + r * out(q, 0f, 1f), 0.04f + r * out(q, 0f, 1f), 0.024f * (1 - q) + 0.003f, al(c, 1 - q)) }
    private fun DyeDrop.Mesh.burst(v: Float, x: Float, y: Float, cs: IntArray, n: Int, power: Float) { if (v !in 0f..1.5f) return
        for (i in 0 until n) { val b = rnd(i, 1) * TAU; val sp = power * (0.3f + 0.7f * rnd(i, 2)); diamond(x + cos(b) * sp * v, y + sin(b) * sp * v - 0.2f * v + 0.95f * v * v, (0.004f + 0.009f * rnd(i, 3)) * (1 - ramp(v, 0.6f, 1.5f)), cs[i % cs.size], 1.5f) } }

    /** A dye, for [DyeDrop] (which draws the block itself: x, y, width, height, size, turn): it splits in two, or melts away. */
    fun dyeTwist(g: GuiGraphicsExtractor, dye: String, helmet: Boolean, t: Float, cy: Float, color: Int, fade: Float, cube: (Float, Float, Float, Float, Float, Float) -> Unit) = Canvas(g).run {
        val show = Show(Kind.NUCLEUS, dye, dye.uppercase(), "Dye drop", ItemStack.EMPTY, Dungeons.price(dye), bosses.last(), helmet)
        val v = t - VERDICT; val q = tension(t); val size = 0.127f; val u = t - TWIST; val pale = Colors.lerp(color, WHITE, 0.6f)
        dim(0.6f * ease(t, TWIST, TWIST + 0.4f) * fade)
        val turn = (PI / 4).toFloat() + (if (Config.reduceMotion.value) 0f else if (v < 0) 2.5f * u * u else 5.6f + (2 * TAU - 5.6f) * out(v, 0f, 1.6f))
        mesh { disc(0f, cy, 0.26f, 0.26f, al(show.tint(t, color), 0.45f * q * show.left(t) * fade), al(color, 0f)); if (show.won(t)) rays(0f, cy, 0.5f, t * 0.2f, al(GOLD, 0.3f * ramp(v, 0f, 0.5f) * fade), 12) }
        if (v < 0) cube(quiet(0.008f) * q * sin(t * 57f), cy + quiet(0.006f) * q * cos(t * 49f), 1f, 1f, size * (1 + 0.15f * q), turn)
        else if (helmet) { val apart = 0.15f * out(v, 0f, 0.55f); for (e in listOf(-1f, 1f)) cube(e * apart, cy + 0.006f * sin(t * 2.2f + e), 1f, 1f, size * 1.1f, e * turn) }
        else { val m = ease(v, 0.05f, 1.1f); if (m < 1) cube(0f, cy + size * 0.55f * m, 1 + 0.7f * m, 1 - m, size * 1.15f * (1 - 0.2f * m), turn) }
        mesh {
            shock(v, 0f, cy, if (helmet) GOLD else color, 0.6f)
            burst(v, 0f, cy, if (helmet) intArrayOf(GOLD, color, pale) else intArrayOf(color, Colors.lerp(color, BLACK, 0.4f)), if (helmet) 60 else 24, if (helmet) 0.8f else 0.35f)
            // the paint runs down
            if (!helmet && v > 0) for (i in 0 until 14) { val s = v - 0.1f - 0.7f * rnd(i, 1); if (s !in 0f..0.9f) continue
                val r = (0.006f + 0.009f * rnd(i, 3)) * (1 - ramp(s, 0.5f, 0.9f)); disc((rnd(i, 2) - 0.5f) * 0.17f, cy + 0.07f + 0.35f * s * s, r, r * 1.5f, al(color, fade), al(Colors.lerp(color, BLACK, 0.25f), fade), 14) }
        }
        question(show, t, 0.45f, fade)
        flash(if (helmet) 0xFFFFF0B8.toInt() else color, 0.4f * kick(t, VERDICT, 0.35f))
    }

    /** Dungeons: a second beam brings a second one, or the circle opens and swallows it. [y] and [floor]: the item and the circle. */
    private fun Canvas.dungeonTwist(show: Show, t: Float, y: Float, floor: Float, fade: Float) {
        val v = t - VERDICT; val q = tension(t); val shake = quiet(0.012f) * q
        if (v < 0) { item(show.stack, shake * sin(t * 61f), y + 0.05f * q + shake * cos(t * 53f), 0.23f * (1 - 0.1f * q)); return }
        if (show.helmet == true) { mesh { shock(v, 0f, y, GOLD); burst(v, 0f, floor, intArrayOf(GOLD, 0xFFFFF0B8.toInt()), 60, 0.9f) }; pair(show, t, y + 0.05f * (1 - ramp(v, 0f, 0.5f)), 0.27f * out(v, 0f, 0.55f), 0.23f); return }
        // pulled down, spinning; smoke comes up after it
        val d = ramp(v, 0f, 0.6f); val from = y + 0.05f
        if (d < 1) item(show.stack, 0f, from + (floor - from) * d * d, 0.207f * (1 - 0.85f * d * d), d * d * 7)
        mesh { val s = v - 0.55f; if (s > 0) for (i in 0 until 26) { val u = (s - 0.5f * rnd(i, 1)); if (u !in 0f..1.5f) continue; val r = 0.03f + 0.07f * u; disc((rnd(i, 2) - 0.5f) * 0.3f + 0.06f * sin(u * 3 + i), floor - 0.3f * u * (0.5f + rnd(i, 3)), r, r, al(0xFF2A0A12.toInt(), 0.6f * (1 - u / 1.5f) * fade), al(0xFF2A0A12.toInt(), 0f), 20) } }
    }

    /** Slayers: the boss comes back and opens its jaws around the item. One last cut splits both, or it bites. */
    private fun Canvas.slayerTwist(show: Show, t: Float, cy: Float, fade: Float) {
        val v = t - VERDICT; val won = show.helmet == true; val boss = show.boss; val q = ease(t, TWIST, TWIST + 0.9f); val cell = 0.4f / boss.size; val upper = (boss.size * 5 + 7) / 8
        val chew = if (won || v < 0.35f) 0f else 0.035f * abs(sin((v - 0.35f) * 9f)) * (1 - ramp(v, 1.2f, 1.45f))
        val gap = if (v < 0) 0.23f * q + quiet(0.008f) * sin(t * 30f) * q else if (won) 0.23f else 0.23f * (1 - ramp(v, 0f, 0.07f)) + chew
        val seen = if (v < 0) 0.92f * q else if (won) 0.92f * (1 - ramp(v, 0.15f, 0.7f)) else 0.95f * (1 - ramp(v, 1.6f, 2.1f)); val apart = if (won) 0.55f * out(v, 0f, 0.8f) else 0f
        val c = cy + 0.02f - (if (v > 0 && !won) 0.02f * sin(ramp(v, 1.45f, 1.7f) * PI.toFloat()) else 0f)
        fun jaws(front: Boolean) { val p = g.pose()
            for (e in if (won && v >= 0) listOf(-1, 1) else listOf(0)) for (low in listOf(false, true)) { if (low != front) continue
                val rows = if (low) boss.size - upper else upper; val v0 = if (low) upper else 0; val cols = if (e == 0) boss.size else boss.size / 2; val u0 = if (e > 0) boss.size / 2 else 0
                p.pushMatrix(); p.translate(e * apart, c + (if (low) gap / 2 else -gap / 2)); p.rotate(e * apart * 0.7f); p.scale(cell, cell); p.translate(u0 - boss.size / 2f, if (low) 0f else -upper.toFloat())
                for ((k, layer) in boss.layers.withIndex()) g.blit(RenderPipelines.GUI_TEXTURED, layer, 0, 0, boss.u.toFloat() + u0, boss.v.toFloat() + v0, cols, rows, 64, boss.height, al(if (k == 0) Colors.lerp(WHITE, 0xFFFF2B45.toInt(), 0.2f) else WHITE, seen)); p.popMatrix() } }
        mesh { disc(0f, c, 0.4f, 0.4f, al(BLACK, 0.7f * seen), al(BLACK, 0f)) }
        jaws(false)
        // teeth on both edges
        fun DyeDrop.Mesh.teeth() { if (won && v > 0.02f) return; for (i in 0 until 6) { val x = (i - 2.5f) * 0.062f; val l = 0.038f * min(1f, gap / 0.08f) + 0.006f; triangle(x - 0.02f, c - gap / 2, x + 0.02f, c - gap / 2, x, c - gap / 2 + l, al(0xFFF3E9D2.toInt(), seen)); triangle(x - 0.02f, c + gap / 2, x + 0.02f, c + gap / 2, x, c + gap / 2 - l, al(0xFFF3E9D2.toInt(), seen)) } }
        if (v < 0.05f) item(show.stack, quiet(0.006f) * q * sin(t * 57f), cy + 0.02f * q, 0.27f - 0.07f * q)
        mesh { teeth() }; jaws(true)
        if (boss.layers.size > 1 || v < 0) mesh { for (e in listOf(-1f, 1f)) if (!won || v < 0) disc(e * cell * 2.5f, c - gap / 2 - cell * 0.6f, cell * 1.9f, cell * 1.2f, al(boss.glow, 0.5f * seen), al(boss.glow, 0f), 24) }
        if (v < 0) return
        if (won) {
            // the cut, two halves, and each half becomes a whole one
            val heal = ramp(v, 0.3f, 0.5f); val x = 0.03f * ramp(v, 0f, 0.1f) + 0.17f * out(v, 0.1f, 0.6f)
            if (heal < 1) for (e in listOf(0, 1)) slice(show.stack, if (e == 0) -x else x, cy + 0.01f, 0.2f + 0.04f * heal, e * 8, 0, 8 + e * 8, 16)
            if (heal > 0) pair(show, t, cy, x, 0.25f, 0.8f + 0.2f * pop(v, 0.3f, 0.6f))
            mesh { val b = 1 - ramp(v, 0.1f, 0.4f); if (b > 0) for ((w, col) in listOf(0.03f to al(GOLD, 0.6f * b), 0.01f to al(WHITE, b))) quad(0f, cy - 0.42f, w, cy, 0f, cy + 0.42f * ramp(v, 0f, 0.06f), -w, cy, col)
                for (e in listOf(-1f, 1f)) { star(e * x, cy, 0.2f * kick(v, 0.3f, 0.35f), WHITE, kick(v, 0.3f, 0.35f)); burst(v, e * 0.05f, cy, intArrayOf(GOLD, boss.glow, 0xFF2A0A12.toInt()), 34, 0.8f) } }
        } else mesh { burst(v - 0.03f, 0f, c, intArrayOf(0xFFF3E9D2.toInt(), 0xFFFF2B45.toInt(), boss.glow), 70, 0.8f); if (chew > 0) for (i in 0 until 12) { val u = (v * 1.6f + rnd(i, 1)) % 1f; diamond((rnd(i, 2) - 0.5f) * 0.32f, c + 0.02f + 0.28f * u * u, 0.006f * (1 - u), al(0xFFF3E9D2.toInt(), 1 - u), 1.3f) } }
    }

    /** Corpses: ice closes around the item. The block breaks into two full ones, or to splinters with it. */
    private fun Canvas.corpseTwist(show: Show, t: Float, cy: Float, fade: Float) {
        val v = t - VERDICT; val won = show.helmet == true; val q = out(t, TWIST, TWIST + 0.7f); val crack = ramp(t, TWIST + 0.6f, VERDICT); val h = 0.19f; val w = 0.18f; val sh = quiet(0.007f) * crack
        /** One block, from x0 to x1 of the whole, moved by dx. */
        fun DyeDrop.Mesh.ice(x0: Float, x1: Float, dx: Float, a: Float) { val top = cy - h * q; val low = cy + h; val d = 0.035f
            quad(dx + x0, top, dx + x0, low, dx + x1, low, dx + x1, top, al(0xFFCDF1FF.toInt(), 0.62f * a), al(0xFF3F9CCF.toInt(), 0.72f * a), al(0xFF2F86BB.toInt(), 0.72f * a), al(0xFF9FDDF8.toInt(), 0.6f * a))
            quad(dx + x0, top, dx + x0 + d, top - d, dx + x1 + d, top - d, dx + x1, top, al(0xFFEFFBFF.toInt(), 0.9f * a)); quad(dx + x1, top, dx + x1 + d, top - d, dx + x1 + d, low - d, dx + x1, low, al(0xFF6FC3EC.toInt(), 0.85f * a), al(0xFF6FC3EC.toInt(), 0.85f * a), al(0xFF1F6A9A.toInt(), 0.85f * a), al(0xFF1F6A9A.toInt(), 0.85f * a))
            for (i in 0..1) quad(dx + x0 + 0.03f + i * 0.04f, top + 0.02f, dx + x0 + 0.02f + i * 0.04f, low - 0.02f, dx + x0 + 0.035f + i * 0.045f, low - 0.02f, dx + x0 + 0.045f + i * 0.045f, top + 0.02f, al(WHITE, 0.35f * a), al(WHITE, 0f), al(WHITE, 0f), al(WHITE, 0.35f * a)) }
        fun DyeDrop.Mesh.cracks(dx: Float, n: Int, a: Float) { for (i in 0 until n) { var x = dx; var y = cy; var b = i * 2.4f + 0.5f; for (j in 0 until 4) { b += (rnd(i * 9 + j, 2) - 0.5f) * 1.2f; val nx = (x + cos(b) * 0.055f).coerceIn(dx - w, dx + w); val ny = (y + sin(b) * 0.055f).coerceIn(cy - h, cy + h); line(x, y, nx, ny, 0.004f, al(WHITE, a)); x = nx; y = ny } } }
        if (v < 0) { val x = sh * sin(t * 57f); item(show.stack, x, cy, 0.27f - 0.03f * q); mesh { ice(-w, w, x, q); cracks(x, (crack * 9).toInt(), 0.9f)
            for (i in 0 until 40) { val u = 1 - ramp(t, TWIST + 0.4f * rnd(i, 3), TWIST + 0.4f + 0.4f * rnd(i, 3)); if (u <= 0 || u >= 1) continue; val b = rnd(i, 1) * TAU; crystal(cos(b) * (0.2f + 0.7f * u), cy + sin(b) * (0.2f + 0.5f * u), b + PI.toFloat(), 0.06f, 0.012f, ices[i % 5], 1 - u) } }; return }
        if (won) {
            val apart = 0.22f * out(v, 0f, 0.45f); val free = v - 0.6f
            pair(show, t, cy, apart, 0.24f)
            mesh { if (free < 0) for (e in listOf(-1f, 1f)) { val open = ramp(v, 0f, 0.35f); ice(if (e < 0) -w else -w * open, if (e < 0) w * open else w, e * apart, 1f); cracks(e * apart, 3 + (6 * ramp(v, 0.3f, 0.6f)).toInt(), 0.9f) }
                line(0f, cy - h - 0.1f, 0f, cy + h + 0.1f, 0.02f, al(WHITE, kick(v, 0f, 0.25f))); burst(v, 0f, cy, ices, 40, 0.8f); for (e in listOf(-1f, 1f)) { shock(free, e * apart, cy, pale, 0.45f); burst(free, e * apart, cy, ices, 60, 0.9f) } }
        } else {
            // the item breaks up with the ice, sixteen pieces of it
            val gone = 1 - ramp(v, 0.5f, 1.2f)
            if (gone > 0) for (i in 0 until 16) { val cx = i % 4; val r = i / 4; val dx = (cx - 1.5f) * 0.06f; val dy = (r - 1.5f) * 0.06f; val sp = 1.5f + 2.5f * rnd(i, 1); slice(show.stack, dx * sp * v, cy + dy * sp * v - 0.25f * v * rnd(i, 2) + 1.25f * v * v, 0.24f * (0.5f + 0.5f * gone), cx * 4, r * 4, cx * 4 + 4, r * 4 + 4) }
            mesh { shock(v, 0f, cy, pale); burst(v, 0f, cy, ices, 90, 1.1f); if (v < 1.4f) for (i in 0 until 40) { val b = rnd(i, 6) * TAU; val sp = 0.3f + 0.9f * rnd(i, 7); val z = (0.014f + 0.03f * rnd(i, 8)) * (1 - ramp(v, 0.7f, 1.4f)); val r = rnd(i, 9) * 6 + v * 7; val x = cos(b) * sp * v; val y = cy + sin(b) * sp * v - 0.15f * v + 1.1f * v * v
                triangle(x + cos(r) * z, y + sin(r) * z, x + cos(r + 2.2f) * z, y + sin(r + 2.2f) * z, x + cos(r + 4f) * z, y + sin(r + 4f) * z, al(Colors.lerp(0xFF4AA5D6.toInt(), WHITE, rnd(i, 5)), 0.85f)) } }
        }
    }

    /** Nucleus: the item becomes the core. It splits like an atom, or falls into a black hole. */
    private fun Canvas.nucleusTwist(show: Show, t: Float, cy: Float, fade: Float) {
        val v = t - VERDICT; val q = tension(t)
        if (v < 0) { mesh { disc(0f, cy, 0.2f + 0.1f * q, 0.2f + 0.1f * q, al(WHITE, 0.75f * q), al(show.tint(t, mauve), 0f)); for (i in 0 until 40) { val u = 1 - (t * 1.3f + rnd(i, 1)) % 1f; val b = rnd(i, 2) * TAU + u; line(cos(b) * 0.6f * u, cy + sin(b) * 0.5f * u, cos(b) * (0.6f * u + 0.06f), cy + sin(b) * (0.5f * u + 0.05f), 0.003f, al(gems[i % 5], (1 - u) * q), al(gems[i % 5], 0f)) } }
            item(show.stack, quiet(0.009f) * q * sin(t * 71f), cy + quiet(0.009f) * q * cos(t * 59f), 0.25f, 0f, 1 + quiet(0.25f) * q * sin(t * 26f)); return }
        if (show.helmet == true) { val x = 0.29f * out(v, 0f, 0.6f)
            mesh { nova(v, cy, fade); val a = 1 - ramp(v, 0.25f, 0.7f); if (a > 0) for (k in 0..2) { var px = -x; var py = cy; for (i in 1..8) { val nx = -x + 2 * x * i / 8; val ny = cy + (if (i == 8) 0f else (rnd((t * 20).toInt() * 9 + i + k * 40, 3) - 0.5f) * 0.12f); line(px, py, nx, ny, 0.007f, al(Colors.lerp(gems[k], WHITE, 0.6f), a)); px = nx; py = ny } }
                for (e in listOf(-1f, 1f)) disc(e * x, cy, 0.17f, 0.17f, al(WHITE, 0.5f * fade), al(mauve, 0f)) }
            pair(show, t, cy, x, 0.21f); return }
        val r = 0.105f * out(v, 0f, 0.35f) * (1 - ease(v, 1.35f, 1.6f)); val d = ramp(v, 0.1f, 0.85f)
        mesh { // the ring of light around the hole, its far half first
            disc(0f, cy, r * 3.2f, r * 3.2f, al(0xFF7A3FD0.toInt(), 0.55f), al(0xFF7A3FD0.toInt(), 0f))
            for (i in 0 until 48) { val b = i * TAU / 48 + v * 5; val b2 = b + TAU / 48; for (k in 0..2) { val z = r * (1.5f + 0.4f * k); line(cos(b) * z, cy + sin(b) * z * 0.32f, cos(b2) * z, cy + sin(b2) * z * 0.32f, 0.012f - 0.002f * k, al(Colors.lerp(gems[(i / 10) % 5], WHITE, 0.4f - 0.15f * k), 0.75f - 0.15f * k)) } } }
        if (d < 1) { val b = 0.6f + d * d * 9; val z = 0.24f * (1 - d); item(show.stack, cos(b) * z * ramp(d, 0f, 0.15f), cy + sin(b) * z * 0.5f * ramp(d, 0f, 0.15f), 0.25f * (1 - d).pow(0.7f), b, 1 + 1.1f * d) }
        mesh { disc(0f, cy, r, r, al(BLACK, 1f), al(BLACK, 1f), 56); ring(0f, cy, r, r, 0.008f, al(0xFFF3D9FF.toInt(), if (r > 0.004f) 1f else 0f))
            for (i in 0 until 48) { val b = i * TAU / 48 + v * 5; val b2 = b + TAU / 48; if (sin(b) < 0) continue; for (k in 0..2) { val z = r * (1.5f + 0.4f * k); line(cos(b) * z, cy + sin(b) * z * 0.32f, cos(b2) * z, cy + sin(b2) * z * 0.32f, 0.012f - 0.002f * k, al(Colors.lerp(gems[(i / 10) % 5], WHITE, 0.5f - 0.15f * k), 0.9f - 0.15f * k)) } }
            for (i in 0 until 60) { val u = 1 - (v * 0.9f + rnd(i, 1)) % 1f; val b = rnd(i, 2) * TAU + (1 - u) * 4; val z = r + 0.55f * u; diamond(cos(b) * z, cy + sin(b) * z * 0.6f, 0.005f * u, al(gems[i % 5], (1 - u) * ramp(r, 0f, 0.05f))) }
            star(0f, cy, 0.3f * kick(v, 1.58f, 0.45f), WHITE, kick(v, 1.58f, 0.45f)); shock(v - 1.58f, 0f, cy, mauve, 0.5f) }
    }
}

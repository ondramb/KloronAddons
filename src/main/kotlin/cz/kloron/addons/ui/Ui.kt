package cz.kloron.addons.ui

import cz.kloron.addons.config.Config
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor

/** One colour scheme (ARGB). */
class Palette(
    val name: String,
    val panel: Int, val panelBorder: Int,
    val surface: Int, val surfaceHover: Int, val surfaceBorder: Int,
    val slot: Int, val slotBorder: Int,
    val text: Int, val textDim: Int, val textMuted: Int,
    /** Light themes draw dark text without shadow and use a pale field colour for inputs. */
    val light: Boolean = false,
    /** Background of small inputs on light themes (dark themes use the slot colour). */
    val field: Int = 0,
)

private fun c(v: Long) = v.toInt()

/**
 * Colours used while drawing. The settings menu and the storage window can each have their own
 * theme, so every window calls [useMenu] or [useStorage] at the start of its frame.
 *
 * Themes are saved by name, so the order here can change freely. Light themes keep their slots
 * mid-tone, so the white stack counts drawn by vanilla stay readable.
 */
object Theme {
    val palettes = listOf(
        // ---- neutral darks
        Palette("Midnight", c(0xF2141419), c(0xFF2A2A33), c(0xFF1C1C23), c(0xFF25252E), c(0xFF30303A),
            c(0xFF111116), c(0xFF26262E), c(0xFFF1F1F4), c(0xFFA1A1AA), c(0xFF6B6B76)),
        Palette("Graphite", c(0xF21E1E1E), c(0xFF353535), c(0xFF282828), c(0xFF323232), c(0xFF3D3D3D),
            c(0xFF1A1A1A), c(0xFF313131), c(0xFFF5F5F5), c(0xFFB0B0B0), c(0xFF7A7A7A)),
        Palette("High Contrast", c(0xFF000000), c(0xFFFFFFFF), c(0xFF000000), c(0xFF262626), c(0xFFBFBFBF),
            c(0xFF000000), c(0xFF9A9A9A), c(0xFFFFFFFF), c(0xFFEDEDED), c(0xFFC8C8C8)),
        Palette("Abyss", c(0xF5050506), c(0xFF1C1C20), c(0xFF0C0C0E), c(0xFF151518), c(0xFF232328),
            c(0xFF000000), c(0xFF1A1A1E), c(0xFFFAFAFA), c(0xFF9B9BA3), c(0xFF5E5E66)),
        // ---- cool
        Palette("Ocean", c(0xF20F172A), c(0xFF1E293B), c(0xFF16213A), c(0xFF1E2B47), c(0xFF283653),
            c(0xFF0B1222), c(0xFF1C2740), c(0xFFF1F5F9), c(0xFF94A3B8), c(0xFF64748B)),
        Palette("Frost", c(0xF22E3440), c(0xFF434C5E), c(0xFF3B4252), c(0xFF434C5E), c(0xFF4C566A),
            c(0xFF272C36), c(0xFF3F4757), c(0xFFECEFF4), c(0xFFC0C8D6), c(0xFF8A94A8)),
        Palette("Forest", c(0xF20F1A14), c(0xFF22362A), c(0xFF15241B), c(0xFF1C3024), c(0xFF29402F),
            c(0xFF0A130E), c(0xFF1F3125), c(0xFFEEF6F0), c(0xFF9DB5A5), c(0xFF65806D)),
        // ---- colourful darks
        Palette("Amethyst", c(0xF2181226), c(0xFF2F2448), c(0xFF211932), c(0xFF2A2040), c(0xFF372A52),
            c(0xFF120D1D), c(0xFF2A2042), c(0xFFF4F0FB), c(0xFFB3A6CC), c(0xFF7D6F99)),
        Palette("Sakura", c(0xF2211419), c(0xFF3D2530), c(0xFF2B1A21), c(0xFF36212A), c(0xFF452B37),
            c(0xFF180E12), c(0xFF35202A), c(0xFFFBF0F4), c(0xFFCCA7B6), c(0xFF94707F)),
        Palette("Crimson", c(0xF21C0F11), c(0xFF3A1E22), c(0xFF261416), c(0xFF311A1D), c(0xFF422327),
            c(0xFF140A0B), c(0xFF311B1E), c(0xFFFAEFEF), c(0xFFC7A3A6), c(0xFF8F6A6E)),
        Palette("Ember", c(0xF21C140D), c(0xFF3A2A1A), c(0xFF261B12), c(0xFF312318), c(0xFF422F1F),
            c(0xFF140E09), c(0xFF31231A), c(0xFFFBF3EA), c(0xFFC9B094), c(0xFF917A62)),
        Palette("Mocha", c(0xF2201A17), c(0xFF3B312B), c(0xFF2A221E), c(0xFF342A25), c(0xFF433730),
            c(0xFF17120F), c(0xFF342A24), c(0xFFF5EEE8), c(0xFFC2B2A6), c(0xFF8C7C70)),
        // ---- light
        Palette("Light", c(0xF7F4F4F7), c(0xFFD4D4DC), c(0xFFFFFFFF), c(0xFFF0F0F5), c(0xFFDCDCE3),
            c(0xFFA9ABB7), c(0xFF9496A3), c(0xFF18181B), c(0xFF52525B), c(0xFF8A8A94), light = true, field = c(0xFFE8E8EE)),
        Palette("Paper", c(0xF7F6F1E7), c(0xFFDDD3C0), c(0xFFFFFCF5), c(0xFFF3EDE1), c(0xFFE3D9C6),
            c(0xFFB3A891), c(0xFF9C917B), c(0xFF2B2418), c(0xFF5E5442), c(0xFF8F8470), light = true, field = c(0xFFEDE5D5)),
        Palette("Mint", c(0xF7EEF6F2), c(0xFFC9DDD3), c(0xFFFBFFFD), c(0xFFE8F3ED), c(0xFFD3E6DB),
            c(0xFF98B3A5), c(0xFF83A092), c(0xFF14261D), c(0xFF44594E), c(0xFF7A8F84), light = true, field = c(0xFFE0EEE6)),
    )

    /** Theme names offered in the settings: the built-in palettes, then "Custom". */
    val names get() = palettes.map { it.name } + "Custom"

    private var palette = palettes[0]
    private var accentColor = 0xFF8B5CF6.toInt()
    private var opacity = 1f

    /** Index of the "Custom" theme in the theme lists (it comes after all built-in palettes). */
    val customIndex get() = palettes.size

    /** Built-in palette, or the one made from the Custom Theme options. */
    fun paletteAt(index: Int): Palette = if (index >= palettes.size) customPalette() else palettes[index.coerceAtLeast(0)]

    private var customKey = 0L
    private var customCache: Palette? = null

    /** The "Custom" theme: every colour is derived from three picked colours and a contrast level. */
    fun customPalette(): Palette {
        val bg = Config.customBackground.value or (0xFF shl 24)
        val slot = Config.customSlot.value or (0xFF shl 24)
        val text = Config.customText.value or (0xFF shl 24)
        val contrast = Config.customContrast.value
        val key = (bg.toLong() and 0xFFFFFF) xor ((slot.toLong() and 0xFFFFFF) shl 24) xor ((text.toLong() and 0xFFFFFF) shl 40) xor (contrast.toLong() shl 60)
        customCache?.let { if (key == customKey) return it }
        val light = Colors.luminance(bg) > 0.5f
        val toward = if (light) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        val step = 0.012f * contrast
        val p = Palette(
            "Custom",
            Colors.withAlpha(bg, 0xF2), Colors.lerp(bg, toward, step * 3.2f),
            Colors.lerp(bg, toward, step), Colors.lerp(bg, toward, step * 1.7f), Colors.lerp(bg, toward, step * 3.6f),
            slot, Colors.lerp(slot, toward, 0.12f),
            text, Colors.lerp(text, bg, 0.3f), Colors.lerp(text, bg, 0.52f),
            light = light, field = Colors.lerp(bg, toward, 0.06f),
        )
        customKey = key
        customCache = p
        return p
    }

    /** Colours of the settings menu. */
    fun useMenu() {
        palette = paletteAt(Config.menuTheme.value)
        accentColor = Config.menuAccent.value
        opacity = 1f
    }

    /** Colours of the storage window (also used by themed chest menus). */
    fun useStorage() {
        val t = Config.storageTheme.value
        palette = paletteAt(if (t == 0) Config.menuTheme.value else t - 1)
        accentColor = if (Config.storageUseMenuAccent.value) Config.menuAccent.value else Config.storageAccent.value
        opacity = Config.storageOpacity.value / 100f
    }

    /**
     * For boxes behind text coloured by the server (tooltips, the scoreboard): Hypixel writes white and
     * grey text, which can't be read on a light background, so light themes fall back to a dark one here.
     */
    fun useMenuForServerText() {
        useMenu()
        if (palette.light) palette = palettes[0]
    }

    /** Settings preview of the Custom Theme category: the custom palette, whatever theme is picked. */
    fun useCustomPreview() {
        palette = customPalette()
    }

    /** The accent colour with the chosen effect applied (Static / Pulse / Rainbow). */
    private fun animatedAccent(): Int {
        val effect = Config.accentEffect.value
        if (effect == 0 || Access.reduceMotion) return accentColor
        val period = 13f - Config.accentSpeed.value          // seconds for one full cycle: 12 (slow) .. 3 (fast)
        val t = (System.currentTimeMillis() % (period * 1000).toLong()) / (period * 1000f)
        return when (effect) {
            1 -> Colors.lerp(accentColor, Config.accentSecond.value or (0xFF shl 24), (1f - kotlin.math.cos(t * 2 * Math.PI.toFloat())) / 2f)
            else -> Colors.hsv(t, 0.62f, 0.96f)
        }
    }

    /** Darkening of the game behind our windows, from the "Background dim" option (0 = none). */
    @JvmStatic
    fun backdrop(): Int = Colors.withAlpha(0x080810, Config.dimStrength.value * 23)

    val PANEL get() = Colors.alpha(palette.panel, opacity)
    val PANEL_BORDER get() = palette.panelBorder
    val SURFACE get() = Colors.alpha(palette.surface, opacity)
    val SURFACE_HOVER get() = Colors.alpha(palette.surfaceHover, opacity)
    val SURFACE_BORDER get() = palette.surfaceBorder
    val SLOT get() = Colors.alpha(palette.slot, opacity)
    val SLOT_BORDER get() = palette.slotBorder
    /** Background of small input controls (selectors, value badges). */
    val FIELD get() = if (isLight) palette.field else SLOT
    val TEXT get() = palette.text
    val TEXT_DIM get() = palette.textDim
    val TEXT_MUTED get() = palette.textMuted
    val ENDER get() = Config.storageEnderColor.value
    val BACKPACK get() = Config.storageBackpackColor.value
    val accent get() = animatedAccent()
    val isLight get() = palette.light
}

object Colors {
    fun alpha(color: Int, alpha: Float): Int {
        val a = ((color ushr 24 and 0xFF) * alpha.coerceIn(0f, 1f)).toInt()
        return (a shl 24) or (color and 0xFFFFFF)
    }

    fun withAlpha(color: Int, alpha: Int) = (alpha.coerceIn(0, 255) shl 24) or (color and 0xFFFFFF)

    /** Perceived brightness 0..1. */
    fun luminance(color: Int): Float {
        val r = (color ushr 16 and 0xFF) / 255f; val g = (color ushr 8 and 0xFF) / 255f; val b = (color and 0xFF) / 255f
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    /** Opaque colour from hue (0..1, wraps), saturation and value. */
    /** A colour as it is shown now: [cz.kloron.addons.config.RAINBOW] cycles through every hue. */
    @JvmStatic
    fun live(c: Int): Int = if (c == cz.kloron.addons.config.RAINBOW) hsv(System.currentTimeMillis() % 3000 / 3000f, 0.75f, 1f) else c

    fun hsv(hue: Float, s: Float, v: Float): Int {
        val h = ((hue % 1f) + 1f) % 1f * 6f
        val i = h.toInt()
        val f = h - i
        val p = v * (1 - s); val q = v * (1 - s * f); val t = v * (1 - s * (1 - f))
        val (r, g, b) = when (i) {
            0 -> Triple(v, t, p); 1 -> Triple(q, v, p); 2 -> Triple(p, v, t)
            3 -> Triple(p, q, v); 4 -> Triple(t, p, v); else -> Triple(v, p, q)
        }
        return (0xFF shl 24) or ((r * 255).toInt() shl 16) or ((g * 255).toInt() shl 8) or (b * 255).toInt()
    }

    fun lerp(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        fun ch(shift: Int) = ((a ushr shift and 0xFF) + ((b ushr shift and 0xFF) - (a ushr shift and 0xFF)) * k).toInt()
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}

/** Small drawing helpers on top of vanilla's GuiGraphicsExtractor. */
object Draw {
    /** Filled rectangle with 1px cut corners - reads as "rounded" at Minecraft's pixel scale. */
    fun round(g: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, color: Int) {
        if (w <= 2 || h <= 2 || Config.cornerStyle.value == 1) return g.fill(x, y, x + w, y + h, color)
        g.fill(x + 1, y, x + w - 1, y + h, color)
        g.fill(x, y + 1, x + 1, y + h - 1, color)
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, color)
    }

    /** Rounded rectangle with a 1px border. */
    fun roundBordered(g: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, fill: Int, border: Int) {
        if (w <= 4 || h <= 4) return round(g, x, y, w, h, border)
        // the border is drawn as a frame (not under the fill), so see-through fills stay clean
        val c = if (Config.cornerStyle.value == 1) 0 else 1
        g.fill(x + c, y, x + w - c, y + 1, border)
        g.fill(x + c, y + h - 1, x + w - c, y + h, border)
        g.fill(x, y + 1, x + 1, y + h - 1, border)
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, border)
        if (c == 1) {
            g.fill(x + 1, y + 1, x + 2, y + 2, border)
            g.fill(x + w - 2, y + 1, x + w - 1, y + 2, border)
            g.fill(x + 1, y + h - 2, x + 2, y + h - 1, border)
            g.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, border)
        }
        round(g, x + 1, y + 1, w - 2, h - 2, fill)
    }

    fun text(g: GuiGraphicsExtractor, s: String, x: Int, y: Int, color: Int, shadow: Boolean = false) =
        g.text(Minecraft.getInstance().font, s, x, y, color, shadow)

    fun centered(g: GuiGraphicsExtractor, s: String, cx: Int, y: Int, color: Int) {
        val font = Minecraft.getInstance().font
        g.text(font, s, cx - font.width(s) / 2, y, color, false)
    }

    fun width(s: String) = Minecraft.getInstance().font.width(s)

    /** Cuts the string so it fits into [maxWidth] pixels, adding "…" when shortened. */
    fun ellipsize(s: String, maxWidth: Int): String {
        val font = Minecraft.getInstance().font
        if (font.width(s) <= maxWidth) return s
        var out = s
        while (out.isNotEmpty() && font.width("$out…") > maxWidth) out = out.dropLast(1)
        return "$out…"
    }
}

fun inRect(mx: Double, my: Double, x: Int, y: Int, w: Int, h: Int) = mx >= x && mx < x + w && my >= y && my < y + h
fun inRect(mx: Int, my: Int, x: Int, y: Int, w: Int, h: Int) = mx >= x && mx < x + w && my >= y && my < y + h

/** Frame-rate independent value that eases toward a target (used for hover fades and smooth scrolling). */
class Anim(initial: Float = 0f, private val speed: Float = 14f) {
    var value = initial
        private set
    var target = initial
    private var last = System.nanoTime()

    fun update(): Float {
        val now = System.nanoTime()
        val dt = ((now - last) / 1_000_000_000.0).toFloat().coerceAtMost(0.1f)
        last = now
        if (!Config.animations.value || Access.reduceMotion) {
            value = target
            return value
        }
        value += (target - value) * (1f - kotlin.math.exp(-speed * dt))
        if (kotlin.math.abs(target - value) < 0.001f) value = target
        return value
    }

    fun snap(v: Float) { value = v; target = v }
}

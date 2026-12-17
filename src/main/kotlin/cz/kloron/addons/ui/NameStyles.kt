package cz.kloron.addons.ui

import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style as McStyle
import kotlin.math.abs
import kotlin.math.sin

/**
 * Animated name styles for KloronAddons users in the tab list. A style travels as a short code
 * ("rainbow", "gold-b"); every client draws it itself, so only known codes do anything.
 */
object NameStyles {
    /** [color]: the colour of letter [i] of [n] at time [t] in seconds. */
    class Look(val key: String, val label: String, val color: (i: Int, n: Int, t: Double) -> Int)

    private fun wave(a: Int, b: Int) = { i: Int, _: Int, t: Double -> Colors.lerp(a, b, ((sin(t * 3 - i * 0.6) + 1) / 2).toFloat()) and 0xFFFFFF }
    private fun shimmer(base: Int, shine: Int) = { i: Int, n: Int, t: Double ->
        val pos = t * 8 % (n + 8) - 4 // a bright band sweeping over the name
        Colors.lerp(base, shine, (1 - abs(i - pos) / 2.5).coerceIn(0.0, 1.0).toFloat()) and 0xFFFFFF
    }

    val styles = listOf(
        Look("none", "Normal") { _, _, _ -> -1 },
        Look("rainbow", "Rainbow") { i, _, t -> Colors.hsv(((t * 0.3 + i * 0.07) % 1.0).toFloat(), 0.75f, 1f) and 0xFFFFFF },
        Look("gold", "Gold shimmer", shimmer(0xFFFFAA00.toInt(), 0xFFFFFFCC.toInt())),
        Look("ice", "Ice shimmer", shimmer(0xFF55FFFF.toInt(), 0xFFFFFFFF.toInt())),
        Look("fire", "Fire", wave(0xFFFF3300.toInt(), 0xFFFFDD00.toInt())),
        Look("toxic", "Toxic", wave(0xFF00AA00.toInt(), 0xFF88FF44.toInt())),
        Look("galaxy", "Galaxy", wave(0xFF7A00FF.toInt(), 0xFFFF55FF.toInt())),
        Look("ocean", "Ocean", wave(0xFF0055FF.toInt(), 0xFF55FFFF.toInt())),
        Look("pulse", "Red pulse") { _, _, t -> Colors.lerp(0xFFFF5555.toInt(), 0xFF660000.toInt(), ((sin(t * 4) + 1) / 2).toFloat()) and 0xFFFFFF },
        Look("blink", "Blink") { _, _, t -> if ((t * 2).toInt() % 2 == 0) 0xFFFFFF else 0x555555 },
    )
    val fonts = listOf("Normal", "Bold", "Italic", "Bold italic")
    private val fontKeys = listOf("", "b", "i", "bi")

    /** "rainbow-b" for Rainbow in bold; "none" for a plain name; "-x" at the end hides the KloronAddons icon. */
    fun code(style: Int, font: Int, hideIcon: Boolean = false, rank: Boolean = false): String =
        (if (style <= 0 && font <= 0) "none" else styles[style.coerceIn(styles.indices)].key + fontKeys[font.coerceIn(fontKeys.indices)].let { if (it.isEmpty()) "" else "-$it" }) +
            (if (hideIcon) "-x" else "") + (if (rank) "-r" else "")

    /** Whether the user with style [code] shows the KloronAddons icon. */
    fun showsIcon(code: String?) = code == null || "x" !in code.split('-').drop(1)

    /** Whether the user with style [code] wants their rank ("[MVP+]") in chat styled too. */
    fun stylesRank(code: String) = "r" in code.split('-').drop(1)

    /** [component] with the characters [range] drawn in the style [code]; unknown codes change nothing. */
    fun apply(component: Component, range: IntRange, code: String): Component {
        val key = code.substringBefore('-')
        val font = code.substringAfter('-', "")
        val style = styles.firstOrNull { it.key == key } ?: return component
        if (style.key == "none" && font.isEmpty()) return component
        val (text, chars) = LevelColors.flatten(component)
        if (range.last >= text.length) return component
        for (i in range) chars[i] = restyle(code, i - range.first, range.count(), chars[i])
        return LevelColors.rebuild(text.toString(), chars)
    }

    /** Letter [i] of a name [n] letters long, drawn in the style [code] right now. */
    fun restyle(code: String, i: Int, n: Int, base: McStyle): McStyle {
        val style = styles.firstOrNull { it.key == code.substringBefore('-') } ?: return base
        val font = code.substringAfter('-', "")
        var s = base
        if (style.key != "none") s = s.withColor(style.color(i, n, Access.clock() / 1000.0))
        if ('b' in font) s = s.withBold(true)
        if ('i' in font) s = s.withItalic(true)
        return s
    }
}

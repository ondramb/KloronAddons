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
        Look("sunset", "Sunset", wave(0xFFFF7700.toInt(), 0xFFFF3399.toInt())),
        Look("cherry", "Cherry shimmer", shimmer(0xFFFF66AA.toInt(), 0xFFFFFFFF.toInt())),
        Look("mint", "Mint", wave(0xFF00DD88.toInt(), 0xFF99FFEE.toInt())),
        Look("royal", "Royal", wave(0xFF3344FF.toInt(), 0xFFFFCC33.toInt())),
        Look("aurora", "Aurora", wave(0xFF33FF99.toInt(), 0xFFAA44FF.toInt())),
        Look("lava", "Lava", wave(0xFFAA0000.toInt(), 0xFFFF8800.toInt())),
        Look("emerald", "Emerald shimmer", shimmer(0xFF00AA44.toInt(), 0xFFCCFFDD.toInt())),
        Look("custom", "Custom colours") { _, _, _ -> -1 }, // stands for "c<hex><hex>", see look()
    )

    private val customCode = Regex("^c([0-9a-f]{6})([0-9a-f]{6})$")

    /** The look for the key part of a code: a named style or "c7a00ff9c16ff" (a wave between two colours). */
    private fun look(key: String): Look? {
        customCode.find(key)?.let { m ->
            val a = m.groupValues[1].toInt(16) or 0xFF000000.toInt()
            val b = m.groupValues[2].toInt(16) or 0xFF000000.toInt()
            return Look(key, "Custom", wave(a, b))
        }
        return styles.firstOrNull { it.key == key && it.key != "custom" }
    }
    val fonts = listOf("Normal", "Bold", "Italic", "Bold italic")
    private val fontKeys = listOf("", "b", "i", "bi")

    /** "rainbow-b" for Rainbow in bold; "none" for a plain name; "-x" at the end hides the KloronAddons icon. */
    fun code(style: Int, font: Int, hideIcon: Boolean = false, rank: Boolean = false, color1: Int = 0, color2: Int = 0): String =
        (if (style <= 0 && font <= 0) "none" else styles[style.coerceIn(styles.indices)].key
            .let { if (it == "custom") "c%06x%06x".format(color1 and 0xFFFFFF, color2 and 0xFFFFFF) else it } +
            fontKeys[font.coerceIn(fontKeys.indices)].let { if (it.isEmpty()) "" else "-$it" }) +
            (if (hideIcon) "-x" else "") + (if (rank) "-r" else "")

    /** Whether the user with style [code] shows the KloronAddons icon. */
    fun showsIcon(code: String?) = code == null || "x" !in code.split('-').drop(1)

    /** Whether the user with style [code] wants their rank ("[MVP+]") in chat styled too. */
    fun stylesRank(code: String) = "r" in code.split('-').drop(1)

    /** [component] with the characters [range] drawn in the style [code]; unknown codes change nothing. */
    fun apply(component: Component, range: IntRange, code: String): Component {
        val key = code.substringBefore('-')
        val font = code.substringAfter('-', "")
        val style = look(key) ?: return component
        if (style.key == "none" && font.isEmpty()) return component
        val (text, chars) = LevelColors.flatten(component)
        if (range.last >= text.length) return component
        for (i in range) chars[i] = restyle(code, i - range.first, range.count(), chars[i])
        return LevelColors.rebuild(text.toString(), chars)
    }

    /** Letter [i] of a name [n] letters long, drawn in the style [code] right now. */
    fun restyle(code: String, i: Int, n: Int, base: McStyle): McStyle {
        val style = look(code.substringBefore('-')) ?: return base
        val font = code.substringAfter('-', "")
        var s = base
        if (style.key != "none") s = s.withColor(style.color(i, n, Access.clock() / 1000.0))
        if ('b' in font) s = s.withBold(true)
        if ('i' in font) s = s.withItalic(true)
        return s
    }
}

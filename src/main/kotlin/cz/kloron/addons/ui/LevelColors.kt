package cz.kloron.addons.ui

import cz.kloron.addons.config.Config
import cz.kloron.addons.util.Hypixel
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.Style
import java.util.Optional

/**
 * New colours for high SkyBlock levels in the tab list (and optionally chat).
 *
 * Hypixel's prefix colours change every 40 levels and end with dark red at 480. This continues
 * the same 40-level steps, in one of several colour sets. Only the colour of the number in "[613]" is changed, on this client;
 * nobody else sees it and nothing is sent anywhere.
 */
object LevelColors {
    sealed class Tier(val name: String) {
        class Solid(name: String, val rgb: Int) : Tier(name)
        class Gradient(name: String, val from: Int, val to: Int) : Tier(name)
        /** Two colours that slowly flow across the digits. */
        class Wave(name: String, val from: Int, val to: Int) : Tier(name)
        class Rainbow(name: String = "Rainbow", val saturation: Float = 0.6f) : Tier(name)
    }

    class ColorSet(val name: String, val tiers: List<Tier>)

    /** First level of each new tier: every 40 levels after Hypixel's last colour (dark red, 480). */
    val levels = listOf(520, 560, 600, 640, 680, 720, 760)

    /** Colour sets the player can pick from. Each has one tier per entry in [levels]. */
    val sets: List<ColorSet> = listOf(
        ColorSet("Classic", listOf(
            Tier.Solid("Rose", 0xFF4D8D), Tier.Solid("Orange", 0xFF8A1C), Tier.Solid("Lavender", 0xB69CFF),
            Tier.Gradient("Sunset", 0xFFAA00, 0xFF4D8D), Tier.Gradient("Lagoon", 0x55FFFF, 0x7B68FF),
            Tier.Gradient("Toxic", 0xC6FF3D, 0x3DFFB0), Tier.Rainbow(),
        )),
        ColorSet("Neon", listOf(
            Tier.Solid("Hot Pink", 0xFF3DA5), Tier.Solid("Lime", 0xB8FF1F), Tier.Solid("Electric", 0x2EA8FF),
            Tier.Gradient("Synthwave", 0xFF2ED1, 0x2EE6FF), Tier.Gradient("Laser", 0xB8FF1F, 0xFFE600),
            Tier.Gradient("Cyberpunk", 0xFFE600, 0xFF2ED1), Tier.Wave("Neon Pulse", 0xFF2ED1, 0x2EE6FF),
        )),
        ColorSet("Pastel", listOf(
            Tier.Solid("Peach", 0xFFB38A), Tier.Solid("Mint", 0x9DF5C4), Tier.Solid("Sky", 0xA8D8FF),
            Tier.Gradient("Cotton Candy", 0xFFB3E6, 0xA8D8FF), Tier.Gradient("Lilac", 0xD7B8FF, 0xFFB3E6),
            Tier.Gradient("Sorbet", 0xFFE29A, 0xFFB38A), Tier.Rainbow("Soft Rainbow", 0.35f),
        )),
        ColorSet("Inferno", listOf(
            Tier.Solid("Ember", 0xFF7417), Tier.Gradient("Hellfire", 0xFF2E63, 0xFFB000),
            Tier.Gradient("Lava", 0xFF3300, 0xFFD000), Tier.Gradient("Blue Flame", 0x2E7BFF, 0x9FE8FF),
            Tier.Gradient("Brimstone", 0x8B1EFF, 0xFF4D2E), Tier.Gradient("White Heat", 0xFFF4C2, 0xFF6A00),
            Tier.Wave("Wildfire", 0xFF3300, 0xFFD000),
        )),
        ColorSet("Ocean", listOf(
            Tier.Solid("Coral", 0xFF8C7A), Tier.Solid("Seafoam", 0x7DFFC0), Tier.Solid("Azure", 0x3DB8FF),
            Tier.Gradient("Reef", 0xFF8C7A, 0x1FD1C1), Tier.Gradient("Lagoon", 0x55FFFF, 0x7B68FF),
            Tier.Gradient("Deep Sea", 0x0066FF, 0x00E5FF), Tier.Wave("Aurora", 0x3DFFB0, 0x7B68FF),
        )),
        ColorSet("Royal", listOf(
            Tier.Solid("Ruby", 0xE0115F), Tier.Solid("Amethyst", 0x9B5CFF), Tier.Solid("Emerald", 0x1FE0A0),
            Tier.Gradient("Sapphire", 0x1F4FFF, 0x6FB8FF), Tier.Gradient("Crown", 0xFFD54A, 0xE0115F),
            Tier.Gradient("Regal", 0x9B5CFF, 0xFFD54A), Tier.Wave("Gold Shimmer", 0xFFB300, 0xFFF3B0),
        )),
        ColorSet("Metals", listOf(
            Tier.Gradient("Bronze", 0xE8A36B, 0xA0522D), Tier.Gradient("Copper", 0xE07B39, 0x4FD1A5),
            Tier.Gradient("Rose Gold", 0xF4B8A8, 0xE07A8B), Tier.Gradient("Titanium", 0x5B8CFF, 0xB07CFF),
            Tier.Gradient("Silver", 0xE8EEF5, 0x7FA6D6), Tier.Gradient("Electrum", 0xFFE07A, 0xC0CCDA),
            Tier.Wave("Chrome", 0x7FA6D6, 0xFFFFFF),
        )),
        ColorSet("Galaxy", listOf(
            Tier.Gradient("Nebula", 0xE36BFF, 0x6B8CFF), Tier.Gradient("Starlight", 0xFFF4B0, 0x8FB8FF),
            Tier.Gradient("Nova", 0x7B2FFF, 0xFF4DB8), Tier.Gradient("Milky Way", 0x2B5BFF, 0xC04DFF),
            Tier.Gradient("Supernova", 0xFFDD55, 0xFF3D7F), Tier.Gradient("Eclipse", 0xFF9A3D, 0x5B3DFF),
            Tier.Wave("Wormhole", 0x7B2FFF, 0x2EE6FF),
        )),
        // for colour vision deficiencies: Okabe-Ito colours, every tier differs in brightness or hue pair, nothing moves
        ColorSet("Accessible", listOf(
            Tier.Solid("Sky", 0x56B4E9), Tier.Solid("Orange", 0xE69F00), Tier.Solid("Yellow", 0xF0E442),
            Tier.Gradient("Deep Blue", 0x0072B2, 0x56B4E9), Tier.Gradient("Sunrise", 0xD55E00, 0xF0E442),
            Tier.Gradient("Orchid", 0xCC79A7, 0xFFFFFF), Tier.Gradient("Blue to Orange", 0x0072B2, 0xE69F00),
        )),
    )

    val setNames: List<String> get() = sets.map { it.name }

    /** Tiers of the colour set picked in the settings. */
    val tiers: List<Pair<Int, Tier>>
        get() = levels.zip(sets[Config.levelColorSet.value.coerceIn(0, sets.size - 1)].tiers)

    fun tierFor(level: Int): Tier? = tiers.lastOrNull { level >= it.first }?.second

    /** "[613]" near the start of the line: tab entries start with it, chat lines may have a short channel prefix. */
    private val levelRegex = Regex("\\[(\\d{1,4})]")

    @JvmStatic
    fun recolorTab(name: Component?): Component? =
        if (name == null || !Config.levelColors.value || !Hypixel.inSkyblock) name else recolor(name)

    fun recolorChat(message: Component): Component =
        if (!Config.levelColors.value || !Config.levelColorsChat.value || !Hypixel.inSkyblock) message else recolor(message)

    private fun recolor(component: Component): Component {
        val (text, styles) = flatten(component)

        val match = levelRegex.find(text) ?: return component
        if (match.range.first > 12) return component
        if (match.range.first > 0 && text[match.range.first - 1] != ' ') return component
        val level = match.groupValues[1].toIntOrNull() ?: return component
        val tier = tierFor(level) ?: return component

        val digits = match.groups[1]!!.range
        val n = digits.last - digits.first + 1
        for (i in digits) styles[i] = styles[i].withColor(colorAt(tier, i - digits.first, n))

        return rebuild(text.toString(), styles)
    }

    /** The text of [component] with each character's style; old-style "§" codes inside the text are turned into styles too. */
    fun flatten(component: Component): Pair<StringBuilder, ArrayList<Style>> {
        val styles = ArrayList<Style>()
        val text = StringBuilder()
        component.visit(FormattedText.StyledContentConsumer<Unit> { base, s ->
            var style = base
            var i = 0
            while (i < s.length) {
                val ch = s[i]
                if (ch == '§' && i + 1 < s.length) {
                    val fmt = ChatFormatting.getByCode(s[i + 1])
                    if (fmt != null) style = if (fmt == ChatFormatting.RESET) base else style.applyLegacyFormat(fmt)
                    i += 2
                    continue
                }
                styles += style
                text.append(ch)
                i++
            }
            Optional.empty()
        }, Style.EMPTY)
        return text to styles
    }

    /** Back to a component, joining neighbouring characters with the same style. */
    fun rebuild(text: String, styles: List<Style>): Component {
        val out: MutableComponent = Component.empty()
        var start = 0
        for (i in 1..text.length) {
            if (i == text.length || styles[i] != styles[start]) {
                out.append(Component.literal(text.substring(start, i)).withStyle(styles[start]))
                start = i
            }
        }
        return out
    }

    /** Colour of the [index]-th of [count] digits (gradients run across the number). */
    fun colorAt(tier: Tier, index: Int, count: Int): Int {
        val t = if (count <= 1) 0f else index / (count - 1f)
        return when (tier) {
            is Tier.Solid -> tier.rgb
            is Tier.Gradient -> Colors.lerp(tier.from or (0xFF shl 24), tier.to or (0xFF shl 24), t) and 0xFFFFFF
            is Tier.Wave -> {
                val phase = Access.clock() % 2400 / 2400.0 * Math.PI * 2 - index * 0.9
                Colors.lerp(tier.from or (0xFF shl 24), tier.to or (0xFF shl 24), ((Math.sin(phase) + 1) / 2).toFloat()) and 0xFFFFFF
            }
            is Tier.Rainbow -> Colors.hsv(Access.clock() % 3000 / 3000f + index * 0.12f, tier.saturation, 1f) and 0xFFFFFF
        }
    }
}

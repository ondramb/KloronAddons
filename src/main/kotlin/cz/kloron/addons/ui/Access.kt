package cz.kloron.addons.ui

import cz.kloron.addons.config.Config

/**
 * Accessibility: colours that stay distinguishable with colour vision deficiencies, letters
 * instead of colour only, less motion and thicker outlines. Only changes how things are drawn.
 */
object Access {
    const val NORMAL = 0
    const val PROTAN = 1
    const val DEUTAN = 2
    const val TRITAN = 3
    const val NO_COLOUR = 4

    val modeNames = listOf("Normal", "Red-weak (protan)", "Green-weak (deutan)", "Blue-weak (tritan)", "No colour (monochrome)")

    val mode get() = Config.colorVision.value

    /** Rarity words as Hypixel writes them, in the order of [letters]. */
    private val words = listOf("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC", "DIVINE", "SPECIAL", "VERY SPECIAL", "ULTIMATE", "ADMIN")
    private val letters = listOf("C", "U", "R", "E", "L", "M", "D", "S", "VS", "UL", "A")

    private fun c(v: Long) = v.toInt()

    private val normal = listOf(
        c(0xFFFFFFFF), c(0xFF55FF55), c(0xFF5555FF), c(0xFFAA00AA), c(0xFFFFAA00), c(0xFFFF55FF),
        c(0xFF55FFFF), c(0xFFFF5555), c(0xFFFF5555), c(0xFFAA0000), c(0xFFAA0000),
    )

    /** Red-green deficiencies (Okabe-Ito colours): blue / orange / yellow / purple stay apart. */
    private val redGreen = listOf(
        c(0xFFFFFFFF), c(0xFF56B4E9), c(0xFF0072B2), c(0xFFCC79A7), c(0xFFE69F00), c(0xFFF0E442),
        c(0xFF009E73), c(0xFFD55E00), c(0xFFD55E00), c(0xFF7F7F7F), c(0xFF7F7F7F),
    )

    /** Blue-yellow deficiency: red / teal / pink and clear brightness steps. */
    private val blueYellow = listOf(
        c(0xFFFFFFFF), c(0xFF3FD18A), c(0xFF1F3FBF), c(0xFFD81B60), c(0xFFFF8C1A), c(0xFFFF9EC8),
        c(0xFF00C8C8), c(0xFF8E0E2E), c(0xFF8E0E2E), c(0xFF7F7F7F), c(0xFF7F7F7F),
    )

    /** No colour: brightness grows with rarity, the letters tell them apart. */
    private val grey = listOf(
        c(0xFF505050), c(0xFF6A6A6A), c(0xFF848484), c(0xFF9E9E9E), c(0xFFB8B8B8), c(0xFFD2D2D2),
        c(0xFFECECEC), c(0xFFFFFFFF), c(0xFFFFFFFF), c(0xFF383838), c(0xFF383838),
    )

    fun rarityIndex(word: String) = words.indexOf(word)

    fun rarityColor(index: Int): Int = when (mode) {
        PROTAN, DEUTAN -> redGreen
        TRITAN -> blueYellow
        NO_COLOUR -> grey
        else -> normal
    }[index]

    fun rarityLetter(index: Int) = letters[index]

    /** Letters are always shown without colour, otherwise only when turned on. */
    val showLetters get() = Config.rarityLetters.value || mode == NO_COLOUR

    /** Storage page fill bar: almost full / full. */
    fun almostFullColor(): Int = if (mode == NORMAL) c(0xFFF59E0B) else c(0xFFE69F00)
    fun fullColor(): Int = when (mode) {
        NORMAL -> c(0xFFF43F5E)
        NO_COLOUR -> c(0xFFFFFFFF)
        else -> c(0xFF56B4E9)
    }

    /** Good / bad pair used for status text (slayer HUD and similar). */
    fun goodColor(): Int = if (mode == NORMAL) c(0xFF55FF55) else c(0xFF56B4E9)
    fun badColor(): Int = if (mode == NORMAL) c(0xFFFF5555) else c(0xFFE69F00)
    /** "Soon" between the two (countdowns): orange, yellow when orange is the bad colour. */
    fun warnColor(): Int = if (mode == NORMAL) c(0xFFFFAA00) else c(0xFFF0E442)

    val reduceMotion get() = Config.reduceMotion.value

    /** Time for animated colours: frozen when motion is reduced. */
    fun clock(): Long = if (reduceMotion) 0L else System.currentTimeMillis()

    /** Width of highlight outlines in pixels. */
    val outline get() = if (Config.thickOutlines.value) 2 else 1
}

package cz.kloron.addons.slayer

import cz.kloron.addons.config.Config
import cz.kloron.addons.mining.Mining
import cz.kloron.addons.ui.HudLayout
import cz.kloron.addons.util.Hypixel
import cz.kloron.addons.util.Hypixel.stripFormatting

/**
 * How long the Re-heated Gummy Polar Bear lasts (an hour each). Hypixel only says it in chat when you
 * eat one, with the same line whether one is still active or not; eating another adds its hour to the
 * rest. It runs on while you are offline, so the end is kept as a time of day in the config.
 */
object GummyBear {
    private const val LASTS_MS = 3_600_000L
    var endsAt = 0L

    /** The new end after eating one at [now]. */
    fun extended(end: Long, now: Long) = maxOf(end, now) + LASTS_MS

    /** "The melting jelly is exquisite!" sometimes comes with it: only this line counts, so none counts twice. */
    fun isEaten(line: String) = line.trim() == "You ate a Re-heated Gummy Polar Bear!"

    fun onChat(text: String) {
        if (!Hypixel.inSkyblock || !isEaten(text.stripFormatting())) return
        endsAt = extended(endsAt, System.currentTimeMillis())
        Config.save()
    }

    /** Time left as text while one is active, or null. */
    private fun left() = (endsAt - System.currentTimeMillis()).takeIf { it > 0 }?.let { Mining.countdown(it) }

    /** The line in the slayer panel, when it is set to show there. */
    fun slayerRow(): Slayer.Row? = if (Config.gummyBear.value && Config.gummyBearPlace.value == 1) left()?.let { Slayer.Row.Stat("Gummy Bear", it, 0xFFFFAA00.toInt()) } else null

    fun pieces(sample: Boolean): List<SlayerHud.Piece> {
        if (!sample && (!Config.gummyBear.value || Config.gummyBearPlace.value != 0 || !Hypixel.inSkyblock)) return emptyList()
        val left = (if (sample) Mining.countdown(2_537_000L) else left()) ?: return emptyList()
        return listOf(SlayerHud.panel(listOf(Slayer.Row.Title("Gummy Bear", 0xFFFF7A3D.toInt()), Slayer.Row.Stat("Left", left, 0xFFFFAA00.toInt())), HudLayout.gummy))
    }
}

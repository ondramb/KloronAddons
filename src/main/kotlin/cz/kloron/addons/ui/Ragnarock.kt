package cz.kloron.addons.ui

import cz.kloron.addons.config.Config
import cz.kloron.addons.slayer.SlayerHud
import cz.kloron.addons.util.Hypixel
import net.minecraft.client.Minecraft

/** How long the Ragnarock Axe's strength lasts: 10 s from the bare "CASTING" Hypixel puts above the hotbar after "CASTING IN 1s". */
object Ragnarock {
    private const val DURATION = 10_000L
    private var castAt = 0L
    /** Last "CASTING IN ..." seen while holding the axe: players switch to their weapon right as it ends. */
    private var channelAt = 0L
    // "CASTING" with no "IN 3s" after it: the channel is over and the strength is on
    val castingRegex = Regex("CASTING(?! IN)")

    @JvmStatic
    fun onActionBar(text: String) {
        if (!Config.ragnarock.value || !Hypixel.inSkyblock || !text.contains("CASTING")) return
        val holding = Minecraft.getInstance().player?.mainHandItem?.hoverName?.string?.contains("Ragnarock") == true
        val now = System.currentTimeMillis()
        if (!castingRegex.containsMatchIn(text)) { if (holding) channelAt = now; return }
        // the axe in hand, or the channel just ran out with it (you switched to your weapon on "CASTING")
        if (!holding && now - channelAt > 1_500L) return
        // the action bar repeats "CASTING" for about 1.5 s: one cast per channel
        if (now - castAt > 3_000L) castAt = now
    }

    fun pieces(sample: Boolean): List<SlayerHud.Piece> {
        val left = if (sample) 6_400L else DURATION - (System.currentTimeMillis() - castAt)
        if (!sample && (!Config.ragnarock.value || left <= 0L)) return emptyList()
        return listOf(SlayerHud.big(HudLayout.ragnarock, "RAGNAROCK %.1fs".format(java.util.Locale.ROOT, left / 1000.0), 0xFFFF5555.toInt(), 2.5f))
    }
}

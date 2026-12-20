package cz.kloron.addons.ui

import cz.kloron.addons.config.Config
import cz.kloron.addons.slayer.Slayer
import cz.kloron.addons.slayer.SlayerHud
import cz.kloron.addons.util.Hypixel
import net.minecraft.client.Minecraft

/** How long the Ragnarock Axe's strength lasts: 10 s from the "CASTED" Hypixel puts above the hotbar after the 3 s channel. */
object Ragnarock {
    private const val DURATION = 10_000L
    private var castAt = 0L

    @JvmStatic
    fun onActionBar(text: String) {
        if (!Config.ragnarock.value || !Hypixel.inSkyblock || !text.contains("CASTED")) return
        val held = Minecraft.getInstance().player?.mainHandItem?.hoverName?.string ?: return
        if (!held.contains("Ragnarock")) return
        val now = System.currentTimeMillis()
        // the action bar repeats "CASTED" for a moment: one cast per channel
        if (now - castAt > 3_000L) castAt = now
    }

    fun pieces(sample: Boolean): List<SlayerHud.Piece> {
        val left = if (sample) 6_400L else DURATION - (System.currentTimeMillis() - castAt)
        if (!sample && (!Config.ragnarock.value || left <= 0L)) return emptyList()
        val rows = listOf(Slayer.Row.Title("Ragnarock", 0xFFFF5555.toInt()),
            Slayer.Row.Bar("Strength", "%.1fs".format(java.util.Locale.ROOT, left / 1000.0), left.toFloat() / DURATION, 0xFFFF5555.toInt()))
        return listOf(SlayerHud.panel(rows, HudLayout.ragnarock))
    }
}

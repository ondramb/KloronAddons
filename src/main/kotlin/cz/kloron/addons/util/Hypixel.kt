package cz.kloron.addons.util

import net.minecraft.client.Minecraft

/**
 * Where the player is. Everything here is read from data the client already has
 * (server brand, sidebar scoreboard, chat) - nothing is requested from the server.
 */
object Hypixel {
    private val profileIdRegex = Regex("^Profile ID: ([0-9a-fA-F-]{32,36})$")

    /** SkyBlock profile ID, announced by Hypixel in chat when you join SkyBlock. */
    var profileId: String? = null
        private set

    /** Development runs only (-Dkloron.dev=true): treat any world as SkyBlock so the UI can be tested offline. */
    private val DEV = System.getProperty("kloron.dev") == "true"

    val onHypixel: Boolean
        get() = DEV || Minecraft.getInstance().connection?.serverBrand()?.contains("hypixel", ignoreCase = true) == true

    val inSkyblock: Boolean
        get() {
            if (DEV) return true
            if (!onHypixel) return false
            val level = Minecraft.getInstance().level ?: return false
            return level.scoreboard.getObjective("SBScoreboard") != null
        }

    fun onChat(plain: String) {
        profileIdRegex.matchEntire(plain.trim())?.let { profileId = it.groupValues[1].lowercase() }
    }

    fun reset() {
        profileId = null
    }

    private val formatting = Regex("§.")
    fun String.stripFormatting() = formatting.replace(this, "")
}

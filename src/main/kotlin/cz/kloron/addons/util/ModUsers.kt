package cz.kloron.addons.util

import com.google.gson.JsonParser
import cz.kloron.addons.KloronAddons
import cz.kloron.addons.config.Config
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.PlayerInfo
import net.minecraft.network.chat.Component
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * "KloronAddons users" mark in the tab list. The list of names is a plain file in the mod's
 * GitHub repository (users.json), downloaded once per game start and only while the option is
 * on. Nothing is sent: it is a normal file download.
 */
object ModUsers {
    private const val URL = "https://raw.githubusercontent.com/ondramb/KloronAddons/main/users.json"

    @Volatile
    private var names: Set<String> = emptySet()
    private var requested = false

    // "[287] Name ...", "[MVP+] Name", or just "Name"
    private val nameRegex = Regex("^(?:\\[[^\\]]*] )*([A-Za-z0-9_]{3,16})(?![A-Za-z0-9_])")

    private fun ensureLoaded() {
        if (requested) return
        requested = true
        Thread({
            try {
                val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build()
                val request = HttpRequest.newBuilder(URI.create(URL)).timeout(Duration.ofSeconds(10))
                    .header("User-Agent", "KloronAddons/${KloronAddons.VERSION}").GET().build()
                val response = client.send(request, HttpResponse.BodyHandlers.ofString())
                if (response.statusCode() != 200) {
                    KloronAddons.LOGGER.warn("KloronAddons user list not available (HTTP {})", response.statusCode())
                    return@Thread
                }
                val body = response.body()
                val list = JsonParser.parseString(body).asJsonObject.getAsJsonArray("users")
                names = list.map { it.asString.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
                KloronAddons.LOGGER.info("Loaded {} KloronAddons users", names.size)
            } catch (e: Exception) {
                KloronAddons.LOGGER.warn("Could not load the KloronAddons user list: {}", e.toString())
            }
        }, "KloronAddons-Users").apply { isDaemon = true }.start()
    }

    @JvmStatic
    fun decorate(name: Component?, info: PlayerInfo): Component? {
        if (name == null || !Config.modUsers.value) return name
        ensureLoaded()
        val shown = nameRegex.find(name.string.trim())?.groupValues?.get(1)?.lowercase()
        val self = Minecraft.getInstance().user.name.lowercase()
        val candidates = listOfNotNull(shown, info.profile.name.lowercase())
        if (candidates.none { it == self || it in names }) return name
        return name.copy().append(Component.literal(" ✦").withColor(Config.menuAccent.value and 0xFFFFFF))
    }
}

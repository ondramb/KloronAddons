package cz.kloron.addons.util

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import cz.kloron.addons.KloronAddons
import cz.kloron.addons.config.Config
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.PlayerInfo
import net.minecraft.network.chat.Component
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.time.Duration

/**
 * "KloronAddons users" mark in the tab list.
 *
 * Seeing the mark (option "KloronAddons users"): the list of names is downloaded once per game
 * start from the mod's user-list service and the users.json file on GitHub. Nothing is sent.
 *
 * Being on the list (option "Show me to other users", off by default): the player's name is sent
 * to the user-list service. To prove the name is really theirs, the game first tells Mojang's
 * session server it "joins" a server id made for this purpose - the same call it makes when you
 * join any server. The service then asks Mojang to confirm it. The login token only ever goes to
 * Mojang. Turning the option off removes the name again.
 */
object ModUsers {
    private const val SERVICE = "https://kloronaddons-users.kloronaddons.workers.dev"
    private const val GITHUB_LIST = "https://raw.githubusercontent.com/ondramb/KloronAddons/main/users.json"

    @Volatile
    private var names: Set<String> = emptySet()
    private var requested = false

    /** The "Show me" state we last tried to apply this game start (no retry loop on failures). */
    private var attempted: Boolean? = null
    @Volatile
    private var busy = false

    private val client by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build() }

    // "[287] Name ...", "[MVP+] Name", or just "Name"
    private val nameRegex = Regex("^(?:\\[[^\\]]*] )*([A-Za-z0-9_]{3,16})(?![A-Za-z0-9_])")

    private fun get(url: String): Set<String> {
        val request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10))
            .header("User-Agent", "KloronAddons/${KloronAddons.VERSION}").GET().build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() != 200) error("HTTP ${response.statusCode()}")
        return JsonParser.parseString(response.body()).asJsonObject.getAsJsonArray("users")
            .map { it.asString.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
    }

    private fun ensureLoaded() {
        if (requested) return
        requested = true
        Thread({
            val all = HashSet<String>()
            for (url in listOf("$SERVICE/users", GITHUB_LIST)) {
                try {
                    all += get(url)
                } catch (e: Exception) {
                    KloronAddons.LOGGER.warn("Could not load KloronAddons users from {}: {}", url, e.toString())
                }
            }
            names = all
            KloronAddons.LOGGER.info("Loaded {} KloronAddons users", all.size)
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

    // ---- "Show me to other users" ------------------------------------------------------------

    /** Every tick: applies the "Show me" option once it changes (and once per game start). */
    fun tick(mc: Minecraft) {
        if (busy || mc.player == null) return
        val want = Config.showMe.value
        if (attempted == want) return
        val listed = Config.listedAs
        val name = mc.user.name
        attempted = want
        when {
            want && !listed.equals(name, ignoreCase = true) -> send("register", mc)
            !want && listed != null -> {
                if (listed.equals(name, ignoreCase = true)) send("remove", mc)
                else { Config.listedAs = null; Config.save() } // listed with another account: can't prove it here
            }
        }
    }

    private fun sha1Hex(text: String) =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun send(action: String, mc: Minecraft) {
        val user = mc.user
        val name = user.name
        busy = true
        Thread({
            val result = try {
                val serverId = sha1Hex("kloronaddons:$action:${name.lowercase()}:${System.currentTimeMillis() / 60000}")
                // the same call the game makes when joining a server; only Mojang receives the token
                mc.services().sessionService().joinServer(user.profileId, user.accessToken, serverId)
                val body = JsonObject().apply { addProperty("name", name); addProperty("serverId", serverId) }.toString()
                val request = HttpRequest.newBuilder(URI.create("$SERVICE/$action")).timeout(Duration.ofSeconds(15))
                    .header("User-Agent", "KloronAddons/${KloronAddons.VERSION}")
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build()
                val response = client.send(request, HttpResponse.BodyHandlers.ofString())
                if (response.statusCode() == 200) null else "HTTP ${response.statusCode()}: ${response.body().take(80)}"
            } catch (e: Exception) {
                e.toString()
            }
            mc.execute {
                busy = false
                if (result == null) {
                    Config.listedAs = if (action == "register") name else null
                    Config.save()
                    if (action == "register") {
                        names = names + name.lowercase()
                        Msg.chat("You are now on the KloronAddons user list. Other users see a ✦ behind your name.", ChatFormatting.GREEN)
                    } else {
                        names = names - name.lowercase()
                        Msg.chat("You were removed from the KloronAddons user list.", ChatFormatting.GRAY)
                    }
                } else {
                    KloronAddons.LOGGER.warn("KloronAddons user list {} failed: {}", action, result)
                    Msg.chat(
                        if (action == "register") "Could not add you to the KloronAddons user list right now. It will try again next time you start the game."
                        else "Could not remove you from the KloronAddons user list right now. It will try again next time you start the game.",
                        ChatFormatting.YELLOW
                    )
                }
            }
        }, "KloronAddons-UserList").apply { isDaemon = true }.start()
    }
}

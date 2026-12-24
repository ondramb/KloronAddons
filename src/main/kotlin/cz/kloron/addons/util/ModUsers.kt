package cz.kloron.addons.util

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import cz.kloron.addons.KloronAddons
import cz.kloron.addons.config.Config
import cz.kloron.addons.ui.LevelColors
import cz.kloron.addons.ui.NameStyles
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.PlayerInfo
import net.minecraft.network.chat.Component
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.Signature
import java.time.Duration
import java.util.Base64
import java.util.concurrent.TimeUnit
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style
import net.minecraft.resources.Identifier
import java.util.Optional
import net.minecraft.util.FormattedCharSequence

/**
 * "KloronAddons users" mark in the tab list.
 *
 * Seeing the mark (option "KloronAddons users"): the list of names is downloaded from the mod's
 * user-list service and the users.json file on GitHub when the game starts and again every
 * 10 minutes while the option is on. Nothing is sent.
 *
 * The icon is not a text character: [decorate] only appends a few tagged spaces, and the tab list
 * mixin draws the icon texture over them ([drawMark]). A glyph could be swapped by a server
 * resource pack (Hypixel maps its own icons to private-use characters) or lose its font when
 * another mod rebuilds the name; a texture can't.
 *
 * Being on the list (option "Show me to other users", off by default): the player's name and UUID
 * are sent to the user-list service. To prove the account is really theirs, the request is signed
 * with the account's chat-signing key - the key pair Mojang hands every account and certifies
 * together with its UUID. The service checks Mojang's certificate and the signature. The private
 * key and the login token never leave the game. Turning the option off removes the name again.
 */
object ModUsers {
    private const val SERVICE = "https://kloronaddons-users.kloronaddons.workers.dev"
    private const val GITHUB_LIST = "https://raw.githubusercontent.com/ondramb/KloronAddons/main/users.json"

    private const val RELOAD_MS = 10 * 60 * 1000L

    @Volatile
    private var names: Set<String> = emptySet()
    /** Name style code of each listed user (lower-case name), from the user-list service. */
    @Volatile
    private var styles: Map<String, String> = emptyMap()
    @Volatile
    private var loading = false
    private var loadedAt = 0L

    /** The "Show me" state we last tried to apply this game start (no retry loop on failures). */
    private var attempted: String? = null
    private var lastStyle: String? = null
    private var styleSince = 0L

    /** Your own name style code, from the settings. */
    private fun myStyle() = NameStyles.code(Config.nameStyle.value, Config.nameFont.value, !Config.showIcon.value, Config.styleRank.value, Config.nameColor1.value, Config.nameColor2.value)

    /** Failures that may pass on their own (the chat key not fetched yet, Mojang or the network down): tried again quietly. */
    private var quietRetries = 0
    private var retryAt = 0L
    @Volatile
    private var busy = false

    private val client by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build() }

    private val TEXTURE: Identifier = Identifier.fromNamespaceAndPath("kloronaddons", "textures/gui/user_mark.png")
    private const val TAG = "kloronaddons:user_mark"
    private const val SIZE = 8

    /** Room for the icon: plain spaces (12 px), tagged so the renderer knows to draw the icon there. */
    private val pad: Component = Component.literal("   ").withStyle(Style.EMPTY.withBold(false).withInsertion(TAG))

    // "[287] Name ...", "[MVP+] Name", or just "Name"
    private val nameRegex = Regex("^(?:\\[[^\\]]*] )*([A-Za-z0-9_]{3,16})(?![A-Za-z0-9_])")

    private fun get(url: String): com.google.gson.JsonObject {
        val request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10))
            .header("User-Agent", "KloronAddons/${KloronAddons.VERSION}").GET().build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() != 200) error("HTTP ${response.statusCode()}")
        return JsonParser.parseString(response.body()).asJsonObject
    }

    private fun usersOf(o: com.google.gson.JsonObject) =
        o.getAsJsonArray("users").map { it.asString.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()

    /** /ka users reload: fetch the list now, past the service's 5-minute cache, and say how it went. */
    /** "/ka namecolor 7A00FF FF55FF": the two colours of the name style "Custom colours" (one colour = both). */
    fun setColors(input: String) {
        val hex = input.trim().split(Regex("[\\s,]+")).map { it.removePrefix("#") }
        if (hex.size !in 1..2 || hex.any { !it.matches(Regex("[0-9a-fA-F]{6}")) }) {
            Msg.chat("Use: /ka namecolor <hex> [hex], e.g. /ka namecolor 7A00FF FF55FF", ChatFormatting.YELLOW); return
        }
        Config.nameColor1.set(hex[0].toInt(16) or 0xFF000000.toInt())
        Config.nameColor2.set(hex.last().toInt(16) or 0xFF000000.toInt())
        Config.nameStyle.set(NameStyles.styles.indexOfFirst { it.key == "custom" })
        Config.save()
        Msg.chat("Name style: custom colours #${hex[0].uppercase()} and #${hex.last().uppercase()}.", ChatFormatting.GREEN)
    }

    /** "/ka users reload" is only for the mod's author. */
    fun isOwner() = Minecraft.getInstance().user.name.equals("Kloron", ignoreCase = true)

    fun reload() {
        if (!isOwner()) return
        if (!Config.modUsers.value) { Msg.chat("Turn on \"KloronAddons users\" in Names & Tab first.", ChatFormatting.YELLOW); return }
        if (loading) { Msg.chat("The KloronAddons user list is already loading.", ChatFormatting.GRAY); return }
        ensureLoaded(force = true)
    }

    private fun ensureLoaded(force: Boolean = false) {
        if (loading) return
        val now = System.currentTimeMillis()
        if (!force && loadedAt != 0L && now - loadedAt < RELOAD_MS) return
        loading = true
        loadedAt = now
        Thread({
            val all = HashSet<String>()
            for (url in listOf("$SERVICE/users" + if (force) "?fresh=$now" else "", GITHUB_LIST)) {
                try {
                    val o = get(url)
                    all += usersOf(o)
                    o.getAsJsonObject("styles")?.let { st -> styles = st.entrySet().associate { (k, v) -> k.lowercase() to v.asString } }
                } catch (e: Exception) {
                    KloronAddons.LOGGER.warn("Could not load KloronAddons users from {}: {}", url, e.toString())
                }
            }
            if (all.isNotEmpty() || names.isEmpty()) names = all // keep the old list if both sources failed
            loading = false
            KloronAddons.LOGGER.info("Loaded {} KloronAddons users", all.size)
            if (force) Minecraft.getInstance().execute {
                Msg.chat(if (all.isEmpty()) "Could not load the KloronAddons user list." else "KloronAddons user list reloaded: ${all.size} users, ${styles.size} name styles.",
                    if (all.isEmpty()) ChatFormatting.YELLOW else ChatFormatting.GREEN)
            }
        }, "KloronAddons-Users").apply { isDaemon = true }.start()
    }

    /** True while the vanilla tab list draws; set by PlayerTabOverlayMixin. */
    @JvmField var tabRendering = false

    @JvmStatic
    // only while the vanilla tab list draws: other mods read these names too and some turn RGB colours into "<#7A00FF>" text
    fun decorate(name: Component?, info: PlayerInfo): Component? = if (tabRendering) decorate(name, info.profile.name, true) else name

    /** Skyblocker's tab list draws the raw tab name itself: style it and make room for the icon there too. */
    @JvmStatic
    fun decorateSkyblocker(name: Component): Component = decorate(name, null, true) ?: name

    /** The name tag above a player's head. */
    @JvmStatic
    fun decorateNameTag(name: Component?, profileName: String): Component? = decorate(name, profileName, false)

    private val rankBefore = Regex("\\[(?:VIP|MVP|YOUTUBE|ADMIN|GM|MOD|HELPER|PIG|OWNER|STAFF)[^\\]]{0,4}] $")
    private val wordRegex = Regex("(?<![A-Za-z0-9_])[A-Za-z0-9_]{3,16}(?![A-Za-z0-9_])")

    /**
     * A chat line as it is drawn, every frame: each name of a KloronAddons user in it (the one who
     * writes, "has joined", ...) in that user's style, so it animates like in the tab list.
     */
    @JvmStatic
    fun animateChatLine(line: FormattedCharSequence): FormattedCharSequence {
        if (!Config.modUsers.value) return line
        ensureLoaded()
        val chars = ArrayList<Style>()
        val points = ArrayList<Int>()
        line.accept { _, style, cp -> chars += style; points += cp; true }
        // one char per code point, so a match's range is also the code point range
        val text = String(CharArray(points.size) { val cp = points[it]; if (cp < 0x10000) cp.toChar() else '?' })
        val self = Minecraft.getInstance().user.name.lowercase()
        var changed = false
        for (m in wordRegex.findAll(text)) {
            val user = m.value.lowercase()
            if (text.regionMatches(m.range.last + 1, " addons", 0, 7, ignoreCase = true)) continue // "kloron addons" is the mod, not the player
            val code = (if (user == self) myStyle() else if (user in names) styles[user] else null) ?: continue
            // "[MVP+] " right before the name, with "Style my rank too"
            val rank = if (NameStyles.stylesRank(code)) rankBefore.find(text.substring(0, m.range.first)) else null
            val from = rank?.range?.first ?: m.range.first
            val n = m.range.last - from + 1
            for (i in from..m.range.last) if (text[i] != ' ') chars[i] = NameStyles.restyle(code, i - from, n, chars[i])
            changed = true
        }
        if (!changed) return line
        return FormattedCharSequence { sink -> points.indices.all { sink.accept(it, chars[it], points[it]) } }
    }

    private fun decorate(name: Component?, profileName: String?, withPad: Boolean): Component? {
        if (name == null || !Config.modUsers.value) return name
        ensureLoaded()
        // without "§6"-style colour codes: Hypixel often writes ranks like "§6[MVP§c++§6] Name"
        val text = LevelColors.flatten(name).first.toString()
        val shown = nameRegex.find(text.trim())?.groupValues?.get(1)?.lowercase()
        val self = Minecraft.getInstance().user.name.lowercase()
        val candidates = listOfNotNull(shown, profileName?.lowercase())
        val user = candidates.firstOrNull { it == self || it in names } ?: return name
        // your own style shows right away; others' come with the user list
        val code = if (user == self) myStyle() else styles[user]
        val styled = if (code == null) name else run {
            val lead = text.length - text.trimStart().length
            val range = nameRegex.find(text.trimStart())?.groups?.get(1)?.range ?: return@run name
            val start = range.first + lead
            // "[MVP+] " right before the name, with "Style my rank too"
            val from = (if (NameStyles.stylesRank(code)) rankBefore.find(text.substring(0, start))?.range?.first else null) ?: start
            NameStyles.apply(name, from..(range.last + lead), code)
        }
        // colours keep the text the same, so tab lists of other mods (they read these names too) still parse them;
        // the icon's padding would not, so it goes only into the vanilla tab list
        return if (withPad && NameStyles.showsIcon(code)) styled.copy().append(pad) else styled
    }

    /** Called by the tab list right after it drew [name] at [x], [y]: draws the icon over the tagged spaces. */
    @JvmStatic
    fun drawMark(graphics: GuiGraphicsExtractor, font: Font, name: Component, x: Int, y: Int) {
        var tagged = false
        name.visit(FormattedText.StyledContentConsumer<Unit> { style, _ ->
            if (style.insertion == TAG) { tagged = true; Optional.of(Unit) } else Optional.empty()
        }, Style.EMPTY)
        if (!tagged) return
        val right = x + font.width(name)
        graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, right - SIZE, y, 0f, 0f, SIZE, SIZE, 16, 16, 16, 16)
    }

    // ---- "Show me to other users" ------------------------------------------------------------

    /** Every tick: applies the "Show me" option once it changes (and once per game start). */
    fun tick(mc: Minecraft) {
        if (busy || mc.player == null) return
        val now = System.currentTimeMillis()
        if (retryAt != 0L && now >= retryAt) { retryAt = 0L; attempted = null }
        val want = Config.showMe.value
        val style = myStyle()
        // wait until the style has stayed the same a few seconds, so clicking through them sends one request
        if (style != lastStyle) { lastStyle = style; styleSince = now }
        if (now - styleSince < 4_000L) return
        if (attempted == "$want:$style") return
        val listed = Config.listedAs
        val name = mc.user.name
        attempted = "$want:$style"
        when {
            want && (!listed.equals(name, ignoreCase = true) || (Config.listedStyle ?: "none") != style) -> send("register", mc) // listed before styles existed = no style
            !want && listed != null -> {
                if (listed.equals(name, ignoreCase = true)) send("remove", mc)
                else { Config.listedAs = null; Config.save() } // listed with another account: can't prove it here
            }
        }
    }

    /** What went wrong, in words a player can act on ([result] is the error text from [send]). */
    private fun reason(result: String): String {
        val error = Regex(""""error"\s*:\s*"([^"]*)"""").find(result)?.groupValues?.get(1)
        return when {
            "no chat signing key" in result || error == "key not signed by Mojang" ->
                "your account has no Mojang chat key (chat turned off in Minecraft or in your Microsoft account settings, or a launcher without Microsoft login). The list uses that key to check the account is yours."
            error == "key expired" -> "your Mojang chat key expired. Restart the game."
            error == "bad signature" -> "your computer's clock seems to be wrong. Turn on \"Set time automatically\" in your system settings."
            error == "name does not match account" -> "your name changed recently and the name check does not know it yet."
            error == "name lookup unavailable" || result.startsWith("HTTP 5") -> "the name check service is down right now."
            "Timeout" in result || "ConnectException" in result || "UnresolvedAddress" in result -> "could not reach the list server (internet or firewall)."
            else -> "$result."
        }
    }

    private fun send(action: String, mc: Minecraft) {
        val user = mc.user
        val name = user.name
        val style = myStyle()
        busy = true
        Thread({
            val result = try {
                val keyPair = mc.profileKeyPairManager.prepareKeyPair().get(20, TimeUnit.SECONDS)
                    .orElseThrow { IllegalStateException("no chat signing key for this account") }
                val data = keyPair.publicKey().data()
                val uuid = user.profileId.toString().replace("-", "")
                val text = "kloronaddons:$action:$uuid:${name.lowercase()}:${System.currentTimeMillis() / 60000}" + if (action == "register") ":$style" else ""
                val signature = Signature.getInstance("SHA256withRSA").run {
                    initSign(keyPair.privateKey()); update(text.toByteArray()); sign()
                }
                val b64 = Base64.getEncoder()
                val body = JsonObject().apply {
                    addProperty("name", name)
                    addProperty("uuid", uuid)
                    addProperty("expiresAt", data.expiresAt().toEpochMilli())
                    addProperty("publicKey", b64.encodeToString(data.key().encoded))
                    addProperty("keySignature", b64.encodeToString(data.keySignature()))
                    addProperty("signature", b64.encodeToString(signature))
                    if (action == "register") addProperty("style", style)
                }.toString()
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
                val passing = result != null && ("no chat signing key" in result || "key expired" in result || "Timeout" in result ||
                    "ConnectException" in result || "UnresolvedAddress" in result || result.startsWith("HTTP 5"))
                if (passing && quietRetries < 2) {
                    // the game fetches the chat key in the background and a single fetch can fail: try again in 1, then 5 minutes
                    quietRetries++
                    retryAt = System.currentTimeMillis() + (if (quietRetries == 1) 60_000L else 300_000L)
                    KloronAddons.LOGGER.info("KloronAddons user list {} failed, trying again later: {}", action, result)
                    return@execute
                }
                quietRetries = 0
                if (result == null) {
                    val firstTime = !Config.listedAs.equals(name, ignoreCase = true)
                    Config.listedAs = if (action == "register") name else null
                    Config.listedStyle = if (action == "register") style else null
                    Config.save()
                    if (action == "register") {
                        names = names + name.lowercase()
                        styles = styles + (name.lowercase() to style)
                        if (firstTime) Msg.chat("You are now on the KloronAddons user list. Other users see the KloronAddons icon behind your name.", ChatFormatting.GREEN)
                    } else {
                        names = names - name.lowercase()
                        Msg.chat("You were removed from the KloronAddons user list.", ChatFormatting.GRAY)
                    }
                } else {
                    KloronAddons.LOGGER.warn("KloronAddons user list {} failed: {}", action, result)
                    Msg.chat(
                        (if (action == "remove") "Could not remove you from the KloronAddons user list: "
                            else if (Config.listedAs.equals(name, ignoreCase = true)) "You are on the KloronAddons user list, but your name style could not be updated: "
                            else "Could not add you to the KloronAddons user list: ") +
                            reason(result) + " It will try again next time you start the game.",
                        ChatFormatting.YELLOW
                    )
                }
            }
        }, "KloronAddons-UserList").apply { isDaemon = true }.start()
    }
}

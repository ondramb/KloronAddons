package cz.kloron.addons.util

import com.google.gson.JsonParser
import cz.kloron.addons.KloronAddons
import cz.kloron.addons.config.Config
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * Shift-click (or your own key) on a chat message to translate it into your language. Only the one message you click
 * is sent (to Google Translate), only when you click it, and only with the option turned on.
 */
object ChatTranslator {
    /** Shown in the menu, with the language codes Google Translate uses. */
    val languages = listOf(
        "English" to "en", "Czech" to "cs", "Slovak" to "sk", "German" to "de", "Polish" to "pl", "Spanish" to "es",
        "French" to "fr", "Portuguese" to "pt", "Italian" to "it", "Dutch" to "nl", "Russian" to "ru", "Ukrainian" to "uk",
        "Hungarian" to "hu", "Turkish" to "tr", "Swedish" to "sv", "Finnish" to "fi", "Romanian" to "ro", "Chinese" to "zh-CN",
        "Japanese" to "ja", "Korean" to "ko",
    )
    // dt=qca: reads Bulgarian, Russian, Greek... typed in Latin letters, which otherwise comes back untranslated
    private const val SERVICE = "https://translate.googleapis.com/translate_a/single?client=gtx&dt=t&dt=qca&sl=auto&tl="
    private const val MAX_CHARS = 600
    // HTTP/2 gets "429 Too Many Requests" from this endpoint, HTTP/1.1 is answered
    private val client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(8)).build()
    @Volatile private var busy = false

    internal val timestamp = Regex("""^\[\d{1,2}:\d{2}(?::\d{2})?(?: ?[AaPp][Mm])?]\s*""")

    /** "[Guild] Pepe: Hola amigos" -> ("[Guild] Pepe: ", "Hola amigos"): who wrote it stays as it is, without the chat timestamp. */
    internal fun split(line: String): Pair<String, String> {
        val text = line.replace(timestamp, "")
        val colon = text.indexOf(": ")
        return if (colon in 1..60) text.substring(0, colon + 2) to text.substring(colon + 2) else "" to text
    }

    fun translate(line: String) {
        val (sender, text) = split(line)
        if (text.isBlank()) return
        if (busy) return Msg.actionBar("Still translating the last message...", ChatFormatting.GRAY)
        busy = true
        val target = languages[Config.chatTranslateTo.value].second
        val original = text.take(MAX_CHARS)
        Thread({
            val result = try {
                val request = HttpRequest.newBuilder(URI.create(SERVICE + target)).timeout(Duration.ofSeconds(10))
                    .header("User-Agent", "Mozilla/5.0")
                    .header("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
                    // the text goes in the body, not in the address
                    .POST(HttpRequest.BodyPublishers.ofString("q=" + URLEncoder.encode(original, Charsets.UTF_8))).build()
                val response = client.send(request, HttpResponse.BodyHandlers.ofString())
                if (response.statusCode() != 200) Result.failure(IllegalStateException("HTTP ${response.statusCode()}"))
                else Result.success(parse(response.body()))
            } catch (e: Exception) {
                Result.failure(e)
            }
            Minecraft.getInstance().execute {
                busy = false
                result.onSuccess { (translated, from) ->
                    val head = Component.literal("Translated${if (from != null) " ($from → $target)" else ""}: ").withStyle(ChatFormatting.GRAY)
                    Msg.chat(head.append(Component.literal(sender).withStyle(ChatFormatting.GRAY)).append(Component.literal(translated).withStyle { s ->
                        s.withColor(ChatFormatting.WHITE).withHoverEvent(HoverEvent.ShowText(Component.literal(original)))
                    }))
                }.onFailure { e ->
                    KloronAddons.LOGGER.warn("Chat translation failed: {}", e.toString())
                    Msg.chat("Could not translate that message (no connection to Google Translate, or it refused).", ChatFormatting.YELLOW)
                }
            }
        }, "KloronAddons-Translate").apply { isDaemon = true }.start()
    }

    /** Google's answer: [[["translated part","original part",...],...],null,"en",...] -> (text, detected language). */
    internal fun parse(body: String): Pair<String, String?> {
        val root = JsonParser.parseString(body).asJsonArray
        val text = root[0].asJsonArray.joinToString("") { part -> part.asJsonArray[0].takeIf { !it.isJsonNull }?.asString ?: "" }
        val from = root.getOrNull(2)?.takeIf { it.isJsonPrimitive }?.asString
        return text to from
    }

    private fun com.google.gson.JsonArray.getOrNull(i: Int) = if (i < size()) get(i) else null
}

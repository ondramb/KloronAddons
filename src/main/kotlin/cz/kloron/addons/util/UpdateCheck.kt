package cz.kloron.addons.util

import com.google.gson.JsonParser
import cz.kloron.addons.KloronAddons
import cz.kloron.addons.config.Config
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * Tells the player in chat when a newer KloronAddons release is out. Checks the public release
 * list on GitHub once per game start, after joining a world. Nothing about the player is sent.
 * After an update it links to the new settings.
 */
object UpdateCheck {
    private const val API = "https://api.github.com/repos/ondramb/KloronAddons/releases/latest"
    private const val RELEASES = "https://github.com/ondramb/KloronAddons/releases/latest"

    private var done = false

    fun tick(mc: Minecraft) {
        if (done || mc.player == null || !Config.updateCheck.value) return
        done = true
        if (Config.updateNews) tellNews()
        Thread({
            try {
                val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build()
                val request = HttpRequest.newBuilder(URI.create(API)).timeout(Duration.ofSeconds(10))
                    .header("User-Agent", "KloronAddons/${KloronAddons.VERSION}")
                    .header("Accept", "application/vnd.github+json").GET().build()
                val response = client.send(request, HttpResponse.BodyHandlers.ofString())
                if (response.statusCode() != 200) {
                    KloronAddons.LOGGER.info("KloronAddons update check: HTTP {}", response.statusCode())
                    return@Thread
                }
                val release = JsonParser.parseString(response.body()).asJsonObject
                if (release.get("prerelease")?.asBoolean == true || release.get("draft")?.asBoolean == true) return@Thread
                val latest = release.get("tag_name")?.asString?.removePrefix("v") ?: return@Thread
                val url = release.get("html_url")?.asString ?: RELEASES
                if (isNewer(latest, KloronAddons.VERSION)) mc.execute { announce(latest, url) }
            } catch (e: Exception) {
                KloronAddons.LOGGER.info("KloronAddons update check failed: {}", e.toString())
            }
        }, "KloronAddons-UpdateCheck").apply { isDaemon = true }.start()
    }

    /** Once after an update: a link to the settings it added. */
    private fun tellNews() {
        Config.updateNews = false
        Config.save()
        val text = Component.literal("Updated to ${KloronAddons.VERSION}. ").withStyle(ChatFormatting.YELLOW)
        if (Config.newOptions.isEmpty()) return Msg.chat(text.append("No new settings this time."))
        Msg.chat(text.append(Component.literal("Click here to see the new settings.").withStyle { style ->
            style.withColor(ChatFormatting.AQUA).withUnderlined(true)
                .withClickEvent(ClickEvent.RunCommand("/ka new"))
                .withHoverEvent(HoverEvent.ShowText(Component.literal("Shows only what this update added (/ka new)")))
        }))
    }

    private fun announce(latest: String, url: String) {
        val link = Component.literal("[Download]").withStyle { style ->
            style.withColor(ChatFormatting.AQUA).withUnderlined(true)
                .withClickEvent(ClickEvent.OpenUrl(URI.create(url)))
                .withHoverEvent(HoverEvent.ShowText(Component.literal("Open the release page on GitHub")))
        }
        Msg.chat(
            Component.literal("KloronAddons $latest is out (you have ${KloronAddons.VERSION}). ").withStyle(ChatFormatting.YELLOW)
                .append(link)
        )
    }

    /** True if version [a] is higher than [b] ("1.5.10" > "1.5.9"). */
    fun isNewer(a: String, b: String): Boolean {
        val pa = a.split('.', '-', '+').map { it.toIntOrNull() ?: 0 }
        val pb = b.split('.', '-', '+').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrElse(i) { 0 }
            val y = pb.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}

package cz.kloron.addons.ui

import cz.kloron.addons.config.Config
import cz.kloron.addons.util.Hypixel
import net.minecraft.ChatFormatting
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.network.chat.Component
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Compact chat, timestamps and hiding server-switch lines. Only changes the local chat window. */
object ChatTweaks {
    private var lastPlain: String? = null
    private var lastShown: Component? = null
    private var lastTime = 0L
    private var count = 1
    private val clock = DateTimeFormatter.ofPattern("HH:mm")

    private val spam = listOf(
        Regex("^Sending to server .*"),
        Regex("^Warping\\.\\.\\.$"),
        Regex("^Warping you to your SkyBlock island\\.\\.\\.$"),
        Regex("^Request join for .*"),
        Regex("^Sending request to join .*"),
        Regex("^Evacuating to Hub\\.\\.\\.$"),
        Regex("^Welcome to Hypixel SkyBlock!$"),
    )

    /** Return false to hide the message. */
    fun allow(plain: String): Boolean {
        if (!Config.chatHideSpam.value || !Hypixel.onHypixel) return true
        val line = plain.trim()
        return spam.none { it.matches(line) }
    }

    /** Called for every line added to the chat window ([all] = its history, newest first). */
    @JvmStatic
    fun process(message: Component, all: MutableList<GuiMessage>, refresh: Runnable): Component {
        if (!Config.chatCompact.value && !Config.chatTimestamps.value) return message
        var out = message
        if (Config.chatCompact.value) {
            val plain = message.string
            val now = System.currentTimeMillis()
            // separator lines (no letters or digits) are never merged
            val mergeable = plain.any { it.isLetterOrDigit() }
            if (mergeable && plain == lastPlain && now - lastTime < 60_000 && all.isNotEmpty() && all[0].content() === lastShown) {
                all.removeAt(0)
                refresh.run()
                count++
            } else {
                count = 1
            }
            lastPlain = plain
            lastTime = now
            if (count > 1) out = message.copy().append(Component.literal(" (x$count)").withStyle(ChatFormatting.GRAY))
        }
        if (Config.chatTimestamps.value) {
            out = Component.literal("[" + LocalTime.now().format(clock) + "] ").withStyle(ChatFormatting.DARK_GRAY).append(out)
        }
        lastShown = out
        return out
    }
}

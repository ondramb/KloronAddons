package cz.kloron.addons.util

import cz.kloron.addons.config.Config
import cz.kloron.addons.util.Hypixel.stripFormatting
import net.minecraft.ChatFormatting
import cz.kloron.addons.ui.Colors
import cz.kloron.addons.ui.Draw
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.resources.Identifier
import net.minecraft.sounds.SoundEvents
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent

/**
 * Chat alerts the player sets up in game: when a chat line contains their text, a title shows on
 * the screen with a sound. Only reads chat that already arrived; nothing is sent.
 */
object ChatAlerts {
    /** [match] is looked for in the chat line (case ignored); [title] is what shows, the match itself when empty. */
    data class Rule(val match: String, val title: String)

    val rules = ArrayList<Rule>()
    private const val MAX = 50

    fun onChat(text: String) {
        if (!Config.chatAlerts.value || rules.isEmpty()) return
        val line = text.stripFormatting()
        val rule = rules.firstOrNull { line.contains(it.match, ignoreCase = true) } ?: return
        show(rule.title.ifEmpty { rule.match })
    }

    // ---- how an alert looks ---------------------------------------------------------------------
    private const val SHOW_MS = 3500L
    private var shown: String? = null
    private var shownAt = 0L
    private var pings = 0
    private var pingTick = 0

    fun init() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("kloronaddons", "chat_alert")) { g, _ -> if (!cz.kloron.addons.slayer.SlayerHud.hiddenByTab()) draw(g) }
    }

    /** Shows one alert in the chosen style (also "Try it" in the menu). */
    fun show(text: String) {
        val mc = Minecraft.getInstance()
        val color = Colors.live(Config.chatAlertColor.value) and 0xFFFFFF
        val style = Config.chatAlertStyle.value
        if (style == 0 || style == 1) {
            mc.gui.hud.setTimes(4, 55, 12)
            mc.gui.hud.setSubtitle(Component.empty())
            mc.gui.hud.setTitle(Component.literal(text).withColor(color))
        }
        if (style == 3) mc.gui.hud.setOverlayMessage(Component.literal("⚠ $text ⚠").withColor(color), false)
        shown = text; shownAt = System.currentTimeMillis()
        pings = when (Config.chatAlertSound.value) { 0 -> 1; 1 -> 3; 2 -> 2; else -> 0 }
        pingTick = 0
    }

    /** Every tick: the sounds, a few ticks apart. */
    fun tick() {
        if (pings <= 0 || pingTick-- > 0) return
        pings--
        pingTick = 3
        val sound = if (Config.chatAlertSound.value == 2) SoundEvents.NOTE_BLOCK_BELL.value() else SoundEvents.NOTE_BLOCK_PLING.value()
        Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(sound, if (pings == 1) 2f else 1.6f, 1f))
    }

    private fun draw(g: GuiGraphicsExtractor) {
        val text = shown ?: return
        val t = System.currentTimeMillis() - shownAt
        if (t > SHOW_MS) { shown = null; return }
        val style = Config.chatAlertStyle.value
        val color = Colors.live(Config.chatAlertColor.value) or 0xFF000000.toInt()
        val fade = if (t > SHOW_MS - 500) (SHOW_MS - t) / 500f else 1f
        val pulse = 0.55f + 0.45f * kotlin.math.sin(t / 1000.0 * Math.PI * 4).toFloat()
        val w = g.guiWidth(); val h = g.guiHeight()
        if (style == 1) {
            // the screen edges blink in the alert colour
            for (i in 0 until 6) {
                val c = Colors.alpha(color, (0.5f - i * 0.08f) * pulse * fade)
                g.fill(i, i, w - i, i + 1, c); g.fill(i, h - i - 1, w - i, h - i, c)
                g.fill(i, i + 1, i + 1, h - i - 1, c); g.fill(w - i - 1, i + 1, w - i, h - i - 1, c)
            }
        }
        if (style == 2) {
            // a banner that drops in at the top: dark box, coloured edges, big text
            val k = 2f
            val tw = (Draw.width(text) * k).toInt()
            val bw = tw + 28; val bh = 34
            val x = (w - bw) / 2
            val y = (h * 0.18f).toInt() - (if (t < 160) ((160 - t) / 160f * (bh + 20)).toInt() else 0)
            g.fill(x, y, x + bw, y + bh, Colors.alpha(0xFF0E0E14.toInt(), 0.88f * fade))
            val edge = Colors.alpha(color, (0.6f + 0.4f * pulse) * fade)
            g.fill(x, y, x + bw, y + 2, edge); g.fill(x, y + bh - 2, x + bw, y + bh, edge)
            g.fill(x, y, x + 3, y + bh, edge); g.fill(x + bw - 3, y, x + bw, y + bh, edge)
            Draw.text(g, "CHAT ALERT", x + (bw - Draw.width("CHAT ALERT")) / 2, y + 4, Colors.alpha(color, fade), false)
            val pose = g.pose()
            pose.pushMatrix(); pose.translate(x + 14f, y + 15f); pose.scale(k, k)
            g.text(Minecraft.getInstance().font, text, 0, 0, Colors.alpha(0xFFFFFFFF.toInt(), fade), true)
            pose.popMatrix()
        }
    }

    /** "text" or "text | title". */
    fun add(input: String) {
        val parts = input.split("|", limit = 2).map { it.trim() }
        val match = parts[0]
        if (match.length < 2) return Msg.chat("Write at least 2 characters to look for: /ka alert add <text> | <title>", ChatFormatting.RED)
        if (rules.size >= MAX) return Msg.chat("You have $MAX alerts already. Remove one first (/ka alert list).", ChatFormatting.RED)
        rules += Rule(match, parts.getOrElse(1) { "" }.take(60))
        if (!Config.chatAlerts.value) Config.chatAlerts.set(true)
        Config.save()
        Msg.chat("Alert added: \"$match\". Shows when a chat line contains it.", ChatFormatting.GREEN)
    }

    fun remove(n: Int) {
        if (n !in 1..rules.size) return Msg.chat("There is no alert $n. See /ka alert list.", ChatFormatting.RED)
        val r = rules.removeAt(n - 1)
        Config.save()
        Msg.chat("Alert removed: \"${r.match}\".")
    }

    fun list() {
        if (rules.isEmpty()) return Msg.chat("No chat alerts yet. Add one: /ka alert add <text> | <title>", ChatFormatting.YELLOW)
        Msg.chat(Component.literal("Chat alerts (click [x] to remove):").withStyle(ChatFormatting.GRAY))
        val chat = Minecraft.getInstance().gui.hud.getChat()
        rules.forEachIndexed { i, r ->
            val line = Component.literal("  ${i + 1}. ").withStyle(ChatFormatting.DARK_GRAY)
                .append(Component.literal(r.match).withStyle(ChatFormatting.WHITE))
            if (r.title.isNotEmpty()) line.append(Component.literal(" → ${r.title}").withStyle(ChatFormatting.GOLD))
            line.append(Component.literal("  [x]").withStyle { s ->
                s.withColor(ChatFormatting.RED)
                    .withClickEvent(ClickEvent.RunCommand("/ka alert remove ${i + 1}"))
                    .withHoverEvent(HoverEvent.ShowText(Component.literal("Remove this alert")))
            })
            chat.addClientSystemMessage(line)
        }
    }

    /** From the menu: the chat opens with the command started, so the player only types the text. */
    fun openChat() {
        val mc = Minecraft.getInstance()
        mc.gui.setScreen(net.minecraft.client.gui.screens.ChatScreen("/ka alert add ", false))
        Msg.chat("Type the text to look for, then optionally \" | \" and the title to show. /ka alert list shows yours.")
    }
}

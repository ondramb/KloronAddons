package cz.kloron.addons.ui

import com.mojang.blaze3d.platform.InputConstants
import cz.kloron.addons.config.Config
import cz.kloron.addons.mixin.ChatComponentAccessor
import cz.kloron.addons.slayer.SlayerHud
import cz.kloron.addons.util.ChatTranslator
import cz.kloron.addons.util.Hypixel.stripFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.input.MouseButtonEvent

/** Buttons above the open chat that show only one channel. Hidden messages stay in the history: "All" brings them back. */
object ChatTabs {
    private val tabs = listOf("All" to null, "Guild" to Regex("^(Guild|Officer) > "), "Party" to Regex("^Party > "), "Co-op" to Regex("^Co-op > "))
    private const val W = 40
    private const val H = 13
    private const val WIDTH = 4 * W + 3 * 2
    private var picked = 0

    fun matches(tab: Int, text: String): Boolean {
        val line = text.stripFormatting().replace(ChatTranslator.timestamp, "")
        // the mod's own lines (translations, alerts) answer something you did or asked for
        return tabs[tab].second?.let { it.containsMatchIn(line) || line.startsWith("[KA]") } ?: true
    }

    @JvmStatic
    fun shows(text: String) = picked == 0 || !Config.chatTabs.value || matches(picked, text)

    private fun pick(i: Int) {
        if (i == picked) return
        picked = i
        Minecraft.getInstance().gui.hud.getChat().rescaleChat() // lays the whole history out again
    }

    /** Chat lines on screen without a filter: the buttons stay put when you switch. */
    private var lines = 0

    /** Right above the topmost line of the open chat, [h] = their height on screen. */
    fun aboveChat(h: Int): Pair<Int, Int> {
        val mc = Minecraft.getInstance()
        val scale = mc.options.chatScale().get()
        val lineHeight = (9 * (mc.options.chatLineSpacing().get() + 1)).toInt()
        val perPage = ChatComponent.getHeight(mc.options.chatHeightFocused().get()) / lineHeight
        if (picked == 0) lines = (mc.gui.hud.getChat() as ChatComponentAccessor).kloron_trimmedMessages().size
        val chat = (lines.coerceAtMost(perPage) * lineHeight * scale).toInt()
        return 2 to (mc.window.guiScaledHeight - 40 - chat - h - 2).coerceAtLeast(2)
    }

    /** The button at this place on the screen, or null. */
    private fun at(mx: Double, my: Double): Int? {
        val e = HudLayout.chatTabs
        val window = Minecraft.getInstance().window
        val (ox, oy) = e.origin(WIDTH, H, window.guiScaledWidth, window.guiScaledHeight)
        return tabs.indices.firstOrNull { inRect((mx - ox) / e.scale, (my - oy) / e.scale, it * (W + 2), 0, W, H) }
    }

    fun piece(hover: Int? = null) = SlayerHud.Piece(HudLayout.chatTabs, WIDTH, H) { g ->
        tabs.forEachIndexed { i, (name, _) ->
            val x = i * (W + 2)
            val on = i == picked
            Draw.roundBordered(g, x, 0, W, H, if (on || i == hover) Theme.SURFACE_HOVER else Theme.PANEL, if (on) Theme.accent else Theme.PANEL_BORDER)
            Draw.centered(g, name, x + W / 2, 3, if (on) Theme.TEXT else Theme.TEXT_DIM)
        }
    }

    @JvmStatic
    fun draw(g: GuiGraphicsExtractor, mx: Int, my: Int) {
        if (!Config.chatTabs.value) return pick(0)
        Theme.useMenu()
        val p = piece(at(mx.toDouble(), my.toDouble()))
        HudLayout.place(g, p.element, p.w, p.h) { p.draw(g) }
    }

    @JvmStatic
    fun onClick(event: MouseButtonEvent): Boolean {
        if (!Config.chatTabs.value || event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false
        pick(at(event.x(), event.y()) ?: return false)
        return true
    }

    /** Self-check (dev runs). */
    fun check() {
        check(matches(1, "[21:51] §2Guild > §a[VIP] A§f: hi") && matches(1, "Guild > A joined.") && !matches(1, "§9Party §8> A: hi") && !matches(1, "A: Guild > hi")) { "guild tab" }
        check(matches(2, "§9Party §8> §b[MVP] A§f: hi") && !matches(2, "Guild > A: hi") && matches(0, "anything") && matches(2, "[21:51] [KA] x")) { "party tab" }
        check(matches(3, "§bCo-op > §b[MVP§c+§b] Kloron§f: dd") && !matches(3, "§9Party §8> A: hi")) { "co-op tab" }
    }
}

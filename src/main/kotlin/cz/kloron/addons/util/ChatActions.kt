package cz.kloron.addons.util

import com.mojang.blaze3d.platform.InputConstants
import cz.kloron.addons.config.Config
import cz.kloron.addons.mixin.ChatComponentAccessor
import cz.kloron.addons.util.Hypixel.stripFormatting
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.ActiveTextCollector
import net.minecraft.client.gui.TextAlignment
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import org.joml.Matrix3x2f
import org.joml.Vector2f

/** In open chat, the copy and translate keys act on the message under the mouse (right-click / Shift-click by default). */
object ChatActions {
    /** Finds the chat line drawn under the mouse (in chat's own coordinates, whatever its scale). */
    private class LineFinder(private val mx: Int, private val my: Int) : ActiveTextCollector {
        private var params = ActiveTextCollector.Parameters(Matrix3x2f())
        var hit: FormattedCharSequence? = null
        override fun defaultParameters() = params
        override fun defaultParameters(p: ActiveTextCollector.Parameters) { params = p }
        override fun accept(align: TextAlignment, x: Int, y: Int, p: ActiveTextCollector.Parameters, text: FormattedCharSequence) {
            val local = Matrix3x2f(p.pose()).invert().transformPosition(Vector2f(mx.toFloat(), my.toFloat()))
            val width = Minecraft.getInstance().font.width(text)
            if (local.y >= y - 1 && local.y < y + 9 && local.x >= x - 2 && local.x <= x + width + 2) hit = text
        }
        override fun acceptScrolling(text: Component, a: Int, b: Int, c: Int, d: Int, e: Int, p: ActiveTextCollector.Parameters) {}
    }

    @JvmStatic
    fun onClick(event: MouseButtonEvent, mode: ChatComponent.DisplayMode) =
        act(InputConstants.Type.MOUSE.getOrCreate(event.button()), event.modifiers(), event.x(), event.y(), mode)

    @JvmStatic
    fun onKey(event: KeyEvent, mode: ChatComponent.DisplayMode): Boolean {
        val mc = Minecraft.getInstance()
        return act(InputConstants.getKey(event), event.modifiers(), mc.mouseHandler.getScaledXPos(mc.window), mc.mouseHandler.getScaledYPos(mc.window), mode)
    }

    /** True when the input was one of the two keys over a message (and so is used up). */
    private fun act(key: InputConstants.Key, mods: Int, mx: Double, my: Double, mode: ChatComponent.DisplayMode): Boolean {
        val copy = Config.chatCopy.value && Config.chatCopyKey.matches(key, mods)
        val translate = Config.chatTranslate.value && Config.chatTranslateKey.matches(key, mods)
        if (!copy && !translate) return false
        val mc = Minecraft.getInstance()
        val chat = mc.gui.hud.getChat()
        val height = mc.window.guiScaledHeight
        val ticks = mc.gui.hud.guiTicks
        val x = mx.toInt(); val y = my.toInt()
        // a left click on a name, link or command keeps doing what the game does with it
        if (key.type == InputConstants.Type.MOUSE && key.value == InputConstants.MOUSE_BUTTON_LEFT) {
            val style = ActiveTextCollector.ClickableStyleFinder(mc.font, x, y).includeInsertions(mods and 1 != 0)
            chat.captureClickableText(style, height, ticks, mode)
            style.result()?.let { if (it.clickEvent != null || it.insertion != null) return false }
        }
        val finder = LineFinder(x, y)
        chat.captureClickableText(finder, height, ticks, mode)
        val line = finder.hit ?: return false
        val message = (chat as ChatComponentAccessor).kloron_trimmedMessages().firstOrNull { it.content() === line }?.parent() ?: return false
        val text = message.content().string.stripFormatting().replace(ChatTranslator.timestamp, "").trim()
        if (text.isEmpty()) return false
        if (copy) {
            mc.keyboardHandler.clipboard = text
            Msg.actionBar("Message copied", ChatFormatting.GREEN)
        }
        if (translate) ChatTranslator.translate(text)
        return true
    }
}

package cz.kloron.addons.util

import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent

/** Messages shown only to the player (never sent to the server). */
object Msg {
    private fun prefix(): MutableComponent =
        Component.literal("[KA] ").withColor(cz.kloron.addons.config.Config.menuAccent.value and 0xFFFFFF)

    fun chat(text: Component) {
        Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(prefix().append(text))
    }

    fun chat(text: String, color: ChatFormatting = ChatFormatting.GRAY) = chat(Component.literal(text).withStyle(color))

    fun actionBar(text: String, color: ChatFormatting) {
        Minecraft.getInstance().gui.hud.setOverlayMessage(Component.literal(text).withStyle(color), false)
    }
}

package cz.kloron.addons.util

import cz.kloron.addons.inventory.MenuSearch
import cz.kloron.addons.inventory.SackCache
import cz.kloron.addons.storage.StorageCache
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent

/** /ka find and /ka theme. Everything here is local; a result is opened only when the player clicks it. */
object Commands {
    fun find(query: String) {
        val q = query.trim().lowercase()
        if (q.length < 2) return Msg.chat("Type at least 2 letters.", ChatFormatting.RED)
        StorageCache.ensureLoaded(Hypixel.profileId)
        SackCache.ensureLoaded()
        val hits = ArrayList<Triple<String, Int, String?>>() // label, amount, command
        for ((page, items) in StorageCache.pages) {
            val n = items?.filter { !it.isEmpty && q in MenuSearch.textOf(it) }?.sumOf { it.count } ?: 0
            if (n > 0) hits += Triple(page.name, n, page.command)
        }
        val sackAmount = SackCache.items.values.filter { q in MenuSearch.textOf(it.stack) }.sumOf { it.amount }
        if (StorageCache.pages.values.all { it == null } && SackCache.items.isEmpty()) {
            return Msg.chat("Nothing saved yet - open /storage (and your sacks) once so KloronAddons knows what's inside.", ChatFormatting.YELLOW)
        }
        if (hits.isEmpty() && sackAmount == 0L) return Msg.chat("\"$query\" was not found in your storage.", ChatFormatting.YELLOW)

        Msg.chat(Component.literal("\"$query\" found in:").withStyle(ChatFormatting.GRAY))
        val chat = Minecraft.getInstance().gui.hud.getChat()
        for ((label, n, command) in hits.sortedByDescending { it.second }.take(12)) {
            chat.addClientSystemMessage(line(label, n.toLong(), command))
        }
        if (hits.size > 12) chat.addClientSystemMessage(Component.literal("  ... and ${hits.size - 12} more pages").withStyle(ChatFormatting.DARK_GRAY))
        if (sackAmount > 0) chat.addClientSystemMessage(line("Sacks", sackAmount, "sacks"))
    }

    private fun line(label: String, amount: Long, command: String?): Component {
        val text = Component.literal("  ▸ ").withStyle(ChatFormatting.DARK_GRAY)
            .append(Component.literal(label).withStyle(ChatFormatting.WHITE))
            .append(Component.literal("  x" + "%,d".format(java.util.Locale.ROOT, amount)).withStyle(ChatFormatting.GRAY))
        if (command == null) return text
        return text.withStyle { s ->
            s.withClickEvent(ClickEvent.RunCommand("/$command"))
                .withHoverEvent(HoverEvent.ShowText(Component.literal("Click to open ($command)").withStyle(ChatFormatting.YELLOW)))
        }
    }

    fun exportTheme() {
        val code = ThemeCodes.export()
        Minecraft.getInstance().keyboardHandler.clipboard = code
        Msg.chat(
            Component.literal("Theme code copied to the clipboard. ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal("[show]").withStyle { s ->
                    s.withColor(ChatFormatting.AQUA)
                        .withHoverEvent(HoverEvent.ShowText(Component.literal(code)))
                        .withClickEvent(ClickEvent.CopyToClipboard(code))
                })
                .append(Component.literal(" Friends use it with /ka theme import <code>.").withStyle(ChatFormatting.GRAY))
        )
    }

    fun importTheme(code: String?) {
        val text = code ?: Minecraft.getInstance().keyboardHandler.clipboard.trim()
        try {
            val n = ThemeCodes.import(text)
            Msg.chat("Theme applied ($n settings). Undo: reset them in /ka.", ChatFormatting.GREEN)
        } catch (e: Exception) {
            Msg.chat(
                if (code == null) "The clipboard has no KloronAddons theme code (it starts with KA1-)." else "That is not a valid KloronAddons theme code.",
                ChatFormatting.RED
            )
        }
    }
}

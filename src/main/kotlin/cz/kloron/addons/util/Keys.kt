package cz.kloron.addons.util

import com.mojang.blaze3d.platform.InputConstants
import cz.kloron.addons.config.Config
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.resources.Identifier

/**
 * Key bindings, listed under "KloronAddons" in Options > Controls.
 * Command keys send exactly one command per key press (the same the player could type).
 */
object Keys {
    private val category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("kloronaddons", "main"))

    val lock: KeyMapping = KeyMappingHelper.registerKeyMapping(
        KeyMapping("key.kloronaddons.lock", InputConstants.KEY_L, category)
    )

    /**
     * Item overview: Ctrl+O. Not a key mapping on purpose - vanilla already uses O, and Ctrl+O is
     * caught before vanilla sees it, so nothing else opens with it.
     */
    @JvmStatic
    fun overviewMatches(event: net.minecraft.client.input.KeyEvent) =
        Config.itemOverview.value && event.hasControlDownWithQuirk() && event.key() == InputConstants.KEY_O

    /** Toggles fullbright. No key until the player picks one. */
    val fullbright: KeyMapping = KeyMappingHelper.registerKeyMapping(
        KeyMapping("key.kloronaddons.fullbright", InputConstants.UNKNOWN.value, category)
    )

    /** Turns the line to your boss on and off. No key until the player picks one. */
    val bossLine: KeyMapping = KeyMappingHelper.registerKeyMapping(
        KeyMapping("key.kloronaddons.bossLine", InputConstants.UNKNOWN.value, category)
    )

    /** Music: the PC's media keys (previous, play / pause, next). No keys until the player picks them. */
    private val music = cz.kloron.addons.ui.Music.Key.entries.map { k ->
        k to KeyMappingHelper.registerKeyMapping(KeyMapping("key.kloronaddons.music.${k.name.lowercase()}", InputConstants.UNKNOWN.value, category))
    }

    private val commands = listOf("storage", "pets", "wardrobe", "sacks", "equipment").map { cmd ->
        cmd to KeyMappingHelper.registerKeyMapping(
            KeyMapping("key.kloronaddons.$cmd", InputConstants.UNKNOWN.value, category)
        )
    }

    private var lastCommand = 0L

    fun init() {}

    fun tick(mc: Minecraft) {
        while (lock.consumeClick()) {}
        while (fullbright.consumeClick()) {
            if (mc.gui.screen() != null) continue
            Config.fullbright.set(!Config.fullbright.value)
            Config.save()
            Msg.actionBar(if (Config.fullbright.value) "Fullbright on" else "Fullbright off", net.minecraft.ChatFormatting.YELLOW)
        }
        while (bossLine.consumeClick()) {
            if (mc.gui.screen() != null) continue
            Config.slayerLine.set(!Config.slayerLine.value)
            Config.save()
            Msg.actionBar(if (Config.slayerLine.value) "Line to your boss on" else "Line to your boss off", net.minecraft.ChatFormatting.YELLOW)
        }
        for ((k, key) in music) while (key.consumeClick()) if (Config.musicControls.value) cz.kloron.addons.ui.Music.press(k)
        for ((cmd, key) in commands) {
            while (key.consumeClick()) {
                if (!Config.commandKeys.value || mc.gui.screen() != null || !Hypixel.onHypixel) continue
                val now = System.currentTimeMillis()
                if (now - lastCommand < 350) continue
                lastCommand = now
                mc.player?.connection?.sendCommand(cmd)
            }
        }
    }
}

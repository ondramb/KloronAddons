package cz.kloron.addons

import cz.kloron.addons.config.Config
import cz.kloron.addons.config.ConfigScreen
import cz.kloron.addons.storage.StorageOverlay
import cz.kloron.addons.ui.LevelColors
import cz.kloron.addons.util.Hypixel
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.ClientCommands
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import org.slf4j.LoggerFactory

object KloronAddons : ClientModInitializer {
    const val MOD_ID = "kloronaddons"
    val LOGGER = LoggerFactory.getLogger("KloronAddons")!!
    val VERSION: String by lazy {
        FabricLoader.getInstance().getModContainer(MOD_ID).map { it.metadata.version.friendlyString }.orElse("dev")
    }

    /** Screen to open on the next tick (opening it directly from a command would be closed by the chat screen). */
    private var pendingConfig = false

    override fun onInitializeClient() {
        Config.load()
        StorageOverlay.init()

        // Client-side commands: handled locally by Fabric, never sent to the server.
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            for (name in listOf("ka", "kloronaddons")) {
                dispatcher.register(ClientCommands.literal(name).executes {
                    pendingConfig = true
                    1
                })
            }
        }

        ClientTickEvents.END_CLIENT_TICK.register { mc ->
            if (pendingConfig) {
                pendingConfig = false
                mc.gui.setScreen(ConfigScreen(null))
            }
            StorageOverlay.tick(mc)
        }

        // "/ec" -> "/storage" (only the bare command typed by the player, see StorageOverlay.rewriteCommand)
        ClientSendMessageEvents.MODIFY_COMMAND.register { command -> StorageOverlay.rewriteCommand(command) }

        // new SkyBlock level colours in chat (only how the line is shown here)
        ClientReceiveMessageEvents.MODIFY_GAME.register { message, overlay ->
            if (overlay) message else LevelColors.recolorChat(message)
        }

        ClientReceiveMessageEvents.GAME.register { message, overlay ->
            if (!overlay) Hypixel.onChat(message.string)
        }

        ClientPlayConnectionEvents.DISCONNECT.register { _, _ ->
            StorageOverlay.onDisconnect()
            Hypixel.reset()
        }
        ClientLifecycleEvents.CLIENT_STOPPING.register {
            StorageOverlay.onDisconnect()
            Config.save()
        }
        if (System.getProperty("kloron.audit") == "true") {
            // development check: load every mixin target now, so a broken injection fails immediately
            ClientLifecycleEvents.CLIENT_STARTED.register {
                org.spongepowered.asm.mixin.MixinEnvironment.getCurrentEnvironment().audit()
                LOGGER.info("KloronAddons mixin audit finished")
            }
        }
        LOGGER.info("KloronAddons {} loaded", VERSION)
    }

    val mc: Minecraft get() = Minecraft.getInstance()
}

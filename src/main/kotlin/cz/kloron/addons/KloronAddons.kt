package cz.kloron.addons

import cz.kloron.addons.config.Config
import cz.kloron.addons.config.ConfigScreen
import cz.kloron.addons.storage.StorageOverlay
import cz.kloron.addons.ui.LevelColors
import com.mojang.brigadier.arguments.StringArgumentType
import cz.kloron.addons.inventory.ItemOverview
import cz.kloron.addons.inventory.SackCache
import cz.kloron.addons.ui.ChatTweaks
import cz.kloron.addons.ui.Cooldowns
import cz.kloron.addons.ui.HudTheme
import cz.kloron.addons.util.Commands
import cz.kloron.addons.util.Hypixel
import cz.kloron.addons.util.Keys
import cz.kloron.addons.util.Msg
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback
import net.fabricmc.fabric.api.event.player.UseItemCallback
import net.minecraft.world.InteractionResult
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
    private var pendingNew = false
    private var pendingOverview = false
    private var pendingHud = false
    private var pendingGuide = false
    private var pendingHeld = false
    private var pendingDrops = false
    private var pendingScreen: (() -> net.minecraft.client.gui.screens.Screen?)? = null

    override fun onInitializeClient() {
        Config.load()
        StorageOverlay.init()

        // Client-side commands: handled locally by Fabric, never sent to the server.
        net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.register { _, level, _, entity, _ ->
            if (level.isClientSide && entity is net.minecraft.world.entity.LivingEntity && entity !is net.minecraft.world.entity.player.Player) { cz.kloron.addons.slayer.Slayer.onAttack(entity); cz.kloron.addons.mining.Mining.onAttack(entity) }
            net.minecraft.world.InteractionResult.PASS
        }
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            dispatcher.register(ClientCommands.literal("praytorng").executes { cz.kloron.addons.ui.Pray.start(); 1 })
            for (name in listOf("ka", "kloronaddons")) {
                dispatcher.register(
                    ClientCommands.literal(name)
                        .executes { pendingConfig = true; 1 }
                        .then(ClientCommands.literal("find").then(
                            ClientCommands.argument("item", StringArgumentType.greedyString())
                                .executes { Commands.find(StringArgumentType.getString(it, "item")); 1 }
                        ).executes { Msg.chat("Usage: /ka find <item name>"); 1 })
                        .then(ClientCommands.literal("items").executes { pendingOverview = true; 1 })
                        .then(ClientCommands.literal("hud").executes { pendingHud = true; 1 })
                        .then(ClientCommands.literal("guide").executes { pendingGuide = true; 1 })
                        .then(ClientCommands.literal("replays").executes { pendingScreen = { cz.kloron.addons.replay.LibraryScreen() }; 1 })
                        .then(ClientCommands.literal("replay").executes { pendingScreen = { cz.kloron.addons.replay.Replay.watchLast(); null }; 1 }
                            .then(ClientCommands.literal("watch").then(ClientCommands.argument("id", com.mojang.brigadier.arguments.LongArgumentType.longArg())
                                .executes { val id = com.mojang.brigadier.arguments.LongArgumentType.getLong(it, "id"); pendingScreen = { cz.kloron.addons.replay.Replay.watch(id); null }; 1 }))
                            .then(ClientCommands.literal("save").then(ClientCommands.argument("id", com.mojang.brigadier.arguments.LongArgumentType.longArg())
                                .executes { val id = com.mojang.brigadier.arguments.LongArgumentType.getLong(it, "id"); pendingScreen = { cz.kloron.addons.replay.Replay.save(id); null }; 1 })))
                        .then(ClientCommands.literal("drops").executes { pendingDrops = true; 1 })
                        .then(ClientCommands.literal("sessions").executes { pendingScreen = { cz.kloron.addons.session.SessionScreen() }; 1 })
                        .then(ClientCommands.literal("times").executes { pendingScreen = { cz.kloron.addons.session.SessionScreen(graph = true) }; 1 })
                        .then(ClientCommands.literal("goal").executes { pendingScreen = { cz.kloron.addons.session.GoalScreen() }; 1 }
                            .then(ClientCommands.argument("item", StringArgumentType.greedyString())
                                .executes { val item = StringArgumentType.getString(it, "item"); pendingScreen = { cz.kloron.addons.session.GoalScreen(item) }; 1 }))
                        .then(ClientCommands.literal("new").executes { pendingNew = true; 1 })
                        .then(ClientCommands.literal("dye").executes { cz.kloron.addons.ui.DyeDrop.preview(); 1 }
                            .then(ClientCommands.literal("double").executes { cz.kloron.addons.ui.DyeDrop.preview(true); 1 })
                            .then(ClientCommands.literal("nothing").executes { cz.kloron.addons.ui.DyeDrop.preview(false); 1 }))
                        .then(ClientCommands.literal("rng").also { rng ->
                            for (k in cz.kloron.addons.ui.RngDrop.Kind.entries) rng.then(ClientCommands.literal(k.name.lowercase()).executes { cz.kloron.addons.ui.RngDrop.preview(k); 1 }
                                .then(ClientCommands.literal("double").executes { cz.kloron.addons.ui.RngDrop.preview(k, true); 1 })
                                .then(ClientCommands.literal("nothing").executes { cz.kloron.addons.ui.RngDrop.preview(k, false); 1 }))
                        }.executes { Msg.chat("Usage: /ka rng <dungeon|slayer|corpse|nucleus> [double|nothing]"); 1 })
                        .then(ClientCommands.literal("helditem").executes { pendingHeld = true; 1 })
                        .then(ClientCommands.literal("alert")
                            .then(ClientCommands.literal("add").then(
                                ClientCommands.argument("text", StringArgumentType.greedyString())
                                    .executes { cz.kloron.addons.util.ChatAlerts.add(StringArgumentType.getString(it, "text")); 1 }))
                            .then(ClientCommands.literal("remove").then(
                                ClientCommands.argument("n", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1))
                                    .executes { cz.kloron.addons.util.ChatAlerts.remove(com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(it, "n")); 1 }))
                            .then(ClientCommands.literal("list").executes { cz.kloron.addons.util.ChatAlerts.list(); 1 })
                            .executes { cz.kloron.addons.util.ChatAlerts.list(); 1 })
                        .then(ClientCommands.literal("pb").executes { cz.kloron.addons.slayer.Slayer.printBests(); 1 })
                        .then(ClientCommands.literal("session")
                            .then(ClientCommands.literal("reset").executes { cz.kloron.addons.slayer.Slayer.resetSession(); 1 })
                            .then(ClientCommands.literal("pause").executes { cz.kloron.addons.slayer.Slayer.pauseSession(); 1 })
                            .then(ClientCommands.literal("continue").executes { cz.kloron.addons.slayer.Slayer.continueSession(); 1 }))
                        .then(ClientCommands.literal("profit")
                            .then(ClientCommands.literal("session").executes { cz.kloron.addons.slayer.SlayerProfit.view(0); 1 })
                            .then(ClientCommands.literal("total").executes { cz.kloron.addons.slayer.SlayerProfit.view(1); 1 })
                            .then(ClientCommands.literal("resettotal").executes { cz.kloron.addons.slayer.SlayerProfit.resetTotal(); 1 })
)
                        .then(ClientCommands.literal("users")
                            // shortcut: only a name check on this client (the mod is open source), enough to keep it out of everyone's command list
                            .requires { cz.kloron.addons.util.ModUsers.isOwner() }
                            .then(ClientCommands.literal("reload").executes { cz.kloron.addons.util.ModUsers.reload(); 1 }))
                        .then(ClientCommands.literal("namecolor")
                            .then(ClientCommands.argument("hex", StringArgumentType.greedyString())
                                .executes { cz.kloron.addons.util.ModUsers.setColors(StringArgumentType.getString(it, "hex")); 1 }))
                        .then(ClientCommands.literal("helmet")
                            .then(ClientCommands.literal("reset").executes { cz.kloron.addons.slayer.DoubleOrNothing.resetSession(); 1 }))
                        .then(ClientCommands.literal("mining")
                            .then(ClientCommands.literal("reset").executes { cz.kloron.addons.mining.MiningProfit.resetSession(); 1 })
                            .then(ClientCommands.literal("resettotal").executes { cz.kloron.addons.mining.MiningProfit.resetTotal(); 1 })
                            .executes { cz.kloron.addons.mining.MiningProfit.print(); 1 })
                        .then(ClientCommands.literal("dungeon")
                            .then(ClientCommands.literal("reset").executes { cz.kloron.addons.dungeon.Dungeons.resetSession(); 1 })
                            .then(ClientCommands.literal("resettotal").executes { cz.kloron.addons.dungeon.Dungeons.resetTotal(); 1 })
                            .executes { cz.kloron.addons.dungeon.Dungeons.print(); 1 })
                        .then(ClientCommands.literal("theme")
                            .then(ClientCommands.literal("export").executes { Commands.exportTheme(); 1 })
                            .then(ClientCommands.literal("import")
                                .executes { Commands.importTheme(null); 1 }
                                .then(ClientCommands.argument("code", StringArgumentType.greedyString())
                                    .executes { Commands.importTheme(StringArgumentType.getString(it, "code")); 1 })))
                )
            }
        }
        Keys.init()
        cz.kloron.addons.slayer.SlayerHud.init()
        cz.kloron.addons.replay.Replay.init()
        cz.kloron.addons.util.ChatAlerts.init()
        cz.kloron.addons.ui.DyeDrop.init()
        cz.kloron.addons.ui.Pray.init()
        cz.kloron.addons.ui.RngDrop.init()
        cz.kloron.addons.session.Goal.load()
        net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.END_EXTRACTION.register { ctx ->
            cz.kloron.addons.replay.Replay.drawPaths()
            cz.kloron.addons.slayer.SlayerWorld.drawLine(ctx.camera(), ctx.deltaTracker().getGameTimeDeltaPartialTick(false))
        }

        // tooltips: short numbers (only how the text is shown)
        ItemTooltipCallback.EVENT.register { stack, _, _, lines ->
            cz.kloron.addons.dungeon.Croesus.tooltip(stack, lines)
            if (Config.shortNumbers.value >= 2) for (i in lines.indices) lines[i] = HudTheme.tooltipLine(lines[i])
        }
        // abilities without mana cost start their cooldown on right-click
        UseItemCallback.EVENT.register { player, level, hand ->
            if (level.isClientSide) { Cooldowns.onUse(player.getItemInHand(hand)); cz.kloron.addons.mining.Mining.onRightClick(player.getItemInHand(hand)) }
            InteractionResult.PASS
        }
        // the pickaxe ability also fires when you right-click a block
        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register { player, level, hand, _ ->
            if (level.isClientSide) cz.kloron.addons.mining.Mining.onRightClick(player.getItemInHand(hand))
            InteractionResult.PASS
        }

        ClientTickEvents.END_CLIENT_TICK.register { mc ->
            cz.kloron.addons.slayer.DoubleOrNothing.tick(mc)
            if (pendingConfig) {
                pendingConfig = false
                mc.gui.setScreen(ConfigScreen(null))
            }
            if (pendingNew) {
                pendingNew = false
                mc.gui.setScreen(ConfigScreen(null, onlyNew = true))
            }
            pendingScreen?.let { pendingScreen = null; it()?.let(mc.gui::setScreen) }
            if (pendingDrops) {
                pendingDrops = false
                mc.gui.setScreen(cz.kloron.addons.drops.DropScreen())
            }
            if (pendingHeld) {
                pendingHeld = false
                cz.kloron.addons.ui.HeldItemScreen.open()
            }
            if (pendingGuide) {
                pendingGuide = false
                mc.gui.setScreen(cz.kloron.addons.guide.GuideScreen())
            }
            if (pendingHud) {
                pendingHud = false
                mc.gui.setScreen(cz.kloron.addons.ui.HudEditorScreen(null))
            }
            if (pendingOverview) {
                pendingOverview = false
                if (Config.itemOverview.value) ItemOverview.open() else Msg.chat("Turn on \"Item overview\" in /ka > Storage first.")
            }
            StorageOverlay.tick(mc)
            Keys.tick(mc)
            cz.kloron.addons.ui.Music.tick()
            cz.kloron.addons.util.ModUsers.tick(mc)
            cz.kloron.addons.util.ChatAlerts.tick()
            cz.kloron.addons.util.UpdateCheck.tick(mc)
            if (Config.itemOverview.value) SackCache.tick(mc)
            cz.kloron.addons.slayer.Slayer.tick(mc)
            cz.kloron.addons.replay.Replay.tick(mc)
            cz.kloron.addons.slayer.SlayerProfit.watchMenus()
            cz.kloron.addons.slayer.RngMeter.tick()
            cz.kloron.addons.mining.Mining.tick()
            cz.kloron.addons.mining.MiningProfit.tick()
            cz.kloron.addons.session.Sessions.tick()
            cz.kloron.addons.session.Goal.tick()
            cz.kloron.addons.util.BuffWarnings.tick()
            cz.kloron.addons.util.SkyBlockEvents.tick()
            cz.kloron.addons.ui.DyeDrop.tick()
            cz.kloron.addons.ui.Pray.tick()
            cz.kloron.addons.ui.RngDrop.tick()
            cz.kloron.addons.dungeon.Dungeons.tick()
            cz.kloron.addons.guide.Guides.tick()
        }

        // "/ec" -> "/storage" (only the bare command typed by the player, see StorageOverlay.rewriteCommand)
        ClientSendMessageEvents.MODIFY_COMMAND.register { command -> StorageOverlay.rewriteCommand(command) }

        // new SkyBlock level colours in chat (only how the line is shown here)
        ClientReceiveMessageEvents.MODIFY_GAME.register { message, overlay ->
            if (overlay) message else LevelColors.recolorChat(message)
        }

        ClientReceiveMessageEvents.ALLOW_GAME.register { message, overlay ->
            overlay || (ChatTweaks.allow(message.string) && cz.kloron.addons.slayer.SlayerWorld.allowChat(message.string))
        }

        ClientReceiveMessageEvents.GAME.register { message, overlay ->
            if (!overlay) {
                Hypixel.onChat(message.string)
                Cooldowns.onChat(message.string)
                cz.kloron.addons.util.ChatAlerts.onChat(message.string)
                cz.kloron.addons.slayer.Slayer.onChat(message.string)
                cz.kloron.addons.replay.Replay.onChat(message.string)
                cz.kloron.addons.slayer.DoubleOrNothing.onChat(message)
                cz.kloron.addons.ui.RngDrop.onChat(message.string)
                cz.kloron.addons.slayer.SlayerProfit.onChat(message)
                cz.kloron.addons.mining.Mining.onChat(message)
                cz.kloron.addons.dungeon.Dungeons.onChat(message)
                cz.kloron.addons.drops.DropLog.onChat(message)
                cz.kloron.addons.mining.MiningProfit.onChat(message.string)
                cz.kloron.addons.slayer.GummyBear.onChat(message.string)
                cz.kloron.addons.slayer.RngMeter.onChat(message.string)
                cz.kloron.addons.ui.DyeDrop.onChat(message.string)
                cz.kloron.addons.util.SkyBlockEvents.onChat(message.string)
            }
        }

        // other mods can hide the "Stored XP" line from chat
        ClientReceiveMessageEvents.GAME_CANCELED.register { message, overlay -> if (!overlay) cz.kloron.addons.slayer.RngMeter.onChat(message.string) }

        ClientPlayConnectionEvents.DISCONNECT.register { _, _ ->
            StorageOverlay.onDisconnect()
            SackCache.saveNow()
            cz.kloron.addons.slayer.SlayerProfit.saveNow()
            cz.kloron.addons.mining.Mining.saveNow()
            cz.kloron.addons.session.Sessions.saveNow()
            Hypixel.reset()
            cz.kloron.addons.slayer.Slayer.reset()
            cz.kloron.addons.slayer.SlayerWorld.reset()
        }
        ClientLifecycleEvents.CLIENT_STOPPING.register {
            StorageOverlay.onDisconnect()
            SackCache.saveNow()
            cz.kloron.addons.slayer.SlayerProfit.saveNow()
            cz.kloron.addons.mining.Mining.saveNow()
            cz.kloron.addons.session.Sessions.saveNow()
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

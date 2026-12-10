package cz.kloron.addons.storage

import cz.kloron.addons.config.Config
import cz.kloron.addons.util.Hypixel
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack

/**
 * Decides when the custom overlay replaces Hypixel's Ender Chest / Backpack menu.
 *
 * Fair-play notes - the overlay is purely a different way of drawing the same menu:
 *  - every item move is the normal vanilla click on the real slot (the mouse position is just
 *    mapped to where we draw that slot); one user click = exactly the packets vanilla would send,
 *  - switching pages sends the ordinary /enderchest N or /backpack N command, once per click,
 *    with a cooldown so it can never spam,
 *  - nothing runs on its own: no timers that click, no automatic sorting or moving of items,
 *  - only data the player has already seen is shown; nothing is downloaded.
 */
object StorageOverlay {
    private val mc get() = Minecraft.getInstance()

    /** The view keeps scroll position / search between page switches. */
    val view = OverlayView()

    /** The container screen the overlay is currently drawn on. */
    private var attached: ContainerScreen? = null
    var currentMenu: StorageMenu? = null
        private set

    private var switchPendingUntil = 0L
    private var lastPageOpen = 0L
    private var userClosing = false

    private const val PAGE_OPEN_COOLDOWN_MS = 350L
    private const val SWITCH_TIMEOUT_MS = 2500L

    private val emptyPageMarkers = setOf("red_stained_glass_pane", "brown_stained_glass_pane", "gray_dye")

    fun init() {}

    /** Overlay for this screen, if it is active on it. Called from mixins. */
    @JvmStatic
    fun activeFor(screen: Screen?): OverlayView? = if (screen != null && screen === attached) view else null

    private fun wantsOverlay(menu: StorageMenu): Boolean {
        if (!Config.storageEnabled.value || !Hypixel.inSkyblock) return false
        return when (menu) {
            StorageMenu.Overview -> true
            is StorageMenu.Page -> menu.page.isEnderChest || Config.storageBackpacks.value
        }
    }

    /** Set by the container's onClose(): the player closed the menu on purpose (Esc / E). */
    @JvmStatic
    fun onUserClose(screen: Screen) {
        if (screen === attached) userClosing = true
    }

    /**
     * Called at the start of Gui.setScreen. Returns a screen to show instead of [new], or null to keep it.
     * Used so that switching pages (server closes the old menu, then opens the new one) does not
     * flash the game world or re-centre the mouse in between.
     */
    @JvmStatic
    fun onSetScreen(old: Screen?, new: Screen?): Screen? {
        val wasAttached = old != null && old === attached
        if (wasAttached) {
            snapshot(old)
            attached = null
            currentMenu = null
        }

        if (new is ContainerScreen) {
            val menu = StorageMenu.detect(new)
            if (menu != null && wantsOverlay(menu)) {
                Hypixel.profileId.let(StorageCache::ensureLoaded)
                if (menu is StorageMenu.Page) StorageCache.markExists(menu.page)
                attached = new
                currentMenu = menu
                switchPendingUntil = 0
                view.onAttach(menu)
            } else if (wasAttached || old is TransitionScreen) {
                switchPendingUntil = 0
                StorageCache.saveNow()
                view.onSessionEnd()
            }
            userClosing = false
            return null
        }

        val switching = System.currentTimeMillis() < switchPendingUntil
        if (new == null && wasAttached && switching && !userClosing) {
            // the server closed the old page because we asked for another one - bridge the gap
            return TransitionScreen()
        }

        userClosing = false
        if (wasAttached || old is TransitionScreen) {
            switchPendingUntil = 0
            StorageCache.saveNow()
            view.onSessionEnd()
        }
        return null
    }

    private val enderChestCommands = setOf("ec", "enderchest")

    /**
     * Client-side alias: a bare /ec or /enderchest typed by the player is sent as /storage, so the
     * window opens on the overview with every page. Still exactly one command for one command typed;
     * commands with a page number (including the ones this mod sends) are left alone.
     */
    @JvmStatic
    fun rewriteCommand(command: String): String {
        if (!Config.storageEnabled.value || !Config.storageEcOpensOverview.value || !Hypixel.inSkyblock) return command
        return if (command.trim().lowercase() in enderChestCommands) "storage" else command
    }

    /** Opens another page by the command the player would type. One call per click, rate limited. */
    fun openPage(page: StoragePage) {
        val now = System.currentTimeMillis()
        if (now - lastPageOpen < PAGE_OPEN_COOLDOWN_MS) return
        val connection = mc.player?.connection ?: return
        lastPageOpen = now
        switchPendingUntil = now + SWITCH_TIMEOUT_MS
        connection.sendCommand(page.command)
    }

    fun tick(mc: Minecraft) {
        val screen = mc.gui.screen()
        if (screen is TransitionScreen && System.currentTimeMillis() > switchPendingUntil) {
            mc.gui.setScreen(null)
        }
        if (screen is ContainerScreen && screen === attached) snapshot(screen)
        else if (screen is ContainerScreen && Hypixel.inSkyblock && StorageMenu.detect(screen) == StorageMenu.Overview) {
            // even when backpacks are shown in vanilla, the overview tells us which Ender Chest pages exist
            Hypixel.profileId.let(StorageCache::ensureLoaded)
            scanOverview(screen)
        }
        StorageCache.saveIfDue()
    }

    fun onDisconnect() {
        StorageCache.saveNow()
        attached = null
        currentMenu = null
        view.onSessionEnd(force = true)
    }

    /** Copies what is currently in the open menu into the cache (only once the server has filled it). */
    private fun snapshot(screen: Screen) {
        if (screen !is ContainerScreen) return
        when (val menu = StorageMenu.detect(screen)) {
            StorageMenu.Overview -> scanOverview(screen)
            is StorageMenu.Page -> {
                val chest = screen.menu
                val size = chest.rowCount * 9
                if (size <= 9) return
                val slots = chest.slots.filter { it.container !is Inventory }.take(size)
                // the first row is Hypixel's navigation bar; while it is empty the contents have not arrived yet
                if (slots.take(9).all { it.item.isEmpty }) return
                StorageCache.putPage(menu.page, slots.drop(9).map { it.item })
            }
            null -> {}
        }
    }

    private fun scanOverview(screen: ContainerScreen) {
        val slots = screen.menu.slots.filter { it.container !is Inventory }
        if (slots.all { it.item.isEmpty }) return
        for ((i, slot) in slots.withIndex()) {
            val page = StoragePage.fromOverviewSlot(i) ?: continue
            val stack = slot.item
            if (stack.isEmpty) continue
            if (isEmptyMarker(stack)) StorageCache.remove(page) else StorageCache.markExists(page)
        }
    }

    private fun isEmptyMarker(stack: ItemStack) = BuiltInRegistries.ITEM.getKey(stack.item).path in emptyPageMarkers
}

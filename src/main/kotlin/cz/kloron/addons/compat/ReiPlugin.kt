package cz.kloron.addons.compat

import cz.kloron.addons.slayer.SessionButton
import me.shedaniel.math.Rectangle
import me.shedaniel.rei.api.client.REIRuntime
import me.shedaniel.rei.api.client.gui.widgets.WidgetWithBounds
import me.shedaniel.rei.api.client.plugins.REIClientPlugin
import me.shedaniel.rei.api.client.registry.screen.ExclusionZones
import me.shedaniel.rei.api.client.registry.screen.ExclusionZonesProvider
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen

/**
 * Loaded by REI only when it is installed: its item list stays off our panels and their buttons in
 * your inventory and the menus of dungeon chests, so its items and tooltips don't sit over them.
 */
class ReiPlugin : REIClientPlugin {
    override fun registerExclusionZones(zones: ExclusionZones) {
        zones.register(InventoryScreen::class.java, ExclusionZonesProvider<InventoryScreen> { screen ->
            SessionButton.zones(screen).map { (x, y, w, h) -> Rectangle(x, y, w, h) }
        })
        zones.register(ContainerScreen::class.java, ExclusionZonesProvider<ContainerScreen> { screen ->
            SessionButton.zones(screen).map { (x, y, w, h) -> Rectangle(x, y, w, h) }
        })
    }

    companion object {
        /** Where REI's item grid is now (x, y, w, h), null when it is hidden. Call only with REI installed. */
        @JvmStatic
        fun visibleEntryGrid(): IntArray? {
            val rei = REIRuntime.getInstance()
            if (!rei.isOverlayVisible) return null
            val b = (rei.overlay.orElse(null)?.entryList as? WidgetWithBounds)?.bounds ?: return null
            return if (b.width > 0 && b.height > 0) intArrayOf(b.x, b.y, b.width, b.height) else null
        }
    }
}

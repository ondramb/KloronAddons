package cz.kloron.addons.compat

import cz.kloron.addons.slayer.SessionButton
import me.shedaniel.math.Rectangle
import me.shedaniel.rei.api.client.plugins.REIClientPlugin
import me.shedaniel.rei.api.client.registry.screen.ExclusionZones
import me.shedaniel.rei.api.client.registry.screen.ExclusionZonesProvider
import net.minecraft.client.gui.screens.inventory.InventoryScreen

/**
 * Loaded by REI only when it is installed: its item list stays off our panels and their buttons in
 * your inventory, so its items and tooltips don't sit over them.
 */
class ReiPlugin : REIClientPlugin {
    override fun registerExclusionZones(zones: ExclusionZones) {
        zones.register(InventoryScreen::class.java, ExclusionZonesProvider<InventoryScreen> { screen ->
            SessionButton.zones(screen).map { (x, y, w, h) -> Rectangle(x, y, w, h) }
        })
    }
}

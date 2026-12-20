package cz.kloron.addons.inventory

import cz.kloron.addons.config.Config
import cz.kloron.addons.util.Hypixel
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.ItemStack

/** Shift + left-click an attribute in the Attribute Menu: opens the bazaar for its shard ("/bz Drowned Shard") instead of the click. */
object AttributeBazaar {
    private val source = Regex("^Source: (.+ Shard)\\b")

    fun shardOf(stack: ItemStack): String? =
        stack.get(DataComponents.LORE)?.lines()?.firstNotNullOfOrNull { source.find(it.string.trim())?.groupValues?.get(1) }

    /** Called from MultiPlayerGameModeMixin, where every slot click ends up: another mod takes left clicks before the menu sees them. */
    @JvmStatic
    fun onContainerInput(slotNum: Int, button: Int, input: ContainerInput): Boolean {
        if (!Config.attributeBazaar.value || !Hypixel.inSkyblock || input != ContainerInput.QUICK_MOVE || button != 0) return false
        val mc = Minecraft.getInstance()
        val screen = mc.gui.screen() as? AbstractContainerScreen<*> ?: return false
        if (!screen.title.string.contains("Attribute Menu")) return false
        val shard = screen.menu.slots.getOrNull(slotNum)?.item?.let { shardOf(it) } ?: return false
        mc.player?.connection?.sendCommand("bz $shard") ?: return false
        return true
    }
}

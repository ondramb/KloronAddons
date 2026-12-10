package cz.kloron.addons.storage

import com.mojang.serialization.JsonOps
import cz.kloron.addons.KloronAddons
import cz.kloron.addons.config.Config
import net.minecraft.client.Minecraft
import net.minecraft.world.item.ItemStack

/**
 * Icons the player picked for storage pages. Saved in the config as item data, so SkyBlock items
 * with custom head textures keep their look. Purely visual: nothing is sent to the server.
 */
object PageIcons {
    private val decoded = HashMap<Int, ItemStack>()

    private fun ops() = Minecraft.getInstance().let { mc ->
        (mc.level?.registryAccess() ?: mc.connection?.registryAccess())?.createSerializationContext(JsonOps.INSTANCE)
    }

    fun get(page: StoragePage): ItemStack? {
        decoded[page.index]?.let { return it }
        val json = Config.pageIcons[page.index] ?: return null
        val ops = ops() ?: return null
        val stack = ItemStack.CODEC.parse(ops, json).result().orElse(null) ?: run {
            KloronAddons.LOGGER.warn("Could not read icon of storage page {}", page.index)
            Config.pageIcons.remove(page.index)
            return null
        }
        decoded[page.index] = stack
        return stack
    }

    fun set(page: StoragePage, stack: ItemStack) {
        if (stack.isEmpty) return
        val icon = stack.copyWithCount(1)
        val ops = ops() ?: return
        val json = ItemStack.CODEC.encodeStart(ops, icon).result().orElse(null) ?: return
        Config.pageIcons[page.index] = json
        decoded[page.index] = icon
        Config.save()
    }

    fun remove(page: StoragePage) {
        decoded.remove(page.index)
        if (Config.pageIcons.remove(page.index) != null) Config.save()
    }
}

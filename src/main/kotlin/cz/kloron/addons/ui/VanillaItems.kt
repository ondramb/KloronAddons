package cz.kloron.addons.ui

import com.google.common.collect.ImmutableMultimap
import com.google.gson.JsonParser
import com.mojang.authlib.GameProfile
import com.mojang.authlib.properties.Property
import com.mojang.authlib.properties.PropertyMap
import cz.kloron.addons.KloronAddons
import cz.kloron.addons.config.Config
import cz.kloron.addons.util.Hypixel
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.ResolvableProfile
import java.util.UUID
import java.util.WeakHashMap

/**
 * "Vanilla item textures": SkyBlock items are drawn the way they looked before Hypixel's resource pack.
 *
 * Hypixel gives items a model from its pack (item_model = "hypixel_skyblock:..."). For every SkyBlock
 * item ID we know the Minecraft item it used to be and, for heads, the head texture
 * (kloronaddons/skyblock-items.json, see THIRD_PARTY_NOTICES.txt). A copy of the item with that look
 * is made only for drawing; the real item, its tooltip and everything sent to the server stay the same.
 * The resource pack itself stays loaded, so items missing from the list can still use it.
 */
object VanillaItems {
    private class Look(val item: Item, val profile: ResolvableProfile?)

    /** SkyBlock ID -> old look. Loaded once, the first time the option is used. */
    private val looks: Map<String, Look> by lazy { load() }

    /** Real stack -> stack to draw. Weak keys: an entry goes away together with its item. */
    private val cache = WeakHashMap<ItemStack, ItemStack>()

    private fun load(): Map<String, Look> {
        val start = System.currentTimeMillis()
        val out = HashMap<String, Look>(9000)
        try {
            val stream = VanillaItems::class.java.getResourceAsStream("/kloronaddons/skyblock-items.json")
                ?: error("item list missing from the jar")
            val root = stream.reader(Charsets.UTF_8).use { JsonParser.parseReader(it).asJsonObject }
            for ((id, value) in root.entrySet()) {
                val arr = value.asJsonArray
                val item = BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(arr[0].asString)).orElse(null) ?: continue
                val texture = if (arr.size() > 1) arr[1].asString else null
                out[id] = Look(item, texture?.let(::headProfile))
            }
            KloronAddons.LOGGER.info("Loaded {} SkyBlock item looks in {} ms", out.size, System.currentTimeMillis() - start)
        } catch (e: Exception) {
            KloronAddons.LOGGER.error("Could not load the SkyBlock item list", e)
        }
        return out
    }

    /** A head profile that only carries the skin texture (same UUID for the same texture, so skins are cached). */
    private fun headProfile(texture: String): ResolvableProfile {
        val props = PropertyMap(ImmutableMultimap.of("textures", Property("textures", texture)))
        val uuid = UUID.nameUUIDFromBytes(texture.toByteArray(Charsets.UTF_8))
        return ResolvableProfile.createResolved(GameProfile(uuid, "SkyBlockItem", props))
    }

    private fun usesPackModel(stack: ItemStack): Boolean {
        val model = stack.get(DataComponents.ITEM_MODEL) ?: return false
        return model.namespace != Identifier.DEFAULT_NAMESPACE
    }

    /** The stack to draw instead of [stack] (or [stack] itself when nothing changes). */
    @JvmStatic
    fun displayStack(stack: ItemStack): ItemStack {
        if (!Config.vanillaItemModels.value || stack.isEmpty || !usesPackModel(stack) || !Hypixel.onHypixel) return stack
        return cache.getOrPut(stack) { build(stack) }
    }

    private fun build(stack: ItemStack): ItemStack {
        val id = stack.get(DataComponents.CUSTOM_DATA)?.copyTag()?.getStringOr("id", "") ?: ""
        val look = if (id.isEmpty()) null else looks[id]
        if (look == null) {
            // not in the list: items that only exist in the pack are plain paper underneath, keep their pack look
            if (stack.`is`(Items.PAPER) && Config.vanillaPaperItems.value == 0) return stack
            return stack.copy().also(::useOwnModel)
        }
        val shown = if (stack.`is`(look.item)) stack.copy() else stack.transmuteCopy(look.item)
        useOwnModel(shown)
        look.profile?.let { shown.set(DataComponents.PROFILE, it) }
        return shown
    }

    /** Back to the item's own model (removing the component would leave no model at all). */
    private fun useOwnModel(stack: ItemStack) {
        val own = stack.item.components().get(DataComponents.ITEM_MODEL)
        if (own != null) stack.set(DataComponents.ITEM_MODEL, own) else stack.remove(DataComponents.ITEM_MODEL)
    }

    /** Item model id the swap animation should use (matches what is drawn). */
    @JvmStatic
    fun modelFor(stack: ItemStack, id: Identifier): Identifier {
        val shown = displayStack(stack)
        return if (shown === stack) id else shown.get(DataComponents.ITEM_MODEL) ?: id
    }

    /** Settings changed: build the looks again. */
    fun clearCache() = cache.clear()
}

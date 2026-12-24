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
import net.minecraft.world.item.ItemDisplayContext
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

    /** The head look of a SkyBlock item, null when the list has none. */
    fun head(id: String): ResolvableProfile? = looks[id]?.profile

    /** The item as it looks in the game, by its SkyBlock ID; null when the list has none. */
    fun stack(id: String): ItemStack? = looks[id]?.let { l -> ItemStack(l.item).also { s -> l.profile?.let { s.set(DataComponents.PROFILE, it) } } }

    private fun usesPackModel(stack: ItemStack): Boolean {
        val model = stack.get(DataComponents.ITEM_MODEL) ?: return false
        return model.namespace != Identifier.DEFAULT_NAMESPACE
    }

    /** The stack to draw instead of [stack] (or [stack] itself when nothing changes). */
    @JvmStatic
    @JvmOverloads
    fun displayStack(stack: ItemStack, context: ItemDisplayContext = ItemDisplayContext.GUI): ItemStack {
        if (!Config.vanillaItemModels.value || stack.isEmpty || !usesPackModel(stack) || !Hypixel.onHypixel) return stack
        // Hypixel builds parts of the world from items without a SkyBlock ID (ores, decorations); without
        // the pack they would turn into their plain base block (a copper block instead of the ore), so
        // outside menus and your hands they keep the pack look
        if (!isShownAsItem(context) && skyblockId(stack).isEmpty()) return stack
        return cache.getOrPut(stack) { build(stack) }
    }

    private fun isShownAsItem(context: ItemDisplayContext) = context == ItemDisplayContext.GUI || context.firstPerson() ||
        context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND

    private fun skyblockId(stack: ItemStack): String =
        stack.get(DataComponents.CUSTOM_DATA)?.copyTag()?.getStringOr("id", "") ?: ""

    /** Blaze slayer daggers: the old look changed with the attunement (Ashen, Auric, Spirit, Crystal). */
    private val attunedDaggers = setOf(
        "FIREDUST_DAGGER", "BURSTFIRE_DAGGER", "HEARTFIRE_DAGGER", // Ashen / Auric
        "MAWDUST_DAGGER", "BURSTMAW_DAGGER", "HEARTMAW_DAGGER",    // Spirit / Crystal
    )

    /** The attunement a dagger is switched to (see [attunedSword]), -1 when it has none. */
    fun attuneMode(stack: ItemStack): Int = stack.get(DataComponents.CUSTOM_DATA)?.copyTag()?.getIntOr("td_attune_mode", -1) ?: -1

    /** Sword for `td_attune_mode`: 0 Ashen = stone, 1 Auric = gold, 2 Spirit = iron, 3 Crystal = diamond. */
    private fun attunedSword(mode: Int): Item? = when (mode) {
        0 -> Items.STONE_SWORD
        1 -> Items.GOLDEN_SWORD
        2 -> Items.IRON_SWORD
        3 -> Items.DIAMOND_SWORD
        else -> null
    }

    private fun build(stack: ItemStack): ItemStack {
        val tag = stack.get(DataComponents.CUSTOM_DATA)?.copyTag()
        val fullId = tag?.getStringOr("id", "") ?: ""
        val id = fullId.removePrefix("STARRED_") // fragged items look like the normal ones
        val look = looks[fullId] ?: looks[id]
        if (look == null) {
            // not in the list: items that only exist in the pack are plain paper underneath, keep their pack look
            if (stack.`is`(Items.PAPER) && Config.vanillaPaperItems.value == 0) return stack
            return stack.copy().also(::useOwnModel)
        }
        val item = (if (id in attunedDaggers) attunedSword(attuneMode(stack)) else null) ?: look.item
        val shown = if (stack.`is`(item)) stack.copy() else stack.transmuteCopy(item)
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

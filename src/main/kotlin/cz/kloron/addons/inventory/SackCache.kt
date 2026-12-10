package cz.kloron.addons.inventory

import cz.kloron.addons.KloronAddons
import cz.kloron.addons.storage.StorageCache
import cz.kloron.addons.util.Hypixel
import cz.kloron.addons.util.Hypixel.stripFormatting
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtAccounter
import net.minecraft.nbt.NbtIo
import net.minecraft.world.item.ItemStack
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * What the player has seen in their sacks: when a sack menu is open, the "Stored: 4,135/20,160"
 * line of every item is remembered. Only data from menus the player opened themselves.
 */
object SackCache {
    class Entry(val stack: ItemStack, val amount: Long)

    private val dir = FabricLoader.getInstance().configDir.resolve("kloronaddons/storage")
    val items = LinkedHashMap<String, Entry>()
    private var loadedKey: String? = null
    private var dirty = false
    private var lastSave = 0L
    private var lastScan = 0L

    private val storedRegex = Regex("^Stored: ([0-9,.]+)([kKmM]?)/")

    fun ensureLoaded() {
        val key = StorageCache.keyFor(Hypixel.profileId) + "_sacks"
        if (key == loadedKey) return
        if (loadedKey != null) saveNow()
        loadedKey = key
        items.clear()
        val file = dir.resolve("$key.nbt")
        if (!Files.exists(file)) return
        try {
            val ops = StorageCache.registryOps() ?: return
            val root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap())
            for (name in root.keySet()) {
                val e = root.getCompound(name).orElse(null) ?: continue
                val stack = e.getCompound("item").flatMap { ItemStack.CODEC.parse(ops, it).result() }.orElse(ItemStack.EMPTY)
                if (!stack.isEmpty) items[name] = Entry(stack, e.getLongOr("amount", 0L))
            }
        } catch (ex: Exception) {
            KloronAddons.LOGGER.error("Could not read sack cache {}", file, ex)
        }
    }

    /** Every few ticks: if a sack menu is open, remember its contents. */
    fun tick(mc: Minecraft) {
        val screen = mc.gui.screen() as? ContainerScreen ?: return saveIfDue()
        val now = System.currentTimeMillis()
        if (now - lastScan < 500) return
        lastScan = now
        val title = screen.title.string.stripFormatting().trim()
        if (!title.endsWith("Sack") || !Hypixel.onHypixel) return
        ensureLoaded()
        val size = screen.menu.rowCount * 9
        for (i in 0 until size.coerceAtMost(screen.menu.slots.size)) {
            val stack = screen.menu.slots[i].item
            if (stack.isEmpty) continue
            val lore = stack.get(DataComponents.LORE)?.lines()?.map { it.string.trim() } ?: continue
            val amount = lore.firstNotNullOfOrNull { storedRegex.find(it) }?.let { parse(it.groupValues[1], it.groupValues[2]) } ?: continue
            val name = stack.hoverName.string.stripFormatting().trim()
            val old = items[name]
            if (old != null && old.amount == amount) continue
            if (amount <= 0L) { if (items.remove(name) != null) dirty = true; continue }
            items[name] = Entry(stack.copyWithCount(1), amount)
            dirty = true
        }
    }

    private fun parse(num: String, unit: String): Long? {
        val v = num.replace(",", "").toDoubleOrNull() ?: return null
        return (v * when (unit.lowercase()) { "k" -> 1e3; "m" -> 1e6; else -> 1.0 }).toLong()
    }

    private fun saveIfDue() {
        if (dirty && System.currentTimeMillis() - lastSave > 10_000) saveNow()
    }

    fun saveNow() {
        val key = loadedKey ?: return
        if (!dirty) return
        val ops = StorageCache.registryOps() ?: return
        val root = CompoundTag()
        for ((name, e) in items) {
            val tag = CompoundTag()
            tag.putLong("amount", e.amount)
            ItemStack.CODEC.encodeStart(ops, e.stack).result().ifPresent { tag.put("item", it) }
            root.put(name, tag)
        }
        dirty = false
        lastSave = System.currentTimeMillis()
        try {
            Files.createDirectories(dir)
            val file = dir.resolve("$key.nbt")
            val tmp = file.resolveSibling("$key.nbt.tmp")
            NbtIo.writeCompressed(root, tmp)
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
        } catch (ex: Exception) {
            KloronAddons.LOGGER.error("Could not save sack cache", ex)
        }
    }
}

package cz.kloron.addons.storage

import cz.kloron.addons.KloronAddons
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.NbtAccounter
import net.minecraft.nbt.NbtIo
import net.minecraft.nbt.NbtOps
import net.minecraft.world.item.ItemStack
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.TreeMap
import java.util.concurrent.Executors

/**
 * Local copy of what the player has seen in their storage pages, so pages that are not open
 * can still be shown. It only ever contains items the player has looked at themselves; nothing
 * is downloaded. Stored per Minecraft account and SkyBlock profile in config/kloronaddons/storage.
 */
object StorageCache {
    private val dir: Path = FabricLoader.getInstance().configDir.resolve("kloronaddons/storage")
    private val io = Executors.newSingleThreadExecutor { Thread(it, "KloronAddons-Storage-IO").apply { isDaemon = true } }

    /** Known pages. A null value means "the page exists but its contents were not seen yet". */
    val pages: TreeMap<StoragePage, List<ItemStack>?> = TreeMap()

    private var loadedKey: String? = null
    var dirty = false
        private set
    private var lastSave = 0L

    private fun keyFor(profile: String?): String {
        val uuid = Minecraft.getInstance().user.profileId.toString()
        return if (profile == null) uuid else "${uuid}_$profile"
    }

    /** Makes sure the cache for the current account/profile is loaded. */
    fun ensureLoaded(profile: String?) {
        val key = keyFor(profile)
        if (key == loadedKey) return
        if (loadedKey != null) saveNow()
        loadedKey = key
        pages.clear()
        dirty = false
        val file = dir.resolve("$key.nbt")
        if (!Files.exists(file)) return
        try {
            val ops = registryOps() ?: return
            val root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap())
            for (k in root.keySet()) {
                val idx = k.toIntOrNull() ?: continue
                val entry = root.getCompound(k).orElse(null) ?: continue
                val list = entry.getList("items").orElse(null)
                if (list == null) {
                    pages[StoragePage(idx)] = null
                    continue
                }
                pages[StoragePage(idx)] = (0 until list.size).map { i ->
                    val tag = list.getCompound(i).orElse(null)
                    if (tag == null || tag.isEmpty) ItemStack.EMPTY
                    else ItemStack.CODEC.parse(ops, tag).result().orElse(ItemStack.EMPTY)
                }
            }
        } catch (e: Exception) {
            KloronAddons.LOGGER.error("Could not read storage cache {}", file, e)
        }
    }

    fun putPage(page: StoragePage, items: List<ItemStack>) {
        val old = pages[page]
        if (old != null && old.size == items.size && old.indices.all { ItemStack.matches(old[it], items[it]) }) return
        pages[page] = items.map { it.copy() }
        dirty = true
    }

    fun markExists(page: StoragePage) {
        if (page !in pages) { pages[page] = null; dirty = true }
    }

    fun remove(page: StoragePage) {
        if (pages.containsKey(page)) {
            pages.remove(page)
            dirty = true
        }
    }

    fun saveIfDue() {
        if (dirty && System.currentTimeMillis() - lastSave > 15_000) saveNow()
    }

    /** Encodes on the calling (render) thread, writes the file on a background thread. */
    fun saveNow() {
        val key = loadedKey ?: return
        if (!dirty) return
        val ops = registryOps() ?: return
        val root = CompoundTag()
        for ((page, items) in pages) {
            val entry = CompoundTag()
            if (items != null) {
                val list = ListTag()
                for (stack in items) {
                    list.add(if (stack.isEmpty) CompoundTag() else ItemStack.CODEC.encodeStart(ops, stack).result().orElse(CompoundTag()))
                }
                entry.put("items", list)
            }
            root.put(page.index.toString(), entry)
        }
        dirty = false
        lastSave = System.currentTimeMillis()
        val file = dir.resolve("$key.nbt")
        io.execute {
            try {
                Files.createDirectories(dir)
                val tmp = file.resolveSibling("$key.nbt.tmp")
                NbtIo.writeCompressed(root, tmp)
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: Exception) {
                KloronAddons.LOGGER.error("Could not save storage cache", e)
            }
        }
    }

    private fun registryOps() = Minecraft.getInstance().let { mc ->
        (mc.level?.registryAccess() ?: mc.connection?.registryAccess())?.createSerializationContext(NbtOps.INSTANCE)
    }
}

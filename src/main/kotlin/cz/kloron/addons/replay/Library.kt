package cz.kloron.addons.replay

import cz.kloron.addons.KloronAddons
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.SharedConstants
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** Your replays: the saved ones as files in config/kloronaddons/replays, the last few of this game only in memory. */
object Library {
    /** [id] is when it was recorded. [body] is the packed clip while it isn't a file. */
    class Entry(val id: Long, val title: String, val ticks: Int, val kill: Boolean, val drops: List<String>, val version: String, val data: Int) {
        var body: ByteArray? = null
        var file: Path? = null
        var star = false
        var size = 0L
        val saved get() = file != null
        fun load(): ByteArray = body ?: DataInputStream(Files.newInputStream(file!!).buffered()).use { header(it); it.readAllBytes() }
    }

    private const val MAGIC = 0x4B415232 // KAR2
    private const val UNSAVED = 10
    private var dir: Path = FabricLoader.getInstance().configDir.resolve("kloronaddons/replays")
    val version: String get() = SharedConstants.getCurrentVersion().name()
    private var read = false
    private val list = ArrayList<Entry>()

    /** Newest first. */
    val entries: List<Entry> get() {
        if (!read) { read = true; list += scan(); list.sortByDescending { it.id } }
        return list
    }
    fun find(id: Long) = entries.firstOrNull { it.id == id }

    private fun header(d: DataInputStream): Entry {
        require(d.readInt() == MAGIC) { "not a replay" }
        return Entry(d.readLong(), d.readUTF(), d.readInt(), d.readBoolean(), List(d.readInt().also { require(it in 0..999) }) { d.readUTF() }, d.readUTF(), d.readInt())
    }

    private fun header(f: Path) = DataInputStream(Files.newInputStream(f).buffered()).use(::header).also { it.file = f; it.star = f.fileName.toString().contains(STAR); it.size = Files.size(f) }

    private fun scan(): List<Entry> {
        if (!Files.isDirectory(dir)) return emptyList()
        return Files.list(dir).use { s -> s.filter { it.toString().endsWith(".kareplay") }.toList() }.mapNotNull { f ->
            try {
                header(f)
            } catch (e: Exception) { KloronAddons.LOGGER.warn("Could not read replay {}: {}", f.fileName, e.toString()); null }
        }
    }

    /** A new one, not saved yet. The oldest unsaved one makes room for it. */
    fun add(e: Entry) {
        entries; list.add(0, e); e.size = e.body?.size?.toLong() ?: 0
        list.filter { !it.saved }.drop(UNSAVED).forEach(list::remove)
    }

    private const val STAR = ".star"
    private fun name(e: Entry) = dir.resolve("${e.id}${if (e.star) STAR else ""}.kareplay")

    fun save(e: Entry): Boolean = e.saved || guard {
        Files.createDirectories(dir)
        val to = name(e); val tmp = to.resolveSibling("${to.fileName}.tmp")
        DataOutputStream(Files.newOutputStream(tmp).buffered()).use { d ->
            d.writeInt(MAGIC); d.writeLong(e.id); d.writeUTF(e.title); d.writeInt(e.ticks); d.writeBoolean(e.kill)
            d.writeInt(e.drops.size); e.drops.forEach(d::writeUTF); d.writeUTF(e.version); d.writeInt(Clip.dataVersion); d.write(e.body!!)
        }
        Files.move(tmp, to, StandardCopyOption.REPLACE_EXISTING)
        e.file = to; e.size = Files.size(to); e.body = null
    }

    /** The star is part of the file's name, so it needs no list beside the files. A starred one is worth keeping: it is saved too. */
    fun star(e: Entry) {
        e.star = !e.star
        val ok = if (!e.saved) save(e) else guard { val to = name(e); Files.move(e.file!!, to); e.file = to }
        if (!ok) e.star = !e.star
    }

    fun delete(e: Entry) { if (guard { e.file?.let(Files::deleteIfExists) }) list.remove(e) }

    private inline fun guard(run: () -> Unit) = try { run(); true } catch (x: Exception) { KloronAddons.LOGGER.warn("Replay file: {}", x.toString()); cz.kloron.addons.util.Msg.chat("Could not write the replay file: ${x.message}"); false }

    fun check() {
        val oldDir = dir; val oldList = ArrayList(list); val oldRead = read
        dir = Files.createTempDirectory("ka-replay")
        try {
            list.clear(); read = true
            for (i in 1..12L) add(Entry(i, "Blaze IV", 400, true, listOf("Dice ★"), "x", Clip.dataVersion).also { it.body = byteArrayOf(1, 2, i.toByte()) })
            check(list.size == UNSAVED && list[0].id == 12L) { "replays kept ${list.size}" }
            save(list[0]); star(list[1]); list.clear(); read = false
            check(entries.map { it.id } == listOf(12L, 11L) && entries[1].star && !entries[0].star && entries[0].drops == listOf("Dice ★")) { "replays read back" }
            check(entries[0].load().toList() == listOf<Byte>(1, 2, 12)) { "replay body" }
            star(entries[1]); delete(entries[0]); list.clear(); read = false
            check(entries.map { it.id } == listOf(11L) && !entries[0].star) { "replay star or delete" }
            delete(entries[0])
        } finally { Files.deleteIfExists(dir); dir = oldDir; list.clear(); list += oldList; read = oldRead }
    }
}

package cz.kloron.addons.drops

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import cz.kloron.addons.KloronAddons
import cz.kloron.addons.config.Config
import cz.kloron.addons.dungeon.Dungeons
import cz.kloron.addons.mining.MiningProfit
import cz.kloron.addons.slayer.DoubleOrNothing
import cz.kloron.addons.slayer.SlayerProfit
import cz.kloron.addons.ui.RngDrop
import cz.kloron.addons.util.Hypixel.stripFormatting
import cz.kloron.addons.util.Prices
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.network.chat.Component
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Your rare drops from slayers, dungeon chests, frozen corpses and nucleus runs, with how many bosses (or runs) each one took. Rare: Hypixel calls it
 * "CRAZY RARE" or better (in a chest: "RARE REWARD!"), or it is worth at least "Counts from". Saved between games.
 */
object DropLog {
    /** [source]: "Inferno Demonlord IV" or a floor ("M7"); [count]: how many of it you had done by then. */
    class Drop(val at: Long, val name: String, val amount: Int, val source: String, val count: Int, val color: Int, var helmet: String = "") {
        /** As the buttons of [DropScreen]: 1 slayers, 2 dungeons, 3 mining. */
        val from get() = if (isFloor(source)) 2 else if (mining(source)) 3 else 1
        val value get() = Dungeons.price(name) * amount * (if (helmet == "doubled") 2 else if (helmet == "deleted") 0 else 1)
    }

    private val floor = Regex("[EFM][1-7]?|\\?")
    fun isFloor(source: String) = floor.matches(source)
    private fun mining(source: String) = source == NUCLEUS || source.endsWith(" Corpse")
    fun unit(source: String, n: Int): String {
        val one = if (isFloor(source) || source == NUCLEUS) "run" else if (mining(source)) "corpse" else "boss"
        return if (n == 1) one else if (one == "boss") "bosses" else one + "s"
    }

    private class Data { val drops = ArrayList<Drop>(); val counts = HashMap<String, Int>() }
    private var file = FabricLoader.getInstance().configDir.resolve("kloronaddons/drops.json")
    private var loaded: Data? = null
    private val data get() = loaded ?: load().also { loaded = it }

    /** Oldest first. */
    val drops: List<Drop> get() = data.drops
    fun done(source: String) = data.counts[source] ?: 0

    /** A boss died or a run began. */
    fun count(source: String) {
        if (!Config.dropLog.value) return
        data.counts.merge(source, 1, Int::plus)
        save()
    }

    /** How many bosses or runs it took since the last one like it (or since the start), 0 when the history is off. */
    fun since(name: String, source: String) =
        if (Config.dropLog.value) done(source) - (data.drops.lastOrNull { it.name == name && it.source == source }?.count ?: 0) else 0

    private const val NUCLEUS = MiningProfit.NUCLEUS
    private val lootTitle = Regex("^(?:(LAPIS|UMBER|TUNGSTEN|VANGUARD) CORPSE LOOT!|CRYSTAL NUCLEUS LOOT BUNDLE)$")
    private val lootLine = Regex("^ {4}\\s*(\\S.*?)(?: x([\\d,]+))?$")
    /** Whose rewards chat is listing right now. */
    private var loot: String? = null
    private var lootAt = 0L

    /** The rewards of a frozen corpse or a nucleus run: a title, then a line per item, up to the closing line. */
    fun onChat(message: Component) {
        if (!Config.dropLog.value && !Config.rngDrop.value && !Config.corpseProfit.value && !Config.nucleusProfit.value && !Config.sessions.value) return
        for (line in message.string.stripFormatting().split('\n')) {
            val plain = line.trim()
            lootTitle.matchEntire(plain)?.let { m ->
                loot = m.groupValues[1].let { if (it.isEmpty()) NUCLEUS else it.lowercase().replaceFirstChar(Char::uppercase) + " Corpse" }
                lootAt = System.currentTimeMillis()
                count(loot!!)
                MiningProfit.onTitle(loot!!)
            }
            val source = loot ?: continue
            if (plain.startsWith("▬") || System.currentTimeMillis() - lootAt > 3000L) { loot = null; continue }
            val m = lootLine.matchEntire(line) ?: continue
            val name = Prices.clean(m.groupValues[1]); val n = m.groupValues[2].replace(",", "").toIntOrNull() ?: 1
            MiningProfit.onItem(source, name, n)
            SlayerProfit.learnColor(message, name)
            RngDrop.onDrop(if (source == NUCLEUS) RngDrop.Kind.NUCLEUS else RngDrop.Kind.CORPSE, name, n, source)
            add(name, n, source, false, SlayerProfit.colorOf(name))
        }
    }

    private val minimum = listOf(10e6, 25e6, 50e6, 100e6, Double.MAX_VALUE)

    fun add(name: String, amount: Int, source: String, rare: Boolean, color: Int, helmet: String = "") {
        if (!Config.dropLog.value) return
        if (!rare && Dungeons.price(name) * amount < minimum[Config.dropLogMin.value]) return
        data.drops += Drop(System.currentTimeMillis(), name, amount, source, done(source), color, helmet)
        if (data.drops.size > 5000) data.drops.removeAt(0)
        save()
    }

    private val slayerRare = Regex("^(?!RARE DROP!|VERY RARE DROP!)[A-Z ]*DROP!.*")
    /** A "... DROP!" line while on a slayer quest. */
    fun onSlayerDrop(line: String, name: String, amount: Int, boss: String, color: Int) {
        RngDrop.onDrop(RngDrop.Kind.SLAYER, name, amount, boss)
        add(name, amount, boss, slayerRare.matches(line), color)
    }

    /** Double or Nothing says what it did right after the drop's own line. */
    fun onHelmet(doubled: Boolean, name: String) {
        if (!Config.dropLog.value) return
        val d = data.drops.lastOrNull { DoubleOrNothing.same(it.name, name) && it.from == 1 && it.helmet.isEmpty() && System.currentTimeMillis() - it.at < 3000L } ?: return
        d.helmet = if (doubled) "doubled" else "deleted"
        save()
    }

    /** Each drop with how many bosses or runs it took since the same one before it (null: the first one). */
    fun withLast(): List<Pair<Drop, Drop?>> {
        val last = HashMap<Pair<String, String>, Drop>()
        return data.drops.map { it to last.put(it.name to it.source, it) }
    }

    fun check() {
        val hadFile = file; val had = loaded; val on = Config.dropLog.value; val min = Config.dropLogMin.value
        file = file.resolveSibling("drops.check.json"); loaded = Data(); Config.dropLog.set(true); Config.dropLogMin.set(4)
        try {
            val blaze = "Inferno Demonlord IV"
            repeat(3) { count(blaze) }
            onSlayerDrop("RARE DROP! Blaze Ashes (+170 Magic Find)", "Blaze Ashes", 1, blaze, 0)
            onSlayerDrop("VERY RARE DROP! (Duplex I)", "Duplex I", 1, blaze, 0)
            onSlayerDrop("CRAZY RARE DROP! (High Class Archfiend Dice) (+170 Magic Find)", "High Class Archfiend Dice", 1, blaze, 5)
            onHelmet(false, "High Class Archfiend Dice")
            repeat(7) { count(blaze) }; count("M7")
            onSlayerDrop("INSANE DROP! (High Class Archfiend Dice)", "High Class Archfiend Dice", 1, blaze, 5)
            add("Recombobulator 3000", 1, "M7", true, 0, "doubled")
            fun all() = withLast().map { (d, last) -> "${d.name} ${d.source} ${d.count} ${last?.count} ${d.helmet}" }
            fun ok() = all() == listOf("High Class Archfiend Dice $blaze 3 null deleted", "High Class Archfiend Dice $blaze 10 3 ", "Recombobulator 3000 M7 1 null doubled")
            check(ok()) { "drop history ${all()}" }
            for (l in listOf("  VANGUARD CORPSE LOOT! ", "", "  REWARDS", "    Blue Goblin Egg", "    Glacite Powder x50,039", "▬▬▬", "    Not loot")) onChat(Component.literal(l))
            check(done("Vanguard Corpse") == 1 && loot == null && unit("Vanguard Corpse", 2) == "corpses" && since("x", blaze) == 10 && since("High Class Archfiend Dice", blaze) == 0) { "mining loot" }
            loaded = null
            check(ok() && done(blaze) == 10 && drops[0].color == 5) { "saved drop history" }
        } finally {
            Files.deleteIfExists(file)
            file = hadFile; loaded = had; Config.dropLog.set(on); Config.dropLogMin.set(min)
        }
    }

    private fun load(): Data {
        val out = Data()
        try {
            if (Files.exists(file)) {
                val root = JsonParser.parseString(Files.readString(file)).asJsonObject
                root.getAsJsonObject("done").entrySet().forEach { (k, v) -> out.counts[k] = v.asInt }
                for (e in root.getAsJsonArray("drops")) e.asJsonObject.let { o ->
                    out.drops += Drop(o.get("at").asLong, o.get("name").asString, o.get("amount").asInt, o.get("source").asString, o.get("count").asInt, o.get("color").asInt, o.get("helmet")?.asString.orEmpty())
                }
            }
        } catch (e: Exception) {
            KloronAddons.LOGGER.warn("Could not read the drop history: {}", e.toString())
            // the next save would overwrite it
            try { Files.copy(file, file.resolveSibling("drops.broken.json"), StandardCopyOption.REPLACE_EXISTING) } catch (_: Exception) {}
        }
        return out
    }

    private fun save() {
        try {
            val root = JsonObject()
            root.add("done", JsonObject().apply { data.counts.toSortedMap().forEach { (k, v) -> addProperty(k, v) } })
            root.add("drops", JsonArray().apply {
                for (d in data.drops) add(JsonObject().apply {
                    addProperty("at", d.at); addProperty("name", d.name); addProperty("amount", d.amount); addProperty("source", d.source)
                    addProperty("count", d.count); addProperty("color", d.color); if (d.helmet.isNotEmpty()) addProperty("helmet", d.helmet)
                })
            })
            Files.createDirectories(file.parent)
            val tmp = file.resolveSibling("drops.json.tmp")
            Files.writeString(tmp, GsonBuilder().setPrettyPrinting().create().toJson(root))
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) { KloronAddons.LOGGER.warn("Could not save the drop history: {}", e.toString()) }
    }
}

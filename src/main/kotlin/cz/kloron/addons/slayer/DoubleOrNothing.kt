package cz.kloron.addons.slayer

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import cz.kloron.addons.KloronAddons
import cz.kloron.addons.config.Config
import cz.kloron.addons.ui.Access
import cz.kloron.addons.util.Hypixel.stripFormatting
import cz.kloron.addons.util.Msg
import cz.kloron.addons.util.Prices
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponents
import net.minecraft.world.entity.EquipmentSlot
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The "Double or Nothing" helmet: every drop it doubles or deletes, valued at today's prices, for
 * this session (since the game started or your last reset) and for all time.
 */
object DoubleOrNothing {
    /** How often each item was doubled and deleted (counting stack sizes). */
    class Tally(var doubled: Int = 0, var deleted: Int = 0)

    // "JACKPOT! You just DOUBLED a Enchanted Blaze Powder!", "WOMP WOMP! You just DELETED a Tungsten Key x4!"
    private val regex = Regex("^(?:JACKPOT! You just (DOUBLED)|WOMP WOMP! You just DELETED) an? (.+?)(?: x(\\d+))?!$")

    private val session = HashMap<String, Tally>()
    private val file = FabricLoader.getInstance().configDir.resolve("kloronaddons/helmet_stats.json")
    private val total: MutableMap<String, Tally> by lazy { load() }

    /** The helmet you last wore, for the panel's icon and name. */
    private var helmet: net.minecraft.world.item.ItemStack? = null

    /** Wearing the helmet now (its lore names the ability). */
    val worn: Boolean
        get() {
            val head = Minecraft.getInstance().player?.getItemBySlot(EquipmentSlot.HEAD) ?: return false
            val on = head.get(DataComponents.LORE)?.lines()?.any { it.string.contains("Ability: Double or Nothing") } == true
            if (on) helmet = head
            return on
        }

    fun onChat(text: String) {
        if (!Config.helmetPanel.value) return
        val (doubled, name, n) = parse(text.stripFormatting().trim()) ?: return
        for (map in listOf(session, total)) map.getOrPut(name) { Tally() }.let { if (doubled) it.doubled += n else it.deleted += n }
        save()
        Prices.ensure()
    }

    /** (doubled, item name, count) of a helmet message, null for any other line. */
    fun parse(text: String): Triple<Boolean, String, Int>? {
        val m = regex.matchEntire(text) ?: return null
        return Triple(m.groupValues[1].isNotEmpty(), Prices.clean(m.groupValues[2]), m.groupValues[3].toIntOrNull() ?: 1)
    }

    fun resetSession() {
        session.clear()
        Msg.chat("Double or Nothing session reset.")
    }

    /** Summary of [map]: coins won and lost, and the most valuable doubled and deleted drop. */
    class Summary(val doubled: Int, val deleted: Int, val won: Double, val lost: Double, val best: Pair<String, Double>?, val worst: Pair<String, Double>?) {
        val profit get() = won - lost
    }

    fun summary(map: Map<String, Tally>): Summary {
        var won = 0.0; var lost = 0.0
        var best: Pair<String, Double>? = null; var worst: Pair<String, Double>? = null
        for ((name, t) in map) {
            val p = Prices.of(name) ?: 0.0
            won += p * t.doubled; lost += p * t.deleted
            if (t.doubled > 0 && (best == null || p > best.second)) best = name to p
            if (t.deleted > 0 && (worst == null || p > worst.second)) worst = name to p
        }
        return Summary(map.values.sumOf { it.doubled }, map.values.sumOf { it.deleted }, won, lost, best, worst)
    }

    fun panelRows(): List<Slayer.Row> {
        if (!Config.helmetPanel.value || (!worn && session.isEmpty())) return emptyList()
        Prices.ensure()
        val s = summary(session)
        val all = summary(total)
        val good = Access.goodColor(); val bad = Access.badColor()
        val out = ArrayList<Slayer.Row>()
        out += Slayer.Row.Title(helmet?.hoverName?.string?.stripFormatting() ?: "Double or Nothing", 0xFFFFAA00.toInt(), helmet)
        out += Slayer.Row.Stat("Doubled", "${s.doubled}  ${if (s.won > 0) "+" else ""}${coins(s.won)}", good)
        out += Slayer.Row.Stat("Deleted", "${s.deleted}  ${if (s.lost > 0) "-" else ""}${coins(s.lost)}", bad)
        out += Slayer.Row.Stat("Session profit", signed(s.profit), if (s.profit >= 0) good else bad)
        s.best?.let { out += Slayer.Row.Stat("Best doubled", "${it.first} ${coins(it.second)}", good) }
        s.worst?.let { out += Slayer.Row.Stat("Worst deleted", "${it.first} ${coins(it.second)}", bad) }
        out += Slayer.Row.Stat("All-time", "${all.doubled} / ${all.deleted}  ${signed(all.profit)}", if (all.profit >= 0) good else bad)
        if (!Prices.loaded) out += Slayer.Row.Note("Loading prices...", 0xFF9CA3AF.toInt())
        return out
    }

    fun samplePanel(): List<Slayer.Row> = listOf(
        Slayer.Row.Title("High Class Archfiend Helmet", 0xFFFFAA00.toInt(), helmet ?: net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_HELMET)),
        Slayer.Row.Stat("Doubled", "14  +62.4M", Access.goodColor()),
        Slayer.Row.Stat("Deleted", "11  -33.1M", Access.badColor()),
        Slayer.Row.Stat("Session profit", "+29.3M", Access.goodColor()),
        Slayer.Row.Stat("Best doubled", "Soul of the Omega 140M", Access.goodColor()),
        Slayer.Row.Stat("Worst deleted", "High Class Archfiend Dice 31M", Access.badColor()),
        Slayer.Row.Stat("All-time", "203 / 198  +12.8M", Access.goodColor()),
    )

    private fun signed(v: Double) = (if (v >= 0) "+" else "-") + coins(kotlin.math.abs(v))

    fun coins(v: Double): String = when {
        v >= 1e9 -> String.format(java.util.Locale.ROOT, "%.2fB", v / 1e9)
        v >= 1e6 -> String.format(java.util.Locale.ROOT, "%.1fM", v / 1e6)
        v >= 1e3 -> String.format(java.util.Locale.ROOT, "%.1fk", v / 1e3)
        else -> String.format(java.util.Locale.ROOT, "%.0f", v)
    }

    private fun load(): MutableMap<String, Tally> {
        val out = HashMap<String, Tally>()
        try {
            if (Files.exists(file)) JsonParser.parseString(Files.readString(file)).asJsonObject.entrySet().forEach { (k, v) ->
                val a = v.asJsonArray
                out[k] = Tally(a[0].asInt, a[1].asInt)
            }
        } catch (e: Exception) {
            KloronAddons.LOGGER.warn("Could not read helmet stats: {}", e.toString())
        }
        return out
    }

    private fun save() {
        try {
            val root = JsonObject()
            total.toSortedMap().forEach { (k, t) -> root.add(k, JsonArray().apply { add(t.doubled); add(t.deleted) }) }
            Files.createDirectories(file.parent)
            val tmp = file.resolveSibling("helmet_stats.json.tmp")
            Files.writeString(tmp, GsonBuilder().setPrettyPrinting().create().toJson(root))
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) {
            KloronAddons.LOGGER.warn("Could not save helmet stats: {}", e.toString())
        }
    }
}

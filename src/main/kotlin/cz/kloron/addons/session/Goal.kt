package cz.kloron.addons.session

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import cz.kloron.addons.KloronAddons
import cz.kloron.addons.config.Config
import cz.kloron.addons.slayer.DoubleOrNothing
import cz.kloron.addons.slayer.Slayer
import cz.kloron.addons.slayer.SlayerHud
import cz.kloron.addons.ui.Access
import cz.kloron.addons.ui.HudLayout
import cz.kloron.addons.util.Hypixel
import cz.kloron.addons.util.Prices
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale

/** An item you save for: what you had when you set it, what the trackers counted since, and how long it still takes. */
object Goal {
    /** A way to earn: a boss, floor, "Corpses", "Nucleus" or anything of your own. [auto]: its numbers come from your sessions. */
    class Way(val name: String, var auto: Boolean, var each: Double, var perHour: Double) {
        private var seen = -1; private var sum: Sessions.Sum? = null
        private fun average() = run { if (seen != Sessions.version) { seen = Sessions.version; sum = Sessions.average(name) }; sum }
        val eachNow get() = if (auto) average()?.each ?: 0.0 else each
        val perHourNow get() = if (auto) average()?.countPerHour ?: 0.0 else perHour
        val coinsPerHour get() = eachNow * perHourNow
        /** Hours to the goal, null when it would never get there. */
        val hours get() = coinsPerHour.takeIf { it > 0 }?.let { missing / it }
    }

    var item = ""; private set
    /** Your own price, 0 = the market's. */
    var ownPrice = 0.0; private set
    var start = 0.0; private set
    var earned = 0.0; private set
    val ways = ArrayList<Way>()
    var way = ""
    private var told = false

    val price get() = if (ownPrice > 0) ownPrice else if (item.isEmpty()) 0.0 else Prices.of(item) ?: 0.0
    val have get() = start + earned
    val missing get() = (price - have).coerceAtLeast(0.0)
    val chosen get() = ways.firstOrNull { it.name == way } ?: ways.firstOrNull()

    /** Other names than what is in the list, for the "Add activity" button. */
    val known = listOf("Blaze IV", "Blaze III", "Sven V", "Sven IV", "Voidgloom IV", "Voidgloom III", "Revenant V", "Tarantula V", "Vampire V") + Sessions.floors + listOf("Corpses", Sessions.NUCLEUS)

    fun setItem(name: String, own: Double) { item = name; ownPrice = own; told = false; save() }
    /** No item any more; your coins and activities stay for the next one. */
    fun reset() = setItem("", 0.0)
    /** What was earned before is part of what you type now. */
    fun setStart(v: Double) { start = v; earned = 0.0; told = false; save() }
    fun earn(v: Double) { if (item.isNotEmpty() || start > 0) earned += v }

    private val purse = Regex("^(?:Purse|Piggy): ([\\d,]+)")
    fun purse(): Double? = Slayer.sidebarLines().firstNotNullOfOrNull { purse.find(it) }?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()

    /** "300", "300m", "1.4b", "250k" in coins; a bare number is millions. Null when it is none. */
    fun coins(text: String): Double? {
        val t = text.trim().lowercase().replace(',', '.')
        val unit = when (t.lastOrNull()) { 'b' -> 1e9; 'k' -> 1e3; else -> 1e6 }
        return t.trimEnd('b', 'm', 'k').toDoubleOrNull()?.takeIf { it.isFinite() }?.times(unit)
    }
    /** The other way round, for the text fields: "1.4b", "300m". */
    fun text(v: Double): String = if (kotlin.math.abs(v) >= 1e9) plain(v / 1e9) + "b" else if (kotlin.math.abs(v) >= 1e6 || v == 0.0) plain(v / 1e6) + "m" else plain(v / 1e3) + "k"
    fun plain(v: Double): String = "%.3f".format(Locale.ROOT, v).trimEnd('0').trimEnd('.')
    fun time(hours: Double): String = if (hours >= 1000) "${hours.toInt()}h" else "${(hours * 60 + 0.5).toInt() / 60}h ${(hours * 60 + 0.5).toInt() % 60}m"

    fun tick() {
        if (!Config.goal.value || item.isEmpty() || told || price <= 0 || missing > 0 || !Hypixel.inSkyblock) return
        told = true
        Slayer.showAlert("You can buy ${item}!", 0xFFFFB02E.toInt())
        save()
    }

    fun pieces(sample: Boolean): List<SlayerHud.Piece> {
        if (!sample && (!Config.goal.value || item.isEmpty() || !Hypixel.inSkyblock)) return emptyList()
        if (!sample) Prices.ensure()
        val rows = ArrayList<Slayer.Row>(); val gold = 0xFFFFB02E.toInt(); val good = Access.goodColor()
        rows += Slayer.Row.Title(if (sample) "Goal: Hyperion" else "Goal: $item", gold, ItemStack(Items.GOLD_INGOT))
        val price = if (sample) 1.4e9 else price; val have = if (sample) 345e6 else have
        if (price <= 0) rows += Slayer.Row.Note(if (Prices.loaded) "No price found, type one in /ka goal" else "Loading prices...", 0xFF9CA3AF.toInt())
        else {
            rows += Slayer.Row.Bar("${DoubleOrNothing.coins(have)} / ${DoubleOrNothing.coins(price)}", "${(have / price * 100).toInt().coerceIn(0, 100)}%", (have / price).toFloat().coerceIn(0f, 1f), gold)
            val left = (price - have).coerceAtLeast(0.0)
            if (left == 0.0) rows += Slayer.Row.Note("You can buy it!", good)
            else {
                rows += Slayer.Row.Stat("Missing", DoubleOrNothing.coins(left))
                val w = if (sample) Way("Blaze IV", false, 7e5, 100.0) else chosen
                if (w != null) {
                    rows += Slayer.Row.Stat(w.name, if (w.coinsPerHour > 0) "+${DoubleOrNothing.coins(w.coinsPerHour)}/h" else "no profit yet", if (w.coinsPerHour > 0) good else 0)
                    if (w.coinsPerHour > 0) { rows += Slayer.Row.Stat("Left to do", "%,.0f".format(Locale.ROOT, kotlin.math.ceil(left / w.eachNow))); rows += Slayer.Row.Stat("Time left", time(left / w.coinsPerHour)) }
                }
            }
        }
        return listOf(SlayerHud.panel(rows, HudLayout.goal))
    }

    // ---- saved -----------------------------------------------------------------------------------------
    private var file = FabricLoader.getInstance().configDir.resolve("kloronaddons/goal.json")
    fun load() {
        try {
            if (!Files.exists(file)) return
            val o = JsonParser.parseString(Files.readString(file)).asJsonObject
            item = o.get("item").asString; ownPrice = o.get("ownPrice").asDouble; start = o.get("start").asDouble; earned = o.get("earned").asDouble
            way = o.get("way").asString; told = o.get("told").asBoolean
            ways.clear(); for (e in o.getAsJsonArray("ways")) e.asJsonObject.let { ways += Way(it.get("name").asString, it.get("auto").asBoolean, it.get("each").asDouble, it.get("perHour").asDouble) }
        } catch (e: Exception) { KloronAddons.LOGGER.warn("Could not read your item goal: {}", e.toString()) }
    }
    fun save() {
        // an emptied goal still has to replace the saved one
        if (item.isEmpty() && ways.isEmpty() && start == 0.0 && !Files.exists(file)) return
        try {
            val o = JsonObject().apply {
                addProperty("item", item); addProperty("ownPrice", ownPrice); addProperty("start", start); addProperty("earned", earned); addProperty("way", way); addProperty("told", told)
                add("ways", JsonArray().apply { for (w in ways) add(JsonObject().apply { addProperty("name", w.name); addProperty("auto", w.auto); addProperty("each", w.each); addProperty("perHour", w.perHour) }) })
            }
            Files.createDirectories(file.parent)
            val tmp = file.resolveSibling("goal.json.tmp")
            Files.writeString(tmp, GsonBuilder().setPrettyPrinting().create().toJson(o))
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) { KloronAddons.LOGGER.warn("Could not save your item goal: {}", e.toString()) }
    }

    fun check() {
        check(listOf("300", "1.4b", "250k", "12,5m", "x", "").map(::coins) == listOf(3e8, 1.4e9, 2.5e5, 1.25e7, null, null)) { "typed coins" }
        check(listOf(1.4e9, 3e8, 2.5e5, 0.0).map(::text) == listOf("1.4b", "300m", "250k", "0m") && time(15.08) == "15h 5m") { "shown coins" }
        val had = file; val hadItem = item; val hadOwn = ownPrice; val hadStart = start; val hadEarned = earned; val hadWays = ways.toList(); val hadTold = told
        file = file.resolveSibling("goal.check.json"); ways.clear(); start = 0.0; earned = 0.0
        try {
            setItem("Hyperion", 5.0); item = ""; load(); check(item == "Hyperion" && ownPrice == 5.0) { "goal kept" }
            reset(); item = "x"; load(); check(item.isEmpty()) { "a reset goal came back" }
        } finally { Files.deleteIfExists(file); file = had; item = hadItem; ownPrice = hadOwn; start = hadStart; earned = hadEarned; ways.clear(); ways += hadWays; told = hadTold }
    }
}

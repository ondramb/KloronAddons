package cz.kloron.addons.util

import com.google.gson.JsonParser
import cz.kloron.addons.KloronAddons
import cz.kloron.addons.config.Config
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.item.ItemStack
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * Public item prices for the Double or Nothing tracker and the slayer profit, only once you get
 * such a drop, and for the storage value, the dungeon tracker and the RNG drop animations when they are on: Hypixel's bazaar (instant buy or sell price, your choice), lowest BIN for auction items, and Coflnet's
 * item list to turn names (also enchanted books like "Duplex I") into ids, and the current mayor
 * (Aatrox's Slashed Pricing halves slayer costs). No key, nothing about
 * you is sent. Reloaded every 10 minutes while needed.
 */
object Prices {
    private const val BAZAAR = "https://api.hypixel.net/v2/skyblock/bazaar"
    private const val ITEMS = "https://sky.coflnet.com/api/items"
    private const val LOWEST_BIN = "https://lb.tricked.pro/lowestbins"
    private const val ELECTION = "https://api.hypixel.net/v2/resources/skyblock/election"
    private const val RELOAD_MS = 10 * 60_000L

    /** id -> (instant sell, instant buy) per item on the bazaar. */
    @Volatile private var bazaar: Map<String, Pair<Double, Double>> = emptyMap()
    @Volatile private var bins: Map<String, Double> = emptyMap()
    /** Item name in lower case ("enchanted blaze powder", books as "duplex 1 enchant") -> SkyBlock id. */
    @Volatile private var ids: Map<String, String> = emptyMap()
    @Volatile private var loading = false
    private var loadedAt = 0L

    /** Aatrox's "Slashed Pricing" is on (as mayor or minister): slayer quests cost half. */
    val slashedPricing get() = SkyBlockEvents.dayAt(System.currentTimeMillis()).perk("Slashed Pricing") != null

    /** Who is in office since Late Spring 27 of [year]: perks of the mayor and the minister, name -> description (Hypixel changes their capitals: "SLASHED Pricing"). */
    class Mayor(val year: Int, perks: Map<String, String>) {
        val perks: Map<String, String> = java.util.TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER).apply { putAll(perks) }
    }
    @Volatile var mayor: Mayor? = null
        private set
    @Volatile private var mayorAt = 0L

    /** Only the election data, in the background, when it is older than [maxAge]. */
    fun ensureMayor(maxAge: Long) {
        val now = System.currentTimeMillis()
        if (now - mayorAt < maxAge.coerceAtMost(if (mayor == null) 2 * 60_000L else maxAge)) return
        mayorAt = now
        Thread(::loadMayor, "KloronAddons-Mayor").apply { isDaemon = true }.start()
    }

    private fun loadMayor() {
        try {
            val m = JsonParser.parseString(get(ELECTION)).asJsonObject.getAsJsonObject("mayor")
            val perks = m.getAsJsonArray("perks").map { it.asJsonObject } + listOfNotNull(m.getAsJsonObject("minister")?.getAsJsonObject("perk"))
            mayor = Mayor(m.getAsJsonObject("election").get("year").asInt, perks.associate { it.get("name").asString to (it.get("description")?.asString ?: "") })
        } catch (e: Exception) { KloronAddons.LOGGER.warn("Could not load the mayor: {}", e.toString()) }
    }

    val loaded get() = bazaar.isNotEmpty() || bins.isNotEmpty()
    /** Everything is in, not only the bazaar. */
    val ready get() = loaded && !loading

    private var asked = ""; private var found = emptyList<String>()
    /** The items that have a price and fit what you typed ("hype" -> "Hyperion"), the most expensive first. */
    fun search(text: String): List<String> {
        val q = text.trim().lowercase()
        if (q.length < 2 || !ready) return emptyList()
        if (q != asked) {
            asked = q
            found = ids.keys.filter { q in it && (of(it) ?: 0.0) > 0 }.sortedWith(compareBy({ it != q }, { !it.startsWith(q) }, { -(of(it) ?: 0.0) })).take(6)
                .map { n -> n.split(' ').joinToString(" ") { w -> if (w in small) w else w.replaceFirstChar(Char::uppercase) } }
        }
        return found
    }
    private val small = setOf("of", "the", "a", "to", "in")

    private val client by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build() }

    fun get(url: String): String = client.send(
        HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20))
            .header("User-Agent", "KloronAddons/${KloronAddons.VERSION}").GET().build(),
        HttpResponse.BodyHandlers.ofString()
    ).also { if (it.statusCode() != 200) error("HTTP ${it.statusCode()}") }.body()

    /** Starts a (re)load in the background when the prices are missing or old. */
    fun ensure() {
        val now = System.currentTimeMillis()
        if (loading || (loadedAt != 0L && now - loadedAt < RELOAD_MS)) return
        loading = true
        loadedAt = now
        Thread({
            try {
                if (ids.isEmpty()) ids = JsonParser.parseString(get(ITEMS)).asJsonArray.mapNotNull {
                    val o = it.asJsonObject
                    val name = o.get("name")?.takeIf { n -> !n.isJsonNull }?.asString ?: return@mapNotNull null
                    name.lowercase() to o.get("tag").asString
                }.reversed().toMap() // the first entry of a name wins
            } catch (e: Exception) { KloronAddons.LOGGER.warn("Could not load item names: {}", e.toString()) }
            try {
                bazaar = JsonParser.parseString(get(BAZAAR)).asJsonObject.getAsJsonObject("products").entrySet().associate { (id, p) ->
                    val q = p.asJsonObject.getAsJsonObject("quick_status")
                    id to (q.get("sellPrice").asDouble to q.get("buyPrice").asDouble)
                }
            } catch (e: Exception) { KloronAddons.LOGGER.warn("Could not load bazaar prices: {}", e.toString()) }
            try {
                bins = JsonParser.parseString(get(LOWEST_BIN)).asJsonObject.entrySet().associate { (id, v) -> id to v.asDouble }
            } catch (e: Exception) { KloronAddons.LOGGER.warn("Could not load lowest BIN prices: {}", e.toString()) }
            loadMayor()
            loading = false
        }, "KloronAddons-Prices").apply { isDaemon = true }.start()
    }

    private val runeRegex = Regex("^(.+) Rune ([IVX]+)$")
    private val levelRegex = Regex("^(.+) ([IVX]+)$")
    private val roman = mapOf("I" to 1, "II" to 2, "III" to 3, "IV" to 4, "V" to 5, "VI" to 6, "VII" to 7, "VIII" to 8, "IX" to 9, "X" to 10)

    /** The name without the symbol some items carry in chat ("◆ Bite Rune I", "❂ Fine Opal Gemstone"). */
    fun clean(name: String) = name.trimStart { !it.isLetterOrDigit() }

    /**
     * Price of one item by the name chat shows ("Enchanted Blaze Powder", "Enchanted Book (Chimera I)",
     * a bare book "Duplex I"), null when unknown. Books use their real bazaar id (Duplex is REITERATE).
     */

    fun of(raw: String): Double? {
        val name = clean(raw)
        // runes are sold on the auction house as RUNE-LAVATEARS-1
        runeRegex.matchEntire(name)?.let { m ->
            val level = roman[m.groupValues[2]]
            bins["RUNE-${m.groupValues[1].uppercase().replace(' ', '_')}-$level"]?.let { return it }
        }
        val plain = name.removePrefix("Enchanted Book (").removeSuffix(")").takeIf { it != name } ?: name
        val book = levelRegex.matchEntire(plain)?.let { m ->
            roman[m.groupValues[2]]?.let { ids["${m.groupValues[1].lowercase()} $it enchant"] }
        }
        val id = (if (plain != name) book else ids[name.lowercase()] ?: book) ?: name.uppercase().replace(' ', '_')
        return byId(id)
    }

    /** The SkyBlock id of an item by its name, a guess when the list doesn't have it. */
    fun idOf(name: String) = ids[name.lowercase()] ?: name.uppercase().replace(' ', '_')

    /** A level 1 pet, by its name and rarity. */
    fun pet(name: String, tier: String): Double? = bins["PET-${name.uppercase().replace(' ', '_')}-$tier"]

    private fun byId(id: String): Double? {
        val bz = bazaar[id] ?: return bins[id]
        // "Instant buy" is what SkyHanni uses by default too: the price you'd sell for with a sell offer
        return if (Config.priceSource.value == 1) bz.second else bz.first
    }

    private val petLevel = Regex("\\[Lvl (\\d+)]")
    private val stackPrices = java.util.WeakHashMap<ItemStack, Double>()
    private var stackPricesFor: Any? = null
    private var stackPricesSource = 0

    /** About what the whole stack is worth, each item with its upgrades at what those cost now, 0 when unknown. */
    fun of(stack: ItemStack): Double {
        if (stack.isEmpty) return 0.0
        // bins load last
        if (bins !== stackPricesFor || Config.priceSource.value != stackPricesSource) { stackPrices.clear(); stackPricesFor = bins; stackPricesSource = Config.priceSource.value }
        return stackPrices.getOrPut(stack) { ofOne(stack) ?: 0.0 } * stack.count
    }

    private fun ofOne(stack: ItemStack): Double? {
        val tag = stack.get(DataComponents.CUSTOM_DATA)?.copyTag() ?: return null
        val name = stack.hoverName.string
        fun levels(key: String) = tag.getCompoundOrEmpty(key).let { c -> c.keySet().map { it.uppercase() to c.getIntOr(it, 0) } }
        return when (val id = tag.getStringOr("id", "")) {
            "" -> null
            "PET" -> {
                val pet = try { JsonParser.parseString(tag.getStringOr("petInfo", "")).asJsonObject } catch (_: Exception) { return null }
                val key = "PET-${pet.get("type")?.asString}-${pet.get("tier")?.asString}"
                val level = petLevel.find(name)?.groupValues?.get(1)?.toIntOrNull() ?: 1
                (if (level >= 200) bins["$key-200"] else null) ?: (if (level >= 100) bins["$key-100"] else null) ?: bins[key]
                    ?.plus(listOf("heldItem" to "", "skin" to "PET_SKIN_").sumOf { (k, prefix) -> pet.get(k)?.takeIf { !it.isJsonNull }?.let { byId(prefix + it.asString) } ?: 0.0 })
            }
            "ENCHANTED_BOOK" -> levels("enchantments").mapNotNull { (e, l) -> byId("ENCHANTMENT_${e}_$l") ?: bins["ENCHANTED_BOOK-$e-$l"] }.takeIf { it.isNotEmpty() }?.sum()
            "RUNE", "UNIQUE_RUNE" -> levels("runes").firstNotNullOfOrNull { (r, l) -> bins["RUNE-$r-$l"] }
            else -> ((byId(id) ?: of(name) ?: 0.0) + upgrades(tag, name)).takeIf { it > 0 }
        }
    }

    /** How often something was put on an item -> what it is. */
    private val countedUpgrades = mapOf(
        "rarity_upgrades" to "RECOMBOBULATOR_3000", "art_of_war_count" to "THE_ART_OF_WAR", "artOfPeaceApplied" to "THE_ART_OF_PEACE",
        "farming_for_dummies_count" to "FARMING_FOR_DUMMIES", "polarvoid" to "POLARVOID_BOOK", "mana_disintegrator_count" to "MANA_DISINTEGRATOR",
        "bookworm_books" to "BOOKWORM_BOOK", "jalapeno_count" to "JALAPENO_BOOK", "wood_singularity_count" to "WOOD_SINGULARITY",
        "tuned_transmission" to "TRANSMISSION_TUNER", "ethermerge" to "ETHERWARP_CONDUIT", "wet_book_count" to "WET_BOOK",
    )
    /** Upgrades saved by their own id. */
    private val namedUpgrades = listOf("drill_part_engine", "drill_part_fuel_tank", "drill_part_upgrade_module", "power_ability_scroll", "skin", "dye_item")
    private val masterStars = listOf("FIRST", "SECOND", "THIRD", "FOURTH", "FIFTH").map { "${it}_MASTER_STAR" }
    /** Bought at level 1, the other levels come from using the item. */
    private val grownEnchants = setOf("EXPERTISE", "COMPACT", "CHAMPION", "CULTIVATING", "HECATOMB", "TOXOPHILITE", "ABSORB")

    // shortcut: no reforge stones and essence for the first five stars, add them if the values look too low
    private fun upgrades(tag: CompoundTag, name: String): Double {
        fun cost(id: String, n: Int = 1) = if (n > 0) (byId(id) ?: 0.0) * n else 0.0
        var sum = countedUpgrades.entries.sumOf { (key, id) -> cost(id, tag.getIntOr(key, 0)) }
        sum += namedUpgrades.sumOf { cost(tag.getStringOr(it, "").uppercase()) }
        val potatoes = tag.getIntOr("hot_potato_count", 0)
        sum += cost("HOT_POTATO_BOOK", potatoes.coerceAtMost(10)) + cost("FUMING_POTATO_BOOK", potatoes - 10)
        sum += tag.getListOrEmpty("ability_scroll").sumOf { cost(it.asString().orElse("")) }
        sum += masterStars.take("➊➋➌➍➎".indexOfFirst { it in name } + 1).sumOf { cost(it) }
        val enchants = tag.getCompoundOrEmpty("enchantments")
        for (key in enchants.keySet()) {
            val e = key.uppercase(); val level = enchants.getIntOr(key, 0)
            sum += if (e == "EFFICIENCY" && level > 5) cost("SIL_EX", level - 5) else cost("ENCHANTMENT_${e}_${if (e in grownEnchants) 1 else level}")
        }
        // {JASPER_0:"PERFECT", COMBAT_0:"FINE", COMBAT_0_gem:"ONYX"}, the quality can also be {quality:"PERFECT"}
        val gems = tag.getCompoundOrEmpty("gems")
        for (key in gems.keySet()) {
            if (key.endsWith("_gem") || key == "unlocked_slots") continue
            val quality = gems.getStringOr(key, "").ifEmpty { gems.getCompoundOrEmpty(key).getStringOr("quality", "") }
            sum += cost("${quality}_${gems.getStringOr(key + "_gem", key.substringBeforeLast('_'))}_GEM")
        }
        return sum
    }
}

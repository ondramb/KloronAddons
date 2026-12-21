package cz.kloron.addons.util

import com.google.gson.JsonParser
import cz.kloron.addons.KloronAddons
import cz.kloron.addons.config.Config
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * Public item prices for the Double or Nothing tracker and the slayer profit, only once you get
 * such a drop: Hypixel's bazaar (instant buy or sell price, your choice), lowest BIN for auction items, and Coflnet's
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
    val slashedPricing get() = mayor?.perks?.containsKey("Slashed Pricing") == true

    /** Who is in office since Late Spring 27 of [year]: perks of the mayor and the minister, name -> description. */
    class Mayor(val year: Int, val perks: Map<String, String>)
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
        val bz = bazaar[id] ?: return bins[id]
        // "Instant buy" is what SkyHanni uses by default too: the price you'd sell for with a sell offer
        return if (Config.priceSource.value == 1) bz.second else bz.first
    }
}

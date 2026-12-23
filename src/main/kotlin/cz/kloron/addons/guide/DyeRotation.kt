package cz.kloron.addons.guide

import cz.kloron.addons.util.SkyBlockEvents
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.Random

/**
 * Which dyes Vincent boosts each SkyBlock year, worked out offline. The rule is the one the wiki's Vincent
 * calculator describes: every other dye of the list, shuffled by Java's Random with the year as its seed.
 */
object DyeRotation {
    // shortcut: a new dye from Hypixel changes this list and with it the coming years, add it here in the wiki's order then
    private val dyes = listOf(
        "Celeste", "Periwinkle", "Holly", "Brick Red", "Secret", "Sangria", "Celadon", "Pearlescent", "Midnight", "Necron", "Matcha", "Archfiend",
        "Bone", "Pelt", "Nadeshiko", "Frostbitten", "Iceberg", "Copper", "Dark Purple", "Treasure", "Flame", "Fossil", "Nyanza", "Wild Strawberry",
        "Livid", "Emerald", "Mythological", "Mocha", "Byzantium", "Jade", "Aquamarine", "Tentacle", "Cyclamen", "Dung", "Mango", "Carmine",
    )
    private const val YEARS_AHEAD = 5

    /** The 3x dye first, then the two 2x ones. */
    fun of(year: Int): List<String> {
        val pool = dyes.filterIndexed { i, _ -> i % 2 == (year - 1) % 2 }.toMutableList()
        pool.shuffle(Random(year - 1L))
        return listOf(pool[1], pool[0], pool[2])
    }

    private var cached: Pair<Int, Guides.Guide>? = null
    /** This year and the next ones, as a guide to read. Moves on by itself when a new SkyBlock year starts. */
    val guide get() = guideIn(SkyBlockEvents.dayAt(System.currentTimeMillis()).year)

    private fun guideIn(now: Int): Guides.Guide {
        cached?.let { if (it.first == now) return it.second }
        val date = DateTimeFormatter.ofPattern("EEE MMM d, HH:mm", Locale.ENGLISH).withZone(ZoneId.systemDefault())
        val groups = (now..now + YEARS_AHEAD).map { y ->
            val (triple, a, b) = of(y)
            val note = "2x $a, $b"
            Guides.Group(if (y == now) "Year $y · now" else "Year $y · from ${date.format(Instant.ofEpochMilli(SkyBlockEvents.yearStart(y)))}", listOf(Guides.Item("3x $triple", 0.0, 0.0, note, null)))
        }
        return Guides.Guide("dye-rotation", "Dye rotation", "Vincent", "KloronAddons", "", groups, info = true).also { cached = now to it }
    }

    /** Self-check against years the wiki lists (dev runs). */
    fun check() {
        val known = mapOf(533 to "Celadon, Midnight, Cyclamen", 532 to "Frostbitten, Treasure, Fossil", 524 to "Mocha, Wild Strawberry, Archfiend", 500 to "Fossil, Pearlescent, Wild Strawberry", 489 to "Flame, Matcha, Celadon")
        for ((y, want) in known) check(of(y).joinToString() == want) { "dyes of year $y: ${of(y)}, want $want" }
        for (y in 533..534) guideIn(y).groups.let { g -> check(g.size == 1 + YEARS_AHEAD && g[0].name == "Year $y · now" && g[1].name.startsWith("Year ${y + 1} · from") && g[0].items[0].name == "3x ${of(y)[0]}") { "dye guide in $y" } }
        check(SkyBlockEvents.dayAt(SkyBlockEvents.yearStart(533)).let { it.year == 533 && it.ofYear == 0 }) { "year start" }
    }
}

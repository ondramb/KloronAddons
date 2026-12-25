package cz.kloron.addons.util

import cz.kloron.addons.config.Config
import cz.kloron.addons.util.Hypixel.stripFormatting
import net.minecraft.ChatFormatting

/**
 * Tells you before a SkyBlock event starts. The times come from the SkyBlock calendar (a day is
 * 20 minutes, a month 31 days, a year 12 months); events of a mayor count only while that mayor or
 * minister is in office (Hypixel's public election data), and bonus events from Foxy or Jerry
 * are also picked up from Hypixel's own "The event starts in 3 days!" in chat.
 */
object SkyBlockEvents {
    private const val EPOCH = 1_560_275_700_000L
    private const val DAY_MS = 1_200_000L
    private const val YEAR_DAYS = 372L
    /** Late Spring 27: the new mayor takes office. */
    private const val TERM_DAY = 88

    // months counted from 0 = Early Spring
    private const val EARLY_SUMMER = 3
    private const val LATE_SUMMER = 5
    private const val EARLY_AUTUMN = 6
    private const val AUTUMN = 7
    private const val EARLY_WINTER = 9
    private const val LATE_WINTER = 11

    /** One SkyBlock day; [index] counts from the first day of year 1. */
    class Day(val index: Long, private val mayor: Prices.Mayor?) {
        val year = (index / YEAR_DAYS + 1).toInt()
        val ofYear = (index % YEAR_DAYS).toInt()
        val month = ofYear / 31
        val date = ofYear % 31 + 1
        val start = EPOCH + index * DAY_MS
        val termStarts = ofYear == TERM_DAY

        /** Description of a perk the mayor or minister in office on this day has, or null. */
        fun perk(name: String): String? = mayor?.takeIf { it.year == if (ofYear >= TERM_DAY) year else year - 1 }?.perks?.get(name)
        fun on(m: Int, d: Int) = month == m && date == d
        /** Foxy's Extra Event is this one (Late Summer 22). */
        fun extra(event: String) = on(LATE_SUMMER, 22) && perk("Extra Event")?.contains(event) == true
    }

    /** [default]: on once the notifier is; the ones that come every hour or more often start off. */
    class Event(val key: String, val name: String, val default: Boolean, val description: String, val startsOn: (Day) -> Boolean)

    val all = listOf(
        Event("darkAuction", "Dark Auction", false, "Every hour at XX:55.") { it.ofYear % 3 == 0 },
        Event("jacob", "Jacob's Farming Contest", false, "Every hour at XX:15.") { it.ofYear % 3 == 1 },
        Event("starlyn", "Starlyn Contest", false, "Agatha's contest, a new one every SkyBlock day (20 minutes).") { true },
        Event("starCult", "Cult of the Fallen Star", false, "Day 7, 14, 21 and 28 of every SkyBlock month, about every 2 hours 20 minutes.") { it.date % 7 == 0 },
        Event("interest", "Bank interest", true, "The first day of every SkyBlock season, every 31 hours.") { it.date == 1 && it.month % 3 == 0 },
        Event("hoppity", "Hoppity's Hunt", true, "Early Spring 1, lasts the whole spring.") { it.on(0, 1) },
        Event("zoo", "Traveling Zoo", true, "Early Summer 1 and Early Winter 1, lasts an hour.") { it.on(EARLY_SUMMER, 1) || it.on(EARLY_WINTER, 1) },
        Event("electionOver", "New mayor", true, "The election ends and the new mayor takes office on Late Spring 27.") { it.termStarts },
        Event("electionOpens", "Mayor election opens", true, "Voting starts on Late Summer 27.") { it.on(LATE_SUMMER, 27) },
        Event("harvestFeast", "Harvest Feast", true, "Early Autumn 1, lasts the whole autumn. Not while Finnegan's Grand Feast runs.") { it.on(EARLY_AUTUMN, 1) && it.perk("Grand Feast") == null },
        Event("fearMongerer", "Fear Mongerer", true, "Comes to the Hub an hour before the Spooky Festival, Autumn 26.") { it.on(AUTUMN, 26) },
        Event("spooky", "Spooky Festival", true, "Autumn 29, lasts an hour. Also the bonus ones from Foxy and Jerry.") { it.on(AUTUMN, 29) || it.extra("Spooky Festival") },
        Event("workshop", "Jerry's Workshop opens", true, "Late Winter 1, open the whole month.") { it.on(LATE_WINTER, 1) },
        Event("jerry", "Season of Jerry", true, "Late Winter 24, defend Jerry's Workshop.") { it.on(LATE_WINTER, 24) },
        Event("newYear", "New Year Celebration", true, "Late Winter 29, lasts an hour: get your New Year Cake.") { it.on(LATE_WINTER, 29) },
        Event("pig", "Year of the Pig", true, "Every 12th SkyBlock year, lasts the whole year.") { it.ofYear == 0 && it.year % 12 == 11 },
        Event("seal", "Year of the Seal", true, "Every 12th SkyBlock year, lasts the whole year.") { it.ofYear == 0 && it.year % 12 == 6 },
        Event("witch", "Year of the Witch", true, "Every 12th SkyBlock year, lasts the whole year.") { it.ofYear == 0 && it.year % 12 == 8 },
        Event("fishingFestival", "Fishing Festival", true, "Only with Marina: the first 3 days of every SkyBlock month. Also the bonus ones from Foxy and Jerry.") { (it.date == 1 && it.perk("Fishing Festival") != null) || it.extra("Fishing Festival") },
        Event("miningFiesta", "Mining Fiesta", true, "Only with Cole: his whole time in office. Also the bonus ones from Foxy and Jerry.") { (it.termStarts && it.perk("Mining Fiesta") != null) || it.extra("Mining Fiesta") },
        Event("mythological", "Mythological Ritual", true, "Only with Diana: her whole time in office.") { it.termStarts && it.perk("Mythological Ritual") != null },
        Event("carnival", "Chivalrous Carnival", true, "Only with Foxy: the carnival in the Hub, her whole time in office.") { it.termStarts && it.perk("Chivalrous Carnival") != null },
        Event("stonks", "Stonks Auction", true, "Only with Diaz: day 27 of every SkyBlock month.") { it.date == 27 && it.perk("Stock Exchange") != null },
        Event("grandFeast", "Grand Feast", true, "Only with Finnegan: the Harvest Feast for his whole time in office.") { it.termStarts && it.perk("Grand Feast") != null },
    )

    fun yearStart(year: Int) = EPOCH + (year - 1) * YEAR_DAYS * DAY_MS
    fun dayAt(ms: Long, mayor: Prices.Mayor? = Prices.mayor) = Day(Math.floorDiv(ms - EPOCH, DAY_MS), mayor)

    // ---- bonus events, from chat ------------------------------------------------------------
    private val announceRegex = Regex("^(.+?) The event starts in (\\d+) days?!$")
    private val announced = HashSet<Pair<Event, Long>>()

    /** "FISHING FESTIVAL The event starts in 3 days!": the event and the day it starts, or null. */
    fun announcement(line: String, now: Long): Pair<Event, Long>? {
        val (name, days) = announceRegex.matchEntire(line.trim())?.destructured ?: return null
        val event = all.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: return null
        return event to dayAt(now).index + (days.toLongOrNull() ?: return null)
    }

    fun onChat(text: String) {
        if (Config.eventNotify.value && Hypixel.inSkyblock) announcement(text.stripFormatting(), System.currentTimeMillis())?.let { announced += it }
    }

    // ---- the alerts -------------------------------------------------------------------------
    private val warned = HashSet<Pair<Event, Long>>()
    private val started = HashSet<Pair<Event, Long>>()
    private var checkAt = 0L

    fun tick() {
        val now = System.currentTimeMillis()
        if (!Config.eventNotify.value || !Hypixel.inSkyblock || now - checkAt < 1000L) return
        checkAt = now
        val today = dayAt(now)
        // the term changed but the data still has the old mayor: ask again sooner
        Prices.ensureMayor(if (today.year - (if (today.ofYear >= TERM_DAY) 0 else 1) == Prices.mayor?.year) 60 * 60_000L else 2 * 60_000L)
        val lead = Config.eventNotifyMinutes.value * 60_000L
        val lines = ArrayList<Pair<String, String>>()
        val next = HashSet<Event>() // only the nearest start of each event is announced
        for (index in today.index..today.index + lead / DAY_MS + 1) {
            val day = Day(index, Prices.mayor)
            for ((event, option) in Config.eventToggles) {
                val key = event to index
                if (!option.value || !(event.startsOn(day) || key in announced)) continue
                val left = day.start - now
                if (left > 0) {
                    if (next.add(event) && left <= lead && warned.add(key)) lines += "${event.name} in ${(left + 59_999) / 60_000}m" to "${event.name} starts in ${(left + 59_999) / 60_000} min."
                } else if (-left < (if (day.termStarts) DAY_MS else 60_000L) && Config.eventNotifyStart.value && started.add(key)) {
                    // a new mayor's events are known only once Hypixel publishes the result, a few minutes in
                    lines += "${event.name} started!" to "${event.name} has started!"
                }
            }
        }
        if (lines.isEmpty()) return
        ChatAlerts.show(lines[0].first + if (lines.size > 1) " (+${lines.size - 1})" else "")
        lines.forEach { Msg.chat(it.second, ChatFormatting.GOLD) }
        announced.removeIf { it.second < today.index }; warned.removeIf { it.second < today.index }; started.removeIf { it.second < today.index }
    }

    /** Self-check (dev runs): starts Hypixel announced in chat on these days, and the mayor rules. */
    fun check() {
        fun names(utc: String, mayor: Prices.Mayor? = null) = java.time.Instant.parse(utc).toEpochMilli().let { ms ->
            val d = dayAt(ms, mayor)
            check(d.start == ms) { "$utc is not the start of a SkyBlock day" }
            all.filter { it.startsOn(d) }.map { it.key }.toSet()
        }
        fun has(utc: String, vararg keys: String) = names(utc).let { n -> check(keys.all { it in n }) { "$utc: $n" } }
        has("2026-12-03T14:55:00Z", "zoo", "interest", "darkAuction")
        has("2026-12-17T19:55:00Z", "harvestFeast", "interest")
        has("2026-03-19T18:35:00Z", "fearMongerer")
        val byYear = listOf(479 to "pig", 491 to "pig", 486 to "seal", 510 to "seal", 522 to "seal", 488 to "witch", 512 to "witch", 524 to "witch")
        for ((y, key) in byYear) check(all.filter { it.startsOn(Day((y - 1) * YEAR_DAYS, null)) }.map { it.key }.filter { it in setOf("pig", "seal", "witch") } == listOf(key)) { "year $y" }
        // 1 August 2026 18:15 +02:00: a Fishing Festival of Marina's term 505/506; the same day without her has none
        val y506 = (506 - 1) * YEAR_DAYS
        val marina = Prices.Mayor(506, mapOf("Fishing Festival" to ""))
        fun keys(day: Long, m: Prices.Mayor?) = all.filter { it.startsOn(Day(day, m)) }.map { it.key }
        check("fishingFestival" in keys(y506 + 4 * 31, marina) && "fishingFestival" !in keys(y506 + 4 * 31, null) && "fishingFestival" !in keys(y506 + 31, marina)) { "festival only in the term" }
        val foxy = Prices.Mayor(509, mapOf("Extra Event" to "Schedules an extra §6Spooky Festival §7event during the year."))
        val extraDay = 508 * YEAR_DAYS + 5 * 31 + 21
        check("spooky" in keys(extraDay, foxy) && "fishingFestival" !in keys(extraDay, foxy) && "spooky" !in keys(extraDay, null)) { "extra event" }
        val diana = Prices.Mayor(533, mapOf("Mythological Ritual" to "", "Grand Feast" to ""))
        check(keys(532 * YEAR_DAYS + TERM_DAY, diana).containsAll(listOf("mythological", "grandFeast", "electionOver")) && "harvestFeast" !in keys(532 * YEAR_DAYS + 6 * 31, diana)) { "term events" }
        val aatrox = Prices.Mayor(533, mapOf("SLASHED Pricing" to "Starting slayer quests is half price."))
        check(Day(532 * YEAR_DAYS + TERM_DAY, aatrox).perk("Slashed Pricing") != null && Day(533 * YEAR_DAYS + TERM_DAY, aatrox).perk("Slashed Pricing") == null) { "slayer discount" }
        val now = java.time.Instant.parse("2026-10-24T20:15:01Z").toEpochMilli()
        check(announcement("FISHING FESTIVAL The event starts in 3 days!", now)?.let { it.first.key == "fishingFestival" && Day(it.second, null).run { year == 522 && month == 0 && date == 23 } } == true) { "announcement" }
        check(announcement("Guild > A: FISHING FESTIVAL The event starts in 3 days!", now) == null)
        check(cz.kloron.addons.slayer.GummyBear.run { isEaten("You ate a Re-heated Gummy Polar Bear!") && !isEaten("The melting jelly is exquisite!") && !isEaten("[Bazaar] Bought 1x Re-heated Gummy Polar Bear for 5 coins!") && extended(0L, 1000L) == 3_601_000L && extended(5000L, 1000L) == 3_605_000L }) { "gummy bear" }
    }
}

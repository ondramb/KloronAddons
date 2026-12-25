package cz.kloron.addons.slayer

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import cz.kloron.addons.config.Config
import cz.kloron.addons.ui.Access
import cz.kloron.addons.ui.HudLayout
import cz.kloron.addons.util.Hypixel
import cz.kloron.addons.util.Hypixel.stripFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.core.component.DataComponents
import kotlin.math.abs
import kotlin.math.ceil

/**
 * The slayer RNG meter: the picked drop, how full the meter is and after how many bosses it is certain.
 * Hypixel says the stored XP in chat after every boss; the pick and the XP it needs are in the meter's own menu.
 */
object RngMeter {
    /** One slayer's meter; -1: not known yet. */
    class Meter(var drop: String? = null, var needed: Long = -1, var stored: Long = -1)

    /** "profile/Blaze" -> its meter. */
    private val meters = HashMap<String, Meter>()
    /** "Blaze 4" -> XP of the last boss (mayor perks and events add to it). */
    private val gains = HashMap<String, Long>()
    private fun meter(slayer: String) = meters.getOrPut("${Hypixel.profileId ?: ""}/$slayer") { Meter() }

    /** XP each drop needs, for a pick whose menu you haven't opened with the mod yet. The menu wins: Hypixel changes them. */
    private val table: JsonObject by lazy { JsonParser.parseString(RngMeter::class.java.getResourceAsStream("/kloronaddons/rng_meter.json")!!.reader().use { it.readText() }).asJsonObject }
    private fun known(slayer: String, drop: String) = table.getAsJsonObject(slayer)?.get(drop)?.asLong ?: -1

    private val level = Regex("^(\\w+) Slayer LVL \\d.*")
    private val storedLine = Regex("^RNG Meter - ([\\d,]+) Stored XP$")
    private val picked = Regex("^You set your (.+) RNG Meter to drop (.+)!$")
    private val unpicked = Regex("^You reset your selected drop for your (.+) RNG Meter!$")
    private val dropped = Regex("^RNG METER! Reselected the (.+) for (\\w+) Slayer!.*")
    /** Hypixel names the slayer in the line right before the stored XP. */
    private var slayer: String? = null

    fun onChat(raw: String) {
        if (!Hypixel.inSkyblock) return
        val text = raw.stripFormatting().trim()
        level.matchEntire(text)?.let { slayer = it.groupValues[1]; return }
        storedLine.matchEntire(text)?.let { return onStored(slayer ?: return, Slayer.tier, it.groupValues[1].replace(",", "").toLongOrNull() ?: return) }
        picked.matchEntire(text)?.let { return pick(Slayer.Type.of(it.groupValues[1])?.slayer ?: return, it.groupValues[2]) }
        unpicked.matchEntire(text)?.let { meter(Slayer.Type.of(it.groupValues[1])?.slayer ?: return).run { drop = null; needed = -1 }; return Config.save() }
        dropped.matchEntire(text)?.let { m ->
            pick(m.groupValues[2], m.groupValues[1])
            // only the XP above the need is left; the exact number comes with the next boss
            meter(m.groupValues[2]).run { stored = if (needed in 0..stored) stored - needed else 0 }
        }
    }

    private fun onStored(slayer: String, tier: Int, xp: Long) {
        val m = meter(slayer)
        if (m.stored >= 0 && plausible(slayer, tier, xp - m.stored)) gains["$slayer $tier"] = xp - m.stored
        m.stored = xp
        Config.save()
    }

    private val vampireXp = listOf(10L, 25L, 60L, 120L, 150L)
    private val bossXp = listOf(5L, 25L, 100L, 500L, 1500L)
    private fun base(slayer: String, tier: Int) = (if (slayer == "Vampire") vampireXp else bossXp).getOrElse(tier - 1) { 0L }
    /** One boss's worth (perks and events give up to about double, two bosses 2.2 times): bosses killed while the mod wasn't looking would count as one big one. */
    private fun plausible(slayer: String, tier: Int, xp: Long) = base(slayer, tier).let { it > 0 && xp >= it && xp * 10 < it * 22 }

    /** "Enchanted Book (Smite VI)" -> "Smite VI", "◆ Spirit Rune I" -> "Spirit Rune I". */
    private fun plain(name: String) = name.dropWhile { !it.isLetter() }.trim().let { if (it.startsWith("Enchanted Book (")) it.removePrefix("Enchanted Book (").removeSuffix(")") else it }

    private fun pick(slayer: String, name: String) {
        val m = meter(slayer); val drop = plain(name)
        if (m.drop != drop) { m.drop = drop; m.needed = known(slayer, drop) }
        Config.save()
    }

    // ---- the meter's menu ------------------------------------------------------------------------
    private val title = Regex("^(.+) RNG Meter$")
    /** "Slayer XP: 28,050/200k" */
    private val progress = Regex("^Slayer XP: ([\\d,.]+[kM]?)/([\\d,.]+[kM]?)")
    private fun number(s: String): Long {
        val k = when (s.last()) { 'k' -> 1e3; 'M' -> 1e6; else -> 1.0 }
        return ((s.trimEnd('k', 'M').replace(",", "").toDoubleOrNull() ?: return -1) * k).toLong()
    }

    /** Reads the pick and its XP from the menu's items (name to lore, without formatting). */
    fun readMenu(slayer: String, items: List<Pair<String, List<String>>>) {
        val drop = items.firstNotNullOfOrNull { (_, lore) ->
            val i = lore.indexOfFirst { it.startsWith("Selected Drop") }
            if (i < 0) null else (listOf(lore[i].substringAfter(':', "")) + lore.drop(i + 1)).firstOrNull { it.isNotBlank() }
        }?.let(::plain) ?: return
        // a book's item is only called "Enchanted Book": its enchant is in the lore
        val lore = items.firstOrNull { (name, lore) -> lore.any(progress::containsMatchIn) && (plain(name) == drop || name == "Enchanted Book" && drop in lore) }?.second
        val (have, need) = lore?.firstNotNullOfOrNull(progress::find)?.destructured?.let { (a, b) -> number(a) to number(b) } ?: (-1L to -1L)
        val m = meter(slayer)
        // the menu rounds ("1.7M"): the exact number when it says the same
        val exact = known(slayer, drop)
        val needed = when { need <= 0 -> if (m.drop == drop && m.needed > 0) m.needed else exact; abs(exact - need) <= need * 0.05 -> exact; else -> need }
        val stored = if (m.stored < 0) have else m.stored
        if (m.drop == drop && m.needed == needed && m.stored == stored) return
        m.drop = drop; m.needed = needed; m.stored = stored
        Config.save()
    }

    private var ticks = 0
    fun tick() {
        if (++ticks % 5 != 0 || !Config.rngMeter.value || !Hypixel.inSkyblock) return
        val screen = Minecraft.getInstance().gui.screen() as? ContainerScreen ?: return
        val boss = title.matchEntire(screen.title.string.stripFormatting().trim())?.groupValues?.get(1) ?: return
        val slots = screen.menu.slots
        readMenu(Slayer.Type.of(boss)?.slayer ?: return, slots.take((slots.size - 36).coerceAtLeast(0)).map { it.item }.filter { !it.isEmpty }.map { s ->
            s.hoverName.string.stripFormatting().trim() to s.get(DataComponents.LORE)?.lines()?.map { it.string.stripFormatting().trim() }.orEmpty()
        })
    }

    // ---- panel -------------------------------------------------------------------------------------
    /** Bosses until the drop is certain, at what the last one of this tier gave: those that fill the meter and the one after, which drops it. */
    private fun bosses(m: Meter, slayer: String, tier: Int): Int? {
        val gain = gains["$slayer $tier"] ?: base(slayer, tier)
        return if (m.needed <= 0 || m.stored < 0 || gain <= 0) null else ceil((m.needed - m.stored).coerceAtLeast(0) / gain.toDouble()).toInt() + 1
    }

    private fun rows(slayer: String, tier: Int, color: Int, m: Meter, own: Boolean): List<Slayer.Row> {
        val grey = 0xFF9CA3AF.toInt()
        val drop = m.drop ?: return listOf(Slayer.Row.Note("Open your RNG Meter once", grey))
        val out = ArrayList<Slayer.Row>()
        if (m.stored < 0 || m.needed <= 0) out += Slayer.Row.Stat(drop, if (m.stored < 0) "after next boss" else "open its menu", grey)
        else {
            val f = (m.stored / m.needed.toDouble()).coerceIn(0.0, 1.0)
            out += Slayer.Row.Bar(drop, String.format(java.util.Locale.ROOT, "%.1f%%", kotlin.math.floor(f * 1000) / 10), f.toFloat(), color)
            if (own) out += Slayer.Row.Stat("Stored XP", String.format(java.util.Locale.ROOT, "%,d / %,d", m.stored, m.needed))
            bosses(m, slayer, tier)?.let { n ->
                out += Slayer.Row.Stat("Guaranteed", if (n == 1) "next boss" else String.format(java.util.Locale.ROOT, "in %s%,d bosses", if ("$slayer $tier" in gains) "" else "~", n), if (n == 1) Access.goodColor() else 0)
            }
        }
        return out
    }

    private fun rows(own: Boolean): List<Slayer.Row> {
        val t = Slayer.type ?: return emptyList()
        return rows(t.slayer, Slayer.tier, Slayer.colorOf(t), meter(t.slayer), own)
    }

    /** Its lines in the slayer panel, when it is set to show there. */
    fun slayerRows() = if (Config.rngMeter.value && Config.rngMeterPlace.value == 1) rows(false) else emptyList()

    fun pieces(sample: Boolean): List<SlayerHud.Piece> {
        val rows = if (sample) rows("Blaze", 4, Slayer.colorOf(Slayer.Type.BLAZE), Meter("High Class Archfiend Dice", 200_000, 28_050), true)
        else if (Config.rngMeter.value && Config.rngMeterPlace.value == 0 && Slayer.active && !Slayer.panelHidden) rows(true) else emptyList()
        if (rows.isEmpty()) return emptyList()
        val color = Slayer.type?.takeIf { !sample }?.let(Slayer::colorOf) ?: Slayer.colorOf(Slayer.Type.BLAZE)
        return listOf(SlayerHud.panel(listOf(Slayer.Row.Title("RNG Meter", color)) + rows, HudLayout.rngMeter))
    }

    // ---- saved in the config ------------------------------------------------------------------------
    fun load(root: JsonObject?) {
        root?.getAsJsonObject("meters")?.entrySet()?.forEach { (k, v) ->
            val o = v.asJsonObject
            meters[k] = Meter(o.get("drop")?.asString, o.get("needed").asLong, o.get("stored").asLong)
        }
        root?.getAsJsonObject("gains")?.entrySet()?.forEach { (k, v) -> gains[k] = v.asLong }
    }

    fun save() = JsonObject().apply {
        add("meters", JsonObject().apply {
            meters.toSortedMap().forEach { (k, m) -> add(k, JsonObject().apply { m.drop?.let { addProperty("drop", it) }; addProperty("needed", m.needed); addProperty("stored", m.stored) }) }
        })
        add("gains", JsonObject().apply { gains.toSortedMap().forEach { (k, v) -> addProperty(k, v) } })
    }

    /** Self-check (dev runs), with lines as Hypixel sends them. */
    fun check() {
        val meters0 = HashMap(meters); val gains0 = HashMap(gains); val slayer0 = slayer
        meters.clear(); gains.clear()
        fun left(tier: Int) = bosses(meter("Blaze"), "Blaze", tier)
        onChat("§a§lRNG METER! §r§aReselected the §6High Class Archfiend Dice §afor §cBlaze Slayer§a! §e§lCLICK HERE §r§ato select a new drop!")
        onChat("   Blaze Slayer LVL 9 - LVL MAXED OUT!")
        onStored("Blaze", 4, 27_500); onStored("Blaze", 4, 28_050)
        check(meter("Blaze").let { it.drop == "High Class Archfiend Dice" && it.needed == 200_000L } && left(4) == 314) { "meter ${left(4)}" }
        onChat("   §dRNG Meter §f- §d30,250 Stored XP")
        check(meter("Blaze").stored == 30_250L && gains["Blaze 4"] == 550L) { "meter gain ${gains["Blaze 4"]}" } // four bosses at once are not one
        onStored("Blaze", 4, 28_600); check(left(4) == 313) { "meter as SkyHanni counts it ${left(4)}" }
        onStored("Blaze", 4, 200_050); check(left(4) == 1) { "full meter" }
        onChat("RNG METER! Reselected the High Class Archfiend Dice for Blaze Slayer! CLICK HERE to select a new drop!")
        check(meter("Blaze").stored == 50L) { "meter after a guaranteed drop ${meter("Blaze").stored}" }
        readMenu("Wolf", listOf("RNG Meter" to listOf("Selected Drop", "Soul of the Omega"), "Soul of the Omega" to listOf("Slayer XP: 1M/1.7M")))
        check(meter("Wolf").let { it.needed == 1_666_666L && it.stored == 1_000_000L }) { "meter menu ${meter("Wolf").needed}" }
        onChat("You set your Sven Packmaster RNG Meter to drop Celeste Dye!"); check(meter("Wolf").needed == 25_000_000L) { "picked drop" }
        onChat("You reset your selected drop for your Sven Packmaster RNG Meter!"); check(meter("Wolf").drop == null) { "unpicked drop" }
        meters.clear(); meters.putAll(meters0); gains.clear(); gains.putAll(gains0); slayer = slayer0
        Config.save()
    }
}

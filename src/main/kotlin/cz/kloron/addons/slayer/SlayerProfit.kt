package cz.kloron.addons.slayer

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import cz.kloron.addons.KloronAddons
import cz.kloron.addons.config.Config
import cz.kloron.addons.util.Hypixel.stripFormatting
import cz.kloron.addons.util.Prices
import cz.kloron.addons.session.Sessions
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Slayer profit this session and in total (all sessions with the mod, saved): drops from chat ("RARE DROP! ...") and items put in your sacks while
 * on a quest, plus what the Double or Nothing helmet doubled, minus what it deleted and the
 * coins each boss cost to spawn. Valued at today's prices ([Prices]).
 */
object SlayerProfit {
    /** One tally: items gained (negative: lost) by name as chat shows them, coins, and slaying time. */
    class Data {
        val items = HashMap<String, Int>()
        var spawnCost = 0L
        var mobCoins = 0L
        var activeMs = 0L
        val started get() = items.isNotEmpty() || spawnCost > 0 || mobCoins > 0
    }

    val session = Data()
    private val file = FabricLoader.getInstance().configDir.resolve("kloronaddons/slayer_profit.json")
    val total: Data by lazy { load() }
    private var dirty = false
    private var lastSave = 0L
    private var lastTick = 0L

    /** The tally the panel shows: this session, or the total ("Profit shows" in Slayers). */
    val shown get() = if (Config.profitView.value == 1) total else session
    /** Items a drop line already counted that will show up again in the next "[Sacks]" message. */
    private val announced = HashMap<String, Int>()
    private val announcedAt = HashMap<String, Long>()
    private var spawnCost = 0L
    /** This quest's boss was already paid for (one charge per quest, also for a quest started before you joined). */
    private var charged = false
    /** Each item's rarity colour, as Hypixel colours its name in the drop or sacks message. */
    private val colors = HashMap<String, Int>()

    /** The colour of [name] inside [c]: a styled part holding it, or a "§x" code right before it. */
    fun learnColor(c: Component, name: String) {
        if (name in colors) return
        for (part in c.toFlatList()) {
            val t = part.string
            val plain = t.stripFormatting()
            if (plain.isBlank() || !(plain.contains(name) || name.startsWith(plain.trim()))) continue
            val styled = part.style.color
            if (styled != null) { colors[name] = styled.value or 0xFF000000.toInt(); return }
            val at = t.indexOf(name.substringBefore(' '))
            if (at > 0) Regex("§([0-9a-fA-F])").findAll(t.substring(0, at)).lastOrNull()?.let { m ->
                val f = net.minecraft.ChatFormatting.getByCode(m.groupValues[1][0]) ?: return@let
                net.minecraft.network.chat.TextColor.fromLegacyFormat(f)?.let { colors[name] = it.value or 0xFF000000.toInt(); return }
            }
        }
    }

    /** Coins mobs dropped while on a quest (your purse going up a little while no menu is open). */
    private var lastPurse = -1L
    private val purseRegex = Regex("^(?:Purse|Piggy): ([\\d,]+)")

    /** The rarity colour chat showed [name] in (0 when not seen yet); the saved ones load with the total. */
    fun colorOf(name: String): Int { total; return colors[name] ?: 0 }

    /** Every sidebar read: coins from kills, but not sales or trades (those happen in a menu, or are big). */
    fun onSidebar(lines: List<String>) {
        val purse = lines.firstNotNullOfOrNull { purseRegex.find(it) }?.groupValues?.get(1)?.replace(",", "")?.toLongOrNull() ?: return
        val delta = purse - lastPurse
        // shortcut: any small coin gain outside menus counts while on a quest; upgrade if other coin sources show up
        if (lastPurse >= 0 && delta in 1..100_000 && Slayer.slayingNow && net.minecraft.client.Minecraft.getInstance().gui.screen() == null) {
            for (d in listOf(session, total)) d.mobCoins += delta
            dirty = true
            Slayer.sessionKey?.let { Sessions.coins(it, delta.toDouble(), next = Slayer.phase == Slayer.Phase.BOSS) }
        }
        lastPurse = purse
    }

    // "RARE DROP! Enchanted Blaze Powder (+170% ✯ Magic Find)", "VERY RARE DROP! (32x Gabagool Distillate) (+138% ✯ Magic Find)"
    private val dropRegex = Regex("^[A-Z !]*DROP! (.+?)(?: \\(\\+[^()]*Magic Find\\))?$")
    // "  +16 Derelict Ashe (Blaze Sack)" in the hover of "[Sacks] +48 items. (Last 5s.)"
    // same shape SkyHanni reads: "+amount name (sack, sack)"; "-" lines (taken out) don't count
    val sackRegex = Regex("^\\s*\\+([\\d,]+) (.+) \\(([^()]+)\\)\\s*$")

    fun onChat(message: Component) {
        if (!Slayer.tracked || !Slayer.slayingNow) return
        val text = message.string.stripFormatting().trim()
        dropRegex.matchEntire(text)?.let { m ->
            var name = Prices.clean(m.groupValues[1].removeSurrounding("(", ")"))
            var n = 1
            Regex("^(\\d+)x (.+)$").matchEntire(name)?.let { n = it.groupValues[1].toInt(); name = it.groupValues[2] }
            add(name, n, announce = true)
            learnColor(message, name)
            cz.kloron.addons.drops.DropLog.onSlayerDrop(text, name, n, Slayer.questName ?: return, colorOf(name))
            return
        }
        DoubleOrNothing.parse(text)?.let { (doubled, name, n) ->
            cz.kloron.addons.drops.DropLog.onHelmet(doubled, name)
            // only drops a drop line counted: other drops show up (doubled, or not at all) in the sacks message.
            // A doubled copy goes to your sacks too; a deleted one never arrives.
            announced.entries.firstOrNull { it.value > 0 && DoubleOrNothing.same(it.key, name) }?.key?.let { add(it, if (doubled) n else -n, announce = true) }
            return
        }
        if (text.startsWith("[Sacks] +")) {
            // items bought on the bazaar or auction house, or put into sacks by hand, are no drops
            if (recentlyTrading() || cz.kloron.addons.mining.Mining.inMines) { announced.clear(); return }
            for (c in message.toFlatList()) {
                val hover = c.style.hoverEvent as? HoverEvent.ShowText ?: continue
                for (line in hover.value().string.stripFormatting().lines()) {
                    val m = sackRegex.matchEntire(line) ?: continue
                    val name = Prices.clean(m.groupValues[2])
                    val got = m.groupValues[1].replace(",", "").toInt()
                    val already = announced[name] ?: 0
                    announced[name] = (already - got).coerceAtLeast(0)
                    add(name, (got - already).coerceAtLeast(0), announce = false)
                    learnColor(hover.value(), name)
                }
                // drops that went to your inventory instead must not lower later sack counts;
                // one from just now still waits for the helmet's line and its own sacks message
                announced.keys.removeIf { System.currentTimeMillis() - (announcedAt[it] ?: 0L) > 2000L }
                break
            }
        }
    }

    private fun add(name: String, n: Int, announce: Boolean) {
        if (n == 0) return
        for (d in listOf(session, total)) d.items[name] = (d.items[name] ?: 0) + n
        // while a boss is up it belongs to that one, else to the last one you killed
        Slayer.sessionKey?.let { key -> val next = Slayer.phase == Slayer.Phase.BOSS; Sessions.priced { Sessions.coins(key, (Prices.of(name) ?: 0.0) * n, next) } }
        dirty = true
        if (announce) announcedAt[name] = System.currentTimeMillis()
        if (announce) announced[name] = ((announced[name] ?: 0) + n).coerceAtLeast(0)
        Prices.ensure()
    }

    fun onQuestStart() { charged = false; Prices.ensure() }

    /** Coins a boss costs to spawn (Rift bosses cost motes, not coins), once per quest you started. */
    fun onSpawn(type: Slayer.Type?, tier: Int) {
        if (charged) return
        charged = true
        val costs = when (type) {
            Slayer.Type.BLAZE -> listOf(10_000L, 25_000L, 60_000L, 150_000L)
            Slayer.Type.VAMPIRE, null -> return
            else -> listOf(2_000L, 7_500L, 20_000L, 50_000L, 100_000L)
        }
        val cost = costs[(tier - 1).coerceIn(0, costs.lastIndex)]
        val paid = if (Prices.slashedPricing) cost / 2 else cost
        for (d in listOf(session, total)) d.spawnCost += paid
        Slayer.sessionKey?.let { Sessions.coins(it, -paid.toDouble(), next = true) }
        dirty = true
    }

    /** When a bazaar, auction house or sack menu was last open ("[Sacks]" messages sum up the last 5 seconds). */
    private var lastTradeMenuAt = 0L
    fun recentlyTrading() = System.currentTimeMillis() - lastTradeMenuAt < 7_000L

    /** Every tick, slaying or not (mining uses it too). */
    fun watchMenus() {
        val screen = net.minecraft.client.Minecraft.getInstance().gui.screen()
        if (screen is net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<*> && isTradeMenu(screen.title.string.stripFormatting())) lastTradeMenuAt = System.currentTimeMillis()
    }
    private fun isTradeMenu(title: String) =
        title.contains("Bazaar") || title.contains("Auction") || title.contains("Confirm Purchase") || title.contains("Sack")

    /** Every tick: slaying time for the total's profit per hour, and saving now and then. */
    fun tick(slaying: Boolean) {
        val now = System.currentTimeMillis()
        if (slaying && lastTick > 0) (now - lastTick).coerceAtMost(1000L).let { ms -> total.activeMs += ms; Slayer.sessionKey?.let { Sessions.active(it, ms) } }
        lastTick = now
        if (dirty && now - lastSave > 30_000L) save()
    }

    fun profit(d: Data): Double = d.items.entries.sumOf { (name, n) -> (Prices.of(name) ?: 0.0) * n } + d.mobCoins - d.spawnCost

    /** One panel line: an amount ("594x", empty for totals), a name in its colour (0 = default) and its value. */
    class Line(val count: String, val name: String, val color: Int, val value: Double)

    /** Panel lines: each drop with its value (most valuable first), then mob coins and spawn costs. */
    /** First drop shown in your inventory, where the list scrolls with the mouse wheel; only clamped where it is read (the panel also lists the other tab, to keep its size). */
    var scroll = 0

    fun dropCount(d: Data) = d.items.count { it.value != 0 }

    /** [scrolling]: in your inventory, [max] drops from [scroll] on, and where you are in the list instead of "N more". */
    fun breakdown(d: Data, max: Int, scrolling: Boolean = false): List<Line> {
        val drops = d.items.filter { it.value != 0 }.map { (name, n) ->
            Line("${String.format(java.util.Locale.ROOT, "%,d", n)}x", name, colors[name] ?: 0, (Prices.of(name) ?: 0.0) * n)
        }.sortedByDescending { it.value }
        val off = if (scrolling && max > 0) scroll.coerceIn(0, (drops.size - max).coerceAtLeast(0)) else 0
        val out = drops.drop(off).take(max).toMutableList()
        if (drops.size > max && max > 0) out += if (scrolling) Line("", "${off + 1}-${off + max} of ${drops.size}, scroll for more", 0xFF9CA3AF.toInt(), drops.sumOf { it.value } - out.sumOf { it.value })
        else Line("", "${drops.size - max} more", 0xFF9CA3AF.toInt(), drops.drop(max).sumOf { it.value })
        if (d.mobCoins > 0) out += Line("", "Mob coins", 0xFFFFAA00.toInt(), d.mobCoins.toDouble())
        if (d.spawnCost > 0) out += Line("", "Spawn costs", 0xFFFF5555.toInt(), -d.spawnCost.toDouble())
        return out
    }

    fun reset() {
        session.items.clear(); session.spawnCost = 0; session.mobCoins = 0; announced.clear()
    }

    /** Show this session (0) or the total (1). */
    fun view(v: Int) {
        Config.profitView.set(v)
        Config.save()
        cz.kloron.addons.util.Msg.chat("Profit shows: " + if (v == 1) "total" else "session")
    }

    private var resetAskedAt = 0L

    /** Needs the command twice within 10 seconds: the total can't be brought back. */
    fun resetTotal() {
        val now = System.currentTimeMillis()
        if (now - resetAskedAt > 10_000L) {
            resetAskedAt = now
            cz.kloron.addons.util.Msg.chat("This deletes your total slayer profit for good. Run /ka profit resettotal again within 10 seconds to confirm.", net.minecraft.ChatFormatting.YELLOW)
            return
        }
        resetAskedAt = 0L
        total.items.clear(); total.spawnCost = 0; total.mobCoins = 0; total.activeMs = 0
        save()
        cz.kloron.addons.util.Msg.chat("Total slayer profit reset.")
    }

    /** Takes [name] out of the session and the total (bought, traded or counted by mistake). */
    fun removeDrop(name: String) {
        session.items.remove(name); total.items.remove(name); announced.remove(name)
        save()
        cz.kloron.addons.util.Msg.chat("Removed $name from the slayer profit tracker.")
    }

    /**
     * Sets [name] to [amount] in the tally shown. Editing the session moves the total by the same
     * amount (the session is part of it); editing the total leaves the session alone.
     */
    fun setDrop(name: String, amount: Int) {
        val d = shown
        val delta = amount - (d.items[name] ?: 0)
        val tallies = if (d === session) listOf(session, total) else listOf(total)
        for (t in tallies) {
            val v = ((t.items[name] ?: 0) + delta).coerceAtLeast(0)
            if (v == 0) t.items.remove(name) else t.items[name] = v
        }
        save()
        cz.kloron.addons.util.Msg.chat("$name set to $amount in the slayer profit tracker (${if (d === session) "session" else "total"}).")
    }

    /** On leaving a server or closing the game: keep what the last 30 s added. */
    fun saveNow() { if (dirty) save() }

    private fun load(): Data {
        val d = Data()
        try {
            if (Files.exists(file)) {
                val o = JsonParser.parseString(Files.readString(file)).asJsonObject
                o.getAsJsonObject("items")?.entrySet()?.forEach { (k, v) -> d.items[k] = v.asInt }
                o.getAsJsonObject("colors")?.entrySet()?.forEach { (k, v) -> colors.putIfAbsent(k, v.asInt) }
                d.spawnCost = o.get("spawnCost")?.asLong ?: 0L
                d.mobCoins = o.get("mobCoins")?.asLong ?: 0L
                d.activeMs = o.get("activeMs")?.asLong ?: 0L
            }
        } catch (e: Exception) {
            KloronAddons.LOGGER.warn("Could not read slayer profit: {}", e.toString())
        }
        return d
    }

    private fun save() {
        lastSave = System.currentTimeMillis()
        dirty = false
        try {
            val o = JsonObject()
            o.add("items", JsonObject().apply { total.items.toSortedMap().forEach { (k, v) -> addProperty(k, v) } })
            o.add("colors", JsonObject().apply { colors.toSortedMap().forEach { (k, v) -> addProperty(k, v) } })
            o.addProperty("spawnCost", total.spawnCost)
            o.addProperty("mobCoins", total.mobCoins)
            o.addProperty("activeMs", total.activeMs)
            Files.createDirectories(file.parent)
            val tmp = file.resolveSibling("slayer_profit.json.tmp")
            Files.writeString(tmp, GsonBuilder().setPrettyPrinting().create().toJson(o))
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) {
            KloronAddons.LOGGER.warn("Could not save slayer profit: {}", e.toString())
        }
    }
}

package cz.kloron.addons.dungeon

import com.google.gson.GsonBuilder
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
import cz.kloron.addons.util.Hypixel.stripFormatting
import cz.kloron.addons.util.Msg
import cz.kloron.addons.util.Prices
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale

/**
 * Dungeon runs by floor: how many you started, how long they take, and what the reward chests bring.
 * Everything is read from chat (run start and end, "OBSIDIAN CHEST REWARDS", the Double or Nothing helmet,
 * Kismet Feathers) and the price in the chest menu you open. Valued at today's prices ([Prices]).
 */
object Dungeons {
    class Tally {
        var runs = 0; var finished = 0; var seconds = 0L
        var chests = 0; var coins = 0L; var kismets = 0; var keys = 0
        /** What the chests had in them (also what the helmet deleted then), and what the helmet did to it. */
        val items = HashMap<String, Int>(); val doubled = HashMap<String, Int>(); val deleted = HashMap<String, Int>()

        fun add(o: Tally) {
            runs += o.runs; finished += o.finished; seconds += o.seconds
            chests += o.chests; coins += o.coins; kismets += o.kismets; keys += o.keys
            for ((into, from) in listOf(items to o.items, doubled to o.doubled, deleted to o.deleted)) for ((k, v) in from) into.merge(k, v, Int::plus)
        }
        val loot get() = worth(items)
        val helmet get() = worth(doubled) - worth(deleted)
        val costs get() = coins + kismets * price("Kismet Feather") + keys * price("Dungeon Chest Key")
        val profit get() = loot + helmet - costs
    }

    /** An opened chest still being announced. */
    private class Claim(val floor: String, val chest: String, val tally: Tally, val at: Long)
    private class Offer(val coins: Long, val key: Boolean)

    private const val ALL = "All floors"
    private val session = HashMap<String, Tally>()
    private val file = FabricLoader.getInstance().configDir.resolve("kloronaddons/dungeons.json")
    private val total: HashMap<String, Tally> by lazy { load() }
    private val on get() = Config.dungeonProfit.value || Config.dungeonTimes.value

    private val petPrice = Regex("^(.+) Pet \\((\\w+)\\)$")
    private fun price(name: String): Double = petPrice.matchEntire(name)?.let { (_, pet, tier) -> Prices.pet(pet, tier) }
        ?: Prices.of(name) ?: Prices.of(name.removePrefix("Shiny ")) ?: 0.0
    private operator fun MatchResult.component1() = groupValues[0]
    private operator fun MatchResult.component2() = groupValues[1]
    private operator fun MatchResult.component3() = groupValues[2]
    private fun worth(items: Map<String, Int>) = items.entries.sumOf { (name, n) -> price(name) * n }

    private inline fun record(floor: String, change: (Tally) -> Unit) {
        for (m in listOf(session, total)) change(m.getOrPut(floor) { Tally() })
        lastFloor = floor
        save()
    }

    // ---- where you are ------------------------------------------------------------------------
    private val romans = listOf("I", "II", "III", "IV", "V", "VI", "VII")
    /** "M7" for "Floor VII" in master mode, "E" for the entrance. */
    private fun floorOf(master: Boolean, text: String): String? =
        if (text == "Entrance") "E" else romans.indexOf(text.removePrefix("Floor ")).takeIf { it >= 0 }?.let { (if (master) "M" else "F") + (it + 1) }

    private val sidebarFloor = Regex("The Catacombs \\((E|[FM][1-7])\\)")
    private val enteredRegex = Regex("^(?:\\[[^]]+] )?\\w+ entered (MM )?The Catacombs, (Floor [IVX]+|Entrance)!$")
    private val menuFloor = Regex("Catacombs - (Floor [IVX]+|Entrance)")

    /** The floor you are on now, by the sidebar. */
    private var here: String? = null
    private var entered: String? = null
    /** The run whose chests you last looked at in Croesus' menu. */
    private var croesus: String? = null
    private var lastFloor: String? = null
    private var visible = false
    private var ticks = 0

    // ---- the chest menu -----------------------------------------------------------------------
    private val chestName = Regex("^(Wood|Gold|Diamond|Emerald|Obsidian|Bedrock)(?: Chest)?$")
    private val coinLine = Regex("^([\\d,]+) Coins$")
    /** What each chest of the run you look at costs. */
    private val offers = HashMap<String, Offer>()
    /** The last reward chest you had open was a dungeon one (Kuudra chests can be rerolled too). */
    private var inDungeonChest = false
    /** Croesus, a run's chests or one dungeon chest is open: the panel and its buttons show there too. */
    var menuOpen = false
        private set

    private fun lore(s: ItemStack) = s.get(DataComponents.LORE)?.lines()?.map { it.string.stripFormatting().trim() }.orEmpty()

    /** Reads what opening costs, from the run's menu (one item per chest) or the chest itself (its "Open Reward Chest" button). */
    fun readMenu(title: String, stacks: List<ItemStack>) {
        val name = title.stripFormatting().trim()
        menuOpen = name.endsWith("Croesus") || menuFloor.containsMatchIn(name)
        menuFloor.find(name)?.let { m ->
            floorOf("Master" in name || "MM " in name, m.groupValues[1])?.let { if (it != croesus) { croesus = it; offers.clear() } }
            for (s in stacks) chestName.matchEntire(s.hoverName.string.stripFormatting().trim())?.let { offer(it.groupValues[1], lore(s)) }
            return
        }
        val open = stacks.firstOrNull { it.hoverName.string.stripFormatting().trim() == "Open Reward Chest" } ?: return
        val chest = chestName.matchEntire(name)
        inDungeonChest = chest != null
        menuOpen = inDungeonChest
        if (chest != null) offer(chest.groupValues[1], lore(open))
    }

    private fun offer(chest: String, lore: List<String>) {
        // opened already: its price is gone, keep the one seen before
        if (lore.any { it.startsWith("Already opened") }) return
        offers[chest] = Offer(lore.firstNotNullOfOrNull { coinLine.find(it)?.groupValues?.get(1)?.replace(",", "")?.toLongOrNull() } ?: 0L, lore.any { "Dungeon Chest Key" in it })
    }

    fun tick() {
        if (!on || !Hypixel.inSkyblock) { visible = false; menuOpen = false; return }
        val screen = Minecraft.getInstance().gui.screen()
        if (screen is ContainerScreen) {
            val slots = screen.menu.slots
            readMenu(screen.title.string, slots.take((slots.size - 36).coerceAtLeast(0)).map { it.item }.filter { !it.isEmpty })
        } else menuOpen = false
        claim?.let { if (System.currentTimeMillis() - it.at > 1000L) finish(it) }
        if (ticks++ % 20 != 0) return
        val lines = Slayer.sidebarLines()
        here = lines.firstNotNullOfOrNull { sidebarFloor.find(it)?.groupValues?.get(1) }
        visible = here != null || lines.any { "The Catacombs" in it || "Dungeon Hub" in it }
        if (visible) Prices.ensure()
    }

    // ---- chat ---------------------------------------------------------------------------------
    private const val STARTED = "[NPC] Mort: Here, I found this map when I first entered the dungeon."
    private val rewards = Regex("^\\s*(WOOD|GOLD|DIAMOND|EMERALD|OBSIDIAN|BEDROCK) CHEST REWARDS$")
    private val rewardLine = Regex("^ {4}(\\S.*?)(?: x([\\d,]+))?$")
    private val endFloor = Regex("(?:Master Mode|Catacombs) - (E\\b|[FM][1-7]|Floor [IVX]+|Entrance)")
    private val endTime = Regex("Defeated .+ in (?:(\\d+)h )?(\\d+)m (\\d+)s")

    private var claim: Claim? = null
    /** Kismet Feathers used since the last chest you opened. */
    private var kismets = 0
    /** What the helmet did, announced right before the chest's rewards: (time, message). */
    private val helmet = ArrayList<Pair<Long, Triple<Boolean, String, Int>>>()

    fun onChat(message: Component) {
        if (!on) return
        val now = System.currentTimeMillis()
        val text = message.string.stripFormatting()
        // the summary at the end: one message between two lines, with the floor and the time in it
        if (text.startsWith("---")) endTime.find(text)?.let { t ->
            val floor = endFloor.find(text)?.groupValues?.get(1) ?: return@let
            val (h, m, s) = t.groupValues.drop(1).map { it.toLongOrNull() ?: 0L }
            record(if (floor == "Entrance") "E" else floorOf("Master" in text, floor) ?: floor) { it.finished++; it.seconds += h * 3600 + m * 60 + s }
            return
        }
        for (line in text.split('\n')) onLine(line, message, now)
    }

    private fun onLine(line: String, message: Component, now: Long) {
        val plain = line.trim()
        enteredRegex.matchEntire(plain)?.let { entered = floorOf(it.groupValues[1].isNotEmpty(), it.groupValues[2]); return }
        if (plain == STARTED) {
            // the sidebar can still show the last run
            (entered ?: here)?.let { f -> record(f) { it.runs++ } }
            entered = null
            return
        }
        if (plain == "You used a Kismet Feather!") {
            if (inDungeonChest) { kismets++; record(here ?: croesus ?: return) { it.kismets++ } }
            return
        }
        DoubleOrNothing.parse(plain)?.let { helmet += now to it; return }
        rewards.matchEntire(line)?.let { m ->
            claim?.let(::finish)
            val chest = m.groupValues[1].lowercase().replaceFirstChar { it.uppercase() }
            val t = Tally().apply { chests = 1 }
            offers.remove(chest)?.let { t.coins = it.coins; if (it.key) t.keys = 1 }
            claim = Claim(here ?: croesus ?: "?", chest, t, now)
            return
        }
        val c = claim ?: return
        val m = rewardLine.matchEntire(line)
        if (m != null) {
            val name = Prices.clean(m.groupValues[1].removePrefix("RARE REWARD! "))
            c.tally.items.merge(petName(name, message), m.groupValues[2].replace(",", "").toIntOrNull() ?: 1, Int::plus)
        } else if (plain.isEmpty() && c.tally.items.isNotEmpty()) finish(c)
    }

    /** The one pet in dungeon chests is only called "Spirit": its colour tells epic from legendary. */
    private fun petName(name: String, message: Component): String {
        if (name.removePrefix("[Lvl 1] ").removePrefix("Lvl 1] ") != "Spirit") return name
        val gold = "§6Spirit" in message.string || message.toFlatList().any { "Spirit" in it.string && it.style.color?.value == 0xFFAA00 }
        return "Spirit Pet (${if (gold) "LEGENDARY" else "EPIC"})"
    }

    private fun finish(c: Claim) {
        claim = null
        val t = c.tally
        // only what was in this chest: the helmet works on other drops too
        for ((at, what) in helmet) {
            val (doubled, name, n) = what
            val key = t.items.keys.firstOrNull { it == name || it.startsWith("$name Pet (") }
            if (c.at - at < 3000L && key != null) (if (doubled) t.doubled else t.deleted).merge(key, n, Int::plus)
        }
        helmet.clear()
        record(c.floor) { it.add(t) }
        // counted for the floor when you used them, shown with the chest they were for
        t.kismets = kismets
        kismets = 0
        Prices.ensure()
        if (Config.dungeonProfit.value && Config.dungeonChat.value) announce(c)
    }

    private fun announce(c: Claim) {
        if (!Prices.loaded) return Msg.chat("${c.floor} ${c.chest} Chest counted. Prices are still loading, see /ka dungeon.")
        val t = c.tally
        val parts = ArrayList<String>()
        parts += "items ${DoubleOrNothing.coins(t.loot)}"
        if (t.doubled.isNotEmpty()) parts += "doubled +${DoubleOrNothing.coins(worth(t.doubled))}"
        if (t.deleted.isNotEmpty()) parts += "deleted -${DoubleOrNothing.coins(worth(t.deleted))}"
        if (t.coins > 0) parts += "chest -${DoubleOrNothing.coins(t.coins.toDouble())}"
        if (t.keys > 0) parts += "key -${DoubleOrNothing.coins(price("Dungeon Chest Key"))}"
        if (t.kismets > 0) parts += "kismet -${DoubleOrNothing.coins(t.kismets * price("Kismet Feather"))}"
        Msg.chat(Component.literal("${c.floor} ${c.chest} Chest: ").withStyle(ChatFormatting.GRAY)
            .append(Component.literal(signed(t.profit)).withStyle(if (t.profit >= 0) ChatFormatting.GREEN else ChatFormatting.RED))
            .append(Component.literal(" (${parts.joinToString(", ")})").withStyle(ChatFormatting.DARK_GRAY)))
    }

    // ---- shown --------------------------------------------------------------------------------
    private fun signed(v: Double) = (if (v >= 0) "+" else "-") + DoubleOrNothing.coins(kotlin.math.abs(v))
    private fun time(seconds: Long) = if (seconds >= 3600) "%dh %02dm %02ds".format(Locale.ROOT, seconds / 3600, seconds / 60 % 60, seconds % 60) else "%dm %02ds".format(Locale.ROOT, seconds / 60, seconds % 60)
    private fun tallies() = if (Config.dungeonView.value == 1) total else session

    private fun rows(floor: String, view: String, t: Tally): List<Slayer.Row> {
        val good = Access.goodColor(); val bad = Access.badColor()
        val out = ArrayList<Slayer.Row>()
        out += Slayer.Row.Title(if (floor == ALL) ALL else "Dungeon $floor", 0xFFFF5555.toInt(), ItemStack(Items.WITHER_SKELETON_SKULL))
        out += Slayer.Row.Stat("Runs started", "${t.runs}  $view", 0)
        if (Config.dungeonTimes.value) out += Slayer.Row.Stat("Average time", if (t.finished > 0) "${time(t.seconds / t.finished)}  (${t.finished})" else "-")
        if (!Config.dungeonProfit.value) return out
        out += Slayer.Row.Stat("Chests opened", "${t.chests}")
        if (t.chests == 0 && t.kismets == 0) return out
        if (!Prices.loaded) return out + Slayer.Row.Note("Loading prices...", 0xFF9CA3AF.toInt())
        fun cost(label: String, n: Int, v: Double) { if (n > 0) out += Slayer.Row.Stat("$label x$n", "-${DoubleOrNothing.coins(v)}", bad) }
        out += Slayer.Row.Stat("Items", "+" + DoubleOrNothing.coins(t.loot), good)
        if (t.doubled.isNotEmpty()) out += Slayer.Row.Stat("Doubled x${t.doubled.values.sum()}", "+${DoubleOrNothing.coins(worth(t.doubled))}", good)
        cost("Deleted", t.deleted.values.sum(), worth(t.deleted))
        if (t.coins > 0) out += Slayer.Row.Stat("Chest prices", "-" + DoubleOrNothing.coins(t.coins.toDouble()), bad)
        cost("Kismet Feathers", t.kismets, t.kismets * price("Kismet Feather"))
        cost("Chest Keys", t.keys, t.keys * price("Dungeon Chest Key"))
        fun profit(label: String, v: Double) { out += Slayer.Row.Stat(label, signed(v), if (v >= 0) good else bad) }
        if (t.chests > 0) profit("Profit per chest", t.profit / t.chests)
        profit("Profit", t.profit)
        return out
    }

    fun pieces(sample: Boolean): List<SlayerHud.Piece> {
        if (sample) return listOf(SlayerHud.panel(rows("M7", "Session", Tally().apply { runs = 12; finished = 11; seconds = 3400; chests = 14; coins = 20_000_000; kismets = 1; keys = 2; items["Recombobulator 3000"] = 4 }), HudLayout.dungeon))
        if (!on || !(visible || menuOpen)) return emptyList()
        val floor = if (Config.dungeonFloors.value == 1) ALL else here ?: lastFloor ?: ALL
        val rows = rows(floor, Config.dungeonView.label, tallyOf(tallies(), floor))
        // with its buttons shown, as tall as the longer of session and total: they stay put when you switch
        val tallest = if (Minecraft.getInstance().gui.screen() !is AbstractContainerScreen<*>) 0 else maxOf(rows(floor, "", tallyOf(session, floor)).size, rows(floor, "", tallyOf(total, floor)).size)
        return listOf(SlayerHud.panel(rows + List((tallest - rows.size).coerceAtLeast(0)) { Slayer.Row.Note("", 0) }, HudLayout.dungeon))
    }

    private fun tallyOf(m: Map<String, Tally>, floor: String) = if (floor == ALL) Tally().also { sum -> m.values.forEach(sum::add) } else m[floor] ?: Tally()

    /** /ka dungeon: a line per floor. */
    fun print() {
        val m = tallies()
        if (m.isEmpty()) return Msg.chat(if (on) "No dungeon runs yet (${Config.dungeonView.label.lowercase()})." else "Turn on the dungeon trackers in /ka > Dungeons first.")
        Prices.ensure()
        Msg.chat("Dungeons, ${Config.dungeonView.label.lowercase()}:")
        for ((floor, t) in m.toSortedMap()) Msg.chat(listOfNotNull(
            "$floor: ${t.runs} run${if (t.runs == 1) "" else "s"}",
            if (t.finished > 0) "average ${time(t.seconds / t.finished)}" else null,
            if (t.chests > 0) "${t.chests} chest${if (t.chests == 1) "" else "s"}" + if (Prices.loaded) ", ${signed(t.profit / t.chests)} each, ${signed(t.profit)} in all" else "" else null,
        ).joinToString(", "))
    }

    fun resetSession() { session.clear(); Msg.chat("Dungeon session reset.") }

    private var resetAskedAt = 0L
    /** Needs the command twice within 10 seconds: the total can't be brought back. */
    fun resetTotal() {
        val now = System.currentTimeMillis()
        if (now - resetAskedAt > 10_000L) {
            resetAskedAt = now
            return Msg.chat("This deletes your total dungeon runs, times and profit for good. Run /ka dungeon resettotal again within 10 seconds to confirm.", ChatFormatting.YELLOW)
        }
        resetAskedAt = 0L
        clearTotal()
    }

    fun clearTotal() {
        total.clear(); save()
        Msg.chat("Total dungeon stats reset.")
    }

    /** Self-check (dev runs), with lines as Hypixel sends them. */
    fun check() {
        val hadSession = HashMap(session); val hadTotal = HashMap(total); val profit = Config.dungeonProfit.value; val chat = Config.dungeonChat.value
        session.clear(); total.clear(); Config.dungeonProfit.set(true); Config.dungeonChat.set(false)
        fun say(vararg lines: String) = lines.forEach { onChat(Component.literal(it)) }
        fun item(name: String, vararg lore: String) = ItemStack(Items.PAPER).apply {
            set(DataComponents.CUSTOM_NAME, Component.literal(name)); set(DataComponents.LORE, net.minecraft.world.item.component.ItemLore(lore.map { Component.literal(it) }))
        }
        try {
            say("---------\n[MVP++] Someone entered MM The Catacombs, Floor IV!\n---------", STARTED, "---------\n[MVP++] Someone entered The Catacombs, Entrance!\n---------")
            say("§9§m---------\n\n     §cMaster Mode §r- §eM4\n\n   §aDefeated §cThorn §ain §e02m 15s §d§l(NEW RECORD!)\n §aScore: §6303")
            say("§9§m---------\n\n     §cMaster Mode §r- §eM4\n\n   §aDefeated §cThorn §ain §e02m 09s\n §aScore: §6303", "Guild > Someone: Catacombs - F7 Defeated Thorn in 09m 09s")
            readMenu("Master Catacombs - Floor IV", listOf(item("Obsidian", "Contents", "Cost", "1,000,000 Coins"), item("Bedrock", "Cost", "2,000,000 Coins", "Dungeon Chest Key")))
            readMenu("Bedrock", listOf(item("Open Reward Chest", "Cost", "2,000,000 Coins", "Dungeon Chest Key")))
            say("You used a Kismet Feather!", "JACKPOT! You just DOUBLED a Second Master Star!", "WOMP WOMP! You just DELETED a Thorn Shard!", "JACKPOT! You just DOUBLED a Wolf Tooth x4!", "",
                "  BEDROCK CHEST REWARDS", "    Second Master Star", "    RARE REWARD! Spirit Wing", "Guild > Someone joined.", "    Thorn Shard", "    §6Spirit", "    Wither Essence x72", "")
            readMenu("Paid Chest", listOf(item("Open Reward Chest", "Cost", "Kuudra Key"))); say("You used a Kismet Feather!")
            val t = session.getValue("M4")
            check(session.size == 1 && t.runs == 1 && t.finished == 2 && t.seconds == 264L && t.chests == 1 && t.coins == 2_000_000L && t.keys == 1 && t.kismets == 1) { "dungeon counts ${session.keys} ${t.runs} ${t.finished} ${t.seconds} ${t.chests} ${t.coins} ${t.keys} ${t.kismets}" }
            check(t.items == mapOf("Second Master Star" to 1, "Spirit Wing" to 1, "Thorn Shard" to 1, "Spirit Pet (LEGENDARY)" to 1, "Wither Essence" to 72) && t.doubled == mapOf("Second Master Star" to 1) && t.deleted == mapOf("Thorn Shard" to 1)) { "dungeon chest ${t.items} ${t.doubled} ${t.deleted}" }
            check(load().getValue("M4").let { it.items == t.items && it.seconds == 264L && it.doubled == t.doubled }) { "saved dungeon stats" }
        } finally {
            session.clear(); session.putAll(hadSession); total.clear(); total.putAll(hadTotal); Config.dungeonProfit.set(profit); Config.dungeonChat.set(chat)
            croesus = null; inDungeonChest = false; menuOpen = false; lastFloor = null; entered = null; offers.clear(); save()
        }
    }

    // ---- saved --------------------------------------------------------------------------------
    private fun load(): HashMap<String, Tally> {
        val out = HashMap<String, Tally>()
        try {
            if (Files.exists(file)) for ((floor, e) in JsonParser.parseString(Files.readString(file)).asJsonObject.entrySet()) {
                val o = e.asJsonObject
                fun n(key: String) = o.get(key)?.asLong ?: 0L
                out[floor] = Tally().apply {
                    runs = n("runs").toInt(); finished = n("finished").toInt(); seconds = n("seconds")
                    chests = n("chests").toInt(); coins = n("coins"); kismets = n("kismets").toInt(); keys = n("keys").toInt()
                    for ((key, map) in listOf("items" to items, "doubled" to doubled, "deleted" to deleted)) o.getAsJsonObject(key)?.entrySet()?.forEach { (k, v) -> map[k] = v.asInt }
                }
            }
        } catch (e: Exception) { KloronAddons.LOGGER.warn("Could not read dungeon stats: {}", e.toString()) }
        return out
    }

    private fun save() {
        try {
            val root = JsonObject()
            for ((floor, t) in total.toSortedMap()) root.add(floor, JsonObject().apply {
                addProperty("runs", t.runs); addProperty("finished", t.finished); addProperty("seconds", t.seconds)
                addProperty("chests", t.chests); addProperty("coins", t.coins); addProperty("kismets", t.kismets); addProperty("keys", t.keys)
                for ((key, map) in listOf("items" to t.items, "doubled" to t.doubled, "deleted" to t.deleted)) add(key, JsonObject().apply { map.toSortedMap().forEach { (k, v) -> addProperty(k, v) } })
            })
            Files.createDirectories(file.parent)
            val tmp = file.resolveSibling("dungeons.json.tmp")
            Files.writeString(tmp, GsonBuilder().setPrettyPrinting().create().toJson(root))
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) { KloronAddons.LOGGER.warn("Could not save dungeon stats: {}", e.toString()) }
    }
}

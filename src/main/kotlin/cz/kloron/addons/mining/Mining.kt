package cz.kloron.addons.mining

import cz.kloron.addons.config.Config
import cz.kloron.addons.slayer.DoubleOrNothing
import cz.kloron.addons.slayer.Slayer
import cz.kloron.addons.slayer.SlayerHud
import cz.kloron.addons.slayer.SlayerProfit
import cz.kloron.addons.ui.Access
import cz.kloron.addons.ui.HudLayout
import cz.kloron.addons.util.Hypixel
import cz.kloron.addons.util.Hypixel.stripFormatting
import cz.kloron.addons.util.Prices
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent

/**
 * Mining: the pickaxe ability's cooldown and what this session's mining earned. Both only read
 * Hypixel's chat and the tab list; nothing is clicked or used for you.
 */
object Mining {
    private val miningAreas = setOf("Dwarven Mines", "Crystal Hollows", "Mineshaft", "Gold Mine", "Deep Caverns")
    private val areaRegex = Regex("^Area: (.+)$")
    private var area: String? = null
    private var areaAt = 0L

    /** The island from the tab list ("Area: Dwarven Mines"); the tab list is read once a second. */
    fun area(): String? {
        val now = System.currentTimeMillis()
        if (now - areaAt > 1000L) {
            areaAt = now
            val lines = tabLines()
            area = lines.firstNotNullOfOrNull { areaRegex.matchEntire(it.trim())?.groupValues?.get(1) }
            // the widget can be cut short (a full tab column): slots it doesn't list keep their menu reading
            readForges(lines)?.let { setForges(withHidden(it)) }
        }
        return area
    }

    /** The tab list's lines, top to bottom, as the game draws them. */
    private fun tabLines(): List<String> {
        if (Minecraft.getInstance().player == null) return emptyList()
        val tab = Minecraft.getInstance().gui.hud.tabList as cz.kloron.addons.mixin.PlayerTabOverlayAccessor
        return tab.`kloron$playerInfos`().map { it.tabListDisplayName?.string?.stripFormatting() ?: "" }
    }

    // ---- forge ----------------------------------------------------------------------------
    /** A forge slot: "1) Refined Mithril" and when it is done (null = no timer: EMPTY, LOCKED, Ready!). */
    /** [precision]: the smallest unit the time was given in ("30m" = a minute), not saved. */
    class ForgeSlot(val label: String, var endsAt: Long?, var told: Boolean = false, val precision: Long = 1000L)
    private var forgesLoaded = false
    var forges: List<ForgeSlot> = emptyList()
        get() { if (!forgesLoaded) loadForges(); return field }
        private set
    private val forgeFile = net.fabricmc.loader.api.FabricLoader.getInstance().configDir.resolve("kloronaddons/forge.json")

    /**
     * New forge state (from the menu or the tab widget). A slot already done when read was seen,
     * so it gets no message; one that still runs keeps whether it was announced.
     */
    private fun setForges(new: List<ForgeSlot>) {
        val now = System.currentTimeMillis()
        val old = forges
        for (f in new) {
            val end = f.endsAt ?: continue
            // the widget says "30m" for a whole minute, and Hypixel refreshes the tab list only every
            // few seconds: keep counting our own seconds while it roughly agrees
            old.firstOrNull { it.label == f.label && it.endsAt != null && kotlin.math.abs(it.endsAt!! - end) <= f.precision + 5_000L }?.let { f.endsAt = it.endsAt }
            val same = old.firstOrNull { it.label == f.label && it.endsAt != null && kotlin.math.abs(it.endsAt!! - end) < 120_000L }
            f.told = same?.told ?: (end <= now)
        }
        val changed = new.size != old.size || new.zip(old).any { (a, b) -> a.label != b.label || a.told != b.told || (a.endsAt ?: 0) / 60_000 != (b.endsAt ?: 0) / 60_000 }
        forges = new
        if (changed) saveForges()
    }

    private fun loadForges() {
        forgesLoaded = true
        try {
            if (!java.nio.file.Files.exists(forgeFile)) return
            val arr = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(forgeFile)).asJsonArray
            forges = arr.map { e -> val o = e.asJsonObject
                ForgeSlot(o["label"].asString, o["endsAt"]?.takeIf { !it.isJsonNull }?.asLong, o["told"]?.asBoolean ?: false) }
        } catch (ex: Exception) {
            cz.kloron.addons.KloronAddons.LOGGER.error("Could not read {}", forgeFile, ex)
        }
    }

    private fun saveForges() {
        val arr = com.google.gson.JsonArray()
        for (f in forges) arr.add(com.google.gson.JsonObject().apply { addProperty("label", f.label); addProperty("endsAt", f.endsAt); addProperty("told", f.told) })
        try { java.nio.file.Files.createDirectories(forgeFile.parent); java.nio.file.Files.writeString(forgeFile, arr.toString()) }
        catch (ex: Exception) { cz.kloron.addons.KloronAddons.LOGGER.error("Could not save {}", forgeFile, ex) }
    }

    private val forgeLoreTime = Regex("^Time (?:Remaining|Left): (.+)$")
    private var forgeMenuAt = 0L

    /**
     * While "The Forge" menu is open: every slot whose item shows a time left (or is ready to
     * claim) is a running forge slot, numbered in menu order. Starts counting the moment you
     * put something in, no tab widget needed.
     */
    private fun readForgeMenu(now: Long) {
        val screen = Minecraft.getInstance().gui.screen() as? net.minecraft.client.gui.screens.inventory.ContainerScreen ?: return
        if (screen.title.string.stripFormatting().trim() != "The Forge" || now - forgeMenuAt < 500L) return
        forgeMenuAt = now
        val menu = screen.menu
        val out = ArrayList<ForgeSlot>()
        for (i in 0 until (menu.rowCount * 9).coerceAtMost(menu.slots.size)) {
            val stack = menu.slots[i].item
            if (stack.isEmpty) continue
            val lore = stack.get(net.minecraft.core.component.DataComponents.LORE)?.lines()?.map { it.string.stripFormatting().trim() } ?: continue
            val name = stack.hoverName.string.stripFormatting().trim()
            val time = lore.firstNotNullOfOrNull { forgeLoreTime.matchEntire(it)?.groupValues?.get(1) }
            val label = "${out.size + 1}) $name"
            if (time != null) {
                val ms = durationMs(time)
                out += ForgeSlot(label, if (ms != null) now + ms else now, precision = precisionOf(time))
            } else if (lore.any { it.contains("Click to claim", true) || it.equals("Ready!", true) || it.startsWith("Ready to claim", true) }) out += ForgeSlot(label, now)
        }
        setForges(out)
    }

    private fun precisionOf(text: String) = when {
        Regex("\\d+\\s*s").containsMatchIn(text) -> 1000L
        Regex("\\d+\\s*m").containsMatchIn(text) -> 60_000L
        Regex("\\d+\\s*h").containsMatchIn(text) -> 3_600_000L
        else -> 86_400_000L
    }

    /** "1h 2m", "3d 4h", "20s"; "Ready!" or "Completed" = 0; null when it isn't a time. */
    private fun durationMs(text: String): Long? {
        val t = text.trim()
        if (t.startsWith("Ready", true) || t.startsWith("Complete", true)) return 0L
        val parts = Regex("(\\d+)\\s*([dhms])").findAll(t).toList()
        if (parts.isEmpty()) return null
        return parts.sumOf { m -> m.groupValues[1].toLong() * when (m.groupValues[2]) { "d" -> 86_400_000L; "h" -> 3_600_000L; "m" -> 60_000L; else -> 1000L } }
    }

    /** Chat message (and a ping) for each forge item that finished since it was last read. */
    private fun announceForges(now: Long) {
        var any = false
        for (f in forges) {
            val end = f.endsAt ?: continue
            if (f.told || end > now) continue
            f.told = true; any = true
            if (Config.miningForge.value && Config.miningForgeNotify.value)
                cz.kloron.addons.util.Msg.chat(Component.literal("Forge: ").withStyle(net.minecraft.ChatFormatting.GOLD)
                    .append(Component.literal(f.label.substringAfter(") ")).withStyle(net.minecraft.ChatFormatting.WHITE))
                    .append(Component.literal(" is done!").withStyle(net.minecraft.ChatFormatting.GREEN)))
        }
        if (any) { saveForges(); if (Config.miningForge.value && Config.miningForgeNotify.value) Slayer.playPing(1.2f) }
    }
    private val forgeHeader = Regex("^Forges?\\b.*:$")
    private fun slotNo(label: String) = label.substringBefore(")")
    /** The tab reading plus the slots it doesn't list, in slot order. */
    private fun withHidden(tab: List<ForgeSlot>): List<ForgeSlot> {
        val shown = tab.map { slotNo(it.label) }.toSet()
        return (tab + forges.filter { slotNo(it.label) !in shown }).sortedBy { slotNo(it.label).toIntOrNull() ?: 99 }
    }
    private val forgeTime = Regex("^(.*?):?\\s+((?:\\d+[dhms]\\s*)+)$")

    /** The lines under the "Forges:" widget header (indented, up to the next blank line), or null when it isn't shown. */
    fun readForges(lines: List<String>, now: Long = System.currentTimeMillis()): List<ForgeSlot>? {
        val i = lines.indexOfFirst { forgeHeader.matches(it.trim()) }
        if (i < 0) return null
        return lines.drop(i + 1).takeWhile { it.isNotBlank() && it.startsWith(" ") }.map { raw ->
            val line = raw.trim()
            if (line.endsWith(": Ready!")) return@map ForgeSlot(line.removeSuffix(": Ready!"), now)
            val m = forgeTime.matchEntire(line) ?: return@map ForgeSlot(line, null)
            ForgeSlot(m.groupValues[1].trim(), now + (durationMs(m.groupValues[2]) ?: 0L), precision = precisionOf(m.groupValues[2]))
        }
    }

    private fun countdown(ms: Long): String {
        val s = ms / 1000
        return when {
            s >= 86_400 -> "${s / 86_400}d ${s % 86_400 / 3600}h"
            s >= 3600 -> "${s / 3600}h ${s % 3600 / 60}m"
            s >= 60 -> "${s / 60}m ${s % 60}s"
            else -> "${s}s"
        }
    }

    private fun forgeRows(sample: Boolean): List<Slayer.Row> {
        val now = System.currentTimeMillis()
        val slots = if (sample) listOf(ForgeSlot("1) Refined Mithril", now + 5_400_000L), ForgeSlot("2) Fuel Tank", now), ForgeSlot("3) EMPTY", null)) else forges
        val out = ArrayList<Slayer.Row>()
        out += Slayer.Row.Title("Forge", 0xFFFF5555.toInt())
        for (f in slots) {
            val end = f.endsAt
            out += if (end == null) Slayer.Row.Note(f.label, 0xFF9CA3AF.toInt())
            else if (end <= now) Slayer.Row.Stat(f.label, "READY", Access.goodColor())
            else Slayer.Row.Stat(f.label, countdown(end - now), 0xFFFFAA00.toInt())
        }
        return out
    }

    val inMines get() = Hypixel.inSkyblock && area() in miningAreas

    /** Self-check of the widget parser (dev runs). */
    fun checkForgeParser() {
        val now = 1_000_000L
        val f = readForges(listOf("Area: Dwarven Mines", "Forges:", " 1) Refined Mithril: 1h 2m", " 2) EMPTY", " 3) Fuel Tank: Ready!", "", "Pet:"), now)!!
        check(f.size == 3 && f[0].label == "1) Refined Mithril" && f[0].endsAt == now + 3_720_000L && f[1].endsAt == null && f[2].label == "3) Fuel Tank" && f[2].endsAt == now) { "forge parser" }
        check(readForges(listOf("Area: Hub", "Pet:")) == null)
        // a minute-precise widget read again 5 s later keeps the running countdown
        forges = listOf(ForgeSlot("1) Refined Umber", now + 1_795_000L)); forgesLoaded = true
        setForges(readForges(listOf("Forges:", " 1) Refined Umber: 30m"), now)!!)
        check(forges[0].endsAt == now + 1_795_000L) { "forge keeps seconds" }
        // a seconds-precise widget a few seconds behind keeps the countdown too
        setForges(readForges(listOf("Forges:", " 1) Refined Umber: 29m 58s"), now)!!)
        check(forges[0].endsAt == now + 1_795_000L) { "forge ignores a stale tab" }
        // a tab widget that lists fewer slots than the menu read keeps the rest
        forges = listOf(ForgeSlot("1) Refined Umber", now + 60_000L), ForgeSlot("2) Refined Tungsten", now + 90_000L))
        setForges(withHidden(readForges(listOf("Forges:", " 1) Refined Umber: 1m"), now)!!))
        check(forges.map { it.label } == listOf("1) Refined Umber", "2) Refined Tungsten")) { "forge keeps slots the tab cuts off" }
        forges = emptyList()
    }

    // ---- pickaxe ability ------------------------------------------------------------------
    /**
     * Base cooldowns, used only until the real one is known. The real one (Heart of the Mountain
     * perks, Sky Mall, Blue Cheese and so on lower it) is learned from Hypixel: the time from
     * "You used your ..." to "... is now available!", or what "on cooldown for 106s" says is left.
     */
    private val cooldowns = mapOf(
        "Mining Speed Boost" to 120, "Pickobulus" to 60, "Maniac Miner" to 59, "Gemstone Infusion" to 140,
        "Vein Seeker" to 60, "Hazardous Miner" to 140, "Anomalous Desire" to 120, "Sheer Force" to 120,
    )
    private val usedRegex = Regex("^You used your (.+?) Pickaxe Ability!$", RegexOption.IGNORE_CASE)
    private val availableRegex = Regex("^(.+?) is now available!$")
    private val cooldownRegex = Regex("^Your Pickaxe ability is on cooldown for ([\\d.]+)s\\.?$", RegexOption.IGNORE_CASE)
    private val loreCooldown = Regex("^Cooldown: ([\\d.]+)s$")
    /** Learned cooldowns in seconds by ability (saved with the mining profit). */
    private val learned = HashMap<String, Int>()
    private var usedAt = 0L

    /** The cooldown for [name]: learned, else from the held pickaxe or drill's description, else the base one. */
    private fun cooldownOf(name: String): Long {
        total // loads what was learned before
        learned[name]?.let { return it * 1000L }
        val lore = Minecraft.getInstance().player?.mainHandItem?.get(net.minecraft.core.component.DataComponents.LORE)?.lines()?.map { it.string.stripFormatting().trim() }
        lore?.firstNotNullOfOrNull { loreCooldown.matchEntire(it)?.groupValues?.get(1)?.toDoubleOrNull() }?.let { return (it * 1000).toLong() }
        return (cooldowns[name] ?: 120) * 1000L
    }

    private val toolName = Regex("\\b(Drill|Pickaxe|Gauntlet|Pickonimbus)\\b")

    /**
     * Right-click with a pickaxe or drill in the mines while the ability is ready: that uses it.
     * Hypixel doesn't always say so in chat; if it was on cooldown after all, its "on cooldown
     * for ..." message sets the right time.
     */
    fun onRightClick(stack: net.minecraft.world.item.ItemStack) {
        if (!Config.miningAbility.value || !inMines || stack.isEmpty) return
        val now = System.currentTimeMillis()
        if (readyAt > now) return
        val lore = stack.get(net.minecraft.core.component.DataComponents.LORE)?.lines()?.map { it.string.stripFormatting() } ?: emptyList()
        if (!toolName.containsMatchIn(stack.hoverName.string.stripFormatting()) && lore.none { it.contains("Pickaxe Ability", true) }) return
        total // loads what was learned before
        val name = ability ?: learned.keys.firstOrNull() ?: "Mining Speed Boost"
        ability = name
        usedAt = now
        readyAt = now + cooldownOf(name)
    }

    private fun learn(ms: Long) {
        val name = ability ?: return
        val s = ((ms + 500) / 1000).toInt()
        if (s in 5..600 && learned[name] != s) { learned[name] = s; total; dirty = true }
    }

    var ability: String? = null
        private set
    /** When the ability is ready again; 0 = ready now. */
    private var readyAt = 0L

    private fun ready() {
        if (readyAt == 0L) return
        readyAt = 0L
        if (Config.miningAbility.value && Config.miningAbilityAlert.value && inMines)
            Slayer.showAlert("${ability ?: "Pickaxe ability"} ready!".uppercase(), 0xFF55FF55.toInt(), sound = false).also { Slayer.playPing(1.5f) }
    }

    // ---- mining profit --------------------------------------------------------------------
    /** This session, and the total of every game with the mod (saved). */
    val session = SlayerProfit.Data()
    val total: SlayerProfit.Data by lazy { loadTotal() }
    val shown get() = if (Config.miningProfitView.value == 1) total else session
    /** Paused: nothing is counted (Pause under the panel in your inventory). */
    var paused = false
    private var lastGain = 0L
    private var lastTick = 0L
    private var dirty = false
    private var lastSave = 0L
    private val profitFile = net.fabricmc.loader.api.FabricLoader.getInstance().configDir.resolve("kloronaddons/mining_profit.json")

    fun reset() {
        session.items.clear(); session.activeMs = 0L; lastGain = 0L
        cz.kloron.addons.util.Msg.chat("Mining session reset.")
    }

    fun togglePause() {
        paused = !paused
        cz.kloron.addons.util.Msg.chat(if (paused) "Mining profit paused." else "Mining profit continues.")
    }

    private var resetAskedAt = 0L
    /** Needs the command twice within 10 seconds: the total can't be brought back. */
    fun resetTotal() {
        val now = System.currentTimeMillis()
        if (now - resetAskedAt > 10_000L) {
            resetAskedAt = now
            return cz.kloron.addons.util.Msg.chat("This deletes your total mining profit for good. Run /ka mining resettotal again within 10 seconds to confirm.", net.minecraft.ChatFormatting.YELLOW)
        }
        resetAskedAt = 0L
        total.items.clear(); total.activeMs = 0L
        saveTotal()
        cz.kloron.addons.util.Msg.chat("Total mining profit reset.")
    }

    fun removeDrop(name: String) {
        session.items.remove(name); total.items.remove(name)
        saveTotal()
        cz.kloron.addons.util.Msg.chat("Removed $name from the mining profit tracker.")
    }

    /** Like [SlayerProfit.setDrop]: editing the session moves the total by the same amount. */
    fun setDrop(name: String, amount: Int) {
        val d = shown
        val delta = amount - (d.items[name] ?: 0)
        for (t in if (d === session) listOf(session, total) else listOf(total)) {
            val v = ((t.items[name] ?: 0) + delta).coerceAtLeast(0)
            if (v == 0) t.items.remove(name) else t.items[name] = v
        }
        saveTotal()
        cz.kloron.addons.util.Msg.chat("$name set to $amount in the mining profit tracker (${if (d === session) "session" else "total"}).")
    }

    fun saveNow() { if (dirty) saveTotal() }

    private fun loadTotal(): SlayerProfit.Data {
        val d = SlayerProfit.Data()
        try {
            if (java.nio.file.Files.exists(profitFile)) {
                val o = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(profitFile)).asJsonObject
                o.getAsJsonObject("items")?.entrySet()?.forEach { (k, v) -> d.items[k] = v.asInt }
                d.activeMs = o.get("activeMs")?.asLong ?: 0L
                o.getAsJsonObject("abilityCooldowns")?.entrySet()?.forEach { (k, v) -> learned[k] = v.asInt }
            }
        } catch (e: Exception) {
            cz.kloron.addons.KloronAddons.LOGGER.warn("Could not read mining profit: {}", e.toString())
        }
        return d
    }

    private fun saveTotal() {
        lastSave = System.currentTimeMillis(); dirty = false
        try {
            val o = com.google.gson.JsonObject()
            o.add("items", com.google.gson.JsonObject().apply { total.items.toSortedMap().forEach { (k, v) -> addProperty(k, v) } })
            o.addProperty("activeMs", total.activeMs)
            o.add("abilityCooldowns", com.google.gson.JsonObject().apply { learned.toSortedMap().forEach { (k, v) -> addProperty(k, v) } })
            java.nio.file.Files.createDirectories(profitFile.parent)
            val tmp = profitFile.resolveSibling("mining_profit.json.tmp")
            java.nio.file.Files.writeString(tmp, o.toString())
            java.nio.file.Files.move(tmp, profitFile, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) {
            cz.kloron.addons.KloronAddons.LOGGER.warn("Could not save mining profit: {}", e.toString())
        }
    }

    fun onChat(message: Component) {
        val text = message.string.stripFormatting().trim()
        val now = System.currentTimeMillis()
        usedRegex.matchEntire(text)?.let { m ->
            ability = m.groupValues[1]
            usedAt = now
            readyAt = now + cooldownOf(m.groupValues[1])
            return
        }
        cooldownRegex.matchEntire(text)?.let { m ->
            val left = (m.groupValues[1].toDouble() * 1000).toLong()
            readyAt = now + left
            if (usedAt > 0) learn(now - usedAt + left)
            return
        }
        availableRegex.matchEntire(text)?.let { m ->
            val name = m.groupValues[1]
            if (name == ability || name in cooldowns || name in learned) {
                ability = name
                if (usedAt > 0) learn(now - usedAt)
                usedAt = 0L
                ready()
            }
            return
        }
        if (text.startsWith("[Sacks] +") && inMines && !paused && !SlayerProfit.recentlyTrading()) {
            for (c in message.toFlatList()) {
                val hover = c.style.hoverEvent as? HoverEvent.ShowText ?: continue
                for (line in hover.value().string.stripFormatting().lines()) {
                    val m = SlayerProfit.sackRegex.matchEntire(line) ?: continue
                    val name = Prices.clean(m.groupValues[2])
                    val n = m.groupValues[1].replace(",", "").toInt()
                    session.items[name] = (session.items[name] ?: 0) + n
                    total.items[name] = (total.items[name] ?: 0) + n
                    dirty = true
                    SlayerProfit.learnColor(hover.value(), name)
                    lastGain = System.currentTimeMillis()
                    Prices.ensure()
                }
                break
            }
        }
    }

    private var checked = false
    fun tick() {
        val now = System.currentTimeMillis()
        // development runs: test the forge widget reading once
        if (!checked && System.getProperty("kloron.dev") == "true") { checked = true; checkForgeParser(); cz.kloron.addons.ui.Texts.checkShort(); cz.kloron.addons.KloronAddons.LOGGER.info("Forge parser and short numbers self-check passed") }
        if (Hypixel.inSkyblock) { area(); readForgeMenu(now); announceForges(now) }
        if (readyAt != 0L && now >= readyAt) ready()
        // mining time: in the mines and something came in during the last minute
        if (lastTick > 0 && !paused && inMines && lastGain > 0 && now - lastGain < 60_000L) {
            val dt = (now - lastTick).coerceAtMost(1000L)
            session.activeMs += dt; total.activeMs += dt; dirty = true
        }
        lastTick = now
        if (dirty && now - lastSave > 30_000L) saveTotal()
    }

    // ---- panels ---------------------------------------------------------------------------
    private fun mmss(ms: Long): String { val s = (ms + 999) / 1000; return if (s >= 3600) "${s / 3600}h ${s % 3600 / 60}m" else if (s >= 60) "${s / 60}:${"%02d".format(s % 60)}" else "${s}s" }

    private fun abilityRows(sample: Boolean): List<Slayer.Row> {
        val name = if (sample) "Mining Speed Boost" else ability
        val out = ArrayList<Slayer.Row>()
        out += Slayer.Row.Title("Pickaxe ability", 0xFFFFAA00.toInt())
        if (name == null && readyAt == 0L) out += Slayer.Row.Note("Use it once to start the timer", 0xFF9CA3AF.toInt())
        else {
            val left = if (sample) 0L else (readyAt - System.currentTimeMillis()).coerceAtLeast(0)
            out += Slayer.Row.Stat(name ?: "Cooldown", if (left == 0L) "READY" else mmss(left), if (left == 0L) Access.goodColor() else 0xFFFFAA00.toInt())
        }
        return out
    }

    fun profitRows(sample: Boolean = false, d: SlayerProfit.Data = shown): List<Slayer.Row> {
        val tally = if (sample) mapOf("Mithril" to 2304, "Titanium" to 41, "Fine Ruby Gemstone" to 12) else d.items
        val ms = if (sample) 1_800_000L else d.activeMs
        val out = ArrayList<Slayer.Row>()
        out += Slayer.Row.Title("Mining profit - " + (if (!sample && d === total) "Total" else "Session") + (if (!sample && paused) " (paused)" else ""), 0xFF55FFFF.toInt())
        if (tally.isEmpty()) { out += Slayer.Row.Note("Nothing mined yet", 0xFF9CA3AF.toInt()); return out }
        fun signed(v: Double) = (if (v >= 0) "+" else "-") + DoubleOrNothing.coins(kotlin.math.abs(v))
        val lines = tally.map { (n, c) -> Triple(n, c, (Prices.of(n) ?: 0.0) * c) }.sortedByDescending { it.third }
        val max = Config.miningProfitDrops.value
        for ((n, c, v) in lines.take(max)) out += Slayer.Row.Item("${"%,d".format(c)}x", n, SlayerProfit.colorOf(n), signed(v), Access.goodColor())
        if (lines.size > max && max > 0) out += Slayer.Row.Item("", "${lines.size - max} more", 0xFF9CA3AF.toInt(), signed(lines.drop(max).sumOf { it.third }), Access.goodColor())
        val profit = lines.sumOf { it.third }
        out += Slayer.Row.Stat("Mining time", mmss(ms), 0xFF9CA3AF.toInt())
        if (ms > 36_000L) out += Slayer.Row.Stat("Profit per hour", signed(profit / (ms / 3_600_000.0)), Access.goodColor())
        out += Slayer.Row.Stat("Profit", signed(profit), Access.goodColor())
        return out
    }

    /** The mining panels to draw now (or examples for the HUD editor). */
    fun pieces(sample: Boolean): List<SlayerHud.Piece> {
        val out = ArrayList<SlayerHud.Piece>()
        val mines = sample || inMines
        if (mines && (sample || Config.miningAbility.value)) out += SlayerHud.panel(abilityRows(sample), HudLayout.pickaxe)
        if (mines && (sample || Config.miningProfit.value)) {
            var rows = profitRows(sample)
            // in your inventory as tall as the longer of session and total: the buttons under it stay put
            if (!sample && Minecraft.getInstance().gui.screen() is net.minecraft.client.gui.screens.inventory.InventoryScreen) {
                val other = profitRows(d = if (shown === total) session else total)
                if (other.size > rows.size) rows = rows + List(other.size - rows.size) { Slayer.Row.Note("", 0) }
            }
            out += SlayerHud.panel(rows, HudLayout.miningProfit)
        }
        if (sample || (Config.miningForge.value && Hypixel.inSkyblock && forges.isNotEmpty())) out += SlayerHud.panel(forgeRows(sample), HudLayout.forge)
        return out
    }
}

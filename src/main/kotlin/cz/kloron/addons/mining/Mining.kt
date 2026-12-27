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
 * Mining: the pickaxe ability's cooldown and the forge. Both only read
 * Hypixel's chat, the tab list and The Forge menu; nothing is clicked or used for you.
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
            // Hypixel updates the tab list seconds late: right after The Forge menu it would still show a
            // slot you just filled as EMPTY, and then restart it from the widget's rounded time
            if (now - forgeMenuAt > 15_000L) readForges(lines)?.let { setForges(withHidden(it)) }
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
     * [fromMenu]: The Forge menu's own lore, live to the second, so a seconds-precise time from it wins.
     */
    private fun setForges(new: List<ForgeSlot>, fromMenu: Boolean = false) {
        val now = System.currentTimeMillis()
        val old = forges
        for (f in new) {
            val end = f.endsAt ?: continue
            // the widget says "30m" for a whole minute, and Hypixel refreshes the tab list only every
            // few seconds: keep counting our own seconds while it roughly agrees
            if (!(fromMenu && f.precision <= 1000L)) old.firstOrNull { it.label == f.label && it.endsAt != null && kotlin.math.abs(it.endsAt!! - end) <= f.precision + 5_000L }?.let { f.endsAt = it.endsAt }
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
        setForges(out, fromMenu = true)
    }

    private fun precisionOf(text: String) = when {
        Regex("\\d+\\s*s").containsMatchIn(text) -> 1000L
        Regex("\\d+\\s*m").containsMatchIn(text) -> 60_000L
        Regex("\\d+\\s*h").containsMatchIn(text) -> 3_600_000L
        else -> 86_400_000L
    }

    /** "1h 2m", "3d 4h", "20s"; "Ready!" or "Completed" = 0; null when it isn't a time. */
    fun durationMs(text: String): Long? {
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
    /** Mobs hit with a Gemstone Gauntlet in hand, and when; each one that dies takes 1 s off every running forge slot. */
    private val gauntletHits = HashMap<net.minecraft.world.entity.LivingEntity, Long>()

    fun onAttack(entity: net.minecraft.world.entity.LivingEntity) {
        val held = Minecraft.getInstance().player?.mainHandItem ?: return
        if ("Gemstone Gauntlet" in held.hoverName.string.stripFormatting()) gauntletHits[entity] = System.currentTimeMillis()
    }

    private fun gauntletKills(now: Long) {
        if (gauntletHits.isEmpty()) return
        val it = gauntletHits.entries.iterator()
        var kills = 0
        while (it.hasNext()) {
            val (e, at) = it.next()
            if (e.isDeadOrDying) { kills++; it.remove() }
            else if (e.isRemoved || now - at > 10_000L) it.remove()
        }
        if (kills == 0) return
        for (f in forges) { val end = f.endsAt ?: continue; if (end > now) f.endsAt = (end - kills * 1000L).coerceAtLeast(now) }
        saveForges()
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

    fun countdown(ms: Long): String {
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
        // the menu's seconds-precise time corrects a countdown a few seconds off
        setForges(listOf(ForgeSlot("1) Refined Umber", now + 1_798_000L)), fromMenu = true)
        check(forges[0].endsAt == now + 1_798_000L) { "forge menu wins" }
        check(flaskTime("Fiesta Flask 42:17") == 2_537_000L && flaskTime("Fiesta Flask: 59m 43s") == 3_583_000L && flaskTime("Fiesta Flask 1:00:00") == 3_600_000L && flaskTime("Haste III 0:46") == null &&
            flaskTime("Fiesta Flask I 59m") == 3_540_000L && flaskStep("Fiesta Flask I 59m") == 60_000L && flaskStep("Fiesta Flask 42:17") == 1000L && flaskStep("Gabagoey Mixin I 28h") == 3_600_000L) { "fiesta flask" }
        check(cz.kloron.addons.ui.Ragnarock.castingRegex.containsMatchIn("5,821/5,446  861  CASTING") && !cz.kloron.addons.ui.Ragnarock.castingRegex.containsMatchIn("861  CASTING IN 1s")) { "ragnarock" }
        val buffs = cz.kloron.addons.util.BuffWarnings.effects(listOf("Active Effects", "You have a God Potion active! 23 hours", "You have 4 non-god effects.", "Use \"/effects\" to see them!", "Gabagoey Mixin I 28h", "Fiesta Flask 42:17", "", "Cookie Buff", "4 days, 1 hour"))
        check(buffs == listOf("God Potion" to 82_800_000L, "Gabagoey Mixin I" to 100_800_000L, "Fiesta Flask" to 2_537_000L, "Cookie Buff" to 349_200_000L)) { "buffs $buffs" }
        val shardItem = net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.PAPER).apply {
            set(net.minecraft.core.component.DataComponents.LORE, net.minecraft.world.item.component.ItemLore(listOf(net.minecraft.network.chat.Component.literal("Enabled: Yes"), net.minecraft.network.chat.Component.literal("Source: Drowned Shard (R18)"))))
        }
        check(cz.kloron.addons.inventory.AttributeBazaar.shardOf(shardItem) == "Drowned Shard") { "attribute shard" }
        // a tab widget that lists fewer slots than the menu read keeps the rest
        // the pickaxe ability: entering a mineshaft makes it ready and teaches no cooldown
        loadLearned(); val before = HashMap(learned)
        onChat(Component.literal("You used your Mining Speed Boost Pickaxe Ability!"))
        check(readyAt > System.currentTimeMillis()) { "pickaxe used" }
        onChat(Component.literal("-----\n[MVP+] ${Minecraft.getInstance().user.name} entered Glacite Mineshafts!\n-----"))
        onChat(Component.literal("Mining Speed Boost is now available!"))
        check(readyAt == 0L && learned == before) { "mineshaft resets the pickaxe ability" }
        // a late "now available" doesn't stretch the learned cooldown
        onChat(Component.literal("You used your Mining Speed Boost Pickaxe Ability!")); readyAt = System.currentTimeMillis() - 1
        tick(); onChat(Component.literal("Mining Speed Boost is now available!"))
        check(learned == before) { "late available teaches nothing" }
        ability = null; dirty = false
        // a kill with a Gemstone Gauntlet takes a second off running forge slots
        forges = listOf(ForgeSlot("1) Refined Umber", System.currentTimeMillis() + 60_000L), ForgeSlot("2) EMPTY", null))
        val end0 = forges[0].endsAt!!
        val zombie = net.minecraft.world.entity.monster.zombie.Zombie(net.minecraft.world.entity.EntityTypes.ZOMBIE, Minecraft.getInstance().level!!).apply { setId(-4242) }
        gauntletHits[zombie] = System.currentTimeMillis(); zombie.setHealth(0f)
        gauntletKills(System.currentTimeMillis())
        check(forges[0].endsAt == end0 - 1000L && forges[1].endsAt == null) { "gauntlet kill" }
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
        loadLearned()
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
        loadLearned()
        val name = ability ?: learned.keys.firstOrNull() ?: "Mining Speed Boost"
        ability = name
        // only a guess: no usedAt, so a wrong guess can't teach a wrong cooldown
        readyAt = now + cooldownOf(name)
    }

    private fun learn(ms: Long) {
        val name = ability ?: return
        val s = ((ms + 500) / 1000).toInt()
        if (s in 5..600 && learned[name] != s) { learned[name] = s; dirty = true }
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

    /** Learned cooldowns are kept in pickaxe.json (older versions saved them in mining_profit.json). */
    private val learnedFile = net.fabricmc.loader.api.FabricLoader.getInstance().configDir.resolve("kloronaddons/pickaxe.json")
    private var learnedLoaded = false
    private var dirty = false
    private var lastSave = 0L

    private fun loadLearned() {
        if (learnedLoaded) return
        learnedLoaded = true
        val file = learnedFile.takeIf { java.nio.file.Files.exists(it) } ?: learnedFile.resolveSibling("mining_profit.json")
        try {
            if (!java.nio.file.Files.exists(file)) return
            com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(file)).asJsonObject
                .getAsJsonObject("abilityCooldowns")?.entrySet()?.forEach { (k, v) -> learned[k] = v.asInt }
        } catch (e: Exception) {
            cz.kloron.addons.KloronAddons.LOGGER.warn("Could not read pickaxe cooldowns: {}", e.toString())
        }
    }

    private fun saveLearned() {
        lastSave = System.currentTimeMillis(); dirty = false
        try {
            val o = com.google.gson.JsonObject()
            o.add("abilityCooldowns", com.google.gson.JsonObject().apply { learned.toSortedMap().forEach { (k, v) -> addProperty(k, v) } })
            java.nio.file.Files.createDirectories(learnedFile.parent)
            java.nio.file.Files.writeString(learnedFile, o.toString())
        } catch (e: Exception) {
            cz.kloron.addons.KloronAddons.LOGGER.warn("Could not save pickaxe cooldowns: {}", e.toString())
        }
    }

    fun saveNow() { if (dirty) saveLearned() }

    fun onChat(message: Component) {
        val text = message.string.stripFormatting().trim()
        val now = System.currentTimeMillis()
        usedRegex.matchEntire(text)?.let { m ->
            ability = m.groupValues[1]
            // a mineshaft's Mayhem perk shortens the cooldown: don't learn from uses down there
            usedAt = if (area() == "Mineshaft") 0L else now
            readyAt = now + cooldownOf(m.groupValues[1])
            return
        }
        cooldownRegex.matchEntire(text)?.let { m ->
            val left = (m.groupValues[1].toDouble() * 1000).toLong()
            readyAt = now + left
            if (usedAt > 0) learn(now - usedAt + left)
            return
        }
        // entering a mineshaft resets the pickaxe ability
        if (text.contains(Minecraft.getInstance().user.name + " entered Glacite Mineshafts!")) {
            usedAt = 0L
            ready()
            return
        }
        availableRegex.matchEntire(text)?.let { m ->
            val name = m.groupValues[1]
            if (name == ability || name in cooldowns || name in learned) {
                ability = name
                // the message can come ~10 s late: only an early one (a shorter cooldown) teaches anything
                if (usedAt > 0 && now < readyAt) learn(now - usedAt)
                usedAt = 0L
                ready()
            }
            return
        }
    }

    private var checked = false
    fun tick() {
        val now = System.currentTimeMillis()
        // development runs: test the forge widget reading once
        if (!checked && System.getProperty("kloron.dev") == "true" && Minecraft.getInstance().level != null) { checked = true; val sessions = Config.sessions.value; Config.sessions.set(false); checkForgeParser(); cz.kloron.addons.util.SkyBlockEvents.check(); cz.kloron.addons.guide.Guides.check(); cz.kloron.addons.slayer.RngMeter.check(); cz.kloron.addons.guide.DyeRotation.check(); cz.kloron.addons.dungeon.Dungeons.check(); cz.kloron.addons.drops.DropLog.check(); MiningProfit.check(); cz.kloron.addons.session.Sessions.check(); cz.kloron.addons.session.Goal.check(); cz.kloron.addons.replay.Replay.check(); cz.kloron.addons.ui.ChatTabs.check(); cz.kloron.addons.ui.DyeDrop.check(); cz.kloron.addons.ui.Pray.check(); cz.kloron.addons.ui.Texts.checkShort(); check(cz.kloron.addons.ui.ItemExtras.abbreviate("Sharpness") == "Sh" && cz.kloron.addons.ui.ItemExtras.abbreviate("Ultimate Wise") == "UW" && cz.kloron.addons.ui.ItemExtras.abbreviate("Turbo-Cane") == "TC") { "book names" }; Config.sessions.set(sessions); cz.kloron.addons.KloronAddons.LOGGER.info("Forge parser and short numbers self-check passed") }
        if (Hypixel.inSkyblock) { area(); readForgeMenu(now); gauntletKills(now); announceForges(now) }
        if (readyAt != 0L && now >= readyAt) ready()
        if (dirty && now - lastSave > 30_000L) saveLearned()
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

    // ---- Fiesta Flask ----------------------------------------------------------------------
    // what the tab list's footer says is left, when that was read, and since when it hasn't moved
    private var flaskLeft = -1L
    private var flaskReadAt = 0L
    private var flaskSameSince = 0L
    private var flaskCheckAt = 0L
    private var flaskStep = 1000L

    /** The smallest unit the footer shows ("28h" -> an hour, "59m" -> a minute, "42:17" -> a second): how long one value can stay. */
    fun flaskStep(line: String): Long = when {
        Regex("\\d:\\d|\\d+\\s*s\\b").containsMatchIn(line) -> 1000L
        Regex("\\d+\\s*m\\b").containsMatchIn(line) -> 60_000L
        Regex("\\d+\\s*h\\b").containsMatchIn(line) -> 3_600_000L
        else -> 86_400_000L
    }

    /** "Fiesta Flask 42:17", "Fiesta Flask: 59m 43s": the time left in ms, or null when the line has none. */
    fun flaskTime(line: String): Long? {
        val i = line.indexOf("Fiesta Flask", ignoreCase = true)
        if (i < 0) return null
        val rest = line.substring(i + 12)
        Regex("(?:(\\d+):)?(\\d+):(\\d{2})").find(rest)?.let { m ->
            val (h, mm, ss) = m.destructured
            return ((h.toLongOrNull() ?: 0L) * 3600 + mm.toLong() * 60 + ss.toLong()) * 1000L
        }
        return durationMs(rest)
    }

    /** Reads the tab list's footer once a second. */
    private fun readFlask(now: Long) {
        if (now - flaskCheckAt < 1000L) return
        flaskCheckAt = now
        val tab = Minecraft.getInstance().gui.hud.tabList as cz.kloron.addons.mixin.PlayerTabOverlayAccessor
        val line = tab.`kloron$footer`()?.string?.stripFormatting()?.lines()?.firstOrNull { flaskTime(it) != null }
        val left = line?.let { flaskTime(it) }
        if (left == null) { flaskLeft = -1L; return }
        flaskStep = flaskStep(line)
        if (left != flaskLeft) { flaskLeft = left; flaskSameSince = now }
        flaskReadAt = now
    }

    private fun fiestaRows(sample: Boolean): List<Slayer.Row> {
        val now = System.currentTimeMillis()
        // Hypixel pauses it outside a Mining Fiesta: the footer then keeps one value longer than its unit lasts
        val paused = !sample && now - flaskSameSince > flaskStep + 5_000L
        val left = if (sample) 2_537_000L else if (paused) flaskLeft else (flaskLeft - (now - flaskSameSince)).coerceAtLeast(maxOf(0L, flaskLeft - flaskStep))
        return listOf(Slayer.Row.Title("Fiesta Flask", 0xFFFFAA00.toInt()),
            Slayer.Row.Stat(if (paused) "Left (paused)" else "Left", countdown(left), if (paused) 0xFF9CA3AF.toInt() else 0xFFFFAA00.toInt()))
    }

    /** The mining panels to draw now (or examples for the HUD editor). */
    fun pieces(sample: Boolean): List<SlayerHud.Piece> {
        val out = ArrayList<SlayerHud.Piece>()
        val mines = sample || inMines
        if (mines && (sample || Config.miningAbility.value)) out += SlayerHud.panel(abilityRows(sample), HudLayout.pickaxe)
        if (sample || (Config.miningForge.value && Hypixel.inSkyblock && forges.isNotEmpty())) out += SlayerHud.panel(forgeRows(sample), HudLayout.forge)
        if (!sample && Config.miningFiesta.value && Hypixel.inSkyblock) readFlask(System.currentTimeMillis())
        if (sample || (Config.miningFiesta.value && Hypixel.inSkyblock && flaskLeft >= 0)) out += SlayerHud.panel(fiestaRows(sample), HudLayout.fiesta)
        return out
    }
}

package cz.kloron.addons.slayer

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import cz.kloron.addons.KloronAddons
import cz.kloron.addons.config.Config
import cz.kloron.addons.ui.Access
import cz.kloron.addons.util.Hypixel
import cz.kloron.addons.util.Hypixel.stripFormatting
import cz.kloron.addons.util.Msg
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.EntityTypes
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.scores.DisplaySlot
import net.minecraft.world.scores.PlayerTeam
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The player's slayer quest, read from the sidebar scoreboard ("Slayer Quest" / boss name /
 * progress) and Hypixel's own chat lines. Keeps times and statistics. Nothing is sent anywhere.
 */
object Slayer {
    enum class Type(val boss: String, val slayer: String) {
        ZOMBIE("Revenant Horror", "Zombie"), ATONED("Atoned Horror", "Zombie"),
        SPIDER("Tarantula Broodfather", "Spider"), CONJOINED("Conjoined Brood", "Spider"),
        WOLF("Sven Packmaster", "Wolf"), ENDERMAN("Voidgloom Seraph", "Enderman"),
        BLAZE("Inferno Demonlord", "Blaze"), VAMPIRE("Riftstalker Bloodfiend", "Vampire");

        companion object {
            fun of(name: String) = entries.firstOrNull { name.startsWith(it.boss) }
                ?: if (name.startsWith("Bloodfiend")) VAMPIRE else null
        }
    }

    /** Whether hitting [e] is slaying for the current quest (Rift mobs vary too much, so any mob counts there). */
    fun isQuestMob(e: net.minecraft.world.entity.Entity): Boolean = when (type) {
        Type.ZOMBIE, Type.ATONED -> e.type == EntityTypes.ZOMBIE || e.type == EntityTypes.ZOMBIE_VILLAGER
        Type.SPIDER, Type.CONJOINED -> e.type == EntityTypes.SPIDER || e.type == EntityTypes.CAVE_SPIDER
        Type.WOLF -> e.type == EntityTypes.WOLF
        Type.ENDERMAN -> e.type == EntityTypes.ENDERMAN
        Type.BLAZE -> e.type == EntityTypes.BLAZE
        Type.VAMPIRE -> true
        null -> false
    }

    enum class Phase { NONE, GRINDING, BOSS, SLAIN }

    var type: Type? = null
        private set
    var tier = 0
        private set
    var phase = Phase.NONE
        private set
    var progress: Pair<Double, Double>? = null
        private set

    private var questStart = 0L
    /** When a boss died or a new quest started: the sidebar can still say "Slay the boss!" for a few seconds after. */
    private var endedAt = 0L
    var bossSpawn = 0L
        private set

    /** "Blaze Slayer LVL 6 - Next LVL in 12,345 XP!" */
    var levelLine: String? = null
        private set

    // session (since the game started)
    private var sessionKills = 0
    // cocooned this session: your bosses, and mobs / minibosses ("CAUGHT! You cocooned a Smoldering Blaze!")
    private var cocoonBosses = 0
    private var cocoonMobs = 0
    private var sessionStart = 0L
    private var sessionKillMs = 0L

    // ---- big centre text (alerts) -------------------------------------------------------------
    var alert: String? = null
        private set
    var alertColor = 0xFFFFFFFF.toInt()
        private set
    var alertUntil = 0L
        private set

    fun showAlert(text: String, color: Int, ms: Long = 2500, sound: Boolean = true, pitch: Float = 1f) {
        alert = text; alertColor = color; alertUntil = System.currentTimeMillis() + ms
        if (sound && Config.slayerSounds.value) playPing(pitch)
    }

    fun playPing(pitch: Float = 1f) {
        Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), pitch, 1f))
    }

    /** "Inferno Demonlord IV" */
    val questName get() = type?.let { "${it.boss} ${romanOf(tier)}" }
    /** "Blaze IV", "Sven V": how players call it. */
    val sessionKey get() = type?.let { "${it.boss.substringBefore(' ').let { b -> when (it) { Type.BLAZE -> "Blaze"; Type.ATONED -> "Revenant"; Type.CONJOINED -> "Tarantula"; Type.VAMPIRE -> "Vampire"; else -> b } }} ${romanOf(tier)}" }
    /** Sessions follow your bosses without the slayer helper too: nothing is shown or played then. */
    val tracked get() = Config.slayers.value || Config.sessions.value
    val active get() = Config.slayers.value && Hypixel.inSkyblock && type != null

    /** Where each slayer's mobs live, by the area on the sidebar ("⏣ Graveyard"). */
    private val slayerAreas = listOf(
        Type.ZOMBIE to setOf("Graveyard", "Coal Mine", "Crypts"),
        Type.SPIDER to setOf("Spider's Den", "Arachne's Burrow", "Arachne's Sanctuary", "Spider Mound", "Grandma's House", "Archaeologist's Camp", "Gravel Mines", "Burning Desert"),
        Type.WOLF to setOf("Ruins", "Howling Cave", "Soul Cave", "Spirit Cave", "Restless Cave"),
        Type.ENDERMAN to setOf("The End", "Dragon's Nest", "Void Sepulture", "Zealot Bruiser Hideout", "Void Slate"),
        Type.BLAZE to setOf("Stronghold", "Smoldering Tomb", "The Wasteland"),
        Type.VAMPIRE to setOf("Stillgore Château", "Oubliette"),
    )

    /** The slayer whose mobs live where you are, also without a quest (null elsewhere). */
    fun areaType(): Type? {
        // the area line's icon differs ("⏣", "ф", or a pin from a resource pack that may be dropped): look at every line without it
        val lines = sidebarLines().map { l -> l.dropWhile { !it.isLetter() } }
        return slayerAreas.firstOrNull { (_, names) -> lines.any { l -> names.any { l.startsWith(it) } } }?.first
    }

    /** The profit panel shows during a quest and, without one, while you are where slayer mobs live (only shown: times start when you slay). */
    val profitShown get() = Config.slayers.value && Hypixel.inSkyblock && (type != null || areaType() != null)

    // ---- scoreboard -----------------------------------------------------------------------------
    private val roman = mapOf("I" to 1, "II" to 2, "III" to 3, "IV" to 4, "V" to 5)
    private val bossLine = Regex("^(Revenant Horror|Atoned Horror|Tarantula Broodfather|Conjoined Brood|Sven Packmaster|Voidgloom Seraph|Inferno Demonlord|Riftstalker Bloodfiend|Bloodfiend)(?:\\s+(V|IV|III|II|I))?$")
    private val progressLine = Regex("^\\(?([0-9,.]+k?)/([0-9,.]+k?)\\)?\\s.*")

    /** Sidebar lines, top to bottom, without formatting codes. */
    fun sidebarLines(): List<String> {
        val level = Minecraft.getInstance().level ?: return emptyList()
        val board = level.scoreboard
        val objective = board.getDisplayObjective(DisplaySlot.SIDEBAR) ?: return emptyList()
        return board.listPlayerScores(objective).filter { !it.isHidden }.sortedByDescending { it.value() }.map {
            PlayerTeam.formatNameForTeam(board.getPlayersTeam(it.owner()), it.ownerName()).string.stripFormatting()
                .filter { ch -> ch.code in 32..0xFFFF && !Character.isSurrogate(ch) }.trim()
        }
    }

    private fun number(s: String): Double {
        val k = s.endsWith("k")
        val v = s.removeSuffix("k").replace(",", "").toDoubleOrNull() ?: return 0.0
        return if (k) v * 1000 else v
    }

    private var tickCounter = 0

    // ---- pause when idle ---------------------------------------------------------------------------
    // Quest time, spawn time and the session (bosses per hour) stop counting once nothing has happened
    // for a while (no progress, no boss): going AFK or doing something else doesn't spoil the averages.
    private var lastActivity = 0L
    /** Idle time not counted since the quest started / since the game started. */
    private var questPaused = 0L
    private var sessionPaused = 0L
    private val idleMs get() = Config.slayerIdleSeconds.value * 1000L

    /** When you paused the session yourself ("Pause session"), else 0. */
    private var manualPauseAt = 0L
    val manuallyPaused get() = manualPauseAt > 0L

    /**
     * Slaying right now: a quest, on the island you last slayed on, with progress, a hit or a boss in the
     * last 30 s. Drops and sack items outside that (mining, farming with a quest still open) are no slayer profit.
     */
    val slayingNow get() = type != null && !away && System.currentTimeMillis() - lastActivity < 30_000L

    /** Since when the timers have stood still (paused by you, or idle past the limit), 0 while they run. */
    /** When the idle limit ran out, 0 while you are slaying. */
    private fun idleStart(now: Long) = if (idleMs > 0 && lastActivity > 0 && now - lastActivity > idleMs) lastActivity + idleMs else 0L

    private fun frozenSince(now: Long): Long {
        val idleStart = idleStart(now)
        return listOf(manualPauseAt, idleStart).filter { it > 0L }.minOrNull() ?: 0L
    }

    private fun frozenFor(now: Long) = frozenSince(now).let { if (it > 0L) now - it else 0L }

    /** Something happened (progress, a hit, a spawn, a kill, a new quest): timers run again and the stopped time is left out. */
    private fun activity(now: Long = System.currentTimeMillis()) {
        val frozen = frozenFor(now)
        questPaused += frozen; sessionPaused += frozen
        // the session and a quest read from the scoreboard start with your first slaying, not when you join
        if (sessionStart == 0L) { sessionStart = now; sessionPaused = 0L }
        if (questStart == 0L && type != null) { questStart = now; questPaused = 0L }
        lastActivity = now
        manualPauseAt = 0L
        away = false
    }

    /** Switched island since the last progress, hit or boss: the panel hides until you slay again. */
    private var away = false
    private var lastLevel: Any? = null

    /** Panel hidden (also in your inventory, with its buttons): idle or on another island. A pause you made keeps it shown, with Continue. */
    val panelHidden get() = away || (!manuallyPaused && idleStart(System.currentTimeMillis()) > 0L)


    private fun questElapsed(now: Long) = now - questStart - questPaused - frozenFor(now)
    private fun sessionElapsed(now: Long) = now - sessionStart - sessionPaused - frozenFor(now)

    /** "Pause session": quest, spawn and session times stop until you hit a slayer mob, progress moves or you click Continue. */
    fun pauseSession() {
        if (manuallyPaused) return
        // a boss fight is always slaying: the pause would end on the next tick
        if (phase == Phase.BOSS) { Msg.chat("A boss is up - the session can't pause during the fight.", ChatFormatting.GRAY); return }
        manualPauseAt = System.currentTimeMillis()
        Msg.chat("Slayer session paused. It goes on when you hit a slayer mob or click Continue.", ChatFormatting.GRAY)
    }

    fun togglePause() = if (manuallyPaused) continueSession() else pauseSession()

    fun continueSession() {
        if (!manuallyPaused) return
        activity()
        Msg.chat("Slayer session continues.", ChatFormatting.GRAY)
    }

    /** You hit a mob: during a quest that counts as slaying (and ends a pause). */
    fun onAttack(e: net.minecraft.world.entity.Entity) {
        if (!tracked || type == null || !isQuestMob(e)) return
        if (manuallyPaused) continueSession() else activity()
    }

    fun tick(mc: Minecraft) {
        if (!tracked || mc.player == null) { SlayerWorld.tick(mc); return }
        if (lastActivity == 0L) lastActivity = System.currentTimeMillis()
        if (mc.level !== lastLevel) { if (lastLevel != null) away = true; lastLevel = mc.level }
        if (++tickCounter % 5 == 0) readScoreboard()
        if (phase == Phase.BOSS) activity() // fighting the boss is never idle
        val now = System.currentTimeMillis()
        SlayerProfit.tick(type != null && sessionStart > 0 && frozenFor(now) == 0L && !away)
        SlayerWorld.tick(mc)
    }

    private fun readScoreboard() {
        val lines = sidebarLines()
        SlayerProfit.onSidebar(lines)
        val i = lines.indexOfFirst { it == "Slayer Quest" }
        if (i < 0 || i + 1 >= lines.size) {
            if (type != null) clear()
            return
        }
        val m = bossLine.matchEntire(lines[i + 1]) ?: return
        val newType = Type.of(m.groupValues[1]) ?: return
        val newTier = roman[m.groupValues[2]] ?: 1
        if (newType != type || newTier != tier) {
            type = newType; tier = newTier
        }
        val status = lines.getOrNull(i + 2).orEmpty()
        val now = System.currentTimeMillis()
        when {
            status == "Slay the boss!" -> {
                if (phase != Phase.BOSS && now - endedAt > STALE_MS) onBossSpawn()
            }
            // a sidebar that still says "Boss slain" just after a new spawn is the last boss's (it lags behind chat)
            status.startsWith("Boss slain") -> if (phase != Phase.BOSS) phase = Phase.SLAIN else if (now - bossSpawn > STALE_MS) onBossSlain()
            else -> progressLine.matchEntire(status)?.let {
                val now2 = number(it.groupValues[1]) to number(it.groupValues[2])
                if (progress != null && now2 != progress) activity(now)
                progress = now2
                // progress on the sidebar means no boss is up (the spawn can lag a few seconds behind chat)
                if (phase == Phase.NONE || phase == Phase.SLAIN || (phase == Phase.BOSS && now - bossSpawn > STALE_MS)) {
                    if (phase == Phase.BOSS) bossSpawn = 0L
                    phase = Phase.GRINDING
                }
            }
        }
    }

    private const val STALE_MS = 5000L

    // a kill was already counted (cocoon, "NICE!", healing line): the "QUEST COMPLETE" that follows is that boss's,
    // and after a cocoon it can come only when the next boss is already up
    private var completeOwed = false
    private var lateCompleteAt = 0L
    private var slainAt = 0L

    private fun onBossSpawn() {
        activity()
        phase = Phase.BOSS
        val now = System.currentTimeMillis()
        // the boss already seen in the world (the sidebar can lag): its kill timer started then
        bossSpawn = SlayerWorld.bossSeenAt.takeIf { now - it in 0L..3000L } ?: now
        SlayerProfit.onSpawn(type, tier)
        if (Config.slayers.value && Config.slayerSpawnAlert.value) showAlert("BOSS SPAWNED", Access.badColor(), pitch = 1.5f)
    }

    /**
     * Your boss's body showed up in the world. The sidebar says "Slay the boss!" during the spawn
     * animation, about a second before: the kill time starts now, like other mods count it.
     */
    fun onBossSeen(at: Long) {
        if (phase == Phase.BOSS && at > bossSpawn && at - bossSpawn < 5000L) bossSpawn = at
    }

    private fun clear() {
        type = null; tier = 0; phase = Phase.NONE; progress = null; questStart = 0L; bossSpawn = 0L
    }

    // ---- chat -----------------------------------------------------------------------------------
    /** Your boss is in the world while the quest still counts as grinding (after a cocoon the quest line comes late). */
    fun onBossVisible() {
        // after a cocoon the quest can still read as slain while its next boss hatches, 6-7 s after the kill. Anything seen sooner
        // is a mob under the dead boss's name tag: as a boss it would be charged for and get the dead one's loot
        if (phase != Phase.GRINDING && phase != Phase.SLAIN || SlayerWorld.bossSeenAt < slainAt + 3000L) return
        onBossSpawn()
        bossSpawn = SlayerWorld.bossSeenAt
    }

    private val spawnRegex = Regex("^SLAYER BOSS! The .+ spawned!$")
    private val levelRegex = Regex("^\\s*(Wolf|Zombie|Spider|Enderman|Blaze|Vampire) Slayer LVL ([0-9]) - (?:Next LVL in ([\\d,]+) XP!|LVL MAXED OUT!)\\s*$")

    fun onChat(raw: String) {
        if (!tracked) return
        val text = raw.stripFormatting().trim()
        when {
            // the quest line right after a late "QUEST COMPLETE" while the next boss is already up
            text == "SLAYER QUEST STARTED!" && phase == Phase.BOSS && (System.currentTimeMillis() - lateCompleteAt < 2000L || SlayerWorld.ownBoss?.isAlive == true) ->
                { SlayerProfit.onQuestStart(); SlayerProfit.onSpawn(type, tier) } // this quest's boss is already up: charge it
            text == "SLAYER QUEST STARTED!" -> {
                SlayerProfit.onQuestStart()
                activity()
                questStart = System.currentTimeMillis(); bossSpawn = 0L; phase = Phase.GRINDING; progress = null
                endedAt = questStart; questPaused = 0L
            }
            spawnRegex.matches(text) -> if (phase != Phase.BOSS) onBossSpawn()
            // the first of these marks the kill: the healing line and the cocoon come right when the boss dies,
            // "QUEST COMPLETE" can come a few seconds later (after the cocoon)
            text == "SLAYER QUEST COMPLETE!" -> when {
                completeOwed -> { completeOwed = false; if (phase == Phase.BOSS) lateCompleteAt = System.currentTimeMillis() }
                phase == Phase.BOSS -> onBossSlain()
                else -> phase = Phase.SLAIN
            }
            text.startsWith("CAUGHT! You cocooned ") -> cocoonMobs++
            text == "NICE! SLAYER BOSS SLAIN!" || text == "YOU COCOONED YOUR SLAYER BOSS" || text.startsWith("Your Slayer Kill gave you") ->
                { if (text == "YOU COCOONED YOUR SLAYER BOSS") cocoonBosses++; if (phase == Phase.BOSS) onBossSlain(); completeOwed = true }
            text == "SLAYER QUEST FAILED!" || text == "Your Slayer Quest has been cancelled!" -> {
                if (text == "SLAYER QUEST FAILED!" && Config.slayers.value && Config.slayerSpawnAlert.value) showAlert("QUEST FAILED", Access.badColor(), sound = false)
                clear()
            }
            text.startsWith("SLAYER MINI-BOSS") -> {
                if (Config.slayers.value && Config.slayerMinibossAlert.value) showAlert("MINIBOSS", 0xFFFFAA00.toInt(), 1500, pitch = 1.2f)
            }
            else -> levelRegex.matchEntire(text)?.let { levelLine = text }
        }
    }

    private fun onBossSlain() {
        // the next boss is paid for again, also when Hypixel starts the next quest without a "QUEST STARTED" line
        SlayerProfit.onQuestStart()
        val now = System.currentTimeMillis()
        val t = type
        if (t != null && bossSpawn > 0L && now - bossSpawn > 1000L) {
            val kill = now - bossSpawn
            val spawn = if (questStart > 0L) (bossSpawn - questStart - questPaused).coerceAtLeast(0L) else 0L
            val key = "${t.boss} ${tier}"
            val s = stats.getOrPut(key) { Stat() }
            val best = s.best == 0L || kill < s.best
            s.count++; s.killMs += kill; s.spawnMs += spawn
            cz.kloron.addons.drops.DropLog.count("${t.boss} ${romanOf(tier)}")
            if (best) s.best = kill
            sessionKills++; sessionKillMs += kill
            sessionKey?.let { cz.kloron.addons.session.Sessions.one(it, kill) }
            lastKillMs[key] = kill
            saveStats()
            if (Config.slayers.value && Config.slayerTimes.value) {
                val msg = Component.literal("${t.boss} ${romanOf(tier)} slain in ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(seconds(kill)).withStyle(ChatFormatting.WHITE))
                    .append(Component.literal(if (best) " (new PB!)" else " (PB ${seconds(s.best)})").withStyle(if (best) ChatFormatting.GOLD else ChatFormatting.DARK_GRAY))
                if (spawn > 0) msg.append(Component.literal(" - spawned in ${seconds(spawn)}").withStyle(ChatFormatting.GRAY))
                Msg.chat(msg)
            }
        }
        phase = Phase.SLAIN
        bossSpawn = 0L
        questStart = 0L
        endedAt = now; slainAt = now
    }

    // ---- stats ------------------------------------------------------------------------------------
    class Stat(var count: Int = 0, var killMs: Long = 0, var spawnMs: Long = 0, var best: Long = 0)

    private val statsFile = FabricLoader.getInstance().configDir.resolve("kloronaddons/slayer_stats.json")
    private val stats: MutableMap<String, Stat> by lazy { loadStats() }

    fun statFor(): Stat? = type?.let { stats["${it.boss} $tier"] }

    private fun loadStats(): MutableMap<String, Stat> {
        val out = HashMap<String, Stat>()
        try {
            if (Files.exists(statsFile)) JsonParser.parseString(Files.readString(statsFile)).asJsonObject.entrySet().forEach { (k, v) ->
                val o = v.asJsonObject
                out[k] = Stat(o.get("count").asInt, o.get("killMs").asLong, o.get("spawnMs").asLong, o.get("best").asLong)
            }
        } catch (e: Exception) {
            KloronAddons.LOGGER.warn("Could not read slayer stats: {}", e.toString())
        }
        return out
    }

    private fun saveStats() {
        try {
            val root = JsonObject()
            stats.toSortedMap().forEach { (k, s) ->
                root.add(k, JsonObject().apply {
                    addProperty("count", s.count); addProperty("killMs", s.killMs)
                    addProperty("spawnMs", s.spawnMs); addProperty("best", s.best)
                })
            }
            Files.createDirectories(statsFile.parent)
            val tmp = statsFile.resolveSibling("slayer_stats.json.tmp")
            Files.writeString(tmp, GsonBuilder().setPrettyPrinting().create().toJson(root))
            Files.move(tmp, statsFile, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) {
            KloronAddons.LOGGER.warn("Could not save slayer stats: {}", e.toString())
        }
    }

    // ---- slayer panel ----------------------------------------------------------------------------
    /** One line of the slayer panel. */
    sealed class Row {
        class Title(val text: String, val color: Int, val icon: net.minecraft.world.item.ItemStack? = null) : Row()
        /** A bar filled to [fraction] with text above it, on the left and on the right. */
        class Bar(val left: String, val right: String, val fraction: Float, val color: Int) : Row()
        class Stat(val label: String, val value: String, val valueColor: Int = 0) : Row()
        class Note(val text: String, val color: Int) : Row()
        /** A drop: its amount (dim), its name in its rarity colour (0 = default) and its value on the right. */
        class Item(val count: String, val name: String, val nameColor: Int, val value: String, val valueColor: Int) : Row() {
            val label get() = if (count.isEmpty()) name else "$count $name"
        }
    }

    /** Colour of each slayer in the panel title. */
    fun colorOf(t: Type): Int = when (t) {
        Type.ZOMBIE, Type.ATONED -> 0xFF4ADE80.toInt()
        Type.SPIDER, Type.CONJOINED -> 0xFFF87171.toInt()
        Type.WOLF -> 0xFFE5E7EB.toInt()
        Type.ENDERMAN -> 0xFFC084FC.toInt()
        Type.BLAZE -> 0xFFFB923C.toInt()
        Type.VAMPIRE -> 0xFFF43F5E.toInt()
    }

    private var lastKillMs = HashMap<String, Long>()

    /** The rows of the slayer panel, with the lines picked in the settings. */
    fun panelRows(): List<Row> {
        val t = type ?: return emptyList()
        val out = ArrayList<Row>()
        val now = System.currentTimeMillis()
        val s = statFor()?.takeIf { it.count > 0 }
        out += Row.Title("${t.boss} ${romanOf(tier)}", colorOf(t))
        when (phase) {
            Phase.BOSS -> {
                val elapsed = now - bossSpawn
                if (s != null && s.best > 0) {
                    val ahead = elapsed <= s.best
                    out += Row.Bar("Boss ${clock(elapsed)}", "PB ${seconds(s.best)}", (elapsed.toFloat() / s.best).coerceIn(0f, 1f),
                        if (ahead) Access.goodColor() else Access.badColor())
                } else out += Row.Stat("Boss", clock(elapsed), Access.badColor())
            }
            Phase.SLAIN -> out += Row.Note("Boss slain - start a new quest", Access.goodColor())
            else -> {
                progress?.let { (cur, max) ->
                    val f = if (max > 0) (cur / max).toFloat().coerceIn(0f, 1f) else 0f
                    out += Row.Bar("${fmt(cur)} / ${fmt(max)}", "${(f * 100).toInt()}%", f, colorOf(t))
                }
                if (Config.panelQuestTime.value && questStart > 0) out += Row.Stat("Quest time", clock(questElapsed(now)))
                if (manuallyPaused) out += Row.Note("Paused - hit a slayer mob", 0xFF9CA3AF.toInt())
            }
        }
        if (s != null) {
            if (Config.panelPb.value && phase != Phase.BOSS) out += Row.Stat("PB", seconds(s.best), 0xFFFFAA00.toInt())
            if (Config.panelAvgKill.value) out += Row.Stat("Average kill", seconds(s.killMs / s.count))
            if (Config.panelAvgSpawn.value && s.spawnMs > 0) out += Row.Stat("Average spawn", seconds(s.spawnMs / s.count))
            if (Config.panelAvgQuest.value) out += Row.Stat("Average quest", seconds((s.killMs + s.spawnMs) / s.count))
            if (Config.panelTotal.value) out += Row.Stat("Total kills", String.format(java.util.Locale.ROOT, "%,d", s.count))
        }
        if (Config.panelLastKill.value) lastKillMs["${t.boss} $tier"]?.let { out += Row.Stat("Last kill", seconds(it)) }
        if (sessionKills > 0 && (Config.panelSession.value || Config.panelPerHour.value)) {
            val hours = sessionElapsed(now) / 3_600_000.0
            val perHour = if (hours > 0.01) (sessionKills / hours).toInt() else sessionKills
            if (Config.panelSession.value) out += Row.Stat("Session", "$sessionKills ${if (sessionKills == 1) "boss" else "bosses"}")
            if (Config.panelPerHour.value) out += Row.Stat("Per hour", "$perHour")
        }
        if (Config.panelCocoons.value && (cocoonBosses > 0 || cocoonMobs > 0))
            out += Row.Stat("Cocooned", "$cocoonBosses ${if (cocoonBosses == 1) "boss" else "bosses"}, $cocoonMobs ${if (cocoonMobs == 1) "mob" else "mobs"}")
        if (Config.panelLevel.value) levelLine?.takeIf { it.trimStart().startsWith(t.slayer) }?.let { line ->
            val m = levelRegex.matchEntire(line)
            if (m != null) out += Row.Stat("${t.slayer} level", m.groupValues[2] + (m.groupValues[3].takeIf { it.isNotEmpty() }?.let { " - $it XP to next" } ?: " (max)"))
        }
        out += RngMeter.slayerRows()
        GummyBear.slayerRow()?.let { out += it }
        return out
    }

    /** The slayer profit panel (its own HUD element): the drops, then the overall profit as the very bottom line. */
    fun profitRows(pd: SlayerProfit.Data = SlayerProfit.shown): List<Row> {
        val t = type ?: (if (Hypixel.inSkyblock) areaType() else null) ?: return emptyList()
        if (!Config.panelProfit.value) return emptyList()
        // shown before your first kill too (just in the area): the drops need their prices now
        cz.kloron.addons.util.Prices.ensure()
        val now = System.currentTimeMillis()
        val out = ArrayList<Row>()
        val total = pd === SlayerProfit.total
        out += Row.Title("Slayer profit - " + (if (total) "Total" else "Session"), colorOf(t))
        // shown also without data, so the Session | Total switch under it stays reachable
        if (!pd.started) out += Row.Note("No profit yet", 0xFF9CA3AF.toInt())
        else run {
            val profit = SlayerProfit.profit(pd)
            val hours = (if (total) pd.activeMs else sessionElapsed(now)) / 3_600_000.0
            val color = if (profit >= 0) Access.goodColor() else Access.badColor()
            fun signed(v: Double) = (if (v >= 0) "+" else "-") + DoubleOrNothing.coins(kotlin.math.abs(v))
            val inInventory = Minecraft.getInstance().gui.screen() is net.minecraft.client.gui.screens.inventory.InventoryScreen
            for (l in SlayerProfit.breakdown(pd, Config.panelDrops.value, inInventory)) out += Row.Item(l.count, l.name, l.color, signed(l.value), if (l.value >= 0) Access.goodColor() else Access.badColor())
            val ms = if (total) pd.activeMs else sessionElapsed(now)
            out += Row.Stat(if (total) "Slaying time" else "Session time", uptime(ms), 0xFF9CA3AF.toInt())
            if (hours > 0.01) out += Row.Stat("Profit per hour", signed(profit / hours), color)
            out += Row.Stat(if (total) "Total profit" else "Profit", signed(profit), color)
        }
        return out
    }

    /** Example panel for the HUD editor. */
    fun samplePanel(): List<Row> = listOf(
        Row.Title("Inferno Demonlord IV", colorOf(Type.BLAZE)),
        Row.Bar("2,800 / 28,000", "10%", 0.1f, colorOf(Type.BLAZE)),
        Row.Stat("Quest time", "0:12"),
        Row.Stat("PB", "21.6s", 0xFFFFAA00.toInt()),
        Row.Stat("Average kill", "23.7s"),
        Row.Stat("Session", "28 bosses"),
        Row.Stat("Per hour", "59"),
        Row.Stat("Blaze level", "9 (max)"),
    )

    fun sampleProfit(): List<Row> = listOf(
        Row.Title("Slayer profit - Session", 0xFFFFAA00.toInt()),
        Row.Item("594x", "Derelict Ashe", 0xFF55FF55.toInt(), "+1.0M", Access.goodColor()),
        Row.Item("64x", "Gabagool Distillate", 0xFF5555FF.toInt(), "+646.4k", Access.goodColor()),
        Row.Item("", "Mob coins", 0xFFFFAA00.toInt(), "+72.0k", Access.goodColor()),
        Row.Item("", "Spawn costs", 0xFFFF5555.toInt(), "-750.0k", Access.badColor()),
        Row.Stat("Session time", "26m 41s", 0xFF9CA3AF.toInt()),
        Row.Stat("Profit per hour", "+41.2M", Access.goodColor()),
        Row.Stat("Profit", "+18.4M", Access.goodColor()),
    )

    private fun fmt(v: Double) = String.format(java.util.Locale.ROOT, "%,d", v.toLong())
    fun romanOf(t: Int) = listOf("", "I", "II", "III", "IV", "V").getOrElse(t) { t.toString() }
    fun seconds(ms: Long) = String.format(java.util.Locale.ROOT, "%.1fs", ms / 1000.0)
    private fun uptime(ms: Long): String {
        val m = ms / 60_000
        return if (m >= 60) String.format(java.util.Locale.ROOT, "%dh %02dm", m / 60, m % 60) else String.format(java.util.Locale.ROOT, "%dm %02ds", m, ms / 1000 % 60)
    }

    private fun clock(ms: Long): String { val s = ms / 1000; return String.format("%d:%02d", s / 60, s % 60) }

    /** All personal bests in chat, slayer by slayer and tier by tier. */
    fun printBests() {
        val rows = stats.filter { it.value.count > 0 && it.value.best > 0 }.entries.sortedWith(
            compareBy({ e -> Type.entries.indexOfFirst { e.key.startsWith(it.boss + " ") }.let { if (it < 0) 99 else it } }, { it.key })
        )
        if (rows.isEmpty()) {
            Msg.chat("No slayer kills recorded yet. Kill a slayer boss and its time shows up here.", ChatFormatting.GRAY)
            return
        }
        Msg.chat(Component.literal("Slayer personal bests").withStyle(ChatFormatting.GOLD))
        val chat = Minecraft.getInstance().gui.hud.getChat()
        for ((key, s) in rows) {
            val name = key.substringBeforeLast(' ')
            val tier = key.substringAfterLast(' ').toIntOrNull() ?: 0
            chat.addClientSystemMessage(
                Component.literal("  $name ${romanOf(tier)}: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal("PB ${seconds(s.best)}").withStyle(ChatFormatting.WHITE))
                    .append(Component.literal(" - avg ${seconds(s.killMs / s.count)} - ${s.count} ${if (s.count == 1) "kill" else "kills"}").withStyle(ChatFormatting.DARK_GRAY))
            )
        }
    }

    val sessionKillCount get() = sessionKills

    /** Starts a new session: the running quest, bosses this session and bosses per hour count from now. */
    fun resetSession() {
        val now = System.currentTimeMillis()
        sessionKills = 0; sessionKillMs = 0L; cocoonBosses = 0; cocoonMobs = 0; sessionStart = now; sessionPaused = 0L; lastActivity = now; manualPauseAt = 0L; away = false
        // the running quest counts from now too
        // (not during a boss fight: the kill would get a spawn time of zero)
        if (questStart > 0L && phase != Phase.BOSS) { questStart = now; questPaused = 0L }
        SlayerProfit.reset()
        cz.kloron.addons.session.Sessions.end()
        Msg.chat("Slayer session reset.", ChatFormatting.GRAY)
    }

    fun reset() = clear()


}

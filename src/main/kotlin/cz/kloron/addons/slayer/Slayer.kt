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

    val active get() = Config.slayers.value && Hypixel.inSkyblock && type != null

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

    fun tick(mc: Minecraft) {
        if (!Config.slayers.value || mc.player == null) { SlayerWorld.tick(mc); return }
        if (++tickCounter % 5 == 0) readScoreboard()
        if (sessionStart == 0L) sessionStart = System.currentTimeMillis()
        SlayerWorld.tick(mc)
    }

    private fun readScoreboard() {
        val lines = sidebarLines()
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
            if (questStart == 0L) questStart = System.currentTimeMillis()
        }
        val status = lines.getOrNull(i + 2).orEmpty()
        val now = System.currentTimeMillis()
        when {
            status == "Slay the boss!" -> {
                if (phase != Phase.BOSS && now - endedAt > STALE_MS) onBossSpawn()
            }
            status.startsWith("Boss slain") -> if (phase == Phase.BOSS) onBossSlain() else phase = Phase.SLAIN
            else -> progressLine.matchEntire(status)?.let {
                progress = number(it.groupValues[1]) to number(it.groupValues[2])
                // progress on the sidebar means no boss is up (the spawn can lag a few seconds behind chat)
                if (phase == Phase.NONE || phase == Phase.SLAIN || (phase == Phase.BOSS && now - bossSpawn > STALE_MS)) {
                    if (phase == Phase.BOSS) bossSpawn = 0L
                    phase = Phase.GRINDING
                }
            }
        }
    }

    private const val STALE_MS = 5000L

    private fun onBossSpawn() {
        phase = Phase.BOSS
        bossSpawn = System.currentTimeMillis()
        if (Config.slayerSpawnAlert.value) showAlert("BOSS SPAWNED", Access.badColor(), pitch = 1.5f)
    }

    private fun clear() {
        type = null; tier = 0; phase = Phase.NONE; progress = null; questStart = 0L; bossSpawn = 0L
    }

    // ---- chat -----------------------------------------------------------------------------------
    private val spawnRegex = Regex("^SLAYER BOSS! The .+ spawned!$")
    private val levelRegex = Regex("^\\s*(Wolf|Zombie|Spider|Enderman|Blaze|Vampire) Slayer LVL ([0-9]) - (?:Next LVL in ([\\d,]+) XP!|LVL MAXED OUT!)\\s*$")

    fun onChat(raw: String) {
        if (!Config.slayers.value) return
        val text = raw.stripFormatting().trim()
        when {
            text == "SLAYER QUEST STARTED!" -> {
                questStart = System.currentTimeMillis(); bossSpawn = 0L; phase = Phase.GRINDING; progress = null
                endedAt = questStart
            }
            spawnRegex.matches(text) -> if (phase != Phase.BOSS) onBossSpawn()
            // the first of these marks the kill: the healing line and the cocoon come right when the boss dies,
            // "QUEST COMPLETE" can come a few seconds later (after the cocoon)
            text == "NICE! SLAYER BOSS SLAIN!" || text == "SLAYER QUEST COMPLETE!" || text == "YOU COCOONED YOUR SLAYER BOSS" ||
                text.startsWith("Your Slayer Kill gave you") -> if (phase == Phase.BOSS) onBossSlain() else if (text == "SLAYER QUEST COMPLETE!") phase = Phase.SLAIN
            text == "SLAYER QUEST FAILED!" || text == "Your Slayer Quest has been cancelled!" -> {
                if (text == "SLAYER QUEST FAILED!" && Config.slayerSpawnAlert.value) showAlert("QUEST FAILED", Access.badColor(), sound = false)
                clear()
            }
            text.startsWith("SLAYER MINI-BOSS") -> {
                if (Config.slayerMinibossAlert.value) showAlert("MINIBOSS", 0xFFFFAA00.toInt(), 1500, pitch = 1.2f)
            }
            else -> levelRegex.matchEntire(text)?.let { levelLine = text }
        }
    }

    private fun onBossSlain() {
        val now = System.currentTimeMillis()
        val t = type
        if (t != null && bossSpawn > 0L && now - bossSpawn > 1000L) {
            val kill = now - bossSpawn
            val spawn = if (questStart > 0L) bossSpawn - questStart else 0L
            val key = "${t.boss} ${tier}"
            val s = stats.getOrPut(key) { Stat() }
            val best = s.best == 0L || kill < s.best
            s.count++; s.killMs += kill; s.spawnMs += spawn
            if (best) s.best = kill
            sessionKills++; sessionKillMs += kill
            saveStats()
            if (Config.slayerTimes.value) {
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
        endedAt = now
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

    // ---- HUD lines -------------------------------------------------------------------------------
    /** Lines for the slayer HUD (text, colour). */
    fun hudLines(): List<Pair<String, Int>> {
        val t = type ?: return emptyList()
        val out = ArrayList<Pair<String, Int>>()
        val now = System.currentTimeMillis()
        out += "${t.boss} ${romanOf(tier)}" to 0xFFFFFFFF.toInt()
        when (phase) {
            Phase.BOSS -> {
                out += "Boss: ${clock(now - bossSpawn)}" to Access.badColor()
                statFor()?.takeIf { it.best > 0 }?.let { out += "PB: ${seconds(it.best)}" to 0xFFFFAA00.toInt() }
            }
            Phase.SLAIN -> out += "Boss slain - start a new quest" to Access.goodColor()
            else -> progress?.let { (cur, max) ->
                val pct = if (max > 0) (cur / max * 100).toInt().coerceIn(0, 100) else 0
                out += "Progress: ${fmt(cur)} / ${fmt(max)} ($pct%)" to 0xFFE0E0E0.toInt()
                if (questStart > 0) out += "Quest time: ${clock(now - questStart)}" to 0xFFB0B0B0.toInt()
            }
        }
        statFor()?.takeIf { it.count > 0 }?.let { s ->
            out += "Avg kill ${seconds(s.killMs / s.count)} - PB ${seconds(s.best)}" to 0xFFB0B0B0.toInt()
            if (s.spawnMs > 0) out += "Avg spawn ${seconds(s.spawnMs / s.count)} - total ${s.count}" to 0xFFB0B0B0.toInt()
        }
        if (sessionKills > 0) {
            val hours = (now - sessionStart) / 3_600_000.0
            val perHour = if (hours > 0.01) (sessionKills / hours).toInt() else sessionKills
            out += "Session: $sessionKills ${if (sessionKills == 1) "boss" else "bosses"} - $perHour/h" to 0xFFB0B0B0.toInt()
        }
        levelLine?.let { line ->
            val short = line.substringAfter("LVL ", "").let { "LVL $it" }
            if (line.startsWith(t.slayer)) out += short to 0xFFB0B0B0.toInt()
        }
        return out
    }

    private fun fmt(v: Double) = String.format(java.util.Locale.ROOT, "%,d", v.toLong())
    fun romanOf(t: Int) = listOf("", "I", "II", "III", "IV", "V").getOrElse(t) { t.toString() }
    fun seconds(ms: Long) = String.format(java.util.Locale.ROOT, "%.1fs", ms / 1000.0)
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

    fun reset() = clear()
}

package cz.kloron.addons.util

import cz.kloron.addons.config.Config
import cz.kloron.addons.mining.Mining
import cz.kloron.addons.util.Hypixel.stripFormatting
import net.minecraft.client.Minecraft

/** A warning when a buff from the tab list's "Active Effects" (God Potion, Cookie Buff, mixins, ...) is about to end. Only reads the tab list. */
object BuffWarnings {
    private val warned = HashSet<String>()
    private var checkAt = 0L
    private val clock = Regex("(?:(\\d+):)?(\\d+):(\\d{2})")
    private val named = Regex("^(.+?)\\s+(\\d.*)$")

    /** "4 days, 1 hour", "28h", "59m 43s", "42:17": ms left, or null. */
    fun timeLeft(text: String): Long? {
        clock.find(text)?.let { m ->
            val (h, mm, ss) = m.destructured
            return ((h.toLongOrNull() ?: 0L) * 3600 + mm.toLong() * 60 + ss.toLong()) * 1000L
        }
        return Mining.durationMs(text)
    }

    /** Every buff with its time left, from the footer lines under "Active Effects". */
    fun effects(lines: List<String>): List<Pair<String, Long>> {
        val out = ArrayList<Pair<String, Long>>()
        var i = lines.indexOfFirst { it.trim() == "Active Effects" }
        if (i < 0) return out
        while (++i < lines.size) {
            val l = lines[i].trim()
            when {
                l.startsWith("You have a God Potion") -> timeLeft(l.substringAfter("active!"))?.let { out += "God Potion" to it }
                l == "Cookie Buff" -> lines.getOrNull(i + 1)?.let { timeLeft(it) }?.let { out += "Cookie Buff" to it; i++ }
                l.startsWith("You have") || l.startsWith("Use ") -> {}
                else -> named.matchEntire(l)?.let { m -> timeLeft(m.groupValues[2])?.let { out += m.groupValues[1] to it } }
            }
        }
        return out
    }

    /** The buffs the tab list shows right now. */
    fun active(): List<Pair<String, Long>> {
        val tab = Minecraft.getInstance().gui.hud.tabList as cz.kloron.addons.mixin.PlayerTabOverlayAccessor
        return effects(tab.`kloron$footer`()?.string?.stripFormatting()?.lines() ?: return emptyList())
    }

    fun tick() {
        val now = System.currentTimeMillis()
        if (!Config.buffWarn.value || !Hypixel.inSkyblock || now - checkAt < 1000L) return
        checkAt = now
        // shortcut: the footer rounds ("1h" may mean up to 2h), so the warning comes when the shown time reaches the limit
        val limit = Config.buffWarnMinutes.value * 60_000L
        for ((name, left) in active()) {
            if (left > limit) { warned.remove(name); continue }
            if (!warned.add(name)) continue
            ChatAlerts.show("$name is ending!")
            Msg.chat("$name ends in ${timeLeftText(left)}.", net.minecraft.ChatFormatting.YELLOW)
        }
    }

    private fun timeLeftText(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "${s / 3600}h ${s % 3600 / 60}m" else if (s >= 60) "${s / 60}m ${s % 60}s" else "${s}s"
    }
}

package cz.kloron.addons.ui

import cz.kloron.addons.config.Config
import cz.kloron.addons.util.Hypixel
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.ItemStack
import java.util.WeakHashMap
import kotlin.math.ceil

/**
 * Ability cooldowns drawn like vanilla's ender pearl cooldown. The cooldown length is read from
 * the item's description ("Cooldown: 5s"); it starts when Hypixel reports the ability as used
 * (mana message above the hotbar) or, for abilities without mana cost, when you right-click.
 */
object Cooldowns {
    private class Ability(val name: String, val cooldownMs: Long, val usesMana: Boolean, val rightClick: Boolean)
    private class Running(val start: Long, val duration: Long)

    private val abilityCache = WeakHashMap<ItemStack, List<Ability>>()
    private val running = HashMap<String, Running>()

    private val abilityRegex = Regex("^(?:Item )?Ability: (.+?)\\s+(?:(?:SNEAK|SHIFT) )?(RIGHT|LEFT) CLICK$")
    private val cooldownRegex = Regex("^Cooldown: ([0-9.]+)s$")
    private val manaRegex = Regex("-[0-9,]+ Mana \\(([^)]+)\\)")
    private val onCooldownRegex = Regex("This ability is on cooldown for ([0-9.]+)s")

    private val enabled get() = Config.abilityCooldowns.value && Hypixel.inSkyblock

    private fun abilities(stack: ItemStack): List<Ability> = abilityCache.getOrPut(stack) {
        val lore = stack.get(DataComponents.LORE)?.lines()?.map { it.string.trim() } ?: return@getOrPut emptyList()
        val out = ArrayList<Ability>()
        var name: String? = null
        var right = false
        var mana = false
        fun flush(cd: Long) { name?.let { if (cd > 0) out += Ability(it, cd, mana, right) } }
        for (line in lore) {
            abilityRegex.matchEntire(line)?.let {
                name = it.groupValues[1]; right = it.groupValues[2] == "RIGHT"; mana = false
                return@let
            }
            if (name == null) continue
            if (line.startsWith("Mana Cost:")) mana = true
            cooldownRegex.matchEntire(line)?.let {
                flush(((it.groupValues[1].toDoubleOrNull() ?: 0.0) * 1000).toLong())
                name = null
            }
        }
        out
    }

    private fun start(name: String, duration: Long) {
        val now = System.currentTimeMillis()
        val r = running[name]
        // Hypixel repeats the mana message for a while: don't restart a cooldown that just started
        if (r != null && now - r.start < maxOf(r.duration, 1000L)) return
        running[name] = Running(now, duration)
    }

    private fun hotbarAbilities(): List<Ability> {
        val inv = Minecraft.getInstance().player?.inventory ?: return emptyList()
        return (0..8).flatMap { abilities(inv.getItem(it)) }
    }

    /** Action bar text: "-50 Mana (Wither Impact)". */
    @JvmStatic
    fun onActionBar(text: String) {
        if (!enabled) return
        val used = manaRegex.findAll(text).map { it.groupValues[1] }.toList()
        if (used.isEmpty()) return
        val known = hotbarAbilities()
        for (name in used) known.firstOrNull { it.name == name }?.let { start(it.name, it.cooldownMs) }
    }

    /** Chat: "This ability is on cooldown for 3s." - syncs the held item's cooldown. */
    fun onChat(text: String) {
        if (!enabled) return
        val left = onCooldownRegex.find(text)?.groupValues?.get(1)?.toDoubleOrNull() ?: return
        val held = Minecraft.getInstance().player?.mainHandItem ?: return
        val ability = abilities(held).firstOrNull { it.rightClick } ?: return
        val leftMs = (left * 1000).toLong().coerceAtMost(ability.cooldownMs)
        running[ability.name] = Running(System.currentTimeMillis() - (ability.cooldownMs - leftMs), ability.cooldownMs)
    }

    /** Right-click with an item: abilities without mana cost start here. */
    fun onUse(stack: ItemStack) {
        if (!enabled) return
        for (a in abilities(stack)) if (a.rightClick && !a.usesMana) start(a.name, a.cooldownMs)
    }

    /** Drawn with the item's decorations (hotbar and every menu). */
    @JvmStatic
    fun draw(g: GuiGraphicsExtractor, stack: ItemStack, x: Int, y: Int) {
        if (stack.isEmpty || !enabled || running.isEmpty()) return
        val now = System.currentTimeMillis()
        var left = 0f
        for (a in abilities(stack)) {
            val r = running[a.name] ?: continue
            val f = 1f - (now - r.start).toFloat() / r.duration
            if (f <= 0f) { running.remove(a.name); continue }
            left = maxOf(left, f)
        }
        if (left <= 0f) return
        val top = y + 16 - ceil(16 * left).toInt()
        g.fill(x, top, x + 16, y + 16, 0x7FFFFFFF)
    }

    fun clearCache() = abilityCache.clear()
}

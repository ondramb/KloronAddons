package cz.kloron.addons.dungeon

import cz.kloron.addons.config.Config
import cz.kloron.addons.slayer.DoubleOrNothing
import cz.kloron.addons.ui.Access
import cz.kloron.addons.ui.Colors
import cz.kloron.addons.ui.Draw
import cz.kloron.addons.util.Hypixel.stripFormatting
import cz.kloron.addons.util.Prices
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import java.util.IdentityHashMap
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/**
 * "Best chest": in a run's menu every chest shows its profit (what its tooltip says is inside, minus its price and key)
 * and the best one is marked; in Croesus' list the runs you can still open a chest of are marked. Only drawn, nothing is clicked.
 */
object Croesus {
    class Offer(val coins: Long, val key: Boolean)
    /** What a chest you can still open is worth; [unknown]: items without a price. */
    class Worth(val items: Double, val offer: Offer, val unknown: List<String>) {
        val profit get() = items - offer.coins - if (offer.key) Dungeons.price("Dungeon Chest Key") else 0.0
    }
    private class Mark(val fill: Int, val worth: Worth? = null, val best: Boolean = false)

    private var marks = IdentityHashMap<ItemStack, Mark>()
    private val coinLine = Regex("^([\\d,]+) Coins$")
    private val itemLine = Regex("^(.+?)(?: x([\\d,]+))?$")

    private fun lore(s: ItemStack): List<Component> = s.get(DataComponents.LORE)?.lines().orEmpty()
    private fun plain(c: Component) = c.string.stripFormatting().trim()

    /** What opening costs, null when it was opened already (its price is gone then). */
    fun offer(s: ItemStack): Offer? {
        val lines = lore(s).map(::plain)
        if (lines.any { it.startsWith("Already opened") }) return null
        return Offer(
            lines.firstNotNullOfOrNull { coinLine.find(it)?.groupValues?.get(1)?.replace(",", "")?.toLongOrNull() } ?: 0L,
            // only under "Cost"
            lines.drop(lines.indexOf("Cost").coerceAtLeast(0)).any { "Dungeon Chest Key" in it },
        )
    }

    fun worth(s: ItemStack): Worth? {
        val offer = offer(s) ?: return null
        val inside = lore(s).dropWhile { plain(it) != "Contents" }.drop(1).takeWhile { plain(it).isNotEmpty() && plain(it) != "Cost" }
        if (inside.isEmpty()) return null
        var sum = 0.0
        val unknown = ArrayList<String>()
        for (line in inside) {
            val m = itemLine.matchEntire(plain(line)) ?: continue
            val name = Dungeons.petName(Prices.clean(m.groupValues[1]), line)
            val price = Dungeons.priceOrNull(name)
            if (price == null) unknown += name else sum += price * (m.groupValues[2].replace(",", "").toIntOrNull() ?: 1)
        }
        return Worth(sum, offer, unknown)
    }

    fun clear() { if (marks.isNotEmpty()) marks = IdentityHashMap() }

    /** Croesus' list: green = no chest opened yet, yellow = one more can be opened with a key. */
    fun readList(stacks: List<ItemStack>) {
        val out = IdentityHashMap<ItemStack, Mark>()
        if (Config.dungeonProfit.value && Config.dungeonBest.value) for (s in stacks) {
            if (!s.hoverName.string.stripFormatting().trim().endsWith("The Catacombs")) continue
            val lines = lore(s).map(::plain)
            if (lines.any { it.startsWith("No more chests", true) }) continue
            if (lines.any { it.startsWith("No chests opened", true) }) out[s] = Mark(Access.goodColor())
            else if (lines.any { it.startsWith("Opened Chest") }) out[s] = Mark(0xFFFACC15.toInt())
        }
        marks = out
    }

    /** A run's chests, or the button of the one chest you opened. */
    fun readChests(chests: List<ItemStack>) {
        if (!Config.dungeonProfit.value || !Config.dungeonBest.value) return clear()
        Prices.ensure()
        if (!Prices.loaded) return clear()
        val worths = chests.mapNotNull { s -> worth(s)?.let { s to it } }
        val best = worths.maxByOrNull { it.second.profit }?.takeIf { it.second.profit > 0 && chests.size > 1 }?.first
        val out = IdentityHashMap<ItemStack, Mark>()
        for ((s, w) in worths) out[s] = Mark(if (w.profit >= 0) Access.goodColor() else Access.badColor(), w, s === best)
        marks = out
    }

    @JvmStatic
    fun drawBehind(g: GuiGraphicsExtractor, stack: ItemStack, x: Int, y: Int) {
        val m = marks[stack] ?: return
        if (m.worth == null) g.fill(x, y, x + 16, y + 16, Colors.alpha(m.fill, 0.45f))
        else if (m.best) { g.fill(x - 1, y - 1, x + 17, y + 17, m.fill); g.fill(x, y, x + 16, y + 16, Colors.lerp(m.fill, 0xFF101014.toInt(), 0.6f)) }
    }

    @JvmStatic
    fun drawFront(g: GuiGraphicsExtractor, stack: ItemStack, x: Int, y: Int) {
        val m = marks[stack] ?: return
        val w = m.worth ?: return
        val text = short(w.profit) + if (w.unknown.isNotEmpty()) "?" else ""
        val scale = min(0.75f, 16f / Draw.width(text))
        val pose = g.pose()
        pose.pushMatrix()
        pose.translate(x + 8f, y + 16f - 8f * scale)
        pose.scale(scale, scale)
        g.fill(-Draw.width(text) / 2 - 1, -1, Draw.width(text) / 2 + 1, 8, 0xB0000000.toInt())
        Draw.text(g, text, -Draw.width(text) / 2, 0, m.fill)
        pose.popMatrix()
    }

    private fun short(v: Double): String {
        val a = abs(v)
        return (if (v < 0) "-" else "") + when {
            a >= 1e7 -> "%.0fM".format(Locale.ROOT, a / 1e6)
            a >= 1e6 -> "%.1fM".format(Locale.ROOT, a / 1e6)
            else -> "%.0fk".format(Locale.ROOT, a / 1e3)
        }
    }

    fun tooltip(stack: ItemStack, lines: MutableList<Component>) {
        val m = marks[stack] ?: return
        val w = m.worth ?: return
        val parts = listOfNotNull("items ${DoubleOrNothing.coins(w.items)}", if (w.offer.coins > 0) "chest -${DoubleOrNothing.coins(w.offer.coins.toDouble())}" else null,
            if (w.offer.key) "key -${DoubleOrNothing.coins(Dungeons.price("Dungeon Chest Key"))}" else null)
        lines += Component.literal("Profit: ").withStyle(ChatFormatting.GRAY)
            .append(Component.literal(Dungeons.signed(w.profit)).withColor(m.fill and 0xFFFFFF))
            .append(Component.literal(" (${parts.joinToString(", ")})").withStyle(ChatFormatting.DARK_GRAY))
        if (w.unknown.isNotEmpty()) lines += Component.literal("No price for ${w.unknown.joinToString(", ")}").withStyle(ChatFormatting.DARK_GRAY)
    }
}

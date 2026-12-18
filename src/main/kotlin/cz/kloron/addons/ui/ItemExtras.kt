package cz.kloron.addons.ui

import cz.kloron.addons.config.Config
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.util.WeakHashMap

/**
 * Extra information drawn on item slots: rarity colour, pet level, dungeon stars, book tier.
 * Everything is read from the item's own name and description that the client already has;
 * nothing is sent or downloaded, and it only changes what is drawn.
 */
object ItemExtras {
    /** [rarity] is an index into [Access]' rarity lists, so the colours follow the colour vision setting. */
    private class Info(val rarity: Int?, val label: String?, val labelColor: Int, val book: String? = null)

    private val cache = WeakHashMap<ItemStack, Info>()

    /** Longest first, so "VERY SPECIAL" wins over "SPECIAL" and "UNCOMMON" over "COMMON". */
    private val rarities = listOf(
        "VERY SPECIAL", "SPECIAL", "ULTIMATE", "ADMIN", "DIVINE", "MYTHIC", "LEGENDARY", "EPIC", "RARE", "UNCOMMON", "COMMON",
    )
    private val petRegex = Regex("^\\[Lvl (\\d{1,3})]")
    private val enchantRegex = Regex("^[A-Za-z' -]+ ([IVXLC]{1,7})$")
    private const val MASTER_STARS = "➊➋➌➍➎"

    /** Whether any overlay should be drawn for a slot in the storage window ([inStorage]) or another menu. */
    fun active(inStorage: Boolean): Boolean {
        if (!inStorage && Config.itemScope.value != 1) return false
        return Config.itemRarity.value || Config.itemPetLevel.value || Config.itemDungeonStars.value ||
            Config.itemBookTier.value || Config.itemTiers.value
    }

    /** Drawn before the item: the rarity background. */
    @JvmStatic
    fun drawBehind(g: GuiGraphicsExtractor, stack: ItemStack, x: Int, y: Int, inStorage: Boolean) {
        if (stack.isEmpty || !active(inStorage) || !Config.itemRarity.value || Config.itemRarityStyle.value != 0) return
        val rarity = info(stack).rarity ?: return
        g.fill(x, y, x + 16, y + 16, Colors.alpha(Access.rarityColor(rarity), strength()))
    }

    /** Drawn after the item and its count: outline / corner rarity marks and the small corner label. */
    @JvmStatic
    fun drawFront(g: GuiGraphicsExtractor, stack: ItemStack, x: Int, y: Int, inStorage: Boolean) {
        if (stack.isEmpty || !active(inStorage)) return
        val info = info(stack)
        if (Config.itemRarity.value && info.rarity != null) {
            val color = Access.rarityColor(info.rarity)
            val c = Colors.alpha(color, (strength() + 0.35f).coerceAtMost(1f))
            when (Config.itemRarityStyle.value) {
                1 -> {
                    g.fill(x, y, x + 16, y + 1, c); g.fill(x, y + 15, x + 16, y + 16, c)
                    g.fill(x, y + 1, x + 1, y + 15, c); g.fill(x + 15, y + 1, x + 16, y + 15, c)
                }
                2 -> for (i in 0 until 4) g.fill(x + 12 + i, y + i, x + 16, y + i + 1, c)
            }
            if (Access.showLetters) {
                // white letter on a dark tag in the bottom-left corner: readable on any colour. A stack of
                // 10+ shows a two-digit count there, which the tag would cut ("64" read as "54"), so the
                // letter moves to the top-right corner then.
                val letter = Access.rarityLetter(info.rarity)
                val font = Minecraft.getInstance().font
                val w = (font.width(letter) * 0.75f).toInt() + 2
                val top = stack.count >= 10 || info.book != null
                val lx = if (top) x + 16 - w else x
                val ly = if (top) y else y + 10
                g.fill(lx, ly, lx + w, ly + 6, 0xD0000000.toInt())
                val pose = g.pose()
                pose.pushMatrix()
                pose.translate(lx + 1f, ly + 0.5f)
                pose.scale(0.75f, 0.75f)
                g.text(font, letter, 0, 0, 0xFFFFFFFF.toInt(), false)
                pose.popMatrix()
            }
        }
        info.book?.let { b ->
            // a dark tag along the bottom (the rarity letter moves to the top-right corner then)
            val font = Minecraft.getInstance().font
            val w = (font.width(b) * 0.75f).toInt() + 2
            val lx = x
            g.fill(lx, y + 10, lx + w, y + 16, 0xD0000000.toInt())
            val pose = g.pose()
            pose.pushMatrix()
            pose.translate(lx + 1f, y + 10.5f)
            pose.scale(0.75f, 0.75f)
            g.text(font, b, 0, 0, 0xFFFFFF55.toInt(), false)
            pose.popMatrix()
        }
        val label = info.label ?: return
        val pose = g.pose()
        pose.pushMatrix()
        pose.translate(x.toFloat(), y.toFloat())
        pose.scale(0.75f, 0.75f)
        g.text(Minecraft.getInstance().font, label, 0, 0, info.labelColor, true)
        pose.popMatrix()
    }

    private fun strength() = Config.itemRarityOpacity.value / 100f

    private fun info(stack: ItemStack): Info = cache.getOrPut(stack) { read(stack) }

    private fun read(stack: ItemStack): Info {
        val name = stack.hoverName.string
        val lore = stack.get(DataComponents.LORE)?.lines()?.map { it.string.trim() }.orEmpty()

        var label: String? = null
        var labelColor = 0xFFFFFFFF.toInt()
        var book: String? = null
        if (Config.itemPetLevel.value) petRegex.find(name)?.let { label = it.groupValues[1]; labelColor = 0xFFFFFFFF.toInt() }
        if (label == null && Config.itemDungeonStars.value) {
            val master = name.indexOfFirst { it in MASTER_STARS }
            val stars = name.count { it == '✪' }
            if (master >= 0) { label = (MASTER_STARS.indexOf(name[master]) + 1).toString(); labelColor = 0xFFFF5555.toInt() }
            else if (stars > 0) { label = stars.toString(); labelColor = 0xFFFFAA00.toInt() }
        }
        if (label == null && Config.itemBookTier.value && stack.`is`(Items.ENCHANTED_BOOK)) {
            val enchants = lore.take(8).mapNotNull { enchantRegex.matchEntire(it) }
            if (enchants.size == 1) roman(enchants[0].groupValues[1])?.let { label = it.toString(); labelColor = 0xFF55FFFF.toInt() }
            if (enchants.size == 1 && Config.itemBookName.value) book = abbreviate(enchants[0].value.substringBeforeLast(' '))
        }
        if (label == null && Config.itemTiers.value) tierOf(name)?.let { label = it.toString(); labelColor = 0xFF55FF55.toInt() }
        return Info(rarityOf(lore), label, labelColor, book)
    }

    private val minionRegex = Regex("^.+ Minion ([IVX]{1,5})$")
    private val runeRegex = Regex("^◆ .+ Rune ([IVX]{1,4})$")
    private val potionRegex = Regex("^.+ ([IVX]{1,5}) (?:Splash )?Potion$")
    private val kuudraKeys = listOf("Kuudra Key", "Hot Kuudra Key", "Burning Kuudra Key", "Fiery Kuudra Key", "Infernal Kuudra Key")

    /** Tier of minions, runes, potions and Kuudra keys, read from the item name. */
    private fun tierOf(rawName: String): Int? {
        val name = rawName.trim()
        kuudraKeys.indexOf(name).takeIf { it >= 0 }?.let { return it + 1 }
        for (r in listOf(minionRegex, runeRegex, potionRegex)) r.matchEntire(name)?.let { return roman(it.groupValues[1]) }
        return null
    }

    /** Hypixel writes the rarity as an upper-case line near the end ("LEGENDARY SWORD"). */
    private fun rarityOf(lore: List<String>): Int? {
        for (raw in lore.asReversed()) {
            // recombobulated items wrap the line in an obfuscated "a" on both sides
            val line = raw.removePrefix("a ").removeSuffix(" a").trim()
            if (line.isEmpty() || line != line.uppercase()) continue
            for (word in rarities) {
                if (line == word || line.startsWith("$word ")) return Access.rarityIndex(word)
            }
        }
        return null
    }

    /** "Sharpness" -> "Sha", "Ultimate Wise" -> "UW", "Turbo-Cane" -> "TC". */
    fun abbreviate(enchant: String): String {
        val words = enchant.split(' ', '-').filter { it.isNotBlank() }
        return if (words.size > 1) words.take(3).joinToString("") { it.take(1).uppercase() } else enchant.take(3)
    }

    private fun roman(s: String): Int? {
        val v = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50, 'C' to 100)
        var total = 0
        for (i in s.indices) {
            val cur = v[s[i]] ?: return null
            val next = if (i + 1 < s.length) v[s[i + 1]] ?: 0 else 0
            total += if (cur < next) -cur else cur
        }
        return total.takeIf { it > 0 }
    }

    /** Settings changed: read every item again. */
    fun clearCache() = cache.clear()
}

package cz.kloron.addons.storage

import cz.kloron.addons.config.Config
import cz.kloron.addons.util.Hypixel.stripFormatting
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.ContainerScreen

/** One storage page: index 0-8 are Ender Chest pages, 9.. are backpacks (index - 9 = backpack slot). */
data class StoragePage(val index: Int) : Comparable<StoragePage> {
    val isEnderChest get() = index < ENDER_PAGES
    val number get() = if (isEnderChest) index + 1 else index - ENDER_PAGES + 1
    val defaultName get() = if (isEnderChest) "Ender Chest $number" else "Backpack $number"
    val customName get() = Config.pageNames[index]?.takeUnless { it.isBlank() || it == defaultName }
    val name get() = customName ?: defaultName

    /** The Hypixel command that opens this page - the same one the player could type in chat. */
    val command get() = if (isEnderChest) "enderchest $number" else "backpack $number"

    override fun compareTo(other: StoragePage) = index.compareTo(other.index)

    companion object {
        const val ENDER_PAGES = 9
        const val BACKPACKS = 18

        /** Maps a slot of the "Storage" overview menu to the page it represents. */
        fun fromOverviewSlot(slot: Int) = when (slot) {
            in 9 until 18 -> StoragePage(slot - 9)
            in 27 until 45 -> StoragePage(slot - 27 + ENDER_PAGES)
            else -> null
        }
    }
}

/** What kind of Hypixel storage menu a container screen is. */
sealed class StorageMenu {
    data object Overview : StorageMenu()
    data class Page(val page: StoragePage) : StorageMenu()

    companion object {
        private val enderChestRegex = Regex("^Ender Chest (?:✦ )?\\(([1-9])/[1-9]\\)$")
        private val backpackRegex = Regex("^.*Backpack (?:✦ )?\\(Slot #([0-9]{1,2})\\)$")

        fun detect(screen: Screen?): StorageMenu? {
            if (screen !is ContainerScreen) return null
            val title = screen.title.string.stripFormatting().trim()
            if (title == "Storage") return Overview
            enderChestRegex.matchEntire(title)?.let { return Page(StoragePage(it.groupValues[1].toInt() - 1)) }
            backpackRegex.matchEntire(title)?.let {
                val n = it.groupValues[1].toInt()
                if (n in 1..StoragePage.BACKPACKS) return Page(StoragePage(StoragePage.ENDER_PAGES + n - 1))
            }
            return null
        }
    }
}

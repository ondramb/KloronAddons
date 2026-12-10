package cz.kloron.addons.config

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import cz.kloron.addons.KloronAddons
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files
import java.nio.file.StandardCopyOption

// Colour presets (top-level, so they exist before the options in Config are created).
private fun c(v: Long) = v.toInt()

/** Presets for accent-like colours. */
val colorPresets = listOf(
    c(0xFF8B5CF6), c(0xFF3B82F6), c(0xFF06B6D4), c(0xFF10B981), // violet, blue, cyan, green
    c(0xFFF59E0B), c(0xFFF43F5E), c(0xFFEC4899), c(0xFFE5E7EB), // amber, rose, pink, white
)

/** Presets for the custom theme background: dark tints, plus two light ones. */
private val backgroundPresets = listOf(
    c(0xFF16161D), c(0xFF1B2A4A), c(0xFF173A2B), c(0xFF2E1D4A), // graphite, navy, forest, purple
    c(0xFF451A26), c(0xFF3D2B16), c(0xFFF4F4F7), c(0xFFF6F1E7), // wine, brown, light, paper
)

/** Presets for custom theme slots. */
private val slotPresets = listOf(
    c(0xFF0E0E13), c(0xFF101B33), c(0xFF0E2519), c(0xFF1E1233), // graphite, navy, forest, purple
    c(0xFF2E0F18), c(0xFF2A1C0D), c(0xFFA9ABB7), c(0xFFB3A891), // wine, brown, grey, sand
)

/** Presets for custom theme text. */
private val textPresets = listOf(
    c(0xFFF1F1F4), c(0xFFFFFFFF), c(0xFFFFE7A3), c(0xFFB8E1FF), // soft white, white, gold, sky
    c(0xFFB9F5D0), c(0xFFF5C2E7), c(0xFF18181B), c(0xFF2B2418), // mint, pink, black, dark brown
)

/**
 * All settings of the mod. Every option knows its default, so the settings screen can offer
 * "reset to default" and the file on disk can be read even when options are added or removed.
 */
object Config {
    private val file = FabricLoader.getInstance().configDir.resolve("kloronaddons/config.json")
    private val gson = GsonBuilder().setPrettyPrinting().create()

    val options = mutableListOf<Option<*>>()

    /** Theme names, in the order of [cz.kloron.addons.ui.Theme.palettes]. */
    val themeNames = cz.kloron.addons.ui.Theme.names

    // ---- General (the mod menu and things shared by every window) --------------------------
    val menuTheme = choice(
        "general.theme", Category.GENERAL, 0, themeNames,
        "Menu theme", "Colour scheme of this settings menu."
    )
    val menuAccent = color(
        "general.accent", Category.GENERAL, 0xFF8B5CF6.toInt(),
        "Menu accent colour", "Highlight colour of this menu: switches, sliders, the selected category."
    )
    val accentEffect = choice(
        "general.accentEffect", Category.GENERAL, 0, listOf("Static", "Pulse", "Rainbow"),
        "Accent effect", "Static = one colour. Pulse = slowly fades between the accent and a second colour. Rainbow = cycles through all colours. Applies to every KloronAddons window."
    )
    val accentSecond = color(
        "general.accentSecond", Category.GENERAL, 0xFF06B6D4.toInt(),
        "Pulse second colour", "The colour the accent fades to and back with the Pulse effect."
    ).apply { enabledWhen = { accentEffect.value == 1 }; disabledHint = "Set \"Accent effect\" to Pulse." }
    val accentSpeed = slider(
        "general.accentSpeed", Category.GENERAL, 4, 1, 10,
        "Effect speed", "How fast Pulse and Rainbow change colour."
    ).apply { enabledWhen = { accentEffect.value != 0 }; disabledHint = "Pick Pulse or Rainbow first." }
    val cornerStyle = choice(
        "general.corners", Category.GENERAL, 0, listOf("Rounded", "Square"),
        "Corner style", "Shape of panels, cards and buttons in all KloronAddons windows."
    )
    val dimStrength = slider(
        "general.dim", Category.GENERAL, 7, 0, 10,
        "Background dim", "How much the game behind KloronAddons windows is darkened. 0 = off."
    )
    val animations = toggle(
        "general.animations", Category.GENERAL, true,
        "Animations", "Smooth hover fades, switches and scrolling."
    )

    // ---- Custom theme ----------------------------------------------------------------------
    val customBackground = color(
        "customTheme.background", Category.CUSTOM_THEME, 0xFF16161D.toInt(),
        "Background", "Main colour of panels. Cards and borders are made a little lighter (or darker on a light background) automatically.",
        presets = backgroundPresets
    )
    val customSlot = color(
        "customTheme.slot", Category.CUSTOM_THEME, 0xFF0E0E13.toInt(),
        "Slots", "Colour of the item slots. Keep it mid-dark so the white stack numbers stay readable.",
        presets = slotPresets
    )
    val customText = color(
        "customTheme.text", Category.CUSTOM_THEME, 0xFFF1F1F4.toInt(),
        "Text", "Colour of titles and labels. Secondary text is mixed from this and the background.",
        presets = textPresets
    )
    val customContrast = slider(
        "customTheme.contrast", Category.CUSTOM_THEME, 4, 1, 10,
        "Contrast", "How much cards, borders and hover effects stand out from the background."
    )

    // ---- Storage (behaviour) ---------------------------------------------------------------
    val storageEnabled = toggle(
        "storage.enabled", Category.STORAGE, true,
        "Custom Ender Chest", "Replaces the Ender Chest menu with one clean window showing all your pages at once."
    )
    val storageBackpacks = toggle(
        "storage.backpacks", Category.STORAGE, true,
        "Include backpacks", "Shows backpacks in the same window. Off = only Ender Chest pages are shown and backpacks keep the vanilla menu."
    )
    val storageEcOpensOverview = toggle(
        "storage.ecOpensStorage", Category.STORAGE, true,
        "/ec opens all pages", "Typing /ec or /enderchest without a page number opens /storage instead, so you see every page at once. /ec 3 still opens page 3."
    )
    val storageColumns = slider(
        "storage.columns", Category.STORAGE, 3, 1, 6,
        "Columns", "How many pages sit side by side. Lowered automatically on small screens."
    )
    val storageScrollSpeed = slider(
        "storage.scrollSpeed", Category.STORAGE, 4, 1, 10,
        "Scroll speed", "How fast the page list scrolls with the mouse wheel."
    )
    val storageRememberScroll = toggle(
        "storage.rememberScroll", Category.STORAGE, true,
        "Remember position", "Keeps the scroll position and search text when you close and reopen the window."
    )
    val storageHideNonMatching = toggle(
        "storage.hideNonMatching", Category.STORAGE, false,
        "Hide pages without matches", "While searching, only pages containing the item are shown."
    )
    val storageShowEmptyHint = toggle(
        "storage.hints", Category.STORAGE, true,
        "Control hints", "Shows a short line with controls under the window."
    )

    // ---- Storage style ---------------------------------------------------------------------
    val storageTheme = choice(
        "storageStyle.theme", Category.STORAGE_STYLE, 0, listOf("Same as menu") + themeNames,
        "Window theme", "Colour scheme of the storage window."
    )
    val storageUseMenuAccent = toggle(
        "storageStyle.useMenuAccent", Category.STORAGE_STYLE, true,
        "Use menu accent", "The storage window uses the same accent colour as this menu."
    )
    val storageAccent = color(
        "storageStyle.accent", Category.STORAGE_STYLE, 0xFF06B6D4.toInt(),
        "Storage accent colour", "Colour of the open page, the scrollbar and search highlights."
    ).apply { enabledWhen = { !storageUseMenuAccent.value }; disabledHint = "Turn off \"Use menu accent\" to pick a colour." }
    val storageSlotStyle = choice(
        "storageStyle.slots", Category.STORAGE_STYLE, 0, listOf("Classic", "Tiles", "Outline"),
        "Slot style", "Classic = joined grid, Tiles = separate squares, Outline = borders only."
    )
    val storageOpacity = slider(
        "storageStyle.opacity", Category.STORAGE_STYLE, 95, 50, 100,
        "Window opacity", "Lower values let the game shine through the panels.", suffix = "%"
    )
    val storageScale = slider(
        "storageStyle.scale", Category.STORAGE_STYLE, 100, 60, 140,
        "Window size", "Makes the whole storage window smaller or bigger than your GUI scale. 100% = normal.", suffix = "%"
    )
    val storageFillBar = toggle(
        "storageStyle.fillBar", Category.STORAGE_STYLE, false,
        "Page fill bar", "A thin bar under each page name shows how full the page is. It turns amber when almost full and red when full."
    )
    val storagePageIcons = toggle(
        "storageStyle.pageIcons", Category.STORAGE_STYLE, false,
        "Page icons", "Pick up an item and left-click a page name to use that item as the page's icon. Shift + right-click the name removes it. Only changes how the page is shown, the item stays on your cursor."
    )
    val storageEnderColor = color(
        "storageStyle.enderColor", Category.STORAGE_STYLE, 0xFF8B5CF6.toInt(),
        "Ender Chest tag", "Colour of the small marker in front of Ender Chest page names."
    )
    val storageBackpackColor = color(
        "storageStyle.backpackColor", Category.STORAGE_STYLE, 0xFFF59E0B.toInt(),
        "Backpack tag", "Colour of the small marker in front of backpack names."
    )

    // ---- Item overlays ---------------------------------------------------------------------
    val itemScope = choice(
        "items.scope", Category.ITEMS, 0, listOf("Storage only", "All menus"),
        "Show in", "Where the item overlays below are drawn: only in the custom storage window, or in every chest menu and your inventory too."
    )
    val itemRarity = toggle(
        "items.rarity", Category.ITEMS, false,
        "Rarity colours", "Colours the slot behind an item by its SkyBlock rarity (Common, Rare, Legendary, ...), read from the item's description."
    )
    val itemRarityStyle = choice(
        "items.rarityStyle", Category.ITEMS, 0, listOf("Background", "Outline", "Corner"),
        "Rarity style", "Background = tinted slot, Outline = coloured frame, Corner = small mark in the top-right corner."
    ).apply { enabledWhen = { itemRarity.value }; disabledHint = "Turn on \"Rarity colours\" first." }
    val itemRarityOpacity = slider(
        "items.rarityOpacity", Category.ITEMS, 45, 15, 100,
        "Rarity strength", "How strong the rarity colour is.", suffix = "%"
    ).apply { enabledWhen = { itemRarity.value }; disabledHint = "Turn on \"Rarity colours\" first." }
    val itemPetLevel = toggle(
        "items.petLevel", Category.ITEMS, false,
        "Pet level", "Shows the level of pets (\"[Lvl 100] ...\") in the corner of the slot."
    )
    val itemDungeonStars = toggle(
        "items.stars", Category.ITEMS, false,
        "Dungeon stars", "Shows how many stars a dungeon item has. Gold = normal stars, red = master stars."
    )
    val itemBookTier = toggle(
        "items.bookTier", Category.ITEMS, false,
        "Enchanted book tier", "Shows the enchantment level of single-enchantment books as a number (Sharpness VI = 6)."
    )
    val vanillaItemModels = toggle(
        "items.vanillaModels", Category.ITEMS, false,
        "Vanilla item textures", "Shows SkyBlock items the way they looked before Hypixel's resource pack: weapons and tools as normal Minecraft items, equipment and other heads with their old head texture (8,400+ items). Works everywhere (menus, hand, hotbar) and only changes what you see. Only on Hypixel."
    )
    val vanillaPaperItems = choice(
        "items.vanillaPaper", Category.ITEMS, 0, listOf("Pack texture", "Paper"),
        "Unknown paper items", "Brand-new items that are not in KloronAddons' item list yet and are plain paper underneath. Pack texture = they keep the look from Hypixel's pack. Paper = they look like paper."
    ).apply { enabledWhen = { vanillaItemModels.value }; disabledHint = "Turn on \"Vanilla item textures\" first." }

    // ---- Chest menus -----------------------------------------------------------------------
    val themedMenus = toggle(
        "menus.themed", Category.MENUS, false,
        "Themed chest menus", "Draws every chest menu (SkyBlock menu, bazaar, auction house, ...) in your KloronAddons theme instead of the grey chest texture. Clicking works exactly as before."
    )
    val themedMenusSource = choice(
        "menus.source", Category.MENUS, 0, listOf("Storage style", "Menu style"),
        "Use colours of", "Storage style = same theme, accent and opacity as the storage window. Menu style = same as this settings menu."
    ).apply { enabledWhen = { themedMenus.value }; disabledHint = "Turn on \"Themed chest menus\" first." }

    // ---- Tab & chat ------------------------------------------------------------------------
    val levelColors = toggle(
        "tab.levelColors", Category.TAB, false,
        "New SkyBlock level colours", "Hypixel's level colours end with dark red at 480. This adds a new colour every 40 levels after that (520, 560, ... 760+). Only you see these colours."
    )
    val levelColorSet = choice(
        "tab.levelColorSet", Category.TAB, 0, cz.kloron.addons.ui.LevelColors.setNames,
        "Colour set", "Which colours the new levels use. The preview above shows every level with its colour name. The highest level is animated in every set."
    ).apply { enabledWhen = { levelColors.value }; disabledHint = "Turn on \"New SkyBlock level colours\" first." }
    val levelColorsChat = toggle(
        "tab.levelColorsChat", Category.TAB, false,
        "Also in chat", "Uses the new level colours for the [level] in front of names in chat too."
    ).apply { enabledWhen = { levelColors.value }; disabledHint = "Turn on \"New SkyBlock level colours\" first." }

    /** Custom names of storage pages, keyed by page index (0-8 ender chest, 9+ backpacks). */
    val pageNames = mutableMapOf<Int, String>()

    /** Page icons as saved item data (decoded when a world is loaded), keyed by page index. */
    val pageIcons = mutableMapOf<Int, com.google.gson.JsonElement>()

    // ---- definitions -----------------------------------------------------------------------
    enum class Category(val title: String, val icon: String) {
        GENERAL("General", "⚙"),
        CUSTOM_THEME("Custom Theme", "✎"),
        STORAGE("Storage", "▣"),
        STORAGE_STYLE("Storage Style", "✦"),
        ITEMS("Item Overlays", "◆"),
        MENUS("Chest Menus", "☰"),
        TAB("Tab & Chat", "☺"),
    }

    sealed class Option<T>(val key: String, val category: Category, val default: T, val name: String, val description: String) {
        var value: T = default
        open fun set(v: T) { value = v }
        fun reset() = set(default)
        val isDefault get() = value == default

        /** Options that only matter when another option is set are shown greyed out otherwise. */
        var enabledWhen: () -> Boolean = { true }
        var disabledHint: String? = null
        val enabled get() = enabledWhen()
    }

    class Toggle(key: String, cat: Category, def: Boolean, name: String, desc: String) : Option<Boolean>(key, cat, def, name, desc)
    class Slider(key: String, cat: Category, def: Int, val min: Int, val max: Int, name: String, desc: String, val suffix: String) :
        Option<Int>(key, cat, def, name, desc) {
        override fun set(v: Int) { value = v.coerceIn(min, max) }
        fun format(v: Int = value) = "$v$suffix"
    }
    class ColorOption(key: String, cat: Category, def: Int, name: String, desc: String, val presets: List<Int>) : Option<Int>(key, cat, def, name, desc)
    class Choice(key: String, cat: Category, def: Int, val labels: List<String>, name: String, desc: String) : Option<Int>(key, cat, def, name, desc) {
        override fun set(v: Int) { value = Math.floorMod(v, labels.size) }
        val label get() = labels[value]
    }

    private fun toggle(key: String, cat: Category, def: Boolean, name: String, desc: String) = Toggle(key, cat, def, name, desc).also(options::add)
    private fun slider(key: String, cat: Category, def: Int, min: Int, max: Int, name: String, desc: String, suffix: String = "") =
        Slider(key, cat, def, min, max, name, desc, suffix).also(options::add)
    private fun color(key: String, cat: Category, def: Int, name: String, desc: String, presets: List<Int> = colorPresets) =
        ColorOption(key, cat, def, name, desc, presets).also(options::add)
    private fun choice(key: String, cat: Category, def: Int, labels: List<String>, name: String, desc: String) =
        Choice(key, cat, def, labels, name, desc).also(options::add)

    // ---- persistence -----------------------------------------------------------------------
    fun load() {
        if (!Files.exists(file)) return save()
        try {
            val root = JsonParser.parseString(Files.readString(file)).asJsonObject
            for (option in options) {
                val el = root.get(option.key) ?: continue
                when (option) {
                    is Toggle -> option.set(el.asBoolean)
                    is Slider -> option.set(el.asInt)
                    is ColorOption -> option.set(el.asLong.toInt())
                    is Choice -> {
                        val i = option.labels.indexOfFirst { it.equals(el.asString, ignoreCase = true) }
                        if (i >= 0) option.set(i)
                    }
                }
            }
            root.getAsJsonObject("pageNames")?.entrySet()?.forEach { (k, v) ->
                k.toIntOrNull()?.let { pageNames[it] = v.asString }
            }
            root.getAsJsonObject("pageIcons")?.entrySet()?.forEach { (k, v) ->
                k.toIntOrNull()?.let { pageIcons[it] = v }
            }
        } catch (e: Exception) {
            KloronAddons.LOGGER.error("Could not read config, using defaults", e)
        }
    }

    fun save() {
        cz.kloron.addons.ui.ItemExtras.clearCache()
        cz.kloron.addons.ui.VanillaItems.clearCache()
        try {
            val root = JsonObject()
            for (option in options) when (option) {
                is Toggle -> root.addProperty(option.key, option.value)
                is Slider -> root.addProperty(option.key, option.value)
                is ColorOption -> root.addProperty(option.key, option.value.toLong() and 0xFFFFFFFFL)
                is Choice -> root.addProperty(option.key, option.label)
            }
            root.add("pageNames", JsonObject().apply { pageNames.toSortedMap().forEach { (k, v) -> addProperty(k.toString(), v) } })
            root.add("pageIcons", JsonObject().apply { pageIcons.toSortedMap().forEach { (k, v) -> add(k.toString(), v) } })
            Files.createDirectories(file.parent)
            val tmp = file.resolveSibling("config.json.tmp")
            Files.writeString(tmp, gson.toJson(root))
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) {
            KloronAddons.LOGGER.error("Could not save config, changes are kept until the game closes", e)
        }
    }
}

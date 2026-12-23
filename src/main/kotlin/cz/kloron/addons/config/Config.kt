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

/** "Rainbow" in a colour picker: the colour cycles through every hue (see [cz.kloron.addons.ui.Colors.live]). */
const val RAINBOW = 0x01FFFFFF

/** "Auto" in a panel colour picker: the panel keeps its own colour (the slayer's, gold, ...). */
const val AUTO_COLOR = 0x02FFFFFF

/** Presets for a HUD panel's title and edge. */
val panelPresets = listOf(AUTO_COLOR, c(0xFFFF5555), c(0xFFFFAA00), c(0xFF10B981), c(0xFF06B6D4), c(0xFF3B82F6), c(0xFF8B5CF6), RAINBOW)

/** Presets for highlights in the world: the accent colours with Rainbow in place of white. */
val highlightPresets = colorPresets.dropLast(1) + RAINBOW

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
    val updateCheck = toggle(
        "general.updateCheck", Category.GENERAL, true,
        "Update check", "Once per game start, after you join a world, checks GitHub for a newer KloronAddons version and tells you in chat. After an update, links to the new settings. Only the public release list is downloaded - nothing about you is sent."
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
        "storage.enabled", Category.STORAGE, false,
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
    val storageValue = toggle(
        "storage.value", Category.STORAGE, false,
        "Storage value", "Shows what each page and the whole storage is worth, also in the item overview (with sacks and inventory). An estimate: lowest BIN or bazaar price plus what the upgrades cost now (recombobulator, potato books, enchants, gems, master stars, scrolls, drill parts). A + means some pages were not opened yet."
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
    val itemBookName = toggle(
        "items.bookName", Category.ITEMS, true,
        "Enchantment name on books", "With \"Enchanted book tier\": a short name of the enchantment along the bottom of the book (Sharpness = Sh, Ultimate Wise = UW), so you see which book it is without hovering."
    ).apply { enabledWhen = { itemBookTier.value } }
    val itemTiers = toggle(
        "items.tiers", Category.ITEMS, false,
        "Tier numbers", "Shows the tier of minions, runes, potions and Kuudra keys in the corner of the slot (Cobblestone Minion XI = 11)."
    )
    val abilityCooldowns = toggle(
        "items.cooldowns", Category.ITEMS, false,
        "Ability cooldowns", "Greys out an item while its ability is on cooldown, like vanilla ender pearls - in the hotbar and in every menu. The cooldown is read from the item's description and starts when you use the ability."
    )
    val ragnarock = toggle(
        "items.ragnarock", Category.ITEMS, false,
        "Ragnarock timer", "How long the Ragnarock Axe's strength has left: 10 seconds from the \"CASTING\" above the hotbar once the channel ends. Move it with \"Edit HUD\"."
    )
    val attributeBazaar = toggle(
        "items.attributeBazaar", Category.ITEMS, false,
        "Attribute shard on bazaar", "Shift + left-click an attribute in the Attribute Menu to open its shard on the bazaar (sends /bz with the shard's name, once per click)."
    )
    val buffWarn = toggle(
        "items.buffWarn", Category.ITEMS, false,
        "Buff ending warning", "A title and a chat message when a buff from \"Active Effects\" at the bottom of the tab list (God Potion, Cookie Buff, mixins) is about to end."
    )
    val buffWarnMinutes = slider(
        "items.buffWarnMinutes", Category.ITEMS, 1, 1, 1440,
        "Warn before the end", "How many minutes before a buff ends to warn you. Drag, or click the number and type it.", " min"
    ).apply { enabledWhen = { buffWarn.value }; disabledHint = "Turn on \"Buff ending warning\" first." }
    val dyeDrop = toggle(
        "items.dyeDrop", Category.ITEMS, true,
        "Dye drop animation", "A big reveal when you drop a dye: the dye bursts out in its own colour, with its name. Only for your own dyes, not for the ones others find. See it any time with /ka dye."
    )
    val dyeDropVolume = slider(
        "items.dyeDropVolume", Category.ITEMS, 100, 0, 100,
        "Jingle volume", "A jingle that plays with the animation, tuned to fit Hypixel's own dye sound. 0% turns it off.", "%"
    ).apply { enabledWhen = { dyeDrop.value }; disabledHint = "Turn on \"Dye drop animation\" first." }
    val dyeDropTry = action(
        "items.dyeDropTry", Category.ITEMS, "See the animation", "Play",
        "Closes the menu and plays it with a Celadon Dye and the notes Hypixel plays. Also: /ka dye."
    ) {
        net.minecraft.client.Minecraft.getInstance().gui.setScreen(null)
        cz.kloron.addons.ui.DyeDrop.preview()
    }
    val vanillaItemModels = toggle(
        "items.vanillaModels", Category.ITEMS, false,
        "Vanilla item textures", "Shows SkyBlock items the way they looked before Hypixel's resource pack: weapons and tools as normal Minecraft items, equipment and other heads with their old head texture (8,400+ items). Works everywhere (menus, hand, hotbar) and only changes what you see. Only on Hypixel."
    )
    val vanillaPaperItems = choice(
        "items.vanillaPaper", Category.ITEMS, 0, listOf("Pack texture", "Paper"),
        "Unknown paper items", "Brand-new items that are not in KloronAddons' item list yet and are plain paper underneath. Pack texture = they keep the look from Hypixel's pack. Paper = they look like paper."
    ).apply { enabledWhen = { vanillaItemModels.value }; disabledHint = "Turn on \"Vanilla item textures\" first." }

    // ---- Inventory -------------------------------------------------------------------------
    val itemOverview = toggle(
        "inventory.overview", Category.INVENTORY, false,
        "Item overview (Ctrl+O)", "Ctrl+O shows everything in your Ender Chest, backpacks, sacks and inventory in one window, added up per item, with search and sorting. It uses what you have already seen in those menus (open your sacks once so they are counted). Click an item to open the page that holds it."
    )
    val menuSearch = toggle(
        "inventory.search", Category.INVENTORY, false,
        "Search in every menu", "Ctrl+F in any chest menu or your inventory opens a small search bar above it. Matching items are highlighted, the rest is darkened. Esc closes the search."
    )
    val itemLock = toggle(
        "inventory.lock", Category.INVENTORY, false,
        "Item lock", "Hover an item and press the lock key (L - change it in Options > Controls > KloronAddons) to lock or unlock it. Locked items can't be dropped (Q or clicking outside the menu), sold to NPC shops or salvaged. Items with a SkyBlock ID stay locked wherever they go (gold padlock); other items lock their inventory slot instead (blue padlock, also shown on the empty slot), so moving them out of it unlocks them. Don't rely on it alone for very valuable items."
    )
    val lockMoveInMenus = toggle(
        "inventory.lockMove", Category.INVENTORY, true,
        "Move locked items in chests & trades", "On = locked items can still be put into chests, backpacks or the trade menu, and stay locked there. Off = locked items can only be moved inside your own inventory."
    ).apply { enabledWhen = { itemLock.value }; disabledHint = "Turn on \"Item lock\" first." }

    val lockInPlace = toggle(
        "inventory.lockInPlace", Category.INVENTORY, false,
        "Keep locked items in place", "Locked items in your inventory can't be moved at all: not picked up, shift-clicked, swapped with a number key or collected with a double click. Unlock an item to move it. In menus where you click an item in your inventory to use it (like the anvil), a locked one can't be clicked either."
    ).apply { enabledWhen = { itemLock.value }; disabledHint = "Turn on \"Item lock\" first." }

    // ---- Menus & HUD -----------------------------------------------------------------------
    val themedMenus = toggle(
        "menus.themed", Category.MENUS, false,
        "Themed chest menus", "Draws every chest menu (SkyBlock menu, bazaar, auction house, ...) in your KloronAddons theme instead of the grey chest texture. Clicking works exactly as before."
    )
    val themedMenusSource = choice(
        "menus.source", Category.MENUS, 0, listOf("Storage style", "Menu style"),
        "Use colours of", "Storage style = same theme, accent and opacity as the storage window. Menu style = same as this settings menu."
    ).apply { enabledWhen = { themedMenus.value }; disabledHint = "Turn on \"Themed chest menus\" first." }
    val themedTooltips = toggle(
        "hud.tooltips", Category.MENUS, false,
        "Themed tooltips", "Draws item tooltips (the box with an item's description) in your menu theme with the accent colour as frame."
    )
    val hideHudOnTab = toggle(
        "hud.hideOnTab", Category.MENUS, false,
        "Hide HUD while Tab is held", "While you hold the player list key (Tab), every KloronAddons panel, timer and alert on the screen is hidden, so the tab list is clear."
    )
    val hudOpacity = slider(
        "hud.opacity", Category.MENUS, 100, 0, 100,
        "Panel background", "How solid the background of every KloronAddons panel (slayer, profit, Double or Nothing) is: lower lets you see the game behind them. Each panel can be made more see-through on its own with Shift + scroll in \"Edit HUD\".", "%"
    )
    val hudEdge = toggle(
        "hud.edge", Category.MENUS, true,
        "Coloured edge on panels", "The thin line in the panel's colour on the left side of each panel. To hide it on one panel only, Shift + right-click that panel in \"Edit HUD\"."
    )
    val hudAlignItems = toggle(
        "hud.alignItems", Category.MENUS, true,
        "Line up item names", "In item lists (slayer profit, Double or Nothing) the amounts form one column and the item names start in a straight line next to it."
    )
    val themedScoreboard = toggle(
        "hud.scoreboard", Category.MENUS, false,
        "Themed scoreboard", "Draws the sidebar scoreboard on the right in your menu theme instead of the plain dark box."
    )
    val shortNumbers = choice(
        "hud.shortNumbers", Category.MENUS, 0, listOf("Off", "Scoreboard", "Scoreboard + items"),
        "Short numbers", "Writes big numbers short: 1,250,000 = 1.25M, 12,500 = 12.5k. Scoreboard = purse, bank and other lines on the right. Scoreboard + items = also in item descriptions."
    )
    val musicControls = toggle(
        "hud.music", Category.MENUS, false,
        "Music panel", "What plays on your PC (Spotify, a browser, ...): cover, title, artist and time, with previous, play / pause and next. Click the buttons while your inventory is open, or set keys in Options > Controls > KloronAddons; move the panel with \"Edit HUD\". Read from Windows' media session by a small PowerShell script while this is on; the buttons press Windows' media keys. Nothing is sent anywhere. Windows only."
    )

    // ---- Tab & chat ------------------------------------------------------------------------
    val levelColors = toggle(
        "tab.levelColors", Category.TAB, false,
        "New SkyBlock level colours", "Hypixel's level colours end with dark red at 480. This adds a new colour every 40 levels after that (520, 560, ... 760+). Only you see these colours."
    )
    val modUsers = toggle(
        "tab.modUsers", Category.TAB, false,
        "KloronAddons users", "Shows a small mark behind the names of players who also use KloronAddons. The list is downloaded when the game starts and every 10 minutes - nothing about you is sent. Off = nothing is downloaded."
    )
    val showMe = toggle(
        "tab.showMe", Category.TAB, false,
        "Show me to other users", "Adds your Minecraft name to the public KloronAddons user list, so other users see the mark behind your name. To prove the account is yours, the request is signed with your account's chat-signing key, which Mojang certifies - your login and private key never leave the game. Turn it off to be removed again."
    )
    val showIcon = toggle(
        "tab.showIcon", Category.TAB, true,
        "Show my icon", "Shows the KloronAddons icon behind your name. Off = your name has no icon, for you and (with \"Show me to other users\") for other KloronAddons users too, who still see your name style."
    ).apply { enabledWhen = { modUsers.value }; disabledHint = "Turn on \"KloronAddons users\" first." }
    val styleRank = toggle(
        "tab.styleRank", Category.TAB, false,
        "Style my rank too", "Your rank (like [MVP+]) gets your name style too, in chat, the tab list and above your head. Other KloronAddons users see that with \"Show me to other users\"."
    ).apply { enabledWhen = { modUsers.value }; disabledHint = "Turn on \"KloronAddons users\" first." }
    val nameStyle = choice(
        "tab.nameStyle", Category.TAB, 0, cz.kloron.addons.ui.NameStyles.styles.map { it.label },
        "Name style", "How your name looks in the tab list: colours that shine, flow or blink. You see it right away; with \"Show me to other users\" on, other KloronAddons users see it too (within about 15 minutes), and you see theirs."
    ).apply { enabledWhen = { modUsers.value }; disabledHint = "Turn on \"KloronAddons users\" first." }
    private val customNameStyle get() = cz.kloron.addons.ui.NameStyles.styles.indexOfFirst { it.key == "custom" }
    val nameColor1 = color(
        "tab.nameColor1", Category.TAB, c(0xFF7A00FF), "Custom colour 1",
        "With the name style \"Custom colours\": your name flows between this colour and the next. Click to pick any colour or type its hex code.",
        emptyList()
    ).apply { enabledWhen = { modUsers.value && nameStyle.value == customNameStyle }; disabledHint = "Pick the name style \"Custom colours\" first." }
    val nameColor2 = color(
        "tab.nameColor2", Category.TAB, c(0xFFFF55FF), "Custom colour 2",
        "The second colour of \"Custom colours\".", emptyList()
    ).apply { enabledWhen = { modUsers.value && nameStyle.value == customNameStyle }; disabledHint = "Pick the name style \"Custom colours\" first." }
    val nameFont = choice(
        "tab.nameFont", Category.TAB, 0, cz.kloron.addons.ui.NameStyles.fonts,
        "Name font", "Bold or italic letters for your name in the tab list, with the name style."
    ).apply { enabledWhen = { modUsers.value }; disabledHint = "Turn on \"KloronAddons users\" first." }
    val levelColorSet = choice(
        "tab.levelColorSet", Category.TAB, 0, cz.kloron.addons.ui.LevelColors.setNames,
        "Colour set", "Which colours the new levels use. The preview above shows every level with its colour name. The highest level is animated in every set."
    ).apply { enabledWhen = { levelColors.value }; disabledHint = "Turn on \"New SkyBlock level colours\" first." }
    val levelColorsChat = toggle(
        "tab.levelColorsChat", Category.TAB, false,
        "New level colours in chat", "Uses the new SkyBlock level colours (set in Tab List) for the [level] in front of names in chat too."
    ).apply { enabledWhen = { levelColors.value }; disabledHint = "Turn on \"New SkyBlock level colours\" in Tab List first." }
    val chatTranslate = toggle(
        "chat.translate", Category.CHAT, false,
        "Chat translator", "Shift-click a message in chat (or the key you set) to translate it into your language; the translation shows under it (hover it for the original). Only the message you click is sent, to Google Translate. Shift-clicking a player name still puts it into the chat box."
    )
    val chatTranslateKey = bind(
        "chat.translateKey", Category.CHAT, "shift+key.mouse.left",
        "Translate with", "Click the button, then press the key or mouse button you want, with Shift, Ctrl or Alt if you like (Esc cancels). It acts on the message under the mouse while chat is open."
    ).apply { enabledWhen = { chatTranslate.value } }
    val chatCopy = toggle(
        "chat.copy", Category.CHAT, false,
        "Copy chat messages", "Right-click a message in chat (or the key you set) to copy its text, without colours or the timestamp."
    )
    val chatCopyKey = bind(
        "chat.copyKey", Category.CHAT, "key.mouse.right",
        "Copy with", "Click the button, then press the key or mouse button you want, with Shift, Ctrl or Alt if you like (Esc cancels). It acts on the message under the mouse while chat is open."
    ).apply { enabledWhen = { chatCopy.value } }
    val chatTranslateTo = choice(
        "chat.translateTo", Category.CHAT, 0, cz.kloron.addons.util.ChatTranslator.languages.map { it.first },
        "Translate into", "The language messages are translated into."
    ).apply { enabledWhen = { chatTranslate.value } }
    val chatTabs = toggle(
        "chat.tabs", Category.CHAT, false,
        "Chat filter buttons", "All, Guild, Party and Co-op buttons right above the open chat: show only that channel and scroll through it. Move them in the HUD editor. The filter stays on after you close chat, until you click All. Nothing is deleted."
    )
    val chatAlerts = toggle(
        "chat.alerts", Category.CHAT, false,
        "Chat alerts", "Your own reminders: when a chat line contains your text, it shows big on your screen with a sound. Add one with the button or /ka alert add <text> | <title> (the title is optional), see and remove them with /ka alert list."
    )
    val chatAlertStyle = choice(
        "chat.alertStyle", Category.CHAT, 1, listOf("Big title", "Title + flash", "Banner", "Action bar"),
        "Alert style", "Big title: large text in the middle. Title + flash: the same, and the screen edges blink in the alert colour. Banner: a box that drops in at the top. Action bar: small, above your hotbar."
    ).apply { enabledWhen = { chatAlerts.value } }
    val chatAlertSound = choice(
        "chat.alertSound", Category.CHAT, 1, listOf("Ping", "Triple ping", "Bell", "Off"),
        "Alert sound", "What you hear with an alert."
    ).apply { enabledWhen = { chatAlerts.value } }
    val chatAlertColor = color(
        "chat.alertColor", Category.CHAT, 0xFFF59E0B.toInt(),
        "Alert colour", "Colour of the alert text, flash and banner edges (the last one is Rainbow).", highlightPresets
    ).apply { enabledWhen = { chatAlerts.value } }
    val chatAlertsTry = action(
        "chat.alertsTry", Category.CHAT, "Try an alert", "Try",
        "Shows an example alert with your style, sound and colour."
    ) { cz.kloron.addons.util.ChatAlerts.show("Your alert looks like this") }
    val chatAlertsEdit = action(
        "chat.alertsEdit", Category.CHAT, "Add an alert", "Add",
        "Opens the chat with /ka alert add started: type the text to look for and optionally \" | \" with the title to show."
    ) { cz.kloron.addons.util.ChatAlerts.openChat() }
    val chatCompact = toggle(
        "chat.compact", Category.CHAT, false,
        "Compact chat", "When the same message arrives again within a minute, the old line is replaced and a counter is added: \"Your bazaar order was filled (x3)\"."
    )
    val chatTimestamps = toggle(
        "chat.timestamps", Category.CHAT, false,
        "Timestamps", "Writes the time in front of every chat message: [14:05]."
    )
    val chatHideSpam = toggle(
        "chat.hideSpam", Category.CHAT, false,
        "Hide server switch messages", "Hides \"Sending to server ...\", \"Warping...\", \"Request join for ...\" and similar lines you see every time you change islands."
    )

    val infiniteChat = toggle(
        "chat.infinite", Category.CHAT, false,
        "Infinite chat", "Keeps the whole chat of this game (up to 50,000 messages) instead of the last 100, so you can scroll back to the start."
    )

    // ---- World -----------------------------------------------------------------------------
    val fullbright = toggle(
        "world.fullbright", Category.WORLD, false,
        "Fullbright", "Makes caves, the night and dark rooms bright, like a very high brightness (gamma). Your normal Brightness setting in Options stays as it is. Toggle it quickly with a key: Options > Controls > KloronAddons."
    )
    val fullbrightStrength = slider(
        "world.fullbrightStrength", Category.WORLD, 1000, 100, 1500,
        "Fullbright strength", "How bright it gets. 100% = vanilla \"Bright\", 1000% = everything is lit.", "%"
    ).apply { enabledWhen = { fullbright.value }; disabledHint = "Turn on \"Fullbright\" first." }

    val hideFireOverlay = toggle(
        "world.hideFireOverlay", Category.WORLD, false,
        "Hide fire on screen", "Does not draw the flames over your view while you are burning (lava, fire, Blaze slayer). You still burn and take damage as normal."
    )

    val heldItemEdit = action(
        "world.heldItemEdit", Category.WORLD, "Held item editor", "Edit",
        "Move and resize the item in your hand by dragging it with the mouse (scroll for the size), with the game visible. Command: /ka helditem."
    ) { cz.kloron.addons.ui.HeldItemScreen.open() }
    val heldItemEmptyVanilla = toggle(
        "world.heldItemEmptyVanilla", Category.WORLD, true,
        "Empty hand stays normal", "With nothing in your hand, your arm is where Minecraft puts it: the position above only moves a held item or weapon."
    )
    val heldItemSize = slider(
        "world.heldItemSize", Category.WORLD, 100, 10, 200,
        "Held item size", "How big the item in your hand looks in first person. 100% = normal. Looks only: reach and hits stay the same.", "%"
    )
    val heldItemX = slider(
        "world.heldItemX", Category.WORLD, 0, -100, 100,
        "Held item: towards the middle", "Moves the item in your hand sideways in first person: up = towards the middle of the screen, below 0 = towards the edge. Handy with a small item, which would otherwise sit in the corner behind the hotbar."
    )
    val heldItemY = slider(
        "world.heldItemY", Category.WORLD, 0, -100, 100,
        "Held item: up or down", "Moves the item in your hand up (above 0) or down (below 0) in first person."
    )
    val swingLength = slider(
        "world.swingLength", Category.WORLD, 100, 100, 400,
        "Hit animation length", "How long your arm swing takes when you hit or use an item, 100% = normal, 200% = twice as slow. Only you see it, and only the look changes: attacks and their speed stay the same.", "%"
    )
    val playerSize = slider(
        "world.playerSize", Category.WORLD, 100, 25, 300,
        "Your size", "How big your own player looks in third person (F5), smaller or bigger. 100% = normal. Only you see it, and only the look changes: your hitbox, reach and camera stay the same.", "%"
    )

    // ---- Slayers ---------------------------------------------------------------------------
    val slayers = toggle(
        "slayer.enabled", Category.SLAYERS, false,
        "Slayer helper", "Turns on everything in this category. It reads your slayer quest from the scoreboard and Hypixel's chat lines and the bosses from their name tags. It never attacks, switches items or clicks for you."
    )
    val slayerHud = toggle(
        "slayer.hud", Category.SLAYERS, true,
        "Slayer panel", "A small panel with your quest: the boss and tier, a progress bar to the boss, and during the fight the boss timer against your PB. Pick the other lines below."
    ).apply { enabledWhen = { slayers.value }; disabledHint = "Turn on \"Slayer helper\" first." }
    val slayerPanelInfo = info(Category.SLAYERS, "Slayer panel lines", "Choose which stats the slayer panel shows. All of them are for the boss and tier you are doing right now.")
    val panelQuestTime = panelLine("questTime", true, "Quest time", "How long the current quest has been running.")
    val panelPb = panelLine("pb", true, "PB", "Your fastest kill of this boss and tier.")
    val panelAvgKill = panelLine("avgKill", true, "Average kill", "Average time from the boss spawning to its death.")
    val panelAvgSpawn = panelLine("avgSpawn", false, "Average spawn", "Average time from starting the quest to the boss spawning.")
    val panelAvgQuest = panelLine("avgQuest", false, "Average quest", "Average time of a whole quest: spawning plus killing.")
    val panelLastKill = panelLine("lastKill", false, "Last kill", "How fast your last kill of this boss was.")
    val panelTotal = panelLine("total", false, "Total kills", "How many of this boss and tier you have killed with KloronAddons.")
    val panelSession = panelLine("session", true, "Session", "Bosses killed since you started the game.")
    val panelPerHour = panelLine("perHour", true, "Bosses per hour", "How many bosses an hour you are killing this session.")
    val panelCocoons = panelLine("cocoons", true, "Cocooned", "How many of your bosses and how many mobs or minibosses you cocooned this session.")
    val panelProfit = panelLine("profit", true, "Profit", "Coins made this session and per hour: drops from chat and items put in your sacks while on a quest (with what Double or Nothing doubled or deleted), minus the coins each boss cost to spawn. Valued at public prices (bazaar instant sell, else lowest BIN), downloaded once you get a drop.")
    val profitView = choice(
        "slayer.profitView", Category.SLAYERS, 0, listOf("Session", "Total"),
        "Profit shows", "Session: since you started the game (or your last session reset). Total: everything since you have used this mod, saved between games, with profit per hour over your slaying time. Also switchable with the button under the panel in your inventory. Reset the total with /ka profit resettotal."
    ).apply { enabledWhen = { slayers.value && slayerHud.value && panelProfit.value }; disabledHint = "Turn on \"Profit\" first." }
    val panelDrops = slider(
        "slayer.panel.drops", Category.SLAYERS, 8, 0, 20,
        "Profit: drops listed", "Under the profit, the drops of this session with their value, the most valuable first, then mob coins and spawn costs. 0 = only the totals."
    ).apply { enabledWhen = { slayers.value && slayerHud.value && panelProfit.value }; disabledHint = "Turn on \"Profit\" first." }
    val priceSource = choice(
        "prices.source", Category.SLAYERS, 1, listOf("Instant sell", "Instant buy"),
        "Bazaar prices", "Which bazaar price the slayer profit, Double or Nothing, the dungeon profit and the storage value use. Instant buy (what you'd get with a sell offer) is SkyHanni's default too; instant sell is what you get selling right away. Items not on the bazaar use lowest BIN."
    )
    val panelLevel = panelLine("level", true, "Slayer level", "Your slayer level and the XP to the next one (from Hypixel's message after a kill).")
    val slayerResetSession = action(
        "slayer.resetSession", Category.SLAYERS, "Slayer session", "Reset",
        "Starts a new session: the running quest time, bosses this session and bosses per hour count from now. While the slayer panel is shown, the same buttons sit right under it when you open your inventory. Commands: /ka session pause, continue, reset."
    ) { cz.kloron.addons.slayer.Slayer.resetSession() }
    val slayerPauseSession = action(
        "slayer.pauseSession", Category.SLAYERS, "Pause or continue the session", "Pause / Continue",
        "Pause stops the quest, spawn and session times until you hit a mob of your slayer, your quest progresses or you continue here. Not during a boss fight, which always counts as slaying."
    ) { cz.kloron.addons.slayer.Slayer.togglePause() }
    val slayerIdleSeconds = slider(
        "slayer.idleSeconds", Category.SLAYERS, 10, 0, 120,
        "Pause timers when idle", "When nothing happens for this long (no quest progress, no boss), the quest time, the spawn time and the session (bosses per hour) stop counting until you go on, so going AFK doesn't spoil your averages, and the slayer panel hides (also in your inventory) until quest progress, a hit on a mob of your slayer, a new quest or a boss. It also hides after you switch islands. 0 = never pause.", " s"
    ).apply { enabledWhen = { slayers.value }; disabledHint = "Turn on \"Slayer helper\" first." }
    val helmetPanel = toggle(
        "helmet.panel", Category.SLAYERS, false,
        "Double or Nothing tracker", "A panel like the slayer one while you wear the Double or Nothing helmet: drops doubled and deleted with their value, your profit or loss and the most valuable drop doubled and deleted, by source, for this session or in total. Hidden while you wear another helmet. Values use public prices (bazaar, else lowest BIN), downloaded only while you use the helmet. Move it with \"Edit HUD\"."
    )
    val helmetSource = choice(
        "helmet.source", Category.SLAYERS, 0, cz.kloron.addons.slayer.DoubleOrNothing.views,
        "Tracker shows", "Which drops the helmet panel counts: all, slayer drops, all mob drops, dungeon or Kuudra chests, experiments, frozen corpses or dyes. The source is told from where you are (the area, the menu you have open) and the item. Also switchable with the button under the panel in your inventory."
    ).apply { enabledWhen = { helmetPanel.value }; disabledHint = "Turn on \"Double or Nothing tracker\" first." }
    val helmetView = choice(
        "helmet.view", Category.SLAYERS, 0, listOf("Session", "Total"),
        "Session or total", "Session: since you started the game or your last reset. Total: everything since you have used the tracker, saved between games."
    ).apply { enabledWhen = { helmetPanel.value }; disabledHint = "Turn on \"Double or Nothing tracker\" first." }
    val helmetDrops = slider(
        "helmet.drops", Category.SLAYERS, 3, 0, 20,
        "Items listed", "The items the helmet doubled and deleted for the tracker you picked, with their value, most valuable first: this many per list, the rest in one line. Shown in a second panel (\"Double or Nothing drops\", move it with \"Edit HUD\"), or in the helmet panel with \"Compact\". 0 hides them. In your inventory the helmet panel shows this many rows per list (at least 3) and scrolls through all of them."
    ).apply { enabledWhen = { helmetPanel.value }; disabledHint = "Turn on \"Double or Nothing tracker\" first." }
    val helmetListShow = choice(
        "helmet.listShow", Category.SLAYERS, 0, listOf("Both", "Doubled", "Deleted"),
        "List shows", "Which items the list shows: the doubled and the deleted ones, only the doubled or only the deleted."
    ).apply { enabledWhen = { helmetPanel.value }; disabledHint = "Turn on \"Double or Nothing tracker\" first." }
    val helmetCompact = toggle(
        "helmet.compact", Category.SLAYERS, false,
        "Compact", "One panel instead of two: the doubled and deleted items are listed at the bottom of the helmet panel."
    ).apply { enabledWhen = { helmetPanel.value }; disabledHint = "Turn on \"Double or Nothing tracker\" first." }
    val helmetReset = action(
        "helmet.reset", Category.SLAYERS, "Reset session", "Reset",
        "Starts a new helmet session (all-time totals stay). Command: /ka helmet reset."
    ) { cz.kloron.addons.slayer.DoubleOrNothing.resetSession() }
    val slayerMoveHud = action(
        "slayer.moveHud", Category.MENUS, "Edit HUD", "Edit HUD",
        "Opens the HUD editor: drag any KloronAddons panel, timer or alert where you want it, scroll over one to make it bigger or smaller, Shift + scroll to make a panel see-through, Shift + right-click to hide its coloured edge, right-click to put it back. Also with /ka hud."
    )
    val slayerBests = action(
        "slayer.bests", Category.SLAYERS, "Personal bests", "Show in chat",
        "Your fastest kill (PB), average kill time and number of kills for every slayer boss and tier, in chat. Also with /ka pb. Your PB for the boss you are fighting is in the slayer panel."
    ) { net.minecraft.client.Minecraft.getInstance().gui.setScreen(null); cz.kloron.addons.slayer.Slayer.printBests() }
    val slayerSpawnAlert = toggle(
        "slayer.spawnAlert", Category.SLAYERS, true,
        "Boss spawn alert", "Big \"BOSS SPAWNED\" text in the middle of the screen when your boss appears, and \"QUEST FAILED\" when the quest fails."
    ).apply { enabledWhen = { slayers.value }; disabledHint = "Turn on \"Slayer helper\" first." }
    val slayerMinibossAlert = toggle(
        "slayer.minibossAlert", Category.SLAYERS, true,
        "Miniboss alert", "Big \"MINIBOSS\" text when Hypixel announces a slayer miniboss."
    ).apply { enabledWhen = { slayers.value }; disabledHint = "Turn on \"Slayer helper\" first." }
    val slayerSounds = toggle(
        "slayer.sounds", Category.SLAYERS, true,
        "Alert sounds", "Plays a short sound with the alerts and counts the last 3 seconds of a fire pillar. Also helps if you can't watch the screen all the time."
    ).apply { enabledWhen = { slayers.value }; disabledHint = "Turn on \"Slayer helper\" first." }
    val slayerTimes = toggle(
        "slayer.times", Category.SLAYERS, true,
        "Kill time in chat", "After each boss: \"Inferno Demonlord IV slain in 23.4s (best 19.1s) - spawned in 41.0s\". Times are kept per boss and tier."
    ).apply { enabledWhen = { slayers.value }; disabledHint = "Turn on \"Slayer helper\" first." }
    val slayerHighlightBoss = toggle(
        "slayer.highlightBoss", Category.SLAYERS, true,
        "Highlight your boss", "Marks your own boss (the one \"Spawned by\" you) in the style below - never through walls."
    ).apply { enabledWhen = { slayers.value }; disabledHint = "Turn on \"Slayer helper\" first." }
    val slayerBossColor = color(
        "slayer.bossColor", Category.SLAYERS, 0xFFF43F5E.toInt(),
        "Boss colour", "Colour of your boss's outline, box and line. The last one is Rainbow: it cycles through every colour. A Blaze boss shows its attunement colour instead.", highlightPresets
    ).apply { enabledWhen = { slayers.value && slayerHighlightBoss.value }; disabledHint = "Turn on \"Highlight your boss\" first." }
    val slayerHighlightMiniboss = toggle(
        "slayer.highlightMiniboss", Category.SLAYERS, true,
        "Highlight minibosses", "Marks slayer minibosses near you while you have a slayer quest - never through walls."
    ).apply { enabledWhen = { slayers.value }; disabledHint = "Turn on \"Slayer helper\" first." }
    val slayerMinibossColor = color(
        "slayer.minibossColor", Category.SLAYERS, 0xFFF59E0B.toInt(),
        "Miniboss colour", "Colour of the miniboss outline and box (the last one is Rainbow).", highlightPresets
    ).apply { enabledWhen = { slayers.value && slayerHighlightMiniboss.value }; disabledHint = "Turn on \"Highlight minibosses\" first." }
    val slayerHighlightStyle = choice(
        "slayer.highlightStyle", Category.SLAYERS, 2, listOf("Outline", "Box", "Outline and box"),
        "Highlight style", "How your boss, minibosses and the Sven T5 soul chief are marked. Outline is Minecraft's glow, shown only while you can see the mob. Box is a thick frame with a see-through fill that walls hide like any block."
    ).apply { enabledWhen = { slayers.value }; disabledHint = "Turn on \"Slayer helper\" first." }
    val slayerBoxWidth = slider(
        "slayer.boxWidth", Category.SLAYERS, 4, 1, 10,
        "Box line width", "How thick the box lines are."
    ).apply { enabledWhen = { slayers.value && slayerHighlightStyle.value != 0 }; disabledHint = "Pick a highlight style with a box first." }
    val slayerBoxFill = slider(
        "slayer.boxFill", Category.SLAYERS, 25, 0, 80,
        "Box fill", "How strongly the inside of the box is coloured. 0 leaves only the frame.", "%"
    ).apply { enabledWhen = { slayers.value && slayerHighlightStyle.value != 0 }; disabledHint = "Pick a highlight style with a box first." }
    val slayerLine = toggle(
        "slayer.line", Category.SLAYERS, true,
        "Line to your boss", "A line from your crosshair to your boss (or to the Sven T5 chief to hit), so you see at once where it is when it teleports. Only while nothing blocks your view to it. A key to turn it on and off can be set in Options > Controls."
    ).apply { enabledWhen = { slayers.value }; disabledHint = "Turn on \"Slayer helper\" first." }
    val slayerLineWidth = slider(
        "slayer.lineWidth", Category.SLAYERS, 4, 1, 10,
        "Line width", "How thick the line to your boss is."
    ).apply { enabledWhen = { slayers.value && slayerLine.value }; disabledHint = "Turn on \"Line to your boss\" first." }
    val slayerHideOthers = toggle(
        "slayer.hideOthers", Category.SLAYERS, false,
        "Hide other players' bosses", "Other players' slayer bosses and their name tags are not drawn, so you see your own. They are still there: you can still hit them by accident."
    ).apply { enabledWhen = { slayers.value }; disabledHint = "Turn on \"Slayer helper\" first." }
    val blazeAttunement = toggle(
        "slayer.blazeAttunement", Category.SLAYERS, true,
        "Attunement helper", "Inferno Demonlord: shows the attunement the demon you aim at needs (ASHEN, SPIRIT, AURIC, CRYSTAL) under the crosshair, and which dagger to use. Your boss's outline, box and line take the colour of that attunement. You switch daggers yourself."
    ).apply { enabledWhen = { slayers.value }; disabledHint = "Turn on \"Slayer helper\" first." }
    val miningAbility = toggle(
        "mining.ability", Category.MINING, false,
        "Pickaxe ability timer", "In the mines (Dwarven Mines, Crystal Hollows, Mineshafts, Gold Mine, Deep Caverns): a panel with your pickaxe ability and its cooldown, READY when you can use it again. Read from Hypixel's chat messages; move it with \"Edit HUD\"."
    )
    val miningAbilityAlert = toggle(
        "mining.abilityAlert", Category.MINING, true,
        "Alert when ready", "A title and a ping when your pickaxe ability is ready again."
    ).apply { enabledWhen = { miningAbility.value } }
    val miningForge = toggle(
        "mining.forge", Category.MINING, false,
        "Forge overlay", "Your forge slots and how long each has left, read when you open The Forge (counts from the moment you put something in) or from the Forge widget in the tab list. Remembered between games, keeps counting down on other islands, READY when done; move it with \"Edit HUD\"."
    )
    val miningForgeNotify = toggle(
        "mining.forgeNotify", Category.MINING, true,
        "Chat message when done", "A chat message with a ping when an item in your forge is done (\"Forge: Umber Plate is done!\"), wherever you are in SkyBlock."
    ).apply { enabledWhen = { miningForge.value } }
    private fun panelColor(key: String, cat: Category, what: String, name: String = "Panel colour") =
        color(key, cat, AUTO_COLOR, name, "Colour of the $what panel's title and its edge. A = its own colour.", panelPresets)
    val slayerPanelColor = panelColor("slayer.panelColor", Category.SLAYERS, "slayer")
    val slayerProfitColor = panelColor("slayer.profitColor", Category.SLAYERS, "slayer profit", "Profit panel colour")
    val helmetPanelColor = panelColor("helmet.panelColor", Category.SLAYERS, "Double or Nothing")
    val helmetDropsColor = panelColor("helmet.dropsColor", Category.SLAYERS, "Double or Nothing drops", "Drops panel colour")
    val dungeonProfit = toggle(
        "dungeon.profit", Category.DUNGEONS, false,
        "Dungeon tracker", "The switch for the whole tracker: off = no panel and nothing is counted. A panel with the runs you started on this floor and what its reward chests bring: the items, what Double or Nothing doubled or deleted, minus the chest prices, Kismet Feathers and Dungeon Chest Keys, per chest and in all. Works for chests opened after the run and at Croesus. Values use public prices (\"Bazaar prices\" in Slayers), so they are estimates. Move it with \"Edit HUD\"."
    )
    val dungeonChat = toggle(
        "dungeon.chat", Category.DUNGEONS, true,
        "Profit of each chest", "Writes in your chat what a dungeon chest you opened was worth after its costs. Only you see it."
    ).apply { enabledWhen = { dungeonProfit.value }; disabledHint = "Turn on \"Dungeon tracker\" first." }
    val dungeonWhere = choice(
        "dungeon.where", Category.DUNGEONS, 0, listOf("Dungeons & menus", "Chest menus only"),
        "Show panel in", "Dungeons & menus: in dungeons, the Dungeon Hub and the menus of dungeon chests. Chest menus only: just while Croesus' menu or a dungeon chest is open. Runs and chests are counted either way."
    )
    val dungeonTimes = toggle(
        "dungeon.times", Category.DUNGEONS, false,
        "Average run time", "Adds the average time of your finished runs on this floor to the dungeon panel, from the time Hypixel shows at the end of a run. Every floor in chat: /ka dungeon."
    ).apply { enabledWhen = { dungeonProfit.value }; disabledHint = "Turn on \"Dungeon tracker\" first." }
    val dungeonView = choice(
        "dungeon.view", Category.DUNGEONS, 0, listOf("Session", "Total"),
        "Session or total", "Session: since you started the game or your last reset. Total: everything since you have used the tracker, saved between games. Reset the total with the button under the panel (in Croesus' menu, or your inventory while the panel shows) or /ka dungeon resettotal."
    )
    val dungeonFloors = choice(
        "dungeon.floors", Category.DUNGEONS, 0, listOf("This floor", "All floors"),
        "Panel shows", "This floor: the one you are on, or the last one you played or opened a chest from. All floors: everything together."
    )
    val dungeonReset = action(
        "dungeon.reset", Category.DUNGEONS, "Reset session", "Reset",
        "Starts a new dungeon session (the total stays). Command: /ka dungeon reset."
    ) { cz.kloron.addons.dungeon.Dungeons.resetSession() }
    val dungeonColor = panelColor("dungeon.panelColor", Category.DUNGEONS, "dungeon")
    val pickaxeColor = panelColor("mining.abilityColor", Category.MINING, "pickaxe ability")
    val forgeColor = panelColor("mining.forgeColor", Category.MINING, "forge")
    val miningFiesta = toggle(
        "mining.fiesta", Category.MINING, false,
        "Fiesta Flask timer", "How long your Fiesta Flask has left, read from the \"Active Effects\" at the bottom of the tab list. Hypixel counts it down only during a Mining Fiesta, so it shows \"paused\" otherwise. Move it with \"Edit HUD\"."
    )

    val guideOpen = action(
        "guide.open", Category.MENUS, "Guides", "Open",
        "Checklists of what to have for a part of the game, e.g. the most Magic Find for slayers: tick what you have and see what it adds up to. Also /ka guide."
    ) { net.minecraft.client.Minecraft.getInstance().gui.setScreen(cz.kloron.addons.guide.GuideScreen()) }
    val guideDetect = toggle(
        "guide.detect", Category.MENUS, false,
        "Detect what I have", "Guides tick by themselves what the mod can see: buffs in the tab list, the mayor's perks, your Gummy Bear, items in your inventory and storage, your Accessory Bag once you open it, and the Flat Bonuses of a stat in the stats menu. The rest you tick yourself."
    )
    val guideCommunity = toggle(
        "guide.community", Category.MENUS, false,
        "Community guides", "Also shows guides by other players, each approved by the mod's author. Loads the list from GitHub; nothing about you is sent."
    )
    val eventNotify = toggle(
        "events.notify", Category.WORLD, false,
        "Event notifier", "A title and a chat message before a SkyBlock event starts. Pick the events below. It looks like your chat alerts (style, sound and colour in Chat). Loads the current mayor from Hypixel's public data; nothing about you is sent."
    )
    val eventNotifyMinutes = slider(
        "events.minutes", Category.WORLD, 5, 1, 60,
        "Tell me before", "How many minutes before an event starts. Drag, or click the number and type it.", " min"
    ).apply { enabledWhen = { eventNotify.value }; disabledHint = "Turn on \"Event notifier\" first." }
    val eventNotifyStart = toggle(
        "events.start", Category.WORLD, true,
        "Also when it starts", "A second alert the moment the event starts."
    ).apply { enabledWhen = { eventNotify.value }; disabledHint = "Turn on \"Event notifier\" first." }
    val eventToggles = cz.kloron.addons.util.SkyBlockEvents.all.associateWith { e ->
        toggle("events.${e.key}", Category.WORLD, e.default, e.name, e.description)
            .apply { enabledWhen = { eventNotify.value }; disabledHint = "Turn on \"Event notifier\" first." }
    }

    /** The colour chosen for a HUD panel, or null for its own. */
    fun panelColorOf(e: cz.kloron.addons.ui.HudLayout.Element): Int? = when (e) {
        cz.kloron.addons.ui.HudLayout.slayerPanel -> slayerPanelColor
        cz.kloron.addons.ui.HudLayout.slayerProfit -> slayerProfitColor
        cz.kloron.addons.ui.HudLayout.helmet -> helmetPanelColor
        cz.kloron.addons.ui.HudLayout.helmetDrops -> helmetDropsColor
        cz.kloron.addons.ui.HudLayout.dungeon -> dungeonColor
        cz.kloron.addons.ui.HudLayout.pickaxe -> pickaxeColor
        cz.kloron.addons.ui.HudLayout.forge -> forgeColor
        else -> null
    }?.value?.takeIf { it != AUTO_COLOR }?.let { cz.kloron.addons.ui.Colors.live(it) }

    val blazeAttunementLabel = toggle(
        "slayer.blazeAttunementLabel", Category.SLAYERS, true,
        "Attunement on the boss", "Inferno Demonlord: writes the attunement your boss and each of its demons needs (ASHEN, SPIRIT, AURIC, CRYSTAL) and the hits its shield still takes in big letters of its colour right on them, only while you can see them."
    ).apply { enabledWhen = { slayers.value }; disabledHint = "Turn on \"Slayer helper\" first." }
    val blazePillars = toggle(
        "slayer.blazePillars", Category.SLAYERS, true,
        "Fire pillar timer", "Big countdown until the nearest fire pillar explodes, with a sound for the last 3 seconds."
    ).apply { enabledWhen = { slayers.value }; disabledHint = "Turn on \"Slayer helper\" first." }
    val blazeDemonTimer = toggle(
        "slayer.blazeDemonTimer", Category.SLAYERS, true,
        "Demon timer", "When the Demonlord splits, a big countdown until its two demons land and can be hit. It learns the time from your own fights. Move it in the HUD editor, e.g. to the middle of the screen."
    ).apply { enabledWhen = { slayers.value }; disabledHint = "Turn on \"Slayer helper\" first." }
    val gummyBear = toggle(
        "slayer.gummyBear", Category.SLAYERS, false,
        "Gummy Bear timer", "How long your Re-heated Gummy Polar Bear lasts: an hour from the chat message when you eat one, and another hour for each one you eat before it ends. Works without a slayer quest and keeps counting while you are offline. Move it with \"Edit HUD\"."
    )
    val gummyBearPlace = choice(
        "slayer.gummyBearPlace", Category.SLAYERS, 0, listOf("Own panel", "Slayer panel"),
        "Gummy Bear timer place", "Its own small panel, or one more line in the slayer panel (then it shows only when that panel does)."
    ).apply { enabledWhen = { gummyBear.value }; disabledHint = "Turn on \"Gummy Bear timer\" first." }
    val blazeHideDaggerWarnings = toggle(
        "slayer.blazeHideWarnings", Category.SLAYERS, false,
        "Hide dagger warnings", "Hides \"Strike using the ... attunement on your dagger!\" and \"Your hit was reduced by Hellion Shield!\" in chat."
    ).apply { enabledWhen = { slayers.value }; disabledHint = "Turn on \"Slayer helper\" first." }
    val blazeHideFire = choice(
        "slayer.blazeHideFire", Category.SLAYERS, 0, listOf("Off", "During Blaze quests", "Always"),
        "Hide fire particles", "Flames, smoke, lava and ash particles are not drawn, nor fireballs, and in Blaze quests also the coloured attunement dust and sparkles (black, yellow, white, cyan). Clears the view in Blaze fights and raises FPS on the Crimson Isle. Torches and other blocks keep their flames."
    ).apply { enabledWhen = { slayers.value }; disabledHint = "Turn on \"Slayer helper\" first." }
    val svenSolver = toggle(
        "slayer.svenSolver", Category.SLAYERS, true,
        "Sven T5: soul chief", "Sven Packmaster T5: when the boss turns invisible and hides its soul in a chief wolf (Warrior, Ranger, Howling, Explosive), marks that chief with \"HIT\" above it and names it in the slayer panel. Found from where the invisible boss is and from its soul particles."
    ).apply { enabledWhen = { slayers.value }; disabledHint = "Turn on \"Slayer helper\" first." }
    val slayerSolverColor = color(
        "slayer.solverColor", Category.SLAYERS, 0xFF10B981.toInt(),
        "Sven T5 colour", "Colour of the soul chief's outline, box, line and the hint in the panel (the last one is Rainbow).", highlightPresets
    ).apply { enabledWhen = { slayers.value && svenSolver.value }; disabledHint = "Turn on \"Sven T5: soul chief\" first." }

    val commandKeys = toggle(
        "keys.commands", Category.INVENTORY, false,
        "Command keys", "Keys for /storage, /pets, /wardrobe, /sacks and /equipment. They have no key until you pick one in Options > Controls > KloronAddons. One key press sends the command once, only on Hypixel."
    )
    val infoFind = info(
        Category.INVENTORY, "Find an item",
        "Type /ka find <name> (for example /ka find hyperion) to list the Ender Chest pages, backpacks and sacks that hold the item, from what you have seen in them. Click a result to open that page. /ka items opens the item overview."
    )
    val infoTheme = info(
        Category.CUSTOM_THEME, "Share your theme",
        "/ka theme export copies your look (General, Custom Theme and Storage Style settings) as a short code. Friends paste it with /ka theme import <code>, or just /ka theme import to use the code from the clipboard."
    )

    // ---- Accessibility -----------------------------------------------------------------------
    val colorVision = choice(
        "access.colorVision", Category.ACCESS, 0, cz.kloron.addons.ui.Access.modeNames,
        "Colour vision", "Swaps the colours KloronAddons draws (rarities, fill bars, slayer texts) for ones you can tell apart. Red- or green-weak: blue, orange, yellow. Blue-weak: red, teal, pink. No colour: brightness steps and rarity letters."
    )
    val rarityLetters = toggle(
        "access.rarityLetters", Category.ACCESS, false,
        "Rarity letters", "Writes the rarity as a small letter in the bottom left corner of items with a rarity colour: C, U, R, E, L, M, D, S, VS. Works with \"Rarity colours\" in Item Overlays."
    )
    val thickOutlines = toggle(
        "access.thickOutlines", Category.ACCESS, false,
        "Thicker outlines", "Draws search matches and other outlines 2 pixels wide instead of 1, so they are easier to see."
    )
    val reduceMotion = toggle(
        "access.reduceMotion", Category.ACCESS, false,
        "Reduce motion", "Stops everything KloronAddons animates: window animations, the Pulse and Rainbow accent effects and the moving level colours."
    )
    val infoAccess = info(
        Category.ACCESS, "More options",
        "For high contrast menus pick the \"High Contrast\" theme in General. For level colours you can tell apart pick the \"Accessible\" colour set in Tab List. Minecraft's own Options > Accessibility has the narrator, text background and a high contrast mode for the rest of the game."
    )

    // features with several settings fold into one row in the menu (the master switch, if any, sits on that row)
    init {
        group("Accent colour", null, menuAccent, accentEffect, accentSecond, accentSpeed)
        group("Rarity colours", itemRarity, itemRarityStyle, itemRarityOpacity)
        group("Vanilla item models", vanillaItemModels, vanillaPaperItems)
        group("Item lock", itemLock, lockInPlace, lockMoveInMenus)
        group("Themed menus", themedMenus, themedMenusSource)
        group("Chat translator", chatTranslate, chatTranslateTo, chatTranslateKey)
        group("Copy chat messages", chatCopy, chatCopyKey)
        group("Chat alerts", chatAlerts, chatAlertsEdit, chatAlertStyle, chatAlertSound, chatAlertColor, chatAlertsTry)
        group("HUD panels", null, slayerMoveHud, hudOpacity, hudEdge, hudAlignItems, hideHudOnTab)
        group("Level colours", levelColors, levelColorSet, levelColorsChat)
        group("KloronAddons users", modUsers, showMe, showIcon)
        group("Name style", null, nameStyle, nameFont, nameColor1, nameColor2, styleRank)
        group("Enchanted books", itemBookTier, itemBookName)
        group("Buff ending warning", buffWarn, buffWarnMinutes)
        group("Dye drop animation", dyeDrop, dyeDropVolume, dyeDropTry)
        group("Guides", null, guideOpen, guideDetect, guideCommunity)
        group("Event notifier", eventNotify, eventNotifyMinutes, eventNotifyStart, *eventToggles.values.toTypedArray())
        group("Fullbright", fullbright, fullbrightStrength)
        group("Held item", null, heldItemEdit, heldItemSize, heldItemX, heldItemY, heldItemEmptyVanilla)
        group("Slayer HUD", slayerHud, slayerPanelInfo, panelQuestTime, panelPb, panelAvgKill, panelAvgSpawn, panelAvgQuest, panelLastKill, panelTotal, panelSession, panelPerHour, panelCocoons, panelLevel, slayerPanelColor, slayerIdleSeconds, slayerPauseSession, slayerResetSession, slayerBests)
        group("Slayer profit", panelProfit, profitView, panelDrops, priceSource, slayerProfitColor)
        group("Double or Nothing tracker", helmetPanel, helmetSource, helmetView, helmetDrops, helmetListShow, helmetCompact, helmetReset, helmetPanelColor, helmetDropsColor)
        group("Dungeon tracker", dungeonProfit, dungeonWhere, dungeonChat, dungeonTimes, dungeonView, dungeonFloors, dungeonReset, dungeonColor)
        group("Alerts and sounds", null, slayerSpawnAlert, slayerMinibossAlert, slayerSounds, slayerTimes)
        group("Boss and miniboss highlight", null, slayerHighlightBoss, slayerBossColor, slayerHighlightMiniboss, slayerMinibossColor, slayerHighlightStyle, slayerBoxWidth, slayerBoxFill, slayerHideOthers)
        group("Line to your boss", slayerLine, slayerLineWidth)
        group("Pickaxe ability", miningAbility, miningAbilityAlert, pickaxeColor)
        group("Forge", miningForge, miningForgeNotify, forgeColor)
        group("Blaze", null, blazeAttunement, blazeAttunementLabel, blazePillars, blazeDemonTimer, gummyBear, gummyBearPlace, blazeHideDaggerWarnings, blazeHideFire)
        group("Sven solver", svenSolver, slayerSolverColor)
    }

    /** Custom names of storage pages, keyed by page index (0-8 ender chest, 9+ backpacks). */
    val pageNames = mutableMapOf<Int, String>()

    /** Locked items (SkyBlock item UUIDs) and locked player-inventory slots (0-8 hotbar, 9-35 inventory). */
    val lockedItems = mutableSetOf<String>()

    /** The name this installation put on the public user list ("Show me to other users"), if any. */
    var listedAs: String? = null
    /** The name style the user list has for [listedAs]. */
    var listedStyle: String? = null
    val lockedSlots = mutableSetOf<Int>()

    /** Page icons as saved item data (decoded when a world is loaded), keyed by page index. */
    val pageIcons = mutableMapOf<Int, com.google.gson.JsonElement>()

    /** Settings the config file did not have when this version first started: what the last update added. */
    var newOptions: List<Option<*>> = emptyList()
        private set
    /** True after an update until the chat message about it was shown. */
    var updateNews = false

    // ---- definitions -----------------------------------------------------------------------
    enum class Category(val title: String, val icon: String) {
        GENERAL("General", "⚙"),
        CUSTOM_THEME("Custom Theme", "✎"),
        STORAGE("Storage", "▣"),
        STORAGE_STYLE("Storage Style", "✦"),
        ITEMS("Item Overlays", "◆"),
        INVENTORY("Inventory", "▤"),
        MENUS("Menus & HUD", "☰"),
        TAB("Tab List", "☺"),
        CHAT("Chat", "✉"),
        WORLD("World", "☀"),
        SLAYERS("Slayers", "⚔"),
        DUNGEONS("Dungeons", "☠"),
        MINING("Mining", "⛏"),
        ACCESS("Accessibility", "☻"),
    }

    sealed class Option<T>(val key: String, val category: Category, val default: T, val name: String, val description: String) {
        var value: T = default
        open fun set(v: T) { value = v }
        fun reset() = set(default)
        val isDefault get() = value == default
        var group: Group? = null

        /** Options that only matter when another option is set are shown greyed out otherwise. */
        var enabledWhen: () -> Boolean = { true }
        var disabledHint: String? = null
        val enabled get() = enabledWhen()
    }

    /** Settings of one feature, folded into one row in the menu; [master] turns the feature on and off. */
    class Group(val title: String, val master: Toggle?, val members: List<Option<*>>)

    private fun group(title: String, master: Toggle?, vararg rest: Option<*>) {
        val g = Group(title, master, listOfNotNull(master) + rest)
        check(g.members.all { it.category == g.members[0].category && it.group == null }) { title }
        g.members.forEach { it.group = g }
    }

    class Toggle(key: String, cat: Category, def: Boolean, name: String, desc: String) : Option<Boolean>(key, cat, def, name, desc)
    class Slider(key: String, cat: Category, def: Int, val min: Int, val max: Int, name: String, desc: String, val suffix: String) :
        Option<Int>(key, cat, def, name, desc) {
        override fun set(v: Int) { value = v.coerceIn(min, max) }
        fun format(v: Int = value) = "$v$suffix"
    }
    class ColorOption(key: String, cat: Category, def: Int, name: String, desc: String, val presets: List<Int>) : Option<Int>(key, cat, def, name, desc)
    /** A card with a button that opens something (no value to save). */
    class Action(key: String, cat: Category, name: String, desc: String, val button: String, val run: () -> Unit) : Option<Unit>(key, cat, Unit, name, desc)
    /** A card with text only, no control (tips about keys and commands). */
    class Info(key: String, cat: Category, name: String, desc: String) : Option<Unit>(key, cat, Unit, name, desc)
    class Choice(key: String, cat: Category, def: Int, val labels: List<String>, name: String, desc: String) : Option<Int>(key, cat, def, name, desc) {
        override fun set(v: Int) { value = Math.floorMod(v, labels.size) }
        val label get() = labels[value]
    }

    /** A key or mouse button with Shift / Ctrl / Alt, saved like "shift+key.mouse.left"; set in the menu by pressing it. */
    class Bind(key: String, cat: Category, def: String, name: String, desc: String) : Option<String>(key, cat, def, name, desc) {
        private fun parts() = value.split('+')
        fun matches(k: com.mojang.blaze3d.platform.InputConstants.Key, mods: Int) = encode(k, mods) == value
        val label: String get() {
            val p = parts()
            val key = com.mojang.blaze3d.platform.InputConstants.getKey(p.last()).displayName.string
            return (p.dropLast(1).map { it.replaceFirstChar(Char::uppercase) } + key).joinToString(" + ")
        }
        companion object {
            /** Ctrl, Shift and Alt only (not Caps / Num Lock), always in that order. */
            fun encode(k: com.mojang.blaze3d.platform.InputConstants.Key, mods: Int) =
                listOfNotNull("ctrl".takeIf { mods and 2 != 0 }, "shift".takeIf { mods and 1 != 0 }, "alt".takeIf { mods and 4 != 0 }, k.name).joinToString("+")
        }
    }

    private fun bind(key: String, cat: Category, def: String, name: String, desc: String) = Bind(key, cat, def, name, desc).also(options::add)
    private fun toggle(key: String, cat: Category, def: Boolean, name: String, desc: String) = Toggle(key, cat, def, name, desc).also(options::add)
    private fun slider(key: String, cat: Category, def: Int, min: Int, max: Int, name: String, desc: String, suffix: String = "") =
        Slider(key, cat, def, min, max, name, desc, suffix).also(options::add)
    private fun color(key: String, cat: Category, def: Int, name: String, desc: String, presets: List<Int> = colorPresets) =
        ColorOption(key, cat, def, name, desc, presets).also(options::add)
    private fun info(cat: Category, name: String, desc: String) = Info("info.${name.lowercase().replace(' ', '_')}", cat, name, desc).also(options::add)
    private fun panelLine(id: String, def: Boolean, name: String, desc: String) =
        toggle("slayer.panel.$id", Category.SLAYERS, def, name, desc).apply {
            enabledWhen = { slayers.value && slayerHud.value }; disabledHint = "Turn on \"Slayer panel\" first."
        }
    private fun action(key: String, cat: Category, name: String, button: String, desc: String, run: () -> Unit = { cz.kloron.addons.ui.HudEditorScreen.open() }) =
        Action(key, cat, name, desc, button, run).also(options::add)
    private fun choice(key: String, cat: Category, def: Int, labels: List<String>, name: String, desc: String) =
        Choice(key, cat, def, labels, name, desc).also(options::add)

    // ---- persistence -----------------------------------------------------------------------
    // Every feature switch defaults to off in its declaration (only the update check is on), so a new
    // player, "Reset all" and an option added in a later version all start off. A new feature must too.
    fun load() {
        if (!Files.exists(file)) return save()
        try {
            val root = JsonParser.parseString(Files.readString(file)).asJsonObject
            // before the loop, so a broken value further down can't lose it
            val updated = root.get("version")?.asString != KloronAddons.VERSION
            val newKeys = root.getAsJsonArray("newOptions")?.map { it.asString } ?: emptyList()
            newOptions = options.filter { it !is Info && it !is Action && if (updated) !root.has(it.key) else it.key in newKeys }
            updateNews = updated || root.get("updateNews")?.asBoolean == true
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
                    is Bind -> option.set(el.asString)
                    is Info, is Action -> {}
                }
            }
            // before 1.9.2 the alert colour's default was not one of its swatches
            if (chatAlertColor.value == 0xFFFFAA00.toInt()) chatAlertColor.reset()
            // 1.8.x had a "Rainbow boss" switch: now a colour
            if (root.get("slayer.bossRainbow")?.asBoolean == true) slayerBossColor.set(RAINBOW)
            if (root.has("hudLayout")) cz.kloron.addons.ui.HudLayout.load(root.getAsJsonObject("hudLayout"))
            else {
                // 1.6.0 kept the slayer panel position as two sliders
                val p = cz.kloron.addons.ui.HudLayout.slayerPanel
                root.get("slayer.hudX")?.let { p.x = (it.asInt / 100f).coerceIn(0f, 1f) }
                root.get("slayer.hudY")?.let { p.y = (it.asInt / 100f).coerceIn(0f, 1f) }
            }
            root.getAsJsonObject("pageNames")?.entrySet()?.forEach { (k, v) ->
                k.toIntOrNull()?.let { pageNames[it] = v.asString }
            }
            root.getAsJsonObject("pageIcons")?.entrySet()?.forEach { (k, v) ->
                k.toIntOrNull()?.let { pageIcons[it] = v }
            }
            root.getAsJsonArray("lockedItems")?.forEach { lockedItems += it.asString }
            root.getAsJsonArray("lockedSlots")?.forEach { lockedSlots += it.asInt }
            root.getAsJsonArray("chatAlerts")?.forEach { e ->
                val o = e.asJsonObject
                cz.kloron.addons.util.ChatAlerts.rules += cz.kloron.addons.util.ChatAlerts.Rule(o.get("match").asString, o.get("title")?.asString ?: "")
            }
            cz.kloron.addons.slayer.GummyBear.endsAt = root.get("gummyEnd")?.asLong ?: 0L
            listedAs = root.get("listedAs")?.takeIf { it.isJsonPrimitive }?.asString
            listedStyle = root.get("listedStyle")?.takeIf { it.isJsonPrimitive }?.asString
            // turns the update check on once for everyone (new players got it off); turning it off later stays off
            if (!root.has("updateCheckOnce")) { updateCheck.set(true); save() }
            else if (updated) save()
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
                is Bind -> root.addProperty(option.key, option.value)
                is Info, is Action -> {}
            }
            root.add("hudLayout", cz.kloron.addons.ui.HudLayout.save())
            root.add("pageNames", JsonObject().apply { pageNames.toSortedMap().forEach { (k, v) -> addProperty(k.toString(), v) } })
            root.add("pageIcons", JsonObject().apply { pageIcons.toSortedMap().forEach { (k, v) -> add(k.toString(), v) } })
            root.add("lockedItems", com.google.gson.JsonArray().apply { lockedItems.sorted().forEach { add(it) } })
            root.add("lockedSlots", com.google.gson.JsonArray().apply { lockedSlots.sorted().forEach { add(it) } })
            root.add("chatAlerts", com.google.gson.JsonArray().apply {
                cz.kloron.addons.util.ChatAlerts.rules.forEach { r -> add(JsonObject().apply { addProperty("match", r.match); addProperty("title", r.title) }) }
            })
            root.addProperty("gummyEnd", cz.kloron.addons.slayer.GummyBear.endsAt)
            listedAs?.let { root.addProperty("listedAs", it) }
            root.addProperty("updateCheckOnce", true)
            root.addProperty("version", KloronAddons.VERSION)
            root.addProperty("updateNews", updateNews)
            root.add("newOptions", com.google.gson.JsonArray().apply { newOptions.forEach { add(it.key) } })
            listedStyle?.let { root.addProperty("listedStyle", it) }
            Files.createDirectories(file.parent)
            val tmp = file.resolveSibling("config.json.tmp")
            Files.writeString(tmp, gson.toJson(root))
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) {
            KloronAddons.LOGGER.error("Could not save config, changes are kept until the game closes", e)
        }
    }
}

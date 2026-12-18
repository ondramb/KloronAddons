# KloronAddons

[![Discord](https://img.shields.io/badge/Discord-join%20the%20server-5865F2?logo=discord&logoColor=white)](https://discord.gg/MWUa3jFdb7)

A client-side **Fabric** mod for **Hypixel SkyBlock** on **Minecraft 26.3**.
It gives your Ender Chest and backpacks one clean, searchable window and adds a set of
quality-of-life extras: an item overview of everything you own, search in every menu, item
lock, item overlays and ability cooldowns, themes for menus, tooltips and the scoreboard,
chat tweaks, new level colours, classic item textures, slayer helpers and accessibility options.

Everything is **off** when you first install the mod. Turn on what you like in the
settings: `/ka` (or `/kloronaddons`).

![Storage window](docs/images/storage.jpg)

---

## Features

### Storage window (Ender Chest + backpacks)
- All Ender Chest pages and backpacks in **one window**. Pages you don't have open are shown
  from what you saw last time.
- **Click a page** to open it (the mod sends `/enderchest N` or `/backpack N`, once per click).
- **Search** items across every page with `Ctrl+F`.
- **Rename** a page: right-click its name.
- **Page icons**: hold an item on your cursor and left-click a page name to use it as the
  page's icon; `Shift` + right-click the name removes it.
- **Page fill bar**: a thin bar under each name shows how full the page is (amber when almost
  full, red when full).
- **Window size** from 60 % to 140 %, independent of your GUI scale.
- `/ec` without a page number opens `/storage`, so you see every page at once
  (can be turned off). `/ec 3` still opens page 3.

### Themes
- 14 built-in themes: Midnight, Graphite, Abyss, Ocean, Frost, Forest, Amethyst, Sakura,
  Crimson, Ember, Mocha, Light, Paper, Mint.
- A **Custom** theme: pick your own background, slot and text colour and the contrast.
- The settings menu and the storage window can use different themes.
- **Accent effect**: Static, Pulse (fades between two colours) or Rainbow.
- Slot styles (Classic, Tiles, Outline), window opacity, corner style, animations.
- In the settings menu a feature with several settings is one row: click it to unfold its
  settings, its on/off switch sits on that row. Descriptions are cut to two lines (hover for the
  rest). Search shows every matching setting.

![Settings menu](docs/images/settings.jpg)

### Item overlays
Shown in the storage window only, or in every menu.
- **Rarity colours** behind items (background, outline or corner style, adjustable strength).
- **Pet level** in the corner of pet items.
- **Dungeon stars**: gold for normal stars, red for master stars.
- **Enchanted book tier**: Sharpness VI shows as `6`.
- **Tier numbers**: minions, runes, potions and Kuudra keys (Cobblestone Minion XI = `11`,
  Burning Kuudra Key = `3`).
- **Ability cooldowns**: an item is greyed out while its ability is on cooldown, like a vanilla
  ender pearl, in the hotbar and every menu. The length comes from the item's description.

### Inventory
- **Item overview** (`Ctrl+O` or `/ka items`): everything in your Ender Chest, backpacks,
  sacks and inventory in one grid, added up per item. Sort by amount or name, search, and
  filter by where the items are. Hover an item to see where it is; click it to open that page.
  It uses what you have already seen (open your sacks once so they are counted).
- **Search in every menu**: `Ctrl+F` in any chest menu or your inventory opens a small search
  bar above it. Matching items are outlined, everything else is darkened.
- **Item lock**: hover an item and press `L` (change it in Options > Controls > KloronAddons).
  Items with a SkyBlock ID are locked themselves (gold padlock, it follows the item); other items
  lock the inventory slot they are in (blue padlock, shown also on the empty slot, so moving the
  item out of it unlocks it). Locked items can't be dropped (`Q` or clicking outside the menu),
  sold to NPC shops or salvaged. By default you can still move them into chests, backpacks
  and the trade menu, and they stay locked there; this can be turned off. A blocked click is
  simply not sent; the mod never moves items for you.
- `/ka find <item>` lists the pages, backpacks and sacks that hold an item; click a result to
  open it.

| Item overview | Search in every menu |
|---|---|
| ![Item overview](docs/images/item-overview.jpg) | ![Search in a menu](docs/images/menu-search.jpg) |

### Vanilla item textures
SkyBlock items look the way they did before Hypixel's SkyBlock resource pack:
- weapons and tools are normal Minecraft items again (a Hyperion is an iron sword),
- equipment, Forge items and other heads get their old head texture,
- 8,400+ items are built into the mod, no other mod is needed,
- brand-new items that are not in the list yet keep their pack texture (or show as paper).

Works in menus, the hotbar and your hand. It only changes what you see: the resource pack
stays loaded and nothing is sent to the server.

### Menus & HUD
- **Themed chest menus**: every chest menu (SkyBlock menu, bazaar, auction house, ...) is
  drawn in your theme instead of the grey chest texture. Clicking works exactly as before.
- **Themed tooltips** and a **themed scoreboard**.
- **Short numbers**: `1,250,000` becomes `1.25M` on the scoreboard and, if you want, in item
  descriptions.

### Chat
- **Copy chat messages**: right-click a message in chat to copy its text (no colours, no timestamp).
- **Chat translator** (off by default): Shift-click a message in chat to translate it into the
  language you pick; the translation shows under it, with who wrote it kept as it is (hover it for
  the original). Only the one message you click is sent, to Google Translate. Shift-clicking a
  player name still puts it into the chat box. Both keys can be changed in Chat to any key or
  mouse button, with Shift, Ctrl or Alt.
- **Chat alerts**: your own reminders. When a chat line contains your text (case ignored), a big
  title shows on your screen with a sound. Add them with the "Add" button in Chat or with
  `/ka alert add <text> | <title>` (the title is optional; without it your text shows), see and
  remove them with `/ka alert list`. Styles: big title, title with the screen edges blinking,
  a banner that drops in at the top, or a small line above the hotbar; ping, triple ping or bell;
  any colour or Rainbow. "Try" shows an example.
- **Compact chat**: a message that repeats within a minute replaces the old line with a
  counter, `(x3)`.
- **Timestamps** in front of messages.
- **Hide server switch messages** ("Sending to server ...", "Warping...", ...).

### World
- **Fullbright**: caves and the night are fully lit, with adjustable strength. Your own
  Brightness setting is not changed. A key to toggle it can be set in Options > Controls.
- **Infinite chat** (Chat): keeps the whole chat of this game (up to 50,000 messages) instead of
  the last 100, so you can scroll back to the start.
- **Hide fire on screen**: the flames over your view while you burn are not drawn.
- **Held item size** (10-200%) and position (towards the middle, up or down): set it in the
  **held item editor** (`/ka helditem`, World or the HUD editor's "Held item..." button) by dragging
  the item with the mouse and scrolling for its size, with the game visible. With an empty hand your
  arm stays where Minecraft puts it (optional).
- **Hit animation length** (100-400%): your arm swing when you hit or use an item takes longer.
- **Your size** in third person (25-300%).
- These change only how it looks to you: your hitbox, reach, camera and attack speed stay the same.

### Slayers
Off by default; turn on "Slayer helper" in the Slayers category. It reads your quest from the
scoreboard and Hypixel's chat lines, and bosses from their name tags.
- **Slayer panel**: the boss and tier in the slayer's colour, a progress bar to the boss and,
  during the fight, the boss timer as a bar against your personal best (PB). Pick the other lines
  yourself in Slayers: quest time, PB, average kill, average spawn, average quest, last kill,
  total kills, bosses this session, bosses per hour and your slayer level.
- **Mining** (in the Dwarven Mines, Crystal Hollows, Mineshafts, Gold Mine and Deep Caverns):
  a pickaxe ability panel with its cooldown (learns your real one, with Heart of the Mountain,
  Sky Mall and other reductions, from Hypixel's messages) and an alert when it is ready again.
  Entering a Glacite Mineshaft resets it to READY, like Hypixel does. Reads Hypixel's chat only.
- **Forge overlay**: your forge slots and the time each has left, read when you open The Forge
  or from the Forge widget in the tab list; remembered between games, counts down to the second
  anywhere and shows READY when done, with an optional chat message ("Forge: Refined Umber is done!").
  Each kill with a Gemstone Gauntlet in hand takes 1 second off the running slots, as it does on Hypixel.
- **Slayer profit**, a panel of its own next to the slayer one (move it with "Edit HUD"): coins
  made this session and per hour, or in total (every game with the mod, saved; switch with
  "Session | Total" under the panel in your inventory, Slayers >
  "Profit shows" or `/ka profit session|total`, reset the total with `/ka profit resettotal`). Items bought on the bazaar or auction house
  don't count. Click a drop in the panel in your inventory to edit its amount or remove it
  (both ask to confirm).
  Drops from chat (RARE DROP, VERY RARE DROP, ...) and items put in your sacks while on a quest,
  with what Double or Nothing doubled or deleted, minus the coins each boss cost to spawn (half
  while Aatrox's Slashed Pricing is on). Valued at bazaar prices, else lowest BIN; enchanted books
  by their real bazaar id (Duplex = Reiterate), runes by their auction id. Each drop is listed
  in its rarity colour with its value (how many lines: Slayers > "Profit: drops listed"), with
  mob coins and spawn costs, the session (or total slaying) time and the overall profit as the
  bottom line. It also shows while you are where a slayer's mobs live without a quest (only
  shown: the times start when you slay). Bazaar prices: instant buy (like SkyHanni) or instant
  sell, your choice in Slayers.
- **Alerts**: big "BOSS SPAWNED", "MINIBOSS" and "QUEST FAILED" texts with an optional sound.
- **Kill time in chat** after each boss, with your PB and the spawn time. Statistics are
  kept per boss and tier in `config/kloronaddons/slayer_stats.json`.
- **Personal bests** of every slayer boss and tier (PB, average, kills) in chat with `/ka pb`
  or "Personal bests" in Slayers.
- **Session controls** right under the slayer panel when you open your inventory while the panel
  is shown (a hidden panel and its buttons stay hidden there too; use `/ka` > Slayers instead): **Pause**
  stops the quest, spawn and session times until you hit a mob of your slayer, your quest progresses or you
  click **Continue**; **Reset** (click twice) starts the running quest, the session count and
  bosses per hour from zero. A boss fight always counts as slaying, so Pause does nothing during one. Also `/ka session pause`, `continue` and `reset`.
- **Pause when idle**: when nothing happens for 10 seconds (no progress, no hit on a mob of your
  slayer, no boss; adjustable, 0 = off) the times stop on their own, so going AFK doesn't spoil your averages, and the slayer
  panel hides until you slay again. It also hides after you switch islands.
- **Highlight your boss and minibosses** with an outline, a thick box with a see-through fill,
  or both (box width and fill adjustable). Never through walls: the outline shows only while you
  can see the mob and walls hide the box. Every highlight colour (boss, miniboss, Sven chief) can
  also be **Rainbow**: it cycles through all colours. **Hide other players' bosses** and their name tags (optional).
- **Line to your boss**: a line from your crosshair to your boss (or to the Sven T5 chief to
  hit), so you see at once where it went when it teleports behind you. Only while nothing blocks
  your view to it; width adjustable, and a key to turn it on and off (Options > Controls).
- **Inferno Demonlord**: the attunement your demon needs (ASHEN, SPIRIT, AURIC, CRYSTAL) under
  the crosshair, which dagger to use and whether you have to switch it. Only your own boss and its
  demons count, not other players' Demonlords next to you. Your boss's outline, box and line take
  the colour of that attunement. The attunement and the hits its shield still takes are also written in big
  letters right on your boss and each of its demons (only while you can see them). A countdown for the nearest fire pillar with a
  sound for the last 3 seconds, and one for when the demons of a split land and can be hit (it learns the time from your fights;
  move it anywhere, e.g. the middle of the screen, in the HUD editor). Optionally hide the dagger warnings in chat, fire particles (flames, lava, ash), blaze
  smoke, fireballs and the coloured attunement dust and sparkles (during Blaze quests or always) and the fire on your screen (World).
- **Double or Nothing tracker**: while you wear the Double or Nothing helmet (hidden with any
  other helmet), a panel like the slayer one shows the drops it doubled and deleted with their
  value, your profit or loss and the most valuable drop doubled and deleted. Trackers: all
  drops, slayer, mob drops, dungeon chests, Kuudra chests, experiments, frozen corpses or dyes
  (told from the area you are in, the menu you have open and the item), each for this session or
  in total. A second panel lists the items doubled and deleted for that tracker with their value,
  most valuable first (3 per list by default, the rest in one line; both lists, only the doubled
  or only the deleted items); with **Compact** the items are listed in the helmet panel instead.
  In your inventory the tracker is one panel you use with the mouse: pick the tracker from a
  list, switch Session / Total and Both / Doubled / Deleted, and scroll through every item with
  the mouse wheel, each list with its total.
  `/ka helmet reset` starts a new session.
- **Sven Packmaster T5**: while the boss is visible it is marked as usual; when it turns
  invisible and hides its soul in a chief wolf, that chief gets the box and outline and the
  line leads to it, and the panel says which one to hit. The chief is found from where the invisible boss
  is and from its soul particles; stunned chiefs are skipped. Every wolf is matched to its own
  name tag, so minibosses (Follower Soul, Primal Soul, ...) and other mobs crowding the fight
  don't throw it off.

![Slayer panel](docs/images/slayer-panel.png)

**HUD editor** (`/ka hud` or "Edit HUD" in Slayers): drag the slayer and profit panels, the
Double or Nothing panels, the attunement and dagger helper, the pillar timer and the alerts wherever you want them, scroll over one to make
it bigger or smaller, Shift + scroll to make a panel's background see-through (so you see what is
behind it), right-click to put it back. Positions are saved. In Menus & HUD > "HUD panels": how
solid every panel's background is, the coloured edge on their left side, and item lists with
the amounts in one column and the names lined up next to it.

You still do all the fighting: nothing is switched, aimed or clicked for you.

### Accessibility
- **Colour vision** modes for red-weak, green-weak, blue-weak and no colour vision: item rarity
  colours, the page fill bar and the slayer texts switch to colours you can tell apart.
- **Rarity letters** (C, U, R, E, L, M, D, S, VS) on items, so rarity is not shown by colour only.
- **Thicker outlines** for search matches, **Reduce motion** (stops all KloronAddons animations),
  a **High Contrast** menu theme and an **Accessible** level colour set.

### Shortcuts
- **Command keys** for `/storage`, `/pets`, `/wardrobe`, `/sacks` and `/equipment`. They have
  no key until you set one in Options > Controls > KloronAddons. One press = one command.
- **Share your theme**: `/ka theme export` copies a short code (only the look settings);
  `/ka theme import <code>` (or without a code, from the clipboard) applies it.

### Update check
When a newer KloronAddons version is released on GitHub, a chat message tells you once per game
start, with a link to the download. Can be turned off in General.

### Level colours (tab list and chat)
Hypixel's SkyBlock level colours stop at dark red (level 480). KloronAddons continues every
40 levels (520, 560, ... 760+) with one of **8 colour sets**: Classic, Neon, Pastel, Inferno,
Ocean, Royal, Metals and Galaxy. The highest tier is animated in every set. Shown in the tab
list and, if you want, in chat. Only you see these colours.

**KloronAddons users** (off by default): a small KloronAddons icon behind the names of players who also use
the mod. The list is downloaded when the game starts and again every 10 minutes, and only while
the option is on. The icon is drawn as a picture, so server resource packs can't change it.
Nothing about you is sent.

**Show me to other users** (off by default): adds your Minecraft name to the public list so
other users see the mark behind your name. To prove the account is yours, the request is
signed with your account's chat-signing key - the key Mojang gives every account and certifies
together with its UUID, the same one used to sign chat messages. The list service checks
Mojang's certificate and the signature, and looks up the current name of that UUID. Your login
token and private key never leave the game. Turn the option off and you are removed again.
The list service is a small Cloudflare Worker; its code is in [`worker/`](worker).

**Name style**: make your name in the tab list shine, flow or blink (Rainbow, Gold and Ice shimmer,
Fire, Toxic, Galaxy, Ocean, Red pulse, Blink), optionally bold or italic. You see it right away; with
"Show me to other users" on, only the short style code is added to your list entry, so other users
see it too (within about 15 minutes) and you see theirs. Frozen with "Reduce motion". `/ka users reload` (mod author only) loads the
list right away. Works in Skyblocker's tab list too, on the name tag above the player's head and
for their name in chat (animated, wherever it appears in a line). **Show my icon** off hides the icon behind your name, for others too. **Style my rank too** gives your rank (like [MVP+]) your name style as well. **Custom colours** lets your name flow between two colours of your choice (pick them in a colour picker or type a hex code; also
`/ka namecolor 7A00FF FF55FF`).

![Tab list with a level colour and the KloronAddons icon](docs/images/tab-list.png)

![Level colours](docs/images/level-colors.jpg)

---

## Discord
Join the [KloronAddons Discord](https://discord.gg/MWUa3jFdb7) for release announcements
(pick the Update Ping role to get notified), help, bug reports and suggestions.

## Install
1. Set up a **Minecraft 26.3 Fabric** instance with
   [Fabric API](https://modrinth.com/mod/fabric-api) and
   [Fabric Language Kotlin](https://modrinth.com/mod/fabric-language-kotlin).
2. Download `KloronAddons-<version>.jar` from the
   [Releases](../../releases) page and put it into the instance's `mods` folder
   (remove any older KloronAddons jar).
3. In game, type `/ka` to open the settings.

## Fair play
- The mod only changes **how** things are drawn. Every item move is a normal vanilla click on
  the real slot.
- It never acts on its own: no macros, auto-sorting or auto-clicking.
- Switching pages sends the same command you could type in chat, once per click,
  rate-limited to one every 350 ms.
- It downloads nothing from any API and only shows what you have already seen yourself.
  Exceptions: the optional "KloronAddons users" list (downloaded when the game starts and every
  10 minutes, only while that option is on; your name is sent only if you turn on "Show me to
  other users"), and the update check
  (on by default, can be turned off in General): once per game start it reads the public
  release list on GitHub, nothing about you is sent. And item prices for the Double or Nothing
  tracker and the slayer profit (Hypixel's public bazaar, lowest BIN from lb.tricked.pro, item
  names from Coflnet, the current mayor for Aatrox's discount), only once you wear that helmet, get a drop or
  the profit panel shows, then every 10 minutes; nothing about you is sent. And the optional chat
  translator (off by default): only the one chat message you Shift-click is sent to Google Translate.
- Item lock only ever *stops* a click or drop from being sent; it never clicks for you.
- The slayer helper only reads what the game already shows: outlines appear only on mobs you
  can see, boxes are hidden by walls, the line to your boss shows only while nothing blocks your
  view to it, and it never switches items, aims or attacks for you.
- Hypixel does not officially approve any mod. Using mods is always at your own risk.

## Building from source
Requires **JDK 25**.
```
./gradlew build      # jar in build/libs
./gradlew runClient  # offline test client (-Dkloron.dev=true treats any world as SkyBlock)
```

## Changelog
- **1.8.20**: Pickaxe ability timer fixes: entering a Glacite Mineshaft resets it to READY, and it no longer learns a wrong cooldown from Hypixel's late "is now available!" message, from right-clicks or from uses inside a mineshaft. Forge overlay: each kill with a Gemstone Gauntlet takes 1 second off the running slots. The mining profit tracker is removed.
- **1.8.19**: Fixed short numbers dropping a zero: 520,393,485 showed as "52M" (also 100M as "1M", 200k as "2k"). `/ka users reload` is now only for the mod author.
- **1.8.18**: Custom name colours get a colour picker with a hex field. New "Hide HUD while Tab is held" option (Menus & HUD) hides every KloronAddons panel, timer and alert while you hold Tab. The update check is now on for everyone (once; you can still turn it off). Fixed: after a cocoon (e.g. Sven T5) the late "QUEST COMPLETE" ended the timer of the next boss, which then restarted about 5 seconds late.
- **1.8.17**: Fixed: some tab list mods showed styled names as "<#7A00FF>D<#8104FF>e..." (name styles now go only to the vanilla and Skyblocker tab lists). New name styles: Sunset, Cherry shimmer, Mint, Royal, Aurora, Lava, Emerald shimmer, and Custom colours (`/ka namecolor <hex> [hex]` for any colour). "kloron addons" in chat is no longer styled as a player name.
- **1.8.16**: New SkyBlock level colours now also on the name tag above players' heads. New "Style my rank too" option: your rank (like [MVP+]) gets your name style in chat, the tab list and above your head (other users see it too).
- **1.8.15**: Name styles in chat are now animated like in the tab list and apply to every mention of a KloronAddons user in a line (e.g. "has joined"), not only to whoever writes.
- **1.8.14**: Name styles also on the name tag above a player's head and for their name in chat. New "Show my icon" option hides the KloronAddons icon behind your name (other users see that too).
- **1.8.13**: Name styles and the user icon now show in Skyblocker's tab list on SkyBlock, and name styles in tab lists of other mods. Fixed: names written with old colour codes (e.g. MVP++) got no style in some tab lists. New `/ka users reload` loads the user list and name styles right away.
- **1.8.12**: Fixed: players already on the user list were sent to the list again at every game start, and without a Mojang chat key got a "Could not add you" message although they were still listed.
- **1.8.11**: Name styles: animated colours (rainbow, shimmer, fire, pulse, blink...) and bold or italic for your name in the tab list, seen by other KloronAddons users when you are on the user list.
- **1.8.10**: Fixed: with a compact tab list from another mod (SkyHanni, SkyBlockAddons) your own name and other KloronAddons users' names disappeared from the tab list.
- **1.8.9**: Blaze demon timer is more exact: it ends the moment your demon first loses health (it can be hit before it reports landing) and learns that time.
- **1.8.8**: Blaze: a countdown until the Demonlord's two demons land and can be hit, movable in the HUD editor. Fixed: the forge overlay's last slot flickered when the tab list widget showed fewer slots than The Forge menu.
- **1.8.7**: New Mining category: a pickaxe ability timer (cooldown, READY alert), a forge overlay (from The Forge menu or the tab list widget, to the second, with a chat message when an item is done) and a mining profit panel (session / total, pause, reset, click items to edit or remove). Every HUD panel can have its own title and edge colour (sack items, value, profit per hour) in the mines. Click a drop in the slayer profit panel in your inventory to edit its amount or remove it, each asks to confirm. Fixed: items bought on the bazaar or auction house (or put into sacks by hand) counted as slayer drops.
- **1.8.6**: New: the attunement (ASHEN, SPIRIT, AURIC, CRYSTAL) and the hits its shield still takes are written in bold in its colour right on your Inferno Demonlord and each of its demons (Slayers > Blaze, "attunement on the boss"). Fixed: the slayer profit drop list in your inventory jumped back to the top after scrolling when the Total tab was shown. Fixed: in the Inferno Demonlord's demon phase a normal blaze standing behind the demon could be taken for your boss and glow in the attunement colour; the demon under your name tag is highlighted now.
- **1.8.5**: Fixed: the slayer profit panel showed the drops as worth 0 until your first kill (prices now load as soon as the panel shows). With REI: the Double or Nothing panel in your inventory is drawn above REI, the mouse wheel scrolls its lists instead of REI's, and if REI's item grid is where the panel would be, the panel moves to the other side of your inventory. New: **Chat translator** (Chat, off by default): Shift-click a chat message to translate it into your language. New: right-click a chat message to copy it. Both keys can be set to any key or mouse button. The slayer profit panel's drops scroll with the mouse wheel in your inventory.
- **1.8.4**: Fixed: the slayer profit panel did not show up in slayer areas when the sidebar showed the area with a different icon (a pin instead of "⏣"); it now also stays while the quest panel hides because you are idle. The Double or Nothing drop source reads the whole sidebar for the same reason. "Hide fire particles" now also hides the lava pops and drips, smoke and ash the game makes itself, the coloured attunement sparkles in Blaze quests, and fireballs. The user list tries again quietly (after 1 and 5 minutes) when the game had no chat key yet, instead of saying it failed right away. New: **Chat alerts** (Chat): your own reminders, a big title and a sound when a chat line contains your text; add them from the menu or with `/ka alert add <text> | <title>`, list and remove them with `/ka alert list`. Four styles (big title, title + flash, banner, action bar), three sounds and a colour. Double or Nothing: in your inventory the helmet tracker is one panel you use with the mouse: pick the source from a list, switch Session / Total and Both / Doubled / Deleted, and scroll through every doubled and deleted item with the mouse wheel, each list with its total.
- **1.8.3**: Fixed: spawn costs were charged only for the first boss when Hypixel started the next quest on its own; now every boss counts. Double or Nothing: switch Both / Doubled / Deleted under the panel in your inventory, and "Doubled only" / "Deleted only" also hide the other side's lines. Slayer profit: shows the session (or slaying) time, and shows up in slayer areas without a quest. HUD panels (Menus & HUD): background for all panels at once, the coloured edge can be turned off, item names lined up in a column. Theme codes only change look settings and change nothing if any value is broken. `/ka profit resettotal` asks you to run it again to confirm. Inferno Demonlord: when your boss splits into its demons, the line leads to the one you can hit now (first split: the wither skeleton first, second split: the pigman first). Wolf areas include the widened Park caves (Howling, Soul and Spirit Cave) and the Restless Cave on Galatea. Item lock: a locked item (gold padlock, follows the item) and a locked slot (blue padlock, also on the empty slot) look different, and locking tells you which one you got.
- **1.8.2**: Double or Nothing panel: best doubled and worst deleted first, then doubled, deleted and the profit; in Compact the items sit under the Doubled and Deleted lines (no repeated lines). See-through panels use light text, so it stays readable over the game. Rainbow is a colour choice for the boss, miniboss and Sven chief highlights (replaces the "Rainbow boss" switch). A key to turn the line to your boss on and off. "Empty hand stays normal": the held item position only moves an item or weapon. Settings menu: more compact (descriptions on two lines, hover for the rest; all slayer panel lines inside "Slayer HUD").
- **1.8.1**: Fixed: the buttons under the slayer, profit and Double or Nothing panels in your inventory did not react to clicks since 1.7.2 (Session / Total, the tracker picker, Pause, Reset), also with REI. Double or Nothing list: show both, only doubled or only deleted items. Every panel can be made see-through: Shift + scroll over it in the HUD editor. The helmet panel shows its profit below the best doubled and worst deleted drops. Right-click in the Item Overview search clears it again.
- **1.8.0**: Double or Nothing: a panel listing the items doubled and deleted (per tracker, session or total, in their rarity colours, 3 per list by default), or with "Compact" one panel with the list at the bottom. Held item editor: drag the item in your hand and scroll for its size, with the game visible (`/ka helditem`, also from the HUD editor). Hit animation length: a slower arm swing (looks only). Rainbow boss highlight. The arrow above the Sven chief is gone (the line still leads to it). Settings menu: features with several settings fold into one row you click to unfold.
- **1.7.3**: With REI installed, its item list and tooltips keep off the slayer, profit and Double or Nothing panels and their buttons in your inventory (they used to sit over the buttons).
- **1.7.2**: The buttons under the panels work with REI and other overlays (their clicks were caught before reaching the inventory) and stay in place when you switch: the panels keep their size, and the buttons stick to the panel's side. The panels are drawn above the potion effect list in your inventory. The profit panel and its Session | Total switch show also before you have any profit. Panels are built once per frame (faster with long lists).
- **1.7.1**: The slayer profit is a panel of its own (move it in the HUD editor), with a "Session | Total" switch under it in your inventory and the overall profit as its last line. Double or Nothing: the panel hides while you wear another helmet; trackers for all drops, slayer, mob drops, dungeon chests, Kuudra chests, experiments, frozen corpses and dyes, each for this session or in total (older totals stay under "All"). New installs start with every feature off.
- **1.7.0**: Slayer profit and profit per hour in the slayer panel (drops, sack items, Double or Nothing, minus spawn costs, half with Aatrox), for this session or in total across games (button under the panel in your inventory, `/ka profit`). Every drop listed with its value in its rarity colour, mob coins counted, instant buy prices by default like SkyHanni (or instant sell, in Slayers). Every boss's spawn cost counts, also one up when you join. The HUD editor shows your real panels. Held item size and position and your own size in third person (World). Infinite chat (Chat); compact chat no longer rebuilds the whole chat when it merges a line. The Double or Nothing panel shows your helmet's icon and name. New Double or Nothing tracker: a panel with the drops the helmet doubled and deleted this session, their value, your profit or loss, the most valuable doubled and deleted drop and all-time totals (`/ka helmet reset`). Inferno Demonlord: your boss's outline, box and line take the colour of the attunement it needs. "Hide fire particles" now also hides the thick smoke blazes give off and, in Blaze quests, the coloured attunement dust.
- **1.6.13**: The quest time and the session start with your first slaying (progress, a hit on a mob of your slayer, a new quest or a boss), not when you join the game. Timers pause and the panel hides after 10 seconds without slaying (was 1 minute; the setting is now in seconds, 0 to 120). A hidden panel stays hidden in your inventory too, with its buttons; pause, continue and reset are in `/ka` > Slayers and in `/ka session`. A pause you make keeps the panel shown, with Continue under it.
- **1.6.12**: The slayer panel comes back (and a paused session goes on) only when you hit a mob of your slayer (wolves for Sven, zombies for Revenant, ...), not any mob. Quest start, quest progress and a boss still bring it back too. Reset session also restarts the running quest time (during a boss fight only the session, so the kill keeps its spawn time), and Pause is refused during a boss fight, which always counts as slaying.
- **1.6.11**: The slayer panel hides when you're idle (same time as the timer pause) or after you switch islands, and comes back on quest progress, a hit or a boss. Your inventory still shows it with its session buttons.
- **1.6.10**: The Pause / Continue and Reset session buttons sit right under the slayer panel (while your inventory is open) instead of under the inventory, and follow the panel when you move it. Checked every screen in every theme and fixed what didn't look right: on the light themes the slayer panel is readable (darker slayer colours, no text shadow) and tooltips and the scoreboard keep a dark background, because Hypixel's white and grey text can't be read on a light one; the slayer panel no longer covers the storage window and other menus; on smaller screens every settings category fits next to "Reset all" and hints no longer cover the hotbar; the HUD editor's help bar moved to the top; a rarity letter no longer hides the first digit of a stack count ("64" looked like "54").
- **1.6.9**: Session controls under your inventory: pause and continue the slayer session (it also goes on by itself when you hit a mob or your quest progresses) and reset it. Quest, spawn and session times stop after a minute without progress (adjustable), so AFK time doesn't count.
- **1.6.8**: New slayer panel: clearer layout (boss in its slayer colour, progress bar, boss timer against your PB, values lined up) and you choose its lines in Slayers (quest time, PB, averages, last kill, total kills, session, per hour, slayer level). The dagger outline in the hotbar is gone. Blaze attunement and dagger helper only looks at your own boss and its demons, not at other players' Inferno Demonlords next to you, and only while your boss is up. Sven T5 helper no longer gets confused by minibosses (Follower Soul, Primal Soul, ...) or other mobs crowding the boss and the chiefs: each mob is matched to its own name tag every tick, and soul particles next to another mob don't count for a chief.
- **1.6.7**: Slayer timer fixed for Hypixel's current messages: the kill is taken from the moment the boss dies ("SLAYER QUEST COMPLETE!", the cocoon or the slayer kill healing), and the boss timer no longer keeps running into the next quest. Kill times and PBs are recorded again. PB for the boss you fight in the slayer panel, and `/ka pb` (or "Personal bests" in Slayers) lists the PBs of all slayers.
- **1.6.6**: The arrow to your boss is now a line from your crosshair to your boss (or the Sven T5 chief to hit), much easier to see; width adjustable. Vanilla item textures no longer turn ores and other world blocks Hypixel builds from items into their plain base block (a copper block instead of the ore). When joining the KloronAddons user list fails, the chat now says why and what to do.
- **1.6.5**: Arrow to your boss: when your boss (or the Sven T5 chief to hit) is beside or behind you, an arrow around the crosshair shows which way to turn - only while nothing blocks your view to it. Movable and resizable in the HUD editor.
- **1.6.4**: Sven T5 picks the right chief: while the boss is invisible it stays with the chief it possessed, so the chief right next to it is marked (as CaribouStonks does), and only the soul particles of the possessed chief count. Before, the chief the boss stood next to before vanishing was used, which was often wrong.
- **1.6.3**: Slayer bosses are found with Hypixel's new owner tag ("Name's SLAYER BOSS", also on the Sven T5 chiefs) as well as the old "Spawned by". Sven T5: the boss "Packmaster Soul" is told apart from the chiefs, and only your own chiefs are used. New minibosses Follower Soul and Primal Soul are highlighted.
- **1.6.2**: Sven Packmaster T5 helper rewritten: the boss and then the possessed chief are marked through the whole fight, the chief is picked more reliably (where the boss vanished, soul particles, stunned chiefs skipped, no flickering between chiefs). New highlight style for slayer mobs: outline, box or both, with box width and fill settings, and an arrow above the Sven chief.
- **1.6.1**: HUD editor (`/ka hud`, or "Edit HUD" in Slayers): move and resize the slayer panel, the Blaze attunement and dagger helper, the fire pillar timer and the slayer alerts with the mouse. Replaces the two panel position sliders (your old panel position is kept).
- **1.6.0**: New **Slayers** category: slayer panel with quest progress, boss timer and kill-time statistics, spawn/miniboss alerts, outline for your own boss and minibosses (only while visible), hiding other players' bosses, Inferno Demonlord attunement and dagger helper, fire pillar countdown, hiding fire particles and the fire overlay, and a Sven Packmaster T5 soul chief helper. New **Accessibility** category: colour-vision modes, rarity letters, thicker outlines, reduce motion, a High Contrast theme and an Accessible level colour set.
- **1.5.4**: The KloronAddons user icon in the tab list is now drawn as a picture instead of a text character, so it no longer turns into a Hypixel resource-pack icon in some lobbies. The user list is refreshed every 10 minutes, so new users show up without restarting the game.
- **1.5.3**: "Show me to other users" now works (verified with the account's Mojang-certified chat key instead of Mojang's session server, which the list service can't reach). The tab-list mark is now the KloronAddons icon. New update check tells you in chat when a newer version is on GitHub.
- **1.5.2**: "Show me to other users": join the KloronAddons user list from the settings (verified with Mojang, off by default, turn it off to be removed).
- **1.5.1**: Fullbright option (new "World" category) with a toggle key.
- **1.5.0**: item overview (`Ctrl+O`), search in every menu, item lock, tier numbers for minions / runes / potions / Kuudra keys, ability cooldowns, themed tooltips and scoreboard, short numbers, compact chat, timestamps, hiding server switch messages, command keys, `/ka find`, theme codes, KloronAddons users mark in the tab list. All new features are off by default. Settings reorganised into 10 categories.
- **1.4.2**: with "Vanilla item textures" on, blaze slayer daggers change with their attunement again: Ashen = stone, Auric = gold, Spirit = iron, Crystal = diamond sword.
- **1.4.1**: `Ctrl+F` in the storage window works even when another mod also uses `Ctrl+F` (`Cmd+F` on Mac). More colourful presets in the Custom Theme (navy, forest, purple, wine, brown; gold, sky, mint and pink text).
- **1.4.0**: "Vanilla item textures" works without other mods: every known SkyBlock item gets its old look, including head textures.
- **1.3.1**: items that are plain paper underneath keep their resource pack texture.
- **1.3.0**: "Vanilla item textures" option.
- **1.2.1**: 8 colour sets for the new level colours, with a preview.
- **1.2.0**: custom theme, accent effects, window size, page fill bar, page icons, item overlays, themed chest menus, new level colours. Settings split into 7 categories.
- **1.1.0**: 10 new colour themes.
- **1.0.0**: first version (storage window, settings menu).

## Credits
- The storage window is modelled on the storage overlay of
  [NoammAddons](https://github.com/Noamm9/NoammAddons) by Noamm (CC0).
- SkyBlock item list (old item looks) from [PackDisabler](https://github.com/Noamm9/PackDisabler)
  by Noamm (CC0), whose item data comes from
  [NotEnoughUpdates-REPO](https://github.com/NotEnoughUpdates/NotEnoughUpdates-REPO)
  (MIT, Copyright (c) 2020 Moulberry). See
  [THIRD_PARTY_NOTICES.txt](src/main/resources/kloronaddons/THIRD_PARTY_NOTICES.txt).

## License
KloronAddons is released into the public domain under [CC0 1.0](LICENSE).
The bundled item list keeps its own license (see Credits).

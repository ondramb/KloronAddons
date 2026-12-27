<div align="center">

# KloronAddons

**A clean, client-side quality-of-life mod for Hypixel SkyBlock**

Fabric · Minecraft 26.3 · open source (CC0)

[![Download](https://img.shields.io/github/v/release/ondramb/KloronAddons?label=Download&color=2ea44f)](../../releases/latest)
[![Discord](https://img.shields.io/badge/Discord-join%20the%20server-5865F2?logo=discord&logoColor=white)](https://discord.gg/MWUa3jFdb7)

![Storage window](docs/images/storage.jpg)

</div>

Open the settings with **`/ka`**. Almost everything starts **off**, so you turn on only what you want.

## Highlights

| Feature | What it does |
|---|---|
| **Storage window** | Every Ender Chest page and backpack in one searchable window |
| **Item overview** | Everything you own in one grid, `Ctrl+O` |
| **Item lock** | Press `L` on an item and it can't be dropped or sold |
| **Boss replay** | Watch your slayer boss again in 3D, from any side and at any speed, `/ka replays` |
| **Slayer helper** | Boss timer, PBs, profit per hour, boss highlight, Blaze and Sven helpers |
| **Dungeons** | Profit of every chest and average run time, by floor |
| **Mining** | Pickaxe ability timer and a forge overlay that counts to the second |
| **Themes** | 14 themes + your own, for menus, tooltips and the scoreboard |
| **Guides** | Checklists that add up what you have, like the maximum Magic Find for each slayer and Diana, `/ka guide` |
| **Event notifier** | Alerts before the SkyBlock events you pick |
| **Chat** | Translator, custom alerts, copy, compact chat, timestamps, Guild / Party / Co-op filter buttons |
| **Name styles** | Animated names and new level colours, seen by other users |

---

## Features

### Storage & inventory
- **One storage window**: all Ender Chest pages and backpacks together. Click a page to open it, `Ctrl+F` to search.
- **Page names and icons**: right-click a name to rename it, drop an item on it to set an icon. A fill bar shows how full each page is.
- **Item overview** (`Ctrl+O`): all your items from storage, sacks and inventory, added up. Click one to open its page.
- **Storage value** (off by default): what each page and your whole storage is worth, also in the item overview. An estimate from lowest BIN and bazaar prices, with upgrades like recombobulators, enchants, gems and master stars.
- **Search in every menu**: `Ctrl+F` in any chest menu outlines the matching items.
- **Item lock** (`L`): locked items can't be dropped, sold or salvaged, and with "Keep locked items in place" not even moved to another slot. The mod only blocks the click and never moves items itself.
- **`/ka find <item>`** tells you where an item is.
- **Attribute Menu**: Shift + left-click an attribute to open its shard on the bazaar.
- **Sign inputs**: a comma you type in Hypixel's price signs becomes a dot (`1,5m` → `1.5m`).

| Item overview | Search in every menu |
|---|---|
| ![Item overview](docs/images/item-overview.jpg) | ![Search in a menu](docs/images/menu-search.jpg) |

### Looks
- **14 themes** (Midnight, Ocean, Sakura, Light, ...) or a **Custom** one, with Static, Pulse or Rainbow accents.
- **Themed** chest menus, tooltips and scoreboard.
- **Item overlays**: rarity colours, pet levels, dungeon stars, book tiers with the enchant's short name (Sh, UW), minion tiers, and ability cooldowns that grey out the item.
- **Vanilla item textures**: SkyBlock items look like they did before the resource pack (8,400+ items built in).
- **Short numbers**: `1,250,000` → `1.25M`.
- **Music panel** (Windows): cover, title, artist and time of whatever plays on your PC (Spotify, a browser, ...), with previous, play / pause, next and that app's volume. Click it in your inventory or set keys in Controls.
- **Share your theme** with `/ka theme export` and `import`.

![Settings menu](docs/images/settings.jpg)

### Slayers
Turn on **Slayer helper** in the Slayers category.
- **Slayer panel**: progress bar, boss timer against your PB, averages, bosses per hour. You pick the lines.
- **Slayer profit**: drops, sack items and Double or Nothing results minus spawn costs, per session or in total. Click a drop to edit it.
- **Boss replay** (off by default): watch a boss again in 3D from any side, slowed down, from your own eyes or the boss's, wherever you are. Click [Watch] or [Save] in chat after the fight; `/ka replays` lists them. Nothing leaves your PC.
- **RNG Meter** (off by default): the drop you picked, how full the meter is and after how many bosses it is guaranteed, in its own panel or in the slayer panel.
- **Alerts**: BOSS SPAWNED, MINIBOSS, QUEST FAILED, plus your kill time in chat and **`/ka pb`** for every PB.
- **Boss highlight**: outline or box, never through walls, optionally Rainbow. A line from your crosshair leads to your boss.
- **Inferno Demonlord**: which attunement and dagger to use, written right on the boss, a fire pillar countdown and a demon landing timer.
- **Sven T5**: marks the chief wolf that holds the soul.
- **Pause, Reset and idle pause**, so AFK time doesn't spoil your averages.

Move every panel with the **HUD editor** (`/ka hud`): drag it, scroll to resize, Shift+scroll to make a panel see-through, Shift+right-click to hide its coloured edge.

![Slayer panel](docs/images/slayer-panel.png)

### Drops
- **RNG drop animations** (off by default): a big reveal with its own look and jingle for drops worth 50M or more (you pick the limit, the rarest ones always play) from dungeon chests, slayers, frozen corpses and nucleus runs. Now and then (1 in 20, you can change it) it also plays for the best item of an ordinary corpse or nucleus run. Chat stays hidden until it is over, so it doesn't spoil the drop. If your Double or Nothing helmet doubled or deleted the drop, the animation goes on and shows which. See them with `/ka rng`.
- **Drop history** (`/ka drops`): your rare drops from slayers, dungeon chests, frozen corpses and nucleus runs, how many bosses or runs each one took, and how long since the last one.
- **Sessions** (`/ka sessions`, on by default): every session of slayers, dungeons, corpses and nucleus runs is kept on your PC with its counts, time and profit. Filter by boss, floor or corpse, see the total of everything, and merge, edit or remove sessions, or a single boss or floor from one or from everything (with undo).
- **Graphs** (`/ka times`): the time and profit of each boss, run or corpse, for one session or all of them, the last 50 or everything.
- **Item goal** (`/ka goal`, then type any item): how much you have, what is missing and how long it takes with each thing you do, from your own averages or numbers you type in.
- **Double or Nothing tracker**: what your helmet doubled and deleted, and its worth. Click a drop in your inventory to edit or remove it.
- **Dye drop animation**: a big reveal in the dye's own colour when you drop a dye, on by default, with a jingle that fits Hypixel's own sound (its volume is a setting). Only for your own. Like the RNG drops it hides chat until it is over and has a second act for the Double or Nothing helmet; see it with `/ka dye` (or `/ka dye double`, `/ka dye nothing`).

### Dungeons
- **Dungeon tracker**: runs you started and chests you opened, by floor, with what Double or Nothing doubled or deleted, minus chest prices, Kismet Feathers and Dungeon Chest Keys. See the profit of each chest, per chest on average and in all, for this session or in total. The panel also shows in Croesus' menus (or only there, if you like), with buttons to switch and reset it.
- **Average run time** for every floor. `/ka dungeon` lists them all.
- **Best chest** at Croesus: the profit on every chest of a run before you open it, with the best one framed, and the runs that still have chests to open marked in the list.

### Mining
- **Corpse profit** (off by default): what your Vanguard, Tungsten, Umber and Lapis corpses brought, minus the keys. A key saved by the Resourceful perk costs nothing.
- **Nucleus run profit** (off by default): the loot of your Crystal Nucleus runs minus the Jungle Key, Precursor Apparatus and Goblin Egg, with your average run and profit per hour. `/ka mining` lists both.
- **Pickaxe ability timer**: learns your real cooldown and tells you when it's ready. Resets when you enter a Glacite Mineshaft.
- **Fiesta Flask timer**: how long your flask has left, paused outside a Mining Fiesta.
- **Forge overlay**: every forge slot counts down to the second, anywhere, and a chat message tells you when it's done. Gemstone Gauntlet kills take 1 second off each.

### Timers & warnings
- **Event notifier**: an alert before 24 SkyBlock events (Dark Auction, Spooky Festival, Traveling Zoo, elections, ...), including those of certain mayors. You pick which ones and how many minutes ahead.
- **Buff ending warning**: a title before your God Potion, Cookie Buff or a mixin runs out.
- **Ragnarock timer**: how long the Ragnarock Axe's strength lasts.
- **Gummy Bear timer**: how long your Re-heated Gummy Polar Bear lasts, in its own panel or as a line in the slayer panel. Eating another adds its hour.

### Guides (`/ka guide`)
- **Checklists** of what to have for a part of the game: tick what you own and see what it adds up to. Magic Find for every slayer, Magic Find and Tracking for Diana. Move its categories up or down with the arrows.
- **Dye rotation**: the dyes Vincent boosts this SkyBlock year (3x and 2x) and in the next 5, with the time each year starts.
- **Detect what I have** (optional) ticks buffs, mayor perks and items the mod can see by itself. Open Flat Bonuses of Magic Find or Tracking in `/stats` and it fills in the values from there.
- **Community guides** (optional): [submit yours](../../issues/new?template=guide.yml); it shows up in the mod once it is approved.

### Chat
- **Translator**: Shift-click a message to translate it (only that message goes to Google Translate).
- **Chat alerts**: show a big title with a sound when a line contains your text (`/ka alert add`).
- **Filter buttons** right above the chat: All, Guild, Party or Co-op only. Movable in the HUD editor.
- **Right-click to copy**, **compact chat** `(x3)`, **timestamps**, **infinite chat history**, and hiding server switch messages.

### World
- **Fullbright** with a toggle key.
- **`/praytorng`** spins a blue Star of David on your screen for 10 seconds, to Hava Nagila on note blocks. Only you see and hear it.
- **Held item size and position** (`/ka helditem`), slower hit animation, your size in third person.
- **Hide the fire** on your screen.

### Level colours & name styles
- **New level colours** above level 480 in 8 colour sets, in the tab list, chat and above heads.
- **KloronAddons users**: a small icon next to other users' names.
- **Name styles**: Rainbow, Shimmer, Fire, Galaxy, or your own two colours (`/ka namecolor`). Other users see them in tab, chat and above your head.

![Tab list with a level colour and the KloronAddons icon](docs/images/tab-list.png)

<details>
<summary>How "Show me to other users" works</summary>

It adds your Minecraft name (and your short style code) to a public list, so other users see your icon and style.
To prove the account is yours, the request is signed with your account's Mojang-certified chat-signing key.
Your login token and private key never leave the game. Turn the option off and you are removed.
The list service is a small Cloudflare Worker; its code is in [`worker/`](worker).
</details>

![Level colours](docs/images/level-colors.jpg)

### Accessibility & shortcuts
- **Colour vision** modes, **rarity letters**, thicker outlines, **Reduce motion**, and a High Contrast theme.
- **Command keys** for `/storage`, `/pets`, `/wardrobe`, `/sacks` and `/equipment` (set them in Controls).
- **Hide HUD while Tab is held**.
- **Update check**: tells you in chat when a new version is out. After you update, a link in chat (or `/ka new`) shows only the settings that version added.

---

## Install
1. Set up a **Minecraft 26.3 Fabric** instance with [Fabric API](https://modrinth.com/mod/fabric-api) and [Fabric Language Kotlin](https://modrinth.com/mod/fabric-language-kotlin).
2. Download the jar from [Releases](../../releases/latest) and put it into your `mods` folder, replacing any older KloronAddons jar.
3. Type **`/ka`** in game.

Join the **[Discord](https://discord.gg/MWUa3jFdb7)** for updates (pick the Update Ping role), help and suggestions.

## Fair play
- **Visual only**: no macros, no auto-clicking, no ESP through walls. Every click is yours.
- Commands it sends (like opening a storage page) are the same ones you could type, once per click.
- **Nothing about you is sent.** The only network use is:
  - the update check (GitHub)
  - item prices (Hypixel bazaar, lb.tricked.pro, Coflnet), only while sessions, a profit panel, the item goal or the storage value need them
  - the current mayor (Hypixel), only with the event notifier or guide detection on
  - community guides (GitHub), only when you turn them on
  - the opt-in user list
  - the opt-in translator, which sends only the message you click
- The Music panel, when you turn it on, runs a small PowerShell script from the jar (`media.ps1`, readable in the source) that reads what Windows says is playing. It works only on your PC.
- Hypixel doesn't officially approve any mod, so use mods at your own risk.

## Building from source
Requires **JDK 25**.
```
./gradlew build      # jar in build/libs
./gradlew runClient  # offline test client (-Dkloron.dev=true treats any world as SkyBlock)
```

## Changelog
- **1.14.0**: New boss replay (Slayers, off by default): watch your slayer boss again in 3D from any side, slowed down, from your own eyes or the boss's, wherever you are. After each boss click [Watch] or [Save] in chat. Your replays are in `/ka replays`: save, star, filter by boss or delete them. The last 10 are kept until you close the game, saved ones stay on your PC and should open in newer Minecraft versions too.
- **1.13.2**: New sessions (`/ka sessions`, on by default, saved only on your PC): every session of slayers, dungeons, corpses and nucleus runs with its counts, time and profit, and the total of everything. Merge, edit or remove them, with undo. New graphs of your times and profit (`/ka times`). New item goal (`/ka goal`): what you still need for an item and how long it takes at your own averages. New RNG Meter panel (Slayers): how full it is and after how many bosses the drop is guaranteed. New profit trackers for frozen corpses and nucleus runs (Mining). Fixed: Aatrox's half price for slayer quests wasn't recognised. Fixed: a slayer drop could count for the next boss, and a spawn could be charged twice. Fixed: Double or Nothing missed some books, pets and stacks over 999 in the dungeon tracker and drop history.
- **1.13.1**: A dye now takes over from any other drop animation, hides chat until it is over and has a second act when your Double or Nothing helmet doubles or deletes it (`/ka dye double`, `/ka dye nothing`). Slayer RNG drops from your RNG meter start their animation 1-2 seconds earlier, before chat can name the drop. Fixed: with "Vanilla item textures" on, fragged Blaze daggers didn't change with their attunement and 26 other fragged items could have the wrong look. Fixed: the attunement helper never said "ready" or "switch to ...".

<details>
<summary>Older versions</summary>

- **1.13.0**: New RNG drop animations (Drops, off by default): the rarest drops from dungeon chests, slayers, frozen corpses and nucleus runs get a big reveal, each place with its own look and sound, and a second act when your Double or Nothing helmet doubles or deletes the drop (try them with `/ka rng`). New drop history (`/ka drops`). New best chest at Croesus: the profit on every chest before you open it. The settings menu is sorted anew, with 12 categories. New `/praytorng`. Fixed: finished dungeon runs weren't counted when another mod replaced the summary at the end.
- **1.12.1**: Fixed: the dungeon panel stayed on screen with "Dungeon profit" off when "Average run time" was on. That switch is now called "Dungeon tracker" and turns the whole tracker on or off. New "Show panel in" setting: show it in dungeons and menus, or only while a dungeon chest menu is open.
- **1.12.0**: New dungeon tracker (Dungeons): runs started and chest profit by floor, counting what Double or Nothing doubled or deleted, chest prices, Kismet Feathers and Dungeon Chest Keys, plus the average run time of each floor (`/ka dungeon`). New storage value: what each page and your whole storage is worth, upgrades included. New guides: Magic Find and Tracking for Diana, and the dye rotation for this SkyBlock year and the next 5. Guides fill in their values when you open Flat Bonuses of Magic Find or Tracking in `/stats` (with Detect on), and their categories can be moved up and down. Item lock can keep locked items in place, so they can't be moved at all.
- **1.11.2**: The dye drop animation has a jingle, in tune with the sound Hypixel plays itself (volume in the settings, 0% = off), and `/ka dye` plays both. With "Vanilla item textures" on, bows show the drawing animation again. The translator understands languages typed in Latin letters, like Bulgarian, Russian or Greek.
- **1.11.1**: After an update, a link in chat (or `/ka new`) opens the settings with only what that version added, so you can decide right away what to turn on. Magic Find guide: the Four-leaf Clover counts toward the maximum, the Extremely Real Shuriken only when you tick it (owning one no longer ticks it), and the Coldfused dagger is gone because it gives no Magic Find anymore. The maximum for Blaze and Enderman is now 144.5.
- **1.11.0**: New dye drop animation: a big reveal in the dye's own colour when you drop a dye, on by default (see it with `/ka dye`). Slayer profit charges the right price for Voidgloom Seraph quests (it used the Inferno Demonlord's). The item overview sorts names from A to Z. Look fixes: long menu titles stay inside themed menus, guide checkboxes are visible on light themes, HUD panels overlap less where they start, and the Double or Nothing panel never cuts off a price.
- **1.10.0**: New guides (`/ka guide`): checklists that add up what you have, starting with the maximum Magic Find for each slayer, with optional detection and guides from other players once approved. New event notifier (World) for 24 SkyBlock events, each with its own switch. New All / Guild / Party / Co-op filter buttons above the chat, movable in the HUD editor. New Gummy Bear timer (Slayers), in its own panel or in the slayer panel.
- **1.9.3**: Blaze demon timer learns from every split, up and down (the server's timing varies), and starts at 2.3 s instead of 2.5 s. After a cocoon, the attunement and dagger helper show as soon as the next boss hatches. The slayer profit tracker counts drops, sack items and mob coins only while you slay, not while you mine or farm with a quest open. The Ragnarock timer also starts when you switch to your weapon right as the cast ends.
- **1.9.2**: The coloured edge can be hidden on one panel only (Shift + right-click it in the HUD editor). Double or Nothing drops are edited and removed with the same Edit / Remove menu as the slayer profit. On big GUI scales every settings category fits and the HUD editor's help wraps; its "Held item..." button moved next to "Reset all", off the profit panel. The Music panel follows the panel background setting, the Double or Nothing panel in your inventory takes your panel colour and reads well on light themes, pillar and demon timers follow Colour vision, sliders below zero can be typed. Feature switches start off and their settings start at sensible values (a new Slayer helper shows its panel and alerts). Ragnarock and Fiesta Flask timers start where they don't cover other timers.
- **1.9.1**: After a cocoon, the next boss is picked up as soon as it spawns: the Blaze attunement and dagger helper and the boss timer no longer start about 5 s late, and the profit tracker still counts that spawn's cost.
- **1.9.0**: New buff ending warning (Items): a title and a chat message when a God Potion, Cookie Buff or mixin from the tab list is about to end, with how many minutes before (1 by default). New in the Attribute Menu: Shift + left-click an attribute to open its shard on the bazaar. Ragnarock timer fixed: it starts at Hypixel's "CASTING" and shows big, like the demon timer. Options added in an update now start off, like everything for a new player. You can click a slider's number in the settings and type it.
- **1.8.24**: New Fiesta Flask timer (Mining): time left from the tab list, "paused" outside a Mining Fiesta. New Ragnarock timer (Items): the 10 s of strength after casting. The slayer panel counts cocooned bosses and mobs. The boss timer now starts when your boss appears, so times match other mods. Typing a comma on Hypixel's sign inputs (like the auction price) gives a dot. Enchanted book names are light purple.
- **1.8.23**: Double or Nothing tracker with REI: REI's item list no longer moves down for it, its buttons, list and scrollbars stay on top and work, and removing a drop works over REI's area too. Dungeon chest drops count as Dungeon chests also during a slayer quest.
- **1.8.22**: Blaze demon timer no longer runs about 0.3 s late. Double or Nothing tracker: click a drop in your inventory (twice) to remove it. The slayer profit tracker also shows in the Crypts. Enchanted book names are now two dark purple letters without a background (Sh, UW). The longer chat history works together with Chat Patches.
- **1.8.21**: New Music panel (Windows, off by default; Menus & HUD): cover, title, artist, time, previous / play-pause / next and the playing app's volume. Enchanted books show a short enchant name (Sha, UW, TC). Forge overlay: the forge menu's exact time now corrects a countdown that was a few seconds off, and a slot you just filled no longer disappears for a moment. Settings menu tidied: no more Shortcuts category (its options moved to Inventory and Custom Theme), new groups in Tab List, Slayers and Menus & HUD, shorter option names.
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

</details>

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

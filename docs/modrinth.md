**KloronAddons** is a clean, client-side quality-of-life mod for **Hypixel SkyBlock**.

Open the settings with **`/ka`**. Almost everything starts **off**, so you turn on only what you want.

![Storage window](https://raw.githubusercontent.com/ondramb/KloronAddons/main/docs/images/storage.jpg)

## Highlights

| Feature | What it does |
|---|---|
| **Storage window** | Every Ender Chest page and backpack in one searchable window |
| **Item overview** | Everything you own in one grid, `Ctrl+O` |
| **Item lock** | Press `L` on an item and it can't be dropped or sold |
| **Slayer helper** | Boss timer, PBs, profit per hour, boss highlight, Blaze and Sven helpers |
| **Mining** | Pickaxe ability timer and a forge overlay that counts to the second |
| **Themes** | 14 themes + your own, for menus, tooltips and the scoreboard |
| **Chat** | Translator, custom alerts, copy, compact chat, timestamps |
| **Name styles** | Animated names and new level colours, seen by other users |

## Features

### Storage & inventory
- **One storage window**: all Ender Chest pages and backpacks together. Click a page to open it, `Ctrl+F` to search.
- **Page names and icons**: right-click a name to rename it, drop an item on it to set an icon. A fill bar shows how full each page is.
- **Item overview** (`Ctrl+O`): all your items from storage, sacks and inventory, added up. Click one to open its page.
- **Search in every menu**: `Ctrl+F` in any chest menu outlines the matching items.
- **Item lock** (`L`): locked items can't be dropped, sold or salvaged. The mod only blocks the click and never moves items itself.
- **`/ka find <item>`** tells you where an item is.
- **Attribute Menu**: Shift + left-click an attribute to open its shard on the bazaar.
- **Sign inputs**: a comma you type in Hypixel's price signs becomes a dot (`1,5m` → `1.5m`).

![Item overview](https://raw.githubusercontent.com/ondramb/KloronAddons/main/docs/images/item-overview.jpg)

### Looks
- **14 themes** (Midnight, Ocean, Sakura, Light, ...) or a **Custom** one, with Static, Pulse or Rainbow accents.
- **Themed** chest menus, tooltips and scoreboard.
- **Item overlays**: rarity colours, pet levels, dungeon stars, book tiers with the enchant's short name (Sh, UW), minion tiers, and ability cooldowns that grey out the item.
- **Vanilla item textures**: SkyBlock items look like they did before the resource pack (8,400+ items built in).
- **Short numbers**: `1,250,000` → `1.25M`.
- **Music panel** (Windows): cover, title, artist and time of whatever plays on your PC (Spotify, a browser, ...), with previous, play / pause, next and that app's volume.
- **Share your theme** with `/ka theme export` and `import`.

![Settings menu](https://raw.githubusercontent.com/ondramb/KloronAddons/main/docs/images/settings.jpg)

### Slayers
- **Slayer panel**: progress bar, boss timer against your PB, averages, bosses per hour. You pick the lines.
- **Slayer profit**: drops, sack items and Double or Nothing results minus spawn costs, per session or in total.
- **Alerts**: BOSS SPAWNED, MINIBOSS, QUEST FAILED, plus your kill time in chat and **`/ka pb`** for every PB.
- **Boss highlight**: outline or box, never through walls. A line from your crosshair leads to your boss.
- **Inferno Demonlord**: which attunement and dagger to use, written right on the boss, a fire pillar countdown and a demon landing timer.
- **Sven T5**: marks the chief wolf that holds the soul.
- **Double or Nothing tracker**: what your helmet doubled and deleted, and its worth.
- **Pause, Reset and idle pause**, so AFK time doesn't spoil your averages.

Move every panel with the **HUD editor** (`/ka hud`): drag it, scroll to resize, Shift+scroll to make it see-through.

![Slayer panel](https://raw.githubusercontent.com/ondramb/KloronAddons/main/docs/images/slayer-panel.png)

### Mining
- **Pickaxe ability timer**: learns your real cooldown and tells you when it's ready.
- **Fiesta Flask timer**: how long your flask has left, paused outside a Mining Fiesta.
- **Forge overlay**: every forge slot counts down to the second, anywhere, and a chat message tells you when it's done.

### Chat
- **Translator**: Shift-click a message to translate it (only that message goes to Google Translate).
- **Chat alerts**: a big title with a sound when a line contains your text (`/ka alert add`).
- **Right-click to copy**, **compact chat** `(x3)`, **timestamps**, **infinite chat history**, and hiding server switch messages.

### World
- **Fullbright** with a toggle key.
- **Held item size and position** (`/ka helditem`), slower hit animation, your size in third person.
- **Hide the fire** on your screen.

### Level colours & name styles
- **New level colours** above level 480 in 8 colour sets, in the tab list, chat and above heads.
- **KloronAddons users**: a small icon next to other users' names (opt-in).
- **Name styles**: Rainbow, Shimmer, Fire, Galaxy, or your own two colours (`/ka namecolor`). Other users see them in tab, chat and above your head.

![Level colours](https://raw.githubusercontent.com/ondramb/KloronAddons/main/docs/images/level-colors.jpg)

### Accessibility & shortcuts
- **Colour vision** modes, **rarity letters**, thicker outlines, **Reduce motion**, and a High Contrast theme.
- **Command keys** for `/storage`, `/pets`, `/wardrobe`, `/sacks` and `/equipment` (set them in Controls).
- **Hide HUD while Tab is held**.
- **Update check**: tells you in chat when a new version is out.
- **Buff ending warning**: a title before your God Potion, Cookie Buff or a mixin runs out.
- **Ragnarock timer**: how long the Ragnarock Axe's strength lasts.

## Requirements
- Minecraft **26.3** with Fabric Loader
- [Fabric API](https://modrinth.com/mod/fabric-api)
- [Fabric Language Kotlin](https://modrinth.com/mod/fabric-language-kotlin)

## Fair play
- **Visual only**: no macros, no auto-clicking, no ESP through walls. Every click is yours.
- Commands it sends (like opening a storage page) are the same ones you could type, once per click.
- **Nothing about you is sent.** The only network use is:
  - the update check (GitHub)
  - item prices (Hypixel bazaar, lb.tricked.pro, Coflnet), only while a profit panel needs them
  - the opt-in user list (your Minecraft name and style code, signed with your account's chat-signing key; your login token and private key never leave the game)
  - the opt-in translator, which sends only the message you click
- The Music panel, when you turn it on, runs a small PowerShell script from the jar (`media.ps1`, readable in the source) that reads what Windows says is playing. It works only on your PC.
- Hypixel doesn't officially approve any mod, so use mods at your own risk.

Join the **[Discord](https://discord.gg/MWUa3jFdb7)** for updates, help and suggestions. Source code: [GitHub](https://github.com/ondramb/KloronAddons) (CC0).

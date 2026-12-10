# KloronAddons

A client-side **Fabric** mod for **Hypixel SkyBlock** on **Minecraft 26.3**.
It gives your Ender Chest and backpacks one clean, searchable window and adds a set of
purely visual extras: themes, item overlays, themed chest menus, new level colours and
classic item textures.

Everything except the storage window is **off by default**. Turn on what you like in the
settings: `/ka` (or `/kloronaddons`).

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

![Settings menu](docs/images/settings.jpg)

### Item overlays
Shown in the storage window only, or in every menu.
- **Rarity colours** behind items (background, outline or corner style, adjustable strength).
- **Pet level** in the corner of pet items.
- **Dungeon stars**: gold for normal stars, red for master stars.
- **Enchanted book tier**: Sharpness VI shows as `6`.

### Vanilla item textures
SkyBlock items look the way they did before Hypixel's SkyBlock resource pack:
- weapons and tools are normal Minecraft items again (a Hyperion is an iron sword),
- equipment, Forge items and other heads get their old head texture,
- 8,400+ items are built into the mod, no other mod is needed,
- brand-new items that are not in the list yet keep their pack texture (or show as paper).

Works in menus, the hotbar and your hand. It only changes what you see: the resource pack
stays loaded and nothing is sent to the server.

### Themed chest menus
Every chest menu (SkyBlock menu, bazaar, auction house, ...) is drawn in your theme instead of
the grey chest texture. Clicking works exactly as before.

### Level colours (tab list and chat)
Hypixel's SkyBlock level colours stop at dark red (level 480). KloronAddons continues every
40 levels (520, 560, ... 760+) with one of **8 colour sets**: Classic, Neon, Pastel, Inferno,
Ocean, Royal, Metals and Galaxy. The highest tier is animated in every set. Shown in the tab
list and, if you want, in chat. Only you see these colours.

![Level colours](docs/images/level-colors.jpg)

---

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
- Hypixel does not officially approve any mod. Using mods is always at your own risk.

## Building from source
Requires **JDK 25**.
```
./gradlew build      # jar in build/libs
./gradlew runClient  # offline test client (-Dkloron.dev=true treats any world as SkyBlock)
```

## Changelog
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

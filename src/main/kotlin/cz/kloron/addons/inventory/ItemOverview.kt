package cz.kloron.addons.inventory

import cz.kloron.addons.config.Config
import cz.kloron.addons.storage.StorageCache
import cz.kloron.addons.storage.StoragePage
import cz.kloron.addons.ui.Colors
import cz.kloron.addons.ui.Draw
import cz.kloron.addons.ui.ItemExtras
import cz.kloron.addons.ui.Texts
import cz.kloron.addons.ui.Theme
import cz.kloron.addons.ui.inRect
import cz.kloron.addons.util.Hypixel
import cz.kloron.addons.util.Keys
import cz.kloron.addons.util.Prices
import cz.kloron.addons.util.Hypixel.stripFormatting
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import com.mojang.blaze3d.platform.InputConstants

/**
 * Item overview (Ctrl+O): everything the player has seen in their Ender Chest, backpacks, sacks
 * and inventory in one grid, added up per item. Only reads the local storage cache; clicking an
 * item opens the page that holds it with one command.
 */
class ItemOverview(private val parent: Screen?) : Screen(Component.literal("Item Overview")) {
    private enum class Source(val label: String, iconItem: net.minecraft.world.item.Item) {
        ALL("All items", Items.NETHER_STAR), ENDER("Ender Chest", Items.ENDER_CHEST), BACKPACKS("Backpacks", Items.CHEST),
        SACKS("Sacks", Items.BUNDLE), INVENTORY("Inventory", Items.ARMOR_STAND);

        val icon: ItemStack by lazy { ItemStack(iconItem) }
    }

    private class Place(val label: String, val amount: Long, val command: String?)
    private class Entry(val stack: ItemStack, val name: String) {
        var amount = 0L
        /** Every stack in it: books and pets of one entry can have different prices. */
        val stacks = ArrayList<Pair<ItemStack, Long>>()
        val value get() = stacks.sumOf { (s, n) -> Prices.of(s) / s.count * n }
        val places = ArrayList<Place>()
    }

    private var source = Source.ALL
    private var sortByAmount = true
    private var descending = true
    private val input = cz.kloron.addons.ui.TextInput(40)
    private val query get() = input.value
    private var searchFocused: Boolean
        get() = input.focused
        set(v) { input.focused = v }
    private var scroll = 0
    private var all: Map<Source, List<Entry>> = emptyMap()
    private var shown: List<Entry> = emptyList()

    // layout
    private var px = 0; private var py = 0; private var pw = 0; private var ph = 0
    private var cols = 9; private var rows = 6
    private val gridX get() = px + 8
    private val gridY get() = py + HEADER + 6

    override fun isPauseScreen() = false

    override fun init() {
        cols = ((width - 120) / CELL).coerceIn(9, 18)
        rows = ((height - 90) / CELL).coerceIn(3, 9)
        pw = cols * CELL + 16 + 8
        ph = HEADER + 6 + rows * CELL + 10
        px = (width - pw) / 2 + TAB_W / 2
        py = (height - ph) / 2
        collect()
        searchFocused = true
        refilter()
    }

    private fun keyOf(stack: ItemStack): String {
        val id = stack.get(DataComponents.CUSTOM_DATA)?.copyTag()?.getStringOr("id", "")
        val name = stack.hoverName.string.stripFormatting()
        // pets and books share one SkyBlock id, so the visible name keeps them apart
        return if (id.isNullOrEmpty() || id == "PET" || id == "ENCHANTED_BOOK") "name:$name" else "id:$id"
    }

    private fun collect() {
        val bySource = HashMap<Source, LinkedHashMap<String, Entry>>()
        fun add(src: Source, stack: ItemStack, amount: Long, place: Place) {
            if (stack.isEmpty || amount <= 0) return
            val key = keyOf(stack)
            for (s in listOf(src, Source.ALL)) {
                val e = bySource.getOrPut(s) { LinkedHashMap() }.getOrPut(key) { Entry(stack, stack.hoverName.string.stripFormatting()) }
                e.amount += amount
                e.stacks += stack to amount
                if (s == src) continue
                val last = e.places.lastOrNull()
                if (last != null && last.label == place.label) {
                    e.places[e.places.size - 1] = Place(last.label, last.amount + amount, last.command)
                } else e.places += place
            }
        }
        StorageCache.ensureLoaded(Hypixel.profileId)
        for ((page, items) in StorageCache.pages) {
            val src = if (page.isEnderChest) Source.ENDER else Source.BACKPACKS
            items?.forEach { add(src, it, it.count.toLong(), Place(page.name, it.count.toLong(), page.command)) }
        }
        SackCache.ensureLoaded()
        for ((_, e) in SackCache.items) add(Source.SACKS, e.stack, e.amount, Place("Sacks", e.amount, "sacks"))
        minecraft.player?.inventory?.let { inv ->
            for (i in 0..35) inv.getItem(i).let { add(Source.INVENTORY, it, it.count.toLong(), Place("Inventory", it.count.toLong(), null)) }
        }
        // the per-source lists keep their own places
        for ((src, map) in bySource) if (src != Source.ALL) for (e in map.values) if (e.places.isEmpty()) e.places += Place(src.label, e.amount, null)
        all = bySource.mapValues { it.value.values.toList() }
    }

    private fun refilter() {
        val q = query.trim().lowercase()
        var list = all[source].orEmpty().filter { q.isEmpty() || q in it.name.lowercase() || q in MenuSearch.textOf(it.stack) }
        list = if (sortByAmount) list.sortedBy { it.amount } else list.sortedBy { it.name.lowercase() }
        if (descending) list = list.reversed()
        shown = list
        scroll = scroll.coerceIn(0, maxScroll())
    }

    private fun maxScroll() = ((shown.size + cols - 1) / cols - rows).coerceAtLeast(0)

    override fun extractBackground(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) {
        g.fill(0, 0, width, height, 0x88000000.toInt())
    }

    override fun extractRenderState(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) {
        super.extractRenderState(g, mouseX, mouseY, a)
        Theme.useMenu()
        // source tabs on the left
        Source.entries.forEachIndexed { i, s ->
            val tx = px - TAB_W - 4
            val ty = py + 4 + i * 24
            val active = s == source
            val hover = inRect(mouseX, mouseY, tx, ty, TAB_W, 20)
            Draw.roundBordered(g, tx, ty, TAB_W, 20, if (active) Theme.SURFACE else Theme.PANEL,
                if (active) Theme.accent else if (hover) Theme.SURFACE_BORDER else Theme.PANEL_BORDER)
            g.item(s.icon, tx + (TAB_W - 16) / 2, ty + 2)
            if (hover) g.setTooltipForNextFrame(font, Component.literal(s.label + "  (" + all[s].orEmpty().size + ")"), mouseX, mouseY)
        }

        Draw.roundBordered(g, px, py, pw, ph, Theme.PANEL, Theme.PANEL_BORDER)
        // header: sort, direction, title, search
        val sortLabel = if (sortByAmount) "Amount" else "Name"
        button(g, sortX, py + 5, 62, "⇅ $sortLabel", mouseX, mouseY)
        button(g, sortX + 66, py + 5, 18, if (descending) "↓" else "↑", mouseX, mouseY)
        if (Config.storageValue.value) Prices.ensure()
        val worth = if (Config.storageValue.value && Prices.loaded) " · " + Texts.coins(shown.sumOf { it.value }) else ""
        val title = "${source.label} · ${shown.size}$worth"
        Draw.text(g, Draw.ellipsize(title, searchX - (sortX + 92) - 6), sortX + 92, py + 10, Theme.TEXT_DIM)
        Draw.roundBordered(g, searchX, py + 5, SEARCH_W, 16, Theme.SURFACE, if (searchFocused) Theme.accent else Theme.SURFACE_BORDER)
        val shownQuery = if (query.isEmpty()) "Search..." else Draw.ellipsize(query, SEARCH_W - 10)
        Draw.text(g, shownQuery, searchX + 5, py + 9, if (query.isEmpty()) Theme.TEXT_MUTED else Theme.TEXT)
        if (searchFocused && System.currentTimeMillis() / 500 % 2 == 0L) {
            val cx = searchX + 5 + if (query.isEmpty()) 0 else Draw.width(shownQuery)
            g.fill(cx, py + 8, cx + 1, py + 18, Theme.TEXT)
        }

        // grid
        var hovered: Entry? = null
        for (r in 0 until rows) for (c in 0 until cols) {
            val x = gridX + c * CELL
            val y = gridY + r * CELL
            g.fill(x, y, x + 18, y + 18, Theme.SLOT_BORDER)
            g.fill(x + 1, y + 1, x + 17, y + 17, Theme.SLOT)
            val e = shown.getOrNull((r + scroll) * cols + c) ?: continue
            val ix = x + 1; val iy = y + 1
            ItemExtras.drawBehind(g, e.stack, ix, iy, inStorage = true)
            g.item(e.stack, ix, iy)
            ItemExtras.drawFront(g, e.stack, ix, iy, inStorage = true)
            amountLabel(g, e.amount, ix, iy)
            if (inRect(mouseX, mouseY, x, y, 18, 18)) {
                g.fill(ix, iy, ix + 16, iy + 16, 0x50FFFFFF)
                hovered = e
            }
        }
        if (shown.isEmpty()) {
            val msg = if (all[Source.ALL].isNullOrEmpty()) "Nothing seen yet - open your Ender Chest, backpacks or sacks once." else "No items match."
            val tw = Draw.width(msg)
            Draw.text(g, msg, px + (pw - tw) / 2, gridY + rows * CELL / 2 - 4, Theme.TEXT_MUTED)
        }
        // scrollbar
        val max = maxScroll()
        if (max > 0) {
            val trackX = gridX + cols * CELL + 3
            val trackH = rows * CELL
            val thumbH = (trackH * rows / (rows + max).toFloat()).toInt().coerceAtLeast(12)
            val thumbY = gridY + ((trackH - thumbH) * scroll / max.toFloat()).toInt()
            g.fill(trackX, gridY, trackX + 3, gridY + trackH, Theme.SURFACE)
            Draw.round(g, trackX, thumbY, 3, thumbH, Theme.TEXT_MUTED)
        }
        hovered?.let { tooltip(g, it, mouseX, mouseY) }
    }

    private val sortX get() = px + 8
    private val searchX get() = px + pw - SEARCH_W - 8

    private fun button(g: GuiGraphicsExtractor, x: Int, y: Int, w: Int, text: String, mx: Int, my: Int) {
        val hover = inRect(mx, my, x, y, w, 16)
        Draw.roundBordered(g, x, y, w, 16, if (hover) Theme.SURFACE else Theme.PANEL, if (hover) Theme.accent else Theme.SURFACE_BORDER)
        Draw.text(g, text, x + (w - Draw.width(text)) / 2, y + 4, Theme.TEXT)
    }

    /** Amount in the bottom-right corner, small, like "41.3k". */
    private fun amountLabel(g: GuiGraphicsExtractor, amount: Long, x: Int, y: Int) {
        if (amount <= 1) return
        val text = if (amount < 1000) amount.toString() else Texts.short(amount.toDouble())
        val pose = g.pose()
        pose.pushMatrix()
        pose.translate((x + 17).toFloat(), (y + 11).toFloat())
        pose.scale(0.75f, 0.75f)
        g.text(font, text, -font.width(text), 0, 0xFFFFFFFF.toInt(), true)
        pose.popMatrix()
    }

    private fun tooltip(g: GuiGraphicsExtractor, e: Entry, mx: Int, my: Int) {
        val lines = ArrayList<Component>(getTooltipFromItem(minecraft, e.stack))
        lines += Component.empty()
        lines += Component.literal("Total: ").withStyle(ChatFormatting.GRAY)
            .append(Component.literal("%,d".format(java.util.Locale.ROOT, e.amount)).withStyle(ChatFormatting.YELLOW))
        if (Config.storageValue.value && e.value > 0) lines += Component.literal("Value: ").withStyle(ChatFormatting.GRAY)
            .append(Component.literal(Texts.coins(e.value)).withStyle(ChatFormatting.GOLD))
        for (p in e.places.sortedByDescending { it.amount }.take(8)) {
            lines += Component.literal(" ${p.label}: ").withStyle(ChatFormatting.DARK_GRAY)
                .append(Component.literal("%,d".format(java.util.Locale.ROOT, p.amount)).withStyle(ChatFormatting.GRAY))
        }
        if (e.places.size > 8) lines += Component.literal(" +${e.places.size - 8} more").withStyle(ChatFormatting.DARK_GRAY)
        if (e.places.any { it.command != null } && Hypixel.onHypixel) lines += Component.literal("Click to open").withStyle(ChatFormatting.YELLOW)
        g.setComponentTooltipForNextFrame(font, lines, mx, my)
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        val mx = event.x(); val my = event.y()
        Source.entries.forEachIndexed { i, s ->
            if (inRect(mx, my, px - TAB_W - 4, py + 4 + i * 24, TAB_W, 20)) { source = s; scroll = 0; refilter(); return true }
        }
        searchFocused = inRect(mx, my, searchX, py + 5, SEARCH_W, 16)
        if (searchFocused) { if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) { input.value = ""; refilter() }; return true }
        if (inRect(mx, my, sortX, py + 5, 62, 16)) { sortByAmount = !sortByAmount; descending = sortByAmount; refilter(); return true }
        if (inRect(mx, my, sortX + 66, py + 5, 18, 16)) { descending = !descending; refilter(); return true }
        if (inRect(mx, my, gridX, gridY, cols * CELL, rows * CELL)) {
            val c = ((mx - gridX) / CELL).toInt(); val r = ((my - gridY) / CELL).toInt()
            val e = shown.getOrNull((r + scroll) * cols + c) ?: return true
            val target = e.places.filter { it.command != null }.maxByOrNull { it.amount } ?: return true
            if (!Hypixel.onHypixel) return true
            onClose()
            minecraft.player?.connection?.sendCommand(target.command!!)
            return true
        }
        return super.mouseClicked(event, doubleClick)
    }

    override fun mouseScrolled(x: Double, y: Double, scrollX: Double, scrollY: Double): Boolean {
        scroll = (scroll - scrollY.toInt().coerceIn(-1, 1)).coerceIn(0, maxScroll())
        return true
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        if (event.isEscape()) { onClose(); return true }
        if (event.hasControlDownWithQuirk() && event.key() == InputConstants.KEY_F) { searchFocused = true; return true }
        if (searchFocused) {
            if (event.key() == InputConstants.KEY_RETURN) searchFocused = false else input.keyPressed(event)
            refilter()
            return true
        }
        if (minecraft.options.keyInventory.matches(event) || Keys.overviewMatches(event)) { onClose(); return true }
        return super.keyPressed(event)
    }

    override fun charTyped(event: CharacterEvent): Boolean {
        if (!searchFocused) return false
        input.charTyped(event)
        refilter()
        return true
    }

    override fun onClose() {
        searchFocused = false
        minecraft.gui.setScreen(parent)
    }

    companion object {
        /** Opens the overview. An open chest menu is closed first (like pressing Esc), the inventory comes back afterwards. */
        @JvmStatic
        fun open() {
            val mc = net.minecraft.client.Minecraft.getInstance()
            val player = mc.player ?: return
            val current = mc.gui.screen()
            val back = if (current is net.minecraft.client.gui.screens.inventory.InventoryScreen) net.minecraft.client.gui.screens.inventory.InventoryScreen(player) else null
            if (current is net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<*> && current !is net.minecraft.client.gui.screens.inventory.InventoryScreen) player.closeContainer()
            mc.gui.setScreen(ItemOverview(back))
        }

        private const val CELL = 18
        private const val HEADER = 26
        private const val TAB_W = 22
        private const val SEARCH_W = 110
    }
}

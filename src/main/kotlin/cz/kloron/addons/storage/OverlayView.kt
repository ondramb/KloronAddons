package cz.kloron.addons.storage

import com.mojang.blaze3d.platform.InputConstants
import cz.kloron.addons.config.Config
import cz.kloron.addons.ui.*
import cz.kloron.addons.util.Prices
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack
import java.util.WeakHashMap

/**
 * The custom storage window. It is drawn instead of the container's normal background and slots;
 * the container itself (and all its click handling) stays the vanilla one - we only tell it where
 * each slot is now drawn (see [isPointOverSlot]).
 */
class OverlayView {
    companion object {
        private const val SLOT = 18
        private const val PAD = 5
        private const val CARD_HEADER = 15
        private const val CARD_W = SLOT * 9 + PAD * 2
        private const val GAP = 7
        private const val MARGIN = 10
        private const val HEADER_H = 26
        private const val SCROLLBAR_W = 4
        private const val PLAYER_H = SLOT * 4 + 4 + PAD * 2 + 12

        /** Draws [rows] x 9 empty slots in the chosen style (0 classic grid, 1 tiles, 2 outline). Also used by the settings preview. */
        fun drawSlotGrid(g: GuiGraphicsExtractor, x: Int, y: Int, rows: Int, style: Int) {
            val w = 9 * SLOT
            val h = rows * SLOT
            when (style) {
                1 -> for (row in 0 until rows) for (col in 0 until 9) {
                    Draw.round(g, x + col * SLOT + 1, y + row * SLOT + 1, SLOT - 2, SLOT - 2, Theme.SLOT)
                }
                2 -> for (row in 0 until rows) for (col in 0 until 9) {
                    val sx = x + col * SLOT
                    val sy = y + row * SLOT
                    Draw.roundBordered(g, sx + 1, sy + 1, SLOT - 2, SLOT - 2, 0, Theme.SLOT_BORDER)
                }
                else -> {
                    g.fill(x, y, x + w, y + h, Theme.SLOT_BORDER)
                    for (row in 0 until rows) for (col in 0 until 9) {
                        val sx = x + col * SLOT
                        val sy = y + row * SLOT
                        g.fill(sx + 1, sy + 1, sx + SLOT - 1, sy + SLOT - 1, Theme.SLOT)
                    }
                }
            }
        }
    }

    private val mc get() = Minecraft.getInstance()

    private class Rect(val x: Int, val y: Int, val w: Int, val h: Int) {
        fun contains(mx: Double, my: Double) = inRect(mx, my, x, y, w, h)
        fun contains(mx: Int, my: Int) = inRect(mx, my, x, y, w, h)
    }

    private class Card(val page: StoragePage, val items: List<ItemStack>?, val live: Boolean, val rect: Rect, val header: Rect)

    // -------- state that survives page switches
    private val scroll = Anim(0f, 16f)
    private var pendingCenter: StoragePage? = null
    private var search: EditBox? = null
    private var renaming: StoragePage? = null
    private var renameBox: EditBox? = null
    private var draggingScrollbar = false
    private var activePage: StoragePage? = null

    // -------- layout of the last frame (used for input between frames)
    private var panel = Rect(0, 0, 0, 0)
    private var pagesArea = Rect(0, 0, 0, 0)
    private var searchRect = Rect(0, 0, 0, 0)
    private var playerPanel = Rect(0, 0, 0, 0)
    private var scrollTrack = Rect(0, 0, 0, 0)
    private var cards = emptyList<Card>()
    private val liveSlotRects = HashMap<Int, Rect>()
    private var contentHeight = 0
    private val hoverAnims = HashMap<Any, Anim>()
    private val searchText = WeakHashMap<ItemStack, String>()

    fun onAttach(menu: StorageMenu) {
        val page = (menu as? StorageMenu.Page)?.page
        if (page != null && page != activePage) pendingCenter = page
        activePage = page
        stopRename(save = true)
    }

    fun onSessionEnd(force: Boolean = false) {
        stopRename(save = true)
        draggingScrollbar = false
        activePage = null
        search?.isFocused = false
        if (force || !Config.storageRememberScroll.value) {
            scroll.snap(0f)
            search?.value = ""
        }
    }

    private fun hover(key: Any, hovered: Boolean, speed: Float = 20f): Float {
        val a = hoverAnims.getOrPut(key) { Anim(0f, speed) }
        a.target = if (hovered) 1f else 0f
        return a.update()
    }

    // =========================================================================================
    // search
    // =========================================================================================
    private val query get() = search?.value?.trim()?.lowercase().orEmpty()

    private fun textOf(stack: ItemStack): String = searchText.getOrPut(stack) {
        buildString {
            append(stack.hoverName.string)
            stack.get(DataComponents.LORE)?.lines()?.forEach { append('\n').append(it.string) }
        }.lowercase()
    }

    private fun matches(stack: ItemStack) = !stack.isEmpty && query in textOf(stack)

    // =========================================================================================
    // layout
    // =========================================================================================
    private fun pagesToShow(screen: ContainerScreen?): List<Pair<StoragePage, List<ItemStack>?>> {
        val showBackpacks = Config.storageBackpacks.value
        val result = ArrayList<Pair<StoragePage, List<ItemStack>?>>()
        val known = StorageCache.pages.toMutableMap()
        activePage?.let { if (it !in known) known[it] = null }
        for ((page, items) in known.toSortedMap()) {
            if (!page.isEnderChest && !showBackpacks) continue
            val live = page == activePage && screen != null
            val shown = if (live) liveItems(screen) ?: items else items
            if (query.isNotEmpty() && Config.storageHideNonMatching.value && page != activePage) {
                if (shown == null || shown.none(::matches)) continue
            }
            result += page to shown
        }
        return result
    }

    /** Container slots of the open page, without Hypixel's navigation row. */
    private fun liveSlots(screen: ContainerScreen): List<Slot> {
        val rows = screen.menu.rowCount
        return screen.menu.slots.filter { it.container !is Inventory }.take(rows * 9).drop(9)
    }

    private fun liveItems(screen: ContainerScreen): List<ItemStack>? {
        val slots = liveSlots(screen)
        if (slots.isEmpty()) return null
        if (screen.menu.slots.filter { it.container !is Inventory }.take(9).all { it.item.isEmpty }) return null
        return slots.map { it.item }
    }

    private fun cardHeight(items: List<ItemStack>?) =
        if (items == null) CARD_HEADER + 20 else CARD_HEADER + ((items.size + 8) / 9) * SLOT + PAD

    private fun layout(screen: ContainerScreen?, width: Int, height: Int) {
        val fitCols = ((width - MARGIN * 4 + GAP) / (CARD_W + GAP)).coerceAtLeast(1)
        val shown = pagesToShow(screen)
        val cols = Config.storageColumns.value.coerceAtMost(fitCols).coerceAtMost(shown.size.coerceAtLeast(2))
        val innerW = cols * CARD_W + (cols - 1) * GAP
        val pw = innerW + MARGIN * 2 + SCROLLBAR_W + 4
        // build rows
        val laid = ArrayList<Card>()
        var y = 0
        for (row in shown.chunked(cols)) {
            val rowH = row.maxOf { cardHeight(it.second) }
            for ((i, entry) in row.withIndex()) {
                val (page, items) = entry
                val h = cardHeight(items)
                val r = Rect(i * (CARD_W + GAP), y, CARD_W, h)
                laid += Card(page, items, page == activePage && screen != null, r, Rect(r.x, r.y, CARD_W, CARD_HEADER))
            }
            y += rowH + GAP
        }
        contentHeight = (y - GAP).coerceAtLeast(0)

        val hintH = if (Config.storageShowEmptyHint.value) 12 else 0
        val maxPanelH = height - PLAYER_H - 16 - hintH - 12
        val ph = (HEADER_H + MARGIN + contentHeight + MARGIN).coerceAtMost(maxPanelH).coerceAtLeast(HEADER_H + 60)
        val total = ph + 6 + PLAYER_H + hintH
        val px = (width - pw) / 2
        val py = ((height - total) / 2).coerceAtLeast(4)
        panel = Rect(px, py, pw, ph)
        pagesArea = Rect(px + MARGIN, py + HEADER_H + 4, innerW, ph - HEADER_H - 4 - MARGIN / 2)
        scrollTrack = Rect(px + pw - MARGIN / 2 - SCROLLBAR_W - 1, pagesArea.y, SCROLLBAR_W, pagesArea.h)
        searchRect = Rect(px + pw - MARGIN - 130, py + 5, 130, 16)
        playerPanel = Rect((width - CARD_W) / 2, py + ph + 6, CARD_W, PLAYER_H)

        // translate cards into screen coordinates (scroll applied during render)
        cards = laid.map {
            Card(it.page, it.items, it.live, Rect(pagesArea.x + it.rect.x, pagesArea.y + it.rect.y, it.rect.w, it.rect.h),
                Rect(pagesArea.x + it.header.x, pagesArea.y + it.header.y, it.header.w, it.header.h))
        }

        pendingCenter?.let { target ->
            cards.firstOrNull { it.page == target }?.let { card ->
                val center = card.rect.y - pagesArea.y + card.rect.h / 2 - pagesArea.h / 2
                scroll.snap(center.toFloat().coerceIn(0f, maxScroll()))
            }
            pendingCenter = null
        }
    }

    private fun maxScroll() = (contentHeight - pagesArea.h).coerceAtLeast(0).toFloat()

    // =========================================================================================
    // rendering
    // =========================================================================================
    /** The "Window size" option. Layout and input work in scaled coordinates; the item on the cursor and tooltips use real ones. */
    private val scale get() = Config.storageScale.value / 100f

    private fun scaled(event: MouseButtonEvent): MouseButtonEvent =
        if (scale == 1f) event else MouseButtonEvent(event.x() / scale, event.y() / scale, event.buttonInfo())

    fun render(g: GuiGraphicsExtractor, screen: ContainerScreen?, width: Int, height: Int, mouseX: Int, mouseY: Int) {
        val s = scale
        val pose = g.pose()
        pose.pushMatrix()
        if (s != 1f) pose.scale(s, s)
        val (tip, hoveredLive) = renderScaled(g, screen, (width / s).toInt(), (height / s).toInt(), (mouseX / s).toInt(), (mouseY / s).toInt())
        pose.popMatrix()

        // ---- vanilla bits: hovered slot (for number keys / Q), carried item and tooltip
        val carriedEmpty = screen?.menu?.carried?.isEmpty ?: true
        if (screen != null) {
            (screen as AbstractContainerScreen<*>).hoveredSlot = hoveredLive
            screen.extractCarriedItem(g, mouseX, mouseY)
        }
        if (tip != null && carriedEmpty) {
            g.setTooltipForNextFrame(mc.font, Screen.getTooltipFromItem(mc, tip), tip.tooltipImage, mouseX, mouseY, tip.get(DataComponents.TOOLTIP_STYLE))
        }
    }

    private fun renderScaled(g: GuiGraphicsExtractor, screen: ContainerScreen?, width: Int, height: Int, mouseX: Int, mouseY: Int): Pair<ItemStack?, Slot?> {
        Theme.useStorage()
        ensureWidgets()
        layout(screen, width, height)
        scroll.target = scroll.target.coerceIn(0f, maxScroll())
        val off = scroll.update().coerceIn(0f, maxScroll()).toInt()
        val accent = Theme.accent
        liveSlotRects.clear()
        var tooltipStack: ItemStack? = null
        var hoveredLive: Slot? = null

        // ---- panel + header
        Draw.roundBordered(g, panel.x, panel.y, panel.w, panel.h, Theme.PANEL, Theme.PANEL_BORDER)
        Draw.round(g, panel.x + MARGIN, panel.y + 9, 8, 8, accent)
        Draw.text(g, "Storage", panel.x + MARGIN + 13, panel.y + 9, Theme.TEXT)
        val page = activePage?.name ?: "Overview"
        if (Config.storageValue.value) Prices.ensure()
        val values = if (Config.storageValue.value && Prices.loaded) cards.map { c -> c.items?.sumOf(Prices::of) } else null
        val subtitle = if (values == null) page else Texts.coins(values.sumOf { it ?: 0.0 }) + (if (null in values) "+" else "") + " · " + page
        val titleEnd = panel.x + MARGIN + 13 + Draw.width("Storage") + 6
        Draw.text(g, Draw.ellipsize(subtitle, searchRect.x - titleEnd - 8), titleEnd, panel.y + 9, Theme.TEXT_MUTED)
        g.fill(panel.x + 1, panel.y + HEADER_H, panel.x + panel.w - 1, panel.y + HEADER_H + 1, Theme.PANEL_BORDER)

        // search box
        val s = search!!
        val sHover = hover("search", searchRect.contains(mouseX, mouseY) || s.isFocused)
        Draw.roundBordered(g, searchRect.x, searchRect.y, searchRect.w, searchRect.h, Theme.SURFACE, Colors.lerp(Theme.SURFACE_BORDER, accent, sHover))
        Draw.text(g, "⌕", searchRect.x + 5, searchRect.y + 4, Theme.TEXT_MUTED)
        s.setWidth(searchRect.w - 20); s.x = searchRect.x + 16; s.y = searchRect.y + 4
        s.setTextColor(Theme.TEXT)
        s.setTextShadow(!Theme.isLight)
        s.extractWidgetRenderState(g, mouseX, mouseY, 0f)
        if (s.value.isEmpty() && !s.isFocused) Draw.text(g, "Search items…", s.x, s.y, Theme.TEXT_MUTED)

        // ---- pages
        val area = pagesArea
        val mouseInArea = area.contains(mouseX, mouseY)
        val carriedEmpty = screen?.menu?.carried?.isEmpty ?: true
        val quick = screen?.let { quickCraftPreview(it) }
        g.enableScissor(area.x - 2, area.y, area.x + area.w + 2, area.y + area.h)

        if (cards.isEmpty()) {
            Draw.centered(g, if (query.isNotEmpty()) "No page contains \"${search!!.value}\"" else "No data yet - open /storage once",
                area.x + area.w / 2, area.y + 20, Theme.TEXT_MUTED)
        }

        for ((cardIndex, card) in cards.withIndex()) {
            val r = Rect(card.rect.x, card.rect.y - off, card.rect.w, card.rect.h)
            if (r.y + r.h < area.y || r.y > area.y + area.h) continue
            val isActive = card.page == activePage
            val cardHovered = mouseInArea && r.contains(mouseX, mouseY)
            val h = hover(card.page, cardHovered && !isActive)
            val tag = if (card.page.isEnderChest) Theme.ENDER else Theme.BACKPACK

            // card body
            val border = when {
                isActive -> accent
                else -> Colors.lerp(Theme.SURFACE_BORDER, Colors.alpha(accent, 0.8f), h * 0.7f)
            }
            Draw.roundBordered(g, r.x, r.y, r.w, r.h, Colors.lerp(Theme.SURFACE, Theme.SURFACE_HOVER, h * 0.5f), border)

            // header
            g.fill(r.x + 4, r.y + 5, r.x + 6, r.y + 10, tag)
            val icon = if (Config.storagePageIcons.value) PageIcons.get(card.page) else null
            if (icon != null) {
                val pose = g.pose()
                pose.pushMatrix()
                pose.translate(r.x + 8f, r.y + 1.5f)
                pose.scale(0.75f, 0.75f)
                g.item(icon, 0, 0)
                pose.popMatrix()
            }
            val nameX = r.x + if (icon != null) 22 else 10
            val filled = card.items?.count { !it.isEmpty }
            val fillBar = Config.storageFillBar.value && card.items != null && card.items.isNotEmpty()
            val rightLabel = when {
                isActive -> "● open"
                cardHovered && carriedEmpty -> "open ›"
                fillBar -> "$filled/${card.items!!.size}"
                else -> "#${card.page.number}"
            }
            val worth = values?.get(cardIndex)?.takeIf { it > 0 && renaming != card.page }?.let { Texts.coins(it) }
            val worthW = if (worth == null) 0 else Draw.width(worth) + 6
            val rightColor = if (isActive) accent else Colors.lerp(Theme.TEXT_MUTED, Theme.TEXT, h)
            val rlW = Draw.width(rightLabel)
            if (renaming == card.page) {
                renameBox!!.apply { x = nameX; y = r.y + 4; setWidth(r.x + r.w - nameX - 6 - rlW - 6); setTextColor(Theme.TEXT); setTextShadow(!Theme.isLight) }
                g.fill(nameX - 2, r.y + 2, r.x + r.w - rlW - 10, r.y + 13, Theme.SLOT)
                g.fill(nameX - 2, r.y + 13, r.x + r.w - rlW - 10, r.y + 14, accent)
                renameBox!!.extractWidgetRenderState(g, mouseX, mouseY, 0f)
                if (renameBox!!.value.isEmpty()) Draw.text(g, card.page.defaultName, nameX, r.y + 4, Theme.TEXT_MUTED)
            } else {
                Draw.text(g, Draw.ellipsize(card.page.name, r.x + r.w - nameX - 12 - rlW - worthW), nameX, r.y + 4, if (isActive) Theme.TEXT else Theme.TEXT_DIM)
            }
            Draw.text(g, rightLabel, r.x + r.w - rlW - 5, r.y + 4, rightColor)
            if (worth != null) Draw.text(g, worth, r.x + r.w - rlW - 5 - worthW, r.y + 4, Theme.TEXT_MUTED)

            // how full the page is
            if (fillBar && renaming != card.page) {
                val frac = filled!! / card.items!!.size.toFloat()
                val barColor = when {
                    frac >= 1f -> cz.kloron.addons.ui.Access.fullColor()
                    frac >= 0.8f -> cz.kloron.addons.ui.Access.almostFullColor()
                    else -> accent
                }
                val bx = r.x + PAD + 1
                val bw = r.w - PAD * 2 - 2
                g.fill(bx, r.y + 13, bx + bw, r.y + 14, Theme.SLOT_BORDER)
                g.fill(bx, r.y + 13, bx + (bw * frac).toInt(), r.y + 14, barColor)
            }

            // contents
            val gx = r.x + PAD
            val gy = r.y + CARD_HEADER
            if (card.items == null) {
                Draw.centered(g, if (isActive) "Loading…" else "Click to load", r.x + r.w / 2, gy + 5, Theme.TEXT_MUTED)
                continue
            }
            val rows = (card.items.size + 8) / 9
            drawSlotGrid(g, gx, gy, rows)
            val liveSlots = if (card.live && screen != null) liveSlots(screen) else null

            for ((i, cached) in card.items.withIndex()) {
                val sx = gx + (i % 9) * SLOT + 1
                val sy = gy + (i / 9) * SLOT + 1
                if (sy + 16 < area.y || sy > area.y + area.h) continue
                val slot = liveSlots?.getOrNull(i)
                var stack = slot?.item ?: cached
                var countText: String? = null
                if (slot != null) {
                    liveSlotRects[slot.index] = Rect(sx - 1, sy - 1, SLOT, SLOT)
                    quick?.get(slot.index)?.let { (preview, label) -> stack = preview; countText = label }
                }
                val slotHovered = mouseInArea && inRect(mouseX, mouseY, sx - 1, sy - 1, SLOT, SLOT)
                drawItem(g, stack, sx, sy, slotHovered && (slot != null), countText, quick?.containsKey(slot?.index ?: -1) == true)
                if (slotHovered) {
                    if (slot != null) hoveredLive = slot
                    if (!stack.isEmpty) tooltipStack = stack
                }
            }
        }
        g.disableScissor()

        // scrollbar
        val max = maxScroll()
        if (max > 0) {
            val t = scrollTrack
            val thumbH = (t.h * t.h / (contentHeight.toFloat())).toInt().coerceIn(16, t.h)
            val thumbY = t.y + ((t.h - thumbH) * (off / max)).toInt()
            val sbHover = hover("scrollbar", inRect(mouseX, mouseY, t.x - 3, t.y, t.w + 6, t.h) || draggingScrollbar)
            Draw.round(g, t.x, t.y, t.w, t.h, Theme.SURFACE)
            Draw.round(g, t.x, thumbY, t.w, thumbH, Colors.lerp(Theme.TEXT_MUTED, accent, sbHover))
        }

        // ---- player inventory
        val pp = playerPanel
        Draw.roundBordered(g, pp.x, pp.y, pp.w, pp.h, Theme.PANEL, Theme.PANEL_BORDER)
        Draw.text(g, "Inventory", pp.x + PAD + 1, pp.y + 4, Theme.TEXT_MUTED)
        val invX = pp.x + PAD
        val invY = pp.y + 14
        drawSlotGrid(g, invX, invY, 3)
        drawSlotGrid(g, invX, invY + 3 * SLOT + 4, 1)
        val playerSlots = screen?.menu?.slots?.filter { it.container is Inventory }?.associateBy { it.containerSlot }
        val playerItems = mc.player?.inventory?.nonEquipmentItems
        for (inv in 0 until 36) {
            val col = inv % 9
            val sx = invX + col * SLOT + 1
            val sy = if (inv < 9) invY + 3 * SLOT + 4 + 1 else invY + (inv / 9 - 1) * SLOT + 1
            val slot = playerSlots?.get(inv)
            var stack = slot?.item ?: playerItems?.getOrNull(inv) ?: ItemStack.EMPTY
            var countText: String? = null
            if (slot != null) {
                liveSlotRects[slot.index] = Rect(sx - 1, sy - 1, SLOT, SLOT)
                quick?.get(slot.index)?.let { (preview, label) -> stack = preview; countText = label }
            }
            val hovered = inRect(mouseX, mouseY, sx - 1, sy - 1, SLOT, SLOT)
            drawItem(g, stack, sx, sy, hovered && slot != null, countText, quick?.containsKey(slot?.index ?: -1) == true)
            if (hovered) {
                if (slot != null) hoveredLive = slot
                if (!stack.isEmpty) tooltipStack = stack
            }
        }

        // hints
        // (only with room above the hotbar, it would be drawn over it otherwise)
        if (Config.storageShowEmptyHint.value && pp.y + pp.h + 14 <= height - 23) {
            val hint = if (Config.storagePageIcons.value)
                "Click a page: open  ·  Right-click a name: rename  ·  Click a name holding an item: set icon  ·  Ctrl+F: search"
            else "Click a page: open  ·  Right-click a name: rename  ·  Ctrl+F: search"
            Draw.centered(g, Draw.ellipsize(hint, width - 20), width / 2, pp.y + pp.h + 4, Theme.TEXT_MUTED)
        }
        return tooltipStack to hoveredLive
    }

    private fun drawSlotGrid(g: GuiGraphicsExtractor, x: Int, y: Int, rows: Int) = drawSlotGrid(g, x, y, rows, Config.storageSlotStyle.value)


    private fun drawItem(g: GuiGraphicsExtractor, stack: ItemStack, x: Int, y: Int, hovered: Boolean, countText: String?, quickCraft: Boolean) {
        val searching = query.isNotEmpty()
        val match = searching && matches(stack)
        if (match) {
            g.fill(x - 1, y - 1, x + 17, y + 17, Colors.alpha(Theme.accent, 0.55f))
            if (cz.kloron.addons.ui.Access.outline > 1) {
                val c = Theme.accent
                g.fill(x - 2, y - 2, x + 18, y - 1, c); g.fill(x - 2, y + 17, x + 18, y + 18, c)
                g.fill(x - 2, y - 1, x - 1, y + 17, c); g.fill(x + 17, y - 1, x + 18, y + 17, c)
            }
        }
        if (quickCraft) g.fill(x, y, x + 16, y + 16, 0x80FFFFFF.toInt())
        if (!stack.isEmpty) {
            ItemExtras.drawBehind(g, stack, x, y, inStorage = true)
            g.item(stack, x, y)
            g.itemDecorations(mc.font, stack, x, y, countText)
            ItemExtras.drawFront(g, stack, x, y, inStorage = true)
        }
        if (searching && !match) g.fill(x - 1, y - 1, x + 17, y + 17, Colors.withAlpha(Theme.SLOT, 0xC8))
        if (hovered) g.fill(x, y, x + 16, y + 16, 0x50FFFFFF)
    }

    /** Same preview vanilla shows while dragging a stack across several slots. */
    private fun quickCraftPreview(screen: ContainerScreen): Map<Int, Pair<ItemStack, String?>>? {
        if (!screen.isQuickCrafting) return null
        val slots = screen.quickCraftSlots
        val carried = screen.menu.carried
        if (slots.size < 2 || carried.isEmpty) return null
        val out = HashMap<Int, Pair<ItemStack, String?>>()
        for (slot in slots) {
            if (!AbstractContainerMenu.canItemQuickReplace(slot, carried, true) || !screen.menu.canDragTo(slot)) continue
            val max = minOf(carried.maxStackSize, slot.getMaxStackSize(carried))
            val existing = if (slot.item.isEmpty) 0 else slot.item.count
            var count = AbstractContainerMenu.getQuickCraftPlaceCount(slots.size, screen.quickCraftingType, carried) + existing
            var label: String? = null
            if (count > max) { count = max; label = "§e$max" }
            out[slot.index] = carried.copyWithCount(count) to label
        }
        return out
    }

    // =========================================================================================
    // input - called from the container screen mixin before vanilla handles the event
    // =========================================================================================

    /** Where vanilla should think a slot is: we answer for the positions we drew it at. */
    fun isPointOverSlot(slot: Slot, realX: Double, realY: Double): Boolean {
        val mx = realX / scale; val my = realY / scale
        val r = liveSlotRects[slot.index] ?: return false
        if (slot.container !is Inventory && !pagesArea.contains(mx, my)) return false
        return r.contains(mx, my)
    }

    /** Clicks outside both panels behave like clicking outside a vanilla chest (drops the held stack). */
    fun isOutside(realX: Double, realY: Double): Boolean {
        val mx = realX / scale; val my = realY / scale
        return !panel.contains(mx, my) && !playerPanel.contains(mx, my)
    }

    fun mouseClicked(screen: ContainerScreen, realEvent: MouseButtonEvent): Boolean {
        val event = scaled(realEvent)
        val mx = event.x(); val my = event.y()
        val button = event.button()
        val s = search ?: return false

        // rename field
        renameBox?.let { box ->
            if (inRect(mx, my, box.x - 2, box.y - 2, box.width + 4, 12)) { box.onClick(event, false); return true }
            stopRename(save = true)
        }

        if (searchRect.contains(mx, my)) {
            s.isFocused = true
            if (button == InputConstants.MOUSE_BUTTON_RIGHT) s.value = ""
            else s.onClick(event, false)
            return true
        }
        s.isFocused = false

        if (maxScroll() > 0 && inRect(mx, my, scrollTrack.x - 3, scrollTrack.y, scrollTrack.w + 6, scrollTrack.h)) {
            draggingScrollbar = true
            dragScrollTo(my)
            return true
        }

        if (!pagesArea.contains(mx, my)) return false
        val off = scroll.value.toInt()
        for (card in cards) {
            val r = Rect(card.rect.x, card.rect.y - off, card.rect.w, card.rect.h)
            if (!r.contains(mx, my)) continue
            val onHeader = inRect(mx, my, r.x, r.y, r.w, CARD_HEADER)
            // page icons: only remembered locally, the click is not passed on to the server
            if (onHeader && Config.storagePageIcons.value) {
                if (button == InputConstants.MOUSE_BUTTON_LEFT && !screen.menu.carried.isEmpty) {
                    PageIcons.set(card.page, screen.menu.carried)
                    return true
                }
                // modifiers of the click event, with the live keyboard state as a fallback
                if (button == InputConstants.MOUSE_BUTTON_RIGHT && (event.hasShiftDown() || mc.hasShiftDown())) {
                    PageIcons.remove(card.page)
                    return true
                }
            }
            if (button == InputConstants.MOUSE_BUTTON_RIGHT && onHeader) {
                startRename(card.page)
                return true
            }
            if (card.page == activePage) {
                // let vanilla handle slots of the open page; swallow clicks on its header / gaps
                return onHeader
            }
            if (button == InputConstants.MOUSE_BUTTON_LEFT && screen.menu.carried.isEmpty) {
                StorageOverlay.openPage(card.page)
            }
            return true
        }
        return false
    }

    fun mouseDragged(event: MouseButtonEvent): Boolean {
        if (!draggingScrollbar) return false
        dragScrollTo(event.y() / scale)
        return true
    }

    fun mouseReleased(): Boolean {
        if (!draggingScrollbar) return false
        draggingScrollbar = false
        return true
    }

    fun mouseScrolled(realX: Double, realY: Double, amount: Double): Boolean {
        val mx = realX / scale; val my = realY / scale
        if (!pagesArea.contains(mx, my) && !panel.contains(mx, my)) return false
        val step = 6f * Config.storageScrollSpeed.value
        scroll.target = (scroll.target - amount.toFloat() * step).coerceIn(0f, maxScroll())
        return true
    }

    private fun dragScrollTo(my: Double) {
        val frac = ((my - scrollTrack.y) / scrollTrack.h).coerceIn(0.0, 1.0)
        scroll.snap((frac * maxScroll()).toFloat())
    }

    /** Text fields eat the keyboard so typing "e" does not close the menu. */
    fun keyPressed(event: KeyEvent): Boolean {
        renameBox?.let { box ->
            when {
                event.isEscape() -> stopRename(save = false)
                event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER -> stopRename(save = true)
                else -> box.keyPressed(event)
            }
            return true
        }
        val s = search ?: return false
        if (s.isFocused) {
            if (event.isEscape()) s.isFocused = false
            else if (event.key() == InputConstants.KEY_RETURN) s.isFocused = false
            else s.keyPressed(event)
            return true
        }
        if (event.hasControlDownWithQuirk() && event.key() == InputConstants.KEY_F) {
            s.isFocused = true
            return true
        }
        return false
    }

    fun charTyped(event: CharacterEvent): Boolean {
        renameBox?.let { it.charTyped(event); return true }
        val s = search ?: return false
        if (!s.isFocused) return false
        s.charTyped(event)
        return true
    }

    private fun ensureWidgets() {
        if (search == null) {
            search = EditBox(mc.font, 0, 0, 100, 10, Component.literal("Search")).apply {
                setBordered(false)
                setMaxLength(64)
                setTextColor(Theme.TEXT)
            }
        }
    }

    private fun startRename(page: StoragePage) {
        stopRename(save = true)
        renaming = page
        renameBox = EditBox(mc.font, 0, 0, 100, 10, Component.literal("Page name")).apply {
            setBordered(false)
            setMaxLength(32)
            setTextColor(Theme.TEXT)
            value = page.customName ?: ""
            isFocused = true
            setCanLoseFocus(false)
            moveCursorToEnd(false)
        }
    }

    private fun stopRename(save: Boolean) {
        val page = renaming ?: return
        val box = renameBox
        if (save && box != null) {
            val name = box.value.trim()
            if (name.isEmpty() || name == page.defaultName) Config.pageNames.remove(page.index)
            else Config.pageNames[page.index] = name
            Config.save()
        }
        renaming = null
        renameBox = null
    }
}

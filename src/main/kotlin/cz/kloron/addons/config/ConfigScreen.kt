package cz.kloron.addons.config

import com.mojang.blaze3d.platform.InputConstants
import cz.kloron.addons.KloronAddons
import cz.kloron.addons.storage.OverlayView
import cz.kloron.addons.ui.*
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.world.item.component.ItemLore
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/**
 * Settings screen opened with /ka or /kloronaddons.
 * Layout: header (title, search, close) - sidebar with categories - scrollable list of option cards.
 * Every change is applied and saved immediately, so there is no "save" button to forget.
 * [onlyNew] opens it on the settings the last update added, until a category is clicked.
 */
class ConfigScreen(private val parent: Screen?, private var onlyNew: Boolean = false) : Screen(Component.literal("KloronAddons")) {
    private companion object {
        const val HEADER_H = 30
        const val SIDEBAR_W = 112
        const val ROW_PAD = 6
        const val CONTROL_W = 112
        const val CHOICE_W = 104
        private val modifierKeys = setOf(InputConstants.KEY_LSHIFT, InputConstants.KEY_RSHIFT, InputConstants.KEY_LCONTROL, InputConstants.KEY_RCONTROL, InputConstants.KEY_LALT, InputConstants.KEY_RALT)
        const val PREVIEW_H = 96
        const val SECTION_H = 14
        const val CONFIRM_MS = 3000L
        const val MAX_DESC_LINES = 2
        var lastCategory = Config.Category.GENERAL
        val openGroups = HashSet<String>()
    }

    private var category = lastCategory
    private lateinit var search: EditBox
    private val scroll = Anim(0f, 18f)
    private var contentHeight = 0
    private var draggingSlider: Config.Slider? = null
    // a slider whose number is being typed (click its number), and what was typed so far
    private var typingSlider: Config.Slider? = null
    private var typed = ""
    private var draggingScrollbar = false
    private var resetAllArmedUntil = 0L
    private val hoverAnims = HashMap<Any, Anim>()
    private val toggleAnims = HashMap<Config.Toggle, Anim>()

    // panel geometry, recomputed in init()
    private var px = 0; private var py = 0; private var pw = 0; private var ph = 0
    private val listX get() = px + SIDEBAR_W + 1
    private val listY get() = py + HEADER_H + 1
    private val listW get() = pw - SIDEBAR_W - 2
    private val listH get() = ph - HEADER_H - 2
    // settings inside an unfolded feature are indented under it
    private var indent = 0
    private val cardX get() = listX + 8 + indent
    private val cardW get() = listW - 16 - 6 - indent
    private val textW get() = cardW - CONTROL_W - 24

    /** Width for an option's name and description: toggles are narrow, so their text may use more room. */
    private fun textWidth(option: Config.Option<*>) = when (option) {
        is Config.Toggle -> cardW - 60
        is Config.Info -> cardW - 24
        else -> textW
    }

    override fun init() {
        pw = (width - 40).coerceAtMost(520).coerceAtLeast(300)
        // at a big GUI scale (1080p at 4x is 270 high) the panel takes almost all the height, so every category fits
        ph = (height - 40).coerceAtMost(320).coerceAtLeast(minOf(height - 8, 236))
        px = (width - pw) / 2
        py = (height - ph) / 2
        val old = if (::search.isInitialized) search.value else ""
        search = EditBox(font, px + pw - 150 - 26, py + 11, 150, 10, Component.literal("Search")).apply {
            setBordered(false)
            setMaxLength(48)
            value = old
            setResponder { scroll.snap(0f) }
            // re-apply the position so the unbordered text offsets are recalculated
            setX(px + pw - 150 - 26)
            setY(py + 11)
        }
        addWidget(search)
    }

    override fun isPauseScreen() = false

    override fun onClose() {
        commitTyped()
        Config.save()
        lastCategory = category
        minecraft.gui.setScreen(parent)
    }

    private fun hover(key: Any, hovered: Boolean): Float {
        val a = hoverAnims.getOrPut(key) { Anim(0f, 20f) }
        a.target = if (hovered) 1f else 0f
        return a.update()
    }

    /** A flat list from all categories: search results or the new settings. */
    private val searching get() = onlyNew || search.value.isNotBlank()
    private val previewCategories = setOf(Config.Category.LOOK, Config.Category.STORAGE, Config.Category.ITEMS, Config.Category.NAMES)
    private val showPreview get() = !searching && category in previewCategories

    /** Sidebar rows shrink a little on small screens so every category and "Reset all" fit. */
    private val sidebarStep get() = ((ph - HEADER_H - 40) / Config.Category.entries.size).coerceIn(12, 23)
    private val sidebarRowH get() = sidebarStep - 3
    private val resetAllArmed get() = System.currentTimeMillis() < resetAllArmedUntil

    private fun visibleOptions(): List<Config.Option<*>> {
        val q = search.value.trim().lowercase()
        return if (q.isEmpty() && onlyNew) Config.newOptions
        else if (q.isEmpty()) Config.options.filter { it.category == category }
        else Config.options.filter { q in it.name.lowercase() || q in it.description.lowercase() || q in it.category.title.lowercase() }
    }

    /** A row of the list: a setting, or a feature's header ([group] set; [option] is then its master switch, if any). */
    private class Entry(val option: Config.Option<*>?, val group: Config.Group?, val member: Boolean, val section: String? = null)

    private fun isOpen(g: Config.Group) = g.title in openGroups

    /** The list as shown: while searching every match on its own, otherwise features folded into one row. */
    private fun entries(): List<Entry> {
        val opts = visibleOptions()
        if (search.value.isNotBlank()) return opts.map { Entry(it, null, false) }
        val out = ArrayList<Entry>()
        var section: String? = null
        for (o in opts) {
            if (!onlyNew && o.section != section) { section = o.section; out += Entry(null, null, false, section) }
            val g = o.group
            // a new setting of a feature you already had is listed on its own
            if (g == null || onlyNew && Config.newOptions.none { it === g.master }) { out += Entry(o, null, false); continue }
            if (o !== g.members.first()) continue
            out += Entry(g.master, g, false)
            if (isOpen(g)) g.members.forEach { if (it !== g.master) out += Entry(it, null, true) }
        }
        return out
    }

    /** Folded headers are one line; an unfolded master switch is a full card with its description. */
    private fun headerOnly(e: Entry) = e.group != null && (e.option == null || !isOpen(e.group))

    private fun entryHeight(e: Entry): Int {
        indent = if (e.member) 10 else 0
        if (e.section != null) return SECTION_H
        return if (headerOnly(e)) 20 else rowHeight(e.option!!)
    }

    private fun nameX(arrow: Boolean) = cardX + 10 + if (arrow) 12 else 0

    /** Option name, shortened so it never runs into the control on the right. */
    private fun displayName(option: Config.Option<*>) = Draw.ellipsize(option.name, textWidth(option) - 14)

    private fun descLines(option: Config.Option<*>) = font.split(Component.literal(option.description), textWidth(option))

    private fun rowHeight(option: Config.Option<*>): Int {
        val lines = descLines(option).size.coerceAtMost(MAX_DESC_LINES)
        val extra = if (searching) 10 else 0
        return (ROW_PAD * 2 + 10 + lines * 10 + extra).coerceAtLeast(30)
    }

    /** Y of the first option card (below the preview, if shown), before scrolling. */
    private val firstRowY get() = listY + 8 + if (showPreview) PREVIEW_H + 6 else 0

    // ---------------------------------------------------------------------------------- render
    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) {
        graphics.fill(0, 0, width, height, Theme.backdrop())
    }

    override fun extractRenderState(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) {
        Theme.useMenu()
        val accent = Theme.accent

        // panel
        Draw.roundBordered(g, px - 1, py - 1, pw + 2, ph + 2, Theme.PANEL, Theme.PANEL_BORDER)

        // header
        g.fill(px, py + HEADER_H, px + pw, py + HEADER_H + 1, Theme.PANEL_BORDER)
        Draw.round(g, px + 10, py + 10, 8, 8, accent)
        Draw.text(g, "KloronAddons", px + 24, py + 11, Theme.TEXT)
        Draw.text(g, (if (onlyNew) "New in " else "") + "v${KloronAddons.VERSION}", px + 24 + Draw.width("KloronAddons") + 5, py + 11, Theme.TEXT_MUTED)

        // search field
        val sx = search.x - 6; val sy = py + 6; val sw = search.width + 10
        val searchHover = hover("search", inRect(mouseX, mouseY, sx, sy, sw, 18) || search.isFocused)
        Draw.roundBordered(g, sx, sy, sw, 18, Theme.SURFACE, Colors.lerp(Theme.SURFACE_BORDER, accent, searchHover))
        search.setTextColor(Theme.TEXT)
        search.setTextShadow(!Theme.isLight)
        search.extractWidgetRenderState(g, mouseX, mouseY, a)
        // own hint instead of EditBox's (that one always has a shadow, which looks muddy on the light theme)
        if (search.value.isEmpty() && !search.isFocused) Draw.text(g, "Search…  (Ctrl+F)", search.x, search.y, Theme.TEXT_MUTED)

        // close button
        val cx = px + pw - 22; val cy = py + 6
        val closeHover = hover("close", inRect(mouseX, mouseY, cx, cy, 16, 18))
        if (closeHover > 0.01f) Draw.round(g, cx, cy, 16, 18, Colors.alpha(Theme.SURFACE_HOVER, closeHover))
        Draw.centered(g, "✕", cx + 8, cy + 5, Colors.lerp(Theme.TEXT_DIM, Theme.TEXT, closeHover))

        // sidebar
        g.fill(px + SIDEBAR_W, py + HEADER_H + 1, px + SIDEBAR_W + 1, py + ph, Theme.PANEL_BORDER)
        var y = py + HEADER_H + 8
        val rowH = sidebarRowH
        val ty = (rowH - 8) / 2
        for (cat in Config.Category.entries) {
            val active = !searching && cat == category
            val h = hover(cat, inRect(mouseX, mouseY, px + 6, y, SIDEBAR_W - 12, rowH))
            if (active) Draw.round(g, px + 6, y, SIDEBAR_W - 12, rowH, Theme.SURFACE_HOVER)
            else if (h > 0.01f) Draw.round(g, px + 6, y, SIDEBAR_W - 12, rowH, Colors.alpha(Theme.SURFACE_HOVER, h))
            if (active) g.fill(px + 6, y + rowH / 5, px + 8, y + rowH - rowH / 5, accent)
            Draw.text(g, cat.icon, px + 14, y + ty, if (active) accent else Theme.TEXT_DIM)
            Draw.text(g, Draw.ellipsize(cat.title, SIDEBAR_W - 36), px + 27, y + ty, if (active) Theme.TEXT else Colors.lerp(Theme.TEXT_DIM, Theme.TEXT, h))
            y += sidebarStep
        }
        // reset all (needs a second click to confirm)
        val ry = py + ph - 26
        val resetHover = hover("resetAll", inRect(mouseX, mouseY, px + 6, ry, SIDEBAR_W - 12, 20))
        val armed = resetAllArmed
        if (armed) Draw.round(g, px + 6, ry, SIDEBAR_W - 12, 20, Colors.alpha(0xFFF43F5E.toInt(), 0.25f))
        else if (resetHover > 0.01f) Draw.round(g, px + 6, ry, SIDEBAR_W - 12, 20, Colors.alpha(Theme.SURFACE_HOVER, resetHover))
        Draw.text(g, if (armed) "Click to confirm" else "↺ Reset all", px + 13, ry + 6,
            if (armed) 0xFFF43F5E.toInt() else Colors.lerp(Theme.TEXT_MUTED, Theme.TEXT_DIM, resetHover))

        // option list
        drawOptions(g, mouseX, mouseY)

        // footer hint under the panel, only when there is room above the hotbar
        if (py + ph + 16 <= height - 24) Draw.centered(g, "Changes are saved automatically  ·  Esc to close", width / 2, py + ph + 6, Theme.TEXT_MUTED)
    }

    private fun drawOptions(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val entries = entries()
        val previewSpace = if (showPreview) PREVIEW_H + 6 else 0
        contentHeight = previewSpace + entries.sumOf { entryHeight(it) + 4 } + 8
        indent = 0
        val maxScroll = (contentHeight - listH).coerceAtLeast(0).toFloat()
        scroll.target = scroll.target.coerceIn(0f, maxScroll)
        val off = scroll.update().coerceIn(0f, maxScroll).toInt()
        val mouseInList = inRect(mouseX, mouseY, listX, listY, listW, listH)

        g.enableScissor(listX, listY, listX + listW, listY + listH)
        if (showPreview) {
            if (category == Config.Category.NAMES) drawLevelPreview(g, cardX, listY + 8 - off, cardW)
            else drawStoragePreview(g, cardX, listY + 8 - off, cardW)
        }
        var y = firstRowY - off

        if (entries.isEmpty()) {
            Draw.centered(g, if (onlyNew && search.value.isBlank()) "No new settings in this version" else "Nothing found", listX + listW / 2, listY + 30, Theme.TEXT_MUTED)
        }

        var tooltip: String? = null
        for (e in entries) {
            val rh = entryHeight(e)
            if (y + rh >= listY && y <= listY + listH) {
                val hovered = mouseInList && inRect(mouseX, mouseY, cardX, y, cardW, rh)
                if (e.section != null) {
                    Draw.text(g, e.section, cardX + 2, y + 5, Theme.accent)
                    val lx = cardX + 8 + Draw.width(e.section)
                    g.fill(lx, y + 9, cardX + cardW, y + 10, Theme.SURFACE_BORDER)
                    y += rh + 4
                    continue
                }
                if (e.member) g.fill(cardX - 6, y - 6, cardX - 5, y + rh, Theme.SURFACE_BORDER)
                val t = if (headerOnly(e)) drawHeader(g, e.group!!, y, rh, hovered)
                else drawCard(g, e.option!!, y, rh, hovered, mouseX, mouseY, arrow = e.group != null)
                if (t != null) tooltip = t
            }
            y += rh + 4
        }
        indent = 0
        g.disableScissor()
        tooltip?.let { g.setTooltipForNextFrame(font, font.split(Component.literal(it), 240), mouseX, mouseY) }

        // scrollbar
        if (maxScroll > 0) {
            val trackX = listX + listW - 6
            val thumbH = (listH * listH / contentHeight.toFloat()).toInt().coerceAtLeast(18)
            val thumbY = listY + ((listH - thumbH) * (off / maxScroll)).toInt()
            g.fill(trackX, listY + 2, trackX + 3, listY + listH - 2, Theme.SURFACE)
            Draw.round(g, trackX, thumbY, 3, thumbH, if (draggingScrollbar) Theme.accent else Theme.TEXT_MUTED)
        }
    }

    /** One setting's card; [arrow] marks an unfolded feature's master switch (click its name to fold it). Returns a tooltip. */
    private fun drawCard(g: GuiGraphicsExtractor, option: Config.Option<*>, y: Int, rh: Int, hovered: Boolean, mouseX: Int, mouseY: Int, arrow: Boolean): String? {
        var tooltip: String? = null
        val enabled = option.enabled
        val h = hover(option, hovered && enabled)
        Draw.roundBordered(g, cardX, y, cardW, rh, Colors.lerp(Theme.SURFACE, Theme.SURFACE_HOVER, h * 0.6f), Theme.SURFACE_BORDER)

        var ty = y + ROW_PAD
        if (searching) {
            Draw.text(g, option.category.title.uppercase(), cardX + 10, ty, Colors.alpha(Theme.accent, 0.9f))
            ty += 10
        }
        val name = displayName(option)
        if (arrow) Draw.text(g, "▼", cardX + 10, ty, Theme.accent)
        Draw.text(g, name, nameX(arrow), ty, if (enabled) Theme.TEXT else Theme.TEXT_MUTED)
        if (!option.isDefault) {
            val rx = nameX(arrow) + 4 + Draw.width(name)
            val rHover = hovered && inRect(mouseX, mouseY, rx - 2, ty - 2, 12, 12)
            Draw.text(g, "↺", rx, ty, if (rHover) Theme.TEXT else Theme.TEXT_MUTED)
            if (rHover) tooltip = "Reset to default"
        }
        ty += 12
        // long descriptions are cut to two lines; hovering the text shows all of it
        val lines = descLines(option)
        if (lines.size > MAX_DESC_LINES) {
            val last = lines[MAX_DESC_LINES - 1]
            Draw.text(g, "…", cardX + 10 + font.width(last) + 1, ty + 10 * (MAX_DESC_LINES - 1), Theme.TEXT_MUTED)
            if (hovered && mouseX < cardX + 10 + textWidth(option)) tooltip = option.description
        }
        for (line in lines.take(MAX_DESC_LINES)) {
            g.text(font, line, cardX + 10, ty, if (enabled) Theme.TEXT_DIM else Theme.TEXT_MUTED, false)
            ty += 10
        }

        val ctrlX = cardX + cardW - CONTROL_W - 10
        val ctrlCy = y + rh / 2
        when (option) {
            is Config.Toggle -> drawToggle(g, option, cardX + cardW - 36, ctrlCy - 6, hovered)
            is Config.Slider -> drawSlider(g, option, ctrlX, ctrlCy, mouseX, mouseY)
            is Config.ColorOption -> if (option.presets.isEmpty()) drawPickerButton(g, option, ctrlX, ctrlCy, mouseX, mouseY) else drawSwatches(g, option, ctrlX, ctrlCy, mouseX, mouseY)
            is Config.Choice -> drawChoice(g, option, ctrlCy, mouseX, mouseY)
            is Config.Info -> g.fill(cardX + 2, y + 4, cardX + 4, y + rh - 4, Theme.accent)
            is Config.Bind -> {
                val (bx, by, bw) = choiceRect(ctrlCy)
                val waiting = listening === option
                val bh = inRect(mouseX, mouseY, bx, by, bw, 16)
                Draw.roundBordered(g, bx, by, bw, 16, Theme.FIELD, if (waiting || bh) Theme.accent else Theme.SURFACE_BORDER)
                Draw.centered(g, Draw.ellipsize(if (waiting) "> press a key <" else option.label, bw - 8), bx + bw / 2, by + 4, if (waiting) Theme.accent else Theme.TEXT)
            }
            is Config.Action -> {
                val (bx, by, bw) = choiceRect(ctrlCy)
                val bh = inRect(mouseX, mouseY, bx, by, bw, 16)
                Draw.roundBordered(g, bx, by, bw, 16, if (bh) Theme.accent else Theme.FIELD, if (bh) Theme.accent else Theme.SURFACE_BORDER)
                Draw.centered(g, option.button, bx + bw / 2, by + 4, if (bh) 0xFF000000.toInt() else Theme.TEXT)
            }
        }
        if (!enabled) {
            // grey the control out and explain why on hover (toggles are narrow, so only cover the switch)
            val gx = if (option is Config.Toggle) cardX + cardW - 40 else ctrlX - 2
            g.fill(gx, y + 2, cardX + cardW - 2, y + rh - 2, Colors.withAlpha(Theme.SURFACE, 0xB4))
            if (hovered && mouseX >= gx) tooltip = option.disabledHint
        }
        return tooltip
    }

    /** A folded feature (or one without a master switch): arrow, name, and its on/off switch if it has one. */
    private fun drawHeader(g: GuiGraphicsExtractor, group: Config.Group, y: Int, rh: Int, hovered: Boolean): String? {
        val m = group.master
        val h = hover(group, hovered)
        Draw.roundBordered(g, cardX, y, cardW, rh, Colors.lerp(Theme.SURFACE, Theme.SURFACE_HOVER, 0.35f + h * 0.4f), Theme.SURFACE_BORDER)
        val open = isOpen(group)
        Draw.text(g, if (open) "▼" else "▶", cardX + 10, y + 6, if (open || h > 0.5f) Theme.accent else Theme.TEXT_DIM)
        Draw.text(g, Draw.ellipsize(group.title, cardW - 80), cardX + 22, y + 6, if (m == null || m.enabled) Theme.TEXT else Theme.TEXT_MUTED)
        if (m == null) {
            val n = "${group.members.size} settings"
            Draw.text(g, n, cardX + cardW - 10 - Draw.width(n), y + 6, Theme.TEXT_MUTED)
            return null
        }
        drawToggle(g, m, cardX + cardW - 36, y + rh / 2 - 6, hovered)
        if (!m.enabled) {
            g.fill(cardX + cardW - 40, y + 2, cardX + cardW - 2, y + rh - 2, Colors.withAlpha(Theme.SURFACE, 0xB4))
            return if (hovered) m.disabledHint else null
        }
        return null
    }

    // ------------------------------------------------------------------------------- controls
    private fun drawToggle(g: GuiGraphicsExtractor, option: Config.Toggle, x: Int, y: Int, hovered: Boolean) {
        val anim = toggleAnims.getOrPut(option) { Anim(if (option.value) 1f else 0f, 16f) }
        anim.target = if (option.value) 1f else 0f
        val t = anim.update()
        val track = Colors.lerp(if (hovered) Theme.SURFACE_BORDER else Theme.SLOT_BORDER, Theme.accent, t)
        Draw.round(g, x, y, 26, 12, track)
        val knobX = x + 2 + (12 * t).toInt()
        Draw.round(g, knobX, y + 2, 8, 8, Colors.lerp(if (Theme.isLight) 0xFFFFFFFF.toInt() else Theme.TEXT_DIM, 0xFFFFFFFF.toInt(), t))
    }

    private fun badgeWidth(option: Config.Slider) = maxOf(22, Draw.width(option.format(option.max)) + 8)

    /** Track start and width; the value badge sits right of the track and is as wide as the longest value. */
    private fun sliderGeometry(option: Config.Slider, x: Int) = (x + 4) to (CONTROL_W - badgeWidth(option) - 12)

    private fun drawSlider(g: GuiGraphicsExtractor, option: Config.Slider, x: Int, cy: Int, mouseX: Int, mouseY: Int) {
        val (tx, tw) = sliderGeometry(option, x)
        val frac = (option.value - option.min) / (option.max - option.min).toFloat()
        val hovered = inRect(mouseX, mouseY, tx - 4, cy - 6, tw + 8, 12) || draggingSlider === option
        g.fill(tx, cy - 1, tx + tw, cy + 1, Theme.SLOT_BORDER)
        g.fill(tx, cy - 1, tx + (tw * frac).toInt(), cy + 1, Theme.accent)
        val kx = tx + (tw * frac).toInt()
        val knob = if (Theme.isLight) Theme.accent else if (hovered) 0xFFFFFFFF.toInt() else Theme.TEXT
        Draw.round(g, kx - 3, cy - 4, 7, 8, knob)
        // value badge
        val bw = badgeWidth(option)
        val bx = x + CONTROL_W - bw
        val typing = typingSlider === option
        Draw.roundBordered(g, bx, cy - 7, bw, 14, Theme.FIELD, if (typing) Theme.accent else Theme.SURFACE_BORDER)
        Draw.centered(g, if (typing) typed + (if (System.currentTimeMillis() / 500 % 2 == 0L) "_" else " ") else option.format(), bx + bw / 2, cy - 3, Theme.TEXT)
    }

    private fun swatchPositions(option: Config.ColorOption, x: Int, cy: Int) = option.presets.mapIndexed { i, c ->
        val col = i % 4; val row = i / 4
        Triple(c, x + 20 + col * 22, cy - 10 + row * 11)
    }

    private fun pickerRect(x: Int, cy: Int) = intArrayOf(x + CONTROL_W - 74, cy - 8, 74, 16)

    /** A colour with no presets: its colour and hex code, opening [ColorPickerScreen]. */
    private fun drawPickerButton(g: GuiGraphicsExtractor, option: Config.ColorOption, x: Int, cy: Int, mouseX: Int, mouseY: Int) {
        val (bx, by, bw, bh) = pickerRect(x, cy)
        val hovered = inRect(mouseX.toDouble(), mouseY.toDouble(), bx, by, bw, bh)
        Draw.roundBordered(g, bx, by, bw, bh, if (hovered) Theme.SURFACE_HOVER else Theme.FIELD, if (hovered) Theme.accent else Theme.SURFACE_BORDER)
        Draw.round(g, bx + 4, by + 4, 16, 8, option.value or 0xFF000000.toInt())
        Draw.text(g, "#%06X".format(option.value and 0xFFFFFF), bx + 25, by + 4, Theme.TEXT)
    }

    private fun drawSwatches(g: GuiGraphicsExtractor, option: Config.ColorOption, x: Int, cy: Int, mouseX: Int, mouseY: Int) {
        val ring = if (Theme.isLight) 0xFF18181B.toInt() else 0xFFFFFFFF.toInt()
        for ((color, sx, sy) in swatchPositions(option, x, cy)) {
            val selected = option.value == color
            val hovered = inRect(mouseX, mouseY, sx, sy, 18, 9)
            val fill = if (hovered && !selected) Colors.lerp(color, 0xFFFFFFFF.toInt(), 0.25f) else color
            if (color == cz.kloron.addons.config.AUTO_COLOR) {
                if (selected) Draw.round(g, sx - 1, sy - 1, 20, 11, ring)
                Draw.roundBordered(g, sx, sy, 18, 9, Theme.FIELD, if (hovered) Theme.accent else Theme.TEXT_MUTED)
                Draw.text(g, "A", sx + 7, sy + 1, Theme.TEXT, false)
                continue
            }
            if (color == RAINBOW) {
                if (selected) Draw.round(g, sx - 1, sy - 1, 20, 11, ring)
                for (i in 0 until 6) g.fill(sx + i * 3, sy, sx + i * 3 + 3, sy + 9, Colors.hsv(i / 6f, 0.75f, 1f))
                continue
            }
            if (selected) {
                Draw.round(g, sx - 1, sy - 1, 20, 11, ring)
                Draw.round(g, sx, sy, 18, 9, fill)
            } else {
                // thin edge so very dark (or very light) presets stay visible on the card
                Draw.roundBordered(g, sx, sy, 18, 9, fill, Colors.lerp(color, Theme.TEXT_MUTED, 0.45f))
            }
        }
    }

    private fun choiceRect(cy: Int) = Triple(cardX + cardW - 10 - CHOICE_W, cy - 8, CHOICE_W)

    /** "‹  value  ›" selector: the left half goes back, the right half forward. */
    private fun drawChoice(g: GuiGraphicsExtractor, option: Config.Choice, cy: Int, mouseX: Int, mouseY: Int) {
        val (x, y, w) = choiceRect(cy)
        val hovered = inRect(mouseX, mouseY, x, y, w, 16)
        val leftHover = hovered && mouseX < x + w / 2
        Draw.roundBordered(g, x, y, w, 16, Theme.FIELD, if (hovered) Theme.accent else Theme.SURFACE_BORDER)
        Draw.text(g, "‹", x + 6, y + 4, if (hovered && leftHover) Theme.accent else Theme.TEXT_MUTED)
        Draw.text(g, "›", x + w - 9, y + 4, if (hovered && !leftHover) Theme.accent else Theme.TEXT_MUTED)
        Draw.centered(g, Draw.ellipsize(option.label, w - 26), x + w / 2, y + 4, Theme.TEXT)
        // position dots under the value
        val n = option.labels.size
        val dotsX = x + w / 2 - (n * 4 - 2) / 2
        for (i in 0 until n) g.fill(dotsX + i * 4, y + 13, dotsX + i * 4 + 2, y + 14, if (i == option.value) Theme.accent else Theme.SURFACE_BORDER)
    }

    // -------------------------------------------------------------------------------- preview
    /** Sample items with SkyBlock-like names and descriptions, so the item overlays show in the preview. */
    private val previewItems by lazy {
        fun item(item: net.minecraft.world.level.ItemLike, count: Int, rarity: String, name: String? = null, vararg lore: String) =
            ItemStack(item, count).apply {
                if (name != null) set(DataComponents.CUSTOM_NAME, Component.literal(name))
                set(DataComponents.LORE, ItemLore(lore.map { Component.literal(it) } + Component.literal(rarity)))
            }
        listOf(
            item(Items.DIAMOND_SWORD, 1, "LEGENDARY DUNGEON SWORD", "Hyperion ✪✪✪✪✪➎"),
            item(Items.ENDER_PEARL, 16, "COMMON"),
            item(Items.PLAYER_HEAD, 1, "LEGENDARY", "[Lvl 100] Golden Dragon"),
            item(Items.BLAZE_ROD, 32, "RARE"),
            ItemStack.EMPTY,
            item(Items.EMERALD_BLOCK, 12, "UNCOMMON"),
            item(Items.NETHER_STAR, 1, "MYTHIC"),
            item(Items.BOW, 1, "EPIC DUNGEON BOW", "Juju Shortbow ✪✪✪"),
            item(Items.ENCHANTED_BOOK, 1, "COMMON", "Enchanted Book", "Sharpness VI", ""),
            ItemStack.EMPTY,
            item(Items.SUGAR_CANE, 64, "COMMON"),
            item(Items.GOLDEN_APPLE, 7, "DIVINE"),
        )
    }

    /** Every new level tier of the picked colour set, with names, plus Hypixel's last colours for comparison. */
    private fun drawLevelPreview(g: GuiGraphicsExtractor, x: Int, y: Int, w: Int) {
        Draw.roundBordered(g, x, y, w, PREVIEW_H, Theme.SURFACE, Theme.SURFACE_BORDER)
        val set = LevelColors.sets[Config.levelColorSet.value.coerceIn(0, LevelColors.sets.size - 1)]
        Draw.text(g, "PREVIEW", x + 10, y + 8, Colors.alpha(Theme.accent, 0.9f))
        Draw.text(g, Draw.ellipsize("${set.name} colour set", w - Draw.width("PREVIEW") - 26),
            x + 10 + Draw.width("PREVIEW") + 6, y + 8, Theme.TEXT_MUTED)

        // Hypixel's own last colours, so you can see where the new ones start
        var hx = x + 10
        Draw.text(g, "Hypixel", hx, y + 24, Theme.TEXT_MUTED); hx += Draw.width("Hypixel") + 6
        for ((lvl, rgb) in listOf(400 to 0xFFAA00, 440 to 0xFF5555, 480 to 0xAA0000)) {
            hx = drawLevel(g, lvl, null, rgb, hx, y + 24) + 5
        }
        Draw.text(g, "→ new", hx + 1, y + 24, Theme.TEXT_MUTED)

        // the seven new tiers: number on top, colour name below
        val cellW = (w - 20) / LevelColors.levels.size
        val numW = Draw.width("[760]")
        for ((i, level) in LevelColors.levels.withIndex()) {
            val tier = set.tiers[i]
            val cx = x + 10 + i * cellW
            drawLevel(g, level, tier, 0, cx + (cellW - numW) / 2, y + 42)
            val name = Draw.ellipsize(tier.name, ((cellW - 2) / 0.75f).toInt())
            val pose = g.pose()
            pose.pushMatrix()
            pose.translate(cx + (cellW - Draw.width(name) * 0.75f) / 2f, y + 54f)
            pose.scale(0.75f, 0.75f)
            Draw.text(g, name, 0, 0, Theme.TEXT_DIM)
            pose.popMatrix()
        }

        // how a few players look in the tab list
        g.fill(x + 10, y + 68, x + w - 10, y + 69, Theme.SURFACE_BORDER)
        var tx = x + 10
        for ((lvl, who) in listOf(538 to "Kloron", 655 to "Steve", 731 to "Alex", 802 to "Notch")) {
            val nameEnd = tx + Draw.width("[$lvl]") + 3 + Draw.width(who)
            if (nameEnd > x + w - 10) break
            val end = drawLevel(g, lvl, LevelColors.tierFor(lvl), 0, tx, y + 76)
            Draw.text(g, who, end + 3, y + 76, Theme.TEXT)
            tx = nameEnd + 10
        }
    }

    /** Draws "[613]" with the digits coloured by [tier] (or the fixed [rgb]); returns the x after it. */
    private fun drawLevel(g: GuiGraphicsExtractor, level: Int, tier: LevelColors.Tier?, rgb: Int, x: Int, y: Int): Int {
        var cx = x
        Draw.text(g, "[", cx, y, Theme.TEXT_MUTED); cx += Draw.width("[")
        val digits = level.toString()
        for ((i, ch) in digits.withIndex()) {
            val c = if (tier != null) LevelColors.colorAt(tier, i, digits.length) else rgb
            Draw.text(g, ch.toString(), cx, y, 0xFF000000.toInt() or c, !Theme.isLight)
            cx += Draw.width(ch.toString())
        }
        Draw.text(g, "]", cx, y, Theme.TEXT_MUTED)
        return cx + Draw.width("]")
    }

    /** A small live sample of the storage window, drawn with the storage theme. */
    private fun drawStoragePreview(g: GuiGraphicsExtractor, x: Int, y: Int, w: Int) {
        Draw.roundBordered(g, x, y, w, PREVIEW_H, Theme.SURFACE, Theme.SURFACE_BORDER)
        Draw.text(g, "PREVIEW", x + 10, y + 8, Colors.alpha(Theme.accent, 0.9f))
        Draw.text(g, Draw.ellipsize(if (category != Config.Category.LOOK) "Open your Ender Chest to see it for real" else if (Config.CUSTOM_THEME in openGroups) "Your custom theme" else "Your menu theme", w - Draw.width("PREVIEW") - 26),
            x + 10 + Draw.width("PREVIEW") + 6, y + 8, Theme.TEXT_MUTED)

        // Look: the menu's own colours, or the custom theme while its settings are unfolded
        if (category != Config.Category.LOOK) Theme.useStorage()
        else if (Config.CUSTOM_THEME in openGroups) Theme.useCustomPreview()
        val cardW = 9 * 18 + 10
        val cards = ((w - 20 + 7) / (cardW + 7)).coerceIn(1, 2)
        val panelW = cards * cardW + (cards - 1) * 7 + 12
        val panelX = x + (w - panelW) / 2
        val panelY = y + 22
        val panelH = PREVIEW_H - 28
        Draw.roundBordered(g, panelX, panelY, panelW, panelH, Theme.PANEL, Theme.PANEL_BORDER)
        for (i in 0 until cards) {
            val cx = panelX + 6 + i * (cardW + 7)
            val cy = panelY + 6
            val ch = panelH - 12
            val active = i == 0
            Draw.roundBordered(g, cx, cy, cardW, ch, Theme.SURFACE, if (active) Theme.accent else Theme.SURFACE_BORDER)
            g.fill(cx + 4, cy + 5, cx + 6, cy + 10, if (active) Theme.ENDER else Theme.BACKPACK)
            Draw.text(g, if (active) "Ender Chest 1" else "Backpack 1", cx + 10, cy + 4, if (active) Theme.TEXT else Theme.TEXT_DIM)
            val items = if (active) previewItems else previewItems.reversed().take(5)
            val filled = items.count { !it.isEmpty }
            val label = if (active) "● open" else if (Config.storageFillBar.value) "$filled/18" else "#1"
            Draw.text(g, label, cx + cardW - Draw.width(label) - 5, cy + 4, if (active) Theme.accent else Theme.TEXT_MUTED)
            if (Config.storageFillBar.value) {
                g.fill(cx + 6, cy + 13, cx + cardW - 6, cy + 14, Theme.SLOT_BORDER)
                g.fill(cx + 6, cy + 13, cx + 6 + (cardW - 12) * filled / 18, cy + 14, Theme.accent)
            }
            val gx = cx + 5; val gy = cy + 15
            OverlayView.drawSlotGrid(g, gx, gy, 2, Config.storageSlotStyle.value)
            for ((j, stack) in items.withIndex()) {
                if (stack.isEmpty || j >= 18) continue
                val sx = gx + (j % 9) * 18 + 1
                val sy = gy + (j / 9) * 18 + 1
                ItemExtras.drawBehind(g, stack, sx, sy, inStorage = true)
                g.item(stack, sx, sy)
                g.itemDecorations(font, stack, sx, sy)
                ItemExtras.drawFront(g, stack, sx, sy, inStorage = true)
            }
        }
        Theme.useMenu()
    }

    // ---------------------------------------------------------------------------------- input
    /** The key option waiting for its new key or mouse button. */
    private var listening: Config.Bind? = null

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        listening?.let {
            it.set(Config.Bind.encode(InputConstants.Type.MOUSE.getOrCreate(event.button()), event.modifiers()))
            listening = null; Config.save(); return true
        }
        commitTyped()
        val mx = event.x(); val my = event.y()
        val button = event.button()
        if (button != InputConstants.MOUSE_BUTTON_LEFT && button != InputConstants.MOUSE_BUTTON_RIGHT) {
            return super.mouseClicked(event, doubleClick)
        }

        // search: right-click clears it
        if (inRect(mx, my, search.x - 6, py + 6, search.width + 10, 18)) {
            setFocused(search); search.isFocused = true
            if (button == InputConstants.MOUSE_BUTTON_RIGHT) { search.value = ""; return true }
            return super.mouseClicked(event, doubleClick)
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return clickOption(mx, my, forward = false)

        // close
        if (inRect(mx, my, px + pw - 22, py + 6, 16, 18)) { onClose(); return true }
        search.isFocused = false
        setFocused(null)

        // sidebar
        var y = py + HEADER_H + 8
        for (cat in Config.Category.entries) {
            if (inRect(mx, my, px + 6, y, SIDEBAR_W - 12, sidebarRowH)) {
                category = cat
                onlyNew = false
                search.value = ""
                scroll.snap(0f)
                return true
            }
            y += sidebarStep
        }
        if (inRect(mx, my, px + 6, py + ph - 26, SIDEBAR_W - 12, 20)) {
            if (resetAllArmed) {
                Config.options.forEach { it.reset() }
                Config.save()
                resetAllArmedUntil = 0
            } else {
                resetAllArmedUntil = System.currentTimeMillis() + CONFIRM_MS
            }
            return true
        }
        resetAllArmedUntil = 0

        // scrollbar
        if (contentHeight > listH && inRect(mx, my, listX + listW - 8, listY, 8, listH)) {
            draggingScrollbar = true
            dragScrollTo(my)
            return true
        }
        return clickOption(mx, my, forward = true) || super.mouseClicked(event, doubleClick)
    }

    /** [forward] = left click; a right click steps choices backwards and does nothing else. */
    private fun clickOption(mx: Double, my: Double, forward: Boolean): Boolean {
        if (!inRect(mx, my, listX, listY, listW, listH)) return false
        var oy = firstRowY - scroll.value.toInt()
        for (e in entries()) {
            val rh = entryHeight(e)
            if (inRect(mx, my, cardX, oy, cardW, rh)) try {
                if (e.section != null) return true
                if (e.group != null) {
                    val m = e.group.master
                    val nameY = oy + ROW_PAD + if (searching) 10 else 0
                    if (forward && m != null && !headerOnly(e) && !m.isDefault &&
                        inRect(mx, my, nameX(true) + 2 + Draw.width(displayName(m)), nameY - 2, 12, 12)) { m.reset(); Config.save(); return true }
                    if (m != null && mx >= cardX + cardW - 44) {
                        if (forward && m.enabled) { m.set(!m.value); Config.save() }
                    } else if (forward) {
                        if (!openGroups.remove(e.group.title)) openGroups += e.group.title
                    }
                    return true
                }
                val option = e.option!!
                if (!option.enabled) return true
                val cy = oy + rh / 2
                val nameY = oy + ROW_PAD + if (searching) 10 else 0
                val rx = cardX + 14 + Draw.width(displayName(option))
                if (forward && !option.isDefault && inRect(mx, my, rx - 2, nameY - 2, 12, 12)) {
                    option.reset(); Config.save(); return true
                }
                if (option is Config.Choice) {
                    val (x, y, w) = choiceRect(cy)
                    val back = !forward || (inRect(mx, my, x, y, w, 16) && mx < x + w / 2)
                    option.set(option.value + if (back) -1 else 1)
                    Config.save()
                    return true
                }
                if (!forward) return true
                val ctrlX = cardX + cardW - CONTROL_W - 10
                when (option) {
                    is Config.Toggle -> { option.set(!option.value); Config.save() }
                    is Config.Slider -> {
                        val (tx, tw) = sliderGeometry(option, ctrlX)
                        val bw = badgeWidth(option)
                        if (inRect(mx, my, ctrlX + CONTROL_W - bw, cy - 7, bw, 14)) { typingSlider = option; typed = "" }
                        else if (inRect(mx, my, tx - 6, cy - 8, tw + 12, 16)) {
                            draggingSlider = option
                            setSliderFromMouse(option, mx)
                        }
                    }
                    is Config.ColorOption -> if (option.presets.isEmpty()) {
                        val (bx, by, bw, bh) = pickerRect(ctrlX, cy)
                        if (inRect(mx, my, bx, by, bw, bh)) minecraft.gui.setScreen(ColorPickerScreen(this, option))
                    } else {
                        swatchPositions(option, ctrlX, cy).firstOrNull { (_, sx, sy) -> inRect(mx, my, sx - 1, sy - 1, 20, 11) }?.let {
                            option.set(it.first); Config.save()
                        }
                    }
                    is Config.Choice -> {}
                    is Config.Info -> {}
                    is Config.Bind -> if (inRect(mx, my, choiceRect(cy).first, cy - 8, CHOICE_W, 16)) listening = option
                    is Config.Action -> option.run()
                }
                return true
            } finally { indent = 0 }
            oy += rh + 4
        }
        indent = 0
        return false
    }

    private fun setSliderFromMouse(option: Config.Slider, mx: Double) {
        val (tx, tw) = sliderGeometry(option, cardX + cardW - CONTROL_W - 10)
        val frac = ((mx - tx) / tw).coerceIn(0.0, 1.0)
        option.set(option.min + Math.round(frac * (option.max - option.min)).toInt())
    }

    private fun dragScrollTo(my: Double) {
        val maxScroll = (contentHeight - listH).coerceAtLeast(0)
        val frac = ((my - listY) / listH).coerceIn(0.0, 1.0)
        scroll.snap((frac * maxScroll).toFloat())
    }

    override fun mouseDragged(event: MouseButtonEvent, dx: Double, dy: Double): Boolean {
        draggingSlider?.let { setSliderFromMouse(it, event.x()); return true }
        if (draggingScrollbar) { dragScrollTo(event.y()); return true }
        return super.mouseDragged(event, dx, dy)
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        if (draggingSlider != null) { draggingSlider = null; Config.save(); return true }
        if (draggingScrollbar) { draggingScrollbar = false; return true }
        return super.mouseReleased(event)
    }

    override fun mouseScrolled(x: Double, y: Double, scrollX: Double, scrollY: Double): Boolean {
        val max = (contentHeight - listH).coerceAtLeast(0).toFloat()
        scroll.target = (scroll.target - scrollY.toFloat() * 24f).coerceIn(0f, max)
        return true
    }

    /** Sets the typed number (kept within the slider's range); nothing typed keeps the old value. */
    private fun commitTyped() {
        val option = typingSlider ?: return
        typed.toIntOrNull()?.let { option.set(it); Config.save() }
        typingSlider = null
    }

    override fun charTyped(event: net.minecraft.client.input.CharacterEvent): Boolean {
        if (typingSlider == null) return super.charTyped(event)
        val minus = event.codepoint() == '-'.code && typed.isEmpty() && typingSlider!!.min < 0
        if ((minus || event.codepoint() in '0'.code..'9'.code) && typed.length < 6) typed += event.codepointAsString()
        return true
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        if (typingSlider != null) {
            when (event.key()) {
                InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> commitTyped()
                InputConstants.KEY_ESCAPE -> typingSlider = null
                InputConstants.KEY_BACKSPACE -> typed = typed.dropLast(1)
            }
            return true
        }
        listening?.let {
            if (event.isEscape()) { listening = null; return true }
            // Shift, Ctrl and Alt alone wait for the key that goes with them
            if (event.key() in modifierKeys) return true
            it.set(Config.Bind.encode(InputConstants.getKey(event), event.modifiers()))
            listening = null; Config.save(); return true
        }
        if (search.isFocused) {
            if (event.isEscape()) { search.isFocused = false; setFocused(null); return true }
            if (search.keyPressed(event)) return true
        }
        // Ctrl+F jumps to the search field
        if (event.hasControlDownWithQuirk() && event.key() == InputConstants.KEY_F) {
            setFocused(search); search.isFocused = true; return true
        }
        return super.keyPressed(event)
    }
}

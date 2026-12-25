package cz.kloron.addons.slayer

import cz.kloron.addons.config.Config
import cz.kloron.addons.ui.Colors
import cz.kloron.addons.ui.Draw
import cz.kloron.addons.ui.HudEditorScreen
import cz.kloron.addons.ui.HudLayout
import cz.kloron.addons.ui.Theme
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.resources.Identifier
import kotlin.math.ceil

/**
 * Slayer panel (quest, times, stats) and the big slayer texts. Each one is a [HudLayout] element,
 * so players can move and resize it in the HUD editor. Drawing only.
 */
object SlayerHud {
    /** One HUD element ready to draw: its size before scaling and how to draw it at (0,0). */
    class Piece(val element: HudLayout.Element, val w: Int, val h: Int, val draw: (GuiGraphicsExtractor) -> Unit)

    fun init() {
        // under the panels
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("kloronaddons", "attunement")) { g, t -> if (!hiddenByTab()) SlayerWorld.drawAttunementLabels(g, t.getGameTimeDeltaPartialTick(false)) }
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("kloronaddons", "slayer")) { g, _ -> draw(g) }
    }

    /** "Hide HUD while Tab is held": the player list key is down in game. Also while an RNG drop is revealed. */
    @JvmStatic
    fun hiddenByTab(): Boolean {
        val mc = Minecraft.getInstance()
        return cz.kloron.addons.ui.RngDrop.running || Config.hideHudOnTab.value && mc.gui.screen() == null && mc.options.keyPlayerList.isDown
    }

    private fun draw(g: GuiGraphicsExtractor) {
        val mc = Minecraft.getInstance()
        // the editor draws its own copies
        if (mc.gui.hud.isHidden || hiddenByTab()) return
        // with a menu open the panel stays only for your inventory (its session buttons) and chat:
        // big windows like the storage or the item overview would be covered by it
        val screen = mc.gui.screen()
        // your inventory draws them itself, above its potion effect list (see [drawOnScreen])
        if (screen != null && screen !is net.minecraft.client.gui.screens.ChatScreen) return
        drawPieces(g)
    }

    /** From your inventory, after it is drawn: the effect list (long with a God Potion) can't cover the panels and their buttons. */
    @JvmStatic
    fun drawOnScreen(g: GuiGraphicsExtractor, only: HudLayout.Element? = null) {
        if (Minecraft.getInstance().gui.hud.isHidden) return
        if (only == null) drawPieces(g) else pieces(sample = false).firstOrNull { it.element === only }?.let { p -> HudLayout.place(g, p.element, p.w, p.h) { p.draw(g) } }
    }

    private fun drawPieces(g: GuiGraphicsExtractor) {
        // in your inventory the helmet has its own panel you can click and scroll ([HelmetPanel])
        val screen = Minecraft.getInstance().gui.screen() as? net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<*>
        val helmetOwn = screen != null && HelmetPanel.shown(screen)
        for (p in pieces(sample = false)) if (helmetOwn && (p.element === HudLayout.helmet || p.element === HudLayout.helmetDrops)) continue else if (Slayer.active || p.element === HudLayout.helmet || p.element === HudLayout.helmetDrops || (p.element === HudLayout.slayerProfit && Slayer.profitShown) || p.element === HudLayout.pickaxe || p.element === HudLayout.forge || p.element === HudLayout.fiesta || p.element === HudLayout.miningProfit || p.element === HudLayout.goal || p.element === HudLayout.gummy || p.element === HudLayout.dungeon || p.element === HudLayout.ragnarock || p.element === HudLayout.music) HudLayout.place(g, p.element, p.w, p.h) { p.draw(g) }
    }

    private var cached: List<Piece> = emptyList()
    private var cachedAt = 0L

    /**
     * The elements to draw now, or with [sample] all of them with example content (HUD editor).
     * Built once per frame: drawing and the buttons under the panels all ask for them.
     */
    fun pieces(sample: Boolean): List<Piece> {
        if (sample) return build(true)
        val now = System.nanoTime()
        if (now - cachedAt > 10_000_000L) { cached = build(false); cachedAt = now }
        return cached
    }

    private fun build(sample: Boolean): List<Piece> {
        val out = ArrayList<Piece>()
        val now = System.currentTimeMillis()

        val hidden = !sample && Slayer.panelHidden
        // idle hiding is for the quest panel: where slayer mobs live the profit panel stays
        val profitStays = !sample && Config.slayerHud.value && hidden && Slayer.areaType() != null
        if (sample || (Config.slayerHud.value && !hidden) || profitStays) {
            // the editor shows your real panel when there is one, the example only otherwise
            val rows = if (sample) Slayer.panelRows().ifEmpty { Slayer.samplePanel() } else Slayer.panelRows().toMutableList().also { r ->
                if (Config.svenSolver.value && SlayerWorld.possessing && r.isNotEmpty()) {
                    val chief = SlayerWorld.soulChiefName
                    r.add(1, Slayer.Row.Note(if (chief != null) "Hit the $chief" else "Boss hid in a chief - finding it...", Colors.live(Config.slayerSolverColor.value)))
                }
            }
            if (rows.isNotEmpty() && !profitStays) out += panel(rows)
            val profit = if (sample) Slayer.profitRows().ifEmpty { Slayer.sampleProfit() } else Slayer.profitRows().let { rows ->
                // as tall as the longer of session and total: the switch under it stays put when you flip it
                val other = Slayer.profitRows(if (SlayerProfit.shown === SlayerProfit.total) SlayerProfit.session else SlayerProfit.total)
                val inInventory = Minecraft.getInstance().gui.screen() is net.minecraft.client.gui.screens.inventory.InventoryScreen
                if (inInventory && rows.isNotEmpty() && other.size > rows.size) rows + List(other.size - rows.size) { Slayer.Row.Note("", 0) } else rows
            }
            if (profit.isNotEmpty()) out += panel(profit, HudLayout.slayerProfit)
        }

        val alert = Slayer.alert
        if (sample) out += big(HudLayout.alerts, "BOSS SPAWNED", 0xFFFF5555.toInt(), 2.5f)
        else if (alert != null && now < Slayer.alertUntil) out += big(HudLayout.alerts, alert, Slayer.alertColor, 2.5f)

        val pillar = if (sample) 4 else SlayerWorld.pillarSeconds
        if (pillar != null) out += big(HudLayout.pillar, "PILLAR ${pillar}s", if (pillar <= 2) cz.kloron.addons.ui.Access.badColor() else cz.kloron.addons.ui.Access.warnColor(), 2.5f)

        val demons = if (sample) 2.4 else SlayerWorld.demonSeconds
        if (demons != null) out += big(HudLayout.demons, "DEMONS %.1fs".format(java.util.Locale.ROOT, demons), if (demons <= 0.5) cz.kloron.addons.ui.Access.goodColor() else cz.kloron.addons.ui.Access.warnColor(), 2.5f)

        val helmet = if (sample) DoubleOrNothing.panelRows().ifEmpty { DoubleOrNothing.samplePanel() } else DoubleOrNothing.panelRows()
        if (helmet.isNotEmpty()) out += panel(helmet, HudLayout.helmet)
        val drops = if (sample) DoubleOrNothing.dropRows().ifEmpty { if (Config.helmetCompact.value) emptyList() else DoubleOrNothing.sampleDrops() } else DoubleOrNothing.dropRows()
        if (drops.isNotEmpty()) out += panel(drops, HudLayout.helmetDrops)

        out += cz.kloron.addons.mining.Mining.pieces(sample)
        out += cz.kloron.addons.mining.MiningProfit.pieces(sample)
        out += cz.kloron.addons.session.Goal.pieces(sample)
        out += GummyBear.pieces(sample)
        out += RngMeter.pieces(sample)
        out += cz.kloron.addons.dungeon.Dungeons.pieces(sample)
        out += cz.kloron.addons.ui.Music.pieces(sample)
        out += cz.kloron.addons.ui.Ragnarock.pieces(sample)
        if (sample) out += cz.kloron.addons.ui.ChatTabs.piece() // in game it belongs to the open chat, not the HUD
        if (sample) out += attunement("ASHEN", SlayerWorld.Attunement.ASHEN.color, "Firedust Dagger - ready")
        else SlayerWorld.attunement?.let { out += attunement(it.name, it.color, SlayerWorld.daggerHint()) }
        return out
    }

    /**
     * The slayer panel: the boss in its slayer colour, a bar (progress, or the boss timer against your
     * PB), then label - value rows with the values lined up on the right.
     */
    /** Height of one panel row (rows start [PAD] below the panel's top). */
    fun height(r: Slayer.Row) = when (r) {
        is Slayer.Row.Title -> if (r.icon != null) 19 else 14
        is Slayer.Row.Bar -> 17
        else -> 11
    }
    const val PAD = 5

    fun panel(rows: List<Slayer.Row>, element: HudLayout.Element = HudLayout.slayerPanel): Piece {
        val pad = 5
        val gap = 12
        // "Line up item names": every amount in one column, the names in a straight line after it
        val countCol = if (Config.hudAlignItems.value) rows.filterIsInstance<Slayer.Row.Item>().maxOfOrNull { Draw.width(it.count) } ?: 0 else 0
        val inner = rows.maxOf { r ->
            when (r) {
                is Slayer.Row.Title -> Draw.width(r.text) + (if (r.icon != null) 18 else 0)
                is Slayer.Row.Bar -> Draw.width(r.left) + gap + Draw.width(r.right)
                is Slayer.Row.Stat -> Draw.width(r.label) + gap + Draw.width(r.value)
                is Slayer.Row.Note -> Draw.width(r.text)
                is Slayer.Row.Item -> (if (countCol > 0) countCol + Draw.width(" ") + Draw.width(r.name) else Draw.width(r.label)) + gap + Draw.width(r.value)
            }
        }.coerceAtLeast(110)
        val bw = inner + pad * 2 + 2
        val bh = rows.sumOf { height(it) } + pad * 2 - 2
        return Piece(element, bw, bh) { g ->
            Theme.useMenu()
            // light themes: dark text without shadow, pale slayer colours darkened so they stay readable
            // a see-through panel shows the game behind it: light text with a shadow, whatever the theme
            val o = element.opacity / 100f * Config.hudOpacity.value / 100f
            val seeThrough = o < 0.7f
            val light = Theme.isLight && !seeThrough
            val shadow = !light
            val grey = 0xFF9CA3AF.toInt()
            val muted = if (seeThrough) 0xFFE5E7EB.toInt() else Theme.TEXT_MUTED
            fun ink(c: Int) = when {
                seeThrough && c == grey -> muted
                light && Colors.luminance(c) > 0.35f -> Colors.lerp(c, 0xFF000000.toInt(), 0.5f)
                else -> c
            }
            Draw.roundBordered(g, 0, 0, bw, bh, Colors.alpha(Theme.PANEL, o), Colors.alpha(Theme.PANEL_BORDER, o))
            val x = pad + 2
            val right = bw - pad
            var y = pad
            for (r in rows) {
                when (r) {
                    is Slayer.Row.Title -> {
                        val c = ink(Config.panelColorOf(element) ?: r.color)
                        if (Config.hudEdge.value && element.edge) g.fill(1, 1, 3, bh - 1, c)
                        val icon = r.icon
                        if (icon != null) g.item(icon, x, y - 1)
                        val ty = if (icon != null) y + 3 else y
                        Draw.text(g, r.text, if (icon != null) x + 18 else x, ty, c, shadow)
                        g.fill(x, ty + 11 + (if (icon != null) 2 else 0), right, ty + 12 + (if (icon != null) 2 else 0), Colors.withAlpha(c, 70))
                    }
                    is Slayer.Row.Bar -> {
                        Draw.text(g, r.left, x, y, Theme.TEXT, shadow)
                        Draw.text(g, r.right, right - Draw.width(r.right), y, if (seeThrough) muted else Theme.TEXT_DIM, shadow)
                        val by = y + 10
                        g.fill(x, by, right, by + 4, Colors.withAlpha(0x000000, if (light) 40 else 110))
                        val fill = x + ((right - x) * r.fraction).toInt()
                        if (fill > x) g.fill(x, by, fill, by + 4, 0xFF000000.toInt() or (ink(r.color) and 0xFFFFFF))
                    }
                    is Slayer.Row.Stat -> {
                        Draw.text(g, r.label, x, y, muted, shadow)
                        Draw.text(g, r.value, right - Draw.width(r.value), y, if (r.valueColor != 0) ink(r.valueColor) else Theme.TEXT, shadow)
                    }
                    is Slayer.Row.Note -> Draw.text(g, r.text, x, y, ink(r.color), shadow)
                    is Slayer.Row.Item -> {
                        var tx = x
                        if (r.count.isNotEmpty()) Draw.text(g, r.count, tx, y, muted, shadow)
                        if (countCol > 0) tx += countCol + Draw.width(" ")
                        else if (r.count.isNotEmpty()) tx += Draw.width(r.count + " ")
                        Draw.text(g, r.name, tx, y, if (r.nameColor != 0) ink(r.nameColor) else Theme.TEXT, shadow)
                        Draw.text(g, r.value, right - Draw.width(r.value), y, ink(r.valueColor), shadow)
                    }
                }
                y += height(r)
            }
        }
    }

    /** Text scaled by [k] inside its element. */
    fun big(e: HudLayout.Element, text: String, color: Int, k: Float): Piece {
        val w = ceil(Draw.width(text) * k).toInt()
        val h = ceil(9 * k).toInt()
        return Piece(e, w, h) { g -> scaledText(g, text, 0f, 0f, k, color) }
    }

    /** Needed attunement (big) with the dagger hint under it, both centred. */
    private fun attunement(name: String, color: Int, hint: String?): Piece {
        val k = 1.6f
        val nameW = Draw.width(name) * k
        val hintW = hint?.let { Draw.width(it) } ?: 0
        val w = ceil(maxOf(nameW, hintW.toFloat())).toInt()
        val h = if (hint != null) 25 else ceil(9 * k).toInt()
        return Piece(HudLayout.attunement, w, h) { g ->
            scaledText(g, name, (w - nameW) / 2f, 0f, k, color)
            if (hint != null) Draw.text(g, hint, (w - hintW) / 2, 16, 0xFFE0E0E0.toInt(), true)
        }
    }

    private fun scaledText(g: GuiGraphicsExtractor, text: String, x: Float, y: Float, k: Float, color: Int) {
        val pose = g.pose()
        pose.pushMatrix()
        pose.translate(x, y)
        pose.scale(k, k)
        g.text(Minecraft.getInstance().font, text, 0, 0, color, true)
        pose.popMatrix()
    }
}

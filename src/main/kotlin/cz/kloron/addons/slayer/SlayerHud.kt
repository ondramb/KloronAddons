package cz.kloron.addons.slayer

import cz.kloron.addons.config.Config
import cz.kloron.addons.ui.Draw
import cz.kloron.addons.ui.Theme
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.resources.Identifier

/** Slayer panel (quest, times, stats) and the big texts around the crosshair. Drawing only. */
object SlayerHud {
    fun init() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("kloronaddons", "slayer")) { g, _ -> draw(g) }
    }

    private fun draw(g: GuiGraphicsExtractor) {
        val mc = Minecraft.getInstance()
        if (mc.gui.hud.isHidden || !Slayer.active) return
        val w = g.guiWidth()
        val h = g.guiHeight()
        if (Config.slayerHud.value) panel(g, w, h)
        centre(g, w, h)
    }

    private fun panel(g: GuiGraphicsExtractor, w: Int, h: Int) {
        val lines = Slayer.hudLines().toMutableList()
        SlayerWorld.soulChiefName?.let { lines.add(1, "Hit the $it" to 0xFFFFAA00.toInt()) }
        if (lines.isEmpty()) return
        val pad = 4
        val bw = lines.maxOf { Draw.width(it.first) } + pad * 2
        val bh = lines.size * 10 + pad * 2 - 1
        val x = ((w - bw) * Config.slayerHudX.value / 100f).toInt()
        val y = ((h - bh) * Config.slayerHudY.value / 100f).toInt()
        Theme.useMenu()
        Draw.roundBordered(g, x, y, bw, bh, Theme.PANEL, Theme.PANEL_BORDER)
        g.fill(x + 1, y + 1, x + 3, y + bh - 1, Theme.accent)
        lines.forEachIndexed { i, (text, color) -> Draw.text(g, text, x + pad + 1, y + pad + i * 10, color, true) }
    }

    private fun big(g: GuiGraphicsExtractor, text: String, cx: Int, y: Int, scale: Float, color: Int) {
        val font = Minecraft.getInstance().font
        val pose = g.pose()
        pose.pushMatrix()
        pose.translate(cx.toFloat(), y.toFloat())
        pose.scale(scale, scale)
        g.text(font, text, -font.width(text) / 2, 0, color, true)
        pose.popMatrix()
    }

    private fun centre(g: GuiGraphicsExtractor, w: Int, h: Int) {
        val cx = w / 2
        val cy = h / 2
        val now = System.currentTimeMillis()
        val alert = Slayer.alert
        when {
            alert != null && now < Slayer.alertUntil -> big(g, alert, cx, cy - 50, 2.5f, Slayer.alertColor)
            SlayerWorld.pillarSeconds != null -> {
                val s = SlayerWorld.pillarSeconds!!
                big(g, "PILLAR ${s}s", cx, cy - 50, 2.5f, if (s <= 2) 0xFFFF5555.toInt() else 0xFFFFAA00.toInt())
            }
        }
        val need = SlayerWorld.attunement
        if (need != null) {
            big(g, need.name, cx, cy + 12, 1.6f, need.color)
            SlayerWorld.daggerHint()?.let { big(g, it, cx, cy + 27, 1f, 0xFFE0E0E0.toInt()) }
        }
    }
}

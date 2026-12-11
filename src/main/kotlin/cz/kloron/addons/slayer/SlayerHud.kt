package cz.kloron.addons.slayer

import cz.kloron.addons.config.Config
import cz.kloron.addons.ui.Draw
import cz.kloron.addons.ui.HudEditorScreen
import cz.kloron.addons.ui.HudLayout
import cz.kloron.addons.ui.Theme
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.resources.Identifier
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import net.minecraft.util.Mth

/**
 * Slayer panel (quest, times, stats) and the big slayer texts. Each one is a [HudLayout] element,
 * so players can move and resize it in the HUD editor. Drawing only.
 */
object SlayerHud {
    /** One HUD element ready to draw: its size before scaling and how to draw it at (0,0). */
    class Piece(val element: HudLayout.Element, val w: Int, val h: Int, val draw: (GuiGraphicsExtractor) -> Unit)

    fun init() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("kloronaddons", "slayer")) { g, _ -> draw(g) }
    }

    private fun draw(g: GuiGraphicsExtractor) {
        val mc = Minecraft.getInstance()
        // the editor draws its own copies
        if (mc.gui.hud.isHidden || !Slayer.active || mc.gui.screen() is HudEditorScreen) return
        for (p in pieces(sample = false)) HudLayout.place(g, p.element, p.w, p.h) { p.draw(g) }
    }

    /** The elements to draw now, or with [sample] all of them with example content (HUD editor). */
    fun pieces(sample: Boolean): List<Piece> {
        val out = ArrayList<Piece>()
        val now = System.currentTimeMillis()

        if (sample || Config.slayerHud.value) {
            val lines = if (sample) listOf(
                "Inferno Demonlord IV" to 0xFFFFFFFF.toInt(),
                "Boss: 0:23" to 0xFFFF5555.toInt(),
                "Avg kill 24.1s - best 19.8s" to 0xFFB0B0B0.toInt(),
                "Session: 12 bosses - 31/h" to 0xFFB0B0B0.toInt(),
            ) else Slayer.hudLines().toMutableList().also { l ->
                if (Config.svenSolver.value && SlayerWorld.possessing) {
                    val chief = SlayerWorld.soulChiefName
                    l.add(1.coerceAtMost(l.size), (if (chief != null) "Hit the $chief" else "Boss hid in a chief - finding it...") to Config.slayerSolverColor.value)
                }
            }
            if (lines.isNotEmpty()) out += panel(lines)
        }

        val alert = Slayer.alert
        if (sample) out += big(HudLayout.alerts, "BOSS SPAWNED", 0xFFFF5555.toInt(), 2.5f)
        else if (alert != null && now < Slayer.alertUntil) out += big(HudLayout.alerts, alert, Slayer.alertColor, 2.5f)

        val pillar = if (sample) 4 else SlayerWorld.pillarSeconds
        if (pillar != null) out += big(HudLayout.pillar, "PILLAR ${pillar}s", if (pillar <= 2) 0xFFFF5555.toInt() else 0xFFFFAA00.toInt(), 2.5f)

        if (sample) out += attunement("ASHEN", SlayerWorld.Attunement.ASHEN.color, "Firedust Dagger - ready")
        else SlayerWorld.attunement?.let { out += attunement(it.name, it.color, SlayerWorld.daggerHint()) }

        if (sample) out += arrow(120f, Config.slayerBossColor.value)
        else arrowAngle()?.let { out += arrow(it, SlayerWorld.arrowColor) }
        return out
    }

    private fun panel(lines: List<Pair<String, Int>>): Piece {
        val pad = 4
        val bw = lines.maxOf { Draw.width(it.first) } + pad * 2 + 1
        val bh = lines.size * 10 + pad * 2 - 1
        return Piece(HudLayout.slayerPanel, bw, bh) { g ->
            Theme.useMenu()
            Draw.roundBordered(g, 0, 0, bw, bh, Theme.PANEL, Theme.PANEL_BORDER)
            g.fill(1, 1, 3, bh - 1, Theme.accent)
            lines.forEachIndexed { i, (text, color) -> Draw.text(g, text, pad + 1, pad + i * 10, color, true) }
        }
    }

    /** Text scaled by [k] inside its element. */
    private fun big(e: HudLayout.Element, text: String, color: Int, k: Float): Piece {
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

    /** How far to turn (degrees, + = right) to face the arrow target, or null when it is already in view. */
    private fun arrowAngle(): Float? {
        val target = SlayerWorld.arrowTarget ?: return null
        val player = Minecraft.getInstance().player ?: return null
        val dx = target.x - player.x
        val dz = target.z - player.z
        val yaw = Math.toDegrees(atan2(dz, dx)).toFloat() - 90f
        val turn = Mth.wrapDegrees(yaw - player.yRot)
        return if (abs(turn) < 50f) null else turn
    }

    /** An arrow around the crosshair pointing [angle] degrees clockwise from straight up. */
    private fun arrow(angle: Float, color: Int): Piece {
        val size = 64
        return Piece(HudLayout.arrow, size, size) { g ->
            val pose = g.pose()
            pose.pushMatrix()
            pose.translate(size / 2f, size / 2f)
            pose.rotate(Math.toRadians(angle.toDouble()).toFloat())
            // arrow head pointing away from the centre, with a dark edge so it shows on any background
            val tip = -31
            for (i in 0..9) g.fill(-i - 1, tip + i, i + 2, tip + i + 2, 0xC0000000.toInt())
            for (i in 0..8) g.fill(-i, tip + 1 + i, i + 1, tip + 2 + i, 0xFF000000.toInt() or color)
            g.fill(-3, tip + 10, 4, tip + 17, 0xC0000000.toInt())
            g.fill(-2, tip + 10, 3, tip + 16, 0xFF000000.toInt() or color)
            pose.popMatrix()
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

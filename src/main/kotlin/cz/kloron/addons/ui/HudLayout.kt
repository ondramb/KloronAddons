package cz.kloron.addons.ui

import com.google.gson.JsonObject
import net.minecraft.client.gui.GuiGraphicsExtractor

/**
 * Where each KloronAddons HUD element sits on the screen and how big it is. Players move them
 * in the HUD editor (/ka hud). A position is stored as a fraction of the free space (0 = left or
 * top edge, 1 = right or bottom edge), so it stays on screen at any window size or GUI scale.
 */
object HudLayout {
    /** [panel]: a box with a background and a coloured edge (big texts have neither). */
    class Element(val id: String, val name: String, val defX: Float, val defY: Float, val defScale: Float = 1f, val panel: Boolean = false,
                  /** Where it sits until you move it, from its height on screen (for something that follows another thing). */
                  val anchor: ((Int) -> Pair<Int, Int>)? = null) {
        var x = defX
        var y = defY
        var scale = defScale
        /** Background opacity of a panel in percent (Shift + scroll in the HUD editor). */
        var opacity = 100
        /** The coloured line on the panel's left side (Shift + right-click in the HUD editor). */
        var edge = true
        fun reset() { x = defX; y = defY; scale = defScale; opacity = 100; edge = true }
        val isDefault get() = x == defX && y == defY && scale == defScale && opacity == 100 && edge

        /** Top-left corner for this element when it is [w] x [h] pixels before scaling. */
        fun origin(w: Int, h: Int, screenW: Int, screenH: Int): Pair<Int, Int> {
            val sw = (w * scale).toInt()
            val sh = (h * scale).toInt()
            if (anchor != null && x == defX && y == defY) return anchor(sh)
            return ((screenW - sw).coerceAtLeast(0) * x).toInt() to ((screenH - sh).coerceAtLeast(0) * y).toInt()
        }
    }

    val slayerPanel = Element("slayer.panel", "Slayer panel", 0.01f, 0.35f, panel = true)
    val alerts = Element("slayer.alerts", "Slayer alerts", 0.5f, 0.24f)
    val pillar = Element("slayer.pillar", "Blaze: fire pillar timer", 0.5f, 0.36f)
    val demons = Element("slayer.demons", "Blaze: demons hittable in", 0.5f, 0.45f)
    val attunement = Element("slayer.attunement", "Blaze: attunement and dagger", 0.5f, 0.61f)

    val slayerProfit = Element("slayer.profit", "Slayer profit", 0.99f, 0.99f, panel = true)
    val helmetDrops = Element("helmet.drops", "Double or Nothing drops", 0.01f, 0.87f, panel = true)
    val helmet = Element("helmet.panel", "Double or Nothing panel", 0.99f, 0.08f, panel = true)

    val pickaxe = Element("mining.ability", "Pickaxe ability", 0.01f, 0.45f, panel = true)
    val forge = Element("mining.forge", "Forge", 0.01f, 0.05f, panel = true)
    val fiesta = Element("mining.fiesta", "Fiesta Flask", 0.01f, 0.55f, panel = true)
    val miningProfit = Element("mining.profit", "Corpses and nucleus", 0.99f, 0.55f, panel = true)
    val goal = Element("goal.panel", "Item goal", 0.01f, 0.32f, panel = true)
    val gummy = Element("slayer.gummy", "Gummy Bear", 0.01f, 0.64f, panel = true)
    val rngMeter = Element("slayer.rngMeter", "RNG Meter", 0.99f, 0.42f, panel = true)
    val dungeon = Element("dungeon.panel", "Dungeon tracker", 0.01f, 0.2f, panel = true)
    val ragnarock = Element("items.ragnarock", "Ragnarock", 0.5f, 0.76f)
    val music = Element("music", "Music", 0.99f, 0.75f, panel = true)

    val chatTabs = Element("chat.tabs", "Chat filter buttons", 0f, 0.71f, anchor = ChatTabs::aboveChat)

    val all = listOf(slayerPanel, slayerProfit, alerts, pillar, demons, attunement, helmet, helmetDrops, pickaxe, forge, fiesta, miningProfit, goal, gummy, rngMeter, dungeon, ragnarock, music, chatTabs)

    const val MIN_SCALE = 0.5f
    const val MAX_SCALE = 3f

    /** Draws [body] in the element's own coordinates (0,0 = its top-left corner, unscaled). */
    inline fun place(g: GuiGraphicsExtractor, e: Element, w: Int, h: Int, body: () -> Unit) {
        val (ox, oy) = e.origin(w, h, g.guiWidth(), g.guiHeight())
        val pose = g.pose()
        pose.pushMatrix()
        pose.translate(ox.toFloat(), oy.toFloat())
        pose.scale(e.scale, e.scale)
        body()
        pose.popMatrix()
    }

    fun load(root: JsonObject?) {
        root ?: return
        for (e in all) {
            val o = root.getAsJsonObject(e.id) ?: continue
            e.x = o.get("x")?.asFloat?.coerceIn(0f, 1f) ?: e.defX
            e.y = o.get("y")?.asFloat?.coerceIn(0f, 1f) ?: e.defY
            e.scale = o.get("scale")?.asFloat?.coerceIn(MIN_SCALE, MAX_SCALE) ?: e.defScale
            e.opacity = o.get("opacity")?.asInt?.coerceIn(0, 100) ?: 100
            e.edge = o.get("edge")?.asBoolean ?: true
        }
    }

    fun save(): JsonObject = JsonObject().apply {
        for (e in all) if (!e.isDefault) add(e.id, JsonObject().apply {
            addProperty("x", e.x); addProperty("y", e.y); addProperty("scale", e.scale); addProperty("opacity", e.opacity); addProperty("edge", e.edge)
        })
    }
}

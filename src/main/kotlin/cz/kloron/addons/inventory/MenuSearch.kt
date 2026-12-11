package cz.kloron.addons.inventory

import com.mojang.blaze3d.platform.InputConstants
import cz.kloron.addons.config.Config
import cz.kloron.addons.storage.StorageOverlay
import cz.kloron.addons.ui.Access
import cz.kloron.addons.ui.Colors
import cz.kloron.addons.ui.Draw
import cz.kloron.addons.ui.TextInput
import cz.kloron.addons.ui.Theme
import cz.kloron.addons.ui.inRect
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.ItemStack
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/**
 * "Search in every menu": Ctrl+F in any container menu opens a small search bar above it.
 * Matching items are outlined, the rest is darkened. Only drawing changes; clicks are untouched.
 */
object MenuSearch {
    private var screen: WeakReference<Screen>? = null
    private val input by lazy { TextInput(48) }
    private val text get() = input.value
    private var focused: Boolean
        get() = input.focused
        set(v) { input.focused = v }
    private val searchText = WeakHashMap<ItemStack, String>()

    private fun enabled(s: Screen?) = Config.menuSearch.value && s is AbstractContainerScreen<*> && StorageOverlay.activeFor(s) == null

    private fun activeFor(s: Screen?) = s != null && screen?.get() === s && Config.menuSearch.value

    /** Whether slots in [s] are filtered right now. */
    private fun filtering(s: Screen?) = activeFor(s) && text.isNotBlank()

    private fun open(s: Screen) {
        if (screen?.get() !== s) input.value = ""
        screen = WeakReference(s)
        focused = true
    }

    private fun close() {
        screen = null
        input.value = ""
        focused = false
    }

    /** Keys while a menu is open. Returns true when the key was used (typing must not close the menu). */
    @JvmStatic
    fun keyPressed(s: Screen?, event: KeyEvent): Boolean {
        if (!enabled(s)) return false
        if (event.hasControlDownWithQuirk() && event.key() == InputConstants.KEY_F) {
            open(s!!)
            return true
        }
        if (!activeFor(s) || !focused) return false
        when {
            event.isEscape() -> close()
            event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER -> focused = false
            else -> input.keyPressed(event)
        }
        return true
    }

    @JvmStatic
    fun charTyped(s: Screen?, event: CharacterEvent): Boolean {
        if (!activeFor(s) || !focused) return false
        input.charTyped(event)
        return true
    }

    /** A click on the search bar focuses it; a click anywhere else only takes the focus away. */
    @JvmStatic
    fun mouseClicked(s: AbstractContainerScreen<*>, mx: Double, my: Double): Boolean {
        if (!activeFor(s)) return false
        val (x, y, w, h) = box(s)
        if (inRect(mx, my, x, y, w, h)) {
            focused = true
            return true
        }
        focused = false
        return false
    }

    private fun box(s: AbstractContainerScreen<*>): IntArray {
        val h = 14
        val y = (s.topPos - h - 3).coerceAtLeast(2)
        return intArrayOf(s.leftPos, y, s.imageWidth, h)
    }

    /** Drawn after the whole menu. */
    @JvmStatic
    fun drawBar(g: GuiGraphicsExtractor, s: AbstractContainerScreen<*>) {
        if (screen != null && screen?.get() !== Minecraft.getInstance().gui.screen()) close()
        if (!activeFor(s)) return
        Theme.useMenu()
        val (x, y, w, h) = box(s)
        Draw.roundBordered(g, x, y, w, h, Theme.PANEL, if (focused) Theme.accent else Theme.SURFACE_BORDER)
        val shown = if (text.isEmpty() && !focused) "Search... (Ctrl+F)" else text
        val color = if (text.isEmpty()) Theme.TEXT_MUTED else Theme.TEXT
        val clipped = Draw.ellipsize(shown, w - 16)
        Draw.text(g, "⌕", x + 4, y + 3, Theme.TEXT_MUTED)
        Draw.text(g, clipped, x + 13, y + 3, color)
        if (focused && System.currentTimeMillis() / 500 % 2 == 0L) {
            val cx = x + 13 + Draw.width(clipped)
            g.fill(cx, y + 2, cx + 1, y + h - 3, Theme.TEXT)
        }
    }

    /** Drawn over each slot (menu coordinates): darkens items that do not match. */
    @JvmStatic
    fun drawSlot(g: GuiGraphicsExtractor, s: Screen, stack: ItemStack, x: Int, y: Int) {
        if (!filtering(s)) return
        if (matches(stack)) {
            Theme.useMenu()
            val c = Theme.accent
            val t = Access.outline
            g.fill(x - t, y - t, x + 16 + t, y, c); g.fill(x - t, y + 16, x + 16 + t, y + 16 + t, c)
            g.fill(x - t, y, x, y + 16, c); g.fill(x + 16, y, x + 16 + t, y + 16, c)
        } else {
            g.fill(x, y, x + 16, y + 16, Colors.withAlpha(0x0C0C10, 0xC8))
        }
    }

    fun matches(stack: ItemStack): Boolean {
        if (stack.isEmpty) return false
        val q = text.trim().lowercase()
        return q in searchText.getOrPut(stack) { textOf(stack) }
    }

    fun textOf(stack: ItemStack): String = buildString {
        append(stack.hoverName.string)
        stack.get(DataComponents.LORE)?.lines()?.forEach { append('\n').append(it.string) }
    }.lowercase()
}

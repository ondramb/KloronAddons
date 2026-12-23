package cz.kloron.addons.inventory

import cz.kloron.addons.config.Config
import cz.kloron.addons.util.Hypixel.stripFormatting
import cz.kloron.addons.util.Keys
import cz.kloron.addons.util.Msg
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.input.KeyEvent
import net.minecraft.core.component.DataComponents
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.inventory.InventoryMenu
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack

/**
 * Item lock: locked items can't be dropped, sold to NPC shops or salvaged, and (optional) not moved at all. Everything happens
 * on this client before a click is sent - a blocked click is simply not sent. Nothing is ever
 * clicked or moved automatically.
 */
object ItemLock {
    private val mc get() = Minecraft.getInstance()

    /** The item on the cursor came from a locked slot (for items without a SkyBlock UUID). */
    private var carriedFromLockedSlot = false

    private fun uuidOf(stack: ItemStack): String? =
        stack.get(DataComponents.CUSTOM_DATA)?.copyTag()?.getStringOr("uuid", "")?.ifEmpty { null }

    /** Player inventory index (0-8 hotbar, 9-35 main) of a slot, or null for other slots. */
    @JvmStatic
    fun invIndex(slot: Slot): Int? {
        val inv = mc.player?.inventory ?: return null
        return if (slot.container === inv && slot.containerSlot in 0..35) slot.containerSlot else null
    }

    @JvmStatic
    fun isLocked(stack: ItemStack, invIndex: Int?): Boolean {
        if (!Config.itemLock.value || stack.isEmpty) return false
        uuidOf(stack)?.let { if (it in Config.lockedItems) return true }
        return invIndex != null && invIndex in Config.lockedSlots
    }

    /** 1 = this item is locked (by its SkyBlock id, it stays locked wherever it goes), 2 = this slot is locked (whatever is in it), 0 = neither. */
    private fun lockKind(stack: ItemStack, invIndex: Int?): Int {
        if (!Config.itemLock.value) return 0
        if (!stack.isEmpty) uuidOf(stack)?.let { if (it in Config.lockedItems) return 1 }
        return if (invIndex != null && invIndex in Config.lockedSlots) 2 else 0
    }

    /** Lock key over a slot: toggles the lock. */
    @JvmStatic
    fun keyPressed(screen: AbstractContainerScreen<*>, event: KeyEvent): Boolean {
        if (!Config.itemLock.value || !Keys.lock.matches(event)) return false
        val slot = screen.hoveredSlot ?: return false
        val stack = slot.item
        val uuid = uuidOf(stack)
        val index = invIndex(slot)
        val locked = when {
            uuid != null -> if (Config.lockedItems.remove(uuid)) false else { Config.lockedItems += uuid; true }
            index != null -> if (Config.lockedSlots.remove(index)) false else { Config.lockedSlots += index; true }
            else -> return false
        }
        Config.save()
        val what = if (stack.isEmpty) "empty slot" else stack.hoverName.string
        // items with a SkyBlock id are locked themselves; others only through the slot they are in
        val kind = if (uuid != null) "item, stays locked wherever you move it" else "slot only: moving the item out unlocks it"
        if (locked) Msg.actionBar("Locked $what ($kind)", if (uuid != null) ChatFormatting.GOLD else ChatFormatting.AQUA)
        else Msg.actionBar("Unlocked $what", ChatFormatting.GRAY)
        return true
    }

    /** Called right before a menu click is sent. Returns false to not send it. */
    @JvmStatic
    fun allowClick(containerId: Int, slotNum: Int, button: Int, input: ContainerInput, player: Player): Boolean {
        if (!Config.itemLock.value) return true
        val menu = player.containerMenu
        if (menu.containerId != containerId) return true
        val carried = menu.carried
        if (carried.isEmpty) carriedFromLockedSlot = false

        val slot = menu.slots.getOrNull(slotNum)
        val slotStack = slot?.item ?: ItemStack.EMPTY
        val slotLocked = slot != null && isLocked(slotStack, invIndex(slot))
        val carriedLocked = !carried.isEmpty && (carriedFromLockedSlot || isLocked(carried, null))
        // number keys swap a hotbar item into the hovered slot
        val swapLocked = input == ContainerInput.SWAP && button in 0..8 && isLocked(player.inventory.getItem(button), button)
        val ownInventory = menu is InventoryMenu
        val intoOtherContainer = slot != null && invIndex(slot) == null

        // "Keep locked items in place": every click that would take it out of its slot in your inventory
        val held = Config.lockInPlace.value && when (input) {
            ContainerInput.PICKUP, ContainerInput.QUICK_MOVE -> slotLocked && slot?.container === player.inventory
            // number keys and the offhand key move the item of that slot too
            ContainerInput.SWAP -> (slotLocked && slot?.container === player.inventory) || isLocked(player.inventory.getItem(button), button)
            // a double click collects matching items from every slot
            ContainerInput.PICKUP_ALL -> menu.slots.any { it.container === player.inventory && isLocked(it.item, invIndex(it)) && ItemStack.isSameItemSameComponents(it.item, carried) }
            else -> false
        }

        val reason = when {
            input == ContainerInput.THROW && slotLocked -> "can't be dropped"
            slotNum == -999 && carriedLocked -> "can't be dropped"
            !ownInventory && isShop() && (slotLocked || carriedLocked || swapLocked) -> "can't be sold or salvaged"
            !ownInventory && !Config.lockMoveInMenus.value && (
                (slotLocked && input == ContainerInput.QUICK_MOVE) ||
                    (carriedLocked && intoOtherContainer) ||
                    (swapLocked && intoOtherContainer)
                ) -> "stays in your inventory"
            held -> "can't be moved, unlock it first"
            else -> null
        }
        if (reason != null) {
            Msg.actionBar("Locked item $reason (KloronAddons)", ChatFormatting.RED)
            return false
        }
        if (input == ContainerInput.PICKUP && carried.isEmpty && slotLocked) carriedFromLockedSlot = true
        return true
    }

    /** Q in the world (not in a menu): dropping the held item. Returns false to block it. */
    @JvmStatic
    fun allowDrop(player: Player): Boolean {
        val inv = player.inventory
        if (!isLocked(inv.selectedItem, inv.selectedSlot)) return true
        Msg.actionBar("Locked item can't be dropped (KloronAddons)", ChatFormatting.RED)
        return false
    }

    /** NPC shops (they have a "Sell Item" / buyback slot) and salvage menus. */
    private fun isShop(): Boolean {
        val screen = mc.gui.screen() as? AbstractContainerScreen<*> ?: return false
        val title = screen.title.string.stripFormatting()
        if (title.contains("Salvage", true) || title.contains("Sell", true) || title.contains("Trash", true)) return true
        return screen.menu.slots.any { s ->
            s.container !== mc.player?.inventory && !s.item.isEmpty && (
                s.item.hoverName.string == "Sell Item" ||
                    s.item.get(DataComponents.LORE)?.lines()?.any { it.string.contains("Click to buyback") } == true
                )
        }
    }

    /** Padlock icon, drawn at half size: shackle on top, body with a keyhole. */
    private val padlock = listOf(
        ".XXXX.",
        "X....X",
        "X....X",
        "XXXXXX",
        "XXXXXX",
        "XX..XX",
        "XXXXXX",
        "XXXXXX",
    )

    /** Tiny padlock in the bottom-right corner: gold for a locked item, blue for a locked slot (also when empty). */
    @JvmStatic
    fun drawMark(g: GuiGraphicsExtractor, stack: ItemStack, invIndex: Int?, x: Int, y: Int) {
        val kind = lockKind(stack, invIndex)
        if (kind == 0) return
        val lockColor = when {
            kind == 1 -> 0xC8FFE08A.toInt()
            stack.isEmpty -> 0x907DD3FC.toInt()
            else -> 0xC87DD3FC.toInt()
        }
        val pose = g.pose()
        pose.pushMatrix()
        pose.translate(x + 12.5f, y + 11.5f)
        pose.scale(0.5f, 0.5f)
        for (pass in 0..1) {
            // pass 0: soft shadow one pixel down-right, pass 1: the lock itself
            val color = if (pass == 0) 0x70000000 else lockColor
            val off = if (pass == 0) 1 else 0
            padlock.forEachIndexed { row, line ->
                var col = 0
                while (col < line.length) {
                    if (line[col] != 'X') { col++; continue }
                    val start = col
                    while (col < line.length && line[col] == 'X') col++
                    g.fill(start + off, row + off, col + off, row + 1 + off, color)
                }
            }
        }
        pose.popMatrix()
    }
}

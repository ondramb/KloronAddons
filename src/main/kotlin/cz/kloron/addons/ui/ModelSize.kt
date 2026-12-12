package cz.kloron.addons.ui

import cz.kloron.addons.config.Config
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.InventoryScreen

/** Looks only: the size of the item in your hand (first person) and of your own player model. */
object ModelSize {
    @JvmStatic
    fun heldItem(): Float = Config.heldItemSize.value / 100f

    /** Sideways shift: positive moves the item towards the middle of the screen, for either hand. */
    @JvmStatic
    fun heldItemX(hand: net.minecraft.world.InteractionHand): Float {
        val right = (hand == net.minecraft.world.InteractionHand.MAIN_HAND) == (Minecraft.getInstance().options.mainHand().get() == net.minecraft.world.entity.HumanoidArm.RIGHT)
        return Config.heldItemX.value / 200f * (if (right) -1f else 1f)
    }

    /** Your arm swing's length in ticks, stretched by "Hit animation length". */
    @JvmStatic
    fun swing(ticks: Int): Int = (ticks * Config.swingLength.value / 100).coerceAtLeast(1)

    /** Up (positive) or down. */
    @JvmStatic
    fun heldItemY(): Float = Config.heldItemY.value / 200f

    /** Your own model; others and the small model in your inventory stay as they are. */
    @JvmStatic
    fun player(entityId: Int): Float {
        val mc = Minecraft.getInstance()
        if (entityId != mc.player?.id || mc.gui.screen() is InventoryScreen) return 1f
        return Config.playerSize.value / 100f
    }
}

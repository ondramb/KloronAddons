package cz.kloron.addons.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import cz.kloron.addons.ui.ModelSize;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** "Held item size" and position: the item in your hand (the pose is popped after each hand). */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonHandsAndItemsRendererMixin {
    /** Moves the whole hand and item, in screen directions: towards the middle and up. */
    @Inject(method = "submitArmWithItem", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER))
    private void kloron$itemPosition(PlayerRenderState player, FirstPersonHandsAndItemsRenderState state, float a, float b, InteractionHand hand,
                                     float c, ItemStack stack, float d, PoseStack pose, SubmitNodeCollector collector, int light, CallbackInfo ci) {
        if (stack.isEmpty() && cz.kloron.addons.config.Config.INSTANCE.getHeldItemEmptyVanilla().getValue()) return;
        float x = ModelSize.heldItemX(hand), y = ModelSize.heldItemY();
        if (x != 0f || y != 0f) pose.translate(x, y, 0f);
    }

    @Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
    private void kloron$itemSize(PlayerRenderState player, FirstPersonHandsAndItemsRenderState state, float a, float b, InteractionHand hand,
                                 float c, ItemStack stack, float d, PoseStack pose, SubmitNodeCollector collector, int light, CallbackInfo ci) {
        float s = ModelSize.heldItem();
        if (s != 1f) pose.scale(s, s, s);
    }
}

package cz.kloron.addons.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import cz.kloron.addons.ui.ModelSize;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** "Your size": scales your own player model (third person). */
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin {
    @Inject(method = "scale(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V", at = @At("TAIL"))
    private void kloron$playerSize(AvatarRenderState state, PoseStack pose, CallbackInfo ci) {
        float s = ModelSize.player(state.id);
        if (s != 1f) pose.scale(s, s, s);
    }
}

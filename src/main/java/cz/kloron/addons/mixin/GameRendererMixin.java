package cz.kloron.addons.mixin;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import cz.kloron.addons.replay.Replay;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No hand in front of the boss replay. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void kloron$replay(CameraRenderState camera, PlayerRenderState player, GpuTextureView depth, CallbackInfo ci) {
        if (Replay.getShowing()) ci.cancel();
    }
}

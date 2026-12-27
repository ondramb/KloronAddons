package cz.kloron.addons.mixin;

import cz.kloron.addons.replay.Replay;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The camera of the boss replay, only while its screen is open. */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow private boolean detached;
    @Shadow protected abstract void setRotation(float yRot, float xRot);
    @Shadow protected abstract void setPosition(Vec3 position);

    @Inject(method = "alignWithEntity", at = @At("HEAD"), cancellable = true)
    private void kloron$replay(float partialTick, CallbackInfo ci) {
        Replay.Angle pose = Replay.camera();
        if (pose == null) return;
        detached = true;
        setRotation(pose.getYaw(), pose.getPitch());
        setPosition(pose.getPos());
        ci.cancel();
    }
}

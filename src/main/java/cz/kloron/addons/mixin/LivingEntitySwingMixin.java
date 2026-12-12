package cz.kloron.addons.mixin;

import cz.kloron.addons.ui.ModelSize;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** "Hit animation length": your own arm swing takes longer (looks only, attacks are untouched). */
@Mixin(LivingEntity.class)
public abstract class LivingEntitySwingMixin {
    @Inject(method = "getModifiedSwingDuration", at = @At("RETURN"), cancellable = true)
    private void kloron$swingLength(SwingAnimation animation, CallbackInfoReturnable<Integer> cir) {
        if ((Object) this == Minecraft.getInstance().player) cir.setReturnValue(ModelSize.swing(cir.getReturnValue()));
    }
}

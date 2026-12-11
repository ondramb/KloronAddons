package cz.kloron.addons.mixin;

import cz.kloron.addons.slayer.SlayerWorld;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Colour of the slayer highlight outline. */
@Mixin(Entity.class)
public abstract class EntityMixin {
    @Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
    private void kloron$slayerGlowColor(CallbackInfoReturnable<Integer> cir) {
        int color = SlayerWorld.glowColor((Entity) (Object) this);
        if (color != -1) cir.setReturnValue(color & 0xFFFFFF);
    }
}

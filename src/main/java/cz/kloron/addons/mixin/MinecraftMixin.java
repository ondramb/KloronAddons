package cz.kloron.addons.mixin;

import cz.kloron.addons.slayer.SlayerWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Outline for your slayer boss / minibosses, only while they are in your line of sight. */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
    private void kloron$slayerGlow(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (SlayerWorld.glowColor(entity) != -1) cir.setReturnValue(true);
    }
}

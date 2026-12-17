package cz.kloron.addons.mixin;

import cz.kloron.addons.util.ModUsers;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The name style of KloronAddons users on the name tag above their head (read every frame, so it animates). */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererNameMixin {
    @Inject(method = "getNameTag", at = @At("RETURN"), cancellable = true)
    private void kloron$userStyle(Entity entity, CallbackInfoReturnable<Component> cir) {
        if (!(entity instanceof Player player)) return;
        Component name = cir.getReturnValue();
        Component styled = ModUsers.decorateNameTag(name, player.getGameProfile().name());
        if (styled != name) cir.setReturnValue(styled);
    }
}

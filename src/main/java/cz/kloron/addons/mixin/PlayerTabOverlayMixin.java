package cz.kloron.addons.mixin;

import cz.kloron.addons.ui.LevelColors;
import cz.kloron.addons.util.ModUsers;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Recolours the SkyBlock level in front of names in the tab list (only how it is drawn here). */
@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayMixin {
    @Inject(method = "getNameForDisplay", at = @At("RETURN"), cancellable = true)
    private void kloron$levelColors(PlayerInfo info, CallbackInfoReturnable<Component> cir) {
        Component original = cir.getReturnValue();
        Component recolored = ModUsers.decorate(LevelColors.recolorTab(original), info);
        if (recolored != original) cir.setReturnValue(recolored);
    }
}

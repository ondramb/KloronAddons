package cz.kloron.addons.mixin;

import cz.kloron.addons.ui.LevelColors;
import cz.kloron.addons.util.ModUsers;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Recolours the SkyBlock level in front of names in the tab list (only how it is drawn here) and
 * draws the KloronAddons user icon behind the names of mod users.
 */
@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayMixin {
    @Inject(method = "getNameForDisplay", at = @At("RETURN"), cancellable = true)
    private void kloron$levelColors(PlayerInfo info, CallbackInfoReturnable<Component> cir) {
        Component original = cir.getReturnValue();
        Component recolored = ModUsers.decorate(LevelColors.recolorTab(original), info);
        if (recolored != original) cir.setReturnValue(recolored);
    }

    /** Only the vanilla tab list gets the icon's padding: other mods (compact tab) read the names too and must get them clean. */
    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void kloron$tabStart(CallbackInfo ci) { ModUsers.tabRendering = true; }

    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void kloron$tabEnd(CallbackInfo ci) { ModUsers.tabRendering = false; }

    /** The player name text in the tab list: draw it, then the user icon over its tagged padding. */
    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"))
    private void kloron$userMark(GuiGraphicsExtractor graphics, Font font, Component name, int x, int y, int color, Operation<Void> original) {
        original.call(graphics, font, name, x, y, color);
        ModUsers.drawMark(graphics, font, name, x, y);
    }
}

package cz.kloron.addons.mixin;

import cz.kloron.addons.storage.StorageOverlay;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Lets the overlay know when menus open/close and bridge the gap while switching pages. */
@Mixin(Gui.class)
public abstract class GuiMixin {
    @Shadow private Screen screen;

    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private Screen kloron$setScreen(Screen value) {
        Screen replacement = StorageOverlay.onSetScreen(this.screen, value);
        return replacement != null ? replacement : value;
    }

    /** After the whole screen, REI's overlay included: the helmet panel goes on top (only with REI). */
    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;extractRenderStateWithTooltipAndSubtitles(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V"))
    private void kloron$drawAfterRei(Screen screen, GuiGraphicsExtractor g, int mouseX, int mouseY, float delta, Operation<Void> original) {
        original.call(screen, g, mouseX, mouseY, delta);
        if (screen instanceof InventoryScreen inv) cz.kloron.addons.slayer.SessionButton.drawHelmetAboveRei(g, inv, mouseX, mouseY);
    }
}

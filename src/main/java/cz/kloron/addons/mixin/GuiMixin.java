package cz.kloron.addons.mixin;

import cz.kloron.addons.storage.StorageOverlay;
import net.minecraft.client.gui.Gui;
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
}

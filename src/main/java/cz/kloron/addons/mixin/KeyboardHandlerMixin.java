package cz.kloron.addons.mixin;

import cz.kloron.addons.storage.OverlayView;
import cz.kloron.addons.storage.StorageOverlay;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sends typed characters to the overlay's search / rename field. */
@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void kloron$charTyped(long handle, CharacterEvent event, CallbackInfo ci) {
        OverlayView view = StorageOverlay.activeFor(Minecraft.getInstance().gui.screen());
        if (view != null && view.charTyped(event)) ci.cancel();
    }
}

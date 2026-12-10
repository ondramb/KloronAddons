package cz.kloron.addons.mixin;

import cz.kloron.addons.storage.OverlayView;
import cz.kloron.addons.storage.StorageOverlay;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sends keys and typed characters to the overlay's search / rename field.
 * Keys are caught here, before screen keyboard events, so other mods that also use Ctrl+F
 * in menus do not take it away while the storage window is open.
 */
@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void kloron$keyPress(long handle, int action, KeyEvent event, CallbackInfo ci) {
        if (action == InputConstants.RELEASE) return;
        Minecraft mc = Minecraft.getInstance();
        if (handle != 0L && handle != mc.getWindow().handle()) return;
        OverlayView view = StorageOverlay.activeFor(mc.gui.screen());
        if (view != null && view.keyPressed(event)) ci.cancel();
    }

    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void kloron$charTyped(long handle, CharacterEvent event, CallbackInfo ci) {
        OverlayView view = StorageOverlay.activeFor(Minecraft.getInstance().gui.screen());
        if (view != null && view.charTyped(event)) ci.cancel();
    }
}

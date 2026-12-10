package cz.kloron.addons.mixin;

import cz.kloron.addons.inventory.ItemLock;
import cz.kloron.addons.inventory.ItemOverview;
import cz.kloron.addons.inventory.MenuSearch;
import cz.kloron.addons.storage.OverlayView;
import cz.kloron.addons.util.Keys;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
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
        Screen screen = mc.gui.screen();
        OverlayView view = StorageOverlay.activeFor(screen);
        if (view != null && view.keyPressed(event)) { ci.cancel(); return; }
        if (MenuSearch.keyPressed(screen, event)) { ci.cancel(); return; }
        // lock key and item overview while a menu is open (not while typing in another mod's text field)
        if (screen instanceof AbstractContainerScreen<?> menu && !(screen.getFocused() instanceof EditBox)) {
            if (ItemLock.keyPressed(menu, event)) { ci.cancel(); return; }
            if (Keys.overviewMatches(event)) { ItemOverview.open(); ci.cancel(); }
        } else if (screen == null && mc.player != null && Keys.overviewMatches(event)) {
            ItemOverview.open();
            ci.cancel();
        }
    }

    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void kloron$charTyped(long handle, CharacterEvent event, CallbackInfo ci) {
        Screen screen = Minecraft.getInstance().gui.screen();
        OverlayView view = StorageOverlay.activeFor(screen);
        if (view != null && view.charTyped(event)) ci.cancel();
        else if (MenuSearch.charTyped(screen, event)) ci.cancel();
    }
}

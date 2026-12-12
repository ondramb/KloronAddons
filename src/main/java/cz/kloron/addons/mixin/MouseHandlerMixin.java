package cz.kloron.addons.mixin;

import cz.kloron.addons.slayer.SessionButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonInfo;
import com.mojang.blaze3d.platform.InputConstants;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Clicks on the buttons under the slayer, profit and helmet panels, taken before anything else:
 * REI and other overlays catch clicks on the screen's edges (where these panels usually sit)
 * before the inventory ever sees them.
 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void kloron$panelButtons(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (action != 1 || info.input() != InputConstants.MOUSE_BUTTON_LEFT || !(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) return;
        MouseHandler self = (MouseHandler) (Object) this;
        if (SessionButton.mouseClicked(screen, self.getScaledXPos(mc.getWindow()), self.getScaledYPos(mc.getWindow()))) ci.cancel();
    }
}

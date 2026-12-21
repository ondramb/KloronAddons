package cz.kloron.addons.mixin;

import cz.kloron.addons.ui.ChatTabs;
import cz.kloron.addons.util.ChatActions;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The copy and translate keys on a chat message (right-click and Shift-click by default), and the channel buttons above the chat. */
@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin {
    @Shadow private ChatComponent.DisplayMode displayMode;

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void kloron$translate(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (ChatTabs.onClick(event) || ChatActions.onClick(event, displayMode)) cir.setReturnValue(true);
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void kloron$tabs(GuiGraphicsExtractor g, int mouseX, int mouseY, float a, CallbackInfo ci) {
        ChatTabs.draw(g, mouseX, mouseY);
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void kloron$keyOnMessage(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (ChatActions.onKey(event, displayMode)) cir.setReturnValue(true);
    }
}

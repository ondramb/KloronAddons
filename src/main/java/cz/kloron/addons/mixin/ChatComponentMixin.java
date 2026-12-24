package cz.kloron.addons.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import cz.kloron.addons.ui.ChatTabs;
import cz.kloron.addons.ui.ChatTweaks;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** Compact chat, timestamps and hiding chat during a drop reveal: only the local chat window changes. */
@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {
    @Shadow @Final private List<GuiMessage> allMessages;

    @Shadow @Final private List<GuiMessage.Line> trimmedMessages;

    @ModifyVariable(method = "addMessage", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Component kloron$tweak(Component message) {
        cz.kloron.addons.dungeon.Dungeons.onShown(message);
        return ChatTweaks.process(message, allMessages, removed -> trimmedMessages.removeIf(line -> line.parent() == removed));
    }

    /** An RNG drop is being revealed: chat would tell it first. */
    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V", at = @At("HEAD"), cancellable = true)
    private void kloron$hide(CallbackInfo ci) {
        if (cz.kloron.addons.ui.RngDrop.getRunning()) ci.cancel();
    }

    // not vanilla's visibleMessageFilter: that one drops new messages from the history too
    @Inject(method = "addMessageToDisplayQueue", at = @At("HEAD"), cancellable = true)
    private void kloron$tab(GuiMessage message, CallbackInfo ci) {
        if (!ChatTabs.shows(message.content().getString())) ci.cancel();
    }

    /** "Infinite chat": keep far more than 100 messages, so you can scroll back to the start. */


    // ModifyExpressionValue, not ModifyConstant: it chains with other chat mods raising the same limit (Chat Patches)
    @ModifyExpressionValue(method = {"addMessageToDisplayQueue", "addMessageToQueue"}, at = @At(value = "CONSTANT", args = "intValue=100"))
    private int kloron$history(int vanilla) {
        return ChatTweaks.historyLimit(vanilla);
    }
}

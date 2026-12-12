package cz.kloron.addons.mixin;

import cz.kloron.addons.ui.ChatTweaks;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

/** Compact chat and timestamps: only the local chat window changes. */
@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {
    @Shadow @Final private List<GuiMessage> allMessages;

    @Shadow @Final private List<GuiMessage.Line> trimmedMessages;

    @ModifyVariable(method = "addMessage", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Component kloron$tweak(Component message) {
        return ChatTweaks.process(message, allMessages, removed -> trimmedMessages.removeIf(line -> line.parent() == removed));
    }

    /** "Infinite chat": keep far more than 100 messages, so you can scroll back to the start. */


    @ModifyConstant(method = {"addMessageToDisplayQueue", "addMessageToQueue"}, constant = @Constant(intValue = 100))
    private int kloron$history(int vanilla) {
        return ChatTweaks.historyLimit(vanilla);
    }
}

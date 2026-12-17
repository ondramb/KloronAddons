package cz.kloron.addons.mixin;

import cz.kloron.addons.util.ModUsers;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Each chat line as it is drawn (closed and open chat): KloronAddons users' names in their animated style. */
@Mixin(targets = {
        "net.minecraft.client.gui.components.ChatComponent$DrawingBackgroundGraphicsAccess",
        "net.minecraft.client.gui.components.ChatComponent$DrawingFocusedGraphicsAccess"})
public abstract class ChatLineStyleMixin {
    @ModifyVariable(method = "handleMessage", at = @At("HEAD"), argsOnly = true)
    private FormattedCharSequence kloron$userStyles(FormattedCharSequence line) {
        return ModUsers.animateChatLine(line);
    }
}

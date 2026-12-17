package cz.kloron.addons.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import cz.kloron.addons.util.ModUsers;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Skyblocker's tab list (on SkyBlock) draws each player's raw tab name itself, so the name style and
 * the user icon are added where it draws the name. Only applied when Skyblocker is installed.
 */
@Pseudo
@Mixin(targets = "de.hysky.skyblocker.skyblock.tabhud.widget.element.PlayerElement")
public abstract class SkyblockerPlayerElementMixin {
    @WrapOperation(method = "extractRenderState", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)V"))
    private void kloron$userStyle(GuiGraphicsExtractor graphics, Font font, Component name, int x, int y, int color, boolean shadow, Operation<Void> original) {
        Component decorated = ModUsers.decorateSkyblocker(name);
        original.call(graphics, font, decorated, x, y, color, shadow);
        ModUsers.drawMark(graphics, font, decorated, x, y);
    }
}

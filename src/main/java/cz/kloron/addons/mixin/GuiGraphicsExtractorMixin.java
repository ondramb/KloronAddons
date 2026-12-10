package cz.kloron.addons.mixin;

import cz.kloron.addons.ui.Cooldowns;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ability cooldown shading, drawn together with vanilla's own item decorations. */
@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiGraphicsExtractorMixin {
    @Inject(method = "itemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V", at = @At("TAIL"))
    private void kloron$cooldown(Font font, ItemStack stack, int x, int y, String text, CallbackInfo ci) {
        Cooldowns.draw((GuiGraphicsExtractor) (Object) this, stack, x, y);
    }
}

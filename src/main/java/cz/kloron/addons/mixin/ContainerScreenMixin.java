package cz.kloron.addons.mixin;

import cz.kloron.addons.storage.StorageOverlay;
import cz.kloron.addons.ui.ChestTheme;
import cz.kloron.addons.ui.Theme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replaces the chest texture: with a plain backdrop under the storage overlay, or with the theme for themed menus. */
@Mixin(value = ContainerScreen.class, priority = 1500)
public abstract class ContainerScreenMixin {
    @Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
    private void kloron$background(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
        ContainerScreen self = (ContainerScreen) (Object) this;
        if (StorageOverlay.activeFor(self) == null) return;
        graphics.fill(0, 0, self.width, self.height, Theme.backdrop());
        ci.cancel();
    }

    /** Runs after vanilla dimmed the world, right before the chest texture would be drawn. */
    @Inject(method = "extractBackground", cancellable = true, at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIFFIIII)V"))
    private void kloron$themedBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
        ContainerScreen self = (ContainerScreen) (Object) this;
        if (!ChestTheme.enabled(self)) return;
        ChestTheme.drawBackground(graphics, self);
        ci.cancel();
    }
}

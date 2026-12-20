package cz.kloron.addons.mixin;

import cz.kloron.addons.compat.TrackerReiPriority;
import cz.kloron.addons.slayer.HelmetPanel;
import cz.kloron.addons.ui.Theme;
import me.shedaniel.rei.api.client.REIRuntime;
import me.shedaniel.rei.api.client.gui.compat.GuiGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "me.shedaniel.rei.impl.client.gui.ScreenOverlayImpl", remap = false)
public abstract class ReiTrackerLayerMixin {
    @Inject(method = "renderWidgets(Lme/shedaniel/rei/api/client/gui/compat/GuiGraphics;IIF)V",
            at = @At("HEAD"), require = 0, remap = false)
    private void kloron$drawTrackerBeforeRei(GuiGraphics graphics, int x, int y, float delta, CallbackInfo ci) {
        if (!REIRuntime.getInstance().isOverlayVisible()
                || !(Minecraft.getInstance().gui.screen() instanceof InventoryScreen inventory)
                || !HelmetPanel.INSTANCE.shown(inventory)) return;
        graphics.nextStratum();
        Theme.INSTANCE.useMenu();
        boolean reiHovered = TrackerReiPriority.reiHasItem();
        HelmetPanel.INSTANCE.drawBehindRei(graphics, inventory, reiHovered ? -1 : x, reiHovered ? -1 : y);
        graphics.nextStratum();
        TrackerReiPriority.markDrawn();
    }
}

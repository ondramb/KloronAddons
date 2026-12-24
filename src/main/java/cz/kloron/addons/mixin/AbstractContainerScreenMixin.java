package cz.kloron.addons.mixin;

import cz.kloron.addons.inventory.ItemLock;
import cz.kloron.addons.inventory.MenuSearch;
import cz.kloron.addons.storage.OverlayView;
import cz.kloron.addons.storage.StorageOverlay;
import cz.kloron.addons.ui.ChestTheme;
import cz.kloron.addons.ui.ItemExtras;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hooks the storage overlay into the real container screen. Only drawing and the mapping of the
 * mouse position to slots are changed - all clicks still go through vanilla's own click logic.
 */
@Mixin(value = AbstractContainerScreen.class, priority = 1500)
public abstract class AbstractContainerScreenMixin extends Screen {
    protected AbstractContainerScreenMixin(Component title) {
        super(title);
    }

    @Unique
    private OverlayView kloron$view() {
        return StorageOverlay.activeFor(this);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void kloron$init(CallbackInfo ci) {
        if (kloron$view() == null) return;
        AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
        // the overlay covers the whole screen; tell other mods (e.g. REI) there is no free space beside it
        self.leftPos = 0;
        self.topPos = 0;
        self.imageWidth = this.width;
        self.imageHeight = this.height;
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void kloron$render(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
        OverlayView view = kloron$view();
        if (view == null) return;
        view.render(graphics, (ContainerScreen) (Object) this, this.width, this.height, mouseX, mouseY);
        ci.cancel();
    }

    @Inject(method = "isHovering(Lnet/minecraft/world/inventory/Slot;DD)Z", at = @At("HEAD"), cancellable = true)
    private void kloron$isHovering(Slot slot, double xm, double ym, CallbackInfoReturnable<Boolean> cir) {
        OverlayView view = kloron$view();
        if (view != null) cir.setReturnValue(view.isPointOverSlot(slot, xm, ym));
    }

    @Inject(method = "hasClickedOutside", at = @At("HEAD"), cancellable = true)
    private void kloron$hasClickedOutside(double mx, double my, int xo, int yo, CallbackInfoReturnable<Boolean> cir) {
        OverlayView view = kloron$view();
        if (view != null) cir.setReturnValue(view.isOutside(mx, my));
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void kloron$mouseClicked(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        OverlayView view = kloron$view();
        if (view != null && view.mouseClicked((ContainerScreen) (Object) this, event)) cir.setReturnValue(true);
        else if (view == null && MenuSearch.mouseClicked((AbstractContainerScreen<?>) (Object) this, event.x(), event.y())) cir.setReturnValue(true);
    }

    @Inject(method = "mouseDragged", at = @At("HEAD"), cancellable = true)
    private void kloron$mouseDragged(MouseButtonEvent event, double dx, double dy, CallbackInfoReturnable<Boolean> cir) {
        OverlayView view = kloron$view();
        if (view != null && view.mouseDragged(event)) cir.setReturnValue(true);
    }

    @Inject(method = "mouseReleased", at = @At("HEAD"), cancellable = true)
    private void kloron$mouseReleased(MouseButtonEvent event, CallbackInfoReturnable<Boolean> cir) {
        OverlayView view = kloron$view();
        if (view != null && view.mouseReleased()) cir.setReturnValue(true);
    }

    @Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
    private void kloron$mouseScrolled(double x, double y, double scrollX, double scrollY, CallbackInfoReturnable<Boolean> cir) {
        OverlayView view = kloron$view();
        if (view != null && view.mouseScrolled(x, y, scrollY)) cir.setReturnValue(true);
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void kloron$keyPressed(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        OverlayView view = kloron$view();
        if (view != null && view.keyPressed(event)) cir.setReturnValue(true);
    }

    @Inject(method = "onClose", at = @At("HEAD"))
    private void kloron$onClose(CallbackInfo ci) {
        StorageOverlay.onUserClose(this);
    }

    // ---- item overlays in every menu ("Show in: All menus") -------------------------------
    @Inject(method = "extractSlot", at = @At("HEAD"))
    private void kloron$slotBehind(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        ItemExtras.drawBehind(graphics, slot.getItem(), slot.x, slot.y, false);
        cz.kloron.addons.dungeon.Croesus.drawBehind(graphics, slot.getItem(), slot.x, slot.y);
    }

    @Inject(method = "extractSlot", at = @At("TAIL"))
    private void kloron$slotFront(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        ItemExtras.drawFront(graphics, slot.getItem(), slot.x, slot.y, false);
        cz.kloron.addons.dungeon.Croesus.drawFront(graphics, slot.getItem(), slot.x, slot.y);
        ItemLock.drawMark(graphics, slot.getItem(), ItemLock.invIndex(slot), slot.x, slot.y);
        MenuSearch.drawSlot(graphics, this, slot.getItem(), slot.x, slot.y);
    }

    // extractContents: recipe-book screens (inventory, crafting table) skip extractRenderState of this class
    @Inject(method = "extractContents", at = @At("TAIL"))
    private void kloron$renderTail(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
        MenuSearch.drawBar(graphics, (AbstractContainerScreen<?>) (Object) this);
        cz.kloron.addons.slayer.SessionButton.draw(graphics, (AbstractContainerScreen<?>) (Object) this, mouseX, mouseY);
    }

    // ---- themed chest menus: readable labels on the themed background ----------------------
    @Shadow protected int titleLabelX;
    @Shadow protected int titleLabelY;
    @Shadow protected int inventoryLabelX;
    @Shadow protected int inventoryLabelY;
    @Shadow @Final protected Component playerInventoryTitle;

    @Inject(method = "extractLabels", at = @At("HEAD"), cancellable = true)
    private void kloron$labels(GuiGraphicsExtractor graphics, int mouseX, int mouseY, CallbackInfo ci) {
        if (!((Object) this instanceof ContainerScreen chest) || !ChestTheme.enabled(chest)) return;
        ChestTheme.drawLabels(graphics, this.font, chest.imageWidth, this.title, titleLabelX, titleLabelY, playerInventoryTitle, inventoryLabelX, inventoryLabelY);
        ci.cancel();
    }
}

package cz.kloron.addons.mixin;

import cz.kloron.addons.inventory.ItemLock;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Item lock: a click or drop on a locked item is simply not sent. Nothing is ever sent instead. */
@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {
    @Inject(method = "handleContainerInput", at = @At("HEAD"), cancellable = true)
    private void kloron$lockClick(int containerId, int slotNum, int button, ContainerInput input, Player player, CallbackInfo ci) {
        if (!ItemLock.allowClick(containerId, slotNum, button, input, player)) ci.cancel();
        else if (cz.kloron.addons.inventory.AttributeBazaar.onContainerInput(slotNum, button, input)) ci.cancel();
    }

    @Inject(method = "dropItem", at = @At("HEAD"), cancellable = true)
    private void kloron$lockDrop(LocalPlayer player, boolean all, CallbackInfo ci) {
        if (!ItemLock.allowDrop(player)) ci.cancel();
    }
}

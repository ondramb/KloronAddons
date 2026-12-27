package cz.kloron.addons.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import cz.kloron.addons.inventory.ItemLock;
import cz.kloron.addons.ui.HudTheme;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Themed scoreboard, short numbers on the scoreboard and the lock mark in the hotbar. Drawing only. */
@Mixin(Hud.class)
public abstract class HudMixin {
    /** The boss replay shows only the fight and its own controls. */
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void kloron$replay(GuiGraphicsExtractor g, DeltaTracker delta, CallbackInfo ci) {
        if (cz.kloron.addons.replay.Replay.getShowing()) ci.cancel();
    }

    @WrapOperation(method = "displayScoreboardSidebar", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V", ordinal = 0))
    private void kloron$scoreTitle(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color, Operation<Void> original) {
        if (HudTheme.themedScoreboard()) HudTheme.scoreboardBox(g, x1, y1, x2, y2, true);
        else original.call(g, x1, y1, x2, y2, color);
    }

    @WrapOperation(method = "displayScoreboardSidebar", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V", ordinal = 1))
    private void kloron$scoreBody(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color, Operation<Void> original) {
        if (HudTheme.themedScoreboard()) HudTheme.scoreboardBox(g, x1, y1, x2, y2, false);
        else original.call(g, x1, y1, x2, y2, color);
    }

    @ModifyExpressionValue(method = "lambda$displayScoreboardSidebar$1", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/scores/PlayerTeam;formatNameForTeam(Lnet/minecraft/world/scores/Team;Lnet/minecraft/network/chat/Component;)Lnet/minecraft/network/chat/MutableComponent;"))
    private MutableComponent kloron$shortNumbers(MutableComponent line) {
        var out = HudTheme.scoreLine(line);
        return out == line ? line : out.copy();
    }

    /** Every action bar text, whichever packet it came in (ability cooldowns read "-50 Mana (Name)"). */
    @Inject(method = "setOverlayMessage", at = @At("HEAD"))
    private void kloron$actionBar(net.minecraft.network.chat.Component message, boolean animate, CallbackInfo ci) {
        cz.kloron.addons.ui.Cooldowns.onActionBar(message.getString());
        cz.kloron.addons.ui.Ragnarock.onActionBar(message.getString());
    }

    @Inject(method = "extractSlot", at = @At("TAIL"))
    private void kloron$hotbarLock(GuiGraphicsExtractor g, int x, int y, DeltaTracker delta, Player player, ItemStack stack, int seed, CallbackInfo ci) {
        int index = seed - 1;
        Integer inv = index >= 0 && index <= 8 && player.getInventory().getItem(index) == stack ? index : null;
        ItemLock.drawMark(g, stack, inv, x, y);
    }
}

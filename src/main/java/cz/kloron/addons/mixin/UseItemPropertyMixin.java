package cz.kloron.addons.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import cz.kloron.addons.ui.VanillaItems;
import net.minecraft.client.renderer.item.properties.conditional.IsUsingItem;
import net.minecraft.client.renderer.item.properties.numeric.UseCycle;
import net.minecraft.client.renderer.item.properties.numeric.UseDuration;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** "Vanilla item textures": the game compares the drawn item with the used one by identity, so a bow drawn as our copy never looked pulled. */
@Mixin({IsUsingItem.class, UseDuration.class, UseCycle.class})
public class UseItemPropertyMixin {
    @ModifyExpressionValue(method = "get", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getUseItem()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack kloron$drawnUseItem(ItemStack original) {
        return VanillaItems.displayStack(original);
    }
}

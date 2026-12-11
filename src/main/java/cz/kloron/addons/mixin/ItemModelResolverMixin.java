package cz.kloron.addons.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import cz.kloron.addons.ui.VanillaItems;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** "Vanilla item textures": SkyBlock items are drawn with their old look instead of the resource-pack model. */
@Mixin(ItemModelResolver.class)
public class ItemModelResolverMixin {
    @ModifyVariable(method = "appendItemLayers", at = @At("HEAD"), argsOnly = true)
    private ItemStack kloron$displayStack(ItemStack stack, @Local(argsOnly = true) ItemDisplayContext context) {
        return VanillaItems.displayStack(stack, context);
    }

    @ModifyExpressionValue(
        method = {"shouldPlaySwapAnimation", "swapAnimationScale"},
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;get(Lnet/minecraft/core/component/DataComponentType;)Ljava/lang/Object;")
    )
    private Object kloron$vanillaModel(Object original, @Local(argsOnly = true) ItemStack stack) {
        return original instanceof Identifier id ? VanillaItems.modelFor(stack, id) : original;
    }
}

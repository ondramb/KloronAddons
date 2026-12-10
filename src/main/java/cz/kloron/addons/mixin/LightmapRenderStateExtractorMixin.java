package cz.kloron.addons.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import cz.kloron.addons.config.Config;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Fullbright: uses a higher brightness (gamma) for the lightmap without changing the player's own setting. */
@Mixin(LightmapRenderStateExtractor.class)
public abstract class LightmapRenderStateExtractorMixin {
    // the first Double.floatValue() in extract() is options.gamma().get()
    @ModifyExpressionValue(method = "extract", at = @At(value = "INVOKE", target = "Ljava/lang/Double;floatValue()F", ordinal = 0))
    private float kloron$fullbright(float gamma) {
        if (!Config.INSTANCE.getFullbright().getValue()) return gamma;
        return Math.max(gamma, Config.INSTANCE.getFullbrightStrength().getValue() / 100f);
    }
}

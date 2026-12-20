package cz.kloron.addons.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.input.CharacterEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** On Hypixel's input signs (a "^^^^" line under the answer, e.g. the auction price), a typed comma becomes a dot: Hypixel reads "1.5m", not "1,5m". */
@Mixin(AbstractSignEditScreen.class)
public abstract class AbstractSignEditScreenMixin {
    @Shadow @Final private String[] messages;

    @ModifyVariable(method = "charTyped", at = @At("HEAD"), argsOnly = true)
    private CharacterEvent kloron$commaToDot(CharacterEvent event) {
        if (event.codepoint() != ',') return event;
        for (String line : messages) if (line.contains("^^^^")) return new CharacterEvent('.');
        return event;
    }
}

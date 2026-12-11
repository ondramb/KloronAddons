package cz.kloron.addons.mixin;

import cz.kloron.addons.slayer.SlayerWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Particles sent by the server: fire particles can be hidden, soul particles feed the Sven T5 helper. */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    @Inject(method = "handleParticleEvent", at = @At("HEAD"), cancellable = true)
    private void kloron$particles(ClientboundLevelParticlesPacket packet, CallbackInfo ci) {
        // the packet arrives on the network thread first and is handed to the game thread; act only there
        if (!Minecraft.getInstance().isSameThread()) return;
        if (!SlayerWorld.onParticle(packet.particle().getType(), packet.x(), packet.y(), packet.z(), packet.count())) ci.cancel();
    }
}

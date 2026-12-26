/* NEF Secrets - GPL-3.0, see LICENSE. */
package dev.nefsecrets.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;

/** Lets the powder chest helper see particles. Read only; changes nothing. RETURN runs only on the game thread. */
@Mixin(ClientPacketListener.class)
abstract class ParticleMixin {
	@Inject(method = "handleParticleEvent", at = @At("RETURN"), require = 0)
	private void nefsecrets$particle(ClientboundLevelParticlesPacket packet, CallbackInfo ci) {
		try {
			dev.nefsecrets.ParticleRead.handle(packet);
		} catch (Throwable ignored) {
			// never let a helper break particles
		}
	}
}

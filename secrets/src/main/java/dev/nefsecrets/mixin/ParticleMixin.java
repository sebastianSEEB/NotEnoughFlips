/* NEF Secrets - GPL-3.0, see LICENSE. */
package dev.nefsecrets.mixin;

import java.lang.reflect.Method;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.world.phys.Vec3;

/**
 * Lets the powder chest helper see particles. Read only; changes nothing. RETURN runs only on the game thread.
 * The packet's getters were renamed in 26.3, so they're looked up by name once (old names, then record-style ones).
 */
@Mixin(ClientPacketListener.class)
abstract class ParticleMixin {
	private static Method nefsecrets$particle, nefsecrets$x, nefsecrets$y, nefsecrets$z, nefsecrets$pos;
	private static boolean nefsecrets$looked;

	@Inject(method = "handleParticleEvent", at = @At("RETURN"), require = 0)
	private void nefsecrets$particle(ClientboundLevelParticlesPacket packet, CallbackInfo ci) {
		try {
			if (!nefsecrets$looked) {
				nefsecrets$looked = true;
				Class<?> c = packet.getClass();
				nefsecrets$particle = nefsecrets$find(c, "getParticle", "particle");
				nefsecrets$x = nefsecrets$find(c, "getX", "x");
				nefsecrets$y = nefsecrets$find(c, "getY", "y");
				nefsecrets$z = nefsecrets$find(c, "getZ", "z");
				nefsecrets$pos = nefsecrets$find(c, "getPos", "pos", "position");
			}
			if (nefsecrets$particle == null) return;
			ParticleOptions opt = (ParticleOptions) nefsecrets$particle.invoke(packet);
			double x, y, z;
			if (nefsecrets$x != null && nefsecrets$y != null && nefsecrets$z != null) {
				x = ((Number) nefsecrets$x.invoke(packet)).doubleValue();
				y = ((Number) nefsecrets$y.invoke(packet)).doubleValue();
				z = ((Number) nefsecrets$z.invoke(packet)).doubleValue();
			} else if (nefsecrets$pos != null && nefsecrets$pos.invoke(packet) instanceof Vec3 v) {
				x = v.x;
				y = v.y;
				z = v.z;
			} else return;
			dev.nefsecrets.PowderChest.onParticle(opt.getType(), x, y, z);
		} catch (Throwable ignored) {
			// never let a helper break particles
		}
	}

	private static Method nefsecrets$find(Class<?> c, String... names) {
		for (String n : names)
			try {
				Method m = c.getMethod(n);
				m.setAccessible(true);
				return m;
			} catch (NoSuchMethodException ignored) {
			}
		return null;
	}
}

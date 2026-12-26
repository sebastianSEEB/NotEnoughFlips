/* NEF Secrets - GPL-3.0, see LICENSE. */
package dev.nefsecrets;

import java.lang.reflect.Method;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.world.phys.Vec3;

/**
 * 26.x: the particle packet's getters were renamed in 26.3 (record-style), so they're looked up by name once. The
 * game isn't obfuscated on 26.x, so the names are the real ones.
 */
public final class ParticleRead {
	private ParticleRead() {}

	private static Method particle, x, y, z, pos;
	private static boolean looked;

	public static void handle(ClientboundLevelParticlesPacket p) throws Exception {
		if (!looked) {
			looked = true;
			Class<?> c = p.getClass();
			particle = find(c, "getParticle", "particle");
			x = find(c, "getX", "x");
			y = find(c, "getY", "y");
			z = find(c, "getZ", "z");
			pos = find(c, "getPos", "pos", "position");
		}
		if (particle == null) return;
		ParticleOptions opt = (ParticleOptions) particle.invoke(p);
		if (x != null && y != null && z != null)
			PowderChest.onParticle(opt.getType(), ((Number) x.invoke(p)).doubleValue(), ((Number) y.invoke(p)).doubleValue(),
					((Number) z.invoke(p)).doubleValue());
		else if (pos != null && pos.invoke(p) instanceof Vec3 v) PowderChest.onParticle(opt.getType(), v.x, v.y, v.z);
	}

	private static Method find(Class<?> c, String... names) {
		for (String n : names)
			try {
				return c.getMethod(n);
			} catch (NoSuchMethodException ignored) {
			}
		return null;
	}
}

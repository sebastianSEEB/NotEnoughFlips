/* NEF Secrets - GPL-3.0, see LICENSE. */
package dev.nefsecrets;

import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;

/** 1.21.11: the particle packet's getters, called directly (they're renamed at runtime, so no lookups by name). */
public final class ParticleRead {
	private ParticleRead() {}

	public static void handle(ClientboundLevelParticlesPacket p) {
		PowderChest.onParticle(p.getParticle().getType(), p.getX(), p.getY(), p.getZ());
	}
}

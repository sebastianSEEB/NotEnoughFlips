/* NEF Secrets - GPL-3.0, see LICENSE. */
package dev.nefsecrets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;

/**
 * Powder mining treasure chests: to pick the lock you look at the spot where the chest's sparkle (crit) particles
 * appear. This marks that spot ("Look here", green once your crosshair is on it) and outlines the chest. Only draws:
 * you still aim and pick it yourself.
 */
public final class PowderChest {
	private PowderChest() {}

	static boolean enabled = true;
	static boolean onMiningIsland;

	/** A chest with lock particles: its block, the last particle and when it came. */
	static final class Chest {
		final int x, y, z;
		volatile double px, py, pz;
		volatile long at, first;

		Chest(int x, int y, int z) {
			this.x = x;
			this.y = y;
			this.z = z;
		}
	}

	static final Map<Long, Chest> chests = new ConcurrentHashMap<>();

	/** From the particle hook, on the game thread. */
	public static void onParticle(ParticleType<?> type, double x, double y, double z) {
		if (!enabled || !onMiningIsland || type != ParticleTypes.CRIT) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || mc.player.distanceToSqr(x, y, z) > 100) return;
		int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
		for (int dx = -1; dx <= 1; dx++)
			for (int dy = -1; dy <= 1; dy++)
				for (int dz = -1; dz <= 1; dz++) {
					BlockPos bp = new BlockPos(bx + dx, by + dy, bz + dz);
					if (!MetalDetector.isChest(mc.level.getBlockState(bp).getBlock().getDescriptionId())) continue;
					if (!nearBlock(x, y, z, bp.getX(), bp.getY(), bp.getZ())) continue;
					Chest c = chests.computeIfAbsent(bp.asLong(), k -> new Chest(bp.getX(), bp.getY(), bp.getZ()));
					long now = System.currentTimeMillis();
					if (now - c.at > 5000) c.first = now;
					c.px = x;
					c.py = y;
					c.pz = z;
					c.at = now;
					return;
				}
	}

	/** Pure: is a particle on (or just outside) the faces of a block? */
	static boolean nearBlock(double x, double y, double z, int bx, int by, int bz) {
		return x > bx - 0.3 && x < bx + 1.3 && y > by - 0.3 && y < by + 1.3 && z > bz - 0.3 && z < bz + 1.3;
	}

	/** Pure: the angle in degrees between where you look (yaw/pitch) and a point, seen from your eyes. */
	static double aimOff(double[] eye, float yaw, float pitch, double x, double y, double z) {
		double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
		double lx = -Math.sin(yr) * Math.cos(pr), ly = -Math.sin(pr), lz = Math.cos(yr) * Math.cos(pr);
		double dx = x - eye[0], dy = y - eye[1], dz = z - eye[2];
		double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (len < 1e-6) return 0;
		double cos = (lx * dx + ly * dy + lz * dz) / len;
		return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, cos))));
	}

	/** Once a second. */
	static void tick(Minecraft mc) {
		boolean on = false;
		var conn = mc.getConnection();
		if (enabled && conn != null)
			for (var info : conn.getListedOnlinePlayers()) {
				Component c = info.getTabListDisplayName();
				if (c == null) continue;
				String s = c.getString().replaceAll("§.", "").trim();
				if (s.equals("Area: Crystal Hollows") || s.equals("Area: Dwarven Mines") || s.equals("Area: Mineshaft")) {
					on = true;
					break;
				}
			}
		onMiningIsland = on;
		long now = System.currentTimeMillis();
		chests.values().removeIf(c -> now - c.at > 60_000);
		if (mc.level != null)
			chests.values().removeIf(c -> !MetalDetector.isChest(mc.level.getBlockState(new BlockPos(c.x, c.y, c.z)).getBlock().getDescriptionId()));
	}

	/** Chests seen in the last minute, for the map. */
	static List<int[]> recent() {
		List<int[]> out = new ArrayList<>();
		for (Chest c : chests.values()) out.add(new int[]{c.x, c.y, c.z});
		return out;
	}

	static void paint(Paint p, View v) {
		if (!enabled || !onMiningIsland || chests.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		long now = System.currentTimeMillis();
		double[] eye = Waypoints.camera(mc);
		for (Chest c : chests.values()) {
			if (now - c.at > 1500) continue;                                        // the lock is picked or out of sight
			v.block(c.x, c.y, c.z, View.ORANGE, null);
			boolean on = aimOff(eye, mc.player.getYRot(), mc.player.getXRot(), c.px, c.py, c.pz) < 3.0;
			v.dot(c.px, c.py, c.pz, on ? View.GREEN : View.YELLOW, on ? "✔ on it" : "Look here");
		}
	}
}

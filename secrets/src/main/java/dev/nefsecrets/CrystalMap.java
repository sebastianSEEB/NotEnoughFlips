/* NEF Secrets - GPL-3.0, see LICENSE. */
package dev.nefsecrets;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * A small map of the Crystal Hollows in a corner (bottom-left unless moved, so it stays clear of NEF's order panels): the four quarters and the Nucleus, an arrow for where you
 * are and which way you're facing, the zone you're in, and the Mines of Divan treasure once the Metal Detector has it.
 */
final class CrystalMap {
	private CrystalMap() {}

	static boolean enabled = true;
	static boolean inHollows;
	/** The Crystal Hollows run from 202 to 823 on x and z. */
	static final int MIN = 202, MAX = 823;
	static final int SIZE = 90;
	/** Which corner: "tl", "tr", "bl" or "br". */
	static String corner = "bl";

	/** Pure: the map's top-left {x, y} for a corner of a w×h screen (room left for the hotbar and the label). */
	static int[] origin(String corner, int w, int h) {
		boolean right = corner.endsWith("r"), bottom = corner.startsWith("b");
		int x = right ? w - SIZE - 6 : 6;
		int y = bottom ? h - SIZE - 70 : 8;
		return new int[]{x, y};
	}

	/** The four quarters, {name, argb}: north-west, north-east, south-west, south-east. */
	static final Object[][] ZONES = {{"Jungle", 0xC0207A2E}, {"Mithril Deposits", 0xC0207A7A}, {"Goblin Holdout", 0xC07A5A20},
			{"Precursor Remnants", 0xC05A5A7A}};

	/** Pure: a world x or z → pixels from the map's edge (clamped to the map). */
	static int toMap(double v, int size) {
		double t = (v - MIN) / (MAX - MIN);
		return (int) Math.round(Math.max(0, Math.min(1, t)) * (size - 1));
	}

	/** Pure: which quarter (or the Nucleus / Magma Fields) a position is in. */
	static String zone(double x, double y, double z) {
		if (y < 64) return "Magma Fields";
		if (Math.abs(x - 513) < 40 && Math.abs(z - 513) < 40) return "Crystal Nucleus";
		int i = (x < 513 ? 0 : 1) + (z < 513 ? 0 : 2);
		return (String) ZONES[i][0];
	}

	/** Once a second. */
	static void tick(Minecraft mc) {
		boolean found = false;
		var conn = mc.getConnection();
		if (enabled && conn != null)
			for (var info : conn.getListedOnlinePlayers()) {
				Component c = info.getTabListDisplayName();
				if (c != null && c.getString().replaceAll("§.", "").trim().equals("Area: Crystal Hollows")) {
					found = true;
					break;
				}
			}
		inHollows = found;
	}

	static void paint(Paint p, int w, int h) {
		Minecraft mc = Minecraft.getInstance();
		if (!enabled || !inHollows || mc.player == null) return;
		int[] o = origin(corner, w, h);
		int s = SIZE, x0 = o[0], y0 = o[1], half = s / 2;
		p.fill(x0 - 2, y0 - 2, x0 + s + 2, y0 + s + 2, 0xD0000000);
		for (int i = 0; i < 4; i++) {
			int qx = x0 + (i % 2) * half, qy = y0 + (i / 2) * half;
			p.fill(qx, qy, qx + half, qy + half, (int) ZONES[i][1]);
		}
		int n = toMap(473, s), n2 = toMap(553, s);                                     // the Nucleus in the middle
		p.fill(x0 + n, y0 + n, x0 + n2, y0 + n2, 0xE0B060C0);
		java.util.List<int[]> maybe = MetalDetector.best(MetalDetector.possible, MetalDetector.misses());
		if (maybe.size() > 1 && maybe.size() <= 8)                                    // spots the Metal Detector hasn't ruled out
			for (int[] t : maybe) {
				int tx = x0 + toMap(t[0], s), tz = y0 + toMap(t[2], s);
				p.fill(tx - 1, tz - 1, tx + 1, tz + 1, View.WHITE);
			}
		for (int[] t : PowderChest.recent()) {                                        // powder chests found lately
			int tx = x0 + toMap(t[0], s), tz = y0 + toMap(t[2], s);
			p.fill(tx - 1, tz - 1, tx + 2, tz + 2, View.ORANGE);
		}
		for (int[] t : MetalDetector.chestsSeen) {                                    // chests the game shows
			int tx = x0 + toMap(t[0], s), tz = y0 + toMap(t[2], s);
			p.fill(tx - 2, tz - 2, tx + 2, tz + 2, View.GREEN);
		}
		if (MetalDetector.treasure() != null) {                                       // the treasure, once it's known
			int[] t = MetalDetector.treasure();
			int tx = x0 + toMap(t[0], s), tz = y0 + toMap(t[2], s);
			p.fill(tx - 2, tz - 2, tx + 2, tz + 2, View.YELLOW);
		}
		for (String[] c : Nucleus.CRYSTALS) {                                         // structures you've been in this lobby
			int[] pin = Nucleus.pins.get(c[0]);
			if (pin == null || Nucleus.state.get(c[0]) == Nucleus.State.PLACED) continue;
			int qx = x0 + toMap(pin[0], s), qz = y0 + toMap(pin[1], s);
			p.fill(qx - 3, qz - 3, qx + 3, qz + 3, 0xFF000000);
			p.fill(qx - 2, qz - 2, qx + 2, qz + 2, (int) Long.parseLong(c[3], 16));
		}
		double px = mc.player.getX(), pz = mc.player.getZ();
		int mx = x0 + toMap(px, s), mz = y0 + toMap(pz, s);
		double yaw = Math.toRadians(mc.player.getYRot());
		double dx = -Math.sin(yaw), dz = Math.cos(yaw);                                // yaw 0 faces south (+z)
		for (int i = 1; i <= 6; i++) {
			int ax = mx + (int) Math.round(dx * i), az = mz + (int) Math.round(dz * i);
			p.fill(ax, az, ax + 1, az + 1, View.WHITE);
		}
		p.fill(mx - 2, mz - 2, mx + 2, mz + 2, 0xFF000000);
		p.fill(mx - 1, mz - 1, mx + 1, mz + 1, View.WHITE);
		String where = (Nucleus.area.isEmpty() ? zone(px, mc.player.getY(), pz) : Nucleus.area) + "  " + (int) px + ", " + (int) pz;
		int tw = mc.font.width(where);
		p.fill(x0 + s - tw - 2, y0 + s + 3, x0 + s + 2, y0 + s + 14, 0xD0000000);
		p.text(where, x0 + s - tw, y0 + s + 4, View.WHITE);
		boolean right = corner.endsWith("r");
		Nucleus.paint(p, right ? x0 - 8 : x0 + s + 8, y0 + s, right);
	}
}

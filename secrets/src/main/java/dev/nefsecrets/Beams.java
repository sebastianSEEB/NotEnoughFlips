/*
 * NEF Secrets - GPL-3.0, see LICENSE.
 * Creeper Beams. The rule (pair the lanterns whose line passes closest to the creeper, never reusing a lantern) and
 * the heights follow Skyblocker's CreeperBeams solver (LGPL-3.0, https://github.com/SkyblockerMod/Skyblocker); the
 * code here is written for NEF.
 */
package dev.nefsecrets;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

/** Shows which two sea lanterns to hit one after the other so the beam passes the creeper; each pair gets its own colour. */
final class Beams {
	private Beams() {}

	static final String ROOM = "Creeper-Room";
	private static final int FLOOR_Y = 68, BASE_Y = 74;
	static final int[] COLOURS = {View.AQUA, View.GREEN, View.YELLOW, View.PINK, View.ORANGE};

	/** Pure: distance from point p to the infinite line through a and b. */
	static double toLine(double[] p, double[] a, double[] b) {
		double[] ab = {b[0] - a[0], b[1] - a[1], b[2] - a[2]}, ap = {p[0] - a[0], p[1] - a[1], p[2] - a[2]};
		double[] c = {ab[1] * ap[2] - ab[2] * ap[1], ab[2] * ap[0] - ab[0] * ap[2], ab[0] * ap[1] - ab[1] * ap[0]};
		double len = Math.sqrt(ab[0] * ab[0] + ab[1] * ab[1] + ab[2] * ab[2]);
		return len == 0 ? Double.MAX_VALUE : Math.sqrt(c[0] * c[0] + c[1] * c[1] + c[2] * c[2]) / len;
	}

	/** Pure: up to n pairs of targets (indexes), closest lines to the creeper first, no target used twice. */
	static List<int[]> pairs(double[] creeper, List<int[]> targets, int n) {
		List<double[]> all = new ArrayList<>();                      // {i, j, distance}
		for (int i = 0; i < targets.size(); i++)
			for (int j = i + 1; j < targets.size(); j++)
				all.add(new double[]{i, j, toLine(creeper, centre(targets.get(i)), centre(targets.get(j)))});
		all.sort(Comparator.comparingDouble(d -> d[2]));
		List<int[]> out = new ArrayList<>();
		boolean[] used = new boolean[targets.size()];
		for (double[] d : all) {
			int i = (int) d[0], j = (int) d[1];
			if (used[i] || used[j]) continue;
			used[i] = used[j] = true;
			out.add(new int[]{i, j});
			if (out.size() == n) break;
		}
		return out;
	}

	static double[] centre(int[] b) {
		return new double[]{b[0] + 0.5, b[1] + 0.5, b[2] + 0.5};
	}

	private static int[] base;
	private static final List<int[][]> beams = new ArrayList<>();
	private static final List<Boolean> done = new ArrayList<>();
	private static boolean solved;

	static void reset() {
		base = null;
		beams.clear();
		done.clear();
		solved = false;
	}

	private static boolean target(Minecraft mc, int[] b) {
		String id = Puzzles.block(mc, b);
		return id.equals("sea_lantern") || id.equals("prismarine");
	}

	static void tick(Minecraft mc, int ticks) {
		if (solved || ticks % 5 != 0) return;
		if (base == null) {
			AABB box = new AABB(mc.player.getX() - 50, mc.player.getY() - 50, mc.player.getZ() - 50, mc.player.getX() + 50,
					mc.player.getY() + 50, mc.player.getZ() + 50);
			for (Entity c : mc.level.getEntitiesOfClass(Entity.class, box)) {
				if (!Puzzles.isType(c, "creeper")) continue;
				int[] b = {(int) Math.floor(c.getX()), BASE_Y, (int) Math.floor(c.getZ())};
				if (target(mc, b)) {
					base = b;
					break;
				}
			}
			if (base == null) return;
			List<int[]> targets = new ArrayList<>();
			for (int x = base[0] - 15; x <= base[0] + 16; x++)
				for (int y = FLOOR_Y; y <= BASE_Y + 12; y++)
					for (int z = base[2] - 15; z <= base[2] + 16; z++) {
						int[] b = {x, y, z};
						if ((x != base[0] || y != BASE_Y || z != base[2]) && target(mc, b)) targets.add(b);
					}
			double[] creeper = {base[0] + 0.5, BASE_Y + 1.75, base[2] + 0.5};
			for (int[] p : pairs(creeper, targets, 4)) {
				beams.add(new int[][]{targets.get(p[0]), targets.get(p[1])});
				done.add(false);
			}
		}
		for (int i = 0; i < beams.size(); i++) {
			int[][] b = beams.get(i);
			done.set(i, Puzzles.block(mc, b[0]).equals("prismarine") && Puzzles.block(mc, b[1]).equals("prismarine"));
		}
		if (!target(mc, base)) {                                         // the creeper's lantern is gone: solved
			beams.clear();
			done.clear();
			solved = true;
		}
	}

	static String status() {
		if (solved) return "Creeper Beams: done";
		if (beams.isEmpty()) return "Creeper Beams: looking for the lanterns";
		int left = 0;
		for (boolean d : done) if (!d) left++;
		return "Creeper Beams: hit both lanterns of each colour (" + left + " left)";
	}

	static void paint(View v) {
		for (int i = 0; i < beams.size(); i++) {
			if (done.get(i)) continue;
			int col = COLOURS[i % COLOURS.length];
			int[][] b = beams.get(i);
			double[] a = centre(b[0]), c = centre(b[1]);
			v.line(a, c, col);
			v.dot(a[0], a[1], a[2], col, String.valueOf(i + 1));
			v.dot(c[0], c[1], c[2], col, String.valueOf(i + 1));
		}
	}
}

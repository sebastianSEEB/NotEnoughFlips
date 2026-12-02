/*
 * NEF Secrets - GPL-3.0, see LICENSE.
 * Water Board. The lever positions, how to tell the four board layouts and the closed doors apart, and the timed
 * solutions in watertimes.json come from Skyblocker's WaterboardOneFlow solver (LGPL-3.0,
 * https://github.com/SkyblockerMod/Skyblocker), used here under the GPL as the LGPL allows. The code is written for NEF.
 */
package dev.nefsecrets;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** Tells you which lever to flip and when, so the water reaches every closed door in one go. */
final class WaterBoard {
	private WaterBoard() {}

	static final String ROOM = "Water Puzzle";
	/** The top middle of the board, between the first two switch blocks. */
	private static final int[] ENTRANCE = {15, 78, 26};

	enum Lever {
		COAL("coal_block", 20, 61, 10, new int[][]{{0, -2, 0}, {2, -1, 1}, null, {5, -1, 0}}),
		GOLD("gold_block", 20, 61, 15, new int[][]{{1, -1, 0}, {3, -2, 0}, {-4, -1, 1}, {1, 0, 0}}),
		QUARTZ("quartz_block", 20, 61, 20, new int[][]{{1, -4, 1}, {-1, 0, 0}, {1, 0, 0}, {-1, 0, 1}}),
		DIAMOND("diamond_block", 10, 61, 20, new int[][]{{0, -5, 1}, {-2, -1, 0}, {-1, 0, 1}, {-3, -4, 1}}),
		EMERALD("emerald_block", 10, 61, 15, new int[][]{{-1, -10, 1}, {1, 0, 1}, {-6, 0, 0}, {1, -4, 0}}),
		TERRACOTTA("terracotta", 10, 61, 10, new int[][]{{-1, -1, 1}, {0, -3, 1}, null, {-4, -5, 1}}),
		WATER("lava", 15, 60, 5, null);

		final String block;
		final int[] pos;
		/** Per layout: where this lever's block sits at the start, offset from the entrance (null: not in that layout). */
		final int[][] start;

		Lever(String block, int x, int y, int z, int[][] start) {
			this.block = block;
			this.pos = new int[]{x, y, z};
			this.start = start;
		}

		static Lever byBlock(String id) {
			for (Lever l : values()) if (l.block.equals(id)) return l;
			return null;
		}

		static Lever at(int[] rel) {
			for (Lever l : values()) if (l.pos[0] == rel[0] && l.pos[1] == rel[1] && l.pos[2] == rel[2]) return l;
			return null;
		}
	}

	/** Pure: which of the four layouts, from the switch blocks at the board's entrance (0 = unknown). */
	static int layout(Set<Lever> first) {
		if (first.contains(Lever.GOLD) && first.contains(Lever.TERRACOTTA)) return 1;
		if (first.contains(Lever.EMERALD) && first.contains(Lever.QUARTZ)) return 2;
		if (first.contains(Lever.QUARTZ) && first.contains(Lever.DIAMOND)) return 3;
		if (first.contains(Lever.GOLD) && first.contains(Lever.QUARTZ)) return 4;
		return 0;
	}

	/** Pure: the next lever to use, the earliest time first (the water lever last among equal times), or null. */
	static Lever next(Map<Lever, List<Double>> plan) {
		Lever best = null;
		double bt = Double.MAX_VALUE;
		for (Lever l : Lever.values()) {
			List<Double> t = plan.get(l);
			if (t == null || t.isEmpty()) continue;
			double v = t.get(0) + (l == Lever.WATER ? 0.001 : 0);
			if (v < bt) {
				bt = v;
				best = l;
			}
		}
		return best;
	}

	private static JsonObject times;
	private static int variant;
	private static String doors, startDoors;
	private static Map<Lever, List<Double>> plan;
	private static long waterAt;                                   // when the water lever was used (ms), 0 = not yet
	private static boolean finished;
	private static String problem;

	static void reset() {
		variant = 0;
		doors = null;
		startDoors = null;
		plan = null;
		waterAt = 0;
		finished = false;
		problem = null;
	}

	private static String closedDoors(Minecraft mc) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < 5; i++) {
			int[] w = Puzzles.w(15, 57, 19 - i);
			if (w != null && !Puzzles.air(mc, w)) sb.append(i);
		}
		return sb.toString();
	}

	private static int[] fromEntrance(int[] off) {
		return Puzzles.w(ENTRANCE[0] + off[0], ENTRANCE[1] + off[1], ENTRANCE[2] + off[2]);
	}

	static void tick(Minecraft mc, int ticks) {
		if (plan == null && !finished && ticks % 10 == 0) solve(mc);
		if (plan != null && !finished && waterAt > 0 && ticks % 10 == 0) {
			String now = closedDoors(mc);
			boolean done = true;
			for (int i = 0; i < 5; i++) {
				String s = String.valueOf(i);
				if ((startDoors.contains(s) == now.contains(s)) == doors.contains(s)) done = false;
			}
			if (done) finished = true;
		}
	}

	private static void solve(Minecraft mc) {
		if (Puzzles.w(0, 0, 0) == null) return;
		if (times == null) {
			try {
				times = Rooms.parse("watertimes.json");
			} catch (Exception e) {
				problem = "couldn't load the solutions";
				finished = true;
				return;
			}
		}
		Set<Lever> first = new HashSet<>();
		for (int dx = -1; dx <= 1; dx++)
			for (int dy = -1; dy <= 0; dy++)
				for (int dz = 0; dz <= 1; dz++) {
					Lever l = Lever.byBlock(Puzzles.block(mc, fromEntrance(new int[]{dx, dy, dz})));
					if (l != null) first.add(l);
				}
		variant = layout(first);
		if (variant == 0) return;                                    // not loaded yet, or someone already changed it
		startDoors = closedDoors(mc);
		doors = startDoors;
		if (doors.isEmpty()) {
			finished = true;
			return;
		}
		if (doors.length() != 3) {
			problem = "expected 3 closed doors, found " + doors.length();
			finished = true;
			return;
		}
		for (int x = 6; x <= 24; x++)
			for (int y = 58; y <= 81; y++)
				if (Puzzles.block(mc, Puzzles.w(x, y, 26)).equals("water")) {
					problem = "water is already flowing, reset the board first";
					finished = true;
					return;
				}
		JsonObject data = times.getAsJsonObject(String.valueOf(variant)).getAsJsonObject(doors);
		Map<Lever, List<Double>> p = new EnumMap<>(Lever.class);
		for (Lever l : Lever.values()) p.put(l, new ArrayList<>());
		for (Map.Entry<String, JsonElement> e : data.entrySet()) {
			Lever l = Lever.valueOf(e.getKey().toUpperCase(java.util.Locale.ROOT));
			for (JsonElement t : e.getValue().getAsJsonArray()) p.get(l).add(t.getAsDouble());
		}
		for (Lever l : Lever.values()) {                             // levers someone already flipped: flip them back
			if (l == Lever.WATER || l.start[variant - 1] == null) continue;
			boolean flipped = !Puzzles.block(mc, fromEntrance(l.start[variant - 1])).equals(l.block);
			if (!flipped) continue;
			List<Double> t = p.get(l);
			if (t.isEmpty() || t.get(0) != 0.0) t.add(0, 0.0);
			else t.remove(0);
		}
		plan = p;
	}

	/** You used a block (from the use-block event): count it if it's one of the levers. */
	static void onUse(BlockPos pos) {
		if (plan == null || finished || !ROOM.equals(Scan.room)) return;
		int[] rel = Puzzles.rel(pos.getX(), pos.getY(), pos.getZ());
		Lever l = rel == null ? null : Lever.at(rel);
		if (l == null) return;
		List<Double> t = plan.get(l);
		if (waterAt == 0 && l != Lever.WATER && (t.isEmpty() || t.get(0) != 0.0)) {
			t.add(0, 0.0);                                           // the wrong lever before the water: flip it back
			Chat.say(Component.literal("§b[NEF Secrets] §fThat lever isn't part of the plan yet, flip it back."));
			return;
		}
		if (!t.isEmpty()) t.remove(0);
		if (waterAt == 0 && l == Lever.WATER) waterAt = System.currentTimeMillis();
	}

	static String status() {
		if (problem != null) return "Water Board: " + problem;
		if (finished) return "Water Board: done";
		if (plan == null) return "Water Board: reading the board";
		Lever n = next(plan);
		if (n == null) return "Water Board: wait for the water";
		return "Water Board: use the green lever (" + name(n) + ")";
	}

	private static String name(Lever l) {
		return l == Lever.WATER ? "water" : l.name().charAt(0) + l.name().substring(1).toLowerCase(java.util.Locale.ROOT);
	}

	static void paint(View v) {
		if (plan == null || finished) return;
		Lever n = next(plan);
		long now = System.currentTimeMillis();
		for (Lever l : Lever.values()) {
			List<Double> t = plan.get(l);
			int[] w = Puzzles.w(l.pos[0], l.pos[1], l.pos[2]);
			if (w == null) return;
			if (l == n) v.dot(w[0] + 0.5, w[1] + 0.5, w[2] + 0.5, View.GREEN, null);
			for (int i = 0; i < Math.min(3, t.size()); i++) {
				double at = t.get(i);
				long left = waterAt + (long) (at * 1000) - now;
				String text;
				int col;
				if (l == Lever.WATER && at == 0.0 && n != Lever.WATER) {
					text = "WAIT";
					col = View.RED;
				} else if ((waterAt == 0 && at == 0.0) || (waterAt > 0 && left <= 0)) {
					text = "CLICK";
					col = View.GREEN;
				} else {
					text = String.format(java.util.Locale.ROOT, "%.1fs", waterAt == 0 ? at : left / 1000.0);
					col = View.YELLOW;
				}
				v.label(w[0] + 0.5, w[1] + 1.0 + 0.5 * i, w[2] + 0.5, text, col);
			}
		}
	}
}

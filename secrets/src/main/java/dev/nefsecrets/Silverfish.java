/*
 * NEF Secrets - GPL-3.0, see LICENSE.
 * Ice Path (the silverfish). Where the 17×17 board sits in the room and where the exit is follow Skyblocker's IcePath
 * solver (LGPL-3.0, https://github.com/SkyblockerMod/Skyblocker); the code here is written for NEF.
 */
package dev.nefsecrets;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;

/** The silverfish slides until it hits something; this shows the fewest hits that get it out, stop by stop. */
final class Silverfish {
	private Silverfish() {}

	static final String ROOM = "Ice-Silverfish-Room";
	static final int N = 17;

	/** Pure: the stops {row, col} from `from` to the exit (row 0, columns 7-9), fewest slides first, or empty. */
	static List<int[]> path(boolean[][] blocked, int[] from) {
		Map<Integer, Integer> prev = new HashMap<>();
		ArrayDeque<int[]> queue = new ArrayDeque<>();
		int start = from[0] * N + from[1];
		prev.put(start, -1);
		queue.add(from);
		while (!queue.isEmpty()) {
			int[] at = queue.poll();
			if (at[0] == 0 && at[1] >= 7 && at[1] <= 9) {
				List<int[]> out = new ArrayList<>();
				for (int k = at[0] * N + at[1]; k != -1; k = prev.get(k)) out.add(0, new int[]{k / N, k % N});
				return out;
			}
			for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
				int r = at[0], c = at[1];
				while (r + d[0] >= 0 && r + d[0] < N && c + d[1] >= 0 && c + d[1] < N && !blocked[r + d[0]][c + d[1]]) {
					r += d[0];
					c += d[1];
				}
				int k = r * N + c;
				if (prev.containsKey(k)) continue;
				prev.put(k, at[0] * N + at[1]);
				queue.add(new int[]{r, c});
			}
		}
		return List.of();
	}

	/** Room-relative block of a cell. */
	static int[] cellRel(int row, int col) {
		return new int[]{23 - col, 67, 24 - row};
	}

	private static boolean[][] board = new boolean[N][N];
	private static int[] fish;
	private static List<int[]> stops = List.of();

	static void reset() {
		board = new boolean[N][N];
		fish = null;
		stops = List.of();
	}

	static void tick(Minecraft mc, int ticks) {
		if (ticks % 4 != 0) return;
		boolean[][] now = new boolean[N][N];
		for (int r = 0; r < N; r++)
			for (int c = 0; c < N; c++) {
				int[] rel = cellRel(r, c), w = Puzzles.w(rel[0], rel[1], rel[2]);
				if (w == null) return;
				now[r][c] = !Puzzles.air(mc, w);
			}
		int[] mid = Puzzles.w(15, 66, 16);
		AABB box = new AABB(mid[0] - 8, mid[1] - 8, mid[2] - 8, mid[0] + 9, mid[1] + 9, mid[2] + 9);
		int[] at = null;
		for (net.minecraft.world.entity.Entity s : mc.level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, box)) {
			if (!Puzzles.isType(s, "silverfish")) continue;
			int[] rel = Puzzles.rel((int) Math.floor(s.getX()), (int) Math.floor(s.getY()), (int) Math.floor(s.getZ()));
			if (rel == null) return;
			int row = 24 - rel[2], col = 23 - rel[0];
			if (row >= 0 && row < N && col >= 0 && col < N) at = new int[]{row, col};
			break;
		}
		if (at == null) {
			stops = List.of();
			return;
		}
		if (fish == null || !Arrays.equals(at, fish) || !Arrays.deepEquals(now, board)) {
			board = now;
			fish = at;
			stops = path(now, at);
		}
	}

	static String status() {
		if (fish == null) return "Ice Path: find the silverfish";
		if (stops.size() <= 1) return "Ice Path: done";
		return "Ice Path: hit it towards the green mark (" + (stops.size() - 1) + " hits)";
	}

	static void paint(View v) {
		double[] prev = null;
		for (int k = 0; k < stops.size(); k++) {
			int[] rel = cellRel(stops.get(k)[0], stops.get(k)[1]), w = Puzzles.w(rel[0], rel[1], rel[2]);
			if (w == null) return;
			double[] here = {w[0] + 0.5, w[1] + 0.3, w[2] + 0.5};
			if (prev != null) v.line(prev, here, k == 1 ? View.GREEN : View.RED);
			if (k == 1) v.dot(here[0], here[1], here[2], View.GREEN, "Next");
			else if (k > 1) v.dot(here[0], here[1], here[2], View.RED, String.valueOf(k));
			prev = here;
		}
	}
}

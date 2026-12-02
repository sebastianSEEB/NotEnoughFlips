/*
 * NEF Secrets - GPL-3.0, see LICENSE.
 * Ice Fill. Where the three boards sit in the room and where each path starts and ends follow Skyblocker's IceFill
 * solver (LGPL-3.0, https://github.com/SkyblockerMod/Skyblocker); the code here is written for NEF.
 */
package dev.nefsecrets;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;

/** Draws the one path over each board that steps on every ice tile exactly once. */
final class IceFill {
	private IceFill() {}

	static final String ROOM = "Ice-Path";                   // Dungeon Rooms Mod's name for the Ice Fill room
	private static final int[][] ORIGINS = {{16, 70, 9}, {17, 71, 16}, {18, 72, 25}};
	private static final int[] SIZES = {3, 5, 7};

	/** Pure: a path {row, col} from the bottom middle to the top middle covering every open cell, or an empty list. */
	static List<int[]> path(boolean[][] blocked) {
		int n = blocked.length, open = 0;
		for (boolean[] r : blocked) for (boolean c : r) if (!c) open++;
		int[] start = {n - 1, n / 2};
		if (blocked[start[0]][start[1]]) return List.of();
		boolean[][] seen = new boolean[n][n];
		List<int[]> p = new ArrayList<>();
		p.add(start);
		seen[start[0]][start[1]] = true;
		int[] budget = {2_000_000};
		return dfs(blocked, seen, p, open - 1, budget) ? p : List.of();
	}

	private static boolean dfs(boolean[][] blocked, boolean[][] seen, List<int[]> p, int left, int[] budget) {
		int n = blocked.length;
		int[] at = p.get(p.size() - 1);
		if (left == 0) return at[0] == 0 && at[1] == n / 2;
		if (--budget[0] < 0) return false;
		for (int[] d : new int[][]{{-1, 0}, {0, -1}, {0, 1}, {1, 0}}) {
			int r = at[0] + d[0], c = at[1] + d[1];
			if (r < 0 || c < 0 || r >= n || c >= n || blocked[r][c] || seen[r][c]) continue;
			seen[r][c] = true;
			p.add(new int[]{r, c});
			if (dfs(blocked, seen, p, left - 1, budget)) return true;
			p.remove(p.size() - 1);
			seen[r][c] = false;
		}
		return false;
	}

	/** Room-relative block of a board cell. */
	static int[] cellRel(int board, int row, int col) {
		int[] o = ORIGINS[board];
		return new int[]{o[0] - col, o[1], o[2] - row};
	}

	private static final boolean[][][] boards = {new boolean[3][3], new boolean[5][5], new boolean[7][7]};
	private static final boolean[] ready = new boolean[3];
	@SuppressWarnings("unchecked")
	private static final List<int[]>[] paths = new List[]{List.of(), List.of(), List.of()};

	static void reset() {
		for (int i = 0; i < 3; i++) {
			ready[i] = false;
			paths[i] = List.of();
		}
	}

	static void tick(Minecraft mc, int ticks) {
		if (ticks % 10 != 0) return;
		for (int i = 0; i < 3; i++) {
			int n = SIZES[i];
			boolean[][] now = new boolean[n][n];
			boolean loaded = true;
			for (int r = 0; r < n && loaded; r++)
				for (int c = 0; c < n; c++) {
					int[] rel = cellRel(i, r, c), w = Puzzles.w(rel[0], rel[1], rel[2]);
					if (w == null) return;
					if (Puzzles.air(mc, new int[]{w[0], w[1] - 1, w[2]})) {
						loaded = false;
						break;
					}
					now[r][c] = !Puzzles.air(mc, w);
				}
			if (!loaded) continue;
			if (!ready[i] || !java.util.Arrays.deepEquals(now, boards[i])) {
				boards[i] = now;
				ready[i] = true;
				paths[i] = path(now);
			}
		}
	}

	static String status() {
		return "Ice Fill: follow the red line on each board";
	}

	static void paint(View v) {
		for (int i = 0; i < 3; i++) {
			List<int[]> p = paths[i];
			double[] prev = null;
			for (int k = 0; k < p.size(); k++) {
				int[] rel = cellRel(i, p.get(k)[0], p.get(k)[1]), w = Puzzles.w(rel[0], rel[1], rel[2]);
				if (w == null) return;
				double[] here = {w[0] + 0.5, w[1] + 0.1, w[2] + 0.5};
				if (prev != null) v.line(prev, here, View.RED);
				else v.dot(here[0], here[1], here[2], View.RED, "Start");
				prev = here;
			}
		}
	}
}

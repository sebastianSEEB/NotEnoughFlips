/*
 * NEF Secrets - GPL-3.0, see LICENSE.
 * Boulder. The board's place in the room (a 6×7 grid of 3×3 boxes, plank blocks marking a box) and the rule that a
 * box can be pushed one step into an empty space follow Skyblocker's Boulder solver (LGPL-3.0,
 * https://github.com/SkyblockerMod/Skyblocker); the search here is written for NEF.
 */
package dev.nefsecrets;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;

import net.minecraft.client.Minecraft;

/** Finds the fewest box pushes that open a way to the chest, and marks the button for the next push. */
final class Boulder {
	private Boulder() {}

	static final String ROOM = "Boxes-Room";
	static final int ROWS = 7, COLS = 7, BASE_Y = 65;

	/** Room-relative block of a cell; row 6 is the strip you start on. */
	static int[] cellRel(int row, int col) {
		return new int[]{24 - 3 * col, BASE_Y, row == ROWS - 1 ? 6 : 24 - 3 * row};
	}

	/** A search state: the boxes, where you are, and what it cost to get here. */
	private record State(boolean[][] box, int r, int c, int steps, int pushes, State from, boolean pushed) {
		int cost() {
			return steps + 2 * pushes + r + Math.abs(c - COLS / 2);
		}

		String key() {
			StringBuilder sb = new StringBuilder().append(r).append(',').append(c).append(':');
			for (boolean[] row : box) for (boolean b : row) sb.append(b ? '1' : '0');
			return sb.toString();
		}
	}

	/**
	 * Pure: the walk {row, col, pushed?} from the start strip (row 6) to the back row (row 0), walking into a box pushes
	 * it one cell if the cell behind it is free. Fewest steps + 2 per push; empty if none found.
	 */
	static List<int[]> solve(boolean[][] box) {
		PriorityQueue<State> queue = new PriorityQueue<>((a, b) -> Integer.compare(a.cost(), b.cost()));
		for (int c = 0; c < COLS; c++) queue.add(new State(box, ROWS - 1, c, 0, 0, null, false));
		Set<String> seen = new HashSet<>();
		int budget = 50_000;
		while (!queue.isEmpty() && budget-- > 0) {
			State s = queue.poll();
			if (!seen.add(s.key())) continue;
			if (s.r == 0) {
				List<int[]> out = new ArrayList<>();
				for (State t = s; t != null; t = t.from) out.add(0, new int[]{t.r, t.c, t.pushed ? 1 : 0});
				return out;
			}
			for (int[] d : new int[][]{{-1, 0}, {0, -1}, {0, 1}, {1, 0}}) {
				int nr = s.r + d[0], nc = s.c + d[1];
				if (nr < 0 || nc < 0 || nr >= ROWS || nc >= COLS) continue;
				if (!s.box[nr][nc]) {
					queue.add(new State(s.box, nr, nc, s.steps + 1, s.pushes, s, false));
					continue;
				}
				int br = nr + d[0], bc = nc + d[1];
				if (br < 0 || bc < 0 || br >= ROWS || bc >= COLS || s.box[br][bc]) continue;
				boolean[][] next = new boolean[ROWS][];
				for (int i = 0; i < ROWS; i++) next[i] = s.box[i].clone();
				next[nr][nc] = false;
				next[br][bc] = true;
				queue.add(new State(next, nr, nc, s.steps + 1, s.pushes + 1, s, true));
			}
		}
		return List.of();
	}

	private static boolean[][] board;
	private static List<int[]> path = List.of();
	private static int[] button;
	private static boolean clear;

	static void reset() {
		board = null;
		path = List.of();
		button = null;
		clear = false;
	}

	static void tick(Minecraft mc, int ticks) {
		if (ticks % 10 != 0) return;
		boolean[][] now = new boolean[ROWS][COLS];
		for (int r = 0; r < ROWS - 1; r++)
			for (int c = 0; c < COLS; c++) {
				int[] rel = cellRel(r, c), w = Puzzles.w(rel[0], rel[1], rel[2]);
				if (w == null) return;
				String id = Puzzles.block(mc, w);
				now[r][c] = id.equals("birch_planks") || id.equals("jungle_planks");
			}
		if (board != null && Arrays.deepEquals(now, board)) return;
		board = now;
		path = solve(now);
		button = null;
		clear = !path.isEmpty();
		for (int i = 1; i < path.size(); i++) {
			if (path.get(i)[2] == 0) continue;
			clear = false;
			int[] a = centre(path.get(i - 1)), b = centre(path.get(i));
			button = findButton(mc, a, b);
			break;
		}
	}

	/** World block centre of a cell, at the height the push buttons sit. */
	private static int[] centre(int[] cell) {
		int[] rel = cellRel(cell[0], cell[1]);
		return Puzzles.w(rel[0], rel[1], rel[2]);
	}

	/** The stone button on the box face between two cells. */
	private static int[] findButton(Minecraft mc, int[] a, int[] b) {
		if (a == null || b == null) return null;
		int steps = Math.max(Math.abs(b[0] - a[0]), Math.abs(b[2] - a[2]));
		for (int k = 0; k <= steps; k++) {
			double t = steps == 0 ? 0 : (double) k / steps;
			int[] p = {(int) Math.floor(a[0] + 0.5 + (b[0] - a[0]) * t), a[1], (int) Math.floor(a[2] + 0.5 + (b[2] - a[2]) * t)};
			if (Puzzles.block(mc, p).equals("stone_button")) return p;
		}
		return null;
	}

	static String status() {
		if (board == null) return "Boulder: reading the boxes";
		if (path.isEmpty()) return "Boulder: no way through found";
		if (clear) return "Boulder: the way to the chest is clear";
		return "Boulder: press the red button, then follow the line";
	}

	static void paint(View v) {
		double[] prev = null;
		for (int[] cell : path) {
			int[] w = centre(cell);
			if (w == null) return;
			double[] here = {w[0] + 0.5, w[1] + 0.1, w[2] + 0.5};
			if (prev != null) v.line(prev, here, View.ORANGE);
			prev = here;
		}
		if (button != null) v.dot(button[0] + 0.5, button[1] + 0.5, button[2] + 0.5, View.RED, "Push");
	}
}

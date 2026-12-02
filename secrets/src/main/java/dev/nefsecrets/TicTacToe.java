/*
 * NEF Secrets - GPL-3.0, see LICENSE.
 * Tic Tac Toe. Where the board's item frames and buttons sit in the room, and the map colours that mean X and O,
 * follow Skyblocker's TicTacToe solver (LGPL-3.0, https://github.com/SkyblockerMod/Skyblocker); the game logic here
 * is a plain minimax written for NEF.
 */
package dev.nefsecrets;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.AABB;

/** Marks the button for your best move. The computer can't be beaten, so best means you never lose. */
final class TicTacToe {
	private TicTacToe() {}

	static final String ROOM = "Tic-Tac-Toe-1";
	private static final int[][] LINES = {{0, 1, 2}, {3, 4, 5}, {6, 7, 8}, {0, 3, 6}, {1, 4, 7}, {2, 5, 8}, {0, 4, 8}, {2, 4, 6}};

	/** Pure: 'X' or 'O' if someone has three in a row, else 0. */
	static char winner(char[] b) {
		for (int[] l : LINES) if (b[l[0]] != 0 && b[l[0]] == b[l[1]] && b[l[1]] == b[l[2]]) return b[l[0]];
		return 0;
	}

	/** Pure: the best cell (0-8, row by row) for `me` to play, or -1 if the game is over. */
	static int best(char[] b, char me) {
		if (winner(b) != 0) return -1;
		int bestCell = -1, bestScore = Integer.MIN_VALUE;
		for (int i = 0; i < 9; i++) {
			if (b[i] != 0) continue;
			b[i] = me;
			int s = -score(b, other(me), 1);
			b[i] = 0;
			if (s > bestScore || (s == bestScore && i == 4)) {         // ties: the middle is never worse
				bestScore = s;
				bestCell = i;
			}
		}
		return bestCell;
	}

	/** Negamax: how good the board is for `turn` (win sooner = better). */
	private static int score(char[] b, char turn, int depth) {
		char w = winner(b);
		if (w != 0) return w == turn ? 10 - depth : depth - 10;
		int best = Integer.MIN_VALUE;
		boolean any = false;
		for (int i = 0; i < 9; i++) {
			if (b[i] != 0) continue;
			any = true;
			b[i] = turn;
			best = Math.max(best, -score(b, other(turn), depth + 1));
			b[i] = 0;
		}
		return any ? best : 0;
	}

	static char other(char c) {
		return c == 'X' ? 'O' : 'X';
	}

	/** Pure: whose turn it is for the player (the computer moves first, so it has one more mark), or 0 if not yours. */
	static char mine(char[] b) {
		int x = 0, o = 0;
		for (char c : b) {
			if (c == 'X') x++;
			else if (c == 'O') o++;
		}
		if ((x + o) % 2 == 0 || x + o == 9) return 0;
		return x > o ? 'O' : 'X';
	}

	private static int cell = -1;

	static void reset() {
		cell = -1;
	}

	static void tick(Minecraft mc, int ticks) {
		if (ticks % 4 != 0) return;
		cell = -1;
		AABB box = new AABB(mc.player.getX() - 21, mc.player.getY() - 21, mc.player.getZ() - 21, mc.player.getX() + 21,
				mc.player.getY() + 21, mc.player.getZ() + 21);
		char[] b = new char[9];
		for (ItemFrame f : mc.level.getEntitiesOfClass(ItemFrame.class, box)) {
			var stack = f.getItem();
			if (stack == null || !(stack.getItem() instanceof MapItem)) continue;
			MapItemSavedData d = MapItem.getSavedData(stack, mc.level);
			if (d == null) continue;
			int[] r = Puzzles.rel((int) Math.floor(f.getX()), (int) Math.floor(f.getY()), (int) Math.floor(f.getZ()));
			if (r == null) return;
			int row = 72 - r[1], col = 17 - r[2];
			if (row < 0 || row > 2 || col < 0 || col > 2) continue;
			int colour = d.colors[8256] & 0xFF;                          // the middle pixel
			if (colour == 114) b[row * 3 + col] = 'X';
			else if (colour == 33) b[row * 3 + col] = 'O';
		}
		char me = mine(b);
		if (me != 0) cell = best(b, me);
	}

	static String status() {
		return cell >= 0 ? "Tic Tac Toe: press the green button" : "Tic Tac Toe: wait for your turn";
	}

	static void paint(View v) {
		if (cell < 0) return;
		int[] w = Puzzles.w(8, 72 - cell / 3, 17 - cell % 3);
		if (w != null) v.dot(w[0] + 0.5, w[1] + 0.5, w[2] + 0.5, View.GREEN, "Here");
	}
}

package dev.nefsecrets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class SolversTest {
	@Test
	void quizAnswers() {
		assertTrue(Quiz.correct("What is the status of Scarf?", "Apprentice Necromancer", 0));
		assertFalse(Quiz.correct("What is the status of Scarf?", "Master Necromancer", 0));
		assertTrue(Quiz.correct("Which of these is not a dragon in The End?", "Zoomer Dragon", 0));
		assertTrue(Quiz.correct("sells stained glass?", "Wool Weaver", 0), "a question that wrapped onto two lines");
		assertTrue(Quiz.correct("How many Fairy Souls are there in Spider's Den?", "19 Fairy Souls", 0));
		assertFalse(Quiz.correct("How many Fairy Souls are there in Spider's Den?", "12 Fairy Souls", 0));
		assertNull(Quiz.correct("What is the meaning of life?", "42", 0), "unknown question");
		// year 1 started 11 June 2019 17:55 UTC, a SkyBlock year is 124 hours
		assertEquals(1, Quiz.skyblockYear(1560275700000L));
		assertEquals(2, Quiz.skyblockYear(1560275700000L + 446400000L));
		assertTrue(Quiz.correct("What SkyBlock year is it?", "Year 2", 1560275700000L + 446400000L + 5));
	}

	@Test
	void creeperBeams() {
		assertEquals(1.0, Beams.toLine(new double[]{0, 1, 0}, new double[]{-5, 0, 0}, new double[]{5, 0, 0}), 1e-9);
		// four lanterns around a creeper at the origin: the two lines through it win over the edges of the square
		List<int[]> t = new ArrayList<>(List.of(new int[]{-6, 0, -6}, new int[]{5, 0, 5}, new int[]{5, 0, -6}, new int[]{-6, 0, 5}));
		List<int[]> p = Beams.pairs(new double[]{0, 0.5, 0}, t, 4);
		assertEquals(2, p.size());
		for (int[] pair : p) {
			int lo = Math.min(pair[0], pair[1]), hi = Math.max(pair[0], pair[1]);
			assertTrue((lo == 0 && hi == 1) || (lo == 2 && hi == 3), "the diagonals: 0 with 1, 2 with 3");
		}
	}

	@Test
	void ticTacToe() {
		char[] b = new char[9];
		b[0] = 'X';                                                   // the computer opened in a corner
		assertEquals('O', TicTacToe.mine(b));
		assertEquals(4, TicTacToe.best(b, 'O'), "take the middle against a corner");
		char[] real = {'X', 'X', 0, 0, 'O', 0, 0, 0, 0};
		assertEquals('O', TicTacToe.mine(real), "odd count: your turn");
		real[6] = 'O';
		assertEquals(0, TicTacToe.mine(real), "even count: the computer's turn");
		real[8] = 'X';                                                // X 0,1,8 · O 4,6
		assertEquals('O', TicTacToe.mine(real));
		assertEquals(2, TicTacToe.best(real, 'O'), "O wins on the diagonal 2-4-6");
		char[] defend = {'X', 'X', 0, 0, 'O', 0, 0, 0, 0};
		defend[7] = 'O';
		defend[5] = 'X';
		assertEquals(2, TicTacToe.best(defend, 'O'), "block X's top row");
		assertEquals(-1, TicTacToe.best(new char[]{'X', 'X', 'X', 'O', 'O', 0, 0, 0, 0}, 'O'), "game over");
	}

	@Test
	void iceFill() {
		assertTrue(IceFill.path(new boolean[3][3]).isEmpty(), "an open 3x3 can't be done from middle to middle");
		boolean[][] three = new boolean[3][3];
		three[0][0] = true;
		three[2][2] = true;
		List<int[]> p = IceFill.path(three);
		assertEquals(7, p.size());
		assertArrayEquals(new int[]{2, 1}, p.get(0));
		assertArrayEquals(new int[]{0, 1}, p.get(6));
		for (int i = 1; i < p.size(); i++)
			assertEquals(1, Math.abs(p.get(i)[0] - p.get(i - 1)[0]) + Math.abs(p.get(i)[1] - p.get(i - 1)[1]), "one step at a time");
		boolean[][] five = new boolean[5][5];
		five[1][1] = true;
		five[3][3] = true;
		List<int[]> q = IceFill.path(five);
		assertTrue(q.isEmpty() || q.size() == 23);
	}

	@Test
	void silverfish() {
		boolean[][] b = new boolean[17][17];
		List<int[]> p = Silverfish.path(b, new int[]{16, 8});
		assertEquals(2, p.size(), "straight up the open middle");
		assertArrayEquals(new int[]{0, 8}, p.get(1));
		b[0][8] = true;                                              // a block at the top middle: slide up stops below it
		List<int[]> q = Silverfish.path(b, new int[]{16, 8});
		assertTrue(q.size() >= 3);
		int[] end = q.get(q.size() - 1);
		assertEquals(0, end[0]);
		assertTrue(end[1] >= 7 && end[1] <= 9);
	}

	@Test
	void boulder() {
		boolean[][] none = new boolean[7][7];
		List<int[]> p = Boulder.solve(none);
		assertEquals(7, p.size(), "walk straight up");
		boolean[][] wall = new boolean[7][7];
		for (int c = 0; c < 7; c++) wall[3][c] = true;                 // a full row of boxes
		List<int[]> q = Boulder.solve(wall);
		assertFalse(q.isEmpty());
		int pushes = 0;
		for (int[] s : q) pushes += s[2];
		assertEquals(2, pushes, "one box out of the row, up and out of the way");
		assertEquals(0, q.get(q.size() - 1)[0]);
	}

	@Test
	void waterBoard() {
		assertEquals(1, WaterBoard.layout(EnumSet.of(WaterBoard.Lever.GOLD, WaterBoard.Lever.TERRACOTTA)));
		assertEquals(3, WaterBoard.layout(EnumSet.of(WaterBoard.Lever.QUARTZ, WaterBoard.Lever.DIAMOND)));
		assertEquals(0, WaterBoard.layout(EnumSet.of(WaterBoard.Lever.COAL)));
		Map<WaterBoard.Lever, List<Double>> plan = new EnumMap<>(WaterBoard.Lever.class);
		plan.put(WaterBoard.Lever.WATER, new ArrayList<>(List.of(0.0)));
		plan.put(WaterBoard.Lever.GOLD, new ArrayList<>(List.of(0.0, 4.7)));
		plan.put(WaterBoard.Lever.QUARTZ, new ArrayList<>(List.of(7.5)));
		assertEquals(WaterBoard.Lever.GOLD, WaterBoard.next(plan), "levers at 0.0 go before the water");
		plan.get(WaterBoard.Lever.GOLD).remove(0);
		assertEquals(WaterBoard.Lever.WATER, WaterBoard.next(plan));
	}

	@Test
	void dungeonbreakerSpots() {
		List<Rooms.Secret> room = List.of(new Rooms.Secret("1 - Stonk", "stonk", 9, 71, 22), new Rooms.Secret("1 - Chest", "chest", 10, 70, 20),
				new Rooms.Secret("2 - Stonk", "stonk", 3, 70, 4), new Rooms.Secret("2 - Superboom", "superboom", 5, 70, 5));
		assertEquals(List.of(0, 2), Waypoints.breakSpots(room, java.util.Set.of()));
		assertEquals(List.of(2), Waypoints.breakSpots(room, java.util.Set.of(0)), "a stonk you've gone through drops off");
	}
}

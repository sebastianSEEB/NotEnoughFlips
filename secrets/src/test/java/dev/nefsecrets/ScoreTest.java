package dev.nefsecrets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ScoreTest {
	@Test
	void fullClearIsSPlus() {
		// F7: every room, every secret, nobody died, 5 crypts, in time; the mimic counts once all secrets are found
		int[] s = Score.score(new Score.Run("F7", 30, 100, 100, 0, 0, 5, false, false, true, true, 600));
		assertArrayEquals(new int[]{100, 100, 100, 7, 307}, s);
		assertEquals("S+", Score.grade(s[4]));
	}

	@Test
	void masterModeNeedsEverySecret() {
		// M5 with half the secrets: the secret part is 20 of 40
		int[] s = Score.score(new Score.Run("M5", 25, 100, 50, 0, 0, 5, false, false, true, true, 300));
		assertEquals(80, s[1]);
		assertEquals(285, s[4]);
		assertEquals("S", Score.grade(s[4]));
	}

	@Test
	void deathsAndPuzzlesCostSkill() {
		int[] s = Score.score(new Score.Run("F5", 25, 100, 70, 1, 2, 0, false, false, true, true, 300));
		assertEquals(100 - 10 - 4, s[0]);
	}

	@Test
	void speed() {
		assertEquals(100, Score.speed(479, 480));
		assertEquals(90, Score.speed(576, 480), "20% over");
		assertEquals(95, Score.speed(528, 480), "10% over");
	}

	@Test
	void beforeBloodTheRoomsLeftAreCounted() {
		// 10 of 25 rooms done (40%), blood and boss not yet: two rooms are counted as if done
		int[] s = Score.score(new Score.Run("F7", 10, 40, 30, 0, 0, 0, false, false, false, false, 100));
		assertEquals(20 + (int) (80.0 * 12 / 25), s[0]);
	}

	@Test
	void livid() {
		assertEquals("Hockey Livid", Livid.BY_WOOL.get("red_wool"));
		assertEquals("Frog Livid", Livid.BY_WOOL.get("green_wool"));
	}
}

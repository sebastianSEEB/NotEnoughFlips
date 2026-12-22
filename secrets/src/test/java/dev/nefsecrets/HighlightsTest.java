package dev.nefsecrets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HighlightsTest {
	@Test
	void keys() {
		assertTrue(Highlights.isKey("Wither Key"));
		assertTrue(Highlights.isKey("§cBlood Key"));
		assertFalse(Highlights.isKey("§6✯ §cZombie Commander §a120k§c❤"));
		assertFalse(Highlights.isKey(null));
	}

	@Test
	void milestonesFireOnce() {
		boolean[] said = {false, false};
		assertNull(Score.milestone(250, said));
		assertEquals("S reached! (270)", Score.milestone(272, said));
		assertNull(Score.milestone(275, said));
		assertEquals("S+ reached! (300)", Score.milestone(301, said));
		assertNull(Score.milestone(305, said));
		boolean[] jump = {false, false};
		assertEquals("S+ reached! (300)", Score.milestone(302, jump), "straight to S+ shows only the S+ banner");
		assertNull(Score.milestone(302, jump));
	}

	@Test
	void scoreBoxLines() {
		Score.Run r = new Score.Run("F7", 20, 80, 63.6, 1, 2, 3, false, true, true, false, 751);
		int[] s = Score.score(r);
		var ls = Score.lines(s, r);
		assertEquals(5, ls.size());
		assertTrue(((String) ls.get(0)[0]).startsWith("Score " + s[4]));
		assertTrue(((String) ls.get(2)[0]).contains("secrets 64%/100%"), (String) ls.get(2)[0]);
		assertTrue(((String) ls.get(3)[0]).contains("12:31 / 14:00"), (String) ls.get(3)[0]);
		assertTrue(((String) ls.get(4)[0]).contains("crypts 3/5 · mimic ✖ · prince ✔"), (String) ls.get(4)[0]);
	}
}

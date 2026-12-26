package dev.nefsecrets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class MetalDetectorTest {
	private static double read(double[] p, int[] b) {                  // what the game shows: one decimal
		return Math.round(MetalDetector.dist(p, b) * 10) / 10.0;
	}

	@Test
	void threeReadingsFindTheChest() {
		int[] centre = {512, 120, 480};
		int[] o = {12, -22, 31};
		int[] spot = {centre[0] + o[0], centre[1] + o[1] + 1, centre[2] + o[2]};
		double[] a = {512.3, 100.0, 480.7}, b = {530.5, 99.0, 470.2}, c = {495.1, 101.0, 500.9};
		List<int[]> s = MetalDetector.matching(centre, a, read(a, spot));
		assertTrue(s.size() >= 1);
		s = MetalDetector.narrow(s, b, read(b, spot));
		s = MetalDetector.narrow(s, c, read(c, spot));
		assertEquals(1, s.size());
		assertArrayEquals(spot, s.get(0));
	}

	@Test
	void allChestSpotsAreDistinct() {
		java.util.Set<String> seen = new java.util.HashSet<>();
		for (int[] o : MetalDetector.CHESTS) assertTrue(seen.add(o[0] + "," + o[1] + "," + o[2]));
		assertEquals(42, MetalDetector.CHESTS.length);
	}

	@Test
	void statusLines() {
		assertTrue(MetalDetector.status(true, true, 1).contains("treasure found"));
		assertTrue(MetalDetector.status(true, true, 3).contains("3 possible"));
		assertTrue(MetalDetector.status(false, true, 0).contains("Keepers"));
	}
}

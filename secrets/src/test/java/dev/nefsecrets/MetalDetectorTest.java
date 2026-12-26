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
	void oneBadReadingIsForgiven() {
		int[] centre = {512, 120, 480};
		int[] o = {-20, -22, 0};
		int[] spot = {centre[0] + o[0], centre[1] + o[1] + 1, centre[2] + o[2]};
		double[] a = {500.0, 100.0, 470.0}, b = {520.0, 100.0, 490.0}, c = {505.0, 102.0, 500.0}, d = {490.0, 101.0, 485.0};
		List<int[]> s = new java.util.ArrayList<>(MetalDetector.matching(centre, a, read(a, spot)));
		List<Integer> miss = new java.util.ArrayList<>(java.util.Collections.nCopies(s.size(), 0));
		MetalDetector.narrowForgiving(s, miss, b, read(b, spot) + 3.0);              // a laggy reading
		assertTrue(s.stream().anyMatch(x -> java.util.Arrays.equals(x, spot)), "the right spot survives one bad reading");
		MetalDetector.narrowForgiving(s, miss, c, read(c, spot));
		MetalDetector.narrowForgiving(s, miss, d, read(d, spot));
		List<int[]> best = MetalDetector.best(s, miss);
		assertTrue(best.stream().anyMatch(x -> java.util.Arrays.equals(x, spot)));
	}

	@Test
	void suggestsAStepThatSplitsTheSpots() {
		List<int[]> two = List.of(new int[]{510, 99, 480}, new int[]{490, 99, 480});    // same distance from x=500
		assertTrue(MetalDetector.bestStep(two, new double[]{500, 99, 480}).startsWith("5 blocks "));
		assertEquals(null, MetalDetector.bestStep(List.of(new int[]{1, 2, 3}), new double[]{0, 0, 0}));
	}

	@Test
	void chestBlocks() {
		assertTrue(MetalDetector.isChest("block.minecraft.chest"));
		assertTrue(MetalDetector.isChest("block.minecraft.trapped_chest"));
		assertEquals(false, MetalDetector.isChest("block.minecraft.ender_chest"));
	}

	@Test
	void statusLines() {
		assertTrue(MetalDetector.status(true, true, 1).contains("treasure found"));
		assertTrue(MetalDetector.status(true, true, 3).contains("3 possible"));
		assertTrue(MetalDetector.status(false, true, 0).contains("Keepers"));
		assertTrue(MetalDetector.status(true, true, 3, "5 blocks NE", 0).contains("step 5 blocks NE"));
		assertTrue(MetalDetector.status(true, true, 1, null, 2).contains("2 chests visible"));
	}
}

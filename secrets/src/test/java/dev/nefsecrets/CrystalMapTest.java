package dev.nefsecrets;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CrystalMapTest {
	@Test
	void mapsTheHollowsOntoTheSquare() {
		assertEquals(0, CrystalMap.toMap(202, 90));
		assertEquals(89, CrystalMap.toMap(823, 90));
		assertEquals(0, CrystalMap.toMap(-50, 90), "outside the Hollows sticks to the edge");
		assertEquals(44, CrystalMap.toMap(512, 90));
	}

	@Test
	void corners() {
		org.junit.jupiter.api.Assertions.assertArrayEquals(new int[]{960 - 96, 540 - 160}, CrystalMap.origin("br", 960, 540));
		org.junit.jupiter.api.Assertions.assertArrayEquals(new int[]{6, 8}, CrystalMap.origin("tl", 960, 540));
	}

	@Test
	void zones() {
		assertEquals("Jungle", CrystalMap.zone(300, 120, 300));
		assertEquals("Mithril Deposits", CrystalMap.zone(700, 120, 300));
		assertEquals("Goblin Holdout", CrystalMap.zone(300, 120, 700));
		assertEquals("Precursor Remnants", CrystalMap.zone(700, 120, 700));
		assertEquals("Crystal Nucleus", CrystalMap.zone(510, 120, 520));
		assertEquals("Magma Fields", CrystalMap.zone(510, 40, 520));
	}
}

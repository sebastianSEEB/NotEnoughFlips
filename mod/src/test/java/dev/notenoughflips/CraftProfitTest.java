package dev.notenoughflips;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** Crafting then selling on the AH is booked as revenue − cost of goods = profit. */
class CraftProfitTest {
	private static final Crafts.Recipe BOOTS = new Crafts.Recipe("SPEED_WITHER_BOOTS", 1,
			List.of(new Crafts.Ing("GIANT_FRAGMENT_LASER", 8), new Crafts.Ing("WITHER_BOOTS", 1)), null, false);

	@Test
	void craftedItemSoldOnTheAhIsAFlipAtItsCostOfGoods() {
		List<ProfitLog.Trade> t = List.of(
				new ProfitLog.Trade(1000, "BUY", "BZ", "Bigfoot's Bola", 8, 800_000),         // 100k each
				new ProfitLog.Trade(1100, "BUY", "AH", "Wither Boots", 1, 2_000_000),
				new ProfitLog.Trade(2000, "USE", "CRAFT", "Bigfoot's Bola", 8, 800_000),
				new ProfitLog.Trade(2000, "USE", "CRAFT", "Wither Boots", 1, 2_000_000),
				new ProfitLog.Trade(2000, "CRAFT", "CRAFT", "Speed Wither Boots", 1, 2_800_000),
				new ProfitLog.Trade(3000, "SELL", "AH", "Speed Wither Boots", 1, 3_600_000));
		ProfitLog.Summary s = ProfitLog.summarize(t, 0);
		assertEquals(1, s.flips(), "ingredients used up are not sales");
		assertEquals(0, s.unmatchedSales());
		ProfitLog.Flip f = s.recent().get(0);
		assertTrue(f.crafted());
		assertEquals(2_800_000, f.cost(), 1e-6, "COGS");
		assertEquals(3_600_000, f.got(), 1e-6, "revenue (after AH fees)");
		assertEquals(800_000, f.profit(), 1e-6);
	}

	@Test
	void costOfTakesTheOldestBuysFirst() {
		List<ProfitLog.Lot> open = List.of(
				new ProfitLog.Lot(2000, "Enchanted Sugar", "BZ", 300, 1200),
				new ProfitLog.Lot(1000, "Enchanted Sugar", "BZ", 200, 1000),
				new ProfitLog.Lot(1500, "Cane Knot", "BZ", 5, 99));
		double[] c = ProfitLog.costOf(open, "enchanted sugar", 512);
		assertEquals(500, c[0], 1e-9, "only 500 were bought");
		assertEquals(200 * 1000 + 300 * 1200, c[1], 1e-9);
		c = ProfitLog.costOf(open, "Enchanted Sugar", 250);
		assertEquals(200 * 1000 + 50 * 1200, c[1], 1e-9);
	}

	@Test
	void detectsWhatWasCraftedFromTheInventoryChange() {
		Map<String, List<Crafts.Recipe>> recipes = Map.of("SPEED_WITHER_BOOTS", List.of(BOOTS));
		Map<String, Long> before = Map.of("GIANT_FRAGMENT_LASER", 16L, "WITHER_BOOTS", 2L, "ENDER_PEARL", 3L);
		Map<String, Long> after = Map.of("GIANT_FRAGMENT_LASER", 0L, "SPEED_WITHER_BOOTS", 2L, "ENDER_PEARL", 5L);
		List<CraftLog.Made> m = CraftLog.detect(before, after, recipes);
		assertEquals(1, m.size(), "picked-up pearls have no recipe here");
		assertEquals("SPEED_WITHER_BOOTS", m.get(0).id());
		assertEquals(2, m.get(0).items(), 1e-9);
	}

	@Test
	void craftMenus() {
		assertTrue(CraftLog.craftMenu("Craft Item"));
		assertTrue(CraftLog.craftMenu("§aSpeed Wither Boots Recipe"));
		assertTrue(!CraftLog.craftMenu("Auctions Browser"));
	}
}

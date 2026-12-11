package dev.notenoughflips;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

/** Accessory planner: missing families, next upgrades, cheapest first. */
class AccessoriesTest {
	private static final Map<String, Accessories.Acc> ALL = Map.of(
			"SPEED_TALISMAN", new Accessories.Acc("SPEED_TALISMAN", "Speed Talisman", "COMMON", 3, "SPEED_ARTIFACT", 0),
			"SPEED_RING", new Accessories.Acc("SPEED_RING", "Speed Ring", "UNCOMMON", 5, "SPEED_ARTIFACT", 1),
			"SPEED_ARTIFACT", new Accessories.Acc("SPEED_ARTIFACT", "Speed Artifact", "RARE", 8, "SPEED_ARTIFACT", 2),
			"BAT_TALISMAN", new Accessories.Acc("BAT_TALISMAN", "Bat Talisman", "RARE", 8, "BAT_ARTIFACT", 0),
			"BAT_RING", new Accessories.Acc("BAT_RING", "Bat Ring", "EPIC", 12, "BAT_ARTIFACT", 1),
			"BAT_ARTIFACT", new Accessories.Acc("BAT_ARTIFACT", "Bat Artifact", "LEGENDARY", 16, "BAT_ARTIFACT", 2),
			"HEGEMONY_ARTIFACT", new Accessories.Acc("HEGEMONY_ARTIFACT", "Hegemony Artifact", "LEGENDARY", 16, "HEGEMONY_ARTIFACT", 0),
			"SECRET", new Accessories.Acc("SECRET", "Unsold", "EPIC", 12, "SECRET", 0));
	private static final Map<String, List<String>> FAMS = Map.of(
			"SPEED_ARTIFACT", List.of("SPEED_TALISMAN", "SPEED_RING", "SPEED_ARTIFACT"),
			"BAT_ARTIFACT", List.of("BAT_TALISMAN", "BAT_RING", "BAT_ARTIFACT"),
			"HEGEMONY_ARTIFACT", List.of("HEGEMONY_ARTIFACT"), "SECRET", List.of("SECRET"));
	private static final Map<String, Double> PRICE = Map.of("SPEED_TALISMAN", 2_000.0, "SPEED_RING", 30_000.0, "SPEED_ARTIFACT", 400_000.0,
			"BAT_TALISMAN", 90_000.0, "BAT_RING", 600_000.0, "BAT_ARTIFACT", 3_000_000.0, "HEGEMONY_ARTIFACT", 670_000_000.0);

	@Test
	void missingAndUpgradesCheapestFirst() {
		Accessories.Plan p = Accessories.plan(ALL, FAMS, Set.of("SPEED_RING", "COBBLESTONE"), id -> PRICE.getOrDefault(id, 0.0));
		assertEquals(1, p.owned());
		assertEquals(5, p.mp());
		assertEquals(8 + 16 + 16 + 12, p.maxMp());
		assertEquals(1, p.unpriced(), "the unsold one");
		List<Accessories.Pick> k = p.picks();
		assertEquals(List.of("BAT_TALISMAN", "SPEED_ARTIFACT", "HEGEMONY_ARTIFACT"), k.stream().map(Accessories.Pick::id).toList());
		Accessories.Pick up = k.get(1);
		assertTrue(up.upgrade());
		assertEquals(3, up.mpGain(), "Rare 8 replaces Uncommon 5");
		assertEquals("Speed Ring", up.fromName());
		assertFalse(k.get(0).upgrade());
		assertEquals(90_000.0 / 8, k.get(0).perMp(), 1e-9);
	}

	@Test
	void topTierOwnedMeansNothingToBuy() {
		Accessories.Plan p = Accessories.plan(ALL, FAMS, Set.of("BAT_ARTIFACT", "SPEED_ARTIFACT", "HEGEMONY_ARTIFACT", "SECRET"), id -> PRICE.getOrDefault(id, 0.0));
		assertEquals(0, p.picks().size());
		assertEquals(4, p.owned());
		assertEquals(8 + 16 + 16 + 12, p.mp());
	}

	@Test
	void bagPageFromTitle() {
		assertEquals(3, Accessories.page("Accessory Bag (3/5)"));
		assertEquals(1, Accessories.page("Accessory Bag"));
		assertEquals("Bigfoot's Bola", Accessories.search("§6Bigfoot's Bola✦"));
	}

	@Test
	void bagSlotOwnedOrMissing() {
		assertFalse(Accessories.missing("item.minecraft.player_head", List.of("Accessory Power: 8", "Right-click to view recipes!", "RARE ACCESSORY")));
		assertTrue(Accessories.missing("item.minecraft.gray_dye", List.of("Speed Ring")));
		assertTrue(Accessories.missing("item.minecraft.player_head", List.of("You don't have this Accessory!", "Click to view obtainment")));
		assertTrue(Accessories.missing("block.minecraft.gray_stained_glass_pane", List.of()));
		assertEquals("Speed Ring", Accessories.stripName("Speed Ring ✦"));
	}

	@Test
	void boughtItemFromChat() {
		assertEquals("Haste Talisman", Accessories.boughtItem("You claimed Haste Talisman from [VIP+] iblameuiop's auction!"));
		assertEquals("Haste Talisman", Accessories.boughtItem("You purchased Haste Talisman for 85,000 coins!"));
		assertEquals(null, Accessories.boughtItem("You already have this accessory or a higher tier in your Accessory Bag!"));
	}

	@Test
	void theBagDecidesWhatIsMissing() {
		// NEF's data has Haste Talisman as its own family, but the bag shows the Haste slot filled by the Ring
		Map<String, Accessories.Acc> all = new java.util.HashMap<>(ALL);
		all.put("HASTE_TALISMAN", new Accessories.Acc("HASTE_TALISMAN", "Haste Talisman", "COMMON", 3, "HASTE_TALISMAN", 0));
		all.put("HASTE_RING", new Accessories.Acc("HASTE_RING", "Haste Ring", "UNCOMMON", 5, "HASTE_RING", 0));
		Map<String, List<String>> fams = new java.util.HashMap<>(FAMS);
		fams.put("HASTE_TALISMAN", List.of("HASTE_TALISMAN"));
		fams.put("HASTE_RING", List.of("HASTE_RING"));
		Map<String, Double> price = new java.util.HashMap<>(PRICE);
		price.put("HASTE_TALISMAN", 85_000.0);
		java.util.function.ToDoubleFunction<String> pf = id -> price.getOrDefault(id, 0.0);
		Set<String> owned = Set.of("HASTE_RING", "SPEED_RING");
		List<String> without = Accessories.plan(all, fams, owned, null, pf).picks().stream().map(Accessories.Pick::id).toList();
		assertTrue(without.contains("HASTE_TALISMAN"), "old behaviour: the data alone gets it wrong");
		List<String> with = Accessories.plan(all, fams, owned, Set.of("BAT_TALISMAN", "HEGEMONY_ARTIFACT"), pf).picks().stream().map(Accessories.Pick::id).toList();
		assertFalse(with.contains("HASTE_TALISMAN"), "the bag shows the Haste slot as yours");
		assertEquals(List.of("BAT_TALISMAN", "SPEED_ARTIFACT", "HEGEMONY_ARTIFACT"), with, "missing from the bag + upgrades of what you have");
	}
}

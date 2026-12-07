package dev.notenoughflips;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** The "Worth it?" desk tab: verdict, hold time and exit from the bazaar signals and last week's backtest. */
class WorthTest {
	private static JsonObject j(String s) {
		return JsonParser.parseString(s).getAsJsonObject();
	}

	private static final String SIGNALS = """
			{"signals":[
			 {"type":"cheap","id":"ENCHANTED_GOLD","name":"Enchanted Gold","action":"buy","price":500,"target":540,"edge":0.066,"conf":"high","z":-3,"units_h":900,"title":"t","text":"x","why":[]},
			 {"type":"pair","id":"ENCHANTED_IRON","name":"Enchanted Iron","action":"prefer","price":300,"target":309,"edge":0.017,"conf":"low","z":-2.4,"units_h":500,"title":"t","text":"x","why":[],"other":"ENCHANTED_COAL","rho":0.81,"hold_h":18},
			 {"type":"rich","id":"WHEAT","name":"Wheat","action":"watch","price":7,"target":6,"edge":0.12,"conf":"medium","z":3,"units_h":9000,"title":"t","text":"x","why":[]},
			 {"type":"craft","id":"X","name":"X","action":"craft","price":1,"target":2,"edge":0.5,"conf":"high","z":0,"units_h":1,"title":"t","text":"x","why":[]}
			]}""";

	private static final String BACKTEST = """
			{"groups":[
			 {"action":"buy","type":"cheap","conf":"high","horizon":"6h","n":20,"hit_rate":0.1,"avg_ret":-0.01,"median_ret":-0.008,"win_rate":0.30},
			 {"action":"buy","type":"cheap","conf":"high","horizon":"24h","n":20,"hit_rate":0.4,"avg_ret":0.02,"median_ret":0.018,"win_rate":0.62},
			 {"action":"buy","type":"cheap","conf":"high","horizon":"48h","n":18,"hit_rate":0.5,"avg_ret":0.01,"median_ret":0.011,"win_rate":0.58},
			 {"action":"buy","type":"pair","conf":"low","horizon":"24h","n":30,"hit_rate":0.1,"avg_ret":-0.01,"median_ret":-0.006,"win_rate":0.40},
			 {"action":"buy","type":"pair","conf":"low","horizon":"48h","n":30,"hit_rate":0.1,"avg_ret":-0.01,"median_ret":-0.004,"win_rate":0.42},
			 {"action":"sell","type":"rich","conf":"medium","horizon":"24h","n":12,"hit_rate":0.2,"avg_ret":-0.02,"median_ret":-0.025,"win_rate":0.3},
			 {"action":"sell","type":"rich","conf":"medium","horizon":"48h","n":12,"hit_rate":0.2,"avg_ret":-0.01,"median_ret":-0.012,"win_rate":0.4}
			]}""";

	@Test
	void holdTimeIsTheBacktestHorizonThatPaidBest() {
		List<Worth.Plan> ps = Worth.build(j(SIGNALS), j(BACKTEST));
		assertEquals(3, ps.size(), "craft signals are not hold trades");
		Worth.Plan gold = ps.get(0);
		assertEquals("ENCHANTED_GOLD", gold.id(), "worth-it rows first");
		assertEquals(Worth.Verdict.BUY, gold.verdict());
		assertEquals(24, gold.holdH());
		assertEquals(36, gold.maxHoldH());
		assertEquals(0.018, gold.typical(), 1e-9);
		assertEquals(540, gold.sellAt(), 1e-9);
		assertTrue(gold.stop() < 500 && gold.stop() > 450, "stop under the entry");
		assertTrue(gold.exit().contains("24h") && gold.exit().contains("36h"), gold.exit());
	}

	@Test
	void pairThatLostMoneyLastWeekIsASkip() {
		Worth.Plan iron = Worth.build(j(SIGNALS), j(BACKTEST)).stream().filter(p -> p.id().equals("ENCHANTED_IRON")).findFirst().orElseThrow();
		assertEquals(Worth.Verdict.SKIP, iron.verdict());
		assertTrue(iron.why().contains("ρ 0.81"), iron.why());
	}

	@Test
	void jumpSaysDontBuyAndHowLongAHolderShouldWait() {
		Worth.Plan wheat = Worth.build(j(SIGNALS), j(BACKTEST)).stream().filter(p -> p.id().equals("WHEAT")).findFirst().orElseThrow();
		assertEquals(Worth.Verdict.HOLD, wheat.verdict());
		assertEquals(24, wheat.holdH(), "the price was highest 24 h later");
		assertEquals("24h", Worth.holdText(wheat));
	}

	@Test
	void withoutABacktestTheCorrelationHoldTimeIsUsed() {
		List<Worth.Plan> ps = Worth.build(j(SIGNALS), null);
		Worth.Plan iron = ps.stream().filter(p -> p.id().equals("ENCHANTED_IRON")).findFirst().orElseThrow();
		assertEquals(18, iron.holdH(), "2 × the pair's half-life");
		assertNull(iron.typical());
		Worth.Plan gold = ps.stream().filter(p -> p.id().equals("ENCHANTED_GOLD")).findFirst().orElseThrow();
		assertEquals(Worth.Verdict.BUY, gold.verdict(), "high confidence without a backtest");
		assertEquals(36, gold.holdH());
	}

	@Test
	void rareConfidencePoolsTheTypesTrades() {
		JsonObject bt = j("""
				{"groups":[
				 {"action":"buy","type":"follow","conf":"medium","horizon":"6h","n":5,"median_ret":0.02,"win_rate":0.7},
				 {"action":"buy","type":"follow","conf":"low","horizon":"6h","n":5,"median_ret":0.0,"win_rate":0.5}]}""");
		List<Worth.Stat> st = Worth.stats(bt, "buy", "follow", "medium");
		assertEquals(1, st.size());
		assertEquals(10, st.get(0).n());
		assertEquals(0.01, st.get(0).median(), 1e-9);
	}

	private static final String ML = """
			{"tax":0.0125,
			 "horizons":{"24h":{"use":true,"min_pred":0.01,"min_prob":0.6,"model":{"n":50,"win":0.62},"baseline":{"n":900,"win":0.2}},
			             "48h":{"use":false,"min_pred":0.01,"min_prob":0.6}},
			 "items":{"ENCHANTED_GOLD":{"buy":510,"sell":500,"h":{"24h":[-0.02,0.3],"48h":[0.01,0.5]}},
			          "HARD_STONE":{"buy":3.2,"sell":3.0,"best":"24h","h":{"24h":[0.02,0.7]}},
			          "WHEAT":{"buy":7,"sell":6.5,"h":{"24h":[-0.05,0.1]}}}}""";

	@Test
	void mlOverrulesARuleBuyWhenItPassedItsTest() {
		Worth.Plan gold = Worth.build(j(SIGNALS), j(BACKTEST), j(ML)).stream().filter(p -> p.id().equals("ENCHANTED_GOLD")).findFirst().orElseThrow();
		assertEquals(Worth.Verdict.SKIP, gold.verdict(), "30% chance at 24h");
		assertTrue(gold.why().startsWith("The ML model disagrees"), gold.why());
		assertEquals(0.3, gold.ml().prob(), 1e-9);
	}

	@Test
	void mlOnlyPickBecomesItsOwnRow() {
		List<Worth.Plan> ps = Worth.build(j(SIGNALS), j(BACKTEST), j(ML));
		Worth.Plan hs = ps.stream().filter(p -> p.id().equals("HARD_STONE")).findFirst().orElseThrow();
		assertEquals("ml", hs.type());
		assertEquals(Worth.Verdict.BUY, hs.verdict());
		assertEquals(24, hs.holdH());
		assertEquals(3.1, hs.buyAt(), 1e-9);
		assertTrue(hs.sellAt() > hs.buyAt());
		assertEquals("Hard Stone", hs.name());
		assertEquals("HARD_STONE", ps.get(0).id(), "the model's pick sorts first: rule BUY turned SKIP");
	}

	@Test
	void unusedHorizonIsOnlyInformation() {
		JsonObject ml = j(ML.replace("\"24h\":{\"use\":true", "\"24h\":{\"use\":false"));
		Worth.Plan gold = Worth.build(j(SIGNALS), j(BACKTEST), ml).stream().filter(p -> p.id().equals("ENCHANTED_GOLD")).findFirst().orElseThrow();
		assertEquals(Worth.Verdict.BUY, gold.verdict());
		assertTrue(!gold.ml().used());
		assertTrue(Worth.build(j(SIGNALS), j(BACKTEST), ml).stream().noneMatch(p -> p.id().equals("HARD_STONE")));
	}
}

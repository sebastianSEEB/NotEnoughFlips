package dev.notenoughflips;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonParser;

/** Local AI features: item matching, reading the model's answers, priced-in hints, the coach's numbers. */
class LocalAiTest {
	private static final Map<String, String> NAMES = Map.of("wolf tooth", "WOLF_TOOTH", "enchanted sponge", "ENCHANTED_SPONGE",
			"golden tooth", "GOLDEN_TOOTH", "sponge", "SPONGE", "helixis", "HELIXIS", "enchanted wet sponge", "ENCHANTED_WET_SPONGE",
			"bigfoot's bola", "GIANT_FRAGMENT_LASER", "magma cream", "MAGMA_CREAM", "wheat", "WHEAT");

	@Test
	void namesFromPatchNotesBecomeIds() {
		assertEquals("WOLF_TOOTH", ItemMatch.resolve("Wolf Teeth", NAMES));
		assertEquals("ENCHANTED_SPONGE", ItemMatch.resolve("Enchanted Sponges", NAMES));
		assertEquals("GIANT_FRAGMENT_LASER", ItemMatch.resolve("Bigfoot’s Bola", NAMES));
		assertEquals("ENCHANTMENT_GROWTH_7", ItemMatch.resolve("Growth VII", NAMES, Set.of("ENCHANTMENT_GROWTH_7")));
		assertEquals("ENCHANTMENT_BIG_BRAIN_3", ItemMatch.resolve("Big Brain 3", NAMES, Set.of("ENCHANTMENT_BIG_BRAIN_3")));
		assertNull(ItemMatch.resolve("Growth VII", NAMES), "a book nobody sells isn't guessed");
		assertNull(ItemMatch.resolve("Poochtergeist", NAMES));
		assertEquals("ENCHANTED_WET_SPONGE", ItemMatch.resolve("Enchanted Wet Sponge", NAMES));
	}

	@Test
	void itemsInAQuestion() {
		assertEquals(List.of("GOLDEN_TOOTH", "ENCHANTED_SPONGE"),
				ItemMatch.find("should I hold my golden teeth or buy more enchanted sponge?", NAMES, 6));
		assertEquals(List.of("ENCHANTED_WET_SPONGE"), ItemMatch.find("is enchanted wet sponge worth it", NAMES, 6), "longest name wins");
		assertEquals(List.of(), ItemMatch.find("what is the best flip now", NAMES, 6));
		assertEquals(List.of("WHEAT"), ItemMatch.find("wheat minion from 1 to 10", NAMES, 6));
	}

	@Test
	void readsTheModelsChangesAndMergesDuplicates() {
		String json = """
				{"changes":[
				 {"item":"Enchanted Sponge","kind":"recipe","effect":"supply_down","detail":"Now 160 Sponge (was 40)"},
				 {"item":"Sponge","kind":"recipe","effect":"demand_up","detail":"Enchanted Sponge needs 160"},
				 {"item":"enchanted sponge","kind":"other","effect":"unclear","detail":"dup"},
				 {"item":"","kind":"other","effect":"unclear","detail":"blank"},
				 {"nope":1}]}""";
		List<PatchNotes.Change> cs = PatchNotes.merge(PatchNotes.parse(json));
		assertEquals(2, cs.size());
		assertEquals("supply_down", cs.get(0).effect);
		assertEquals(0, PatchNotes.parse("not json at all").size());
		assertEquals(List.of("a", "b"), PatchNotes.strings("{\"tips\":[\"a\",\" b \",\"\"]}", "tips", 5));
	}

	@Test
	void pricedInOrNot() {
		assertEquals("not priced in yet", PatchNotes.hint("demand_up", 0.02));
		assertEquals("already up +40%", PatchNotes.hint("supply_down", 0.40));
		assertEquals("may still fall", PatchNotes.hint("supply_up", -0.01));
		assertEquals("already down -52%", PatchNotes.hint("supply_up", -0.52));
		assertEquals("should rise", PatchNotes.hint("demand_up", Double.NaN));
		assertEquals("", PatchNotes.hint("unclear", 0.3));
		assertEquals(-0.5, PatchNotes.move(2000, 1000), 1e-9);
	}

	@Test
	void priceAtReleaseFromTheWeekHistory() {
		List<double[]> wk = List.of(new double[]{1000, 10, 8}, new double[]{2000, 20, 18}, new double[]{3000, 30, 28});
		assertEquals(19, PatchNotes.at(wk, 2500), 1e-9);
		assertTrue(Double.isNaN(PatchNotes.at(wk, 500)), "older than the history");
	}

	@Test
	void longNotesAreSplitAtLines() {
		String text = "a".repeat(50) + "\n" + "b".repeat(50) + "\n" + "c".repeat(50) + "\n";
		List<String> ch = PatchNotes.chunks(text, 110, 8);
		assertEquals(2, ch.size());
		assertTrue(ch.get(0).contains("b") && !ch.get(0).contains("c"));
		assertEquals(1, PatchNotes.chunks(text, 110, 1).size(), "capped");
	}

	@Test
	void picksAnInstalledModel() {
		assertEquals("qwen2.5:7b", Ollama.pick("", List.of("llama3.2:3b", "qwen2.5:7b", "nomic-embed-text")));
		assertEquals("llama3.2:3b", Ollama.pick("llama3.2:3b", List.of("llama3.2:3b", "qwen2.5:7b")));
		assertEquals("phi4:latest", Ollama.pick("phi4", List.of("phi4:latest")));
		assertEquals("my-model", Ollama.pick("", List.of("nomic-embed-text", "my-model")));
		assertNull(Ollama.pick("", List.of()));
		assertEquals(List.of("a", "b"), Ollama.models(JsonParser.parseString("{\"models\":[{\"name\":\"a\"},{\"name\":\"b\"}]}").getAsJsonObject()));
		assertEquals("{\"x\":1}", Ollama.clean("<think>hmm</think>\n```json\n{\"x\":1}\n```"));
	}

	@Test
	void answersBecomeChatLines() {
		List<String> l = AskNef.lines("**Hold** them.\n\n- Golden Tooth: " + "word ".repeat(60), 100);
		assertEquals("Hold them.", l.get(0));
		assertTrue(l.size() >= 4 && l.stream().allMatch(s -> s.length() <= 100));
	}

	@Test
	void coachNumbers() {
		long h = 3_600_000L, now = 100 * 24 * h;
		List<ProfitLog.Flip> fl = List.of(
				new ProfitLog.Flip(now - 2 * h, "Golden Tooth", 10, 1_650_000, 1_900_000, "BZ", now - 3 * h, false),
				new ProfitLog.Flip(now - 5 * h, "Golden Tooth", 10, 1_650_000, 1_800_000, "BZ", now - 30 * h, false),
				new ProfitLog.Flip(now - 6 * h, "Hyperion", 1, 900_000_000, 880_000_000, "AH", now - 80 * h, false),
				new ProfitLog.Flip(now - 7 * h, "Shaman Sword", 1, 100_000, 1_300_000, "AH", now - 9 * h, true),
				new ProfitLog.Flip(now - 40 * 24 * h, "Old", 1, 1, 2, "AH", now - 41 * 24 * h, false));
		List<ProfitLog.Lot> open = List.of(new ProfitLog.Lot(now - 5 * 24 * h, "Enchanted Sponge", "BZ", 240, 20_000));
		Coach.Stats s = Coach.stats(fl, open, now, 7);
		assertEquals(4, s.flips(), "older than the window is left out");
		assertEquals(0.75, s.win(), 1e-9);
		assertEquals("Shaman Sword", s.best().get(0).name());
		assertEquals("Hyperion", s.worst().get(0).name());
		assertEquals(1, s.stale().size());
		List<String> lines = Coach.lines(s, now);
		assertTrue(lines.get(0).startsWith("Last 7 days: 4 flips, -18.4M"), lines.get(0));
		assertTrue(lines.stream().anyMatch(x -> x.startsWith("Market Crafted then sold: 1 flips")), lines.toString());
		assertTrue(lines.stream().anyMatch(x -> x.startsWith("Held over 2 days: 1 flips")), lines.toString());
	}
}

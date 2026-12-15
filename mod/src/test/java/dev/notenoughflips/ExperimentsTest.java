package dev.notenoughflips;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

class ExperimentsTest {
	@Test
	void titles() {
		assertEquals(Experiments.Game.CHRONO, Experiments.game("Chronomatron (High)"));
		assertEquals(Experiments.Game.ULTRA, Experiments.game("Ultrasequencer (Transcendent)"));
		assertEquals(Experiments.Game.SUPER, Experiments.game("Superpairs (Metaphysical)"));
		assertEquals(Experiments.Game.NONE, Experiments.game("Experimentation Table"));
	}

	@Test
	void chronomatronFollowsTheFlashes() {
		Experiments.Chrono c = new Experiments.Chrono();
		// round 3: red, red again, then blue; frames repeat while a colour stays lit
		c.watch("red"); c.watch("red"); c.watch(null); c.watch("red"); c.watch(null); c.watch("blue"); c.watch(null);
		c.yourTurn();
		assertEquals(java.util.List.of("red", "red", "blue"), c.seq, "the same colour twice is two steps");
		assertEquals("red", c.next());
		c.clicked("red");
		assertEquals("red", c.next(), "second red");
		c.clicked("red");
		assertEquals("blue", c.next());
		c.clicked("green");
		assertEquals("blue", c.next(), "a wrong colour doesn't move on");
		c.clicked("blue");
		// round 4 replays from step 1 and adds one
		for (String col : new String[]{"red", "red", "blue", "lime"}) { c.watch(col); c.watch(null); }
		c.yourTurn();
		assertEquals(java.util.List.of("red", "red", "blue", "lime"), c.seq);
		assertEquals(0, c.done, "a new round starts at step 1");
	}

	@Test
	void chronomatronReplayFixesAMisreadStep() {
		Experiments.Chrono c = new Experiments.Chrono();
		for (String col : new String[]{"red", "pink"}) { c.watch(col); c.watch(null); }    // "pink" was a misread
		c.yourTurn();
		for (String col : new String[]{"red", "blue", "lime"}) { c.watch(col); c.watch(null); }
		c.yourTurn();
		assertEquals(java.util.List.of("red", "blue", "lime"), c.seq);
	}

	@Test
	void chronomatronColours() {
		assertEquals("red", Experiments.colour("minecraft:red_terracotta"));
		assertEquals("light_blue", Experiments.colour("minecraft:light_blue_stained_glass"));
		assertEquals("lime", Experiments.colour("minecraft:lime_stained_glass_pane"));
		assertEquals(null, Experiments.colour("minecraft:clock"));
		assertEquals(null, Experiments.litNow(Set.of(), "red"));
		assertEquals("blue", Experiments.litNow(Set.of("red", "blue"), "red"), "mid-change: the new colour wins");
		assertEquals("red", Experiments.litNow(Set.of("red"), "red"));
	}

	@Test
	void chronomatronTabListsStepsPerColour() {
		Experiments.Chrono c = new Experiments.Chrono();
		for (String s : java.util.List.of("red", "blue", "red", "green", "red")) { c.watch(s); c.watch(null); }
		var tab = c.tab();
		assertEquals(java.util.List.of(1, 3, 5), tab.get("red"));
		assertEquals(java.util.List.of(2), tab.get("blue"));
		assertEquals(java.util.List.of(4), tab.get("green"));
		assertEquals(java.util.List.of("red", "blue", "green"), new java.util.ArrayList<>(tab.keySet()), "colours in first-played order");
	}

	@Test
	void ultrasequencerKeepsTheNumbers() {
		Experiments.Ultra u = new Experiments.Ultra();
		u.watch(Map.of(11, 2, 14, 1, 30, 3));
		u.watch(Map.of());                     // hidden again before your turn
		u.yourTurn();
		assertEquals(14, u.next(0));
		assertEquals(11, u.next(1));
		u.clicked(14);
		assertEquals(11, u.next(0));
		assertEquals(3, u.number.get(30).intValue());
	}

	@Test
	void superpairsMatchesWhatYouveSeen() {
		Experiments.Pairs p = new Experiments.Pairs();
		p.reveal(10, "book|Protection V", false);
		p.reveal(13, "exp|Bottle", false);
		p.reveal(25, "book|Protection V", false);
		p.reveal(30, "pow|Instant Find", true);
		Map<Integer, Integer> pr = p.pairs();
		assertEquals(1, pr.get(10).intValue());
		assertEquals(1, pr.get(25).intValue());
		assertTrue(!pr.containsKey(13) && !pr.containsKey(30), "single tiles and powerups aren't pairs");
	}
}

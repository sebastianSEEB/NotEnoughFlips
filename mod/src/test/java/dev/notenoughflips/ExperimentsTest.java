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
		Set<Integer> red = Set.of(10, 19), blue = Set.of(12, 21);
		// round 2: red, red again, then blue; frames repeat while a colour stays lit
		c.watch(red); c.watch(red); c.watch(Set.of()); c.watch(red); c.watch(Set.of()); c.watch(blue); c.watch(Set.of());
		c.yourTurn();
		assertEquals(3, c.seq.size(), "the same colour twice is two steps");
		assertEquals(red, c.next(0));
		c.clicked(19);
		assertEquals(red, c.next(0), "second red");
		c.clicked(10);
		assertEquals(blue, c.next(0));
		c.clicked(30);
		assertEquals(blue, c.next(0), "a wrong square doesn't move on");
		// next round replays from scratch
		c.watch(blue);
		assertEquals(1, c.seq.size());
		assertEquals(0, c.done);
	}

	@Test
	void chronomatronTabListsStepsPerColour() {
		Experiments.Chrono c = new Experiments.Chrono();
		Set<Integer> red = Set.of(10, 19), blue = Set.of(12, 21), green = Set.of(14, 23);
		for (Set<Integer> s : java.util.List.of(red, blue, red, green, red)) { c.watch(s); c.watch(Set.of()); }
		var tab = c.tab();
		assertEquals(java.util.List.of(1, 3, 5), tab.get(red));
		assertEquals(java.util.List.of(2), tab.get(blue));
		assertEquals(java.util.List.of(4), tab.get(green));
		assertEquals(java.util.List.of(red, blue, green), new java.util.ArrayList<>(tab.keySet()), "strings in first-played order");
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

package dev.nefsecrets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class PuzzlesTest {
	@Test
	void threeWeirdos() {
		assertEquals("Baxter", Puzzles.truthful("[NPC] Baxter: My chest has the reward and I'm telling the truth!"));
		assertEquals("Ardis", Puzzles.truthful("§e[NPC] §cArdis§f: The reward isn't in any of our chests."));
		assertEquals("Hope", Puzzles.truthful("[NPC] Hope: Both of them are telling the truth. Also, Ardis has the reward in their chest!"));
		assertNull(Puzzles.truthful("[NPC] Baxter: The reward is in my chest!"), "a lie");
		assertNull(Puzzles.truthful("[NPC] Baxter: One of us is telling the truth!"));
	}

	@Test
	void teleportMaze() {
		// a room at (0, 0): start (15, 12) and end (15, 14) sit by the middle, four maze pads around
		List<int[]> pads = new ArrayList<>(List.of(new int[]{15, 69, 12}, new int[]{15, 69, 14}, new int[]{4, 69, 6},
				new int[]{26, 69, 6}, new int[]{4, 69, 28}, new int[]{26, 69, 28}));
		Set<Long> used = new HashSet<>();
		assertNull(Puzzles.exitPad(pads, used, 15.5, 15.5));
		used.add(Puzzles.key(pads.get(2)));
		used.add(Puzzles.key(pads.get(3)));
		assertNull(Puzzles.exitPad(pads, used, 15.5, 15.5), "two still unknown");
		used.add(Puzzles.key(pads.get(4)));
		assertEquals(26, Puzzles.exitPad(pads, used, 15.5, 15.5)[0], "the last unused pad");
		assertEquals(4, Puzzles.padAt(pads, 4.6, 6.4)[0]);
		assertNull(Puzzles.padAt(pads, 9.0, 9.0), "not on a pad");
	}

	@Test
	void blazeHealth() {
		assertEquals(3000, Puzzles.blazeHealth("§c[Lv15] Blaze §a1,234§f/§a3,000§c❤"));
		assertEquals(-1, Puzzles.blazeHealth("Zombie 100/100❤"));
	}
}

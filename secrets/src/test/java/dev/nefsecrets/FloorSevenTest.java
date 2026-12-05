package dev.nefsecrets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class FloorSevenTest {
	private static Terminals.Item it(int slot, String id, String name, int count, boolean foil) {
		return new Terminals.Item(slot, "minecraft:" + id, name, count, foil);
	}

	private static Map<Integer, String> bySlot(List<Terminals.Mark> marks) {
		Map<Integer, String> m = new HashMap<>();
		for (Terminals.Mark k : marks) m.put(k.slot(), k.label() == null ? "" : k.label());
		return m;
	}

	@Test
	void terminals() {
		assertNull(Terminals.solve("Large Chest", List.of()), "not a terminal");

		List<Terminals.Item> panes = List.of(it(10, "red_stained_glass_pane", "", 1, false), it(11, "lime_stained_glass_pane", "", 1, false));
		assertEquals(Map.of(10, ""), bySlot(Terminals.solve("Correct all the panes!", panes)));

		List<Terminals.Item> order = List.of(it(10, "lime_stained_glass_pane", "", 1, false), it(11, "red_stained_glass_pane", "", 4, false),
				it(12, "red_stained_glass_pane", "", 2, false), it(13, "red_stained_glass_pane", "", 3, false),
				it(14, "red_stained_glass_pane", "", 5, false));
		assertEquals(Map.of(12, "1", 13, "2", 11, "3"), bySlot(Terminals.solve("Click in order!", order)));

		List<Terminals.Item> colours = List.of(it(10, "blue_wool", "Blue Wool", 1, false), it(11, "light_blue_dye", "Light Blue Dye", 1, false),
				it(12, "lapis_lazuli", "Lapis Lazuli", 1, false), it(13, "blue_stained_glass", "Blue Glass", 1, true));
		assertEquals(Map.of(10, "", 12, ""), bySlot(Terminals.solve("Select all the BLUE items!", colours)), "light blue isn't blue; shiny = done");
		assertEquals(Map.of(11, ""), bySlot(Terminals.solve("Select all the LIGHT BLUE items!", colours)));

		List<Terminals.Item> words = List.of(it(10, "apple", "Apple", 1, false), it(11, "arrow", "Arrow", 1, true),
				it(12, "bone", "Bone", 1, false), it(13, "black_stained_glass_pane", "A", 1, false));
		assertEquals(Map.of(10, ""), bySlot(Terminals.solve("What starts with: 'A'?", words)));

		// red, red, yellow, blue: cheapest is all red (yellow 2 back, blue 1 forward)
		List<Terminals.Item> rubix = List.of(it(10, "red_stained_glass_pane", "", 1, false), it(11, "red_stained_glass_pane", "", 1, false),
				it(12, "yellow_stained_glass_pane", "", 1, false), it(13, "blue_stained_glass_pane", "", 1, false));
		assertEquals(Map.of(12, "R2", 13, "1"), bySlot(Terminals.solve("Change all to same color!", rubix)));
	}

	@Test
	void arrowAlignFindsEveryKnownLayout() {
		int worked = 0;
		for (String layout : Devices.LAYOUTS) {
			String s = layout.replace(" ", "");
			char[] grid = new char[25];
			List<Integer> expected = new ArrayList<>();
			for (int i = 0; i < 25; i++) {
				char c = s.charAt(i);
				grid[i] = c == 'S' ? 'S' : c == 'E' ? 'E' : c == 'X' ? ' ' : 'A';
				expected.add(switch (c) {
					case 'U' -> Devices.UP;
					case 'D' -> Devices.DOWN;
					case 'L' -> Devices.LEFT;
					case 'R' -> Devices.RIGHT;
					default -> -1;
				});
			}
			int[] got = Devices.solveWall(grid);
			for (int i = 0; i < 25; i++)
				if (grid[i] == 'A') assertEquals((int) expected.get(i), got[i], layout + " cell " + i);
			// the fallback (working the paths out) gets most layouts right on its own
			int[] own = Devices.arrows(grid);
			boolean same = true;
			for (int i = 0; i < 25; i++) if (grid[i] == 'A' && own[i] != expected.get(i)) same = false;
			if (same) worked++;
		}
		assertTrue(worked >= 7, "fallback solved " + worked + " of 9");
	}
}

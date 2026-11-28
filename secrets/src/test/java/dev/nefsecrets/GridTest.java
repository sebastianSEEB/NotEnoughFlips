package dev.nefsecrets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;

class GridTest {
	@Test
	void rotationsRoundTrip() {
		int[] corner = {-200, -168};
		for (String d : List.of("NW", "NE", "SE", "SW")) {
			int[] rel = Grid.toRelative(-185, 70, -150, d, corner);
			assertArrayEquals(new int[]{-185, 70, -150}, Grid.toActual(rel[0], rel[1], rel[2], d, corner), d);
		}
	}

	@Test
	void shapes() {
		List<int[]> l = List.of(new int[]{0, 0}, new int[]{20, 0}, new int[]{0, 20});
		assertEquals("L-shape", Grid.size(l));
		assertEquals(List.of("NE"), Grid.directions("L-shape", l), "missing south-east square: the original names this NE");
		List<int[]> row = List.of(new int[]{0, 0}, new int[]{20, 0}, new int[]{40, 0});
		assertEquals("1x3", Grid.size(row));
		assertEquals(List.of("NW", "SE"), Grid.directions("1x3", row));
		assertEquals("Puzzle", Grid.category("1x1", "purple"));
		assertEquals("2x2", Grid.category("2x2", "brown"));
	}

	@Test
	void corners() {
		assertArrayEquals(new int[]{-200, -200}, Grid.nwPhysicalCorner(-190.3, -185.0));
		assertArrayEquals(new int[]{-168, -200}, Grid.nwPhysicalCorner(-160.0, -199.0));
		int[][] ent = {{10, 10}, {25, 10}};                                // 16 px rooms, 20 with the gap
		assertArrayEquals(new int[]{30, 10}, Grid.nwMapCorner(new int[]{40, 18}, ent));
		assertArrayEquals(new int[]{-136, -200}, Grid.mapToPhysical(new int[]{50, 10}, new int[]{10, 10}, new int[]{-200, -200}, ent));
		assertTrue(Grid.doorway(-200 + 15, 70, -200 + 1));
		assertTrue(!Grid.doorway(-200 + 15, 80, -200 + 1));
	}

	@Test
	void secretNumbers() {
		assertEquals(List.of(1, 2), Grid.numbers("1/2 - Entrance"));
		assertEquals(List.of(3), Grid.numbers("3 - Chest"));
		assertEquals(List.of(), Grid.numbers("Fairy Soul"));
		assertEquals(9801, Grid.legacyId("mossy_stone_bricks", false));
		assertEquals(4300, Grid.legacyId("smooth_stone_slab", true));
		assertEquals(0, Grid.legacyId("smooth_stone_slab", false));
	}

	@Test
	void realRoomIsRecognised() {
		Rooms.load();
		assertTrue(Rooms.loaded(), String.valueOf(Rooms.error));
		Map<String, long[]> oneByOne = Rooms.FINGERPRINTS.get("1x1");
		assertTrue(oneByOne.size() > 50);
		String target = "Andesite-2";
		long[] print = oneByOne.get(target);
		int[] corner = {-200 + 30, -168};                                   // NE corner of a room at (-200, -168)
		String dir = "NE";
		// the blocks you'd see: every 7th fingerprint block, placed in the world for this rotation
		List<int[]> world = new ArrayList<>();
		for (int i = 0; i < print.length; i += 7) {
			long k = print[i];
			int x = (short) (k >> 48), y = (short) (k >> 32), z = (short) (k >> 16), id = (short) k;
			int[] w = Grid.toActual(x, y, z, dir, corner);
			world.add(new int[]{w[0], w[1], w[2], id});
		}
		Map<String, List<String>> possible = new java.util.LinkedHashMap<>();
		for (String d : List.of("NW", "NE", "SE", "SW")) possible.put(d, new ArrayList<>(oneByOne.keySet()));
		List<int[]> segs = List.of(new int[]{-200, -168});
		for (int[] b : world) {
			for (String d : possible.keySet()) {
				int[] rel = Grid.toRelative(b[0], b[1], b[2], d, Grid.cornerFor(d, segs));
				long key = Grid.key(rel[0], rel[1], rel[2], b[3]);
				List<String> keep = new ArrayList<>();
				for (String r : possible.get(d)) if (Arrays.binarySearch(oneByOne.get(r), key) >= 0) keep.add(r);
				possible.put(d, keep);
			}
		}
		TreeSet<String> all = new TreeSet<>();
		possible.values().forEach(all::addAll);
		assertEquals(List.of(target), new ArrayList<>(all));
		assertEquals(List.of(target), possible.get("NE"), "and the right rotation");
		assertTrue(Rooms.SECRETS.containsKey(target) || Rooms.SECRET_COUNT.getOrDefault(target, 0) == 0);
	}

	@Test
	void waypointsHideOnceFound() {
		Rooms.Secret s = new Rooms.Secret("1/2 - Entrance", "entrance", 0, 0, 0);
		assertTrue(Waypoints.shown(s, java.util.Set.of(1), java.util.Set.of()));
		assertTrue(!Waypoints.shown(s, java.util.Set.of(1, 2), java.util.Set.of()));
	}

	@Test
	void nextStepWalksThePath() {
		List<Rooms.Secret> room = List.of(new Rooms.Secret("1 - Lever", "lever", 0, 0, 0),
				new Rooms.Secret("1/2 - Entrance", "entrance", 0, 0, 0), new Rooms.Secret("1 - Chest", "chest", 0, 0, 0),
				new Rooms.Secret("2 - Chest", "chest", 0, 0, 0));
		java.util.Set<Integer> none = java.util.Set.of();
		assertEquals(0, Waypoints.next(room, none, java.util.Set.of(), none), "start with the lever");
		assertEquals(1, Waypoints.next(room, none, java.util.Set.of(), java.util.Set.of(0)), "then the entrance");
		assertEquals(2, Waypoints.next(room, none, java.util.Set.of(), java.util.Set.of(0, 1)), "then secret 1");
		assertEquals(2, Waypoints.next(room, none, java.util.Set.of(), java.util.Set.of(0, 1, 2)), "kept until it's found");
		assertEquals(1, Waypoints.next(room, java.util.Set.of(1), java.util.Set.of(), none), "secret 2 starts at the shared entrance");
		assertEquals(-1, Waypoints.next(room, java.util.Set.of(1, 2), java.util.Set.of(), none), "room done");
	}

	@Test
	void sPlusThreshold() {
		assertEquals(60.0, Progress.required("F4"), 0.0);
		assertEquals(100.0, Progress.required("M3"), 0.0);
		assertEquals(63.6, Progress.parsePercent(" Secrets Found: 63.6%"), 1e-9);
		assertEquals(null, Progress.parsePercent("Secrets Found: 12"));
		assertEquals("F7", Progress.parseFloor(" ⏣ The Catacombs (F7)"));
		assertEquals("M3", Progress.parseFloor("The Catacombs (M3)"));
	}

	@Test
	void teammatesFinds() {
		assertEquals(Waypoints.Seen.TAKEN, Waypoints.judge("chest", "chest", "", true, null), "lid open");
		assertEquals(Waypoints.Seen.NOTHING, Waypoints.judge("chest", "chest", "", false, null));
		assertEquals(Waypoints.Seen.TAKEN, Waypoints.judge("wither", "air", "", false, null), "skull gone");
		assertEquals(Waypoints.Seen.NOTHING, Waypoints.judge("wither", "unknown", "", false, null), "never saw it there");
		assertEquals(Waypoints.Seen.TAKEN, Waypoints.judge("item", "air", "", false, false), "item picked up");
		assertEquals(Waypoints.Seen.NOTHING, Waypoints.judge("item", "air", "", false, null), "too far to tell");
		assertEquals(Waypoints.Seen.STEP_DONE, Waypoints.judge("lever", "lever", "Block{minecraft:lever}[face=wall,facing=north,powered=true]", false, null));
		assertEquals(Waypoints.Seen.STEP_DONE, Waypoints.judge("superboom", "air", "", false, null), "wall blown");
		assertEquals(Waypoints.Seen.NOTHING, Waypoints.judge("bat", "air", "", false, null), "bats can't be told");
	}

	@Test
	void noTntSkipsSuperboomPaths() {
		List<Rooms.Secret> room = List.of(new Rooms.Secret("1 - Superboom", "superboom", 0, 0, 0),
				new Rooms.Secret("1 - Chest", "chest", 0, 0, 0), new Rooms.Secret("2 - Lever", "lever", 0, 0, 0),
				new Rooms.Secret("2 - Item", "item", 0, 0, 0));
		java.util.Set<Integer> none = java.util.Set.of();
		assertEquals(java.util.Set.of(1), Waypoints.needTnt(room));
		assertEquals(0, Waypoints.next(room, none, none.isEmpty() ? java.util.Set.of() : null, none), "with TNT: the wall first");
		assertEquals(2, Waypoints.next(room, none, java.util.Set.of(), none, Waypoints.needTnt(room)), "without: straight to secret 2's lever");
	}

	@Test
	void cheapestSecretFirst() {
		List<Rooms.Secret> room = List.of(new Rooms.Secret("1 - Lever", "lever", 1, 0, 0),
				new Rooms.Secret("1 - Stonk", "stonk", 2, 0, 0), new Rooms.Secret("1 - Chest", "chest", 3, 0, 0),
				new Rooms.Secret("2 - Chest", "chest", 30, 0, 0), new Rooms.Secret("Fairy Soul", "fairysoul", 0, 0, 0));
		java.util.Set<Integer> none = java.util.Set.of();
		java.util.function.ToDoubleFunction<Rooms.Secret> dist = s -> s.x();   // distance = x for the test
		assertEquals(3, Waypoints.cheapest(room, none, none, none, dist), "a plain chest 30m away beats lever + stonk 1m away (31 < 30+1)");
		assertEquals(0, Waypoints.cheapest(room, java.util.Set.of(2), none, none, dist), "then secret 1, from its first step");
		assertEquals(-1, Waypoints.cheapest(room, java.util.Set.of(1, 2), none, none, dist), "the fairy soul doesn't count for S+");
		assertEquals(2, Waypoints.cheapest(room, java.util.Set.of(2), java.util.Set.of(0, 1), none, dist), "steps passed: straight to the chest");
	}
}

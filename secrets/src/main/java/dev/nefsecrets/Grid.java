/*
 * NEF Secrets - dungeon secret waypoints for Hypixel SkyBlock.
 * Room grid, map and rotation maths ported from Dungeon Rooms Mod by Quantizr (GPL-3.0),
 * https://github.com/Quantizr/DungeonRoomsMod - utils/MapUtils.java and utils/RoomDetectionUtils.java.
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public
 * License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later
 * version. See LICENSE.
 */
package dev.nefsecrets;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Pure maths: no game classes, so it's all unit-tested. Points are {x, z} (map: {x, y}). */
final class Grid {
	private Grid() {}

	/** Packed map colour bytes Hypixel uses for room types (base colour × 4 + shade). */
	static String color(int packed) {
		return switch (packed & 0xFF) {
			case 63 -> "brown";    // normal room
			case 66 -> "purple";   // puzzle
			case 74 -> "yellow";   // miniboss
			case 30 -> "green";    // entrance
			case 82 -> "pink";     // fairy
			case 62 -> "orange";   // trap
			case 18 -> "red";      // blood
			default -> "undefined";
		};
	}

	static boolean blank(int packed) {
		return ((packed & 0xFF) >> 2) == 0;
	}

	static int at(byte[] map, int x, int y) {
		if (x < 0 || y < 0 || x > 127 || y > 127) return -1;
		return map[x + y * 128] & 0xFF;
	}

	static String colorAt(byte[] map, int[] p) {
		int c = at(map, p[0], p[1]);
		return c < 0 ? "undefined" : color(c);
	}

	/** NW and NE top corners of the green entrance room on the map: their distance is the map's room width. */
	static int[][] entranceCorners(byte[] map) {
		int[] left = null, right = null;
		for (int x = 1; x < 127; x++) {
			for (int y = 1; y < 128; y++) {
				if (at(map, x, y) == 30 && blank(at(map, x, y - 1))) {
					if (blank(at(map, x - 1, y))) left = new int[]{x, y};
					else if (blank(at(map, x + 1, y))) right = new int[]{x, y};
				}
			}
			if (left != null && right != null) break;
		}
		return left == null || right == null ? null : new int[][]{left, right};
	}

	static int roomWidthAndGap(int[][] ent) {
		return ent[1][0] - ent[0][0] + 1 + 4;
	}

	/** The NW map corner of the room segment a map point is in. */
	static int[] nwMapCorner(int[] mapPos, int[][] ent) {
		int g = roomWidthAndGap(ent);
		int ox = ent[0][0] % g, oy = ent[0][1] % g;
		int px = mapPos[0] + 2, py = mapPos[1] + 2;                         // room borders split evenly
		int x = px - (px % g) + ox, y = py - (py % g) + oy;
		if (x > px) x -= g;
		if (y > py) y -= g;
		return new int[]{x, y};
	}

	/** The NW world corner {x, z} of the 32×32 room segment a world position is in. */
	static int[] nwPhysicalCorner(double wx, double wz) {
		double sx = wx + 0.5 + 8, sz = wz + 0.5 + 8;                       // Hypixel shifted rooms by 8 in 0.12.3
		int x = (int) (sx - Math.floorMod((int) sx, 32)), z = (int) (sz - Math.floorMod((int) sz, 32));
		return new int[]{x - 8, z - 8};
	}

	/** World corner of a map corner, given one known pair (your own segment on both). */
	static int[] mapToPhysical(int[] mapCorner, int[] anchorMap, int[] anchorPhysical, int[][] ent) {
		int g = roomWidthAndGap(ent);
		return new int[]{anchorPhysical[0] + 32 * Math.floorDiv(mapCorner[0] - anchorMap[0], g),
				anchorPhysical[1] + 32 * Math.floorDiv(mapCorner[1] - anchorMap[1], g)};
	}

	/** Every map segment of the room a segment belongs to (brown rooms can span several). */
	static List<int[]> segments(int[] origin, byte[] map, int[][] ent) {
		List<int[]> out = new ArrayList<>();
		Set<Long> seen = new HashSet<>();
		walk(origin, map, ent, out, seen);
		return out;
	}

	private static void walk(int[] c, byte[] map, int[][] ent, List<int[]> out, Set<Long> seen) {
		if (!seen.add(((long) c[0] << 32) | (c[1] & 0xFFFFFFFFL))) return;
		out.add(c);
		if (!colorAt(map, c).equals("brown")) return;
		int w = ent[1][0] - ent[0][0] + 1;
		int[][] check = {{c[0], c[1] - 1}, {c[0], c[1] + w}, {c[0] - 1, c[1]}, {c[0] + w, c[1]}};
		int[][] jump = {{c[0], c[1] - 5}, {c[0], c[1] + w + 4}, {c[0] - 5, c[1]}, {c[0] + w + 4, c[1]}};
		for (int i = 0; i < 4; i++)
			if (colorAt(map, check[i]).equals("brown")) walk(nwMapCorner(jump[i], ent), map, ent, out, seen);
	}

	static String size(List<int[]> segs) {
		Set<Integer> xs = new HashSet<>(), ys = new HashSet<>();
		for (int[] s : segs) {
			xs.add(s[0]);
			ys.add(s[1]);
		}
		return switch (segs.size()) {
			case 1 -> "1x1";
			case 2 -> "1x2";
			case 3 -> xs.size() == 2 && ys.size() == 2 ? "L-shape" : "1x3";
			case 4 -> xs.size() == 2 && ys.size() == 2 ? "2x2" : "1x4";
			default -> "undefined";
		};
	}

	/** Which set of room fingerprints to compare against. */
	static String category(String size, String color) {
		if (!size.equals("1x1")) return size;
		return switch (color) {
			case "brown" -> "1x1";
			case "purple" -> "Puzzle";
			case "orange" -> "Trap";
			case "green", "red", "pink", "yellow" -> "General";
			default -> "undefined";
		};
	}

	/** The room's corner for a rotation: NW, NE, SE or SW (an L-shape counts as its 2×2). */
	static int[] cornerFor(String dir, List<int[]> physSegs) {
		TreeSet<Integer> xs = new TreeSet<>(), zs = new TreeSet<>();
		for (int[] s : physSegs) {
			xs.add(s[0]);
			zs.add(s[1]);
		}
		return switch (dir) {
			case "NW" -> new int[]{xs.first(), zs.first()};
			case "NE" -> new int[]{xs.last() + 30, zs.first()};
			case "SE" -> new int[]{xs.last() + 30, zs.last() + 30};
			case "SW" -> new int[]{xs.first(), zs.last() + 30};
			default -> null;
		};
	}

	/** Rotations a room of this shape can have. */
	static List<String> directions(String size, List<int[]> segs) {
		List<String> out = new ArrayList<>();
		if (size.equals("1x1") || size.equals("2x2")) return List.of("NW", "NE", "SE", "SW");
		TreeSet<Integer> xs = new TreeSet<>(), ys = new TreeSet<>();
		for (int[] s : segs) {
			xs.add(s[0]);
			ys.add(s[1]);
		}
		if (size.equals("L-shape")) {
			List<Integer> x = new ArrayList<>(xs), y = new ArrayList<>(ys);
			if (!has(segs, x.get(0), y.get(0))) out.add("SW");
			else if (!has(segs, x.get(0), y.get(1))) out.add("SE");
			else if (!has(segs, x.get(1), y.get(0))) out.add("NW");
			else if (!has(segs, x.get(1), y.get(1))) out.add("NE");
		} else if (size.startsWith("1x")) {
			if (xs.size() >= 2 && ys.size() == 1) {
				out.add("NW");
				out.add("SE");
			} else if (xs.size() == 1 && ys.size() >= 2) {
				out.add("NE");
				out.add("SW");
			}
		}
		return out;
	}

	private static boolean has(List<int[]> segs, int x, int y) {
		for (int[] s : segs) if (s[0] == x && s[1] == y) return true;
		return false;
	}

	/** World block → room-relative {x, y, z} for a rotation and corner. */
	static int[] toRelative(int x, int y, int z, String dir, int[] corner) {
		return switch (dir) {
			case "NW" -> new int[]{x - corner[0], y, z - corner[1]};
			case "NE" -> new int[]{z - corner[1], y, -(x - corner[0])};
			case "SE" -> new int[]{-(x - corner[0]), y, -(z - corner[1])};
			case "SW" -> new int[]{-(z - corner[1]), y, x - corner[0]};
			default -> null;
		};
	}

	/** Room-relative {x, y, z} → world block. */
	static int[] toActual(int rx, int ry, int rz, String dir, int[] corner) {
		return switch (dir) {
			case "NW" -> new int[]{rx + corner[0], ry, rz + corner[1]};
			case "NE" -> new int[]{-(rz - corner[0]), ry, rx + corner[1]};
			case "SE" -> new int[]{-(rx - corner[0]), ry, -(rz - corner[1])};
			case "SW" -> new int[]{rz + corner[0], ry, -(rx - corner[1])};
			default -> null;
		};
	}

	/** Blocks in a doorway between rooms (same spots in every room) aren't used to tell rooms apart. */
	static boolean doorway(int x, int y, int z) {
		if (y < 66 || y > 73) return false;
		int rx = Math.floorMod(x - 8, 32), rz = Math.floorMod(z - 8, 32);
		if (rx >= 13 && rx <= 17 && (rz <= 2 || rz >= 28)) return true;
		return rz >= 13 && rz <= 17 && (rx <= 2 || rx >= 28);
	}

	/** The fingerprint key of one block: relative x, y, z and its 1.8 block id × 100 + variant. */
	static long key(int x, int y, int z, int id) {
		return ((long) ((x << 16) | (y & 0xFFFF)) << 32) | (((z << 16) | (id & 0xFFFF)) & 0xFFFFFFFFL);
	}

	/** 1.8 block id × 100 + variant for the blocks room fingerprints use, by modern block name; 0 = not used. */
	static int legacyId(String name, boolean doubleSlab) {
		return switch (name) {
			case "stone" -> 100;
			case "diorite" -> 103;
			case "polished_diorite" -> 104;
			case "andesite" -> 105;
			case "polished_andesite" -> 106;
			case "grass_block" -> 200;
			case "dirt" -> 300;
			case "coarse_dirt" -> 301;
			case "cobblestone" -> 400;
			case "bedrock" -> 700;
			case "oak_leaves" -> 1800;
			case "gray_wool" -> 3507;
			case "smooth_stone" -> 4300;
			case "smooth_stone_slab", "stone_slab" -> doubleSlab ? 4300 : 0;
			case "mossy_cobblestone" -> 4800;
			case "clay" -> 8200;
			case "stone_bricks" -> 9800;
			case "mossy_stone_bricks" -> 9801;
			case "chiseled_stone_bricks" -> 9803;
			case "gray_terracotta" -> 15907;
			case "cyan_terracotta" -> 15909;
			case "black_terracotta" -> 15915;
			default -> 0;
		};
	}

	/** Secret numbers a waypoint belongs to: "1 - Chest" → [1], "1/2 - Entrance" → [1, 2], "Fairy Soul" → []. */
	static List<Integer> numbers(String secretName) {
		List<Integer> out = new ArrayList<>();
		int dash = secretName.indexOf(" - ");
		String head = dash < 0 ? "" : secretName.substring(0, dash);
		for (String part : head.split("/")) {
			try {
				out.add(Integer.parseInt(part.trim()));
			} catch (NumberFormatException ignored) {
				// not numbered
			}
		}
		return out;
	}
}

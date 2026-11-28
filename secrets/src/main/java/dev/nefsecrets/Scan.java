/*
 * NEF Secrets - dungeon secret waypoints for Hypixel SkyBlock.
 * Room detection ported from Dungeon Rooms Mod by Quantizr (GPL-3.0),
 * https://github.com/Quantizr/DungeonRoomsMod - dungeons/catacombs/RoomDetection.java. GPL-3.0, see LICENSE.
 *
 * Changes: anchors the map on your own position (works after rejoining, no need to start in the Entrance), reads
 * map colours by palette index, and translates modern blocks back to their 1.8 ids. Like the original it only looks
 * at blocks in your line of sight.
 */
package dev.nefsecrets;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class Scan {
	private Scan() {}

	static volatile String status = "";
	static volatile boolean inDungeon;   // the Magical Map is in your hotbar
	static volatile String room;          // identified room name
	static volatile String dir;           // its rotation
	static volatile int[] corner;         // its corner for that rotation
	static String category = "undefined";
	private static List<int[]> physSegs;
	private static Map<String, List<String>> possible;
	private static final Set<Long> scanned = new HashSet<>();
	private static long retryAt;
	static int blocksSeen, blocksUsed;

	/** The current room's 32×32 segments (NW world corners), or null. */
	static List<int[]> segments() {
		return physSegs;
	}

	static void reset() {
		physSegs = null;
		possible = null;
		room = null;
		dir = null;
		corner = null;
		category = "undefined";
		scanned.clear();
		retryAt = 0;
		blocksSeen = blocksUsed = 0;
	}

	private static boolean contains(List<int[]> segs, int[] p) {
		for (int[] s : segs) if (s[0] == p[0] && s[1] == p[1]) return true;
		return false;
	}

	/** Your own arrow on the map (Hypixel draws it as the green "frame" marker), as map pixels. */
	private static int[] selfMarker(MapItemSavedData d) {
		int[] player = null;
		for (MapDecoration dec : d.getDecorations()) {
			int[] p = {dec.x() / 2 + 64, dec.y() / 2 + 64};
			if (dec.type().value() == MapDecorationTypes.FRAME.value()) return p;
			if (player == null && dec.type().value() == MapDecorationTypes.PLAYER.value()) player = p;
		}
		return player;
	}

	/** Every 10 ticks. */
	static void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null) return;
		if (!Rooms.loaded()) {
			status = Rooms.error == null ? "Loading room data…" : "Room data failed to load";
			return;
		}
		ItemStack st = mc.player.getInventory().getItem(8);
		if (st == null || st.isEmpty() || !(st.getItem() instanceof MapItem) || !st.getHoverName().getString().contains("Magical Map")) {
			if (physSegs != null || !status.isEmpty()) reset();
			status = "";
			inDungeon = false;
			return;                                                         // not in a dungeon (or in the boss room)
		}
		inDungeon = true;
		MapItemSavedData d = MapItem.getSavedData(st, mc.level);
		if (d == null) return;
		byte[] map = d.colors;
		int[][] ent = Grid.entranceCorners(map);
		if (ent == null) {
			status = "Waiting for the dungeon map…";
			return;
		}
		int[] myPhys = Grid.nwPhysicalCorner(mc.player.getX(), mc.player.getZ());
		if (physSegs != null && !contains(physSegs, myPhys)) reset();       // walked into another room
		if (physSegs == null) {
			int[] marker = selfMarker(d);
			if (marker == null) {
				status = "Waiting for your marker on the map…";
				return;
			}
			int[] myMap = Grid.nwMapCorner(marker, ent);
			String color = Grid.colorAt(map, myMap);
			if (color.equals("undefined")) {
				status = "";                                                    // corridor or boss room
				return;
			}
			List<int[]> mapSegs = Grid.segments(myMap, map, ent);
			List<int[]> phys = new ArrayList<>();
			for (int[] m : mapSegs) phys.add(Grid.mapToPhysical(m, myMap, myPhys, ent));
			String size = Grid.size(mapSegs);
			category = Grid.category(size, color);
			physSegs = phys;
			switch (color) {
				case "green" -> room = "Entrance Room";
				case "yellow" -> room = "Miniboss Room";
				case "pink" -> room = "Fairy Room";
				case "red" -> room = "Blood Room";
				default -> {
					Map<String, long[]> prints = Rooms.FINGERPRINTS.get(category);
					if (prints == null) {
						status = "No room data for " + category;
						return;
					}
					possible = new LinkedHashMap<>();
					for (String dirn : Grid.directions(size, mapSegs)) possible.put(dirn, new ArrayList<>(prints.keySet()));
				}
			}
			if (room != null) status = room;
		}
		if (room != null || possible == null) return;
		if (System.currentTimeMillis() < retryAt) return;
		scanAndMatch(mc);
	}

	private static void scanAndMatch(Minecraft mc) {
		Map<BlockPos, Integer> blocks = new LinkedHashMap<>();
		Vec3 eyes = new Vec3(mc.player.getX(), mc.player.getEyeY(), mc.player.getZ());
		for (Vec3 end : rays(mc, eyes, 24)) {
			BlockHitResult hr = mc.level.clip(new ClipContext(eyes, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
			if (hr == null || hr.getType() != HitResult.Type.BLOCK) continue;
			BlockPos bp = hr.getBlockPos();
			long k = bp.asLong();
			if (!scanned.add(k)) continue;
			blocksSeen++;
			if (!contains(physSegs, Grid.nwPhysicalCorner(bp.getX(), bp.getZ()))) continue;   // another room
			if (Grid.doorway(bp.getX(), bp.getY(), bp.getZ())) continue;
			int id = legacy(mc.level.getBlockState(bp));
			if (id != 0) blocks.put(bp.immutable(), id);
		}
		Map<String, int[]> corners = new HashMap<>();
		for (String dirn : possible.keySet()) corners.put(dirn, Grid.cornerFor(dirn, physSegs));
		Map<String, long[]> prints = Rooms.FINGERPRINTS.get(category);
		int sure = 0;
		for (Map.Entry<BlockPos, Integer> e : blocks.entrySet()) {
			BlockPos bp = e.getKey();
			int combined = 0;
			for (String dirn : possible.keySet()) {
				int[] rel = Grid.toRelative(bp.getX(), bp.getY(), bp.getZ(), dirn, corners.get(dirn));
				long key = Grid.key(rel[0], rel[1], rel[2], e.getValue());
				List<String> keep = new ArrayList<>();
				for (String r : possible.get(dirn)) if (java.util.Arrays.binarySearch(prints.get(r), key) >= 0) keep.add(r);
				possible.put(dirn, keep);
				combined += keep.size();
			}
			blocksUsed++;
			if (combined == 0) break;
			if (combined == 1 && ++sure >= 10) break;                           // ten more blocks to be sure
		}
		TreeSet<String> all = new TreeSet<>();
		String foundDir = null;
		for (Map.Entry<String, List<String>> e : possible.entrySet()) {
			if (!e.getValue().isEmpty()) foundDir = e.getKey();
			all.addAll(e.getValue());
		}
		if (all.isEmpty()) {
			status = "No matching room - retrying (this room may have no data)";
			possible = null;
			retryAt = System.currentTimeMillis() + 5000;
			physSegs = null;                                                    // start this room over
			scanned.clear();
		} else if (all.size() == 1) {
			room = all.first();
			dir = foundDir;
			corner = corners.get(foundDir);
			status = room;
		} else {
			status = "Look around the room… (" + all.size() + " rooms possible)";
			retryAt = System.currentTimeMillis() + 1000;
		}
	}

	/** 1.8 id × 100 + variant of a block, for the ones room fingerprints use. */
	static int legacy(BlockState s) {
		String id = s.getBlock().getDescriptionId();
		String name = id.substring(id.lastIndexOf('.') + 1);
		return Grid.legacyId(name, s.toString().contains("type=double"));
	}

	/** n×n directions spread over your field of view (from Dungeon Rooms Mod's vectorsToRaytrace). */
	private static List<Vec3> rays(Minecraft mc, Vec3 eyes, int n) {
		List<Vec3> out = new ArrayList<>(n * n);
		double aspect = (double) mc.getWindow().getGuiScaledWidth() / Math.max(1, mc.getWindow().getGuiScaledHeight());
		double fovV = mc.options.fov().get();
		double fovH = Math.toDegrees(Math.atan(aspect * Math.tan(Math.toRadians(fovV) / 2)) * 2);
		float vs = (float) (fovV * 0.8 / n), hs = (float) (fovH * 0.9 / n);
		float yaw0 = mc.player.getYRot(), pitch0 = mc.player.getXRot();
		for (float h = -(n - 1) / 2f; h <= (n - 1) / 2f; h++) {
			for (float v = -(n - 1) / 2f; v <= (n - 1) / 2f; v++) {
				float yaw = h * hs, pitch = v * vs;
				float yawScaled = yaw * ((pitch0 * pitch0 / 8100) + 1) / (Math.abs(v / n) + 1);
				double[] d = look(yawScaled + yaw0, pitch + pitch0);
				out.add(eyes.add(d[0] * 64, d[1] * 64, d[2] * 64));
			}
		}
		return out;
	}

	static double[] look(float yaw, float pitch) {
		double f = Math.cos(-Math.toRadians(yaw) - Math.PI), f1 = Math.sin(-Math.toRadians(yaw) - Math.PI);
		double f2 = -Math.cos(-Math.toRadians(pitch)), f3 = Math.sin(-Math.toRadians(pitch));
		return new double[]{f1 * f2, f3, f * f2};
	}
}

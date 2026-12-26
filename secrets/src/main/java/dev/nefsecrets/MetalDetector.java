/*
 * NEF Secrets - GPL-3.0, see LICENSE.
 * Mines of Divan treasure finder. The method (Keeper name tags give the centre of the mines; the treasure is always at one
 * of a fixed set of spots from that centre; each "TREASURE: x m" reading rules out the spots at the wrong distance) and
 * the Keeper and chest offsets come from Skyblocker's MetalDetector (LGPL-3.0, https://github.com/SkyblockerMod/Skyblocker).
 * The code here is written for NEF.
 */
package dev.nefsecrets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;

/** Points at the Metal Detector's treasure in the Mines of Divan. Only draws; you still dig and open it yourself. */
final class MetalDetector {
	private MetalDetector() {}

	static boolean enabled = true;
	private static final Pattern TREASURE = Pattern.compile("TREASURE: (\\d+(?:\\.\\d)?)m");
	private static final Pattern KEEPER = Pattern.compile("Keeper of (\\w+)");
	/** Where each Keeper stands, as the step from it to the centre of the mines. */
	static final Map<String, int[]> KEEPERS = Map.of("Diamond", new int[]{33, 0, 3}, "Lapis", new int[]{-33, 0, -3},
			"Emerald", new int[]{-3, 0, 33}, "Gold", new int[]{3, 0, -33});
	/** Every spot a treasure chest can be, from the centre of the mines. */
	static final int[][] CHESTS = {
			{-38, -22, 26}, {38, -22, -26}, {-40, -22, 18}, {-41, -20, 22}, {-5, -21, 16}, {40, -22, -30}, {-42, -20, -28},
			{-43, -22, -40}, {42, -19, -41}, {43, -21, -16}, {-1, -22, -20}, {6, -21, 28}, {7, -21, 11}, {7, -21, 22},
			{-12, -21, -44}, {12, -22, 31}, {12, -22, -22}, {12, -21, 7}, {12, -21, -43}, {-14, -21, 43}, {-14, -21, 22},
			{-17, -21, 20}, {-20, -22, 0}, {1, -21, 20}, {19, -22, 29}, {20, -22, 0}, {20, -21, -26}, {-23, -22, 40},
			{22, -21, -14}, {-24, -22, 12}, {23, -22, 26}, {23, -22, -39}, {24, -22, 27}, {25, -22, 17}, {29, -21, -44},
			{-31, -21, -12}, {-31, -21, -40}, {30, -21, -25}, {-32, -21, -40}, {-36, -20, 42}, {-37, -21, -14}, {-37, -21, -22}};
	private static final double TOLERANCE = 0.25;

	static boolean inMines;
	static int[] centre;
	/** Possible spots: the block above each chest, which is what the reading measures to. */
	static List<int[]> possible = new ArrayList<>();
	/** How many readings each possible spot has disagreed with (one bad reading, e.g. from lag, is forgiven). */
	private static List<Integer> misses = new ArrayList<>();
	/** Chest blocks the game shows at any of the known spots: no readings needed for these. */
	static List<int[]> chestsSeen = new ArrayList<>();
	/** Where to stand next so the next reading tells the spots apart, e.g. "5 blocks NE"; null if not worth it. */
	static String hint;
	private static boolean fresh = true;
	private static double lastDist = -1;
	private static double[] lastPos;
	private static Object level;

	/** Pure: the distance the detector would read from the player's feet to a spot (its lower corner). */
	static double dist(double[] p, int[] b) {
		double dx = p[0] - b[0], dy = p[1] - b[1], dz = p[2] - b[2];
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/** Pure: the spots (above each chest) that match a reading, given the centre of the mines. */
	static List<int[]> matching(int[] centre, double[] player, double reading) {
		List<int[]> out = new ArrayList<>();
		for (int[] o : CHESTS) {
			int[] b = {centre[0] + o[0], centre[1] + o[1] + 1, centre[2] + o[2]};
			if (Math.abs(dist(player, b) - reading) < TOLERANCE) out.add(b);
		}
		return out;
	}

	/** Pure: keep only the spots that also match the new reading. */
	static List<int[]> narrow(List<int[]> spots, double[] player, double reading) {
		List<int[]> out = new ArrayList<>();
		for (int[] b : spots) if (Math.abs(dist(player, b) - reading) < TOLERANCE) out.add(b);
		return out;
	}

	/**
	 * Pure: like narrow, but a spot is only dropped after its second miss, so one reading taken mid-lag can't throw out
	 * the right one. {@code miss} runs alongside {@code spots} and is updated in place.
	 */
	static void narrowForgiving(List<int[]> spots, List<Integer> miss, double[] player, double reading) {
		for (int i = spots.size() - 1; i >= 0; i--) {
			if (Math.abs(dist(player, spots.get(i)) - reading) < TOLERANCE) continue;
			int m = miss.get(i) + 1;
			if (m >= 2) {
				spots.remove(i);
				miss.remove(i);
			} else miss.set(i, m);
		}
	}

	/** Pure: the spots that fit every reading; if none do, all that are left. */
	static List<int[]> best(List<int[]> spots, List<Integer> miss) {
		List<int[]> clean = new ArrayList<>();
		for (int i = 0; i < spots.size(); i++) if (miss.get(i) == 0) clean.add(spots.get(i));
		return clean.isEmpty() ? spots : clean;
	}

	static List<Integer> misses() {
		return misses;
	}

	/** The treasure spot (block above the chest) once only one fits, else null. */
	static int[] treasure() {
		List<int[]> b = best(possible, misses);
		return b.size() == 1 ? b.get(0) : null;
	}

	/**
	 * Pure: from 16 directions 5 blocks away, where the readings of the possible spots would differ the most (counted in
	 * 0.5 m steps, which a reading can tell apart). Null when standing still already splits them as well.
	 */
	static String bestStep(List<int[]> spots, double[] player) {
		if (spots.size() < 2) return null;
		int here = groups(spots, player), best = here;
		String bestDir = null;
		String[] names = {"S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW", "N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE"};
		for (int k = 0; k < 16; k++) {
			double a = Math.toRadians(k * 22.5);
			double[] q = {player[0] - Math.sin(a) * 5, player[1], player[2] + Math.cos(a) * 5};   // 0 = south (+z), like yaw
			int g = groups(spots, q);
			if (g > best) {
				best = g;
				bestDir = names[k];
			}
		}
		return bestDir == null ? null : "5 blocks " + bestDir;
	}

	private static int groups(List<int[]> spots, double[] at) {
		java.util.Set<Long> bins = new java.util.HashSet<>();
		for (int[] b : spots) bins.add(Math.round(dist(at, b) * 2));
		return bins.size();
	}

	/** Without the centre: every block at the player's height at the right distance. */
	private static List<int[]> ring(double[] p, double reading) {
		List<int[]> out = new ArrayList<>();
		int r = (int) Math.ceil(reading);
		for (int x = -r; x <= r; x++)
			for (int z = -r; z <= r; z++) {
				int[] b = {(int) Math.floor(p[0]) + x, (int) Math.floor(p[1]), (int) Math.floor(p[2]) + z};
				if (Math.abs(dist(p, b) - reading) < TOLERANCE) out.add(b);
			}
		return out;
	}

	/** Once a second: are we in the Mines of Divan, and did the world change. */
	static void tick(Minecraft mc) {
		if (mc.level != level) {
			level = mc.level;
			reset();
			centre = null;
		}
		inMines = enabled && mc.level != null && sidebarHas(mc, "Mines of Divan");
		chestsSeen = inMines ? scanChests(mc) : new ArrayList<>();
		if (chestsSeen.size() == 1 && treasure() == null) {                // the game shows exactly one: that's the treasure
			int[] c = chestsSeen.get(0);
			possible = new ArrayList<>(List.of(new int[]{c[0], c[1] + 1, c[2]}));
			misses = new ArrayList<>(List.of(0));
			fresh = false;
			hint = null;
		}
	}

	/** Chest blocks at the known spots (only where the chunk is loaded). */
	private static List<int[]> scanChests(Minecraft mc) {
		List<int[]> out = new ArrayList<>();
		if (centre == null) findCentre(mc);
		if (centre == null) return out;
		for (int[] o : CHESTS) {
			net.minecraft.core.BlockPos bp = new net.minecraft.core.BlockPos(centre[0] + o[0], centre[1] + o[1], centre[2] + o[2]);
			if (!mc.level.hasChunkAt(bp)) continue;
			if (isChest(mc.level.getBlockState(bp).getBlock().getDescriptionId())) out.add(new int[]{bp.getX(), bp.getY(), bp.getZ()});
		}
		return out;
	}

	/** Pure: "block.minecraft.chest" / "block.minecraft.trapped_chest" are chests; the ender chest isn't. */
	static boolean isChest(String descriptionId) {
		return descriptionId.endsWith(".chest") || descriptionId.endsWith(".trapped_chest");
	}

	static void reset() {
		possible = new ArrayList<>();
		misses = new ArrayList<>();
		hint = null;
		fresh = true;
		lastDist = -1;
		lastPos = null;
	}

	/** Chat: a treasure was dug up, so the next reading is for a new one. */
	static void onChat(String msg) {
		if (inMines && msg.replaceAll("§.", "").startsWith("You found")) reset();
	}

	/** Action bar: the detector's reading. Counted once you stand still long enough for two equal readings. */
	static void onActionBar(String text) {
		Minecraft mc = Minecraft.getInstance();
		if (!inMines || mc.player == null) return;
		Matcher m = TREASURE.matcher(text.replaceAll("§.", ""));
		if (!m.find()) return;
		double d = Double.parseDouble(m.group(1));
		double[] p = {mc.player.getX(), mc.player.getY(), mc.player.getZ()};
		if (centre == null) findCentre(mc);
		if (lastPos != null && d == lastDist && p[0] == lastPos[0] && p[1] == lastPos[1] && p[2] == lastPos[2]) {
			if (fresh) {
				possible = centre != null ? matching(centre, p, d) : ring(p, d);
				misses = new ArrayList<>(java.util.Collections.nCopies(possible.size(), 0));
				fresh = false;
			} else narrowForgiving(possible, misses, p, d);
			if (possible.isEmpty()) fresh = true;                        // something didn't add up: start over
			List<int[]> top = best(possible, misses);
			hint = top.size() > 1 ? bestStep(top, p) : null;
		}
		lastDist = d;
		lastPos = p;
	}

	private static void findCentre(Minecraft mc) {
		if (mc.level == null || mc.player == null) return;
		for (ArmorStand a : mc.level.getEntitiesOfClass(ArmorStand.class, mc.player.getBoundingBox().inflate(200))) {
			Matcher k = KEEPER.matcher(a.getName().getString().replaceAll("§.", "").trim());
			if (!k.matches() || !KEEPERS.containsKey(k.group(1))) continue;
			int[] o = KEEPERS.get(k.group(1));
			centre = new int[]{(int) Math.floor(a.getX()) + o[0], (int) Math.floor(a.getY()) + o[1], (int) Math.floor(a.getZ()) + o[2]};
			return;
		}
	}

	/** Pure: the HUD line. */
	static String status(boolean haveCentre, boolean started, int count) {
		if (!started) return "Metal Detector: stand still with it in your hand";
		if (count == 0) return "Metal Detector: stand still for a reading" + (haveCentre ? "" : " (Keepers not seen yet)");
		if (count == 1) return "Metal Detector: treasure found, follow the line";
		return "Metal Detector: " + count + " possible spots, move a few blocks and stand still";
	}

	static String status(boolean haveCentre, boolean started, int count, String hint, int seen) {
		String s = status(haveCentre, started, count);
		if (count > 1 && hint != null) s = "Metal Detector: " + count + " possible spots · step " + hint + " and stand still";
		if (seen > 1) s += " · " + seen + " chests visible";
		return s;
	}

	static void paint(Paint p, View v) {
		if (!inMines || !enabled) return;
		Minecraft mc = Minecraft.getInstance();
		List<int[]> top = best(possible, misses);
		String line = status(centre != null, lastPos != null || !chestsSeen.isEmpty(), top.size(), hint, chestsSeen.size());
		int tw = mc.font.width(line);
		p.fill(2, 148 - 2, 2 + tw + 6, 148 + 10, 0xB0000000);
		p.text(line, 5, 148, top.size() == 1 ? View.GREEN : View.YELLOW);
		for (int[] c : chestsSeen)                                                  // chests the game itself shows
			v.block(c[0], c[1], c[2], View.GREEN, chestsSeen.size() == 1 ? "Treasure" : "Chest");
		if (top.isEmpty() || top.size() > 8) return;
		if (top.size() == 1) {
			int[] b = top.get(0);                                                // the chest is the block below the spot
			if (!seenAt(b[0], b[1] - 1, b[2])) v.block(b[0], b[1] - 1, b[2], View.YELLOW, "Treasure");
			double[] eye = Waypoints.camera(mc);
			v.line(new double[]{eye[0], eye[1] - 0.3, eye[2]}, new double[]{b[0] + 0.5, b[1] - 0.5, b[2] + 0.5}, View.YELLOW);
			return;
		}
		for (int[] b : top) if (!seenAt(b[0], b[1] - 1, b[2])) v.block(b[0], b[1] - 1, b[2], View.WHITE, "Possible");
	}

	private static boolean seenAt(int x, int y, int z) {
		for (int[] c : chestsSeen) if (c[0] == x && c[1] == y && c[2] == z) return true;
		return false;
	}

	private static boolean sidebarHas(Minecraft mc, String text) {
		Scoreboard sb = mc.level.getScoreboard();
		Objective obj = sb.getDisplayObjective(DisplaySlot.SIDEBAR);
		if (obj == null) return false;
		for (ScoreHolder holder : sb.getTrackedPlayers()) {
			if (!sb.listPlayerScores(holder).containsKey(obj)) continue;
			PlayerTeam team = sb.getPlayersTeam(holder.getScoreboardName());
			if (team == null) continue;
			if ((team.getPlayerPrefix().getString() + team.getPlayerSuffix().getString()).replaceAll("§.", "").contains(text)) return true;
		}
		return false;
	}
}

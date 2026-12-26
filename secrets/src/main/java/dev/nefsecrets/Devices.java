/*
 * NEF Secrets - GPL-3.0, see LICENSE.
 * Floor 7 boss devices (Goldor's section). Where each device sits and what it wants follow Skyblocker's device solvers
 * (LGPL-3.0, https://github.com/SkyblockerMod/Skyblocker); the code here is written for NEF, including working out the
 * Arrow Align paths from the frames instead of from a list of known layouts. It only marks things: you do every click
 * and shot.
 */
package dev.nefsecrets;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.phys.AABB;

/** Simon Says, Lights On, Target Practice and Arrow Align on Floor 7. */
final class Devices {
	private Devices() {}

	// ---- Simon Says: the lanterns flash a sequence on x=111, the buttons to press sit just west at x=110 ----
	private static final int SIMON_X = 111;
	private static final int[] SIMON_START = {110, 121, 91};
	private static final List<int[]> simon = new ArrayList<>();          // lantern spots in the order they flashed
	private static final Set<Long> simonClicked = new HashSet<>();
	private static Set<Long> lastLit = new HashSet<>();
	private static boolean buttonsWereThere;

	// ---- Lights On: six levers, all must be on ----
	private static final int[][] LEVERS = {{62, 136, 142}, {58, 136, 142}, {60, 135, 142}, {60, 134, 142}, {62, 133, 142},
			{58, 133, 142}};

	// ---- Target Practice: shoot the emerald block among nine spots ----
	private static final int[][] TARGETS = {{68, 130, 50}, {66, 130, 50}, {64, 130, 50}, {68, 128, 50}, {66, 128, 50},
			{64, 128, 50}, {68, 126, 50}, {66, 126, 50}, {64, 126, 50}};

	// ---- Arrow Align: a 5×5 wall of item frames at x=-2, y 120-124, z 75-79 ----
	private static final int ARROW_TOP = 124, ARROW_LEFT_Z = 79;
	/** Item frame rotations for each direction (each click turns the arrow one eighth). */
	static final int UP = 7, DOWN = 3, LEFT = 5, RIGHT = 1;

	private static long key(int x, int y, int z) {
		return BlockPos.asLong(x, y, z);
	}

	/**
	 * The nine wall layouts Hypixel uses, as Skyblocker lists them: S start (lime wool), E end (red wool), X no frame,
	 * U/D/L/R where the arrow must point. Some layouts could be read two ways from the frames alone, so a known layout
	 * wins and working the paths out is only the fallback.
	 */
	static final String[] LAYOUTS = {
			"RRDXX UXDXX SXDXE XXDXU XXRRU", "RRELL UXXXU ULXRU XUXUX XSXSX", "DLLXX DXUXX EXSXE XXDXU XXRRU",
			"SXXXS DXXXD DXEXD DXUXD RRULL", "RRRRD UXXXD UXEXD UXUXD SXULL", "RRDXE UXDXU UXDXU UXDXU SXRRU",
			"SRRRE XXXXX SRRRE XXXXX SRRRE", "XRRDX XUXDX XUXDX XUXDX SUXRE", "SRDXX XXRRE SRUXX XXRRE SRUXX"};

	/** Pure: rotations for the wall, from a known layout that fits the frames, else worked out from the paths. */
	static int[] solveWall(char[] grid) {
		for (String l : LAYOUTS) {
			String s = l.replace(" ", "");
			boolean fits = true;
			for (int i = 0; i < 25 && fits; i++) {
				char want = s.charAt(i), have = grid[i];
				if (have == ' ') continue;                                    // a frame that hasn't loaded
				fits = want == 'X' ? false : want == 'S' ? have == 'S' : want == 'E' ? have == 'E' : have == 'A';
			}
			if (!fits) continue;
			int[] out = new int[25];
			for (int i = 0; i < 25; i++)
				out[i] = switch (s.charAt(i)) {
					case 'U' -> UP;
					case 'D' -> DOWN;
					case 'L' -> LEFT;
					case 'R' -> RIGHT;
					default -> -1;
				};
			return out;
		}
		return arrows(grid);
	}

	/**
	 * Pure: the direction each arrow must point, from the layout of the 5×5 wall ('S' start, 'E' end, 'A' arrow, ' '
	 * empty). Each start follows the arrows to an end; returns the rotation per cell, or -1 where nothing is needed.
	 */
	static int[] arrows(char[] grid) {
		int[] want = new int[25];
		java.util.Arrays.fill(want, -1);
		boolean[] used = new boolean[25];
		for (int s = 0; s < 25; s++) {
			if (grid[s] != 'S') continue;
			while (path(grid, s, want, used)) {
				// a start can feed more than one path (one layout sends arrows both up and down from it)
			}
		}
		return want;
	}

	/** One more path from start s to an end (or onto a path already worked out), through arrows not used yet. */
	private static boolean path(char[] grid, int s, int[] want, boolean[] used) {
		int[] prev = new int[25];
		java.util.Arrays.fill(prev, -2);
		prev[s] = -1;
		ArrayDeque<Integer> q = new ArrayDeque<>();
		q.add(s);
		int end = -1;
		while (!q.isEmpty() && end < 0) {
			int at = q.poll();
			int r = at / 5, c = at % 5;
			for (int[] d : new int[][]{{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) {
				int nr = r + d[0], nc = c + d[1];
				if (nr < 0 || nc < 0 || nr > 4 || nc > 4) continue;
				int n = nr * 5 + nc;
				if (prev[n] != -2) continue;
				if (grid[n] == 'E' || (grid[n] == 'A' && used[n] && at != s)) {    // an end, or a path already worked out
					prev[n] = at;
					end = n;
					break;
				}
				if (grid[n] != 'A' || used[n]) continue;
				prev[n] = at;
				q.add(n);
			}
		}
		if (end < 0) return false;
		boolean any = false;
		for (int n = end; prev[n] != -1; n = prev[n]) {
			int from = prev[n];
			if (grid[from] != 'A') continue;                                  // the start's wool doesn't turn
			int dr = n / 5 - from / 5, dc = n % 5 - from % 5;
			want[from] = dr == -1 ? UP : dr == 1 ? DOWN : dc == -1 ? LEFT : RIGHT;
			used[from] = true;
			any = true;
		}
		return any;
	}

	private static final Map<Long, Integer> arrowClicks = new HashMap<>();   // frame block → clicks still needed
	private static String status;
	private static String floor = "";
	private static int ticks;

	static void tick(Minecraft mc) {
		ticks++;
		if (ticks % 20 == 0) floor = Progress.readFloor(mc);
		status = null;
		arrowClicks.clear();
		if (!Puzzles.enabled || mc.player == null || mc.level == null || !(floor.equals("F7") || floor.equals("M7"))) return;
		double px = mc.player.getX(), py = mc.player.getY(), pz = mc.player.getZ();
		if (near(px, py, pz, 110, 121, 93, 12)) simonTick(mc);
		if (near(px, py, pz, 60, 134, 142, 12)) {
			int off = 0;
			for (int[] l : LEVERS) if (leverOff(mc, l)) off++;
			if (off > 0) status = "Lights On: flip the " + off + " red lever" + (off == 1 ? "" : "s");
		}
		if (near(px, py, pz, 63, 127, 40, 16)) {
			for (int[] t : TARGETS)
				if (Puzzles.block(mc, t).equals("emerald_block")) status = "Target Practice: shoot the green block";
		}
		if (near(px, py, pz, -2, 122, 77, 10)) arrowTick(mc);
	}

	private static boolean near(double px, double py, double pz, double x, double y, double z, double r) {
		double dx = px - x, dy = py - y, dz = pz - z;
		return dx * dx + dy * dy + dz * dz < r * r;
	}

	private static boolean leverOff(Minecraft mc, int[] l) {
		var st = mc.level.getBlockState(new BlockPos(l[0], l[1], l[2]));
		return Puzzles.block(mc, l).equals("lever") && st.toString().contains("powered=false");
	}

	private static void simonTick(Minecraft mc) {
		boolean buttons = false;
		for (int y = 120; y <= 123; y++)
			for (int z = 92; z <= 95; z++)
				if (Puzzles.block(mc, new int[]{SIMON_X - 1, y, z}).equals("stone_button")) buttons = true;
		if (buttonsWereThere && !buttons) {                                // a new round is being shown
			simon.clear();
			simonClicked.clear();
		}
		buttonsWereThere = buttons;
		Set<Long> lit = new HashSet<>();
		for (int y = 120; y <= 123; y++)
			for (int z = 92; z <= 95; z++)
				if (Puzzles.block(mc, new int[]{SIMON_X, y, z}).equals("sea_lantern")) {
					long k = key(SIMON_X, y, z);
					lit.add(k);
					if (!lastLit.contains(k)) simon.add(new int[]{SIMON_X, y, z});
				}
		lastLit = lit;
		if (buttons && !nextSimon().isEmpty()) status = "Simon Says: press the green button, then the yellow one";
		else if (!buttons) status = "Simon Says: watch the lanterns";
	}

	/** The next two buttons to press. */
	private static List<int[]> nextSimon() {
		List<int[]> out = new ArrayList<>();
		for (int[] l : simon) {
			int[] b = {l[0] - 1, l[1], l[2]};
			if (simonClicked.contains(key(b[0], b[1], b[2]))) continue;
			out.add(b);
			if (out.size() == 2) break;
		}
		return out;
	}

	private static void arrowTick(Minecraft mc) {
		AABB area = new AABB(-3, 120, 75, -1, 125, 80);
		List<ItemFrame> frames = mc.level.getEntitiesOfClass(ItemFrame.class, area);
		char[] grid = new char[25];
		java.util.Arrays.fill(grid, ' ');
		Map<Integer, ItemFrame> byCell = new HashMap<>();
		for (ItemFrame f : frames) {
			int y = (int) Math.floor(f.getY()), z = (int) Math.floor(f.getZ());
			int r = ARROW_TOP - y, c = ARROW_LEFT_Z - z;
			if (r < 0 || r > 4 || c < 0 || c > 4) continue;
			String id = String.valueOf(f.getItem().getItem());
			grid[r * 5 + c] = id.endsWith("lime_wool") ? 'S' : id.endsWith("red_wool") ? 'E' : id.endsWith("arrow") ? 'A' : ' ';
			byCell.put(r * 5 + c, f);
		}
		int[] want = solveWall(grid);
		int total = 0;
		for (Map.Entry<Integer, ItemFrame> e : byCell.entrySet()) {
			int w = want[e.getKey()];
			if (w < 0 || grid[e.getKey()] != 'A') continue;
			int clicks = Math.floorMod(w - e.getValue().getRotation(), 8);
			if (clicks == 0) continue;
			ItemFrame f = e.getValue();
			arrowClicks.put(key((int) Math.floor(f.getX()), (int) Math.floor(f.getY()), (int) Math.floor(f.getZ())), clicks);
			total += clicks;
		}
		if (total > 0) status = "Arrow Align: " + total + " clicks left (the number on each arrow)";
	}

	/** You used a block (from the use-block event): note Simon Says buttons. */
	static void onUse(BlockPos pos) {
		if (pos.getX() == SIMON_START[0] && pos.getY() == SIMON_START[1] && pos.getZ() == SIMON_START[2]) {
			simon.clear();
			simonClicked.clear();
			return;
		}
		if (pos.getX() == SIMON_X - 1 && pos.getY() >= 120 && pos.getY() <= 123 && pos.getZ() >= 92 && pos.getZ() <= 95)
			simonClicked.add(key(pos.getX(), pos.getY(), pos.getZ()));
	}

	static void paint(Paint p, int w, int h) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || NefSecrets.screenOpen()) return;
		Score.paint(p, w, h);
		View hv = new View(p, mc, Waypoints.camera(mc), mc.player.getYRot(), mc.player.getXRot(), mc.options.fov().get(), w, h);
		Highlights.paint(hv);
		MetalDetector.paint(p, hv);
		PowderChest.paint(p, hv);
		CrystalMap.paint(p, w, h);
		String line = status != null ? status : Livid.status();
		if (line == null) return;
		int y0 = 136;                                                         // under the secrets and puzzle lines
		int tw = mc.font.width(line);
		p.fill(2, y0 - 2, 2 + tw + 6, y0 + 10, 0xB0000000);
		p.text(line, 5, y0, 0xFFFFAA00);
		View v = new View(p, mc, Waypoints.camera(mc), mc.player.getYRot(), mc.player.getXRot(), mc.options.fov().get(), w, h);
		Livid.paint(v);
		List<int[]> next = nextSimon();
		if (buttonsWereThere)
			for (int i = 0; i < next.size(); i++) {
				int[] b = next.get(i);
				v.dot(b[0] + 0.9, b[1] + 0.5, b[2] + 0.5, i == 0 ? View.GREEN : View.YELLOW, i == 0 ? "1" : "2");
			}
		for (int[] l : LEVERS) if (leverOff(mc, l)) v.dot(l[0] + 0.5, l[1] + 0.5, l[2] + 0.5, View.RED, null);
		for (int[] t : TARGETS)
			if (Puzzles.block(mc, t).equals("emerald_block")) v.dot(t[0] + 0.5, t[1] + 0.5, t[2] + 0.5, View.GREEN, "Shoot");
		for (Map.Entry<Long, Integer> e : arrowClicks.entrySet()) {
			BlockPos b = BlockPos.of(e.getKey());
			v.label(b.getX() + 0.5, b.getY() + 0.5, b.getZ() + 0.5, String.valueOf(e.getValue()),
					e.getValue() <= 2 ? View.GREEN : e.getValue() <= 4 ? View.YELLOW : View.RED);
		}
	}
}

/*
 * NEF Secrets - GPL-3.0, see LICENSE.
 * Puzzle rules (truthful Three Weirdos lines, the Teleport Maze "last unused pad" idea, the blaze order) follow
 * Skyblocker's solvers (LGPL-3.0, https://github.com/SkyblockerMod/Skyblocker); the code here is written for NEF.
 */
package dev.nefsecrets;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;

/**
 * Puzzle room helpers. They only show markers and chat lines; you do every click, shot and step.
 * <ul>
 * <li>Teleport Maze: pads you've used (and where they sent you) turn red; the last one left is the way out.</li>
 * <li>Three Weirdos: the NPC who tells the truth has the reward; says whose chest to open and marks it.</li>
 * <li>Higher or Lower: shows which blaze to shoot next, from their health.</li>
 * </ul>
 */
final class Puzzles {
	private Puzzles() {}

	static boolean enabled = true;

	// ---- Teleport Maze ----

	/** Pure: of the pads, the start/end two nearest the room's middle don't count; the last unused one is the exit. */
	static int[] exitPad(List<int[]> pads, Set<Long> used, double cx, double cz) {
		List<int[]> byCentre = new ArrayList<>(pads);
		byCentre.sort(Comparator.comparingDouble(p -> sq(p[0] + 0.5 - cx) + sq(p[2] + 0.5 - cz)));
		List<int[]> left = new ArrayList<>();
		for (int i = 2; i < byCentre.size(); i++) if (!used.contains(key(byCentre.get(i)))) left.add(byCentre.get(i));
		return left.size() == 1 ? left.get(0) : null;
	}

	/** Pure: the pad you were standing on (within 2 blocks), or null. */
	static int[] padAt(List<int[]> pads, double x, double z) {
		int[] best = null;
		double bd = 4;
		for (int[] p : pads) {
			double d = sq(p[0] + 0.5 - x) + sq(p[2] + 0.5 - z);
			if (d < bd) {
				bd = d;
				best = p;
			}
		}
		return best;
	}

	static long key(int[] p) {
		return BlockPos.asLong(p[0], p[1], p[2]);
	}

	private static double sq(double v) {
		return v * v;
	}

	private static String mazeRoom;
	private static final List<int[]> pads = new ArrayList<>();
	private static final Set<Long> used = new HashSet<>();
	private static double[] last;

	// ---- Three Weirdos ----

	static final Pattern TRUTH = Pattern.compile("^\\[NPC] ([A-Z][a-z]+): (?:The reward is(?: not in my chest!|n't in any of our chests\\.)"
			+ "|My chest (?:doesn't have the reward\\. We are all telling the truth\\.|has the reward and I'm telling the truth!)"
			+ "|At least one of them is lying, and the reward is not in [A-Z][a-z]+'s chest!"
			+ "|Both of them are telling the truth\\. Also, [A-Z][a-z]+ has the reward in their chest!)$");

	/** Pure: the truthful NPC's name if this chat line is one of the true statements. */
	static String truthful(String line) {
		Matcher m = TRUTH.matcher(line.replaceAll("§.", "").trim());
		return m.matches() ? m.group(1) : null;
	}

	private static volatile String weirdo;
	private static int[] weirdoChest;

	// ---- Higher or Lower ----

	/** Pure: a blaze nameplate's health ("…Blaze 1,234/3,000❤" → 3000), or -1. */
	static int blazeHealth(String name) {
		String n = name.replaceAll("§.", "");
		int slash = n.indexOf('/');
		if (!n.contains("Blaze") || slash < 0) return -1;
		String num = n.substring(slash + 1).replaceAll("[^0-9]", "");
		return num.isEmpty() ? -1 : Integer.parseInt(num);
	}

	private static final List<double[]> blazeOrder = new ArrayList<>();   // {x, y, z} next first

	// ---- game side ----

	static void onChat(Component msg) {
		if (!enabled || !"Three-Chests".equals(Scan.room)) return;
		String name = truthful(msg.getString());
		if (name == null) return;
		weirdo = name;
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			if (mc.player == null || mc.level == null) return;
			mc.player.displayClientMessage(Component.literal("§b[NEF Secrets] §fOpen §a" + name + "§f's chest."), false);
			AABB box = new AABB(mc.player.getX() - 32, mc.player.getY() - 8, mc.player.getZ() - 32, mc.player.getX() + 32,
					mc.player.getY() + 8, mc.player.getZ() + 32);
			for (ArmorStand a : mc.level.getEntitiesOfClass(ArmorStand.class, box)) {
				if (!a.getName().getString().replaceAll("§.", "").contains(name)) continue;
				int ax = (int) Math.floor(a.getX()), ay = (int) Math.floor(a.getY()), az = (int) Math.floor(a.getZ());
				for (int dx = -2; dx <= 2 && weirdoChest == null; dx++)              // the chest next to them
					for (int dz = -2; dz <= 2 && weirdoChest == null; dz++)
						for (int dy = -1; dy <= 1 && weirdoChest == null; dy++) {
							var st = mc.level.getBlockState(new BlockPos(ax + dx, ay + dy, az + dz));
							if (st.getBlock().getDescriptionId().endsWith(".chest")) weirdoChest = new int[]{ax + dx, ay + dy, az + dz};
						}
			}
		});
	}

	/** Every tick. */
	static void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null) return;
		String room = Scan.room;
		if (!"Three-Chests".equals(room)) {
			weirdo = null;
			weirdoChest = null;
		}
		double[] here = {mc.player.getX(), mc.player.getY(), mc.player.getZ()};
		if ("Teleport-Pad-Room".equals(room) && Scan.segments() != null) {
			String inst = room + Scan.segments().get(0)[0] + "," + Scan.segments().get(0)[1];
			if (!inst.equals(mazeRoom)) {                                       // new maze: find its pads
				mazeRoom = inst;
				pads.clear();
				used.clear();
				int[] c = Scan.segments().get(0);
				for (int x = c[0]; x <= c[0] + 30; x++)
					for (int z = c[1]; z <= c[1] + 30; z++)
						for (int y = 67; y <= 71; y++) {
							var st = mc.level.getBlockState(new BlockPos(x, y, z));
							if (st.getBlock().getDescriptionId().endsWith("end_portal_frame")) pads.add(new int[]{x, y, z});
						}
			}
			if (last != null && sq(here[0] - last[0]) + sq(here[2] - last[2]) > 16) {   // you just teleported
				int[] from = padAt(pads, last[0], last[2]), to = padAt(pads, here[0], here[2]);
				if (from != null) used.add(key(from));
				if (to != null) used.add(key(to));
			}
		} else {
			mazeRoom = null;
			pads.clear();
			used.clear();
		}
		last = here;
		blazeOrder.clear();
		if (room != null && room.startsWith("Blaze-Room")) {
			AABB box = new AABB(here[0] - 40, here[1] - 40, here[2] - 40, here[0] + 40, here[1] + 40, here[2] + 40);
			List<Object[]> b = new ArrayList<>();
			for (ArmorStand a : mc.level.getEntitiesOfClass(ArmorStand.class, box)) {
				int hp = blazeHealth(a.getName().getString());
				if (hp > 0) b.add(new Object[]{hp, new double[]{a.getX(), a.getY(), a.getZ()}});
			}
			if (b.size() >= 1) {
				b.sort(Comparator.comparingInt(o -> (int) o[0]));
				double[] lowest = (double[]) b.get(0)[1], highest = (double[]) b.get(b.size() - 1)[1];
				boolean down = highest[1] < 69;                                  // blazes below you: start from the top HP
				if (down) java.util.Collections.reverse(b);
				else if (!(lowest[1] > 69)) {
					// mixed heights: go by the room name
					if (room.endsWith("High")) java.util.Collections.reverse(b);
				}
				for (Object[] o : b) blazeOrder.add((double[]) o[1]);
			}
		}
	}

	static String status() {
		if (!enabled) return null;
		String room = Scan.room;
		if ("Teleport-Pad-Room".equals(room) && !pads.isEmpty()) {
			int[] exit = exitPad(pads, used, Scan.segments().get(0)[0] + 15.5, Scan.segments().get(0)[1] + 15.5);
			return exit != null ? "Teleport Maze: green pad is the way out" : "Teleport Maze: " + Math.max(0, pads.size() - 2 - used.size()) + " pads to rule out";
		}
		if ("Three-Chests".equals(room)) return weirdo == null ? "Three Weirdos: talk to them" : "Three Weirdos: open " + weirdo + "'s chest";
		if (room != null && room.startsWith("Blaze-Room") && !blazeOrder.isEmpty()) return "Blazes: shoot 1, then 2";
		return null;
	}

	/** Markers for the puzzle you're in. */
	static void paint(Paint p, Minecraft mc, double[] cam, double yaw, double pitch, double fov, int w, int h) {
		if (!enabled) return;
		String room = Scan.room;
		if ("Teleport-Pad-Room".equals(room) && !pads.isEmpty() && Scan.segments() != null) {
			int[] c = Scan.segments().get(0);
			int[] exit = exitPad(pads, used, c[0] + 15.5, c[1] + 15.5);
			for (int[] pad : pads) if (used.contains(key(pad))) dot(p, mc, cam, yaw, pitch, fov, w, h, pad[0] + 0.5, pad[1] + 1.1, pad[2] + 0.5, 0xFFFF5555, null);
			if (exit != null) dot(p, mc, cam, yaw, pitch, fov, w, h, exit[0] + 0.5, exit[1] + 1.1, exit[2] + 0.5, 0xFF55FF55, "Teleport here");
		}
		if ("Three-Chests".equals(room) && weirdoChest != null)
			dot(p, mc, cam, yaw, pitch, fov, w, h, weirdoChest[0] + 0.5, weirdoChest[1] + 0.5, weirdoChest[2] + 0.5, 0xFF55FF55, "Open this chest");
		if (room != null && room.startsWith("Blaze-Room")) {
			for (int i = 0; i < Math.min(2, blazeOrder.size()); i++) {
				double[] b = blazeOrder.get(i);
				dot(p, mc, cam, yaw, pitch, fov, w, h, b[0], b[1] - 1, b[2], i == 0 ? 0xFF55FF55 : 0xFFFFFF55, String.valueOf(i + 1));
			}
		}
	}

	private static void dot(Paint p, Minecraft mc, double[] cam, double yaw, double pitch, double fov, int w, int h, double x,
			double y, double z, int col, String label) {
		double[] sp = Waypoints.project(cam, yaw, pitch, fov, w, h, x, y, z);
		if (sp[2] <= 0.05 || sp[0] < 0 || sp[0] > w || sp[1] < 0 || sp[1] > h) return;
		int sx = (int) sp[0], sy = (int) sp[1];
		p.fill(sx - 5, sy - 5, sx + 5, sy + 5, 0xC0000000);
		p.fill(sx - 4, sy - 4, sx + 4, sy + 4, col);
		if (label != null) {
			int lw = mc.font.width(label);
			p.fill(sx - lw / 2 - 2, sy + 7, sx + lw / 2 + 2, sy + 17, 0xC0000000);
			p.text(label, sx - lw / 2, sy + 8, col);
		}
	}
}

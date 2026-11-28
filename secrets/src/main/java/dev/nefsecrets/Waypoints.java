/*
 * NEF Secrets - dungeon secret waypoints for Hypixel SkyBlock. GPL-3.0, see LICENSE.
 * The on-screen projection is from Not Enough Flips (MIT, sebastianSEEB).
 */
package dev.nefsecrets;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.Minecraft;

/** Draws the identified room's secrets on screen and ticks them off as you reach them. */
final class Waypoints {
	private Waypoints() {}

	static boolean enabled = true;
	/** room instance ("name@x,z") → secret numbers you've reached. */
	private static final Map<String, Set<Integer>> found = new HashMap<>();
	private static final Map<String, Set<String>> visited = new HashMap<>();   // un-numbered ones (fairy souls)
	private static double[] eye, prevEye;
	private static long tickAt;

	static int color(String category) {
		return switch (category) {
			case "chest" -> 0xFF02D5FA;
			case "item" -> 0xFF0240FA;
			case "bat" -> 0xFF8E4200;
			case "wither" -> 0xFF606060;
			case "lever" -> 0xFFFAD902;
			case "entrance" -> 0xFF00FF00;
			case "superboom" -> 0xFFFF0000;
			case "stonk" -> 0xFF9234EB;
			case "fairysoul" -> 0xFFFF55FF;
			default -> 0xFFBEFFFC;
		};
	}

	/** Secrets you pick up or open. Reaching one counts its number as found. */
	static boolean pickup(String category) {
		return switch (category) {
			case "chest", "item", "bat", "wither", "fairysoul" -> true;
			default -> false;
		};
	}

	/** Pure: a waypoint stays up until every secret it leads to is found. */
	static boolean shown(Rooms.Secret s, Set<Integer> foundNums, Set<String> visitedNames) {
		List<Integer> nums = Grid.numbers(s.name());
		if (nums.isEmpty()) return !visitedNames.contains(s.name());
		return !foundNums.containsAll(nums);
	}

	private static String instance() {
		int[] c = Scan.corner;
		return Scan.room + "@" + (c == null ? "?" : c[0] + "," + c[1]);
	}

	static int left() {
		List<Rooms.Secret> list = Rooms.SECRETS.get(Scan.room);
		if (list == null) return 0;
		Set<Integer> f = found.getOrDefault(instance(), Set.of());
		Set<Integer> all = new HashSet<>();
		for (Rooms.Secret s : list) all.addAll(Grid.numbers(s.name()));
		all.removeAll(f);
		return all.size();
	}

	static void resetFound() {
		found.clear();
		visited.clear();
	}

	/** Every tick: remember the camera, tick off secrets you're standing at. */
	static void tick(Minecraft mc) {
		if (mc.player == null) return;
		prevEye = eye;
		eye = new double[]{mc.player.getX(), mc.player.getEyeY(), mc.player.getZ()};
		tickAt = System.currentTimeMillis();
		String room = Scan.room;
		String dir = Scan.dir;
		int[] corner = Scan.corner;
		if (room == null || dir == null || corner == null) return;
		List<Rooms.Secret> list = Rooms.SECRETS.get(room);
		if (list == null) return;
		String key = instance();
		for (Rooms.Secret s : list) {
			if (!pickup(s.category())) continue;
			int[] w = Grid.toActual(s.x(), s.y(), s.z(), dir, corner);
			double dx = w[0] + 0.5 - mc.player.getX(), dy = w[1] + 0.5 - mc.player.getY(), dz = w[2] + 0.5 - mc.player.getZ();
			if (dx * dx + dy * dy + dz * dz > 2.5 * 2.5) continue;
			List<Integer> nums = Grid.numbers(s.name());
			if (nums.isEmpty()) visited.computeIfAbsent(key, k -> new HashSet<>()).add(s.name());
			else found.computeIfAbsent(key, k -> new HashSet<>()).addAll(nums);
		}
	}

	static void paint(Paint p, int w, int h) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || NefSecrets.screenOpen()) return;
		String status = Scan.status;
		if (status.isEmpty()) return;
		String room = Scan.room, dir = Scan.dir;
		int[] corner = Scan.corner;
		List<Rooms.Secret> list = room == null ? null : Rooms.SECRETS.get(room);
		String head = "Secrets: " + status + (list != null && dir != null ? " · " + left() + " left" : "");
		if (!enabled) head = "Secrets off (/nefsecrets on)";
		int tw = mc.font.width(head);
		int y0 = 112;
		p.fill(2, y0 - 2, 2 + tw + 6, y0 + 10, 0xB0000000);
		p.text(head, 5, y0, 0xFF55FFFF);
		if (!enabled || list == null || dir == null || corner == null) return;

		String key = instance();
		Set<Integer> f = found.getOrDefault(key, Set.of());
		Set<String> v = visited.getOrDefault(key, Set.of());
		double[] cam = camera(mc);
		double yaw = mc.player.getYRot(), pitch = mc.player.getXRot();
		double fov = mc.options.fov().get();
		for (Rooms.Secret s : list) {
			if (!shown(s, f, v)) continue;
			int[] wp = Grid.toActual(s.x(), s.y(), s.z(), dir, corner);
			double[] sp = project(cam, yaw, pitch, fov, w, h, wp[0] + 0.5, wp[1] + 0.5, wp[2] + 0.5);
			if (sp[2] <= 0.05 || sp[0] < 0 || sp[0] > w || sp[1] < 0 || sp[1] > h) continue;
			double dx = wp[0] + 0.5 - cam[0], dy = wp[1] + 0.5 - cam[1], dz = wp[2] + 0.5 - cam[2];
			double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
			int x = (int) sp[0], y = (int) sp[1], col = color(s.category());
			int r = dist < 16 ? 4 : 3;
			p.fill(x - r - 1, y - r - 1, x + r + 1, y + r + 1, 0xC0000000);
			p.fill(x - r, y - r, x + r, y + r, col);
			String t = s.name() + " " + Math.round(dist) + "m";
			int lw = mc.font.width(t);
			p.fill(x - lw / 2 - 2, y + r + 2, x + lw / 2 + 2, y + r + 12, 0xC0000000);
			p.text(t, x - lw / 2, y + r + 3, col);
		}
	}

	private static double[] camera(Minecraft mc) {
		double[] e = eye, pe = prevEye;
		if (e == null) return new double[]{mc.player.getX(), mc.player.getEyeY(), mc.player.getZ()};
		if (pe == null) return e;
		double t = Math.max(0, Math.min(1, (System.currentTimeMillis() - tickAt) / 50.0));
		return new double[]{pe[0] + (e[0] - pe[0]) * t, pe[1] + (e[1] - pe[1]) * t, pe[2] + (e[2] - pe[2]) * t};
	}

	/** World point → screen {x, y, depth} (from Not Enough Flips' fairy soul markers). */
	static double[] project(double[] cam, double yaw, double pitch, double fov, int w, int h, double px, double py, double pz) {
		double ya = Math.toRadians(yaw), pa = Math.toRadians(pitch);
		double fx = -Math.sin(ya) * Math.cos(pa), fy = -Math.sin(pa), fz = Math.cos(ya) * Math.cos(pa);
		double rx = -Math.cos(ya), ry = 0, rz = -Math.sin(ya);
		double ux = ry * fz - rz * fy, uy = rz * fx - rx * fz, uz = rx * fy - ry * fx;
		double dx = px - cam[0], dy = py - cam[1], dz = pz - cam[2];
		double depth = dx * fx + dy * fy + dz * fz, sx = dx * rx + dy * ry + dz * rz, sy = dx * ux + dy * uy + dz * uz;
		double f = (h / 2.0) / Math.tan(Math.toRadians(fov) / 2);
		if (depth <= 0.05) return new double[]{-1, -1, depth};
		return new double[]{w / 2.0 + sx / depth * f, h / 2.0 - sy / depth * f, depth};
	}
}

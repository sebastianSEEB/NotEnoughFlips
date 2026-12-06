/*
 * NEF Secrets - dungeon secret waypoints for Hypixel SkyBlock. GPL-3.0, see LICENSE.
 * The on-screen projection is from Not Enough Flips (MIT, sebastianSEEB).
 */
package dev.nefsecrets;

import java.util.ArrayList;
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
	/** false = only the next step (default); true = every secret in the room. */
	static boolean showAll = false;
	/** You carry Superboom / Infinityboom TNT (checked every second); without it, superboom paths are skipped. */
	static volatile boolean hasTnt = true;
	/** You're holding a Dungeonbreaker (checked every few ticks): every stonk spot in the room is marked. */
	static volatile boolean holdingBreaker;
	/** room instance → waypoint indexes you've walked past (path steps: levers, entrances, stonks…). */
	private static final Map<String, Set<Integer>> passed = new HashMap<>();
	/** room instance → spots seen solid, so a later "air" there means it was blown, mined or taken. */
	private static final Map<String, Set<Integer>> solid = new HashMap<>();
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

	/**
	 * Pure: index of the one waypoint to show: the first step (in the data's order) towards the lowest-numbered
	 * secret you haven't got, skipping steps you've already passed. -1 = nothing left in this room.
	 */
	static int next(List<Rooms.Secret> list, Set<Integer> foundNums, Set<String> visitedNames, Set<Integer> passedSteps) {
		return next(list, foundNums, visitedNames, passedSteps, Set.of());
	}

	/** Pure: the stonk spots (walls to break into a secret's path) you haven't gone through yet, by index. */
	static List<Integer> breakSpots(List<Rooms.Secret> list, Set<Integer> passedSteps) {
		List<Integer> out = new ArrayList<>();
		for (int i = 0; i < list.size(); i++)
			if (list.get(i).category().equals("stonk") && !passedSteps.contains(i)) out.add(i);
		return out;
	}

	/** Pure: secret numbers whose path has a superboom wall (need TNT). */
	static Set<Integer> needTnt(List<Rooms.Secret> list) {
		Set<Integer> out = new HashSet<>();
		for (Rooms.Secret s : list) if (s.category().equals("superboom")) out.addAll(Grid.numbers(s.name()));
		return out;
	}

	/** Secrets that count towards the score: chests, items, bats, wither essence (not fairy souls or path steps). */
	static boolean countsForScore(String category) {
		return switch (category) {
			case "chest", "item", "bat", "wither" -> true;
			default -> false;
		};
	}

	/**
	 * Pure: the one waypoint to show, going for the cheapest secret first: path steps still ahead of it (levers,
	 * entrances, stonks, superbooms) count 15 each, plus how far away its next step is. Only real secrets (which
	 * are what the S+ secret % counts), never fairy souls. -1 = none left.
	 * @param dist distance from you to a waypoint
	 */
	static int cheapest(List<Rooms.Secret> list, Set<Integer> foundNums, Set<Integer> passedSteps, Set<Integer> skip,
			java.util.function.ToDoubleFunction<Rooms.Secret> dist) {
		Set<Integer> targets = new java.util.TreeSet<>();
		for (Rooms.Secret s : list)
			if (countsForScore(s.category()))
				for (int n : Grid.numbers(s.name())) if (!foundNums.contains(n) && !skip.contains(n)) targets.add(n);
		int best = -1;
		double bestCost = Double.MAX_VALUE;
		for (int n : targets) {
			int steps = 0, first = -1, last = -1;
			for (int i = 0; i < list.size(); i++) {
				if (!Grid.numbers(list.get(i).name()).contains(n)) continue;
				last = i;
				if (passedSteps.contains(i)) continue;
				if (first < 0) first = i;
				if (!countsForScore(list.get(i).category())) steps++;
			}
			int at = first >= 0 ? first : last;
			if (at < 0) continue;
			double cost = steps * 15 + dist.applyAsDouble(list.get(at));
			if (cost < bestCost) {
				bestCost = cost;
				best = at;
			}
		}
		return best;
	}

	/** As above, leaving out the secrets in skip (e.g. the ones you'd need TNT for). */
	static int next(List<Rooms.Secret> list, Set<Integer> foundNums, Set<String> visitedNames, Set<Integer> passedSteps,
			Set<Integer> skip) {
		int target = Integer.MAX_VALUE;
		for (Rooms.Secret s : list)
			for (int n : Grid.numbers(s.name())) if (!foundNums.contains(n) && !skip.contains(n)) target = Math.min(target, n);
		if (target != Integer.MAX_VALUE) {
			int last = -1;
			for (int i = 0; i < list.size(); i++) {
				if (!Grid.numbers(list.get(i).name()).contains(target)) continue;
				last = i;
				if (!passedSteps.contains(i)) return i;
			}
			return last;                                                        // all steps passed: keep the secret itself
		}
		for (int i = 0; i < list.size(); i++) {                                 // un-numbered extras (a fairy soul)
			Rooms.Secret s = list.get(i);
			if (Grid.numbers(s.name()).isEmpty() && pickup(s.category()) && !visitedNames.contains(s.name())) return i;
		}
		return -1;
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
		for (Rooms.Secret s : list) if (countsForScore(s.category())) all.addAll(Grid.numbers(s.name()));
		all.removeAll(f);
		if (!hasTnt) all.removeAll(needTnt(list));
		return all.size();
	}

	static void resetFound() {
		found.clear();
		visited.clear();
		passed.clear();
		solid.clear();
	}

	/** Every tick: remember the camera, tick off secrets you're standing at. */
	private static int tntTick;

	static void tick(Minecraft mc) {
		if (mc.player == null) return;
		if (tntTick % 5 == 0) {                                                 // holding a Dungeonbreaker?
			var hand = mc.player.getMainHandItem();
			holdingBreaker = hand != null && !hand.isEmpty() && hand.getHoverName().getString().contains("Dungeonbreaker");
		}
		if (++tntTick % 20 == 0) {                                              // carrying any boom TNT?
			boolean tnt = false;
			for (int i = 0; i < 36 && !tnt; i++) {
				var st = mc.player.getInventory().getItem(i);
				if (st == null || st.isEmpty()) continue;
				String nm = st.getHoverName().getString();
				tnt = nm.contains("Superboom TNT") || nm.contains("Infinityboom TNT");
			}
			hasTnt = tnt;
		}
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
		for (int i = 0; i < list.size(); i++) {
			Rooms.Secret s = list.get(i);
			int[] w = Grid.toActual(s.x(), s.y(), s.z(), dir, corner);
			double dx = w[0] + 0.5 - mc.player.getX(), dy = w[1] + 0.5 - mc.player.getY(), dz = w[2] + 0.5 - mc.player.getZ();
			if (dx * dx + dy * dy + dz * dz > 2.5 * 2.5) continue;
			passed.computeIfAbsent(key, k -> new HashSet<>()).add(i);
			if (!pickup(s.category())) continue;
			List<Integer> nums = Grid.numbers(s.name());
			if (nums.isEmpty()) visited.computeIfAbsent(key, k -> new HashSet<>()).add(s.name());
			else found.computeIfAbsent(key, k -> new HashSet<>()).addAll(nums);
		}
	}

	/** What the world shows about a secret: someone else may have got it. */
	enum Seen { NOTHING, TAKEN, STEP_DONE }

	/**
	 * Pure: how a secret looks now → whether it's been taken (or its path step done) by anyone.
	 * @param block   modern block name at the spot ("chest", "lever", "air"…)
	 * @param state   block state text (for "powered=true")
	 * @param lidOpen a chest lid is open right now
	 * @param itemNear an item is lying there (null = too far away to tell)
	 */
	static Seen judge(String category, String block, String state, boolean lidOpen, Boolean itemNear) {
		return switch (category) {
			case "chest" -> lidOpen ? Seen.TAKEN : Seen.NOTHING;
			case "wither" -> block.equals("air") ? Seen.TAKEN : Seen.NOTHING;
			case "item" -> Boolean.FALSE.equals(itemNear) ? Seen.TAKEN : Seen.NOTHING;
			case "lever" -> block.equals("lever") && state.contains("powered=true") ? Seen.STEP_DONE : Seen.NOTHING;
			case "superboom", "stonk" -> block.equals("air") ? Seen.STEP_DONE : Seen.NOTHING;
			default -> Seen.NOTHING;                                            // bats fly off; entrances don't change
		};
	}

	/** Every half second: ticks off what teammates have already got in this room. */
	static void observe(Minecraft mc) {
		if (mc.player == null || mc.level == null) return;
		String room = Scan.room, dir = Scan.dir;
		int[] corner = Scan.corner;
		if (room == null || dir == null || corner == null) return;
		List<Rooms.Secret> list = Rooms.SECRETS.get(room);
		if (list == null) return;
		String key = instance();
		for (int i = 0; i < list.size(); i++) {
			Rooms.Secret s = list.get(i);
			int[] w = Grid.toActual(s.x(), s.y(), s.z(), dir, corner);
			net.minecraft.core.BlockPos bp = new net.minecraft.core.BlockPos(w[0], w[1], w[2]);
			if (!mc.level.hasChunkAt(bp)) continue;
			var st = mc.level.getBlockState(bp);
			String id = st.getBlock().getDescriptionId();
			String name = id.substring(id.lastIndexOf('.') + 1);
			Set<Integer> sol = solid.computeIfAbsent(key, k -> new HashSet<>());
			if (st.isAir()) name = sol.contains(i) ? "air" : "unknown";      // only counts if it was there before
			else sol.add(i);
			boolean lid = false;
			if (s.category().equals("chest") && mc.level.getBlockEntity(bp) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity c)
				lid = c.getOpenNess(1f) > 0.05f;
			Boolean item = null;
			if (s.category().equals("item")) {
				double dx = w[0] + 0.5 - mc.player.getX(), dz = w[2] + 0.5 - mc.player.getZ();
				if (dx * dx + dz * dz < 20 * 20) {                              // close enough that the game shows items
					var box = new net.minecraft.world.phys.AABB(w[0] - 1.5, w[1] - 1.5, w[2] - 1.5, w[0] + 2.5, w[1] + 2.5, w[2] + 2.5);
					item = !mc.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box).isEmpty();
				}
			}
			switch (judge(s.category(), name, st.toString(), lid, item)) {
				case TAKEN -> {
					List<Integer> nums = Grid.numbers(s.name());
					if (nums.isEmpty()) visited.computeIfAbsent(key, k -> new HashSet<>()).add(s.name());
					else found.computeIfAbsent(key, k -> new HashSet<>()).addAll(nums);
				}
				case STEP_DONE -> passed.computeIfAbsent(key, k -> new HashSet<>()).add(i);
				default -> {}
			}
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
		String pct = Progress.summary();
		boolean sPlus = Progress.done();
		String head;
		if (!enabled) head = "Secrets off (/nefsecrets on)";
		else if (sPlus) head = "Secrets " + pct + " ✔ enough for S+";
		else {
			Set<Integer> tnt = !hasTnt && list != null ? needTnt(list) : Set.of();
			if (!tnt.isEmpty() && dir != null) {
				Set<Integer> rest = new HashSet<>(tnt);
				rest.removeAll(found.getOrDefault(instance(), Set.of()));
				tnt = rest;
			}
			head = "Secrets" + (pct.isEmpty() ? "" : " " + pct) + " · " + status
					+ (list != null && dir != null ? " · " + left() + " left" + (tnt.isEmpty() ? "" : " (+" + tnt.size() + " need TNT)") : "");
		}
		int tw = mc.font.width(head);
		int y0 = 112;
		p.fill(2, y0 - 2, 2 + tw + 6, y0 + 10, 0xB0000000);
		p.text(head, 5, y0, sPlus ? 0xFF55FF55 : 0xFF55FFFF);
		double[] cam = camera(mc);
		double yaw = mc.player.getYRot(), pitch = mc.player.getXRot();
		double fov = mc.options.fov().get();
		String puzzle = Puzzles.status();
		if (puzzle != null) {                                                   // puzzle rooms: their own line and markers
			int pw = mc.font.width(puzzle);
			p.fill(2, y0 + 10, 2 + pw + 6, y0 + 22, 0xB0000000);
			p.text(puzzle, 5, y0 + 12, 0xFFFFAA00);
		}
		Puzzles.paint(p, mc, cam, yaw, pitch, fov, w, h);
		if (enabled && holdingBreaker && list != null && dir != null && corner != null) {   // Dungeonbreaker in hand
			List<Integer> spots = breakSpots(list, passed.getOrDefault(instance(), Set.of()));
			String line = spots.isEmpty() ? "Dungeonbreaker: nothing to break in this room"
					: "Dungeonbreaker: break the purple spot" + (spots.size() == 1 ? "" : "s (" + spots.size() + ")") + " for a shortcut";
			int by = y0 + (puzzle != null ? 24 : 12);
			p.fill(2, by - 2, 2 + mc.font.width(line) + 6, by + 10, 0xB0000000);
			p.text(line, 5, by, 0xFFB06CFF);
			for (int i : spots) marker(p, mc, list.get(i), dir, corner, cam, yaw, pitch, fov, w, h, false);
		}
		if (!enabled || (sPlus && !showAll) || list == null || dir == null || corner == null) return;

		String key = instance();
		Set<Integer> f = found.getOrDefault(key, Set.of());
		Set<String> v = visited.getOrDefault(key, Set.of());
		Set<Integer> skip = hasTnt ? Set.of() : needTnt(list);
		if (showAll) {
			for (int i = 0; i < list.size(); i++) {
				Rooms.Secret s = list.get(i);
				if (!shown(s, f, v)) continue;
				if (!hasTnt && (s.category().equals("superboom") || !java.util.Collections.disjoint(Grid.numbers(s.name()), skip)
						&& skip.containsAll(Grid.numbers(s.name())))) continue;
				marker(p, mc, s, dir, corner, cam, yaw, pitch, fov, w, h, false);
			}
			return;
		}
		final double[] me = cam;
		int n = cheapest(list, f, passed.getOrDefault(key, Set.of()), skip, sec -> {
			int[] wp = Grid.toActual(sec.x(), sec.y(), sec.z(), dir, corner);
			double dx = wp[0] + 0.5 - me[0], dy = wp[1] + 0.5 - me[1], dz = wp[2] + 0.5 - me[2];
			return Math.sqrt(dx * dx + dy * dy + dz * dz);
		});
		if (n >= 0) marker(p, mc, list.get(n), dir, corner, cam, yaw, pitch, fov, w, h, true);
	}

	/** One waypoint; the "next" one stays on screen, pinned to the edge with an arrow when you're not facing it. */
	private static void marker(Paint p, Minecraft mc, Rooms.Secret s, String dir, int[] corner, double[] cam, double yaw,
			double pitch, double fov, int w, int h, boolean pin) {
		int[] wp = Grid.toActual(s.x(), s.y(), s.z(), dir, corner);
		double px = wp[0] + 0.5, py = wp[1] + 0.5, pz = wp[2] + 0.5;
		double[] sp = project(cam, yaw, pitch, fov, w, h, px, py, pz);
		boolean on = sp[2] > 0.05 && sp[0] >= 0 && sp[0] <= w && sp[1] >= 0 && sp[1] <= h;
		if (!on && !pin) return;
		double dx = px - cam[0], dy = py - cam[1], dz = pz - cam[2];
		double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
		int col = color(s.category());
		String t = s.name() + " " + Math.round(dist) + "m" + (dy > 3 ? " ↑" : dy < -3 ? " ↓" : "");
		int x, y;
		if (on) {
			x = (int) sp[0];
			y = (int) sp[1];
		} else {                                                                // off screen: point to it from the edge
			double[] d = direction(cam, yaw, pitch, px, py, pz);
			double len = Math.max(1e-6, Math.hypot(d[0], d[1]));
			double ex = d[0] / len, ey = d[1] / len;
			double sc = Math.min((w / 2.0 - 30) / Math.max(1e-6, Math.abs(ex)), (h / 2.0 - 24) / Math.max(1e-6, Math.abs(ey)));
			x = (int) (w / 2.0 + ex * sc);
			y = (int) (h / 2.0 + ey * sc);
			t = (Math.abs(ex) > Math.abs(ey) ? (ex > 0 ? "→ " : "← ") : (ey > 0 ? "↓ " : "↑ ")) + t;
		}
		int r = 4;
		p.fill(x - r - 1, y - r - 1, x + r + 1, y + r + 1, 0xC0000000);
		p.fill(x - r, y - r, x + r, y + r, col);
		int lw = mc.font.width(t);
		int lx = Math.max(2, Math.min(w - lw - 2, x - lw / 2));
		p.fill(lx - 2, y + r + 2, lx + lw + 2, y + r + 12, 0xC0000000);
		p.text(t, lx, y + r + 3, col);
	}

	/** Screen-space direction {right, down} to a point, also when it's behind you. */
	private static double[] direction(double[] cam, double yaw, double pitch, double px, double py, double pz) {
		double ya = Math.toRadians(yaw), pa = Math.toRadians(pitch);
		double fx = -Math.sin(ya) * Math.cos(pa), fy = -Math.sin(pa), fz = Math.cos(ya) * Math.cos(pa);
		double rx = -Math.cos(ya), rz = -Math.sin(ya);
		double ux = -rz * fy, uy = rz * fx - rx * fz, uz = rx * fy;
		double dx = px - cam[0], dy = py - cam[1], dz = pz - cam[2];
		double sx = dx * rx + dz * rz, sy = dx * ux + dy * uy + dz * uz;
		double depth = dx * fx + dy * fy + dz * fz;
		if (depth < 0 && Math.abs(sx) < 1e-3) sx = 1;                       // straight behind: say "turn right"
		return new double[]{sx, -sy};
	}

	static double[] camera(Minecraft mc) {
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

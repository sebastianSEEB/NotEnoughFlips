/* NEF Secrets - GPL-3.0, see LICENSE. */
package dev.nefsecrets;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;

/**
 * Nucleus run helper for the Crystal Hollows: which of the five crystals you have (from the tab list), where to get the
 * rest, and pins on the map for each crystal's structure once you've walked into it (they move every lobby).
 */
final class Nucleus {
	private Nucleus() {}

	static boolean enabled = true;

	/** {crystal, structure as the sidebar names it, how to get it, argb}. */
	static final String[][] CRYSTALS = {
			{"Jade", "Mines of Divan", "Metal Detector → 4 Scavenged items → the Keepers", "FF55FF55"},
			{"Amber", "Goblin Queen's Den", "Goblin Egg → King Yolkar, then the den", "FFFFAA00"},
			{"Topaz", "Khazad-dûm", "help kill Bal (Magma Fields)", "FFFFFF55"},
			{"Sapphire", "Lost Precursor City", "6 Automaton Parts → Professor Robot", "FF5599FF"},
			{"Amethyst", "Jungle Temple", "Jungle Key → Door Guardian, then the parkour", "FFCC66FF"}};

	enum State { MISSING, FOUND, PLACED, UNKNOWN }

	static final Map<String, State> state = new HashMap<>();
	/** Structure pins this lobby: crystal → {x, z}. */
	static final Map<String, int[]> pins = new HashMap<>();
	static String area = "";
	private static Object level;

	/** Pure: a crystal's state from its tab line ("Jade: ✔ Placed", "Amber: ✖ Not Found", …), or null if it isn't one. */
	static State parse(String line, String crystal) {
		String s = line.replaceAll("§.", "").trim();
		if (!s.startsWith(crystal + ":")) return null;
		String rest = s.substring(crystal.length() + 1).toLowerCase();
		if (rest.contains("placed")) return State.PLACED;
		if (rest.contains("not found") || rest.contains("missing")) return State.MISSING;
		if (rest.contains("found")) return State.FOUND;
		return State.MISSING;
	}

	/** Pure: what to do next. */
	static String next(Map<String, State> st) {
		int placed = 0, found = 0, known = 0;
		for (String[] c : CRYSTALS) {
			State s = st.getOrDefault(c[0], State.UNKNOWN);
			if (s != State.UNKNOWN) known++;
			if (s == State.PLACED) placed++;
			else if (s == State.FOUND) found++;
		}
		if (known == 0) return "Nucleus run (crystal status not in tab list)";
		if (placed == 5) return "Nucleus run done ✔";
		if (placed + found == 5) return "All 5 crystals! Place them at the Nucleus";
		return "Nucleus run · " + (placed + found) + "/5 crystals";
	}

	/** Once a second, in the Crystal Hollows. */
	static void tick(Minecraft mc) {
		if (mc.level != level) {
			level = mc.level;
			pins.clear();
			state.clear();
		}
		if (!enabled || !CrystalMap.inHollows || mc.player == null) return;
		var conn = mc.getConnection();
		if (conn != null)
			for (var info : conn.getListedOnlinePlayers()) {
				Component c = info.getTabListDisplayName();
				if (c == null) continue;
				String line = c.getString();
				for (String[] cr : CRYSTALS) {
					State s = parse(line, cr[0]);
					if (s != null) state.put(cr[0], s);
				}
			}
		area = sidebarArea(mc);
		for (String[] cr : CRYSTALS)
			if (area.equals(cr[1]) && !pins.containsKey(cr[0]))
				pins.put(cr[0], new int[]{(int) mc.player.getX(), (int) mc.player.getZ()});
	}

	/** Pure: the sidebar location line "⏣ Jungle Temple" → "Jungle Temple". */
	static String areaOf(String line) {
		String s = line.replaceAll("§.", "").trim();
		int i = s.indexOf('⏣');
		return i < 0 ? null : s.substring(i + 1).trim();
	}

	private static String sidebarArea(Minecraft mc) {
		Scoreboard sb = mc.level.getScoreboard();
		Objective obj = sb.getDisplayObjective(DisplaySlot.SIDEBAR);
		if (obj == null) return "";
		for (ScoreHolder holder : sb.getTrackedPlayers()) {
			if (!sb.listPlayerScores(holder).containsKey(obj)) continue;
			PlayerTeam team = sb.getPlayersTeam(holder.getScoreboardName());
			if (team == null) continue;
			String a = areaOf(team.getPlayerPrefix().getString() + team.getPlayerSuffix().getString());
			if (a != null) return a;
		}
		return "";
	}

	/** The checklist beside the map: starting at x, or ending at x when leftOf (map in a right-hand corner). */
	static void paint(Paint p, int x, int yBottom, boolean leftOf) {
		Minecraft mc = Minecraft.getInstance();
		if (!enabled || !CrystalMap.inHollows) return;
		int y = yBottom - 6 * 11;
		String head = next(state);
		int w = mc.font.width(head);
		for (String[] c : CRYSTALS) w = Math.max(w, mc.font.width(line(c)));
		if (leftOf) x -= w;
		p.fill(x - 3, y - 3, x + w + 3, yBottom + 1, 0xB0000000);
		p.text(head, x, y, 0xFF55FFFF);
		for (String[] c : CRYSTALS) {
			y += 11;
			State s = state.getOrDefault(c[0], State.UNKNOWN);
			int col = s == State.PLACED ? 0xFF55AA55 : s == State.FOUND ? 0xFFFFFF55 : (int) Long.parseLong(c[3], 16);
			p.text(line(c), x, y, col);
		}
	}

	private static String line(String[] c) {
		State s = state.getOrDefault(c[0], State.UNKNOWN);
		if (s == State.PLACED) return "✔ " + c[0] + " placed";
		if (s == State.FOUND) return "◆ " + c[0] + " found, take it to the Nucleus";
		return "✖ " + c[0] + " · " + c[1] + (pins.containsKey(c[0]) ? " (pinned)" : "") + ": " + c[2];
	}
}

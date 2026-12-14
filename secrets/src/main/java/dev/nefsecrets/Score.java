/*
 * NEF Secrets - GPL-3.0, see LICENSE.
 * Dungeon score estimate. The formula (skill, exploration, speed and bonus parts, each floor's secret share and time
 * limit) follows Skyblocker's DungeonScore (LGPL-3.0, https://github.com/SkyblockerMod/Skyblocker); the code here is
 * written for NEF. It's an estimate: Hypixel doesn't show the score until the run ends.
 */
package dev.nefsecrets;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;

/** Works out the run's score as it goes, so you know whether you're on track for S+ (300). */
final class Score {
	private Score() {}

	/** Pure: {secret % for full exploration points, time limit in seconds} per floor. */
	static int[] floorRules(String floor) {
		return switch (floor) {
			case "E" -> new int[]{30, 1200};
			case "F1", "F2", "F3" -> new int[]{floor.equals("F1") ? 30 : floor.equals("F2") ? 40 : 50, 600};
			case "F4" -> new int[]{60, 720};
			case "F5" -> new int[]{70, 600};
			case "F6" -> new int[]{85, 720};
			case "F7", "M7" -> new int[]{100, 840};
			case "M6" -> new int[]{100, 600};
			case "M1", "M2", "M3", "M4", "M5" -> new int[]{100, 480};
			default -> null;
		};
	}

	/** Everything the score depends on. */
	record Run(String floor, int completedRooms, double clearedPct, double secretsPct, int puzzlesUnfinished, int deaths,
			int crypts, boolean mimic, boolean prince, boolean bloodDone, boolean inBoss, int seconds) {}

	/** Pure: {skill, explore, speed, bonus, total}. */
	static int[] score(Run r) {
		int[] rules = floorRules(r.floor);
		if (rules == null) return new int[]{0, 0, 0, 0, 0};
		boolean entrance = r.floor.equals("E");
		int total = r.clearedPct <= 0 ? 0 : (int) Math.round(r.completedRooms / (r.clearedPct / 100.0));
		int extra = !r.bloodDone ? (entrance ? 1 : 2) : (!r.inBoss && !entrance ? 1 : 0);
		int rooms = r.completedRooms + extra;
		int skillRooms = total == 0 ? 0 : clamp((int) (80.0 * rooms / total), 0, 80);
		int skill = 20 + clamp(skillRooms - 10 * r.puzzlesUnfinished - 2 * r.deaths, 0, 80);
		int exploreRooms = total == 0 ? 0 : clamp((int) (60.0 * rooms / total), 0, 60);
		int secrets = clamp((int) (40 * Math.min(rules[0], r.secretsPct) / rules[0]), 0, 40);
		int explore = exploreRooms + secrets;
		int speed = speed(r.seconds, rules[1]);
		boolean mimicFloor = r.floor.endsWith("6") || r.floor.endsWith("7");
		int bonus = clamp(r.crypts, 0, 5) + (mimicFloor && (r.mimic || r.secretsPct >= 100) ? 2 : 0) + (r.prince ? 1 : 0);
		int[] out = {skill, explore, speed, bonus, 0};
		if (entrance) for (int i = 0; i < 4; i++) out[i] = Math.round(out[i] * 0.7f);
		out[4] = out[0] + out[1] + out[2] + out[3];
		return out;
	}

	/** Pure: the speed part, 100 within the floor's time limit and less the further past it. */
	static int speed(int seconds, int limit) {
		if (seconds < limit) return 100;
		double past = (double) (seconds - limit) / limit * 100;
		if (past < 20) return 100 - (int) past / 2;
		if (past < 40) return 100 - (int) (10 + (past - 20) / 4);
		if (past < 50) return 100 - (int) (15 + (past - 40) / 5);
		if (past < 60) return 100 - (int) (17 + (past - 50) / 6);
		return clamp(100 - (int) (18 + 2.0 / 3.0 + (past - 60) / 7), 0, 100);
	}

	/** Pure: the letter for a score. */
	static String grade(int s) {
		return s >= 300 ? "S+" : s >= 270 ? "S" : s >= 230 ? "A" : s >= 160 ? "B" : s >= 100 ? "C" : "D";
	}

	private static int clamp(int v, int lo, int hi) {
		return Math.max(lo, Math.min(hi, v));
	}

	// ---- reading the run ----

	private static final Pattern CLEARED = Pattern.compile("Cleared: (\\d+)%.*");
	private static final Pattern ROOMS = Pattern.compile("\\s*Completed Rooms: (\\d+)");
	private static final Pattern CRYPTS = Pattern.compile("\\s*Crypts: (\\d+)");
	private static final Pattern PUZZLE = Pattern.compile("\\s*[^:\\[]+: \\[(.)\\].*");

	private static long startedAt;
	private static int deaths, completedRooms, crypts, puzzlesUnfinished;
	private static double cleared, secretsSeen;
	private static boolean mimic, prince, bloodDone, inBoss;
	private static String floor = "";
	private static int[] last;
	private static Run lastRun;
	private static int away;
	/** Milestone banners: the one on show and when it went up; each fires once per run. */
	private static String banner;
	private static long bannerAt;
	private static boolean saidS, saidSPlus;

	static void reset() {
		startedAt = 0;
		deaths = completedRooms = crypts = puzzlesUnfinished = 0;
		cleared = 0;
		secretsSeen = 0;
		mimic = prince = bloodDone = inBoss = false;
		floor = "";
		last = null;
		lastRun = null;
		away = 0;
		banner = null;
		saidS = saidSPlus = false;
	}

	/** Pure: the banner to show when the score crosses a milestone, or null. {saidS, saidSPlus} are updated. */
	static String milestone(int score, boolean[] said) {
		if (score >= 300 && !said[1]) {
			said[0] = said[1] = true;
			return "S+ reached! (300)";
		}
		if (score >= 270 && !said[0]) {
			said[0] = true;
			return "S reached! (270)";
		}
		return null;
	}

	static void onChat(String raw) {
		String s = raw.replaceAll("§.", "");
		if (s.equals("[NPC] Mort: Here, I found this map when I first entered the dungeon.")
				|| s.equals("[NPC] Mort: Right-click the Orb for spells, and Left-click (or Drop) to use your Ultimate!")) {
			reset();                                                            // the run starts now
			startedAt = System.currentTimeMillis();
		} else if (startedAt == 0) {
			return;
		} else if (s.startsWith(" ☠ ") && !s.contains(" reconnected")) {
			deaths++;
		} else if (s.contains("A Prince falls. +1 Bonus Score") || s.endsWith("Prince dead!") || s.endsWith("Prince Killed!")) {
			prince = true;
		} else if (s.endsWith("Mimic dead!") || s.endsWith("Mimic Killed!")) {
			mimic = true;
		} else if (s.startsWith("[BOSS] The Watcher: You have proven yourself. You may pass.")) {
			bloodDone = true;
		} else if (s.startsWith("[BOSS] ") && !s.startsWith("[BOSS] The Watcher")) {
			bloodDone = true;
			inBoss = true;
		}
	}

	/** About once a second during a run: tab list and sidebar. */
	static void tick(Minecraft mc) {
		if (startedAt == 0 || mc.level == null) return;
		if (System.currentTimeMillis() - startedAt > 60 * 60 * 1000L) {         // an hour without an end: not in a run
			reset();
			return;
		}
		String f = Progress.readFloor(mc);
		if (!f.isEmpty()) {
			floor = f;
			away = 0;
		} else if (++away > 15) {                                              // left the dungeon
			reset();
			return;
		}
		var conn = mc.getConnection();
		int unfinished = 0;
		if (conn != null) {
			for (var info : conn.getListedOnlinePlayers()) {
				Component c = info.getTabListDisplayName();
				if (c == null) continue;
				String line = c.getString().replaceAll("§.", "");
				Matcher m = ROOMS.matcher(line);
				if (m.matches()) completedRooms = Integer.parseInt(m.group(1));
				m = CRYPTS.matcher(line);
				if (m.matches()) crypts = Integer.parseInt(m.group(1));
				m = PUZZLE.matcher(line);
				if (m.matches() && (m.group(1).equals("✖") || m.group(1).equals("✦"))) unfinished++;
			}
		}
		puzzlesUnfinished = unfinished;
		Scoreboard sb = mc.level.getScoreboard();
		Objective obj = sb.getDisplayObjective(DisplaySlot.SIDEBAR);
		if (obj != null)
			for (ScoreHolder holder : sb.getTrackedPlayers()) {
				if (!sb.listPlayerScores(holder).containsKey(obj)) continue;
				PlayerTeam team = sb.getPlayersTeam(holder.getScoreboardName());
				if (team == null) continue;
				Matcher m = CLEARED.matcher((team.getPlayerPrefix().getString() + team.getPlayerSuffix().getString()).replaceAll("§.", "").trim());
				if (m.matches()) cleared = Double.parseDouble(m.group(1));
			}
		if (floorRules(floor) == null) return;
		int secs = (int) Math.max(0, (System.currentTimeMillis() - startedAt) / 1000);
		secretsSeen = Math.max(secretsSeen, Progress.percent);           // the % stays known in the boss room too
		double secrets = secretsSeen;
		lastRun = new Run(floor, completedRooms, cleared, secrets, puzzlesUnfinished, deaths, crypts, mimic, prince, bloodDone,
				inBoss, secs);
		last = score(lastRun);
		if (cleared > 0) {                                                 // the estimate means little before any room is done
			boolean[] said = {saidS, saidSPlus};
			String b = milestone(last[4], said);
			saidS = said[0];
			saidSPlus = said[1];
			if (b != null) {
				banner = b;
				bannerAt = System.currentTimeMillis();
			}
		}
	}

	/** Pure: the score box's lines, {text, argb}. */
	static java.util.List<Object[]> lines(int[] s, Run r) {
		int[] rules = floorRules(r.floor());
		int need = rules == null ? 100 : rules[0], limit = rules == null ? 600 : rules[1];
		int col = s[4] >= 300 ? 0xFF55FF55 : s[4] >= 270 ? 0xFFFFFF55 : 0xFFFF5555;
		boolean mimicFloor = r.floor().endsWith("6") || r.floor().endsWith("7");
		java.util.List<Object[]> out = new java.util.ArrayList<>();
		out.add(new Object[]{"Score " + s[4] + " · " + grade(s[4]) + (s[4] >= 300 ? "  ✔" : "  (" + (300 - s[4]) + " to S+)"), col});
		out.add(new Object[]{"Skill " + s[0] + "   deaths " + r.deaths() + " · puzzles left " + r.puzzlesUnfinished(),
				s[0] >= 100 ? 0xFF55FF55 : 0xFFFFFFFF});
		out.add(new Object[]{"Explore " + s[1] + "   secrets " + Math.round(r.secretsPct()) + "%/" + need + "% · rooms "
				+ Math.round(r.clearedPct()) + "%", s[1] >= 100 ? 0xFF55FF55 : 0xFFFFFFFF});
		out.add(new Object[]{"Speed " + s[2] + "   " + clock(r.seconds()) + " / " + clock(limit), s[2] >= 100 ? 0xFF55FF55 : 0xFFFFAA00});
		out.add(new Object[]{"Bonus " + s[3] + "   crypts " + Math.min(5, r.crypts()) + "/5"
				+ (mimicFloor ? " · mimic " + (r.mimic() ? "✔" : "✖") : "") + " · prince " + (r.prince() ? "✔" : "✖"),
				r.crypts() >= 5 ? 0xFF55FF55 : 0xFFFFFFFF});
		return out;
	}

	static String clock(int secs) {
		return secs / 60 + ":" + String.format("%02d", secs % 60);
	}

	/** Skyblocker-style score box on the right, plus a banner when S or S+ is reached. */
	static void paint(Paint p, int w, int h) {
		Minecraft mc = Minecraft.getInstance();
		if (last == null || lastRun == null || mc.player == null || NefSecrets.screenOpen()) return;
		java.util.List<Object[]> ls = lines(last, lastRun);
		int bw = 0;
		for (Object[] l : ls) bw = Math.max(bw, mc.font.width((String) l[0]));
		int x = w - bw - 8, y = h / 2 - 40;
		p.fill(x - 4, y - 4, w - 2, y + ls.size() * 11 + 1, 0xB0000000);
		p.fill(x - 4, y - 4, x - 3, y + ls.size() * 11 + 1, (int) ls.get(0)[1]);       // a stripe in the grade's colour
		for (Object[] l : ls) {
			p.text((String) l[0], x, y, (int) l[1]);
			y += 11;
		}
		if (banner != null && System.currentTimeMillis() - bannerAt < 4000) {
			int tw = mc.font.width(banner), bx = (w - tw) / 2, by = h / 4;
			int c = banner.startsWith("S+") ? 0xFF55FF55 : 0xFFFFFF55;
			p.fill(bx - 8, by - 6, bx + tw + 8, by + 14, 0xD0000000);
			p.fill(bx - 8, by - 6, bx + tw + 8, by - 5, c);
			p.fill(bx - 8, by + 13, bx + tw + 8, by + 14, c);
			p.text(banner, bx, by, c);
		}
	}
}

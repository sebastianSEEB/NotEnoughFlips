/* NEF Secrets - GPL-3.0, see LICENSE. */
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

/** How far the run's secrets are (tab list "Secrets Found: 63.6%") against what S+ needs on this floor. */
final class Progress {
	private Progress() {}

	static volatile double percent = -1;    // 0-100, -1 = unknown
	static volatile String floor = "";      // "F7", "M3", "E"

	private static final Pattern PCT = Pattern.compile("^Secrets Found: ([0-9.]+)%$");
	private static final Pattern FLOOR = Pattern.compile("The Catacombs \\(([EFM]\\d?)\\)");

	/** Share of the floor's secrets S+ needs (Hypixel's score: full exploration points at this %). */
	static double required(String floor) {
		return switch (floor) {
			case "E", "F1" -> 30;
			case "F2" -> 40;
			case "F3" -> 50;
			case "F4" -> 60;
			case "F5" -> 70;
			case "F6" -> 85;
			default -> 100;                                                     // F7 and every Master floor
		};
	}

	static Double parsePercent(String line) {
		Matcher m = PCT.matcher(line.trim());
		return m.matches() ? Double.parseDouble(m.group(1)) : null;
	}

	static String parseFloor(String line) {
		Matcher m = FLOOR.matcher(line);
		return m.find() ? m.group(1) : null;
	}

	/** Enough secrets for S+ (only once both numbers are known). */
	static boolean done() {
		return percent >= 0 && !floor.isEmpty() && percent >= required(floor);
	}

	static String summary() {
		if (percent < 0) return "";
		String need = floor.isEmpty() ? "" : "/" + Math.round(required(floor)) + "%";
		return Math.round(percent) + "%" + need;
	}

	static void reset() {
		percent = -1;
		floor = "";
	}

	/** Every second while in a dungeon. */
	static void tick(Minecraft mc) {
		var conn = mc.getConnection();
		if (conn != null) {
			for (var info : conn.getListedOnlinePlayers()) {
				Component c = info.getTabListDisplayName();
				if (c == null) continue;
				Double p = parsePercent(c.getString().replaceAll("§.", ""));
				if (p != null) percent = p;
			}
		}
		String f = readFloor(mc);
		if (!f.isEmpty()) floor = f;
	}

	/** The floor from the sidebar ("F7"), or "" when it doesn't say. Works in the boss room too. */
	static String readFloor(Minecraft mc) {
		if (mc.level == null) return "";
		Scoreboard sb = mc.level.getScoreboard();
		Objective obj = sb.getDisplayObjective(DisplaySlot.SIDEBAR);
		if (obj == null) return "";
		for (ScoreHolder holder : sb.getTrackedPlayers()) {
			if (!sb.listPlayerScores(holder).containsKey(obj)) continue;
			PlayerTeam team = sb.getPlayersTeam(holder.getScoreboardName());
			if (team == null) continue;
			String f = parseFloor((team.getPlayerPrefix().getString() + team.getPlayerSuffix().getString()).replaceAll("§.", ""));
			if (f != null) return f;
		}
		return "";
	}
}

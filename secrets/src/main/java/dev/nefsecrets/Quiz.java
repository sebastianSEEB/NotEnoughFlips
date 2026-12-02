/*
 * NEF Secrets - GPL-3.0, see LICENSE.
 * Quiz (Trivia) puzzle. Which answer buttons go with which letter, and the idea of answering the SkyBlock year from
 * the calendar, follow Skyblocker's Trivia solver (LGPL-3.0, https://github.com/SkyblockerMod/Skyblocker). The answers
 * are game facts; the code here is written for NEF.
 */
package dev.nefsecrets;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Oruo asks three questions; this says which of ⓐ ⓑ ⓒ is right and marks its button. */
final class Quiz {
	private Quiz() {}

	static final String ROOM = "Trivia-Room";
	private static final Map<String, List<String>> ANSWERS = new HashMap<>();
	/** Fairy Souls per island, from the NotEnoughUpdates repository (MIT), Nov 2026. */
	private static final Map<String, Integer> SOULS = new HashMap<>();
	/** "How many total Fairy Souls are there?": the islands added up, and the in-game maximum. */
	private static final int[] TOTAL_SOULS = {271, 289};

	static {
		put("What is the status of The Watcher?", "Stalker");
		put("What is the status of Bonzo?", "New Necromancer");
		put("What is the status of Scarf?", "Apprentice Necromancer");
		put("What is the status of The Professor?", "Professor");
		put("What is the status of Thorn?", "Shaman Necromancer");
		put("What is the status of Livid?", "Master Necromancer");
		put("What is the status of Sadan?", "Necromancer Lord");
		for (String w : new String[]{"Maxor", "Goldor", "Storm", "Necron", "Maxor, Storm, Goldor, and Necron"})
			put("What is the status of " + w + "?", "The Wither Lords");
		put("Which brother is on the Spider's Den?", "Rick");
		put("What is the name of Rick's brother?", "Pat");
		put("What is the name of the vendor in the Hub who sells stained glass?", "Wool Weaver");
		put("What is the name of the person that upgrades pets?", "Kat");
		put("What is the name of the lady of the Nether?", "Elle");
		put("Which villager in the Village gives you a Rogue Sword?", "Jamie");
		put("How many unique minions are there?", "61 Minions");
		put("Which of these enemies does not spawn in the Spider's Den?", "Zombie Spider", "Cave Spider", "Wither Skeleton",
				"Dashing Spooder", "Broodfather", "Night Spider");
		put("Which of these monsters only spawns at night?", "Zombie Villager", "Ghast");
		put("Which of these is not a dragon in The End?", "Zoomer Dragon", "Weak Dragon", "Stonk Dragon", "Holy Dragon",
				"Boomer Dragon", "Booger Dragon", "Older Dragon", "Elder Dragon", "Stable Dragon", "Professor Dragon");
		SOULS.put("Hub", 80);
		SOULS.put("The Hub", 80);
		SOULS.put("Spider's Den", 19);
		SOULS.put("The End", 12);
		SOULS.put("The Farming Islands", 20);
		SOULS.put("Crimson Isle", 29);
		SOULS.put("The Park", 12);
		SOULS.put("Jerry's Workshop", 5);
		SOULS.put("Deep Caverns", 21);
		SOULS.put("Gold Mine", 12);
		SOULS.put("Dungeon Hub", 7);
		SOULS.put("Dwarven Mines", 15);
	}

	private static void put(String q, String... a) {
		ANSWERS.put(q, List.of(a));
	}

	/** Pure: the SkyBlock year at this moment (year 1 began 11 June 2019 17:55 UTC; a year is 124 hours). */
	static long skyblockYear(long nowMs) {
		return Math.floorDiv(nowMs - 1560275700000L, 446400000L) + 1;
	}

	/** Pure: is this option the right answer to this question? Null when we don't know the question. */
	static Boolean correct(String question, String option, long nowMs) {
		String q = question.trim(), o = option.trim();
		if (q.equals("What SkyBlock year is it?")) return o.equalsIgnoreCase("Year " + skyblockYear(nowMs));
		var m = Pattern.compile("How many Fairy Souls are there in (.+)\\?").matcher(q);
		if (m.matches()) {
			Integer n = SOULS.get(m.group(1));
			return n == null ? null : o.equalsIgnoreCase(n + " Fairy Souls");
		}
		if (q.equals("How many total Fairy Souls are there?")) {
			for (int n : TOTAL_SOULS) if (o.equalsIgnoreCase(n + " Fairy Souls")) return true;
			return false;
		}
		List<String> a = ANSWERS.get(q);
		if (a == null)                                                   // a question that wrapped onto two lines
			for (Map.Entry<String, List<String>> e : ANSWERS.entrySet())
				if (q.length() >= 12 && (e.getKey().endsWith(q) || q.endsWith(e.getKey()))) a = e.getValue();
		if (a == null) return null;
		for (String s : a) if (s.equalsIgnoreCase(o)) return true;
		return false;
	}

	/** Lines that can be part of a question: words, commas and apostrophes, maybe a closing "?". */
	private static final Pattern WORDS = Pattern.compile("[A-Za-z,' ]+\\??");

	private static final StringBuilder pending = new StringBuilder();
	private static String question;
	private static char letter;
	private static String answer;

	/** Chat in the quiz room: builds the question, then picks the right option as the three are listed. */
	static void onChat(String raw) {
		String s = raw.replaceAll("§.", "");
		if (s.startsWith("[STATUE] Oruo the Omniscient:")) {                // a question was answered, or the quiz ended
			reset();
			return;
		}
		if (!s.startsWith(" ")) {
			pending.setLength(0);
			return;
		}
		String t = s.trim();
		if (t.isEmpty()) return;
		char c = t.charAt(0);
		if (c == 'ⓐ' || c == 'ⓑ' || c == 'ⓒ') {
			pending.setLength(0);
			if (question == null || answer != null) return;
			Boolean ok = correct(question, t.substring(1).trim(), System.currentTimeMillis());
			if (Boolean.TRUE.equals(ok)) {
				letter = c;
				answer = t.substring(1).trim();
				Chat.say(Component.literal("§b[NEF Secrets] §fAnswer: §a" + c + " " + answer));
			}
			return;
		}
		if (!WORDS.matcher(t).matches()) {
			pending.setLength(0);
			return;
		}
		if (pending.length() > 0) pending.append(' ');
		pending.append(t);
		if (t.endsWith("?")) {
			question = pending.toString();
			pending.setLength(0);
			answer = null;
			letter = 0;
		}
	}

	static void reset() {
		pending.setLength(0);
		question = null;
		answer = null;
		letter = 0;
	}

	static String status() {
		if (answer != null) return "Quiz: " + letter + " " + answer;
		if (question != null) return "Quiz: not sure about this one";
		return "Quiz: talk to Oruo";
	}

	/** The block whose sides hold the answer's buttons (room-relative, same frame as the room data). */
	private static int[] spot(char c) {
		return switch (c) {
			case 'ⓐ' -> new int[]{20, 70, 6};
			case 'ⓑ' -> new int[]{15, 70, 9};
			case 'ⓒ' -> new int[]{10, 70, 6};
			default -> null;
		};
	}

	static void paint(View v) {
		if (answer == null) return;
		int[] r = spot(letter), b = r == null ? null : Puzzles.w(r[0], r[1], r[2]);
		if (b == null) return;
		Minecraft mc = v.mc();
		int[][] around = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
		boolean any = false;
		for (int[] d : around) {
			int[] n = {b[0] + d[0], b[1] + d[1], b[2] + d[2]};
			if (Puzzles.block(mc, n).toLowerCase(Locale.ROOT).contains("button")) {
				v.dot(n[0] + 0.5, n[1] + 0.5, n[2] + 0.5, View.GREEN, any ? null : String.valueOf(letter));
				any = true;
			}
		}
		if (!any) v.dot(b[0] + 0.5, b[1] + 1.2, b[2] + 0.5, View.GREEN, String.valueOf(letter));
	}
}

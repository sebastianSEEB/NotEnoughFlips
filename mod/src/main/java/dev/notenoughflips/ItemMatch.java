package dev.notenoughflips;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Turns item names written by people (patch notes, your /nef ask questions) into SkyBlock ids, using Hypixel's item list
 * (display name → id). Deterministic: the AI never decides which item a name means. Pure, so it is unit tested.
 */
final class ItemMatch {
	private ItemMatch() {}

	private static final Map<String, String> IRREGULAR = Map.of("teeth", "tooth", "leaves", "leaf", "knives", "knife",
			"shelves", "shelf", "wolves", "wolf", "geese", "goose");
	private static final Set<String> STOP = Set.of("a", "an", "the", "i", "me", "my", "is", "it", "to", "of", "and", "or", "for",
			"what", "which", "should", "can", "how", "much", "many", "best", "buy", "sell", "flip", "now", "with", "in", "on",
			"do", "does", "worth", "good", "bad", "price", "prices", "coins", "money", "profit", "make", "get", "hold", "still",
			"up", "down", "this", "that", "be", "will", "you", "your", "are", "am", "at", "if", "than", "more", "less", "go",
			"time", "day", "days", "hour", "hours", "week", "bazaar", "ah", "auction", "craft", "minion", "update");
	private static final String[] ROMAN = {"", "i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x"};

	/** Lower case, colour codes and punctuation (except ' and -) removed, single spaces. */
	static String norm(String s) {
		if (s == null) return "";
		return s.replaceAll("§.", "").replace('’', '\'').toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9' \\-]", " ")
				.replaceAll("\\s+", " ").trim();
	}

	static String resolve(String written, Map<String, String> names) {
		return resolve(written, names, null);
	}

	/**
	 * The id for a written name, or null. {@code names}: lower-case display name → id. {@code known}: extra ids that exist
	 * (bazaar products), so enchanted books missing from the item list are still recognised; null = item list only.
	 */
	static String resolve(String written, Map<String, String> names, Set<String> known) {
		if (names == null || written == null) return null;
		String n = norm(written);
		if (n.isEmpty()) return null;
		String id = names.get(n);
		if (id != null) return id;
		id = names.get(n.replace("'", ""));
		if (id != null) return id;
		// enchanted books: "Big Brain III", "Growth 7" → ENCHANTMENT_BIG_BRAIN_3 (also the Ultimate ones)
		String[] w = n.split(" ");
		if (w.length >= 2) {
			int lvl = level(w[w.length - 1]);
			if (lvl > 0) {
				String base = String.join("_", java.util.Arrays.copyOf(w, w.length - 1)).toUpperCase(Locale.ROOT).replace("'", "").replace('-', '_');
				Set<String> ids = new HashSet<>(names.values());
				if (known != null) ids.addAll(known);
				for (String c : new String[]{"ENCHANTMENT_" + base + "_" + lvl, "ENCHANTMENT_ULTIMATE_" + base + "_" + lvl})
					if (ids.contains(c)) return c;
			}
		}
		// plurals: Wolf Teeth, Enchanted Sugars, Gemstones
		String single = singular(n);
		if (!single.equals(n)) {
			id = names.get(single);
			if (id != null) return id;
		}
		// close spelling: the name with the most words in common (at least 3 of 4)
		Set<String> mine = new HashSet<>(List.of(single.split(" ")));
		String best = null;
		double bestScore = 0;
		boolean tie = false;
		for (Map.Entry<String, String> e : names.entrySet()) {
			String[] tw = e.getKey().split(" ");
			if (Math.abs(tw.length - mine.size()) > 1) continue;
			int common = 0;
			for (String t : tw) if (mine.contains(t) || mine.contains(singular(t))) common++;
			double score = common / (double) Math.max(tw.length, mine.size());
			if (score > bestScore + 1e-9) {
				bestScore = score;
				best = e.getValue();
				tie = false;
			} else if (Math.abs(score - bestScore) < 1e-9 && best != null && !best.equals(e.getValue())) tie = true;
		}
		return bestScore >= 0.75 && !tie ? best : null;
	}

	static int level(String w) {
		if (w.matches("\\d{1,2}")) return Integer.parseInt(w);
		for (int i = 1; i < ROMAN.length; i++) if (ROMAN[i].equals(w)) return i;
		return 0;
	}

	static String singular(String n) {
		String[] w = n.split(" ");
		String last = w[w.length - 1];
		String s = IRREGULAR.getOrDefault(last, last.endsWith("ies") && last.length() > 4 ? last.substring(0, last.length() - 3) + "y"
				: last.endsWith("s") && !last.endsWith("ss") && last.length() > 3 ? last.substring(0, last.length() - 1) : last);
		w[w.length - 1] = s;
		return String.join(" ", w);
	}

	/**
	 * Items named in a sentence (longest names first, left to right), at most {@code max}. Single words count only when
	 * they're a real item name of 4+ letters and not a common word, so "flip" or "best" never match.
	 */
	static List<String> find(String text, Map<String, String> names, int max) {
		return find(text, names, null, max);
	}

	static List<String> find(String text, Map<String, String> names, Set<String> known, int max) {
		Map<String, Boolean> out = new LinkedHashMap<>();
		if (names == null || text == null) return new ArrayList<>();
		String[] w = norm(text).split(" ");
		int i = 0;
		while (i < w.length && out.size() < max) {
			int took = 0;
			for (int len = Math.min(5, w.length - i); len >= 1 && took == 0; len--) {
				String phrase = String.join(" ", java.util.Arrays.copyOfRange(w, i, i + len));
				if (len == 1 && (STOP.contains(phrase) || phrase.length() < 4)) continue;
				String id = names.get(phrase);
				if (id == null) id = names.get(singular(phrase));
				if (id == null && len >= 2) {
					int lvl = level(w[i + len - 1]);
					if (lvl > 0) id = resolve(phrase, names, known);
				}
				if (id != null) {
					out.put(id, true);
					took = len;
				}
			}
			i += Math.max(1, took);
		}
		return new ArrayList<>(out.keySet());
	}
}

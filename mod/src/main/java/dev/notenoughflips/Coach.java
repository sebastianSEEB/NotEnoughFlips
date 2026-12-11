package dev.notenoughflips;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Trade coach: NEF works out the facts about your own flips from the profit log (what made money, what lost, which
 * markets and hold times work for you, what you've been sitting on), and the local AI turns them into a few concrete
 * notes. The numbers are always NEF's; the AI only writes the advice.
 */
final class Coach {
	private Coach() {}

	/** One group of flips: count, profit, share that made money, coins per flip. */
	record Group(String name, int n, double profit, double win) {
		double perFlip() {
			return n == 0 ? 0 : profit / n;
		}
	}

	record Stats(int flips, double profit, double win, List<Group> markets, List<Group> holds, List<Group> best, List<Group> worst,
			List<ProfitLog.Lot> stale, int days) {}

	private static volatile List<String> notes = List.of();
	private static volatile long notesAt;
	private static volatile boolean working;
	private static volatile String error;

	static List<String> notes() {
		return notes;
	}

	static long notesAt() {
		return notesAt;
	}

	static boolean working() {
		return working;
	}

	static String error() {
		return error;
	}

	/** Pure: the facts, from finished flips and what you still hold. */
	static Stats stats(List<ProfitLog.Flip> flips, List<ProfitLog.Lot> open, long now, int days) {
		long from = now - days * 86_400_000L;
		List<ProfitLog.Flip> fs = flips.stream().filter(f -> f.ts() >= from).toList();
		double profit = 0;
		int won = 0;
		for (ProfitLog.Flip f : fs) {
			profit += f.profit();
			if (f.profit() > 0) won++;
		}
		Map<String, List<ProfitLog.Flip>> byMarket = new HashMap<>(), byHold = new HashMap<>(), byItem = new HashMap<>();
		for (ProfitLog.Flip f : fs) {
			String m = f.crafted() ? "Crafted then sold" : "AH".equals(f.market()) ? "Auction House" : "Bazaar";
			byMarket.computeIfAbsent(m, k -> new ArrayList<>()).add(f);
			long held = f.buyTs() > 0 ? f.ts() - f.buyTs() : -1;
			String h = held < 0 ? "unknown" : held < 3_600_000L ? "under 1h" : held < 12 * 3_600_000L ? "1-12h"
					: held < 48 * 3_600_000L ? "12-48h" : "over 2 days";
			byHold.computeIfAbsent(h, k -> new ArrayList<>()).add(f);
			byItem.computeIfAbsent(f.item(), k -> new ArrayList<>()).add(f);
		}
		List<Group> items = groups(byItem);
		List<Group> best = items.stream().filter(g -> g.profit() > 0).sorted(Comparator.comparingDouble(Group::profit).reversed()).limit(3).toList();
		List<Group> worst = items.stream().filter(g -> g.profit() < 0).sorted(Comparator.comparingDouble(Group::profit)).limit(3).toList();
		List<ProfitLog.Lot> stale = open.stream().filter(l -> now - l.ts() > 3 * 86_400_000L)
				.sorted((a, b) -> Double.compare(b.qty() * b.unitCost(), a.qty() * a.unitCost())).limit(5).toList();
		return new Stats(fs.size(), profit, fs.isEmpty() ? 0 : won / (double) fs.size(), groups(byMarket), groups(byHold), best, worst, stale, days);
	}

	private static List<Group> groups(Map<String, List<ProfitLog.Flip>> m) {
		List<Group> out = new ArrayList<>();
		for (Map.Entry<String, List<ProfitLog.Flip>> e : m.entrySet()) {
			double p = 0;
			int w = 0;
			for (ProfitLog.Flip f : e.getValue()) {
				p += f.profit();
				if (f.profit() > 0) w++;
			}
			out.add(new Group(e.getKey(), e.getValue().size(), p, w / (double) e.getValue().size()));
		}
		out.sort(Comparator.comparingDouble(Group::profit).reversed());
		return out;
	}

	/** Pure: the facts as short lines (shown on the Desk and handed to the AI). */
	static List<String> lines(Stats s, long now) {
		List<String> out = new ArrayList<>();
		out.add(String.format(Locale.ROOT, "Last %d days: %d flips, %s profit, %d%% made money, %s per flip", s.days(), s.flips(),
				signed(s.profit()), Math.round(s.win() * 100), signed(s.flips() == 0 ? 0 : s.profit() / s.flips())));
		for (Group g : s.markets()) out.add("Market " + group(g));
		for (Group g : s.holds()) out.add("Held " + group(g));
		for (Group g : s.best()) out.add("Best item " + group(g));
		for (Group g : s.worst()) out.add("Worst item " + group(g));
		for (ProfitLog.Lot l : s.stale())
			out.add(String.format(Locale.ROOT, "Still holding %s ×%s bought %s ago for %s", l.item(), HudFormatter.fmt(l.qty()),
					ProfitLog.ago(now - l.ts()), HudFormatter.fmt(l.qty() * l.unitCost())));
		return out;
	}

	private static String group(Group g) {
		return String.format(Locale.ROOT, "%s: %d flips, %s, %d%% won, %s each", g.name(), g.n(), signed(g.profit()),
				Math.round(g.win() * 100), signed(g.perFlip()));
	}

	static String signed(double v) {
		return (v >= 0 ? "+" : "-") + HudFormatter.fmt(Math.abs(v));
	}

	/** Ask the AI for notes on the last 7 days (30 if the week is quiet). */
	static void write(boolean toChat) {
		if (working) return;
		if (!Ollama.ready()) {
			error = Ollama.status();
			if (toChat) Chat.say(HudFormatter.line("[NEF AI] ", HudFormatter.GOLD, error, HudFormatter.GRAY));
			return;
		}
		long now = System.currentTimeMillis();
		List<ProfitLog.Flip> flips = ProfitLog.summary(now - 30 * 86_400_000L).recent();
		Stats s = stats(flips, ProfitLog.openLots(), now, 7);
		if (s.flips() < 5) s = stats(flips, ProfitLog.openLots(), now, 30);
		if (s.flips() < 3) {
			error = "Not enough finished flips yet: the coach needs at least 3 (NEF logs your buys and sales from chat).";
			if (toChat) Chat.say(HudFormatter.line("[NEF AI] ", HudFormatter.GOLD, error, HudFormatter.GRAY));
			return;
		}
		working = true;
		error = null;
		String facts = String.join("\n", lines(s, now));
		Ollama.chat(SYSTEM, "MY TRADING (from NEF's profit log):\n" + facts, PatchNotes.arraySchema("notes"), 0.3, 180).whenComplete((txt, err) -> {
			working = false;
			if (err != null) {
				error = "No answer: " + Ollama.cut(String.valueOf(err.getCause() == null ? err : err.getCause().getMessage()), 140);
				if (toChat) Chat.say(HudFormatter.line("[NEF AI] ", HudFormatter.GOLD, error, HudFormatter.RED));
				return;
			}
			notes = PatchNotes.strings(txt, "notes", 6);
			notesAt = System.currentTimeMillis();
			if (toChat) {
				Chat.say(HudFormatter.line("[NEF AI] ", HudFormatter.GOLD, "Your trade coach:", HudFormatter.WHITE));
				for (String n : notes) Chat.say(HudFormatter.line("  • ", HudFormatter.GOLD, n, HudFormatter.WHITE));
			}
		});
	}

	static final String SYSTEM = """
			You are a trading coach for a Hypixel SkyBlock player. From the facts about their own flips below, write 4 to 6 \
			short notes (each under 30 words): what is working and should be done more, what is losing coins and should \
			stop or change, and one concrete thing to try next. Quote the numbers given; never invent any. Be direct and \
			specific. Never suggest macros or automation. Answer with JSON: {"notes": ["...", "..."]}""";
}

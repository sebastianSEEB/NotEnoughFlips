package dev.notenoughflips;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * "Is it worth buying?" for each bazaar signal: a verdict, the price to buy at, the price to sell at, how long to
 * hold it and when to give up. The hold time comes from the backtest (tools/backtest_signals.py: how signals of the
 * same kind and confidence did when held 6/12/24/48 h, no look-ahead) and, for correlation signals, from how fast the
 * gap closed before (pair half-life, lead-lag delay). Pure logic, no game classes, so it is unit tested.
 */
final class Worth {
	private Worth() {}

	enum Verdict { BUY, MAYBE, SKIP, HOLD, SELL }

	/**
	 * @param holdH    hours to hold before re-checking (0 = sell as soon as the target fills)
	 * @param maxHoldH time stop: sell at market after this many hours whatever happened
	 * @param typical  backtest median return at {@code holdH} (null = no backtest for this kind yet)
	 * @param win      backtest share of trades that made money after tax at {@code holdH}
	 */
	record Plan(String id, String name, String type, Verdict verdict, double buyAt, double sellAt, double stop,
			double edge, int holdH, int maxHoldH, Double typical, Double win, int trades, String conf, Double rho,
			String other, String why, String exit) {}

	/** One backtest row: return and win rate for signals of one kind held for {@code hours}. */
	record Stat(int hours, double median, double win, int n) {}

	static final int MIN_TRADES = 8;
	static final String[] HORIZONS = {"6h", "12h", "24h", "48h"};

	private static JsonObject lastSig, lastBt;
	private static List<Plan> lastPlans = List.of();

	/** Cached per (signals, backtest) pair: both refresh every 10-60 min but the desk paints every frame. */
	static synchronized List<Plan> plans(JsonObject signals, JsonObject backtest) {
		if (signals != lastSig || backtest != lastBt) {
			lastPlans = build(signals, backtest);
			lastSig = signals;
			lastBt = backtest;
		}
		return lastPlans;
	}

	static List<Plan> build(JsonObject signals, JsonObject backtest) {
		List<Plan> out = new ArrayList<>();
		if (signals == null || !signals.has("signals")) return out;
		for (JsonElement e : signals.getAsJsonArray("signals")) {
			Plan p = plan(e.getAsJsonObject(), backtest);
			if (p != null) out.add(p);
		}
		out.sort(Comparator.comparingInt((Plan p) -> p.verdict().ordinal()).thenComparing(Comparator.comparingDouble(Worth::score).reversed()));
		return out;
	}

	/** What a row is worth for sorting: the backtest's typical return when there is one, else the edge, discounted. */
	static double score(Plan p) {
		return p.typical() != null ? p.typical() : p.edge() * 0.5;
	}

	static Plan plan(JsonObject o, JsonObject backtest) {
		String type = s(o, "type"), action = s(o, "action"), conf = s(o, "conf");
		if (type == null || action == null) return null;
		if ("craft".equals(type) || "premium".equals(type)) return null;          // instant, not a hold: the Craft tab has them
		String id = s(o, "id"), name = s(o, "name");
		double price = d(o, "price"), target = d(o, "target"), edge = d(o, "edge");
		Double rho = o.has("rho") ? d(o, "rho") : null, sigHold = o.has("hold_h") ? d(o, "hold_h") : null;
		String other = s(o, "other");
		boolean buySide = "buy".equals(action) || "prefer".equals(action);
		List<Stat> stats = stats(backtest, buySide ? "buy" : "sell", type, conf);

		if ("event".equals(type)) {
			return new Plan(id, name, type, "sell".equals(action) ? Verdict.SELL : Verdict.SKIP, price, target, 0, edge, 0, 0,
					null, null, 0, conf, rho, other,
					"A group of related items moved together: that's news, not a mispricing",
					"sell".equals(action) ? "If you hold it, this is a good moment to sell" : "Wait until it settles before buying");
		}
		if (!buySide) return sellPlan(id, name, type, action, price, target, edge, conf, rho, other, sigHold, stats);

		// ---- buy side: pick the hold time with the best typical return
		Stat best = null;
		for (Stat st : stats) if (best == null || st.median() > best.median()) best = st;
		int hold = best != null ? best.hours() : defaultHold(type, sigHold);
		if (sigHold != null && best == null) hold = (int) Math.max(2, Math.round(sigHold));
		int max = maxHold(hold);
		double stop = price * (1 - Math.max(0.03, Math.min(0.15, edge)));
		Verdict v;
		String why;
		if (edge <= 0) {
			v = Verdict.SKIP;
			why = "No margin left after the bazaar tax";
		} else if (best != null) {
			if (best.median() > 0.003 && best.win() >= 0.55) v = Verdict.BUY;
			else if (best.median() > 0 || best.win() >= 0.5) v = Verdict.MAYBE;
			else v = Verdict.SKIP;
			why = v == Verdict.SKIP
					? "Signals like this lost money at every hold time last week (" + best.n() + " trades)"
					: String.format(Locale.ROOT, "Held %dh, signals like this made %+.1f%% typically and won %d%% of %d trades",
							best.hours(), best.median() * 100, Math.round(best.win() * 100), best.n());
		} else {
			v = "high".equals(conf) ? Verdict.BUY : "medium".equals(conf) ? Verdict.MAYBE : Verdict.SKIP;
			why = "No backtest for this kind yet: going by its " + (conf == null ? "?" : conf) + " confidence";
		}
		if ("pair".equals(type) && rho != null)
			why += String.format(Locale.ROOT, " · moves with %s (ρ %.2f)", other == null ? "its pair" : pretty(other), rho);
		if ("follow".equals(type) && rho != null)
			why += String.format(Locale.ROOT, " · follows %s about 2h later (ρ %.2f)", other == null ? "a leader" : pretty(other), rho);
		String exit = v == Verdict.SKIP ? "Not worth it right now"
				: String.format(Locale.ROOT, "Sell offer at %s. Not filled after ~%dh: sell 1%% under the lowest offer. After %dh or below %s: sell instantly",
						HudFormatter.fmt(target), hold, max, HudFormatter.fmt(stop));
		return new Plan(id, name, type, v, price, target, stop, edge, hold, max, best == null ? null : best.median(),
				best == null ? null : best.win(), best == null ? 0 : best.n(), conf, rho, other, why, exit);
	}

	/** Rich / follow-down signals: don't buy, and tell a holder whether waiting paid off before selling. */
	private static Plan sellPlan(String id, String name, String type, String action, double price, double target, double edge,
			String conf, Double rho, String other, Double sigHold, List<Stat> stats) {
		// sell rows in the backtest: + median = selling now beat holding to that horizon, − = the price kept going up
		Stat peak = null;
		for (Stat st : stats) if (st.median() < 0 && (peak == null || st.median() < peak.median())) peak = st;
		boolean waitPaid = peak != null && peak.median() < -0.003 && peak.win() < 0.5;
		Verdict v = "watch".equals(action) ? Verdict.HOLD : Verdict.SELL;
		int hold = waitPaid ? peak.hours() : 0;
		String why = "watch".equals(action)
				? "It just jumped: don't buy into it"
				: "It usually follows " + (other == null ? "its leader" : pretty(other)) + " down";
		if (rho != null) why += String.format(Locale.ROOT, " (ρ %.2f)", rho);
		if (waitPaid) why += String.format(Locale.ROOT, " · last week, holding %dh more was %+.1f%% better than selling at once",
				peak.hours(), -peak.median() * 100);
		String exit = waitPaid
				? String.format(Locale.ROOT, "If you hold some: keep it ~%dh, then sell offer near %s", hold, HudFormatter.fmt(price))
				: "If you hold some: sell now (offer near " + HudFormatter.fmt(price) + "), it's back to ~" + HudFormatter.fmt(target) + " after";
		return new Plan(id, name, type, v, 0, price, 0, edge, hold, hold, peak == null ? null : -peak.median(),
				peak == null ? null : peak.win(), peak == null ? 0 : peak.n(), conf, rho, other, why, exit);
	}

	/** Hours to hold when there is no backtest: the signal's own (pair half-life ×2, lead-lag delay) or a default. */
	static int defaultHold(String type, Double sigHold) {
		if (sigHold != null) return (int) Math.max(2, Math.round(sigHold));
		return switch (type) {
			case "cheap" -> 36;           // most recoveries in the backtest took 24-48 h
			case "follow" -> 4;
			case "pair" -> 24;
			default -> 24;
		};
	}

	static int maxHold(int hold) {
		return Math.min(96, Math.max(hold + 6, hold * 3 / 2));
	}

	/**
	 * Backtest rows for one signal kind at each horizon. Exact confidence first; with too few trades the confidences
	 * of that type are pooled (n-weighted), so a rare "high" still gets a hold time.
	 */
	static List<Stat> stats(JsonObject bt, String action, String type, String conf) {
		List<Stat> exact = new ArrayList<>(), pooled = new ArrayList<>();
		if (bt == null || !bt.has("groups")) return exact;
		for (String h : HORIZONS) {
			int hours = Integer.parseInt(h.substring(0, h.length() - 1));
			double sm = 0, sw = 0;
			int sn = 0;
			for (JsonElement e : bt.getAsJsonArray("groups")) {
				JsonObject g = e.getAsJsonObject();
				if (!action.equals(s(g, "action")) || !type.equals(s(g, "type")) || !h.equals(s(g, "horizon"))) continue;
				String c = s(g, "conf");
				if ("ALL".equals(c)) continue;
				int n = (int) d(g, "n");
				double med = d(g, "median_ret"), win = d(g, "win_rate");
				if (c != null && c.equals(conf) && n >= MIN_TRADES) exact.add(new Stat(hours, med, win, n));
				sm += med * n;
				sw += win * n;
				sn += n;
			}
			if (sn >= MIN_TRADES) pooled.add(new Stat(hours, sm / sn, sw / sn, sn));
		}
		return exact.isEmpty() ? pooled : exact;
	}

	static String label(Verdict v) {
		return switch (v) {
			case BUY -> "Worth it";
			case MAYBE -> "Maybe";
			case SKIP -> "Skip";
			case HOLD -> "Don't buy";
			case SELL -> "Sell";
		};
	}

	static String holdText(Plan p) {
		if (p.verdict() == Verdict.SKIP) return "-";
		if (p.holdH() == 0) return p.verdict() == Verdict.SELL || p.verdict() == Verdict.HOLD ? "now" : "-";
		return p.holdH() >= 48 && p.holdH() % 24 == 0 ? (p.holdH() / 24) + "d" : p.holdH() + "h";
	}

	private static String pretty(String id) {
		String[] w = id.toLowerCase(Locale.ROOT).split("_");
		StringBuilder b = new StringBuilder();
		for (String x : w) if (!x.isEmpty()) b.append(b.length() > 0 ? " " : "").append(Character.toUpperCase(x.charAt(0))).append(x.substring(1));
		return b.toString();
	}

	private static String s(JsonObject o, String k) {
		return o != null && o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : null;
	}

	private static double d(JsonObject o, String k) {
		return o != null && o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsDouble() : 0;
	}
}

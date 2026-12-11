package dev.notenoughflips;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.google.gson.JsonObject;

/**
 * /nef ask &lt;question&gt;: plain-language questions answered by the local AI. NEF first gathers the real numbers that
 * matter for the question (prices of the items you named, your coins and holdings, the best flips, the Worth it?
 * verdicts and the ML model, what the latest patch notes changed) and the model may only use those, so it explains
 * NEF's data instead of making prices up. The last few questions are kept, so you can ask follow-ups.
 */
final class AskNef {
	private AskNef() {}

	record Exchange(String q, String a, long at) {}

	private static final List<Exchange> HISTORY = new ArrayList<>();
	private static volatile boolean waiting;

	static synchronized List<Exchange> history() {
		return new ArrayList<>(HISTORY);
	}

	static boolean waiting() {
		return waiting;
	}

	static synchronized void clear() {
		HISTORY.clear();
	}

	/** Ask; the answer goes to chat (and the Desk's AI page). */
	static void ask(String question) {
		if (!Ollama.ready()) {
			Chat.say(HudFormatter.line("[NEF AI] ", HudFormatter.GOLD, Ollama.status(), HudFormatter.GRAY));
			return;
		}
		if (waiting) {
			Chat.say(HudFormatter.line("[NEF AI] ", HudFormatter.GOLD, "Still thinking about your last question…", HudFormatter.GRAY));
			return;
		}
		DataClient data = NefClient.data();
		String ctx = context(question, NefClient.config(), data);
		List<String[]> turns = new ArrayList<>();
		for (Exchange e : history()) {
			turns.add(new String[]{"user", e.q()});
			turns.add(new String[]{"assistant", e.a()});
		}
		turns.add(new String[]{"user", "DATA (from NEF, " + java.time.LocalDateTime.now().withNano(0) + "):\n" + ctx + "\nQUESTION: " + question});
		waiting = true;
		Chat.say(HudFormatter.line("[NEF AI] ", HudFormatter.GOLD, "Thinking… (" + Ollama.model() + ")", HudFormatter.GRAY));
		Ollama.chat(SYSTEM, turns, null, 0.3, 180).whenComplete((a, err) -> {
			waiting = false;
			if (err != null) {
				Chat.say(HudFormatter.line("[NEF AI] ", HudFormatter.GOLD, "No answer: " + Ollama.cut(String.valueOf(
						err.getCause() == null ? err : err.getCause().getMessage()), 140), HudFormatter.RED));
				return;
			}
			synchronized (AskNef.class) {
				HISTORY.add(new Exchange(question, a, System.currentTimeMillis()));
				while (HISTORY.size() > 4) HISTORY.remove(0);
			}
			for (String line : lines(a, 220)) Chat.say(HudFormatter.line("[NEF AI] ", HudFormatter.GOLD, line, HudFormatter.WHITE));
		});
	}

	/** Pure: the answer as chat lines (paragraphs and bullets kept, long lines split at spaces). */
	static List<String> lines(String text, int max) {
		List<String> out = new ArrayList<>();
		for (String raw : text.replace("**", "").split("\n")) {
			String l = raw.strip();
			if (l.isEmpty()) continue;
			while (l.length() > max) {
				int cut = l.lastIndexOf(' ', max);
				if (cut < max / 2) cut = max;
				out.add(l.substring(0, cut).strip());
				l = l.substring(cut).strip();
			}
			if (!l.isEmpty()) out.add(l);
		}
		return out;
	}

	/** Everything NEF knows that may matter for the question, as compact text lines. */
	static String context(String question, NefConfig cfg, DataClient data) {
		StringBuilder sb = new StringBuilder();
		JsonObject w = MyWallet.get();
		Double purse = HudFormatter.num(w, "purse"), bank = HudFormatter.num(w, "bank");
		sb.append("Player: purse ").append(purse == null ? "unknown" : HudFormatter.fmt(purse))
				.append(", bank ").append(bank == null ? "unknown" : HudFormatter.fmt(bank))
				.append(", budget per flip ").append(HudFormatter.fmt(FlipPanel.budget()))
				.append(", bazaar tax ").append(cfg == null ? 1.25 : cfg.bazaarTaxPercent).append("%");
		if (Mayor.name() != null) sb.append(", mayor ").append(Mayor.name());
		sb.append("\nProfit: ").append(ProfitLog.sessionLine()).append('\n');
		if (data == null) return sb.toString();

		List<String> ids = ItemMatch.find(question, data.itemNames(), data.bazaarAll().keySet(), 6);
		if (!ids.isEmpty()) {
			sb.append("Items in the question:\n");
			for (String id : ids) sb.append("- ").append(itemLine(id, data)).append('\n');
		}

		List<ProfitLog.Lot> lots = ProfitLog.openLots();
		if (!lots.isEmpty()) {
			sb.append("Holding (bought, not sold yet):\n");
			lots.stream().sorted((a, b) -> Double.compare(b.qty() * b.unitCost(), a.qty() * a.unitCost())).limit(8).forEach(l ->
					sb.append(String.format(Locale.ROOT, "- %s ×%s paid %s each, %s ago (%s)\n", l.item(), HudFormatter.fmt(l.qty()),
							HudFormatter.fmt(l.unitCost()), ProfitLog.ago(System.currentTimeMillis() - l.ts()), l.market())));
		}

		List<Worth.Plan> plans = Worth.plans(data.bzSignals(), data.backtest(), data.bzMl());
		List<Worth.Plan> good = plans.stream().filter(p -> p.verdict() == Worth.Verdict.BUY || p.verdict() == Worth.Verdict.MAYBE).limit(6).toList();
		if (!good.isEmpty()) {
			sb.append("Worth buying now (signals + ML model; hold time, chance of profit):\n");
			for (Worth.Plan p : good)
				sb.append(String.format(Locale.ROOT, "- %s: %s, buy order %s, sell offer %s, hold ~%s%s\n", p.name(), Worth.label(p.verdict()),
						HudFormatter.fmt(p.buyAt()), HudFormatter.fmt(p.sellAt()), Worth.holdText(p),
						p.ml() == null ? "" : String.format(Locale.ROOT, ", ML %d%% over %s", Math.round(p.ml().prob() * 100), p.ml().horizon())));
		}
		List<Worth.Plan> sell = plans.stream().filter(p -> p.verdict() == Worth.Verdict.SELL || p.verdict() == Worth.Verdict.HOLD).limit(4).toList();
		if (!sell.isEmpty()) {
			sb.append("If you hold these: ");
			for (Worth.Plan p : sell) sb.append(p.name()).append(" (").append(Worth.label(p.verdict())).append(") ");
			sb.append('\n');
		}

		if (cfg != null) {
			List<Market.BzFlip> flips = Bazaar.ranking(cfg, data, FlipPanel.budget());
			if (flips != null && !flips.isEmpty()) {
				sb.append("Best bazaar order flips now (buy order → sell offer, profit each, per hour):\n");
				flips.stream().limit(6).forEach(f -> sb.append(String.format(Locale.ROOT, "- %s: %s → %s, +%s each, ~%s/h\n",
						Bazaar.name(f.id(), data), HudFormatter.fmt(f.order()), HudFormatter.fmt(f.offer()), HudFormatter.fmt(f.perUnit()),
						HudFormatter.fmt(f.profitPerHour()))));
			}
		}

		List<PatchNotes.Note> notes = PatchNotes.notes();
		if (!notes.isEmpty() && notes.get(0).error == null) {
			PatchNotes.Note n = notes.get(0);
			sb.append("Latest update read (").append(n.title).append("), items it changed:\n");
			int k = 0;
			for (PatchNotes.Change c : n.changes) {
				if (c.id == null || k++ >= 12) continue;
				double now = PatchNotes.now(data, c.id), mv = PatchNotes.move(c.then, now);
				sb.append("- ").append(c.item).append(": ").append(c.detail).append(" (").append(PatchNotes.hint(c.effect, mv));
				if (!Double.isNaN(mv)) sb.append(String.format(Locale.ROOT, ", %+.0f%% since", mv * 100));
				sb.append(")\n");
			}
		}
		return sb.toString();
	}

	/** Price facts for one item: bazaar buy/sell, weekly volume and normal level, or the lowest BIN. */
	static String itemLine(String id, DataClient data) {
		String name = Bazaar.name(id, data);
		DataClient.Live l = data.live(id);
		if (l != null && l.buy() > 0) {
			String s = String.format(Locale.ROOT, "%s (bazaar): instant buy %s, instant sell %s (top buy order), weekly %s bought / %s sold",
					name, HudFormatter.fmt(l.buy()), HudFormatter.fmt(l.sell()), HudFormatter.fmt(l.buyWeek()), HudFormatter.fmt(l.sellWeek()));
			double[] wk = data.bazaarNormal(id);
			if (wk != null) s += String.format(Locale.ROOT, ", 7-day normal buy %s / sell %s", HudFormatter.fmt(wk[0]), HudFormatter.fmt(wk[1]));
			return s;
		}
		MarketBook.Item it = MarketBook.get(id);
		if (it != null && it.lowest() > 0)
			return String.format(Locale.ROOT, "%s (auction house): lowest BIN %s, %d listed", name, HudFormatter.fmt(it.lowest()), it.listed());
		return name + ": no price known right now";
	}

	static final String SYSTEM = """
			You are NEF, a trading assistant inside the Not Enough Flips mod for Hypixel SkyBlock. Answer the player's question \
			in at most 120 words, plainly, like a friend who trades a lot. Use bullet points for lists.
			Rules:
			- Use ONLY the numbers in DATA. If a price or fact isn't there, say you don't have it; never guess prices.
			- Write coins like 1.2M, 450k. Bazaar: a buy order fills at the top buy order ("instant sell" price); a sell offer \
			sells at the lowest offer ("instant buy" price); the bazaar tax is taken from sales.
			- Be honest about risk; nothing is guaranteed.
			- Never suggest macros, auto-clickers, automation or anything against Hypixel's rules.""";
}

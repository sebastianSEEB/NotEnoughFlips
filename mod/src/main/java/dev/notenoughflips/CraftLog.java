package dev.notenoughflips;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.ItemStack;

/**
 * Books what you craft, so selling it later counts as revenue − cost of goods = profit.
 *
 * Your inventory is counted when a crafting menu opens (SkyBlock's "Craft Item" table, or an item's "… Recipe" page with
 * Supercraft) and again just after you leave it. Anything that went up and has a crafting recipe was crafted; its
 * ingredients come from the recipe (so ones pulled from your sacks count too). Cost of goods per ingredient: what you
 * actually paid for it, oldest buy first, from the profit log; anything you didn't buy (farmed, older than the log,
 * from sacks) at what it costs on the market now. The output is then held at that cost, and an AH or bazaar sale of it
 * is matched to it like any other flip. Watching only: nothing is clicked.
 */
final class CraftLog {
	private CraftLog() {}

	/** {@code crafts} times {@code recipe} (so {@code crafts × makes} items). */
	record Made(String id, double crafts, Crafts.Recipe recipe) {
		double items() {
			return crafts * recipe.makes();
		}
	}

	/** What one craft session cost: per ingredient {name, qty, from your buys, at market}, and the total. */
	record Booked(String outName, double qty, double cogs, double fromBuys, double atMarket, int unpriced) {}

	private static Map<String, Long> before;
	private static final Map<String, String> names = new HashMap<>();
	private static int closedTicks = -1;

	/** A menu that crafts: the crafting table, or a recipe page (its Supercraft button). */
	static boolean craftMenu(String title) {
		if (title == null) return false;
		String t = title.replaceAll("§.", "").trim().toLowerCase(Locale.ROOT);
		return t.equals("craft item") || t.endsWith(" recipe") || t.equals("crafting");
	}

	/** Client tick. */
	static void tick(NefConfig cfg) {
		if (cfg == null || !cfg.profitTracker) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			before = null;
			return;
		}
		Screen s = BidHelper.currentScreen();
		boolean open = s != null && craftMenu(s.getTitle().getString());
		if (open) {
			if (before == null) before = count(mc);                       // just opened: what you had
			closedTicks = 0;
			return;
		}
		if (before == null) return;
		if (++closedTicks < 10) return;                                   // let the server put the grid back
		Map<String, Long> after = count(mc);
		Map<String, Long> was = before;
		before = null;
		closedTicks = -1;
		long now = System.currentTimeMillis();
		for (Made m : detect(was, after, Crafts.recipes())) {
			Booked b = book(m, now, Crafts.livePrices(NefClient.data()));
			Chat.say(HudFormatter.line("[NEF] ", HudFormatter.GOLD,
					"Crafted " + fmtQty(b.qty()) + "× " + b.outName() + ": cost of goods ", HudFormatter.WHITE,
					HudFormatter.fmt(b.cogs()), HudFormatter.YELLOW,
					" (" + HudFormatter.fmt(b.fromBuys()) + " from your buys, " + HudFormatter.fmt(b.atMarket()) + " at today's prices"
							+ (b.unpriced() > 0 ? ", " + b.unpriced() + " unpriced" : "") + "). Sell it and NEF books the profit.",
					HudFormatter.GRAY));
		}
	}

	private static String fmtQty(double q) {
		return q == Math.rint(q) ? String.valueOf((long) q) : String.format(Locale.ROOT, "%.1f", q);
	}

	/** Your inventory, SkyBlock id → count (names remembered for the profit log, which uses display names). */
	private static Map<String, Long> count(Minecraft mc) {
		Map<String, Long> m = new HashMap<>();
		var inv = mc.player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack st = inv.getItem(i);
			if (st == null || st.isEmpty()) continue;
			String id = ItemKeys.keyFor(st);
			if (id == null) continue;
			m.merge(id, (long) st.getCount(), Long::sum);
			names.putIfAbsent(id, st.getHoverName().getString().replaceAll("§.", "").trim());
		}
		return m;
	}

	/**
	 * Pure: what was crafted between two inventory counts. An item counts when it went up and has a recipe; when it
	 * has several, the one whose ingredients went down the most is used.
	 */
	static List<Made> detect(Map<String, Long> before, Map<String, Long> after, Map<String, List<Crafts.Recipe>> recipes) {
		List<Made> out = new ArrayList<>();
		for (Map.Entry<String, Long> e : after.entrySet()) {
			String id = e.getKey();
			long gain = e.getValue() - before.getOrDefault(id, 0L);
			List<Crafts.Recipe> rs = recipes.get(id);
			if (gain <= 0 || rs == null || rs.isEmpty()) continue;
			Crafts.Recipe best = null;
			double bestScore = -1;
			for (Crafts.Recipe r : rs) {
				double need = 0, lost = 0;
				for (Crafts.Ing g : r.ings()) {
					double n = g.n() * gain / r.makes();
					need += n;
					lost += Math.min(n, Math.max(0, before.getOrDefault(g.id(), 0L) - after.getOrDefault(g.id(), 0L)));
				}
				double score = need > 0 ? lost / need : 0;
				if (score > bestScore) {
					bestScore = score;
					best = r;
				}
			}
			out.add(new Made(id, (double) gain / best.makes(), best));
		}
		return out;
	}

	/** Writes the craft to the profit log (ingredients used, output held at its cost of goods). */
	static Booked book(Made m, long ts, Crafts.Prices prices) {
		double fromBuys = 0, atMarket = 0;
		int unpriced = 0;
		Map<String, Crafts.Cost> memo = new HashMap<>();
		for (Crafts.Ing g : m.recipe().ings()) {
			double need = g.n() * m.crafts();
			double got = 0, paid = 0;
			for (String nm : nameOptions(g.id())) {
				if (need - got <= 1e-9) break;
				double[] c = ProfitLog.use(nm, need - got, ts);
				got += c[0];
				paid += c[1];
			}
			fromBuys += paid;
			double rest = need - got;
			if (rest > 1e-9) {
				Crafts.Cost c = prices == null ? null : Crafts.cost(g.id(), 0, prices, memo);
				if (c == null) unpriced++;
				else atMarket += rest * c.unit();
			}
		}
		String outName = names.getOrDefault(m.id(), Desk.pretty(m.id()));
		double cogs = fromBuys + atMarket;
		ProfitLog.crafted(outName, m.items(), cogs, ts);
		return new Booked(outName, m.items(), cogs, fromBuys, atMarket, unpriced);
	}

	/** The names an ingredient may have in the profit log: as shown in your inventory, and from its id. */
	private static List<String> nameOptions(String id) {
		List<String> l = new ArrayList<>();
		String seen = names.get(id);
		if (seen != null && !seen.isBlank()) l.add(seen);
		String p = Desk.pretty(id);
		if (l.stream().noneMatch(x -> x.equalsIgnoreCase(p))) l.add(p);
		return l;
	}
}

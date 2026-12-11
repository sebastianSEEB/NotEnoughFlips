package dev.notenoughflips;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.ToDoubleFunction;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Accessory planner: which accessories you're missing and which you can upgrade, cheapest first, with the Magical
 * Power each adds. What you own comes from your Accessory Bag (read when you open it in game, every page) and, with
 * your API key and Hypixel's Inventory API setting on, from your profile. The full list of accessories and their
 * upgrade families comes from the data site ({@code accessories.json}, built from the NEU item repo). Prices are the
 * lowest BIN on the auction house.
 */
final class Accessories {
	private Accessories() {}

	record Acc(String id, String name, String rarity, int mp, String family, int tier) {}

	/** One thing to buy: a missing accessory, or the next tier of one you have. */
	record Pick(String id, String name, String rarity, int mpGain, double price, boolean upgrade, String fromName) {
		double perMp() {
			return mpGain <= 0 ? Double.MAX_VALUE : price / mpGain;
		}
	}

	record Plan(List<Pick> picks, int owned, int mp, int unpriced, int maxMp) {}

	static final class Saved {
		Map<Integer, List<String>> pages = new TreeMap<>();   // Accessory Bag page → ids
		List<String> api = new ArrayList<>();
		long bagAt, apiAt;
	}

	private static final Gson GSON = new Gson();
	private static Saved saved;
	private static volatile JsonObject data;
	private static volatile long dataAt;

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("nef-accessories.json");
	}

	static synchronized Saved saved() {
		if (saved == null) {
			try {
				saved = GSON.fromJson(Files.readString(file(), StandardCharsets.UTF_8), Saved.class);
			} catch (Exception e) {
				saved = null;
			}
			if (saved == null) saved = new Saved();
			if (saved.pages == null) saved.pages = new TreeMap<>();
			if (saved.api == null) saved.api = new ArrayList<>();
		}
		return saved;
	}

	private static synchronized void save() {
		try {
			Files.writeString(file(), GSON.toJson(saved()), StandardCharsets.UTF_8);
		} catch (Exception ignored) {
			// next change saves again
		}
	}

	/** {dataUrl}/accessories.json, refreshed every 6 h. */
	static JsonObject data() {
		NefConfig cfg = NefClient.config();
		DataClient d = NefClient.data();
		long now = System.currentTimeMillis();
		if (cfg != null && d != null && now - dataAt > 6 * 3_600_000L && cfg.dataUrl != null && !cfg.dataUrl.isBlank()) {
			dataAt = now;
			d.getJsonPublic(cfg.dataUrl + "/accessories.json", 20).whenComplete((j, e) -> {
				if (j != null) data = j;
				else dataAt = now - 6 * 3_600_000L + 120_000L;             // try again in 2 min
			});
		}
		return data;
	}

	static Map<String, Acc> all(JsonObject j) {
		Map<String, Acc> out = new HashMap<>();
		JsonObject items = HudFormatter.obj(j, "items");
		if (items == null) return out;
		for (Map.Entry<String, JsonElement> e : items.entrySet()) {
			JsonObject o = e.getValue().getAsJsonObject();
			out.put(e.getKey(), new Acc(e.getKey(), HudFormatter.str(o, "name"), HudFormatter.str(o, "rarity"),
					o.get("mp").getAsInt(), HudFormatter.str(o, "family"), o.get("tier").getAsInt()));
		}
		return out;
	}

	static Map<String, List<String>> families(JsonObject j) {
		Map<String, List<String>> out = new HashMap<>();
		JsonObject f = HudFormatter.obj(j, "families");
		if (f == null) return out;
		for (Map.Entry<String, JsonElement> e : f.entrySet()) {
			List<String> l = new ArrayList<>();
			for (JsonElement x : e.getValue().getAsJsonArray()) l.add(x.getAsString());
			out.put(e.getKey(), l);
		}
		return out;
	}

	/** Every accessory you're known to have: Accessory Bag pages, the profile, and your inventory. */
	static Set<String> owned() {
		Saved s = saved();
		Set<String> out = new HashSet<>(s.api);
		for (List<String> p : s.pages.values()) out.addAll(p);
		for (String id : Owned.all().keySet()) out.add(id);
		return out;
	}

	static boolean known() {
		Saved s = saved();
		return !s.pages.isEmpty() || !s.api.isEmpty();
	}

	static String source() {
		Saved s = saved();
		long now = System.currentTimeMillis();
		if (!s.pages.isEmpty())
			return "Accessory Bag (" + s.pages.size() + " page" + (s.pages.size() == 1 ? "" : "s") + " seen, " + ProfitLog.ago(now - s.bagAt) + " ago)";
		if (!s.api.isEmpty()) return "your profile (" + ProfitLog.ago(now - s.apiAt) + " ago)";
		return null;
	}

	/** Your profile's accessory bag (only there with Hypixel's Inventory API setting on). */
	static void fromProfile(JsonObject member) {
		JsonObject bags = HudFormatter.obj(HudFormatter.obj(member, "inventory"), "bag_contents");
		JsonObject tb = HudFormatter.obj(bags, "talisman_bag");
		String b64 = HudFormatter.str(tb, "data");
		if (b64 == null || b64.isEmpty()) return;
		Map<String, Long> m = new HashMap<>();
		try {
			AhScanner.countItems(b64, m);
		} catch (Exception e) {
			return;
		}
		Saved s = saved();
		s.api = new ArrayList<>(m.keySet());
		s.apiAt = System.currentTimeMillis();
		save();
	}

	private static Screen seen;
	private static int seenHash;

	/** While an Accessory Bag page is open: note what's on it (only when the page changes). */
	static void scan(Screen s) {
		if (!(s instanceof AbstractContainerScreen<?> acs) || acs.getMenu() == null) return;
		String title = s.getTitle().getString().replaceAll("§.", "").trim();
		if (!title.startsWith("Accessory Bag")) return;
		int page = page(title);
		List<Slot> slots = acs.getMenu().slots;
		int n = Math.max(0, slots.size() - 36);
		List<String> ids = new ArrayList<>();
		int h = title.hashCode();
		for (int i = 0; i < n; i++) {
			ItemStack st = slots.get(i).getItem();
			if (st == null || st.isEmpty()) continue;
			String id = ItemKeys.keyFor(st);
			if (id == null) continue;
			ids.add(id);
			h = h * 31 + id.hashCode();
		}
		if (s == seen && h == seenHash) return;
		seen = s;
		seenHash = h;
		if (ids.isEmpty()) return;                                    // still loading
		Saved sv = saved();
		sv.pages.put(page, ids);
		sv.bagAt = System.currentTimeMillis();
		save();
	}

	/** Pure: "Accessory Bag (2/5)" → 2; no number → 1. */
	static int page(String title) {
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\((\\d+)/(\\d+)\\)").matcher(title);
		return m.find() ? Integer.parseInt(m.group(1)) : 1;
	}

	/**
	 * Pure: what to buy. For every family you have nothing from, its cheapest accessory that has a price; for every
	 * family you have, the next tier up (Magical Power gained = its MP minus the one it replaces). Cheapest first.
	 */
	static Plan plan(Map<String, Acc> all, Map<String, List<String>> fams, Set<String> owned, ToDoubleFunction<String> price) {
		List<Pick> picks = new ArrayList<>();
		int have = 0, mp = 0, unpriced = 0, maxMp = 0;
		for (Map.Entry<String, List<String>> e : fams.entrySet()) {
			List<String> m = e.getValue();
			maxMp += all.get(m.get(m.size() - 1)).mp();
			int top = -1;
			for (int i = 0; i < m.size(); i++) if (owned.contains(m.get(i))) top = i;
			if (top >= 0) {
				have++;
				Acc cur = all.get(m.get(top));
				mp += cur.mp();
				if (top + 1 < m.size()) {
					Acc next = all.get(m.get(top + 1));
					double p = price.applyAsDouble(next.id());
					if (p > 0) picks.add(new Pick(next.id(), next.name(), next.rarity(), next.mp() - cur.mp(), p, true, cur.name()));
					else unpriced++;
				}
				continue;
			}
			Acc best = null;
			double bestP = 0;
			for (String id : m) {
				double p = price.applyAsDouble(id);
				if (p > 0 && (best == null || p < bestP)) {
					best = all.get(id);
					bestP = p;
				}
			}
			if (best != null) picks.add(new Pick(best.id(), best.name(), best.rarity(), best.mp(), bestP, false, null));
			else unpriced++;
		}
		picks.sort((a, b) -> Double.compare(a.price(), b.price()));
		return new Plan(picks, have, mp, unpriced, maxMp);
	}

	/** The plan for you right now (null until the accessory list has loaded). */
	static Plan current() {
		JsonObject j = data();
		if (j == null) return null;
		return plan(all(j), families(j), owned(), Accessories::price);
	}

	/** Lowest BIN; a few accessories trade on the bazaar instead. 0 = no price. */
	static double price(String id) {
		MarketBook.Item it = MarketBook.get(id);
		if (it != null && it.lowest() > 0) return it.lowest();
		DataClient d = NefClient.data();
		DataClient.Live l = d == null ? null : d.live(id);
		return l != null && l.buy() > 0 ? l.buy() : 0;
	}

	/**
	 * The command a click runs: opens the cheapest BIN itself (/viewauction, like NEU's /neuah, works anywhere), or the
	 * AH search for the name when no auction id is known yet (that one needs a Booster Cookie away from the hub).
	 */
	static String openCommand(String id, String name) {
		String u = MarketBook.cheapestAuction(id);
		return u != null && u.matches("[0-9a-fA-F]{32}") ? "viewauction " + u : "ahs " + search(name);
	}

	/** The name as typed into the AH search (/ahs). */
	static String search(String name) {
		return name == null ? "" : name.replaceAll("§.", "").replaceAll("[^A-Za-z0-9 '\\-]", "").trim();
	}

	/** /nef acc [missing|upgrades]: the cheapest 15 in chat, each with a link that opens the AH search. */
	static void toChat(String filter) {
		Plan p = current();
		if (p == null) {
			Chat.say(HudFormatter.line("[NEF] ", HudFormatter.GOLD, "Loading the accessory list… try again in a moment.", HudFormatter.GRAY));
			return;
		}
		if (!known()) Chat.say(HudFormatter.line("[NEF] ", HudFormatter.GOLD,
				"Open your Accessory Bag and click through every page so NEF knows what you have.", HudFormatter.YELLOW));
		Chat.say(HudFormatter.line("[NEF] ", HudFormatter.GOLD, String.format(Locale.ROOT, "Accessories: you have %d (%d MP of %d). Cheapest to buy:",
				p.owned(), p.mp(), p.maxMp()), HudFormatter.WHITE));
		int k = 0;
		for (Pick x : p.picks()) {
			if ("missing".equals(filter) && x.upgrade() || "upgrades".equals(filter) && !x.upgrade()) continue;
			if (k++ >= 15) break;
			String what = x.upgrade() ? "upgrade from " + x.fromName() : "missing";
			Chat.say(HudFormatter.line(String.format(Locale.ROOT, " %2d. ", k), HudFormatter.GRAY, x.name(), HudFormatter.WHITE,
					" " + HudFormatter.fmt(x.price()) + " · +" + x.mpGain() + " MP (" + HudFormatter.fmt(x.perMp()) + "/MP) · " + what, HudFormatter.GRAY)
					.append(HudFormatter.link(" [buy]", HudFormatter.AQUA, "/" + openCommand(x.id(), x.name()),
							MarketBook.cheapestAuction(x.id()) != null ? "Open the cheapest " + x.name() + " (" + HudFormatter.fmt(x.price()) + ")"
									: "Search the AH for " + x.name())));
		}
		Chat.say(HudFormatter.line("  ", HudFormatter.GRAY, "Full list: /nef desk → Accessories", HudFormatter.GRAY));
	}
}

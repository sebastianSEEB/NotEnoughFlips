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
		Map<Integer, List<String>> pages = new TreeMap<>();   // Accessory Bag page → ids you have
		Map<Integer, List<String>> missing = new TreeMap<>(); // Accessory Bag page → ids the bag shows as not owned (0.27.3 bag)
		List<String> api = new ArrayList<>();
		List<String> covered = new ArrayList<>();             // Hypixel said "you already have this or a higher tier"
		List<String> extra = new ArrayList<>();               // seen as yours in a search / filtered bag view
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
			if (saved.missing == null) saved.missing = new TreeMap<>();
			if (saved.covered == null) saved.covered = new ArrayList<>();
			if (saved.extra == null) saved.extra = new ArrayList<>();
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

	/**
	 * Every accessory you're known to have: Accessory Bag pages, the profile, and your inventory. What the bag itself
	 * shows as not owned wins over an older profile copy.
	 */
	static Set<String> owned() {
		Saved s = saved();
		Set<String> out = new HashSet<>(s.api);
		for (String id : Owned.all().keySet()) out.add(id);
		if (s.bagAt >= s.apiAt) for (List<String> p : s.missing.values()) out.removeAll(p);
		for (List<String> p : s.pages.values()) out.addAll(p);
		out.addAll(s.covered);
		out.addAll(s.extra);
		return out;
	}

	private static volatile String lastItem;
	private static volatile long lastItemAt;

	/**
	 * Chat: remembers the item you just bought or claimed; when Hypixel then says "You already have this accessory or a
	 * higher tier in your Accessory Bag!", that accessory counts as covered from now on, so it's never suggested again.
	 */
	static void onChat(String raw) {
		String m = raw == null ? "" : raw.replaceAll("§.", "").trim();
		String item = boughtItem(m);
		if (item != null) {
			lastItem = item;
			lastItemAt = System.currentTimeMillis();
			return;
		}
		if (m.startsWith("You already have this accessory or a higher tier") && lastItem != null
				&& System.currentTimeMillis() - lastItemAt < 120_000L) {
			JsonObject j = data();
			if (j == null) return;
			String key = ItemMatch.norm(stripName(lastItem));
			for (Acc a : all(j).values()) {
				if (a.name() != null && ItemMatch.norm(a.name()).equals(key)) {
					Saved s = saved();
					if (!s.covered.contains(a.id())) {
						s.covered.add(a.id());
						save();
					}
					break;
				}
			}
		}
	}

	/** Pure: the item in "You claimed X from …'s auction!" / "You purchased X for N coins!", else null. */
	static String boughtItem(String m) {
		java.util.regex.Matcher a = java.util.regex.Pattern.compile("^You claimed (.+?) from .+'s auction!?$").matcher(m);
		if (a.find()) return a.group(1);
		java.util.regex.Matcher b = java.util.regex.Pattern.compile("^You purchased (.+?) for [\\d,.]+ coins!?$").matcher(m);
		return b.find() ? b.group(1) : null;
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
	private static volatile List<String> lastScan = List.of();

	/** Lines describing the last bag page read (for /nef acc scan). */
	static List<String> lastScan() {
		return lastScan;
	}

	/**
	 * While an Accessory Bag page is open, note which accessories it shows as yours. Since 0.27.3 the bag has a slot
	 * for every accessory, owned or not: a slot counts as missing when it's a placeholder (dye, glass pane, barrier)
	 * or its lore says you don't have it. Slots are matched by SkyBlock id, else by name.
	 */
	private static final java.util.Deque<String> TITLES = new java.util.ArrayDeque<>();

	/** The last few menu titles you opened (shown by /nef acc scan, to see what the bag is called). */
	static synchronized List<String> recentTitles() {
		return new ArrayList<>(TITLES);
	}

	static void scan(Screen s) {
		if (!(s instanceof AbstractContainerScreen<?> acs) || acs.getMenu() == null) return;
		String title = s.getTitle().getString().replaceAll("§.", "").trim();
		synchronized (Accessories.class) {
			if (!title.equals(TITLES.peekFirst())) {
				TITLES.remove(title);
				TITLES.addFirst(title);
				while (TITLES.size() > 6) TITLES.removeLast();
			}
		}
		String tl = title.toLowerCase(Locale.ROOT);
		boolean named = tl.contains("accessor") || tl.contains("talisman bag");
		JsonObject jj = data();
		if (jj == null) return;                                   // list not loaded yet: look again next frame
		int page = page(title);
		List<Slot> slots = acs.getMenu().slots;
		int n = Math.max(0, slots.size() - 36);
		int h = title.hashCode();
		for (int i = 0; i < n; i++) {
			ItemStack st = slots.get(i).getItem();
			if (st != null && !st.isEmpty()) h = h * 31 + st.getHoverName().getString().hashCode() + 7 * loreOf(st).size();
		}
		if (s == seen && h == seenHash) return;
		seen = s;
		seenHash = h;
		Map<String, String> byName = new HashMap<>();
		Map<String, Acc> all = all(jj);
		for (Acc a : all.values()) if (a.name() != null) byName.put(a.name().toLowerCase(Locale.ROOT), a.id());
		List<String> have = new ArrayList<>(), not = new ArrayList<>(), dump = new ArrayList<>();
		dump.add("Page " + page + " (" + title + ")");
		for (int i = 0; i < n; i++) {
			ItemStack st = slots.get(i).getItem();
			if (st == null || st.isEmpty()) continue;
			String name = st.getHoverName().getString().replaceAll("§.", "").trim();
			List<String> lore = loreOf(st);
			String id = ItemKeys.keyFor(st);
			if (id == null || !all.isEmpty() && !all.containsKey(id)) {
				String byN = byName.get(stripName(name).toLowerCase(Locale.ROOT));
				if (byN != null) id = byN;
			}
			if (id == null || !all.containsKey(id)) continue;                                // buttons, filler, other items
			String mat = st.getItem() == null ? "" : st.getItem().getDescriptionId();
			boolean missing = missing(mat, lore);
			(missing ? not : have).add(id);
			if (dump.size() < 60) dump.add((missing ? "  missing " : "  have    ") + id + " · " + name + " · " + mat
					+ (lore.isEmpty() ? "" : " · " + String.join(" / ", lore.subList(Math.max(0, lore.size() - 3), lore.size()))));
		}
		dump.add(have.size() + " have, " + not.size() + " missing on this page");
		// a menu not called "Accessory Bag" still counts when it's full of accessories (the bag after a rename)
		if (!named && have.size() + not.size() < 10) return;
		lastScan = dump;
		if (have.isEmpty() && not.isEmpty()) return;                    // still loading
		Saved sv = saved();
		long now = System.currentTimeMillis();
		boolean numbered = title.matches(".*\\(\\d+/\\d+\\).*");
		if (!numbered || !named) {
			// a search, filter or detail view: only learn what you HAVE from it, never overwrite a page
			boolean added = false;
			for (String id : have) if (!sv.extra.contains(id)) { sv.extra.add(id); added = true; }
			if (added) save();
			System.out.println("[NEF] Accessory Bag view \"" + title + "\": " + have.size() + " have (kept), " + not.size() + " missing (ignored)");
			return;
		}
		int before = sv.pages.getOrDefault(page, List.of()).size() + sv.missing.getOrDefault(page, List.of()).size();
		if (have.size() + not.size() < before && now - sv.bagAt < 10 * 60_000L) return;   // page still loading: keep the full read
		System.out.println("[NEF] Accessory Bag \"" + title + "\" page " + page + ": " + have.size() + " have, " + not.size() + " missing");
		sv.pages.put(page, have);
		sv.missing.put(page, not);
		sv.extra.removeAll(not);                                   // sold or taken out since
		sv.bagAt = now;
		save();
	}

	private static List<String> loreOf(ItemStack st) {
		List<String> out = new ArrayList<>();
		net.minecraft.world.item.component.ItemLore lore = st.get(net.minecraft.core.component.DataComponents.LORE);
		if (lore != null) for (net.minecraft.network.chat.Component c : lore.lines()) out.add(c.getString().replaceAll("§.", "").trim());
		return out;
	}

	/** "Speed Ring ✦" / "[Lvl 5] …" → the plain accessory name. */
	static String stripName(String name) {
		return name.replaceAll("[^A-Za-z0-9 '()\\-]", "").replaceAll("\\s+", " ").trim();
	}

	/** Pure: does a bag slot show an accessory you don't have? */
	static boolean missing(String material, List<String> lore) {
		String m = material == null ? "" : material.toLowerCase(Locale.ROOT);
		if (m.contains("dye") || m.contains("glass_pane") || m.contains("barrier") || m.contains("gray_") && !m.contains("skull")) return true;
		for (String l : lore) {
			String x = l.toLowerCase(Locale.ROOT);
			if (x.contains("you don't have") || x.contains("you do not have") || x.contains("not obtained") || x.contains("not owned")
					|| x.contains("you haven't") || x.contains("missing") || x.contains("click to view obtain") || x.contains("not unlocked")
					|| x.contains("you don't own") || x.contains("you do not own") || x.contains("not in your bag")) return true;
		}
		return false;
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
		return plan(all, fams, owned, null, price);
	}

	/**
	 * With {@code bagMissing} (the gray slots of the 0.27.3 Accessory Bag, which has one slot per family and shows your
	 * best tier in it) only those families count as missing: Hypixel's own grouping, so a lower tier of something you
	 * have is never suggested, even where NEF's family data is incomplete. Null = no bag scan, use NEF's families.
	 */
	static Plan plan(Map<String, Acc> all, Map<String, List<String>> fams, Set<String> owned, Set<String> bagMissing, ToDoubleFunction<String> price) {
		List<Pick> picks = new ArrayList<>();
		int have = 0, mp = 0, unpriced = 0, maxMp = 0;
		Set<String> missingFams = null;
		if (bagMissing != null) {
			missingFams = new HashSet<>();
			for (String id : bagMissing) {
				Acc a = all.get(id);
				if (a != null) missingFams.add(a.family());
			}
		}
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
					if (next.mp() - cur.mp() <= 0) continue;                     // no Magical Power gained (e.g. Broken → Cracked Piggy Bank): not worth listing
					if (p > 0) picks.add(new Pick(next.id(), next.name(), next.rarity(), next.mp() - cur.mp(), p, true, cur.name()));
					else unpriced++;
				}
				continue;
			}
			if (missingFams != null && !missingFams.contains(e.getKey())) continue;     // the bag doesn't list it as missing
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
		Saved s = saved();
		Set<String> bagMissing = null;
		if (!s.missing.isEmpty() && s.bagAt > 0) {
			bagMissing = new HashSet<>();
			for (List<String> l : s.missing.values()) bagMissing.addAll(l);
			bagMissing.removeAll(owned());                       // anything seen as yours anywhere wins
		}
		return plan(all(j), families(j), owned(), bagMissing, Accessories::price);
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

	/** /nef acc scan: what NEF read from the last Accessory Bag page, to check it sees your accessories right. */
	static void scanToChat() {
		List<String> l = lastScan();
		Saved s = saved();
		int have = 0, miss = 0;
		for (List<String> p : s.pages.values()) have += p.size();
		for (List<String> p : s.missing.values()) miss += p.size();
		Chat.say(HudFormatter.line("[NEF] ", HudFormatter.GOLD, String.format(Locale.ROOT, "Accessory Bag: %d pages read, %d you have, %d shown as missing.",
				s.pages.size(), have, miss), HudFormatter.WHITE));
		if (l.isEmpty()) {
			Chat.say(HudFormatter.line("  ", HudFormatter.GRAY, data() == null ? "The accessory list is still loading, try again in a moment."
					: "Open your Accessory Bag (/ab or the SkyBlock menu) and flip through every page.", HudFormatter.GRAY));
			List<String> t = recentTitles();
			if (!t.isEmpty()) Chat.say(HudFormatter.line("  ", HudFormatter.GRAY, "Menus you opened: " + String.join(" | ", t), HudFormatter.GRAY));
			return;
		}
		for (int i = 0; i < Math.min(12, l.size()); i++) Chat.say(HudFormatter.line("  ", HudFormatter.GRAY, Ollama.cut(l.get(i), 180), HudFormatter.GRAY));
		if (l.size() > 12) Chat.say(HudFormatter.line("  ", HudFormatter.GRAY, l.get(l.size() - 1), HudFormatter.GRAY));
	}

	/** Forget what was read from the bag (e.g. after selling accessories). */
	static void reset() {
		Saved s = saved();
		s.pages.clear();
		s.missing.clear();
		s.covered.clear();
		s.extra.clear();
		s.bagAt = 0;
		save();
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

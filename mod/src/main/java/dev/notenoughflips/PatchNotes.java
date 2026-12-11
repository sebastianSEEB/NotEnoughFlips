package dev.notenoughflips;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Update watcher. The data site publishes the text of new SkyBlock patch notes (tools/patch_notes.py); the local AI
 * reads each one once and lists every item it affects (recipe changes, new or removed sources, drop rates, NPC prices)
 * and which way that pushes it. NEF then matches the names to items itself and tracks the real price since the notes
 * came out, so you see at a glance what is already priced in and what isn't yet. Saved in config/nef-ai-updates.json.
 */
final class PatchNotes {
	private PatchNotes() {}

	/** One item a patch changes. {@code then}: its price when the notes came out (NaN until known). */
	static final class Change {
		String item, id, kind, effect, detail;
		double then = Double.NaN;
		String thenSrc;                    // "at release" (bazaar history) or "when read"
	}

	static final class Note {
		String url, title, model;
		long ts, readAt;
		List<Change> changes = new ArrayList<>();
		List<String> tips = new ArrayList<>();
		String error;
	}

	static final class Store {
		List<Note> notes = new ArrayList<>();
	}

	static final String[] EFFECTS = {"supply_up", "supply_down", "demand_up", "demand_down", "unclear"};
	static final String[] KINDS = {"recipe", "new_source", "removed_source", "drop_rate", "npc_price", "new_item", "stat_change", "other"};
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final long CHECK_EVERY = 30 * 60_000L;
	private static final int CHUNK = 9000;

	private static Store store;
	private static volatile boolean working;
	private static volatile String state = "";
	private static long checkedAt;

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("nef-ai-updates.json");
	}

	static synchronized Store store() {
		if (store == null) {
			try {
				store = GSON.fromJson(Files.readString(file(), StandardCharsets.UTF_8), Store.class);
			} catch (Exception e) {
				store = null;
			}
			if (store == null || store.notes == null) store = new Store();
		}
		return store;
	}

	private static synchronized void save() {
		try {
			Files.writeString(file(), GSON.toJson(store()), StandardCharsets.UTF_8);
		} catch (Exception ignored) {
			// next save will try again
		}
	}

	static List<Note> notes() {
		return store().notes;
	}

	static boolean working() {
		return working;
	}

	static String state() {
		return state;
	}

	/** Client tick: every 30 min (and 2 min after joining) look for patch notes the AI hasn't read yet. */
	static void tick(NefConfig cfg, DataClient data) {
		long now = System.currentTimeMillis();
		if (cfg == null || !cfg.ai || !cfg.aiUpdateWatch || data == null || working) return;
		if (checkedAt == 0) checkedAt = now - CHECK_EVERY + 120_000L;
		if (now - checkedAt < CHECK_EVERY) {
			if (now % 60_000L < 60) fillBaselines(data);
			return;
		}
		checkedAt = now;
		if (!Ollama.ready()) return;
		check(cfg, data, false);
	}

	/** Look now (the Desk's "Check now" button and /nef ai check). */
	static void check(NefConfig cfg, DataClient data, boolean tell) {
		if (working || cfg.dataUrl == null || cfg.dataUrl.isBlank()) return;
		working = true;
		state = "Looking for new patch notes…";
		data.getJsonPublic(cfg.dataUrl + "/patch_notes.json", 20).whenComplete((j, e) -> {
			try {
				Note next = null;
				JsonObject todo = null;
				if (j != null && j.has("threads")) {
					Set<String> done = new java.util.HashSet<>();
					for (Note n : notes()) if (n.error == null) done.add(n.url);
					for (JsonElement el : j.getAsJsonArray("threads")) {
						JsonObject t = el.getAsJsonObject();
						if (!done.contains(t.get("url").getAsString())) {
							todo = t;
							break;
						}
					}
				}
				if (todo == null) {
					state = j == null ? "Couldn't load the patch notes list." : "No new patch notes.";
					working = false;
					if (tell) Chat.say(HudFormatter.line("[NEF AI] ", HudFormatter.GOLD, state, HudFormatter.GRAY));
					return;
				}
				read(todo.get("url").getAsString(), todo.get("title").getAsString(), todo.get("ts").getAsLong(),
						todo.get("text").getAsString(), data).whenComplete((n, err) -> {
							working = false;
							if (err == null && n != null && n.error == null) check(cfg, data, false);   // read the next one right away
						});
			} catch (RuntimeException ex) {
				state = "Patch notes: " + ex.getMessage();
				working = false;
			}
		});
	}

	/** Let the AI read one set of patch notes, chunk by chunk, then price every item it found. */
	static CompletableFuture<Note> read(String url, String title, long ts, String text, DataClient data) {
		List<String> chunks = chunks(text, CHUNK, 8);
		Note note = new Note();
		note.url = url;
		note.title = title;
		note.ts = ts;
		note.model = Ollama.model();
		CompletableFuture<List<JsonObject>> all = CompletableFuture.completedFuture(new ArrayList<>());
		for (int i = 0; i < chunks.size(); i++) {
			final int k = i;
			all = all.thenCompose(acc -> {
				state = "Reading \"" + Ollama.cut(title, 40) + "\" (part " + (k + 1) + " of " + chunks.size() + ")…";
				return Ollama.chat(EXTRACT, "Patch notes: " + title + "\n\n" + chunks.get(k), schema(), 0.1, 240)
						.thenApply(txt -> {
							acc.addAll(parse(txt));
							return acc;
						});
			});
		}
		return all.handle((items, err) -> {
			if (err != null) {
				note.error = Ollama.cut(String.valueOf(err.getCause() == null ? err : err.getCause()), 160);
				state = "Couldn't read \"" + Ollama.cut(title, 40) + "\": " + note.error;
				remember(note);
				return note;
			}
			Map<String, String> names = data.itemNames();
			Set<String> known = data.bazaarAll().keySet();
			for (Change c : merge(items)) {
				c.id = ItemMatch.resolve(c.item, names, known);
				note.changes.add(c);
			}
			note.readAt = System.currentTimeMillis();
			fillBaselines(note, data);
			remember(note);
			long fresh = note.changes.stream().filter(c -> c.id != null).count();
			state = "Read \"" + Ollama.cut(title, 40) + "\": " + note.changes.size() + " items (" + fresh + " matched).";
			Chat.say(HudFormatter.line("[NEF AI] ", HudFormatter.GOLD, "Read the patch notes \"" + Ollama.cut(title, 60) + "\": "
					+ note.changes.size() + " items affected. See /nef desk → AI.", HudFormatter.WHITE));
			tips(note, data);
			return note;
		});
	}

	private static synchronized void remember(Note n) {
		List<Note> l = store().notes;
		l.removeIf(x -> x.url.equals(n.url));
		l.add(0, n);
		l.sort((a, b) -> Long.compare(b.ts, a.ts));
		while (l.size() > 12) l.remove(l.size() - 1);
		save();
	}

	// ---------------------------------------------------------------- prices

	/** The item's price now: bazaar middle of buy and sell, else the lowest BIN. NaN if unknown. */
	static double now(DataClient data, String id) {
		if (id == null || data == null) return Double.NaN;
		DataClient.Live l = data.live(id);
		if (l != null && l.buy() > 0 && l.sell() > 0) return (l.buy() + l.sell()) / 2;
		MarketBook.Item it = MarketBook.get(id);
		return it != null && it.lowest() > 0 ? it.lowest() : Double.NaN;
	}

	/** Pure: the price in a {time, buy, sell} series at time ts (last point at or before it), or NaN. */
	static double at(List<double[]> series, long ts) {
		if (series == null || series.isEmpty() || series.get(0)[0] > ts) return Double.NaN;
		double[] best = null;
		for (double[] p : series) if (p[0] <= ts) best = p;
		return best == null || best[1] <= 0 || best[2] <= 0 ? Double.NaN : (best[1] + best[2]) / 2;
	}

	static void fillBaselines(DataClient data) {
		boolean changed = false;
		for (Note n : notes()) changed |= fillBaselines(n, data);
		if (changed) save();
	}

	/** Price at release from the bazaar's week history; if that's not there (AH items, older notes) the price when read. */
	private static boolean fillBaselines(Note n, DataClient data) {
		boolean changed = false;
		for (Change c : n.changes) {
			if (c.id == null || !Double.isNaN(c.then)) continue;
			if (data.live(c.id) != null) {
				data.bazaarNormal(c.id);                                   // queues the week history
				double v = at(data.bazaarWeek(c.id), n.ts);
				if (!Double.isNaN(v)) {
					c.then = v;
					c.thenSrc = "at release";
					changed = true;
					continue;
				}
				if (System.currentTimeMillis() - n.readAt < 10 * 60_000L && n.ts > System.currentTimeMillis() - 7 * 86_400_000L) continue;
			}
			double v = now(data, c.id);
			if (!Double.isNaN(v)) {
				c.then = v;
				c.thenSrc = "when read";
				changed = true;
			}
		}
		return changed;
	}

	/** Pure: change since the notes, as a fraction (NaN if unknown). */
	static double move(double then, double now) {
		return Double.isNaN(then) || Double.isNaN(now) || then <= 0 ? Double.NaN : now / then - 1;
	}

	/**
	 * Pure: what the price has done so far against what the change should do to it. An item that should rise but hasn't
	 * moved yet is the interesting one ("not priced in").
	 */
	static String hint(String effect, double move) {
		boolean up = "demand_up".equals(effect) || "supply_down".equals(effect);
		boolean down = "supply_up".equals(effect) || "demand_down".equals(effect);
		if (!up && !down) return "";
		if (Double.isNaN(move)) return up ? "should rise" : "should fall";
		String pct = String.format(Locale.ROOT, "%+.0f%%", move * 100);
		if (up) return move < 0.05 ? "not priced in yet" : "already up " + pct;
		return move > -0.05 ? "may still fall" : "already down " + pct;
	}

	static String effectText(String effect) {
		return switch (effect == null ? "" : effect) {
			case "supply_up" -> "more supply";
			case "supply_down" -> "less supply";
			case "demand_up" -> "more demand";
			case "demand_down" -> "less demand";
			default -> "unclear";
		};
	}

	// ---------------------------------------------------------------- tips

	/** A few tips from the changes and the real price moves (asked again with the Desk's "Refresh tips"). */
	static CompletableFuture<Void> tips(Note n, DataClient data) {
		StringBuilder sb = new StringBuilder();
		int k = 0;
		for (Change c : n.changes) {
			if (c.id == null || k++ >= 40) continue;
			double nowP = now(data, c.id), mv = move(c.then, nowP);
			sb.append("- ").append(c.item).append(" | ").append(effectText(c.effect)).append(" | ").append(c.detail);
			if (!Double.isNaN(c.then) && !Double.isNaN(nowP))
				sb.append(String.format(Locale.ROOT, " | price %s → now %s (%+.0f%%)", HudFormatter.fmt(c.then), HudFormatter.fmt(nowP), mv * 100));
			sb.append(" | ").append(hint(c.effect, mv)).append('\n');
		}
		if (sb.length() == 0) return CompletableFuture.completedFuture(null);
		JsonObject schema = arraySchema("tips");
		return Ollama.chat(TIPS, "Update: " + n.title + "\n\n" + sb, schema, 0.3, 180).handle((txt, e) -> {
			if (e == null) {
				n.tips = strings(txt, "tips", 5);
				save();
			}
			return null;
		});
	}

	// ---------------------------------------------------------------- pure helpers (tested)

	/** Split text into pieces of at most {@code max} characters at line breaks; at most {@code maxChunks} pieces. */
	static List<String> chunks(String text, int max, int maxChunks) {
		List<String> out = new ArrayList<>();
		StringBuilder cur = new StringBuilder();
		for (String line : text.split("\n")) {
			if (line.length() > max) line = line.substring(0, max);
			if (cur.length() + line.length() + 1 > max) {
				out.add(cur.toString());
				cur.setLength(0);
				if (out.size() >= maxChunks) return out;
			}
			cur.append(line).append('\n');
		}
		if (cur.length() > 0 && out.size() < maxChunks) out.add(cur.toString());
		return out;
	}

	/** The model's JSON answer → change objects (bad entries skipped). */
	static List<JsonObject> parse(String json) {
		List<JsonObject> out = new ArrayList<>();
		try {
			JsonObject o = JsonParser.parseString(json).getAsJsonObject();
			if (!o.has("changes")) return out;
			for (JsonElement e : o.getAsJsonArray("changes")) {
				if (!e.isJsonObject()) continue;
				JsonObject c = e.getAsJsonObject();
				if (!c.has("item") || c.get("item").getAsString().isBlank()) continue;
				out.add(c);
			}
		} catch (RuntimeException ignored) {
			// a broken answer just adds nothing
		}
		return out;
	}

	/** One entry per item (the first mention wins; a clear effect beats "unclear"). */
	static List<Change> merge(List<JsonObject> raw) {
		Map<String, Change> m = new LinkedHashMap<>();
		for (JsonObject o : raw) {
			Change c = new Change();
			c.item = o.get("item").getAsString().trim();
			c.kind = str(o, "kind", "other");
			c.effect = str(o, "effect", "unclear");
			c.detail = Ollama.cut(str(o, "detail", ""), 160);
			String k = ItemMatch.norm(c.item);
			Change old = m.get(k);
			if (old == null || "unclear".equals(old.effect) && !"unclear".equals(c.effect)) m.put(k, c);
		}
		return new ArrayList<>(m.values());
	}

	static List<String> strings(String json, String key, int max) {
		List<String> out = new ArrayList<>();
		try {
			JsonObject o = JsonParser.parseString(json).getAsJsonObject();
			for (JsonElement e : o.getAsJsonArray(key)) {
				String s = e.getAsString().trim();
				if (!s.isEmpty() && out.size() < max) out.add(s);
			}
		} catch (RuntimeException ignored) {
			// nothing usable
		}
		return out;
	}

	private static String str(JsonObject o, String k, String def) {
		return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : def;
	}

	static JsonObject schema() {
		JsonObject item = new JsonObject();
		item.addProperty("type", "object");
		JsonObject props = new JsonObject();
		props.add("item", type("string"));
		props.add("kind", enumOf(KINDS));
		props.add("effect", enumOf(EFFECTS));
		props.add("detail", type("string"));
		item.add("properties", props);
		JsonArray req = new JsonArray();
		for (String r : new String[]{"item", "kind", "effect", "detail"}) req.add(r);
		item.add("required", req);
		JsonObject arr = new JsonObject();
		arr.addProperty("type", "array");
		arr.add("items", item);
		JsonObject root = new JsonObject();
		root.addProperty("type", "object");
		JsonObject rp = new JsonObject();
		rp.add("changes", arr);
		root.add("properties", rp);
		JsonArray rr = new JsonArray();
		rr.add("changes");
		root.add("required", rr);
		return root;
	}

	static JsonObject arraySchema(String key) {
		JsonObject arr = new JsonObject();
		arr.addProperty("type", "array");
		arr.add("items", type("string"));
		JsonObject root = new JsonObject();
		root.addProperty("type", "object");
		JsonObject rp = new JsonObject();
		rp.add(key, arr);
		root.add("properties", rp);
		JsonArray rr = new JsonArray();
		rr.add(key);
		root.add("required", rr);
		return root;
	}

	private static JsonObject type(String t) {
		JsonObject o = new JsonObject();
		o.addProperty("type", t);
		return o;
	}

	private static JsonObject enumOf(String[] vals) {
		JsonObject o = type("string");
		JsonArray a = new JsonArray();
		for (String v : vals) a.add(v);
		o.add("enum", a);
		return o;
	}

	static final String EXTRACT = """
			You read Hypixel SkyBlock patch notes and list every change that affects what a tradeable item is worth on the \
			Bazaar or the Auction House. Answer with JSON only.
			One entry per affected item (materials, drops, enchanted books, gear, pets, accessories, upgrades):
			- item: the item's in-game name, singular, as written in the notes (e.g. "Wolf Tooth", "Enchanted Sponge", "Growth VII").
			- kind: recipe, new_source, removed_source, drop_rate, npc_price, new_item, stat_change or other.
			- effect on that item: supply_up (more of it will exist: new or easier source, higher drop rate, cheaper recipe for it),
			  supply_down (harder to get, source removed), demand_up (more of it is needed: a recipe now uses more of it, a new
			  recipe uses it, it got stronger), demand_down (less needed, weaker), unclear.
			- detail: one short sentence with the numbers from the notes, e.g. "Enchanted Sponge now needs 160 Sponge (was 40)".
			A recipe change affects the item made AND its ingredients: list each ingredient whose amount changed too.
			Skip mobs, NPCs, areas, skills, cosmetics-only changes and bug fixes. Only use what the text says; never invent \
			items, numbers or changes. If nothing in this part affects an item, return {"changes": []}.""";

	static final String TIPS = """
			You are a careful Hypixel SkyBlock trading assistant. Below are the items a game update changed, what the change \
			does to each, and how its real price moved since. Write 3 to 5 tips (each under 30 words) on what to buy, hold or \
			sell now and why. Prefer items whose effect is not priced in yet; say when something already moved. Only use the \
			items and numbers given. Never suggest macros, automation or anything against Hypixel's rules. Answer with JSON: \
			{"tips": ["...", "..."]}""";
}

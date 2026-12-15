package dev.notenoughflips;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

/**
 * Experimentation Table helpers: they show what to click, you click it. Hypixel allows solvers that only highlight;
 * nothing here clicks for you.
 * <ul>
 * <li>Chronomatron: remembers the order the colours flash; on your turn it writes it under each colour like a guitar
 * tab (red played 1st and 4th shows "1 4" under red), greys out what you've pressed and highlights only the colour to
 * press now. Nothing is drawn on the board while it plays the sequence.</li>
 * <li>Ultrasequencer: remembers the numbers before they're hidden; on your turn every square shows its number, the
 * next one green, the one after yellow.</li>
 * <li>Superpairs: remembers every tile you've turned over and shows it after it flips back; matching pairs get the
 * same number and colour, powerups are pink.</li>
 * </ul>
 */
final class Experiments {
	private Experiments() {}

	enum Game { NONE, CHRONO, ULTRA, SUPER }

	private static NefConfig cfg;

	static void init(NefConfig config) {
		cfg = config;
	}

	static Game game(String title) {
		if (title.startsWith("Chronomatron (")) return Game.CHRONO;
		if (title.startsWith("Ultrasequencer (")) return Game.ULTRA;
		if (title.startsWith("Superpairs (")) return Game.SUPER;
		return Game.NONE;
	}

	// ---- Chronomatron: pure tracker ----

	/**
	 * Follows the colours (not the slots: a colour's squares light up one packet at a time, and half-lit columns used to
	 * turn into extra steps). Each round the game replays the whole sequence; the n-th flash of a replay is step n, so a
	 * flash seen twice can't add a step, and a step misread once is put right by the next replay.
	 */
	static final class Chrono {
		final List<String> seq = new ArrayList<>();
		int done;                                    // steps you've clicked this round
		private int shown;                           // flashes seen in this replay
		private String lit;
		private boolean watching = true;

		/** Every frame while it's showing: the colour lit right now, null between flashes. */
		void watch(String nowLit) {
			if (!watching) {                          // a new round: the replay starts from step 1
				watching = true;
				shown = 0;
				done = 0;
				lit = null;
			}
			if (nowLit != null && !nowLit.equals(lit)) {
				if (shown < seq.size()) seq.set(shown, nowLit);
				else seq.add(nowLit);
				shown++;
			}
			lit = nowLit;
		}

		void yourTurn() {
			if (watching && shown > 0 && shown < seq.size()) seq.subList(shown, seq.size()).clear();
			watching = false;
			lit = null;
		}

		/** You clicked a square of this colour on your turn. */
		void clicked(String colour) {
			if (!watching && colour != null && done < seq.size() && seq.get(done).equals(colour)) done++;
		}

		String next() {
			return done < seq.size() ? seq.get(done) : null;
		}

		/** Each colour → the steps it's played on, 1-based, in the order the colours first appear. */
		Map<String, List<Integer>> tab() {
			Map<String, List<Integer>> out = new LinkedHashMap<>();
			for (int i = 0; i < seq.size(); i++) out.computeIfAbsent(seq.get(i), k -> new ArrayList<>()).add(i + 1);
			return out;
		}
	}

	/** "minecraft:red_stained_glass" / "minecraft:red_terracotta" → "red"; null for anything that isn't a colour square. */
	static String colour(String id) {
		String i = id.substring(id.indexOf(':') + 1);
		for (String suf : new String[]{"_stained_glass_pane", "_stained_glass", "_terracotta"})
			if (i.endsWith(suf)) return i.substring(0, i.length() - suf.length());
		return null;
	}

	/** Pure: the colour lit this frame, given the colours lit and the one lit last frame (mid-change both can show). */
	static String litNow(Set<String> litColours, String before) {
		if (litColours.isEmpty()) return null;
		for (String c : litColours) if (!c.equals(before)) return c;
		return before;
	}

	// ---- Ultrasequencer: pure tracker ----

	static final class Ultra {
		final Map<Integer, Integer> number = new HashMap<>();   // slot → its number
		List<Integer> order = List.of();
		int done;
		private boolean watching = true;

		/** While you watch: slot → number of every numbered square on show. */
		void watch(Map<Integer, Integer> shown) {
			if (!watching) {
				watching = true;
				number.clear();
				order = List.of();
				done = 0;
			}
			if (!shown.isEmpty()) {
				number.clear();
				number.putAll(shown);
			}
		}

		void yourTurn() {
			if (watching) {
				List<Integer> o = new ArrayList<>(number.keySet());
				o.sort((a, b) -> Integer.compare(number.get(a), number.get(b)));
				order = o;
				done = 0;
			}
			watching = false;
		}

		void clicked(int slot) {
			if (!watching && done < order.size() && order.get(done) == slot) done++;
		}

		int next(int ahead) {
			int i = done + ahead;
			return i < order.size() ? order.get(i) : -1;
		}
	}

	// ---- Superpairs: pure tracker ----

	static final class Pairs {
		final Map<Integer, String> seen = new LinkedHashMap<>();   // slot → what was under it
		final Set<Integer> powerups = new TreeSet<>();

		void reveal(int slot, String key, boolean powerup) {
			seen.put(slot, key);
			if (powerup) powerups.add(slot);
		}

		/** Pair number for each slot whose match has also been seen (1, 2, 3… in the order found). */
		Map<Integer, Integer> pairs() {
			Map<String, List<Integer>> by = new LinkedHashMap<>();
			for (var e : seen.entrySet()) if (!powerups.contains(e.getKey())) by.computeIfAbsent(e.getValue(), k -> new ArrayList<>()).add(e.getKey());
			Map<Integer, Integer> out = new HashMap<>();
			int n = 0;
			for (List<Integer> l : by.values()) {
				if (l.size() < 2) continue;
				n++;
				for (int s : l) out.put(s, n);
			}
			return out;
		}
	}

	// ---- in the game ----

	private static Screen current;
	private static Chrono chrono = new Chrono();
	private static String chronoLit;
	private static Ultra ultra = new Ultra();
	private static Pairs pairs = new Pairs();
	private static final int[] PAIR_COLORS = {0xFF55FF55, 0xFF55FFFF, 0xFFFFFF55, 0xFFFF5555, 0xFF5555FF, 0xFFFFAA00,
			0xFFAAAAAA, 0xFF00AA00, 0xFF00AAAA, 0xFFAA00AA};

	private static String id(ItemStack st) {
		return st == null || st.isEmpty() ? "" : String.valueOf(st.getItem());     // e.g. "minecraft:clock"
	}

	private static boolean glass(String id) {
		return id.endsWith("stained_glass") || id.endsWith("stained_glass_pane");
	}

	private static boolean dye(String id) {
		return id.endsWith("_dye") || id.endsWith("ink_sac") || id.endsWith("bone_meal") || id.endsWith("lapis_lazuli")
				|| id.endsWith("cocoa_beans");
	}

	private static boolean status(ItemStack st) {
		String id = id(st);
		return id.endsWith("clock") || id.endsWith("bookshelf") || id.endsWith("cauldron")
				|| id.endsWith("glowstone") && !st.getHoverName().getString().contains("Enchanted Book");
	}

	private static List<String> lore(ItemStack st) {
		List<String> out = new ArrayList<>();
		ItemLore l = st.get(DataComponents.LORE);
		if (l != null) for (Component c : l.lines()) out.add(c.getString().replaceAll("§.", ""));
		return out;
	}

	/** Glowstone in the menu = watch, a clock = your turn; null = neither on show. */
	private static Boolean watching(List<Slot> slots, int n) {
		for (int i = 0; i < n; i++) {
			String id = id(slots.get(i).getItem());
			if (id.endsWith("glowstone") && !slots.get(i).getItem().getHoverName().getString().contains("Enchanted Book")) return true;
			if (id.endsWith("clock")) return false;
		}
		return null;
	}

	private static int containerSlots(AbstractContainerScreen<?> acs) {
		return Math.max(0, acs.getMenu().slots.size() - 36);
	}

	static void paint(Screen s, Highlight.Painter p) {
		if (cfg == null || !cfg.experimentSolver || !(s instanceof AbstractContainerScreen<?> acs) || acs.getMenu() == null) return;
		Game g = game(s.getTitle().getString().replaceAll("§.", ""));
		if (g == Game.NONE) return;
		if (s != current) {                                                  // a new game
			current = s;
			chrono = new Chrono();
			chronoLit = null;
			ultra = new Ultra();
			pairs = new Pairs();
		}
		List<Slot> slots = acs.getMenu().slots;
		int n = containerSlots(acs);
		int[] box = GuiPos.box(acs);
		Boolean w = watching(slots, n);
		switch (g) {
			case CHRONO -> {
				if (w == null) return;
				if (w) {
					Set<String> lit = new TreeSet<>();
					for (int i = 0; i < n; i++) {
						String id = id(slots.get(i).getItem());
						if (id.endsWith("terracotta") && colour(id) != null) lit.add(colour(id));
					}
					chronoLit = litNow(lit, chronoLit);
					chrono.watch(chronoLit);
					label(p, box, "Watching · " + chrono.seq.size() + " so far");          // nothing drawn on the board meanwhile
				} else {
					chrono.yourTurn();
					chronoLit = null;
					String next = chrono.next();
					for (int i = 0; i < n; i++)                                            // only the colour to press now
						if (next != null && next.equals(colour(id(slots.get(i).getItem())))) mark(p, box, slots.get(i), 0xFF55FF55, null);
					tab(p, box, slots, n, chrono);
					label(p, box, "Step " + Math.min(chrono.done + 1, chrono.seq.size()) + " of " + chrono.seq.size());
				}
			}
			case ULTRA -> {
				if (w == null) return;
				if (w) {
					Map<Integer, Integer> shown = new HashMap<>();
					for (int i = 0; i < n; i++) {
						ItemStack st = slots.get(i).getItem();
						if (dye(id(st))) shown.put(i, st.getCount());
					}
					ultra.watch(shown);
				} else {
					ultra.yourTurn();
					for (var e : ultra.number.entrySet()) number(p, box, slots.get(e.getKey()), String.valueOf(e.getValue()));
					int b = ultra.next(1), a = ultra.next(0);
					if (b >= 0) mark(p, box, slots.get(b), 0xFFFFFF55, null);
					if (a >= 0) mark(p, box, slots.get(a), 0xFF55FF55, null);
				}
				label(p, box, w ? "Remembering " + ultra.number.size() + " numbers" : "Next: " + (ultra.done + 1));
			}
			case SUPER -> {
				for (int i = 0; i < n; i++) {
					ItemStack st = slots.get(i).getItem();
					String id = id(st);
					if (id.isEmpty() || glass(id) || status(st)) continue;
					List<String> lr = lore(st);
					boolean power = lr.stream().anyMatch(l -> l.toLowerCase().contains("powerup"));
					String first = lr.isEmpty() ? "" : lr.get(0);
					pairs.reveal(i, id + "|" + st.getHoverName().getString() + "|" + st.getCount() + "|" + first, power);
				}
				Map<Integer, Integer> pr = pairs.pairs();
				for (int i = 0; i < n; i++) {
					if (!glass(id(slots.get(i).getItem()))) continue;              // only tiles that are face down now
					Integer k = pr.get(i);
					if (pairs.powerups.contains(i)) mark(p, box, slots.get(i), 0xFFFF55FF, "P");
					else if (k != null) mark(p, box, slots.get(i), PAIR_COLORS[(k - 1) % PAIR_COLORS.length], String.valueOf(k));
					else if (pairs.seen.containsKey(i)) {
						String nm = pairs.seen.get(i).split("\\|")[1].replaceAll("§.", "");
						number(p, box, slots.get(i), nm.length() > 2 ? nm.substring(0, 2) : nm);
					}
				}
				label(p, box, pr.size() / 2 + " pairs known · " + pairs.seen.size() + " seen");
			}
			default -> {}
		}
	}

	/** Your clicks on your turn move the "next" marker along. */
	static void clicked(Screen s, double mx, double my) {
		if (cfg == null || !cfg.experimentSolver || s != current || !(s instanceof AbstractContainerScreen<?> acs)) return;
		int[] box = GuiPos.box(acs);
		List<Slot> slots = acs.getMenu().slots;
		for (int i = 0; i < containerSlots(acs); i++) {
			Slot sl = slots.get(i);
			int x = box[0] + sl.x, y = box[1] + sl.y;
			if (mx >= x && mx < x + 16 && my >= y && my < y + 16) {
				chrono.clicked(colour(id(sl.getItem())));
				ultra.clicked(i);
				return;
			}
		}
	}

	/** On your turn, under each colour's column: the steps it's played on, wrapped to the column's width. */
	private static void tab(Highlight.Painter p, int[] box, List<Slot> slots, int n, Chrono c) {
		for (var e : c.tab().entrySet()) {
			List<Slot> col = new ArrayList<>();
			for (int i = 0; i < n; i++) if (e.getKey().equals(colour(id(slots.get(i).getItem())))) col.add(slots.get(i));
			if (col.isEmpty()) continue;
			int bottom = Integer.MIN_VALUE, left = Integer.MAX_VALUE, right = Integer.MIN_VALUE;
			for (Slot sl : col) bottom = Math.max(bottom, sl.y);
			for (Slot sl : col) {
				if (sl.y != bottom) continue;
				left = Math.min(left, sl.x);
				right = Math.max(right, sl.x + 16);
			}
			int x0 = box[0] + left - 1, width = Math.max(18, right - left + 2), y = box[1] + bottom + 17;
			List<List<Integer>> lines = new ArrayList<>();
			List<Integer> line = new ArrayList<>();
			int used = 0;
			for (int step : e.getValue()) {
				int sw = w(String.valueOf(step)) + (line.isEmpty() ? 0 : 3);
				if (!line.isEmpty() && used + sw > width) {
					lines.add(line);
					line = new ArrayList<>();
					sw = w(String.valueOf(step));
					used = 0;
				}
				line.add(step);
				used += sw;
			}
			if (!line.isEmpty()) lines.add(line);
			for (List<Integer> l : lines) {
				int lw = -3;
				for (int step : l) lw += w(String.valueOf(step)) + 3;
				int x = x0 + (width - lw) / 2;
				p.fill(x - 1, y - 1, x + lw + 1, y + 9, 0xC0000000);
				for (int step : l) {
					String t = String.valueOf(step);
					p.text(t, x, y, step <= c.done ? 0xFF777777 : step == c.done + 1 ? 0xFF55FF55 : 0xFFFFFFFF);
					x += w(t) + 3;
				}
				y += 10;
			}
		}
	}

	private static void mark(Highlight.Painter p, int[] box, Slot sl, int col, String text) {
		int x = box[0] + sl.x, y = box[1] + sl.y;
		p.fill(x, y, x + 16, y + 16, (col & 0x00FFFFFF) | 0x70000000);
		p.fill(x - 1, y - 1, x + 17, y, col);
		p.fill(x - 1, y + 16, x + 17, y + 17, col);
		p.fill(x - 1, y, x, y + 16, col);
		p.fill(x + 16, y, x + 17, y + 16, col);
		if (text != null) p.text(text, x + 17 - w(text), y + 9, 0xFFFFFFFF);
	}

	private static void number(Highlight.Painter p, int[] box, Slot sl, String text) {
		int x = box[0] + sl.x, y = box[1] + sl.y;
		p.fill(x, y, x + 16, y + 16, 0x90000000);
		p.text(text, x + 8 - w(text) / 2, y + 4, 0xFFFFFFFF);
	}

	private static void label(Highlight.Painter p, int[] box, String t) {
		int x = box[0] + box[2] - 7 - w(t);
		p.fill(x - 2, box[1] + 4, x + w(t) + 2, box[1] + 15, 0xC0000000);
		p.text(t, x, box[1] + 6, 0xFF55FFFF);
	}

	private static int w(String t) {
		return Minecraft.getInstance().font.width(t);
	}
}

package dev.notenoughflips;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * Trade Desk: a simple ERP for your SkyBlock trading. The "DESK" button above the inventory (or /nef desk) turns the
 * inventory screen into a full-screen desk with six sections:
 *
 *   Home      key numbers, a to-do list (collect coins, outbid, overpriced listings, losses, tips) and what ends next
 *   Stock     everything you have on the AH, with filters (listed, winning, to collect)
 *   Buying    your bids: your bid, top bid, what the item is worth, profit, time left
 *   Selling   your listings: price, worth, what you get after tax, time left
 *   Finance   where your coins are and will be once everything settles, and the profit you made
 *   Market    bazaar prices (your watch list with 7-day charts) and bazaar tips (misprices, correlations)
 *
 * Clicks inside the desk never reach the inventory. Clicking a row opens that auction with /viewauction; you act yourself.
 */
final class Desk {
	// the mod's panel look (McStyle): dark see-through panels with blue edge lines, white text, chat colours
	private static final int BG = 0xC0101010, PANEL = McStyle.PANEL, INK = McStyle.TEXT, MUTED = McStyle.MUTED, LINE = McStyle.LINE,
			ORANGE = 0xFFFFAA00, GREEN = 0xFF55FF55, RED = 0xFFFF5555, AMBER = 0xFFFFAA00, BLUE = 0xFF7FB4F0,
			LILAC = 0xFFB07CF0, YELLOW = 0xFFFFFF55, CHIP = McStyle.CHIP, ZEBRA = 0x14FFFFFF;
	// chat colours (§a §c §6 §e §7 §f) for text on dark boxes
	private static final int C_GREEN = 0xFF55FF55, C_RED = 0xFFFF5555, C_GOLD = 0xFFFFAA00, C_YELLOW = 0xFFFFFF55,
			C_GRAY = 0xFFAAAAAA, C_WHITE = 0xFFFFFFFF, C_AQUA = 0xFF55FFFF;
	static final String[] DEFAULT_BAZAAR = {"STOCK_OF_STONKS", "ULTIMATE_CARROT_CANDY", "SUPERB_CARROT_CANDY", "GREAT_CARROT_CANDY",
			"SIMPLE_CARROT_CANDY", "PURPLE_CANDY", "GREEN_CANDY", "DARK_CANDY", "ROCK_CANDY"};

	private record Btn(int x1, int y1, int x2, int y2, Runnable action) {}

	/** One to-do on the Home page. level: 0 = problem, 1 = needs you, 2 = good news, 3 = tip. */
	private record Todo(int level, String title, String text, Runnable action) {}

	private static NefConfig cfg;
	private static DataClient data;
	private static boolean on;
	private static String win = "home";
	private static String stockFilter = "all";
	private static String marketView = "prices";
	private static String coinsView = "summary";
	private static boolean biWeek = true;
	private static int page;
	private static String bzSel;
	private static final List<Btn> buttons = new ArrayList<>();

	private Desk() {}

	static void init(NefConfig config, DataClient client) {
		cfg = config;
		data = client;
	}

	static boolean isOn() {
		return on;
	}

	/** Open the Trade Desk on one section (e.g. "settings"). */
	static void show(String id) {
		on = true;
		open(id);
		FcfPanel.refresh(true);
	}

	static void toggle() {
		on = !on;
		page = 0;
		if (on) FcfPanel.refresh(true);
	}

	private static Minecraft mc() {
		return Minecraft.getInstance();
	}

	private static int w(String t) {
		return mc().font.width(t);
	}

	private static void btn(int x1, int y1, int x2, int y2, Runnable r) {
		buttons.add(new Btn(x1, y1, x2, y2, r));
	}

	private static void open(String id) {
		win = id;
		page = 0;
	}

	// ================================================================== entry points
	static void paint(Screen s, Highlight.Painter p) {
		if (!on) return;
		buttons.clear();
		FcfPanel.refresh(false);
		int W = s.width, H = s.height;
		p.fill(0, 0, W, H, BG);
		JsonObject rep = FcfPanel.report();
		JsonObject f = HudFormatter.obj(rep, "fcf");
		JsonObject n = HudFormatter.obj(f, "now");
		List<JsonObject> pos = positions(f);

		int colW = Math.min(118, Math.max(92, W / 6));
		sidebar(p, 0, 0, colW, H, n, pos);
		int deskX = colW + 8, deskW = W - deskX - 6;
		window(p, deskX, 6, deskW, H - 12, f, n, pos);
	}

	/** Returns true when the Trade Desk is open (the click is used here and must not reach the inventory). */
	static boolean click(double mx, double my) {
		if (!on) return false;
		for (int i = buttons.size() - 1; i >= 0; i--) {
			Btn b = buttons.get(i);
			if (mx >= b.x1() && mx < b.x2() && my >= b.y1() && my < b.y2()) {
				b.action().run();
				break;
			}
		}
		return true;
	}

	// ================================================================== data
	private static List<JsonObject> positions(JsonObject f) {
		List<JsonObject> out = new ArrayList<>();
		JsonElement pe = f == null || !f.has("positions") ? null : f.get("positions");
		if (pe != null && pe.isJsonArray()) for (JsonElement e : pe.getAsJsonArray()) out.add(e.getAsJsonObject());
		return out;
	}

	private static double d(JsonObject o, String k) {
		return FcfPanel.d(o, k);
	}

	private static String str(JsonObject o, String k) {
		return o == null ? null : FcfPanel.str(o, k);
	}

	private static String item(JsonObject o) {
		String it = str(o, "item");
		if (it == null) it = str(o, "key");
		return it == null ? "?" : it.replaceAll("§.", "");
	}

	private static boolean sale(JsonObject o) {
		return "sale".equals(str(o, "role"));
	}

	private static boolean winning(JsonObject o) {
		return "winning".equals(str(o, "status"));
	}

	private static boolean outbid(JsonObject o) {
		return "outbid".equals(str(o, "status"));
	}

	private static boolean ended(JsonObject o) {
		return o.has("ended") && o.get("ended").getAsBoolean();
	}

	private static boolean overpriced(JsonObject o) {
		return sale(o) && o.has("overpriced") && o.get("overpriced").getAsBoolean();
	}

	private static boolean toCollect(JsonObject o) {
		return ended(o) || outbid(o);
	}

	/** Coins (or item value) waiting to be claimed for one position. */
	private static double collectAmount(JsonObject o) {
		return outbid(o) ? d(o, "amount") : sale(o) ? d(o, "net") : d(o, "value");
	}

	private static String fmt(double v) {
		return HudFormatter.fmt(v);
	}

	private static String signed(double v) {
		return (v >= 0 ? "+" : "−") + fmt(Math.abs(v));
	}

	private static String ends(JsonObject o) {
		Double e = HudFormatter.num(o, "end");
		if (e == null) return "";
		long mins = (long) ((e - System.currentTimeMillis()) / 60000);
		if (mins <= 0) return "ended";
		return mins < 60 ? mins + "m" : mins < 24 * 60 ? (mins / 60) + "h " + (mins % 60) + "m" : (mins / 1440) + "d " + (mins % 1440) / 60 + "h";
	}

	private static Double walletNow(JsonObject n) {
		Double purse = FcfPanel.purse();
		JsonObject wn = HudFormatter.obj(FcfPanel.report(), "now");
		Double bank = wn == null || HudFormatter.num(wn, "bank") == null ? null : d(wn, "bank") + d(wn, "personal_bank");
		if (purse != null) return purse + (bank == null ? 0 : bank);
		return n == null ? null : HudFormatter.num(n, "wallet");
	}

	private static double onAh(JsonObject n) {
		return n == null ? 0 : d(n, "sales") + d(n, "bids") + d(n, "refunds");
	}

	private static Runnable view(JsonObject o) {
		String uuid = str(o, "uuid");
		return uuid == null ? null : () -> Cmd.viewAuction(uuid);
	}

	// ================================================================== Minecraft-style drawing
	/** A menu container: black edge, white top-left highlight, grey bottom-right shadow (like the inventory). */
	private static void panel(Highlight.Painter p, int x1, int y1, int x2, int y2) {
		McStyle.panel(p, x1, y1, x2, y2);
	}

	/** An inset box (stat tiles). */
	private static void slot(Highlight.Painter p, int x1, int y1, int x2, int y2) {
		McStyle.slot(p, x1, y1, x2, y2);
	}

	/** A note in the style of an item tooltip (dark purple background, purple edge). */
	private static void note(Highlight.Painter p, int x1, int y1, int x2, int y2, int edge) {
		p.fill(x1, y1, x2, y2, 0xF0100010);
		p.fill(x1 + 1, y1 + 1, x2 - 1, y1 + 2, 0x505000FF);
		p.fill(x1 + 1, y2 - 2, x2 - 1, y2 - 1, 0x5028007F);
		p.fill(x1 + 1, y1 + 2, x1 + 2, y2 - 2, 0x505000FF);
		p.fill(x2 - 2, y1 + 2, x2 - 1, y2 - 2, 0x5028007F);
		if (edge != 0) p.fill(x1 + 2, y1 + 2, x1 + 4, y2 - 2, edge);
	}

	/** A stone button. Selected = white frame and yellow text, like a hovered button in the game menus. */
	private static void button(Highlight.Painter p, int x1, int y1, int x2, int y2, String label, boolean sel, Runnable r) {
		McStyle.button(p, x1, y1, x2, y2, label, sel);
		if (r != null) btn(x1, y1, x2, y2, r);
	}

	// ================================================================== sidebar (sections)
	/** id, name, one-line description shown next to the title. */
	private static final String[][] SECTIONS = {
			{"home", "Home", "what needs you right now"},
			{"stock", "My Auctions", "everything you have on the auction house"},
			{"buying", "Bids", "auctions you bid on"},
			{"selling", "Listings", "items you are selling"},
			{"holdings", "Bought", "what you bought: paid, now, target, progress"},
			{"finance", "Coins", "your coins and your profit"},
			{"market", "Bazaar", "prices, tips and market size"},
			{"worth", "Worth it?", "buy or not, how long to hold, when to sell"},
			{"acc", "Accessories", "missing and upgradable, cheapest first"},
			{"ai", "AI", "local AI: patch notes, ask, trade coach"},
			{"settings", "Settings", "everything you can change, in one place"}};

	private static void sidebar(Highlight.Painter p, int x, int y, int w, int H, JsonObject n, List<JsonObject> pos) {
		int x1 = x + 4, x2 = x + w - 2, y1 = y + 6, y2 = H - 6;
		panel(p, x1, y1, x2, y2);
		int ix = x1 + 7, ly = y1 + 7;
		p.text("Trade Desk", ix, ly, INK);
		button(p, x2 - 16, ly - 3, x2 - 5, ly + 9, "x", false, () -> on = false);
		ly += 15;
		int step = Math.max(14, Math.min(21, (y2 - 34 - ly) / SECTIONS.length));   // small screens: tighter buttons
		for (String[] sct : SECTIONS) {
			final String id = sct[0];
			button(p, x1 + 5, ly, x2 - 5, ly + step - 3, sct[1], win.equals(id), () -> open(id));
			int badge = badge(id, n, pos);
			if (badge > 0) {
				String b = String.valueOf(badge);
				int bx = x2 - 6 - w(b) - 4;
				p.fill(bx - 1, ly - 2, bx + w(b) + 3, ly + 9, 0xFF000000);
				p.fill(bx, ly - 1, bx + w(b) + 2, ly + 8, id.equals("market") || id.equals("worth") ? 0xFF2A55A8 : 0xFFAA2020);
				p.text(b, bx + 1, ly, C_WHITE);
			}
			ly += step;
		}
		// footer: purse + bank, data age
		Double wallet = walletNow(n);
		int fy = y2 - 30;
		slot(p, x1 + 5, fy, x2 - 5, y2 - 6);
		String cash = wallet == null ? "?" : fmt(wallet);
		p.text("Coins", x1 + 9, fy + 4, C_GRAY);
		p.text(cash, x2 - 9 - w(cash), fy + 4, C_GOLD);
		long mins = FcfPanel.fetchedAt() == 0 ? -1 : (long) ((System.currentTimeMillis() - d(HudFormatter.obj(FcfPanel.report(), "fcf"), "updated")) / 60000);
		p.text(FcfPanel.fit(mins < 0 ? "not checked yet" : mins < 1 ? "just now" : mins + " min ago", x2 - x1 - 18), x1 + 9, fy + 14, C_GRAY);
	}

	/** Red number = things that need you (Market: blue = strong tips). */
	private static int badge(String id, JsonObject n, List<JsonObject> pos) {
		return switch (id) {
			case "home" -> (int) todos(n, pos).stream().filter(t -> t.level() <= 1).count();
			case "buying" -> (int) pos.stream().filter(o -> !sale(o) && outbid(o)).count();
			case "selling" -> (int) pos.stream().filter(Desk::overpriced).count();
			case "market" -> strongSignals();
			case "worth" -> (int) Worth.plans(data == null ? null : data.bzSignals(), data == null ? null : data.backtest(), data == null ? null : data.bzMl())
					.stream().filter(q -> q.verdict() == Worth.Verdict.BUY).count();
			default -> 0;
		};
	}

	// ================================================================== window frame
	private static void window(Highlight.Painter p, int x, int y, int w, int h, JsonObject f, JsonObject n, List<JsonObject> pos) {
		String title = win, sub = "";
		for (String[] t : SECTIONS) if (t[0].equals(win)) { title = t[1]; sub = t[2]; }
		panel(p, x, y, x + w, y + h);
		p.text(title, x + 8, y + 7, INK);
		p.text(FcfPanel.fit("- " + sub, w - w(title) - 24), x + 12 + w(title), y + 7, MUTED);
		int bx = x + 8, by = y + 22, bw = w - 16, bh = h - 28;
		boolean needsAh = !win.equals("market") && !win.equals("home") && !win.equals("holdings") && !win.equals("settings")
				&& !win.equals("worth") && !win.equals("ai") && !win.equals("acc");
		if (needsAh && n == null) {
			p.text(FcfPanel.report() == null ? "Loading your auctions…" : "No auctions found yet. Your auctions are checked every 15 min.", bx, by + 4, MUTED);
			p.text("Tip: open the FLIP panel (press E) to find something to buy or sell.", bx, by + 16, MUTED);
			return;
		}
		switch (win) {
			case "stock" -> stock(p, bx, by, bw, bh, pos, n);
			case "buying" -> buying(p, bx, by, bw, bh, pos);
			case "selling" -> selling(p, bx, by, bw, bh, pos);
			case "holdings" -> holdings(p, bx, by, bw, bh);
			case "finance" -> coins(p, bx, by, bw, bh, f, n, pos);
			case "market" -> market(p, bx, by, bw, bh);
			case "worth" -> worth(p, bx, by, bw, bh);
			case "ai" -> ai(p, bx, by, bw, bh);
			case "acc" -> accessories(p, bx, by, bw, bh);
			case "settings" -> settings(p, bx, by, bw, bh);
			default -> home(p, bx, by, bw, bh, n, pos);
		}
	}

	// ================================================================== Settings
	/** One setting: a label and its choices; the selected one is underlined. Returns the next row's y. */
	private static int setting(Highlight.Painter p, int x, int y, int labelW, String label, String[] choices, int selected,
			java.util.function.IntConsumer pick) {
		p.text(label, x, y, MUTED);
		int cx = x + labelW;
		for (int i = 0; i < choices.length; i++) {
			final int k = i;
			cx = chip(p, cx, y, choices[i], i == selected, () -> { pick.accept(k); cfg.save(); });
		}
		return y + 14;
	}

	private static int onOff(Highlight.Painter p, int x, int y, int labelW, String label, boolean v, java.util.function.Consumer<Boolean> set) {
		return setting(p, x, y, labelW, label, new String[]{"on", "off"}, v ? 0 : 1, i -> set.accept(i == 0));
	}

	private static int pick(double[] values, double current) {
		int best = 0;
		for (int i = 1; i < values.length; i++) if (Math.abs(values[i] - current) < Math.abs(values[best] - current)) best = i;
		return best;
	}

	private static String settingsView = "ah";

	/** All settings, one group at a time (Auction House, Sniper, Bazaar, Buttons & general). Saved on every click. */
	private static void settings(Highlight.Painter p, int x, int y, int w, int h) {
		int cx = x;
		for (String[] t : new String[][]{{"ah", "Auction House"}, {"snipe", "Sniper"}, {"bz", "Bazaar"}, {"general", "Buttons & general"}}) {
			final String id = t[0];
			cx = chip(p, cx, y, t[1], settingsView.equals(id), () -> settingsView = id);
		}
		int ly = y + 18, lw = 0;
		for (String l : new String[]{"Min item value", "Suggest BIN price", "Open by itself", "Orders per side", "Undercut alerts",
				"Sort flips by", "Value upgrades", "Alert sound"}) lw = Math.max(lw, w(l));
		lw += 14;
		switch (settingsView) {
			case "snipe" -> {
				double[] snipeVals = {25, 35, 50};
				ly = onOff(p, x, ly, lw, "Sniper", cfg.sniper, v -> cfg.sniper = v);
				ly = setting(p, x, ly, lw, "Alert at", new String[]{"25% off", "35% off", "50% off"}, pick(snipeVals, cfg.snipeMinPercent),
						i -> cfg.snipeMinPercent = snipeVals[i]);
				ly = setting(p, x, ly, lw, "Open by itself", new String[]{"off", "at once", "after check"},
						!cfg.snipeAutoOpen ? 0 : cfg.snipeOpenChecked ? 2 : 1, i -> {
							cfg.snipeAutoOpen = i > 0;
							cfg.snipeOpenChecked = i == 2;
						});
				ly = onOff(p, x, ly, lw, "Countdown beats", cfg.snipeBeats, v -> cfg.snipeBeats = v);
				ly = onOff(p, x, ly, lw, "Upgrade snipes", cfg.snipeUpgrades, v -> cfg.snipeUpgrades = v);
				ly = onOff(p, x, ly, lw, "Ending auctions", cfg.endingAlerts, v -> cfg.endingAlerts = v);
				p.text(FcfPanel.fit("Opening by itself sends /viewauction without a keypress: off is the safest.", w), x, ly + 2, MUTED);
			}
			case "bz" -> {
				ly = onOff(p, x, ly, lw, "Orders HUD (O)", cfg.bzHud, v -> cfg.bzHud = v);
				ly = onOff(p, x, ly, lw, "Watch order books", cfg.bazaarBookWatch, v -> cfg.bazaarBookWatch = v);
				double[] checks = {2, 5, 10, 15};
				ly = setting(p, x, ly, lw, "I re-check orders every", new String[]{"2m", "5m", "10m", "15m"}, pick(checks, cfg.bazaarCheckMinutes),
						i -> cfg.bazaarCheckMinutes = checks[i]);
				String[] sizes = {"small", "medium", "large"};
				int si = java.util.Arrays.asList(sizes).indexOf(cfg.bzHudSize);
				ly = setting(p, x, ly, lw, "HUD size", new String[]{"small", "medium", "large"}, Math.max(0, si), i -> cfg.bzHudSize = sizes[i]);
				int[] maxes = {3, 5, 8, 12};
				int mi = 0;
				for (int i = 0; i < maxes.length; i++) if (maxes[i] == cfg.bzHudMax) mi = i;
				ly = setting(p, x, ly, lw, "Orders per side", new String[]{"3", "5", "8", "12"}, mi, i -> cfg.bzHudMax = maxes[i]);
				int so = 0;
				String[] sortLabels = new String[Bazaar.SORTS.length];
				for (int i = 0; i < sortLabels.length; i++) {
					sortLabels[i] = Bazaar.SORTS[i][1];
					if (Bazaar.SORTS[i][0].equals(cfg.bazaarSort)) so = i;
				}
				ly = setting(p, x, ly, lw, "Sort flips by", sortLabels, so, i -> cfg.bazaarSort = Bazaar.SORTS[i][0]);
				ly = onOff(p, x, ly, lw, "Fill signs", cfg.signFill, v -> cfg.signFill = v);
				p.text(FcfPanel.fit("Bazaar tax: " + cfg.bazaarTaxPercent + "% (change it with /nef bztax)", w), x, ly + 2, MUTED);
			}
			case "general" -> {
				ly = onOff(p, x, ly, lw, "FLIP button", cfg.flipButton, v -> cfg.flipButton = v);
				ly = onOff(p, x, ly, lw, "FCF button", cfg.fcfButton, v -> cfg.fcfButton = v);
				ly = onOff(p, x, ly, lw, "DEALS button", cfg.dealsButton, v -> cfg.dealsButton = v);
				ly = onOff(p, x, ly, lw, "DESK button", cfg.deskButton, v -> cfg.deskButton = v);
				ly = onOff(p, x, ly, lw, "Discord button", cfg.discordButton, v -> cfg.discordButton = v);
				ly = setting(p, x, ly, lw, "Tooltips", new String[]{"Simple", "Pro"}, cfg.simpleMode ? 0 : 1, i -> cfg.simpleMode = i == 0);
				ly = onOff(p, x, ly, lw, "Alert sound", cfg.alertSound, v -> cfg.alertSound = v);
				ly = onOff(p, x, ly, lw, "Fairy Soul markers", cfg.fairySouls, v -> cfg.fairySouls = v);
				ly = onOff(p, x, ly, lw, "Fairy Soul count in inventory", cfg.fairySoulCorner, v -> cfg.fairySoulCorner = v);
				ly = onOff(p, x, ly, lw, "Dungeon chest profit", cfg.dungeonChestProfit, v -> cfg.dungeonChestProfit = v);
				ly = onOff(p, x, ly, lw, "Dungeon minimap", cfg.dungeonMap, v -> cfg.dungeonMap = v);
				ly = onOff(p, x, ly, lw, "Experiment helper", cfg.experimentSolver, v -> cfg.experimentSolver = v);
				ly = onOff(p, x, ly, lw, "EVENTS button", cfg.eventsButton, v -> cfg.eventsButton = v);
				ly = onOff(p, x, ly, lw, "Seasonal buy/sell alerts", cfg.seasonAlerts, v -> cfg.seasonAlerts = v);
				p.text(FcfPanel.fit("Your own API key (adds your bank to your coins): /nef apikey <key>", w), x, ly + 2, MUTED);
			}
			default -> {
				double[] minVals = {0, 500_000, 1_000_000, 5_000_000, 10_000_000};
				double[] pctVals = {3, 5, 10, 20};
				double[] holdVals = {1, 4, 8, 24};
				ly = setting(p, x, ly, lw, "Min item value", new String[]{"any", "500k", "1M", "5M", "10M"}, pick(minVals, cfg.minItemValue),
						i -> cfg.minItemValue = minVals[i]);
				ly = setting(p, x, ly, lw, "Min profit", new String[]{"3%", "5%", "10%", "20%"}, pick(pctVals, cfg.minFlipProfitPercent),
						i -> cfg.minFlipProfitPercent = pctVals[i]);
				ly = setting(p, x, ly, lw, "Longest hold", new String[]{"1h", "4h", "8h", "24h"}, pick(holdVals, cfg.maxHoldHours),
						i -> cfg.maxHoldHours = holdVals[i]);
				ly = onOff(p, x, ly, lw, "Value upgrades", cfg.valueUpgrades, v -> cfg.valueUpgrades = v);
				ly = onOff(p, x, ly, lw, "Price chart", cfg.priceChart, v -> cfg.priceChart = v);
				ly = onOff(p, x, ly, lw, "Flip banner", cfg.showFlipBanner, v -> cfg.showFlipBanner = v);
				ly = onOff(p, x, ly, lw, "Deal alerts", cfg.dealAlerts, v -> cfg.dealAlerts = v);
				ly = onOff(p, x, ly, lw, "Undercut alerts", cfg.undercutAlerts, v -> cfg.undercutAlerts = v);
				ly = onOff(p, x, ly, lw, "Suggest BIN price", cfg.listPriceFill, v -> cfg.listPriceFill = v);
				ly = onOff(p, x, ly, lw, "Trade check", cfg.tradeCheck, v -> cfg.tradeCheck = v);
				ly = onOff(p, x, ly, lw, "NPC flips", cfg.npcFlips, v -> cfg.npcFlips = v);
				int na = PriceAlerts.list().size();
				p.text(FcfPanel.fit("Price alerts: " + na + " set · /nef alert under 600m hyperion · /nef alert list", w), x, ly + 2, MUTED);
			}
		}
		p.text("Saved as you click.", x, y + h - 10, McStyle.DIM);
	}

	// ================================================================== table helper
	/** cols: header text; width share (fractions of the table width); right-aligned or not. */
	private record Col(String head, double share, boolean right) {}

	private record Row(String[] cells, int[] colors, String badge, int badgeColor, Runnable onClick) {}

	private static void table(Highlight.Painter p, int x, int y, int w, int h, Col[] cols, List<Row> rows, String foot) {
		int[] cx = new int[cols.length + 1];
		double acc = 0;
		for (int i = 0; i < cols.length; i++) {
			cx[i] = x + (int) Math.round(acc * w);
			acc += cols[i].share();
		}
		cx[cols.length] = x + w;
		for (int i = 0; i < cols.length; i++) {
			String hd = cols[i].head();
			int tx = cols[i].right() ? cx[i + 1] - 3 - w(hd) : cx[i] + 2;
			p.text(hd, tx, y, INK);
		}
		p.fill(x, y + 10, x + w, y + 11, LINE);
		int rowH = 12, avail = h - 14 - (foot != null ? 12 : 0) - 10;
		int per = Math.max(1, avail / rowH), pages = Math.max(1, (rows.size() + per - 1) / per);
		page = Math.min(page, pages - 1);
		int ry = y + 14;
		for (int r = page * per; r < Math.min(rows.size(), (page + 1) * per); r++) {
			Row row = rows.get(r);
			if (r % 2 == 1) p.fill(x, ry - 2, x + w, ry + 10, ZEBRA);
			for (int i = 0; i < cols.length; i++) {
				String c = row.cells()[i] == null ? "" : row.cells()[i];
				int colW = cx[i + 1] - cx[i] - 5;
				int tx = cx[i] + 2;
				if (i == 0 && row.badge() != null) {
					p.fill(tx, ry - 1, tx + 9, ry + 8, row.badgeColor());
					p.text(row.badge(), tx + 2, ry, 0xFFFFFFFF);
					tx += 12;
					colW -= 12;
				}
				c = FcfPanel.fit(c, colW);
				if (cols[i].right()) tx = cx[i + 1] - 3 - w(c);
				p.text(c, tx, ry, row.colors() == null || row.colors()[i] == 0 ? INK : row.colors()[i]);
			}
			if (row.onClick() != null) btn(x, ry - 2, x + w, ry + 10, row.onClick());
			ry += rowH;
		}
		if (rows.isEmpty()) p.text("Nothing here right now.", x + 2, ry + 2, MUTED);
		int fy = y + h - 10;
		if (foot != null) p.text(FcfPanel.fit(foot, w - 50), x, fy, MUTED);
		if (pages > 1) {
			String pg = "< " + (page + 1) + "/" + pages + " >";
			int px = x + w - w(pg);
			p.text(pg, px, fy, BLUE);
			btn(px - 2, fy - 2, px + 8, fy + 9, () -> page = Math.max(0, page - 1));
			btn(px + w(pg) - 10, fy - 2, px + w(pg) + 2, fy + 9, () -> page++);
		}
	}

	/** A sub-view / filter choice: plain underlined text (McStyle.option), so only the sidebar reads as navigation. */
	private static int chip(Highlight.Painter p, int x, int y, String label, boolean sel, Runnable r) {
		int cw = McStyle.option(p, x, y - 3, label, sel);
		if (r != null) btn(x - 2, y - 4, x + cw - 2, y + 10, r);
		return x + cw + 6;
	}

	// ================================================================== Home
	private static void home(Highlight.Painter p, int x, int y, int w, int h, JsonObject n, List<JsonObject> pos) {
		// key numbers as tiles; click a tile to open the matching section
		Double wallet = walletNow(n);
		double collect = 0;
		for (JsonObject o : pos) if (toCollect(o)) collect += collectAmount(o);
		double today = ProfitLog.summary(ProfitLog.startOfDay(0)).profit();
		Object[][] tiles = {
				{"Coins", wallet == null ? "?" : fmt(wallet), C_GOLD, "finance"},
				{"On the AH", fmt(onAh(n)), C_WHITE, "stock"},
				{"To collect", fmt(collect), collect > 0 ? C_GREEN : C_WHITE, "stock"},
				{"Profit today", signed(today), today >= 0 ? C_GREEN : C_RED, "finance"}};
		int gap = 4, tw = (w - gap * 3) / 4, th = 26;
		for (int i = 0; i < tiles.length; i++) {
			int tx = x + i * (tw + gap);
			slot(p, tx, y, tx + tw, y + th);
			p.text((String) tiles[i][0], tx + 5, y + 4, C_GRAY);
			p.text(FcfPanel.fit((String) tiles[i][1], tw - 10), tx + 5, y + 15, (int) tiles[i][2]);
			final String to = (String) tiles[i][3];
			final boolean collectTile = tiles[i][0].equals("To collect");
			btn(tx, y, tx + tw, y + th, () -> { open(to); if (collectTile) stockFilter = "collect"; });
		}
		int ty = y + th + 8;
		int leftW = (int) (w * 0.62), rx = x + leftW + 10, rw = w - leftW - 10;

		// to-do list
		List<Todo> todos = todos(n, pos);
		long needs = todos.stream().filter(t -> t.level() <= 1).count();
		p.text("To do", x, ty, INK);
		p.text(needs == 0 ? "- nothing urgent" : "- " + needs + " need" + (needs == 1 ? "s" : "") + " you", x + w("To do") + 5, ty, needs == 0 ? GREEN : RED);
		int cy = ty + 12, shown = 0;
		for (Todo t : todos) {
			if (cy > y + h - 24) break;
			int col = t.level() == 0 ? C_RED : t.level() == 1 ? C_GOLD : t.level() == 2 ? C_GREEN : C_AQUA;
			note(p, x, cy, x + leftW, cy + 21, 0);
			p.text(FcfPanel.fit(t.title(), leftW - 20), x + 5, cy + 3, col);
			p.text(FcfPanel.fit(t.text(), leftW - 20), x + 5, cy + 12, C_GRAY);
			if (t.action() != null) {
				p.text(">", x + leftW - 9, cy + 7, C_GRAY);
				btn(x, cy, x + leftW, cy + 21, t.action());
			}
			cy += 24;
			shown++;
		}
		if (shown < todos.size()) p.text("+" + (todos.size() - shown) + " more", x, cy, MUTED);

		// what ends next
		p.text("Ending next", rx, ty, INK);
		List<JsonObject> sorted = new ArrayList<>();
		for (JsonObject o : pos) if (!ended(o) && HudFormatter.num(o, "end") != null) sorted.add(o);
		sorted.sort((a, b) -> Double.compare(d(a, "end"), d(b, "end")));
		int ey = ty + 12;
		if (sorted.isEmpty()) p.text(FcfPanel.fit(n == null ? "Waiting for your auctions…" : "Nothing running.", rw), rx, ey, MUTED);
		for (JsonObject o : sorted) {
			if (ey > y + h - 20) break;
			boolean soon = d(o, "end") - System.currentTimeMillis() < 3_600_000L;
			String what = sale(o) ? "you sell" : winning(o) ? "you win" : "outbid";
			p.text(FcfPanel.fit(item(o), rw), rx, ey, INK);
			String left = ends(o);
			p.text(left, rx, ey + 9, soon ? RED : MUTED);
			p.text(FcfPanel.fit(" · " + what + " · " + fmt(d(o, "amount")), rw - w(left)), rx + w(left), ey + 9, MUTED);
			Runnable v = view(o);
			if (v != null) btn(rx, ey - 1, rx + rw, ey + 18, v);
			ey += 21;
		}
		p.text("Click anything to open it.", x, y + h - 9, MUTED);
	}

	/** Everything that wants attention, most urgent first. Each one opens the auction or section it is about. */
	private static List<Todo> todos(JsonObject n, List<JsonObject> pos) {
		List<Todo> m = new ArrayList<>();
		if (n != null) {
			long stale = (long) ((System.currentTimeMillis() - d(HudFormatter.obj(FcfPanel.report(), "fcf"), "updated")) / 60000);
			if (stale > 45) m.add(new Todo(0, "Auction data is " + stale + " min old", "It refreshes every 15 min, or press ⟳ in the FLIP panel.", null));
		}
		Set<String> known = new HashSet<>();
		for (JsonObject o : pos) {
			String uuid = str(o, "uuid");
			if (uuid != null) known.add(uuid);
			Double pr = HudFormatter.num(o, "profit");
			if (!sale(o) && winning(o) && pr != null && pr < 0)
				m.add(new Todo(0, "Loss on " + item(o) + ": " + signed(pr), "Your bid is higher than it resells for.", view(o)));
			if (!sale(o) && outbid(o))
				m.add(new Todo(1, "Outbid on " + item(o), "Collect your " + fmt(d(o, "amount")) + " back, or bid again.", view(o)));
			else if (ended(o))
				m.add(new Todo(2, sale(o) ? "Sold: " + item(o) : "Won: " + item(o),
						sale(o) ? "Collect " + fmt(d(o, "net")) + " coins." : "Claim your item.", view(o)));
			if (overpriced(o))
				m.add(new Todo(1, "Priced too high: " + item(o), "Listed " + fmt(d(o, "amount")) + ", worth about " + fmt(d(o, "value")) + ".", view(o)));
			Double e = HudFormatter.num(o, "end");
			long now = System.currentTimeMillis();
			if (!sale(o) && winning(o) && e != null && e > now && e - now < 600_000L)
				m.add(new Todo(2, item(o) + " ends in " + ends(o), "You are winning at " + fmt(d(o, "amount")) + ".", view(o)));
		}
		for (OutbidHud.Entry e : OutbidHud.list()) {                   // outbid notices from chat that the last scan hasn't seen
			if (e.uuid() != null && known.contains(e.uuid())) continue;
			m.add(new Todo(1, "Outbid on " + e.item(), "Someone bid " + e.outbidBy() + " coins more.", e.uuid() == null ? null : () -> Cmd.viewAuction(e.uuid())));
		}
		Double wallet = walletNow(n);
		double tied = onAh(n);
		if (wallet != null && tied > 0 && tied / (tied + wallet) > 0.6)
			m.add(new Todo(1, "Most of your coins are tied up", String.format(Locale.ROOT, "%.0f%% is on the AH. Keep some cash for deals.", 100 * tied / (tied + wallet)),
					() -> open("finance")));
		int tips = 0;
		for (JsonObject sg : signalList("all")) {                       // the strongest bazaar tips
			if (tips >= 2 || !"high".equals(str(sg, "conf"))) continue;
			final String id = str(sg, "id");
			m.add(new Todo(3, "Bazaar tip: " + str(sg, "title"), str(sg, "text"), () -> { open("market"); marketView = "tips"; sigSelId = id; }));
			tips++;
		}
		int deals = Deals.list().size();
		if (deals > 0) m.add(new Todo(3, deals + " cheap BIN(s) found", "/nef deals lists them.", null));
		m.sort((a, b) -> Integer.compare(a.level(), b.level()));
		if (m.isEmpty()) m.add(new Todo(2, "All clear", "Nothing needs you right now.", null));
		return m;
	}

	// ================================================================== Stock
	private static void stock(Highlight.Painter p, int x, int y, int w, int h, List<JsonObject> pos, JsonObject n) {
		int cx = x;
		for (String[] f : new String[][]{{"all", "All"}, {"listed", "Listed"}, {"winning", "Winning"}, {"collect", "To collect"}}) {
			final String id = f[0];
			cx = chip(p, cx, y, f[1], stockFilter.equals(id), () -> { stockFilter = id; page = 0; });
		}
		List<JsonObject> sorted = new ArrayList<>(pos);                // soonest to end first (ended ones on top)
		sorted.sort((a, b) -> Double.compare(d(a, "end"), d(b, "end")));
		List<Row> rows = new ArrayList<>();
		for (JsonObject o : sorted) {
			boolean s = sale(o), win = winning(o), col = toCollect(o);
			boolean keep = switch (stockFilter) {
				case "listed" -> s && !ended(o);
				case "winning" -> !s && win;
				case "collect" -> col;
				default -> true;
			};
			if (!keep) continue;
			Double val = HudFormatter.num(o, "value");
			String status = ended(o) ? (s ? "sold" : "won") : s ? "listed" : win ? "winning" : "outbid";
			int sc = col ? GREEN : win ? YELLOW : 0;
			rows.add(new Row(new String[]{item(o), String.valueOf((int) d(o, "count")), fmt(d(o, "amount")), val == null ? "-" : fmt(val), status, ends(o)},
					new int[]{0, 0, 0, 0, sc, 0}, s ? "S" : "B", s ? 0xFFF26A1B : 0xFF3D8BD9, view(o)));
		}
		table(p, x, y + 14, w, h - 14, new Col[]{new Col("Item", 0.37, false), new Col("Qty", 0.07, true), new Col("Price", 0.13, true),
				new Col("Worth", 0.13, true), new Col("Status", 0.15, false), new Col("Ends", 0.15, true)}, rows,
				"S = selling · B = bidding · green = ready to collect · on the AH: " + fmt(onAh(n)));
	}

	// ================================================================== Buying
	private static void buying(Highlight.Painter p, int x, int y, int w, int h, List<JsonObject> pos) {
		List<Row> rows = new ArrayList<>();
		double total = 0;
		for (JsonObject o : pos) {
			if (sale(o)) continue;
			boolean win = winning(o);
			Double pr = HudFormatter.num(o, "profit");
			if (win) total += d(o, "amount");
			rows.add(new Row(new String[]{item(o), fmt(d(o, "amount")), fmt(d(o, "top_bid")), HudFormatter.num(o, "value") == null ? "-" : fmt(d(o, "value")),
					pr == null ? (win ? "?" : "-") : signed(pr), win ? "winning" : "outbid", ends(o)},
					new int[]{0, 0, 0, 0, pr == null ? MUTED : pr >= 0 ? GREEN : RED, win ? GREEN : AMBER, 0}, null, 0, view(o)));
		}
		table(p, x, y, w, h, new Col[]{new Col("Item", 0.27, false), new Col("Your bid", 0.12, true), new Col("Top bid", 0.12, true),
				new Col("Worth", 0.11, true), new Col("Profit", 0.12, true), new Col("Status", 0.13, false), new Col("Ends", 0.13, true)}, rows,
				"Winning bids: " + fmt(total) + " · Profit = resale after tax minus your bid");
	}

	// ================================================================== Selling
	private static void selling(Highlight.Painter p, int x, int y, int w, int h, List<JsonObject> pos) {
		List<Row> rows = new ArrayList<>();
		double total = 0;
		for (JsonObject o : pos) {
			if (!sale(o)) continue;
			boolean over = overpriced(o);
			total += d(o, "net");
			boolean bin = o.has("bin") && o.get("bin").getAsBoolean();
			rows.add(new Row(new String[]{item(o), fmt(d(o, "amount")), HudFormatter.num(o, "value") == null ? "-" : fmt(d(o, "value")),
					fmt(d(o, "net")), ended(o) ? "sold" : over ? "too high" : bin ? "BIN" : "auction", ends(o)},
					new int[]{0, 0, 0, 0, ended(o) ? GREEN : over ? RED : MUTED, 0}, null, 0, view(o)));
		}
		table(p, x, y, w, h, new Col[]{new Col("Item", 0.31, false), new Col("Price", 0.12, true), new Col("Worth", 0.12, true),
				new Col("You get", 0.13, true), new Col("Status", 0.17, false), new Col("Ends", 0.15, true)}, rows,
				"If everything sells you get " + fmt(total) + " (after AH tax)");
	}

	// ================================================================== Finance
	private static void finance(Highlight.Painter p, int x, int y, int w, int h, JsonObject n) {
		p.text("Your coins once everything settles", x, y, INK);
		Double wallet = walletNow(n);
		boolean subtract = n.has("bids_subtracted") && n.get("bids_subtracted").getAsBoolean();
		double w0 = wallet == null ? 0 : wallet, sales = d(n, "sales"), bids = d(n, "bids"), exp = d(n, "expected"), ref = subtract ? 0 : d(n, "refunds");
		double total = w0 + sales - (subtract ? bids : 0) + exp + ref, cons = total - sales + d(n, "sales_conservative");
		Object[][] steps = {{"Coins (purse + bank)", w0, 0}, {"+ Your listings sell", sales, 1}, {"− Bids" + (subtract ? "" : " (already paid)"), -bids, subtract ? 2 : 3},
				{"+ Items you win, resold", exp, 1}, {"+ Outbid coins back", ref, 1}, {"= Total", total, 0}};
		double max = Math.max(1, Math.max(total, w0 + sales + exp + ref));
		int labW = Math.min(130, w / 3), barX = x + labW + 6, barW = w - labW - 60;
		int ry = y + 14;
		double run = 0;
		for (Object[] st : steps) {
			String lab = (String) st[0];
			double v = (double) st[1];
			int kind = (int) st[2];
			double a, b;
			if (kind == 0) { a = 0; b = v; run = v; } else if (kind == 3) { a = run + v; b = run; } else { a = run; b = run + v; run += v; }
			p.text(FcfPanel.fit(lab, labW), x, ry, kind == 0 ? INK : MUTED);
			int x1 = barX + (int) (Math.min(a, b) / max * barW), x2 = barX + (int) (Math.max(a, b) / max * barW);
			int color = kind == 0 ? 0xFF8D8D8D : kind == 1 ? 0xFF4CAF50 : kind == 2 ? 0xFFFF8A3D : 0x80FF8A3D;
			p.fill(x1, ry, Math.max(x1 + 1, x2), ry + 8, color);
			String val = kind == 0 ? fmt(v) : signed(v);
			p.text(val, x + w - w(val), ry, kind == 0 ? INK : v >= 0 ? GREEN : RED);
			ry += 13;
		}
		p.text(FcfPanel.fit("If your listings only sell at what they are worth: " + fmt(cons), w), x, ry + 2, MUTED);
		ry += 22;

		// realised profit
		p.text("Profit you made", x, ry, INK);
		ry += 13;
		Object[][] periods = {{"This session", -1}, {"Today", 0}, {"Last 7 days", 6}, {"Last 30 days", 29}};
		int colW = w / 4;
		for (int i = 0; i < periods.length; i++) {
			int days = (int) periods[i][1];
			ProfitLog.Summary s = days < 0 ? ProfitLog.session() : ProfitLog.summary(ProfitLog.startOfDay(days));
			int tx = x + i * colW;
			slot(p, tx, ry, tx + colW - 4, ry + 26);
			p.text((String) periods[i][0], tx + 5, ry + 4, C_GRAY);
			String sub = days < 0 ? " · " + fmt(ProfitLog.perHour(s.profit(), System.currentTimeMillis() - ProfitLog.sessionStart())) + "/h"
					: "  (" + s.flips() + " flip" + (s.flips() == 1 ? "" : "s") + ")";
			p.text(FcfPanel.fit(signed(s.profit()) + sub, colW - 12), tx + 5, ry + 15, s.profit() >= 0 ? C_GREEN : C_RED);
		}
		ry += 32;
		p.text(FcfPanel.fit("Profit = what you sold for after tax, minus what you paid. More: /nef profit", w), x, ry, MUTED);
	}

	// ================================================================== Bought (holdings)
	private static String holdFilter = "all";

	/** Item id for a bought item: the plan's id, else its name looked up (reforge words dropped). */
	private static String idFor(String item, Holdings.Plan plan) {
		if (plan != null && plan.key != null) return plan.key;
		var names = data == null ? null : data.itemNames();
		if (names == null) return null;
		String[] w = Holdings.norm(item).split(" ");
		for (int drop = 0; drop <= Math.min(2, w.length - 1); drop++) {
			String id = names.get(String.join(" ", java.util.Arrays.copyOfRange(w, drop, w.length)));
			if (id != null) return id;
		}
		return null;
	}

	/**
	 * Everything you bought and still hold: what you paid, what it would sell for now, the target (the price the flip,
	 * snipe, deal or mispricing expected), how far it has come (0 % = still at your price, 100 % = target reached) and
	 * the profit if you sold now. Below: profit already made per reason (sold, last 7 days).
	 */
	private static void holdings(Highlight.Painter p, int x, int y, int w, int h) {
		int cx = x;
		for (String[] f : new String[][]{{"all", "All"}, {"ah", "Auction House"}, {"bz", "Bazaar"}, {"craft", "Crafted"}, {"mis", "Mispricing"}}) {
			final String id = f[0];
			cx = chip(p, cx, y, f[1], holdFilter.equals(id), () -> { holdFilter = id; page = 0; });
		}
		double tax = cfg.bazaarTaxPercent / 100.0;
		List<Row> rows = new ArrayList<>();
		double open = 0, unreal = 0;
		for (ProfitLog.Lot lot : ProfitLog.openLots()) {
			Holdings.Plan plan = Holdings.forBuy(lot.ts(), lot.item());
			boolean craft = "CRAFT".equals(lot.market());
			String cid = craft ? idFor(lot.item(), plan) : null;
			boolean ah = "AH".equals(lot.market()) || craft && (cid == null || data.live(cid) == null);   // crafted: sold where it trades
			boolean keep = switch (holdFilter) {
				case "ah" -> ah;
				case "bz" -> !ah;
				case "craft" -> craft;
				case "mis" -> plan != null && "Mispricing".equals(plan.source);
				default -> true;
			};
			if (!keep) continue;
			String id = idFor(lot.item(), plan);
			Double now = null, target = plan != null ? plan.target : null;
			if (ah) {
				MarketBook.Item b = id == null ? null : MarketBook.get(id);
				JsonObject doc = id == null ? null : NefClient.docFor(id, false);
				Double lowest = b != null ? Double.valueOf(b.lowest()) : doc == null ? null : HudFormatter.num(HudFormatter.obj(doc, "market", "listed"), "lowest");
				if (lowest != null) now = Market.undercut(lowest);
				if (target == null && doc != null) target = Verdict.fair(doc);
			} else if (id != null) {
				DataClient.Live l = data.live(id);
				if (l != null && l.buy() > 0) now = l.buy() - 0.1;                   // a sell offer just under the cheapest
			}
			double cost = lot.unitCost();
			Double netNow = now == null ? null : ah ? Verdict.netAfterFees(now) : now * (1 - tax);
			Double ifSold = netNow == null ? null : (netNow - cost) * lot.qty();
			open += cost * lot.qty();
			if (ifSold != null) unreal += ifSold;
			String prog = "-";
			int pc = MUTED;
			if (now != null && target != null && target > cost * 1.0001) {
				double pr = (now - cost) / (target - cost);
				prog = pr >= 1 ? "✓ " + Math.round(pr * 100) + "%" : Math.round(Math.max(-99, pr * 100)) + "%";
				pc = pr >= 1 ? GREEN : pr >= 0 ? YELLOW : RED;
			}
			long ageH = (System.currentTimeMillis() - lot.ts()) / 3_600_000L;
			String why = plan != null ? plan.source : craft ? "crafted" : ah ? "AH buy" : "bazaar buy";
			final String name = Holdings.norm(lot.item()).isEmpty() ? lot.item() : lot.item().replaceAll("§.", "");
			rows.add(new Row(new String[]{name, why, fmtQty(lot.qty()), fmt(cost), now == null ? "…" : fmt(now),
					target == null ? "-" : fmt(target), prog, ifSold == null ? "-" : signed(ifSold), ageH < 48 ? ageH + "h" : (ageH / 24) + "d"},
					new int[]{0, MUTED, 0, 0, 0, 0, pc, ifSold == null ? MUTED : ifSold >= 0 ? GREEN : RED, MUTED}, ah ? "A" : "B",
					ah ? 0xFFF26A1B : 0xFF3D8BD9, () -> {
						String clean = name.replaceAll("[^A-Za-z0-9 '()\\-]", "").trim();
						if (ah) Cmd.ahSearch(clean); else Cmd.bazaar(clean);
					}));
		}
		StringBuilder made = new StringBuilder("Sold, last 7 days: ");
		var by = Holdings.realizedBySource(ProfitLog.startOfDay(6));
		if (by.isEmpty()) made.append("nothing yet");
		boolean first = true;
		for (var e : by.entrySet()) {
			made.append(first ? "" : " · ").append(e.getKey()).append(' ').append(signed(e.getValue()[0])).append(" (").append((int) e.getValue()[1]).append(')');
			first = false;
		}
		p.text(FcfPanel.fit("In stock " + fmt(open) + " · if sold now " + signed(unreal), w - cx + x - 6), cx + 4, y, unreal >= 0 ? GREEN : RED);
		table(p, x, y + 14, w, h - 14, new Col[]{new Col("Item", 0.25, false), new Col("Why", 0.12, false), new Col("Qty", 0.06, true),
				new Col("Paid", 0.10, true), new Col("Now", 0.10, true), new Col("Goal", 0.10, true), new Col("Done", 0.09, true),
				new Col("If sold", 0.12, true), new Col("Age", 0.06, true)}, rows, made.toString());
	}

	private static String fmtQty(double q) {
		return q == Math.rint(q) ? String.valueOf((long) q) : String.format(Locale.ROOT, "%.1f", q);
	}

	// ================================================================== Coins: tabs
	private static void coins(Highlight.Painter p, int x, int y, int w, int h, JsonObject f, JsonObject n, List<JsonObject> pos) {
		int cx = x;
		for (String[] t : new String[][]{{"summary", "Summary"}, {"breakdown", "Where they are"}, {"history", "History"}, {"report", "Open auctions"}, {"flips", "AH flips"}}) {
			final String id = t[0];
			cx = chip(p, cx, y, t[1], coinsView.equals(id), () -> coinsView = id);
		}
		int cy = y + 15, ch = h - 15;
		switch (coinsView) {
			case "breakdown" -> breakdown(p, x, cy, w, ch, n, pos);
			case "history" -> { if (f != null) history(p, x, cy, w, ch, f, n); }
			case "report" -> report(p, x, cy, w, ch, n, pos);
			case "flips" -> ahFlips(p, x, cy, w, ch);
			default -> finance(p, x, cy, w, ch, n);
		}
	}

	/**
	 * Every AH flip of the last 30 days: what you paid, what you got after AH fees, profit and %, how long you held it.
	 * AH buys you haven't sold yet are listed first. Click a row to search it on the AH.
	 */
	private static void ahFlips(Highlight.Painter p, int x, int y, int w, int h) {
		long now = System.currentTimeMillis();
		List<Row> rows = new ArrayList<>();
		double heldCost = 0;
		int heldN = 0;
		for (ProfitLog.Lot l : ProfitLog.openLots()) {
			if (!"AH".equals(l.market())) continue;
			heldCost += l.unitCost() * l.qty();
			heldN++;
			final String item = l.item().replaceAll("[^A-Za-z0-9 '()\\-]", "").trim();
			rows.add(new Row(new String[]{l.item(), fmt(l.unitCost() * l.qty()), "not sold", "-", "-", ProfitLog.ago(now - l.ts()), ProfitLog.ago(now - l.ts()) + " ago"},
					new int[]{0, 0, MUTED, MUTED, MUTED, MUTED, MUTED}, "H", 0xFF6F6F6F, () -> Cmd.ahSearch(item)));
		}
		List<ProfitLog.Flip> flips = ProfitLog.flips(ProfitLog.startOfDay(29), "AH");
		double profit = 0, cost = 0;
		for (ProfitLog.Flip f : flips) {
			profit += f.profit();
			cost += f.cost();
			double pct = f.cost() > 0 ? f.profit() / f.cost() * 100 : 0;
			int c = f.profit() >= 0 ? GREEN : RED;
			final String item = f.item().replaceAll("[^A-Za-z0-9 '()\\-]", "").trim();
			rows.add(new Row(new String[]{f.item(), fmt(f.cost()), fmt(f.got()), signed(f.profit()), String.format(Locale.ROOT, "%+.0f%%", pct),
					f.buyTs() > 0 ? ProfitLog.ago(f.ts() - f.buyTs()) : "-", ProfitLog.ago(now - f.ts()) + " ago"},
					new int[]{0, 0, 0, c, c, MUTED, MUTED}, "A", 0xFFF26A1B, () -> Cmd.ahSearch(item)));
		}
		String head = flips.size() + " AH flip" + (flips.size() == 1 ? "" : "s") + " in 30 days: " + signed(profit)
				+ (cost > 0 ? String.format(Locale.ROOT, " (%+.1f%% on %s spent)", profit / cost * 100, fmt(cost)) : "");
		p.text(FcfPanel.fit(head, w), x, y, profit >= 0 ? GREEN : RED);
		table(p, x, y + 14, w, h - 14, new Col[]{new Col("Item", 0.29, false), new Col("Paid", 0.11, true), new Col("Sold for", 0.12, true),
				new Col("Profit", 0.13, true), new Col("%", 0.10, true), new Col("Held", 0.09, true), new Col("When", 0.16, true)}, rows,
				(heldN > 0 ? "H = not sold yet (" + fmt(heldCost) + ") · " : "") + "Sold for = after AH fees");
	}

	private static void history(Highlight.Painter p, int x, int y, int w, int h, JsonObject f, JsonObject n) {
		p.text("Your coins over time", x, y, INK);
		int rx = x + w - w("Last week") - w("Last 24h") - 26;
		rx = chip(p, rx, y, "Last week", biWeek, () -> biWeek = true);
		chip(p, rx, y, "Last 24h", !biWeek, () -> biWeek = false);

		long now = System.currentTimeMillis(), from = now - (biWeek ? 7 : 1) * 86_400_000L;
		List<long[]> fcfPts = new ArrayList<>(), ahPts = new ArrayList<>();
		JsonObject wn = HudFormatter.obj(FcfPanel.report(), "now");
		Double bank = wn == null || HudFormatter.num(wn, "bank") == null ? null : d(wn, "bank") + d(wn, "personal_bank");
		JsonElement se = f.has("series") ? f.get("series") : null;
		if (se != null && se.isJsonArray()) {
			for (JsonElement e : se.getAsJsonArray()) {
				JsonObject o = e.getAsJsonObject();
				Double tsD = HudFormatter.num(o, "ts");
				if (tsD == null || tsD < from) continue;
				long ts = tsD.longValue();
				Double fc = HudFormatter.num(o, "fcf"), ah = HudFormatter.num(o, "on_ah");
				if (ah == null && fc != null && HudFormatter.num(o, "wallet") != null) ah = fc - d(o, "wallet");
				if (fc == null && ah != null) {
					Double pu = PurseLog.at(ts);
					if (pu != null) fc = ah + pu + (bank == null ? 0 : bank);
				}
				if (fc != null) fcfPts.add(new long[]{ts, Math.round(fc)});
				if (ah != null) ahPts.add(new long[]{ts, Math.round(ah)});
			}
		}
		Double wallet = walletNow(n);
		if (wallet != null) fcfPts.add(new long[]{now, Math.round(wallet + d(n, "on_ah"))});
		ahPts.add(new long[]{now, Math.round(d(n, "on_ah"))});
		// legend
		int ly = y + 14;
		p.fill(x, ly + 3, x + 16, ly + 6, 0xFF9467BD);
		p.text("All your coins", x + 20, ly, INK);
		p.fill(x + 90, ly + 3, x + 106, ly + 6, 0xFFFF7F0E);
		p.text("On the AH", x + 110, ly, INK);
		long lo = Long.MAX_VALUE, hi = Long.MIN_VALUE;
		for (List<long[]> l : List.of(fcfPts, ahPts)) for (long[] q : l) { lo = Math.min(lo, q[1]); hi = Math.max(hi, q[1]); }
		if (lo == Long.MAX_VALUE) return;
		long pad = Math.max(1, (hi - lo) / 10);
		lo = Math.max(0, lo - pad);
		hi += pad;
		int gx = x + 34, gy = ly + 14, gw = w - 38, gh = h - (gy - y) - 24;
		for (int k = 0; k <= 4; k++) {
			long v = lo + (hi - lo) * k / 4;
			int yy = gy + gh - (int) ((double) (v - lo) / (hi - lo) * gh);
			p.fill(gx, yy, gx + gw, yy + 1, LINE);
			String t = fmt((double) v);
			p.text(t, gx - 3 - w(t), yy - 4, MUTED);
		}
		p.text(biWeek ? "7 days ago" : "24h ago", gx, gy + gh + 3, MUTED);
		p.text("now", gx + gw - w("now"), gy + gh + 3, MUTED);
		FcfPanel.line(p, ahPts, from, now, lo, hi, gx, gy, gw, gh, 0xFFFF7F0E);
		FcfPanel.line(p, fcfPts, from, now, lo, hi, gx, gy, gw, gh, 0xFF9467BD);
		p.text("Updated every time your auctions are checked", x + (w - w("Updated every time your auctions are checked")) / 2, y + h - 10, BLUE);
	}

	private static void breakdown(Highlight.Painter p, int x, int y, int w, int h, JsonObject n, List<JsonObject> pos) {
		if (n == null) return;
		p.text("Where your coins are right now", x, y, INK);
		Double purse = FcfPanel.purse();
		JsonObject wn = HudFormatter.obj(FcfPanel.report(), "now");
		double bank = wn == null ? d(n, "bank") : d(wn, "bank") + d(wn, "personal_bank");
		double pu = purse != null ? purse : HudFormatter.num(n, "purse") != null ? d(n, "purse") : 0;
		boolean subtract = n.has("bids_subtracted") && n.get("bids_subtracted").getAsBoolean();
		String[] labels = {"Purse", "Bank", "Listed items", "In winning bids", "Outbid (to collect)"};
		double[] v = {pu, bank, d(n, "sales"), d(n, "bids"), subtract ? 0 : d(n, "refunds")};
		double total = 0;
		for (double a : v) total += Math.max(0, a);
		int r = Math.min(46, (h - 30) / 2);
		int cx = x + r + 4, cy = y + 16 + r;
		if (total > 0) FcfPanel.pie(p, cx, cy, r, v, total);
		int lx = cx + r + 14, ly = y + 18;
		for (int i = 0; i < labels.length; i++) {
			p.fill(lx, ly + 1, lx + 16, ly + 7, FcfPanel.SLICE[i]);
			p.text(labels[i], lx + 20, ly, INK);
			String val = fmt(v[i]) + String.format(Locale.ROOT, "  %.0f%%", total > 0 ? 100 * Math.max(0, v[i]) / total : 0);
			p.text(val, x + w - w(val), ly, INK);
			ly += 13;
		}
		p.fill(lx, ly, x + w, ly + 1, LINE);
		p.text("Total", lx + 20, ly + 3, INK);
		p.text(fmt(total), x + w - w(fmt(total)), ly + 3, INK);
		ly += 18;
		List<JsonObject> top = new ArrayList<>(pos);
		top.sort((a, b) -> Double.compare(FcfPanel.tied(b), FcfPanel.tied(a)));
		p.text("Biggest positions", lx, ly, MUTED);
		ly += 11;
		for (int i = 0; i < Math.min(4, top.size()) && ly < y + h - 10; i++) {
			JsonObject o = top.get(i);
			String val = fmt(FcfPanel.tied(o));
			p.text(FcfPanel.fit(item(o), x + w - lx - w(val) - 6), lx, ly, INK);
			p.text(val, x + w - w(val), ly, INK);
			Runnable r2 = view(o);
			if (r2 != null) btn(lx, ly - 1, x + w, ly + 9, r2);
			ly += 11;
		}
	}

	private static final String[] CAT_ORDER = {"weapon", "armor", "accessories", "consumables", "blocks", "pets", "misc"};

	/**
	 * Coins traded per day on each market: Bazaar (from its weekly volumes), Auction House split into BIN and normal
	 * auctions (measured from Hypixel's ended-auctions feed while you play, see AhMarket), the AH by category, the
	 * busiest bazaar products, and your own share (your logged trades of the last 24 h).
	 */
	private static void marketSize(Highlight.Painter p, int x, int y, int w, int h) {
		p.text("Coins traded per day on each market", x, y, INK);
		Map<String, Double> bzMap = AhMarket.bazaarPerDay(data.bazaarAll());
		double bz = 0;
		for (double v : bzMap.values()) bz += v;
		AhMarket.Day ah = AhMarket.day();
		double[] v = {bz, ah.bin(), ah.auction()};
		String[] labels = {"Bazaar", "AH – BIN", "AH – auctions"};
		double total = bz + ah.total();
		int r = Math.min(40, (h - 40) / 3);
		int cx = x + r + 4, cy = y + 16 + r;
		if (total > 0) FcfPanel.pie(p, cx, cy, r, v, total);
		int lx = cx + r + 14, ly = y + 16;
		for (int i = 0; i < 3; i++) {
			p.fill(lx, ly + 1, lx + 16, ly + 7, FcfPanel.SLICE[i]);
			p.text(labels[i], lx + 20, ly, INK);
			String val = fmt(v[i]) + "/day" + String.format(Locale.ROOT, "  %.0f%%", total > 0 ? 100 * v[i] / total : 0);
			p.text(val, x + w - w(val), ly, INK);
			ly += 12;
		}
		p.fill(lx, ly, x + w, ly + 1, LINE);
		p.text("Total", lx + 20, ly + 3, INK);
		p.text(fmt(total) + "/day", x + w - w(fmt(total) + "/day"), ly + 3, INK);
		ly += 15;
		String note = ah.hoursMeasured() <= 0 ? "AH: measuring… (Hypixel's sold-auctions feed, every 30 s while you play)"
				: ah.scaled() ? String.format(Locale.ROOT, "AH measured over %.1f h, scaled to a day · %d sales/day", ah.hoursMeasured(), ah.sales())
				: "AH: last 24 h · " + ah.sales() + " sales";
		p.text(FcfPanel.fit(note, x + w - lx), lx, ly, MUTED);
		ly += 11;
		double[] mine = ProfitLog.volume(System.currentTimeMillis() - 86_400_000L);
		String you = String.format(Locale.ROOT, "You (24 h): bazaar %s (%s of it) · AH %s (%s)", fmt(mine[0]),
				share(mine[0], bz), fmt(mine[1]), share(mine[1], ah.total()));
		p.text(FcfPanel.fit(you, x + w - lx), lx, ly, INK);
		// lower half: AH by category | busiest bazaar products
		int by = Math.max(cy + r + 10, ly + 14), half = (w - 10) / 2;
		p.text("AH by category", x, by, INK);
		p.text("Busiest bazaar products", x + half + 10, by, INK);
		int ry = by + 12;
		double catTotal = 0;
		for (double c : ah.byCategory().values()) catTotal += c;
		for (String c : CAT_ORDER) {
			Double cv = ah.byCategory().get(c);
			if (cv == null || cv <= 0 || ry > y + h - 10) continue;
			int bw = (int) ((half - 90) * cv / Math.max(1, catTotal));
			p.fill(x + 62, ry + 1, x + 62 + Math.max(1, bw), ry + 7, 0xFFB07A00);
			p.text(Character.toUpperCase(c.charAt(0)) + c.substring(1), x, ry, INK);
			String val = fmt(cv);
			p.text(val, x + half - w(val), ry, MUTED);
			ry += 10;
		}
		int ry2 = by + 12;
		for (Map.Entry<String, Double> e : AhMarket.top(bzMap, 8)) {
			if (ry2 > y + h - 10) break;
			String val = fmt(e.getValue());
			p.text(FcfPanel.fit(Bazaar.name(e.getKey(), data), half - w(val) - 6), x + half + 10, ry2, INK);
			p.text(val, x + w - w(val), ry2, MUTED);
			ry2 += 10;
		}
	}

	private static String share(double mine, double market) {
		if (market <= 0 || mine <= 0) return "0%";
		double pct = 100 * mine / market;
		return pct >= 0.1 ? String.format(Locale.ROOT, "%.1f%%", pct) : String.format(Locale.ROOT, "%.4f%%", pct);
	}

	/** Income-statement style: what your open positions are worth against what you paid / asked. */
	private static void report(Highlight.Painter p, int x, int y, int w, int h, JsonObject n, List<JsonObject> pos) {
		double bidCost = 0, winValue = 0, listAsk = 0, listValue = 0, listNet = 0, refunds = 0;
		int unvalued = 0;
		for (JsonObject o : pos) {
			if (sale(o)) {
				listAsk += d(o, "amount");
				listNet += d(o, "net");
				listValue += HudFormatter.num(o, "value") == null ? d(o, "amount") : Math.min(d(o, "amount"), d(o, "value"));
			} else if (winning(o)) {
				bidCost += d(o, "amount");
				if (HudFormatter.num(o, "expected_net") == null) unvalued++;
				winValue += d(o, "expected_net");
			} else refunds += d(o, "amount");
		}
		Object[][] lines = {
				{"What your open auctions are worth", null, true},
				{"Items you are winning, resold after tax", winValue, false},
				{"− Cost of winning bids", -bidCost, false},
				{"= Profit on your bids", winValue - bidCost, true},
				{"", null, false},
				{"Your listings at their price", listAsk, false},
				{"− AH tax", listNet - listAsk, false},
				{"− Priced above what they are worth", listValue - listAsk, false},
				{"= What your listings will really bring", listValue - (listAsk - listNet), true},
				{"", null, false},
				{"Outbid coins to collect", refunds, false},
		};
		int ry = y;
		for (Object[] l : lines) {
			String lab = (String) l[0];
			Double v = (Double) l[1];
			boolean bold = (boolean) l[2];
			p.text(lab, x, ry, bold ? INK : MUTED);
			if (v != null) {
				String t = signedIf(v, lab.startsWith("−") || lab.startsWith("="));
				p.text(t, x + w - w(t), ry, bold ? (v >= 0 ? GREEN : RED) : INK);
			}
			if (bold && v != null) p.fill(x, ry - 2, x + w, ry - 1, LINE);
			ry += 12;
		}
		if (unvalued > 0) p.text(unvalued + " winning item(s) have no value estimate yet", x, ry + 4, MUTED);
	}

	private static String signedIf(double v, boolean sign) {
		return sign ? signed(v) : fmt(v);
	}


	// ================================================================== Market
	private static void market(Highlight.Painter p, int x, int y, int w, int h) {
		int strong = strongSignals();
		int cx = chip(p, x, y, "Prices", marketView.equals("prices"), () -> { marketView = "prices"; page = 0; });
		cx = chip(p, cx, y, strong > 0 ? "Tips (" + strong + ")" : "Tips", marketView.equals("tips"), () -> { marketView = "tips"; page = 0; });
		cx = chip(p, cx, y, "Market size", marketView.equals("size"), () -> { marketView = "size"; page = 0; });
		chip(p, cx, y, "Seasons", marketView.equals("seasons"), () -> { marketView = "seasons"; page = 0; });
		switch (marketView) {
			case "tips" -> signals(p, x, y + 15, w, h - 15);
			case "size" -> marketSize(p, x, y + 15, w, h - 15);
			case "seasons" -> seasons(p, x, y + 15, w, h - 15);
			default -> bazaar(p, x, y + 15, w, h - 15);
		}
	}

	// ---------------------------------------------------------------- Accessories
	private static String accView = "all", accSort = "price";

	/** Missing and upgradable accessories, cheapest first; click a row to open the cheapest BIN (/viewauction). */
	private static void accessories(Highlight.Painter p, int x, int y, int w, int h) {
		Accessories.Plan plan = Accessories.current();
		int cx = chip(p, x, y, "All", accView.equals("all"), () -> { accView = "all"; page = 0; });
		cx = chip(p, cx, y, "Missing", accView.equals("missing"), () -> { accView = "missing"; page = 0; });
		cx = chip(p, cx, y, "Upgrades", accView.equals("upgrades"), () -> { accView = "upgrades"; page = 0; });
		cx += 10;
		cx = chip(p, cx, y, "Cheapest first", accSort.equals("price"), () -> { accSort = "price"; page = 0; });
		chip(p, cx, y, "Best coins per MP", accSort.equals("mp"), () -> { accSort = "mp"; page = 0; });
		if (plan == null) {
			p.text("Loading the accessory list…", x, y + 18, MUTED);
			return;
		}
		String src = Accessories.source();
		String head = src == null ? "Open your Accessory Bag and click through every page so NEF knows what you have."
				: String.format(Locale.ROOT, "You have %d accessories, %d of %d MP (base rarity) · from %s", plan.owned(), plan.mp(), plan.maxMp(), src);
		p.text(FcfPanel.fit(head, w), x, y + 14, src == null ? AMBER : MUTED);
		List<Accessories.Pick> list = new ArrayList<>();
		for (Accessories.Pick k : plan.picks())
			if (accView.equals("all") || accView.equals("missing") && !k.upgrade() || accView.equals("upgrades") && k.upgrade()) list.add(k);
		if (accSort.equals("mp")) list.sort((a, b) -> Double.compare(a.perMp(), b.perMp()));
		List<Row> rows = new ArrayList<>();
		for (Accessories.Pick k : list) {
			final String id = k.id(), name = k.name();
			boolean direct = MarketBook.cheapestAuction(id) != null;
			rows.add(new Row(new String[]{name, k.upgrade() ? "upgrade from " + k.fromName() : "missing",
					k.rarity() == null ? "" : k.rarity().charAt(0) + k.rarity().substring(1).toLowerCase(Locale.ROOT), "+" + k.mpGain(),
					fmt(k.price()), fmt(k.perMp()), direct ? "open" : "search"},
					new int[]{0, k.upgrade() ? BLUE : AMBER, 0, GREEN, C_GOLD, 0, BLUE},
					null, 0, () -> {
						on = false;
						Chat.command(Accessories.openCommand(id, name));
					}));
		}
		table(p, x, y + 28, w, h - 28, new Col[]{new Col("Accessory", 0.30, false), new Col("Type", 0.22, false), new Col("Rarity", 0.11, false),
				new Col("MP", 0.06, true), new Col("Price", 0.11, true), new Col("Per MP", 0.10, true), new Col("AH", 0.10, true)}, rows,
				"Click a row: opens the cheapest BIN (/viewauction, like /neuah) · " + plan.unpriced() + " more have no AH price (craft / NPC / not sold)");
	}

	// ---------------------------------------------------------------- AI (Ollama on this PC)
	private static String aiView = "updates";
	private static int aiNote, aiSel;

	/** Local AI page: what the latest patch notes change (and whether it's priced in), Ask NEF, and the trade coach. */
	private static void ai(Highlight.Painter p, int x, int y, int w, int h) {
		int cx = chip(p, x, y, "Patch notes", aiView.equals("updates"), () -> { aiView = "updates"; page = 0; });
		cx = chip(p, cx, y, "Ask", aiView.equals("ask"), () -> aiView = "ask");
		chip(p, cx, y, "Coach", aiView.equals("coach"), () -> aiView = "coach");
		String st = Ollama.status();
		boolean ok = Ollama.ready();
		String stFit = FcfPanel.fit(st, w / 2);
		p.text(stFit, x + w - w(stFit), y, ok ? GREEN : AMBER);
		int ty = y + 15;
		if (!ok) {
			List<String> help = List.of(
					"The AI features run on your own PC with Ollama (free, nothing goes online):",
					"1. Install Ollama from ollama.com and start it.",
					"2. In a terminal run:  ollama pull qwen2.5:7b   (about 5 GB; runs well on an 8 GB graphics card)",
					"3. Come back here. NEF finds it on its own (/nef ai shows the status).",
					"",
					"Then: Patch notes reads every new SkyBlock update and shows which items it moves and whether that's priced in;",
					"Ask answers /nef ask <question> from NEF's real numbers; Coach reviews your own flips.");
			for (String l : help) {
				p.text(FcfPanel.fit(l, w), x, ty, l.startsWith("2.") ? INK : MUTED);
				ty += 11;
			}
			return;
		}
		switch (aiView) {
			case "ask" -> aiAsk(p, x, ty, w, y + h - ty);
			case "coach" -> aiCoach(p, x, ty, w, y + h - ty);
			default -> aiUpdates(p, x, ty, w, y + h - ty);
		}
	}

	private static void aiUpdates(Highlight.Painter p, int x, int y, int w, int h) {
		int bottom = y + h - 10;
		List<PatchNotes.Note> notes = PatchNotes.notes();
		String bt = PatchNotes.working() ? "Reading…" : "Check for new patch notes";
		button(p, x, y - 2, x + w(bt) + 10, y + 10, bt, false, () -> {
			if (!PatchNotes.working()) PatchNotes.check(cfg, data, true);
		});
		String state = PatchNotes.state();
		if (state != null && !state.isEmpty()) p.text(FcfPanel.fit(state, w - w(bt) - 20), x + w(bt) + 16, y, MUTED);
		y += 15;
		if (notes.isEmpty()) {
			p.text("No patch notes read yet. NEF checks every 30 minutes while you play, or click the button.", x, y, MUTED);
			return;
		}
		aiNote = Math.min(aiNote, notes.size() - 1);
		int cx = x;
		for (int i = 0; i < Math.min(4, notes.size()); i++) {
			final int k = i;
			PatchNotes.Note n = notes.get(i);
			String label = FcfPanel.fit(n.title, Math.max(60, w / 4 - 10));
			cx = chip(p, cx, y, label, i == aiNote, () -> { aiNote = k; aiSel = 0; page = 0; });
		}
		y += 14;
		PatchNotes.Note n = notes.get(aiNote);
		if (n.error != null) {
			p.text(FcfPanel.fit("Couldn't read these notes: " + n.error, w), x, y, RED);
			return;
		}
		List<PatchNotes.Change> cs = new ArrayList<>(n.changes);
		cs.sort((a, b) -> Integer.compare(rank(a), rank(b)));
		int tableH = Math.max(60, (int) ((bottom - y) * 0.6));
		List<Row> rows = new ArrayList<>();
		aiSel = Math.min(aiSel, Math.max(0, cs.size() - 1));
		for (int i = 0; i < cs.size(); i++) {
			PatchNotes.Change c = cs.get(i);
			double now = PatchNotes.now(data, c.id), mv = PatchNotes.move(c.then, now);
			String hint = PatchNotes.hint(c.effect, mv);
			int hc = hint.startsWith("not priced") ? GREEN : hint.startsWith("may still") ? RED : MUTED;
			final int k = i;
			rows.add(new Row(new String[]{c.item, PatchNotes.effectText(c.effect), Double.isNaN(c.then) ? "-" : fmt(c.then),
					Double.isNaN(now) ? "-" : fmt(now), Double.isNaN(mv) ? "-" : String.format(Locale.ROOT, "%+.0f%%", mv * 100), hint},
					new int[]{i == aiSel ? ORANGE : c.id == null ? MUTED : 0, c.effect != null && c.effect.endsWith("_up") ? 0 : 0, 0, 0,
							Double.isNaN(mv) ? MUTED : mv > 0 ? GREEN : RED, hc},
					null, 0, () -> aiSel = k));
		}
		table(p, x, y, w, tableH, new Col[]{new Col("Item", 0.27, false), new Col("Change", 0.15, false), new Col("Then", 0.11, true),
				new Col("Now", 0.11, true), new Col("Move", 0.09, true), new Col("So far", 0.27, false)}, rows,
				"Then = price when the notes came out (or when read) · grey items aren't on the bazaar/AH list");
		int dy = y + tableH + 4;
		p.fill(x, dy - 2, x + w, dy - 1, LINE);
		if (!cs.isEmpty()) {
			PatchNotes.Change c = cs.get(aiSel);
			p.text(FcfPanel.fit(c.item + ": " + c.detail, w - 120), x, dy + 1, INK);
			if (c.id != null) {
				String ob = "Open in Bazaar";
				final String name = c.item;
				button(p, x + w - w(ob) - 10, dy - 2, x + w, dy + 10, ob, false, () -> {
					on = false;
					Cmd.bazaar(name);
				});
			}
			dy += 13;
		}
		String tb = "Refresh tips";
		p.text("AI tips (" + (n.model == null ? "local model" : n.model) + "):", x, dy, C_GOLD);
		button(p, x + w - w(tb) - 10, dy - 2, x + w, dy + 10, tb, false, () -> {
			if (!Ollama.busy()) PatchNotes.tips(n, data);
		});
		dy += 12;
		if (n.tips.isEmpty()) p.text(Ollama.busy() ? "Thinking…" : "No tips yet.", x, dy, MUTED);
		for (String t : n.tips) {
			for (String l : wrap("• " + t, w)) {
				if (dy > bottom) return;
				p.text(l, x, dy, INK);
				dy += 10;
			}
		}
	}

	/** Not priced in first, then may-still-fall, then the rest; unmatched names last. */
	private static int rank(PatchNotes.Change c) {
		if (c.id == null) return 9;
		String hn = PatchNotes.hint(c.effect, PatchNotes.move(c.then, PatchNotes.now(data, c.id)));
		return hn.startsWith("not priced") ? 0 : hn.startsWith("may still") ? 1 : hn.startsWith("should") ? 2 : hn.startsWith("already") ? 3 : 4;
	}

	private static final String[] ASK_EXAMPLES = {"what should I flip with my budget?", "is anything from the last update not priced in yet?",
			"should I sell what I'm holding?", "best way to use 20m right now?"};

	private static void aiAsk(Highlight.Painter p, int x, int y, int w, int h) {
		p.text("Ask in chat:  /nef ask <question>   ·   NEF gives the AI its real prices and your holdings; it answers from those only.", x, y, MUTED);
		y += 14;
		int cx = x;
		for (String q : ASK_EXAMPLES) {
			if (cx + w(q) > x + w) break;
			final String qq = q;
			cx = chip(p, cx, y, q, false, () -> AskNef.ask(qq));
		}
		y += 16;
		int bottom = y + h - 40;
		List<AskNef.Exchange> hist = AskNef.history();
		if (AskNef.waiting()) {
			p.text("Thinking…", x, y, MUTED);
			y += 12;
		}
		if (hist.isEmpty() && !AskNef.waiting()) {
			p.text("No questions yet. Click an example above or ask in chat.", x, y, MUTED);
			return;
		}
		for (int i = hist.size() - 1; i >= 0 && y < bottom; i--) {        // newest first
			AskNef.Exchange e = hist.get(i);
			for (String l : wrap("You: " + e.q(), w)) {
				if (y > bottom) return;
				p.text(l, x, y, C_GOLD);
				y += 10;
			}
			for (String l : wrap(e.a().replace("**", ""), w)) {
				if (y > bottom) return;
				p.text(l, x, y, INK);
				y += 10;
			}
			y += 6;
		}
	}

	private static void aiCoach(Highlight.Painter p, int x, int y, int w, int h) {
		long now = System.currentTimeMillis();
		List<ProfitLog.Flip> flips = ProfitLog.summary(now - 30 * 86_400_000L).recent();
		Coach.Stats st = Coach.stats(flips, ProfitLog.openLots(), now, 7);
		if (st.flips() < 5) st = Coach.stats(flips, ProfitLog.openLots(), now, 30);
		String bt = Coach.working() ? "Thinking…" : Coach.notes().isEmpty() ? "Write my coaching notes" : "Write them again";
		button(p, x, y - 2, x + w(bt) + 10, y + 10, bt, false, () -> Coach.write(false));
		if (Coach.error() != null) p.text(FcfPanel.fit(Coach.error(), w - w(bt) - 20), x + w(bt) + 16, y, AMBER);
		y += 16;
		int half = w / 2 - 6;
		int ly = y;
		p.text("Your numbers (from NEF's profit log):", x, ly, C_GOLD);
		ly += 12;
		for (String l : Coach.lines(st, now)) {
			for (String s2 : wrap(l, half)) {
				if (ly > y + h - 10) break;
				p.text(s2, x, ly, INK);
				ly += 10;
			}
		}
		int rx = x + half + 12, ry = y;
		p.text("Coach" + (Coach.notesAt() > 0 ? " (" + ProfitLog.ago(now - Coach.notesAt()) + " ago)" : "") + ":", rx, ry, C_GOLD);
		ry += 12;
		if (Coach.notes().isEmpty()) p.text(st.flips() < 3 ? "Needs at least 3 finished flips." : "Click the button for notes on your trading.", rx, ry, MUTED);
		for (String n : Coach.notes())
			for (String s2 : wrap("• " + n, half)) {
				if (ry > y + h - 10) return;
				p.text(s2, rx, ry, INK);
				ry += 10;
			}
	}

	/** Text broken into lines that fit {@code width} pixels. */
	private static List<String> wrap(String text, int width) {
		List<String> out = new ArrayList<>();
		for (String para : text.split("\n")) {
			StringBuilder line = new StringBuilder();
			for (String word : para.split(" ")) {
				String tryL = line.length() == 0 ? word : line + " " + word;
				if (w(tryL) > width && line.length() > 0) {
					out.add(line.toString());
					line = new StringBuilder("  " + word);
				} else line = new StringBuilder(tryL);
			}
			if (line.length() > 0) out.add(FcfPanel.fit(line.toString(), width));
		}
		return out;
	}

	// ---------------------------------------------------------------- Worth it? (buy / hold / sell from the signals)
	private static String worthView = "buy", worthSel;

	/**
	 * Every bazaar signal turned into a plan: worth buying or not, the price to buy at and sell at, how long to hold
	 * and when to give up. Hold times come from last week's backtest of the same kind of signal and, for correlation
	 * signals, from how fast the gap closed before (see {@link Worth}).
	 */
	private static void worth(Highlight.Painter p, int x, int y, int w, int h) {
		JsonObject sj = data.bzSignals(), bt = data.backtest(), ml = data.bzMl();
		List<Worth.Plan> all = Worth.plans(sj, bt, ml);
		long nBuy = all.stream().filter(q -> q.verdict() == Worth.Verdict.BUY || q.verdict() == Worth.Verdict.MAYBE).count();
		long nHold = all.stream().filter(q -> q.verdict() == Worth.Verdict.HOLD || q.verdict() == Worth.Verdict.SELL).count();
		int cx = chip(p, x, y, "Worth buying (" + nBuy + ")", worthView.equals("buy"), () -> { worthView = "buy"; page = 0; });
		cx = chip(p, cx, y, "If you hold (" + nHold + ")", worthView.equals("hold"), () -> { worthView = "hold"; page = 0; });
		chip(p, cx, y, "All", worthView.equals("all"), () -> { worthView = "all"; page = 0; });
		if (sj == null && ml == null) {
			p.text("Loading bazaar signals… (published every 2 h)", x, y + 18, MUTED);
			return;
		}
		String note = ml != null ? mlNote(ml) : bt == null ? "no backtest yet: hold times are estimates" : null;
		if (note != null) p.text(FcfPanel.fit(note, w / 2), x + w - w(FcfPanel.fit(note, w / 2)), y, MUTED);
		List<Worth.Plan> list = new ArrayList<>();
		for (Worth.Plan q : all) {
			boolean keep = switch (worthView) {
				case "buy" -> q.verdict() == Worth.Verdict.BUY || q.verdict() == Worth.Verdict.MAYBE;
				case "hold" -> q.verdict() == Worth.Verdict.HOLD || q.verdict() == Worth.Verdict.SELL;
				default -> true;
			};
			if (keep) list.add(q);
		}
		int ty = y + 15;
		if (list.isEmpty()) {
			p.text(worthView.equals("buy") ? "Nothing is worth buying on the signals right now. They update every 2 h."
					: "Nothing to act on right now.", x, ty + 4, MUTED);
			return;
		}
		Worth.Plan sel = null;
		for (Worth.Plan q : list) if (q.id().equals(worthSel)) sel = q;
		if (sel == null) {
			sel = list.get(0);
			worthSel = sel.id();
		}
		int tableH = Math.max(60, (int) (h * 0.5));
		List<Row> rows = new ArrayList<>();
		for (Worth.Plan q : list) {
			boolean isSel = q.id().equals(worthSel), buy = q.buyAt() > 0;
			String typical = q.typical() == null ? "?" : String.format(Locale.ROOT, "%+.1f%%", q.typical() * 100);
			String won = q.win() == null ? "-" : Math.round(q.win() * 100) + "%";
			Worth.Ml m = q.ml();
			String ai = m == null ? "-" : Math.round(m.prob() * 100) + "%" + (m.used() ? "" : "*");
			int aiCol = m == null ? MUTED : !m.used() ? MUTED : m.prob() >= 0.6 ? GREEN : m.prob() < 0.45 ? RED : 0;
			final String id = q.id();
			boolean isMl = "ml".equals(q.type());
			rows.add(new Row(new String[]{q.name(), Worth.label(q.verdict()), buy ? fmt(q.buyAt()) : "-", fmt(q.sellAt()),
					Worth.holdText(q), typical, won, ai},
					new int[]{isSel ? ORANGE : 0, verdictColor(q.verdict()), 0, 0, INK, q.typical() == null ? MUTED : q.typical() > 0 ? GREEN : RED,
							q.win() == null ? MUTED : q.win() >= 0.55 ? GREEN : q.win() < 0.45 ? RED : 0, aiCol},
					isMl ? "A" : letter(q.type()), isMl ? 0xFF2AA7A0 : typeColor(q.type()), () -> worthSel = id));
		}
		table(p, x, ty, w, tableH, new Col[]{new Col("Product", 0.27, false), new Col("Verdict", 0.12, false), new Col("Buy at", 0.11, true),
				new Col("Sell at", 0.11, true), new Col("Hold", 0.08, true), new Col("Typical", 0.11, true), new Col("Won", 0.09, true),
				new Col("ML", 0.08, true)}, rows,
				"Typical / Won: this kind of signal last week · ML: the model's chance of a profit (* = still learning, not used)");
		worthDetail(p, x, ty + tableH + 4, w, h - tableH - 19, sel, sj);
	}

	/** One line on how the ML model did in its test, for the top right of the page. */
	private static String mlNote(JsonObject ml) {
		JsonObject hz = HudFormatter.obj(ml, "horizons");
		int used = 0;
		String best = null;
		double bestWin = 0;
		for (String h : Worth.ML_H) {
			JsonObject o = HudFormatter.obj(hz, h);
			if (o == null) continue;
			if (o.has("use") && o.get("use").getAsBoolean()) used++;
			JsonObject m = HudFormatter.obj(o, "model");
			Double win = HudFormatter.num(m, "win");
			if (win != null && win > bestWin) {
				bestWin = win;
				best = h;
			}
		}
		if (used == 0) return "ML model: still learning (didn't beat the rules yet)";
		return "ML model in use for " + used + " of 4 hold times" + (best == null ? "" : " · its picks won " + Math.round(bestWin * 100) + "% in testing");
	}

	private static int verdictColor(Worth.Verdict v) {
		return switch (v) {
			case BUY -> GREEN;
			case MAYBE -> 0xFFB8960C;
			case SKIP -> MUTED;
			case HOLD -> 0xFF3D8BD9;
			case SELL -> RED;
		};
	}

	private static void worthDetail(Highlight.Painter p, int x, int y, int w, int h, Worth.Plan q, JsonObject sj) {
		p.fill(x, y - 2, x + w, y - 1, LINE);
		String head = q.name() + ": " + Worth.label(q.verdict());
		p.text(FcfPanel.fit(head, w), x, y + 1, verdictColor(q.verdict()));
		int ly = y + 12;
		if (q.buyAt() > 0 && q.verdict() != Worth.Verdict.SKIP) {
			String plan = String.format(Locale.ROOT, "Buy order at %s → sell offer at %s (%+.1f%% after tax) · hold ~%s, give up after %dh",
					fmt(q.buyAt()), fmt(q.sellAt()), q.edge() * 100, Worth.holdText(q), q.maxHoldH());
			p.text(FcfPanel.fit(plan, w), x, ly, INK);
			ly += 10;
		}
		p.text(FcfPanel.fit("• " + q.why(), w), x, ly, MUTED);
		ly += 10;
		p.text(FcfPanel.fit("• " + q.exit(), w), x, ly, MUTED);
		ly += 10;
		if (q.ml() != null) {
			Worth.Ml m = q.ml();
			JsonObject t = HudFormatter.obj(HudFormatter.obj(HudFormatter.obj(data.bzMl(), "horizons"), m.horizon()), "model");
			JsonObject b = HudFormatter.obj(HudFormatter.obj(HudFormatter.obj(data.bzMl(), "horizons"), m.horizon()), "baseline");
			Double tw = HudFormatter.num(t, "win"), bw = HudFormatter.num(b, "win");
			String test = tw == null || bw == null ? "" : String.format(Locale.ROOT, " · in testing its %s picks won %d%% vs %d%% for buying anything",
					m.horizon(), Math.round(tw * 100), Math.round(bw * 100));
			String line = String.format(Locale.ROOT, "• ML: %d%% chance of a profit, typically %+.1f%% over %s%s%s", Math.round(m.prob() * 100),
					m.ret() * 100, m.horizon(), m.used() ? "" : " (not used yet: it didn't beat the rules for this hold)", test);
			p.text(FcfPanel.fit(line, w), x, ly, m.used() ? 0xFF2AA7A0 : MUTED);
			ly += 10;
		}
		if (q.buyAt() > 0 && q.verdict() != Worth.Verdict.SKIP) {
			double budget = FlipPanel.budget();
			long qty = (long) Math.max(0, Math.min(budget / Math.max(1, q.buyAt()), Market.MAX_ORDER));
			String size = qty < 1 ? "Your flip budget is below one unit."
					: String.format(Locale.ROOT, "With your %s flip budget: up to %,d units · if it reaches the target ≈ +%s",
							fmt(budget), qty, fmt(qty * q.buyAt() * q.edge()));
			p.text(FcfPanel.fit(size, w), x, ly, INK);
			ly += 10;
		}
		ly += 3;
		String b1 = "Open " + q.name() + " in Bazaar";
		final String id = q.id(), name = q.name();
		final double target = q.sellAt();
		final boolean buy = q.buyAt() > 0;
		button(p, x, ly - 3, x + w(b1) + 10, ly + 10, b1, true, () -> {
			on = false;
			if (buy) FlipPanel.pick(id, name, "Mispricing", target);
			else FlipPanel.pick(id, name);
		});
		int bx = x + w(b1) + 13;
		boolean watched = bazaarList().contains(id);
		String b2 = watched ? "Watching" : "+ Watch";
		button(p, bx, ly - 3, bx + w(b2) + 10, ly + 10, b2, false, () -> {
			if (!bazaarList().contains(id)) {
				List<String> l = bazaarList();
				l.add(id);
				cfg.bazaarWatch = l;
				cfg.save();
			}
		});
		ly += 14;
		sparkChart(p, x, ly, w, y + h - ly, sj, id, q.other());
	}

	// ---------------------------------------------------------------- bazaar signals (misprices, correlations)
	private static String sigView = "suggest", sigFilter = "all", sigSelId;

	private static List<JsonObject> signalList(String filter) {
		List<JsonObject> out = new ArrayList<>();
		JsonObject sj = data == null ? null : data.bzSignals();
		if (sj == null || !sj.has("signals")) return out;
		for (JsonElement e : sj.getAsJsonArray("signals")) {
			JsonObject o = e.getAsJsonObject();
			String a = str(o, "action");
			boolean keep = switch (filter) {
				case "buy" -> "buy".equals(a) || "prefer".equals(a);
				case "sell" -> "sell".equals(a) || "avoid".equals(a) || "watch".equals(a);
				case "craft" -> "craft".equals(a) || "premium".equals(str(o, "type"));
				default -> true;
			};
			if (keep) out.add(o);
		}
		return out;
	}

	private static int strongSignals() {
		return (int) signalList("all").stream().filter(o -> "high".equals(str(o, "conf"))).count();
	}

	private static final String[][] SIG_TYPES = {
			{"cheap", "B"}, {"rich", "S"}, {"pair", "P"}, {"follow", "F"}, {"craft", "C"}, {"premium", "$"}, {"event", "!"}};

	private static String letter(String type) {
		for (String[] t : SIG_TYPES) if (t[0].equals(type)) return t[1];
		return "?";
	}

	private static int typeColor(String type) {
		return switch (type == null ? "" : type) {
			case "cheap" -> GREEN;
			case "rich" -> RED;
			case "pair" -> BLUE;
			case "follow" -> LILAC;
			case "craft" -> ORANGE;
			case "event" -> 0xFF9B2335;
			default -> 0xFFB8960C;
		};
	}

	private static int confColor(String c) {
		return "high".equals(c) ? GREEN : "medium".equals(c) ? 0xFFB8960C : MUTED;
	}

	/**
	 * How the suggestions did over the last week: each signal re-made from the bars up to that moment only, then
	 * followed forward (tools/backtest_signals.py). "Won" = made money after tax; "Market" = buying anything liquid
	 * at the same moments, for comparison.
	 */
	private static void backtest(Highlight.Painter p, int x, int y, int w, int h) {
		JsonObject bt = data.backtest();
		if (bt == null || !bt.has("groups")) {
			p.text("Loading the backtest… (made with the bazaar signals, every 2 h)", x, y + 2, MUTED);
			return;
		}
		List<Row> rows = new ArrayList<>();
		for (JsonElement e : bt.getAsJsonArray("groups")) {
			JsonObject g = e.getAsJsonObject();
			String type = str(g, "type"), conf = str(g, "conf"), act = str(g, "action"), hz = str(g, "horizon");
			int n = (int) d(g, "n");
			if ("ALL".equals(type) || n < 8 || !("24h".equals(hz) || "48h".equals(hz))) continue;
			String label = switch (type == null ? "" : type) {
				case "cheap" -> "Dropped, buy";
				case "rich" -> "Jumped (sell now?)";
				case "pair" -> "Lagging pair";
				case "follow" -> "Follows a leader";
				case "event" -> "Market event";
				default -> type;
			} + " · " + conf;
			double med = d(g, "median_ret"), won = d(g, "win_rate");
			Double base = HudFormatter.num(g, "baseline_median");
			rows.add(new Row(new String[]{label, hz, String.valueOf(n), Math.round(100 * d(g, "hit_rate")) + "%",
					Math.round(100 * won) + "%", String.format(Locale.ROOT, "%+.1f%%", 100 * med),
					base == null ? "-" : String.format(Locale.ROOT, "%+.1f%%", 100 * base)},
					new int[]{0, MUTED, MUTED, 0, won >= 0.6 ? GREEN : won < 0.45 ? RED : 0, med > 0 ? GREEN : RED, MUTED},
					"buy".equals(act) ? "B" : "S", "buy".equals(act) ? 0xFF3D8BD9 : 0xFFF26A1B, null));
		}
		table(p, x, y, w, h, new Col[]{new Col("Signal", 0.34, false), new Col("Hold", 0.08, true), new Col("Trades", 0.10, true),
				new Col("Hit", 0.10, true), new Col("Won", 0.10, true), new Col("Median", 0.14, true), new Col("Market", 0.14, true)}, rows,
				"Last week, no look-ahead · Hit = reached the target · Won = profit after tax · S rows: + = selling early was right");
	}

	private static void signals(Highlight.Painter p, int x, int y, int w, int h) {
		JsonObject sj = data.bzSignals();
		int cx = chip(p, x, y, "Suggestions", sigView.equals("suggest"), () -> { sigView = "suggest"; page = 0; });
		cx = chip(p, cx, y, "Correlations", sigView.equals("corr"), () -> { sigView = "corr"; page = 0; });
		cx = chip(p, cx, y, "Backtest", sigView.equals("backtest"), () -> { sigView = "backtest"; page = 0; });
		cx += 10;
		if (sigView.equals("backtest")) {
			backtest(p, x, y + 16, w, h - 16);
			return;
		}
		if (sigView.equals("suggest")) {
			for (String[] f : new String[][]{{"all", "All"}, {"buy", "Buy"}, {"sell", "Sell"}, {"craft", "Craft"}}) {
				final String id = f[0];
				cx = chip(p, cx, y, f[1], sigFilter.equals(id), () -> { sigFilter = id; page = 0; });
			}
		}
		if (sj == null) {
			p.text("Loading bazaar signals… (published every 2 h)", x, y + 18, MUTED);
			return;
		}
		long age = (System.currentTimeMillis() - (long) d(sj, "generated")) / 60000;
		String src = (age < 120 ? age + "m" : (age / 60) + "h") + " ago · " + (int) d(sj, "products") + " products · "
				+ (int) d(sj, "pairs") + " pairs";
		p.text(src, x + w - w(src), y, MUTED);
		int ty = y + 14;
		if (sigView.equals("corr")) {
			correlations(p, x, ty, w, h - 14, sj);
			return;
		}
		List<JsonObject> list = signalList(sigFilter);
		JsonObject sel = null;
		for (JsonObject o : list) if (str(o, "id").equals(sigSelId)) sel = o;
		if (sel == null && !list.isEmpty()) {
			sel = list.get(0);
			sigSelId = str(sel, "id");
		}
		int tableH = Math.max(60, (int) (h * 0.48));
		List<Row> rows = new ArrayList<>();
		for (JsonObject o : list) {
			String id = str(o, "id"), conf = str(o, "conf"), type = str(o, "type");
			double edge = d(o, "edge");
			boolean isSel = id.equals(sigSelId);
			rows.add(new Row(new String[]{str(o, "name"), str(o, "action"), fmt(d(o, "price")), fmt(d(o, "target")),
					String.format(Locale.ROOT, "%+.1f%%", edge * 100), conf},
					new int[]{isSel ? ORANGE : 0, 0, 0, 0, edge >= 0 ? GREEN : RED, confColor(conf)},
					letter(type), typeColor(type), () -> sigSelId = id));
		}
		table(p, x, ty, w, tableH, new Col[]{new Col("Product", 0.36, false), new Col("Do", 0.10, false), new Col("Now", 0.13, true),
				new Col("Target", 0.13, true), new Col("Edge", 0.13, true), new Col("Conf.", 0.15, true)}, rows,
				"B cheap · S rich · P pair · F follows · C craft · $ cheaper form · ! market event");
		if (sel != null) signalDetail(p, x, ty + tableH + 4, w, h - tableH - 18, sel, sj);
	}

	/** Explanation, purse-sized quantity, buttons and a 7-day chart (both products of a pair, indexed to the start). */
	private static void signalDetail(Highlight.Painter p, int x, int y, int w, int h, JsonObject o, JsonObject sj) {
		p.fill(x, y - 2, x + w, y - 1, LINE);
		String id = str(o, "id"), name = str(o, "name"), other = str(o, "other"), action = str(o, "action");
		p.text(FcfPanel.fit(str(o, "title"), w), x, y + 1, INK);
		p.text(FcfPanel.fit(str(o, "text"), w), x, y + 11, typeColor(str(o, "type")));
		int ly = y + 22;
		if (o.has("why")) for (JsonElement e : o.getAsJsonArray("why")) {
			p.text(FcfPanel.fit("• " + e.getAsString(), w), x, ly, MUTED);
			ly += 10;
		}
		double price = d(o, "price"), edge = d(o, "edge");
		double budget = FlipPanel.budget();
		double perRound = d(o, "units_h") * cfg.bazaarSharePercent / 100.0 * Math.max(0.25, cfg.bazaarRoundHours);
		long qty = (long) Math.max(0, Math.min(Math.min(perRound, price > 0 ? budget / price : 0), Market.MAX_ORDER));
		String size;
		if ("event".equals(str(o, "type"))) size = "Market event: these prices just changed for a reason. Flip lists ignore the members until it settles.";
		else if ("sell".equals(action)) size = "For what you hold: about " + fmt(price * edge) + " more per unit than its usual price.";
		else if ("prefer".equals(action)) size = "Use this one when you need the item; no flip margin after tax.";
		else if ("watch".equals(action)) size = "Jumps like this usually kept rising for 1-2 days in the backtest: don't buy into it.";
		else size = qty < 1 ? "Your flip budget is below one unit." : String.format(Locale.ROOT, "Size: %,d units (%s of your %s flip budget) → ≈ +%s if it gets back to target",
				qty, fmt(qty * price), fmt(budget), fmt(qty * price * edge));
		p.text(FcfPanel.fit(size, w), x, ly + 1, INK);
		ly += 13;
		int bx = x;
		String b1 = "Open " + name + " in Bazaar";
		button(p, bx, ly - 3, bx + w(b1) + 10, ly + 10, b1, true, () -> {
			on = false;
			if ("buy".equals(action) || "prefer".equals(action)) FlipPanel.pick(id, name, "Mispricing", d(o, "target"));
			else FlipPanel.pick(id, name);
		});
		bx += w(b1) + 13;
		boolean watched = bazaarList().contains(id);
		String b2 = watched ? "Watching" : "+ Watch";
		button(p, bx, ly - 3, bx + w(b2) + 10, ly + 10, b2, false, () -> {
			if (!bazaarList().contains(id)) {
				List<String> l = bazaarList();
				l.add(id);
				cfg.bazaarWatch = l;
				cfg.save();
			}
		});
		bx += w(b2) + 13;
		if (other != null) {
			String on2 = HudFormatter.str(HudFormatter.obj(sj, "names"), other);
			String b3 = "Open " + (on2 == null ? pretty(other) : on2);
			final String oname = on2 == null ? pretty(other) : on2;
			button(p, bx, ly - 3, bx + w(b3) + 10, ly + 10, b3, false, () -> { on = false; FlipPanel.pick(other, oname); });
		}
		ly += 14;
		sparkChart(p, x, ly, w, y + h - ly, sj, id, other);
	}

	private static void sparkChart(Highlight.Painter p, int x, int y, int w, int h, JsonObject sj, String a, String b) {
		if (h < 34) return;
		JsonObject sp = HudFormatter.obj(sj, "spark");
		List<long[]> la = spark(sp, a), lb = b == null ? List.of() : spark(sp, b);
		if (la.isEmpty()) return;
		long from = Long.MAX_VALUE, to = Long.MIN_VALUE, lo = Long.MAX_VALUE, hi = Long.MIN_VALUE;
		for (List<long[]> l : List.of(la, lb)) for (long[] q : l) {
			from = Math.min(from, q[0]); to = Math.max(to, q[0]); lo = Math.min(lo, q[1]); hi = Math.max(hi, q[1]);
		}
		long pad = Math.max(1, (hi - lo) / 10);
		lo -= pad;
		hi += pad;
		int gx = x + 34, gy = y + 10, gw = w - 38, gh = h - 20;
		p.fill(gx, gy + gh - (int) ((10000.0 - lo) / (hi - lo) * gh), gx + gw, gy + gh - (int) ((10000.0 - lo) / (hi - lo) * gh) + 1, LINE);
		for (int k = 0; k <= 2; k++) {
			long v = lo + (hi - lo) * k / 2;
			int yy = gy + gh - (int) ((double) (v - lo) / (hi - lo) * gh);
			String t = String.format(Locale.ROOT, "%+.0f%%", (v / 10000.0 - 1) * 100);
			p.text(t, gx - 3 - w(t), yy - 4, MUTED);
		}
		JsonObject names = HudFormatter.obj(sj, "names");
		String na = HudFormatter.str(names, a), nb = b == null ? null : HudFormatter.str(names, b);
		p.fill(x, y + 3, x + 12, y + 5, ORANGE);
		p.text((na == null ? pretty(a) : na) + " (price vs 7 days ago)", x + 15, y, INK);
		if (nb != null || b != null) {
			int lx = x + 20 + w((na == null ? pretty(a) : na) + " (price vs 7 days ago)") + 8;
			p.fill(lx, y + 3, lx + 12, y + 5, BLUE);
			p.text(nb == null ? pretty(b) : nb, lx + 15, y, INK);
		}
		FcfPanel.line(p, lb, from, to, lo, hi, gx, gy, gw, gh, BLUE);
		FcfPanel.line(p, la, from, to, lo, hi, gx, gy, gw, gh, ORANGE);
	}

	/** Spark series indexed to 10 000 at its first value (so two products share one % axis). */
	private static List<long[]> spark(JsonObject sp, String id) {
		List<long[]> out = new ArrayList<>();
		if (sp == null || id == null || !sp.has(id) || !sp.get(id).isJsonArray()) return out;
		JsonArray a = sp.getAsJsonArray(id);
		if (a.size() < 3) return out;
		long t0 = a.get(0).getAsLong(), step = a.get(1).getAsLong();
		double first = Double.NaN;
		for (int i = 2; i < a.size(); i++) {
			if (a.get(i).isJsonNull()) continue;
			double v = a.get(i).getAsDouble();
			if (Double.isNaN(first)) first = v;
			if (first > 0) out.add(new long[]{t0 + (i - 2) * step, Math.round(v / first * 10000)});
		}
		return out;
	}

	private static void correlations(Highlight.Painter p, int x, int y, int w, int h, JsonObject sj) {
		JsonObject names = HudFormatter.obj(sj, "names");
		List<Row> rows = new ArrayList<>();
		if (sj.has("correlations")) for (JsonElement e : sj.getAsJsonArray("correlations")) {
			JsonObject c = e.getAsJsonObject();
			String a = str(c, "a"), b = str(c, "b");
			String na = names != null && names.has(a) ? names.get(a).getAsString() : pretty(a);
			String nb = names != null && names.has(b) ? names.get(b).getAsString() : pretty(b);
			boolean lag = d(c, "lag") > 0;
			double hrs = d(sj, "step_h");
			rows.add(new Row(new String[]{na, nb, String.format(Locale.ROOT, "%.2f", d(c, "rho")),
					lag ? nb + " follows ~" + Market.dur(hrs) + " later" : "move together", String.valueOf((int) d(c, "n"))},
					new int[]{0, 0, d(c, "rho") >= 0.8 ? GREEN : 0, lag ? LILAC : MUTED, MUTED}, lag ? "F" : "≈", lag ? LILAC : BLUE,
					() -> { sigView = "suggest"; sigFilter = "all"; sigSelId = a; page = 0; }));
		}
		table(p, x, y, w, h, new Col[]{new Col("Product", 0.28, false), new Col("With", 0.28, false), new Col("ρ", 0.08, true),
				new Col("How", 0.26, false), new Col("Bars", 0.10, true)}, rows,
				"ρ = correlation of price changes (1 = always together). Correlation ≠ cause: use it as a lead.");
	}

	// ---------------------------------------------------------------- bazaar (stocks, candy, …)
	static List<String> bazaarList() {
		List<String> l = cfg.bazaarWatch == null ? new ArrayList<>() : new ArrayList<>(cfg.bazaarWatch);
		if (l.isEmpty()) l.addAll(List.of(DEFAULT_BAZAAR));
		return l;
	}

	private static void bazaar(Highlight.Painter p, int x, int y, int w, int h) {
		List<String> keys = bazaarList();
		if (bzSel == null || !keys.contains(bzSel)) bzSel = keys.get(0);
		int tableH = Math.min((int) (h * 0.62), 26 + keys.size() * 11);
		List<Row> rows = new ArrayList<>();
		for (String k : keys) {
			DataClient.Live live = data.live(k);
			DataClient.Doc doc = data.doc(k);
			JsonObject st = doc == null || doc.json() == null ? null : HudFormatter.obj(doc.json(), "stats", "24h", "sell");
			double buy = live == null ? Double.NaN : live.buy(), sell = live == null ? Double.NaN : live.sell();
			Double avg = HudFormatter.num(st, "avg"), hi = HudFormatter.num(st, "hi"), lo = HudFormatter.num(st, "lo");
			String spread = live == null || buy <= 0 ? "-" : String.format(Locale.ROOT, "%.1f%%", (buy - sell) / buy * 100);
			boolean selRow = k.equals(bzSel);
			int chg = 0;
			if (avg != null && !Double.isNaN(sell)) chg = sell >= avg ? GREEN : RED;
			rows.add(new Row(new String[]{pretty(k), Double.isNaN(sell) ? "…" : fmt(sell), Double.isNaN(buy) ? "…" : fmt(buy),
					avg == null ? "-" : fmt(avg), hi == null ? "-" : fmt(hi), lo == null ? "-" : fmt(lo), spread},
					new int[]{selRow ? ORANGE : 0, chg, 0, 0, GREEN, RED, MUTED}, null, 0, () -> bzSel = k));
		}
		table(p, x, y, w, tableH, new Col[]{new Col("Product", 0.30, false), new Col("Sell", 0.12, true), new Col("Buy", 0.12, true),
				new Col("Avg", 0.12, true), new Col("High", 0.12, true), new Col("Low", 0.12, true), new Col("Gap", 0.10, true)},
				rows, "Sell / Buy = instant prices now · Avg, High, Low = last 24 h · Gap = Buy minus Sell");
		bazaarChart(p, x, y + tableH + 4, w, h - tableH - 4, bzSel);
		final String sel = bzSel, selName = pretty(bzSel);                   // quick link: flip it in the Bazaar
		String b1 = "Flip " + selName + " in Bazaar";
		int bx = x + w - w(b1) - 10;
		button(p, bx, y + tableH + 2, bx + w(b1) + 10, y + tableH + 15, b1, true, () -> { on = false; FlipPanel.pick(sel, selName); });
	}

	// ---------------------------------------------------------------- seasons (SkyBlock-year patterns)
	private static String seasonSel;
	private static boolean seasonAll;

	/** Open the Desk on the seasons view (/nef season). */
	static void showSeasons(String id) {
		marketView = "seasons";
		if (id != null) seasonSel = id;
		show("market");
	}

	/**
	 * Products whose price follows the SkyBlock year (124 real hours: Spooky Festival, Season of Jerry, New Year…).
	 * Table: the best buy → sell window per product, with gain and win rate measured on years the pick never saw.
	 * Chart: every SkyBlock year of the selected product laid over each other (% vs that year's median), the typical
	 * year in bold, event markers, the buy/sell window and where we are now.
	 */
	private static void seasons(Highlight.Painter p, int x, int y, int w, int h) {
		long now = System.currentTimeMillis();
		Object[] ev = Season.nextEvent(now);
		String today = Season.date(now);
		today = today.substring(0, today.indexOf(','));                // "Late Spring 26"
		p.text(FcfPanel.fit("SkyBlock: " + today + (ev != null ? " · " + ev[0] + " in " + Season.dur((long) ev[1]) : ""), w - 150),
				x, y, INK);
		int cx = chip(p, x + w - 140, y, "tradeable", !seasonAll, () -> { seasonAll = false; page = 0; });
		chip(p, cx, y, "all", seasonAll, () -> { seasonAll = true; page = 0; });
		y += 13;
		h -= 13;
		JsonObject sj = data == null ? null : data.seasonality();
		if (sj == null || !sj.has("products")) {
			p.text("Loading seasonality… (the data site builds it every hour)", x, y + 4, MUTED);
			return;
		}
		List<JsonObject> list = new ArrayList<>();
		for (JsonElement e : sj.getAsJsonArray("products")) {
			JsonObject o = e.getAsJsonObject();
			if (seasonAll || o.has("ok") && o.get("ok").getAsBoolean()) list.add(o);
		}
		if (list.isEmpty()) {
			p.text(seasonAll ? "No product has enough history yet: it needs 6 SkyBlock years (about a month)."
					: "No product has a pattern that held up yet. Show \"all\" to see every analysed product.", x, y + 4, MUTED);
			return;
		}
		if (seasonSel == null || list.stream().noneMatch(o -> seasonSel.equals(str(o, "id")))) seasonSel = str(list.get(0), "id");
		int tableH = Math.min((int) (h * 0.48), 40 + list.size() * 12);
		List<Row> rows = new ArrayList<>();
		for (JsonObject o : list) {
			String id = str(o, "id");
			boolean has = o.has("buy_bin");
			int buy = has ? o.get("buy_bin").getAsInt() : 0, sell = has ? o.get("sell_bin").getAsInt() : 0;
			String st = Season.now(o, now);
			double gain = d(o, "gain"), win = d(o, "win");
			rows.add(new Row(new String[]{pretty(id),
					has ? String.format(Locale.ROOT, "%+.0f%%", gain * 100) : "-",
					has ? Math.round(win * d(o, "trades")) + "/" + (int) d(o, "trades") : "-",
					has ? shortDate(Season.label(buy)) : "-",
					has ? (st != null ? st.toUpperCase(Locale.ROOT) : Season.dur(Season.until(now, buy))) : "",
					has ? shortDate(Season.label(sell)) : "-",
					has ? (int) d(o, "hold_h") + "h" : "-"},
					new int[]{id.equals(seasonSel) ? ORANGE : 0, gain > 0 ? GREEN : RED, win >= 0.7 ? GREEN : MUTED, 0,
							"buy now".equals(st) ? C_GREEN : st != null ? C_GOLD : MUTED, 0, MUTED}, null, 0, () -> seasonSel = id));
		}
		table(p, x, y, w, tableH, new Col[]{new Col("Product", 0.22, false), new Col("Gain", 0.10, true), new Col("Years", 0.10, true),
				new Col("Buy around", 0.18, false), new Col("Buy in", 0.12, true), new Col("Sell around", 0.19, false), new Col("Hold", 0.09, true)},
				rows, "Gain = median after tax, on years the window was not picked from. Years = how many of those it paid in.");
		seasonChart(p, x, y + tableH + 4, w, h - tableH - 4, seasonSel, Season.of(seasonSel), now);
	}

	/** "Late Spring 20" → "L.Spring 20" for narrow columns. */
	static String shortDate(String d) {
		return d.replace("Early ", "E.").replace("Late ", "L.");
	}

	private static final int[] YEAR_COLORS = {0x553987E5, 0x5555FFFF, 0x55FFAA00, 0x5555FF55, 0x55FF55FF, 0x55FFFFFF};

	private static void seasonChart(Highlight.Painter p, int x, int y, int w, int h, String id, JsonObject o, long now) {
		if (h < 50 || id == null) return;
		JsonObject det = data.seasonDetail(id);
		String head = pretty(id) + ": every SkyBlock year on top of each other (% vs that year's median)";
		p.text(FcfPanel.fit(head, w - 120), x, y, INK);
		p.fill(x + w - 110, y + 3, x + w - 96, y + 4, 0x883987E5);
		p.text("years", x + w - 92, y, MUTED);
		p.fill(x + w - 58, y + 2, x + w - 44, y + 5, C_WHITE);
		p.text("typical", x + w - 40, y, MUTED);
		int gx = x + 34, gy = y + 14, gw = w - 38, gh = h - 40;
		// every year as % vs its own median
		List<List<long[]>> years = new ArrayList<>();
		long lo = -500, hi = 500;                                     // ×100 %, at least ±5 %
		JsonObject ys = det == null ? null : HudFormatter.obj(det, "years");
		if (ys != null) {
			for (Map.Entry<String, JsonElement> e : ys.entrySet()) {
				JsonArray a = e.getValue().getAsJsonArray();
				List<Double> vals = new ArrayList<>();
				for (JsonElement v : a) if (!v.isJsonNull()) vals.add(v.getAsDouble());
				if (vals.size() < 10) continue;
				List<Double> sorted = new ArrayList<>(vals);
				sorted.sort(null);
				double med = sorted.get(sorted.size() / 2);
				List<long[]> pts = new ArrayList<>();
				for (int b = 0; b < a.size(); b++) {
					if (a.get(b).isJsonNull()) continue;
					long pct = Math.round((a.get(b).getAsDouble() / med - 1) * 10_000);
					pct = Math.max(-9_000, Math.min(30_000, pct));
					pts.add(new long[]{b, pct});
				}
				years.add(pts);
			}
		}
		List<long[]> typical = new ArrayList<>();
		JsonArray curve = o == null ? null : o.getAsJsonArray("curve");
		if (curve != null) for (int b = 0; b < curve.size(); b++) typical.add(new long[]{b, Math.round(curve.get(b).getAsDouble() * 10_000)});
		for (List<long[]> l : years) for (long[] q : l) { lo = Math.min(lo, q[1]); hi = Math.max(hi, q[1]); }
		for (long[] q : typical) { lo = Math.min(lo, q[1]); hi = Math.max(hi, q[1]); }
		long pad = Math.max(100, (hi - lo) / 12);
		lo -= pad;
		hi += pad;
		// month ticks, event bands, buy / sell window, now
		for (int m = 0; m < 12; m++) {
			int mx = gx + (int) ((double) m * 31 * 1200 / Season.SLOT_S * gw / (Season.BINS - 1));
			p.fill(mx, gy, mx + 1, gy + gh, LINE);
			if (m % 3 == 0) p.text(Season.MONTHS[m].replace("Early ", "E."), mx + 2, gy + gh + 3, MUTED);
		}
		// event bands; each event's name once, in the first free of 3 rows (no overlapping labels)
		int[] rowEnd = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
		java.util.Set<String> named = new java.util.HashSet<>();
		for (int b = 0; b < Season.BINS; b++) {
			String e = Season.events(b);
			if (e.isEmpty()) continue;
			int ex = gx + b * gw / (Season.BINS - 1);
			p.fill(ex - 2, gy, ex + 3, gy + gh, 0x30FF55FF);
			for (String name : e.split(", ")) {
				if (!named.add(name + "@" + (b > 0 && Season.events(b - 1).contains(name) ? "cont" : b))) continue;
				if (b > 0 && Season.events(b - 1).contains(name)) continue;          // same event, next slot
				int tw = w(name), tx = Math.min(ex + 4, gx + gw - tw);
				for (int r = 0; r < 3; r++) {
					if (tx > rowEnd[r] + 4) {
						p.text(name, tx, gy + 2 + r * 9, 0xFFFF77FF);
						rowEnd[r] = tx + tw;
						break;
					}
				}
			}
		}
		if (o != null && o.has("buy_bin")) {
			int bx = gx + o.get("buy_bin").getAsInt() * gw / (Season.BINS - 1), sx = gx + o.get("sell_bin").getAsInt() * gw / (Season.BINS - 1);
			p.fill(bx - 1, gy, bx + 2, gy + gh, 0x8855FF55);
			p.text("buy", bx - w("buy") / 2, gy + gh - 9, C_GREEN);
			p.fill(sx - 1, gy, sx + 2, gy + gh, 0x88FF5555);
			p.text("sell", sx - w("sell") / 2, gy + gh - 9, C_RED);
		}
		int nx = gx + Season.bin(now) * gw / (Season.BINS - 1);
		p.fill(nx, gy - 2, nx + 1, gy + gh + 2, C_YELLOW);
		p.text("now", nx - w("now") / 2, gy - 10 + 1, C_YELLOW);
		int zy = gy + gh - (int) ((double) -lo / (hi - lo) * gh);          // the year's median
		p.fill(gx, zy, gx + gw, zy + 1, 0x60FFFFFF);
		p.text("0%", gx - 3 - w("0%"), zy - 4, MUTED);
		for (int k = 0; k <= 4; k++) {
			long v = lo + (hi - lo) * k / 4;
			int yy = gy + gh - (int) ((double) (v - lo) / (hi - lo) * gh);
			if (Math.abs(yy - zy) < 9) continue;
			p.fill(gx, yy, gx + gw, yy + 1, 0x18FFFFFF);
			String t = String.format(Locale.ROOT, "%+.0f%%", v / 100.0);
			p.text(t, gx - 3 - w(t), yy - 4, MUTED);
		}
		if (years.isEmpty() && det == null) p.text("Loading every year's prices…", gx + 6, gy + gh / 2, MUTED);
		int i = 0;
		for (List<long[]> l : years) FcfPanel.line(p, l, 0, Season.BINS - 1, lo, hi, gx, gy, gw, gh, YEAR_COLORS[i++ % YEAR_COLORS.length]);
		FcfPanel.line(p, typical, 0, Season.BINS - 1, lo, hi, gx, gy, gw, gh, C_WHITE);
		String foot = years.size() + " SkyBlock years" + (o != null && o.has("snr") ? String.format(Locale.ROOT, " · pattern vs noise %.1f×", d(o, "snr")) : "")
				+ (o != null && o.has("spread") ? String.format(Locale.ROOT, " · typical spread %.1f%%", d(o, "spread") * 100) : "")
				+ (o != null && o.has("ok") && !o.get("ok").getAsBoolean() ? " · not a reliable pattern" : "");
		p.text(FcfPanel.fit(foot, w), x, y + h - 10, MUTED);
	}

	static String pretty(String k) {
		StringBuilder sb = new StringBuilder();
		for (String part : k.toLowerCase(Locale.ROOT).split("_")) {
			if (part.isEmpty()) continue;
			if (sb.length() > 0) sb.append(' ');
			sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
		}
		return sb.toString();
	}

	/** 7-day hourly sell + buy price of one bazaar product (published history), plus the live price. */
	private static void bazaarChart(Highlight.Painter p, int x, int y, int w, int h, String key) {
		if (h < 40) return;
		DataClient.Doc doc = data.doc(key);
		p.text(pretty(key) + ": price, last 7 days", x, y, INK);
		p.fill(x + 150, y + 3, x + 166, y + 6, 0xFF2EA44F);
		p.text("Sell", x + 170, y, INK);
		p.fill(x + 196, y + 3, x + 212, y + 6, 0xFF1E74D6);
		p.text("Buy", x + 216, y, INK);
		List<long[]> sell = new ArrayList<>(), buy = new ArrayList<>();
		JsonObject j = doc == null ? null : doc.json();
		Double start = HudFormatter.num(j, "start"), step = HudFormatter.num(j, "step");
		JsonObject series = HudFormatter.obj(j, "series");
		if (start != null && step != null && series != null) {      // hourly history from the data site
			sell = pts(series, "sell", start, step);
			buy = pts(series, "buy", start, step);
		}
		JsonObject hist = HudFormatter.obj(data.bazaarHistory(), "items");
		if (hist != null && hist.has(key) && hist.get(key).isJsonArray()) {   // 15-min points from the GitHub job
			for (JsonElement e : hist.getAsJsonArray(key)) {
				JsonArray r = e.getAsJsonArray();
				long ts = r.get(0).getAsLong();
				buy.add(new long[]{ts, Math.round(r.get(1).getAsDouble())});
				sell.add(new long[]{ts, Math.round(r.get(2).getAsDouble())});
			}
			buy.sort((u, v) -> Long.compare(u[0], v[0]));
			sell.sort((u, v) -> Long.compare(u[0], v[0]));
		}
		DataClient.Live live = data.live(key);
		long now = System.currentTimeMillis();
		if (live != null) {
			sell.add(new long[]{now, Math.round(live.sell())});
			buy.add(new long[]{now, Math.round(live.buy())});
		}
		long lo = Long.MAX_VALUE, hi = Long.MIN_VALUE;
		for (List<long[]> l : List.of(sell, buy)) for (long[] q : l) { lo = Math.min(lo, q[1]); hi = Math.max(hi, q[1]); }
		if (lo == Long.MAX_VALUE) { p.text("No prices yet.", x, y + 14, MUTED); return; }
		long pad = Math.max(1, (hi - lo) / 10);
		lo = Math.max(0, lo - pad);
		hi += pad;
		long from = now - 7 * 86_400_000L;
		int gx = x + 36, gy = y + 14, gw = w - 40, gh = h - 28;
		for (int k = 0; k <= 3; k++) {
			long v = lo + (hi - lo) * k / 3;
			int yy = gy + gh - (int) ((double) (v - lo) / (hi - lo) * gh);
			p.fill(gx, yy, gx + gw, yy + 1, LINE);
			String t = fmt((double) v);
			p.text(t, gx - 3 - w(t), yy - 4, MUTED);
		}
		p.text("7 days ago", gx, gy + gh + 3, MUTED);
		p.text("now", gx + gw - w("now"), gy + gh + 3, MUTED);
		FcfPanel.line(p, buy, from, now, lo, hi, gx, gy, gw, gh, 0xFF1E74D6);
		FcfPanel.line(p, sell, from, now, lo, hi, gx, gy, gw, gh, 0xFF2EA44F);
	}

	private static List<long[]> pts(JsonObject series, String k, double start, double step) {
		List<long[]> out = new ArrayList<>();
		if (!series.has(k) || !series.get(k).isJsonArray()) return out;
		JsonArray a = series.getAsJsonArray(k);
		for (int i = 0; i < a.size(); i++) {
			JsonElement e = a.get(i);
			if (e == null || e.isJsonNull()) continue;
			out.add(new long[]{(long) (start + i * step), Math.round(e.getAsDouble())});
		}
		return out;
	}
}

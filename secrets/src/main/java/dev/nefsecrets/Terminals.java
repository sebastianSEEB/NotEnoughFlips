/*
 * NEF Secrets - GPL-3.0, see LICENSE.
 * Floor 7 terminals. The terminal titles and what each one wants follow Skyblocker's terminal solvers (LGPL-3.0,
 * https://github.com/SkyblockerMod/Skyblocker); the code here is written for NEF. It only colours slots: you do every
 * click, and no click is ever blocked or sent for you.
 */
package dev.nefsecrets;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Colours the slots to click in a Floor 7 terminal. */
final class Terminals {
	private Terminals() {}

	/** One container slot, reduced to what the solvers need. */
	record Item(int slot, String id, String name, int count, boolean foil) {}

	/** What to draw on a slot: a colour and an optional short label. */
	record Mark(int slot, int colour, String label) {}

	private static final Pattern COLOUR = Pattern.compile("^Select all the ([A-Z ]+) items!$");
	private static final Pattern STARTS = Pattern.compile("^What starts with: '([A-Z])'\\?$");
	static final String[] RUBIX = {"red", "orange", "yellow", "green", "blue"};

	/** Pure: the marks for a terminal with this title, or null if it isn't a terminal NEF knows. */
	static List<Mark> solve(String title, List<Item> items) {
		String t = title.trim();
		if (t.equals("Correct all the panes!")) return panes(items);
		if (t.equals("Click in order!")) return order(items);
		if (t.equals("Change all to same color!")) return rubix(items);
		Matcher m = COLOUR.matcher(t);
		if (m.matches()) return colour(items, m.group(1));
		m = STARTS.matcher(t);
		if (m.matches()) return startsWith(items, m.group(1));
		return null;
	}

	private static String plain(String id) {
		return id.substring(id.indexOf(':') + 1);
	}

	/** Correct all the panes: every red pane needs a click. */
	static List<Mark> panes(List<Item> items) {
		List<Mark> out = new ArrayList<>();
		for (Item i : items) if (plain(i.id).equals("red_stained_glass_pane")) out.add(new Mark(i.slot, 0xA055FF55, null));
		return out;
	}

	/** Click in order: the red panes, lowest number first; the next one bright, the two after it fainter. */
	static List<Mark> order(List<Item> items) {
		List<Item> red = new ArrayList<>();
		for (Item i : items) if (plain(i.id).equals("red_stained_glass_pane")) red.add(i);
		red.sort(Comparator.comparingInt(Item::count));
		int[] colours = {0xC055FF55, 0x9055FFFF, 0x605555FF};
		List<Mark> out = new ArrayList<>();
		for (int k = 0; k < Math.min(3, red.size()); k++)
			out.add(new Mark(red.get(k).slot, colours[k], String.valueOf(k + 1)));
		return out;
	}

	/** The dye colour of an item ("light_blue"), or null if it has none. */
	static String colourOf(String id) {
		String p = plain(id);
		switch (p) {
			case "bone_meal" -> {
				return "white";
			}
			case "lapis_lazuli" -> {
				return "blue";
			}
			case "cocoa_beans" -> {
				return "brown";
			}
			case "ink_sac" -> {
				return "black";
			}
			default -> {}
		}
		for (String suffix : new String[]{"_stained_glass", "_wool", "_dye", "_terracotta", "_concrete", "_carpet"})
			if (p.endsWith(suffix)) return p.substring(0, p.length() - suffix.length());
		return null;
	}

	/** Select all the X items: matching colour, not clicked yet (clicked ones shine). */
	static List<Mark> colour(List<Item> items, String name) {
		String want = name.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
		if (want.equals("silver")) want = "light_gray";
		List<Mark> out = new ArrayList<>();
		for (Item i : items)
			if (!i.foil && want.equals(colourOf(i.id))) out.add(new Mark(i.slot, 0xA055FF55, null));
		return out;
	}

	/** What starts with: 'X'? Items whose name starts with the letter, not clicked yet. */
	static List<Mark> startsWith(List<Item> items, String letter) {
		List<Mark> out = new ArrayList<>();
		for (Item i : items) {
			if (i.foil || plain(i.id).endsWith("stained_glass_pane")) continue;
			if (i.name.trim().toUpperCase(Locale.ROOT).startsWith(letter)) out.add(new Mark(i.slot, 0xA055FF55, null));
		}
		return out;
	}

	/**
	 * Change all to same color: each left click moves a pane one step along red → orange → yellow → green → blue (and
	 * round), a right click one step back. Picks the colour that takes the fewest clicks in total and labels each pane
	 * with its clicks: "2" = left-click twice, "R1" = right-click once.
	 */
	static List<Mark> rubix(List<Item> items) {
		Map<Integer, Integer> colours = new LinkedHashMap<>();
		for (Item i : items) {
			String p = plain(i.id);
			for (int c = 0; c < RUBIX.length; c++)
				if (p.equals(RUBIX[c] + "_stained_glass_pane")) colours.put(i.slot, c);
		}
		if (colours.isEmpty()) return List.of();
		int best = 0, bestCost = Integer.MAX_VALUE;
		for (int target = 0; target < RUBIX.length; target++) {
			int cost = 0;
			for (int c : colours.values()) cost += Math.min(Math.floorMod(target - c, 5), Math.floorMod(c - target, 5));
			if (cost < bestCost) {
				bestCost = cost;
				best = target;
			}
		}
		List<Mark> out = new ArrayList<>();
		for (Map.Entry<Integer, Integer> e : colours.entrySet()) {
			int fwd = Math.floorMod(best - e.getValue(), 5), back = Math.floorMod(e.getValue() - best, 5);
			if (fwd == 0) continue;
			out.add(fwd <= back ? new Mark(e.getKey(), 0x9055FF55, String.valueOf(fwd)) : new Mark(e.getKey(), 0x9055FFFF, "R" + back));
		}
		return out;
	}

	/** Draws the marks over the open terminal (called while a container screen renders). */
	static void paint(Screen s, Paint p) {
		if (!Puzzles.enabled || !(s instanceof AbstractContainerScreen<?> acs) || acs.getMenu() == null) return;
		String title = s.getTitle().getString().replaceAll("§.", "");
		List<Slot> slots = acs.getMenu().slots;
		int n = Math.max(0, slots.size() - 36);
		List<Item> items = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			ItemStack st = slots.get(i).getItem();
			if (st == null || st.isEmpty()) continue;
			items.add(new Item(i, String.valueOf(st.getItem()), st.getHoverName().getString().replaceAll("§.", ""), st.getCount(),
					st.hasFoil()));
		}
		List<Mark> marks = solve(title, items);
		if (marks == null) return;
		int[] box = GuiPos.box(acs);
		Minecraft mc = Minecraft.getInstance();
		for (Mark m : marks) {
			Slot sl = slots.get(m.slot);
			int x = box[0] + sl.x, y = box[1] + sl.y;
			p.fill(x, y, x + 16, y + 16, m.colour);
			if (m.label != null) {
				int lw = mc.font.width(m.label);
				p.text(m.label, x + 16 - lw, y + 8, 0xFFFFFFFF);
			}
		}
	}
}

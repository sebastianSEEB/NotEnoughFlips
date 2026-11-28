package dev.notenoughflips;

import java.util.List;
import java.util.Locale;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

/**
 * What NEF knows first-hand about your recipes, on top of the unlock requirements in the item data (which miss
 * recipes unlocked by NPCs, quests and newer islands). Learned two ways and kept in the config:
 * <ul>
 * <li>browsing SkyBlock's Recipe Book: recipes it lets you view are yours, ones it shows as locked aren't;</li>
 * <li>your own word: "✖ I don't have this recipe" on a craft (and "↺ I do have it" to undo).</li>
 * </ul>
 */
final class RecipeBook {
	private RecipeBook() {}

	private static NefConfig cfg;

	static void init(NefConfig config) {
		cfg = config;
	}

	/** true / false when known for this item, null when it isn't. */
	static Boolean known(String item) {
		if (cfg == null || item == null || cfg.recipeKnown == null) return null;
		return cfg.recipeKnown.get(item);
	}

	static void set(String item, boolean have) {
		if (cfg == null || item == null) return;
		Boolean was = cfg.recipeKnown.put(item, have);
		if (was == null || was != have) {
			Unlocks.bump();
			cfg.save();
		}
	}

	/** "yes" / "no" / "maybe" for crafting an item: what you've told it or the Recipe Book showed beats the data. */
	static String status(String item, String requires) {
		Boolean k = known(item);
		if (k != null) return k ? "yes" : "no";
		return Unlocks.status(requires);
	}

	/** Pure: what a Recipe Book entry says about a recipe from its lore: true = viewable, false = locked, null = can't tell. */
	static Boolean fromLore(List<String> lore) {
		boolean view = false, locked = false;
		for (String raw : lore) {
			String l = raw.replaceAll("§.", "").toLowerCase(Locale.ROOT);
			if (l.contains("click to view")) view = true;
			if (l.contains("recipe locked") || l.contains("not unlocked") || l.contains("haven't unlocked") || l.contains("locked recipe")) locked = true;
		}
		if (locked) return false;
		return view ? true : null;
	}

	private static Screen seen;
	private static int seenHash;

	/** While a Recipe Book page is open: note what it shows (only when the page changes). */
	static void scan(Screen s) {
		if (cfg == null || !(s instanceof AbstractContainerScreen<?> acs) || acs.getMenu() == null) return;
		String title = s.getTitle().getString().replaceAll("§.", "");
		if (!title.contains("Recipe")) return;
		List<Slot> slots = acs.getMenu().slots;
		int n = Math.max(0, slots.size() - 36), h = title.hashCode();
		for (int i = 0; i < n; i++) {
			ItemStack st = slots.get(i).getItem();
			if (st != null && !st.isEmpty()) h = h * 31 + st.getHoverName().getString().hashCode();
		}
		if (s == seen && h == seenHash) return;
		seen = s;
		seenHash = h;
		DataClient data = NefClient.data();
		var names = data == null ? null : data.itemNames();
		for (int i = 0; i < n; i++) {
			ItemStack st = slots.get(i).getItem();
			if (st == null || st.isEmpty()) continue;
			ItemLore lore = st.get(DataComponents.LORE);
			if (lore == null) continue;
			List<String> lines = new java.util.ArrayList<>();
			for (Component c : lore.lines()) lines.add(c.getString());
			Boolean have = fromLore(lines);
			if (have == null) continue;
			String id = ItemKeys.keyFor(st);
			if (id == null && names != null) id = names.get(st.getHoverName().getString().replaceAll("§.", "").trim().toLowerCase(Locale.ROOT));
			if (id != null) set(id, have);
		}
	}
}

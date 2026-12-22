/*
 * NEF Secrets - GPL-3.0, see LICENSE.
 */
package dev.nefsecrets;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.decoration.ArmorStand;

/** Marks the Wither Key and Blood Key in a dungeon. Only draws; nothing is picked up for you. */
final class Highlights {
	private Highlights() {}

	static boolean enabled = true;
	static final int KEY = 0xFF55FFFF;

	private static volatile List<ArmorStand> keys = List.of();

	/** Pure: is this name tag a dungeon key? */
	static boolean isKey(String name) {
		if (name == null) return false;
		String s = name.replaceAll("§.", "").trim();
		return s.equals("Wither Key") || s.equals("Blood Key");
	}

	/** Twice a second in a dungeon: the keys within 32 blocks. */
	static void tick(Minecraft mc) {
		if (!enabled || !Scan.inDungeon || mc.level == null || mc.player == null) {
			if (!keys.isEmpty()) keys = List.of();
			return;
		}
		List<ArmorStand> out = new ArrayList<>();
		for (ArmorStand a : mc.level.getEntitiesOfClass(ArmorStand.class, mc.player.getBoundingBox().inflate(32)))
			if (isKey(a.getName().getString())) out.add(a);
		keys = out;
	}

	static void paint(View v) {
		if (!enabled) return;
		for (ArmorStand a : keys)
			if (!a.isRemoved()) v.dot(a.getX(), a.getY() + 1.6, a.getZ(), KEY, a.getName().getString().replaceAll("§.", ""));
	}
}

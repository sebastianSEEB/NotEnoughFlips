/*
 * NEF Secrets - GPL-3.0, see LICENSE.
 * Livid (Floor 5 and Master Mode 5). Which wool block tells the colour, how long to wait after the blindness, and which
 * Livid goes with which colour follow Skyblocker's LividColor (LGPL-3.0, https://github.com/SkyblockerMod/Skyblocker);
 * the code here is written for NEF.
 */
package dev.nefsecrets;

import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;

/** Marks the real Livid among the copies. */
final class Livid {
	private Livid() {}

	/** The wool colour at the arena's marker block → the real Livid's name. */
	static final Map<String, String> BY_WOOL = Map.of(
			"red_wool", "Hockey Livid", "yellow_wool", "Arcade Livid", "lime_wool", "Smile Livid",
			"green_wool", "Frog Livid", "blue_wool", "Scream Livid", "magenta_wool", "Crossed Livid",
			"purple_wool", "Purple Livid", "gray_wool", "Doctor Livid", "white_wool", "Vendetta Livid");
	private static final int[] MARKER = {5, 110, 42};

	private static long blindAt;
	private static String real;
	private static String floor = "";
	private static int ticks;

	static void reset() {
		blindAt = 0;
		real = null;
	}

	static void tick(Minecraft mc) {
		if (++ticks % 20 == 0) floor = Progress.readFloor(mc);
		if (!floor.equals("F5") && !floor.equals("M5")) {
			if (real != null || blindAt != 0) reset();
			return;
		}
		if (mc.player == null || mc.level == null) return;
		if (blindAt == 0 && mc.player.hasEffect(MobEffects.BLINDNESS)) blindAt = System.currentTimeMillis();
		if (blindAt == 0 || System.currentTimeMillis() - blindAt < 2000) return;   // the first colour can be a decoy
		String name = BY_WOOL.get(Puzzles.block(mc, MARKER));
		if (name != null) real = name;
	}

	static String status() {
		return real == null ? null : "Livid: hit " + real;
	}

	static void paint(View v) {
		if (real == null) return;
		for (Player pl : v.mc().level.players())
			if (pl.getName().getString().equals(real)) {
				v.dot(pl.getX(), pl.getY() + 2.4, pl.getZ(), View.GREEN, "Real");
				return;
			}
	}
}

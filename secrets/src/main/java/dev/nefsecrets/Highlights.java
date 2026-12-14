/*
 * NEF Secrets - GPL-3.0, see LICENSE.
 * Dungeon highlights. Finding a starred mob through the ✯ on its name tag, and which mobs are worth marking (starred
 * mobs, secret bats, keys), follow Skyblocker's starred mob glow (LGPL-3.0, https://github.com/SkyblockerMod/Skyblocker);
 * the code here is written for NEF.
 */
package dev.nefsecrets;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;

/** Outlines starred mobs, secret bats and keys in a dungeon. Only draws: nothing is attacked or clicked for you. */
final class Highlights {
	private Highlights() {}

	static boolean enabled = true;
	static final int STARRED = 0xFFFFAA00, BAT = 0xFFFF55FF, KEY = 0xFF55FFFF;

	record Target(Entity e, int color, String label) {}

	private static volatile List<Target> targets = List.of();

	/** Pure: what a name tag marks — "starred", "key" or null. */
	static String kind(String name) {
		if (name == null) return null;
		String s = name.replaceAll("§.", "");
		if (s.contains("✯")) return "starred";
		if (s.equals("Wither Key") || s.equals("Blood Key")) return "key";
		return null;
	}

	/** Pure: of the mobs under a name tag (their feet y), the one it belongs to — the highest one, -1 if none. */
	static int owner(double[] feetY) {
		int best = -1;
		for (int i = 0; i < feetY.length; i++) if (best < 0 || feetY[i] > feetY[best]) best = i;
		return best;
	}

	/** A few times a second in a dungeon. */
	static void tick(Minecraft mc) {
		if (!enabled || !Scan.inDungeon || mc.level == null || mc.player == null) {
			if (!targets.isEmpty()) targets = List.of();
			return;
		}
		List<Target> out = new ArrayList<>();
		AABB near = mc.player.getBoundingBox().inflate(48);
		for (ArmorStand a : mc.level.getEntitiesOfClass(ArmorStand.class, near)) {
			String k = kind(a.getName().getString());
			if (k == null) continue;
			if (k.equals("key")) {
				out.add(new Target(a, KEY, a.getName().getString().replaceAll("§.", "")));
				continue;
			}
			AABB under = new AABB(a.getX() - 0.8, a.getY() - 3.5, a.getZ() - 0.8, a.getX() + 0.8, a.getY() + 0.2, a.getZ() + 0.8);
			List<LivingEntity> mobs = new ArrayList<>();
			for (LivingEntity m : mc.level.getEntitiesOfClass(LivingEntity.class, under))
				if (!(m instanceof ArmorStand) && m != mc.player && m.isAlive()) mobs.add(m);
			double[] ys = new double[mobs.size()];
			for (int i = 0; i < ys.length; i++) ys[i] = mobs.get(i).getY();
			int o = owner(ys);
			if (o >= 0) out.add(new Target(mobs.get(o), STARRED, null));
		}
		for (LivingEntity m : mc.level.getEntitiesOfClass(LivingEntity.class, near))
			if (m.getType().getDescriptionId().endsWith(".bat") && m.isAlive()) out.add(new Target(m, BAT, "Bat"));
		targets = out;
	}

	static void paint(View v) {
		if (!enabled) return;
		for (Target t : targets) {
			Entity e = t.e();
			if (e.isRemoved()) continue;
			AABB b = e.getBoundingBox();
			if (t.color() == KEY) {
				v.dot(e.getX(), e.getY() + 1.6, e.getZ(), KEY, t.label());
				continue;
			}
			v.box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, t.color());
			if (t.label() != null) v.label(e.getX(), b.maxY + 0.4, e.getZ(), t.label(), t.color());
		}
	}
}

/* NEF Secrets - GPL-3.0, see LICENSE. */
package dev.nefsecrets;

import net.minecraft.client.Minecraft;

/** One frame's camera, for drawing markers and lines at world positions on the HUD. */
record View(Paint p, Minecraft mc, double[] cam, double yaw, double pitch, double fov, int w, int h) {
	static final int GREEN = 0xFF55FF55, YELLOW = 0xFFFFFF55, RED = 0xFFFF5555, AQUA = 0xFF55FFFF, ORANGE = 0xFFFFAA00,
			PINK = 0xFFFF55FF, WHITE = 0xFFFFFFFF, GREY = 0xFF888888;

	private double[] at(double x, double y, double z) {
		return Waypoints.project(cam, yaw, pitch, fov, w, h, x, y, z);
	}

	private boolean onScreen(double[] sp) {
		return sp[2] > 0.05 && sp[0] >= 0 && sp[0] <= w && sp[1] >= 0 && sp[1] <= h;
	}

	/** A square marker with an optional label under it. */
	void dot(double x, double y, double z, int col, String label) {
		double[] sp = at(x, y, z);
		if (!onScreen(sp)) return;
		int sx = (int) sp[0], sy = (int) sp[1];
		p.fill(sx - 5, sy - 5, sx + 5, sy + 5, 0xC0000000);
		p.fill(sx - 4, sy - 4, sx + 4, sy + 4, col);
		if (label != null) text(sx, sy + 8, label, col);
	}

	/** Just a label at a world position. */
	void label(double x, double y, double z, String label, int col) {
		double[] sp = at(x, y, z);
		if (onScreen(sp)) text((int) sp[0], (int) sp[1], label, col);
	}

	private void text(int cx, int y, String label, int col) {
		int lw = mc.font.width(label);
		p.fill(cx - lw / 2 - 2, y - 1, cx + lw / 2 + 2, y + 9, 0xC0000000);
		p.text(label, cx - lw / 2, y, col);
	}

	/**
	 * A dotted line between two world points. A straight line stays straight on screen, so when both ends are in front
	 * of the camera only the ends are projected and the dots are spaced in screen pixels; otherwise it falls back to
	 * projecting a few points along it and skips the ones behind you.
	 */
	void line(double[] a, double[] b, int col) {
		double[] sa = at(a[0], a[1], a[2]), sb = at(b[0], b[1], b[2]);
		if (sa[2] > 0.05 && sb[2] > 0.05) {
			if (Math.max(sa[0], sb[0]) < 0 || Math.min(sa[0], sb[0]) > w || Math.max(sa[1], sb[1]) < 0 || Math.min(sa[1], sb[1]) > h) return;
			int steps = (int) Math.min(80, Math.max(1, Math.hypot(sb[0] - sa[0], sb[1] - sa[1]) / 4));
			for (int i = 0; i <= steps; i++) {
				double t = (double) i / steps;
				int sx = (int) (sa[0] + (sb[0] - sa[0]) * t), sy = (int) (sa[1] + (sb[1] - sa[1]) * t);
				if (sx >= 0 && sx <= w && sy >= 0 && sy <= h) p.fill(sx - 1, sy - 1, sx + 2, sy + 2, col);
			}
			return;
		}
		double d = Math.sqrt(sq(b[0] - a[0]) + sq(b[1] - a[1]) + sq(b[2] - a[2]));
		int steps = Math.max(2, Math.min(40, (int) d));
		for (int i = 0; i <= steps; i++) {
			double t = (double) i / steps;
			double[] sp = at(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t);
			if (!onScreen(sp)) continue;
			int sx = (int) sp[0], sy = (int) sp[1];
			p.fill(sx - 1, sy - 1, sx + 2, sy + 2, col);
		}
	}

	/** Outline of one block (its 12 edges), with a label above it. */
	void block(int x, int y, int z, int col, String label) {
		double[][] c = new double[8][];
		for (int i = 0; i < 8; i++) c[i] = new double[]{x + (i & 1), y + ((i >> 1) & 1), z + ((i >> 2) & 1)};
		for (int i = 0; i < 8; i++)
			for (int bit = 1; bit < 8; bit <<= 1) {
				int j = i | bit;
				if (j != i) line(c[i], c[j], col);
			}
		if (label != null) label(x + 0.5, y + 1.4, z + 0.5, label, col);
	}

	private static double sq(double v) {
		return v * v;
	}
}

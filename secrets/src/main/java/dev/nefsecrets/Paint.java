/* NEF Secrets - GPL-3.0, see LICENSE. */
package dev.nefsecrets;

/** Draws rectangles and text on the HUD (each game version wires it to its own drawing calls). */
interface Paint {
	void fill(int x1, int y1, int x2, int y2, int argb);

	void text(String text, int x, int y, int argb);
}

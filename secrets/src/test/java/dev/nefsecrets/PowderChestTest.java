package dev.nefsecrets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PowderChestTest {
	@Test
	void particleOnTheChestFace() {
		assertTrue(PowderChest.nearBlock(10.5, 64.5, 21.1, 10, 64, 20), "just outside the south face");
		assertFalse(PowderChest.nearBlock(12.5, 64.5, 20.5, 10, 64, 20));
	}

	@Test
	void aimAngle() {
		double[] eye = {0, 0, 0};
		assertEquals(0, PowderChest.aimOff(eye, 0f, 0f, 0, 0, 5), 0.01, "yaw 0 looks south (+z)");
		assertEquals(90, PowderChest.aimOff(eye, 0f, 0f, 5, 0, 0), 0.01);
		assertEquals(0, PowderChest.aimOff(eye, 90f, 0f, -5, 0, 0), 0.01, "yaw 90 looks west (-x)");
		assertEquals(0, PowderChest.aimOff(eye, 0f, -90f, 0, 5, 0), 0.01, "pitch -90 looks up");
	}
}

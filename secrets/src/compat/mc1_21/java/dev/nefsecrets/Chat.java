/* NEF Secrets - GPL-3.0, see LICENSE. */
package dev.nefsecrets;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** A chat line only you see (the call differs between game versions). */
final class Chat {
	private Chat() {}

	static void say(Component c) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) mc.player.displayClientMessage(c, false);
	}
}

/*
 * NEF Secrets - dungeon secret waypoints for Hypixel SkyBlock.
 * Copyright (C) 2026 sebastianSEEB. Room data and detection from Dungeon Rooms Mod, Copyright 2021 Quantizr(_risk).
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public
 * License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later
 * version. This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY. See LICENSE.
 */
package dev.nefsecrets;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Secret waypoints in Catacombs rooms: works out which room you're in from the blocks you can see and the dungeon
 * map, then marks its secrets (chests, items, bats, levers, stonks, superbooms…) with their order and distance.
 * Information only: it never clicks, moves or opens anything for you.
 */
public final class NefSecrets implements ClientModInitializer {
	private static volatile Screen current;
	private static int ticks;

	static boolean screenOpen() {
		Screen s = current;
		return s != null && !(s instanceof ChatScreen);
	}

	@Override
	public void onInitializeClient() {
		Thread t = new Thread(Rooms::load, "nef-secrets-load");
		t.setDaemon(true);
		t.start();
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			current = screen;
			ScreenEvents.remove(screen).register(s -> {
				if (current == s) current = null;
			});
			if (screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>)
				RenderHook.register(screen, (s, paint) -> {
					try {
						Terminals.paint(s, paint);                              // Floor 7 terminals: colours slots only
					} catch (RuntimeException e) {
						System.err.println("[NEF Secrets] terminal: " + e);
					}
				});
		});
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			try {
				Waypoints.tick(mc);
				Puzzles.tick(mc);
				Devices.tick(mc);
				Livid.tick(mc);
				if (ticks % 10 == 0) Highlights.tick(mc);
				if (ticks % 20 == 0) {
					MetalDetector.tick(mc);
					CrystalMap.tick(mc);
					Nucleus.tick(mc);
					PowderChest.tick(mc);
				}
				if (++ticks % 10 == 0) {
					Scan.tick(mc);
					Waypoints.observe(mc);                                     // what teammates already got
				}
				if (ticks % 20 == 0) {
					if (!Scan.inDungeon) Progress.reset();
					else Progress.tick(mc);
					Score.tick(mc);
				}
			} catch (RuntimeException e) {
				System.err.println("[NEF Secrets] " + e);
			}
		});
		net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			try {
				WaterBoard.onUse(hit.getBlockPos());                         // only notes which lever you used
				Devices.onUse(hit.getBlockPos());                            // and which Simon Says button
			} catch (RuntimeException e) {
				System.err.println("[NEF Secrets] " + e);
			}
			return net.minecraft.world.InteractionResult.PASS;
		});
		net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.GAME.register((msg, overlay) -> {
			if (overlay) {
				MetalDetector.onActionBar(msg.getString());
				return;
			}
			MetalDetector.onChat(msg.getString());
			Puzzles.onChat(msg);
			try {
				Score.onChat(msg.getString());
			} catch (RuntimeException e) {
				System.err.println("[NEF Secrets] score: " + e);
			}
		});
		HudHook.register("waypoints", (p, size) -> {
			try {
				Waypoints.paint(p, size[0], size[1]);
			} catch (RuntimeException e) {
				System.err.println("[NEF Secrets] draw: " + e);
			}
		});
		HudHook.register("devices", (p, size) -> {
			try {
				Devices.paint(p, size[0], size[1]);
			} catch (RuntimeException e) {
				System.err.println("[NEF Secrets] devices: " + e);
			}
		});
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
				LiteralArgumentBuilder.<FabricClientCommandSource>literal("nefsecrets")
						.executes(ctx -> {
							ctx.getSource().sendFeedback(Component.literal("[NEF Secrets] " + (Waypoints.enabled ? "on" : "off")
									+ " · " + (Scan.status.isEmpty() ? "not in a dungeon room" : Scan.status)
									+ (Scan.room != null ? " (" + Scan.category + ", " + Scan.dir + ")" : "")
									+ " · blocks seen " + Scan.blocksSeen + ", used " + Scan.blocksUsed
									+ (Progress.percent >= 0 ? " · secrets " + Progress.summary() + " (" + Progress.floor + ")" : "")));
							return 1;
						})
						.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("on").executes(ctx -> {
							Waypoints.enabled = true;
							ctx.getSource().sendFeedback(Component.literal("[NEF Secrets] Waypoints on."));
							return 1;
						}))
						.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("off").executes(ctx -> {
							Waypoints.enabled = false;
							ctx.getSource().sendFeedback(Component.literal("[NEF Secrets] Waypoints off."));
							return 1;
						}))
						.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("all").executes(ctx -> {
							Waypoints.showAll = !Waypoints.showAll;
							ctx.getSource().sendFeedback(Component.literal("[NEF Secrets] " + (Waypoints.showAll
									? "Showing every secret in the room." : "Showing only where to go next.")));
							return 1;
						}))
						.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("chmap").executes(ctx -> {
							CrystalMap.enabled = !CrystalMap.enabled;
							ctx.getSource().sendFeedback(Component.literal("[NEF Secrets] Crystal Hollows map "
									+ (CrystalMap.enabled ? "on." : "off.")));
							return 1;
						})
								.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("tl").executes(ctx -> {
									CrystalMap.corner = "tl";
									CrystalMap.enabled = true;
									ctx.getSource().sendFeedback(Component.literal("[NEF Secrets] Crystal Hollows map moved to the top-left corner."));
									return 1;
								}))
								.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("tr").executes(ctx -> {
									CrystalMap.corner = "tr";
									CrystalMap.enabled = true;
									ctx.getSource().sendFeedback(Component.literal("[NEF Secrets] Crystal Hollows map moved to the top-right corner."));
									return 1;
								}))
								.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("bl").executes(ctx -> {
									CrystalMap.corner = "bl";
									CrystalMap.enabled = true;
									ctx.getSource().sendFeedback(Component.literal("[NEF Secrets] Crystal Hollows map moved to the bottom-left corner."));
									return 1;
								}))
								.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("br").executes(ctx -> {
									CrystalMap.corner = "br";
									CrystalMap.enabled = true;
									ctx.getSource().sendFeedback(Component.literal("[NEF Secrets] Crystal Hollows map moved to the bottom-right corner."));
									return 1;
								})))
						.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("nucleus").executes(ctx -> {
							Nucleus.enabled = !Nucleus.enabled;
							ctx.getSource().sendFeedback(Component.literal("[NEF Secrets] Nucleus run checklist "
									+ (Nucleus.enabled ? "on." : "off.")));
							return 1;
						}))
						.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("chests").executes(ctx -> {
							PowderChest.enabled = !PowderChest.enabled;
							ctx.getSource().sendFeedback(Component.literal("[NEF Secrets] Powder chest lock marker "
									+ (PowderChest.enabled ? "on." : "off.")));
							return 1;
						}))
						.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("divan").executes(ctx -> {
							MetalDetector.enabled = !MetalDetector.enabled;
							ctx.getSource().sendFeedback(Component.literal("[NEF Secrets] Mines of Divan treasure finder "
									+ (MetalDetector.enabled ? "on." : "off.")));
							return 1;
						}))
						.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("highlights").executes(ctx -> {
							Highlights.enabled = !Highlights.enabled;
							ctx.getSource().sendFeedback(Component.literal("[NEF Secrets] Wither/Blood Key marker "
									+ (Highlights.enabled ? "on." : "off.")));
							return 1;
						}))
						.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("puzzles").executes(ctx -> {
							Puzzles.enabled = !Puzzles.enabled;
							ctx.getSource().sendFeedback(Component.literal("[NEF Secrets] Puzzle helpers " + (Puzzles.enabled ? "on." : "off.")));
							return 1;
						}))
						.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("rescan").executes(ctx -> {
							Scan.reset();
							ctx.getSource().sendFeedback(Component.literal("[NEF Secrets] Working out this room again."));
							return 1;
						}))
						.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("reset").executes(ctx -> {
							Waypoints.resetFound();
							ctx.getSource().sendFeedback(Component.literal("[NEF Secrets] All secrets shown again."));
							return 1;
						}))));
	}
}

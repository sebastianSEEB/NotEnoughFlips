# NEF Secrets

Dungeon secret waypoints for Hypixel SkyBlock's Catacombs, as a small add-on next to
[Not Enough Flips](../README.md). It works out which room you're in from the dungeon map and the blocks you can
see, then marks that room's secrets on screen in order: chests, items, bats, wither essence, levers, and the
stonks/superbooms/entrances that lead to them. A secret ticks off once you reach it.

It only shows information. It never clicks, moves, mines or opens anything for you.

**Grey area:** Hypixel hasn't officially approved or banned secret waypoints. Many players use them, but that's
why they live in this separate mod: install it only if you're comfortable with that.

## Commands

- `/nefsecrets` - status: which room it thinks you're in, rotation, blocks used
- `/nefsecrets off` / `on` - hide or show the waypoints
- `/nefsecrets rescan` - work out the current room again
- `/nefsecrets reset` - show every secret again

## Credits and license

Room fingerprints, secret locations and the room detection method are from
[Dungeon Rooms Mod](https://github.com/Quantizr/DungeonRoomsMod) by Quantizr, licensed GPL-3.0. This add-on is
therefore GPL-3.0 too (see LICENSE). Not Enough Flips itself stays MIT; the two don't share code at runtime.

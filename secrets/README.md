# NEF Secrets

Dungeon secret waypoints for Hypixel SkyBlock's Catacombs, as a small add-on next to
[Not Enough Flips](../README.md). It works out which room you're in from the dungeon map and the blocks you can
see, then shows one marker: the next step towards the easiest secret left in that room (fewest levers, stonks and
superbooms on the way, then the closest; only real secrets, since those are what the S+ % counts) (a lever, the stonk or superboom
that leads to it, then the chest/item/bat itself). When you're not facing it, the marker sits at the edge of
your screen with an arrow. It reads "Secrets Found" from the tab list and stops once you have enough for S+ on
your floor (F1 30%, F2 40%, F3 50%, F4 60%, F5 70%, F6 85%, F7 and Master floors 100%).

Secrets your teammates get are ticked off for you too, from what your game can see change: an opened chest lid,
a wither essence skull or a ground item that's gone, a flipped lever, a blown superboom wall. (Bats fly off, so
those only tick off when you get them.)

If you're not carrying Superboom or Infinityboom TNT, secrets behind a superboom wall are skipped; the status
line says how many ("+2 need TNT").

It only shows information. It never clicks, moves, mines or opens anything for you.

**Grey area:** Hypixel hasn't officially approved or banned secret waypoints. Many players use them, but that's
why they live in this separate mod: install it only if you're comfortable with that.

## Puzzle rooms

- Teleport Maze: pads you've used, and the pads they sent you to, turn red; once only one pad is left it's
  marked green ("Teleport here").
- Three Weirdos: when the truthful NPC speaks, a chat line says whose chest to open and the chest is marked.
- Higher or Lower: marks which blaze to shoot next (1) and after (2), from their health.

The rules follow Skyblocker's solvers (LGPL-3.0); the code is NEF's own.

## Commands

- `/nefsecrets` - status: which room it thinks you're in, rotation, blocks used
- `/nefsecrets off` / `on` - hide or show the waypoints
- `/nefsecrets all` - toggle between the next step only and every secret in the room
- `/nefsecrets puzzles` - puzzle helpers on/off
- `/nefsecrets rescan` - work out the current room again
- `/nefsecrets reset` - show every secret again

## Credits and license

Room fingerprints, secret locations and the room detection method are from
[Dungeon Rooms Mod](https://github.com/Quantizr/DungeonRoomsMod) by Quantizr, licensed GPL-3.0. This add-on is
therefore GPL-3.0 too (see LICENSE). Not Enough Flips itself stays MIT; the two don't share code at runtime.

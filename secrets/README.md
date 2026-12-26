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

Every Catacombs puzzle room has a helper. They only mark things; you do every click, shot, step and hit.

- Quiz: says which of ⓐ ⓑ ⓒ is right in chat and marks that answer's button.
- Three Weirdos: when the truthful NPC speaks, a chat line says whose chest to open and the chest is marked.
- Higher or Lower: marks which blaze to shoot next (1) and after (2), from their health.
- Creeper Beams: colours the sea lanterns in pairs; hit both lanterns of a colour so the beam passes the creeper.
- Tic Tac Toe: marks the button for your best move (you can't beat the computer, but you'll never lose).
- Teleport Maze: pads you've used, and the pads they sent you to, turn red; once only one pad is left it's
  marked green ("Teleport here").
- Ice Fill: draws the one path over each board that covers every ice tile.
- Ice Path: shows the fewest hits that slide the silverfish out, with the next stop in green.
- Boulder: works out the fewest box pushes to the chest, marks the button for the next push and draws the way.
- Water Board: marks the lever to use next and counts down to each timed flip once the water is on.

Bomb Defuse (Floor 7 only) isn't covered yet: none of the open-source mods NEF learns from has a solver for it,
so there's nothing reliable to base one on.

The rules, room positions and the Water Board timings (watertimes.json) come from Skyblocker's solvers
(LGPL-3.0, used here under the GPL as the LGPL allows); the code is NEF's own.

## Floor 7

In Goldor's section of the Floor 7 (and Master Mode 7) boss:

- Terminals: colours the slots to click. Correct all the panes, Click in order (next three numbered),
  Select all the [colour] items, What starts with, and Change all to same color (each pane says how many
  left-clicks, or "R" and how many right-clicks). Click the button on time isn't covered.
- Simon Says: remembers the lanterns as they flash and marks the next button (1) and the one after (2).
- Lights On: marks the levers that are still off.
- Target Practice: marks the block to shoot.
- Arrow Align: shows on each arrow how many clicks it still needs.

Nothing is clicked for you and no click is blocked. The same `/nefsecrets puzzles` switch turns these off.
The terminal titles, device positions and the Arrow Align layouts come from Skyblocker (LGPL-3.0).

## Dungeonbreaker

Hold a Dungeonbreaker and every stonk spot in the room (a wall you can break through for a shortcut to a secret)
is marked in purple with its distance, and a line says how many are left. Spots you've already gone through drop
off. Superboom walls aren't marked for it: those still need TNT.

## Score and Master Mode

- Score estimate: a box on the right shows the run's score as it goes, in the style of Skyblocker's score HUD: the
  total and grade, then a line each for skill (deaths, puzzles left), exploration (secrets against what the floor
  needs, rooms cleared), speed (run time against the floor's limit) and bonus (crypts, Mimic, Prince). A banner
  shows once when the estimate reaches 270 (S) and once at 300 (S+); nothing is sent to party chat. It reads rooms, secrets, crypts, puzzles and
  deaths from the tab list, sidebar and chat. It's an estimate: Paul's +10 and the Spirit pet's death discount
  aren't counted.
- Master Mode: every helper works on Master floors too. S+ there needs every secret, so the secret waypoints keep
  going until 100%; the Floor 7 helpers work in M7.
- Mines of Divan treasure finder (Crystal Hollows): any chest the game shows at one of the 42 known chest spots is
  outlined green straight away, several at once. Otherwise hold the Metal Detector and stand still: each
  "TREASURE: x m" reading rules out the spots at the wrong distance (a spot is only dropped after two readings
  disagree, so one laggy reading can't lose it), and it suggests which way to step so the next reading splits the
  rest. Up to 8 spots get a white block outline; the last one a yellow outline and a line to it. You still dig it
  up yourself. Method and spot list from Skyblocker (LGPL-3.0), credited in the code.
- Crystal Hollows map: a small map in the bottom-left corner (movable) with the four quarters and the Nucleus, an arrow for
  where you are and which way you face, the zone and your x/z under it, the Metal Detector's treasure once found (and its last few possible spots as white dots), and powder chests you've
  opened in the last minute as orange dots.
- Nucleus run helper: next to the Crystal Hollows map, a checklist of the five crystals (from the tab list: missing,
  found or placed) with where and how to get each one, and a pin on the map in the crystal's colour for each structure
  you've walked into this lobby (Mines of Divan, Goblin Queen's Den, Khazad-dûm, Lost Precursor City, Jungle Temple).
- Powder chest lock marker (Crystal Hollows, Dwarven Mines, Mineshafts): when you open an uncovered treasure chest,
  the spot where its lock particles appear gets a "Look here" marker (green "✔ on it" once your crosshair is on it)
  and the chest an orange outline. You still aim at it yourself. Needs the particle hook (a small read-only mixin).
- Key marker: the Wither and Blood Keys get an aqua marker so you can spot them. `/nefsecrets highlights` turns it off.
- Livid (F5 and M5): once the blindness wears off, says which Livid is the real one and marks it.

## Commands

- `/nefsecrets` - status: which room it thinks you're in, rotation, blocks used
- `/nefsecrets off` / `on` - hide or show the waypoints
- `/nefsecrets all` - toggle between the next step only and every secret in the room
- `/nefsecrets puzzles` - puzzle helpers on/off
- `/nefsecrets highlights` - Wither/Blood Key marker on/off
- `/nefsecrets divan` - Mines of Divan treasure finder on/off
- `/nefsecrets chests` - powder chest lock marker on/off
- `/nefsecrets nucleus` - Nucleus run checklist on/off
- `/nefsecrets chmap` - Crystal Hollows map on/off; `/nefsecrets chmap tl|tr|bl|br` moves it to a corner (bottom-left by default)
- `/nefsecrets rescan` - work out the current room again
- `/nefsecrets reset` - show every secret again

## Credits and license

Room fingerprints, secret locations and the room detection method are from
[Dungeon Rooms Mod](https://github.com/Quantizr/DungeonRoomsMod) by Quantizr, licensed GPL-3.0. This add-on is
therefore GPL-3.0 too (see LICENSE). Not Enough Flips itself stays MIT; the two don't share code at runtime.

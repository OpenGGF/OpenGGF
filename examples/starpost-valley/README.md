# Starpost Valley — a farming life in Green Hill, after the credits

A code mod for OpenGGF, a complete *Stardew Valley*–style farming and life game played
through a belt-view farm **mod scene** and real Sonic 3 & Knuckles **acts** for the valley,
Marble Ruins, running festivals and Waterfall Lake. Every Sonic game ends with Sonic running away
from the wreckage of his victory. This is the part the credits skip: Green Hill churned up by
badniks, and dozens of freed animals with nowhere to go. Farm the valley's old fields, rebuild
Robotnik's cracked animal capsule into the valley's heart (or sell out to his Robomart), pop badnik
pests, run the loop when you're out of Momentum, make friends, and get through a year in the valley.

The world, characters and soundtrack come from your own ROMs at runtime: Green Hill is Sonic 1's own level
blocks, collision, background and palette, and the town is built from its pixels; Sonic, Tails,
Knuckles, the Egg Robo, the shields and the title-card lettering come from Sonic 3 & Knuckles; the
Marble Ruins are Marble, Labyrinth and Scrap Brain Zones. The soundtrack is the games' own songs,
played by the sound driver at 65% of their original pace, with their pitch preserved and sound
effects at normal speed. The calmer pace follows the valley's native acts and returns to normal
when you leave the mod. The jar holds code plus a few original
pictures of crops, fish, seed packets, food and the watering can. The can appears only
when watering succeeds: it tips at the farmer's hand and pours falling droplets.
It waters the adjacent tile in the direction the farmer faces; the target marker
and droplets point to that tile. Planting, harvesting and other abilities work
underfoot. Tails fans a charge onward from the tile in front of him.
Its sprite also appears on the hotbar; Fire and Lightning keep the ROM's shield
icons, and tilling stays the farmer's spin dash.

## Requirements

- An OpenGGF installation with a matching
  [isolation runtime](../../tools/mod-isolation/README.md) (or a Java 25
  checkout for unsandboxed development runs).
- **Sonic 3 & Knuckles** (locked-on) **and Sonic 1**, both set up as for the stock games. Without
  Sonic 1 the mod explains what is missing. **Sonic 2** is optional: when supplied, more tracks join
  the jukebox.

## Build and run

```bash
examples/starpost-valley/play.sh             # build what changed and play
examples/starpost-valley/play.sh --fresh     # ...after deleting the save and settings
python3 examples/build_example.py starpost-valley   # just package target/examples/starpost-valley/starpost-valley.jar
```

`play.sh` runs trusted local source unsandboxed through `ggfmod run`. To play
the packaged JAR as a player, open **Mods** on the game shelf, import
`target/examples/starpost-valley/starpost-valley.jar` (or place it in `mods/` on
desktop), grant **All three games** (or the cartridges you own, including
**Sonic 3 & Knuckles** and **Sonic 1**), choose **Play** or **Try once**, and
choose **Start game**. Launching a mod session requires a matching
[isolation runtime](../../tools/mod-isolation/README.md), with no in-process
fallback. The mod plays at 16:9 (400×224). *Play Sonic 3 & Knuckles* on its
title enters the stock game inside the session, and leaving through the player's
pause menu returns to the ordinary game. See
[Installing mods](../../docs/modding/installing-mods.md).

## Saves and options

Bedtime saves the completed night's checkpoint to the original `valley.sav` format. A refused
write keeps those exact bytes in memory and shows **FARM SAVE PENDING - RETRYING**; the scene
retries every 60 active ticks and on resume or exit without repeating shipping, sleep, calendar
changes or random rolls. Continue uses that retained checkpoint while the same visit remains
active. A pending checkpoint can still be lost if the process closes while storage remains
unavailable; **FARM SAVED** appears only after publication succeeds.

An unreadable, corrupt or newer farm file is preserved. New Game asks before replacing an
existing farm, and grants replacement only when the farmer choice is confirmed; the new farm
first saves at bedtime. Cancelling either screen keeps the old file. Capsule deliveries loaded
from a save cannot exceed their own bundle targets, and a completed bundle takes nothing more.

Options keep the original three-line `settings.txt` format. Accepted choices apply immediately;
refused writes show **OPTIONS SAVE PENDING - RETRYING** and retain an immutable retry snapshot.
Rejected or unknown settings remain intact until **REPLACE STORED OPTIONS** is explicitly
confirmed in Options. Exiting flushes both pending saves and retires the scene's art/music
facades even when publication fails.

## Controls

| Action | Keyboard | Pad |
|---|---|---|
| Move (the farm: along the valley and into or out of the field) | Arrows | D-pad |
| Jump; confirm in menus | Space, Z (Enter in menus) | A, C |
| Act: till, plant, water, harvest, clear, place, use; back in menus | X | B |
| Farm spin dash: charge, release to till along the row | hold X | hold B |
| Native act spin dash | hold Down + tap Space, release Down | hold Down + tap A/C, release Down |
| Enter a doorway in the valley | Up | Up |
| Talk to a neighbour; give the held item | X near them | B |
| Fish: cast with the rod at the pond's edge or at Waterfall Lake (hold to wind up); in the Bubble Bar hold to rise | X | B |
| Monitors (inventory), skills, valley population; the social page | Tab, I or Enter; then Up or E | Start |
| Options (in the inventory) | O | — |
| Hotbar | Q / E, 1-0, mouse wheel | — |

## How to play

If you know *Stardew Valley*, you know the rhythm; the names are Sonic's.

| Stardew Valley | Starpost Valley |
|---|---|
| Gold | Rings (also your health in the Ruins) |
| Energy | **Momentum**: chores drain it; laps of the farm loop, rings and springs refill it (or classic stamina in Options) |
| Hoe / watering can / axe & pickaxe | Spin dash / shield-fed watering can / Fire Shield |
| Shipping bin | The shipping signpost (it spins at night, like the end of an act) |
| Community Center | The Great Capsule: six chambers of bundles |
| JojaMart / Joja Cola | Robomart / Robo Cola |
| Robin and Clint | Tails's workshop: Buzz Bomber waterers, the Caterkiller Crawler, Item Monitors, coops and pens, upgrades |
| Crows | Badnik pests (pop them: each frees an animal and grows the valley) |
| The mines | The Marble Ruins: forty chambers through Marble, Labyrinth and Scrap Brain Zones |
| Romance | **Partners**: a ten-heart bond with a gift each morning |
| Villagers | Thirteen neighbours (the two heroes you did not choose among them); the animals speak in pictures until Tails builds his translator |
| Fishing minigame | The Bubble Bar, with Sonic 1's badniks lurking in the deep |
| Bulletin board | The Signpost Board by the Lamppost Inn |
| Tool upgrades | Sneakers: Power Sneakers, Speed Shoes and Chaos Sneakers widen the spin dash (and run on water) |
| Fruit trees | The Green Hill palm, the Ring Fruit Tree and the Chaos Cherry |
| The museum | Tails's Workshop Museum: minerals, the badnik Scrap Collection, relics and Records |
| Grandpa's evaluation | The Signpost Spin, on the first morning of year two |

**The farm** is a field in front of Green Hill's cliffs: walk along it and into and out of its
rows. The Star Post at its east end folds the view into **the valley**, which plays in side view
with the engine's native S3K player: springs, slopes, the loop, and the town (Dandel's seeds, the Lamppost Inn,
Tails's workshop, Robomart), up to the plateau where the Great Capsule stands. Doors bring
up scene menus; closing them returns to the same act doorway. The gate brings you home
to the same farm and day. Seasons, evening/night and weather follow you outdoors; winter
frosts Green Hill, and the Emerald Aurora lights its night sky.

**A day** runs from 6:00 to 2:00 (14 real minutes; 20 or 28 in Options). Sleep at the farmhouse door
to ship, grow, and see the night's tally; stay out past 2:00 and you pass out, losing some rings.
On the farm Sonic yawns, dozes off under a "zzz" and keels over on his back before the fade.
The light follows the day and the season on the farm and in the valley, changing gradually:
a dawn glow (peaking at 6:00 in summer, 6:30 in spring, 7:00 in autumn and 7:30 in winter)
gives way to neutral midday, the afternoon warms into sunset (from 16:00 in winter, 17:00 in
autumn, 18:00 in spring and 19:00 in summer), night follows an hour later and then deepens;
a short summer night never reaches the darkest step. A small yellow arrow marks the neighbour, sign or doorway
that the action button (or Up) would use, and a card shows each harvest's item and count.

**Choose your farmer.** The other two become your neighbours, and each farms differently:

| Farmer | On the farm | In the valley and the Ruins |
|---|---|---|
| Sonic | The strongest spin dash: it tills its whole roll | Native S3K running, slopes, loops and springs |
| Tails | A weaker spin (three plots), but his tails fan each watering-can charge over two plots | Flies for a while after a second jump |
| Knuckles | Digs instead of tilling, turning up buried rings and finds; punches rocks apart | Native glide and wall climb |

**Neighbours.** Talk once a day and give gifts to raise hearts; heart events play out around the
valley, and a Flicky brings the morning's letters. The animals talk in pictures until Tails's
Chirp Translator. Two neighbours can become Partners.

**The Marble Ruins.** Down from the valley's doorway: forty chambers, new every morning, with rings
as your health (you carry up to ten of your own down, and bank what you bring back), minerals, geodes and lost Records to find, and a Star Post elevator every fifth
chamber. These are native S3K acts re-encoded from Sonic 1's Marble, Labyrinth and Scrap
Brain terrain at load; their zone palettes remain intact. The elevator, inventory and
results are scenes, with chamber state retained across the round trip.

**Waters and barns.** Fish the farm pond and Waterfall Lake (the legends are badniks). Build a coop
and a pen at Tails's workshop for the freed animals, and turn produce into goods with Monitor Jars,
kegs, the loom and the press.

**Festivals.** Two a season, posted on the Signpost Board's calendar: a Ring Hunt, the Sunflower
Parade, the Great Valley Race, the Night of the Flickies, the Valley Fair, Scrap Brain Night, the Ice
Cap Festival and the Star Light Feast. The board also carries the neighbours' requests.

**Orchard, sneakers and museum.** Saplings grow into trees that pay out for years (the Ring Fruit
Tree bursts ten rings a day for you to catch). Tails's sneakers widen the spin dash a row at a time.
Donate minerals, badnik parts and relics to the museum beside the workshop for milestone rewards;
its Records page is the Inn's jukebox, the valley's Sound Test.

**The Great Capsule.** Fill its six chambers' bundles to restore the valley, or buy the same
improvements at Robomart. The year ends with the Signpost Spin.

## Status

Built as an example of the scene and additive-act APIs at production scale; the design, the decisions and the
rejected approaches are in `docs/architecture/designs/2026-10-09-starpost-valley.md`.

The farm gate visits a real S3K act at `starpost-valley:valley`, with Green Hill
terrain decoded from Sonic 1 and played by the native Sonic, Tails or Knuckles.
Buildings and neighbours use its real floor. Up enters a doorway; closing its
scene menu returns to that door in the same act. Up at the farm gate returns to
the same farm/day/session. Native health rings are separate from the saved wallet;
TIME shows the day clock and RINGS shows the wallet using Sonic 1 HUD art.
The chosen scene soundtrack follows the act, and the farm song resumes at home.
The native solo round trip is verified at 320/400 pixels. Race, Ring Hunt, snowboard
and Waterfall Lake also use native acts; title/choice/verdict screens, stationary
Fair booths and the belt-view farm pond remain scenes. The old `town scene` and
`ruins scene` debug fallbacks have been removed.

The jar contains tiny original typed placeholder resources for registering the
acts; `tools/make_placeholder.py` reproduces them without ROM input. Loading an
act replaces them with terrain read from the supplied Sonic 1 ROM; its native
objects use ROM-backed art intake. No Sega
asset bytes are committed or bundled.

Expected failures in the startup art, Ruins, Festival, Fish, Tree and Museum facades and soundtrack are
inspectable through bounded local `failures()` status: at most 64 entries, with
request/cause text capped at 256 characters. Missing optional ROM, unsupported art,
invalid data and unavailable music remain distinct. A failed request retries after
120 owner logic ticks; it never occupies a successful asset cache. Slot faces,
snowboard banks and generated flower batches publish only after the complete batch,
and Mecha Sonic's palette is assembled before its sprite bank is prepared. Programming
faults still reach the mod's owner fault boundary. Generic provider state errors also
propagate; only the ROM decoders' direct I/O wrapper is retryable. A temporary palm
fallback cannot replace Mushroom Hill's recovered tree art, and repaired source icons
replace the inventory's built-in fallback. Required palette ranges finish before a
new bank is published.

The live startup scene supplies its scene clock; native Ruins and Festival activity
facades use their captured session clocks while the scene is suspended. Compatibility
constructors for pure art callers retain a fixed clock unless the caller supplies one.
Local art close retires caches and rejects further facade requests; the host retains
ownership of ROM views, uploaded images and audio resources. This does not claim a
blanket revocation contract for every retained scene-art handle.

## Localisation

Player-visible text is loaded through `ModMessages` from
`src/main/resources/i18n/source/starpost-valley.arb` and `locales/<tag>.arb` across all 19 OpenGGF
locales. When the active locale contains glyphs outside the Sonic 3 & Knuckles title-card/credits
lettering or ASCII pixel fonts, `CardFont`, `CreditsFont`, `Speech`, and `LevelPictureCanvas` fall
back to whole-block `SceneCanvas.text` / `PixelCanvas.text` rendering with `BreakIterator` line
wrapping and `textHeight` line pitch. The `"STARPOST"` / `"VALLEY"` title wordmark, Sonic 1 ROM
HUD art (`TIME` / `RINGS`), ROM zone names, and default ASCII pet names in saved farms remain
unlocalised.

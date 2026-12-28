# Part 7, the tour

*[Flappy Tails tutorial](README.md), scene path. Checkpoint is the finished game at [`examples/flappy-tails`](../../../../examples/flappy-tails/README.md).*

One zone is a mini-game. Five zones is a journey. This part shows how Flappy Tails carries you from Angel Island through the burning jungle, Hydrocity and Launch Base up to Sky Sanctuary, complete with each zone's pillars, music, badniks, real title cards and custom menus spelled in the title cards' own lettering.

## Which zones can a scene picture?

A scene can load backdrops and foreground cuts for any act where `SceneRomArt.hasZonePictures(zone, act)` returns `true`. Today five Sonic 3 & Knuckles acts support it, each shown in one presentation state, and [`Zone.tour()`](../../../../examples/flappy-tails/src/main/java/flappytails/Zone.java) lines them up in order.

```java
static List<Zone> tour() {
    return List.of(
            new Zone(0, 0, "ANGEL ISLAND", 0x01, 220, 0x200, 100, false,
                    new Cut(128, 18, 64, 112), new Cut(128, 21, 0, 128)),
            new Zone(0, 1, "ANGEL ISLAND", 0x02, 320, 0x220, 96, false,
                    new Cut(128, 9, 64, 112), new Cut(400, 1, 0, 400)),
            new Zone(1, 0, "HYDROCITY", 0x03, 64, 0x240, 92, true, null, new Cut(400, 5, 0, 360)),
            new Zone(6, 0, "LAUNCH BASE", 0x0D, 8, 0x260, 88, true, null, new Cut(400, 1, 0, 400)),
            new Zone(10, 0, "SKY SANCTUARY", 0x15, 520, 0x280, 84, true, null, new Cut(400, 4, 0, 380)));
}
```

Each `Zone` record holds the zone and act numbers, music ID, backdrop window (`backdropTop`), scroll pace (in 1/256 pixel per frame), gap height and floor cuts (`null` for the pillar cut means "use the act's flattest floor").

Because OpenGGF forbids mutable static collections in mods (so runs and reloads cannot leak state into each other), the scene creates one immutable `Zone.Tour` instance and shares it with `Run` and `Course`. Every ten gates advances to the next zone, fifty gates completes a lap, and later laps speed up and tighten (`Zone.forLap`) down to a minimum gap of 72 pixels. `Zone.Tour` prepares those distinct lap variants once up front and reuses the capped variant on later laps.

Choosing `backdropTop` and the ground cuts was done visually. Rather than guessing coordinates, a tiny throwaway scene that calls `levelStages` and draws each candidate strip stacked vertically lets you inspect every option in a minute. Hydrocity's stages 3, 4 and 18 had waterfalls pouring right through the ground, whereas stage 5 was clean.

## Pillars for every zone, with zero custom art

`ZoneArt` runs the exact same floor-cutting logic from part 5 on every stop of the tour. Angel Island Act 1 produces leafy columns topped with grass, Act 2 produces scorched columns, Hydrocity produces brick piers with stone caps, Launch Base produces yellow girders under purple railings, and Sky Sanctuary produces green ruins cylinders. Every zone gets its own look automatically.

## Switching zones mid-flight

After the tenth gate of a zone comes a 640-pixel stretch of open sky lined with a wave of rings. `Run` holds off switching the scenery until the last pillar of the outgoing zone has scrolled completely off the left edge of the screen, so a pillar never swaps texture under your nose.

```java
int ahead = Zone.tourIndex(nextGateNumber());
if (ahead == tourIndex) return;
for (Course.Gate gate : course.gates()) {
    if (gate.tourIndex == tourIndex && gate.right() >= course.scrollX()) return;
}
tourIndex = ahead;            // backdrop, ground and pillars switch cleanly here
```

At that moment `FlappyScene` flashes the screen white, starts the new zone's music and plays its title card while Tails flies through the open sky. Scroll speed eases smoothly toward the new zone's pace by 2/256 of a pixel per frame rather than snapping abruptly.

## Title cards on the ROM's own timing

Calling `rom.titleCard(zone, act)` returns the four sprites that S3K's `Obj_TitleCard` animates, the red banner, the zone name, `ZONE`, and the act number, each anchored at its native object origin. [`TitleCard`](../../../../examples/flappy-tails/src/main/java/flappytails/TitleCard.java) reproduces the ROM's choreography as a pure function of ticks since the card started. Every piece slides in at 16 pixels a frame to its resting spot, holds for 90 frames once all four have arrived, and then exits at 32 pixels a frame on its staggered tick (banner upwards first, text to the right). On a 400-pixel screen, every X coordinate shifts right by `(400 - 320) / 2` so the card stays centred.

Because static arrays count as mutable static state under the mod validator, the coordinate tables live in `switch` methods instead.

```java
private static int startX(int i) { return switch (i) { case 0 -> 96; case 1 -> 480; case 2 -> 636; default -> 708; }; }
```

## Recovering an alphabet from the title cards

Flappy Tails wants its own words (`FLAPPY TAILS`, `GET READY`, `GAME OVER`, `PAUSE`, `RECORDS` and `SUPER TAILS`) in the bold title-card font, even though the ROM stores no complete alphabet. Each zone's title card only contains the letters needed for that zone's name.

Because `rom.titleCard` hands back every zone's finished name picture and the names are known, [`CardFont`](../../../../examples/flappy-tails/src/main/java/flappytails/CardFont.java) slices the individual letters back out at startup.

1. Scan each column of a zone's name picture for bright letter pixels (ignoring the dark backing band that sits behind the letters).
2. Group bright columns into runs and match them against the known letters of that zone's name. Usually one run equals one letter, though a few letters touch (`MARBLE`'s `M` and `A` form one run) and `M` has an internal gap. A small search assigns runs to letters using known widths until at most one unknown letter remains in a run, whose width is whatever is left over.
3. Keep each newly discovered letter's bright pixels.

Thirteen zone names yield every letter except `J`, `Q`, `W`, `X` and `Z`, which covers every title word Flappy Tails needs. Any word containing a missing letter falls back cleanly to the menu font. When drawing a word, `CardFont` paints one continuous dark band behind the string before stamping the letters on top, so the gaps between letters stay dark just like on a real title card.

## Badniks and zone palettes

The last three zones place bobbing badniks between gates using `StockSceneArt` recipes, Hydrocity's Buggernaut (flapping its wings a tick apart like `AniRaw_Buggernaut`), Launch Base's Orbinaut (with four orbiting spike balls) and Sky Sanctuary's Egg Robo.

Mega Drive sprites store colour *slot numbers* rather than RGB values, so each badnik must be decoded with the exact four palette rows the real game loads in colour RAM, Sonic and Tails on row 0 plus that zone's three palette rows.

```java
int[] palette = new PaletteAssembly().rom(rom, PAL_SONIC_TAILS, 0, 16).rom(rom, PAL_HCZ1, 16, 48).build();
SceneSpriteSet buggernaut = cache.sprites(StockSceneArt.S3K_BUGGERNAUT, palette);
```

Palette ROM addresses come from the disassembly's listing file (for example, `Pal_HCZ1` is `0x0A8D9C`), never from source line numbers. `StockSceneArt` accepts S3&K images with the same sprite data, even when other bytes differ. If a sprite's source data is missing or changed, the recipe throws and `FlappyScene` draws a simple stand-in rather than garbled colours.

## Try changing it

- Launch the finished game and clear ten gates (or unlock later zones in **PRACTICE**) to watch the white flash, title card and smooth pace transition into Angel Island Act 2, Hydrocity, Launch Base and Sky Sanctuary. If you want to jump straight to a later zone without flying there first, part 9 shows the `play:classic:2` debug jump.
- Swap Launch Base and Hydrocity in `Zone.tour()` and rebuild.
- Find where `FlappyScene` triggers the starting zone's title card during `GET READY`.
- Try spelling your own name with `CardFont`. If it contains a `W`, you will see the fallback font kick in straight away.

Next up is **[Part 8, screens and polish](08-screens-and-polish.md)**, which wraps the flight in title, results, records, medals, screen effects and Super Tails.

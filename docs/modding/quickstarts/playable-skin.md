# Change one playable pose

Draw one replacement pose and keep the game's other frames, animation
timing, movement and collision. This is a data pack. To make one, use a
Java 25 JDK, the [Creator Kit](../getting-started.md) and your own cartridge
image. You can work without Maven or Java source.

Run these commands from the unpacked kit. In PowerShell use
`.\ggfmod.ps1` in place of `sh ggfmod`. Replace `/path/to/s2.gen` with
the path to your Sonic 2 cartridge.

## Find a pose and make a blank canvas

```sh
sh ggfmod skin poses --game s2 --rom /path/to/s2.gen --char sonic
sh ggfmod skin template --game s2 --rom /path/to/s2.gen --char sonic --frame 1 --out-dir work --id first-pose
```

Look for `WAIT` in the list to see when a standing pose appears. The numbers
are **mapping frame indices**. Different animations can use the same frame.
This example uses frame 1. If you choose another frame, use its number
throughout.

Open `work/pose-1.png`. The canvas starts blank, with a background colour
that marks transparent pixels. The accompanying `work/pose-1-sheet.yaml`
sets the centre, tile positions and palette. The `--id` option also creates
`work/pack/META-INF/openggf-mod.yaml`. Edit the name, author and description
there before sharing.

If you need a local guide to proportions, add `--include-reference` when you
create the template. Keep any `*-reference.png` private and out of version
control. Only the contents of `work/pack` go into the JAR.

## Draw and preview

Use a pencil tool with smoothing disabled. Draw an original shape with
one of the exact colours numbered 1–15 in the YAML palette. Index 0 marks
transparent pixels. Keep the canvas size and the offsets unchanged.

```sh
sh ggfmod preview sprite --image work/pose-1.png --sheet work/pose-1-sheet.yaml --out work/check.png
```

Open `work/check.png` in a viewer. Save another edit to `pose-1.png` and
check that the shape updates at the same origin. Press `q` and Enter to
finish. A single pose uses an ordinary GGFS sheet. The
[`--playable` preview option](preview.md) is for a complete character.

## Package and play

```sh
sh ggfmod convert art --image work/pose-1.png --sheet work/pose-1-sheet.yaml --out work/pack/art/pose-1.ggfs
sh ggfmod package --input work/pack --out first-pose.jar --warnings error
```

[Install the JAR](../installing-mods.md#install-a-local-jar) and choose it in **Mods**.
Start Sonic 2, wait for the pose, then walk and turn. The pose should
change with the live game palette. Unedited frames should still look
familiar. Play again without the pack to check that the original returns.

For a fresh bake, move the previous GGFS **out of** the pack and choose
a new JAR name. The converter and packager protect existing outputs.

## Add another pose

Run `skin template` again with a different frame and omit `--id`. Paint
and convert its PNG into the same `pack/art` folder. Add a second line
under `artOverrides` in the [manifest](../formats/manifest.md).

```yaml
artOverrides:
  playable:sonic:1: art/pose-1.ggfs
  playable:sonic:2: art/pose-2.ggfs
```

- Use `sh ggfmod skin poses --game s3k` to see the characters and ranges
  without a ROM. Cartridge templates support `s1`, `s2` and `s3k`.
  Sonic CD uses stage-specific tables. Its reported range is an upper
  bound and only frames present in a stage can change.
- The key uses the stock character and a decimal index with no leading
  zeroes. Each pack targets one game. If packs change the same pose,
  the later applicable pack wins. Separate poses combine.
- Each [GGFS sheet](../formats/baked-containers.md) must contain one
  non-empty frame and at most 64 tiles. Pieces are 1–4 tiles on each
  side. Keep `paletteLine: 0`, `paletteIndex: 0` and `priority: false`.
  In the game, the character's live palette and drawing priority apply.
- A pose changes the stock body. Separate appendages, alternate form art,
  imported characters and collision boxes are outside its scope.

For other art, try the [object reskin](reskin.md) or
[full character](character.md) tutorial.

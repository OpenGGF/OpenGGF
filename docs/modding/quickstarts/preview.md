# Preview an edit without rebuilding

Run these commands in the unpacked [Creator Kit](../getting-started.md)
with a Java 25 JDK. On Windows use `.\ggfmod.ps1` instead of `sh ggfmod`.

Preview reads local files with the same converters as packaging. It never
starts the engine, runs a mod's Java code or changes installed mods. Use it
to check a second edit before you build a JAR.

## Hear a music pack

If you have already made [Island Song](music-pack.md), skip the first line.

```sh
sh ggfmod init island-song --id island-song --kind music --game s3k
sh ggfmod preview audio --project island-song
```

Replace `island-song/src/main/resources/audio/theme.wav` and save it while
preview is running. Playback starts again with the new samples. Try changing
`gain` in the adjacent `audio-manifest.yaml` and listen again.

Type a command and press Enter. Use `p` to replay, `s` to stop and `l` to
toggle looping. Use `list` to see the available entries, then `t theme`
to select a track. The starter has no effects. In a pack that declares a
sound effect called `jump`, use `sfx jump` to hear it.

For a project with a different layout, point to its resources directly.

```sh
sh ggfmod preview audio --root island-song/src/main/resources --manifest audio/audio-manifest.yaml --track theme
```

Use `--sfx <id>` to start on a sound effect instead. The default is the
first WAV or Ogg Vorbis track, then a sound effect. Use `--no-audio` for
live checks on a machine without speakers.

## Inspect a sprite

```sh
sh ggfmod init my-sign --id my-sign --kind reskin
sh ggfmod preview sprite --project my-sign --out check.png
```

Open `check.png` in a viewer that refreshes on save. Edit
`my-sign/src/main/mod/sample.png` with colours from `sample-sheet.yaml`.
The preview shows the palette, transparent pixels over a checkerboard,
frame numbers and a cross at each origin. To inspect one frame in the
terminal use `f 2`. Use `s 2` to change the scale to 2×. The range is 1–8.

For a [single playable pose](playable-skin.md), give the two source files
explicitly. Use a new output name, separate from the source.

```sh
sh ggfmod preview sprite --image work/pose-1.png --sheet work/pose-1-sheet.yaml --out work/check.png
```

For a [complete character](character.md), `--playable` selects
`runner.png` and `runner-sheet.yaml` in `src/main/mod`. It checks the
tile bank and animation table. Choose an animation at launch or type
`a WAIT` to see its timing.

```sh
sh ggfmod preview sprite --playable --project ../my-character --animation WAIT --out runner-check.png
```

Without `--out`, an interactive sprite preview uses a temporary PNG and
removes it on exit. Use `--ansi --frame 0` for a terminal view.

## Recover from a bad save

Both previews watch for edits by default. If the editor saves an incomplete
file, the previous good result stays available. Try `p` in audio preview
or inspect the last PNG. Fix the file and save again, or type `r` and press
Enter. Use `--no-watch` for manual reloads only. Type `q` and press Enter
to finish.

For a script, add `--once` to either command. The tool checks the files
once without a watcher or audio device. It reports an error with a nonzero
exit status if the input is invalid.

## Check the result in the game

- Test [music](music-pack.md) at the intended stage. Preview plays decoded
  samples. Check the track assignment, speed shoes, jingles, native SMPS
  playback and DAC filtering in OpenGGF.
- Check [reskins](reskin.md) and characters against the live palette, ground,
  scenery and other objects. The preview palette comes from your sheet.
  Animation speed, priority and collision need a game session.
- [Package and validate](../ggfmod.md) the final JAR before sharing it.

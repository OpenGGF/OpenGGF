# Change the music in Angel Island

Make a music pack for Sonic 3 & Knuckles. The starter plays a short tone so
you can check the change before you record anything. It uses data only. You
can preview and package it with a Java 25 JDK and the [Creator Kit](../getting-started.md).
You only need your own game media to play it in OpenGGF.

Have Sonic 2? [Follow the Emerald Hill lesson](emerald-hill-music.md) for a
step-by-step introduction and a volume experiment.

## Make and hear a first edit

Open a terminal in the unpacked kit, beside `ggfmod`. In PowerShell, use
`.\ggfmod.ps1` wherever the examples say `sh ggfmod`.

```sh
sh ggfmod init island-song --id island-song --kind music --game s3k
sh ggfmod preview audio --project island-song
```

You should hear the tone. Replace `island-song/src/main/resources/audio/theme.wav`
with your own WAV and save. The [preview](preview.md) reloads the file.
Press `p` and Enter to replay, or `q` and Enter to quit. To use an Ogg Vorbis
file instead, place it alongside the WAV and change `assetPath` in
`audio/audio-manifest.yaml` to its path relative to `src/main/resources/`.
Remove unused recordings from that folder before packaging.

## Share and play

```sh
sh ggfmod package --input island-song/src/main/resources --out island-song.jar --warnings error
```

Give players `island-song.jar`. Keep your project directory for the next
edit. Choose a fresh output name when you rebuild.

[Import the local JAR](../installing-mods.md#install-a-local-jar) in
OpenGGF and choose it in **Mods**. Start Angel Island Act 1. You should
hear your recording. Act 2 should still use the original song. If another
pack changes the same track, the last applicable pack in the order wins.

## Start directly in the act

With Python 3 and your own ROM, run this from the kit to try a fresh build
without installing it. Close the game, edit and rerun the same command.

```sh
python3 tools/build_project.py island-song --run --s3k /path/to/game.gen --zone "Angel Island" --act 1
```

The launcher keeps this run in `island-song/target/play`. You can also
[save your media path locally](../getting-started.md) so you can omit
`--s3k /path/to/game.gen` next time.

## Choose another track

```sh
sh ggfmod music-tracks --game s3k
sh ggfmod init water-song --id water-song --kind music --game s3k --track HCZ1
```

Each row gives a decimal ID, a key and a title. For Hydrocity Act 1, `3`,
`HCZ1` and `"Hydrocity Zone Act 1"` select the same track. Leave out
`--game` to list all games. For a new project, omitting `--game` selects
Sonic 2. These are the defaults when you omit `--track`.

| Game | First track | Key | ID |
| --- | --- | --- | --- |
| `s1` | Green Hill Zone | `GHZ` | 129 |
| `s2` | Emerald Hill Zone | `EMERALD_HILL` | 129 |
| `s3k` | Angel Island Zone Act 1 | `AIZ1` | 1 |
| `scd` | Palmtree Panic Present | `SCMD_R1AMUS` | 15 |

To retarget an existing pack, edit `src/main/resources/META-INF/openggf-mod.yaml`.
The number on the left is the game's track. The name on the right must match
the local track `id` in `audio/audio-manifest.yaml`.

```yaml
baseGame: s3k
audioOverrides: {1: theme}
```

## Fix a failed build

- **AUDIO_OVERRIDE_ID_INVALID** — List the tracks for your `baseGame` and
  correct the number in `audioOverrides`. The same number can mean different
  things in two games.
- **AUDIO_ASSET_MISSING** — Check spelling, case and the extension of
  `assetPath`. The named file must be inside `src/main/resources/`.
- **AUDIO_LOOP_INVALID** — Set `loopStartFrame` to zero and omit
  `loopEndFrame` to loop the whole recording. Loop points count PCM frames.
- **ENGINE_API_INCOMPATIBLE** — Use the kit matching your engine. Compare
  your manifest with a fresh starter from that kit, check the
  [API changes](../getting-started.md) and rebuild the pack from source.

Correct the project in place and rerun the package command.
See the [audio format](../formats/audio-manifest.md) and [finding catalogue](../troubleshooting.md)
for other errors.

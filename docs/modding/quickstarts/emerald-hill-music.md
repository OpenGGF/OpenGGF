# Put your own music in Sonic 2

In this lesson you'll replace the Emerald Hill music with a sound file of your own.
There's no Java to write. If you can edit a text file, you can make this mod.

You need the [creator kit set up](../getting-started.md) and your own Sonic 2 ROM.
The mod never contains the ROM. It only tells the engine which tune to swap.

## 1. Make the starter project

Open a terminal in the unpacked kit folder and run this.

**macOS or Linux**

```sh
sh ./ggfmod init ../my-music --id my-music --kind music --package example.mymusic
```

**Windows PowerShell**

```powershell
.\ggfmod.ps1 init ../my-music --id my-music --kind music --package example.mymusic
```

You now have a `my-music` folder beside the kit. `my-music` is also the mod's **id**,
the short name the engine uses to tell it apart from every other mod.

## 2. Hear it before you change it

The first command builds the mod. The second one starts the game with it.

**macOS or Linux**

```sh
python3 tools/build_project.py ../my-music
sh ./ggfmod run ../my-music/target/classes
```

**Windows PowerShell**

```powershell
py -3 tools/build_project.py ../my-music
.\ggfmod.ps1 run ../my-music/target/classes
```

The first time you do this, a short setup guide asks for your language and your games.
Choose **Locate a game** and pick your Sonic 2 ROM. Your answers are saved in the kit folder,
so you won't be asked again as long as you keep running these commands from there.

If you land on the list of games, choose **Sonic 2** and **Start**. Begin a one-player game, and in
Emerald Hill you should hear a quiet, steady hum instead of the usual tune. It isn't much of a song,
but it proves that the build, the engine and the swap all work. Close the game when you've heard it.

## 3. Swap in your own sound

To hear changes as you save them, run `sh ./ggfmod preview audio --project ../my-music`
from the kit folder. In PowerShell use `.\ggfmod.ps1` instead of `sh ./ggfmod`.
Press `q` and Enter to stop. [Preview](preview.md) works without a ROM. Build
again to test the result in the game.

1. Pick a WAV or Ogg Vorbis file that you made or have permission to use. MP3 isn't supported.
2. Copy it to `my-music/src/main/resources/audio/` and give it a simple lower-case name
   such as `my-song.ogg`.
3. Open `audio-manifest.yaml` in the same folder. A **manifest** is a list that describes
   the files in a mod.
4. Change `assetPath` to point at your file, then save.

```yaml
formatVersion: 1
tracks:
  - id: theme
    assetPath: audio/my-song.ogg
    loop: true
    loopStartFrame: 0
    gain: 0.25
    tempoEffects: true
sfx: []
```

Run the same two commands and start Emerald Hill again. That's your music.

The preview follows your saves. To test the new sound in a running game, close it,
rebuild the project and launch it again.

## How the swap works

Open `my-music/src/main/resources/META-INF/openggf-mod.yaml` and find this line.

```yaml
audioOverrides: {129: theme}
```

Sonic 2 calls its Emerald Hill music number 129. The line says that whenever the game asks
for 129, the engine should play your track called `theme`. The audio manifest then says
which file `theme` is.

Each Sonic game has its own numbers. In Sonic 2, 140 is Chemical Plant and 131 is Casino
Night, so `{129: theme, 140: theme}` would play your track in both zones.

## Try one experiment

`gain` is the volume. The starter uses `0.25`, which is a quarter of the file's own level.
Change it to `0.5`, rebuild and listen again. The allowed range is `0.0` to `4.0`, but
anything above `1.0` can distort a track that was already loud.

If your track has an introduction, `loopStartFrame` lets the loop skip it. It counts audio
samples, so 5 seconds into a 44,100 Hz file is `220500`.

## Checkpoint

You're done when these are all true.

- Emerald Hill plays your file at a comfortable volume.
- The track carries on when it reaches the end.
- The build printed `Validation passed`.

## If something goes wrong

| What you see | What to do |
|---|---|
| The build says `AUDIO_ASSET_MISSING` | Check that `assetPath` matches the file name exactly, including capitals |
| The build says `AUDIO_ASSET_INVALID` | Export the sound again as a normal WAV or Ogg Vorbis file with one or two channels |
| The build says `AUDIO_OVERRIDE_TRACK_MISSING` | Make the name after `129:` match the track's `id` |
| The original music plays | Check that you started Emerald Hill, and that you rebuilt after saving |

The [troubleshooting guide](../troubleshooting.md) covers every other message.

## Share it

Your finished mod is `my-music/target/my-music-mod.jar`. A **jar** is one file that holds
the whole mod. Send that file, not the project folder and never your ROM. Say which
version of the engine you built it with, and credit whoever made the music. The
[installing guide](../installing-mods.md) explains how to play the pack in a separate
session. Choose **Play**, grant **Sonic 2** and select **Start game**.

## Where to go next

- [Pick a track by name or try Angel Island](music-pack.md#choose-another-track).
- Change a picture in [the reskin lesson](reskin.md). It needs no Java either.
- Look up loop points, length limits and music numbers in the [full music guide](../music-packs.md).
- Compare your project with the [music sample](../samples/phase4-gallery-music-pack/README.md).
- Pick something else from [the handbook's front page](../index.md).

## Using native chip music

This part is optional. The engine can also play a song on its emulated Mega Drive sound
chips instead of streaming a recording. You need a song package exported by a tool such as
OpenSMPSDeck, made for the same game as your mod. The music number still goes in
`audioOverrides`, and the package takes the place of the sound file in the audio manifest.
Follow the [native SMPS package setup](../music-packs.md#native-smps-packages) for the steps.
Don't share a package that contains music data from a retail game.

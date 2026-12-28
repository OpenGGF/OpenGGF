# Edit a bundled mod from Discover

Open **Mods → Discover**. Choose **Bundled with OpenGGF** if prompted.
Open an example marked **SOURCE**. In the combined list of downloads and
examples, open a **Built in** card instead. Look for **Edit in Creator Kit**
in the details. If the example has a lesson, press Details to jump to it.
It lists the authors, the kit to use, a file to edit and the build command.
You can read it without installing or enabling anything.

The standard desktop download includes the **MICA and TALON**, **Time Attack**
and **Boss Rush** examples. The other examples
below are downloads in Discover, or come with the all-mods build. All five projects and the two-act
campaign are in the kit, so you can start with any one of them.

## Try a different soundtrack in Hello Scene

Use the [Creator Kit](../getting-started.md) for your game build. In
`creator-kit.json` check `engineVersion` and, on a prerelease, the
`sourceCommit` prefix shown in Discover. Open a terminal in the unpacked
kit. You'll need a Java 25 JDK and Python 3.

1. Copy the example to a **new folder outside the kit**.

   ```sh
   python3 tools/copy_example.py hello-scene ../my-scene
   ```

   The helper copies the listed files, including the MIT licence. It
   refuses to overwrite a project or use a file whose hash has changed.
   You can also copy the entire `examples/hello-scene` folder yourself.

2. In `../my-scene/src/main/java/hello/HelloScene.java`, change
   `MUSIC_AIZ1 = 0x01` to `MUSIC_AIZ1 = 0x02`. This swaps the opening
   music for Angel Island Act 2.
3. In `../my-scene/src/main/resources/META-INF/openggf-mod.yaml`, change
   `id: hello-scene` to a unique ID such as `id: my-scene` and give it a
   new name. Update `mod.name` in `src/main/resources/i18n/source/hello-scene.arb`
   and any translations you ship. Keep the credits and add your name.
4. Build and check it from the kit directory.

   ```sh
   python3 tools/build_project.py ../my-scene
   sh ggfmod validate ../my-scene/target/my-scene-mod.jar --warnings error
   ```

   In PowerShell use `.\ggfmod.ps1` instead of `sh ggfmod`. To play in a
   separate directory, run the following with your own game media.

   ```sh
   python3 tools/build_project.py ../my-scene --run --s3k /path/to/game.gen
   ```

5. Share `my-scene-mod.jar` with its `LICENSE`. To try the settings,
   [install the JAR](../installing-mods.md#install-a-local-jar), enable
   your copy on its own and choose **Apply**. At the hub, open
   **Settings → Mods**, select your copy and change **Rings per wave**.
   Press Up and confirm **Save changes**. Back out of Settings, then
   start Sonic 3 & Knuckles to see the new count.

Copying and building work offline with an unpacked kit and the tools above.
To [run tests](../testing.md), add `--test --testkit /path/to/kit/mod-testkit.jar`
to the build command. The first test run may need Maven to download JUnit.

## Other edits to try

Run `python3 tools/copy_example.py NAME ../NAME`, replacing `NAME` with the
directory below. Paths are relative to the copied project. Use the same
build command with the new folder. When distributing a variant, update
any namespaced keys and tests that reference its old mod ID.

| Directory | First edit | What to check |
| --- | --- | --- |
| `mica-and-talon` | In `src/main/resources/audio/audio-manifest.yaml` change `gain` on `sunshine-s2` from `1.0` to `0.85`. | Listen to the Sonic 2 title theme with MICA or TALON. The song is “Run Into the Sunshine” by Raiscan. |
| `mica-and-talon` | Paint a mark on `src/main/resources/art/mica/hud-and-screens/s2-hud.png` using existing colours. Keep the image size. | Check MICA's Sonic 2 HUD. See [character art](original-character/README.md). |
| `stageplay-demo` | Change the title caption in `src/main/resources/scenes/opening.stageplay`. | Read the new caption during the opening. |
| `emerald-remix` | In `src/main/resources/remix/ehz1.remix` change the last number in `object 448 628 0x26 0x06` to `0x04`. | Find the ring monitor in Emerald Hill Act 1. |
| `flappy-tails` | In `src/main/java/flappytails/Zone.java` change the first Angel Island backdrop offset from `220` to `180`. | Compare the background framing with the original. See [Flappy Tails](flappy-tails/README.md). |

## A short campaign

The kit also includes [Tide Circuit](two-act-campaign.md), a two-act
Sonic 2 campaign. Copy it with `python3 tools/copy_example.py tide-circuit ../tide`.
In `../tide/src/main/resources/levels/tide/act1/level.json` change the
music `stockId` from `129` to `140`. Build with
`python3 tools/build_project.py ../tide`. After Emerald Hill Act 2,
listen for Chemical Plant's theme in Tide Circuit Act 1. Finish the act
and check that Act 2 still uses its original music.

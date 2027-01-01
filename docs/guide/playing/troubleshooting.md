# Troubleshooting

Find your symptom, then follow its section.

| Symptom | Check first |
|---|---|
| Black screen, crash or no window at startup | [ROM identity, Java and OpenGL](#black-screen-or-crash-on-startup) |
| Sonic CD finds the disc but fails to start | [Disc read errors](#sonic-cd-finds-the-disc-but-fails-to-start) |
| The crash page with MICA appears | [Crash page and reports](#the-crash-page-appears) |
| Data Select cannot load a save | [Slot availability](#data-select-cannot-load-a-save) |
| No sound | [`audio.enabled` and the audio device](#no-sound) |
| Game runs too fast or too slow | [Region and display pacing](#game-runs-too-fast-or-too-slow) |
| Garbled graphics or wrong colours | [Driver, window size and ROM identity](#garbled-graphics-or-wrong-colors) |
| `Object registry missing id` in the log | [Unimplemented objects](#object-registry-missing-id-0xnn-warnings) |
| A special stage looks wrong or will not start | [Special stage issues](#special-stage-issues) |
| A Sonic 3 & Knuckles route fails | [S3K routes](#an-s3k-route-or-late-game-sequence-fails) |

## Black screen or crash on startup

**Unverified ROM image.** The engine is verified against the retail dumps listed in
[Expected ROM Files](getting-started.md#expected-rom-files): Sonic 1 and Sonic 2
REV00 or REV01, and the Sonic 3 & Knuckles lock-on image. Each revision is selected
from its own bytes. Other editions and modified images remain unverified and can
load data from the wrong addresses, which shows as crashes, garbled graphics or a
black screen. Compare your file's CRC32 or SHA-1 with that table.

**Missing ROM file.** Current development builds keep missing games on the hub
and offer **Locate ROM** or **Add your games → Scan a folder**. Files may remain
in their original locations. The default scan reads the working directory;
`roms.directory` changes it. A non-default explicit path must exist, so correct
or clear a stale override in **Settings → Files** or `config.yaml`. See
[Configuration](configuration.md#how-do-i-use-different-rom-filenames).

**Java version too old.** The universal JAR needs Java 25 or later. If you
see **Get Java 25**, choose it to open the [Java 25 download page](https://adoptium.net/temurin/releases/?version=25).
Older releases may just say "A Java Exception has occurred." Native packages
need no separate Java installation.

Windows can still use an older Java when you double-click a JAR. In the
[Temurin installer](https://adoptium.net/installation/windows/), leave the
options to add Java to `PATH` and associate `.jar` files with Java selected.
If double-clicking still opens the wrong version, open a new terminal in
the JAR's folder. Check that `java -version` shows 25 or later and run
`java -jar OpenGGF-universal.jar`.
On macOS, add `-XstartOnFirstThread` before `-jar`.

**OpenGL version too low.** Desktop OpenGL needs 3.3 core or later on Windows
and Linux, and 4.1 core on macOS. The 0.7 release requires 4.1 on
all platforms. Check which driver is active, especially on remote or virtual
displays. On Windows, check for the GPU manufacturer's driver. On Linux,
check your Mesa or proprietary driver installation. From 0.9 the Linux game
tries OpenGL ES 3.0 through EGL if no supported core context is available.
To request ES directly, run `./OpenGGF -Dopenggf.desktop.gl=es` or
`java -Dopenggf.desktop.gl=es -jar OpenGGF-universal.jar`. Look for
`shader target #version 300 es` in the log. Display shader presets require
desktop OpenGL and are unavailable on ES.

**Linux runs slowly and the log says `llvmpipe`.** Mesa is drawing on the
CPU. Some devices have a hardware driver for ES only. Try
`./OpenGGF -Dopenggf.desktop.gl=es` and check the renderer name again.
If it still says `llvmpipe`, check that the device’s GPU driver is installed
and available to your desktop session.

**No X11 or Wayland connection.** Launch the game from a graphical session.
A bare framebuffer or DRM/KMS alone won’t open a game window, even with ES.
The window also needs an 8-bit stencil buffer for sprite drawing.

Once a development build opens a window, the startup log lists the OpenGL
version, renderer and shader target. On a 4.0 driver, look for
`shader target #version 400 core`. Turning off display shaders can help with
slow rendering, but the game still needs a working OpenGL context to start.

**Update Intel GPU driver.** On Windows 10, some Intel HD Graphics 2500
and 4000 drivers can make OpenGL games run slowly. If you see this
message, check the startup log for your driver version. Install driver
`10.18.10.5059` or later from your PC manufacturer or Intel.
[Intel's OpenGL fix](https://www.intel.com/content/www/us/en/support/articles/000033969/graphics.html)
first shipped in package `15.33.47.5059`. The message clears after eight
seconds. You can keep playing with your current settings.

## Sonic CD finds the disc but fails to start

OpenGGF can recognise a disc from its header before it reads all 35 tracks.
If you see a FLAC or CRC error, check which file **Settings → Files → Sonic CD disc**
points to. In 0.8.20261226 this error can appear under **ROM NOT FOUND**.

Let the file transfer finish before trying again. If you use the Linux
executable, try the same image with the universal JAR on Java 25. On desktop,
you can also select the original USA `.cue` with all 35 track files beside
it. If that works, you can [make a new CHD from that set](game-status.md#disc-setup).

If the problem persists, report the OpenGGF version, operating system, which
download you ran and the exact error, including the CHD hunk number (the block
that failed) and codec if shown. A failure while checking the tracks also
logs the track number, file size and SHA-256. If a compressed block won't
decode, look for `CHD input for hunk` in the log. That line gives the offset,
size and SHA-256 of the bytes read for that block. Include both lines if it
failed twice, even if they look the same. You can leave out local paths and
keep the disc image private.

## The crash page appears

When the engine hits a fault during play or on a menu (a rewind that cannot
rebuild a moment, a level that fails to load, or any other engine error), it
stops that game and shows the crash page instead of closing. MICA's gag and the
row of bombs show what kind of fault it was. The page gives the exact error and
where it was raised, and saves the full report in the `crash-reports` folder
next to `mods` and `projects`.

- **Report on GitHub** opens a pre-filled crash issue form in your browser.
  Nothing is sent until you submit it; check the fields first, then drag the
  saved report file into the form. Your home folder is written as `~`. If no
  browser opens, the form's link is copied to your clipboard.
- **Copy report** copies the full report.
- **Details** shows every fact and the whole stack trace.
- **The picture** turns into a QR code of the crash issue form when you choose
  it (move left from the buttons, or click it) or press the details key (F1, or
  the controller's details button). Scan it to report from your phone or
  another computer. The code holds only the form and a title naming the error,
  so add the saved report file when you can. Choose it again for MICA.
- **Return to games** (or Escape / B) goes back to the game shelf. The game that
  failed is not resumed; start it again from the shelf.

A second fault while the page is open, or one while the engine is tearing the
game down, still closes OpenGGF; the log keeps the full trace. Developers who
want faults to end the process as before can run with
`-Dopenggf.crash.rethrow=true`.

## Data Select cannot load a save

If **Unable to load selected save** appears, return to Data Select and
check the slot again. A game can stop the launch if the save becomes
unavailable, the selected team or destination changes or a slot that
looked empty now holds a save. Check that
the save folder is accessible and that another program has finished
using it. Keep the original file and any `.corrupt` backups. **No Save**
lets you play without writing to a slot.

In Sonic 3 & Knuckles Competition, if saved records cannot be read
or verified, you can play with the default records. New records from
that visit will not replace your file. Reopen Competition after the
file is available again.

For [Sonic CD](game-status.md#sonic-cd-development-preview), the game
stores campaign progress, records and unlocks in backup RAM.

## No sound

**Audio disabled in config.** Check that `audio.enabled` is `true` (or absent, since
`true` is the default) in `config.yaml`.

**System audio driver issues.** The engine uses LWJGL's OpenAL backend. If your system
audio is routed through an unusual driver or virtual device, playback may fail silently.
Try updating your audio driver or switching to a different output device.

**Audio internal rate mismatch.** If `audio.internalRateOutput` is set to `true`, the
engine outputs at the YM2612 internal sample rate (~53 kHz), which some audio drivers
cannot handle. Set it to `false` (the default).

## Game runs too fast or too slow

If the game slows during busy scenes, try the defaults first.

```yaml
display:
  fps: "AUTO"
  pacing: "AUTO"
```

After a slow draw the game can run up to four due updates before showing
the latest picture. A 50 ms delay at 60 Hz can leave three updates due. You
may see a jump in motion while gameplay and audio catch up. If the updates
themselves take too long, play can still slow down.

With a keyboard, press **P** to compare updates per second (`svc`) with
pictures per second (`pic`). If `svc` stays near 60 for NTSC or 50 for PAL
while `pic` falls, the clock is keeping up but motion can still look uneven.
With debug tools enabled, **left Ctrl+P** copies the performance report.
Its **Auto recovered services** count shows how many extra updates shared
a picture since the live scheduler started.

On a 59.94 Hz display, Auto can run 0.1% slow to keep motion even.
`display.pacing: "EXACT"` targets the nominal rate on the system clock.
At full rate, Exact or a numeric FPS limit gives each update its own
picture. A slow draw then slows the game too. Lower limits such as 30 FPS
allow multiple updates between pictures. Video capture still needs every
update's picture and matching audio.

**Region setting.** PAL mode (`audio.region: "PAL"`) runs at 50 Hz, which makes the game
at a lower update rate than the default NTSC setting. Simulation and audio stay at 50 Hz
even if `display.fps` is different. Region support is not a claim of complete
PAL hardware parity.

**System performance.** If simulation alone cannot sustain the region rate, the game will run
slowly. Try a smaller window and set the display shader to **Off**. Check whether
other applications are using the GPU.

## Garbled graphics or wrong colors

**GPU driver issues.** Check for a driver update and try the game with the
display shader set to **Off**. If the problem appears only with one preset,
check its [shader requirements](../../../CONFIGURATION.md#display-shader-library).

**Window sizing.** If `display.windowAutosize` is disabled and `debug.window.width` /
`debug.window.height` are set to unusual values, the output may look incorrect. Re-enable
autosize or reset the debug window dimensions.

**Unverified ROM image.** The engine loads graphics data from fixed ROM offsets. An
edition or modified image outside the verified table can load art from the wrong
addresses and produce garbled tiles.

## "Object registry missing id 0xNN" warnings

These log messages appear when the engine encounters an object in a level's placement data
that it does not have an implementation for. This is normal for zones or games that are
still being developed. The unimplemented object will simply not appear in the level.

Check the object checklists to see whether the type is registered. A registered
implementation can still have behavior or route gaps:

- [Sonic 2 Object Checklist](../../../OBJECT_CHECKLIST.md)
- [Sonic 1 Object Checklist](../../../S1_OBJECT_CHECKLIST.md)
- [Sonic 3&K Object Checklist](../../../S3K_OBJECT_CHECKLIST.md)

## Special stage issues

**Entering special stages:** In Sonic 2, special stages are entered through checkpoints
with 50+ rings. In Sonic 1, they are entered through giant rings at the end of an act.

**Visual differences:** Special stage rendering is functional but may not be pixel-perfect
compared to the original. This is a known area for improvement.

## An S3K route or late-game sequence fails

The development branch includes late zones and native ending flows. A failure
beyond Angel Island is not automatically an unimplemented zone. Check
[Game Status](game-status.md) and the [S3K bug list](../../status/s3k-known-bugs.md)
for the affected route. When reporting a problem, include the build/commit, ROM
identity, zone/act, character and sidekick, donor, aspect ratio, entry path
(new game, checkpoint or side-stage return), and steps or a recording to reproduce
it. Published releases can have a different feature set from the development branch.

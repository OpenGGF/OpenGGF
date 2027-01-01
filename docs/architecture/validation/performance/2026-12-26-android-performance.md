# Android performance checks, 26 December 2026

Reports [#1143](https://github.com/OpenGGF/OpenGGF/issues/1143) and
[#1142](https://github.com/OpenGGF/OpenGGF/issues/1142) lack a repeatable
route. Record model, OS, refresh setting, build, game and act, mods, display
settings, FM core, rewind and audio route. Separate cold launch from relaunch,
audio glitches from slowed gameplay, and synthetic stalls from ordinary play.
Keep the recorder off. The only results so far come from
[one phone](#results-from-a-galaxy-s21-ultra).

## Capture

For a local non-debuggable build, follow the [Android build instructions](../../../../android/README.md#build)
with this Gradle property in the environment.

```sh
ORG_GRADLE_PROJECT_openggfPerfTrial=baseline python3 tools/android/build_apk.py --non-debuggable
adb -s "$ANDROID_SERIAL" logcat -v monotonic -s OpenGGF:I
```

Use a dedicated test install. Start logging before launch. Repeat with
`--with-example-mods` in place of `--non-debuggable` for the bundled variant.
The startup durations run from session creation to engine initialisation,
external content, window, graphics and first successful swap. Time the
interactive shelf separately. A long external-content phase needs a split by
package before attributing it to disabled mods.

Every five seconds compare changes in services and pictures divided by elapsed
seconds. Use the cumulative discarded wall time, dropped frames and underruns
to identify stalls. Treat a new sink or session as a new baseline. FIFO and
combined backlog are instantaneous stereo frame counts. A focus interruption
intentionally drops stale audio. Exclude those trials from steady playback.

Timing fields give sample count and nearest-rank p50/p95/p99 in microseconds
rounded up to 100 µs. Values above 250 ms share one overflow bucket. UPDATE
covers one engine service including audio. CAPTURE includes rewind registry
snapshots taken during dormant probes. Sections overlap. DRAW measures CPU
submission. SWAP_GAP measures time between swap returns. Check displayed
pictures independently with [surface timing](../../../../tools/android/surface_timing.py).
Suspension resets the sampling window. Compare performance with diagnostics
off as well, since summary formatting and logging take time.

## Experiment order

1. Hold build, route and input fixed. Take at least three five-minute runs per
   condition with a separate ten-second warmup. Compare an A7 Lite at 320,
   352 and 400 logical pixels and a POCO C85 4G at 400 and 528 with a modern
   ARM control. Record actual widths and refresh rates. Include GHZ1, EHZ1,
   AIZ1, Blue Spheres, water, rewind and release, and a busy mod scene.
2. Start with Performance. Change one of Fast/Accurate FM, rewind, Fit/Integer,
   interpolation or display refresh at a time. Compare Stock, Balanced and
   Enhanced separately. Try speaker, wired and Bluetooth. Check focus loss,
   unplug, resume and route changes for stale sound.
3. Change only the build property to `adpf` (API 31+ hint session for tick and
   draw work per iteration, excluding swap waits). Check the logged hint
   availability. Reject a trial if improvement falls within run variation or
   heat, UI or audio worsens. The experiment doesn't apply to signed releases.

Aim for 99.5% of region updates or better over five minutes without sustained
wall-time loss, and no steady underruns or drops. Target p95 displayed gaps
up to 33.4 ms on the tablet and 20 ms with at least 55 pictures/s on the
phone. In separate controlled 40/75/150/300 ms stalls, check for recovery
near the route's prime within a second and a monotonic audio cursor. The
300 ms case exceeds the scheduler's debt cap. Check retained memory after
several full rewind windows, visible feedback within two seconds and a cold
shelf within ten seconds.

## Decisions that need hardware evidence

Keep existing buffer targets until underruns persist at full simulation
speed. Consider adaptive buffering before a finished-PCM feeder. Keep synthesis
and rewind on the service clock. If disabled packages cost over 1.5 seconds
or 25% of startup, investigate deferral while retaining ID reservations,
dependencies and verification before use. Check GPU work on physical hardware
before changing batching, shaders, framebuffer lifetimes or dormant work.
Preserve fractional-scale pixel parity, rewind reflection and deterministic
PCM. The setup option changes no existing preset or saved game override.

## Results from a Galaxy S21 Ultra

1 January 2027, SM-G998B with Android 15, at 3200x1440 and 60 Hz. The blue
spheres stage in its Modern display, left to play by itself. SurfaceFlinger's
own statistics (`dumpsys SurfaceFlinger --timestats`) counted what the screen
showed, and nothing else asked the phone anything in between.

**The engine thread's priority is now `THREAD_PRIORITY_DISPLAY`.** When a
picture comes late, the thread has usually waited 3 to 13 ms for a processor.
Six runs of 125 seconds in turns, 7,800 pictures each:

| Priority | Handed over more than 22 ms after the one before | On the screen for a second turn |
| --- | ---: | ---: |
| 0, as before | 15, 15 | 9, 8 |
| -4, display | 6, 9 | 7, 7 |
| -8, urgent display | 7, 6 | 7, 6 |

The sound had no gaps either way, and its own thread stays ahead at -8.

**Rejected: leaving a picture out when Android has one more than usual waiting.**
After a hold-up every later picture reaches the screen one turn late, and this
takes that turn back (34 ms from hand-over to screen instead of 48). But in four
minutes the screen repeated 21 pictures and 9 were left out, against 13 repeats
without it.

**Rejected: giving every picture its time with `eglPresentationTimeANDROID`.**
It saves 6 to 12 ms, but 2 to 4% of the pictures then come late.

**Heat.** At the screen's full size this display took 11 ms of the graphics chip
for each picture and held 60 a second. After seven minutes the phone was warm and
cut the chip from 858 to 403 MHz, and the game fell to 30. With 720 lines the
phone stayed cool for twelve minutes, with the chip at 130 to 403 MHz. On a phone
that was already hot and held its chip at 403 MHz, 720 lines still gave 60 pictures
a second and the full size 43.

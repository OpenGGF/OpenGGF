# Sonic CD regional media

OpenGGF plays the original Japanese, European and USA retail discs. Use
[disc setup](../../guide/playing/game-status.md#disc-setup) to choose a
release. A folder scan reads the data header and checks for 35 tracks.
Before attaching a save, the launcher checks the normalized contents of
every track against `CdRetailReleases` and requires the data header to
agree with the result. The existing [CHD check](../../guide/playing/game-status.md#disc-setup)
can reuse a successful result for the same unchanged compressed image.

| Release | Redump | Default play rate | Stage tables | Default Time Attack track |
| --- | --- | --- | --- | --- |
| Japan | 1632 | 60 Hz | `jp-eu/` | 27 |
| Europe | 8302 | 50 Hz | `jp-eu/` | 27 |
| USA | 29188 | 60 Hz | Original USA tables | 33 |

The game disc owns the session identity, program offsets and clock. Opening
a second disc for a preview or donor leaves the running game alone. A
launch sets the play rate for the session and respects an existing session
override. Closing it restores the previous setting. Native editor projects
keep their original disc identity. The installed trace recordings still
require the USA release.

## How the tables were checked

The tools read each split CUE set in place with
[RawIso](../../../tools/soniccd/stage_inventory.py). The generated tables
contain file locations, lengths and program metadata. The game reads the
assets from the selected disc at runtime.

- **Stages.** All 70 retail stage programs and all three attract programs
  match byte for byte between Japan and Europe. Every retail stage differs
  from its USA counterpart. The [regional stage generator](../../../tools/soniccd/regional_stage_catalogues.py)
  runs the existing instruction-based table locators separately for the
  USA and Japanese programs. It compares the European files, checks each
  object ID and checks which tables exist before sharing a layout. Stage
  images carry their own catalogue through player, object, boss, collision,
  palette, section graphics and rewind reads. In Palmtree Panic 2 Past
  the Japanese and European layouts enable an extra object. Quartz
  Quadrant 1 has an extra ring group and Wacky Workbench 2 Present puts
  two objects on the same row. The tests check the spawns on all three
  discs after the engine filters them by time period. The Metallic Madness
  demo in Japan and Europe uses the older placement list. At (7695, 784)
  it loads a different spring subtype from the one in the playable act.
- **Other programs.** The [regional program generator](../../../tools/soniccd/regional_program_catalogue.py)
  locates the title, special stage and movie assets. It also checks the
  four Time Attack tables and two initial save records at their original
  offsets in each program. It records only changed offsets and lengths in
  [regional-programs.tsv](../../../src/main/resources/soniccd/regional-programs.tsv).
  Changed blocks include the copyright mappings, results tilemaps, PAL
  demo inputs and ending events. Japan omits the separate trademark object.
  Europe uses different special-stage movement constants and movie timing.
  The final picture in both regional endings waits for Start.
- **Level play.** Japan and Europe scroll the camera before running level
  events and use shorter power-up and results timers. A paused campaign
  restarts on a simultaneous press of A, B and C. Time Attack still accepts
  any of those buttons. Japanese and European roll tunnels play the roll
  sound on entry. The USA routine omits that sound. At the Quartz Quadrant
  background change, Japan and Europe switch plans on the next stage draw,
  before the objects run.
  The USA program waits for the camera to stop scrolling.
  Stardust Speedway starts the race with the Bad
  Future music command even in a Good Future. The USA disc checks the
  future flag at that point.
- **Saves.** `BRAMINIT.MMD` differs across all three discs. Its initial
  Time Attack and main records have identical contents and file offsets.
  The original copy routine fills the same 704-byte save. Switching discs
  keeps the existing `soniccd/slot0.json` and its progress.
- **Audio.** The system program and the Palmtree Panic Past program have
  separate Japanese/European and USA hashes. The nine PCM banks,
  `WARP__.MMD` and `MDINIT.MMD` match across all three discs. The 6,870
  bytes at offset `0x1DA` in `MDINIT.MMD` have SHA-256
  `23f3df846b228c8de5b55cb6503318f05df1a49c5bdfe282ceecf2502ce5bc99`.
  The European release clocks Timer B and the FM effects at the PAL
  rate. `TestSmpsHardwareFrameBudget` measures the synthesizer's master
  clock after one second of output. CD audio and the PCM banks use their
  own playback rates.

## Selecting a second disc for music

The game disc supplies all ISO files. An optional second retail disc supplies
only the Red Book track lengths and samples. Its check has a separate
`soniccd-soundtrack-check.json` record. The transport falls back to the game
disc on a failed read, drops the old chunk and checks the new track length
before resuming. No disc name or preference enters the game's replay identity.

The 34 track numbers from `MusID_ProtoWarp` through `MusID_Ending`
(`SPX.asm:2530-2597`) match the words at offset `0x1840` in each
`SPX___.BIN`. The command catalogue therefore works for all three.
`SPCmd_LoadTimeAttack` (`SPX.asm:1349-1356`) chooses a different cue
by region. The Time Attack menu takes that choice from the music disc.
The regular D.A. Garden command still plays track 33 on every release.
Stage events such as the Stardust Speedway race still follow the game program.

The movie player reads audio and pictures together from the game disc.
The USA `OPN.STM` contains 6,843 sectors against 6,768 on Japan and Europe.
The two USA endings each contain 18,618 sectors. The Japanese and European
endings contain 16,500 for `BADEND.STM` and 16,650 for `GOODEND.STM`.
Substituting PCM packets by index could put the end of the song about
28 seconds away from the end of the picture. Sound Test plays the separate
CD tracks 34 and 35 from the chosen music disc.

`TestCdRegionalMedia.soundtrackFollowsTheChosenDiscWithoutChangingTheGame`
checks all six pairings. It compares lengths and a frame from every track
with the music disc, compares mixed samples, and checks pause, rewind,
loop and end positions. The launch rate, stage fingerprint, FM clock and
movie file still match the game disc. The same test exercises missing and
altered media and checks that closing the game restores the previous rate.

## Coverage and limits

`TestCdDiscLocatorMessages` checks the setup probe, explicit file selection
and refusal of incomplete or altered media. `TestCdRegionalMedia` opens
multiple discs together, checks the [stage matrix](levels/scd-stages.md#japanese-and-european-releases),
initial save, Time Attack, CD audio and title, and runs the opening and both
endings. `TestCdRegionalPlay` launches all three releases through the player
host, starts a campaign, moves the player and exercises the act-clear
handoff and pause controls. Japan and Europe require A, B and C together
to restart from pause. X, Y and Z cannot replace any of them. The USA
disc accepts A alone. A single-disc check exercises entry and
repeat contact in the Quartz Quadrant 1 roll tunnel. The other tests play
all three ordinary demos on each regional disc. A separate case submits the three Palmtree Panic stage
results to the Japanese save routine. Continue opens Collision Chaos
on the European and USA releases with that save. The tests also check
that an explicit clock override survives opening and closing the disc.
`TestCdRegionalSpecialStages` covers all eight special stages, both
special stage demos and the results tally.

I compared the European CHD with the split CUE/BIN set. All 35 tracks
had the same layout and frame hashes. All 127 files in `CdNativeFile`
matched byte for byte. Both images matched the European retail record
(Redump 8302). I pointed `roms.soniccd` at the CHD for a headless player
session. The game ran at 50 Hz and saved progress. After I called the
act-clear routine in Palmtree Panic act 1, the game loaded act 2.
Closing the game restored the host's 60 Hz setting.

To run the single-disc tests on a CHD, set `-Dsoniccd.disc.path` to the image and
leave `-Dsoniccd.media.root` unset. The media root takes precedence and
selects its USA disc. `TestCdDiscCheckRecord` verifies that reopening an
unchanged CHD reuses the checked identity and preserves the release.
In 0.9 that check, the Quartz Quadrant tunnel check and both donated
Data Select cases passed on each CHD. `TestMenuSetupGuide` uses synthetic
files to check that scanning a folder and importing files in a different
order both prefer the USA release and leave a saved selection alone
unless the player agrees to replace it.

For a visual check I compared frame 1800 of the local Japanese and
European title captures with up to 720 title draws from a silent
`GameplayCaptureSession`. I used software EGL, `RAW_RGB`, `LIMITED`,
the sprite scanline limit and the middle 256 × 224 pixels of a 320 × 224
picture. All 57,344 pixels matched at title frame 187 for Japan and 505
for Europe. European frame 1500 matched title frame 205, 300 draws earlier.
This checks the pictures and the interval between them. Startup time is
still unmeasured.

The sound check used the no-device backend at 48 kHz. The jump effect
produced identical FM samples on the USA and Japanese discs and different
samples on the European disc. The extra-life PCM effect had the same peak
on all three. This checks the playback path. It does not establish native
mix levels.

The [stage matrix](levels/scd-stages.md#japanese-and-european-releases)
describes the rewind checks. Gameplay trace comparisons and measured
[load times](../../status/known-discrepancies.md#sonic-cd-hardware-timings-not-modelled)
still use USA recordings. We have no frame-by-frame or mixed-audio
comparison for a complete Japanese or European campaign.

### Ordinary stage demos

The [native probe](../../../tools/soniccd/demo_native_probe.cs) starts
the retail disc in BizHawk 2.11 and lets the title time out. It reads
the last observation of each `levelFrames` value. This matters when
the camera scroll finishes on a second video frame. The last controller
word runs the objects before `LevelStart` clears `demoMode`
(`Level_MainLoop`, Level/Main.asm:400-406). Include that update even
though the flag has cleared.

I compared the three demos in `CdFlowHarness` with the native observations
by level counter. Player coordinates including fractions, velocities,
inertia, angle, camera coordinates and ring count matched over 6,037
updates per release. Japan and Europe reached the same three end states.
The USA disc has its own recordings and different outcomes.

| Demo | Updates | Final centre in Japan and Europe | Rings |
| --- | --- | --- | --- |
| Palmtree Panic 1 | 2,025 | 5462, 363 | 22 |
| Tidal Tempest 3 | 2,006 | 2575, 1457 | 4 |
| Metallic Madness 2 | 2,006 | 7445, 703 | 12 |

`TestCdRegionalPlay` checks the three endpoints and the return to the
title. To capture the native rows, set `BIZHAWK_DLL` to the official
Linux build's `dll` directory. Set `SONICCD_MEDIA` to the folder holding
the regional CUE sets and `BIOS/`. With Mono and Roslyn available,
run `tools/soniccd/demo_native_probe.sh Europe "$OUT"` for a new output
directory, or pass `Japan` or `USA`. The probe writes `demos.csv`. It
never supplies input to the engine.

### Special stage demos

I ran the original discs from power-on in BizHawk 2.11 (Genesis Plus GX)
with the local `rehost-special/_tools/special_probe.cs` and
[`oracle_probe.cs`](../../../tools/soniccd/oracle_probe.cs). Two cold
boots per disc and route gave identical frame logs. For the attract
cycle, press Start on probe frames 599, 899 and 1199 (one-based) and
let the title time out. Each recording ran for 31,000 frames.

| Disc | Demo | First loop update | Last update | Updates including setup | UFOs left | Rings | Timer |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Japan | 1 | 12867 | 14436 | 525 | 0 | 160 | 81 |
| Japan | 6 | 19390 | 21415 | 677 | 4 | 60 | 71 |
| Europe | 1 | 10711 | 12652 | 649 | 3 | 20 | 52 |
| Europe | 6 | 16846 | 18043 | 401 | 0 | 120 | 55 |

I compared `CdSpecialStageSession` with each change of `timerFrames`
after the player spawned. All 2,252 updates matched the 13 player fields
in `TestCdSpecialStageGameplayNative`, the timer counter and the UFO
slots checked there. The session read its inputs from the selected disc.
The comparison excludes loading and time spent waiting for the fade.

Stage select gave the same player and UFO states as attract demo 1.
Use the same three Start presses. Hold Up, Down, Down, Left, Right
and B for four frames each, starting 16 frames apart. In Europe start
the sequence at 1599, hold Up again at 1899–1906 and Start at 1918–1921.
In Japan add 300 to those menu inputs. The first and last loop updates
were 2184 and 4125 in Europe, 2544 and 4113 in Japan. The European
demo ends on its recorded Start press with three UFOs left. Requiring
a perfect run here would change the outcome of the original game.

The captures use BIOS SHA-1 `4846f448160059a7da0215a5df12ca160f26dd69`
(Japan) and `f891e0ea651e2232af0c5c4cb46a0cae2ee8f356` (Europe). The
special-stage probe has SHA-256
`b606d0ac9ee13b3172f46d47c31a4815791e675c8cbcc1c5e77a1445c7206122`.
The existing `rehost-special` memory and picture dumps are for the USA
disc. The optional native tests require that release.

## Reproduce

Set `MEDIA` to a directory with `USA/`, `Japan/` and `Europe/`, each
containing one CUE and its 35 tracks. Run from the repository root.

```bash
python3 tools/soniccd/regional_stage_catalogues.py --media-root "$MEDIA" --check
python3 tools/soniccd/regional_program_catalogue.py --media-root "$MEDIA" --check
python3 tools/testing/maven_queue.py -Dmse=off \
  "-Dsoniccd.media.root=$MEDIA" \
  "-Dtest=TestCdRegional*,TestCdDiscLocatorMessages,TestCdDiscCheckRecord,TestCdMediaCheckProgress,TestMenuSetupGuide" \
  test -B
```

The three-disc tests skip without this optional media root. To run the
stage checks on one release, set `DISC` to its CHD or CUE path and leave
the media root unset.

```bash
python3 tools/testing/maven_queue.py -Dmse=off "-Dsoniccd.disc.path=$DISC" \
  -Dtest=TestQqzBackgroundSwap,TestCdSectionArt,TestCdSpecialStageProvider,TestCdAttractSpecialStages test -B
python3 tools/testing/maven_queue.py -Dmse=off "-Dsoniccd.disc.path=$DISC" \
  -Pexhaustive-audit -Dtest=TestCdStageOpeningRewind,TestCdGeneratorCampaign,TestCdStageLoadRewind test -B
```

For a single CHD or CUE, [DiscCheck](../../../tools/soniccd/DiscCheck.java) runs a fresh
check of every track and reports the release.

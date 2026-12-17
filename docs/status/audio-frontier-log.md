# Audio frontier log

Live ledger of SMPS driver-oracle comparisons and the native-PCM windows that
have a recorded first difference. The complete append-only history, including
every dated command, fixture identity and measured move through the rotation,
is the file at `origin/develop` commit `bf78856ef800dfa45594d8e349a532942614fba7`:

```
git show bf78856ef800dfa45594d8e349a532942614fba7:docs/status/audio-frontier-log.md
```

That reconciliation (2026-10-29) did not run a comparison and did not move a
frontier. Historical raw Maven and JDK 21 invocations in that file are
evidence only. Current work uses JDK 25 and `tools/testing/maven_queue.py`,
with focused selectors and the caller's absolute ROM paths.

The [reimplementation boundary](../architecture/engine-map.md#reimplementation-boundary)
governs. An open startup or service-time residual is a measured limit. It does
not authorize a 68000 or Z80 cost model, CPU or bus emulation, a fitted wait,
or a shifted capture. Model the ROM driver's algorithms and the semantic
lifecycle owners. Chip synthesis is the bounded emulation exception. The
dedicated timing-input contract grants no audio or gameplay state authority.

Comparisons at the driver-oracle tier are per driver invocation: driver-RAM
shaped track state plus the ordered YM/PSG write stream of that invocation
("ticks"), as defined by `com.openggf.tools.audio.parity`. The comparator is
validation-first and does not realign. One entry has one first divergence. A
capture failure is recorded as a capture failure, never as a parity result.
Several gates replay the reference's own dispatches through `SmpsDriver`. That
is fixture-assisted driver-core agreement, not proof that production gameplay
generated the requests.

## Active audio frontiers

| Game | Oracle / parity status | Open defect | Regression gate |
| --- | --- | --- | --- |
| Sonic 1 | Sound-test GHZ music MATCH, 14,690 ticks. Sound-test SFX MATCH, 1,967 ticks. GHZ1 gameplay v3 MATCH, 2,562 ticks. Second gameplay source MATCH, 5,257 ticks. Nine of 20 song windows match across seven IDs (`0x81`, `0x82`, `0x84`, `0x88`, `0x8A`, `0x8C`, `0x91`). | Eleven windows still differ. Most start with an override, frequency or write difference. Act Clear first differs at tick 360 and Final Zone at tick 4,647. | `TestS1ParityCommandAdmission` and the [archived comparisons](#sonic-1-per-song-windows-that-are-not-match) |
| Sonic 2 | Driver-state window rows 10,150–12,400 MATCH on state and writes, 2,198 services (`TestS2DriverStateOracle`). CPZ window MATCH, 719 ticks with writes (`TestS2CpzDriverStateOracle`). Request-aware driver comparison MATCH, 698 ticks, when the explicit ROM and BK2 properties are set (`TestS2RequestAwareOracleRawStream`). | The 1-up restore window is measurement-only. `TestS2OneUpRestoreDriverStateOracle` prints the comparison and rejects an invalid report; it does not pin MATCH. The 2026-09-07 history recorded state at tick 2,880 (`PSG1.volFlutter`) and writes at tick 0. Re-measure before treating those ticks as current. | The MATCH assertions above. A move in either direction is a frontier change. |
| Sonic 3 & Knuckles | Full AIZ1 intro oracle is pinned, not green. Native PCM title-start is a separate tier: the last recorded window (2026-10-17) matched stereo frames 0–42 and differed at packet 43. | Service 2,409, `MUS_PSG1.overridden`, reference `true`, engine `false`. PCM residual owners named in that entry: cold boot before `Title_Screen`, the interrupt-masked decompression span, and Z80 service time inside the frame. Native's four 68k power-on PSG writes stay unmatched. | `TestS3kOracleRequestSidecarWiring#theFullOraclePinsTheNextSfxWriteFrontier` (service 2,409). Service stream MATCH through 1,690 is `theServiceStreamMatchesThroughCollapseAdmission`. |
| Sonic CD | No SMPS driver-oracle row has been recorded in this log. CD audio checks live with the CD tests, including `TestCdPcmDriverNative` (parsed notes and streaming state against native PRG-RAM). | None recorded here. A measured CD driver frontier belongs in [Recent entries](#recent-entries-post-rotation). | Add a pin in the same change as the log entry. Do not infer coverage from the CD playback tests. |

### Sonic 1 per-song windows that are not MATCH

These are the eleven remaining windows from the December rerun. The
archived `S1RunWindowPins` at `4dc3f63510` predates the improvements
to extra life and Final Zone. Its two old assertions fail on this rerun.

| Song | Window | Pinned first difference |
| --- | --- | --- |
| `0x87` invincibility | `w015-id87` | tick 0, `PSG3.overridden`, reference true, engine false |
| `0x83` Marble | `w016-id83` | tick 0, `PSG1.overridden`, reference true, engine false |
| `0x85` Spring Yard | `w030-id85` | tick 0, `PSG1.base_frequency`, reference 922, engine 854 |
| `0x84` Star Light, interrupted by a 1-up | `w059-id84` | tick 0, `GLOBAL.fade_active`, reference true, engine false |
| `0x8E` act clear | `w062-id8E`, `w072-id8E` | tick 360, `GLOBAL.tempo_timeout`, reference 1, engine 2 |
| `0x86` Scrap Brain | `w076-id86` | tick 0, missing YM2612 write (port 1, register 177, value 53) |
| `0x86` Scrap Brain | `w080-id86` | tick 0, `PSG1.overridden`, reference true, engine false |
| `0x92` Drowning | `w077-id92` | tick 0, `FM5.overridden`, reference true, engine false |
| `0x8D` Final Zone | `w081-id8D` | tick 4,647, `GLOBAL.tempo_timeout`, reference 255, engine 0 |
| `0x8B` ending | `w082-id8B` | tick 0, YM2612 write order differs |

`0x84` also has a later window, `w061-id84`, at MATCH. `0x81` Green Hill,
`0x82` Labyrinth, `0x8A` title (72 ticks) and `0x91` credits are MATCH in every
archived window of those songs. `0x8C` Boss and `0x88` Extra Life match.

The 2026-09-07 S1/S2 entries closed two live-path gaps: the 1-up restore
resends each playing FM voice, and new SFX are refused through the jingle and
its fade-in. Those entries did not turn the S2 1-up driver-state window into
a MATCH gate. `TestS1OneUpRestoreRom`, `TestS2OneUpRestoreRom` and
`OneUpRestoreLivePathSupport` cover the live path. The historical file records
three latch cases that entry left unmodelled; confirm
`docs/status/known-discrepancies.md` before treating them as still open.

### Sonic 3 & Knuckles tiers

The service-2,409 pin is the driver-oracle gate. It is capture-adapter
accuracy for the diagnostic ring dispatch (`zPlaySound_CheckRing` selecting
the alternating ring programs). The 2026-09-05 entry said the live
presentation still lacked the three-slot mailbox cycle; read that entry in
the historical file before claiming the live path has since gained it.

The native-PCM title measurement is not a JUnit pin. At
`bf78856ef800dfa45594d8e349a532942614fba7` the last recorded result is still
the 2026-10-17 entry: stereo frames 0–31,655 (rows 0–42) equal, first
difference at stereo frame 31,656 (packet 43, sample 11), native `(0, 0)`
against engine `(1, 1)`, the engine's SEGA PCM onset. Native's onset in that
capture is row 63, sample 504. Presentation cadence (one NTSC hardware frame
per presentation) was corrected in the same week and is not the open PCM
defect. Do not fit the residual with a CPU cost model.

The [December Sonic 2 recheck](#2026-12-16--sonic-2-extra-life-note-cutoffs-and-psg-tones)
supersedes the historical extra-life ticks above. The retired song
comparison and the live return to Emerald Hill have separate results.

## Regression gates

This table preserves the original comparison names. Several of those
tests and their recordings have since left the main tree. For the
archived Sonic 1 comparisons use the [December reproduction notes](#2026-12-16--sonic-1-command-replay).
The current main suite runs the focused command checks.

| Gate | Holds |
| --- | --- |
| `TestS1SoundTestMusicAudioDriverOracle` | GHZ sound-test music, 14,690 ticks, MATCH |
| `TestS1SoundTestSfxAudioDriverOracle` | Sound-test SFX, 1,967 ticks, MATCH |
| `TestS1GameplayAudioDriverOracle` | `s1-gameplay-ghz1-reference.v3`, 2,562 ticks, MATCH |
| `TestS1GameplayRun2AudioDriverOracle` | Second GHZ1 gameplay source, 5,257 ticks, MATCH |
| `TestS1ParityCommandAdmission` | Reject ordinary and special effects during the 1-up and exercise the live global stop in the diagnostic host. |
| Archived `TestS1RunWindowAudioDriverOracle` | Twenty per-song windows with two changed outcomes since the historical pins. |
| `TestS2DriverStateOracle` | Rows 10,150–12,400, 2,198 services, MATCH |
| `TestS2CpzDriverStateOracle` | CPZ window, 719 ticks with writes, MATCH |
| `TestS2RequestAwareOracleRawStream` | 698 driver ticks, MATCH, when the ROM and BK2 paths are supplied |
| `TestS3kOracleRequestSidecarWiring` | Full oracle `TRACK_STATE_MISMATCH` at service 2,409; stream MATCH through service 1,690 |

**Historical inventory.** The tests and paths in the original description
above refer to `4dc3f63510`. The 11 December test reduction removed
the driver comparisons. The [December measurements](#2026-12-15--s1-and-s2-driver-windows-against-07)
use that source against the version under test.

Update this ledger in the same change that moves a pin. A green window that
regresses, or a red window that moves in either direction, is a frontier
change.

### 2026-12-15 — S1 and S2 driver windows against 0.7

- Compared `0a3cd48887b41eee9c6cafcf8de07c0c9e389530` on `develop`
  with `v0.7.20261105` on JDK 25. Restored the missing test sources
  from `4dc3f63510` in an isolated checkout. See the [release audit](../architecture/audits/2026-12-15-develop-release-readiness.md#audio-controls).
- Used the 98 verified files from `external-fixtures-v1.json`, including
  `s1-complete-run` and the S2 CPZ and one-up windows. Ran
  `python3 tools/testing/maven_queue.py -Dmse=off -Paudio-reference "-Dopenggf.audio.fixtures=$FIXTURES" test`.
  Both selections passed 282 cases. The reduced profile alone has two.
- All 25 measurement lines matched across builds. S1 matched eight
  windows of 20. First difference in `w015-id87` at tick 0 on
  `PSG3.overridden`, reference true, engine false. S2 CPZ matched
  719 ticks with writes. In `w20107-23600` the first write differed at
  tick 0, row 20,114, expected `ym0[0x28]=0x6` and got `ym0[0xb0]=0x8`.
  State alone first differed at tick 2,880, row 22,997, on `PSG1.volFlutter`,
  reference 6, engine 7.
- No pin moved. The restored `-Paudio-stress` comparator also passed its
  434,417-frame streaming check on a 32 MiB heap. No new native PCM window
  or listening result.
- On the packaged `0a3cd48887` engine, both live FM switch directions gave
  identical samples for blocks of one, 512 and 26,460 stereo frames. The
  LFO chord reached the 500 ms warm-up limit at two of four tested ages
  in each direction. The 20 ms mix had 0.754 to 0.913 of the sustained
  destination's RMS. Check that interval in listening tests. The
  [method and bounds](../architecture/audits/2026-12-15-develop-release-readiness.md#audio-controls)
  distinguish the transient from the settled tail.
- Recovered all 13 earlier `TestSonic2SoundRequestPipeline` checks on
  `99786869cf`. After #786 I supplied zero for the new voice-table
  pointer in three initialisation calls and two snapshots. The same
  13 cases passed on `e3fa9246e4` and `d39dffefeb` with unchanged
  assertions. These supplement the three new cases and say nothing
  about audible output.

## Where the comparisons live

| Tier | Code | Reference material |
| --- | --- | --- |
| S1 driver oracle | `com.openggf.tools.audio.parity` | External fixture root `audio/parity/s1/`, including `s1-soundtest-ghz-reference.v1.jsonl.gz`, `s1-soundtest-sfx-reference.v1.jsonl.gz`, the two GHZ1 gameplay references, and `runs/` |
| S2 driver oracle | `com.openggf.tools.audio.parity.s2` | Committed S2 driver-state and request windows consumed by the S2 oracle tests |
| S3K driver oracle | `com.openggf.tools.audio.parity.s3k` | `audio/parity/s3k/s3k-aiz1-intro-reference-v2.jsonl.gz` and its metadata sidecar |
| Native PCM window | `GameplayCaptureTool --audio --native-pcm` and `tools/audio/compare_native_pcm_window.py` | TraceChaser `--final-pcm-window` output. The comparator applies no shift, tolerance, or normalisation. A capture that does not replay the native prefix is exploratory |

Tag `audio-reference` marks these oracles. A missing ROM skips the ROM-gated
ones; a skip is not a pass and not a frontier move. Run them through
`python3 tools/testing/maven_queue.py -Dmse=off` with the focused `-Dtest`
selector. Do not quote a result from a JDK other than 25.

The historical file remains the place to read a dated command, a fixture
digest, or why a frontier moved on a particular day. This page is the current
pin. If they disagree, the test source wins, and this page is updated to match
it in the same change.

## Sonic 2 extra-life restore on 16 December 2026

On `acc9650853725f66aa8cbbafdcc04da42b338b48` plus the service change,
use REV01 and Java 25. Run
`python3 tools/testing/maven_queue.py -Dmse=off -Pfull-suite -Dtest=TestSonic2OneUpService test`.
This tests the live driver. The archived song-only helper does not
provide the saved voice stack that this path needs.

The comparison used the historical
`s2-driver-state-w20107-23600.reference-v2.jsonl.gz`, SHA-256
`1fa3d0bdb032b0f23d84d807833878b0ea6cd491830e408d28e0a8c8315bf786`.
Start Emerald Hill, play the 1-up, omit unrelated sound effects and
compare from the jingle's E4 command. Exclude YM $2A sample writes.

* `cfFadeInToPrevious` (s2.sounddriver.asm:3084-3095,3150-3163) replaces
  the jingle in the same service. On 23201 and 23202 the live driver
  issued 8 and 153 writes. It now matches all 134 and 20, including
  their order. The resumed tracks first advance on 23202.
* Both production entry paths agree for all 399 observed services on
  positions and durations for the nine represented tracks, tempo,
  fade steps, wait, active flag and DAC mute. The initial music-only
  comparison had 159 differing write groups, starting at 23214.
* `zUpdateFadeIn` (s2.sounddriver.asm:2725-2745) finishes two waits
  after the last volume step. Independent ring requests from a common
  saved state were refused at +120 and played on the left at +121.
  Pausing consumes neither the wait nor the release. These requests
  are controls derived from the driver listing. They are absent from
  the historical window.
* Got Emerald uses FM6 where Emerald Hill uses DAC. Both restore their
  own selection.

### Fade writes and repeated awards

`zUpdateFadeIn` (s2.sounddriver.asm:2725-2780) uses the PSG track
volume directly. At 23214 the held envelope hid the final $FF write
on PSG3. With the direct volume path, both music requests now match
all 1,800 ordered non-sample writes across 23201–23379. The control
that omits effects retains 134 differing groups starting at 23380.

I replayed the original movie from power-on on REV01 and checked the
accepted requests against all 124 effect markers and 3,484 recorded
driver images. Replaying all 127 transferred commands, or just adding
the eight effects in the restore interval to the music test, matched
all 399 services and all 3,091 ordered writes excluding YM $2A. Removing
the effects reproduced the same 134 differences. The combined check
on `67b53048a6` with the fade changes also includes the note-fill and
tone-pointer corrections. All 209 post-admission jingle services match.
That comparison still differed at admission and on 39 earlier services.
The follow-up below covers those groups. Both checks exclude PCM, PAL
timing and audio output devices.

For a repeated award, `zUpdateEverything` (s2.sounddriver.asm:411-429)
processes the old fade before the music backup. `cfFadeInToPrevious`
(s2.sounddriver.asm:3084-3155) keeps its remaining wait. The recording
has only one award. The extra production controls in
`TestSonic2OneUpService` start a second award at +1, +2 and +3. All
three save 39 steps left with waits of 2, 1 and 0. The next restore
starts 40 steps with that wait. The controls also cover failure during
the write and retry from the saved state. A repeated award over silence
remains a separate check.

### Driver entry and the original effect requests

The [complete follow-up](../../tools/audio/README.md#sonic-2-extra-life-and-effect-requests)
uses `6264635d74` with the effect and load changes. The original REV01 movie has SHA-256
`e850798f882b8c580aad148bc97cb50f260cae1d336dd649fe2f4dfae6796aa5`.
The source is a power-on run through 23,600. The observer keeps accepted
music and effect transfers, including slot and order. The 127 inputs
are 124 effects and three music requests. None of the comparison
registers or driver images are input to the player.

* `cfChangePSGVolume` (s2.sounddriver.asm:3243-3246) changes track
  attenuation. It leaves the port alone until the next volume service.
  Writing immediately produced two extra values on both 22,169 and 22,583.
* `zPlaySound_CheckSpindash` (s2.sounddriver.asm:2152-2175) picks the
  displacement applied to each new track header. Keeping that value
  with the accepted request fixes the other 37 earlier services.
  `TestSonic2OneUpService` covers retry after abort as well as two
  successive charges.
* `zBGMLoad` (s2.sounddriver.asm:1738-1739) enters initialization for
  the immediate jingle too. Release effects in channel order and apply
  the 202 silence writes, including the descending part pairs in
  `zFMSilenceAll` (s2.sounddriver.asm:2518-2540). At 22,991 the live
  driver originally emitted 229 writes. The corrected 431 now agree in
  order and value.

All 20,874 non-sample writes match across all 3,484 services. This
includes the initial 202 writes at 20,107, six quiet load services,
2,874 ordinary services, the jingle admission, 209 jingle services and
399 restore services. The observer records the initial group even when
no song track exists. Dropping the effects still serves as a separate
negative control. Command-only playback does not carry the live request
state. Other recordings, PAL, DAC samples and device output need separate
comparisons. This excludes 367,612 sample writes and 117 residual
writes counted outside the completed groups. Five synthetic checks
reject incomplete coverage, missing input or reordered writes.

## Recent entries (post-rotation)

### 2026-12-16 — Sonic 1 command replay

I reran the comparisons on Java 25 with REV01 on
`acc9650853725f66aa8cbbafdcc04da42b338b48` plus the command host
changes. Run `python3 tools/testing/maven_queue.py -Dmse=off -Pfull-suite -Dtest=TestS1ParityCommandAdmission test`
for the two direct checks. Both failed before the change.

* In `w058-id88` the recording observes sound requests at entry to
  `Sound_PlaySFX` (s1.sounddriver.asm:978-979) and
  `Sound_PlaySpecial` (s1.sounddriver.asm:1118-1119). The 1-up can
  still refuse the request. Applying the live rule removed the PSG1
  override difference at 34. All 210 services and 522 writes match.
* In `w081-id8D` the global stop at 4,646 used to write 239 times.
  `StopAllSound` (s1.sounddriver.asm:1461-1482) clears the driver
  before silencing the channels. The live stop program gives all 36
  expected writes. Across 4,671 services all 20,024 writes, requests
  and track states match. In the last 24 silent services the reference
  tempo counts down from 255 to 232. The stopped engine has no song
  sequencer and reports zero.
* In `w062-id8E` and `w072-id8E` all track states and chip writes
  match. At 360 the timer falls from 3 to 1 on the recording and to 2
  in the engine. `UpdateMusic` (s1.sounddriver.asm:169-176) counts
  once per invocation. Each recorded sample spans two emulator frames.
  An earlier probe in `d617f1e1fb` counted two invocations in that
  interval. These recordings omit that count. I left timing unchanged.

To repeat the larger check in a disposable tree, use the five archived
Sonic 1 oracle classes in the table above, `S1RunWindowPins` and
`TestS1OneUpRestoreRom` from `4dc3f63510`. Use the matching
`audio/parity/s1/` files from `718c3311f2^` under a separate fixture
root and verify their byte counts and SHA-256 values against
`external-fixtures-v1.json`. Include the audio-reference tests in
the queued selection. The four non-window comparisons and 18 other
window outcomes did not move. No historical pins were edited.

Prepend measurements here, newest first. The rotation itself measured nothing.

### 2026-12-16 — Sonic 2 extra life, note cutoffs and PSG tones

I used Java 25 and REV01 on `acc9650853725f66aa8cbbafdcc04da42b338b48`
plus the driver and table changes. The live regression selection is
`python3 tools/testing/maven_queue.py -Dmse=off -Pfull-suite -Dtest=TestSonic2NoteFill,TestSmpsInstrumentParsing test`.
The old comparison needs the archived test and the `audio/parity/s2/`
files from before fixture retirement. Verify the compressed
`s2-driver-state-w20107-23600.reference-v2.jsonl.gz` against
`1fa3d0bdb032b0f23d84d807833878b0ea6cd491830e408d28e0a8c8315bf786`.
Service zero has no song. Paired tick zero is service one.

* On row 22997 the old player wrote PSG `$9A`. The reference and the
  corrected player release FM channels 0, 1 and 4, write PSG `$9F` and
  write nothing on 22998. `zNoteFillUpdate` (s2.sounddriver.asm:968-979)
  consumes a continuing pass even if tempo held the duration. A tie
  keeps the remaining fill unless a command reloads it. It suppresses
  the FM key-off only. Both tracks rest on expiry.
* The next discrepancy at 23065 came from reading tones 5 and 6 in
  storage order. Stock music and effects now follow `zPSG_EnvTbl`
  (s2.sounddriver.asm:3725-3764). I checked all 13 pointers against
  the decoded drivers for REV01 and REV00. Failure to decode a stock
  driver now stops loader creation. The original catch hid the failure
  behind an empty envelope table.
* In device-free playback of Emerald Hill followed by the 1-up, all
  210 jingle services now match the compared state. All 1,080 active
  FM and PSG observations also agree on fill and rest. All 209 write
  groups **after** admission match up to the restore. Admission still
  gives 175 writes against 431 at 22991. The music-only stimulus leaves
  out two effects playing on the recording.
* In the archived song comparison, state differences fell from 490 to
  399 of 3,483 paired ticks. The first is now tick 3,084, row 23201,
  `currentTempo`, reference `$9E`, engine `$CD`. That helper stays on the
  retired jingle. Including writes, 2,144 ticks differ, down from 2,323.
  The first remains tick zero. CPZ still matches all 719 paired write
  groups and 720 states.

The live restore is a separate measurement. At this revision it issues
8 writes against 134 on the restore service and 153 against 20 on the
next. The following 398 active-song states agree. There is no change
here to the timing of the restore. No PCM or listening check is implied.

### Entry template

```markdown
### YYYY-MM-DD — <S1|S2|S3K|Sonic CD>: <what moved, or the first difference>

- **Commit:** `<full sha>` on `<branch>`.
- **Fixture:** path under the audio parity fixtures, or `none` for an uncommitted PCM window, plus the movie name.
- **Command:** the queued command (`python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=…" test`) or the capture command. JDK 25. No machine-local paths.
- **Result:** `MATCH` over N ticks, or the first divergence (tick, role, field, reference, engine). A capture failure is not a parity result.
- **Notes:** the ROM routine that owns the difference, or the residual that stayed open. Say whether a pin in the table above moved.
```

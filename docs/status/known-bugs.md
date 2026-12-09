# Known Bugs and Unfinished Work (Engine-Wide)

> **Canonical ledger.** This is the only open-bug list; trace frontiers live in
> [trace-frontier-log.md](trace-frontier-log.md) and S3K bug write-ups in
> [s3k-known-bugs.md](s3k-known-bugs.md). The former `bug-list.md` (S2) and `s3k-bug-list.md`
> (AIZ, 2026-03-25) working lists were folded in here on 2026-08-28 and deleted.

This document tracks **bugs**, incomplete implementations, and known parity gaps that we intend to fix but haven't addressed yet. Entries here are *not* intentional — they're acknowledged problems with a plan (or hope) of eventual resolution.

OpenGGF has no deliberate engine-wide differences. [Known discrepancies](known-discrepancies.md)
must be limited to hardware OpenGGF does not emulate, such as CPU lag. The Sonic CD
entries have been audited against this rule and identify engine features
explicitly as features. The Sonic 1, Sonic 2, Knuckles in Sonic 2 and
[S3K entries](../S3K_KNOWN_DISCREPANCIES.md) predate the rule and still need
the same audit.

Entries should include:
- **Location** — the file(s) where the bug lives, if known
- **Symptom** — what goes wrong and where you can observe it (test name, trace frame, manual repro)
- **Suspected cause** — best current theory, with ROM/disasm references when relevant
- **Removal condition** — what needs to be true for this entry to be deleted

---

## Sonic 1 debug placement coverage

- **Location** — The cartridge's per-zone `DebugList` and the level placement
  provider.
- **Symptom** — The Green Hill giant ball (`Obj19`, $19) is selectable in
  both retail revisions. That row has no level placement factory.
  Some other rows have incomplete cursor art, and the debug HUD and the
  special-stage debug path are unimplemented.
- **ROM behavior** — `DebugList` (_incObj/DebugMode.asm:371-414) includes
  the ball. `Debug_ChgItem` (_incObj/DebugMode.asm:262-310) copies the
  selected ID and subtype into an ordinary object slot. `Debug_Init`
  (_incObj/DebugMode.asm:20-36) masks the background camera Y when enabling
  placement.
- **Related slow-motion cheat** — `Tit_ActivateCheat` (sonic.asm:2112-2128)
  also sets `f_slomocheat` from the overseas title C count. Its title flag
  write belongs to [PR #544](https://git.openggf.com/OpenGGF/OpenGGF/pulls/544).
  The pause loop that consumes it, `PauseGame` (_inc/PauseGame.asm:21-40),
  belongs to the discrepancy audit's gap #8 (pause cheats).
- **Removal condition** — Add the ball factory, use the corresponding
  mapping and tile word for each preview and qualify the remaining
  camera, HUD and special-stage behavior.

## Sonic CD debug placement coverage

- **Location** — The Sonic CD per-payload debug catalogues and stage-scoped
  object registry.
- **Symptom** — These selectable rows have no factory in their stage: Tidal
  Tempest Act 1 Present (`R41A`) breakable block $50, and Stardust Speedway
  Act 3 Good and Bad Future (`R73C`, `R73D`) hologram $27. Palmtree Panic Act 1
  Bad Future (`R11D`) also has a count that includes a row beginning at the
  following instruction, read as object $45 with an invalid mapping pointer.
  Some previews use level-start art for tiles that later section cues replace.
  The debug HUD and the spawned object's raw initial mapping frame are
  unimplemented.
- **ROM behavior** — `UpdateDebugMode` (Level/Debug Mode.asm:51-109)
  reads the count, object ID, mapping, subtype bytes, frame and flips from the
  active stage program. `DebugObjects` (r4/debug_objects_1a.asm:3-6) and
  `DebugObjects` (r7/debug_objects_3.asm:3-11) list the block and hologram.
- **Removal condition** — Host the missing stage factories, qualify the
  native HUD and mapping frame, and reproduce the loaded section art in the
  preview. Preserve the retail R11D row without dereferencing its invalid
  mapping in the host.

## Sonic CD recordings from the hub

- **Symptom** — The Sonic CD card offers Start and Game Setup. Its Playback
  action is pending hosted playback support.
- **Blocker** — The hub's `tryOpenUserRecordingMenuForSelectedGame` requires a
  Stock entry. `GameplayTeamBootstrapContext.restartRecording` opens a
  cartridge through `RomManager`, whose legacy game lookup maps `scd` to
  Sonic 2. The visual trace path filters for cartridge codes in `TraceCatalog`
  and launches through the Stock-only `MasterTitleScreen.selectEntry`.
  `CdHostedMedia.levelOfTrace` and `declareRunPastTrace` serve the offline
  `HostedTraceCapture` path.
- **Removal condition** — The shared browser can discover a Sonic CD recording
  and start playback with the verified disc and the recorded stage program.

## S1, S2 and KiS2 pause cheats

- **Location** — The native pause loop. Sonic 1 sets its title slow-motion
  flag. Sonic 2 and Knuckles in Sonic 2 set the adjacent slow-motion byte
  with level select.
- **Symptom** — The unlocked flag has no native Pause+A, held B or C-edge
  consumer.
- **ROM behavior** — `PauseGame` (_inc/PauseGame.asm:21-45) and the Sonic 2
  pause loop (s2.asm:1598-1621) use A to exit to title, B to run slowly and C
  to advance one frame while paused.
- **Removal condition** — Connect the native pause loop to the unlock and
  verify title exit, held B and C-edge advance.

## S1 Japanese title credits cheat

- **Location** — `Tit_ActivateCheat` and `LevSel_SelectionMade`
  (sonic.asm:2112-2130, 2208-2221).
- **Symptom** — The domestic title plays the confirmation chime for the
  hidden-credits C count. The credits unlock and the $9E/$9F sound-test
  exits to the ending and credits are still absent.
- **Removal condition** — Carry the credits flag to the level-select screen
  and qualify both sound-test exits from the domestic title.

## S2 15-continue sound-test music latch

- **Location** — `CheckCheats` (s2.asm:12899-12912), shipped `fixBugs=0`.
- **Symptom** — The final sound-test value plays Oil Ocean. The code queues
  the malformed continue-jingle request that can hold the track until
  reset on the cartridge. The engine releases an unrecognized request at
  dispatch, so later requests can still play.
- **Removal condition** — Reproduce the request lifetime through the native
  audio mailbox and qualify later sound and music requests against the ROM.

## S2 debug placement object and gate coverage

- **Location** — Sonic 2 placement catalogue and runtime object factories.
- **Symptom** — The OOZ Ball ($46), Rotating Rings ($73) and Bomb Prize ($D3)
  remain selectable, but C cannot admit them into the live object table.
  Some rows have no preview from the resident object sheets. The retail
  two-player host does not dispatch native placement. The runtime prepares
  the cursor on the `Obj01_Control` B edge (s2.asm:36223-36230), one object
  dispatch before `Debug_Init` (s2.asm:88592-88611), and does not explicitly
  mask the background camera Y in that routine. Obj7D's end-point bonus
  initializer and its placement gate have no production owner
  (`Obj7D_Init`, s2.asm:44986-45004).
- **ROM behavior** — `Debug_SpawnObject` (s2.asm:88759-88786) admits these IDs
  through the ordinary slot allocator. Obj46 (s2.asm:50647-50848) owns a ball
  and pressure spring. Obj73 (s2.asm:55464-55625) claims a rotating chain of
  solid pieces. ObjD3 (s2.asm:58832-58886) normally depends on parent-owned
  prize state, which raw debug allocation omits. The game also reads
  `Debug_placement_mode` from individual object, results and scroll routines.
- **Removal condition** — Provide bounded lifetimes and previews for these
  rows, exercise each active-placement gate and qualify the cases with native
  input, including allocation exhaustion and two-player entry.

## S2 and KiS2 debug cheat HUD

- **Location** — The single-player level HUD while the debug cheat is armed,
  including normal movement before B and after leaving placement.
- **Symptom** — ROM mode still shows the standard score and time. The
  engine free-fly coordinate view groups X/Y per actor and keeps regular
  time, so it cannot represent the cartridge's readout as-is.
- **ROM behavior** — `HudUpdate` (s2.asm:87867-87874) tests
  `Debug_mode_flag`; `loc_40E9A` (s2.asm:87961-87980) calls `HudDb_XY` and
  draws `Sprite_count` in the seconds field. `HudDb_XY` and `HudDb_XY2`
  (s2.asm:88237-88266) interleave the player's and camera's hexadecimal
  nibbles, with X on the first line and Y on the second. KiS2's chip
  revision `c336fede` reaches the same HUD branch from its debug flag.
- **Removal condition** — Select the native HUD from the armed flag and
  take the sprite count from the native sprite-table submission. Verify
  digit order and the counter with placement active and inactive.

## Sonic 2 preloaded object art outside native PLC slot views

- **Location** — `Sonic2ObjectArtProvider` builds independent object sheets
  for the signpost, capsule, and several boss composites at level load.
- **Symptom** — these sheets can be sampled while the corresponding native
  cue is still pending. Their renderer patterns also do not track writes
  into the same slots through another cue.
- **ROM behavior** — `LoadPLC` and `LoadPLC2` (s2.asm:2047-2124) submit or
  replace descriptors. `ProcessDPLC` and `ProcessDPLC2` (s2.asm:2202-2250)
  write the serviced tiles and leave all other tiles readable at their
  preceding values.
- **Removal condition** — audit each sheet's consumers and native tile
  ranges. For any observable overlap or early reader, project the serviced
  range into its mapping and check before, during and after service.

## S2 and KiS2 special-stage results rewind

- **Location** — `GameLoopSpecialStageLifecycle` and `Sonic2SpecialStageResultsScreen`.
- **Symptom** — rewind can replay the live half-pipe, while the results card
  and its tally have no results-mode rewind owner.
- **Scope** — the live-stage snapshot retains the ring words and admitted ring
  total used to select Obj6F's ordinary or perfect path
  (`SpecialStage`, s2.asm:6740-6746; `Obj6F_TallyScore`, s2.asm:28395-28414).
  KiS2's split-name message snapshots cover only the message state.
- **Removal condition** — rewind across results frames restores score,
  countdowns, routine, message state and the phase of the V-int sound gate,
  including a repeatable return to the level.

## S2 and KiS2 special-stage results timing before and after the tally

- **Location** — `Sonic2SpecialStageProvider` and `Sonic2SpecialStageResultsScreen`.
- **Symptom** — Obj6F's results scans advance the inherited object V-int clock.
  The preceding half-pipe loop does not yet count every admitted wait into
  that inherited phase. Ordinary and stock Super-message results publish
  completion on the timer-expiry pass.
- **ROM behavior** — `VintRet` (s2.asm:507-510) advances the same longword
  through the `SpecialStage` wait (s2.asm:6695-6703) and Obj6F results loop
  (s2.asm:6797-6805). `Obj6F_TimedDisplay` (s2.asm:28367-28373) selects
  `Obj6F_DisplayOnly` (s2.asm:28427-28429), which sets the level-inactive
  flag on the following object pass.
- **Removal condition** — the carry into results accounts for the represented
  half-pipe waits, and ordinary and Super-message exits match the separate
  display-only pass.

## S2 game-over host fade stops music before the destination owns audio

- **Location** — `GameLoopGameOverExit.startToBlack`.
- **Symptom** — the shared host fade issues a plain music stop before opening
  the destination. Under a compressed load, this stop can precede an older
  mailbox play when the queues resume.
- **ROM behavior** — `Obj39_Dismiss` (s2.asm:27737-27748) selects Continue or
  SEGA. `ContinueScreen` (s2.asm:10319-10329) begins its fade without issuing
  a stop. `SegaScreen` (s2.asm:4095-4099) submits `MusID_Stop` through
  `PlayMusic` before its own fade.
- **Removal condition** — the destination owns the game-over handoff's fade
  and audio entry. Continue adds no stop and the SEGA fade services only the
  destination's native mailbox stop.

## S2 compressed music loads suspend the V-int mailbox transfer

- **Location** — `AudioPresentationProducer` gates the whole
  `Sonic2SoundRequestService` on `SmpsDriverSession.blocksForwardRequestConsumption()`.
- **Symptom** — the producer holds the 68K-side transfer while Saxman is
  pending. A stop submitted to `Music0` stays there until release, so another
  `PlayMusic` write can go to `Music1` even after a service boundary. Transfers
  from `SFX0` and `SFX1` to free Z80 queue slots are also held.
- **ROM behavior** — `zPlaySoundByIndex` (s2.sounddriver.asm:1555-1567) sets
  `QueueToPlay` to `$80`. `zBGMLoad` (s2.sounddriver.asm:1738-1739,1780-1804)
  calls `zInitMusicPlayback` (s2.sounddriver.asm:2624-2629), which restores
  `$80` before Saxman. V-int still calls `sndDriverInput`, including via
  `Do_ControllerPal` (s2.asm:1153-1173). It can clear `Music0` and place
  `$FD` in `QueueToPlay` during the load, and transfer SFX into free slots
  (`sndDriverInput`, s2.asm:1270-1332). The driver dispatches the stop after
  the synchronous song load returns.
- **Removal condition** — V-int transfers run during a pending compressed load
  using the native destination-slot checks, while driver dispatch still waits
  for load completion. A ROM-backed check covers both transfer and dispatch.

## S2 song loads leave the mailbox voice-table pointer clear

- **Location** — `Sonic2SoundRequestPipeline.onMusicPlaybackInitialized` clears
  `voiceTablePointer`. The mailbox can write it through the slot-3 alias, but
  the engine never installs the pointer from the song header.
- **Symptom** — after a song load, a request still in `Music1` can be consumed
  by the fourth SFX transfer even when the shipped song would protect it with
  a nonzero pointer low byte.
- **ROM behavior** — `zBGMLoad` (s2.sounddriver.asm:1804-1810) copies the
  first two header bytes to `VoiceTblPtr` for compressed and uncompressed
  songs. Shipped `sndDriverInput` (s2.asm:1306-1329) with `fixBugs = 0`
  transfers `Music1` through the slot-3 alias only if that low byte is zero
  (`SoundQueue`, s2.constants.asm:1879-1885).
- **Removal condition** — song initialization installs the native pointer
  in the mailbox model, and a ROM-backed check verifies both retention with a
  nonzero low byte and the shipped alias transfer with a clear low byte.

## Sonic 1 does not enforce SFX request priority

- **Location** — `Sonic1AudioProfile`, `AudioPresentationSourceFactory.evaluateAdmission`.
- **Symptom** — lower-priority effects can play in OpenGGF when the cartridge
  refuses them.
- **Cause** — `Sonic1AudioProfile` inherits
  `SmpsRequestAdmissionPolicy.PERMISSIVE`. The live presentation path admits
  every SFX at the priority check and has no global `v_sndprio` latch.
  `CycleSoundQueue` (s1.sounddriver.asm:636-670) rejects requests below the
  latched priority. `Sound_PlaySFX` (s1.sounddriver.asm:977-983) branches to
  `.clear_sndprio` (s1.sounddriver.asm:1085-1086) when it refuses a request
  during the extra-life jingle, fade-out, or fade-in. `cfStopTrack`
  (s1.sounddriver.asm:2502-2506) clears the latch when an SFX track stops.
- **Removal condition** — ROM-backed tests confirm that live Sonic 1 audio
  matches the cartridge's priority updates, lower-priority rejection, and
  latch clears on refusal and SFX track stop.

## Sonic 1 extra-life music clears special SFX ownership

- **Location** — `AudioPresentationCommandResolver` issues `StopAllSfx`
  before the extra-life override. `SmpsDriver` clears both normal and
  special SFX tracks.
- **Symptom** — Starting a 1-up jingle while the waterfall effect owns FM4
  emits an extra closing note-off (YM2612 `28=04`). The same ownership
  loss would emit PSG `DF` for an active special PSG3 track.
- **ROM behavior** — `Sound_PlayBGM` (s1.sounddriver.asm:754-786) clears
  only the six normal SFX tracks in the 1-up branch's `.cleartrackplayloop`.
  The special-track checks in `Sound_PlayBGM` (s1.sounddriver.asm:935-942)
  mark FM4 and PSG3 as overridden if their special tracks are still playing.
  `FMNoteOff` (s1.sounddriver.asm:1684-1697) and
  `PSGNoteOff` (s1.sounddriver.asm:1997-2016) skip the marked slots.
- **Removal condition** — The live 1-up transition stops the normal SFX
  tracks and preserves active special SFX ownership. A chip-write test
  verifies that the closing pass skips the claimed FM4 and PSG3 slots.

## S1/S2 recording driver omits locked title-card V-int ticks

- **Location** — `RecordingFrameDriver.stepNormalTitleCard`, used by headless
  trace replay and capture tools.
- **Symptom** — the driver advances the title provider without advancing the
  level-object V-int counter on serviced S1/S2 title waits. S1 waits in
  `Level_TtlCardLoop` (sonic.asm:2814-2819) and counts in `VBlank_Exit`
  (sonic.asm:684-685). S2 waits in `Level_TtlCard` (s2.asm:4914-4927) and
  `LoadZoneTiles` (s2.asm:6517-6523) and counts in `VintRet` (s2.asm:507-509).
  The driver also skips S2's locked leave-loop object and player passes
  (s2.asm:5060-5066).
- **Cause** — the recording driver uses the LAG service path for these rows.
  Production uses `NativeTitleOnlyVBlankWait` for title-only waits and takes
  the last S2 upload row's tick from the leading `RunObjects` pass
  (s2.asm:5007). The recording driver also bypasses that object pass,
  so using the wait predicate alone would still miss that row.
- **Removal condition** — ROM-backed recording tests confirm one tick per
  serviced locked wait, including the S2 upload-to-object-pass handoff, with
  no extra tick from S1's release prelude (`Level_LoadObj`, sonic.asm:2895-2898).

## Solid on-screen gate: render-pass approximations — 2026-11-02

The gate now reads `render_flags.on_screen` as the previous frame's BuildSprites /
Render_Sprites pass wrote it, against the camera copy including the screen-shake
offset ([solid-contact audit](../architecture/audits/2026-10-31-rom-owned-solid-contact.md#a-the-on-screen-gate-reads-the-previous-render-pass)).
Three parts of that pass are still approximated.

- **Location** — `AbstractObjectInstance.captureRenderFlagOnScreen` /
  `isWithinSolidContactBounds`, `ObjectManager.refreshPostCameraRenderState`.
- **Symptom** — none measured; each differs from the ROM only in the case named.
  1. BuildSprites rewrites the bit only for objects queued through
     `DisplaySprite` that frame (s2.asm:30560, sonic3k.asm:36378); the engine pass
     rewrites it for every live, unsuspended object. An object that stops
     displaying while crossing a screen edge keeps a stale bit in the ROM.
  2. Multi-sprite objects (`render_flags.multi_sprite`) take S2
     `BuildSprites_MultiDraw` (s2.asm:30664) / S3K `loc_1AE58`
     (sonic3k.asm:36481) with `mainspr_width` /
     `mainspr_height`; the engine tests the object's single render box.
  3. Before the first pass has seen an object, the gate tests its current render
     box against the cached camera. That models the level-init BuildSprites for
     objects present at level start, but a child registered mid-frame into a later
     slot reads its init `render_flags` (bit 7 clear) in the ROM.
- **Suspected cause** — the engine has no per-object display queue.
- **Removal condition** — the render pass consumes the objects' display requests,
  multi-sprite boxes and a cleared bit for objects created after a pass.

## S2 run-chain ARZ2 level clock runs 26 frames ahead — 2026-11-02

- **Location** — `LevelManager.frameCounter` (the engine's `Level_frame_counter`)
  across the `s2-sonic-tails-complete-emeralds` chain's `seg12_arz1 -> seg13_arz2`
  load.
- **Symptom** — `TestS2CompleteEmeraldRunChain` segment 19 (`seg13_arz2`) first
  diverges at f4433 `sidekick_x` (ROM `$2B5E`, engine `$2B4D`). The engine clock is
  `$1152` on row f4419 where the ROM's is `$1138`, so `SwScrl_ARZ`'s ripple index
  (s2.asm:17712) and the shake it adds to `Camera_Y_pos_copy` are out of phase;
  the on-screen gate turns the ARZ boss pillar solid for Tails one frame early.
  The standalone `TestS2Arz2LevelSelectTraceReplay` keeps the clocks in step and
  is green.
- **Suspected cause** — the ROM clears the counter before the title card
  (s2.asm:4773) and increments it only in `Level_MainLoop` (s2.asm:5092); the
  engine's reload path counts frames the ROM does not (title-card or lag rows)
  for this act-2 load. Not yet instrumented past the offset.
- **Removal condition** — the engine clock equals the ROM's
  `gameplay_frame_counter` column through the chain's ARZ2 segment.

## TAS pause clock does not advance during native Start pause — 2026-10-26

**Resolved representative mechanism (2026-10-28):** the first successful native
pause lifecycle claim advances the bound game-visible clock once while
player/object/level gameplay and RNG wait. Held Start, fresh resume, duplicate
claims, prepared PLC work and fades retain their own admission rules. Native pause
state now restores through an internal rewind owner; S1 palette cycle phase also
restores so complete pause/capsule snapshots replay exactly.

The [pause qualification](../architecture/validation/2026-10-28-tas-support-pause.md)
covers all modulo-eight S1 capsule residues, the declared S2 late-animal release
state, and S3K homing/signpost phase consequences with real Start and rewind
controls. DDZ coverage proves the alignment prerequisite, not a complete missile
impact or published route. The [composed receiving record](../architecture/validation/2026-10-28-tas-engine-support.md)
also records actual post-reset pause/resume and movie-input ownership checks;
combined delivery gates remain separate. Historical frozen-clock observations
are preserved in the original verdict record. Seamless-boundary lag, title-card
and special-stage results timing limits are separate from this repaired owner.

## TAS unsigned horizontal underflow — 2026-10-26

**Resolved local mechanism:** boundary prediction now performs the native
unsigned word comparison, including fractional carry and each game's right-edge
equality rule. S1, stock S2, KiS2 and S3K native right-clamp scenarios and ordinary
controls pass. See the [repair record](../architecture/validation/2026-10-26-tas-accuracy-repairs.md)
for the old red assertions, repaired checks and rewind coverage. Complete
published wrap routes remain outside this bounded proof.

## S1 offscreen floating-platform standing retention — 2026-10-26

**Resolved local trigger:** Obj56 now omits the complete solid checkpoint when
its retained native render bit is offscreen. The actual SBZ3 ride/departure
retains the standing latch; the visible control releases it. Render phase,
width, jump, retirement and restore-forward controls are in the
[repair record](../architecture/validation/2026-10-26-tas-accuracy-repairs.md).
Native jump and object deletion do not themselves clear the player's OnObj bit;
the repair preserves that ownership rather than adding cleanup. The complete
SBZ3 shortcut remains outside this local trigger proof.

## S2 TAS launcher, boss, art and input limitations — 2026-10-26

The [S2 verdict matrix](../architecture/validation/2026-10-26-tas-verdicts-s2.md)
records native expectations, reached controls and exact commands at unchanged
production `c69447d77`. Its first local test commit is `4f5eb1ee2de0b6128c39728289516c079d71064e`.
The subsequent [accuracy repairs](../architecture/validation/2026-10-26-tas-accuracy-repairs.md)
resolve actual hurt-state launcher admission/continuation and the live ARZ
endpoint increment. Sonic/KiS2 transfer/exit/rewind and actual ARZ graph/escape/
capsule controls pass. Complete repeated stacking, buried-ring collection and
published boss approach routes remain unexecuted.

The [later support work](../architecture/validation/2026-10-28-tas-engine-support.md)
implements the remaining DEZ art and P2 intro mechanisms with focused output and
lifetime controls. Ordered native PLC writes now determine shared explosion and
animal pixels in both load orders; the quick-kill causal approach remains
unexecuted. A synchronized native probe establishes the final-text P2 edge,
P1-only clear and initial title-object update; the engine reproduces the
Tails-only palette consequence and actual EHZ1 launch. Full title-host rewind
remains outside that intro qualification.

**Intentional boundary:** exact jump-dependent halfpipe hardware lag
(`s2-special-stage-lag:1`) remains unsupported. It is recorded under
[accepted TAS hardware limits](known-discrepancies.md#tas-hardware-level-limits),
rather than as a pending promise to reproduce CPU/VDP execution. The live pacing
check does not establish a native delta in its same 240-update window; this
exclusion does not convert that unreached comparison into a native timing pass.

## S3K TAS memory, mode and entry-input limitations — 2026-10-26

The [S3K bug record](s3k-known-bugs.md#tas-mechanism-limitations--2026-10-26)
preserves the reached historical slot-lifetime, allocation, mode and input
incompatibilities. Later semantic repairs and their route limits are linked
there; the three KosM adjacent-memory corruption scenarios now have an explicit
engine-boundary disposition in the S3K discrepancy ledger.

## Current stock parity frontiers — 2026-10-08

The [continued stock audit](../architecture/audits/2026-10-07-stock-parity-gap-verification.md)
and [frontier log](trace-frontier-log.md) retain the exact commands and limits.
Round 3 is privately composed at `84f0c20f11` against published `d740b7a0`;
275 focused cases pass with no failures/errors/skips. Combined canonical verification completes17/4/0/0, preserving the qualified
frontiers below. Ordinary and fresh-guard qualification remain pending.

- S1: the [chain integration checks](../architecture/audits/2026-11-06-s1-chain-plc-timing.md#approved-integration-and-post-integration-checks)
  cover the native ending and credits delivery. They record a passing original
  emerald-run chain and a 71-case S1 profile on the integration revision.
- S2: native seventh-emerald leave/return/wait handling clears the SS7 results
  walk and reaches ARZ1/ARZ2. ARZ1 first differs at row4213 mapping frame
  `61/65`; ARZ2 first differs at row2175 X fraction `8800/5800`, then loses
  ownership in TITLE_CARD at cursor110617. Twelve return-gap clock axes remain.
- S3K: fan movement, retirement, clock and saturated-pool RNG behavior are
  corrected locally. Returned HCZ remains 82067 errors, first mapping row1507,
  first primary Y row1510, and LEVEL ownership loss at cursor68801. Earlier
  AIZ sidekick frontiers remain owned separately and unchanged.

These are trace parity and lifecycle frontiers, not complete-game certification.
Supported act/character, viewport, donor, load/respawn, whole-route rewind and
native presentation obligations remain in the [coverage backlog](level-test-coverage.md).

## Table of Contents

1. [Game Over and Continue Parity Details](#game-over-and-continue-parity-details)
2. [Persisted Editor Saves Disabled for S3K Gameplay Loads](#persisted-editor-saves-disabled-for-s3k-gameplay-loads)
3. [Trace Replay Recorder Coverage Follow-Up](#trace-replay-recorder-coverage-follow-up)
4. [S3K AIZ Items Carried From The 2026-03-25 Working List](#s3k-aiz-items-carried-from-the-2026-03-25-working-list)
5. [S2 EHZ Boss Animation Tables Contain Three Extra Frames](#s2-ehz-boss-animation-tables-contain-three-extra-frames)
6. [S2 Sideways Platform Allocation and Strict Rewind Gap](#s2-sideways-platform-allocation-and-strict-rewind-gap)
7. [Sonic 1 extra-life music clears special SFX ownership](#sonic-1-extra-life-music-clears-special-sfx-ownership)
8. [Frame-0 trace bootstrap snapshot coverage debt](#frame-0-trace-bootstrap-snapshot-coverage-debt)

---

## S2 Sideways Platform Allocation and Strict Rewind Gap

**Status:** Engine ownership defect fixed under the user-authorized
[Sideways safe-admission and owned-child-retirement exception](known-discrepancies.md#s2-sideways-platform-safe-admission-and-owned-child-retirement).
Native corruption compatibility is deliberately omitted.

**Former symptom:** Exhausted anchored child allocation constructed a rejected,
unregistered Java child, published reciprocal links and broke strict rewind at
`SidewaysPformObjectInstance#linkedPlatform`. The earlier retained qualification
expected that failure; those historical passes were not a repair.

**Closure evidence:** The [repair qualification](../architecture/audits/2026-10-24-rewind-disposition-review.md#sideways-safe-admission-and-owned-child-retirement-2026-10-25)
records nine actual old-red pressure controls, followed by positive strict
capture/reconstruction/forward checks. The final focused selection passes 51
cases with zero failures/errors/skips, including 35 Sideways qualification cases,
malformed-link rejection and unchanged lifecycle/rewind guards. Exhaustion now
leaves a normally initialized solo parent without retry, rejected link, consumed
slot or Tails write. Admitted pairs preserve anchored dispatch and normal endpoint
remember/slot cleanup. Either-member retirement, marked-but-unswept capture,
Stageplay rejection, identity changes during admission and genuine slot reuse
are covered by the bounded ownership contract.

Closure requires those engine invariants and strict identity checks to remain
intact; it no longer requires emulation of native failed-pointer writes, fixed
Tails storage or cleared/reused-slot cross-writes. Those effects belong to the
named accepted discrepancy. Natural route frequency, complete CPZ/MCZ and native
two-player/corruption-dependent trace outcomes remain unqualified. Reopen an
engine ownership regression if these controls fail; ordinary-route dependency on
the omitted behavior calls for revisiting the explicit compatibility decision,
not silently restoring RAM emulation or weakening comparison.

---

## S2 EHZ Boss Animation Tables Contain Three Extra Frames

**Location:** `EHZBossAnimations`.

An audit against S2 World REV01 (`8bca5dcef1af3e00098666fd892dc1c2a76333f9`)
found one extra zero/frame in each of propeller animations 1 and 2, and vehicle-top
animation 4. Eight other scripts match. Owning tables are `Ani_obj56_a`
(`docs/s2disasm/s2.asm:64164-64177`) and `Ani_obj56_c` (`:64212-64227`).
This is inherited native animation timing debt, not an accepted ROM deviation.
Stageplay retains ordinary Free rendering and uses a cited held/authored fallback
for these directed appearances. Correct the native tables with matched animation
timing checks before removing this entry. The comparison and rejected aggregate
animation approach are recorded in the
[Stageplay plan](../architecture/plans/2026-10-21-stageplay-live-world-plan.md).

---

## Game Over and Continue Parity Details

**Location:** `src/main/java/com/openggf/GameLoop.java`,
`src/main/java/com/openggf/level/objects/AbstractGameOverCardObjectInstance.java`,
`src/main/java/com/openggf/game/sonic3k/objects/S3kGameOverCardObjectInstance.java`

### Symptom

The GAME OVER / TIME OVER cards and ROM-backed Continue screens now run in all
three games. Continue acceptance spends one continue, restores three lives and
clears score/rings/time before the native level reload. S1/S2 clear their
checkpoint; S3K retains it (so the checkpoint load may reinstate its saved timer)
and requests `SaveGame_LivesContinues`. Emerald inventory survives.

### Current State

Landed: the death routine's zero-life / time-over branch loads the two card objects at the ROM's fixed slots
(`v_gameovertext1/2`, `GameOver_GameText/OverText`, `Reserved_object_3` + `Dynamic_object_RAM`), plays the game
over music, queues the S1/S2 PLC and waits on it, slides the words in, waits 12 s (S1/S2) or 8 s (S3K) or A/B/C
(S3K also Start; S2/S3K poll both controllers), then either restarts the level with the saved star-post time cleared
(time over) or ends the level (game over). Zero-life gameplay is no longer pausable (`PauseGame` `Life_count` gate).

S1 title/level-select new-game startup also clears the emerald inventory and
special-stage cursor through the module lifecycle owner, matching `PlayLevel`
(`docs/s1disasm/sonic.asm:2278-2282`). Configured progress dimensions survive
module decoration. Continue and ordinary level reload retain progress; the
six-case `TestTitleNewGameSpecialStageProgress` covers these boundaries.

Remaining gaps:

- The Sonic 1 level HUD saturates lives at 99 for presentation. The ROM's
  `Hud_Lives` (`_inc/HUD Update.asm:537-600`) uses the live byte for two tile
  lookups. With a byte above 99, the native tens lookup can fetch beyond the
  digit art. Remove this gap when a ROM-backed test verifies the overflow tiles.
- S2's shipped `fixBugs = 0` Continue path does not clear stale HTZ DMA, so the
  ROM can corrupt Tails' Continue art with a queued cloud upload. The standalone
  Continue art bank does not reproduce this VRAM alias. The retained Super flag
  and its animation-table selection are preserved separately.
- S3K `loc_2D638` zeroes `Collision_response_list` on every wait frame.
  `S3kGameOverCardObjectInstance` uses the shared card wait loop, which
  leaves the level's per-frame collision list rebuild in charge. Verify
  equivalent collision behaviour during the wait or model the clear.

### Removal Condition

Remove this entry when the remaining HUD, stale-DMA and wait-loop gaps are
resolved or explicitly accepted as intentional discrepancies.

---

## Persisted Editor Saves Disabled for S3K Gameplay Loads

**Location:** `src/main/java/com/openggf/level/LevelManager.java`,
`src/main/java/com/openggf/level/MutableLevel.java`,
`src/main/java/com/openggf/game/sonic3k/events/*`

### Symptom

Sonic 3&K levels currently skip automatic persisted editor-save application during normal gameplay level loads.
S1/S2 editor saves still apply normally. S3K editor sessions can still mutate the live editor/playtest level, but
those persisted edits are not re-applied the next time the S3K level is loaded from disk.

### Current State

This is a release safety guard. Several S3K runtime event paths still require the concrete `Sonic3kLevel` overlay
surface for PLC, pattern, chunk, and battleship/AIZ terrain swaps. Applying a persisted editor save wraps the loaded
level in `MutableLevel`; until `MutableLevel` can execute those S3K runtime overlays directly, that wrapper can disable
route-critical S3K event logic.

### Removal Condition

Remove this entry once S3K runtime overlay operations are expressed through a `MutableLevel`-safe capability or mutation
surface, and persisted S3K editor saves can be applied without disabling AIZ/CNZ/MGZ event handlers or terrain swaps.

---

## Trace Replay Recorder Coverage Follow-Up

**Location:** `src/test/java/com/openggf/tests/trace/*`, `tools/tracechaser/*`

### Symptom

BK2-derived fixture coverage now exists across Sonic 1, Sonic 2, and Sonic 3&K, but the suite is
mixed between green guard traces, known-red frontier traces and synthetic fixtures.
The full trace suite still depends on explicit frontier documentation and on
choosing the correct ordinary/deferred replay profile. Fixture presence alone
does not demonstrate a passing level slice or continuous campaign.

### Current State

V5 (`trace_schema: 5`) is the sole live contract. `TraceMetadata.load`,
`TraceFrame` and `TraceRunManifest` validate it; historical schema files are
not an accepted loading fallback. `TraceExecutionModel` still contains a
counter-absent heuristic for programmatically constructed rows, which is
distinct from supporting old on-disk fixtures. TraceChaser owns native
production. Committed per-zone suites and continuous-run chains measure
different obligations; their current results belong in
`docs/status/trace-frontier-log.md`.

Stock verification at `45a9414233553b0fed9dd0b764c06e3dadafd44f` plus the
shared-input correction recorded 16 canonical cases with three continuous-chain
assertion failures, zero errors/skips and thirteen passing cases. For the later
S1 result, see [stock parity frontiers](#current-stock-parity-frontiers--2026-10-08).
S2 ARZ and following SS7 art differences close, but gap clocks and the SS7 results walk remain red.
S3K HCZ closes its remaining 488 differences and reaches the giant-ring handoff
at segment 11; AIZ differences remain unchanged. The shared-input focus passes
82 cases with zero failures/errors/skips. These are local focused/canonical
results, not a passing full campaign. Integrated `5d1ff9b` completes full ordinary
validation with 27 unchanged inherited failures, zero errors and 62 unchanged
skips; all 672 fresh guards pass. FBZ→SOZ is the sole removed failure. See the
[actual-main qualification](../architecture/audits/2026-10-07-stock-parity-gap-verification.md#actual-main-delivery-qualification)
and current [coverage follow-ups](level-test-coverage.md).

### Removal Condition

Remove this entry once documented release-required campaigns and route breadth
have completed replay evidence, and the release trace gate distinguishes green
guards from open frontiers without hidden warning-only failures. The former
pre-v3 recorder/loading description was stale at the 2026-10-07 source audit.

---

## S3K AIZ Items Carried From The 2026-03-25 Working List

**Location:** `src/main/java/com/openggf/game/sonic3k/objects/AizVineHandleLogic.java`,
`src/main/java/com/openggf/game/sonic3k/Sonic3kWaterDataProvider.java`, AIZ1 launcher object (unidentified)

### Symptom

Three observations from the retired `s3k-bug-list.md` remain **unverified since 2026-03-25**; nobody has
reproduced or refuted them against the current engine:

- **AIZ rope swing:** jumping off the rope swing for the first time was reported to activate the insta-shield
  immediately. The ROM release path sets `Status_InAir` and `Status_Roll` on the player and writes nothing to
  `double_jump_flag` inside `Obj_AIZRideVineHandle` (`docs/skdisasm/sonic3k.asm:46489+`); the engine release
  in `AizVineHandleLogic` sets air and rolling the same way. Whether the ROM also arms the insta-shield on the
  next jump press has not been checked frame-for-frame.
- **AIZ water launcher:** the object that launches the player over the water was reported to launch too short.
  The report did not name the object id.
- **AIZ1 water effect before the fire sequence:** Act 1 showed no water effect before the fire while the
  post-fire state showed the wavy effect. `Sonic3kWaterDataProvider` now carries explicit AIZ act 0 / act 1
  branches, but which state is ROM-accurate has not been confirmed visually.

Two further items from that list are resolved and are not carried: water surface sprites are rendered by
`Sonic3kWaterSurfaceManager` (`TestSonic3kInitialWaveSplashSstOwner`), and invincibility stars are
`Sonic3kInvincibilityStarsObjectInstance`. The one open item from the retired S2 `bug-list.md` — ARZ rising
pillars resetting when they leave the screen — is ROM behaviour, not a bug: `Obj2B` exits through
`MarkObjGone`, which clears the respawn bit so the pillar reappears in its initial state
(`docs/s2disasm/s2.asm:51297-51524`; `RisingPillarObjectInstance` deliberately does not mark itself remembered).

### Suspected cause

Unknown; the items predate the trace-replay suite and no trace exercises them.

### Removal condition

Remove each bullet once it is reproduced against the current engine and either fixed with a ROM citation or
shown to match the ROM. Remove the entry when no bullet remains.

## Music-transition audit follow-up — 2026-11-02

Sonic 1's standard launch selects overseas console behavior. The verified REV01
ROM supports both territories. `CheckSumOk` (sonic.asm:395-404) reads the
console's territory bit, and `AddPoints` (sub AddPoints.asm:46-57) advances
the threshold in both territories but grants the life and jingle only on
Japanese hardware. The scoring policy accepts domestic territory from the
module constructor. Remove this item when an ordinary launch can supply
domestic territory and the resulting HUD and jingle are verified.

See the [cross-game audit](../architecture/audits/2026-11-02-music-transitions.md)
for the source revisions and remaining audio validation obligations.

## Frame-0 trace bootstrap snapshot coverage debt

[`TraceReplayEngineSnapshot.capture`](../../src/main/java/com/openggf/trace/replay/TraceReplayEngineSnapshot.java)
captures player history and the first sidekick's CPU fields when a controller
is present. It supplies an empty per-slot snapshot map. When a recorded slot
has no engine snapshot, `TraceBinder.compareObjectSnapshots` skips it.
Frame-0 comparison therefore leaves those object fields unverified.

Remove this entry when replay captures per-slot engine views and the comparator
flags missing required slots in recorded bootstrap snapshots.

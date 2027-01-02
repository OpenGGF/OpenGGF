# Known Discrepancies from Original S3K ROM

Ordinary gameplay should match the shipped game. A difference in accuracy is
a bug unless it arises from hardware OpenGGF leaves unemulated. Trace replay
uses recorded lag to reproduce missed gameplay passes.

- **Hardware limit** — an accuracy limit caused by unemulated hardware, such
  as CPU lag, lost V-INTs, VDP beam timing, or the Sega CD boot ROM.
- **Engine feature** — opt-in or engine-added behavior that departs from the
  original code, such as widescreen, rewind, or hosted Competition.
- **Other** — entries such as safety bounds, implementation records, or
  possible parity bugs. Fixes for bugs in the shipped game are candidate bugs
  except for the S2 Sideways exception in [runtime invariant 7](../AGENTS.md#runtime-invariants).

Each entry has a kind in the [table of contents](#table-of-contents). Some
entries also record related limits or historical evidence. See also [S3K known bugs](status/s3k-known-bugs.md), [cross-game known bugs](status/known-bugs.md),
and [cross-game known discrepancies](status/known-discrepancies.md).

## Cutscene control

**Kind:** Engine feature

The [shared cutscene rule](status/known-discrepancies.md#cutscene-control-and-powered-forms)
deliberately returns players and partners to normal when a scene takes
control, even before the timer stops. Replays of original recordings keep
Super and Hyper forms in scenes as the original game did.
`SonicKnux_SuperHyper` normally checks the timer. In particular,
`Set_PlayerEndingPose` can own movement while the pad is still live.

The declarations cover the Angel Island plane and Knuckles scenes,
scripted entrances and exits, the Hydrocity descent and geyser, victory
poses, giant ring entry, the Launch Base ship, Lava Reef boulder,
Hidden Palace theft and altar walk, Sky Sanctuary arrival and launch,
and the Death Egg boss walk-in. They apply during the parts that take
control. Ordinary rides and playable boss phases remain interactive.

The plane intro's own Super picture still plays. Doomsday and the ending
retain their scripted forms, including the Heroes team rules.

## Hosted solo arena presentation (2026-11-07)

**Kind:** Engine feature

Hosted Competition arenas use one 320×224 P1 view instead of the ROM split screen.
The extra rows are a display projection of the native terrain and sprite sources;
the native cameras, both 112-row sprite pages and their visibility writes still run.
The display camera does not feed death checks or physics. Remote ghosts use the
ROM miniature mappings and art, without becoming native participants.
See the [Competition design](architecture/designs/2026-11-07-s3k-competition-time-attack-tracks-design.md#46-full-screen-arena-view-s3k-presentation-only).


**DEZ tube interact word (2026-10-30):** fresh original-input callbacks
[identify the row14502 owner](status/trace-frontier-log.md#2026-10-30--dez-gravity-tube-live-interact-word-at-p2-row-14502):
S3K's existing CPU compare needs the tube's live routine high word4, which its
object implementation did not expose. This local correction adds that provider;
shared CPU, visibility, movement, collision and timing remain unchanged. No
accepted ROM deviation or whole-act/campaign result is introduced. The prior
marker frontier below is superseded only within the linked bounded evidence.

**DEZ tube animation word (2026-10-30):** the
[local correction](status/trace-frontier-log.md#2026-10-30--dez-gravity-tube-animation-word-behind-tails-row-14106)
restores anim0/prev_anim1 at the tube's native word writes. It introduces no
accepted deviation. The bounded original-input observer now matches P2's ten
fields through14501 and the main15 fields through14520, removing the earlier
14106/14316 differences. The next P2 marker mismatch at14502 remains open;
whole-act/campaign, broader configurations and native pixels/audio are unqualified.

**Tails suppressed-control dispatch (2026-10-30):** the bounded
[shared-owner correction](status/trace-frontier-log.md#2026-10-30--tails-suppressed-control-flight-dispatch)
clears the flight-dispatch byte on normal movement suppression, preserving fuel,
radii and CPU/object animation ownership. It introduces no accepted deviation.
DEZ's ten-field companion prefix advances to row14105; the next companion
X/ground-speed mismatch at14106 and the unchanged main Y/cameraY mismatch at14316
remain open. Broader smoke, whole-route and native pixel/audio qualification
remain outside this implementation leaf.

**DEZ puzzle display-child allocation (2026-10-30):** the bounded
[original-input allocation investigation](status/trace-frontier-log.md#2026-10-30--dez-puzzle-display-child-allocation-behind-row-13731)
restores the puzzle's one display-child SST reservation. The omitted child at
row12420 caused later bumper allocations to execute before the turbine; reserving
it preserves the native order without changing the shared allocator. No accepted
ROM deviation or whole-act/companion parity claim is introduced. The linked record
retains allocation-failure, configuration and native pixel/audio limits.

**DEZ turbine direct floor landing (2026-10-30):** the bounded
[original-input correction](status/trace-frontier-log.md#2026-10-30--dez-turbine-direct-floor-landing-at-row-13727)
restores the room's direct-floor velocity and TouchFloor tail, while retaining
its immediate airborne reassertion and the separate hurt-recovery owner. It adds no accepted ROM deviation. The
linked record retains separate sensor, downward-motion, route and lifecycle limits.

**DEZ gravity-puzzle landing width (2026-10-30):** the bounded
[original-input correction](status/trace-frontier-log.md#2026-10-30--dez-gravity-puzzle-native-top-landing-width-at-row-13251)
restores the shaft's native `$20` top-landing width, independently of its `$23`
full-solid collision argument. It adds no accepted ROM deviation. Broader
route/configuration/lifecycle parity and the separate solid-seat-before-room
probe-activation concern remain subject to the linked evidence limits.

**DEZ turbine terrain preparation (2026-10-30):** the bounded
[original-input continuation](status/trace-frontier-log.md#2026-10-30--dez-turbine-owned-terrain-preparation-after-the-12000-row-prefix)
restores the room's current-motion probe preparation before its existing terrain
call. This adds no accepted deviation. The later gravity-puzzle correction above
supersedes the row 13251 frontier; the incoming Act2 boundary remains open.

**DEZ floor-launcher landing correction (2026-10-30):** the bounded
[original-input continuation](status/trace-frontier-log.md#2026-10-30--dez-original-input-continuation-and-floor-launcher-landing-boundary)
repairs the object's zero-distance top-contact selection using its native
helper semantics. It adds no accepted deviation or whole-act/campaign claim.

**DEZ conveyor ownership correction (2026-10-30):** the bounded
[original-input investigation](status/trace-frontier-log.md#2026-10-30--dez-cold-conveyor-moving-standing-bit-owner)
repairs moving-pad standing-bit identity and its native airborne return. The
[later walk-off investigation](status/trace-frontier-log.md#2026-10-30--dez-conveyor-walk-off-standing-bit-retirement-at-original-row-8759)
qualifies the same per-player bit's retirement on continued-ride exit. It adds
no accepted ROM deviation; whole-act and campaign parity remain unqualified.

**Fresh-entry focus correction (2026-10-28):** the bounded
[salvage increment](architecture/plans/2026-10-22-native-gap-swarm.md#scoped-native-salvage--2026-10-28)
restores `Get_LevelSizeStart`'s `$B0` focus-word addition for its selected entries,
without changing player positions or minimum camera bounds. This repairs an
implementation defect, adding no accepted deviation. The later title-boundary
snap and the independent cold DEZ route in issue #229 remain outside this fix.

**TAS mechanism verdicts (2026-10-26):** executed support and limitation checks
are recorded in the [TAS verdict matrix](architecture/validation/2026-10-26-tas-verdicts-s3k.md).
Historical reached gaps remain in [known bugs](status/s3k-known-bugs.md#tas-mechanism-limitations--2026-10-26).
The subsequent [native-accuracy repairs](architecture/validation/2026-10-26-tas-accuracy-repairs.md)
and [engine-support record](architecture/validation/2026-10-28-tas-engine-support.md)
restore bounded collision, input, object lifetime, clock, native host and
standalone startup behavior without arbitrary RAM emulation. The three
[KosM adjacent-memory scenarios](#kosm-adjacent-memory-corruption) now have an
explicit exclusion; focused semantic repairs do not certify complete movies.

**Starpost invitation correction (2026-10-29, local candidate):** the ordinary
bonus invitation uses the native ring gate even after all seven Chaos Emeralds
are collected. Run/mutator restrictions and consumed-entry state retain their
existing ownership. This repairs an implementation defect and adds no accepted
deviation. The [bounded correction record](architecture/audits/2026-10-29-s3k-campaign-terminal-certification.md#starpost-invitation-correction-and-bounded-continuation--2026-10-29)
separates the focused checks from the strict continuous route's remaining gaps.
The [independent lifecycle follow-up](architecture/audits/2026-10-29-s3k-campaign-terminal-certification.md#inherited-starpost-lifecycle-repair--2026-10-29)
also restores checkpoint-only behavior when the ordinary orbit cannot allocate,
and entry after ring loss using the activation-selected family. Neither repair
introduces an accepted deviation or certifies the remaining campaign frontiers.

**HCZ fan/platform and column correction (2026-10-29, local candidate):**
fan initialization and pulse intervals retain the shipped return/reloads. A
sliding platform now owns the original slot, allocates its fan during native
initialization and retries rejected allocation. Independent platform/fan
updates preserve native latch visibility. Spinning columns use the native
zero-X left-side stop while preserving both velocity words at exact zero
overlap. The strict original route consumes all 5,393 returned-HCZ2 rows with
zero physics differences; 182 animation differences remain. Segment 11 retains
its 62 camera/animation differences. The subsequent SS7 result correction removes
an extra final reveal wait: one native 240-tick countdown now releases on its
zero-test pass, admitting `hcz_4` at cursor 97208. All 140 focused checks pass;
the strict continuous route remains red in newly reached `hcz_4` (first
non-camera row 1748 Y `$0777/$0772`) and MGZ admission at cursor 100896.
The [SS7 attribution](architecture/audits/2026-10-29-s3k-campaign-terminal-certification.md#ss7-results-countdown-attribution--2026-10-29)
preserves those limits. This adds no accepted deviation and certifies no whole act or campaign.
The [causal, matched-baseline and final evidence](architecture/audits/2026-10-29-s3k-campaign-terminal-certification.md#remaining-platformfan-dispatch-investigation--2026-10-29)
retains the unchanged strict-red alternate movie and the earlier results/handoff
question; the SS7 audit above records the current outgoing frontier. Spin-down
sound/bubble side effects remain a separate inherited gap.

**Enemy-chain scoring correction (2026-10-26):** ordinary chained kills now
retain the native 10,000-point threshold and word wrap, and the points popup
selects frame 5 for that award. This repairs implementation defects without
adding an accepted deviation. The [TAS regression record](architecture/validation/2026-10-26-tas-trick-regressions.md#final-source-qualification)
separates arithmetic, draw-payload and S3K gate checks from unverified published
routes and native global-counter sharing.

**HCZ continuity repair (2026-10-25, local candidate):** rising-hand solid contact
and Mega Chopper's P1 capture input now follow the native owners, including
external support transfer and simultaneous logical Left/Right consumption. This corrects
implementation defects, adding no accepted deviation. The [causal record](architecture/audits/trace/2026-10-14-s3k-monkey-dude-sst.md#hcz-object-phase-repairs-and-remaining-continuity-gate--2026-10-25)
records the corrected shared drowning dispatcher and fixed lifetime, with the
still-incomplete continuous route and remaining ring/miniboss frontiers;
focused passes do not certify HCZ completion.

**TraceChaser extraction note (2026-08-29):** the optional pinned trace-tool
submodule changes recorder ownership, not Sonic 3 & Knuckles runtime behaviour.
No S3K discrepancy was added or reclassified by the cutover.

**CNZ2 primary-player operand (2026-10-21, local candidate):** the early
vertical-bound gate follows native unsigned `Player_1+x_pos`, independently
of an exported camera-target change. The [component matrix](architecture/validation/levels/s3k-cnz-act2.md#native-p1-vertical-bound-operand--2026-10-21)
records the contradictory registered-P2 controls and qualification limits.
This restores ROM semantics without adding an accepted deviation or changing
the 0.7 candidate API. No stock cold-route impact is established.

**Angel Island fire curtain (fixed)** — The Act 2 loader briefly displayed
the darker island colours before the flame colours reached the screen.
Both writes now reach the same display update. The [Knuckles pixel check](architecture/validation/levels/s3k-aiz1-sonic.md#miniboss-fire-curtain)
covers the prepared and synchronous reloads.

**Level events during death** — In stock play, the [Angel Island fire](architecture/validation/levels/s3k-aiz1-sonic.md#death-during-the-fire)
holds its height and wave. Marble Garden Act 2 also stops requesting the
continuous rumble. Flying Battery's normal foreground and background events
and Sandopolis Act 2's wall and sand now read the stored player routine.
Fast restarts retain their previous behaviour for recorded runs.

In the campaign, `SpecialEvents` (sonic3k.asm:104133-104146) holds the
Angel Island ship loop, both Mushroom Hill arenas and the Lava Reef boss
scroll. `LevelLoop` (sonic3k.asm:7916-7927) reads the lead player's routine
before the player and object slots. A kill during those slots leaves the
current scroll step intact and holds the next one. Hosted runs keep their
existing behaviour, including those that request stock deaths.

**AIZ handoff prerequisite (2026-10-12, candidate):** the runtime performance
qualification repairs shipped-ROM boss/results/button/bridge ownership without
adding an intentional deviation. The complete original AIZ → HCZ control passes;
the alternate still has an inherited allocation frontier. See the
[validation record](architecture/validation/performance/2026-10-12-runtime-performance-series.md)
and [known-bug record](status/s3k-known-bugs.md). Integration and performance
qualification remain pending.

**Stock parity audit (2026-10-07):** the continued swarm uses shipped-ROM
initialization, level-load and fan-child semantics; it adds no accepted deviation.
Executed qualification and remaining campaign/rewind frontiers belong in the
[dated stock audit](architecture/audits/2026-10-07-stock-parity-gap-verification.md#continued-swarm-from-the-delivered-base)
and [known-bug record](status/s3k-known-bugs.md), rather than new intentional entries.

**Authored AIZ lookout withdrawal (2026-10-16):** a local correction preserves
native status7/own-dispatch deletion before parent-slot reuse can strand linked arms.
The [known-bug record](status/s3k-known-bugs.md#authored-aiz-lookout-clears-a-physical-parent-before-its-arms-fixed)
and [delivery evidence](architecture/plans/2026-10-15-second-strike-campaign-delivery.md#a5-owned-graph-retirement--current-source-continuation)
separate focused lifecycle/replay and the completed fixed-input prefix from
whole-route obligations. No accepted ROM deviation or default unknown-slot fields
are introduced.

**Ending presentation scope, 2026-10-13:** the three effects omitted from
playable feature `c2103d5f7` are now implemented and locally qualified: IslandLift
sprites/art, rescue/AIZ Master Emerald palette cycling and AIZ return-hold AnPal.
The [resolved work record](status/s3k-known-bugs.md#native-ending-presentation-gaps-resolved)
and [ending matrix](architecture/validation/levels/s3k-ending.md#repaired-native-presentation-owners--2026-10-13)
record the50 affected focused checks and their limits. The2026-10-14 follow-up
implements retained-byte full-table continuation and managed rescue-plane child
graphs, with41 distinct core cases and77 distinct composed graph/boundary cases.
[Current qualification and remaining pressure/native-scene obligations](architecture/validation/levels/s3k-ending.md#remaining-parity-follow-up--2026-10-14)
remain explicit. Neither these repairs nor prior lifecycle results claim
whole-scene native pixel parity; no accepted deviation was added.

**Ending scroll resource ownership:** a follow-up corrects eager ending-table
reads that broke unrelated no-ROM provider registration. Both native banks are
now deferred until actual ending use and fail closed before RAM/output changes;
no fallback asset or intentional discrepancy is introduced. All 55 affected contract,
scroll/RAM, lifecycle and pixel checks pass; scope is recorded in the
[dated resource-boundary record](architecture/designs/2026-10-13-s3k-ending-lifecycle.md#deferred-ending-deformation-resources--2026-10-13).

**Native white-palette repair (2026-10-17, local candidate):** managed white fades now follow the
host ROM's distinct component routines and wait count, with the same display conversion on backdrop and
water colours. This removes an implementation defect, not an accepted deviation. The
[owner/evidence record](architecture/designs/2026-10-13-s3k-ending-lifecycle.md#native-white-palette-fade-owner-decision--2026-10-17-root)
and [known-bug limits](status/s3k-known-bugs.md#super-emerald-stage-layout-set-and-results-digit-column-open)
retain the remaining scene pixels, timing and native-product breadth; delivery validation is still pending.

**Results presentation repair (2026-10-17, local candidate):** the ROM-backed score/bonus geometry and
native opaque sprite priority are restored. All17 sampled results reveal checkpoints of the declared
Tails320 NTSC seven-Chaos product match original native RGB; stage pixels and broader products remain open.
The [results evidence](architecture/designs/2026-10-13-s3k-ending-lifecycle.md#native-results-geometry-and-painter-order--2026-10-17-root)
records the162 focused passes and the reproducible maintained capture tool. No accepted deviation was added.

**Slot retained-plane restore (2026-10-17, local candidate):** shared derived-cache
invalidation now preserves an exact just-restored authoritative physical plane,
and same-level encoded-layout restore rebinds geometry without a scene reload.
This repairs an implementation defect; no intentional ROM deviation is added.
The [bounded R7G record](architecture/validation/levels/s3k-bonus-stage-transitions.md#r7g-actual-captured-plane-inlet-and-bounded-repair-qualification--2026-10-17)
separates genuine stored-plane old-red/green and five maintained pilot passes
from earlier invalid-inlet evidence, untested finite products and RGB priority gaps.
Root's combined validation and integration remain pending.

**Slot foreground priority (2026-10-17, local candidate):** remove an unsupported
central-square tile priority promotion and preserve complete ROM descriptor words.
No intentional deviation or global priority stripping is introduced. The
[R8 evidence](architecture/validation/levels/s3k-bonus-stage-transitions.md#r8-fixed-five-originals-native-priority-components-close--2026-10-17)
records genuine actual-consumer old-red,54 focused passes and one fixed five-PNG
comparison closing the845 targeted wall/peppermint component pixels with no new
bad pixels. Remaining HUD/bootstrap and tiny RGB differences, native-high-glass
control and full-product/integration qualification remain open.

## Hosted network arena shoe partner (2026-11-07)

**Kind:** Engine feature

In an eligible hosted Competition attempt, the native swap box requests a
server-selected remote partner instead of exchanging with the unspawned second
slot immediately. An admitted command replaces only the speed-shoe bit, shoe
timer and native speed triple from the streamed partner. Position and other
local state remain local, as the arena swap never moves either player. Each
client applies at its own next executed step. A delayed no-partner or rejected
command uses the shipped empty-slot shoe exchange; dead or finished recipients
receive no effect. With swapping disabled, the native solo effect remains
immediate. This is an intentional network room rule, distinct from the fixed
solo parity defect in loc_3652A.
See the [Competition swap design](architecture/designs/2026-11-07-s3k-competition-time-attack-tracks-design.md#83-what-is-swapped-and-what-the-command-carries).

## Table of Contents

1. [YM Service Timing: Source-Relative Timeline Without Absolute VInt Phase](#ym-service-timing-source-relative-timeline-without-absolute-vint-phase) — Hardware limit
2. [AIZ Intro Object Spawn Source](#aiz-intro-object-spawn-source) — Other
3. [Obj_Wait Timer Pattern](#obj_wait-timer-pattern) — Other
4. [Host-side KosM Preparation with Native Readiness](#host-side-kosm-preparation-with-native-readiness) — Hardware limit
5. [Knuckles DPLC Pre-Loading](#knuckles-dplc-pre-loading) — Other
6. [Save System](#save-system) — Engine feature
7. [MGZ2 Quake Chunk Source Address](#mgz2-quake-chunk-source-address) — Other
8. [AIZ2 Battleship Ship-Loop Display Compensation](#aiz2-battleship-ship-loop-display-compensation) — Other
9. [LBZ2 Launch Pad Collapse: Mutation Pipeline Offset](#lbz2-launch-pad-collapse-mutation-pipeline-offset) — Other
10. [Standalone Cartridge Qualification Boundaries](#standalone-cartridge-qualification-boundaries) — Other
11. [Air Countdown Digits: Rebuilt Mapping Frames Instead of VRAM DMA](#air-countdown-digits-rebuilt-mapping-frames-instead-of-vram-dma) — Other
12. [s3k_kos_direct.prepared: a sub-frame ROM bit compared against a boundary-granular model](#s3k_kos_directprepared-a-sub-frame-rom-bit-compared-against-a-boundary-granular-model) — Hardware limit
13. [SEGA Chant Mailbox and Sub-Frame Timing](#sega-chant-mailbox-and-sub-frame-timing) — Hardware limit
14. [SOZ Spring Vine: Failed Display Allocation](#soz-spring-vine-failed-display-allocation) — Other
15. [SOZ Background Event Modes and Torch Animation](#soz-background-event-modes-and-torch-animation) — Engine feature
16. [SSZ Act 2 Widescreen Background Columns](#ssz-act-2-widescreen-background-columns) — Engine feature
17. [Blue Spheres NO WAY! Accepts Any Button](#blue-spheres-no-way-accepts-any-button) — Engine feature
18. [Hosted solo arena presentation (2026-11-07)](#hosted-solo-arena-presentation-2026-11-07) — Engine feature
19. [Hosted network arena shoe partner (2026-11-07)](#hosted-network-arena-shoe-partner-2026-11-07) — Engine feature
20. [KosM Adjacent-Memory Corruption](#kosm-adjacent-memory-corruption) — Other
21. [SSZ Metropolis orb allocation and first dispatch (resolved local owner, 2026-10-21)](#ssz-metropolis-orb-allocation-and-first-dispatch-resolved-local-owner-2026-10-21) — Other
22. [Large-bubble character branch (resolved local owner, 2026-10-14)](#large-bubble-character-branch-resolved-local-owner-2026-10-14) — Other
23. [Death Egg widescreen backgrounds](#death-egg-widescreen-backgrounds) — Engine feature
24. [LRZ1 and DEZ2 widescreen arena framing](#lrz1-and-dez2-widescreen-arena-framing) — Engine feature
25. [Ending scenes in a wider picture](#ending-scenes-in-a-wider-picture) — Engine feature
26. [LRZ boss lava-plane presentation](#lrz-boss-lava-plane-presentation) — Other
27. [Blue Sphere player projection and shadows (local correction, 2026-10-17)](#blue-sphere-player-projection-and-shadows-local-correction-2026-10-17) — Other
28. [Retained HCZ replay qualification](#retained-hcz-replay-qualification) — Other
29. [DDZ, LBZ and ICZ component history](#ddz-lbz-and-icz-component-history) — Other
30. [Mega AIZ2 return loses source ownership at death/reload](#mega-aiz2-return-loses-source-ownership-at-deathreload) — Other
31. [HCZ1 direct water art — bounded physical publication coverage](#hcz1-direct-water-art--bounded-physical-publication-coverage) — Other
32. [Knuckles full-chain first-return pose — 2026-10-29](#knuckles-full-chain-first-return-pose--2026-10-29) — Other
33. [Locked-on level-select presentation](#locked-on-level-select-presentation) — Engine feature
34. [Moving rings during an interrupted object pass](#moving-rings-during-an-interrupted-object-pass) — Hardware limit
35. [Detached poses and boss art](#detached-poses-and-boss-art) — Engine feature
36. [Cutscene control](#cutscene-control) — Engine feature
37. [Death Egg escape ship on widescreen](#death-egg-escape-ship-on-widescreen) — Engine feature
38. [Death Egg chest laser on widescreen](#death-egg-chest-laser-on-widescreen) — Engine feature
39. [Optional Knuckles opening on Angel Island](#optional-knuckles-opening-on-angel-island) — Engine feature
40. [Blue Spheres on widescreen](#blue-spheres-on-widescreen) — Engine feature
41. [Act signs and Knuckles’ pilots](#act-signs-and-knuckles-pilots) — Other

---

## Act signs and Knuckles’ pilots

**Kind:** Other. Corrected 1 January 2027.

The [signpost](architecture/validation/levels/s3k-icz-act1.md#signpost-animation)
started turning one update late. The [IceCap boss](architecture/validation/levels/s3k-icz-act2.md#knuckles-boss-comparison)
kept drawing its intact base during the capsule delay. Both passed
player and camera replay checks. The comparison now covers the actual
sign, pilot, ship and flying pieces separately.

Marble Garden, IceCap, Launch Base's first fight and Mushroom Hill now
show EggRobo on Knuckles' route. The [Launch Base turret](architecture/validation/levels/s3k-lbz-act2.md#knuckles-cockpit)
also draws in front of the ramp as it rises. [Flying Battery](architecture/validation/levels/s3k-fbz-act2.md#knuckles-cockpit)
still displays Robotnik on the cartridge. Angel Island and Hydrocity
already selected EggRobo. The [Hydrocity arena](architecture/validation/levels/s3k-hcz2.md#boss-outline)
now turns the outline black as the fight begins.

## S3K music stream and envelope boundaries

The S3K sequencer keeps the byte-based duration and note-fill timers. It
preserves FM6 panning, DAC tails at track end, and the PSG envelope cursor
when a track changes instruments. The PSG volume sum uses the native bit 4
test and can produce a chip byte that addresses a different latch. The music
track's source slot still controls ownership admission for that write.

The cartridge loader resolves modulation commands `82` and `84` from the
driver's code-memory operands. The playback view preserves cursor addresses
including jumps past the initially declared envelope. The loader also exposes
the original bytes. The resolved view follows each installed cartridge
envelope from cursor zero. General code-memory reads from arbitrary cursors,
unreached PSG envelope controls, and raw Z80 memory mutation remain outside
the playback contract.

Focused tests cover three cartridge profiles, byte-wrapped durations, HOLD
and note fill, FM6 pan, PSG envelope placement and signed frequency changes.
Whole-song bus timing and PCM comparisons remain separate from these tests.

### Sonic 3 soundtrack on the locked-on cartridge

The **Sonic 3** soundtrack option and explicit Sonic 3 songs use the
attached cartridge’s `DAC_Banks` (Sound/Z80 Sound Driver.asm:630-648).
Both drivers use `DAC_B2_B3_Data` for two pitches of the same clap, but
the recordings differ (s3.asm:118196 and sonic3k.asm:201342). A clap
already playing keeps its recording when the next song starts.

The locked-on driver still supplies the PSG envelopes. They account for
the remaining difference in the mini-boss mix compared with standalone
Sonic 3. The soundtrack option maps the mini-boss request to `$2E`.
An explicit `$118` follows Sonic 3’s `z80_MusicPointers` slot `$18`
(Sound/Z80 Sound Driver.asm:4585-4608), the Sonic & Knuckles arrangement.

### 1-up at a Gumball exit

In 0.7, the stage fade could cut off a 1-up and the next song could
replace it. On the cartridge, `Level` (sonic3k.asm:7536-7541) sends the
fade as a sound effect. During the jingle, `zUpdateMusic`
(Sound/Z80 Sound Driver.asm:662-716) clears the effect requests and
holds the latest ordinary song. The jingle's `E2 FF` restores the saved
song on the next pass. The waiting song starts one pass later.

Two power-on replays in BizHawk 2.11 (Genplus-gx, locked-on cartridge)
used [the Sonic and Tails movie](../src/test/resources/traces/s3k/runs/s3k-sonic-tails-complete-emeralds/s3k-sonic-tails-complete-emeralds.bk2)
through the pickup on zero-based frame 186726. One continued the movie.
The other held Right for 47 frames, Left for 34, Right for 24, Left for
22 and Right for 31, then released the pad. It left Gumball on 186884.
The fade request cleared without starting a fade. IceCap Act 2 waited
from 186907 through the restore on 186949 and started on 186950.
Both recordings reached silence on 186931. The restore flag arrived
one frame later on the exit route, during that silence.

`TestS3kBonusStageMusic` checks both title cards and compares the
engine's jingle samples with and without the transition requests.
The comparison covers continuity within OpenGGF. It does not establish
sample identity between OpenGGF and the cartridge.

## YM Service Timing: Source-Relative Timeline Without Absolute VInt Phase

**Kind:** Hardware limit

**Location:** `YmServiceTimingProfile`, `YmWriteTimeline`, `SmpsDriver`, and
`VirtualSynthesizer`.

### Original implementation

The retail Z80 sound driver runs asynchronously and writes the YM2612 through
the hardware bus. The observed Blue Sphere FM5 upload has stable relative bus
spacing, while its absolute placement within a VInt depends on scheduling state
outside the retained bounded capture.

### Our implementation

OpenGGF starts the S3K sound service at its engine-owned service boundary and
schedules every FM write by the native source-relative master-cycle vector.
The YM2612 advances and drains the writes at internal-sample boundaries. The
engine does not claim or synthesize an absolute native VInt phase, and Sonic 1
and Sonic 2 retain untimed profiles under their separately audited drivers.

### Rationale

The relative vector is reproducible across twelve native upload groups and is
enough to preserve chip evolution during the write sequence. Inventing an
absolute phase from a bounded movie would fit the fixture rather than model the
ROM. The retained evidence also contains no DMA-contended upload, so no special
DMA timing is inferred. These limits are explicit in the validation report and
do not introduce trace-fed runtime state.

### Verification

The native lab, compact oracle, transactional service tests, rewind/observer
guards, bounded playback trace, and three-ROM audio suites are recorded in
`docs/architecture/validation/audio/2026-08-22-s3k-blue-sphere-audio-validation.md`.

---







## Optional Knuckles opening on Angel Island

**Kind** — Engine feature

The locked-on game starts Knuckles by the waterfall on Angel Island.
Game Setup keeps that start by default. **Knuckles intro** stages a new
scene in a palm grove using the poses, bomb and EggRobo from the
standalone Mushroom Hill opening,
`CutsceneKnux_SKIntro` (sonic3k.asm:130611-130698).

The coconut bounces off his head to the left. Knuckles sits up, looks
right and lies back down. EggRobo drops the bomb where he just looked.
The blast throws Knuckles across the trunk to the spot where play
starts. The camera settles as EggRobo leaves.

The [scene and its skip](architecture/validation/levels/s3k-aiz1-sonic.md#knuckles-opening-on-angel-island)
both start play at `$1B1F, $03DC`. This puts the first stretch of the
act behind Knuckles. He can still go left to the waterfall. A retry
before the first star post keeps the palm start and skips the scene.
A big ring returns Knuckles to the ring without setting a checkpoint.
Loading an existing save keeps the normal entry.

The act title uses the short hold so it clears before the first jump.
On wide screens the patrol on this shelf waits for the central 320
pixels to reach it. Otherwise the Rhinobot can cross the shelf and
hit a player who has yet to move. Standalone Sonic & Knuckles keeps
its own opening.

## AIZ Intro Object Spawn Source

**Kind:** Other

**Location:** `Sonic3kAIZEvents.java`  
**ROM Reference:** `sonic3k.asm` line 8111+ (`SpawnLevelMainSprites`)

### Original Implementation

The ROM creates `Obj_AIZPlaneIntro` inside `SpawnLevelMainSprites`, which runs during the main level initialization sprite pass:

```asm
    cmpi.w  #0,(Current_zone_and_act).w     ; AIZ Act 1?
    bne.s   loc_6834
    cmpi.w  #2,(Player_mode).w              ; Not 2-player?
    bhs.s   locret_6832
    move.l  #Obj_AIZPlaneIntro,(Dynamic_object_RAM+(object_size*2)).w
    clr.b   (Level_started_flag).w
```

### Our Implementation

We spawn the intro object from `Sonic3kAIZEvents`, the zone-specific level event handler. `init(act)` calls
`spawnIntroObject()` when `shouldSpawnIntro(act)` holds (act 1 and the bootstrap is not skipping the intro), and
`updateAct1()` re-runs it as a one-shot fallback if the object is missing before the camera reaches the start of
the tracked range. The spawn reuses the ROM's fixed dynamic-object slot rather than allocating a fresh one:

```java
private boolean spawnIntroObject() {
    AizPlaneIntroInstance existing = findLiveIntroObject();
    if (existing != null) {
        // ROM SpawnLevelMainSprites installs Obj_AIZPlaneIntro in a fixed
        // dynamic-object slot before the first Process_Sprites call
        // (sonic3k.asm:7881-7885, 8143-8158). A duplicate engine event init
        // must re-adopt that live object, not allocate a second parent.
        AizPlaneIntroInstance.adoptActiveIntroInstance(existing);
        return true;
    }
    // ...
    ObjectSpawn spawn = new ObjectSpawn(0x60, 0x30, 0, 0, 0, false, 0);
    AizPlaneIntroInstance intro = lm.getObjectManager().createDynamicObjectAtSlot(
            () -> new AizPlaneIntroInstance(spawn), AIZ_PLANE_INTRO_SST_SLOT);
    // ...
}
```

`init()` also clears the camera's level-started flag before the spawn, matching the `clr.b (Level_started_flag).w`
in `SpawnLevelMainSprites`.

### Rationale

1. **Consistent with engine architecture** - All dynamic object spawning for cutscenes goes through level event handlers (for example `Sonic2CNZEvents` spawning the CNZ boss). No separate `SpawnLevelMainSprites` equivalent exists.
2. **Object exists from frame 1 either way** - Both paths create the object before the first `update()` call.
3. **Cleaner init flow** - Zone-specific behavior belongs in zone event handlers, not in a monolithic sprite spawning routine.

### Verification

The intro object is active on the first frame of level execution, identical to the ROM's timing.

---







## Obj_Wait Timer Pattern

**Kind:** Other

**Location:** `AizPlaneIntroInstance.java`, `CutsceneKnucklesAiz1Instance.java`  
**ROM Reference:** `sonic3k.asm` `Obj_Wait` subroutine, SST offsets `$2E`/`$34`

### Original Implementation

The ROM uses a convention where SST offset `$2E` is a countdown timer and `$34` is a 32-bit pointer to a callback routine. `Obj_Wait` decrements `$2E` each frame and calls the routine at `$34` when it reaches zero:

```asm
Obj_Wait:
    subq.w  #1,$2E(a0)
    bpl.s   locret
    movea.l $34(a0),a1
    jmp     (a1)
```

### Our Implementation

We use explicit named fields (`waitTimer`, `waitCallback`) or inline timer logic within each routine method, rather than raw SST offset conventions:

```java
if (--waitTimer < 0) {
    onWaitExpired();  // or direct routine advance
}
```

### Rationale

1. **Named fields are self-documenting** - `waitTimer` is clearer than `$2E(a0)` when reading Java code.
2. **No function pointer indirection needed** - Java's method dispatch and routine switch make callbacks unnecessary; the expired handler is just the next case in the state machine.
3. **Same timing behavior** - The countdown interval and frame-exact trigger points are identical.

### Verification

Timer-driven routine transitions fire on the exact same frame as the ROM's `Obj_Wait` pattern.

---







## Host-side KosM Preparation with Native Readiness

**Kind:** Hardware limit

**Location:** `S3kKosModuleQueue.java`, `AizPlaneIntroInstance.java`, `Sonic3kAIZEvents.java`
**ROM Reference:** `sonic3k.asm` `Queue_Kos_Module` calls at `loc_6777A`, `Kos_decomp_queue_count` gate in `AIZ1_Resize`

### Original Implementation

The ROM queues KosinskiM-compressed art for deferred DMA transfer during V-blank:

```asm
    lea     (ArtKosM_AIZIntroPlane).l,a1
    move.w  #tiles_to_bytes(ArtTile_AIZIntroPlane),d2
    jsr     (Queue_Kos_Module).l
    lea     (ArtKosM_AIZIntroEmeralds).l,a1
    move.w  #tiles_to_bytes(ArtTile_AIZIntroEmeralds),d2
    jsr     (Queue_Kos_Module).l
```

This queues decompression work across hardware service intervals. Downstream,
`AIZ1_Resize` keeps the intro deformation active until the queue drains.

### Our Implementation

The engine now submits the real ROM-backed archives to
`S3kKosModuleQueue`. Its resumable decoder advances at the native
pre-main-loop and post-object boundaries, and consumers retain typed handles
until the queue admits readiness. Replay may hold an already-prepared matching
job until its independently recorded completion edge, but it cannot supply
payload or decoder progress. AIZ publishes its terrain overlays and changes
phase only after claiming that prepared queue output.

On a stock restart, `LevelLoop` (sonic3k.asm:7925-7928) branches to
`Level`. The ROM clears the direct queue and all four module slots at
`loc_5FC4` (sonic3k.asm:7543-7547) before fading out. OpenGGF can still
run the outgoing level during that fade. It discards pending Kosinski
work when the reload takes over, before `Obj_TitleCardInit`
(sonic3k.asm:62148-62201) queues the new card. A seamless layout change
keeps its work. Hosted fast retries skip the stock title loop.

### Rationale

The remaining intentional difference is below the ROM-visible readiness
boundary: the host does not emulate instruction-by-instruction decoder
pre-emption or VDP bus bandwidth. It advances deterministic whole work units
at the correct service points. Queue order, ROM archive identity, module
count, prepared payload, readiness polling, and the consumer's downstream
mutation remain native-owned and rewind-safe.

Fresh native initialization now separates display clear, deferred terrain
decoding, level setup, placement, object execution and initial presentation.
The approved dedicated run-root input can schedule those real prepared phases;
it cannot supply decoder output, clock values or gameplay state. This does not
establish exact synchronous live-play loading duration. Active continuations
reject rewind capture/restore, and unsupported native interrupt placements fail
capture rather than being moved across clock/RNG reads. Qualification is tracked
in the [synchronous-load design and evidence](architecture/designs/2026-11-03-synchronous-load-vint-accounting.md);
its current implementation checkpoints are not a full-route certification.

Special-stage startup has a separate timing stream. The first wait and
the interrupt placements around startup now have direct observations
in all four locked-on campaign movies. A later level load cannot correct
an earlier clock error. The engine still owns the stage selection,
timers and random-number generator. See the
[timing contract](architecture/designs/2026-07-27-cross-game-hardware-timing-trace-contract.md).

The [December campaign](architecture/validation/trace/2026-12-14-five-game-trace-validation.md)
also distinguishes a prepared job's completion from a pending step of
the level loop. In the older Sonic and Tails movie, an interrupt during
the mapping read at `$4EA5E` postponed the module step by one service.
In the Knuckles movie, two identical Launch Base module requests
remained pending while a direct job finished. Counting that as a third
module completion was an error in the recorder. The engine still has
to submit both requests and match their individual completions.

The earlier partial campaigns below are historical observations.
The [frontier log](status/trace-frontier-log.md#active-frontiers)
records the current replay results.

### Verification

`TestS3kKosModuleQueue`, `TestSonic3kTitleCardKosQueue`,
and `TestS3kKosStructuralSequence` cover decoder parity, FIFO ownership,
and consumer polling; `TestS3kKosTimingRewindIntegration` (ROM-gated) covers
rewind across the recorded completion boundary.

**Bonus title producer correction (2026-10-17, local preservation):** the actual
Knuckles/Gumball apparent-act-zero owner now queues RedAct, Zone, Num1 and Bonus
through the existing ROM pipeline, including the number archive that its banner
does not draw. This removes an omitted producer, not an accepted deviation.
The independent archive old-red and120 affected cases pass, including pending
owner restore/forward twice. A separate native terrain-parent old-red now also
passes: active bonus entry retains the existing title-gated resource handoff
without enabling the ordinary four-child title graph. R36 covers145 cases in19
classes without failures/errors/skips, including all three actual bonus terrain
oracles and10 short entry/return pilots. Its water-only reflective entry/exit
fixture emits the same full-art-FIFO warning on actual Main803; it does not certify
art readiness. The reviewed geometry body relocation passes99 fresh source,
hardware-authority and exact API guards. R38's original route was denied returned
segment2 admission; an independent public-entry old-red then proved the saved-origin
bonus load was labeled ORDINARY. The narrow synchronous load cause mark is qualified
by128 affected cases and99 fresh guards, including an ordinary-load-after-return
control. R44's unchanged original Mega now attaches/compares returned segment2 and
stops with AIZ2 KosM transition-art FIFO-full. Partial errors are1/12/21196
(20427 physics+769 animation in returned AIZ), first returned non-camera34
module.busy native true/engine false;29 unmatched completion identities remain.
All reports are incomplete, recent5 is bounded, and actual compared/reference row
counts and LEVEL-release clocks are not serialized. SS/fdf remains unvisited.
No unique actual R38 receipt cause, complete ordinal difference, native births,
readiness or full route proof follows. [Exact component and original-route epochs](architecture/plans/2026-10-13-s3k-playable-completion.md#r44-actual-fresh-guards-and-original-returned-aiz-frontier--2026-10-18).


**Saved-origin bonus terrain handoff (2026-10-18, local preservation):** the
existing bonus-return signal now arms the same title/Nemesis-gated terrain
publisher after the active bonus provider has exited. It does not mark ordinary
host loads fresh or alter the bonus title graph, FIFO capacity or readiness.
Three independent Knuckles/AIZ1 public bonus-return native descriptor old-reds
now pass unchanged, with an ordinary non-fresh negative:144 affected tests/19
classes and99 fresh architectural/authority/API guards pass without skips.
Original Mega still ends in AIZ2 KosM FIFO-full (1 error); partial counts are
1/16/21196, returned first34 module.busy true/false,20 unmatched identities.
Gumball's retained1380 direct-queue fields changed; bounded recent arrays do not
prove an exhaustive delta or its cause. SS/FDF remains unvisited; current physical
occupants/submit/lease-consume/service chronology is not supplied by historical
R47/R50 witnesses. No native-birth, ordinal alignment, readiness or full-route
certificate. [Actual component and original-route epochs](architecture/plans/2026-10-13-s3k-playable-completion.md#r56-actual-fresh-guards-then-original-mega--conditional-two-phases-terminal).

---







Wider visibility can release a giant ring while the startup enemy-art batch is
still pending. `SSEntryRing_Display` normally restores badnik-explosion art and
immediately deletes the ring; native `Queue_Kos_Module` has no full-queue guard
and would scan past its four slots. The engine retains one invisible,
noncollidable, rewindable ring owner until the existing enemy admission finishes
and a physical slot is available. It then queues the restoration once and
retires. It does not enlarge the FIFO or force the title-owned enemy batch early.
Native available-capacity retirement is unchanged. MHZ2 admission tests cover
both positioned and checkpoint reloads at all five supported presets.

## Knuckles DPLC Pre-Loading

**Kind:** Other

**Location:** `CutsceneKnucklesAiz1Instance.java`  
**ROM Reference:** `sonic3k.asm` `Perform_DPLC` calls in `CutsceneKnux_AIZ1`

### Original Implementation

The ROM uses Dynamic Pattern Loading Cues (DPLC) to transfer only the patterns needed for the current animation frame into VRAM each frame:

```asm
CutsceneKnux_AIZ1:
    ...
    lea     DPLCPtr_CutsceneKnux(pc),a2
    jsr     (Perform_DPLC).l
    jmp     (Draw_Sprite).l
```

This minimizes VRAM usage by loading only the active frame's tiles, reusing the same VRAM region as the frame changes.

### Our Implementation

We pre-load all Knuckles cutscene frames at init time, assigning each frame's patterns to distinct tile indices:

```java
// Load all DPLC frames at init
for (int frame = 0; frame < frameCount; frame++) {
    loadDplcFrame(frame, baseArtTile + frameOffset);
}
```

### Rationale

1. **No VRAM scarcity** - Modern systems have abundant texture memory; the VDP's limit does not apply directly.
2. **Eliminates per-frame pattern transfer** - No need to track which frame was last loaded or detect frame changes.
3. **Simpler rendering** - Each mapping frame references stable tile indices, making the draw path straightforward.

### Verification

Every Knuckles animation frame displays the correct patterns at the correct positions, matching the ROM's per-frame DPLC result.

---







## Save System

**Kind:** Engine feature

**Location:** `com.openggf.game.save`, `com.openggf.game.dataselect`, `com.openggf.game.sonic3k.dataselect`  
**ROM Reference:** `sonic3k.asm` SRAM routines (`ReadSaveGame`, `WriteSaveGame`), save-screen objects (`ObjDat_SaveScreen`, `Obj_SaveScreen_*`)

### Original Implementation

The ROM stores save data directly in battery-backed SRAM at fixed offsets. Each of the 8 slots occupies a contiguous region with zone, character, emerald, giant-ring collection, Special Stage rotation, and clear flags packed into specific byte positions. Checkpoint positions remain in session RAM. The save screen itself is object-driven, with authored selector/card objects and mappings rather than a debug-style overlay.

### Our Implementation

OpenGGF now keeps the native S3K save-screen flow but stores saves as JSON envelopes instead of raw SRAM. Key differences:

- **Per-slot JSON files** stored at `saves/s3k/slotN.json` wrapped in a `SaveEnvelope` with version, game code, slot number, payload, and hash.
- **SHA-256 integrity** rather than the ROM checksum routine. Hash mismatches log warnings during Data Select scan but do not block otherwise valid saves.
- **Corrupt quarantine** - malformed, unreadable, wrong-game, or structurally invalid save files are renamed to `.corrupt` and treated as empty slots.
- **Unsaved persistence requests** - disk persistence routes through `SaveSessionContext`; when no slot is active, persistence requests and disk writes no-op. Native full SaveGame runtime completion still clears the collected-ring mask.
- **Snapshot providers** - game-specific payload capture is handled by `SaveSnapshotProvider` implementations rather than direct SRAM-style writes.
- **Session-owned launch metadata** - active slot ownership, selected team, and launch zone/act are carried by `WorldSession` and `SaveSessionContext` rather than being inferred from config during gameplay.
- **Restricted clear restart modeling** - clear slots use Java-side restart tables reconstructed from the disassembly, including Knuckles-specific restrictions, rather than exposing unrestricted level selection.
- **Native S3K save-screen parity** - the native `S3K` `1 PLAYER` route now renders from the authored object layout and mapping frames; the old RECTI/text-placeholder selector path is gone on that production path.

Native full SaveGame gameplay semantics are retained independently of this JSON
storage deviation. `828bc94d8` routes exactly seven existing native caller gates
through `S3kFullSaveGame`: Results, both HPZ exits, SSZ defeat, DEZ escape, DDZ
ending and Knuckles LRZ StartNewLevel. The common ROM return `loc_C4CC` clears
all 32 bits of `Collected_special_ring_array`, including zero Save_pointer and
SK-alone branches; generic progression persistence, seamless loads, death/reload,
and special-stage/lives saves preserve their distinct semantics. The mask already
belongs to captured game state. Special Stage saves persist its low 16 bits and
the Chaos Special Stage rotation. Ordinary slot loads restore both. Completed-save
zone selection clears the ring mask. Legacy JSON slots without these fields start
with no collected rings and the initial rotation. Stock zone saves resume at the
zone start, including the native Hidden Palace and Knuckles Sky Sanctuary acts.
Checkpoints remain session-only.

The full save at the Death Egg escape leaves Doomsday open for Sonic with
seven Chaos Emeralds. Tails finishes there. Doomsday records the Chaos or
Super ending. On replay the save writer compares the outgoing level code
with the completed file before replacing it. A lower code updates only lives
(`SaveGame` in sonic3k.asm:15899-15946). Data Select starts on a separate
finish card and cycles through playable destinations, including Sky Sanctuary
Act 2 for Knuckles. `TestS3kSpecialStageSave` covers both first completion
and a replay through the native slot. Existing files incorrectly saved as
unfinished remain loadable as written. Their history cannot be inferred
from the destination alone.

With an active slot, `SaveGame_SpecialStage` caps the live continue byte at 99
as the results open. Full `SaveGame` caps lives at 99, and
`SaveGame_LivesContinues` caps both bytes. No Save keeps the live bytes,
including any award above 99, until the next byte increment or decrement.

Native full SaveGame clears after SRAM writing. Java clears before capturing its
asynchronous persistence request, so the next-zone payload also contains a zero
mask. This does not claim identical SRAM ordering.

### Rationale

1. **Platform independence** - JSON files work on any OS without SRAM hardware emulation.
2. **Human-readable** - save files can be inspected and manually edited for debugging.
3. **Extensible** - the envelope format supports versioning and per-game payload schemas.
4. **Parity with the original menu flow** - the S3K save screen now follows the original authored layout and selector behavior, while the backend storage remains engine-owned.

### Verification

`TestSaveManager` verifies round-trip write/read, hash validation, corrupt quarantine, wrong-game detection, replacement of stale `.corrupt` artifacts, and no-op unsaved sessions. `TestS3kSaveSnapshotProvider` verifies payload capture includes team, zone, act, lives, emerald count, and clear-restart metadata. `TestS3kDataSelectPresentation` verifies the native save-screen renderer uses authored layout objects and mapping frames instead of the old RECTI overlay path. `TestGameLoop` verifies active-slot saves are written on bonus-stage and special-stage returns, that `S3K` `ONE_PLAYER` routes into native Data Select, and that `TWO_PLAYER`/overlay bypasses do not.

The [S3K lane audit](architecture/audits/2026-10-07-s3k-parity-gap-verification.md)
records 138 focused passes with zero skips, including actual Results completion,
all-bit mask restore and repeated completion, act-1 preservation, and missing/No
Save contexts. Standalone HCZ is clean and the matched chain giant-ring handoff
succeeds. The other six non-tally live callers are not directly newly route-qualified;
persistence-only preservation uses an absent session rather than a successful
disk write. SK-alone is a disassembly/direct-ROM branch contract, not live engine
execution evidence. See the [stock audit](architecture/audits/2026-10-07-stock-parity-gap-verification.md#continued-swarm-from-the-delivered-base)
for combined results and remaining frontiers; whole-route certification and
composition delivery remain separate.

### Manual Validation

- `2026-04-13`: native S3K parity pass captured via `com.openggf.game.sonic3k.dataselect.S3kDataSelectVisualCapture`, which renders the live native S3K Data Select frontend with real ROM assets into `target/s3k-dataselect-visual/native_s3k_dataselect_slot1.png` for inspection.

---







## MGZ2 Quake Chunk Source Address

**Kind:** Other

**Location:** `Sonic3kMGZEvents.MGZ_QUAKE_CHUNK_ROM_ADDR = 0x3CBBB4`
**ROM Reference:** `MGZ2_QuakeChunks` (`sonic3k.lst:316889`), read by `sub_517EA`
(`sonic3k.asm:106983-106996`)

The engine's S3K sourcing rule prefers S&K-half data (addresses below `0x200000`).
`MGZ2_QuakeChunks` is the one MGZ2 table that lives only in the Sonic 3 half: the
`$1080`-byte table occurs exactly once in the locked-on image, at `0x3CBBB4`, and the
S&K-half MGZ2 event code (`sub_517EA`, reached from `MGZ2_QuakeEvent` and
`MGZ2_ChunkEventReset`) reads it through the lock-on mapping with
`lea (MGZ2_QuakeChunks).l,a4`. There is no S&K-side copy to prefer, so this address is
the permanent source. `TestArchitecturalSourceGuard` pins the constant and this entry.

---




## AIZ2 Battleship Ship-Loop Display Compensation

**Kind:** Other

Gameplay state follows the S&K disassembly: `AIZ2_DoShipLoop` writes
`Level_repeat_offset=$200` and subtracts `$200` from camera/player state when
the post-bombing ship loop reaches `$46C0`
(`docs/skdisasm/sonic3k.asm:105246-105267`); `BATTLESHIP_WRAP_DIST_POST_BOMBING`
is that `$200`.

**Deliberate renderer difference.** The ROM handles the burning-forest background
through `Level_repeat_offset` and its plane ring; the engine's
`SwScrlAiz.battleshipSmoothScrollX` is a non-wrapping smooth scroll that renders
the loop without a seam, repeated columns or filler. The foreground ring itself is
generated from the gameplay step exactly as `DrawTilesAsYouMove` does
(`LevelForegroundPlane.drawAsYouMove`, `TestAiz2ForestRingCameraGeneration`).
Validation history: the 2026-05-29 seam plan and the 2026-06-16 capture.

---







## LBZ2 Launch Pad Collapse: Mutation Pipeline Offset

**Kind:** Other

**Location:** `Sonic3kLBZEvents.java`, `LbzZoneRuntimeState.java`

**ROM Reference:** LBZ2 launch finale dynamic events and foreground scroll state

### Original Implementation

The ROM drives the LBZ2 launch-pad collapse through its launch event RAM and
foreground scroll mechanics. The visible effect is a small foreground terrain
clear while the Death Egg launch scroll state is active.

### Our Implementation

The engine keeps `Events_fg_5` reserved for the LBZ1 -> LBZ2 transition path and
uses semantic launch state in `LbzZoneRuntimeState` instead. The pad-collapse
request is consumed by `Sonic3kLBZEvents`, which routes the terrain clear through
`ZoneLayoutMutationPipeline` / `LevelMutationSurface` and combines it with the
launch foreground-scroll offset. The copied 64-by-28-cell VDP window replaces
Plane A from screen Y=40 downward, without scrolling, in both visible tile
passes and the sprite-priority mask. Its final two VBlanks clear the remaining
upper Plane A strip, restore the six hidden rows, and disable the window.
Only the exposed upper strip follows the detach scroll; applying that scroll
to the lower window lifts the platform into grounded Sonic.

### Rationale

This is an intentional engine-equivalent divergence. Routing the collapse through
the shared mutation pipeline keeps gameplay tile edits rewind-safe, redraw-aware,
and covered by the no-direct-map-mutation policy while preserving the visible
launch-pad collapse behavior.

### Verification

`TestSonic3kLbzLaunchSignals` covers the copy/clear VBlanks, fixed window,
semantic pad-collapse signal, and mutation routing.
`TestForegroundWindowRendering` checks visible pixels, transparency, and the
priority mask when a GL context is available; `TestSonic3kLbzRewindRoundTrip`
covers the copied nametable and pending clear. `TestLbzLaunchRuntimeState`
covers rewind capture/restore for the launch state, and `TestNoDirectMapMutationsInGameplay` guards against direct
gameplay map writes.

---







<a id="standalone-sonic--knuckles-cartridge-behaviour-is-out-of-scope"></a>

## Standalone Cartridge Qualification Boundaries

**Kind:** Other

The former locked-on-only product restriction is superseded by the
[standalone startup work](architecture/validation/2026-10-28-tas-support-standalone.md).
Verified original SK startup and original S3 title/Competition paths now select
their own cartridge-window resources.
Actual SK title selection starts Knuckles at MHZ, owns the native intro/checkpoint
restart and releases ordinary controls; Sonic and locked-on startup retain their
own paths. Original S3 title and Competition host/arena resources are also
qualified within the [Competition record](architecture/validation/2026-10-28-tas-support-competition.md).
These proofs cover startup and bounded host consumers, not complete standalone
campaigns, full race traversals, every viewport/team/revision or exact frame/pixel
parity. They do not enable a corrupted locked-on mode flag to select another
cartridge.

The original ring-routing check at `adc67851c4` covered the MHZ1 checkpoint
portal cycle and the placed LRZ2 giant ring with seven Chaos Emeralds in
both cartridge views. That test was retired in `60fa8b63b3`.

`TestS3kCartridgeStageBanks` now takes solo Sonic through a placed ordinary
ring in Mushroom Hill Act 1 at 320 pixels. It sets up local contact at the
third ring, then follows the flash, stage request and fade into the first
Chaos stage. Two left turns lead to a line of blue spheres. The bumper
sends Sonic back into a sphere he turned red. After the results screen,
Sonic returns at the ring's coordinates with no Emerald. The ring stays
marked as collected and the stage index advances once.

Independent provider entries compare all seven layouts, start
positions, ring targets and palettes for Sonic and Knuckles on the 2 MiB
S&K window and for Sonic on the locked-on image. The S&K layout bank does
not imply a Super Emerald reward.

At 400 pixels, seven independent visits use the same ring. Each starts
with no Emeralds and advances the stage index as if earlier attempts
had failed. The controller polls from `ss_8` through `ss_14` of
`s3k-knuckles-complete-superemeralds` clear the corresponding boards
with solo Sonic. Only the inputs come from the movie. The S&K cartridge
supplies the layout and the game awards exactly that board's Chaos
Emerald. Each visit returns to the ring's centre with the ring collected.

These visits do not cover a continuous route to seven rings or a saved
campaign. The original entry check at `5bd02113e2` also exposed a read of
the rival art at `$382DC6` beyond the S&K window. The
[Mushroom Hill check](https://github.com/OpenGGF/OpenGGF/pull/1721)
covers that resource separately.

Original-cartridge [audio qualification](architecture/validation/2026-10-28-tas-support-audio.md)
covers NTSC ROM resources, PCM output and restore/reused-boot identity. Live PAL
music repeats on services 6, 12 and 18 for standalone Sonic 3, and on services 6,
11 and 16 for Sonic & Knuckles and locked-on play. Service tests also cover SFX
repeat order and rewind across a repeat. The
[SEGA chant timing limit](#sega-chant-mailbox-and-sub-frame-timing) applies when
the original Sonic 3 title starts or stops PCM.

## KosM Adjacent-Memory Corruption

**Kind:** Other

The shipped overflow can write beyond the KosM queue into adjacent native mode
state. `s3k-standalone:3`, `s3k-legacy-mode:1` and `s3k-mode:1` remain unsupported:
OpenGGF keeps semantic queue/admission ownership and rejects overflow instead of
emulating a RAM layout, arbitrary cross-writes or CPU execution. This is an
explicit reimplementation boundary, not an impossibility claim or a promise of
future hardware emulation. The historical limitation and ordinary capacity/free-slot
controls remain recorded in the [support assessment](architecture/validation/2026-10-26-tas-supportability.md#kosm-overflow-and-corrupted-mode-switch).

The exclusion does not waive native ORT cursor/allocation recovery, typed reset
state, logical art-slot last-writer behavior or existing prepared-work timing
contracts. Those are represented by their own game-state owners. It introduces
no global `FixBugs` switch and does not change the separately authorized S2
sideways-platform safe-admission exception.

---




## SSZ Metropolis orb allocation and first dispatch (resolved local owner, 2026-10-21)

**Kind:** Other

The head retains `CreateChild1_Normal` forward allocation. The first orb now uses
`AllocateObject` globally, stays in routine0 until its own dispatch, and initializes
itself plus at most six global siblings before returning at `loc_7AE12` without an
orbit, collision-list entry or draw. Failed allocation shells are excluded from the
ship's raw child list; successful prefixes persist without retries. The
[act-1 component evidence](architecture/validation/levels/s3k-ssz-act1.md#mtz-orb-allocation-and-first-dispatch--2026-10-21)
tracks managed slot order, publication and rewind boundaries. This closes the
source-supported initializer omission; current cold-route impact and new native
acceptance remain unmeasured. Existing freed-parent lifetime limits remain open.

## Large-bubble character branch (resolved local owner, 2026-10-14)

**Kind:** Other

The bubble checks the player routine address at sonic3k.asm:64757-64761. Registration aliases
such as`sonic_p2` are not native character routines. Sonic's rolling branch
clears Roll and restores9/19 with Y−5; `loc_2FC5A` retains Roll and writes
literal9/15 with Y−1 for other native characters, including Knuckles whose
usual standing radius is19. The local object now uses persistent identity
and preserves the native center-word adjustment. Seven actual Sonic/Tails/
Knuckles alias vectors pass, as do six legacy pickup/priority/RNG cases and
two recreation checks. These focused checks do not certify HCZ routes, native
whole-scene/audio parity or every supported donor/team interaction.

---

## Air Countdown Digits: Rebuilt Mapping Frames Instead of VRAM DMA

**Kind:** Other

**Location:** `Sonic3kObjectArtProvider.loadAirCountdownDigitArt()`, `S3kAirCountdownObjectInstance.java`
**ROM Reference:** `sonic3k.asm:33360-33367` (`AirCountdown_Init`), `sonic3k.asm:33529-33556` (`AirCountdown_Load_Art`)

### Original Implementation

`Obj_AirCountdown` points at a single mapping table for its whole life:

```asm
        move.l  #Map_Bubbler,mappings(a0)
        tst.b   parent+1(a0)
        beq.s   loc_1819E
        move.l  #Map_Bubbler2,mappings(a0)
loc_1819E:
        move.w  #make_art_tile(ArtTile_Bubbles,0,0),art_tile(a0)
```

Mapping frames `$00`-`$08` are bubbles drawn from `ArtNem_Bubbles`. Frames
`$09`-`$12` all resolve to the *same* one-piece frame (`word_2FD7A`) whose 2x3
piece sits at tile `$384` past `ArtTile_Bubbles` — i.e. `ArtTile_DashDust`.
The frame therefore selects nothing on its own; `AirCountdown_Load_Art` DMAs six
tiles from `ArtUnc_AirCountdown + (frame - 9) * 6` into that fixed VRAM window
every time the mapping frame changes. P2 uses `Map_Bubbler2` and
`ArtTile_DashDust_P2` so the two players don't overwrite each other's digit.

### Our Implementation

We have no VRAM window to overwrite, so the provider builds a separate
`AIR_COUNTDOWN_DIGITS` sheet: the ten ROM mapping frames are re-emitted with the
ROM's own geometry (offsets, size, flip, palette, priority) and each frame's tile
index moved onto its own six-tile slice of `ArtUnc_AirCountdown`. The object
picks that sheet for frames `>= $09` and the shared `BUBBLER` sheet below it.

### Why This Is Acceptable

The mapping geometry and every art byte still come from the ROM through the
normal ROM-loading pipeline; only the indirection changes — a per-frame tile
base replaces a per-frame DMA into a shared window. The rendered result is
identical, and because both players read from the same immutable source art
rather than a mutable VRAM window, the P1/P2 `Map_Bubbler`/`Map_Bubbler2` split
collapses to a single shared sheet with no visible difference. Emulating the DMA
would mean modelling `ArtTile_DashDust` as mutable VRAM shared with the dash
dust, which buys nothing the tile rebase doesn't already give us.







## `s3k_kos_direct.prepared`: a sub-frame ROM bit compared against a boundary-granular model

**Kind:** Hardware limit

The original in-progress comparison in `LoadQueueComparisonProjection`
applied once in the 10 August inventory, on Angel Island complete-run
frame 6349, direct job 36. It concerns a job which will finish later.

A separate [retirement window](architecture/validation/trace/2026-12-14-five-game-trace-validation.md#the-last-direct-queue-slot-during-retirement)
appears in the December recordings. `Process_Kos_Queue_EndReached`
writes the two end cursors, clears bit 15 and then decrements the count
(sonic3k.asm:2970-2975). An interrupt after both cursor writes
and before the decrement can show one finished slot. Only a completion on this
same row, the exact retired production job and both matching end
cursors permit comparison at that boundary. The comparison represents
the slot just before the decrement with bit 15 clear. It leaves the
recorded state and the production queue untouched.

### The compared field is not "prepared"

The recorder projects this field from bit 15 of `Kos_decomp_queue_count`
(`tools/tracechaser/bizhawk-headless/src/Recording/LoadQueueStateProjector.cs`:
`bool prepared = (rawCount & 0x8000) != 0;`). In the ROM that bit means
**decompression is in progress right now**, not "prepared":

- `Process_Kos_Queue_Main` (`docs/skdisasm/sonic3k.asm:2877-2878`) sets it with
  `ori.w #$8000,(Kos_decomp_queue_count).w` — commented in the disassembly as
  "set sign bit to signify decompression in progress" — immediately before entering
  `Process_Kos_Queue_Loop`.
- `Process_Kos_Queue_EndReached` (`docs/skdisasm/sonic3k.asm:2970-2973`) clears it with
  `andi.w #$7FFF,(Kos_decomp_queue_count).w` when the stream ends.
- `Set_Kos_Bookmark` (`docs/skdisasm/sonic3k.asm:2851`) only **reads** the bit, to decide
  whether to redirect a preempting V-int's `rte` to `Backup_Kos_Registers`. It is not a
  work quantum and it neither sets nor clears the bit.

A recorded row therefore reads the bit set only when that frame's V-int happened to land
**inside** `Process_Kos_Queue_Loop` — a sub-frame 68000 cycle position. Frame-granularity
state cannot reconstruct it, in this engine or in principle.

### The engine's model, and why it can only err in one direction

`S3kKosDecompressionQueue.afterTimingService` arms the serviced FIFO head at each
`PRE_MAIN_LOOP` boundary and disarms it only when the recorded completion edge fires. The
engine's flag therefore means "the head survived a service boundary before its recorded
completion", which is a **boundary-granular over-approximation** of the ROM bit: it can
read true one or more boundaries before the ROM's V-int first landed in the loop, but it
cannot read false while the ROM is mid-loop. (The flag is comparison-only: `preparedEntries`
is read solely by `QueueDiagnosticSnapshot` capture and by rewind `capture()`/`restore()`;
no gameplay, art, or scheduling path consumes it.)

The excusal mirrors that asymmetry exactly. Only `actual=true / expected=false` is excused,
and only while the head's own recorded completion edge (matched by kind, ordinal and
submission fingerprint) still lies strictly in the future. `actual=false / expected=true`
stays a hard error forever — the engine claiming decompression was not in progress while
the ROM was mid-loop means a completion landed early, which is a real timing defect.
`busy`, `active_source`, `active_destination`, the waiting fingerprints, and the module
queue's `prepared` are all still fully compared.

The asymmetry is structural, not merely gated. The excusal's only effect is to raise the
*expected* row's `prepared` to true, which by construction cannot conceal an actual value
of false. Widening the polarity gate alone is therefore a semantic no-op — verified by
mutation: forcing the branch to accept both polarities left all of
`TestLoadQueueTraceComparison` green. The mutation that *would* be dangerous is changing
the rewrite to mirror the actual value instead of forcing true, and
`keepsReverseInProgressPolarityAsError` fails on exactly that.
`keepsInProgressBitComparedWithoutFutureRecordedCompletion` likewise fails when the
`rawFrame > frame` guard is removed. Both were confirmed by running the mutations.

### Refuted alternatives — do not rerun these

Measured against the 1-error baseline at `b5975c195` (frame 6349,
`queue.s3k_kos_direct.prepared` expected=false actual=true):

1. **Reordering the module and direct service passes** — breaks direct job ordinal 38 with
   a hard `IllegalStateException`, not a comparison error.
2. **Never setting the engine bit** — 37 errors, first at frame 64. 36 rows genuinely
   require it TRUE.
3. **A provenance rule** (distinguishing the false row by where the entry came from) — 29
   errors, first at frame 64. The TRUE rows and the FALSE row share routine, size class
   (`$800` words) and provenance, so no provenance predicate separates them.

### Rejected: a recorded decompression-start edge

Extending the v5 `hardware_timing.jsonl` stream with a decompression-**start** edge would
reproduce the bit exactly, and was rejected as a hard-rule-4 violation. A start edge
releases no engine work: nothing waits on it, no prepared ROM-backed job becomes ready
because of it. Its only observable effect would be to set the value of a compared field,
which makes the comparison a checksum of the sidecar against itself. Rule 4's test is
whether a recorded input only changes *when* real engine work becomes ready; a start edge
decides *what* a compared row says, so it is outside the exception however well the ROM
behaviour is cited.







## Moving rings during an interrupted object pass

**Hardware limit.** The engine completes an object pass before sampling
its moving rings. On the cartridge a vertical interrupt can occur before
the later slots move. In the original Sonic and Tails movie this left
slot 17 waiting in Marble Garden on six inputs and slots 71 and 72
waiting on one Mushroom Hill input. On all seven inputs the same
`Process_Sprites` call returned after the interrupt with the level
counter unchanged (sonic3k.asm:7922-7927).

The [ring comparison](architecture/validation/trace/2026-12-14-five-game-trace-validation.md#moving-rings-in-the-continuous-movie)
retains these differences on the physical inputs. Compare the positions,
fractions and velocities again at the end of each step to distinguish
them from persistent motion errors.

## SEGA Chant Mailbox and Sub-Frame Timing

**Kind:** Hardware limit

The title owns the three-second logo hold and the start and stop commands in
`Wait_Sega` (s3.asm:4873-4889) and `Wait_SegaS3K` (sonic3k.asm:5517-5532).
Original Sonic 3's `zPlaySEGAPCM` (Sound/Z80 Sound Driver.asm:4372-4422)
copies and clears the three input slots on entry and clears them again on
exit. The subsequent `zUpdateEverything` (Sound/Z80 Sound Driver.asm:653-701)
either skips dispatch or replaces the copied entries with fresh input.
Original Sonic 3 therefore drops the old requests, including a stop byte
consumed by the chant. Sonic & Knuckles omits the two transfers.

Before those transfers, `zPlaySegaSound` (Sound/Z80 Sound Driver.asm:2703-2719)
stops active music and SFX in both drivers. `TestSonic3kCartridgeAudio` checks
the entry stop on all three cartridge profiles, plus request survival at
natural completion, explicit stop, and rewind. The engine accepts input at
presentation boundaries and renders the DAC byte cadence. The exact
ordering of a 68000 mailbox write, DAC byte, and V-INT inside a presentation
interval remains outside the engine's timing model.

---







## SOZ Spring Vine: Failed Display Allocation

**Kind:** Other

**Location:** `SozSpringVineObjectInstance`, native `Obj_SOZSpringVine` (`$40786`).

The native initialization does not guard all subsequent child writes after a
failed display-object allocation. OpenGGF leaves the controller active without
a display when no slot is available, rather than emulating writes through an
invalid allocation result. Normal successful allocation retains one later-slot
display child with eight pieces. Allocation-failure RAM corruption is outside
the spring-vine parity claim.








## SOZ Background Event Modes and Torch Animation

**Kind:** Engine feature

**Widescreen arena admission:** `sub_55E96`'s `$4310` gate is evaluated at
its centered native-width viewport origin. Comparing the wider outer left edge
prevented admission at widths 640/800 because the player reached the solid
`$4438` wall first. Native width preserves the ROM condition. This is a viewport
extension; it does not certify wider cold routes or native pixel identity.

**Widescreen pyramid residency:** the Act1 event source window covers the
viewport plus alignment/shimmer margin, instead of repeating its first 512px.
The BG-high color/mask passes use the main pass's source period. Native-width
residency stays 512px. Wider views extend the authored right edge with repeated
ROM masonry. The wide view's right edge locks at the native arena view's edge
(`$4310+320 = $4450`), so the player's `$4438` stop reads as the screen lock and
the foreground wall at `$4500` stays offscreen. The native arena spans 720px; a
wider view lowers the arena minimum below `$4180` and shows level art left of it,
and admission uses the focused player's `$43B0` position. This is
an intentional presentation extension, not native scenery or modified collision.

**Native low-level limits:** failed spring-vine allocation can write foreign SST
bytes (above). Cork quiet-skid polling and the boss charge's failed-allocation
terminal poll can also read bytes belonging to an arbitrary foreign object.
Known SOZ terminal states are represented, but no arbitrary SST-byte service is
invented to reproduce unrelated memory contents.

Open SOZ items (service timing, the module FIFO abort, pixel certification) are
tracked in [S3K known bugs](status/s3k-known-bugs.md) and the frontier log; route,
rewind and compatibility evidence lives in the
[SOZ plan](architecture/plans/2026-09-15-soz-methodology-v2.md) and per-act matrices.

---

## Death Egg widescreen backgrounds

**Kind:** Engine feature

Both cartridge acts use a fixed 320-pixel view (`PlainDeformation` and
`DEZ1_BackgroundInit` / `DEZ2_BackgroundInit`). Wider views intentionally keep
one centred native image. Act 1 reflects 32-pixel strips of its outer wall
tiles. Act 2 has no complete planet sides in the ROM: the renderer reflects
64-pixel surface strips outside the native crop, vertically remapped onto a
circle inferred from the indexed-art horizon. No generated bitmap or terrain
mutation is involved. The original 320 centre pixels and native viewport are
unchanged; the additional scenery is an engine presentation choice, not native
pixel parity. Surface repetition can be visible at the widest aspect.

See the [bring-up audit](architecture/audits/2026-09-22-sk-zone-bring-up.md)
and `TestS3kDezWidescreenBackground` for width, fade and load-boundary checks.


## LRZ1 and DEZ2 widescreen arena framing

**Kind:** Engine feature

The cartridge renders 320 pixels: LRZ1 `word_784E8` fixes camera X at `$2C00`,
and DEZ2 `word_7F0C6` permits `$3400..$34E0`. On wider displays, the engine
centers that original camera window by subtracting half the extra width from
its visible limits (240 pixels at 800). This is an intentional presentation
difference; surrounding level art that the cartridge never displayed at those
locks becomes visible. Native min/max words still define player walls.
`NativeViewportFraming` provides the calculation; the internal zone policy
`NativeArenaCameraFraming` opts in through captured runtime state. It does not
apply indiscriminately to other zones or rewrite their camera behavior.

LRZ arm placement, projectile/debris lifetimes and release thresholds use the
native-framed camera, preserving their world positions. The choice survives
LRZ's seamless act rebase and DEZ's escape, then resets with fresh zone state.
The native 320px LRZ arrival matches all 600 pre-change CSV rows; the 800px
arrival matches the same gameplay rows with camera X exactly 240 pixels left.
This is engine regression evidence, not a new native parity certification.

## Death Egg escape ship on widescreen

**Kind:** Engine feature

After a hit, loc_80264 (sonic3k.asm:171480-171498) lets the camera
catch up to the ship at `$100` pixels. After the last hit, loc_802C0
(sonic3k.asm:171515-171523) retires it past `$180`. Both distances assume
a 320-pixel picture. At 800 pixels the player could see the whole turn
and watch the defeated ship disappear in mid-air.

In campaign, practice and Boss Rush, `DezFinalEscapeShip` travels the
extra distance to the right edge in the same time, in both Native and
Edge modes. Its hit box travels with it. The original motion still sets
the return and departure times. Published races and their replays keep
the original positions and removal point at every width for compatibility
with the 0.8 racing build. The explosions and beaten face appear in all modes.

## Death Egg chest laser on widescreen

**Kind:** Engine feature

The giant robot’s laser runs across the whole picture. On frame `$1E`,
sub_80FA6 (sonic3k.asm:172742-172773) checks the players against
word_80FF2 (sonic3k.asm:172776-172777). Its `$120`-pixel reach covers the
original picture with room to spare. In wider Native and Edge views,
`DezFinalBeam` extends the damage area to the right edge when the original
range falls short. Published races and replays on `s3k:23:0` retain the
original damage area even where the extra length is visible.

## SSZ Act 2 Widescreen Background Columns

**Kind:** Engine feature

The encounter's `loc_58F46` / `loc_5904A` supplies twenty VSRAM column words for
320 pixels. `SszAct2Deformation.columns` preserves those words, including the
native forward-copy overlap at the right edge. Wider viewports continue the last
native column's offset through their additional columns. There are no native
words for that extra view; repeating the boundary keeps the extended clouds
coherent without treating adjacent work RAM as scroll data. The native window
and its horizontal wave are unchanged. This extension is engine presentation,
not a claim of a native widescreen reference.


The seeded island presentation also extends its last native visible Plane B
tile column into the extra width (both margins, around a centred native window,
from the start of Knuckles' ending: see
[ending scenes in a wider picture](#ending-scenes-in-a-wider-picture)). The ROM draws a512px plane but shows320px;
reading the wider authored layout exposed unrelated cloud strips. This separate
projection preserves native columns, priority and vertical sampling. Its native
viewport remains byte-identical in the inspected checkpoint, while the extra
width is an engine-authored presentation extension.


SSZ2's crane and transformation pans project the original320px camera window
into the selected width. Native min/max words, pan completion and player limits
remain separate. The crane holds the visible left edge at zero until enough
world space is available; the transformation pans six native pixels per pass.
At800px its displayed endpoint is336, so the view ends at1136 inside the nine
foreground blocks, instead of extending to1376. The Master Emerald has a
ROM-backed static visual precursor in wide views until `loc_7C818` starts drawing;
this intentionally differs from the ROM's invisible-until-dash allocation, with
no early object slot, collision, palette or PLC activity. Mecha's high hardware
priority is original ROM behaviour, not a widescreen exception.


Presentation correction (2026-09-27): the cold Knuckles final-fight movie
at800px shows black pixels beneath the floating island and missing cloud bands
(e.g. input4658). The unchanged develop58001b58e reproduces the gap with every
frame rendered; the concurrent glide-reset candidate is not its origin. The
native320 capture shows clouds in that region. Existing ending-plane extension
checks did not certify this earlier encounter mode. The shared finite-world
clip now tests camera/world coordinates rather than deformed texture samples,
preserving native cloud wrapping inside the visible level. The focused GPU
regression reproduces the old missing interior pixels and covers both physical
edges, drift directions and sprite-priority masks. See the SSZ2 matrix and
campaign audit for execution and delivery status.

Knuckles terminal overlap correction (2026-10-17): the eyecatch now preserves
native child order during SAT collection and reverse order during direct
drawing. Its declared native 320 NTSC Super-emerald checkpoint matches the
emulator's original active RGB exactly after a 70-pixel old-code GPU failure.
This is one SSZ2 component checkpoint; whole-terminal, cold, PAL/PCM, wide and
donor presentation limits remain in the
[ending matrix](architecture/validation/levels/s3k-ending.md#knuckles-eyecatch-native-sat-priority--2026-10-17).

## Ending scenes in a wider picture

**Kind:** Engine feature

The cartridge shows 320 pixels. On a wider display the ending scenes fill the
picture: the internal level `$0D01` (the rescue, Angel Island's rise or the
Super Emerald return, the reunion and credits) and Knuckles' ending in Sky
Sanctuary act 2, from the white screen of Mecha Sonic's final defeat. Their
closing art on black (the terminal pictures and the large logo, ending flag 3)
is 320 pixels of art with nothing beside it and stays between the usual
locked-arena bars. The native 320-pixel window in the middle is the cartridge's
picture; everything beside it is engine presentation that the cartridge never
drew. `EndingWidePlanes` and `EndingWideStage` own it, and both return the
native answer at 320 pixels.

**Tile planes.** The scenes draw their sprites at native screen positions,
centred in the wider picture. Their planes are scrolled by native words, which
the tile pass measures from the picture's left edge, so each plane image is
handed to the tile pass one margin further right. Before this the planes stood
one margin left of the sprites behind the mask.

- `$0D01` Plane B is drawn 512 pixels wide and scrolled line by line: it
  repeats beside the native window, as the VDP's name table does.
- `$0D01` Plane A keeps the retained name table inside the native window, stale
  cells included. Beside it, Angel Island's own level layout (the Super Emerald
  return) simply continues. The rescue's layout is a scratch sheet that keeps
  other shots' art just outside what each shot draws (the opening starfield lies
  beside the island), so during the island pan only the columns the pan itself
  draws are shown (`$290`-`$3BF`: `loc_5AB36` parks the plane at `$140`, the pan
  ends at `$260`, and `DrawTilesAsYouMove` draws `$150` ahead), ahead of its
  leading edge as well as behind it. Elsewhere the name table's own cell is
  shown while it still holds what was last drawn there, and nothing once the
  leading edge has reused it.
- Sky Sanctuary's island Plane B repeats its nearest native column in each
  margin (see the section above), and the twenty column words of `loc_58F46`
  that float the island follow it: each 16-pixel picture column takes the native
  column under its centre. That is exact at 352 and 800 pixels; at 400 and 528
  the margin is half a column, so a strip of up to 8 pixels beside the island's
  box takes its neighbour's word.

**Sprites.** The ending scripts are written in native screen coordinates and
use them as their clock (an aircraft waits at `$40`, turns at `$220`, a cloud
is deleted at `$200`), so no position word changes. A group that moves together
(an aircraft with its pilot, rider, flames and tow) is drawn displaced by one
shared amount taken from the group's native extent: the whole margin while its
tail is outside a native edge or its head has reached one, nothing while it is
clear of both, eased over 32 pixels. It therefore enters and leaves at the real
edge on the frame it enters or leaves the cartridge's screen, and near an edge
it crosses the margin faster than its native speed (about twice at 400 pixels,
more at wider settings). Clouds are independent and are spread evenly over the
wider picture. Sprites that never cross an edge (the island's own sprites, the
birds and dolphins, the logo and pose art, the credits text) keep their native
places.

**Limits.** In Knuckles' flight the drifting cloud layers of Plane A take their
parallax from the centred arena camera, as in every centred arena, so inside
the native window they are not at the cartridge's phase. Plane B repeats every
512 pixels, which shows at 528 and 800. At 800 the Super Emerald return shows a
few pixels of unloaded art at the right edge, past the end of Angel Island's
layout. None of this has a native reference: it is an intentional presentation
extension. `TestEndingWideStage`, `TestEndingWidePlanes` and
`TestS3kEndingWidescreen` cover it.

## LRZ boss lava-plane presentation

**Kind:** Other

The boss pool now uses its ROM high-priority background tiles over the
low-priority foreground lava wall, including the per-column slope and matching
sprite mask. The background source window follows the arena instead of retaining
the initial Death Egg image. Native-width fight footage confirms the visible
pool; synchronized native pixel comparison and widescreen route coverage remain
open in the [boss-act matrix](architecture/validation/levels/s3k-lrz-boss.md).
The ordinary cold Sonic+Tails route reaches HPZ with deterministic rewind at
62 boss-act/exit spots; this does not certify the remaining width, donor and
lifecycle combinations.

LRZ horizontal-button orientation correction (2026-09-29): both act skins now
preserve placement flips, matching `Obj_LRZButtonHorizontal`
(`ori.b #4,render_flags(a0)`). The draw call previously forced both flips off.
Press/release and recreation checks cover both acts and all four orientations;
inherited route and whole-scene presentation gaps remain in the act matrices.


LRZ Toxomister correction (2026-09-29): the stalk uses its native sub-sprite
centre, and only the seven animated puff children draw the cloud. ROM growth
and shrink/delete scripts replace the static tiny puffs; the native brief
upward dispersal remains. No intentional discrepancy is introduced. See the
[LRZ1 evidence and capture limitation](architecture/validation/levels/s3k-lrz-act1.md#toxomister-presentation-and-dispersal-2026-09-29).

Toxomister facing follow-up (2026-09-29): the mapping flip now matches
`Find_SonicTails` / `Change_FlipX` (set bit0 when the nearest player is right),
including the side of the next breath. Facing away was an implementation error,
not shipped-ROM behavior.

LRZ lava-fall art correction (2026-09-29): `loc_436EE` uses literal tile `$0D3`,
not `ArtTile_LRZMisc` (`$3A1`). The drop sheet now binds its four 4x4 pieces
to terrain tiles `$11B–$13A`; the mappings normalize `$48/$58` to sheet offsets
`0/$10`. This resolves the garbled drops without changing their timing.

LRZ swinging spikeball chain correction (2026-09-29): chain rendering no longer
subtracts the ball radius from `sub_43604`'s centre coordinates. Its own mapping
already supplies the piece offsets, so the links and ball share their anchor.

LRZ rock-crusher visibility correction (2026-09-29): initialization now submits
`ArtKosM_LRZRockCrusher` and the boss-explosion PLC at `loc_90188`, uploading
and refreshing the registered level sheet. Previously only palette/children
were initialized, leaving the crusher's tile bank unloaded. The pre-existing
`loc_90368` enemy-art requeue omission remains outside this visibility fix.

LRZ crusher timer dispatch correction (2026-10-29): the timer child's initializer
now falls through into its first decrement, matching `loc_90502` / `loc_90512`
(`sonic3k.asm:197446-197453`). The previous initializer returned with179 instead
of178, delaying the world-change request and generated collapsing bridge. Native
same-input observations identify the bridge's first contact before the later
Knuckles route deaths; this local correction does not certify those routes or
Act2. See the [bounded causal record](status/trace-frontier-log.md#2026-10-29--lrz-crusher-timer-first-dispatch-and-route-death-attribution)
and [Act1 matrix](architecture/validation/levels/s3k-lrz-act1.md#native-crusher-timer-first-dispatch--2026-10-29).

LRZ fireball-launcher flip correction (2026-09-29): launcher rendering retains
both placement flips, and `loc_42C1A`'s copied render flags now survive shot
creation, movement and rewind recreation. Previously leftward shots retained
rightward artwork, and both parent/child draw calls discarded vertical flips.

LRZ1 miniboss arm explosions (2026-09-29): `loc_78B86` now creates the
subtype6 explosion controller instead of one visual explosion. Each of the12
retiring ring parts emits three randomized bursts at three-frame intervals.
The hand-to-anchor retirement delays and surviving opposite arm are unchanged.
A follow-up to `1f620513a7` registers the missing LRZ1 boss-explosion renderer
against PLC tile `$500`: the earlier sequence-only fix still left every burst
invisible. This also supplies the main defeat and crusher explosion drawing path.

LRZ1 miniboss main defeat explosions (2026-09-29): `loc_78C60` now allocates
the subtype0 controller, preserving its31 randomized bursts across the
drill/body’s defeat. Previously that controller was reduced to one visual
explosion. The firing hands’ three-burst sequences are covered by the arm fix.

LRZ1 ending signpost pole (2026-09-29): `Obj_SignpostStubMain` calls
`Child_GetPriority`, copying both the sign face’s sprite bucket and art priority
bit. The pole now does the same, preventing high-priority foreground tiles from
hiding it below an otherwise visible sign. This shared child behavior also
applies to the other S3K signposts without a zone-specific rendering exception.

### SSZ arrival presentation correction (2026-09-30)

The arrival beam no longer draws a floating teleporter pad: the ROM multi-sprite
renderer skips the main image when its mapping frame is zero. Title-card entry
also preserves an already-locked arrival camera instead of forcibly snapping it
to the player and clamping it to the floor bound. The small rise to camera
`$BA8` followed by settling at `$BC0` remains intentional ROM behavior.
See the [Act1 matrix](architecture/validation/levels/s3k-ssz-act1.md#arrival-camera-and-beam-presentation-2026-09-30)
for focused contracts and inherited visual gaps.

### SSZ opening Death Egg mask (2026-09-30)

The opening also restores `loc_65794`'s separately allocated camera tracker
(`loc_66072` / `loc_6607E`). It publishes the signed, word-wrapped half-camera
delta before the Death Egg, its mask and its cloud update. Without that owner,
`_unkFA84` stayed zero and running right pulled the rising Egg too far left.
The helper's previous-camera word and initialization state are captured for
rewind and recreated with the cutscene graph.

Resolved the rising Death Egg drawing through the skyline: `loc_65B24` sets
`Spritemask_flag`, and SSZ now enables the SAT post-pass used by its frame `$C`
mask. The low art priority and bucket `$380` remain ROM values. See the
[Act1 matrix](architecture/validation/levels/s3k-ssz-act1.md#ssz-presentation-fixes-2026-09-30)
for focused evidence and remaining coverage.

SSZ opening bridge (2026-09-30): resolved the invisible outer sections.
`sub_45026` supplies three frame-zero subsprites spaced `$40` apart. The
renderer now draws the full `$C0` span and preserves the ROM art priority.

SSZ elevator facing (2026-09-30): `loc_45400` now clears both render flips
when grabbing a player. The native `$E5`/`$E9` mapping selection keeps logical
facing intact and avoids reversing the left hang pose.

SSZ EggRobo attachment (2026-09-30): the body now renders from its live native
position rather than inherited spawn coordinates. Gun and flame copy the body's
horizontal and vertical render flips in MAIN, including mirrored child offsets;
raw birth and INIT keep their cleared flips and unmirrored birth positions.
The muzzle flash copies only horizontal facing and always starts at GunY-4.
`sub_91930` retains delayed hover Y, falls back to live Y while `$32` is zero,
and latches gun position/flags during firing. The flame uses live Y from
`Refresh_ChildPositionAdjusted`. The fly-by uses the ROM's scaled art and mappings on each scale step.
The fly-by now retains the native waiter's saved-return low word `$151E` in its
Y fraction when mode0 initializes (`Obj_EggRobo $91518`, `loc_91874`, `sub_86180`).
Both historical Main and the preceding candidate cleared that residue. Focused
component controls exercise the resulting public-position carry and destructive
restore/forward replay before and after initialization; they do not measure its
ordinary route impact or explain the Main/current outcome difference. The separate
generic coarse-X unload path is unchanged. See the
[fraction qualification](architecture/validation/levels/s3k-ssz-act1.md#native-waiter-residue-in-fly-by-y--2026-10-21)
for exact source, red/green results and remaining route/native limits.
The [bounded enemy-art request leaf](architecture/validation/levels/s3k-ssz-act1.md#enemy-art-production-and-restoration-requests--2026-10-21)
adds native title-owned `17B17E -> A000` and post-pairing fly-by restoration
requests, each paired with real physical/timed work and one claim owner.
The [incidental-backpressure followup](architecture/validation/levels/s3k-ssz-act1.md#incidental-producers-and-armed-title-backpressure--2026-10-21)
retains armed title intent when either FIFO blocks and rejects an incidental
request that has no logical slot, without adding a retry owner or claiming
native overflow parity.
It retains the existing copied-module DMA contract. Authentic shared scratch
writes, live RAM reads at DMA drain and displayed residency generations remain
open; prepared standalone EggRobo sheets do not prove those properties.
The [bounded vertical-flip correction](architecture/validation/levels/s3k-ssz-act1.md#vertical-facing-and-child-y-offsets--2026-10-20)
is qualified with explicit flags0/1/2/3 component inlets, CPU/SAT replay output
and fresh complete-world restoration. Stock SSZ1 placements contain only flags0/1;
natural vertical-facing route relevance and native pixel parity remain unproved.
The inherited Shot shield descriptor now retains native byte `$2B=0` and
capability `NONE` through charge and motion. Real-shield contact still gives
ordinary shield-loss hurt; the former false descriptor only enabled a redundant
no-op deflection callback in the inspected stock consumer. The
[bounded shield contract check](architecture/validation/levels/s3k-ssz-act1.md#eggrobo-shot-shield-descriptor--2026-10-21)
does not establish a cause or correction for the separate cold-route failure.
The specialized animal launch is now source-backed and independently qualified:
fixed Rabbit/Chicken table, one full RNG draw, captured parent facing, direct
WALK/FLY entry/frame1 and stationary first draw, with persistent native render
flip through recreation. This resolves that component's launch gap, not the
cold Sonic campaign: the unchanged original case still dies at49613 after the
repair; actual coldAnimal629 parent/callback and first post-fix split remain
unobserved. [Bounded tests, source pin and limits](architecture/validation/levels/s3k-ssz-act1.md#r29-native-eggrobo-animal-launch-unit--2026-10-17).

- SSZ EggRobo rewind restores its live x/y spawn metadata after the base badnik
  restore; recreated moving bodies and attachments retain the captured position.

SSZ diagonal collapse (2026-09-30): the intact bridge stops drawing after
fragment allocation. Debris inherits the native flip and art priority, and
retains the full6..48 word delays instead of truncating them through the
two-bit `ObjectSpawn.renderFlags`. The shared flat-bridge fragment owner uses
the same corrected delay/flip contract and stops drawing its intact image.

- SSZ rotating post/carrier player poses use the ROM table's direct render flips
  and retain incoming facing, keeping the displayed pose aligned to the rotation.

SSZ EggRobo position restoration uses standard generic/badnik capture: inherited
position state stays synchronized to native x/y, without a custom restore hook.

- SSZ1 cloud-mode transitions keep the background source window aligned to the
  displayed vertical scroll, eliminating the blank entering frame. Rewind
  re-render restores the displayed mode and intermediate HScroll words.


## Blue Spheres on widescreen

**Kind:** Engine feature

The [wide picture](architecture/designs/2026-12-30-special-stage-looks.md#blue-spheres-on-a-wide-screen)
continues the stars, ball and grid past both edges. The extra cells only
draw. The ROM drops a whole sphere once its centre passes the edge of the
picture. Here it carries on along the same path, so for a few steps part of
it still covers the outer 16 of the original columns. Messages travel on to
the wider edges. The rest of the middle 320 columns stays the same in
Original unless the player moves the counters to the corners.

The optional [3D displays](architecture/designs/2026-12-30-special-stage-looks.md#blue-spheres-in-3d)
move between the ROM pictures. During a turn the far cells follow the
curvature of the floor as it changes direction. Their centres can differ
from the table positions near the horizon. The game always uses the
same grid to decide what the player touches.

[Modern](architecture/designs/2026-12-30-special-stage-looks.md#blue-spheres-in-modern)
uses the same camera as 3D. It draws its own tiles, spheres, jewellery and
lettering, smooths the runners and adds reflections. The game still supplies
the palettes, poses, counters and the moment each cell changes.

## Blue Sphere player projection and shadows (local correction, 2026-10-17)

**Kind:** Other

The renderer uses the ROM integer player and sidekick projection from
`sub_953E` and `sub_A206`. It draws the fixed 4x4 `Draw_SSShadows` operators
behind ordinary sprites after boot fade and captures the publication phase
for rewind. [Projection and shadow checks](architecture/validation/levels/s3k-hpz-sanctuary.md#blue-sphere-presentation-components--2026-10-17).

Commit `e79e1334bc` applies the unsigned `$54` priority gate and resolves the
first opaque sprite pixel in SAT order before clipping against Plane A.
The native-v2 versus engine-v11 comparison had zero RGB differences in all
12 sampled stage-reveal frames (+0 through +22 by two), including the former
+22 overlap mismatch, and in all 17 sampled results frames. The reveal
samples include the HUD. `TestS3kSpecialStageSphereMappings` and
`TestS3kSpecialStageSpritePixels` cover ROM mappings and GPU composition.
[Capture protocol and test evidence](architecture/plans/2026-10-13-s3k-playable-completion.md#blue-sphere-sat-ownership-and-plane-a-composition--2026-10-17).

Whole-stage live HUD changes, transparent HUD plane composition, dense SAT
limits, whole routes, cold routes, donor configurations, PAL and PCM remain
unmeasured. The independent rewind fade-publication correction has its own
gateway and release-latch checks. [Rewind evidence](architecture/plans/2026-10-13-s3k-playable-completion.md#immediate-scene-fade-publication-after-rewind--2026-10-17).

---

## Retained HCZ replay qualification

**Kind:** Other

**Resolved platform landing.** PR #469 makes the HCZ end-boss turbine allocate
the rising platform after the turbine's own slot, so the platform initializes
on its birth pass. In the Sonic+Tails complete-emerald chain, Tails now lands
at the native centre Y `$07BA.EC00` on segment 15, row 1941. The first
non-camera physics mismatch across the three HCZ windows is now Sonic's Y on
segment 15, row 2008 (ROM `$07CE`, engine `$07D0`). The verifier confirmed
that the row 2008 divergence was already present on develop.
[HCZ2 landing verification](architecture/validation/levels/s3k-hcz2.md#end-boss-platform-allocation-and-rolling-tails-landing).

Segment 11 retains 11 camera and 51 animation differences. Segment 13
retains 182 animation differences.

On develop `2a23b59c5b`, the maintained
`TestS3kSonicTailsCompleteEmeraldRunChain` run stops at MGZ admission
(movie cursor 100896). The first unmatched work is a direct
completion at segment 15 raw row 2680 and a module completion at row 2681,
both without a pending engine counterpart. Attribution needs a new
maintained native reference that identifies the queue-submission callers
and records destination admission.

---

## DDZ, LBZ and ICZ component history

**Kind:** Other

R13 residency smoke regression repair (2026-10-17): DDZ component fixtures now
select their existing native fresh-start/no-floor inlet; manual undeclared FF82AF
terrain lookup still explicitly rejects unproduced definition20. LBZ's Death Egg
launch copies two encoded row-pointer words, preserving source bytes and later
mutation aliases through two forced whole-world restore/replay cycles. Exact
pre-edit15/1F/14E and independent ROM-pointer1/1F -> final86 focused/118 affected
guards all pass without skips. This does not requalify HCZ8329/exit, independent
slice/alternate/GLFW or full routes; no CPU/camera/unknown-RAM fallback changes.
[Exact owner evidence and limits](architecture/audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r13-residency-smoke-regressions-native-row-pointers-and-ddz-fixture-entry--2026-10-17).

ICZ1 Knuckles snow-free camera gate (2026-10-21): the native Player_mode3
branch skips ICZ1_BigSnowFall, so its zero snow offset must not block loc_1C9FA
at camera X=$3940. The existing snow-pile wait now applies only to the other
player modes; Sonic retains its settled-pile jump/control-release owner. The
new explicit camera-word component reaches both native thresholds through the
normal event handlers and replays the complete registered world twice. Its
predecessor failed1T/1F at expected background8/actual4; the affected five-class
selection passes29T/0F/0E/0S. This is later event progression, not the CNZ arrival
at player X=$3640 or a cold Knuckles route/ICZ2 handoff qualification.
[Source, commands and limits](architecture/validation/levels/s3k-icz-act1.md#knuckles-snow-free-camera-event-progression--2026-10-21).

ICZ tension-platform rider order (2026-11-05): sequential impulses now consume
native P1 then P2 and the existing extra-sidekick roster, rather than an identity
map's allocation-dependent traversal. Three deterministic discriminators fail
before the correction and pass afterward. The canonical ICZ2 replay remains red
at row483 Y with1,724 grouped errors; the historical1,035 mode swapped the native
launch velocities. Source-epoch and raw-row limits remain explicit in the
[rider-order audit](architecture/audits/2026-11-05-icz-rider-order.md).

ICZ2 crushing-column decoration reconstruction (2026-10-21): the ordinary
partial crossing exposed a strict second-restore mismatch in the child's
immutable birth spawn. `BottomDecoration.recreateForRewind` now retains the
captured record instead of recomputing it from a restore-phase parent position.
Live child Y still follows `parent.y + $B0` (`loc_8A612`); ordinary movement,
solid contact and drawing are unchanged. The original 35T/1F group and isolated
1T/1F captured-context diagnosis remain recorded. The affected group retains
106 passing cases; the separately corrected exact route passes1T/0F/0E/0S with
ten complete-registry rewind windows. Source/input applicability corrections and
partial-route limits are tracked in the [ICZ2 matrix](architecture/validation/levels/s3k-icz-act2.md#maintained-ordinary-partial-crossing--2026-10-21);
this is not a boss, full-act or native presentation certificate.

ICZ R11 synchronous retained16 owner (2026-10-17): Load_Level now preserves
known outgoing pattern groups until existing deferred publication, using current
target collision indices. Unknown placeholder capacity is not exported as RAM;
owned opaque restore also restores saved extent. Independent real-handoff old-red
1/1F -> construction/publication77green; review P2 opaque688/718 old-red1/1F ->
affected4green, with two forced world restores/replays and no skips. These are
separate source epochs. Cold/async/presentation16 carry remains unchanged empty;
R8 natural death/reload, full aux/native/strict trace/routes and combined smoke
remain open. [Exact evidence and limits](architecture/validation/levels/s3k-icz-act1.md#r11-synchronous-known16-handoff-repair--2026-10-17).

R11 ICZ final five exact source/API guards also pass without skips (89633);
Root's bounded P2 resolution inspection has no remaining material objection.
No extra construction/trace/broad re-execution or integration clearance follows.

R38-R41 column stale-air support follow-up (2026-10-17, local a170/db5a): the
native cached offscreen FullSolid skip can retain Air+OnObj and column standing;
that stale record must not restore ground mode before the next playable update.
Only the column opts into the existing airborne-stale-standing capability;
shared solid/movement/CPU/timer/cache/API code is unchanged. Independent real
bubble/column/visible-CPU/normal-frame35->34 old-red after all forced-world
controls becomes green with grounded K-1/natural0/old controls; exact affected
nine-class selection is76/0F0E0S, mandatory S3K4 included.

One unchanged original fullcanonical then completes returnedHCZ14208 with
6553 total=5489physics+1064animation, firstNonCamera11920status0002/0003, lag59,
comparator warn/bootstrap0. Earlier animation3475 remains; runtime output has
468SMPSshadow+2FAST+1markRemembered warnings separately. Six earlier windows are
zero; SS6 entry/HCZ return is observed, but independent seg13 ownership still
fails88306/act1 vs2 and its summary remains incomplete. First8775->11920 and
11118->6553 totals do not prove exhaustive residual-vector equivalence or a
fully green route; only recent5 is retained by the maintained summaries.
Actual campaign8774 Aircaller/native001D producer and the11920 writer remain
unqualified. [Exact old-red/source/focus/canonical/limits](architecture/audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r41-original-canonical-advances-to11920-strict-route-remains-red--2026-10-17).


R44–R48 native follower flight-timeout status (2026-10-17, CPU8930/test779247/4fcd):
both S2 and S3K timeout owners write literal status02, not an OR of Air. The
timeout-only projection clears status without restoring radii/water physics or
clearing native interaction ownership. Independent naturalLEFT S2/S3K old-red
after local restore-forward controls becomes green in exact R46focused156/0F0E0S;
separate declared7F/radii/water controls also pass. R47 original canonical remains
strict **1/1F0E0S**: returnedHCZ complete14208 TOTAL6511=5447physics+1064animation,
firstNonCamera13322status0009/0001, earlier animation3475 retained. Six earlier
windows are completezero; seg13 remains incomplete with ownership88306/act1-vs2
and four suppressed hardware identities. Recent5/aggregate totals do not prove
full-vector/no-regression equivalence. Actual11920 engine caller, native001D
producer and campaign8774 Aircaller remain unobserved/separate. No fresh child
fullguard or fullroute certificate: known LevelManager3153/3144 is parent-owned.
[Exact old-red/source/focus/canonical/limits](architecture/audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r47-original-canonical-firstnoncamera13322-strict-red--2026-10-17).


HCZ restore follow-up R56–R63 (2026-10-18): the independent moving-wall/shake
component's genuine joint12/2F old-red becomes R58's151/1F partial after restoring
scroll producer state and rebinding the event to its recreated managed wall.
The internal supplementary dust owner then restores omitted water/surface state
without changing the public four-field record. R62 exact13-class lifecycle
passes142/0F0E0S, including both immediate full-registry and twice identical-input
forward-B branches in the unchanged moving/stationary tests. All original keys
remain compared. [Exact scope and residual limits](architecture/audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r53r63-joint-hcz-restore-owners-independent-red-to-bounded-green--2026-10-18).
Dedicated supplementary surface-resource recreation/missing-participant cases
remain unqualified at this R62 epoch; R64/R66 below separately qualify native
hand retirement retention. The actual R52 restore caller remains unobserved. This is no
new canonical/slice/alternate certificate or full-vector/no-regression waiver;
existing strict13322/6511 and separate88306ownership remain historical epochs.


HCZ hand retirement R64–R68 (2026-10-18): native044 deletion clears only its own
SST; it does not release Sonic/Tails' held control/status. The local owner now
drops its native grab references without writing players, while preserving the
engine extension-release policy and all normal launch/jump bodies. Unchanged
independent907443 completes two before-birth and two held forced-world/forward/
full-key cycles before the genuine R64 eight-leaf old-red; R66 exact ten-class
149/0F0E0S turns every final native leaf green. [Owners, evidence and limits](architecture/audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r64r68-native-hand-retirement-independent-old-red-to-bounded-green--2026-10-18).
No new route13322, freed-SST next CPU marker, R52 actual restore caller or
full-vector/ownership88306 certificate follows from this bounded component pass.


Fixed-Dust supplementary coverage R68/R69 (2026-10-18): exact real-ROM a9df passes
all four resource/registry cases in a sole six-class74/0F0E0S lifecycle. The
same-player public ROM-art rebuild/all-session twice-forward contract, genuine
older owner-only missing-key reset preserving nondefault ordinary dust, and
P1/P2 removal refusal before partial apply are qualified. [Evidence and limits](architecture/audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r68r69-fixed-dust-resource-and-registry-boundary-coverage--2026-10-18).
Missing-controller/uncaptured-live/active-water-missing-key, cross-session and
player recreation/cache-pixel branches remain unqualified. No new runtime or
public API/pin change, actual R52 caller or route/frontier certificate follows.


**Saved-return fixed title ownership (local composition,2026-10-18):** the existing
bonus-return signal permits the existing fixed SST8 graph during FULL assembly.
The unchanged public-return test now passes the graph/retirement/lease and nine
ROM-parent checks; fresh and ordinary-host controls pass (child168 focused and99
guards). The original route still ends at AIZ2 FIFO capacity with20 unmatched
identities; returned partial21197/first34 busy remains, SS/FDF unvisited. Combined
Root validation and current consume/physical-queue cause remain pending.

[Composition and limits](architecture/plans/2026-10-13-s3k-playable-completion.md#root-composition-saved-return-fixed-title-ownership-and-current-strict-limits-2026-10-18).


Fixed air-countdown raw animation ownership R77–R80 (2026-10-18): native
AirCountdown_ReduceAir and loc_1857C publish Drown17 from the fixed object pass,
including active predeath before ordinary protection/underwater guards. The
S3K fixed manager now publishes that raw byte after successful natural underflow
and reasserts it on active predeath, without resetting mapping/animator history
or changing shared physics/CPU/cadence/API. Genuine independent two-final-case
old-red becomes green in sole R79 twelve-class116/0F0E0S; ordinary decrement
control and new public P1 eight-oracle companion pass. All original3test bodies
remain unchanged. [Source evidence and limits](architecture/audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r77r80-fixed-countdown-owns-raw-drowning-animation--2026-10-18).
Canonical3475 writer and full route are not observed by this component, and
R80 original canonical measurement is separate. Existing digit-art DMA
representation and wider active-countdown bubble/timer limitations are not
closed by raw animation publication. No whole-world/guard/native certificate.


## Mega AIZ2 return loses source ownership at death/reload

**Kind:** Other

The Mega continuous replay loses ownership of its AIZ2 source at BK2 cursor
27480, when the level reloads into generation 11. Segment 8 first diverges
at row 1911 (`rings`, ROM 1 / engine 0). The ordinary boss glide correction
clears the former row 1168 animation error and every error in the shared
segment 8 prefix. The ring mismatch and later stop remain open before HCZ.
The owner of the row 1911 rings mismatch has yet to be assessed.
See the [matched replay](status/trace-frontier-log.md#2026-11-29--mega-aiz2-ordinary-boss-glide-rebound).

The [AIZ2 head-init evidence](architecture/validation/levels/s3k-aiz2.md#native-aiz2-boss-head-art-2026-11-22) records the closed queue window.
The [glide and native-P2 component record](status/trace-frontier-log.md#2026-10-18--root-composes-player-owned-glide-and-native-p2-hurt-tails)
preserves the earlier isolated fixes and their scope.


## HCZ1 direct water art — bounded physical publication coverage

**Kind:** Other

The selected HCZ1 water producer uses the load-owned Nemesis publication
path introduced in `05bebcc2eb`. The unsigned camera-X branch selects the
producer, and direct V-int service publishes three physical patterns per
pass. All seven `TestS3kHcz1DirectWaterNemesisPublication` cases passed on
develop `2a23b59c5b`, including replacement and foreign-producer controls
and two full-registry restore/forward cases. The separate H-int2 path and
beam rendering were outside that measurement.
[Load and publication evidence](architecture/plans/2026-10-13-s3k-playable-completion.md).

The maintained Sonic+Tails chain completes all 5,393 segment 13 rows with
zero physics errors and 182 animation errors on the same source. The HCZ
fan changes `efb0a98953` and `563b7712bf` precede this measurement, and all
three `TestHczFanNativeDispatch` cases passed. The outgoing segment 15 and
admission evidence are recorded under [Retained HCZ replay qualification](#retained-hcz-replay-qualification).

HCZ2 snake-block lifetime (2026-10-22): the snake's native saved-base range
predicate now owns culling, without the manager's additional animated-X gate.
Its offscreen deletion also clears respawn ownership before removal. Actual
manager counterexamples cover the valid-base/invalid-animated fringe and the
permanent latch;92 affected cases and33 fresh owning guards pass without skips.
The final native-viewport fixture separately passes all17 owning manager cases.

[Scope and remaining obligations](architecture/validation/levels/s3k-hcz2.md#snake-block-respawn-lifecycle--2026-10-22).

MHZ Knuckles native glide source composition (2026-10-22): the four-quadrant
collision ordering, S3K floor-first/KiS2 wall-first semantic and inherited reverse
solidity/path correction are composed at `c4c66c1a0`. The16 affected movement,
terrain, rules, API and bootstrap classes pass433 tests without failures/errors/skips.
The unchanged maintained Act2-to-FBZ case remains red at actual death37752.
Its old complete assertion is not retained here; worsening is unattributed pending
bounded matched baseline/current checks. The separate ordinary37402 control-owner
proposal is not a route pass. Combined smoke, sliding/dual-plane breadth and full
Act2/FBZ qualification remain open; no integration waiver follows.
[Current source and consumer evidence](architecture/validation/levels/s3k-mhz-act2.md#root-native-glide-composition--2026-10-22).


Knuckles slide continuation correction (2026-10-22): collision-only correction
now precedes its independent second floor scan, with native signed-zero and
byte-radius semantics, reverse scanner continuation and KiS2 radii lifetime.
Get-up retains the turn byte before callbacks while ordinary landing still
clears it. The affected18-class selection passes462T/0F/0E/0S, including native/
ordinary callback checks and two complete registered restore/forward cycles for
each gravity mode. These are declared component controls, not route parity.
The separate native prelude/cue and climb callback leaves are now composed as
source candidates below; live dual-plane and route qualification remain open.
The maintained source372 consumer failed earlier at death26853 versus prior
c4 death37752. Its first executed differing owner and cause were not serialized,
so this remains an unattributed delivery block.
[Source, command and limits](architecture/plans/2026-10-13-s3k-playable-completion.md#root-knuckles-slide-collision-and-landing-contract--2026-10-22).

Knuckles glide prelude/audio component update (2026-10-22): the common native
camera/boundary/no-gravity move now runs before states3–5 early handlers, without
double-moving sliding; state2 owns both native unsigned camera tails. The
existing non-CPU actor camera gate remains. S3K GroundSlide is an optional
installed-profile cue after second-floor correction on Level_frame_counter;
KiS2 omits it. A real-ROM test verifies7E's actual pointer/header/PSG3 stream,
not just an observed request integer.

599 unique affected cases across22 classes pass after a fixture-only correction:
the first request passed552 other identities while36 of47 old climb fixtures
hit their undeclared maxY0 death plane; explicit component bounds/canonical
controller preserve all47 expectations and the final47-case request passes.
No source physics or assertion was changed to fit that fixture. These controls
do not qualify native waveform/death-plane WORD wrapping, live dual-plane routes
or the maintained MHZ37752 negative. Combined smoke and matched source attribution
remain open. [Evidence and limits](architecture/plans/2026-10-13-s3k-playable-completion.md#root-native-glide-prelude-and-groundslide-qualification--2026-10-22).


Current MHZ consumer372 is delivery-blocking (2026-10-22): exact unchanged
complete test fails at death26853,1T/1F/0E/0S, earlier than priorc4 death37752.
First divergent executed owner and death world/receiver/writer/cause are unknown.
599 component passes do not waive this route. A separate climb-only follow-up
now preserves double_jump_property through both landing hooks by using the
existing native floor bridge and skipping the private exit's explicit clear.
It removes the late restore so callback-written values survive. The604 affected
cases pass, including14 callback controls and all47 climb cases. Ordinary and
ledge landing retain their zero semantics. No maintained route was rerun on this
callback source; death26853 remains an independent unattributed delivery block.
[Current route, exact prerequisite and source proof](architecture/plans/2026-10-13-s3k-playable-completion.md#current372-maintained-mhz-consumer-block-and-climb-source-closure--2026-10-22).
[Callback correction and limits](architecture/plans/2026-10-13-s3k-playable-completion.md#root-climb-native-floor-callback-correction--2026-10-22).

The aggregate composes original5aef17e87's bounded two-file climb prerequisite,
37286d6dd's private native camera/LevelBound prelude and installed-profile7E
GroundSlide cue, and372671811's native climb-floor callback preservation. The
last leaf skips both pre-callback clears and the late restore, so callback writes
remain visible; ordinary and ledge landings still clear the byte. Owner604-case
qualification is bounded component evidence. Aggregate affected qualification
is pending, and none of these source facts attributes the maintained26853 death.
[Aggregate source and validation state](architecture/plans/2026-10-22-native-gap-swarm.md).


HCZ receiving qualification (2026-10-26): merge `b3374a56c` preserves exact
upstream08 and qualifies 297 unique focused cases without skips. Canonical six
is 6/1F/0E/0S; five companions pass. Segment11 now crosses its giant-ring
boundary, with no non-camera physics error and bounded residual 11 camera /
51 animation errors. The run advanced through segment 13 into SS7 and
stopped at the SS7 results boundary (movie cursor 97208). Commit
`b9abe4a08a` later removed that stop.
Jawz's independent waiting/initialization collision correction qualifies 69
local/anchor cases without skips; it is not attributed to the row442 P2 hurt.
Original ROM placement identifies that source as Turbo Spiker `$96`, a separate
local HCZ owner. Independent review also reproduces stale raw ABC during primary
drowning (9 failures in 10 new controls), with logical/CPU bypass retained;
its correction remains separate. See the existing HCZ audit for commands,
fingerprints, queue/execution times, corrected fixture errors and limits.


Primary-drowning raw-input review correction (2026-10-26): ten production
player→captured-bar controls reproduce nine old-source assertion failures and
one existing P1-scripted pass. The correction refreshes the selected physical
pad before primary dispatch, without logical publication or AI. All ten cases
now pass, including P1/P2 release/break with registered restore/forward, stale
and held edges, forced logical input and independent scripted controllers.
Finished affected selection is 186/0F/0E/0S with all four S3K anchors and actual
API signatures unchanged. Exact source/command/timing is in the existing HCZ
audit. The original segment11 continuity remains crossed; final affected replay
will also include the separately identified Turbo Spiker placeholder owner.


Turbo Spiker continuation (2026-10-26): original HCZ2 ROM placement `$1E7056`
identifies the row442 source as object `$96`. Its inherited `$1A` body collision
was exposed before native initialization. Three independent old-red controls
fail without errors/skips, including actual vulnerable-P2 production touch and
registered fresh body/shell phase restore. The existing initialized-state gate
now qualifies 81 local/API/anchor cases with zero skips, preserving shell and
shared touch owners. Final affected chain results follow in the existing audit;
this local qualification adds no viewport/donor/team or full-route claim.


Jawz publication-phase correction (2026-10-26): the earlier Jawz69 evidence
proved the initialized collision-byte gate but accepted touch one pass too early.
The object now distinguishes live attributes from collision-list publication:
Obj_Jawz initializes without publishing; the next zero-property Jawz_Main
publishes, while its contact-response branches do not. Real previous-list P1/P2
and fresh graph restore controls reproduce three old-red assertion failures.
Corrected focused qualification is 82 distinct cases across one fixture repair,
zero skips, including both publication phases and ordinary defeat. See the
[audit](architecture/audits/trace/2026-10-14-s3k-monkey-dude-sst.md#jawz-final-delta-publication-phase-2026-10-26); historical Jawz69 is not a complete publication qualification.


## Knuckles full-chain first-return pose — 2026-10-29

**Kind:** Other

The first returned AIZ row's Duck `$08` / Wait `$05` and mapping `$9B/$56` discrepancy is
resolved by preserving the grounded crouch selection when terrain collision
sets InAir before animation publication. Original-movie native callbacks prove
the ordering; 170 focused cases, including real-ROM registered restore/replay,
pass without skips. The [bounded audit](architecture/audits/trace/2026-10-29-knuckles-return-animation.md)
records the independent old-reds and exact source/commands.

The first returned giant-vine grab now matches the ROM at row 446. Knuckles'
glide-slide dust puffs restore the object slot order, so the earlier giant-ring
flash starts on the touch frame and the vine word has the native phase after
the special stage. The remaining chain frontier is camera X at row 4194
(`$02A4` ROM, `$02A2` engine). Segment 2 records 142 camera-X errors before
it loses production ownership at BK2 cursor 12780. Recorded hardware completion
edges also remain unconsumed. See the [vine and campaign evidence](status/trace-frontier-log.md#2026-11-22--knuckles-aiz-glide-dust-and-giant-vine-capture).


The [shared-owner qualification follow-up](architecture/audits/trace/2026-10-29-knuckles-return-animation.md#shared-owner-qualification-follow-up-2026-10-29)
exposed native-correct Up and simultaneous-input failures across eight profiles.
The [shared-owner implementation](architecture/audits/trace/2026-10-29-knuckles-return-animation.md#shared-ground-owner-implementation-2026-10-29)
closes that bounded gap with host-owned precedence and an admitted pose
write before terrain detachment. All 390 focused cases pass without skips,
including the eight native/KiS2/donor configurations, steep-wall no-write controls
and fresh-player registered replay. S1, S2 and S3K original-movie replays are
clean; KiS2's 93-error bootstrap/animation frontier exactly matches baseline.
The fresh original Knuckles closure still records Duck `$08` / mapping `$9B`
on return and the same row-446 vine symptom, 37,726 errors and ownership
rejection at cursor 12011. These remain bounded controls, not whole-act,
all-product, native-pixel or campaign certification; no accepted ROM deviation
or release/API publication is introduced.


The [internal host-policy correction](architecture/audits/trace/2026-10-29-knuckles-return-animation.md#internal-host-composition-review-correction-2026-10-29)
removes the rejected public ground-pose record extension while preserving the
native movement ordering and existing rewind authority. Standing precedence is
an immutable internal host service, independent of donor capabilities and power
profiles. The public three-component record, ModApiVersion and signature pin
retain their pre-task contracts. The earlier Knuckles chain frontier above is
historical evidence, not a newly repeated closure or a complete-chain claim.

DEZ staircase airborne release (2026-10-30): moving parent/child sections now
retain each native participant's standing latch and consume an airborne rider
only at that section's own `SolidObjectFull` checkpoint. The native return
clears support without a position lift. See the [frontier evidence](status/trace-frontier-log.md#2026-10-30--dez-staircase-airborne-standing-decision-at-original-row-6797)
for matched old/new checks and the bounded original-input continuation; expanded
viewport/donor/roster, whole-act and campaign qualification remain separate.


MGZ swinging-platform fractional input (2026-11-03): the fitted slot/angle carry
table is replaced by the per-link arithmetic in `sub_34074
(sonic3k.asm:70569-70602)`, with ordinary native input ownership and rewind
capture. Spring solid reactions precede animation, preserving the fractional
input on timer-only passes. See the [current discrepancy record](status/s3k-known-bugs.md#mgz-swinging-platform-endpoint-fractional-input-ownership)
and [MGZ1 coverage](architecture/validation/levels/s3k-mgz-act1.md#swinging-platform-fractional-input--2026-11-03).
The independent carried-emerald bootstrap remains policy A.


DDZ recorded-entry bootstrap (2026-11-04): the strict Sonic+Tails Zone0c replay
now passes from committed native entry data, including the camera long's
persistent low word. This closes the recorded oracle's entry-state gap, not
expanded native-pixel/team/viewport or ending coverage. The
[current discrepancy record](status/s3k-known-bugs.md#doomsday-presentation-gaps-and-unseeded-entry)
and [DDZ matrix](architecture/validation/levels/s3k-ddz.md) distinguish it from
the older seeded cold-route witnesses and remaining breadth obligations.


**AIZ2 collapsing-slope climbing landing (2026-11-05, bounded correction):**
The ID `$04` platform selects `SolidObjCheckSloped2`'s direct 1–16-pixel feet
overlap window even while Knuckles retains his 10-pixel climbing radius.
Mega's original `aiz_3` recording now has zero errors across 7,430 actual
compared rows (previously 2,589, first 6443 Y), with no added ERROR tuples or
changed coverage. Other report payloads are unchanged. The chain still fails
at segment 8's production ownership closure, movie cursor 25811; missing rows
and later suffixes remain unknown. See the [bounded AIZ2 matrix](architecture/validation/levels/s3k-aiz2.md#collapsing-slope-landing-during-knuckles-ledge-climb-2026-11-05).


Native initial camera admission (2026-11-05): stock Level assembly now runs
the pre-LevelSetup camera movement, while actorless resource loads retain their
camera state. The fresh shrine reaches `$326`; results retain `$240`. Checkpoint
loads also take that native dispatch: FBZ2 starpost5 finishes at `$B06` with
maxY `$B00`, rather than stopping at the intermediate clamp. The
[FBZ2 matrix](architecture/validation/levels/s3k-fbz-act2.md#native-checkpoint-initial-camera--2026-11-05)
records the ROM-backed derivation, retained route assertions and bounded checks.

### Competition idle edge balance (2026-11-09)

Miniature racers now select idle terrain/object-edge balance before look/duck,
including facing and Sonic/Knuckles' second pose. Miniature Knuckles shares
Sonic_Move, rather than the campaign Knuckles animation reset. Tails retains
its four-pixel object margin and single pose. See the
[arena balance qualification](architecture/validation/2026-10-28-tas-support-competition.md#native-miniature-idle-balance-qualification-2026-11-09)
for bounded route evidence and remaining arena gaps.

---

## Blue Spheres NO WAY! Accepts Any Button

**Kind:** Engine feature

**Location:** `S3kBlueSpheresTitle.waitForAbc`

### Original Implementation

With Sonic 1 locked on, S&K first shows the NO WAY! banner. Obj_SpheresTitle_4CEAA's
`loc_4CEB6` (`sonic3k.asm:100632-100645`) opens the menu only when `Ctrl_1` equals
`button_A_mask|button_B_mask|button_C_mask` exactly: A, B and C held together with no
direction or Start.

### Our Implementation

Any newly pressed button opens the menu. Everything after the press is the ROM's
`loc_4CEC8`: the pressed byte is cleared, `sfx_Starpost` plays, the banner becomes GET
BLUE SPHERES and the menu slides in.

### Rationale

Requested by the project owner. The three-button chord is a cartridge easter-egg
gesture that keyboard players rarely discover, and it gates nothing but the menu.

### Verification

`TestS3kBlueSpheresRom.titleOpensTheMenuOnAbcAndAcceptsItsOwnCode` holds a button
(no menu), then presses B alone and checks the menu opens with `sfx_Starpost`.

MGZ event-publication timing (2026-11-16): the [bounded audit](architecture/audits/2026-11-15-s3k-mgz-event-publication.md)
records corrected end-boss setup/signed waits, same-loop collapse flag consumption,
allocated rescue-controller dispatch and its setup fallthrough. These remove
compensating delays while retaining the ROM's FG-before-BG shake setup. All eleven
MGZ replay reports exactly match the e676 baseline; eight inherited replay failures
remain. Missing rumble-onset writes, the skipped opening scroll step and its pending
carrier projections, and Do_ShakeSound gating remain explicitly outside this repair.

MGZ lead-smoke follow-up (2026-11-16): Sonic's end-boss body draws during the
initial wait independently of its music callback. The Knuckles continuation gate
remains separate. The transition worker has composed graph rewind coverage;
validation rejects malformed scalar layout before decode and propagates unexpected
restore failures. Removed runtime/catch debt is retired from guard inventories.
See the [MGZ audit](architecture/audits/2026-11-15-s3k-mgz-event-publication.md).


## Locked-on level-select presentation

**Kind:** Engine feature

The list and its selection marks use the cartridge's 320-pixel geometry.
On wider viewports the engine centres that list and repeats the ROM's
SONICMILES background across the viewport. F9 and the startup setting can
open the menu through host routes. The standalone cartridge tables and
[remaining level-select behavior](status/s3k-known-bugs.md#level-select-cartridge-and-launch-boundaries)
are tracked separately.

## Detached poses and boss art

Native widescreen prepares poses for objects outside the simulation window.
A temporary camera can pass a boss gate during that work. Direct Nemesis
loads used to survive the rollback and replace live tiles. These loads now
publish only outside a probe. The Launch Base cutscene also leaves its
pillar empty in the extra margin once the live actor has fallen.

On the Sonic and Tails complete run we compared patterns around each
pose preparation pass through the start of Act 2 in all eleven two-act
zones. Only Launch Base and Sandopolis showed writes at the seam. Carnival
Night, Lava Reef and Death Egg showed writes in Act 1. Lava Reef uses
`loc_78592` (sonic3k.asm:160135-160144) to request an inline explosion
cue. The other cases use numbered cues. The checks cover the pattern
buffer and selected pictures, without certifying every sprite.

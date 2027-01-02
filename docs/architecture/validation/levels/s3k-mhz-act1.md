# S3K Mushroom Hill Act 1 coverage matrix

[Campaign death check](../../../../src/test/java/com/openggf/tools/TestS3kSpecialEventsDeath.java)

At the miniboss arena the test puts the camera at $4400 and kills Sonic
before the next dispatch. `loc_54CB0` (sonic3k.asm:112402-112421) must
leave the camera and players on this side of the $200 wrap.

[Recorded route, December 2026](../trace/2026-12-14-five-game-trace-validation.md).
Check the sloped mushroom platform while the parachute still controls the
player. An act return with a retained respawn table must preserve confirmed
enemy defeats.

Routine selection update (2026-10-27): the reviewed full configuration products
and long cold-campaign qualifications in the [local budget record](../../research/2026-10-27-local-validation-cost.md#thirty-minute-local-command-target)
now require explicit `exhaustive-audit`. Short real contact, lifecycle and
restore/forward witnesses remain routine. Historical qualification rows retain
their original source/input scope; a current smoke pass does not renew deferred
cold reachability, accumulated route state or every replay window.

Canonical act `S3K_MUSHROOM_HILL_1`, ROM `$700`, engine zone 7 / act index 0.
Incoming normal level entry; outgoing seamless MHZ2 (`$701`) with coordinate
rebase, carried objects/resources and in-level title ownership. Status: integrated
implementation reviewed historically; current campaign act certification pending.

## Cartridge entry and rival art

`TestMushroomHillCartridgeArt` boots Act 1 with the 2 MiB Sonic & Knuckles
cartridge and with Sonic 3 attached. It checks the sheets used in play, the
prepared batch and the editor preview. The standalone batch must complete
without reading the rival art at `$382DC6` on the absent cartridge. The
separate sheets for Knuckles' own intro must load on both.

Sonic normally starts beyond the rival on the standalone cartridge
(`MHZ1_ScreenInit`, `sonic3k.asm:112215-112249`). The test takes the real
placement at `$0389` and calls its first update directly. Only the standalone
case should retire it there, following `Obj_MHZ1CutsceneKnuckles`
(`sonic3k.asm:129966-129972`). This checks admission. It leaves the full
scene and travel to Act 2 to their route tests.

## Standalone title demos

`TestS3kCartridgeDemos` runs the title and game loop against the verified
2 MiB Sonic & Knuckles image and the locked-on game. The S&K title waits
1,080 ticks on NTSC or 900 on PAL (`loc_52A6`, `sonic3k.asm:6525-6535`).
`loc_546C` (`sonic3k.asm:6655-6703`) starts at demo 3 and wraps there.

The Mushroom Hill demo starts Knuckles at post 1. The test checks his
centre at `$06F4,$09EC`, the saved camera at `$0680,$098C` and motion
from the cartridge's controller stream. The post comes from `Prep_MHZDemo`
(`sonic3k.asm:6720-6738`). It must be gone in Flying Battery. Sonic plays
that act, Sandopolis and the second S&K Special Stage alone. Lock-on skips
Mushroom Hill and uses Sonic with Tails.

The PAL test lets each demo play through to the title. The NTSC tests
also use Start, including during the Special Stage. They check the rotation
and return, leaving frame-by-frame movement and the full act routes to
separate checks.

## Post Two Ambush local prototype — 2026-10-07

This separate [maintained mod](../../../../examples/hardened-s3k/README.md) uses
the native second post, not a cold whole-act route. Its supported cell is
locked-on World S3K, solo native Sonic, donor off, 320px and no-save. Other
characters, teams, widths, donors, bosses and stage detours remain outside this
prototype. It adds no certification to the stock campaign cells below.

The production sensor survey found floor at `0x1BF..0x1C6` across
`0x1D00..0x1DB0`, with clear headroom to `0x80`; the shelf drops beyond
`0x1DC0`. The room is bounded by `(0x1D10,0x100)..(0x1DB8,0x1D0)`. Native post
`(0x1D60,0x1A8)`, subtype 2, and the spring/mushroom platform beyond the room
are untouched. No original ring lies on this shelf; the plan adds one native
ring at `(0x1D70,0x1A8)` with engine-assigned identity. The fresh entrance is
`(0x1D30,0x1A8)`, the sentry `(0x1DA0,0x1AD)`, and exit `(0x1DB0,0x1AC)`.
This survey establishes authoring geometry; it does not itself prove combat.

| Obligation | Maintained check / current evidence |
| --- | --- |
| Native decode, geometry and preserved protected inventory | Both ROM-backed checks passed with zero skips. Concrete native objects, ring inventory, terrain and PLC are preserved. |
| Physical post contact and two real death reloads | Passed: real native collision activates index 2, followed by two production death reloads. No checkpoint fixture is counted as combat evidence. |
| Safe/failure paths, ordinary ring/shield/hurt dispatch | Passed: real safe/fatal paths, native ring loss and all three elemental shields use stock hurt dispatch. |
| Projectile recreation and two restore/forward replay cycles | Passed: native safe-ring/danger volleys, ring loss, all three elemental shields, projectile recreation and two whole-registry 60-tick restore/forward cycles. |
| Packaged title, entry holds, pause, real checkpoint menu retry and owner abort | `TestHardenedPrototype`: eight packaged/native cases pass with zero skips after neutral entry and mandatory native-card consumption. Includes two real checkpoint menu retries, pre-contact fresh attempts, entry restore/forward cycles, owner-fault return and (2026-10-08 polish) the fatal native death arc ending before S3K's restart row with two restore/forward cycles and a post retry. |
| Fresh entry/checkpoint/death/stage-return precedence and no-save attachment | 55 focused cases passed with zero skips; the corrected native fresh-camera/checkpoint method also passes. Stock death camera remains `0x1CC0`. |
| Actual GPU title/tells/transitions and final ROM PCM | Final composition including 33d: safe 1316/fatal 715 GPU frames with stereo 48k PCM, plus source-attributed c732 native1376-row safe walkthrough and 337-row missing-ROM recovery inspected. First PLAY includes Sonic/foreground; both volleys, clear/fatal, post retry and separate fresh entry are observed. Native device capture uses an explicitly owned frameless workaround; caller/HID/speaker limits are in the implementation plan. Polish recaptures (2026-10-08, `d31b9c197`): safe 1316/fatal 715 GPU frames, native safe 1376/fatal 715 rows with genuine key edges, and a matched SFX-muted PCM control; safe-path player/camera/checkpoint state is byte-identical to the 33d capture. |

The [implementation plan](../../plans/2026-10-07-hardened-s3k-prototype.md) and
[blueprint](../../designs/2026-10-07-hardened-s3k-blueprint.md) preserve the
original base, contract decisions and later-stage limits. The outside-repository ledger records exact commands and corrected fixture failures.
The completed 3032-class combined run has 28 qualified inherited ordinary failures,
zero errors and 62 exact matched skips. Its one owned facade-size guard failure
was resolved by unchanged-algorithm extraction, 158 focused passes and678 fresh
guard passes, all without skips. Actual33d composition adds 74 focused capture/
API/SDK/prototype passes, with no errors/skips and byte-identical final CSV/PCM.
These are source-attributed checks, not a green whole suite, trace pass or stock
full-act certification. The 2026-10-08 Opus polish changes presentation, cues and
the fatal-hit hold only; its focused 56 passes and 678 fresh guard passes are in
the implementation plan. Separate promo precedes PR delivery; later campaign cells
remain unchanged.

### December integration, 16 December 2026

The encounter begins on the shelf past the stock MHZ1 fly-in. A solo
team still gets a temporary Tails at that entrance. In the first replay
he collected the recovery ring three rows before the hit. The example
now declines the carry trigger. Stock S3K still installs its carrier.
The packaged entry check inspects the registered participants each
time control returns.

The original safe run pressed Right while entry art was still loading.
I moved 30 neutral inputs from the clear panel to the run-up. The
failure input is unchanged. I ran both from the title with Java 25,
the packaged mod, locked-on S3K and the offscreen EGL renderer. Both
produced 320×224 frames and 48 kHz stereo PCM at 60 Hz. Rows below are
zero-based observations from the [walkthroughs](../../../../examples/hardened-s3k/walkthroughs/README.md).

| Input | Frames | First play | Post | Aim locked | Outcome | Post reload / control | Return to title |
| --- | ---: | ---: | ---: | ---: | --- | --- | ---: |
| `safe` | 1316 | 285 | 342 | 396 | Volleys 408 and 432, clear 705 with one ring | 840 / 886 | 951 |
| `failure` | 715 | 162 | 279 | 337 | Volley 349, zero-ring hit 352, retry panel 433 | 531 / 577 | 642 |

Both retries restored post two at `0x1D60`. The separate fresh launch
in the safe run started at `0x1D30` with no active checkpoint.
The captures cover the solo encounter. The desktop and physical
controller observations above remain tied to their earlier revisions.

## Claims

| Claim | Evidence / state |
| --- | --- |
| Implemented | Original direct audit found no further missing Sonic/Tails feature; later miniboss lifetime, explosion and transition-identity fixes landed. |
| Cold-reachable | Native 320px Sonic, Tails, Sonic+Tails and Knuckles, plus Sonic at 800px, complete the miniboss/results and released MHZ2. Knuckles uses 30,000 ordinary inputs with 43 two-cycle full-registry windows and actual seamless history isolation; no position/clock/ring/health seed. Other products remain open. |
| Completable | Native Sonic, Tails, Knuckles and paired routes, plus the 800px Sonic candidate, complete all six boss hits, sign/results, seamless MHZ2 load and released player movement. Other configurations remain open. |
| Native-accurate | Disassembly-backed review plus local regressions; frame-perfect/native visual certification not claimed. |
| Rewind/standard | Several live interaction and graph checks exist; breadth and complete before/active/after obligations remain incomplete. |

## Obligation mapping

| ID | Concrete contract and inspected source / historical evidence | Remaining obligation |
| --- | --- | --- |
| ENTRY | `TestSonic3kMHZEvents.act1LevelLoadPinsCameraAndMinXToRomMhzStart`; height-based minimum X matches `sub_54B80`, whose branch is standalone mode rather than character identity. | Current normal/alternate/checkpoint load and donor/team breadth. |
| OBJECT | Mushroom, vine, swing-bar, pulley, wall, pollen and badnik families listed in the original audit. `TestS3kMhzSwingBarLiveRewind.verticalSwingBarHangStateSurvivesRewindRestore` captures a real held player, recreates the bar and resumes through jump release; horizontal case mirrors its own control path. | Per-placement/subtype inventory and act-specific breadth; other families' before/active/after replay. |
| EVENT | `TestSonic3kMHZEvents.act1ScreenEventArmsMinibossArenaAtRomCameraThreshold`; cutscene `_unkFAA9` latch belongs to the captured runtime and resets on full reload. `TestMhz1CutsceneReferenceClosure` and `TestS3kMhzCutsceneGraphRewind` cover references. | Current production threshold/negative authority and reset matrix. |
| CAMERA | `act1MinibossSpecialEventLoopsArenaAtRomThreshold`, explicit repeat-participation regression and the local moving-camera presentation audit. | Every required width through arena lock/repeat/release plus rendering. |
| BOSS | `TestMhzBossObjects` covers the defeat wait's installation dispatch, leaf admission from retained visibility, and tree-chip setup on the birth pass followed by movement and touch on the next pass. `TestMhzMinibossDefeat` checks same-slot signpost control and independent explosion rewind. `TestS3kKosPatternPublication.mushroomHillMinibossSubmitsBodyThenLogOnItsInitialDispatch` covers the two ROM archives and their DMA publication. | Representative controller fights across supported configurations and broader phase/rewind evidence. |
| LIFE | Full reload resets the door latch per original audit; death/checkpoint behavior cannot be inferred from object recreation alone. | Dedicated short checkpoint, death/restart and repeated-load checks. |
| LOAD | `TestSonic3kMHZEvents.resultsSignalRebasesInScreenEventsAndRetainsCameraBoundsUntilTitleEnd` covers the same-dispatch `$4200` rebase, inherited live and target Y bounds, and the title completion gate. `TestS3kFixedSstTransitionRewind` executes actual MHZ act replacement and retains one pollen owner/identity. | Re-run production handoff, readiness and supported configuration cross-product. |
| REWIND | Swing-bar held-state tests, flame/shard/cutscene graph tests and post-transition capture → restore → capture evidence. | All applicable spots, deterministic forward replay and width/donor/team axes. |
| PRESENT | `SwScrlMhzTest`, `TestS3kMhzPatternAnimation` and ROM-backed boss art tests; no native AnPal cycle is missing. User manually confirmed corrected miniboss explosions in the historical record. | Current captured moving gameplay, viewport edges and audio ownership. |
| ROUTE | Prior component sequence reaches results and MHZ2. | Current representative real entry → mandatory mechanics → boss → next playable act; component transitions are insufficient. |
| ORACLE | `mhz-analysis.md`, completion audit and focused correction records identify owning ROM routines and rejection evidence. | Current bounded regression evidence; respect stopped trace scope. |

The carried-checkpoint follow-up (2026-11-04) adds
`TestMhz1CutsceneReferenceClosure.parentRemovalDetachesDoorBeforeItsPendingDeletionIsProcessed`:
parent removal must leave no captured door-to-button reference while child
deletion is pending, and later child cleanup must be idempotent. This is a
bounded lifetime/closure check; the wider restore/forward and configuration
obligations in the table remain inherited.

Historical follow-ups:
[Miniboss lifetime](../2026-09-12-mhz1-boss-lifetime.md),
[miniboss defeat](../2026-09-12-mhz1-boss-defeat.md),
[transition identity](../2026-09-12-mhz1-transition-rewind.md).
The last records 348 focused passes on its stated candidate; it is not a current
branch execution receipt.

## Scope and evidence limits

Locked-on S3&K ROM, native `FixBugs=0`; Sonic, Tails and Sonic with Tails are the
accepted implementation scope. The [original completion audit](../../research/s3k-zones/mhz-completion-audit.md)
records the user's exclusions: no further Knuckles-route work after the camera
correction, no standalone S&K entry, and no further trace-driven development.
Those exclusions describe the earlier MHZ task, **not evidence that Knuckles
is unsupported**. The 2026-10-13 playable-route completion request reopens the
native Knuckles route; standalone cartridge and strict trace work remain outside
this task.
The console pulley debug-menu unlock is excluded; engine debug controls remain.
Do not restart excluded trace work from this playable-route request.

This matrix was assembled on 2026-09-23 from current test source and historical
validation records. **Current component execution:498 cases pass, zero skips, on2026-09-23 at19:21 BST**
(`b6c1147a2` plus campaign edits;37 explicitly selected non-trace MHZ classes).
The campaign audit records the selection and limits; cold route authoring is ongoing. Existing
unit/graph tests are candidates for the listed contracts, not proof of complete
act coverage. The historical 622-case focused pass and 656-case guards in the
original audit belong to their stated September 12 candidates. Historical full
runs were red/interrupted; their failures were not all attributed to a matched
baseline. They cannot be relabelled a green campaign baseline.

## Breadth ledger

| Dimension | Accepted scope / remaining evidence |
| --- | --- |
| Width | Supported presets are 320, 352, 400, 528, 800 through the supported configuration. Current per-act entry/lifecycle cross-product, meaningful traversal and rewind coverage are unassessed; historical local camera checks do not fill this row. |
| Donor | Native plus every currently supported S3K movement donor; resolve support from production before selecting cases. No per-act donor certification from the reviewed records. |
| Main | Sonic, Tails, Sonic/Tails native pairing and the current native Knuckles route. Cold native 320px Knuckles Act 1 is qualified below (43 two-cycle windows), and the [Act 2 matrix](s3k-mhz-act2.md#native-terminal-flow-and-full-cold-knuckles-completion-2026-10-13) records the complete cold chain into released FBZ. Other configuration/lifecycle products remain open. |
| Team | Solo/native pair are reviewed implementation paths. Mixed, duplicate and maximum participant shapes need current contract-derived authority/lifecycle checks; absence of evidence is not an unsupported classification. |
| Lifecycle | Checkpoint respawn, death/restart, alternate entry where applicable, repeated loads, and exit behavior need their own short cases and width × supported-donor coverage. |

## Rewind ledger

Keep before/active/after spots independent of complete routes. Existing graph
reconstruction is useful but does not replace live forward replay. Required
remaining coverage includes camera lock/release, world/terrain/plane mutation,
checkpoint/death reset, resource work and team-sensitive ownership. Do not infer
full coverage from the generic object inventory or a class whose name contains
`Rewind`. Use the [level standard](../../../guide/contributing/level-test-standard.md)
for completion criteria and report skips/configuration explicitly.

## Next validation

Inspect the owning tests' actual fixtures/configuration, run a focused ROM-backed
selection through `tools/testing/maven_queue.py`, and record command, commit,
results and skips. Obtain representative controller-driven production completion
and presentation evidence without reinstating the excluded trace campaign.
Fill the breadth and lifecycle gaps above before claiming the act meets the
standard. The [campaign audit](../../audits/2026-09-22-sk-zone-bring-up.md) owns
combined integration/verification; this documentation does not supersede it.


### 2026-09-23 — fresh MHZ1 completion and delayed duplicate owner

`routes/s3k/mhz1-sonic-fresh-320.script/.bk2` preserves9301 controller passes
from normal locked-on level select, Sonic solo, donor off,320px. No position,
clock, emerald, ring or health seed is supplied. The route uses the actual
pulley grab/down-pull/release, sticky-vine spindash and terrain loops, reaches
the miniboss with47rings, lands all six hits, completes sign/results and moves
more than300px after the seamless Act2 handoff. There are no deaths. The
BK2 was compiled and round-tripped through the production authoring tool.

Input-authoring stalls were not runtime evidence: periodic jumps shed loop
momentum; running into the spring shaft skipped the adjacent pulley; the sticky
vine needs a spindash. A broad “near twisted vine” authoring heuristic also
suppressed a needed jump on a different vertical path and was removed. No
engine movement/collision or boss health was tuned to complete the route.

`TestS3kMhzAuthoredRoute` reached and replayed the pulley, vine charge, first
boss hit, last-hit approach and defeat. Its first post-load restore at frame9094
failed: the live object list contained the same Insta-Shield owner twice, while
restore retained one. The short `TestS3kFixedSstTransitionRewind` reproduction
now steps the player after manager replacement and fails in both MHZ and HCZ
(expected one owner, actual two). Earlier tests captured before this delayed
registration and missed it.

Root cause: `rebuildManagersForActTransition` already restores and reconciles
exact-SST owners. The subsequent `applySeamlessOffsets` marked Insta-Shield
unregistered for every policy except ALL_LIVE_SST, including PERSISTENT_EXACT_SST.
The next player update registered the identical object again. The flag reset
now applies only to legacy PERSISTENT_ONLY; both exact policies retain the
existing identity and their already-invalidated DPLC. The code explains that
ROM Load_Level retains the fixed shield slot outside Dynamic_object_RAM.
This is a shared policy correction, not an MHZ-specific exception.


Final focused verification at19:43 BST, Java21 and the absolute S3K ROM:
`maven_queue.py -Dmse=off -Dtest=TestS3kFixedSstTransitionRewind,TestS3kMhzAuthoredRoute,TestLevelSeamlessTransitionExecutor,TestFbzActTransitionHeadless,TestS3kLrzSeamlessActChangeHeadless,TestS3kDezSeamlessActChange test`
passes26cases, zero failures/errors/skips. This includes the full controller
route and45-input restore/replay at all six spots, the two delayed-owner
regressions, and neighbouring transition consumers. The earlier498-case MHZ
component selection preceded this one-condition shared-policy fix. Neither
selection is the campaign broad run.

The corrected external `mhz-bring-up/campaign-20260923-act1-cold-320-fixed`
movie covers frames7240..9300 (2061images) from9301ordinary input passes; all
rows have no death/follower. Its CSV is byte-identical to the pre-fix capture.
Full ffmpeg decode passes; fight, defeat and released-Act2 stills were inspected.
The input source/BK2 and provenance accompany it. Native visual parity, other
characters/widths/donors, full Act2 traversal and load-history isolation remain
separate obligations. No excluded Knuckles or trace work was reinstated.


Subsequent Act2 entrance fix (2026-09-23): the same9301 inputs now legitimately
finish inside Knuckles's press sequence. The earlier released-title spot still
proves incoming control release; the final pass is no longer required to remain
uncontrolled. The campaign's new leaf-blower capture extends to9901 passes,
showing the lift and upper-route movement. The Act2 matrix owns that coverage.


### 2026-09-26 — physical checkpoint lifecycle coverage

`TestMhzCheckpointRoutes` inventories all nine ROM-authored physical posts
(five in Act 1, four in Act 2) against the independent disassembly placement
tables. Each post has a declared local controller approach for Sonic, Tails and
Sonic with Tails, with whole-registry capture/restore and two deterministic
forward replays. These approaches do not establish cold reachability.

The lifecycle matrix uses physical contact, then two production pit-death
stimuli through `GameLoop` and its normal fade/title/reload flow. It covers
320/352/400/528/800 for the three accepted native rosters and the current
launch-profile-supported S1/S2 donor rosters. Assertions cover saved position
and index, object/runtime replacement and event binding, roster identity,
viewport, donor rules and decoded participant art, control release and outgoing
history isolation. Scripted checkpoints remain separate; the MHZ2 entrance
index 7 retains its existing cutscene/admission tests.

The final Act 2 post needs the existing upper-passage jumping approach from
(15008,704); a flat post-height setup misses its loading band, and moving that
flat setup farther left falls into the lower passage. No runtime workaround was
added. This closes the tested local physical-post lifecycle cross-product, not
all alternate-entry, mixed/duplicate/maximum-team, event-latch or presentation
obligations. The campaign audit records execution and integration evidence.


### 2026-09-26 — Tails cold Act 1 completion

`mhz1-tails-cold-complete-320.script/.bk2` preserves 24,121 ordinary controller
inputs from locked-on MHZ1 entry, Tails solo, donor off, native 320. Tails takes
a different path from Sonic early in the act; the successful prefix approaches
the late pulley corridor, then uses native flight to clear the upper obstruction.
The route defeats the six-hit miniboss and rebases into MHZ2 at input 23051,
then traverses to the leaf-blower sequence (1150,1228 at the end). No death,
follower, position, health, ring or clock seed is present.

`TestS3kMhzTailsAuthoredRoute` checks early traversal, lower approach, upper
flight, first hit, last-hit approach, defeat and released MHZ2, with whole-registry
restore and 45-input forward replay at all seven spots. An independent rendered
replay agrees with all 22,621 authored state rows through defeat (every field
except the input text representation). The 2,221-frame/60fps movie includes
fight, sign/results and the Act 2 handoff; decoded video and named stills were
inspected. This is engine presentation evidence, not native-emulator parity.
Tails Act 2 completion and wider/donor/other-roster route breadth remain open.
Execution and integration evidence belongs to the campaign audit.

**Current status.** The committed tape is red on develop (three of seven
checkpoints). With the solo Tails spawn Y corrected to match loc_6B42,
BizHawk 2.11 and the engine both show Tails dying at input 1,396 at
centre (1446, 1418). The tape needs a new native-verified suffix.


## 2026-09-26 — native-pair cold completion

`mhz1-team-cold-complete-320.script/.bk2` preserves 27,985 ordinary P1 inputs
(P2 neutral) from fresh native 320 Sonic + Tails through all six miniboss hits,
the seamless Act2 rebase, the floor-grab/lift scene and released Act2 traversal.
No gameplay seeds or debug completion. The full fresh capture has no Sonic death
or missing-follower rows; its 25,585 shared boss-author rows agree on every state
field except input-text representation. The 3,085-frame 60fps 640×448 movie fully
decodes; defeat and paired floor-grab frames were inspected. This is engine
presentation evidence, not native-emulator pixel parity.

`TestS3kMhzTeamAuthoredRoute` asserts the actual Sonic/Tails roster on every frame
and whole-registry capture, restore and 45-input replay at nine spots: early
traversal, swing bars, pulley, sticky-vine spindash, upper launch, first hit,
last-hit approach, defeat and released Act2. It exposed a horizontal-bar restore
bug missed by the older control-flag-only test: active/history maps lost their
shared `HangState` identity, so release cooldown diverged. The local restore hook
rejoins those indexes, preserving the ROM single-record model; no forward motion,
release timing or collision rules change. The short reconstruction regression
now covers jump, upward-auto and downward-auto release, independently of the route.

The combined 100-case candidate selection covers both bar test classes, all five
MHZ cold-route cases, 15 entry configurations and the mandatory AIZ/loading/
bootstrap/decoding checks, with zero failures/errors/skips. The campaign audit
owns integration and guard evidence. Full paired Act2 completion, wider/donor
routes and remaining native presentation/interaction obligations remain open.


## Paired route requalification

The original native-320 pair inputs die on `Obj_Spikes` at input 25,848 in
BizHawk 2.11 from the same Data Select inlet. The top-solid accuracy change
`42821ffe33` binds new contacts to the 1–16 pixel window in `loc_1E45A`
(sonic3k.asm:42044-42055). The subsequent MHZ parity work established the
paired inlet and early route behavior
([#603](https://git.openggf.com/OpenGGF/OpenGGF/pulls/603),
[#605](https://git.openggf.com/OpenGGF/OpenGGF/pulls/605),
[#606](https://git.openggf.com/OpenGGF/OpenGGF/pulls/606),
[#607](https://git.openggf.com/OpenGGF/OpenGGF/pulls/607),
[#608](https://git.openggf.com/OpenGGF/OpenGGF/pulls/608),
[#609](https://git.openggf.com/OpenGGF/OpenGGF/pulls/609),
[#610](https://git.openggf.com/OpenGGF/OpenGGF/pulls/610),
[#611](https://git.openggf.com/OpenGGF/OpenGGF/pulls/611),
[#613](https://git.openggf.com/OpenGGF/OpenGGF/pulls/613)).

The replacement retains inputs 0–25,628, then freezes the shared
`StageplayRoutePlanner` suffix into the script and BK2 for 31,375 rows.
The native replay reaches early traversal (1,500), swing bars (10,337), pulley
(11,672), sticky vine (26,146), upper launch (28,467), first hit (29,607),
last-hit approach (30,137), and defeat (30,169). The final attack keeps all
18 rings and clears the armed flame envelopes by at least four pixels
throughout the revised attack segment. Defeat replaces the miniboss dispatch
with `Wait_FadeToLevelMusic` at `loc_75DCC` (sonic3k.asm:156797-156806).

The ROM enters Act 2 at X=449, reaches free movement past X=700 at input
31,347, and ends at X=784 on input 31,374. A sustained rightward leg and
22 neutral inputs give the player time to finish the movement milestone on
both implementations. The route test retains all nine milestone and rewind
checks, the paired roster and survival checks, and the post-handoff movement
assertion. The paired Act 2 incoming fixture remains a separate route.

The ring count remains an open parity item. At input 15,364 the engine
has one ring and the ROM has zero while Sonic's position and velocity still
match. At the miniboss defeat the engine has 20 rings and the ROM has 18.
The paired route meets the same milestones in both replays.
See the [paired route review](https://git.openggf.com/OpenGGF/OpenGGF/pulls/637).

In the paired Act 2 handoff, BizHawk 2.11 shows that Sonic regains
player control after the results tally and before the title card finishes. Held Right at input 31,170
is already visible to Sonic. The camera's live maximum X remains 152 until
the retained title sets the completion flag. The signpost controller runs
`Change_Act2Sizes` at input 31,230, and the first live increase is at
31,233. The engine now matches both dispatch inputs. On the last row,
Sonic reaches X790 in the engine and X784 on the ROM. The remaining
boundary-motion difference starts with X448 versus X449 while Right is
held against the closed bound.

## 2026-09-27 widescreen admission and inherited results lock

Integrated `a2fad9a79`, from base `5ff400010`: the cold 800px Sonic
Act 1 route reaches all six miniboss hits, actual MHZ2 reload and released
movement without seeds or death (`mhz1-sonic-cold-complete-800.bk2`, 10,330 inputs).
`TestS3kMhzWideAuthoredRoute` covers 17 whole-world restore/forward-replay spots.
`TestS3kMhzMinibossViewport` independently exercises the native gate, object spawn,
repeat offset, inherited results lock and release at 320/352/400/528/800px.
The incoming results boundary remains centered until its native maximum expands;
Act 2 initialization and the earlier results-active clear do not retire it.

Focused checks: 194 passed with zero failures/errors/skips, followed by the
extended ten-case viewport class (10 passed, zero skips). Native Sonic, Tails and
team Act 2 routes plus the four required S3K loading/bootstrap regressions also
passed (62 tests, zero failures/errors/skips). These are focused checks, not a
full-suite result. The full structural guard suite also passes (672 tests, zero
skips), as do 38 camera/mask/results-policy cases. The audit records the justified
proportionate scope. The integrated checkout passed the combined 299-case
focused selection with zero failures/errors/skips.

Video: `$HOME/Videos/OGGF/mhz-bring-up/campaign-20260927-wide-act1-centered-handoff-800/capture.mp4`.
The inherited glyph corruption was isolated to discarded background DMA and
corrected by `MhzActTransitionHandoff`; native/800 cold captures now retain those
40 patterns through the reload. The separate empty sprite-publication frames
remain open. `TestSonic3kMHZEvents.seamlessReloadRetainsTheDirectBackgroundDmaUntilTheNextAnimationPass`
checks the art immediately after the actual event-requested reload, before another
frame or mutation flush.
800px Act 2 completion and wider character/donor breadth remain open.


### Seamless sprite-publication follow-up (2026-09-27, candidate)

`TestLevelSpritePresentationLifecycle` independently exercises FBZ/MHZ/SOZ/LRZ/
DEZ reloads: pending/published SAT and HUD counters survive, while fresh loads
still clear them. Shared validation and exact route limitations are recorded in
[the campaign audit](../../audits/2026-09-22-sk-zone-bring-up.md#seamless-sprite-publication-and-mhz-scroll-carry--2026-09-27).
This adds transition coverage, not another whole-act or native-pixel certification.

## 2026-10-13 — locked-on Knuckles admission

`CutsceneKnux_SKIntro` tests character 2, a clear checkpoint and then a nonzero
`SK_alone_flag` before claiming the camera and P1. The supported locked-on image
has that flag clear even though subtype `$30` remains in the ROM placement table.
The old character-only gate wrongly froze the cold native route at input 1000.
The production constructor now retains the locked-on prerequisite; declared
standalone object fixtures supply it explicitly and capture it through recreation.

`TestMhzKnucklesLockedOnIntroGate` admits the verified placement at `$5C3/$9F5`
through the production factory and manager at widths 320, 352, 400, 528 and 800.
Each case checks deletion before ownership and repeats full-world restore/replay.
The focused command selects that class and `TestMhz1CutsceneObjects` with the
absolute verified locked-on ROM: 93 cases pass, zero failures/errors/skips,
2026-10-13 18:02:16 BST, 29.684 seconds, on `2e992da7d` plus the intro changes.
This short component admission does not certify the complete Knuckles cold route.
Ordinary controller authoring has passed the old lock and real wall climbs;
miniboss, seamless MHZ2 and subsequent FBZ completion still require qualification.


### Cold Knuckles Act 1 qualification, 2026-10-13

The new `mhz1-knuckles-cold-complete-320` script/BK2 has 30,000 ordinary inputs,
byte-identical to the selected uninterrupted authoring prefix. No position,
clock, rings, health, shield, boss state or emerald inventory is seeded. Native
Knuckles passes the locked-on intro gate, real ground loops, blower/wall climbs,
bars/pulleys, sticky release and twisted-vine ascent, all six miniboss hits,
results and the actual seamless MHZ2 load at input 29044. Released ordinary
movement continues in Act2. The rapid fresh jump presses retain actual rebounds;
the independent flame children remain harmful during body hit-flash.

`TestMhzKnucklesColdRouteCapture#coldKnucklesCompletesActOneAndRestoresNativeInteractions`
passes one case without failures/errors/skips on `bed44fae6` plus these new
fixtures/test (2026-10-13 19:16:41 BST; 21.40 seconds class, 1:32 minutes Maven).
Command: `env -u DISPLAY -u WAYLAND_DISPLAY
JDK_JAVA_OPTIONS=-Dopenggf.headless.gl=surfaceless-egl LUA_BIN=/usr/bin/lua5.4
ALSOFT_DRIVERS=null python3 "$S3K_TASK_QUEUE"
-Dmse=off '-Dtest=TestMhzKnucklesColdRouteCapture#coldKnucklesCompletesActOneAndRestoresNativeInteractions'
"-Ds3k.rom.path=$S3K_TASK_ROM" test -B` in
`ai-s3k-playable-finish`. Forty-three independent whole-registry windows each
restore and replay twice with full drawing; all seven health values are mandatory.
Actual outgoing live history is recorded and the seamless handoff must retire it
while retaining frame numbering. The first attempt exposed the Act2 switch's
retired-parent reference; the unchanged cold test now passes after its native
ownership correction. This qualifies native320 solo Knuckles Act1. Complete
Knuckles Act2/FBZ, other widths/donors/teams and remaining lifecycle/native
presentation products are separate obligations.

The command records normalize only machine-local paths: `S3K_TASK_QUEUE` is
the updated main-workspace focused wrapper, and `S3K_TASK_ROM` is the absolute
existing locked-on ROM path with the documented supported SHA-1.


## Released checkpoint-world replay follow-up (2026-10-14)

The existing physical-post death driver now uses only the production GameLoop
fade owner and services pending render work after each tick. It checks exactly
one life lost at fresh assembly and after actual title/fade/control release,
then captures and replays the complete registered incoming world twice in both
restore directions after EACH of two real deaths. Every45-input branch requires
an alive leader, unchanged lives/post, retained roster/donor/viewport and the
same current runtime/object manager; a raw restore never crosses a load.
Short independent native320/S2-Tails800 witnesses precede the product methods.

This act contributes175 products over all its authored posts and all five
production presets, using native Sonic, Tails and Sonic+Tails; S1 Sonic and S2 Sonic/Tails/pair. The composed
`262e9bbb10bb317d183dbf289dcfa8568fa0258c` plus final test changes passes the
12 short witnesses in request93678 at12:58:56 UTC, then all1077 affected
products in63733 at13:13:31 UTC, zero failures/errors/skips (3:32 Maven,
queue wait separate). DEZ2 post5 still reaches its placed gravity writer through
ordinary movement and verifies the real inverted death and native cleared
gravity after reload. This adds incoming-world replay to the previously
qualified physical contact/death scope; other unchanged checks were not repeated.
[Exact selectors and source hashes](../../plans/2026-10-13-s3k-playable-completion.md#existing-checkpoint-driver-qualification-2026-10-14)
are in the completion plan. Further roster and mechanic/cold-route products remain open. No native pixel/audio, overall act
certification, full-suite or combined delivery claim follows.


### Knuckles physical checkpoint follow-up (2026-10-14)

`TestMhzCheckpointRoutes.knucklesPhysicallyTouchesAndReplaysEveryPost` adds
5 native Knuckles physical contacts in this act with two full-registry
contact replay cycles. `knucklesPreservesItsRouteAcrossBothDeathsAndIncomingWorlds`
adds25 products over every authored post and all five selectable widths.
Each uses the qualified actual two-death driver, exact life loss, native character
and retained route, fresh object manager, timeline isolation and two45-input
forward/reverse full-world cycles after EACH released death. They are declared
local approaches, not new cold traversals. Donor sanitization still excludes
Knuckles from S1/S2 products.

On source`64f419a3b3a0a9a81b9cfeeb26b55090114f2930` plus the final test draft,
request50826 finishes at13:19:59 UTC: all54 added MHZ cases pass, zero errors
or skips (10.55s class). Its separate five-case Bubbler identity regression
contains two genuine failures; this mixed invocation is not a green delivery
gate. Together with the distinct315 preceding MHZ death products, the current
qualified lifecycle floor is360 (Act1=200,Act2=160), not a single pristine360
invocation. Further rosters, mechanics, cold-route and native visual/audio
breadth remain explicit obligations.

## Solo Sonic movies re-authored for the native carry-in Tails (2026-10-15)

aedc137a1 installs the ROM's temporary carry-in Tails for locked-on solo Sonic
(`SpawnLevelMainSprites` `loc_68C2`→`loc_68D8`, sonic3k.asm:8212-8229). The old movies
started on the ground; under the carrier they miss both opening rings and reach the
Knuckles clamp (`Obj_MHZ1CutsceneKnuckles` `loc_62CF8`, x=$389) 39 frames early. The
carry-in also changes the RNG from frame 0, so no opening can restore the old run exactly:
every opening that lands the cutscene on the old frame 232 has the same new RNG, and none of
1596 (320px) / 1126 (800px) distinct such openings (300 replayed each) keeps the old
remainder working past the pulley and sticky vine. No runtime behaviour changed.

Re-author, controller-only from a cold boot: jump off the carrier (`20 R; 1 R+A; 37 R;
1 R+A; 28-40 R`), collect both rings, stop in the tunnel and walk into the clamp on frame
231 so the cutscene lands on 232 and releases on 863 exactly as before. The remainder
tracks the old route's trajectory frame by frame (reference: the current engine with the
carry-in sprite removed before the first frame, which reproduces the behaviour lane's old
CSV exactly to 23485): the old input for the same frame while P1 stays within 4px of the
reference, otherwise a 60-frame trajectory-cost search from rewind marks; every committed
movie is accepted only from an uninterrupted cold replay. Restore gaps found on the way
(below) were bridged in the temporary authoring helper only (carrying the mushroom cap's
player maps across marks, replaying old inputs straight through repeated divergences).

| Movie | Old SHA-256 | New SHA-256 | Frames | Milestones (new; old) | Status |
|---|---|---|---|---|---|
| `mhz1-sonic-cold-complete-800.bk2` | `04a103e0e06bb48bdbf9757bdd0892ee3bcbbc8fbd234b642b5b150d1e0f4723` | `1fd85032cbfb152ab158419f9a0dc3b78c4615d0df5cb6943ed19c37ef323757` | 10330 | pulley 3671, sticky vine 4870, miniboss 8182…defeat 8829, MHZ2 9260 — all identical to old; old MHZ2 tail unchanged | green (frame-keyed spots unchanged) |
| `mhz1-sonic-fresh-320.bk2` | `b56e810e5759a89964efd501cf77e34f16a48700caab6d0b1e856ee513114a89` | `e7e16005f91fc38f8c9dd4afcd9a9788196a9b47a56aeb7c229f2732a4bac2a5` | 9471 | pulley 3518 (3518), sticky vine 5410 (5410), miniboss 7241…defeat 8114 (7948); hold right to the act end, MHZ2 8617 at x=448 (8469, 448); release 9148 (8979); leaf-blower grab 9340 (9176) | green after the rewind fixes below (movie unchanged) |

The fresh movie is the first 9471 inputs of the re-authored incoming 320 movie (MHZ act 2
record). `TestS3kMhzAuthoredRoute` reaches pulley, sticky vine and all six miniboss hits,
then fails its own `restore act-two-released at 9257` check: after `registry.restore` the
active objects gain a `FireShieldObjectInstance:fixed` that did not exist at capture (P1
701,1906, VInt 9257, level timer 603, RNG `6a65b7fb`). The old route reached the same
position (704,1905) without a shield; the new act-1 history differs. This is a rewind
fidelity defect, not an authoring or gameplay one; the row stays red until it is fixed.

Rewind fidelity findings from this authoring (cold replay vs. restored replay of the same
inputs; fixed afterwards, see the next section):
1. `MhzMushroomCapObjectInstance` keeps `previousYVelocities`, `lastLaunchFrames` and
   `standingPlayers` in identity maps keyed by player sprites; restore does not recover
   them, so a restored player standing on a cap bounces at −$680 instead of the live −$780
   (`launchStandingPlayerOnSpringFrame`; 320px route frame 3903).
2. Registry capture refuses some frames with `Invalid rewind reference at
   MushmeanieBadnikInstance$ShellChild#parent` (800px, frames ~6790-6861).
3. The resurrected `FireShieldObjectInstance` above.
4. Unidentified 1-7px y restore drift in MHZ2 at 800px among mushroom caps and pollen
   (first at 11320, P1 3911,1645, VInt 11320, timer 2029, RNG `e1f02cdb`; again 14132,
   P1 8954,1102, VInt 14132, timer 4841, RNG `9bb599f3`).

Validation on 923399354 (focused selectors through `tools/testing/maven_queue.py`, normal lane,
S3K/S1/S2 ROMs, run `v-mhz`, Maven Finished 21:07:07Z, 6 tests, no errors or skips):
`TestS3kMhzWideAuthoredRoute` 1/0, `TestS3kMhzAct2AuthoredRoute` 3/0;
`TestS3kMhzAuthoredRoute` 1 failure (`restore act-two-released at 9257`, the FireShield
restore defect above); `TestMhzWideColdRouteCapture` 1 failure (zone 7 at 29700 with the
unchanged incoming 800 movie; stopped, see the MHZ act 2 record).

### Rewind fidelity fixes (2026-10-16, `902ba8a10`)

A dense sweep (capture every 10 inputs, play 30, restore, replay and compare P1 rows plus every
registry key; never across act, fresh-load, mode or fade boundaries; now the `RewindFidelitySweep`
tool, with `TestMhzRewindFidelitySweep` pinning the fixed MHZ1 sites) over
`mhz1-sonic-fresh-320`, `mhz1-sonic-cold-complete-800`, the incoming-800 candidate and
`mhz2-sonic-incoming-320` located each defect; red-first focused tests cover them.

| # | Defect | Cause | Fix | Test |
|---|---|---|---|---|
| D1 | restored bounce −$680 vs live −$780 | `Obj_MHZMushroomCap` `$30/$32` y_vel and standing set held in uncaptured identity collections | `CAPTURED` policies; drop records of sprites that left the player slots (carry-in Tails) | `TestS3kMhzMushroomCapRewind` |
| D2 | capture refused at `ShellChild#parent` (800px 6827-6860) | launched shell kept a Java link to the body its second hit deleted | drop the link at launch (`loc_8DC42` is the last parent read); spawn-based recreation, parent relinked by id | `TestS3kMushmeanieShellRewind` |
| D3 | `FireShieldObjectInstance` "resurrected" at 9257 | live bug: `PERSISTENT_EXACT_SST` transitions dropped the player's shield/stars owners (the fire shield from 6721 left the manager at MHZ2 8617 while the player kept it); restore re-spawned it correctly | register owners the carry did not retain (`Shield`/`Invincibility_stars` are fixed `Level_object_RAM` slots) | `TestS3kFixedSstTransitionRewind#playerBoundPowerUpsSurviveThePersistentExactSstCarry` |
| D4 | 1-5px y drift after restore (800px MHZ1 6860-6880; 320px 5550, 5790) | `Obj_MHZCurledVine` `$36/$37` segment map, catapult riders and dropping-platform riders uncaptured | `CAPTURED` policies | `TestS3kMhzRiderCollectionRewind` (the platform case also passes without its policy; the 320px sweep at 5550 is its evidence) |

The reported MHZ2 800px drift sites (11320, 14132) replay identically after the fixes; they were
the same rider/cap family (the authoring helper's cap carry keyed on a moving spawn). Sweeps on
the fixed tree: fresh-320 0-9470, complete-800 0-10329 and the incoming-800 candidate 0-15100
show no P1 drift; incoming-320 MHZ2 9471-23906 none before the FBZ load. The restore refusal
during the FBZ fade is policy, not a gap: live rewind is rejected and its history cleared while
a fade with a completion callback is pending (`LiveRewindManager` `rewindBlocked`), and
`PlcFrameLifecycleCoordinator.beginNativeBlockingFade` refuses a second fade when a raw
registry restore crosses one.

Snapshot-only inequalities found by these sweeps (no P1/gameplay effect) are resolved. The
MHZ1 carry-in Tails was re-admitted on restore in `f07a25bf9`. The MHZ2 object that restored
with a zero spawn record (sweep checkpoint 9674 of `mhz2-sonic-incoming-320`, spawn
1155,2028 vs 0,0) was the Knuckles cutscene's player lift carrier, not a leaf particle: its
`recreateForRewind` copied the restore probe's placeholder spawn; it now uses the captured
spawn (`SpawnRewindRecreatable`). Outside MHZ, `LbzMovingPlatformObjectInstance.standingPlayers`
and `SinkingMudObjectInstance`'s depth/standing maps are `CAPTURED` (red first in
`TestS3kPlayerIdentityCollectionRewind`); `CorkFloorObjectInstance.standingRiders` is a
per-update local. `TestMhzRewindFidelitySweep#identityWindowsRestoreSnapshotExactly` sweeps
the MHZ1 opening (0-240) and the MHZ2 cutscene (9640-9760) snapshot-exactly.

Validation (focused selectors via `maven_queue.py`, normal lane, S3K/S1/S2 ROMs): run `p6`
(Maven EXIT 22:33:17Z) 139 tests, 0 failures/errors/skips, including `TestS3kMhzAuthoredRoute`,
`TestS3kMhzWideAuthoredRoute`, `TestS3kMhzAct2AuthoredRoute`, `TestMhzKnucklesColdRouteCapture`
and the MHZ object/rewind classes; run `p7` (22:47:20Z) 624 tests, 0 failures/errors/skips,
including policy/transition tests and the four S3K guards.


### Coarse camera discontinuity recovery — 2026-10-17

The composed source2056 retained the correct native first-chunk backward borrow
but regressed this matrix's existing800px cold route. The loader now rebuilds
its current window when signed visible-camera movement and its masked coarse
movement disagree; native backward loads keep the ROM borrow branch. The full
route is requalified without changing the movie or supplying gameplay state.
See the [repair and validation record](../../plans/2026-10-13-s3k-playable-completion.md#wide-route-coarse-camera-discontinuity--2026-10-17)
for the matched baseline, causal controls, exact commands and remaining limits.

## Miniboss flame palette — 2026-11-02

`TestMhzBossObjects.mhzMinibossFlamesUsePaletteZeroInsteadOfBodyPalette`
checks both child slots submit palette base 0, as `word_75E5E` specifies,
while the body retains base 1. This local draw selection applies across
viewport, donor and team configurations; native pixel comparison and complete
route breadth remain inherited gaps. Flame graph restoration/forward replay
is covered separately by `TestS3kMhzMinibossFlameGraphRewind`.
The damage flash follow-up now uses the ROM four-colour table below.

## First movement of a level pollen burst

`TestMhzPollenParticle` exercises a burst whose initial vertical speed
is zero. The first and fourth entries of `word_3DB50`
(sonic3k.asm:81771-81777) can cancel the random impulse exactly.
`loc_3DC18` (sonic3k.asm:81846-81853) moves the particle and then adds
four times the gravity step before testing the sign. The slower drift
starts on the next dispatch.

A native 320-pixel check with the paired `mhz1-team-cold-complete-320.bk2`
opening found a level burst at input 27,685. Slot 8 had speed 12 after
its first dispatch and crossed the bottom edge on 27,747. The previous
build left the speed at zero and retired it one pass late. That kept
the population cap closed at 27,749.

With only this change on `d39dffefeb`, the random state agrees for
inputs 0 through 29,453. The miniboss then seeds from its own interrupt
clock. The live clocks differ at that boundary. The comparison supplies
no clock or random state to the engine. Earlier ring recovery counts,
including input 15,363, remain a separate question.

## Mushroom parachute landing correction — 2026-11-02

`loc_3F678` calls `SonicKnux_DoLevelCollision` after copying the carried
position and velocity. Terrain responses must survive until the next carry
pass, where `sub_3F5C2` detects the velocity mismatch and `loc_3F660` releases
the player with y velocity -$100. The focused parachute regression covers this
ordering; full cold-route, viewport/donor breadth and carry/landing rewind
remain inherited obligations rather than certification from this component check.

## Sparkles on the falling sign (16 December 2026)

A sparkle gets one random draw on its own first update. It moves
immediately, orbits the saved X and keeps its last draw before the
deletion pass. Earlier a sparkle at 14,180 in the fresh 320-wide
recording stayed at 17,320 instead of moving to 17,332. Its slot
disappeared at 14,195 instead of 14,213.

`TestS3kDefeatChildDispatch` checks this first move, both halves of
the orbit, a sign with no free slot above it and a bump with and
without room for the score label. It also follows an explosion
controller through its final wait. Four controls failed before the
change. The [Launch Base comparison](s3k-lbz-act1.md#collapse-and-signpost-allocation-16-december-2026)
tests the shared sign on different routes. The 49 recorded exits
cover gameplay, with no claim about pixel accuracy or movement
under a different loading schedule.

## Miniboss damage flash — 2026-11-02

`sub_75D80` / `sub_75DF4`, with `word_75E02` / `word_75E0A`, own the
32-update line-1 flash at indices 7, 11, 13 and 14. The boss reads the
counter before decrement, uses its bright row on even values and normal row
on odd values, and restores collision after writing the final normal row.
The normal row matches the original locked-on ROM's `Pal_MHZMiniboss` bytes.
The shared boss flasher is unchanged; MHZ1 opts out of its update.

`TestMhzMinibossPaletteFlash` checks natural hit admission, all 32 palette
outputs, ownership, untouched palette entries, collision re-admission and
missing-level timing. These are configuration-independent local contracts;
native pixel and full donor/team/viewport route qualification remain inherited
gaps. Existing encounter and flame graph checks remain separate.

The mid-flash parent recreation case in
`TestS3kMhzMinibossFlameGraphRewind` captures after five updates, forces fresh
recreation, then compares all remaining 27 palette rows and the completion state.
The cross-boss audit also corrected pre-decrement phase ownership in AIZ1 and
both HCZ bosses; shared Sonic 1/2 flashing and other custom handlers are unchanged.

Validation used queued Maven with `-Dmse=off` from task base
`9b1fdf1dc4e388d5031d252d72907717991f99a7` plus the correction. Focused
commands selected these classes with exact `-Dtest` selectors:

- `TestMhzMinibossPaletteFlash,TestMhzBossObjects,TestS3kMhzMinibossFlameGraphRewind,TestAbstractBossPaletteOwnership,TestCnzMinibossPaletteOwnership,TestSonic2ArzBossPaletteFlash,TestSonic1FZBossDamageFlash`: 136 passed, zero skips.
- `TestMhzMinibossPaletteFlash,TestS3kMhzMinibossFlameGraphRewind,TestMhzMinibossDefeat,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils`: 69 passed, zero skips.
- After the AIZ/HCZ phase correction, `TestMhzMinibossPaletteFlash,TestHczEndBossInstance,TestHczMinibossVisualParity,TestS3kAizMinibossGraphRewind,TestS3kHczEndBossGraphRewind,TestAizMinibossHistoryRewind`: 26 passed, zero skips.

The latter two commands supplied the absolute original S3&K ROM path
(`63522553` CRC32). Test totals overlap and are not summed. Tool preflight
passed with `LUA_BIN=/usr/bin/lua5.4`. Focused behavior, collision and graph
checks replace broad smoke for these local palette/timer owners; no shared
algorithm, flasher, physics, fixture or selection policy changes. The source
audit inspected all 18 S3K `AbstractBossInstance` subclasses: remaining owners
use custom handlers, disable generic palette output or own their hit entry.
This is bounded regression evidence, not an exhaustive native-pixel audit.

Final HCZ collision/cleanup selection
`TestHczMinibossRocketTouchRewind,TestHczMinibossWaterEffectCleanup,TestHczEndBossWaterColumnControlPolicy,TestS3kHczPaletteOwnershipMigrationGuard`
passed 18 checks with zero skips using the same queued command shape and
absolute original S3&K ROM path.

## Music ownership follow-up (2026-11-02)

The [cross-game music audit](../../audits/2026-11-02-music-transitions.md)
records corrected native request IDs and/or level-restore selection affecting
this route. Restoration selects the apparent playlist and P1 invincibility at
the native boundary. These local checks do not requalify this matrix’s inherited
route, viewport/donor/team, lifecycle or audible-comparison gaps.

## Shared reload frame ownership (2026-11-03)

`TestS3kActTransitionFrameOwnership` adds a positioned Act 1 → Act 2 reload,
then steps the next production gameplay row and repeats it after two restores.
It checks oscillator advancement and the captured object, sprite and level owners;
the frame-boundary reload must not publish a second in-frame rewind marker.
CNZ/LBZ also retain direct in-frame transition-owned oscillator marker controls.
The seven shared cases passed in the focused run; this does not qualify cold
reachability, live rewind-floor recording, other configurations or complete routes.
Those inherited obligations remain open. See the
[shared ownership design](../../designs/2026-11-03-seamless-request-retargeting.md).

## Run-segment sanctuary camera blocker (2026-11-05)

Four recorded MHZ fronts enter the Super Emerald sanctuary (`$1701`) before
reporting their first error. The reused complete wave8 baseline, whose runtime
and fixture inputs match `038296e2`, records these grouped reports:

| Replay class suffix | First error row | Grouped errors | Camera Y, ROM / engine |
| --- | ---: | ---: | --- |
| SonicTailsMhz | 1276 | 12 | `$0326 / $0240` |
| SonicTailsMhz4 | 1021 | 12 | `$0326 / $0240` |
| SonicTailsMhz7 | 2107 | 12 | `$0326 / $0240` |
| TailsFullChainMhz | 1389 | 11 | `$0326 / $0240` |

Names expand to `TestS3k<suffix>SegmentTraceReplay`; these are r7 tests. The
Sonic+Tails duplicates in the segment profile were not rerun. Their archived
zone/act observations already identify the destination as zone `$17`, act 1.
This is not evidence of a common MHZ screen-event error across all fourteen
MHZ subsegments. The other ten first diverge earlier in player/sidekick state,
animation, or camera X/Y and remain independent investigation fronts. The long
zone-slice ring-loss frontier was not investigated.

The native boundaries are distinct. `Get_LevelSizeStart` installs the sanctuary
maximum Y `$0320` and `loc_1BF9C (sonic3k.asm:38305-38312)` clamps the start
body's `$03AC - $60` to it. The following fresh-load
`DeformBgLayer (sonic3k.asm:38320-38362)` calls `MoveCameraX/MoveCameraY` before
`LevelSetup`. Grounded movement adds six pixels; at
`loc_1C202 (sonic3k.asm:38601-38613)` the initial wrap word `$FFFF + 1` becomes
zero, so subtraction does not borrow and the result remains `$0326`. This is
the shipped behavior. The separate special-stage results path
`loc_2E16C (sonic3k.asm:63184-63225)` explicitly installs `$0240` and selects
camera X from the completed stage.

One ROM-backed boundary observer on unchanged production source executed
`InitCamera` and observed native `$15A0/$0320` overwritten to
`$15A0/$0240`, including the render copies. Its checkpoint-context bypass
retained `$0320`. Results reentry stage 2 selected `$1600/$0240` with matching
copies, and the carried X fraction `$A400` survived both branches. Calling the
existing ordinary camera movement owner at the native start still produced
`$0320`, with maximum `$0320`. The observer passed 1 test with no failures,
errors or skips; it was removed after archiving its source and complete output.

A separate final-camera discriminator kept the native expectation `$0326` and
failed against `$0240` (1 test, 1 failure, no errors or skips). This must not be
replaced with an expectation of `$0320`: that value certifies only the earlier
`Get_LevelSizeStart` boundary. Both checks used the queued ordinary selection,
Java 25, surfaceless EGL and explicit original S3&K ROM input.

The initial C2 investigation held its proposed profile-only restriction because
preserving `$0320` alone could not close the final-camera gate. Production and
permanent tests were unchanged in that earlier documentation-only delivery.
The following authorized shared-camera work supersedes that held state.

### Native initial movement follow-up (2026-11-05)

The internal `NativeCameraInitialization` entry reuses ordinary movement with the
call-local pre-setup `$FFFF` mask semantics. It neither changes destination bounds
nor leaves a pending camera mode for gameplay/rewind. `initCameraStep` invokes it
immediately after `Get_LevelSizeStart` for admitted stock fresh Level assembly;
results retains its separate override. Initial copies are published for the
following setup consumers, as `LevelSetup (sonic3k.asm:102254-102255)` does.
Preview, decode, restoration and authored non-stock identity acquire no initial
movement. `prepareInitialLevelScroll` remains parallax-only, avoiding a second move.

An executed rejected placement put movement only in the later preparation hook:
the native final discriminator returned `$0320` and a real synchronous fresh
load observed zero movement calls. Both synchronous and resumable loads share
`InitCamera`, so this earlier owner is required. The retained implementation has
no fixture selectors, fitted `$326` write, bootstrap compensation, global clamp
relaxation or gameplay/object/timer tick.

The corrected existing ROM-backed load pin first failed `$0326/$0240` on
`eeabd00a7b838e361922ff0449fffff45b134051`. After the shared sequence correction,
it passes alongside explicit `$0320` pre-movement, ordinary clamp, `$1600/$0240`
results-stage-2 plus `$A400` fraction, checkpoint bypass, lock, airborne/grounded,
wrap and once-only fresh-load controls. Two full-registry restores replay the
ordinary clamp without rearming initial movement. These controls do not certify
all routes, widths or donor/team products.

Five bounded matched-source/input replays exported every actual completed
`FrameComparison` using the same comparison-only observer. The base observation
reproduced the archived unobserved grouped results. Candidate data has identical
row/field coverage and zero added ERROR tuples, including on baseline-clean rows.
Each targeted shrine camera tuple is removed exactly once:

| Replay suffix | Row | Actual raw errors before → after | Grouped errors before → after |
| --- | ---: | ---: | ---: |
| SonicTailsMhz | 1276 | 14 → 13 | 12 → 11 |
| SonicTailsMhz4 | 1021 | 14 → 13 | 12 → 11 |
| SonicTailsMhz7 | 2107 | 14 → 13 | 12 → 11 |
| TailsFullChainMhz | 1389 | 13 → 12 | 11 → 10 |

All four remain red at those same rows: `routine` expects `$0000`, engine `$0002`.
The other existing entry-row mismatches are unchanged. No suffix is newly
compared: common row counts are respectively 1265/1010/2096/1378, with no unmatched
rows. The bounded MHZ3 sibling retains all 7041 actual ERROR tuples across 1249
rows, 144 groups, first row914 camera Y `$060A/$0609`. It is an unrelated stopped
camera/physics frontier, not authority for a global parity expansion. The other
nine earlier MHZ first fronts were not rerun or attributed to this repair. No
grouped span was expanded into guessed raw errors; fixtures and producer inputs
remain unchanged. Broad combined-profile/shared-code validation belongs to the
integration lead. Existing route/configuration and native-pixel gaps remain open.

Final bounded verification on the scoped `eeabd00a7` candidate uses Java25,
surfaceless EGL, all seven absolute original ROM properties, one alphabetical
fork and the repository queue wrapper. The explicitly selected ordinary17-class
run passes153 cases, zero skips, including all four required AIZ/load/bootstrap/
decoder keepgreens. Eight targeted guard classes pass59 cases, zero skips,
including the unchanged mod API surface, rewind coverage, headless isolation and
hardware-timing authority. A final unobserved `trace-segments` eight-class run
reproduces the five observed MHZ outcomes exactly; S1 GHZ1, S2 EHZ1 and KiS2 EHZ1
pass their unchanged input controls (8 tests,5 existing failures,0 errors/skips).
The comparison-only exporter is restored byte-for-byte; neither replay input nor
protected bootstrap changes. This bounded pass is not broad smoke or full-suite
qualification. The integration lead owns the remaining shared-code sweep.


## Fresh shrine routine frontier — 2026-11-07

A fresh CURRENT `8afbc8b7` five-replay control reproduces the four stopped
routine `$00/$02` fronts and the distinct MHZ3 camera/physics front exactly;
complete report JSONs match the archived controls. No runtime correction is
made. These mismatches compare a native pre-player load state with the engine's
constructed player state before its first sprite scan, rather than proving an
incorrect `Sonic_Init` routine value.

`loc_62B6` (sonic3k.asm:7762-7767) skips the title owner for `$1701`.
`loc_6310` (sonic3k.asm:7788-7798) still calls `LoadLevelLoadBlock`, whose
`loc_7870` (sonic3k.asm:9772-9780) waits for terrain art before
`loc_6468` (sonic3k.asm:7880-7887) spawns players and runs the first
`Process_Sprites`. `Sonic_Init` (sonic3k.asm:21938-21952) and
`Tails_Init` (sonic3k.asm:26141-26155) then publish routine 2 and body radii.
Shipped `FixBugs=0` has no alternate branch at these sites.

All four native suffixes contain 61 routine-zero rows, cleared radius/collision
state, old rings and no sidekick or sanctuary objects. Two fixtures then
capture actual assembly: routine 2 and the position `$1640/$03A3` and animation
`$1C` written by `sub_90A4C` (sonic3k.asm:197928-197936). The other two end earlier.
The observed 61 rows describe the fixtures; they authorize no fitted delay.
The recorder's main-player presence is hardcoded to 1, while
`TraceCharacterState.routineFromSprite` defaults to 2 from engine state.
Neither field alone proves that native player initialization ran.

The approved read-only probe reproduces every full current report. All four
`$1701` loads execute `freshLevelLoadPlan`'s **no-phase-admission** rejection;
the later title-suppression gate is not executed. Initial sprites are requested
with heuristic routine 2 already visible. A compiled HPZS `initialDispatch`
observer emits no stack, while profile/request witnesses fire in the same run:
the scene's first scan has not been observed, so it is not called early.

The actual raw ERROR counts remain 13/13/13/12 for the four targets and 7,041 for
MHZ3. Compared with the explicitly older camera witnesses, all 6,998 actual rows
have identical fields, zero added/removed ERROR tuples and no coverage changes;
6,619 rows are error-free and 6,314 have every observed value matching. This is
measured row equality across named source epochs, not a runtime fix or a
relabelled old baseline. Metadata differs by recording date and three explicit
zero Act3 carry fields; physics, aux and hardware payloads match their hashes.
The four last physical comparisons are their first-error rows; later records
contain only ten hardware errors each. Missing physics suffixes are unknown,
not parity. No grouped span is expanded into invented observations.

No initialization-phase
companion exists in these run roots. A correct continuation needs independently
selected ROM-backed load work and native phase/service observations through
the existing timing authority; physics/aux values and queue completions cannot
create them. This is a named production-load/timing gap, with source ownership
in `Sonic3kLevelInitProfile.freshLevelLoadPlan` and the shared native-load/title
selection owners. No routine override, object removal, skipped initial scan,
importer change or timing extension is delivered. Other MHZ fronts remain
unattributed, and existing route/product/native-pixel limits remain open.


Final restored-source validation selects 21 concrete classes: 125 tests,
120 passes and the same 5 inherited trace failures, 0 errors and 0 skips.
All five full trace reports equal the unmodified current reports. The 16
control classes cover actual fresh shrine entry, results rebuild, checkpoint
camera ownership, two-cycle shrine graph/initial-camera rewind, all four S3K
keepgreens (both existing level-loading classes), hardware-timing authority,
trace invariants, pending-load rewind and headless audio/backend isolation.
These controls preserve existing behavior; they do not implement the missing
load interval. All three observed source files and compiled classes are restored
byte-for-byte, with no compiled observer marker. Java 25, surfaceless EGL,
explicit original ROM properties, one alphabetical fork and queued Maven are
used throughout. No shared executable source changed, so no S1-chain rerun or
shared-code smoke is claimed. Broad profiles, native capture/publication,
frontier-log updates and integration remain lead-owned.

### Screen publication ownership — 2026-11-15

The [MHZ publication audit](../../audits/2026-11-15-s3k-mhz-event-publication.md)
records the event-owned loop, deformation/animation bands, pillar helper positions
and shake payload. `TestS3kMhzScreenPublication` exercises a real MHZ2 rebuild
and boss shake component; `TestMhzComposedRewindState` rejects malformed captures.
Review coverage (2026-11-16) also checks one shake in the ordinary render camera,
render bounds and actual sprite draw, positive/negative routine-8 dispatches,
real loop-carry/hScroll restoration, and the boss's injected zone flag owner.
This adds bounded publication/rewind obligations, not additional route, donor,
team or visual certification. Existing matrix gaps above remain open.


## Controller routes into playable Act 2 (2026-12-16)

[These fixed BK2s](../../../../src/test/resources/routes/s3k) start with
the normal Act 1 actors. Row 0 primes input. The test advances once per
subsequent P1 row and never restores movement from a reference. It checks
the roster, live camera width, boss defeat and ordinary movement past
X 700 in Act 2. Each named restore check compares all registered world
state, replays the same inputs and returns to the original run.

| Movie | Inputs | Act 2 index in Java | Exact movement prefix at 320 |
| --- | ---: | ---: | --- |
| `mhz1-sonic-fresh-320` | 15,382 | 14,424 | Entire input, solo leader |
| `mhz1-tails-cold-release-320` | 21,140 | 19,881 | 20,543 observations |
| `mhz1-team-cold-complete-320` | 31,375 | 30,600 | Entire input, both players |
| `mhz1-sonic-cold-release-800` | 12,681 | 11,606 | Engine width test only |

The three 320-pixel act changes agree with the cartridge. Tails first
moves differently at input 20,543. The engine starts walking at X speed
12 while the cartridge is still at rest. Solo Sonic's ring reset is one
poll early at 14,989. The new run agrees on every other ring count in the
15,382-input solo file. Tails and team recollect different loose rings
from 8,352 and 15,363. See the [longer runs](s3k-mhz-act2.md#both-acts-from-the-first-controller-poll-2026-12-16)
for the phase controls and exact movement definition.

The 800 route includes the lower and upper loops, vine, pulley, every
miniboss hit, incoming camera centring and release. Its first movement
difference from playing the same buttons at 320 is a reversed Y speed at
2,956. The original-width cartridge remains in Act 1 after those inputs.
The wide route establishes completion with that particular camera.
Neither the solo entry nor the team run covers Knuckles or donor moves.

## Pollen under slot pressure (2026-12-17)

`TestMhzPollenParticle` checks both acts' shared spawner. It places
the spawner near the end of the object table, leaving lower slots free.
The running case has zero or one free slot after it. The landing case
has zero, one, five or six. The gate always advances the generator.
Each admitted burst particle takes one more draw. The autumn leaf
pattern and the particle count advance on successful allocations only.

These cases isolate the order of allocation. They do not exercise
the whole level or establish why another object held a slot.

## Sticky vine with donated movement

`TestMhzStickyVineObjectInstance` checks the native charge delay and a sideways
jump for a player without a spin dash. `TestCdGameDonation` drives a cancelled
and a full timed dash on real terrain, then checks the vine reaction to each
and the restored player release state. This covers the interaction. The
complete Mushroom Hill route with CD or Sonic 1 donation remains open.

### Falling mushroom platform contact and rewind — 2026-12-01

`TestMhzMushroomPlatformObjectInstance` checks that contact arms the drop
in the same slot pass, the delay precedes subpixel motion, and the terrain
probe runs before the surface settles the rider, including passes without
an integral Y change. `TestS3kMhzRiderCollectionRewind` restores the
falling platform and its live standing state across the drop. The
standalone Sonic/Tails MHZ3 segment matches the movement and camera on the
platform through to its inherited Hidden Palace load mismatch. This
covers the selected Act 1 placement and focused drop cases. Cold routes,
other viewports and teams, native pixels and the shrine load remain open.

### Mushmeanie terminal animation — 2026-12-02

`TestMushmeanieBadnikInstance` and `TestS3kMushmeanieShellRewind` cover
initial jump, relaunch, and the shell's captured state. The Knuckles MHZ3
segment observes Mushmeanie's launch at f1471 and matches the native jump
through the former f1483 hit. The next reported disagreement is a
miniboss flame touch at f3246. The cold-route and other configuration
obligations remain open.

### Miniboss interrupt seed — 2026-12-03

`loc_75220` (sonic3k.asm:155713-155725) copies the full interrupt count
into the RNG before allocating flames. `TestS3kKosPatternPublication`
checks that the first dispatch samples the full unsigned clock and later
dispatches preserve the current seed. The ZoneSlice and MHZ6 replays
qualify the seed with the Act 2 Switch and carrier dispatch. Standalone
slice qualification uses L12's published clock change `d001ceef59`.

### Miniboss flame shield reaction — 2026-12-01

`TestMhzBossObjects#mhzMinibossSetupSpawnsAndRendersRomFlameChildren`
checks both flame children advertise the native Flame Shield reaction while
their visible pass still publishes the hurt collision. The Sonic/Tails MHZ6
standalone replay exercises the shielded overlap at frame 616 and agrees
through frame 1078. Full act, other teams and widths, native pixels and
broader boss lifecycle coverage remain inherited obligations.

## Temporary carrier on solo entry (16 December 2026)

With `mhz1-sonic-fresh-320.bk2`, the player jumps out on input 20. The
temporary partner keeps the full cooldown on that pass. In
`Tails_FlyingSwimming` (sonic3k.asm:27610-27627), solo Sonic skips the
second carry update. On landing, `loc_14016` (sonic3k.asm:26963-26986)
stops Tails before the game chooses temporary fly-off or normal follow.

On `d39dffefeb`, input 54 left Tails moving at (280, 424). The
cartridge has (0, 8) after flight gravity. The corrected run keeps the
current flight timer until the next pass. The previous render bit clears
at 88 and the slot retires at 89, formerly 98. A native comparison at
320 matched the active partner's movement, animation, status, routine
and cooldown. The same opening on a second solo recording agreed.

Run `TestSidekickCpuDespawnParity` to exercise the release and landing
independently. A six-movie before/after check covered 173,317 input rows
with unchanged lead movement, camera, rings, lives and clocks. It covered
Sonic, Tails and the pair. This establishes the temporary flight and its
exit, independent of the later act and the continuous-campaign entry.

## 2026-12-03 — Solo Sonic 320 native requalification

The solo 320 tape predates the native MHZ carry placement in #603
(`SpawnLevelMainSprites` reaches `loc_68D8`, sonic3k.asm:8222–8229) and the
subsequent Madmole dispatch correction in #605. On the same cold, locked-on
solo Sonic inlet, BizHawk 2.11 replayed all 9,471 old inputs and ended at
(6453,1451) without meeting the solo pulley assertion. The replacement keeps
inputs 0–9470 and appends shared StageplayRoutePlanner rows. The inlet and
gameplay and rewind assertions are the same.

Headless BizHawk observes the exact pulley window at input 9,751, sticky-vine
spindash at 11,141, first hit at 13,295, one hit remaining at 13,723, defeat at
13,993, and the Act 2 change at 14,424. It sees free movement past X700 at
15,286. The 15,382-input tape ends in Act 2 at X1157, with no death or
armed-flame margin breach. The engine and ROM agree on Sonic's position and
velocity throughout the tape. The title ring reset differs for one input at
14,989, and at 15,272 BizHawk collects the opening Act 2 rings while the
engine ring count remains zero. These ring differences do not affect any
route milestone. No carried state was imported.
### Miniboss signpost results dispatch — 2026-12-03

`loc_838AA` (sonic3k.asm:176282-176285) starts the landed signpost at `$40`.
`Obj_EndSignLanded` (sonic3k.asm:176294-176311) waits through zero, then locks
Tails after his player slot has published its input. `Obj_EndSignResults`
(sonic3k.asm:176326-176334) applies the grounded victory pose on the pass
that allocates the results object. The slot scan determines when that child
first runs. `TestMhzMinibossDefeat` checks the full countdown, allocation,
and pose through the miniboss's retained slot. Cold-route, viewport, and
native presentation coverage remain open.

### Knuckles falling intro — 2026-12-03

`loc_693E` (sonic3k.asm:8255-8261) sets the first player's falling
animation and airborne bit for a fresh Knuckles entry. `Knuckles_Init`
(sonic3k.asm:30389-30425) initializes the slot during the setup pass.
The first `Knux_Stand_Freespace` dispatch (sonic3k.asm:30698-30712)
then reaches `MoveSprite` (sonic3k.asm:36072-36082) and applies gravity.

`TestSonic3kMHZEvents#act1FreshKnucklesFallsOnTheFirstGameplayPass`
checks both passes through a fresh production load. The Knuckles Super
Emeralds MHZ replay covers the fall through the first landing. This is a
bounded fresh-entry check within the existing route matrix.

## Riding and releasing objects (16 December 2026)

The 320-pixel runs start at the ordinary level entrance. A sticky vine
takes the next free slot above the vine for its visible part. The
parent handles capture and motion. The child follows the link on its
turn and can still reference a slot reused during that pass. In the
Tails recording the first such pair at 9,913 used slots 31 and 33.
The next two used 17 and 21, then 13 and 15. The separate comparison
covered 21 pairs and 4,128 slot observations across the three movies.

| Contact | Required behaviour | Regression |
| --- | --- | --- |
| Vine | No capture on initialisation, no pull until the pass after capture and no invisible grip when the child cannot be allocated. | `TestMhzStickyVine` also checks restoration, range exit and reuse of a referenced slot. |
| Vertical bar | A timed release restarts the roll. A jump release preserves the previous animation. | `TestMhzAnimationHandoffs` exercises both exits and checks a rider at either edge of a compressed cap. |
| Pulley | The first grip uses pose $90 even with Down held. The next pose depends on input and extension. | `TestMhzPulleyLiftObjectInstance` checks both players, limited space and wind before and after a handle. |
| Dragonfly | A waiting body can leave immediately. An active body completes its movement. The wings and linked tail retire on their own turns. | `TestDragonflyContact` restores departing children without the body and checks the final movement of a returning link. |

The results screen clears the end-of-level flag. The sign controller
restores each player's control on its own turn. In the team movie,
results in slot 5 clear the flag before a monitor in slot 7. The
controller in slot 8 still holds the players during the monitor check.
Releasing them at slot 5 let Sonic push on input 31,097. The next
sixteen updates also applied the jump hold to the wrong state.
`TestMushroomHillRoutes` checks this handoff during ordinary play.

The [Act 2 observations](s3k-mhz-act2.md#the-press-and-the-boss-chase-16-december-2026)
use the longer movies. Their recorded load schedule and the live
entrance exercise different conditions. The 800-pixel route remains
a separate engine check. Other widths, rosters and timing schedules
still need their own coverage.

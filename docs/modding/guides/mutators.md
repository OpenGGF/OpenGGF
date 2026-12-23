# Build a scoped mutator package

[Mutator Lab](../../../examples/example-mutators/README.md) is a runnable JVM
catalogue for Sonic 1, Sonic 2 and Sonic 3 & Knuckles. Use its source and host UI
to build a small configuration-driven policy package. The
[expansion plan](../../architecture/plans/2026-10-08-mutator-lab-expansion.md)
records current verification; installation refresh and universal art coverage from
the [blueprint](../../architecture/designs/2026-10-07-mutators-blueprint.md)
remain separate work.

## Prepare the package

`MutatorsMod.register` contributes independent definitions through
`ModContext.registerMutator`. The engine derives owner keys from that context,
validates the catalog and pins it for a WorldSession. Creator callbacks return
immutable typed policies; they never mutate the world or publish trusted owners.
A semantic support provider advertises native capabilities and per-option/player
availability; unavailable native features remain visible with a reason. The
common screen implements the existing title provider and level input overlay.
The normal native level loop still owns movement, collision, camera, art and audio.
The host creates one policy owner per world through its engine module service.
Shared catalogs/providers contain no session settings; two worlds have independent
requested, admitted and effective graphs.

A shared compiled package may use `baseGame: any` for a typed mutator catalogue.
The catalogue can stand alone. It cannot by itself publish objects, object art,
previews or service bundles. Add a startup scene, title entry or concrete stock-game
`GamePatch` to give the package a code role; mixed packages may then share those
contributions while retaining the catalogue. No scene is required for patches.
The host expands the package into four owned plans, copying shared contributions
and filtering each plan's patches to its concrete game. Zones, characters, ROM-art
intake, launch teams, input/HUD policies and decoded level patches always require
a single base game. Manifest stock overrides remain unavailable to `any` packages.

```java
context.registerMutator(new MutatorDefinition(
    "gravity", "Sonic Gravity", "Dry ordinary air only",
    MutatorScope.LIVE, MutatorScope.LIVE,
    List.of(new MutatorOption.IntegerSlider(
        "percent", "Gravity", "Jump impulse stays native",
        MutatorScope.LIVE, 100, 25, 200, 5, "%")),
    Set.of(MutatorCapability.DRY_SONIC_GRAVITY),
    options -> List.of(new MutatorPolicy.DrySonicGravity(
        options.integer("percent")))));
```

The declared ENABLE and DISABLE scopes are independent. Each slider, checkbox or
choice must declare its own edit scope. IDs/tokens, labels, schema size, integer
range and factory outputs are bounded. Slider maxima/defaults must lie on the
minimum-plus-step lattice. Checkbox values are booleans; choice values are declared
stable tokens. No implicit scope inheritance or creator-specific widget is needed.

The common screen uses the host menu's gold header and focus frame, on/off
switches, cyan slider tracks and binding-aware key-cap footer on the native
320-pixel grid (also supporting a 400-pixel viewport). Row labels fit about 30
compact characters; slider rows reserve room for their track and numeric value.
Status tags distinguish unavailable and pending edits; lifecycle guidance names
the boundary that applies them. The mutator description and each option's help
appear in a two-line description box of 47 columns at 320 pixels, wrapped on
whole words; anything longer ends with an ellipsis. Write help as one or two
short sentences, as `Gravity.java` and `Stealth.java` do, and check them on the
options page.

## Admit settings at a real boundary

During live play, press Pause or Start for the ordinary pause. With a mutator
catalogue available, press and hold Player 1 Up from the pause screen for about
half a second. The pause plate names your Up binding and shows the hold progress.
Choose **Resume play** to apply live changes and return to gameplay.

Requested preferences, admission targets, admitted values and effective immutable
policies serve different purposes. Editing an inactive mutator or toggling it
cannot promote deferred option values. LIVE means explicit configuration Resume
before forward play continues. LOAD means a qualifying full assembly with an
explicit cause; decode-only, preview, editor swap, checkpoint restore and seamless
handoff do not qualify. LAUNCH means opening a new game session, including the
first title-to-play admission, not restarting the operating-system executable.

An atomic group can raise its member edit scopes, but cannot lower them. Local
prerequisite/conflict keys refer to definitions from the same owner. Cross-owner
dependency authoring is outside this prototype. Capabilities constrain scope and
factory policy kind: the complete candidate graph and all prepared results must
validate before one revision publishes. Exceptions cross ModFaultBoundary; owner
quarantine survives rewind and cannot be undone by a historical snapshot.

Valid independent-scope regression: ENABLE LIVE, DISABLE LOAD, one option LAUNCH.
Request that option, disable/re-enable and Resume: the LAUNCH choice remains
pending. A new session admits it. This is tested as synthetic data. The expanded
examples use LIVE for scalar,
presentation and new stage-entry decisions, and LOAD for placement/inventory
removals that must not invalidate an existing world.

Invalid examples (constructor/catalog/preparation rejects them):

```java
// An unaligned maximum cannot be selected by the shared slider.
new MutatorOption.IntegerSlider("p", "Percent", "", LIVE, 25, 25, 200, 30, "%");
// Group scope cannot lower an option declared LOAD.
new MutatorDefinition.AtomicGroup("live", LIVE, Set.of("load-option", "live-option"));
// A factory declaring gravity cannot return a Stealth policy.
options -> List.of(new MutatorPolicy.PlayerStealth(true, true,
    MutatorPolicy.Target.LEADER, false));
```

The group is rejected when its owning definition is validated; the last factory
is rejected within its owner's fault boundary. Invalid new graphs leave the old
revision intact. Menu restart preview never invokes creators; a rejected automatic
LOAD retains prior settings and its pending draft. Actual preparation happens only
at admission, including before dependent full assembly.

## Connect native owners

Gravity lives in PlayableSpriteMovement's ordinary dry-air integration. The native
old velocity, position integration, truncation/overflow and jump/death/scripted
branches remain owners. PhysicsProfile has no gravity field and was not extended.
A session-injected PlayableMutatorPolicySource applies to existing/new/recreated
sprites and replays effective configuration events before the next native tick.

Stealth annotates immutable presentation with body/appendage/attached-effect
subjects. Native producers still prepare pieces, art and SAT/mask admission.
Filtering occurs only at emission; `setHidden` is never used. Independent body
and appendage flags remain separate. Shields, attached spindash dust and
invincibility stars are selectable; deposited skid puffs are world presentation.
The roster injection and structural source binding are outside sprite snapshot
values; admitted/effective state is registered before sprite recreation.

The remaining policies use their native owners: Ringfall latches a bounded scatter
plan before slot allocation (`Ringfall(percent, hardCap, true)` lifts the native
32-ring ceiling; the original two-argument constructor keeps it, and extra rings
are slotless Obj37 continuations rather than claimed SST slots); the monitor/ring/checkpoint filters decide admission
without reindexing native placements; stage-entry permits retain an already
captured transition; Game Speed schedules complete presentation-loop ticks; and
Violent Explosions amplifies only the resolved native badnik rebound;
The policy below remains Mutator Lab's declarative client of the shared world-owned
homing capability. Character mods use `com.openggf.sprites.playable.HomingAttack`
(`start`, `startIfTarget`, `divebomb`, `requestReticle`) instead of enabling a mutator or importing
`game.mutators` runtime classes; see [character abilities](../characters.md#ability-and-super-form-rules).

`HomingAttack(mode, characters)` steers the admitted leader's native roll at a live
target, leaving contact, breakage and defeat to the native owners. Big Head
composes reviewed anatomical masks after native SAT admission, with native
fallbacks for ball, fully obscured, donor/custom and unreviewed poses. Do not scale the
entire player quad or use `setHidden` to fake an appearance-only effect.
`BigHead(percent, Set<HeadTarget>, true)` independently selects `PLAYER`,
`SIDEKICKS`, `BADNIKS` and `BOSSES`. The original `Target` constructors remain
available: `LEADER` maps to Player, `ALL_TEAM` maps to Player + Sidekicks.
Player/sidekick scaling uses each character's live native ring count; enemy
scaling uses the main player's count. Native objects declare `ObjectHeadRole`,
and their render callbacks consume a world-owned scale source. Renderer names
never infer allegiance, so shared art and projectiles remain independent.
Ring-scaled heads are
normal size at zero rings, `percent` at 100 rings and above. The host reads the
count at presentation, so pickup, hurt, reloads and rewind need no copied state.
A saved entry that predates a newly added option takes its declared default, so
an added checkbox should default to the old behaviour.

Game Speed covers interactive native level, special and bonus play. Stage setup,
results and exits remain under their native presentation owners. A provider being
installed is not proof that it is active or interactive. Creator-owned stage
callbacks keep canonical scheduling; the internal native pacing SPI is not a
creator opt-in. Live rewind records the admitted logical player sample and the
post-tick pacing state separately from physical BK2 input, so a short press and
fractional remainder survive older-keyframe replay without trace-state authority.

Players can enable **Settings → Display → Interpolation** to smooth fractional
Game Speed in ordinary levels, including at 60 Hz and under vsync. The display
can trail by one native tick (about 67 ms at 25% in NTSC). Positions can blend
while animation mappings, palettes, tiles, HUD, and object spawns still change
on ticks. Special and bonus stages keep their existing presentation.

To film the same smoothing at 60 fps, use `GameplayCaptureTool` with
`--mod /absolute/path/example-mutators.jar --mutator game-speed:percent=25
--interactive-pacing --interpolation --fps 60`. Set `percent=50` for half speed.
See the [complete capture command](../../../tools/media/README.md#game-speed-smoothing-captures).

Saved requested preferences are bounded, schema-versioned, profile-namespaced
JSON. The host selects the root; creators cannot supply paths. Secure directory
streams, directory/file identity checks and atomic replacement protect byte
publication. Empty host directory provisioning is path-based and is not claimed
to resist a concurrent ancestor substitution; the store subsequently rejects
unsafe identity/path changes and never publishes preference bytes through them.
A checkbox can carry a bounded `group` label and a declarative `LegacyChoice`
conversion. The host consumes the retired token, preserves explicit new values,
and rejects unknown tokens; creator callbacks never run during migration.
Other incompatible schema changes retain the visible default/error outcome.
Before Start or Resume publishes any settings, the host must successfully save
the requested draft. Restart and Return also wait for successful persistence
before queueing a command. A failure keeps the previous admitted/effective
revision and the visible draft/error; retry the same action after repairing the
settings path. Closing the Engine window remains available if the path stays
unavailable.

### Starting values and ring hunger

`StartingStatePolicy.Rings(rings, delaySeconds)`, `Time(seconds)`, `Score(score)`
and `Lives(lives)` and `RingHungerPolicy(graceSeconds, ringsLost, periodSeconds,
threshold, starveSeconds)` are bounded requests; the host's world-owned
`StartingStateRuntime` and `RingHungerRuntime` act before each active native tick
and write only through the native counter owners. A full assembly names the start
it begins (fresh act, restart or death reload); a native level-state replacement
without an assembly, such as the Sonic 3 & Knuckles results screen's next act, is a
fresh act. Stage returns, checkpoint restores and seamless handoffs grant nothing.
`STARTING_SCORE` and `STARTING_LIVES` have a LAUNCH minimum scope: a definition that
declares them must enable, disable and edit at LAUNCH, because a session value can
only be seeded when a session begins. Ring grants mark the 100/200 extra-life
thresholds they reach as paid, so a seeded count never awards a life. Hunger clocks
hold whenever the native level timer is stopped, during object control and boss
fights, sharing `MotionMutatorRuntime`'s boss-fight/end-of-level pause gate (Sonic 2's
boss id stays set after the boss until the act ends, so its clocks stay held); their state is captured with the world's mutator rewind adapter. When
several owners contribute the same starting value or hunger policy, the first in
catalogue order applies.

The HUD draws the hunger dial beside the RINGS counter from two indexed sets cached
at HUD art load: the RINGS label's ink on the text line, and the warning line's
reddest entry. Each ring is a light band (the digit fill, or the warning line's
lightest entry) inside the line's darkest entry, so the empty draining dial stays
legible on any background. Only the palette indices
come from ROM art and palettes; the dial geometry is host-drawn presentation.

### Long sliders

The common screen accelerates a held Left/Right on sliders with at least 200
positions: after about half a second of repeating it moves ten steps per repeat,
then 100 and 1000 steps on sliders long enough to keep 20 positions per step.
Values stay on the minimum-plus-step lattice and clamp to the last value; single
presses move one step. A 570-value slider therefore needs no coarser step.

### Capture requests

`GameplayCaptureTool` and `MutatorGameplayCaptureTool` accept a repeatable
`--mutator <id>[:<option>=<value>,...]` with `--mod`. `<id>` is a local id, or
`owner/local` when two owners share one; slider values are integers, checkboxes
`true`/`false`, choices their tokens. The engine-internal `MutatorLaunchRequests`
service lays them over the saved preferences when the capture's world opens; the
LAUNCH boundary admits them and nothing is saved. Invalid requests fail the
launch, and `verifyRequestedMutators` fails the capture if any request was not
admitted.

## Observe ordinary play and issue temporary effects

[Sonic3K Chaos Mode](../../../examples/sonic3k-chaos-mode/README.md) uses
`GameplayObserver` alongside the stock game loop. Register its mutable scheduler
with `GameServiceBundle.builder().gameplayObserver(localKey, observer)`; the same
instance must implement `RewindSnapshottable`. The host aggregates verified
observers from successive patches instead of replacing earlier observers.
Observers can register without mutator definitions or a supported mutator profile.
They still receive presentation, tick and boundary callbacks, participate in rewind,
and receive one cleanup attempt when their world retires. Observer-only worlds do
not create mutator preference files. Retirement releases the published world even
when an observer's cleanup throws.
`GameplayObservation` copies player, input, clock and phase values. It exposes no
mutable gameplay managers, and observing a native tick does not replace it.

Observation callbacks receive an owner-scoped `TemporaryMutators` port. Register
dormant LIVE definitions first, then call `activate(localId, options, duration)`.
The complete typed policy bundle must match that definition's fixed capabilities.
`replace(id, options)` keeps the activation identity and expiry; `cancel(id)`
removes only that owner's contribution. Callback ports cannot be retained for
later threads, frames or drawing. Inspect rejection reasons and `available()`;
registered capabilities alone do not establish a qualified native target.

Positive durations are 1–3600 active presentations. Duration zero is reserved for
native one-shots, which remain pending until native acknowledgement, including
presentations with no native tick. The host rejects timed/one-shot mismatches and
mixed bundles. An instantaneous activation contains one native action; a single
acknowledgement cannot safely settle independent actions from different consumers.
Temporary effects do not enable a persistent preference or append
to the user's configuration journal. Rewind restores accepted policies, option
replacements and native outcomes without rerunning creator factories.

`outcomes()` returns up to 32 captured owner-scoped terminal `Complete:`/`Failed:`
reports, including after a native acknowledgement or final-tick expiry. Receipts
retain no effect, family slot or retry authority. Record observed result identities
in captured state so repeated reads cannot renew a reward or respite.

Check the observation phase before advancing a scheduler. Ordinary active clocks
freeze for real pause, focus holds, setup, stages, transitions and rewind. A modal
`GameplayHoldPolicy` can keep native gameplay frozen while its own held-presentation
deadline advances, up to 1200 presentations. Its paired overlay stays part of the
same activation. A real pause freezes this deadline too. Ordinary leave, faults,
death and world retirement revoke owned state and resources.

`nativeArt()` exposes the existing bounded read-only `SceneRomArt` port for the
world's ROM. Cache decoded imagery during callbacks, then draw it through the
pixel canvas. Missing art is an availability result, never authority to substitute
runtime assets. `drawOverlay` reads captured state and does not select effects,
advance clocks, allocate native objects or play cues.

An optional modal reward uses a declared
`RingEconomyPolicy(COMPLETION_REWARD, amount)` with an amount of 1–10.
`complete(id, won)` atomically closes the caller's active modal lease and queues
that bounded native grant only on success. Native service acknowledges the
completion once; duplicate, foreign or inactive completion requests are rejected.
No Rings retains authority. Pong declares this extra capability separately from
the other four sidegames, rather than changing a definition's capabilities at run
time. This port is not a general inventory setter.

The S3K host also consumes typed motion/input, signed gravity, spring/fluid,
encounter/enemy/projectile, object-field, transport/relocation, challenge,
presentation and audio policies. Consumers retain native collision, control,
warning, route and art qualifications. Upward and horizontal weak springs retain
native launch minima until a host route explicitly qualifies a weaker launch.
Gravity contributions compose with native gravity pads; expiry never restores an
old native flag. Visual policies transform already admitted sprite/HUD/world
presentation, without changing collision or taking over native PLC ownership.

Native power-up grants are consumed actions. A granted shield, ring award or bounded
shoes/invincibility timer follows its normal native owner after cancellation; the
host does not restore prior inventory or shorten a longer existing timer. These
timers use native ticks, while the scheduler's lease uses active presentations.

## Human and agent walkthrough

1. Read the example README, one class per effect, `NativeLabProfile.java`,
   `MutatorsMod.java` and the format-1 manifest. Verify Java 25 and the original
   ROMs for the games you will launch. Keep commercial bytes outside Git.
2. Run `python3 examples/example-mutators/build.py` from this checkout. It queues
   the actual Maven build and `ggfmod package`; inspect the result and jar contents.
3. Run the builder with `--run` for an unsandboxed local author session, or open
   **Mods** on the game shelf, import the packaged JAR (or place it in `mods/`
   on desktop), grant the target cartridge, choose **Play** or **Try once**, and
   choose **Start game**. Launching a mod session requires a matching
   [isolation runtime](../../../tools/mod-isolation/README.md), with no
   in-process fallback. Select a native game with Sonic as leader. Open How to
   play, configure Gravity at 50%, enable it, then start that game's opening act.
4. Jump/run through real terrain; Pause, hold Up, enable Stealth, and Resume. Collision,
   rings, targeting and sound remain. Pause, hold Up, turn effects off, Resume; restart
   clears the checkpoint and uses a full assembly. Return to the hub and relaunch.
5. Verify schema/invalid graphs and mixed scopes with `TestMutatorSessionState`,
   `TestMutatorPreferenceStore`, `TestMutatorRegistration`; verify native hooks
   with `TestPlayableMutatorGravity` and `TestPlayableMutatorPresentation`.
   `TestMutatorOverlayRouting` and `TestMutatorWorldIntegration` exercise the host
   pause/fade/session/fault seams. Queue every Maven invocation.
6. Run combined change-based validation against the pinned pre-task destination,
   relevant trace fixtures and S3K guard obligations. This touches shared physics,
   session and API contracts; a tiny-mod exemption does not apply. Inspect skips
   and consumed diagnostic summaries. Observe GPU output and actual PCM separately
   before claiming audiovisual qualification.

The example's checked-in `capture.script` is compiled by InputLogAuthorTool and
round-tripped through Bk2MovieLoader. GameplayCaptureTool accepts `--title-screen`
to initialize the production title before first level assembly, and `--audio` to
capture the same final SMPS presentation packets as the speaker path. Use one
capture per JVM, a fresh empty player-settings root for scripted default toggles,
and an outside-repository task directory:

```bash
OPENGGF_MUTATORS_ROOT="$(pwd)"
java --enable-native-access=ALL-UNNAMED -cp "$OPENGGF_MUTATORS_ROOT/target/classes:$(cat target/mutators-classpath.txt)" \
  com.openggf.tools.InputLogAuthorTool --script examples/example-mutators/capture.script \
  --out /absolute/task/captures/lab.txt --game s2
mkdir -p /absolute/task/captures/config
java --enable-native-access=ALL-UNNAMED -Duser.dir=/absolute/task/captures/config \
  -Dopenggf.saveRoot=/absolute/task/captures/player-settings \
  -cp "$OPENGGF_MUTATORS_ROOT/target/classes:$(cat target/mutators-classpath.txt)" \
  com.openggf.tools.GameplayCaptureTool --game s2 --rom /absolute/user/s2-rev01.gen \
  --zone ehz --act 1 --mod "$OPENGGF_MUTATORS_ROOT/target/example-mutators/example-mutators.jar" \
  --title-screen --title-card --audio --input /absolute/task/captures/lab.txt \
  --out-dir /absolute/task/captures/lab
```

Inspect synchronized `state.csv` (including pause and effective revision) before
selecting PNGs. `audio.wav` contains actual clocked final stereo PCM; the tool's
video remains silent unless muxed with that WAV. Audio requires every frame,
capture-from zero and matching 60-Hz presentation. Title-first captures reject
positioned/donor/clock seeds and use the first act. The capture host does not
install the interactive engine's hub callback; verify exit/relaunch with the JVM
engine separately instead of calling a black final frame a hub. This canonical-tick
capture does not demonstrate Game Speed: record the real `Engine.loop` presentation
path for slow/fast play and compare its native tick/input behavior separately. See the dated implementation
plan/design evidence for the completed commands, observed output and limitations.

For native hub/relaunch and host input evidence, use the maintained
[owned Engine desktop capture](../../../tools/media/README.md) with
`examples/example-mutators/window-walkthrough.jsonl`. It records exact
process/window ownership and cleanup, plus a scoped Pulse monitor WAV. Verify
the screenshots and action timings; its frameless/vblank/preload options are
explicit host workarounds, not default window-manager or physical-speaker proof. The S1/S3K
variants are `window-walkthrough-s1.jsonl` and `window-walkthrough-s3k.jsonl`;
all supply real key edges, enter the shared catalogue from the hub and demonstrate
slow/fast native presentation. Recipe labels are intended actions, not observed
acceptance; inspect actual pages, state and PCM before reporting a successful run.

The common title owns Escape through `TitleScreenProvider.ownsEscapeInput()`;
the stock default remains false. Back leaves an option/help page, and Back from
the title saves the requested draft before queuing Return to hub through the
same `LevelInputOverlay` host command owner. Failed persistence keeps the title
and visible error. Accepted title exits hold input throughout the exit fade.
Null overlay commands are treated as `NONE`, never as a restart request.

The native Lab builds its common title/settings screen with
`MutatorConfigurationScreen.forCurrentWorld(title, inheritedTitle, navigateId,
confirmId, startId, errorId)`. The host pins the prepared world and copies the four
native ROM sound IDs; the example receives no global session or audio manager.
Game-specific support reads configuration from the `PatchContext` passed to its
`apply` method. Development capture applies only the concrete game's eligible
decorators, including the requested team's activation predicate.

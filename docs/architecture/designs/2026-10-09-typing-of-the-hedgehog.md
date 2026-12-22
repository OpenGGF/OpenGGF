# Typing of the Hedgehog (2026-10-09)

A Typing of the Dead homage as an OpenGGF example mod. Sonic runs the real stock acts of every
supplied ROM on rails with a keyboard strapped to his back; badniks carry words, and typing a
word spin-attacks its badnik. Source project: `examples/typing-of-the-hedgehog/`.

Base: `8668a9012` (`develop`). Branch: `feature/ai-typing-of-the-hedgehog` in
`.worktrees/ai-typing-of-the-hedgehog`.

## Brief and decisions

User brief (2026-10-09): a new mod with the polish and very high production values of the other
examples, inspired by The Typing of the Dead; type words to defeat badniks. Kickoff answers:

| Question | Decision |
|---|---|
| Core loop | Rails and stands: Sonic auto-runs real stock acts; camera-locked encounter stands plus run-and-type segments between them. |
| ROM scope | Any owned subset of S1, S2 and S3K; each supplied ROM adds its zones, badniks and bosses. |
| Scale | Full game: story across all owned zones (one act each), Arcade, Typing School, Endless, every zone boss as a typing set piece. |
| Voice | Offline-generated voice lines shipped in the jar (user's OpenRouter credit authorised); no runtime network. |
| Delivery | One PR against `develop`; lead plus a few subagents (the Slay the Robotnik arrangement). |

User review of the first captures (2026-10-10), and what it changed:

- **Keyboard.** The backpack picture did not read as a keyboard. Sonic now wears a QWERTY board
  about his height, sideways along his back (`art/KeyboardPack`, shared by the hub and the
  course), and its keys light gold for a right key and red for a wrong one as the player types.
- **Attacks.** Typed words no longer fire ring sparks at badniks. A completed word sends Sonic on
  a homing attack (`play/Homing`): he curls up, dashes to the badnik, monitor or boss, the kill
  lands on contact, and he bounces back over an arc to his stand spot before the next strike.
  The badnik is doomed (stopped, harmless) the moment its word completes.
- **Projectile plates.** Run tags labelled badnik projectiles (the badniks packages also hold
  missiles, shrapnel and child parts); only classes named `*BadnikInstance` carry words now.
- **Start.** Acts open with "3, 2, 1, START!".
- **Route.** The recorded runs wander, backtrack and smash badniks before the first stand. The
  wanted shape: a spindash countdown start, release on START while holding right, a plateau and
  the first fight at once, the level's loaded badniks joining the attackers, a short celebration,
  spindash bursts between fights, no backtracking, four or five fights an act besides the boss,
  and ideally branching paths. Rail authoring is being redesigned for this (consulting
  GPT-6.1-Sol on forward-only authoring, stock badniks in the pool, the countdown and branches).

## Reference rules

From The Typing of the Dead (TotD, 1999/2000) and Overkill (2013), as documented by
[Wikipedia](https://en.wikipedia.org/wiki/The_Typing_of_the_Dead) and
[MobyGames](https://www.mobygames.com/game/77990): each enemy carries a prompt box (a letter,
word, phrase or sentence, growing harder through the game); bosses replace the prompt with an
altered test (a long phrase typed without error, or a question answered correctly); challenge
areas demand a number of kills within a time limit; rescues change the route; Drill mode trains
speed, accuracy, reflex and special keys with A–E grades and a Final Exam unlocked at C or
better; Boss mode replays bosses with a star level that rises each win; end-of-game assessment
reports speed, accuracy, reflexes, judgment and special keys with WPM and rank; Overkill's
error-free combos fill a multiplier and dictionaries can be mixed and user-supplied. Agents carry
the keyboards on Dreamcast backpacks. None of these establish numeric constants; ours are
explicit design choices.

## Game rules

### Typing

- Every target shows a word plate. Typing a character that begins a visible unlocked prompt
  locks the most urgent such target (least time to impact). Later characters must continue the
  locked prompt; a wrong character is an **error**: it does not advance, breaks the chain and
  is counted against accuracy. Backspace releases the lock (also breaks the chain).
- Matching is case-insensitive unless the Capitals option is on; spaces in phrases are typed;
  punctuation is typed only with the Punctuation option. Text comes from the operating system's
  character stream, so any keyboard layout types what it shows.
- Each correct key throws a ring spark from Sonic to the target and lights that letter; the last
  letter makes the kill: Sonic's spin flash, ROM explosion, freed animal and ROM score sprite.

### Health, lives and rings

- **Rings are health.** A hit with rings spills up to 20 of them as ROM bouncing rings, each
  carrying one letter for the spill lifetime; typing a letter collects the nearest ring with it.
  A hit with no rings costs a life and restarts the current stand.
- Rings collected by Sonic's run add to health. Lives start at 3; a game over offers a continue
  (score reset) or the results screen.
- Native physics are never changed by the typing layer: hits, spills and health are drawn and
  scored by the mod.

### Enemies

Zone badniks (drawn with the zone's own ROM art) map onto archetypes:

| Archetype | Behaviour → typing | Examples |
|---|---|---|
| Rusher | Short word, ground approach | Motobug, Crabmeat (body), Rhinobot, Grounder |
| Diver | Medium word, swoops to Sonic | Buzz Bomber, Batbrain, Buzzer, Flybot767 |
| Shooter | Body word; its shots carry one letter each (type to deflect) | Crabmeat, Coconuts, Aquis, Monkey Dude |
| Segmented | One word per segment, head last | Caterkiller, Caterkiller Jr, Rexon |
| Orbiter | Four single letters on the orbiting balls, then the body | Orbinaut, Asteron-style |
| Surfacer | Word only visible at the top of the jump or while surfaced | Chopper, Masher, Jawz, Chopchop |
| Armoured | Shell word then core word | Spiny, Bubbles, Penguinator |
| Elite | A long phrase; enters with a ROM warning cue | scaled zone badnik |
| Decoy | Red "Eggman" monitor or bomb: typing it hurts | stand trap |
| Rescue | Fleeing animal carrying a word: bonus | ROM animals |

Power monitors (ROM monitor art) carry power words: **Shield** absorbs a hit, **Speed Shoes**
slow time for 10 seconds, **Invincibility** pre-types half of every prompt for 10 seconds,
**Super Ring** adds 10 rings, **1-Up** adds a life. Seven emeralds (one per boss in story)
unlock **Super Sonic** in Arcade: first letters type themselves.

### Scoring and grades

- Kill score = word-tier points × chain multiplier. Tiers by length and keyboard difficulty
  (E 10, D 20, C 30, B 50, A 80, phrase 150). The chain counts error-free kills and steps the
  ROM's own score sprites (100, 200, 500, 1000); the multiplier is 1 + chain/8, capped at 4.
- The act tally is the stock act-clear card reworded: SONIC TYPED THROUGH, **SPEED BONUS**
  (WPM), **ACCURACY BONUS**, **RING BONUS**, **RESCUE BONUS**, PERFECT (no hits), then a grade
  S/A/B/C/D/E.
- WPM = (correct characters / 5) / active minutes, where active time counts only rows with a
  live target.

### Bosses

Mod-owned typing bosses drawn with the zone's ROM boss art and choreographed after the stock
fight. Archetypes, reused across zones:

- **Weak point**: a phrase opens on the boss's vulnerable pose and closes on a timer (GHZ Egg
  Wrecker, EHZ drill car, AIZ flame craft).
- **Talk back**: Robotnik's voiced taunt appears in full; typing it back stuns him for a hit.
- **Quiz**: Robotnik asks Sonic trivia with three answer plates; type the right one (one per
  game, the TotD final-boss homage).
- **Mirror duel**: Silver/Mecha Sonic types the same phrase at a fixed WPM; finish first.
- **Finale**: multi-phase per game (S1 Final Zone, S2 Death Egg Robot, S3K Doomsday) ending in
  a letter rain.

Each boss takes the stock hit count (8 unless the stock boss differs).

## Modes

- **Story**: one chapter per supplied game, one act per zone (the act holding the zone boss),
  played in order with a chapter map spanning every owned ROM. Each act has 4–8 stands, run
  segments and its boss: about 6–8 minutes.
- **Arcade**: any cleared act, local top-10 per act and difficulty.
- **Boss Rush**: cleared bosses back to back; each win raises that boss's star level.
- **Tails' Typing School**: home row, top row, bottom row, numbers, capitals and punctuation
  lessons; Ring Rush (60-second speed), Sudden Death (accuracy), Reflex (single letters),
  Long Words, Phrases and Boss Training drills graded A–E; a Final Exam at C or better
  everywhere; a per-key speed/accuracy heatmap on a Sonic-styled keyboard; an adaptive Weak Keys
  drill.
- **Endless**: one stand in any cleared zone with escalating waves.
- **Options**: difficulty (Easy/Normal/Hard/Expert: enemy speed and word tiers), dictionaries
  (Standard, Sonic Lore, Tricky, and a user word list in the mod's save folder) mixable as in
  Overkill, Capitals and Punctuation toggles, No-Fail and Slow-Motion assists, large plates,
  voice/music/effects volumes.

## Presentation

- Original pixel art (shipped): the title logo, Sonic's keyboard backpack (the Dreamcast nod),
  word plates and their font, lock-on reticle, chapter map frame, Typing School keyboard. Every
  zone, character, badnik, boss, monitor, animal, explosion, score sprite, ring, music track and
  sound effect comes from the user's ROMs at runtime.
- Voice cast generated offline: a B-movie announcer, Robotnik (taunts, quiz host) and Tails
  (instructor). Lines are original performances; no game voice cloning.
- Menus accept typed words (type STORY to choose Story) as well as arrows and Enter.

### Voice bank (2026-10-09)

`examples/typing-of-the-hedgehog/voice-bank.json` drafts 128 literal lines: 53 announcer, 18
Robotnik plus 30 talk-back taunts (tagged with their exact `taunts.txt` text and tag, from the
`any`/`s1`/`s2`/`s3k` tables the boss picks from), and 27 Tails. `tools/audio/typing_hedgehog_voice.py`
generalises Eggman's Sky's generator (receipted, never auto-retried paid requests, key-usage
ceiling, blind word checks, whole-utterance edits, approved-recipe pins) to per-speaker voices
and presets and generates `typinghog.audio.VoiceLine`. OpenRouter lists 21 ElevenLabs premade
voices for `elevenlabs/eleven-v4`. Auditions (three voices per speaker, two lines each, clean and
through a light 8-bit/16 kHz arcade DAC and a 7-bit/8 kHz Mega Drive DAC) moved reported key
usage from $1.827 to $1.932. One take repeated its line at least four times while Whisper
reported a single utterance, so checks also bound clip length and refuse degenerate word
timestamps.

The user chose harry (announcer) and callum (Robotnik) with the Mega Drive DAC, then asked for
the effect to be applied programmatically. The jar ships only the clean render: 101 lines, 266 s,
3.0 MB of bit-exact Ogg Vorbis (q4). Each line declares `voice-<line>` and `voice-<line>-md` on
the same file, the latter with the engine's per-SFX `dac:` block (8 kHz, 7 bits, 3.4 kHz
low-pass, 10% recovery above 2.4 kHz). The generator's gate mirrors `ModSfxDac` on the decoded
shipped clip. The engine point-samples the low-passed input, so it is grittier than the
auditioned `megadrive_strong`, which resampled through a polyphase anti-alias filter. Clean
clips pass the blind check strictly. Retakes fixed a repeated "Ten chain", a stuttered
"Impossible", a double growl, a 15-second laugh and a gate mishearing of "Curses". Two gate
mishearings are accepted and recorded per line: "Ten chain" heard as "Can-chain" and "Boss
rush" as "Both rush" (both also shown on screen). US spellings and "Dr." became orthographic
aliases. Letters are joined before repeats collapse, so "outtyped" matches "out-typed".
`rank_e` has a reviewed 3-second length bound (one reading with a deadpan pause).
stb_vorbis decodes every clip at its granule length; FFmpeg did not (recorded hazard).
`TestTypingHedgehogVoiceAssets` checks every clip through `OggPcmDecoder` against its
provenance and `VoiceLine` lease.

Tails round 1 was rejected: jessica and laura sounded "more girly than young" and liam "closer
to a Sonic than a Tails". Round 2 directs a bright, eager nine-year-old boy. It auditions will,
charlie, chris, river, bella and the retagged liam through the engine DAC, plus pitch/formant
shifts: +3 semitones pitch with +1.5 formant, and +5 with +2.5. The shifts use an FFmpeg rate
change plus Rubber Band with formants preserved, applied to liam, will and river (+3 only).
Mature voices, the two cast voices and the adult women were excluded.

## Architecture

### Engine facts the design rests on

- A code mod has one `baseGame`; `any` may register only a startup scene
  (`ModContext.freeze`, `ModRegistrationPlan`). `ModRegistrationPlan.stockScenePlans()` already
  expands an `any` plan into per-game plans, and `ModBackedGamePatch` activates per game.
- A startup scene's only exits are the game title and the master title
  (`ModSceneLauncher`); it reopens only when a game launches.
- A mod `GameplayFrameController` (installed through a service bundle) chooses advance or hold
  per row, draws an overlay and owns state that course checkpoints deliberately omit;
  `CourseControl.capture/restore` snapshot every other rewind-registered subsystem.
  `ControlledFrameRuntime.step` runs the native step with a neutral pad.
- Typed text exists (`MenuInput.consumeText`) but reaches only menus holding an `InputHandler`;
  many default host keys are letters.
- Committed complete-run BK2s exist for all three games; open-loop replay desyncs after
  variable pauses, lag rows and configuration changes.

### Candidate Mod API additions

Each is generic and documented as a creator feature with its own test:

1. **Multi-game code mods**: `baseGame: any` code mods may register game patches, objects,
   service bundles and audio declarations; each patch names its game, and per-game plans keep
   only their game's patches.
2. **Scene ↔ gameplay**: a startup scene launches a stock act of the running game; gameplay
   returns to the startup scene; a scene may switch the running game (programmatic master-title
   selection) and reopens in the new game.
3. **Controlled input**: a frame controller supplies the row's pad input to the native step
   (default neutral).
4. **Text capture**: scenes and frame controllers receive the frame's typed characters, and while
   capturing, letter hotkeys and gameplay bindings are suppressed (pause and the master-title
   hold remain).

### Rails

Reviewed by a second-opinion consult (2026-10-09), which verified the mechanism against the code;
still subject to the feasibility kill tests below.

- **Programs.** Per act, an engine-frame pad-mask program in the jar. It is the same category of
  input as a BK2, never trace physics or aux data. Sources: the engine-authored cold routes
  under `src/test/resources/routes/s3k/` where they exist (no lag rows, cold act start), slices
  of the committed complete-run movies otherwise (lag rows identified offline from the
  fixture's lag columns). Stock badniks are removed from the spawn list before the first row
  (`LevelManager.resyncObjectSpawnListFromLevel`) and monitors are decided before validation,
  because both change slot order, RNG draw order and physics.
- **Validated length, not pass/fail.** Any prefix of a validated program is valid. The rail
  builder replays each program headless under the mod's exact configuration (400-pixel width,
  team, forced load-time simulation) and records the validated row count. The boss stand sits
  where validation ends when the stock arena is not reached. Each program stores the engine
  identity and ROM SHA-1 it was validated against; the completion test runs in the mod's own
  lane.
- **Stands.** Placed on program rows where Sonic is grounded with zero ground speed or flat
  ground, not riding an object, and presentation is ready. On entry the controller captures a
  course checkpoint and holds Sonic in place while the world keeps animating; on exit it
  restores the checkpoint behind a "GO!" flash and resumes the program, so a stand's
  player-dependent length never shifts the deterministic run. The partition includes V-int,
  RNG, oscillators, timers, camera and object/ring managers; audio stays outside by design.
  Auxiliary objects are in the partition (stand enemies roll back with it); score, effects and
  HUD state that must survive the restore live in the controller. A stand soak in the rail
  builder runs each stand neutral for the longest allowed stand and asserts no hurt, death or
  time-over. Rails end before an S3K act handover (a level change invalidates checkpoints). A
  native death is a logged rail fault, never a silent retry. Debug rewind is off.
- The typing layer never touches native player physics, RNG or native object slots.
- Bullet time advances the native world on only some rows.

**Kill-test results (rails lane, probe e87acba21, 2026-10-09; tables in the task directory).**
At 400 px no recording slice reaches a boss or act end (best variants drift after 234–2,558
rows; only the engine-authored S3K DDZ route completes). At 320 px with lag rows dropped, the
recordings replay exactly to the act end in S1 GHZ3, SYZ3, SLZ3, SBZ2 and FZ and S2 HTZ2, OOZ2
and ARZ2 (DEZ in sync to its last row; CPZ2 and MCZ2 reach the boss), but the recordings' own
hits cap validated length (S1 GHZ3 row 5044, SYZ3 1239, SLZ3 1141, SBZ2 2170), removing stock
badniks breaks the exact replays (GHZ3 drifts at row 373, MZ3 240, LZ3 123), S3K recordings drift
even at 320 from cold act-1 starts, and every cold act-2 slice drifts at row 0. Stand
capture/soak/restore passed in nine stands across all three games (Sonic solo and Sonic+Tails):
no adapter-layout rejection, no hurt in 600-row soaks, and Sonic's final state, rings, RNG and
counters equal an uninterrupted run. Caveat: in S1 and S2 CPZ2 a restore returns dynamic objects
in different object slots (and S1 palette colours differ, display only); Sonic was unaffected over
1,300–2,900 rows, but slot order sets execution and RNG order, so this is a latent engine restore
fidelity risk outside this task.

**Decisions.** View 320 px (`requireDisplayWidth(320)`). Stock badniks stay in the level (removal
breaks exact replays and S3K reuses badnik ids for bosses across zones); during runs they get
optional bonus plates instead, and the typed fights happen at stands. Teams: S1 Sonic alone, S2
and S3K Sonic and Tails (the recordings' team). Rails come from an offline repair tool that
replays a source program under the mod's exact semantics and repairs hurts and drift by local
input search against the recording's own 320 path, then picks soak-tested stand rows; a
regression test runs every shipped rail through the packaged course. A story stop uses act 1
when the boss act cannot be railed.

Kill tests, in order: (1) replay every source program headless at 400 wide with the chosen team
and record validated length (settles team and repair budget); (2) capture at the first stand,
play to the validated end, restore, and expect no layout-version rejection (including a
two-sprite Sonic and Tails roster); (3) typed text from a non-US layout reaches the controller.

**Restore slot-order caveat (kill test 2, rails lane, `TypingHedgehogRailProbe` at e87acba21).**
Nine stands (stock badniks removed, 600-row neutral soak, then restore and replay to the
validated end) kept P1 position, speeds, rings, `GameRng` seed and the level/V-int/timer
counters exactly equal to the uninterrupted run, with no layout-version rejection (43 in S1/S2,
52 in S3K, Sonic+Tails included). The whole course snapshot was identical for S3K DEZ1 and SOZ1
and S2 HTZ2. In S1 LZ3, S1 SBZ2 and S2 CPZ2, however, any restore (the no-soak control shows
the same) puts dynamic objects back in different SST slots: `object-manager.usedSlotsBits`
differs (CPZ2: slots 20-23 and 49-52 in the uninterrupted run, 0-3 and 31-34 after the restore),
along with the player's `interactSlotIndex` and `solid-execution` dynamic ids; S1 palette colours
also differ, depending on the soak. P1 was unaffected over 1,300-2,900 rows, but slot order is
execution and RNG-draw order, so a later object interaction can diverge after a stand. Engine
code is not changed in this lane. Mitigation: the rail builder accepts a stand only when Course's
whole stand chain (each stand captured, held for an 1800-row soak and restored) reproduces the
straight run's P1 state on every row, and the shipped-rail regression test drives the real
Course through every stand.

#### Rails v2: forward courses (2026-10-10)

The user's review of the first captures asked for a different route shape (see the Brief). GPT-6.1-Sol's
consultation (`sol-rails-design.md` in the task directory) proposed bounded engine-input search instead of
recording repair; the user's initial decisions were a stock Sonic 1 crouch/run launch (superseded by
the held-run polish below), while S2/S3K charge a native spindash under 3-2-1; the world stays animated during
fights (Sol's option (c)); one forward path per act first; misfit acts are dropped and named, never
relaxed per act.

- **Format 2** (`Rail.java`, engine-free, `RailChecks`): policy, combat mode, course kind (regular,
  boss-only), launch (native-spindash, native-run-roll or held-run with a burst), profile (width, S3K intros), ROM SHA-1, an
  authored countdown row, stand specs (before-row, quiet cleanup rows, the loaded-badnik manifest by class,
  slot and layout) and a stock endpoint; `validated` is the whole program. `waypoints` names rows that
  replay the act's recorded run (an authoring aid, validated like any other row).
- **Runtime** (`Course`): authored entry rows, a hold at the countdown row until presentation is ready
  (held rows change no native state and do not advance `V_int_run_count`), the native countdown under the
  3-2-1, then at each stand `CombatHandoff` takes the visible eligible pool (`Cast.convertible`), checks it
  against the manifest by class and layout, captures the checkpoint and converts it
  (`ObjectLifetimeOps.deleteNoRespawn`); the fight's world lives with Sonic held for 3600 native rows, then
  holds still while the fight goes on the combat clock; victory restores the checkpoint, puts the camera's
  frozen flag back to its captured value, reacquires the same bodies by identity and converts them again,
  so the boundary row plays exactly as authored. A native hit on the held Sonic mid-fight restores at once.
  A forward boss stand retires the stock boss family (`CombatHandoff.retireBoss`, arena machinery kept),
  lets two native rows unload it, then holds the world. Native faults, manifest or profile mismatches hand
  back to the hub as a RAIL FAULT. No run tags.
- **Builder** (`TypingHedgehogForwardRailBuilder`): beam search over input macros, every row checked for
  hurt, death, level change, native kills, camera/player backtracking (camera within 16 px of its high
  water, Sonic within 64 px, back within 30 rows) and stalls; fights at braked stops with flat floor
  samples (4 px over the strip), a grounded level 96 px strip walk, no collapsing ground, Sonic not behind
  high-priority foreground, an open view; each soaked 3600 held rows; four or five fights, the first within
  300 rows and 800 px of the release. The act's recorded run steers the beam as a comparison-only corridor
  and offers its own pad rows as waypoint macros; routes are replayed cold and under `V_int_run_count`
  start offsets `+1..+128`.
- **Gate** (`TestTypingHedgehogRails`): parses through `Rail.parse`; forward rails must qualify and pass
  four real-Course runs (typed at once, held 1800 rows, retried, hub-like clock phase 333), clean on every
  native row outside fights, with the boss rig's art registered at the endpoint. Native kills are seen as
  a badnik's slot turning into an explosion (the engine's `destroyBadnik` slot hand-off, the ROM's in-place
  ExplosionItem). Limit: a kill by an object that destroys a badnik without that hand-off would not show;
  the builder's search uses a score jump of 100 or more (Sonic or the CPU sidekick) instead.

**Authoring policy `forward-v2` (the user's rule for every act, 2026-10-10).** Sol's site bounds proved too
tight for most act openings (S3K HCZ1, MGZ1, MHZ1 and SOZ1 had no qualifying early stop at 4 px), so for every
act: floor range at most 8 px over a 128 px strip (40 px behind Sonic, 88 ahead), angle within 8, first
fight within 600 rows and 1600 px of the release; water and object support stay excluded and the soak
rejects a held Sonic who would drown. Loops are not backtracking (the user's complaint was a run that goes
forward and then back): while Sonic is grounded at wall or ceiling angles the backtracking bounds are not
measured, and he must regain his furthest x within 60 rows of leaving the loop; leftward travel on ordinary
floor stays forbidden. Rails name their policy and the gate applies it (EHZ2 was built under the stricter
`forward-v1`; its 400 px rebuild uses the uniform `forward-v2` rules). At sloped sites ground badniks follow the floor through a read-only probe in `Encounter`.

Probe findings that set these rules (`TypingHedgehogRailsV2Probe`, 5dc9c9cd6, S1 GHZ3, S2 EHZ2, S3K
SOZ1): host load-time simulation, cross-game features and live rewind leave the first 500 native rows
unchanged; S3K skipped intros change SOZ1 from row 0 (so the mod requires skipped intros, ec15b6093); the
production boot and hub start match the fixture natively but report presentation ready on row 20 (fixture
0, 52, 0); the act inherits the session's `V_int_run_count` (hub time) and EHZ2's old rail allocates
differently from row 523 under an odd phase, so rails are certified phase-robust rather than pinned; S1
charge pulses jump (DOWN only), S2/S3K pulses charge from the first and release at 0xB80; conversion
retires S1/S2 bodies and S3K Skorp's tail in one row but leaves S3K Sandworm's segments (Sandworm is not
convertible); converted S1 placements reload when the camera returns (forward courses never return); a
600-row live fight with homing writes, 20 search restores and the victory restore plus reconversion match
a zero-length fight over the next 300 rows in all three games.

Engine fixes found on the way: `ModDecoratedObjectRegistry` dropped the stock game's fixed SST occupants
under any object-registering mod (0247b568d), so the Course and builder worlds allocated differently from
row 1 in HCZ and MHZ.

**Acts (forward-v2 sweep, 2026-10-10; shipped courses refreshed at 400 px below; each attempt bounded).**

| Act | Result | Notes |
|---|---|---|
| S2 EHZ2 | qualified at 400 px (forward-v2) | 2292 rows, five fights; 492k search rows, 14 s; no recorded-input macros; five empty native pools (the zone's authored waves still fight); prior 320 px rail: 3549 rows, five fights, one loaded Buzzer |
| S1 GHZ3 | qualified at 400 px (forward-v2) | 2947 rows, four fights (one loaded Buzz Bomber and four Newtrons); held-run $600 release, recorded-input macro suggestions and the existing authored targets; 1.56M search rows, 54 s; prior 320 px rail: 3302 rows, five fights |
| S1 FZ, S2 DEZ | qualified at 400 px, boss-only | 408 and 341 rows (formerly 424 and 335); FZ uses held-run $600; DEZ uses native spindash; both have zero regular fights |
| S3K SOZ1 | dropped: no early site | dunes; under forward-v1, 1797 of 1844 early stops failed geometry; a wall of about 80 px at x 692 |
| S3K HCZ1 | dropped: no early site | every early stop in water (1159) or on an object (745) |
| S3K MHZ1 | dropped: no early site | flattest early stop 10 px over the strip; stall at x 905 |
| S1 MZ3, S3K SOZ2, LRZ1 | dropped: no early site | flattest early stops 10, 12 and 7 px with 3 samples missing |
| S3K MGZ1 | dropped: route goes back | one fight, then a 112 px wall at x 2165; the recording turns back left to a shaft at x 1700 |
| S2 SCZ, WFZ | dropped: no standing start | Sonic starts on the Tornado; never still on the ground |
| S1 SYZ3, LZ3, SLZ3, SBZ2; S2 ARZ2, HTZ2, MCZ2, OOZ2, MTZ3; S3K CNZ1, FBZ1, DEZ1 | dropped at a frontier | one or two fights, then every lineage dies at a wall, steep ramp or loop exit (furthest x 1141 to 7468); HTZ2, MCZ2, CNZ1, DEZ1 and SOZ2 hit the 10-minute cap; candidates for waypoints where a recording shows a forward route |

Forward courses only (the user's decision, 2026-10-10): the dropped acts ship no rail, their story stops
show as under construction (the S3K chapter has none railed yet), and the recording-derived format 1, the
world-held countdown, run tags and the legacy stand path were removed from the mod.

#### Rails v2 polish: widescreen and pace (2026-10-10)

Implementation `f258d5075`, on the rails lane after fast-forwarding the lead to `67d14a5ef`.
The user's next capture review asked for 400 px widescreen, continuous progress between fight
sites, and a Sonic 1 running-in-place countdown instead of crouching. All four courses remain
shipped. `TypingHedgehogMod` requires `WIDE_16_9`; every rail names `profile width=400`.
The gate checks that the profile matches the mod's declared aspect and actual course viewport;
art tables use and assert that profile width both at the act start and during endpoint replay.
Course and hub harnesses now use 400 px for the shipped behavior.

Sonic 1 now names `launch held-run` and `burst 0x600`. `Launch.holdRun` uses object control,
zero horizontal/vertical velocity, and ground speed $600 to drive the stock fast running
animation without moving. Each countdown beat plays the ROM roll effect through `Sounds.REV`
and the existing course sound path. Sources: `_incObj/01 Sonic.asm` defines `son_maxspeed=$600`
and `Sonic_Animate` selects `SonAni_Run` at $600; `_anim/Sonic.asm` uses frames $1E..$21;
`_Constants.asm` defines `sfx_Roll` from `ptr_sndBE` ($BE), played by `Sonic_Roll`'s `.roll`.
On START, `Launch.release` drops object control and sets horizontal and ground speed to the
header burst before the RIGHT row. The builder and art endpoint replay invoke those same
production methods. Both S1 routes qualify at $600; no lower burst was needed.
Only `Course.forwardCountdown` changed; ENTRY, RUN, stand and BOSS behavior remain as before.

`ForwardRails.Pace` measures native RUN rows. Stationary means less than 8 px displacement in
both axes over the preceding eight rows (rocking 640↔641 counts; a moving lift does not).
Slow roll means grounded rolling below $300 ground speed. Both measurements count braking
and settling; only countdown, a stand's declared cleanup rows and actual native spindash
charge are excluded. The inherited attempt excluded every DOWN row and the final 60 rows
before each stop; that masked precisely the slow rolling and long approaches being polished
and was replaced before the baseline below. Limits are 30 stationary and 45 slow-roll rows:
these allow short acceleration/braking/settling (the native stop macro asks for 12 still rows)
while rejecting the observed 150-row rocking ball and the longer measured stalls. Both maxima
penalize the beam score by 20 points per row, and exceeding either rejects a search child or
any of the gate's four modes. Metric controls cover the rocking ball, motion on a lift, the
$300 boundary, exclusions and independent copied search histories.

| Rail | Rows, before → after | Fights, before → after | Longest stationary, before → after | Longest slow roll, before → after |
|---|---|---|---|---|
| S1 GHZ3 | 3302 → 2947 | 5 → 4 | 273 → 24 | 32 → 0 |
| S1 FZ | 424 → 408 | 0 → 0 | 14 → 9 | 0 → 0 |
| S2 EHZ2 | 3549 → 2292 | 5 → 5 | 308 → 14 | 189 → 0 |
| S2 DEZ | 335 → 341 | 0 → 0 | 10 → 10 | 0 → 0 |

Before: `67d14a5ef` plus the unfinished lane metric, tightened as described above, at each
original 320 px profile. After: the implementation tree committed as `f258d5075`, at 400 px.
These are QUICK-mode gate measurements, not RLE neutral-input lengths: a neutral row can
still carry Sonic quickly or move him on a spring/platform. The same limits pass in HOLD,
RETRY and clock-phase 333 modes. Both boss-only courses intentionally have no regular fights.

Tried and rejected in that worktree before `f258d5075`:

- Keeping the inherited DOWN/last-60-rows exclusions would hide slow rolls and approaches;
  the tightened original rail reports above demonstrate both checks fail the old regular routes.
- EHZ2 with the default recorded-input macros found 2504 rows and five fights, with maxima
  18 stationary / 11 slow roll, but cold replay differed in occupied native slots at fight
  row 1849 (for example search slots 31/32 held ids 75/6; cold replay held 8/8). It was not
  written or shipped. The slot comparison stayed intact; this lane did not repair an unrelated
  snapshot/slot owner. This is evidence of a rejected candidate, not a diagnosis of its cause.
- Trying to continue the same Search immediately after its cold validation was also discarded:
  validation opens a new World/global session, so the old search cannot simply resume afterwards
  (its old level service was null). The existing one-search-then-replay lifecycle remains.
- EHZ2 at 400 px under `forward-v1` found no early site: all 124 attempted sites failed
  geometry/support/slope/strip checks; no soak or fight was accepted, and the bounded search
  stopped at x 1096 after 1.04M rows / 41 s. The shipped replacement uses the uniform
  `forward-v2` policy, not an EHZ-specific exemption, with `typinghog.forward.recorded=false`.
- An initial new START assertion inspected speed after native physics and wrongly expected
  exact $600 on GHZ3's start terrain. The corrected separate test invokes the actual Course's
  release boundary before physics and requires $600; the ordinary gate requires release and
  immediate forward movement after physics. It still requires all four fast running frames
  and no displacement throughout the countdown.

Reproduction: set `OPENGGF_ROM_ROOT` to the absolute directory containing the original
`s1.gen`, `s2.gen` and `s3k.gen` files, to avoid silent ROM skips. The actual runs used those
verified files in the main checkout; no ROMs were copied or linked into this worktree.

```bash
: "${OPENGGF_ROM_ROOT:?Set the absolute directory containing the three ROMs}"
# GHZ3/FZ/DEZ: default recorded suggestions; GHZ3's established authored targets.
python3 tools/testing/maven_queue.py -Dmse=off -Dmaven.compiler.fork=true \
  -Dtest=TypingHedgehogForwardRailBuilder -Dtypinghog.forward=ghz3,fz,dez \
  '-Dtypinghog.forward.waypoints=ghz3:600,740;750,514;1040,621;1705,508;1918,639;2589,524' \
  -Dtypinghog.forward.out=target/typinghog-wide \
  -Dsonic1.rom.path="$OPENGGF_ROM_ROOT/s1.gen" \
  -Dsonic2.rom.path="$OPENGGF_ROM_ROOT/s2.gen" \
  -Ds3k.rom.path="$OPENGGF_ROM_ROOT/s3k.gen" test
# EHZ2: native search without recorded-input macros. Both commands cold/phase-validate.
python3 tools/testing/maven_queue.py -Dmse=off -Dmaven.compiler.fork=true \
  -Dtest=TypingHedgehogForwardRailBuilder -Dtypinghog.forward=ehz2 \
  -Dtypinghog.forward.recorded=false -Dtypinghog.forward.out=target/typinghog-wide \
  -Dsonic1.rom.path="$OPENGGF_ROM_ROOT/s1.gen" \
  -Dsonic2.rom.path="$OPENGGF_ROM_ROOT/s2.gen" \
  -Ds3k.rom.path="$OPENGGF_ROM_ROOT/s3k.gen" test
python3 tools/testing/maven_queue.py -Dmse=off -Dmaven.compiler.fork=true \
  '-Dtest=TestTypingHedgehog*' \
  -Dsonic1.rom.path="$OPENGGF_ROM_ROOT/s1.gen" \
  -Dsonic2.rom.path="$OPENGGF_ROM_ROOT/s2.gen" \
  -Ds3k.rom.path="$OPENGGF_ROM_ROOT/s3k.gen" test
mvn -Dmse=off compile
python3 examples/build_example.py typing-of-the-hedgehog --skip-engine
```

Final focused result on the tree committed as `f258d5075`: 64 tests in 14 classes, zero
failures/errors/skips; rail gate four tests, all four courses × four modes; art tables 62 S1
and 52 S2 frame uses. S3K has no shipped route and reports nothing to check, rather than
skipping for a missing ROM. The three ROM SHA-1s match the repository's pinned identities.
Packaging passes validation (12 engine-internal-reference warnings, no errors).
An in-process javac invocation twice failed generic inference in unchanged
`TestModApiSignatureSurface:99`; a fresh forked Java 21 compiler succeeded, so the final
commands above explicitly use `maven.compiler.fork=true`. No unrelated test was edited.

Validation scope: the change-based plan against `67d14a5ef` selected 3094 classes and guards
because example paths are unclassified. Proportionate validation used the complete requested
mod set and ROM-backed route/art checks instead: no engine production code or public engine
contract changed. This is a focused pass, not a full ordinary/guard suite pass. Existing
native-kill detection limits and unqualified S3K/other acts remain; the new EHZ2 sites have
empty native conversion pools. No lead-branch integration or push belongs to this lane.

### Mod structure

- One `baseGame: any` jar: the hub is its startup scene, and one patch per game
  installs the course controller. Stock badniks stay in the level: removing them
  changes the recorded runs the rails replay (see Rails). Shared state crosses the scene/gameplay boundary only
  through the mod's storage: the hub writes `intent.txt` (mode, act, difficulty,
  options, seed) before `startStockAct`; the course writes `result.txt` before its
  title request reopens the hub.
- The course controller owns all typing state (field, scorecard, rings, lives,
  enemies, effects). Enemies are controller records drawn by auxiliary puppet
  objects with the zone's own ROM art; a puppet whose record is gone (for example
  after a stand restore) deletes itself, so the controller stays authoritative.
- Plates and the HUD draw as screen-space fills with an original 5x9 face
  (`art/plate-font.txt`), exact ARGB colours independent of the zone palette. Each
  fill is one GL draw call, so text has no outline pass; plates sit on a dark
  translucent box instead. Profile before adding outlines; a baked glyph sheet is
  the fallback.
- The engine-free core (`typinghog.core`: prompt forms, typing field, scorecard,
  lexicon) is checked by `CoreChecks` without the engine.
- Who each zone stages is data: `cast/<game>.txt` lists its badniks (stock art key,
  archetype, ROM animation frames), `props/<game>.txt` the monitor icons and animal,
  and `bosses/<game>.txt` its boss rig (`BossRig`): ROM sprite parts drawn back to front
  round Robotnik, each with a frame cycle per mood (idle, window open, lunge, hit,
  laugh, defeat, flee) and optional pendulum (GHZ wrecking ball), chain links or orbit
  (FZ plasma). Frames and delays come from the stock bosses' mappings and animation
  scripts. `TestTypingHedgehogArt{Sonic1,Sonic2,S3k}` load every shipped rail's act and
  fail on any table frame that act cannot draw.
- The boss plays the stock fight's beats: it enters from the right, lunges at Sonic
  when a window closes unanswered (wind-up, dash, hit, laughing retreat), shudders
  back when struck, and when beaten explodes in place for 120 rows before fleeing
  right with its escape flame, as the stock bosses do.
- Draw order: the engine draws display list 0 front-most (as the ROM's BuildSprites),
  and slotless auxiliary objects in one list draw in no fixed order (`activeObjects` is an
  identity map). A boss is therefore one compound visual whose single puppet draws the
  rig's sprites in file order (list 3, behind Sonic, as the stock bosses), with `back`
  parts in a second visual one list further back. Explosions and score sprites use list 1.
- Rig art gaps found while compiling the tables (from reading the engine, not yet run):
  S3K `robotnik_ship` is not registered in CNZ, MHZ, LRZ, DEZ or DDZ, nor in act 1 of
  MGZ, FBZ and SOZ; `cnz_end_boss` loads only behind the stock boss's camera gate; S2
  Metropolis act 3 (ROM zone $05) registers no `mtz_boss`. Possible stock-boss rendering
  bugs seen on the way: the engine's MTZ boss face frames ($D/$E/$F) disagree with
  `Ani_obj53` ($C/$D normal, $E/$F laugh, $10 hit, $11 defeat) and it draws frame 0 (jet
  tiles the sheet lacks) as the pod; the CNZ boss treats face frames 6/7 as a propeller.
- A `demo=true` intent makes the course type for the player (the locked word's next
  letter, else the most urgent word's, about ten keys a second, on its own random
  stream). It drives captures, and the hub can use it for an attract demo.

## Delivery plan

1. Feasibility kill tests: controller-driven pad input reaches the act end on one act per game;
   stand capture/hold/restore resumes exactly.
2. Mod API additions with docs and pins.
3. Rail builder and all story act rails.
4. Typing core, enemies, bosses, HUD, results.
5. Hub scene: title, chapter map, Typing School, records, options.
6. Content: dictionaries, trivia, taunts, voice bank.
7. Captures, highlight reel, README, validation and PR.

## Verification record

(Filled in as work lands.)

## Rejected approaches

- **Recording repair as the rail source (superseded 2026-10-10).** Recorded runs wander, backtrack and
  smash badniks before the first stand; repairing them kept that shape. Forward courses are searched
  from the engine's own inputs instead (Rails v2).
- **Restoring mid-fight at the native cap (rejected 2026-10-10).** A periodic restore snaps platforms and
  anything moving back to the stand's checkpoint, which the player sees; past the cap the world holds
  still instead and the fight continues on the combat clock.
- **A frozen stock boss beside the typing boss (rejected 2026-10-10).** A boss-arena endpoint reached
  after the stock boss spawns left it on screen; the boss stand retires it (`CombatHandoff.retireBoss`).

- **HCZ1 stand-restore crash blamed on puppets (rejected 2026-10-09).** The real Course's
  restore of the HCZ1 stand at rail row 1214 throws `Missing required object reference`
  (`DefaultSolidExecutionRegistry.restore`) for `HCZCGZFanObjectInstance$FanPlatformChild`
  (spawnless, `RewindRecreatable`), while the rail builder's chain restores the same stand
  held 1872 or 1850 rows with both fan children alive (`TypingHedgehogStandRestoreProbe`).
  Two explanations were killed: the child despawning during a long stand (it is alive on
  the last held row), and rewindable puppets drawing rewind ids from the act's counter
  (puppets moved to the non-rewindable auxiliary path; the failure is unchanged, same
  `dynamicId=92`). Cause (rails lane, 04ad7e361): the Course restores inside its
  `beforeTick`, under the creator owner scope, so engine children rebuilt during the
  restore inherited the mod as owner and `adoptRewindReconstructionChild` dropped them
  as unmatched. `CourseControl.restore` now runs with no creator owner in scope
  (`EngineOwnerScope`, engine callers only); `TestCourseRestoreCreatorOwnerScope` failed
  before the fix, and HCZ1 ships (ddd1e941e).

## Polish lane (2026-10-10, base 67d14a5ef)

- `Course.enter` toggles the HUD's persistent travel cue only for RUN. GET READY
  uses the fight banner face and translucent band, at row 48 beneath the score
  panel. Entering a fight or boss warning clears it immediately. Countdown,
  launch, run, and boss logic are unchanged.
- `AnimalFrames` reads `ObjectRenderManager.getAnimalTypeA/B()` and the shared
  `AnimalType.mappingSet()`. Both kills and rescue targets retain
  `((mappingSet * 2) + artVariant) * 3` while animating local poses. No engine
  API members or copied zone tables were needed. Native S1 `resolveFrameIndex`
  and S2/S3K `getFrameIndex` provide the test oracle for GHZ, EHZ and AIZ.
- Rejected fixed frames 0/1: ROM-sheet rasterization showed fragmented GHZ
  rabbit tiles (correct base 24) and mismatched EHZ squirrel tiles (correct
  base 6). AIZ frame 0 works by coincidence for Flicky; its second species,
  chicken, uses base 3. Frame-range checks alone had accepted the bad mappings.
- HUD banners/countdown use canvas dimensions. Plates, score, quiz, tally,
  menu, story, drill/results, records, arcade, options and Boss Rush already
  use viewport widths; their 400-pixel layouts were checked visually and in
  focused tests. Venue drift scales with width and the school speech bubble
  uses the available left column.
- Validation and capture evidence are recorded with the polish commit; scratch
  artifacts use the `polish-` prefix in the external task scratch directory.
  This is focused mod validation, not an engine full-suite certification, and
  widescreen rails are owned by the separate rails lane.

The polish worktree (`feature/ai-typing-hedgehog-polish`) passed Java 21 compile,
`python3 examples/build_example.py typing-of-the-hedgehog --skip-engine` (14
non-API reference warnings, no validator errors), and the requested focused run (`ROM_ROOT` below denotes the absolute donor
ROM directory used for the run):

```bash
python3 tools/testing/maven_queue.py -Dmse=off '-Dtest=TestTypingHedgehog*' \
  -Dsonic1.rom.path="$ROM_ROOT/s1.gen" \
  -Dsonic2.rom.path="$ROM_ROOT/s2.gen" \
  -Ds3k.rom.path="$ROM_ROOT/s3k.gen" test
```

Result: 68 tests, zero failures/errors/skips. This includes 5 course tests
(countdown launch, RUN persistence, STAND/BOSS clearing), 3 animal tests (both
species and all three poses per game), 4 HUD tests (banner centring, plates,
quiz wrapping and tally at 320/400), 17 hub model tests, 15 hub scene tests,
and 2 ROM hub cases (320/400). The first animal test attempt lacked injected
object services; attaching the session's services before native update fixed
the test setup. The initial banner regression failed because the cue did not
exist. All three ROM SHA-1 identities match the repository's expected donors.

The category planner against `67d14a5ef` selected 3,095 classes because example
sources are unclassified. Proportionate validation was used: no engine or API
implementation changed, and the mod's production paths are covered directly.
No full engine-suite claim is made. The inherited S3K art-table test reports
no shipped rails on this base, so that test is vacuous; AIZ species/frames are
covered independently by `TestTypingHedgehogAnimals`. Wide course/rail
integration remains the lead/rails lanes' responsibility.

All three 400x224 hub tours completed (2,600 ticks each); FFmpeg 6x4 contact
sheets were inspected at `polish-hub-s1-contact.png`,
`polish-hub-s2-contact.png`, and `polish-hub-s3k-contact.png` in the scratch
task directory. The paired old/native animal-sheet renders are
`polish-animals-s1-ghz.png`, `polish-animals-s2-ehz.png`, and
`polish-animals-s3k-aiz.png` there. No horizontal clipping or panel/text
overlap was observed in the inspected hub frames.


## Bosses v2 (2026-10-10)

The four shipped course bosses remain mod-scripted puppets built entirely from the loaded
act's ROM art. Native boss AI cannot wait for a typist; `CombatHandoff` retires it as before.
`BossMotion` supplies motion and `Boss` runs entry → telegraph → attack → strike window →
recovery. Correct dodge words schedule a sideways hop and return to the same standing centre;
misses call `Course.hitSonic`, preserving letter-ring spill and No-Fail behavior. No `Course`
methods changed. `Hud.drawBoss` alone gains hazard/pillar anchors and a per-boss hit count;
banner behavior is owned by the polish lane and unchanged. Compound sprites gain vertical
flip for Final Zone's ceiling cylinders.

ROM sources (all motion happens after the typing hold, not on native AI clocks):

| Boss | Owning routines and values | Choreography |
| --- | --- | --- |
| S1 Green Hill | `BGHZ_Done` (8 hits), `BGHZ_ChgDir` / `BGHZ_ShipMove` ($100 X speed, $40 pause/crossing), `BGHZ_ShipUpdate` (4px bob, counter +2); `GBall_Main` ($4080 angle, -$200 speed), `GBall_Move` (±8 acceleration, reversal at ±$200), `GBall_PosData` (0,$10,$20,$30,$40,$60), `GBall_AnchorPos` (+32) | Egg Mobile alternates a 64-row pause and 64px overhead crossing at 1px/row; full 96px ball and five chain positions swing with the native fixed-point angle accumulator. The 256-row swing period emerges from the acceleration, rather than a fitted sine. The ball's dodge word sits on it, then the cockpit opens for a strike. |
| S1 Final Zone | `BossFinal_Skip` (8 hits), `BossFinal_CylinderPairs` (0/1,1/2,2/3,3/0), `EggmanCylinder_PosData`, `EggmanCylinder_Top/Bottom` (0.5px then 3px after 16px, 160px travel, 2px retraction); `EggmanCylinder_UpdatePos` (frame thresholds 8/39, cockpit -10/+14); `BossPlasma_Drop/Move` ($140 Y speed) | A sourced adjacent pair extends, randomly showing Eggman in either member. Four words have distinct leading letters. The occupied pillar takes damage; an empty pillar costs 64 typing rows and a harmless homing trip. Plasma spreads across four lanes then falls between cylinder rounds. X spacing scales with the camera width while preserving the original floor/ceiling stagger. |
| S2 Death Egg | `loc_3D5EA` (12 hits), `loc_3D640` / `byte_3D680` (first-increment action order 0,2,4,2); `off_3E40C` → `byte_3E450/468/480/494` and `loc_3E1AA` (one stride, headers 32/16/16/16, signed sixteenth-pixel body/limb deltas); `loc_3DAAC/3DACC/3DB32` (arm drop +$20, $10 rows, ±$800 launch for $20 rows, return $20); `loc_3D720/744/784/7B8` (-$200 ascent for $80 rows, $800 descent for $20); `ObjC7_TargettingSensor` / `TargettingLock`, `ObjC7_EggmanBomb` → `ObjectMoveAndFall` (+$38 gravity), `loc_3DF36` ($40 fuse) | Walking, sensor-locked jump/slam, rocket punch, sensor-locked jump/slam repeat, with bomb telegraphs after landings. The head is the strike target while grounded. Keep twelve hits: the demo completes, and the original durability remains recognizable. |
| S2 Emerald Hill | `Obj56_Init` (8 hits), `Obj56_VehicleMain_Sub2_2` / `Sub4` (-$200 charge), `loc_2F098` (drill -$36,+$10), `Obj56_VehicleTop` (cockpit), `Ani_obj56_*` | Modest drill charge followed by a cockpit strike window. |

Art is read from `GameServices.level().getObjectRenderManager().getArtProvider()`. The existing
S1 `loadFZBossArt` already registers `fz_cylinder` (`Nem_FzBoss`, `Map_EggCyl`), `fz_segg`
(`Nem_FzBoss` plus `Nem_Sbz2Eggman`, `Map_SEgg`), `fz_plasma_launcher` (`Map_PLaunch`) and
`fz_plasma` (`Map_Plasma`). No engine registration change was necessary. The FZ actor uses
`Ani_SEgg.intube` frames 5/9, not the Egg Mobile sheet, and sits on display list 4 behind
the cylinders on list 3 (`BossFinal_ObjData2` / `EggmanCylinder_Main`). The first FZ contact
sheet exposed the compound list ordering the actor in front; `back` corrects that ownership. Death Egg adds the sensor frames
16–20 and bomb frame 14 from `ObjC7_MapUnc_3E5F8`.

Typing design values are explicit adaptations: 240/difficulty rows per telegraph,
480/difficulty for strikes (double for talk-back/trivia), entry 90, recovery 70, empty-pillar
penalty/laugh 64, a 40px sideways dodge (72 for the slam), 40px hop height with 22-row outbound
and return legs, and the existing 120-row explosion/80-row departure presentation. Emerald
Hill charges to the camera-relative arena edge and returns at the sourced 2px speed; bomb
flight ends at the stand floor under sourced gravity, then waits the native 64-row fuse.
Death Egg uses one native stride, not every group step
of the original walk. The controlled stand cannot reproduce native collision improvisation;
the exposed-window rule is the typing adaptation. The twelve-hit demo takes about four
minutes at its simulated human typing speed. Training/attract limits should use `demoRows=0`
when recording a complete fight.

Verification and rejected approaches:

- The generic hover/lunge and FZ orbiting Egg Mobile from base `67d14a5ef` are superseded:
  they have none of the original piston selection or attack order. Stock AI takeover was
  rejected by the lead design because native timers cannot wait for typing; it was not tried.
- A shortened GHZ pendulum was rejected: the rig now uses `GBall_PosData`'s full 96px chain,
  and the swing comes from `GBall_Move`'s angle/speed accumulator.
- The first GHZ contact sheet showed the initial 128px travel clipping the craft at the left
  of the Boss Rush view. Replaced that travel with the owning routines' 64-row wait and 64px
  pass, alternating direction, and kept the pendulum accumulator across rounds. Camera-relative
  bounds are an arena adaptation, not native world addresses. This was a visual correction,
  not a timing fit to make the tests pass.
- The initial S2 demo checks stopped at the default 7,200-row attract limit, with six/seven
  hits and no ring/life loss. Setting `demoRows=0` in the harness, rather than changing boss
  timing/durability, proves both complete. The four 400px demo checks retain all ten rings
  and three lives. Typed/untyped dodge and wrong/right pillar checks exercise actual input
  through the packaged mod and production frame controller.
- A negative art control temporarily changed the new FZ launcher to frame 999. Its real
  registration assertion failed and the table was restored before the full focused set.
- The change-based plan against `67d14a5ef` falls back to 3,095 classes because example paths
  are unclassified. Focused validation is proportionate: this lane changes only the example
  puppet code/data plus its tests, with no engine/public API/physics/build policy changes.
  The requested `TestTypingHedgehog*` set covers packaging, rails, prior homing, art tables,
  and the new Boss Rush behaviors. Java 21/Lua 5.4/PowerShell preflight passes with
  `LUA_BIN=/usr/bin/lua5.4`; the ambient `lua` is 5.5 and was correctly rejected initially.

Implementation landed in `8c511e1f7` on `feature/ai-typing-hedgehog-bosses`, based on
`67d14a5ef`. The rejected hover/FZ-orbit source is that base; the shortened/overtravel
pendulum, foreground FZ actor and 7,200-row test limit were uncommitted iterations of
this change, with their kill evidence described above. No rejected code is retained.

Final verification of the implementation source (the documentation follow-up changes no code).
`OPENGGF_ROM_ROOT` is the absolute checkout directory containing the three user-supplied ROMs:

```bash
mvn -Dmse=off compile
python3 examples/build_example.py typing-of-the-hedgehog --skip-engine
python3 tools/testing/maven_queue.py -Dmse=off '-Dtest=TestTypingHedgehog*' \
  "-Dsonic1.rom.path=$OPENGGF_ROM_ROOT/s1.gen" \
  "-Dsonic2.rom.path=$OPENGGF_ROM_ROOT/s2.gen" \
  "-Ds3k.rom.path=$OPENGGF_ROM_ROOT/s3k.gen" test
LUA_BIN=/usr/bin/lua5.4 python3 tools/testing/run_categories.py --base 67d14a5ef --preflight
```

Compile and packaging passed; the validator reports twelve engine-internal reference
warnings and no errors. The final focused run finished 2026-10-10 10:04 BST: **66 tests,
0 failures, 0 errors, 0 skipped**. The seven new Boss Rush/dodge/pillar checks are included.
All four demo wins retain three lives and ten rings (GHZ 4,682 fight rows; FZ 6,592;
EHZ 8,567; DEZ 13,849). S1 art tables check 100 uses across two rail acts; S2 checks 58
across two. S3K reports no shipped rails, rather than an unexplained JUnit skip. The negative
control command used `--lean -Dtest=TestTypingHedgehogBosses#onlyRobotniksPillarTakesDamage`
and the absolute S1 ROM path: one intentional failure, no errors/skips, specifically
`fz_plasma_launcher frame=999`, then the source was restored. Focused validation is not
an engine full-suite pass.

Captures are under the external `typing-hedgehog/` task directory
(`TYPING_HEDGEHOG_CAPTURE_ROOT`), produced by the task-owned
`bosses-course-capture.sh` (WT points only to this lane), with `EVERY=2 FPS=30`, 400px,
Boss Rush, NORMAL, seed 11 and `demoRows=0`:

| Boss | Script arguments | Movie and state | Contact sheet |
| --- | --- | --- | --- |
| Green Hill | `s1 0 3 0 2 BOSS_RUSH 5400 ghz 11` | `captures/bosses-ghz/{capture.mp4,state.csv}` | `bosses-ghz-contact.png` |
| Final Zone | `s1 6 1 6 0 BOSS_RUSH 7500 fz 11` | `captures/bosses-fz/{capture.mp4,state.csv}` | `bosses-fz-contact.png` |
| Death Egg | `s2 10 1 10 0 BOSS_RUSH 14800 dez 11` | `captures/bosses-dez/{capture.mp4,state.csv}` | `bosses-dez-contact.png` |
| Emerald Hill | `s2 0 2 0 1 BOSS_RUSH 9500 ehz 11` | `captures/bosses-ehz/{capture.mp4,state.csv}` | `bosses-ehz-contact.png` |

Read each state CSV before inspecting images (zero native death rows), generated each
contact sheet with ffmpeg `tile=6x4`, and inspected all four. Each film reaches the win;
GHZ was recaptured after the patrol correction and FZ after layer correction. DEZ/EHZ's
sampled robot/drill motion is unchanged by the S1 layer correction. ffprobe confirms all
movies are 1200×672 (3× the 400×224 logical view) at the tool's effective 15fps. The stride
aliases one-frame GHZ ball flicker; the capture hazard is recorded in the existing
measurement catalogue.

Limits: these are choreographed typing encounters, not native-AI/collision parity. The walk
uses one sourced stride with reduced limb poses, the punch uses one rocket fist, and the
existing shared explosion/departure presentation remains. Testing/captures cover Sonic-only
400px NORMAL Boss Rush, plus the inherited typing/rail suite; this lane does not certify all
difficulties, donor/character combinations or native level rewind matrices. The launcher
width requirement and 400px rails remain the rails lane's integration responsibility. No
engine production code, rail files/builder/gate, `Course` methods, `Encounter`/`Effects`, hub
screens or HUD banners changed; only `Hud.drawBoss` changed for prompt anchors/hit pips.


## 400-pixel course fixes (2026-10-10)

Fixes lane: `feature/ai-typing-hedgehog-fixes`, based on `c550aebf4` after the rails,
bosses and polish lanes. The requested scope is the four shipped courses, their typing
bosses, and in-level banners. Engine runtime, native stock play, rail programs, demo
keystroke speed, ROM motion velocities and hit counts remain unchanged.

### Causes and changes

- **Arena strip.** The dark noise wing is `ArenaMaskState.fromBounds`, deliberately hiding
  space beyond `Camera_Max_X + 320` in stock widescreen play. The course froze the native
  arena camera and its walls, leaving 44–80 pixels masked. This is not missing level art
  or a broken stock widescreen clamp. A typing boss now owns a viewport-wide interval:
  clamp the camera's right edge to both the decoded level right edge and the pre-existing
  arena right edge, then widen the mod's left wall. At 400px, GHZ moves from 10592 to 10512,
  EHZ from 10524 to 10480, and DEZ from 548 to 468. FZ stays at 9005. The right boundary is
  a native camera-origin word plus 320, not a decoded map width or a player coordinate.
  Boss entry, combat, explosion, departure and tally retain that framing; course restores
  retain the captured native camera/walls. Boss Rush retires native boss families too, and holds the native world immediately.
  It stages at act start: running its newly narrowed walls through native events would
  prematurely preload end-of-act PLCs while startup decoding is active. Forward arenas
  retain the two native unload rows. The synthetic GHZ1 Boss Rush regression caught this.
  FZ's black instrument panels are present in its ROM scenery; they are not a void strip.
- **Banner collision.** `Hud.draw` drew its transient banner, the persistent RUN ready cue,
  and countdown/start independently. `drawCues` now gives each presented row one owner:
  countdown/START!, then the current transient banner, then GET READY. The last banner
  row still belongs to that banner; GET READY starts on the following row.
- **Body spacing.** DEZ WALK began just 24px from Sonic, consumed the sourced 24px stride,
  and left the robot over the stand through the strike window. SENSOR_SLAM also relocated
  the body to the stand and left it there. Walking now starts at the separated home pose;
  the landing sensor and impact blast reach Sonic while the body lands on its own side.
  The native stride headers/deltas, rise/drop velocities, punch flight and bomb gravity/fuse
  are unchanged. EHZ formerly crossed Sonic's stand, then paused there during its return;
  it now reverses with its body 80px from the stand, with the drill 54px ahead and a 28px
  hazard reach. These distances/reach are explicit typing-stage design values. Its sourced
  2px motion and drill offset remain. Actual visible ROM mapping-piece bounds are checked
  against Sonic's standing box with another 10px horizontal clearance in all four fights.
- **Fight time.** A typed dodge now releases its telegraph on the next combat row rather
  than waiting all 240 rows. The 240/difficulty allowance remains for a player who has not
  completed it. Recovery's minimum is 12 rows instead of 70; Sonic must still finish his
  return and EHZ must return at 2px/row. FZ must finish its entire cylinder retraction at the
  sourced 2px/row before the next telegraph. Talk-back still speaks and captions the whole
  original line; the typed echo is a complete short clause when available, otherwise a
  whole-word quotation of at most 20 characters. Its strike allowance is 480/difficulty,
  without forcing the typist to retype twelve long speeches. Phrase/trivia prompts, eight
  hits (GHZ/FZ/EHZ), twelve hits (DEZ), and the 120+80-row defeat sequence are preserved.

### Measurements and rejected approaches

Boss duration means production controller rows from the first BOSS entry row to TALLY,
including typing, strikes, recovery and the 200-row defeat sequence. It excludes the rail,
regular fights, the tally and hub transition. Match the lead captures with ARCADE, seed 5,
NORMAL, no capitals/punctuation, standard dictionary, No-Fail, demoRows=0 and the unchanged
9–15-row keystroke interval. Measure executed rows at 60Hz; do not use a strided movie's
wall-clock length as a proxy.

Before at `c550aebf4`: GHZ 4,784 rows (79.73s), FZ 6,576 (109.60s), EHZ 8,753 (145.88s),
DEZ 14,238 (237.30s). DEZ spends 6,472 rows in OPEN, 4,080 in TELEGRAPH and 1,120 in
RECOVER; shortening idle alone cannot satisfy 120s while retaining twelve full speeches.
A separate unchanged BOSS_RUSH seed-11 control gives GHZ 4,755, FZ 6,580, EHZ 8,685 and
DEZ 13,992 rows (seven original boss checks passed, zero skips).

After: GHZ 2,784 rows (46.40s), FZ 3,569 (59.48s), EHZ 2,850 (47.50s), DEZ 6,007
(100.12s). Each eight-hit fight is below 5,400 rows; DEZ is below 7,200. The FZ measurement
includes full native-speed cylinder retraction. The separate seed-11 BOSS_RUSH control
gives GHZ 2,748, FZ 3,522, EHZ 3,337 and DEZ 5,780 rows. All measured ARCADE boss rows
have zero outside-arena, visible-mask or standing-body-clearance violations.

Rejected:

- Changing the engine's stock arena masking or enlarging native stock player walls. The
  mask is deliberate stock presentation, and the mod owns the retired boss's new stage.
- Merely enlarging the mod's right boundary. A first trial removed the settled strip but
  frame 342 of DEZ still showed the old faded wing. Letting 24 native rows run to settle
  the 23-row fade was also rejected: it unnecessarily changes the held-world contract and
  still exposes the strip during entry. Moving left inside the old right edge projects the
  old wing out of the view immediately; the two forward-arena unload rows remain sufficient.
- Shortening hit counts, speeding the demo typist, accelerating sourced motion, replacing
  the GHZ pendulum radius or skipping FZ cylinder retraction. These change the wrong owner.
- Detached EHZ drill flight each round. `Obj56_Spike` / `loc_2F88A` does supply 3px/row
  detached motion, but `loc_2F8AA` gates detachment on one remaining hit. Using it every
  typing round is unnecessary: the corrected linked drill already reaches the stand.
  Direct ROM mapping reads (`Map_SEgg` at S1 $1A1E4, frames 5/9; `Obj56_MapUnc_2FA58`
  at S2 $2FA58, car/wheel frames 0/4/6) show 11px of space after the 80px car turn, and
  11px at FZ's native 40px pillar/stand separation. The initial extra 12px test margin
  exceeded that by one pixel on 1,584 EHZ and 24 FZ rows; the final 10px margin checks
  visible breathing room while preserving those native mapping offsets.
- Keeping a robot/cockpit over Sonic except at a hit moment. The standing box stays clear;
  explicit hazards own incoming damage, and Sonic's homing contact remains intentional.

`TestTypingHedgehogBosses` now measures all four complete seed-5 ARCADE fights, checks the
camera right edge against decoded art and current arena bounds on every boss/tally row,
checks the renderer's actual mask (including first entry and tally), and checks actual
visible body mapping pieces. `TestTypingHedgehogHud` checks cue exclusivity through the
countdown, all 50 START! rows and all 90 rows of GO!, FIGHT, WARNING!, WAVE CLEAR! and
TOO SLOW!. The original untyped-dodge and wrong-pillar checks remain. Baseline negative
controls fail on arena/body/duration; the HUD control lacks the corrected single-owner draw
path. Echo tests cover every original taunt and require whole-word quotations.

The change-based plan against `c550aebf4` selects 3,098 ordinary classes and guards because
example paths are unclassified. Proportionate validation applies: all production edits are
inside this example mod, with no engine/public API/physics/build-policy changes; the requested
`TestTypingHedgehog*` set, packaged-course runs and actual rendering cover its consumers.
Tool preflight passes with `LUA_BIN=/usr/bin/lua5.4`; the default `lua` is a different version.
No full ordinary-suite pass is claimed.

The first complete mod run executed 86 tests with zero skips: the new boss/HUD checks
passed, but two rail validators counted the intentional RUN→BOSS camera hand-off as rail
backtracking, and the synthetic GHZ1 Boss Rush check hit active-decoder PLC replacement.
Forward-run pace/high-water checks now apply to rows that remain RUN; endpoint, native
death/hurt/kill, stock-arena, art and all three long-stand/retry comparisons remain intact.
Boss Rush now holds immediately as described above, without changing ARCADE timing.

### Final verification and films

Completed in the fixes worktree on `c550aebf4` plus the implementation diff. In the
portable commands below, `REPO_ROOT` is the absolute main checkout containing the existing
ROMs and `TYPING_CAPTURE_ROOT` is the external task capture directory:

```bash
python3 tools/testing/maven_queue.py -Dmse=off '-Dtest=TestTypingHedgehog*' \
  "-Dsonic1.rom.path=$REPO_ROOT/s1.gen" \
  "-Dsonic2.rom.path=$REPO_ROOT/s2.gen" \
  "-Ds3k.rom.path=$REPO_ROOT/s3k.gen" test
python3 tools/testing/maven_queue.py -Dmse=off compile
python3 examples/build_example.py typing-of-the-hedgehog --skip-engine
LUA_BIN=/usr/bin/lua5.4 python3 tools/testing/run_categories.py --base c550aebf4 --preflight
```

The first passing complete mod run: **86 tests, zero failures, errors or skips**, Maven exit 0,
45.382s execution (queue waiting excluded). This includes the four complete ARCADE fights,
the original BOSS_RUSH and synthetic-course checks, and QUICK/HOLD/RETRY rails. The matched
FZ/EHZ clearance diagnostic also passed two tests, zero skips. Java 21 compilation and jar
packaging pass; the validator retains its 16 existing NON_API_ENGINE_REFERENCE warnings,
zero errors. No engine production files changed. Documentation syntax/links and
`git diff --check` pass. No engine full-suite or guard result is claimed for this lane.

Copied the capture script to `$TYPING_CAPTURE_ROOT/fixes-course-capture.sh`
with WT set to this fixes worktree. Final movies use the rebuilt final jar, `EVERY=2 FPS=60`
(effective **30fps**), 400×224 logical / 1200×672 encoded, ARCADE seed 5:

```text
s1 ghz 3 0 2 ARCADE 16000 fixes-s1-ghz3 5
s1 6 1 6 0 ARCADE 4800 fixes-s1-fz 5
s2 ehz 2 0 1 ARCADE 16000 fixes-s2-ehz2 5
s2 dez 1 10 0 ARCADE 7200 fixes-s2-dez 5
```

Read every state CSV before image review. LEVEL→TITLE_SCREEN hand-back frames are GHZ
11,138, FZ 4,397, EHZ 12,782 and DEZ 6,768. Native death rows before each hand-back: zero.
Boss entry frames are GHZ 7,934, FZ 408, EHZ 9,512 and DEZ 341. Derive the boss-sheet onset
from the matched headless duration plus 420 tally rows, then select captured frames at or
after that onset: rounding an odd onset down incorrectly includes the last stock RUN frame.
`ffprobe` verifies every movie at 30/1 fps. Movies, native PNGs and `state.csv` are under:

- `$TYPING_CAPTURE_ROOT/captures/fixes-s1-ghz3/`
- `$TYPING_CAPTURE_ROOT/captures/fixes-s1-fz/`
- `$TYPING_CAPTURE_ROOT/captures/fixes-s2-ehz2/`
- `$TYPING_CAPTURE_ROOT/captures/fixes-s2-dez/`

Generated FFmpeg `tile=6x4` sheets under `$TYPING_CAPTURE_ROOT/sheets/`:
`fixes-s1-ghz3.png`, `fixes-s1-fz.png`, `fixes-s2-ehz2.png`, `fixes-s2-dez.png`, plus
`-launch.png` and `-boss.png` for each. Inspected **all twelve** sheets and raw DEZ entry
frames 342, 352 and 368. The typing-boss entry/combat/tally fills the view, the robot stays
on its own side, and START!/travel/fight/result cues are exclusive. FZ's dark instrument
panels are recognizable ROM scenery. The stock widescreen mask remains during the native
RUN approach (e.g. DEZ 336), before the typing boss takes the camera at 341; it is absent
from that boss's first captured ENTRY frame, 342, and the entire fight/tally. This lane
preserves that stock approach policy rather than claiming to remove all native masking.

Limits: timing/visual certification is Sonic-only, NORMAL, seed-5 ARCADE with No-Fail and
the standard dictionary; seed-11 BOSS_RUSH supplies another controller control. Other seeds,
difficulties, characters/teams and donor combinations are not certified. These are adapted
ROM-art typing stages, not native boss AI/collision parity. The four shipped forward courses
remain S1/S2; S3K has no shipped forward course. Rendering checks supplement, rather than
replace, the per-row standing-box/right-edge checks. No promotion, merge or push is performed
by this implementation lane.

Implementation/test diff: **`aaff75147`** (parent `c550aebf4`). The completed full mod
run and final films used the identical production/test sources before that commit; this
documentation follow-up records the landed identity and portable command quoting only.

### Restore-boundary follow-up

Final restore review found that DYING/retry restored the original native camera/walls,
created the new body from that old view, then executed one native row before normal stand
framing resumed. Four negative controls failed: GHZ restored 10592 rather than 10512,
EHZ 10524 rather than 10480, DEZ 548 rather than 468, and FZ restored maxX 9312 rather
than its stage bound 9085. Merely calling the framing helper before body creation still
failed three tests: the restored unfrozen camera advanced 16px on that native row.

The helper now freezes its full stage too. Retry holds Sonic, reframes before choosing
body side/home, and uses the same native-step allowance as normal boss entry (zero in
Boss Rush, two unload rows at a forward endpoint). The native-hurt checkpoint guard
retires any restored native boss family again. Four new per-arena tests check the first
retry row, 120 entry/telegraph rows, body home/clearance and an injected native-hurt
restore. The synthetic GHZ1 Boss Rush check now also retries while its startup decoder
is active. No engine code changes are needed.

The final complete `TestTypingHedgehog*` command above passes **90 tests, zero failures,
errors or skips**, exit 0, 46.033s execution. The four ARCADE timings and all per-row
arena/body/mask counts are unchanged. The final jar was rebuilt with this follow-up.
The existing final films use `aaff75147`'s unchanged No-Fail ARCADE paths: neutral input
never requests retry, No-Fail never enters virtual DYING, and all four native CSVs have
zero hurt and death rows. The new restore paths are qualified by the added regressions;
repeating the unchanged filmed paths is unnecessary. Film paths and twelve inspected
sheets above remain the final capture evidence.

Restore-boundary implementation/test diff: **`85f0d8d7e`**. The final 90-test run and
rebuilt jar used its identical production/test sources before commit. Capture provenance
remains `aaff75147` as explicitly qualified above; this follow-up adds no executable change.


## Develop integration and route authoring (2026-10-25)

Pre-task destination: `develop` at `f7620e579c1a8cf7b0371f9c5a438f6a4eff5ea7`.
The branch audit found two remaining Typing refs: fixes at `9fee32aad`
and voice at `e0ac65f23`. Fixes contains voice and the historical hub, rails,
polish and boss lanes. Its 102 commits (80 non-merge patches) were absent
from develop. Merge fixes once, preserving develop's evolved frame
dispositions, session/scene lifecycle, creator ownership and candidate 0.7.0
contract. The existing voice worktree contains an untracked temporary DAC
probe and is outside this run's cleanup scope.

Implementation sequence:

1. Reconcile the old Mod API additions with the current host, regenerate the
   additive candidate pin, and verify packaged Typing and current controller
   consumers. Retain all current engine behavior and documentation. Move the
   incoming feature prose to `CHANGELOG.0.7.prerelease.md`.
2. Share Stageplay's native input steering with the offline typing authoring
   search. Stageplay retains scene patching and cold LIVE qualification; the
   typing builder retains its continuous native world, fight conversion,
   checkpoint/cursor restoration, pad programs and domain safety checks.
   A terrain proposal does not certify water, live objects or a whole act.
3. Complete the existing 31 story stops, with explicit handling for unusual
   flying/finale stages; inspect actual playable route and art evidence before
   enabling a stop. Do not equate a populated catalogue with playable content.
4. Validate the integrated delivery once against the pinned pre-task SHA; use
   focused negative controls for integration defects and the change-based smoke
   runner for the engine-wide additions. Existing exact failures need matched
   baseline attribution before delivery.

The initial Java 25 production compile passed; the incoming hub scene fixture
required the newer binary-storage methods to compile. A new packed-scene
regression then reproduced missing startup navigation through `ModTestKit`: it
expected the supplied `s3k` launch but saw `missing`. The kit reconstructed only
seven host fields, dropping later validation/gameplay/navigation capabilities.
The integration retains all supplied capabilities while continuing to replace
only the storage root with the kit's isolated directory.

Offline voice-generation checks passed: 11 tests, no API calls or new voice
generation. Actual tool preflight passes with `LUA_BIN=/usr/bin/lua5.4`; the
ambient `lua` fails the required version check. Build-wrapper help and shell
syntax checks pass after using the shared Java 25 example builder. Further
verification and stage evidence are pending.

The user selected shorter routes through chosen level sections. Missing ground
stops will use directed native-terrain movement between four typed fights; the
existing four continuous courses remain. The selected section owns presentation
and holds the native world while its isolated native player supplies movement
samples. This deliberately does not claim a stock-start route or live event/
object safety. Sky Chase is an escort-wave stage on the Tornado; Doomsday is
a flying finale, with no invented ground route. The catalogue's 27 entries and
31-stop coverage test are necessary metadata, not proof of playable stages;
the ROM-backed course and art checks must pass before delivery.

Initial shared-steering/engine integration checks executed 130 cases, with
129 passing and no skips. The sole failure was the authoring survey refusing
a reused test JVM's inherited world; it did not execute a survey. The probe
now preserves that exact world identity while using isolated terrain probes.
Its focused rerun passed one case, no skips, inspecting all 27 missing stops.
Twenty-two of 25 ground stops supplied sampled terrain proposals. Hill Top
and Wing Fortress lack detached picture kits and need the live loaded level;
Lava Reef 2 had no proposal in the bounded sampled windows. Neither absence
proves the terrain has no usable section. Sky Chase and Doomsday were explicitly
reported as flight authoring. A 400-pixel corridor's one centred survey site
does not prohibit several short runs with a fixed camera; viewport recentering
is an authoring choice, distinct from native support. Results remain authoring
evidence rather than stock-start, combat, boss-art or pixel certification.

Menu availability now follows stage content: Sky Chase's escort appears in
Story, Arcade and Endless, while boss-only finales omit Endless and escort
stages omit Boss Rush. Attract mode chooses a stage supporting its selected
mode. The catalogue parser rejects duplicate identities and invalid roles; the
31-stop coverage check distinguishes the four retained rails from the 27 section
entries. Existing hub/HUD fixture constructors now select the intended legacy
constructor by arity instead of relying on reflection enumeration order.

The supplied absolute ROMs were independently hashed for this task: S1
`AFE05EEE` / `69E102855D4389C3FD1A8F3DC7D193F8EEE5FE5B`, S2
`7B905383` / `8BCA5DCEF1AF3E00098666FD892DC1C2A76333F9`, S3K
`63522553` / `CFBF98C36C776677290A872547AC47C53D2761D6` (CRC32 / SHA-1).
No ROM files were copied or renamed.

First complete Typing/domain run (EGL, three verified absolute ROM paths,
`-Dtest=TestTypingHedgehog*,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils`
and `-Dsurefire.excludedGroups=`) executed 191 cases: 187 passed, four
failed, zero errors/skips. Both packages matching `TestSonic3kLevelLoading`
executed, with 36 and seven cases respectively. The retained rail, boss, hub,
HUD and package checks passed. All 31 stops passed the ROM art gate, including
blank/unreferenced-populated controls and provider/VRAM preservation.
Twenty-three new section courses completed. Four selector failures remained:
Oil Ocean 2 and Sky Sanctuary exhausted support-search admission; Carnival
Night 2 and Lava Reef 2 found no qualified corridor in their bounded windows.
These are new incomplete stages, not inherited failures. The selector owner
is investigating query duplication and corridor margins; broader validation
waits for those fixes. No broad smoke or delivery success is claimed yet.

The section review also identified three presentation defects requiring correction:
held Endless fights retained auxiliary Puppet instances after their visuals
were removed; sheet-key membership conflated native priority for HCZ boss parts
and the DDZ missile/target shared sheet; and both Lava Reef head rig entries
inherited machine palette 1 instead of native palette 0. The art owner is fixing
those paths with retirement, per-part priority and parsed-palette regressions.
Full-world HOLD makes explicit presentation retirement necessary: marking an
object destroyed for a future native update does not drain a permanently held
auxiliary object list.

The selector fixes retained the existing work budgets: memoize repeated support
queries, run whole-body footing checks only at actual stops, move stops inward,
and overlap candidate windows. The four affected courses passed a bounded rerun.
The complete command above then executed 194 cases: 193 passed and one new
priority-observer assertion failed, with zero errors/skips. All 27 selected
courses completed their typing, movement, pause, slow-motion and retry checks;
the 31-stop art gate and the retained continuous courses passed. The observer
had conflated an object's priority with the renderer's shader priority:
`setCurrentSpriteTileOcclusionPaletteMask(0)` also selects the high pass for a
high-priority mapping piece. Correcting that expectation, while independently
asserting the low owner bit, passed all three ownership/priority regressions.
The held-object retirement, per-part priority and both LRZ palette corrections
are implemented. These results describe logic, art selection and render-command
ownership, not complete rendered pictures.

Actual offscreen captures rejected the initial presentation path. At row 720,
Marble showed empty backdrop, Hill Top's drawn foreground disagreed with the
sampled footing, and Carnival Night, Hydrocity and Lava Reef showed black
terrain with a missing Sonic. State CSVs still reported live course progress,
valid positions and no deaths. Directly posing Sonic and changing the camera
while returning native `HOLD` leaves the normal renderer's published SAT and
scroll presentation stale. Selected courses therefore need the existing scoped
cinematic world projection, including live sprite drawing; advancing the stock
world merely to refresh its picture would violate the course's isolation.

The first captures also drew only every 120th row. The example's START banner
counts down during drawing, so that stride incorrectly prolonged it. Subsequent
visual checks must draw every row and inspect synchronized state before picking
stills. Captures belong under the external task directory
`$TASK_CAPTURE_ROOT/typing-hedgehog-20261025`; Maven logs remain
disposable under the worktree's `target/`. Rendering qualification and combined
smoke/guards remain pending at this checkpoint.

Develop advanced concurrently to `c502c600b` (multiplayer communication). Its
scene preference bridge and additive candidate API signatures must remain
alongside Typing's navigation/input additions. The original change-selection
base stays `f7620e579`; disputed failures in newly added upstream tests would
instead be compared against their owning current-develop baseline. Fetch and
fast-forward pull confirmed the main workspace current at this checkpoint.
The documentation audit corrected the `baseGame: any` alternatives and scoped
stock object conversion and dedicated boss choreography to the retained courses.

Held-world rendering now reuses `StageplayWorldPresentation` through the course's
`drawScene()` hook. The course bundle opts into immutable directed scroll phases,
and section entry admits one neutral native row before preparation. The existing
scoped fade bypass reveals sections loaded during native fade-from-black without
advancing that fade or changing its published palette. Presentation cleanup is
idempotent on leave and level replacement. The focused EGL regression passed
three cases, zero skips: moving and grounded standing views in MZ3, HTZ2 and
CNZ2 matched ROM floor pixels and independently decoded Sonic masks. Hidden-body
and projection-disabled controls distinguish the repair; the latter reproduced
the stale picture. Native course snapshots and published SAT identity remained
unchanged across drawing. Evidence is in the external task's `rendering-fixed/`.
The temporary stage survey is removed; its rejected/proposed approach and limits
are recorded above, while the shipped selector and course regressions cover
ongoing authoring needs.

The upstream merge required two adjacent additive resolutions: retain keyboard
capture beside multiplayer preferences in `ModSceneHost`, and retain both sets
of `SceneContext` signatures in sorted order. Relative to `c502c600b`, Typing adds
29 signatures and removes none. A combined focused run of
`TestTypingHedgehogSections,TestTypingHedgehogRails,TestModSceneHost,TestSceneChatPreferences,TestModApiSignatureSurface,TestModApiPinPolicy`
with EGL, the three verified absolute ROM paths and the explicit slow-tag
override passed 76 cases, zero skips. This reran all selected courses after the
entry/projection service change, the original rail qualification and the
reconciled scene/API contracts. Combined smoke and final capture inspection
remain outstanding at this checkpoint.

The rebuilt `2c96b67cc` jar passed packaging (60 internal-engine compatibility
warnings, no errors). Seven full-draw captures then checked MZ3, HTZ2, CNZ2,
Sky Chase, HCZ2 Boss Rush, Doomsday Boss Rush and LRZ2 Boss Rush, with separate
processes and isolated saves. The three terrain courses and Tornado render;
the DDZ ship/Super Sonic and LRZ boss assembly are visible. This broader visual
selection exposed two remaining issues outside the first three pixel cases:
HCZ Boss Rush still has black ROM world/body colours, and the flight views expose
a noisy right-edge strip. All captured rows remain in LEVEL without death.
These are unresolved presentation issues, so broad smoke remains deferred.
The additional bounded rendering/lifecycle review found no concrete P1/P2 in
the inspected helper/scoping paths; that does not override the capture failures.

The flight strip matched the native bounds-mask shader exactly: 24 sampled pixels
had zero RGB error at the captured native noise phase. It was not missing sky art.
Typing now opts into a draw-only full-view scope; normal gameplay and default
Stageplay bounds masks remain enabled. The underwater reveal updates and restores
the captured raw water basis for black fades as well as white fades, without
admitting pending native palette writes.

HCZ also needed its native background entry dispatches after the directed spatial
entry. `loc_1C908 (sonic3k.asm:39362-39367)` signals `Events_fg_5` at camera `$C00`;
`HCZ2BGE_WallMove (sonic3k.asm:106099-106124)` and the transition/refresh stages
leading to `HCZ2BGE_Normal (sonic3k.asm:106163-106175)` own the Plane B replacement.
These references use the pinned disassembly `8b2cf3c4178f2382f844da67798de4befc50c5e0`,
not the unrelated local submodule checkout. A read-only internal runtime query
lets those existing dispatches finish before HOLD. It adds no native event state
or logic, and Sonic retains low priority rather than hiding the problem with a
priority override.

Final focused rendering qualification passed seven cases, zero skips (six pixel
cases plus the affected HCZ course). HCZ Boss Rush matched 140/140 terrain pixels
and 552/619 visible-body mask pixels; the remaining body pixels preserve native
occlusion. SCZ and DDZ each matched 4,800/4,800 native-colour edge pixels. Scoped
palette checks passed 33 cases, zero skips. The parent's subsequent required S3K
selection, all 27 section courses, all four retained rails and API signature
check passed 102 cases, zero skips. Both packages named `TestSonic3kLevelLoading`
again executed (36 and seven cases). Evidence is in the external task's
`rendering-final/`; broad smoke and integration remain outstanding.


## Updated-base registration follow-up (2026-10-25)

The isolated follow-up starts at develop `94c75d8a8` and merges frozen Typing tip
`ef8d0714f`. The additive GameLoop merge retains navigation, keyboard capture and
frame dispositions alongside the new title-card PLC tail admission. Upstream
fresh-load PLC, S2 tail poses and placement-profile audio preservation stay intact.
The only textual merge conflict is the changelog: keep both Typing/multi-game notes
and the upstream local-ROM release qualification entry.

Any-game registration separates a code role (startup scene, title entry or at least
one stock-game patch) from a catalogue-only role. A catalogue alone cannot publish
objects, object art, previews or service bundles. Adding mutators to a code package
retains those capabilities, including patch-only packages with no scene. Single-game
restrictions on zones, characters, ROM-art intake, launch teams, input/HUD policies
and decoded patches remain unconditional. Freeze still poisons the whole transaction
and defers factories; stock-plan patch filtering and shared copying are unchanged.
The earlier patch-only and mixed patch/object negatives are obsolete; retain their
supported positives and the foreign-target/decoded-patch rejections instead.

Development capture must mirror production's split between content and explicit
patches: install `ModBackedGamePatch` only when the selected plan has content, then
run its admitted explicit patches. A real packaged any-game entrypoint checks all
three games, declined and foreign-game filtering, ordering, fresh registrations,
resolver admission and loader retirement. Service tests extend native coverage to
expanded mixed plans and fresh owner-bound bundles on each application.

The parent's broad smoke evidence belongs to its frozen `ef8d0714f` run and will be
recorded by the parent. This follow-up runs only focused composition checks and
fresh guards; it does not repair the inherited source-order assertion in
`TestModEngineWiringSeams#audioResetAndBackendReplacementReleaseStreamedSessionState`
or the legacy GLFW prerequisite in
`TestHczMinibossNativeRendering#allOrbitPhasesMatchRomSpriteCompositionInNativePixels`.


Focused evidence uses production/test contents committed as
`0ca56dd3b5b05197f53ccabf53c19b9fa2aad671`, following merge
`6e02693b0d23ce699c64769419d6aba8be5ff2af`. The initial 31-case lean run of
`TestMutatorRegistration,TestAnyGameSceneRegistration,TestDevelopmentPatchLoader`
reproduced three catalogue-content rejection failures and three loader errors
(`Backing patch requires content`), with zero skips. The any-game role cases and six native-service application cases otherwise passed. With the two fixes,
the focused registration/loader/service/API selection passed 170 cases, the manifest
parser passed 13, upstream PLC/audio/tail/controlled-input/S3K composition passed
305, and Typing passed 37; all had zero failures, errors and skips. Physical XML
confirmed 19 mutator-registration cases, nine any-game cases, three real loader
cases, both level-loading classes (36 and seven), 27 sections, four retained rail
cases and six pixel cases. The subsequent guard corrections below have their own affected validation.

The commands below share this Linux launch environment and ROM inputs;
`ROM_ROOT` is the absolute original ROM directory (kept machine-local).
All three files were discovered in the original root and their CRC32/SHA-1 identities
matched the repository table. All gameplay/rendering fixtures use their existing
no-device audio owners. Only the exact Typing selection removes the slow-suite tag.

```bash
ROM_ROOT=/absolute/path/to/original/rom-root
q=(env -u DISPLAY -u WAYLAND_DISPLAY JAVA_HOME=/usr/lib/jvm/java-25-openjdk LUA_BIN=/usr/bin/lua5.4
   python3 tools/testing/maven_queue.py -Dmse=off -Dopenggf.headless.gl=surfaceless-egl
   -Dsonic1.rom.path="${ROM_ROOT}/s1.gen"
   -Dsonic2.rom.path="${ROM_ROOT}/s2.gen"
   -Ds3k.rom.path="${ROM_ROOT}/s3k.gen")
"${q[@]}" '-Dtest=TestMutatorRegistration,TestAnyGameSceneRegistration,TestDevelopmentPatchLoader,TestDevelopmentPatchRewindResolver,TestDevelopmentModSource,TestDevelopmentModBoot,TestNativeRewindAdapterPublication,TestDelegatingGameModuleCoversInterface,TestModClassLoaders,TestModApiSignatureSurface,TestModApiPinPolicy,TestModApiHookPolicy,TestModSceneHost,TestSceneChatPreferences,TestModContextAndFaultBoundary,TestModManifest' test -B
"${q[@]}" '-Dtest=TestGameLoop,TestGameLoopTitleCardLifecycle,TestGameLoopTitleCardOwnership,TestGameLoopTitleCardPause,TestS3kFreshTitlePlcLoadBoundary,TestPlcFrameLifecycleCoordinator,TestPlcLifecycleDriverParity,TestSonic3kTitleCardKosQueue,TestPlayablePlacementAudioOwnership,TestNativePlayerTerrainPlacement,TestStageplayGroundSurvey,TestAudioManagerStreamedPortOwnership,TestS2FixedTailStoragePrerequisite,TestTailsTailsDirectionalAnimation,TestTailsTailsFlightSelection,TestSpriteManagerMainTailsTailsDispatch,TestTailsTailPose,TestTailsRendering,TestControlledFrameRuntime,TestControlledCourseInput,TestOwnerControllerNativeInput,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils' test -B
"${q[@]}" '-Dtest=TestTypingHedgehogSections,TestTypingHedgehogRails,TestTypingHedgehogSectionRendering' '-Dsurefire.excludedGroups=tracechaser-integration,performance-measurement,audio-reference,audio-stress,audio-local-wave,fbz-route' test -B
"${q[@]}" -Pguards test -B
```

The first command's `TestModManifest` token matched no class; the actual parser
ran separately, with the same display/JDK/Lua environment:
`python3 tools/testing/maven_queue.py --lean -Dmse=off '-Dtest=TestModManifestParser' test -B`.
The initial red run used that environment with `--lean -Dmse=off
-Dopenggf.headless.gl=surfaceless-egl` and the three-class selector above, without
ROM overrides. Preflight was
`python3 tools/testing/run_categories.py --base 94c75d8a8f2d59061e6cc01d3041e61f86f30d65 --preflight`
in the same environment; it passed prerequisites without executing tests. The queued
version probe reported Java 25.0.5.0.2. Hook safety passed 54 cases via
`python3 -m unittest tools.testing.test_release_snapshot_policy tools.testing.test_check_route_obligations`;
that invocation also reported one route-module import error. Correcting its invocation
to `python3 tools/testing/test_check_route_obligations.py` passed all 42 route-tool cases.
Guide relative links, the AGENTS/CLAUDE mirror and follow-up whitespace checks passed.


The fresh guard command above executed 800 cases on `0ca56dd3b`: four failures,
zero errors/skips. Two ratchets rejected GameLoop's combined size (277-line
`stepInternalBody` against 276; 2,375 effective class lines against 2,367).
The other failures were Typing's direct temporary-directory allocation and the
new Stageplay adapters' shared numeric steering dependency. These are Typing
integration failures, distinct from the parent's two inherited ordinary failures.

The correction extracts programmatic launch staging into the existing
`GameLoopMenuTransitions` owner, retaining the null-title check before lazy fade
acquisition, active-fade rejection, session override/callback staging, selection,
deferred exit and failure cleanup. Navigation finishes pending mod application
before relaunch admission, in the same order as before. No size budget is raised.
Six small behavior cases pin team transfer after override clearing, once-only
callback delivery, missing-title/active-fade rejection, selection/exit failure
cleanup and mod-apply/relaunch ordering. Typing's art helper registers its existing
temporary tree with `TestTempFiles` while retaining its immediate `finally` cleanup.
The Stageplay guard allows exactly `StageplayMovementIntent` to call the shared
`NativeRouteSteering` kernel and `StageplayRouteSteering` to use that kernel plus
its `Buttons`, `Settings`, `TravelSpeed` and `EndingAction` values. Document/value
checks still run first; editor/tools prohibitions and other owners are unchanged.


The repaired guard selection passed all 122 cases (87 source guard, one temp-file
guard, 34 ArchUnit), zero failures/errors/skips:
`python3 tools/testing/maven_queue.py -Dmse=off -Dopenggf.headless.gl=surfaceless-egl
'-Dtest=TestArchitecturalSourceGuard,TestNoLeakedTemporaryFiles,TestArchUnitRules'
-Pguards test -B`, with the same display/JDK/Lua environment. Both root size limits
remain byte-for-byte unchanged; only production orchestration was extracted.


The ownership corrections are committed as
`d0ed0ecb9e0b9f9cb6df090f2c86ddf326887e6f`. The affected behavioral command passed
247 cases, zero failures/errors/skips, including all six new transition cases,
shared native/Stageplay steering and the real Typing art helper:

```bash
"${q[@]}" '-Dtest=TestGameLoopMenuTransitions,TestGameLoop,TestGameLoopTitleCardOwnership,TestMasterTitleExitCoordinator,TestLaunchProfilePatchAvailability,TestTraceSessionLauncherFailureCleanup,TestModSceneHost,TestSceneChatPreferences,TestControlledFrameRuntime,TestControlledCourseInput,TestOwnerControllerNativeInput,TestNativeRouteSteering,TestStageplayNativeRouteSteering,TestTypingHedgehogHubScene,TestTypingHedgehogArtSonic1' test -B
```

These two focused reruns tested the exact runtime/test inputs of `d0ed0ecb9` before
commit. The earlier registration/loader, upstream composition and 37-case Typing
results remain attributed to `0ca56dd3b`; the later changes affect master-title
orchestration and test ownership only. No ordinary broad suite or native trace
sweep was launched by this follow-up.


Final fresh `"${q[@]}" -Pguards test -B` on committed source
`d0ed0ecb9e0b9f9cb6df090f2c86ddf326887e6f` passed **800 cases, zero failures,
errors or skips**, completing at 2026-10-25 16:47:16 UTC. Queue admission took
373 seconds; Maven reported 5m53s execution. Physical reports confirmed the repaired
87-case source guard, one temp-file guard and 34-case ArchUnit suite. Runtime,
test, POM and asset inputs remained unchanged; the final follow-up commit adds
only this evidence. Consumed worker-local Surefire and diagnostic output is removed;
no category execution run or retained validation receipt was created. The local
branch/worktree remain for parent review and integration, with no push or PR.


## Updated develop Quick Chat composition (2026-10-25)

The retained follow-up branch at `b66b446a8` merges exact develop
`c9028e88c75f8fcabec551453e05d93aee6b782b`, which advances the prior base
`94c75d8a8` through controller Quick Chat. The 16-file delta adds hosted immutable
physical input and a post-pause baseline marker, physical keyboard edges without
controller shortcut aliases, controller chooser behavior and its tests, four
GameLoop pause hooks, and additive API/documentation updates. The merge has no
textual conflicts. The signature pin is the exact union: every Typing and upstream
line is retained, with exactly three additions over the prior Typing pin and no
extra lines. Both sets of candidate API documentation remain; published pins and
the release descriptor are unchanged.

The initial affected guard command below executed 121 cases: one failure, zero
errors/skips. `TestArchitecturalSourceGuard#rootDispatchMethodsDoNotGrowBeyondCurrentBudgets`
reported `GameLoop#stepInternalBody` at 277 lines against 276. The other 86 source
checks and all 34 ArchUnit cases passed. The integration correction moves the
notification/admission predicate into existing `GameLoopPauseInput.holdPausedFrame`.
It retains both live pause reads and marks hosted input suspended even when a
paused frame step is admitted. Focus/user-pause and native admission PAUSED hooks
remain in place. Four real-host cases check the pause/frame-step matrix and the
once-only baseline marker. Neither the 276-line dispatcher budget nor the 2,367-line
class budget changes; no architecture allowance changes.

Validation is bounded to hosted/controller Quick Chat, pause/title/menu transitions,
physical and controlled input, the candidate API signature/pin and affected source/
ArchUnit guards. It does not repeat the completed 800 guards, broad smoke, all Typing
stages, or native trace sweeps. The parent's frozen `ef8d0714f` smoke recovery and its
target are outside this worktree and remain untouched.


Merge/source commit: `d4bf35286b0722c72b6b1657ec8d896117963a65`. Both successful
selections tested these exact production/test/POM/asset inputs before commit; the
following evidence commit changes only this document. The affected guards passed
**121 cases, zero failures/errors/skips** (87 source plus 34 ArchUnit), completing
at 2026-10-25 17:14:09 UTC. The focused composition passed **405 cases, zero
failures/errors/skips**, completing at 17:14:50 UTC. Physical reports confirmed
hosted-controller 34, multiplayer coordinator 39, Quick Chat six, title/pause seven
(including the four new matrix cases), menu transitions six, controlled course
input three, API signatures eleven and pin policy four, with zero skips throughout.

Exact commands (the guard command first reproduced the 277/276 failure, then
passed after the bounded correction). The runtime command reuses the `q` array
and original-ROM `ROM_ROOT` defined above; it retains the default slow-tag exclusion.

```bash
env -u DISPLAY -u WAYLAND_DISPLAY JAVA_HOME=/usr/lib/jvm/java-25-openjdk LUA_BIN=/usr/bin/lua5.4 python3 tools/testing/maven_queue.py -Dmse=off -Dopenggf.headless.gl=surfaceless-egl '-Dtest=TestArchitecturalSourceGuard,TestArchUnitRules' -Pguards test -B
"${q[@]}" '-Dtest=TestMultiplayerRaceCoordinator,TestTimeAttackQuickChat,TestHostedRunController,TestHostedRunLeadIn,TestHostedRunActCompletionWiring,TestGameLoop,TestGameLoopTitleCardPause,TestGameLoopTitleCardOwnership,TestGameLoopMenuTransitions,TestGameLoopSuspension,TestGameLoopSuspensionOwnership,TestControlledFrameRuntime,TestControlledCourseInput,TestOwnerControllerNativeInput,TestScenePhysicalInput,TestInputHandlerLogicalSnapshot,TestInputHandlerGamepadSuppression,TestModApiSignatureSurface,TestModApiPinPolicy,TestModSceneHost' test -B
```

These are focused composition and affected-guard results, not broad/full-suite or
hardware-pad qualification. The earlier 800 guards and Typing stages remain tied
to their earlier recorded source. No unrelated failures, guard limits or published
API pins were changed. Consumed worker-local Maven diagnostics are removed after
inspection; the clean branch/worktree remain for parent integration without push,
PR creation or worktree removal.

## Delivery-wide smoke and baseline attribution (2026-10-25)

The parent selected the complete change-based smoke plan against pre-task develop
`f7620e579c1a8cf7b0371f9c5a438f6a4eff5ea7`: 3,825 candidate classes in 77 ordinary
batches, using frozen production/test inputs at `ef8d0714f`. The launch environment
passed Java 25, Lua 5.4 and PowerShell preflight. The original command was:

```bash
env -u DISPLAY -u WAYLAND_DISPLAY LUA_BIN=/usr/bin/lua5.4 \
  MAVEN_ARGS=-Dopenggf.headless.gl=surfaceless-egl \
  python3 tools/testing/run_categories.py \
  --base f7620e579c1a8cf7b0371f9c5a438f6a4eff5ea7 \
  --rom-directory "${ROM_ROOT}" \
  --max-minutes 180 --run
```

The runner received SIGTERM after completing batches 1–66. The cause was not
observed; the interrupted batch 67 had no final Maven result and was not counted.
After its orphaned Maven JVM exited, a temporary continuation reused the original
full selection, preparation contract and unchanged source fingerprint. It reran
batch 67 and continued the remaining batches through the repository's worktree
lock, Maven admission, execution watchdog, report summarizer and diagnostic cleanup.
No candidates were dropped and no completed prefix was rerun. The original
execution budget was retained, conservatively charging an upper bound for the
interrupted attempt; its actual duration is unknown. Queue waiting remains
separate from execution. The newer 800-case guard result at `d0ed0ecb9`, plus the
121 affected guards at `d4bf35286`, covers the repaired integration source rather
than rerunning the stale frozen-source guard lane.

The frozen run found two inherited ordinary failures, reproduced by bounded
matched baseline commands on develop `c502c600bb4df3a411438b1cd3814466aed9a83d`:

- `TestModEngineWiringSeams#audioResetAndBackendReplacementReleaseStreamedSessionState`:
  `public synchronized void resetState() is missing beginSourceMutation()`.
  The baseline class executed 15 cases, one failure, zero errors/skips. Its test
  and entire `AudioManager` are byte-identical to the candidate; the implementation
  delegates through `sourcePublication.reset()`, which performs the mutation entry.
- `com.openggf.game.sonic3k.objects.TestHczMinibossNativeRendering#allOrbitPhasesMatchRomSpriteCompositionInNativePixels`:
  `GLFW must initialize for pixel verification`. The baseline executed one case,
  one failure, zero errors/skips, before any pixel comparison. The fixture, native
  implementation and rendering helper are byte-identical to the candidate. The
  separate Typing EGL pixel qualification above passed with nonempty native pixels.

Both baseline commands used the original main workspace without changing its
branch or source, Java 25, `env -u DISPLAY -u WAYLAND_DISPLAY -u WAYLAND`,
`LUA_BIN=/usr/bin/lua5.4`, and
`MAVEN_ARGS=-Dopenggf.headless.gl=surfaceless-egl`. They invoked
`python3 tools/testing/maven_queue.py --normal -Dmse=off -Dtest=<class> test`;
the HCZ command additionally supplied the three absolute ROM properties from the
table above. Those identities remain unchanged through develop `c9028e88c`.

The other two frozen-source failures were the registration assertions
`TestMutatorRegistration#sharedCatalogueCannotPublishGameSpecificServiceOrDecodedPatch`
and `#sharedDecoratorsRequireTypedContentAndCannotSmuggleGameSpecificRegistrations`.
A matched 10-case baseline selection on develop `94c75d8a8` passed with zero
failures/errors/skips. These were integration work, not inherited failures: the
follow-up repairs the catalogue-content boundary and replaces obsolete patch-only
negatives with supported mixed-role cases, as recorded above. The repaired
registration/loader/service/API and subsequent composition selections passed.

All 77 ordinary batches completed: **40,163 cases, 40,061 passed, four failures,
zero errors and 98 skips**, from 3,800 physical reports. The resumed tail introduced
no additional failures; all four identities and assertions are the ones attributed
above, with no omitted failure or skip records. Completed-batch execution totalled
6,660.34 seconds; this excludes queue waits, preparation and the interrupted
attempt, and is not elapsed delivery time.

The 98 skips include opt-in measurements/soaks/picture refreshes, unavailable legacy
GLFW/EGL prerequisites, an isolated OpenAL prerequisite, external Second Strike
fixture packages, local audio-reference/timeline inputs, platform/flyer eligibility
and one spin-tube capture assumption. No missing-ROM skip was reported. Dedicated
Typing course, art and final pixel selections recorded above executed without
skips. These are bounded smoke and focused results, not an exhaustive trace sweep,
hardware-pad qualification or release full-suite pass.

The frozen broad result remains red and attributed to `ef8d0714f`; it is not
relabelled as a pass on later source. Integration source `d4bf35286` retains the
verified registration repairs, upstream composition and ownership corrections.
Its latest 405-case composition and 121 affected guards pass, alongside the earlier
800-case guard run and affected checks recorded above. Only the two matched
baseline failures remain unresolved. The original category diagnostics were
consumed and acknowledged, and the temporary continuation was removed; the method
and source-attributed evidence remain here.

## Stock bosses (2026-12-18)

The owner rejected the Bosses v2 puppets after PR #943's Door 18 cut. Their motion, palette
flash and defeat did not behave like the real boss objects. The continuous courses (Green Hill
3, Final Zone, Emerald Hill 2 and Death Egg) now fight the stock boss object itself
(`GenuineBoss`). The native world keeps running through the fight. The course no longer retires
the boss family, moves the camera or teleports Sonic into a staged spot. Sonic walks right on
native input until the stock camera stops at the arena wall (or a live box is close ahead),
then coasts to a stop and is held there. Nothing about the boss is mod-drawn: its art,
animation, attacks, children, palette flash, hit sound, invulnerability, hit count, explosions
and escape all run from its routine. Selected sections and Boss Rush have no live stock boss,
so they keep the v2 puppets.

The typing layer reads the fight through `CourseControl.bosses()` (position, remaining hits and
defeat state) and `CourseControl.touchBoxes()` (boss, badnik and hazard boxes). A strike flies
to the boss's live attackable box. On arrival `CourseControl.directAttack()` arms that row, so
the native touch pass resolves the attack. Bosses that are invulnerable on that row simply
ignore it, and Robotnik laughs. Final Zone's Eggman has no touch box. He is hit by
`BossFinal_Eggman_Crush`'s solid side contact (`loc_19F50`), so a body strike follows him in
his cylinder and arrives 24 pixels off his centre on Sonic's side. The directed row then
passes both the object-control solid gate and the signed new-contact gate, so `SolidObject`
reports the side contact itself. Death Egg chains Silver Sonic (ObjAF, eight hits) and the
Death Egg Robot (twelve). After Silver Sonic, `LevEvents_DEZ_Routine1..4` (s2.asm:21698-21742)
opens the route, and Sonic walks on into the robot's arena. A dodge word appears only for a box
that is closing on his spot. Typed, Sonic hops over it or steps aside, curled, and holds
(at most 150 rows) until it has passed. A box that reaches him costs the mod's rings, with
120 rows of grace.

Rejected approaches, with evidence:

- Keeping the mod's direct camera framing. Final Zone's boss waits for the native camera at
  `BOSS_FZ_X` (0x2450), and the widescreen override held it at 0x2438, so the fight never
  started.
- Teleport staging. At Death Egg it left Sonic off screen (x 1820) while the camera stayed
  locked in Silver Sonic's room.
- A body-reach window of 64 pixels for Final Zone. Eggman's exposed positions run from
  112 pixels above Sonic's spot to just below it, so no strike was aimed.
- Arming only `blocksSolidContacts`. `isSignedObjectControlNewSolidContactRejected` still
  returned no contact for the held player (probe: geometry inside the box, `result=null`).
  With both gates open, all eight Final Zone hits landed.

The Door 18 v5 cut showed Sonic leaping at bosses that were off screen or still flashing.
His strike had aimed at the boss body whenever its touch box disappeared, which is exactly
when the boss's routine clears collision after a hit. Strikes now wait for
`CourseControl.BossState.attackReady`. For touch-hit bosses this is a live attackable
collision category (`AbstractBossInstance.acceptsPlayerAttack`). Final Zone reports
`STATE_CYLINDER_ATTACK` with `BossFinal_HitFlash` clear instead. The target must also be in
view with an 8-pixel margin. Body strikes are used only by bosses that never show a boss
touch box.

Farrell's review of the Door 18 multiplex clip rejected the dodge legs: several hops in a
row, and Sonic ending behind the boss. A dodge is now an evade on native input, like
outrunning the Death Egg Robot. `GenuineBoss.evadeLimit` runs him away from the closing box
(or the boss) toward open arena. It stops 24 pixels inside the view and 48 pixels short of
the boss when the boss lies ahead. He releases to native control through a guarded
`Course.walk`, which calls `directAttack()` on each released row so upright contact cannot
hurt him. He jumps in place only when there is less than 40 pixels of room or the threat
closes at 2 pixels a row or more, faster than his run can open a gap (Emerald Hill's drill
charge). The jump waits for the threat to arrive and holds while any touch box is over his
spot, so he lands where he took off. One dodge word opens per boss attack. `DodgeLock`
closes after an evade until `BossState.attackCycle` changes. That value comes from the boss's
own routine: by default routine and secondary routine, plus Emerald Hill's facing flipped at
`loc_2F484 (s2.asm:63732-63745)`, and the Death Egg Robot's attack index advanced at
`loc_3D640 (s2.asm:82804-82821)`. Between attacks he walks back to a fight spot 112 pixels
inside the arena edge on his own side, at least 88 pixels from the boss. The entrance now
brakes on native input to stop short of a boss that has no touch box yet, which is how he
had walked past the Death Egg Robot while Eggman boarded it.

A completed dodge word is never dropped: if Sonic is mid-strike it waits, and a walk back to
his fight spot gives way. An open word stays up until the boss's attack cycle ends, so a threat
drifting out of range does not swap it for a fresh one. A hit uses up that attack's dodge, as
an evade does. A hazard coming down from above (Final Zone's plasma) opens the word by its time
to reach his height as well as by its horizontal approach. With that, five of Final Zone's seven
plasma drops were dodged in the v5 capture, up from two. The rest of the misses are the
pacing of the stock attacks: Silver Sonic's dash, Green Hill's swing and the plasma drop give
about 27 to 60 rows from the first sign to contact, and the 60 WPM demo typist needs 40 to 70.

Farrell's review of the v5 captures traced most of the remaining hits and in-place jumps to
Sonic being pinned at an arena edge: the Death Egg left gate and the Final Zone right edge.
The v6 rework changes four things.

- **Fight spot.** It is re-picked once per boss attack cycle from the boss's position, at
  the midpoint between the boss's reach (88 pixels) and the edge margin on Sonic's side, so
  he has the same retreat room on both sides of his own position. When the boss is not in
  his way (more than 160 pixels above him or 64 below, as at Final Zone), the spot is the
  view centre. He walks back to it between attacks only. A car that passes under his jump at
  Emerald Hill turns at `loc_2F484 (s2.asm:63732-63745)`, which starts a new cycle, so he
  returns to his own side instead of staying on the far one.
- **Jet stomp.** While the robot is above the view, the dodge word is the stomp escape.
  Typed, Sonic faces the side with more view room and charges a native spindash (crouch and
  jump presses on the pad). When the robot starts its drop within 48 pixels of him, he
  releases and rolls out from under it, brakes once 104 pixels clear of the drop point, and
  walks back to a fight spot. This is the one attack he may escape to the boss's far side,
  and only while it is airborne. A game without a spindash falls back to a run.
- **Falling hazards.** A hazard above him that falls at a constant velocity (Final Zone's
  plasma, from `BossPlasma_Drop`) gets a predicted landing point. If one lands within 40
  pixels, he runs to the spot in reach that is farthest from every landing; otherwise he
  holds. Swinging hazards (the Green Hill ball) are excluded, as their path is not linear.
- **Watch, then decide.** A threat that is not yet closing (Silver Sonic's dash wind-up)
  puts him on watch. After three rows of approach he runs, or jumps if it closes faster than
  his run. A watch or a waiting jump is dropped if the threat turns away for eight rows.

Dodge words are now three letters (run, hop, zip, dip). The demo typist, which stands in for
a player in the captures, types an open dodge word at reflex pace: two or three rows a key
after a short start, and backs off a wrong one after 12 rows instead of 20. The real
player's rules are unchanged.

Counts from the v6 captures (dodge words / evades: run, jump, stomp roll / hits): Death Egg
20 / 2, 6, 6 / 6; Emerald Hill 7 / 0, 6, 0 / 3; Final Zone 9 / 6, 0, 0 / 1; Green Hill
24 / 1, 8, 0 / 0. At Death Egg, three hits are Silver Sonic and three come after a stomp roll
from the robot's next attack: its arm reaches about 144 pixels from its centre, and the
arena beside the landed robot is only about 250 pixels wide. Some typed dodge words end with
no move, when the threat turns back during the watch.

The v7 round settled the attacks Sonic cannot outrun (owner decision): he jumps them as in
the stock fights, and as soon as he lands he walks straight back to a fight spot on his side
of the boss, without waiting for its next attack cycle. Fixes from the v6 review:

- **Walk-back gives way.** A walk back stops when a box at his level comes at him
  (`walkBackGivesWay`), and that attack gets a fresh dodge word. Walking away from it already,
  he keeps going while the word is up. After a jump he waits to walk back while a threat in
  range is not moving off (Silver Sonic winding up beside him). A typed strike ready to go takes
  over from a walk back.
- **Second attacks.** Once the threat he last evaded has drawn back for eight rows, a charge
  at his level too fast to outrun gets its own word (`freshAttack`): the Death Egg Robot's
  second arm, which hit him after every stomp in v6. A watch switches to whatever is actually
  coming at him.
- **Reach and columns.** The fight spot keeps outside the furthest any box at his level has
  reached from the boss's centre (the robot's arm flies about 270 pixels out on a punch). With
  the boss overhead or below, the spot keeps 56 pixels from every column the boss has come
  through and is never reached by walking under one (`clearSpot`). A v7 probe that used the
  view centre there walked Sonic under Final Zone's top-right cylinder (`boss_fz_x+$C0`,
  `EggmanCylinder_Top`) and he was crushed.
- **No needless words.** A box moving off from him, or rising clear above him, raises no word
  (`movingOff`); a hazard coming down raises one only if its fall lands near him (`fallsNear`).
  Green Hill's ball only comes down under the ship, so its prompts fell from 24 to 7. A typed
  word whose threat turns back completes without a move and does not use up the attack's
  dodge. A probe that bounded each limb by where it had been seen at his height was rejected:
  it hid Silver Sonic's dash and the Emerald Hill drill before their first approach.
- **Before the fight.** A typed strike waiting for the boss's attack window no longer holds
  him where Emerald Hill's car lands beside him, and a strike waits while a charge would reach
  him before it is back (`arrivesFirst`).

Counts from the v7 captures (dodge words / evades: run, jump, stomp roll / hits), v6 in
brackets: Death Egg 26 / 1, 16, 6 / 2 (6); Emerald Hill 13 / 0, 12, 0 / 1 (3); Final Zone
11 / 11, 0, 0 / 0 (1); Green Hill 7 / 0, 6, 0 / 0 (0). The two Death Egg hits are Silver
Sonic dashes that start while Sonic is moving 60 pixels from it: the word opens when the dash
starts, 4 to 16 rows before contact, faster than the demo typist. The Emerald Hill hit follows
a jump taken while he was still sliding from a walk.

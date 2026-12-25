# Boss Rush: Design

**Date:** 2026-12-06
**Status:** Design, pre-implementation. It records the owner's decisions from the 2026-12-06
design session and a consultation with three models (Gemini 4 Neon, Claude Fable 5.2 and
GPT-6.2 Astra). Implementation starts after the next usage reset, around 2026-12-10.
**Builds on:** the bundled Time Attack mod (`racing/`, [racing/README.md](../../../racing/README.md))
and [title entries and gameplay runs](../../modding/guides/gameplay-runs.md).
**Base:** develop `988b927d40`.

## 1. Overview

Boss Rush is a built-in mode in which the player fights the bosses of one game, a chosen set of
games, or all four (Sonic 1, Sonic 2, Sonic CD and Sonic 3 & Knuckles), back to back, against a
clock. It ships as a **bundled mod**, like Time Attack, so the engine gains only reusable,
game-owned services and Mod API surface; menus, rules, splits and records stay in the mod.

The headline feature is **no loading between bosses**. After the killing hit the player runs
onto a flat runway made from the stage's own ground, the parallax crossfades to the next zone
and the next boss's arena arrives without a fade to black. The runway doubles as the
refreshment area.

Accuracy still governs the fights themselves. Each boss starts in the state the shipped game
would give it and runs its own ROM behaviour; the runway, crossfade, rest stop and loadout rules
are the mode's own presentation and rules around those fights.

## 2. Owner decisions

These were decided on 2026-12-06 and are not open questions.

| Area | Decision |
|---|---|
| Packaging | Bundled mod, like Time Attack, to keep the engine uncluttered. |
| Scope | One game, a selected set of games, or all combined. |
| Starting rings | 3 by default; configurable from 0 to 50. |
| Lives | 3 by default; configurable from none to 99. Losing a life either retries the current boss or restarts the run (configurable). |
| Character | Pick a character, including mod characters where mods are enabled. |
| Transitions | No loading: runway, parallax crossfade, seamless arrival at the next arena (§6). A priority: it ships in the MVP (§9). |
| Clock | Frozen during the transition. Each boss's clock starts when its arena triggers (the native start: music fade, screen lock) and stops on the killing hit. |
| Carry-over | Rings and shield carry over between bosses. |
| Final boss | Option **Carry into Final Boss**: None, Rings, Shield or All. Default All. |
| Doomsday | Entering Doomsday raises rings to 50 if the player has fewer; it never adds rings at or above 50. In Ring Horde the floor is 10. This is a mode rule: the ROM's Death Egg hand-off instead adds 50 and sets Super, `loc_8160A (sonic3k.asm:173380-173389)`. |
| Shields | Each game's own shields. The player picks which one at the rest stop. S1, S2 and Sonic CD rest stops offer the plain shield and 3 rings. |
| Moveset | Chosen once at the start and kept for the whole run (§8): **Native** (each game's own) or one game's moveset borrowed into every game through the existing donor path. The default is the S3K moveset, so S3K elemental shields are available in S1, S2 and Sonic CD. |
| Order | An option: **Ordered** (each game's bosses in its own order, game by game) or **Cross-game collation**, which interleaves the games by how far through each game a boss falls (for example GHZ3, EHZ2, AIZ1, AIZ2), so difficulty rises across the whole run instead of resetting at each game. Proposed by James Johnstone on 2026-12-06. |
| Rest stop | Both a playable rest room (a break; break a monitor to take the shield you want) and a menu card. The clock is paused. |
| Rest stop supplies | A configuration option: **Restock** (every rest stop offers its full supplies) or **Shared stock** (one stock for the whole run; rings and items taken are gone from every later rest stop, and what is left stays available). |
| Score modes | **Time Attack** (default) and **Ring Horde**: start with 100 rings; each hit scatters 25 (configurable); rings kept at the end are the score. |

## 3. What already exists

From reading develop `988b927d40`:

- **Runs.** `RunSpec`, `RunArea`, `GameplayRunPolicy` and the run host
  ([gameplay-runs.md](../../modding/guides/gameplay-runs.md)) launch stock, non-saving runs in all
  four games, fence part of an act, skip zone intros, restart fast after a death, hold controls,
  show the host's own clock in the HUD (`RunHandle.setHudTime`) and chain launches behind black.
- **Killing hit.** S1 and S2 bosses share `AbstractBossInstance` (S1 through
  `AbstractS1EggmanBossInstance`); its `triggerDefeat`/`commitDefeat` path is one place to raise a
  defeat signal for both games. In S3K 18 boss classes use the base; Sonic CD bosses do not.
- **Arena trigger.** `GameStateManager` tracks the ROM's `Current_Boss_ID` (S1/S2) and
  `Boss_flag` (S3K) as `currentBossId`. Its documentation records the per-game clearing rules.
- **Act completion.** `HostedRunController` derives completion only from
  `isEndOfLevelActive() || isActCompletionSignalActive()` (line 464): signposts, prisons and
  capsules. Finales without a tally never complete.
- **Seamless loads.** `SeamlessLevelTransitionRequest` (`RELOAD_TARGET_LEVEL`, part of the Mod
  API) installs another zone or act in place. `PreparableLevelLoader` builds the next level off
  the frame thread; only S3K implements it (`Sonic3k.prepareLevelBuild`/`installPreparedLevel`).
- **Game switches.** `SceneRunLauncher` creates a fresh stock module for each run behind a fade
  to black. There is no load-free game switch.
- **Characters.** `SceneRunLauncher` rejects any character that is not a stock character of the
  run's game.
- **Donation.** `CrossGameRuleComposer` gives a host the donor's elemental shields, insta-shield,
  spin dash and flight together; `CrossGameFeatureProvider.getDonorShieldFactory` supplies the
  donor's shield objects. Sonic CD donation works both ways (PR #598): Sonic CD takes the S3K
  donor for Super forms and Data Select. Elemental shields in a Sonic CD host are not yet verified.
- **Recording.** One Time Attack input recording is capped at 36,000 frames (ten minutes,
  [racing/README.md](../../../racing/README.md)).

## 4. Consultation summary

All three consultants agreed on:

- A bundled mod over two engine prerequisites: a **per-game encounter catalogue** (each boss's
  entry state before its camera lock, its finish signal, tier and permitted characters) and a
  **boss-defeated signal**.
- The biggest risk is entry state. `RunArea` places the player and fences the camera while the
  act's own level events keep running. For example, `Sonic2DEZEvents` routine 2 waits for Silver
  Sonic's defeat before the Death Egg Robot's routines can run, so entry straight at the robot
  stalls. Each encounter must be qualified from a cold launch and after a death.
- Splits end on the game's own confirmation of the killing hit, never an inferred one. Title
  cards, escapes, capsules and tallies are cut.
- Dying must not refill supplies or erase a slow split.
- Per-encounter recording and verification, since a full rush exceeds the recording cap.
- Boss tiers: **Mini, Zone, Final, Special**. Metal Sonic's race, Death Egg Zone 2's chase and
  Sandopolis 1's guardian are Special. All four games total roughly 55 encounters.
- Mod characters run in an opt-in lane and count only for local records.
- Leaderboards split only by game scope, boss set, stock character and a named, versioned preset.

Additions adopted for the milestones: single-boss practice; splits, gold splits and sum of best;
a fight card before the run; a result for failed runs; no-hit medals; a round card in place of
the title card; seeded daily or weekly orders; a ghost per boss starting at that boss's arena
trigger; race rooms over the Time Attack lobby.

## 5. Rules detail

This section proposes the detail around the §2 decisions. Where it goes beyond §2 (the death
cost, "none" lives, Ring Horde's rest stops), it is a proposal for the owner to confirm.

### Encounters

An encounter is one entry in a game's catalogue: an entry state, a start trigger (the native
arena start), a finish (the killing hit, or for Special encounters the native resolution, such as
crossing Metal Sonic's finish line), a tier and its permitted characters. Linked fights, such as
S2 Death Egg's Silver Sonic and Death Egg Robot, are separate encounters with separate splits and
the same retry point. Character routes are explicit: Knuckles-only encounters have their own
entries, and Sonic CD Good and Bad Future bosses are named variants.

### Clock and splits

Each encounter's split runs from its arena trigger to the killing hit. The clock is paused on
the runway, in rest stops and during deaths' reload. Time lost in failed attempts stays in the
total.

### Lives and retry

The mod keeps the life count. **Retry boss** restarts the current encounter with the supplies
it was entered with. **Restart run** returns to the first encounter with the starting supplies.
A hit with no rings is a death, as in the games. Without lives, the first death ends the run.

### Supplies

Rings and shield carry over. Rest stops top up as configured. **Carry into Final Boss** decides
what reaches the last encounter. The Doomsday floor applies after carry-over. With the default
ruleset, an S3K elemental shield carried into S1, S2 or Sonic CD stays elemental (§8); with
donation off it becomes the plain shield.

### Ring Horde

Start with 100 rings. A hit scatters 25 (configurable) rather than all of them. The scattered
rings stay collectable for the usual lifetime. A shield absorbs a hit with no loss. Rest stops
grant shields only, so they do not inflate the score. Super forms drain rings as in the games.
Equal scores are broken by time. Ring Horde has its own boards.

## 6. Seamless transitions

1. The killing hit stops the split and freezes the clock. The player keeps control.
2. The player runs onto a **treadmill runway**: a looping flat floor of the outgoing zone's ground
   while the camera follows and the background scrolls. This hides the next level's build.
3. The outgoing background crossfades to the next zone's. This is a presentation crossfade of the
   rendered layers in the mod's draw layer, not a blend of two simulated levels.
4. The floor changes offscreen, and the next level installs on one frame through the prepared
   load, keeping the player's speed. The player arrives just before the encounter's camera-lock
   trigger, and the native level events take over.
5. At a rest stop the runway opens into the rest room (§7) first.

Seamless switching is a priority and ships in the MVP (§9), in Sonic 2. The generic seamless
executor can already reload an S2 level in place: with no prepared build,
`LevelManager.loadLevelData` falls back to the game's synchronous `loadLevel` on the install
frame, so S2 can switch without a fade today, at the cost of a load hitch on that frame. The MVP
adds an S2 `PreparableLevelLoader` to remove the hitch. S3K's loader already exists, so S3K
encounters get seamless switching as they join the catalogue. S1 and Sonic CD need loaders
(M5) and fade until then. A change of game keeps a fade to black until cross-game seamless
handoff (M8) exists.

## 7. Rest stops

A rest stop is a playable rest room on the runway with monitors for the shields the current
ruleset allows, plus a menu card showing splits, the next encounter and the carried supplies. The
card's **Continue** skips the room. The clock is paused throughout. In an Ordered run, rest
stops appear at tier boundaries and game changes. In a Cross-game collation run the game changes
at almost every boss, so rest stops follow rounds of encounters instead. The default grant is 3 rings and a shield of the player's choice.

The **Rest stop supplies** option decides whether that grant renews. With **Restock**, every
rest stop offers its full supplies. With **Shared stock**, all rest stops in the Sonic 2 mod
draw from a single pool of ten rings and three plain shields for the run, regardless of its
length. The card shows the remaining stock. Each ring take grants up to three rings, and the
player can take rings repeatedly at the same stop. A shield take grants one plain shield when
the player has no shield equipped. Unavailable choices stay visible in grey, and **Continue**
starts selected.

**Retry boss** restores the stock as it was on arrival at the current encounter, alongside
the player's entry supplies. **Restart run** refills the pool. Shared stock lets the player
save supplies for the finales.

## 8. Moveset option

The player commits to one moveset at the start, so a mixed-game run does not swap moves at each
game change. The option maps to the existing **Borrow from** donation, applied to every game in
the run: the chosen game's sprites, moves and sounds are borrowed into the others, and that game
itself plays natively. Each game keeps its own physics and objects. **Native** turns donation
off, so each game plays with its own moveset.

The default is the S3K moveset. S1, S2 and Sonic CD runs then take S3K as the donor, so elemental
shields exist there. The S3K donor also brings the S3K spin dash, insta-shield and Tails' flight. S1 and S2 monitors have no elemental subtypes, so the shield is chosen at
the menu card or from donor S3K monitors in the rest room. Boss Rush runs are stock runs, so
donation must become expressible in a run's policy and fingerprint.

## 9. Delivery plan

### MVP: seamless Sonic 2 Boss Rush (medium effort, bounded risk)

The owner made seamless switching an MVP priority on 2026-12-06. That raises the MVP from low to
medium effort; the risky part is built first, behind a kill condition, so the risk stays
bounded.

Sonic 2 is still the cheapest catalogue: every S2 boss uses `AbstractBossInstance`,
`currentBossId` gives the arena trigger, and each zone boss from EHZ to MTZ ends at an egg prison
that the existing completion signal detects. It is also a short step to seamless: the generic
executor already reloads S2 in place with a synchronous fallback (§6).

Build order:

1. **Seamless spike.** In a headless test, chain the EHZ boss into the CPZ boss through
   `RELOAD_TARGET_LEVEL`. Check that the player keeps speed, rings and shield, that the camera and
   level events are clean, and that the player arrives before CPZ's camera-lock trigger. Measure
   the install frame's cost. **Kill condition:** if S2 cannot arrive in a clean state through the
   generic path (level events, objects, palette or music left from the previous zone), the MVP
   ships with fades and seamless moves back to M5. The spike decides this before any other MVP
   work starts.
2. **S2 prepared loads.** `PreparableLevelLoader` for `Sonic2`: build `Sonic2Level` from the ROM
   off the frame thread and publish its graphics on the install frame. A missed or mismatched
   build takes the synchronous path. A test compares a prepared install with a synchronous load
   for every MVP level.
3. **Runway and crossfade.** The treadmill runway on the outgoing zone's ground, the background
   crossfade in the mod's draw layer and the install before the next arena trigger (§6). The
   clock stays frozen throughout.
4. **Encounters.** The 8 S2 zone bosses EHZ to MTZ, each qualified by a headless test for a
   seamless arrival, a cold load and a retry after a death. A boss whose seamless arrival does
   not qualify uses a fade; one that does not enter cleanly at all is deferred to M1.
5. **Rules and UI.** Bundled mod scaffold (Extras entry, settings, results screen); S2 stock
   characters only; read-only `bossArenaActive` and `bossDefeated` signals in `RunStep` and a
   small loadout API to set rings and shield at encounter start and read them at its end; lives
   in the mod; the rest stop as a menu card over the runway (plain shield and 3 rings); splits
   HUD, results screen and local personal bests. No leaderboard.

The main risk is the shared level-loading path, which S3K's own seamless transitions also use.
Changes there keep `TestS3kAiz1SkipHeadless` and `TestSonic3kLevelLoading` green and run
change-based smoke.

### Milestones

Each milestone is sized to medium effort and medium risk.

| # | Milestone | Contents | Main risk |
|---|---|---|---|
| M1 | S1 and the rest of S2, basic UI | S1 bosses (Labyrinth 3's chase as Special, Scrap Brain 2's cutscene, Final Zone); S2 Wing Fortress and Death Egg (DEZ event entry state); tiers; game selection; chronological order; single-boss practice, fight card, round card | Finales without a tally; level events that stall on direct entry |
| M2 | S3K part 1 (AIZ to LBZ) | S3 bosses and minibosses, including act 1 bosses that appear only after the act-2 data reload; seamless switching on S3K's existing prepared loader; elemental shield choice at the card; Knuckles route encounters | Defeat signals for boss families off the shared base |
| M3 | S3K part 2 (MHZ to DDZ) | S&K bosses, the Lava Reef boss act, Hidden Palace, both Sky Sanctuary acts, Death Egg 2, Doomsday with the 50-ring floor, Carry into Final Boss | Finale entry state; forced Super; finales without a tally |
| M4 | Sonic CD and all four combined | CD bosses, Good/Bad Future variants, Metal Sonic's race as Special; combined runs with a fade between games; Cross-game collation; per-game character rules; the moveset option in stock runs; elemental shields verified in a CD host | No shared CD boss base; donor inside stock runs |
| M5 | Seamless in S1 and Sonic CD; rest room | `PreparableLevelLoader` for S1 and Sonic CD; the playable rest room on the runway in every game | Core level-loading and rewind paths; Sonic CD's disc-backed stage loads |
| M6 | Score modes and characters | Ring Horde (partial ring-loss hook, Doomsday 10-ring floor); no-hit medals; gold splits, sum of best, failed-run results, per-boss stats; mod-character lane (local records) | Partial ring loss in hurt handling; mod characters in runs |
| M7 | Ranked play | Per-encounter recording and verification, versioned presets, leaderboards, per-boss ghosts, rooms, seeded daily/weekly orders | Chaining the verifier across encounters and games |
| M8 (stretch) | Seamless across games | Prepare the next game's module, level and sound driver in the background; switch on one frame with an audio crossfade | No load-free game switch exists |

M1 to M4 extend the catalogue and can run in any order after the MVP. S2 and S3K encounters
arrive seamlessly as they are added; S1 and Sonic CD encounters fade until M5, which needs their
catalogue entry points before each camera lock. M7 follows M6 so the ruleset is settled. M8 needs
M4 and M5.

## 10. Open questions

- The ranked presets' exact names and contents (Standard and Purist were suggested).
- Whether donation-off runs get their own stock boards or count as Custom.
- Rest stop frequency (every three or four encounters was suggested) and whether the playable
  room has a time cap.
- The default **Order**. Cross-game collation changes game at almost every boss, so until M8 it
  fades to black at almost every transition. That raises M8's priority if it becomes the default.
- Whether Cross-game collation is ranked, and how bosses are placed when the games have different
  numbers of zones (by fraction of the game, with finales grouped last, is the proposal).
- The long-term default for **Rest stop supplies** (the Sonic 2 mod defaults to Restock) and
  whether Shared stock is a ranked preset rule.

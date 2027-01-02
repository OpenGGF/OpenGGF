# Per-Game Rule Placement

Use this guide when adding or moving a Sonic 1, Sonic 2, Sonic 3&K or Sonic CD behavior divergence. The goal is to choose the smallest accurate owner instead of adding another broad rule bag.

This guide describes the ownership model for per-game rule gates. Game-wide shared runtime gates should use the narrowest typed `GameRules` record.

## Who owns the rules

`GameModule.getPolicies()` is the only owner of game-wide behavioural rules. It returns
the immutable `GamePolicies` record, whose `rules()` component is the module's
`GameRules`. Physics providers supply tuning profiles and water/speed-shoes modifiers
only; audio profiles, art providers and other runtime components never supply policy.
Policies hold no factories, callbacks or session state. Consumers read the narrow
group they use (`module.getPolicies().rules().ring()`) and never store or pass the
`GamePolicies` aggregate; only composition code names that type. A patch that ships a
different rule overrides `getPolicies()` on its `DelegatingGameModule`. Cross-game
presets use `CrossGamePolicyComposer.donatePlayerCapabilities` to import the
`DonorCapabilities`-listed player abilities. A custom team uses
`CrossGamePolicyComposer.donateSelected` once per launch slot. The move source
supplies character abilities, with separate choices for the charge model and
Insta-Shield. A speed choice supplies `inputAlwaysCapsGroundSpeed` and
`air.airSuperspeedPreserved`. Steering supplies `air.rollJumpKeepsAirControl`.
Automatic speed follows the host except that Sonic's borrowed timed charge
moves bring their ground rule through `donateGroundSpeed` in presets and
custom teams. Published runs keep host defaults and ground-only overrides. The host
retains the other movement fields, collision, camera, objects, progression
and audio rules. A sound choice routes a player's cues to a source bank.
It does not change the host's mixer policy.

`DonationPlan` keeps the original roster order. `GameplayTeamBootstrap`
binds each sprite to its slot at construction so Heroes switches and rewind
keep duplicate characters distinct. The provider shares loaded media per
source. Sprite art, abilities and sound each resolve through the slot,
independently of which team member currently has control.
`TestGamePolicyArchitectureGuard` enforces these boundaries. The
[game policies design](designs/2026-11-15-game-policies.md) records the shape, the
caller migration and the planned audio-rules component. Provider, profile, registry, zone, and object-local ownership rules apply when they are the smaller accurate owner. Do not add broad feature-set bags as a parallel rule source.

## Decision Tree

1. If the behavior is data, art, mappings, DPLC, PLC, animation script, palette data, or ROM asset availability, use the existing data loader, art provider, donor capability, or ROM offset provider. Do not add a `GameRules` field.
2. If the behavior is zone-local or event-local, use `ZoneFeatureProvider`, `ZoneRuntimeState`, zone event handlers, or an existing runtime registry. Do not add a game-wide rule unless the same ROM rule applies across the game.
3. If the behavior belongs to one object family, use an object profile, object-local hook, or shared object execution profile. Do not add a game-wide rule for one object family.
4. If the behavior is character ability availability or cross-game donation, use `PlayerCapabilityRules` or current `DonorCapabilities`, as appropriate. Keep the two explicit shared movement choices above separate from ability selection.
5. If the behavior is shared runtime logic that differs by game across broad systems, target the narrowest `GameRules` record consumed by that system:
   - `PlayerMovementRules`: movement, roll, slope, jump, control, and boundary movement rules.
     Landing animation writes belong to its `PlayerLandingRules` group, including
     the native spindash Walk-write gate. The unpublished 0.7 candidate retains
     the flat constructor/accessor for compatibility; record components use the
     nested landing group.
   - `CollisionRules`: collision model, terrain probe, wall-push, platform contact, and collision ordering.
   - `PlayerAnimationRules`: animation-state divergences tied to shared player animation logic.
   - `CameraRules`: camera scroll, wrap, visibility, and tracking rules.
   - `RingRules`: placed/lost ring collision, collection, cadence, attraction, and ring object model rules.
   - `ObjectInteractionRules`: solid object, touch response, boss hit, respawn table, and object execution ordering.
   - `SidekickCpuRules`: CPU sidekick follow, panic, despawn, catch-up, and death flow.
   - `PowerUpRules`: timer cadence, fixed power-up object slots, and shield/invincibility/speed-shoes support details.
   - `DrowningBubbleRules`: drowning countdown and mouth-bubble cadence rules.
   - `PaletteWhiteFadeModel`: host-wide white-fade presentation and native component cadence;
     S1/S2 retain the overlay model and S3K uses CRAM steps. Donor character rules do not replace it.
     The owning ROM loops, cross-game values and publication/rewind checks are recorded in the
     [ending lifecycle decision](designs/2026-10-13-s3k-ending-lifecycle.md#native-white-palette-fade-owner-decision--2026-10-17-root).
6. If no existing owner fits, stop and add an architecture note before adding a new rule group. A new
   `GamePolicies` category (beside `rules`) needs the same note and a guard update; never add a
   module-level record of switches or a `*Features`/`*FeatureSet` bag.

## Admission Checklist

Every new per-game divergence must document:

- ROM evidence: disassembly location or trace-observed ROM state.
- Scope: game-wide, character-wide, object-family, zone-local, or data/provider-owned.
- Owner: exact rule record, provider, profile, or registry.
- Boundary rationale: why this owner is the smallest accurate owner, and why narrower object/zone/provider owners do or do not apply.
- Cross-game value table: Sonic 1, Sonic 2, Sonic 3&K and, where it reads the rule, Sonic CD values.
- Verification: focused unit test, trace replay, or explicit reason trace coverage is not applicable.

## Sonic CD placement

Sonic CD's level engine is Sonic 1's with additions, so its owners start from
Sonic 1's and record only routine-level differences:

- **Game-wide:** `game/soniccd/player/SonicCdRules` builds `GameRules` from
  `GameRules.SONIC_1`, changing a component only where the CD routine differs
  (each change cites the CD routine). New components it needs go in the
  narrowest existing record with a value for every game.
- **Per stage or zone:** every stage program carries its own engine copy;
  `tools/soniccd/variant_census.py` lists the real differences, and each
  becomes a `CdZoneFragment` entry (scroll, palette, tiles, water, events,
  player hooks) or catalogue data, never a stage or zone name test in shared
  code.
- **Player call sites:** `PlayerStageRoutines` on the physics provider, one
  method per native call site in the player routine.
- **Level data shape:** interfaces in `game.internal` that the loaded `CdLevel`
  implements (collision windows, loop chunks, vertical wrap).
- **Engine-wide execution order or object model:** `game.internal` services
  returned from `SonicCdGameModule.getGameService` (spawner order, stored
  layout order, the re-evaluating solid routine, the object-drawn HUD).
- **Objects:** one class per object, registered by its owner's fragment
  (`common`, `shared`, a zone, or an act 3 boss), resolved by stage.

The [engine map](engine-map.md#sonic-cd-module-and-shared-seams) lists every
shared seam and what selects it.

## Review Rules

- Prefer provider/profile ownership when a divergence is not shared runtime behavior.
- Prefer a new narrow rule group over growing an unrelated rule record.
- Do not add raw game-name branches in shared runtime code: neither `GameId` comparisons (the
  architectural source guard) nor game-code strings such as `"s3k"` or stock-module `instanceof`
  in `level`, `sprites`, `physics`, `camera`, `timer`, `graphics`, `game.rules` or `audio`
  (`TestGamePolicyArchitectureGuard`).
- `game.internal.StandingInputPolicy`, supplied by the host module service, owns the standing Move tail's controller
  precedence: S1/S2/KiS2 are Up-first, S3K is Down-first, and donor composition
  retains the host value. It is independent of the later low-speed Roll Duck
  write described by `movingCrouchThreshold`. This internal immutable composition
  preserves the existing public three-component record and API signature pin. See the
  [ground-owner evidence](audits/trace/2026-10-29-knuckles-return-animation.md#native-ordering-and-semantic-owner).
- `PlayerAirMovementRules.glideFloorContactPrecedesWallGrab` selects the native
  response to simultaneous glide contacts: S3K checks floor before wall grab,
  while KiS2 checks wall grab first. This policy is independent of temporary
  collision radii. The original four-argument candidate constructor retains its
  wall-first default; game providers select the explicit policy.
- Do not add broad feature-set bags or compatibility bridges as a parallel rule source.
- Do not raise rule-record component-count guard thresholds without architecture review.
- `CollisionRules` currently has 19 record components, including the nested
  `AirCollisionRules air` component. Air behavior lives in that nested record;
  there are no synchronized flat air-field aliases in the current source/signature
  contract. A component-count guard ceiling is an upper bound, not the current
  shape or permission to refill removed slots. Keep new gates with the smallest
  accurate owner and review any decomposition or added field.
- These records remain part of the unpublished Mod API 0.7 candidate. A surface
  change needs recursive-inventory review and an updated normalized candidate
  signature pin under the [compatibility policy](mod-api-compatibility.md).
  Candidate mutability is not an exemption from those checks; after publication,
  incompatible changes also need a deliberate compatibility transition. The
  [release descriptor](../../mod-api-release-policy.properties) remains the sole
  version/publication authority.

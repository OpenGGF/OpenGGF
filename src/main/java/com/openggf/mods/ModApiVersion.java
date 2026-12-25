package com.openggf.mods;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

public final class ModApiVersion {
    // DISPLAY_JAPANESE_GRAPHICS is an engine-only preference outside the candidate API.
    // Candidate 0.7 exposes CameraRules.NATIVE_SPRITE_WINDOW_HEIGHT for render-flag eligibility.
    // Candidate 0.7 moves playback modes and SMPS fade timing from GameAudioProfile to GamePolicies.audio().
    // Candidate 0.7 adds saved CD launch-profile preferences for cartridge donor hosting.
    // Candidate 0.7 appends CharacterPresentation.Host.SCD and the optional CanonicalAnimation.PEELOUT sheet key.
    // Candidate 0.7 appends 12 S3K/CD CanonicalAnimation entries (GLIDE through BOOSTER) after HOMING_DIVE_DOWN.
    // Candidate 0.7 includes final-plane pilot banks with per-frame binary native clear masks.
    // Candidate 0.7: race observations/events/monitor policy are game.arena-owned.
    // Rebuild matching creator artifacts after this intentional package migration.
    /**
     * Hosted acts expose player motion, object control, powered forms and optional body and signpost art.
     * RunHandle.boostPlayer requests a rolling attack. RunHost.onSpikeBreak reports spike impacts.
     * SceneAudio can mix generated cues. SceneMusicPlayer.setPartEcho adds an optional bounded echo on the
     * selected part (the single post-freeze exception approved on 22 December).
     * Level-context NativeLettering draws the host's ROM menu, title-card and HUD fonts on overlay canvases.
     * NativeLettering.load(SceneRomArt, Face) gives mod scenes those faces; Sonic 3 & Knuckles supplies all four.
     * Stageplay dialogue skins may choose an engine-owned DialogueFont (scene font, S2 or S3K menu lettering).
     * PixelCanvas text and textWidth draw every host script; SceneCanvas.textHeight gives the line pitch of taller scripts.
     * Optional final-orientation stage drawings preserve native selectors, timing, priority and fades.
     * Racing round configs carry a room's arena lap total, and validation profiles scale swap budgets by it.
     * PowerUpRules.invincibilityTimerDecimation (8 in S3K) extends the unpublished candidate.
     * The appended OBJECT_SLOT_CAPACITY preference extends the unpublished candidate.
     * Appended WIDESCREEN_DRAW_MODE and WIDESCREEN_DORMANT_STYLE preferences extend the unpublished candidate.
     * Sidekick-owned S2/S3K Tornado cockpit crops and explicit solo companion banks extend the unpublished candidate.
     * Solo companion search photos, both S3K cockpit seats, the mid-size S3K Tornado's rider and cockpit head, and
     * the partner's seat on the final S3 graphics card extend the unpublished candidate.
     * Optional S3K Competition player/record portrait surfaces extend the unpublished candidate.
     * Optional per-host title mascot banks include hotspots, independent palettes and plane masks.
     * Title mascot pairs may exchange native S2 presentation slots without moving paths.
     * Title plane masks select native opaque or transparent replacement indices per owned pixel.
     * Optional per-host normal/powered 32x32 reel portraits extend the unpublished candidate.
     * S3K Competition miniature body/tail surfaces extend indexed presentation frames.
     * Host-independent powered canonical-script addresses support creator flight/transform cycles.
     * Optional per-form powered GGFP banks and explicit normal aliases extend the unpublished candidate.
     * Host-aware character presentation suppliers extend the unpublished 0.7 candidate.
     * Optional directional canonical homing strike sheet keys extend this same 0.7 candidate.
     * The beta-flight mutator policy (with its fixedSteering and superJump components) and capability (BETA_FLIGHT) are appended to the 0.7 candidate.
     * Starting-state (rings/time/score/lives) and ring hunger mutator policies and capabilities
     * extend the unpublished candidate.
     * Creator strike trail colours (StrikeTrailStyle), per-form powered particles and emitters
     * (PoweredEffects) and the powered-tier query extend the unpublished candidate.
     * Current unpublished compiled-mod API candidate, including the grouped landing animation rule,
     * saved rewind budget scope,
     * allowance and stage/life-loss controls, plus the saved sprite scanline-limit
     * presentation preference and BCP 47 host-interface
     * UI_LANGUAGE preference, detached CPU-only title-preview providers and their RGBA
     * image/animation sequence contract, run-scoped native HUD profiles,
     * overlay HUD-origin measurement, and native decoded
     * factory binding, owned additive placements and original-ring retention on class-preserving levels,
     * shared creator menu chrome/theme and checkpoint-aware auxiliary presentation collections,
     * bounded S3K boss/special/bonus-stage difficulty policies, and native-owned
     * invitation, brittle-support and finite HCZ/MGZ/CNZ/ICZ/LBZ presets,
     * plus native MHZ wind, LRZ echo-jet, FBZ extra-beat and SOZ light/ghost recipes.
     * Native HPZ feints, an SSZ Metropolis extra pair, DEZ alert guards and a
     * Doomsday delayed tail missile are finite unactivated campaign ingredients.
     * The opt-in DISPLAY_INTERPOLATION preference and DISPLAY_INTERPOLATION_TOGGLE_KEY
     * shortcut extend this unpublished candidate.
     * A module may request that same render-only blend for its own fractional
     * gameplayStepsPerFrame budget and report the leftover hundredths of a tick.
     * EngineOnly members, initially ambient singleton accessors, are excluded from the
     * supported surface; attributed source and bytecode consumption use the same contract.
     * The 0.7 candidate also includes
     * live window mode and display scaling preferences, configurable widescreen HUD anchoring,
     * widescreen presentation, KiS2 movement/touch/checkpoint/menu handoff contracts,
     * deferred SMPS header construction, explicit dynamic solid-contact rewind binding,
     * opt-in whole-game presentation pacing, modal level input ownership, controlled level admission and opaque
     * course checkpoints, semantic native impulses, logical menu pointers, and read-only
     * ROM-backed value scenes, held idle poses, controller-owned rewind presentation values
     * and per-player button prompt labels derived from live bindings, which scenes read for
     * player 1's keyboard or pad (SceneContext.buttonLabel). Controlled
     * entry fade admission reports whether it advanced; checkpoint readiness includes
     * the native released title overlay's completion. Bounded scene replay and
     * session-owned actual-PCM recording support creator rewind without giving
     * it developer-history or sound-driver restore ownership. Mixed-ROM startup
     * scenes expose supplied-game art, immutable timestamped physical input and
     * bounded semantic ROM music with consumed-sample playback, section parts,
     * and bounded pitch-gliding ROM-part cues that preserve the song clock.
     * Run hosts receive frame-stable physical input with controller enablement respected
     * and an explicit input baseline boundary after pause.
     * Boot-prepared typed mutators declare independent action/option scopes,
     * immutable gravity/Stealth, scatter, fixed or ring-scaled head-presentation with
     * independent player/sidekick/badnik/boss targets, grouped checkboxes and declarative
     * retired-choice preference migration, semantic placement,
     * checkpoint, ring-award, stage-entry, defeat-knockback and pacing policies;
     * explicit assembly causes and common
     * modal configuration presentation. Air movement rules independently select native
     * glide floor/wall response priority; the original air-rule constructor keeps its
     * wall-first default. The unpublished candidate remains 0.7.0.
     * Detached scene backgrounds reuse stock scanline scroll handlers with independent state.
     * Owner-derived bounded native S2/S3K placement plans retain explicit native
     * rings and add local registered objects and bounded native recovery rings without
     * replacing native level owners.
     * Native encounters can opt into controlled player input, bounded fresh-entry
     * centre coordinates and launch-boundary no-save isolation. A query-only
     * native entry-art gate includes deferred submissions and owner consumption.
     * Full-song and selected-part synthesis expose cancellable host jobs with
     * progress, a ten-minute duration cap and a 256 MiB stereo PCM budget.
     * Scene audio also starts supplied-ROM music live, preserving native intros/loops
     * with bounded packet buffering and scene-owned stop/fade/close lifetime.
     * Stageplay documents (version 9) carry frozen physical controller input tracks bound to
     * Puppet actors' lanes; a covered interval reads only those rows, never commands.
     * Stageplay documents (version 10) add PlayerMode/PlayerModeKey switches on PuppetTrack
     * (Live players may be Posed between keys), PuppetStatus.POSED, playerModeAt and
     * PREVIOUS_VERSION; version 9 documents still decode with no switches.
     * Scene-owned direct peer text messaging is asynchronous and bounded, with
     * socket/thread ownership and lifetime kept in the engine.
     * Scene clipboard writes consume bounded foreground user activation, and owner-bounded
     * focus-loss callbacks invalidate revealed text even while scene updates are paused.
     * Unicode display names (NameFont, DisplayNames, typed scene text), player looks
     * (PlayerAppearance, CharacterLooks, coloured ghost poses, RunHandle player
     * appearance) and protocol v4 profile messages extend the candidate.
     * Power-up rules expose explicit invincibility-expiry music ownership for modes
     * with continuous music. Drowning rules state whether running out of air installs
     * a dedicated player routine that skips the water check (S3K routine $C). Owned patch scenes can play their validated audio-manifest
     * SFX by local name without numeric ids or creator-supplied ownership.
     * Creator title and overlay menus can play a validated native sound ID (1..255) or a
     * semantic GameSound through MenuSounds without receiving the audio manager.
     * Level overlays can cover the whole drawn picture, NATIVE widescreen margins included,
     * with its world origin (LevelOverlayCanvas.levelPicture), and scenes can read the
     * player's HUD anchor (SceneContext.hudEdgeAnchored).
     * Mods ship their own ARB text catalog at i18n/ and read it through the owner-bound
     * ModMessages (ModContext.messages, SceneContext.messages): ICU named arguments, the
     * player's live language with @@parents and English fallback, and reserved mod.* and
     * mutator.* IDs that translate host-displayed names, descriptions and mutator text.
     * Mod scenes play owned Stageplay cutscenes (StageplayCutscene.load at registration,
     * SceneContext.playStageplay, ModScene.stageplayEnded with a COMPLETED/SKIPPED/FAILED result).
     * Scenes can read the player's operating-system keyboard layout (SceneContext.
     * keyboardLayoutAvailable and keyCharacter: the unshifted character of a SceneKeys key),
     * behind an engine-internal key-name port that headless and other hosts leave unavailable.
     * Scene audio can play any supplied ROM's song as the base driver's music through
     * the cross-game donor route, under a donor registration scoped to the scene.
     * Scene-owned ROM music pacing preserves pitch and SFX and follows retained acts.
     * Scene visits can suspend into owned registered acts with typed launch/result,
     * native centre spawn overrides and once-only frame-boundary exit consumption.
     * Entry/exit isolate rewind timelines while preserving the scene and its ROM library.
     * Creator helpers include character specifications and lifecycle hooks, decoded
     * placement transforms, owner storage and service bundles, named single-act and
     * multi-act zone factories, shared UI/input and ROM-qualified scene art, including
     * the players' S3K dash dust. Object art may name LogicalRom.S1 with S1 mapping
     * parsing even in an S3K-base mod; the legacy call retains Sonic 2 semantics.
     * NativePositionOps and the solid-platform provider/params are candidate creator contracts:
     * act controllers can reset native positions and provide rewindable top-solid decks.
     * Camera framing can cap the visible right edge independently of native player walls.
     * Hub preferences include optional title music, its volume, last focused game,
     * dismissed game support notices, and per-game last-act/leader history for
     * zone-start Continue.
     * Competition fallback receipts carry a host refusal reason. RunStep exposes the
     * saved checkpoint centre and the room wire binds it to its activation frame.
     * Shared network contracts include direct/relay room clients, JDK room hosting,
     * identity, bounded ghost transport and protocol messages/codecs. Protocol 6 adds
     * Full/Quick/Off communication with semantic quick content, a local English
     * catalogue and read-only global personal chat display preferences. Protocol 7 combines
     * these controls with private admission, invite authority and correlated master requests.
     * RunSpec carries default ArenaOptions (native solo Match Race or Time Attack, 1-9 laps) for arena runs.
     * RunSpec carries neutral-default swap enablement. Competition rounds carry start-in,
     * standings swap taint and host-assigned solo-fallback IDs. Ghost streams reserve layer
     * bit 7 for bounded anchored respawns; RaceSignal exposes arena death respawn to hosts.
     * Protocol 9 adds competition track kinds, race clocks, monitor policies, lap/progress
     * metadata, standings boards and bounded teleport event contracts. Remote ghost registries
     * accept explicit local-track wrap geometry for playback and extrapolation; room hosts
     * accept initial track kind/mode without changing legacy constructor defaults.
     * Time Attack viewport reports extend protocol 9 through an optional binary capability.
     * Run handles expose the drawn camera rectangle and ghost poses support bounded fade tails.
     * Protocol 8 adds broker-bound listed joins, explicit listener admission states,
     * complete direct registration ownership, acknowledged route retirement,
     * local broker-granted owner self-join, committed round revisions and
     * participant-frozen launches. PlayerPose projects
     * native presentation into GhostFrame without a network-to-gameplay dependency;
     * JDK hosts report incomplete retirement through a public receipt and
     * apply loaded-track validation bounds through a reserved control slot.
     * Protocol v3 uses
     * explicit player upsert/leave deltas after the joining client's initial room snapshot;
     * remote ghost registries expose the same incremental membership operations. Operator
     * servers and verifier tools remain separate and outside the creator API.
     * Broker-pinned direct-room TLS wire fields are part of the race protocol.
     * A session-scoped gameplay run policy governs special/bonus stage entry, act
     * completion handing control back to the run's host, live rewind and editor entry.
     * Scenes launch stock gameplay runs (RunSpec) observed by a RunHost: level-ready,
     * step admission (hold), immutable executed steps with the player's pose, engine-drawn
     * ghost poses, a screen overlay, end reasons and queued retry/leave commands; the level
     * start reports the act's size and a finished act may pan a spectator camera.
     * Any mod may add one master-title entry opening a scene that launches such runs
     * and is resumed when each ends, learn a game's run fingerprint before launching, and
     * claim keyboard text input so global shortcuts stay quiet while the player types.
     * Owner storage also keeps bounded, atomically replaced binary files beside its text.
     * Typed text save slots preserve incompatible/corrupt generations, validate recovery
     * and report failed primary/backup publication with exact-checkpoint retries.
     * Pure sprite compositions share bounds/emission, and scoped canvas transforms
     * preserve nested opacity, full-viewport clears and the previous clip.
     * Landing rules expose the native hurt-recovery control-release gate; the
     * previous four-argument constructor retains its original behavior.
     * Gameplay observers receive immutable native observations and scoped owner-bound
     * temporary mutator leases, including acknowledged one-shot work, replacement
     * envelopes, modal holds, bounded native sidegame completion rewards, scoped
     * supplied-ROM art, captured bounded terminal outcomes and semantic presentation/native policy families.
     * Provider title-card positions share choreography while callers retain clocks
     * and release policy. Atlas fonts can opt into exact-case glyphs and explicit fallback.
     * Native object presentation metadata identifies semantic roles and producer anchors;
     * frozen admitted player trails have a separate bounded atlas namespace.
     * Creator enemies share game-owned bounded Caterkiller/monitor recipes, shipped S3K
     * destruction rewards, exact lifetime identity, powered eligibility and targeting/firing
     * admission. Native preset/config types stay with their game; shared effects take factories.
     * S3K native presets also cover brittle supports, post-arrival bonus invitations,
     * finite AIZ and HCZ/MGZ boss attacks, and CNZ/ICZ/LBZ object recipes through native factories.
     * Host-supplied title canvases and attached-effect rendering preserve native
     * ownership and whole-picture transforms without exposing implementation classes.
     * Display colour expansion independently selects Full or Limited palette RGB output
     * while retaining colour profile semantics and native palette ownership.
     * Host-owned PaletteWhiteFadeModel rules and white palette presentation modes
     * expose native S3K CRAM passes; prior GameRules constructors retain their overlay default.
     * Creator reconstruction uses ObjectReconstructionContext; host dynamic-entry
     * queues and whole-object-manager snapshot shapes remain engine internals.
     * Stageplay v6 unifies native and initially cleared worlds, donor performers and
     * directed framing. Unpublished Stageplay formats are replaced directly, without migrations.
     * Stageplay route motion settings and actor-declared movement abilities remain in candidate 0.7.
     * Stageplay v8 uses semantic Left/Right facing for player and object keys. Native logical
     * direction owns pixel mirroring, including deliberate turn/skid art and child offsets.
     * Stageplay v7 added object source/mode keys, visual child-part frames and timed world commands;
     * registry/graph/ROM presentation owners remain internal. Stable placement targets, bounded
     * native intents and native observations remain portable.
     * Stageplay adds immutable directing documents, pure timeline evaluation,
     * owner-bound cutscene playback, bounded sample voices and explicit native
     * player/camera borrowing with captured handover and fault revocation.
     * PlayerSpriteArtProvider and SpindashDustArtProvider now live in sprites.art;
     * this intentional unpublished candidate break requires recompiling mods, donor
     * implementations and callers even when their manifest still accepts 0.7.0.
     * The complete Game abstraction now lives in game beside GameModule and ModGame;
     * its class identity, ModGame superclass and factory/getter return descriptors change.
     * Rebuild compiled mods, donors and callers against matching SDK/engine artifacts,
     * including callers whose source infers the game type; the 0.7.0 range is unchanged.
     * Reusable dialogue typers and skins, grapheme-safe reveal schedules and
     * shared dialogue layout keep creator styling portable between both editors.
     * Native retail options and competition screens have explicit host game modes;
     * competition participant and session services remain engine internals.
     * S&K Blue Spheres has its own native host game mode; its session is internal.
     * Stageplay's required voices list adds per-speaker PSG tone/rhythm/pitch/variation/length/level,
     * object dialogue speakers, cast identity on native object observations and bounded transient PCM.
     * Stageplay v8 also adds the required per-speaker voices list. These unpublished format and
     * signature changes retain candidate 0.7.0 without migration.
     * Multi-game code mods carry per-game patches; startup scenes start stock acts,
     * are reopened by controlled title requests and relaunch sessions with a team;
     * controllers supply the native step's pad; scenes and controllers read typed text
     * while claiming the keyboard from host shortcuts.
     * Powered forms can hold a strike palette while a strike flies (PoweredEffects.strikePalette),
     * and strike trails can tint each after-image with its spawn-time cycle phase
     * (StrikeTrailStyle.echoPhaseSlot); both add compatibility constructors within candidate 0.7.0.
     * GameId adds SCD for Sonic CD, a stock game hosted from a disc source with no
     * cartridge ROM; its romGame() throws, as STANDALONE's does.
     * Sonic CD player rules add camera focus-pan and no-sweet-spot components, a timed
     * charge model and roll-entry speed floor on PlayerCapabilityRules (whose and
     * PlayerAnimationRules' canonical constructors grow, so callers of the old shapes
     * recompile), roll-jump steering, steep-ceiling roll retention and the falling
     * Walk reset; camera and movement rewind records carry the new state.
     * Sonic CD's player extras grow PlayerAnimationRules by balanceKeepsFacing and the
     * movement rewind record by the pseudo-3D ramp bit.
     * PlayerAirMovementRules grows by rollJumpKeepsRollRadii (Sonic CD's roll jump keeps
     * the roll radii); the seven-argument constructor keeps the standing-radius jump.
     * Wacky Workbench's own player grows the movement rewind record by a stage-control word.
     * SonicConfiguration appends LEVEL_DEBUG_MODE (debug.flags.levelDebugMode) for ROM placement
     * and engine free-fly selection within the unpublished 0.7.0 candidate.
     * SonicConfiguration appends SONIC_CD_DISC (roms.soniccd), the Sonic CD disc's cue sheet beside the
     * other games' ROM keys; existing ordinals are preserved and the candidate remains 0.7.0.
     * SonicConfiguration appends SETUP_GUIDE (hub.setupGuide), the first-run setup guide's
     * finished/skipped state owned by the hub; existing ordinals are preserved and the candidate
     * remains 0.7.0.
     * Heroes mode appends SonicConfiguration HEROES_MODE, HEROES_SWITCH_BACK_KEY and
     * HEROES_SWITCH_FORWARD_KEY (characters.heroesMode/heroesSwitchBackKey/heroesSwitchForwardKey),
     * GameSound TEAM_SWITCH and TEAM_SWITCH_REFUSED, a teamSwitch component on GameplayRunPolicy
     * (the ten-argument constructor remains and leaves it off) and a nullable teamRoles component
     * on SpriteManagerSnapshot (the earlier constructors remain), and InputHandler gains
     * heroesSwitchPress(int, int); ordinals are preserved and the
     * candidate remains 0.7.0.
     * GameModule.getPolicies() owns the immutable GamePolicies record (GameRules rules);
     * GameModule/DelegatingGameModule/PhysicsProvider getRules() are removed,
     * PhysicsProvider.fixed drops its rules argument, StandaloneGameSpec gains policies(), and
     * CrossGameFeatureProvider exposes getHybridPolicies(). Compiled mods rebuild; the
     * candidate remains 0.7.0.
     * LevelEventProvider no longer exposes the unused placement-reset restore callback.
     * PlayerRewindExtra.forcedInputMask keeps the forced held byte in bits 0-7 and now also
     * packs the separate forced pressed byte in bits 8-15; the signature is unchanged and the
     * candidate remains 0.7.0.
     * Initial object setup runs through the ordinary level load.
     * The candidate excludes engine-only sprite fields, manager orchestration, trace
     * events and wire codec details. Character hooks, creator facades and typed peer
     * messages remain available through the regenerated 0.7 pin.
     */
    // CD host admission, file-addressed scene/program art, native run characters and explicit donor-host capability.
    // Hosted act steps expose arena and defeat signals, and run handles expose player loadouts.
    // The 0.7 candidate adds CLEAN_ENTRY to the seamless transition object-survival policies.
    // Hosted runs also expose the main character's death state and positioned entries with native bounds.
    // Hosted runs can repeat native terrain and advance after sampling a completed encounter build.
    // An arrival-aware preparation can crossfade the background while the runway is still running.
    // RunHandle.Destination identifies the cartridge, apparent act and optional flat lead-in.
    // RunHandle.bossDefeatPlaying() separates the last hit from the native escape.
    // RunHandle.extendRunway() joins native ground beyond the camera lock during that escape.
    // RunHost.routeEntries() can declare each cartridge's first entrance for setup before play.
    // RunHandle.StopView reports the local runner and monitor hit during a walkable
    // stop. RunHandle.runwayRewardPending() keeps it open until the native contents pay out.
    // Hosts can set the stock HUD lives count independently of death policy
    // and draw a join marker beneath both cartridges' HUDs.
    // RunHandle.runwayJoin() supplies the presented terrain boundary to the overlay.
    // RaceClock.suspended() excludes the transfer from clocks and recordings.
    // Positioned entries can select the preceding apparent act on a later map, including on retry.
    // Runway.floorY() crops obstructed strips. startLinkedApproach() preserves a native corridor and retry.
    // RunHandle exposes optional movement cues and RemoteGhostRegistry delivers real lobby samples.
    // CourseControl reads live bosses (with their own attack window and attack cycle) and touch boxes and arms one directed-attack row.
    // ModLevelSettings adds level rules and a source stage, and AuthoredObjectProperties adds Creation for a creator's own sprites.
    // The release descriptor keeps this unpublished candidate at 0.7.0 for the 0.8 engine line.
    public static final SemanticVersion CURRENT = SemanticVersion.parse("0.7.0");
    public static final List<SemanticVersion> SUPPORTED_CONTRACTS = List.of(CURRENT);

    public static boolean supports(VersionRange range) {
        return supports(range, SUPPORTED_CONTRACTS);
    }

    public static String supportedContractsDiagnostic() {
        return SUPPORTED_CONTRACTS.toString();
    }

    static boolean supports(VersionRange range, Collection<SemanticVersion> contracts) {
        Objects.requireNonNull(range, "range");
        return normalizedContracts(contracts).stream().anyMatch(range::contains);
    }

    static String supportedContractsDiagnostic(Collection<SemanticVersion> contracts) {
        return normalizedContracts(contracts).toString();
    }

    private static List<SemanticVersion> normalizedContracts(Collection<SemanticVersion> contracts) {
        ArrayList<SemanticVersion> normalized = new ArrayList<>(
                Objects.requireNonNull(contracts, "contracts"));
        if (normalized.stream().anyMatch(Objects::isNull)) {
            throw new NullPointerException("contracts contains null");
        }
        normalized.sort(SemanticVersion::compareTo);
        return normalized.stream().distinct().toList();
    }

    private ModApiVersion() {
    }
}

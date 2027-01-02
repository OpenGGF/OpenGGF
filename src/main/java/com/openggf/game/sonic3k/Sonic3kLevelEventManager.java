package com.openggf.game.sonic3k;

import com.openggf.game.AbstractLevelEventManager;
import com.openggf.game.CheckpointRuntimeStateProvider;
import com.openggf.game.GameServices;
import com.openggf.game.GameStateManager;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.PlayableEntity;
import com.openggf.game.internal.CameraMinimumYPolicy;
import com.openggf.game.internal.HostedEncounterEntry;
import com.openggf.game.internal.PowerUpMusic;
import com.openggf.game.sonic3k.audio.S3kLevelMusicRestore;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.objects.SongFadeTransitionInstance;
import com.openggf.game.sonic3k.runtime.S3kDezZoneRuntimeState;
import com.openggf.game.rewind.schema.ZoneEventSchemaSidecar;
import com.openggf.game.session.ActiveGameplayTeamResolver;
import com.openggf.level.LevelFrameRuntimeAccess;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.events.AizObjectEventBridge;
import com.openggf.game.sonic3k.events.AizPreparedTransitionArtBridge;
import com.openggf.game.sonic3k.events.AizPreparedTransitionArtState;
import com.openggf.game.sonic3k.events.CnzObjectEventBridge;
import com.openggf.game.sonic3k.events.DezFinalScreenEvents;
import com.openggf.game.sonic3k.events.IczObjectEventBridge;
import com.openggf.game.sonic3k.events.HczObjectEventBridge;
import com.openggf.game.sonic3k.events.FbzObjectEventBridge;
import com.openggf.game.sonic3k.objects.FbzBossEventRewindLinks;
import com.openggf.game.sonic3k.events.FbzCloudRecreationBatchFactory;
import com.openggf.game.sonic3k.events.FbzCloudIdentityResolver;
import com.openggf.game.sonic3k.events.MgzObjectEventBridge;
import com.openggf.game.sonic3k.events.Sonic3kAIZEvents;
import com.openggf.game.sonic3k.events.Sonic3kCNZEvents;
import com.openggf.game.sonic3k.events.Sonic3kHCZEvents;
import com.openggf.game.sonic3k.events.Sonic3kFBZEvents;
import com.openggf.game.sonic3k.events.Sonic3kICZEvents;
import com.openggf.game.sonic3k.events.Sonic3kLBZEvents;
import com.openggf.game.sonic3k.events.Sonic3kMHZEvents;
import com.openggf.game.sonic3k.events.Sonic3kMGZEvents;
import com.openggf.game.sonic3k.events.S3kTransitionEventBridge;
import com.openggf.game.sonic3k.runtime.AizZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.CnzZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.DezFinalBossZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.HczZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.HpzZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.FbzZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.IczZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.LbzZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.MhzZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.MgzZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.game.sonic3k.runtime.S3kZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.SozZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.SszZoneRuntimeState;
import com.openggf.game.sonic3k.titlecard.Sonic3kTitleCardManager;
import com.openggf.game.zone.ZoneRuntimeRegistry;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.game.sonic3k.features.HCZWaterSkimHandler;
import com.openggf.game.sonic3k.features.HCZWaterTunnelHandler;
import com.openggf.game.sonic3k.objects.Aiz2BossEndSequenceState;
import com.openggf.game.sonic3k.objects.AizCollapsingLogBridgeObjectInstance;
import com.openggf.game.sonic3k.objects.AizHollowTreeObjectInstance;
import com.openggf.game.sonic3k.objects.AizPlaneIntroInstance;
import com.openggf.game.sonic3k.objects.CutsceneKnucklesCnz2AInstance;
import com.openggf.game.sonic3k.objects.CutsceneKnucklesCnz2BInstance;
import com.openggf.game.sonic3k.objects.CutsceneKnucklesHcz2Instance;
import com.openggf.game.sonic3k.objects.HCZWaterRushObjectInstance;
import com.openggf.game.sonic3k.objects.IczSnowboardArtLoader;
import com.openggf.game.sonic3k.objects.IczSnowboardIntroInstance;
import com.openggf.game.sonic3k.objects.Lbz1GroundLaunchIntroInstance;
import com.openggf.game.sonic3k.objects.LevelIntroPlayerRunInstance;
import com.openggf.game.sonic3k.objects.MgzDrillingRobotnikInstance;
import com.openggf.game.sonic3k.objects.HczMinibossEndSignControl;
import com.openggf.game.sonic3k.objects.S3kBossDefeatSignpostFlow;
import com.openggf.game.sonic3k.objects.MhzPollenSpawnerInstance;
import com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance;
import com.openggf.camera.Camera;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.NativePlayableRoutine;
import com.openggf.sprites.playable.ObjectControlState;
import com.openggf.sprites.playable.SidekickCarryTrigger;
import com.openggf.sprites.playable.SidekickCpuController;
import com.openggf.sprites.playable.TailsCarryController;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

/**
 * Sonic 3&K implementation of dynamic level events.
 * ROM equivalent: ScreenEvents (sonic3k.asm:102279)
 *
 * S3K uses dual foreground/background event routines (Events_routine_fg
 * and Events_routine_bg) with a stride of 4 per state transition.
 * Each zone has two parallel event handlers:
 * <ul>
 *   <li>ScreenEvent (FG) - terrain changes, object spawning, camera boundaries</li>
 *   <li>BackgroundEvent (BG) - parallax, deformation, water level, boss arenas</li>
 * </ul>
 *
 * S3K also uses Boss_flag to gate FG events during boss fights, and
 * branches on Player_mode for character-specific event paths (Sonic/Tails
 * vs Knuckles take different routes through most zones).
 *
 * Phase 1 implements bootstrap selection for AIZ1 intro-skip parity.
 * Zone event handlers will be added incrementally per zone.
 */
public class Sonic3kLevelEventManager extends AbstractLevelEventManager
        implements CheckpointRuntimeStateProvider, HostedEncounterEntry, PowerUpMusic,
        AizObjectEventBridge, CnzObjectEventBridge, HczObjectEventBridge, MgzObjectEventBridge,
        FbzObjectEventBridge, IczObjectEventBridge,
        S3kTransitionEventBridge, AizPreparedTransitionArtBridge, CameraMinimumYPolicy {
    private static final Logger LOG = Logger.getLogger(Sonic3kLevelEventManager.class.getName());
    private static final int MHZ_POLLEN_SPAWNER_SLOT = 4;
    private static final int PACHINKO_TOP_EXIT_Y = -0x20;
    private static final int CNZ_POST_TITLE_CARD_CONTROL_HANDOFF_DISPATCHES = 9;
    private static final int CNZ2_CAMERA_MAX_X = 0x6000;
    private static final int CNZ2_CAMERA_MIN_Y = 0x0580;
    private static final int CNZ2_CAMERA_MAX_Y = 0x1000;
    private static final int EXTRA_MANAGER_BYTES = 31;

    private Sonic3kLoadBootstrap bootstrap = Sonic3kLoadBootstrap.NORMAL;
    private Sonic3kAIZEvents aizEvents;
    private Sonic3kCNZEvents cnzEvents;
    private Sonic3kHCZEvents hczEvents;
    private Sonic3kFBZEvents fbzEvents;
    private FbzCloudRecreationBatchFactory fbzCloudRecreationBatchFactory;
    private Sonic3kICZEvents iczEvents;
    private Sonic3kLBZEvents lbzEvents;
    private Sonic3kMGZEvents mgzEvents;
    private Sonic3kMHZEvents mhzEvents;
    private com.openggf.game.sonic3k.events.Sonic3kSOZEvents sozEvents;
    private com.openggf.game.sonic3k.events.Sonic3kHPZEvents hpzEvents;
    private com.openggf.game.sonic3k.events.Sonic3kLRZEvents lrzEvents;
    private com.openggf.game.sonic3k.events.Sonic3kSSZEvents sszEvents;
    private com.openggf.game.sonic3k.events.Sonic3kDEZEvents dezEvents;
    private com.openggf.game.sonic3k.events.Sonic3kEndingEvents endingEvents;
    // Load-scoped placement of ScreenInit; set by the init profile per load.
    private boolean deferScreenInit;
    private final AizPreparedTransitionArtState aizPreparedTransitionArt =
            new AizPreparedTransitionArtState();
    private final S3kFixedAirCountdownManager fixedAirCountdownManager =
            new S3kFixedAirCountdownManager();
    private int fixedAirCountdownZone = -1;
    private int fixedAirCountdownAct = -1;
    private int activeRomEventIdentity = -1;
    private ScreenEventIdentity screenEventIdentity = ScreenEventIdentity.STANDARD;

    public enum ScreenEventIdentity {
        STANDARD,
        HPZ_SPECIAL_STAGE_HUB
    }

    // Tracks whether the intro-fall forced animation is active on each player.
    // Cleared per-player when they land (air → ground transition).
    private boolean introFallActiveOnPlayer;
    // Player_1 Tails' Tails_CPU_routine for the solo CNZ1/MHZ1 fly-in: 0 (not
    // owned), $20 (loc_1425C seed), $22 (loc_14286 hold until landing) or 6
    // (landed; the pad returns next frame).
    private int tailsSoloFlyInRoutine;
    private boolean introFallActiveOnSidekick;
    private boolean skipSimpleFallingIntroForLoad;

    // Set by HCZ Act 1 transition: after the seamless reload to Act 2, the
    // whirlpool descent cutscene should play. Consumed on the first onUpdate()
    // after the transition completes.
    private boolean hczPendingPostTransitionCutscene;

    // Set by MGZ Act 1 transition: after the seamless reload to Act 2, the
    // player (still in signpost victory pose) must be released so they can
    // resume playing. Consumed on the first onUpdate() in MGZ Act 2.
    private boolean mgzPendingPostTransitionRelease;

    // Set by CNZ Act 1 transition: after the seamless reload to Act 2, the
    // ROM's surviving results/end-sign-control object chain later clears
    // _unkFAA8 and restores player control. The engine reload rebuild removes
    // that object chain, so the event manager carries its pending handoff.
    private boolean cnzPendingPostTransitionRelease;
    private int cnzPendingPostTransitionAct2SizeFrames;
    private boolean cnzPostTransitionAct2SizeActive;
    private int cnzAct2MaxXAccumulator;
    private int cnzAct2MinYAccumulator;
    private int cnzAct2MaxYAccumulator;

    private final IczSnowboardArtLoader.CustomArt snowboardCustomArt = new IczSnowboardArtLoader.CustomArt();
    public IczSnowboardArtLoader.CustomArt snowboardCustomArt() { return snowboardCustomArt; }

    public Sonic3kLevelEventManager() {
        super();
    }

    // Current_music survives jingles, fades and power-ups. A lock suppresses the
    // request altogether, even if the boss has not submitted its new song yet.
    private int currentMusic = -1;
    private boolean sharedBossMusicLock;
    private int sanctuaryMusicWait;
    private boolean sanctuaryRestore;

    @Override
    public int selectedLevelMusic(int zone, int act) {
        // Player_ResetAirTimer (sonic3k.asm:33703-33724) reads the same
        // Current_music as Sonic_ChkInvin, before applying its own overrides.
        return zone == Sonic3kZoneIds.ZONE_AIZ && act == 1 ? currentMusic : -1;
    }

    public void selectCurrentMusic(int music) {
        currentMusic = music;
    }

    @Override
    public int afterInvincibility(AbstractPlayableSprite player, int levelMusic, boolean bossActive) {
        if (bossLocksPowerUpMusic(bossActive)) return -1;
        return currentMusic >= 0 ? currentMusic : levelMusic;
    }

    /** Sonic_ChkInvin and Monitor_Give_Invincibility read the same Boss_flag. */
    public boolean bossLocksPowerUpMusic(boolean bossActive) {
        // Sonic_ChkInvin (sonic3k.asm:22083-22101). The Golem and Eggman in SOZ
        // write Current_music without setting Boss_flag. The latter has an engine
        // encounter ID even before loc_77710 starts the song.
        if ((bossActive && sozEvents == null) || isBossActive() || sharedBossMusicLock
                || cnzEvents != null && cnzEvents.isBossFlag()
                || hczEvents != null && hczEvents.isBossFlag()
                || mhzEvents != null && mhzEvents.isBossFlag()) return true;
        var registry = GameServices.zoneRuntimeRegistryOrNull();
        return registry != null && (S3kRuntimeStates.currentSsz(registry).map(SszZoneRuntimeState::bossFlag).orElse(false)
                || S3kRuntimeStates.currentDez(registry).map(S3kDezZoneRuntimeState::bossFlag).orElse(false));
    }

    // Obj_SSZGHZBoss and Obj_SSZMTZBoss share the same entry and escape cues.
    // These encounters inline the helper objects. Keep the delay in the level
    // owner so the escape cue survives the ship, without allocating gameplay slots.
    public void startSanctuaryMusicFade(boolean restore) {
        sanctuaryRestore = restore;
        sanctuaryMusicWait = 1 + (restore ? SongFadeTransitionInstance.TO_LEVEL_MUSIC_WAIT_WORD
                : SongFadeTransitionInstance.TRANSITION_WAIT_WORD);
    }

    private void advanceSanctuaryMusicFade() {
        if (sanctuaryMusicWait == 0 || --sanctuaryMusicWait != 0) return;
        var services = GameServices.level().getObjectManager().getObjectServices();
        if (sanctuaryRestore) {
            services.playMusic(S3kLevelMusicRestore.resolve(services, services.getCurrentLevelMusicId()));
        } else {
            S3kLevelMusicRestore.playCurrent(services, Sonic3kMusic.BOSS.id);
        }
    }

    private void resetMusic(int selection) {
        currentMusic = selection;
        sharedBossMusicLock = false;
        sanctuaryMusicWait = 0;
        sanctuaryRestore = false;
    }

    @Override
    public void initLevel(int zone, int act) {
        // AIZ2's Level prefix already selected Current_music before the title.
        // The fire transition skips Level entirely and carries the existing song.
        int entryMusic = selectedLevelMusic(zone, act);
        super.initLevel(zone, act);
        resetMusic(entryMusic);
        // Shared-level fixtures may reinitialize the provider after the player
        // roster already exists. Keep the setup presentation decision at the
        // event-provider boundary so the next initial Process_Sprites pass
        // cannot expose a dormant intro sidekick.
        primeSidekickIntroPresentation();
    }

    // =========================================================================
    // AbstractLevelEventManager contract
    // =========================================================================

    @Override
    protected int getRoutineStride() {
        return 4;
    }

    @Override
    protected int getEventDataFgSize() {
        return 6; // Events_fg_0..5
    }

    @Override
    protected int getEventDataBgSize() {
        return 24; // Events_bg[24]
    }

    @Override
    public PlayerCharacter getPlayerCharacter() {
        return ActiveGameplayTeamResolver.resolvePlayerCharacter(GameServices.configuration());
    }

    @Override
    public void prepareEncounterEntry(int apparentAct, int centreX, int centreY) {
        if (aizEvents != null && currentAct == 1 && apparentAct == 1) {
            aizEvents.prepareWaterfallApproach(centreX);
        }
        if (cnzEvents != null && currentAct == 1) cnzEvents.prepareLateApproach(centreX);
        if (sozEvents != null && currentAct == 0) sozEvents.preparePyramidApproach(centreX, centreY);
        if (currentZone == Sonic3kZoneIds.ZONE_DDZ) {
            // Slot 4 leads the first live tick. A positioned load can run
            // player movement before that pass, outside the collision map.
            // Reserve the controller's loc_81554 control state now.
            ObjectControlState.nativeBit7FullControl().applyTo(GameServices.sprites().getMainPlayable());
        }
    }

    @Override
    public boolean belowEncounterEntrance(int centreX, int centreY) {
        if (currentZone == Sonic3kZoneIds.ZONE_SSZ && currentAct == 0) {
            // The drop under the collapsing bridge before the second boss. The floor at $42C and the
            // first and third arenas lie outside it.
            return centreX >= 0x1400 && centreX < 0x1700 && centreY >= 0x4A0;
        }
        if (currentAct != 1) return false;
        boolean knuckles = getPlayerCharacter() == PlayerCharacter.KNUCKLES;
        // The cave under the burning jungle's ledge. Knuckles starts on the route below it.
        if (currentZone == Sonic3kZoneIds.ZONE_AIZ) return !knuckles && centreX < 0xF60 && centreY >= 0x3A0;
        // The pit below Knuckles' arena.
        return currentZone == Sonic3kZoneIds.ZONE_MGZ && knuckles
                && centreX >= 0x3A00 && centreX < 0x3D80 && centreY >= 0x120;
    }

    @Override
    public void restoreRunwayArt() {
        if (lrzEvents != null && currentZone == Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ && currentAct == 0) {
            lrzEvents.restoreMountainPalette();
        }
    }

    @Override
    public Onward terrainPastMap() {
        return lrzEvents != null && currentZone == Sonic3kZoneIds.ZONE_LRZ && currentAct == 0
                ? lrzEvents.act2Opening() : null;
    }

    /** The drill's arena is the last of Lava Reef 1, and a hosted run leaves it through act 2's first columns. */
    public void openLrzAct2() {
        if (lrzEvents != null && currentZone == Sonic3kZoneIds.ZONE_LRZ && currentAct == 0) lrzEvents.openAct2();
    }

    @Override
    public java.util.OptionalInt scrollingPlatformLayer() {
        // DEZ3_ScreenInit (sonic3k.asm:120291-120315) uses the second plane's
        // layout for the walkway, leaving the first plane for the machine.
        return currentZone == Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA && currentAct == 0
                ? java.util.OptionalInt.of(1) : java.util.OptionalInt.empty();
    }

    @Override
    public Wall backgroundOverRunway() {
        return GameServices.zoneRuntimeState() instanceof
                com.openggf.game.sonic3k.runtime.SozZoneRuntimeState state
                && state.actIndex() == 0 && state.backgroundPlaneWindowActive()
                ? new Wall(Sonic3kZoneFeatureProvider::sozPyramidColumn, Sonic3kZoneFeatureProvider.SOZ_PYRAMID_END) : null;
    }

    @Override
    public int fallenPlatformRight() {
        return com.openggf.game.GameServices.zoneRuntimeState() instanceof
                com.openggf.game.sonic3k.runtime.DezFinalBossZoneRuntimeState state ? state.breakFrontier() : 0;
    }

    @Override
    public java.util.OptionalInt scriptedApproachFloor() {
        if (currentZone == Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA && currentAct == 0) {
            return java.util.OptionalInt.of(com.openggf.game.sonic3k.objects.DezFinalArenaFloor.SURFACE_Y);
        }
        // DDZ has no ground. The flight controller takes over at the
        // outgoing runway's edge, before the first asteroid field.
        if (currentZone == Sonic3kZoneIds.ZONE_DDZ) return java.util.OptionalInt.of(0x100);
        return java.util.OptionalInt.empty();
    }

    @Override
    protected void onInitLevel(int zone, int act) {
        if (zone >= 0 && act >= 0) {
            Sonic3kLevelResourceProfile resourceProfile =
                    Sonic3kLevelResourceProfile.resolve(zone, act);
            activeRomEventIdentity = resourceProfile.romEventIdentity();
            screenEventIdentity = resourceProfile.eventKind()
                    == Sonic3kLevelResourceProfile.EventKind.HPZ_SPECIAL_STAGE_HUB
                    ? ScreenEventIdentity.HPZ_SPECIAL_STAGE_HUB
                    : ScreenEventIdentity.STANDARD;
        } else {
            activeRomEventIdentity = -1;
            screenEventIdentity = ScreenEventIdentity.STANDARD;
        }
        fbzCloudRecreationBatchFactory = null;
        bootstrap = Sonic3kBootstrapResolver.resolve(zone, act);
        introFallActiveOnPlayer = false;
        introFallActiveOnSidekick = false;
        tailsSoloFlyInRoutine = 0;
        skipSimpleFallingIntroForLoad = false;
        boolean seamlessActAdvance = fixedAirCountdownZone == zone
                && fixedAirCountdownAct + 1 == act;
        // Capture before replacing the Act-1 handler and its typed adapter.
        FbzZoneRuntimeState.MagneticTransitionState fbzMagneticTransitionState =
                captureFbzMagneticTransitionState(zone, act);
        if (!seamlessActAdvance) {
            fixedAirCountdownManager.reset();
        }
        fixedAirCountdownZone = zone;
        fixedAirCountdownAct = act;

        // ROM: Level_FromSavedGame skips intro when Last_star_post_hit != 0.
        // This covers both special stage return (big ring) and bonus stage return.
        // Guard with hasRuntime() so initLevel can be called from unit tests
        // or snapshot-restore paths that have no active gameplay mode.
        if (bootstrap.mode() == Sonic3kLoadBootstrap.Mode.INTRO
                && GameServices.hasRuntime()
                && (GameServices.level().hasBigRingReturn()
                    || GameServices.level().isBonusStageReturn())) {
            bootstrap = new Sonic3kLoadBootstrap(Sonic3kLoadBootstrap.Mode.SKIP_INTRO, null);
            LOG.info("S3K bootstrap: skipping intro (returning from stage)");
        }

        if (bootstrap.isSkipIntro()) {
            LOG.info("S3K bootstrap: skipping intro for zone " + zone + " act " + act);
        }

        // Create zone-specific event handlers after bootstrap resolution
        if (zone == Sonic3kZoneIds.ZONE_AIZ) {
            Sonic3kAIZEvents previous = aizEvents;
            aizEvents = new Sonic3kAIZEvents(bootstrap);
            aizEvents.init(act, previous);
        } else {
            aizEvents = null;
        }
        if (zone == Sonic3kZoneIds.ZONE_CNZ) {
            cnzEvents = new Sonic3kCNZEvents();
            cnzEvents.init(act);
        } else {
            cnzEvents = null;
        }
        if (zone == Sonic3kZoneIds.ZONE_HCZ) {
            hczEvents = new Sonic3kHCZEvents(() -> GameServices.rng().nextRaw());
            hczEvents.init(act);
        } else {
            hczEvents = null;
        }
        if (zone == Sonic3kZoneIds.ZONE_FBZ) {
            fbzEvents = new Sonic3kFBZEvents();
            fbzEvents.init(act);
        } else {
            fbzEvents = null;
        }
        if (zone == Sonic3kZoneIds.ZONE_ICZ) {
            iczEvents = new Sonic3kICZEvents();
            iczEvents.init(act);
        } else {
            iczEvents = null;
        }
        if (zone == Sonic3kZoneIds.ZONE_LBZ) {
            lbzEvents = new Sonic3kLBZEvents();
            lbzEvents.init(act);
        } else {
            lbzEvents = null;
        }
        if (zone == Sonic3kZoneIds.ZONE_MGZ) {
            mgzEvents = new Sonic3kMGZEvents();
            mgzEvents.init(act);
        } else {
            mgzEvents = null;
        }
        if (zone == Sonic3kZoneIds.ZONE_MHZ) {
            mhzEvents = new Sonic3kMHZEvents();
            mhzEvents.init(act);
        } else {
            mhzEvents = null;
        }

        sozEvents = zone == Sonic3kZoneIds.ZONE_SOZ
                ? new com.openggf.game.sonic3k.events.Sonic3kSOZEvents() : null;
        if (Sonic3kLevelResourceProfile.isHiddenPalace(zone, act)) {
            hpzEvents = new com.openggf.game.sonic3k.events.Sonic3kHPZEvents();
            hpzEvents.init(act);
        } else {
            hpzEvents = null;
        }
        if (zone == Sonic3kZoneIds.ZONE_SSZ) {
            sszEvents = new com.openggf.game.sonic3k.events.Sonic3kSSZEvents();
            sszEvents.init(act);
        } else {
            sszEvents = null;
        }

        // Lava Reef owns zone 9 acts 1-2 and the $1600 boss act, which shares zone $16 with
        // Hidden Palace ($1601). Both branches read the same Events_* block in ROM RAM.
        if (isLavaReef(zone, act)) {
            lrzEvents = new com.openggf.game.sonic3k.events.Sonic3kLRZEvents();
            lrzEvents.init(act);
        } else {
            lrzEvents = null;
        }

        // Death Egg acts 1 and 2 ($B00/$B01); the $1700 final-boss act is zone $17 and is not
        // this handler.
        if (zone == Sonic3kZoneIds.ZONE_DEZ) {
            dezEvents = new com.openggf.game.sonic3k.events.Sonic3kDEZEvents();
            dezEvents.init(act);
        } else {
            dezEvents = null;
        }

        // Install typed zone runtime state into the registry.
        // Uses getActiveRuntime() to avoid the mode-checking side effects of
        // getCurrent() which can destroy the runtime during level loading.
        if (zone == Sonic3kZoneIds.ZONE_INTRO_ENDING && act == 1) {
            endingEvents = new com.openggf.game.sonic3k.events.Sonic3kEndingEvents();
            endingEvents.init(act);
        } else endingEvents = null;
        installZoneRuntimeState(zone, act);
        restoreFbzMagneticTransitionState(fbzMagneticTransitionState);
        installFixedDynamicObjects(zone);
    }

    public int getActiveRomEventIdentity() {
        return activeRomEventIdentity;
    }

    public ScreenEventIdentity getScreenEventIdentity() {
        return screenEventIdentity;
    }

    private FbzZoneRuntimeState.MagneticTransitionState captureFbzMagneticTransitionState(
            int zone, int act) {
        if (zone != Sonic3kZoneIds.ZONE_FBZ || act != 1 || fbzEvents == null) {
            return null;
        }
        var levelManager = GameServices.levelOrNull();
        if (levelManager == null
                || !levelManager.isApplyingSynchronousScreenEventTransition(
                        Sonic3kZoneIds.ZONE_FBZ, 0, Sonic3kZoneIds.ZONE_FBZ, 1)) {
            return null;
        }
        // _unkF7C1 is outside event RAM and survives FBZ1's synchronous
        // Load_Level swap. Capture only the exact installed Act-1 adapter that
        // still owns the live handler; cold Act 2 and Act-2 death reloads have
        // no eligible source.
        return GameServices.zoneRuntimeRegistry().currentAs(FbzZoneRuntimeState.class)
                .filter(state -> state.actIndex() == 0)
                .filter(state -> state.isBackedBy(fbzEvents))
                .map(FbzZoneRuntimeState::captureMagneticTransitionState)
                .orElse(null);
    }

    private void restoreFbzMagneticTransitionState(
            FbzZoneRuntimeState.MagneticTransitionState transitionState) {
        if (transitionState == null) {
            return;
        }
        FbzZoneRuntimeState replacement = GameServices.zoneRuntimeRegistry()
                .currentAs(FbzZoneRuntimeState.class)
                .filter(state -> state.actIndex() == 1)
                .filter(state -> state.isBackedBy(fbzEvents))
                .orElseThrow(() -> new IllegalStateException(
                        "FBZ1 -> FBZ2 magnetic handoff has no replacement runtime"));
        replacement.restoreMagneticTransitionState(transitionState);
    }

    @Override
    public void updateFixedInLevelObjects() {
        fixedAirCountdownManager.update();
    }

    void processInitialFixedAirSlot(int playerIndex, AbstractPlayableSprite owner) {
        if (playerIndex == 0) {
            fixedAirCountdownManager.processInitialP1Slot(owner);
        } else if (playerIndex == 1) {
            fixedAirCountdownManager.processInitialP2Slot(owner);
        } else {
            throw new IllegalArgumentException("fixed air slot player index must be 0 or 1");
        }
    }

    @Override
    public boolean defersInitialObjectPlacementUntilAfterLevelEvents(int zone, int act) {
        // FBZ1_ScreenInit and FBZ2_ScreenInit allocate
        // Obj_FBZOutdoorBGMotion before the first Load_Sprites pass.
        return zone == Sonic3kZoneIds.ZONE_FBZ
                // SSZ1_ScreenInit and BackgroundInit allocate the arrival
                // controller and clouds before loc_6468 runs Load_Sprites
                // (sonic3k.asm:115892-115936,116385-116404,7880-7887).
                || (zone == Sonic3kZoneIds.ZONE_SSZ && act == 0)
                // Reserve the fixed intro slot before Load_Sprites allocates
                // the stage layout (loc_69AE, sonic3k.asm:8275-8289,7880-7887).
                || usesLevelIntroPlayerRun(zone, act)
                || (zone == Sonic3kZoneIds.ZONE_HCZ && act == 1)
                || (zone == Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ && act == 0);
    }

    @Override
    public void updateFixedInLevelObjectsBeforeDynamicObjects() {
        var levelManager = GameServices.levelOrNull();
        if (fbzEvents != null && levelManager != null) {
            // LevelFrameStep already incremented Level_frame_counter before
            // this prelude. AnPal_FBZ reads its low byte at the address
            // Level_frame_counter+1 (sonic3k.asm:3403), not counter plus one.
            var fade = GameServices.fadeOrNull();
            fbzEvents.advanceMagneticPhase(
                    levelManager.getFrameCounter(),
                    fade != null && fade.isActive());
        }
        if (iczEvents != null) {
            iczEvents.updatePostTitleAct2SizeWorkers();
        }
        if (lbzEvents != null) {
            lbzEvents.updatePostTitleAct2SizeWorkers();
        }
        if (hczEvents != null) {
            hczEvents.updateRetainedCarrierObjectPass(currentAct);
        }
        if (mgzEvents != null) {
            mgzEvents.updateBgRiseObjectAfterPlayerPhysics(currentAct);
        }
    }

    @Override
    public boolean ownsFixedDrowningBubbleCadence() {
        return true;
    }

    @Override
    public boolean ownsFixedDrowningBubbleCadence(AbstractPlayableSprite player) {
        return fixedAirCountdownManager.ownsCadenceFor(player);
    }

    @Override
    public boolean shouldEnterSidekickDormantMarker(AbstractPlayableSprite sidekick) {
        return (aizEvents != null && aizEvents.shouldEnterIntroSidekickDormantMarker(sidekick))
                || (iczEvents != null && iczEvents.shouldEnterIntroSidekickDormantMarker(sidekick))
                || (sszEvents != null && currentZone == Sonic3kZoneIds.ZONE_SSZ && currentAct == 0
                        && sszEvents.shouldEnterArrivalSidekickDormantMarker(sidekick));
    }

    /**
     * The three acts that run the Lava Reef event handlers: zone 9 acts 1-2 ({@code $900},
     * {@code $901}) and the boss act {@code $1600}, which is act 0 of the zone {@code $16} slot it
     * shares with Hidden Palace ({@code $1601}).
     */
    static boolean isLavaReef(int zone, int act) {
        return zone == Sonic3kZoneIds.ZONE_LRZ
                || (zone == Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ && act == 0);
    }

    private void installZoneRuntimeState(int zone, int act) {
        if (!GameServices.hasRuntime()) {
            LOG.fine("Skipping S3K zone runtime registration because no active runtime is installed");
            return;
        }
        ZoneRuntimeRegistry registry = GameServices.zoneRuntimeRegistry();
        PlayerCharacter playerCharacter = getPlayerCharacter();
        if (zone == Sonic3kZoneIds.ZONE_AIZ && aizEvents != null) {
            registry.install(new AizZoneRuntimeState(act, playerCharacter, aizEvents));
        } else if (zone == Sonic3kZoneIds.ZONE_CNZ && cnzEvents != null) {
            registry.install(new CnzZoneRuntimeState(act, playerCharacter, cnzEvents));
        } else if (zone == Sonic3kZoneIds.ZONE_HCZ && hczEvents != null) {
            registry.install(new HczZoneRuntimeState(act, playerCharacter, hczEvents));
        } else if (zone == Sonic3kZoneIds.ZONE_FBZ && fbzEvents != null) {
            registry.install(new FbzZoneRuntimeState(act, playerCharacter, fbzEvents));
            if (act == 0) {
                fbzEvents.initializeAct1Runtime();
            } else if (act == 1 && !deferScreenInit) {
                // FBZ2_ScreenInit runs before the first Act 2 Load_Sprites pass.
                // This lets Obj_FBZOutdoorBGMotion retain the first allocatable
                // SST slot, matching the native ScreenInit allocation order.
                fbzEvents.initializeAct2Runtime();
            }
        } else if (zone == Sonic3kZoneIds.ZONE_MGZ && mgzEvents != null) {
            registry.install(new MgzZoneRuntimeState(act, playerCharacter, mgzEvents));
        } else if (zone == Sonic3kZoneIds.ZONE_ICZ && iczEvents != null) {
            registry.install(new IczZoneRuntimeState(act, playerCharacter, iczEvents));
        } else if (zone == Sonic3kZoneIds.ZONE_MHZ && mhzEvents != null) {
            registry.install(new MhzZoneRuntimeState(act, playerCharacter, mhzEvents));
        } else if (zone == Sonic3kZoneIds.ZONE_SOZ) {
            registry.install(new SozZoneRuntimeState(act, playerCharacter));
        } else if (zone == Sonic3kZoneIds.ZONE_LBZ) {
            registry.install(lbzEvents.runtimePublication(act, playerCharacter));
        } else if (zone == Sonic3kZoneIds.ZONE_SSZ) {
            registry.install(new com.openggf.game.sonic3k.runtime.SszZoneRuntimeState(act, playerCharacter));
        } else if (zone == Sonic3kZoneIds.ZONE_INTRO_ENDING && act == 1) {
            var rescue = registry.current() instanceof com.openggf.game.sonic3k.runtime.DdzZoneRuntimeState flight
                    ? flight.rescue() : null;
            if (rescue != null) S3kHeroesFlight.carryEmerald(GameServices.sprites());
            registry.install(new com.openggf.game.sonic3k.runtime.EndingZoneRuntimeState(playerCharacter, rescue));
            // Ending_ScreenInit runs in LevelSetup, which loc_6310 (sonic3k.asm:7788-7796)
            // calls after the level-size and terrain-wait calls. A load that
            // holds behind that wait runs it from prepareInitialScreenObjects instead.
            if (endingEvents != null && !deferScreenInit) endingEvents.initializeScreen();
        } else if (zone == Sonic3kZoneIds.ZONE_DEZ) {
            registry.install(new com.openggf.game.sonic3k.runtime.S3kDezZoneRuntimeState(
                    act, playerCharacter));
        } else if (zone == Sonic3kZoneIds.ZONE_DDZ) {
            registry.install(new com.openggf.game.sonic3k.runtime.DdzZoneRuntimeState(act, playerCharacter));
            allocateDdzFlightController();
        } else if (zone == Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA && act == 0) {
            registry.install(new com.openggf.game.sonic3k.runtime.DezFinalBossZoneRuntimeState(playerCharacter));
        } else if (Sonic3kLevelResourceProfile.isHpzSanctuary(zone, act)
                || Sonic3kLevelResourceProfile.isHiddenPalace(zone, act)) {
            registry.install(new HpzZoneRuntimeState(zone, act, playerCharacter));
            if (Sonic3kLevelResourceProfile.isHpzSanctuary(zone, act)) {
                initializeSanctuaryForeground();
            }
        } else if (isLavaReef(zone, act)) {
            registry.install(new com.openggf.game.sonic3k.runtime.LrzZoneRuntimeState(
                    zone, act, playerCharacter));
            if (lrzEvents != null) lrzEvents.initializeBossScreen();
        } else {
            registry.clear();
        }
    }

    /** HPZS_ScreenInit clears the foreground openings before Refresh_PlaneFull. */
    private void initializeSanctuaryForeground() {
        var levelManager = GameServices.levelOrNull();
        if (levelManager == null || levelManager.getCurrentLevel() == null) return;
        var level = levelManager.getCurrentLevel();
        var context = new com.openggf.game.mutation.LayoutMutationContext(
                com.openggf.game.mutation.LevelMutationSurface.forLevel(level),
                levelManager::applyMutationEffects);
        GameServices.zoneLayoutMutationPipeline().applyImmediately(ctx -> {
            // HPZS_ScreenInit: $10(a3) / $14(a3) are foreground rows 4 / 5;
            // clr.b $29(a1), clr.b $2B(a1), then clr.b $29(a1).
            ctx.surface().setBlockInMap(0, 0x29, 4, 0);
            ctx.surface().setBlockInMap(0, 0x2B, 4, 0);
            ctx.surface().setBlockInMap(0, 0x29, 5, 0);
            return com.openggf.game.mutation.MutationEffects.foregroundRedraw();
        }, context);
    }

    /**
     * {@code DDZ_ScreenInit} (sonic3k.asm:118859-118872): {@code AllocateObject} the flight controller
     * {@code loc_81492} before the level's first object pass; the {@code _unkEE98..EEA2} words start at
     * zero in the fresh runtime state.
     */
    private void allocateDdzFlightController() {
        if (!GameServices.hasRuntime() || GameServices.levelOrNull() == null
                || GameServices.levelOrNull().getObjectManager() == null) {
            return;
        }
        GameServices.level().getObjectManager().createDynamicObject(
                com.openggf.game.sonic3k.objects.DdzFlightControllerObjectInstance::new);
    }

    private void installFixedDynamicObjects(int zone) {
        if (!GameServices.hasRuntime() || zone != Sonic3kZoneIds.ZONE_MHZ) {
            return;
        }
        ObjectManager objectManager = GameServices.level().getObjectManager();
        // A native Level continuation installs the pollen after setup.
        // loc_63A4 (sonic3k.asm:7821-7824) owns that slot. This fallback
        // serves callers that initialize events outside the continuation.
        if (objectManager == null || ObjectManagerInternalAccess.defersFixedLevelObjects(objectManager)) {
            return;
        }
        boolean alreadyInstalled = objectManager.getActiveObjects().stream()
                .anyMatch(MhzPollenSpawnerInstance.class::isInstance);
        if (!alreadyInstalled) {
            // LevelInit_MHZ writes Obj_MHZ_Pollen_Spawner directly to
            // Dynamic_object_RAM+object_size (absolute SST slot 4) before
            // ObjPosLoad starts allocating placement objects.
            MhzPollenSpawnerInstance spawner = objectManager.createDynamicObjectAtSlot(
                    MhzPollenSpawnerInstance::new, MHZ_POLLEN_SPAWNER_SLOT);
            if (spawner == null) {
                // Some non-prelude fixtures initialize level events after
                // materializing the placement window. Preserve their level
                // controller; replay/startup reset restores it in slot 4
                // before the native placement scan.
                objectManager.createDynamicObject(MhzPollenSpawnerInstance::new);
            }
        }
    }

    @Override
    public void updateAfterObjectsBeforeCamera() {
        // The retained owner and its gradual workers run in the object pass
        // before DeformBgLayer consumes their camera bounds.
        if (currentZone == Sonic3kZoneIds.ZONE_CNZ
                && currentAct == 1) {
            updatePendingCnzAct2LevelSizeChange();
        }
        if (currentZone == Sonic3kZoneIds.ZONE_MGZ
                && currentAct == 1
                && mgzEvents != null) {
            mgzEvents.updateAct2LevelSizeChangeBeforeCamera(currentAct);
        }
    }

    @Override
    protected void onUpdate() {
        advanceSanctuaryMusicFade();
        handleBonusStageTopExit();
        // After HCZ seamless transition to Act 2: start the whirlpool descent
        // cutscene that spirals Sonic down into the Act 2 starting area.
        var hczTitleCardProvider = GameServices.module().getTitleCardProvider();
        boolean hczRuntimeArtAdmissionPublished = hczTitleCardProvider
                instanceof Sonic3kTitleCardManager titleCard
                && titleCard.hasPublishedInLevelRuntimeArtAdmission();
        if (hczPendingPostTransitionCutscene && hczEvents != null
                && !hasNativeHczPostResultsOwner()
                && !GameServices.gameState().isEndOfLevelActive()
                && hczTitleCardProvider.ownsInLevelPlayerControlLock()
                && (!hczTitleCardProvider.isOverlayActive()
                || hczRuntimeArtAdmissionPublished)) {
            hczPendingPostTransitionCutscene = false;
            hczEvents.startPostTransitionCutscene();
        }

        // Clear intro-fall forced animation when players land
        updateIntroFallState();

        // ROM ScreenEvents (sonic3k.asm:102279-102281) copies both live
        // foreground camera words immediately before dispatching the zone's
        // foreground and background event handlers. Keep these as independent
        // words: transition/deform code can subsequently mutate the copies.
        camera().copyLivePositionToScreenEventWords();
        com.openggf.game.PlayableEntity mainPlayer =
                GameServices.sprites().getMainPlayable();
        if (mainPlayer instanceof com.openggf.sprites.playable.AbstractPlayableSprite playable
                && playable.getSuperStateController()
                    instanceof Sonic3kSuperStateController superState) {
            superState.applyHyperKnucklesWallQuake(camera());
        }
        if (screenEventIdentity == ScreenEventIdentity.HPZ_SPECIAL_STAGE_HUB || hpzEvents != null) {
            HpzZoneRuntimeState hpzState = GameServices.hasRuntime()
                    ? S3kRuntimeStates.currentHpz(GameServices.zoneRuntimeRegistry()).orElse(null)
                    : null;
            if (hpzState != null) {
                // ROM ScreenEvents: HPZS_ScreenEvent and HPZS_BackgroundEvent both
                // (and HPZ_ScreenEvent / HPZ_BackgroundEvent for $1601,
                // sonic3k.asm:120121-120122, 120174) read Screen_shake_offset, and the background event tail-calls
                // ShakeScreen_Setup (sonic3k.asm:120901) for the next frame. The
                // engine advances the countdown here, at the head of the pass, so
                // the applied word is the one the previous setup produced and the
                // scroll handler consumes it without re-running the setup.
                hpzState.advanceScreenShake(frameCounter,
                        mainPlayer instanceof AbstractPlayableSprite hpzPlayer
                                && NativePlayableRoutine.isAtOrBeyondDeathForNativeRead(hpzPlayer));
                applyHpzsScreenEvent(camera(), hpzState.appliedScreenShakeOffset());
            }
        }
        if (lrzEvents != null && isLavaReef(currentZone, currentAct)) {
            // LRZ1_ScreenEvent / LRZ2_ScreenEvent add Screen_shake_offset to Camera_Y_pos_copy
            // and every LRZ background event tail-calls ShakeScreen_Setup for the next frame.
            lrzEvents.advanceScreenShakeAndApplyToCameraCopy(frameCounter,
                    mainPlayer instanceof AbstractPlayableSprite lrzPlayer
                            && NativePlayableRoutine.isAtOrBeyondDeathForNativeRead(lrzPlayer));
        }

        // ROM: ScreenEvents dispatches to both FG and BG handlers each frame.
        // Boss_flag gates FG events during boss fights.
        if (aizEvents != null && currentZone == Sonic3kZoneIds.ZONE_AIZ) {
            aizEvents.update(currentAct, frameCounter);
        }
        if (cnzEvents != null && currentZone == Sonic3kZoneIds.ZONE_CNZ) {
            cnzEvents.update(currentAct, frameCounter);
        }
        if (hczEvents != null && currentZone == Sonic3kZoneIds.ZONE_HCZ) {
            // Native LevelLoop increments this clock before Process_Sprites.
            // ScreenEvents now publishes once after those object/camera slots.
            hczEvents.updateScreenEvents(currentAct, GameServices.level().getFrameCounter(),
                    mainPlayer instanceof com.openggf.sprites.playable.AbstractPlayableSprite playable
                            ? playable : null);
        }
        if (fbzEvents != null && currentZone == Sonic3kZoneIds.ZONE_FBZ) {
            fbzEvents.update(currentAct, frameCounter);
        }
        if (iczEvents != null && currentZone == Sonic3kZoneIds.ZONE_ICZ) {
            iczEvents.updateFromLevelClock(currentAct);
        }
        if (lbzEvents != null && currentZone == Sonic3kZoneIds.ZONE_LBZ) {
            lbzEvents.update(currentAct, levelManager().getFrameCounter());
        }
        if (mgzEvents != null && currentZone == Sonic3kZoneIds.ZONE_MGZ) {
            mgzEvents.updateAfterDynamicObjects(currentAct, GameServices.level().getFrameCounter());
            mgzEvents.updateBackgroundCollisionObjectRelease(currentAct);
        }
        if (mhzEvents != null && currentZone == Sonic3kZoneIds.ZONE_MHZ) {
            mhzEvents.update(currentAct, frameCounter);
        }
        if (sozEvents != null && currentZone == Sonic3kZoneIds.ZONE_SOZ) {
            sozEvents.update(currentAct, frameCounter);
        }
        if (hpzEvents != null && currentZone == Sonic3kZoneIds.ZONE_HPZ) {
            hpzEvents.update(currentAct, frameCounter);
        }
        if (lrzEvents != null && isLavaReef(currentZone, currentAct)) {
            lrzEvents.update(currentAct, frameCounter);
        }
        if (sszEvents != null && currentZone == Sonic3kZoneIds.ZONE_SSZ) {
            sszEvents.update(currentAct, frameCounter);
        }
        if (endingEvents != null && currentZone == Sonic3kZoneIds.ZONE_INTRO_ENDING && currentAct == 1)
            endingEvents.update(currentAct, frameCounter);
        if (dezEvents != null && currentZone == Sonic3kZoneIds.ZONE_DEZ) {
            dezEvents.update(currentAct, frameCounter);
        }
        if (currentZone == Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA && currentAct == 0
                && GameServices.zoneRuntimeState() instanceof
                com.openggf.game.sonic3k.runtime.DezFinalBossZoneRuntimeState state) {
            com.openggf.game.sonic3k.events.DezFinalScreenEvents.update(
                    GameServices.level().getObjectManager(), state, GameServices.level().getFrameCounter());
        }
        // LevelLoop (sonic3k.asm:7916-7932) calls Handle_Onscreen_Water_Height
        // after DeformBgLayer and ScreenEvents. The loc_6C9C tail
        // (sonic3k.asm:8550-8552) publishes the ICZ slide step after the
        // camera has already sampled ground_vel.
        if (iczEvents != null && currentZone == Sonic3kZoneIds.ZONE_ICZ && currentAct == 0) {
            if (mainPlayer instanceof AbstractPlayableSprite playable) {
                iczEvents.updateSlideTerrain(playable);
            }
            for (AbstractPlayableSprite sidekick : GameServices.sprites().getRegisteredSidekicks()) {
                if (sidekick != mainPlayer) {
                    iczEvents.updateSlideTerrain(sidekick);
                }
            }
        }
        releasePendingMgzPostTransition();
        syncSidekickBoundsToCamera();
    }

    /**
     * ROM {@code HPZS_ScreenEvent} (sonic3k.asm:120869-120872):
     * {@code move.w (Screen_shake_offset).w,d0 / add.w d0,(Camera_Y_pos_copy).w}
     * before {@code DrawTilesAsYouMove}. The copy is the sprite and foreground
     * vertical scroll source, so this is the only place the sanctuary shake
     * enters the camera; the scroll handler publishes no separate shake offset.
     */
    static void applyHpzsScreenEvent(com.openggf.camera.Camera camera, int screenShakeOffset) {
        camera.setYCopy((short) (camera.getYCopy() + screenShakeOffset));
    }

    /**
     * Native SSZ ScreenInit allocates the arrival before loc_6468's first
     * Load_Sprites/Process_Sprites. The host finishes camera positioning after
     * installing zone state, so defer these camera writes only until preparation
     * of that initial pass, never until ordinary LevelLoop physics. Otherwise
     * Knuckles detaches from the empty spawn terrain and the crane's InAir gate
     * opens during the teleporter rise instead of his later jump.
     */
    /** Whether this load's LevelSetup follows a held loc_7870 terrain wait. */
    void deferScreenInitToLevelSetup(boolean defer) {
        deferScreenInit = defer;
    }

    void prepareInitialScreenObjects() {
        // loc_62CC (sonic3k.asm:7769-7796) waits for the title and Nemesis.
        // loc_7870 (sonic3k.asm:9772-9780) drains the terrain modules
        // before LevelSetup. FBZ2_ScreenInit (sonic3k.asm:109351-109371) then queues the
        // cloud and pillar on a late checkpoint start, before the first Load_Sprites.
        if (currentZone == Sonic3kZoneIds.ZONE_FBZ && currentAct == 1 && fbzEvents != null
                && !fbzEvents.isAct1ScreenInitialized()) {
            fbzEvents.initializeAct2Runtime();
        }
        if (sszEvents != null && currentZone == Sonic3kZoneIds.ZONE_SSZ) {
            sszEvents.applyScreenInitAtLoad(currentAct);
        }
        // Ending_ScreenInit (sonic3k.asm:120904-120916) allocates the rescue director
        // and moves the camera to $200 before loc_6468's first Process_Sprites, not at
        // load: until then the camera is Get_LevelSizeStart's. Idempotent.
        if (endingEvents != null && currentZone == Sonic3kZoneIds.ZONE_INTRO_ENDING && currentAct == 1) {
            endingEvents.initializeScreen();
        }
    }

    /** ScreenInit authority belonging to the fresh Level assembly, not ordinary positioned updates. */
    void prepareFreshScreenObjects() {
        prepareInitialScreenObjects();
        prepareFreshDezFinalArena();
        initializeFreshHczBackground();
        if (lbzEvents != null && currentZone == Sonic3kZoneIds.ZONE_LBZ
                && GameServices.parallax().getHandler(currentZone) instanceof com.openggf.game.sonic3k.scroll.SwScrlLbz scroll) {
            lbzEvents.initializeBackground(scroll.createBackgroundPublication(), GameServices.camera().getX(),
                    GameServices.camera().getY(), GameServices.level().getFrameCounter(), currentAct);
        }
        if (mhzEvents != null && currentZone == Sonic3kZoneIds.ZONE_MHZ) mhzEvents.initializeBackgroundAtLoad();
        if (mgzEvents != null && currentZone == Sonic3kZoneIds.ZONE_MGZ) {
            mgzEvents.initializeBackgroundAtLoad(currentAct);
        }
        if (iczEvents != null && currentZone == Sonic3kZoneIds.ZONE_ICZ) {
            iczEvents.applyScreenInitAtLoad(currentAct);
            iczEvents.initializeScrollAtLoad(currentAct);
        }
    }

    private void prepareFreshDezFinalArena() {
        if (currentZone != Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA || currentAct != 0
                || !(GameServices.zoneRuntimeState() instanceof DezFinalBossZoneRuntimeState state)
                || state.screenInitApplied()) {
            return;
        }
        var objects = GameServices.level().getObjectManager();
        // DEZ3_ScreenInit (sonic3k.asm:120291-120338) allocates both supports and the
        // boss before loc_6468 (sonic3k.asm:7881-7889) dispatches their first routines.
        DezFinalScreenEvents.initializeObjectsAndCamera(objects, state);
    }

    /** Idempotent fresh-Level owner; seamless event resets never call this. */
    void initializeFreshHczBackground() {
        if (hczEvents != null && currentZone == Sonic3kZoneIds.ZONE_HCZ && currentAct == 1) {
            hczEvents.initializeAct2BackgroundAtLoad(GameServices.sprites().getMainPlayable());
        }
    }

    @Override
    public void updatePrePhysics() {
        updateTailsSoloFlyIn();
        // LevelLoop's Animate_Palette -> AnPal_Load precedes Process_Sprites.
        var sprites = GameServices.spritesOrNull();
        if (sprites != null && sprites.getMainPlayable() instanceof com.openggf.sprites.playable.AbstractPlayableSprite main
                && main.getSuperStateController() instanceof Sonic3kSuperStateController powered) {
            powered.advanceSuperPaletteAtAnPal();
        }
        if (currentZone == Sonic3kZoneIds.ZONE_DDZ && sprites != null) {
            for (var follower : sprites.getRegisteredSidekicks()) {
                if (follower.getSuperStateController() instanceof Sonic3kSuperStateController powered) {
                    powered.advanceSuperPaletteAtAnPal();
                }
            }
        }
        // D01 Animate_Palette precedes SpecialEvents/Process_Sprites. The
        // ordinary animator's post-object tail retains only its late resolution.
        if(endingEvents!=null && currentZone==0x0D && currentAct==1)
            endingEvents.animateInitialPaletteBeforeObjects();
        else if(GameServices.zoneRuntimeState() instanceof SszZoneRuntimeState ssz && ssz.ending().initialized()
                && GameServices.level().getAnimatedPatternManager() instanceof Sonic3kLevelAnimationManager animation)
            animation.advanceEndingPoweredPaletteAtAnPal(GameServices.level().getObjectManager().getObjectServices());
        // Keep ScreenInit available for positioned entries without fresh assembly.
        if (currentZone == Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA && currentAct == 0
                && GameServices.zoneRuntimeState() instanceof DezFinalBossZoneRuntimeState state) {
            DezFinalScreenEvents.initializeObjectsAndCamera(GameServices.level().getObjectManager(), state);
        }
        if (lrzEvents != null && currentZone == Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ && currentAct == 0) {
            lrzEvents.updateBossSpecialEvents();
            syncSidekickBoundsToCamera();
        }
        // Non-fresh/positioned entries may omit the initial assembly pass.
        // The captured screen-init latch makes this fallback idempotent.
        prepareInitialScreenObjects();
        if (sozEvents != null && currentZone == Sonic3kZoneIds.ZONE_SOZ) {
            sozEvents.updateSpecialEvents(currentAct);
        }
        // ROM LevelLoop dispatches SpecialEvents before Load_Sprites/Process_Sprites;
        // MHZ uses that slot for its arena repeat loops (sonic3k.asm:7919-7926,
        // 104080-104094). ScreenEvents remains in onUpdate() after camera movement.
        if (mhzEvents != null && currentZone == Sonic3kZoneIds.ZONE_MHZ) {
            mhzEvents.updateSpecialEvents(currentAct);
            // Tails_Check_Screen_Boundaries runs later in Process_Sprites and reads
            // the camera words that loc_54CB0/loc_5560C just rewrote. The engine's
            // CPU controller mirrors those words, so publish the same-frame repeat
            // bounds before the sidekick slot executes (sonic3k.asm:28447-28492).
            syncSidekickBoundsToCamera();
        }
    }

    @Override
    public void advanceVblankOnlyState() {
        if (aizEvents != null && currentZone == Sonic3kZoneIds.ZONE_AIZ) {
            aizEvents.advanceVblankOnlyState();
        }
        if (mgzEvents != null && currentZone == Sonic3kZoneIds.ZONE_MGZ && currentAct == 1) {
            mgzEvents.advanceInLevelTitleCardState();
        }
    }

    @Override
    public boolean easesMinimumYBoundary() {
        // Do_ResizeEvents (sonic3k.asm:38806-38835) eases only the bottom bound.
        return currentZone != Sonic3kZoneIds.ZONE_LBZ || currentAct != 0;
    }

    @Override
    public void updateAfterCameraBoundaryEasing() {
        if (sszEvents != null && currentZone == Sonic3kZoneIds.ZONE_SSZ && currentAct == 0) {
            sszEvents.updateBoundsAfterCameraEasing();
            // sub_575EA (sonic3k.asm:116244-116256) sets the arena target.
            // After Do_ResizeEvents (sonic3k.asm:38806-38835) eases the live
            // bound, Tails_Check_Screen_Boundaries reads it on the next pass.
            syncSidekickBoundsToCamera();
        }
        if (dezEvents != null && currentZone == Sonic3kZoneIds.ZONE_DEZ) {
            // Do_ResizeEvents eases the live bound after the object pass
            // (sonic3k.asm:38806-38835). The next Tails_Check_Screen_Boundaries
            // reads that word while the DEZ transport moves the camera
            // (sonic3k.asm:28463-28473).
            syncSidekickBoundsToCamera();
        }
        ZoneRuntimeRegistry registry = GameServices.zoneRuntimeRegistryOrNull();
        LbzZoneRuntimeState state = registry != null
                ? S3kRuntimeStates.currentLbz(registry).orElse(null)
                : null;
        Camera camera = GameServices.cameraOrNull();
        boolean cnzPublishPending = cnzEvents != null
                && cnzEvents.consumeSidekickBoundsPublishAfterCameraEasing();
        boolean lbzPublishPending = state != null
                && state.isLbz1KnucklesBoundaryPublishPending();
        boolean fbzPublishPending = fbzEvents != null
                && fbzEvents.consumeSidekickBoundsPublishAfterCameraEasing();
        if (currentZone == Sonic3kZoneIds.ZONE_ICZ && camera != null && camera.isMaxYChanging()) {
            GameStateManager gameState = GameServices.gameStateOrNull();
            if (gameState != null && gameState.getCurrentBossId() == Sonic3kObjectIds.ICZ_MINIBOSS) {
                // Do_ResizeEvents (sonic3k.asm:38806-38835) eases the gate's live
                // limit after sprites. Tails_Check_Screen_Boundaries reads that
                // new word on its next dispatch (sonic3k.asm:28447-28474).
                syncSidekickBoundsToCamera();
            }
        }
        if (!cnzPublishPending && !lbzPublishPending && !fbzPublishPending) {
            return;
        }
        if (camera == null) {
            return;
        }
        boolean boundsMovedPastSidekickMirror = sidekickSpritesFor(
                ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS).stream()
                .map(AbstractPlayableSprite::getCpuController)
                .filter(java.util.Objects::nonNull)
                .anyMatch(cpu -> Math.abs((short) (camera.getMaxY()
                        - cpu.getMaxYBound(camera.getMaxY()))) > 8);
        if (lbzPublishPending) {
            if (boundsMovedPastSidekickMirror || camera.getMaxY() == camera.getMaxYTarget()) {
                state.clearLbz1KnucklesBoundaryPublishPending();
            }
        }
        // Tails_Check_Screen_Boundaries reads the live Camera_* words on the
        // following player slot. A producer that moves the death plane before
        // DynamicLevelEvents explicitly publishes that post-easing value;
        // unrelated gradual resize owners retain their native cadence
        // (sonic3k.asm:28450-28483).
        if (cnzPublishPending || fbzPublishPending || boundsMovedPastSidekickMirror) {
            syncSidekickBoundsToCamera();
        }
    }

    // Knuckles_Gliding_HitWall and Knuckles_Wall_Climb both read
    // Disable_wall_grab (sonic3k.asm:30812-30814, 31074-31076).
    boolean isKnucklesWallGrabSuppressed() {
        if (currentZone == Sonic3kZoneIds.ZONE_CNZ && currentAct == 0) {
            return cnzEvents != null && cnzEvents.isWallGrabSuppressed();
        }
        return isKnucklesBgRiseWallGrabSuppressed();
    }

    public boolean isKnucklesBgRiseWallGrabSuppressed() {
        return currentZone == Sonic3kZoneIds.ZONE_MGZ && currentAct == 1
                && mgzEvents != null && mgzEvents.isKnucklesBgRiseWallGrabSuppressed();
    }

    /**
     * Requests publication of the post-easing camera globals to the sidekick
     * controller mirror. ROM object routines can change a boundary target
     * before the DynamicLevelEvents tail; the next Tails slot then reads the
     * resulting live Camera_* values.
     */
    @Override
    public void requestSidekickBoundsPublishAfterCameraEasing() {
        if (fbzEvents != null) {
            fbzEvents.requestSidekickBoundsPublishAfterCameraEasing();
        }
        if (cnzEvents != null) {
            cnzEvents.requestSidekickBoundsPublishAfterCameraEasing();
        }
        ZoneRuntimeRegistry registry = GameServices.zoneRuntimeRegistryOrNull();
        if (registry != null) {
            S3kRuntimeStates.currentLbz(registry)
                    .ifPresent(LbzZoneRuntimeState::requestLbz1KnucklesBoundaryPublish);
        }
    }

    /**
     * Keep CPU sidekick level bounds aligned with S3K's dynamic camera bounds.
     * Unlike S2, S3K currently has no zone-specific sidekick bound overrides, so
     * mirroring the live camera bounds each frame prevents stale respawn/death
     * limits after resize scripts move the arena.
     */
    private void syncSidekickBoundsToCamera() {
        Camera camera = GameServices.cameraOrNull();
        if (camera == null) {
            return;
        }
        int minX = camera.getMinX();
        int maxX = camera.getMaxX();
        // Tails_Check_Screen_Boundaries reads Camera_max_Y_pos directly;
        // Camera_target_max_Y_pos is only the resize destination and must not
        // loosen the current-frame sidekick death plane.
        int maxY = camera.getMaxY();
        for (AbstractPlayableSprite sidekick : sidekickSpritesFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
            if (sidekick.getCpuController() != null) {
                sidekick.getCpuController().setLevelBounds(minX, maxX, maxY);
            }
        }
    }

    private void handleBonusStageTopExit() {
        if (currentZone != Sonic3kZoneIds.ZONE_GLOWING_SPHERE) {
            return;
        }
        AbstractPlayableSprite player = GameServices.camera().getFocusedSprite();
        if (player == null || player.getCentreY() >= PACHINKO_TOP_EXIT_Y) {
            return;
        }
        var provider = GameServices.bonusStageOrNull();
        if (provider != null) {
            provider.requestExit();
        }
    }

    /**
     * Clears the forced intro-fall animation on each player once they land.
     * In the ROM, normal movement code overwrites obAnim on landing; here the
     * profile-based animation system needs the forced override cleared so it
     * can resolve the correct ground animation.
     */
    private void updateIntroFallState() {
        if (introFallActiveOnPlayer) {
            AbstractPlayableSprite player = GameServices.camera().getFocusedSprite();
            if (player != null && !player.getAir()) {
                player.setForcedAnimationId(-1);
                player.setAnimationId(Sonic3kAnimationIds.WALK);
                introFallActiveOnPlayer = false;
            }
        }
        if (introFallActiveOnSidekick) {
            boolean anySidekickStillFalling = false;
            for (AbstractPlayableSprite sidekick : sidekickSpritesFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
                if (sidekick.getAir()) {
                    anySidekickStillFalling = true;
                } else if (sidekick.getForcedAnimationId() >= 0) {
                    sidekick.setForcedAnimationId(-1);
                    sidekick.setAnimationId(Sonic3kAnimationIds.WALK);
                }
            }
            if (!anySidekickStillFalling) {
                introFallActiveOnSidekick = false;
            }
        }
    }

    /**
     * S3K {@code Player_TouchFloor_Check_Spindash} writes {@code anim=Walk}
     * before the current player slot reaches Animate
     * (sonic3k.asm:24365-24369). The ordinary movement path already consumes
     * that write; this callback releases forced-animation owners and mirrors
     * CNZ's later-slot carried-Sonic handoff.
     */
    @Override
    public void onPlayableLandingAnimationWrite(AbstractPlayableSprite playable) {
        // HCZ's wind-tunnel exit byte is a one-shot animation owner. The zone
        // feature pass runs after the player slot, so consume its live exit
        // latch here before this landing reaches Animate.
        HCZWaterTunnelHandler.consumeExitAnimationOnLanding(playable);
        AbstractPlayableSprite focused = GameServices.camera().getFocusedSprite();
        // A carried main player lands in Tails's later object slot, after its
        // own Animate pass, and remains object-controlled until the following
        // CPU pass. Preserve the ROM-visible Walk/previous-animation handoff so
        // release does not restart the shared carried frame/timer. Ordinary
        // player-slot landings still let Animate observe the byte change and
        // reset normally.
        if (playable == focused) {
            for (AbstractPlayableSprite sidekick :
                    sidekickSpritesFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
                if (sidekick.getTailsCarryController() != null
                        && sidekick.getTailsCarryController().isCarryingMainCharacter()
                        && sidekick.getTailsCarryController().getContext()
                        == TailsCarryController.CarryContext.CNZ) {
                    playable.setAnimationId(Sonic3kAnimationIds.WALK);
                    playable.getAnimationManager()
                            .publishPreviousAnimationId(Sonic3kAnimationIds.WALK.id());
                    break;
                }
            }
        }
        if (introFallActiveOnPlayer && playable == focused) {
            playable.setForcedAnimationId(-1);
            playable.setAnimationId(Sonic3kAnimationIds.WALK);
            introFallActiveOnPlayer = false;
            return;
        }
        if (!introFallActiveOnSidekick) {
            return;
        }
        for (AbstractPlayableSprite sidekick :
                sidekickSpritesFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
            if (sidekick == playable) {
                sidekick.setForcedAnimationId(-1);
                sidekick.setAnimationId(Sonic3kAnimationIds.WALK);
                return;
            }
        }
    }

    // =========================================================================
    // SpawnLevelMainSprites — zone-specific player state
    // =========================================================================

    /**
     * ROM equivalent: SpawnLevelMainSprites zone-specific branches
     * (sonic3k.asm:8164–8210).
     *
     * <p>Sets animation, airborne flag, and jumping state for zones where
     * the player starts mid-air (falling intros). Called after both the main
     * player and sidekicks have been spawned.
     *
     * <p>Zones handled:
     * <ul>
     *   <li>AIZ1 ($0000): Player 2 enters the dormant marker from the first
     *       ordinary CPU-control dispatch while Obj_AIZPlaneIntro owns the opening pan</li>
     *   <li>HCZ1 ($0100): Sonic/Tails anim $1B (tumble), Knuckles anim $21 (glide drop)</li>
     *   <li>MGZ1 ($0200): anim $1B, airborne (loc_68A6)</li>
     *   <li>ICZ1 ($0500): Sonic player modes spawn Obj_LevelIntroICZ1 and
     *       park CPU Tails in routine-$0A dormant marker (loc_690A / loc_13A74)</li>
     *   <li>MHZ1 ($0700): Knuckles starts airborne in animation $1B (loc_693E)</li>
     *   <li>LRZ1 ($0900) non-Knuckles: anim $1B, airborne (loc_68A6); Knuckles
     *       is explicitly excluded by the ROM's {@code Player_mode} gate</li>
     *   <li>LRZ3 boss ($1600): anim $1B, airborne (loc_68A6), every Player_mode</li>
     * </ul>
     */
    public void applyZonePlayerState() {
        applyZonePlayerStateInternal(false);
    }

    public void applyZonePlayerStateForLoad(boolean checkpointReload, boolean nativeInitialDispatch) {
        skipSimpleFallingIntroForLoad = checkpointReload || bootstrap.isSkipIntro();
        applyZonePlayerStateInternal(nativeInitialDispatch);
    }

    private void applyZonePlayerStateInternal(boolean nativeInitialDispatch) {
        // A hosted mid-act entry never owns the start-of-act carrier, launch or
        // cutscene. In particular the LBZ launch would wait on an absent title card.
        if (LevelFrameRuntimeAccess.enteringEncounter(GameServices.levelOrNull())) return;
        // ROM Level_FromSavedGame leaves Last_star_post_hit-owned player state
        // intact on checkpoint/special-stage/bonus returns. This is runtime
        // saved-state, distinct from the user-facing skip-intros bootstrap
        // mode. Gate every entry point before any zone-specific intro branch.
        if (hasSavedPlayerReturnState()) {
            return;
        }
        if (currentZone == Sonic3kZoneIds.ZONE_HCZ && currentAct == 0) {
            applyHcz1IntroState();
        }
        if (currentZone == Sonic3kZoneIds.ZONE_SOZ && currentAct == 0 && !bootstrap.isSkipIntro()) {
            // SpawnLevelMainSprites loc_695A, before the initial controller pass.
            var players = new java.util.ArrayList<AbstractPlayableSprite>(GameServices.sprites().getRegisteredSidekicks());
            if (GameServices.sprites().getMainPlayable() != null) players.addFirst(GameServices.sprites().getMainPlayable());
            for (var player : players) {
                player.setAir(true);
                player.setAnimationId(2);
            }
            spawnSozFallingIntro(true);
        }
        // ROM: sonic3k.asm loc_68A6 — simple falling intro (anim $1B + airborne).
        // MGZ1 is unconditional; LRZ1 explicitly skips Knuckles at
        // sonic3k.asm:8193-8197 (Player_mode != 3).
        if (currentZone == Sonic3kZoneIds.ZONE_MGZ && currentAct == 0) {
            applySimpleFallingIntro("MGZ1");
        }
        // loc_6896 (sonic3k.asm:8198-8201): the LRZ3 boss act $1600 takes the
        // same loc_68A6 falling intro (8204-8210) for every Player_mode.
        if (currentZone == Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ && currentAct == 0) {
            applySimpleFallingIntro("LRZ3 boss");
        }
        if (currentZone == Sonic3kZoneIds.ZONE_LRZ && currentAct == 0
                && getPlayerCharacter() != PlayerCharacter.KNUCKLES
                && !skipSimpleFallingIntroForLoad) {
            applySimpleFallingIntro("LRZ1");
        }
        if (currentZone == Sonic3kZoneIds.ZONE_ICZ && currentAct == 0 && iczEvents != null) {
            // ROM SpawnLevelMainSprites tests Last_star_post_hit before reaching
            // loc_690A (sonic3k.asm:8237-8248), the Sonic/Tails intro dispatch.
            if (iczEvents.hasSonicSnowboardIntroPlayerMode()) {
                iczEvents.spawnSonicSnowboardIntro();
                IczSnowboardIntroInstance.applyInitialPlayerLock(GameServices.camera().getFocusedSprite());
                applyIczIntroSidekickDormantMarkersAfterSpawn();
            } else if (getPlayerCharacter() == PlayerCharacter.TAILS_ALONE) {
                iczEvents.spawnTailsIntro();
            }
        }
        if (currentZone == Sonic3kZoneIds.ZONE_LBZ && currentAct == 0) {
            spawnLbz1GroundLaunchIntro(false);
        }
        if (usesLevelIntroPlayerRun(currentZone, currentAct)) {
            spawnLevelIntroPlayerRun(nativeInitialDispatch);
        }
        // ROM SpawnLevelMainSprites loc_68D8 (sonic3k.asm:8219-8229): at CNZ Act 1
        // a throwaway Player_2 Tails is spawned to carry solo Sonic in. This runs
        // after the spawnSidekicks load step (which clears temporary sidekicks),
        // so the carrier survives. The handler self-gates on act 0 + SONIC_ALONE.
        if (currentZone == Sonic3kZoneIds.ZONE_CNZ && cnzEvents != null) {
            cnzEvents.spawnSoloLeaderCarryInTailsIfNeeded(currentAct);
        }
        if (currentZone == Sonic3kZoneIds.ZONE_MHZ && currentAct == 0
                && getPlayerCharacter() == PlayerCharacter.KNUCKLES) {
            // loc_693E (sonic3k.asm:8255-8261) seeds Player_1 before the initial sprite pass.
            AbstractPlayableSprite player = GameServices.sprites().getMainPlayable();
            if (player != null) {
                player.setAnimationId(Sonic3kAnimationIds.HURT_FALL);
                applySimpleFallingIntroToMainPlayer(player);
            }
        }
        if (currentZone == Sonic3kZoneIds.ZONE_MHZ && !Sonic3kCartridgePolicy.isStandaloneSk()) {
            // loc_68C2 (sonic3k.asm:8210-8214) reaches the carry-in only
            // when SK_alone_flag is clear. Native SK Sonic starts on foot.
            com.openggf.game.sonic3k.sidekick.Sonic3kIntroCarryParticipants.installIfNeeded(
                    GameServices.module(), getPlayerCharacter(), currentZone, currentAct);
        }
        // loc_68C2/loc_68D0 -> loc_68FC (sonic3k.asm:8212-8236): Tails alone at
        // CNZ1, or at MHZ1 with SK_alone_flag clear, starts Tails_CPU_routine $20.
        if (getPlayerCharacter() == PlayerCharacter.TAILS_ALONE && currentAct == 0
                && (currentZone == Sonic3kZoneIds.ZONE_CNZ
                || (currentZone == Sonic3kZoneIds.ZONE_MHZ && !Sonic3kCartridgePolicy.isStandaloneSk()))) {
            tailsSoloFlyInRoutine = 0x20;
        }
        primeSidekickIntroPresentation();
    }

    /**
     * Player_1 Tails runs Tails_CPU_Control from Tails_Control when Ctrl_1 is
     * unlocked and Tails_CPU_routine is at least $1A (loc_13808,
     * sonic3k.asm:26222-26248). Player_1 is the first object, so this pre-object
     * slot is the same point in the frame.
     */
    private void updateTailsSoloFlyIn() {
        if (tailsSoloFlyInRoutine == 0) {
            return;
        }
        AbstractPlayableSprite tails = GameServices.sprites().getMainPlayable();
        if (tails == null || !com.openggf.game.CharacterKey.TAILS.equals(tails.characterKey())) {
            tailsSoloFlyInRoutine = 0;
            return;
        }
        if (tailsSoloFlyInRoutine == 6) {
            // Routine 6 is below $1A: Tails_Control copies Ctrl_1 again from
            // the frame after landing.
            tailsSoloFlyInRoutine = 0;
            tails.setControlLocked(false);
            tails.clearForcedInputMask();
            return;
        }
        if (tailsSoloFlyInRoutine == 0x20) {
            // loc_1425C (sonic3k.asm:27144-27152): enter flight moving right.
            tails.setDoubleJumpFlag(1);
            tails.setDoubleJumpProperty((byte) ((8 * 60) / 2));
            tails.setAir(true);
            tails.setRolling(false);
            tails.setPushing(false);
            tails.setOnObject(false);
            tails.setDirection(com.openggf.physics.Direction.RIGHT);
            tails.setXSpeed((short) 0x100);
            tails.setYSpeed((short) 0);
            tails.setGSpeed((short) 0);
            tailsSoloFlyInRoutine = 0x22;
        }
        // loc_14286 (sonic3k.asm:27153-27173): Ctrl_2_logical replaces the pad,
        // pressing Right on every 32nd Level_frame_counter low byte.
        tails.setControlLocked(true);
        tails.setForcedInputMask((GameServices.level().getFrameCounter() & 0x1F) == 0
                ? AbstractPlayableSprite.INPUT_RIGHT : 0);
        if (!tails.getAir()) {
            // The landing frame still moves with this Ctrl_2_logical.
            tailsSoloFlyInRoutine = 6;
            tails.setForcedAnimationId(-1);
            tails.setAnimationId(0);
            tails.setXSpeed((short) 0);
            tails.setYSpeed((short) 0);
            tails.setGSpeed((short) 0);
            // move.b #1<<Status_InAir,status(a0): the shipped routine marks the
            // landed body airborne again (FixBugs-independent).
            tails.setAir(true);
            tails.setRolling(false);
            tails.setMoveLockTimer(0);
            tails.setHighPriority(false);
        }
    }

    private void primeSidekickIntroPresentation() {
        SpriteManager spriteManager = GameServices.spritesOrNull();
        if (spriteManager == null) {
            return;
        }
        for (AbstractPlayableSprite sidekick : spriteManager.getRegisteredSidekicks()) {
            SidekickCpuController controller = sidekick.getCpuController();
            if (controller != null) {
                controller.suppressInitialLevelEventPresentationIfNeeded();
            }
        }
    }

    private boolean hasSavedPlayerReturnState() {
        if (!GameServices.hasRuntime() || GameServices.levelOrNull() == null) {
            return false;
        }
        var level = GameServices.level();
        // SpawnLevelMainSprites skips every zone intro when Last_star_post_hit
        // or Special_bonus_entry_flag is set (sonic3k.asm:8147-8150). A
        // standalone boot learns that from its recorded entry kind.
        return level.hasBigRingReturn()
                || level.isBonusStageReturn()
                || level.getCheckpointState().isActive()
                || com.openggf.level.LevelEntryInitialization.isDeclaredReturnEntry(level);
    }

    private void applyIczIntroSidekickDormantMarkersAfterSpawn() {
        SpriteManager spriteManager = GameServices.spritesOrNull();
        if (spriteManager == null || iczEvents == null) {
            return;
        }
        for (AbstractPlayableSprite sidekick : spriteManager.getRegisteredSidekicks()) {
            SidekickCpuController controller = sidekick.getCpuController();
            if (controller != null && shouldEnterSidekickDormantMarker(sidekick)) {
                controller.applyLevelEventDormantMarkerForBootstrap();
            }
        }
    }

    /**
     * Obj_TitleCardWait2/loc_2D86E allocates the SOZ2 Hyudoro controller when
     * the title owner's children have retired. This also runs on saved-player
     * reloads: their intro suppression does not suppress the native controller.
     */
    @Override
    public void onTitleCardOwnerRetired() {
        var objectManager = GameServices.level().getObjectManager();
        if (objectManager == null) {
            return;
        }
        var titleOwnerSlot = objectManager.getActiveObjects().stream()
                .filter(com.openggf.game.sonic3k.objects.S3kTitleCardOwnerSlotObjectInstance.class::isInstance)
                .findFirst().orElse(null);
        if (currentZone == Sonic3kZoneIds.ZONE_SOZ && currentAct == 1
                && objectManager.getActiveObjects().stream()
                .noneMatch(com.openggf.game.sonic3k.objects.SozHyudoroControllerObjectInstance.class::isInstance)) {
            // The owner is still in its SST here, so AllocateObject skips that slot.
            objectManager.createDynamicObject(() ->
                    new com.openggf.game.sonic3k.objects.SozHyudoroControllerObjectInstance(
                            new com.openggf.level.objects.ObjectSpawn(0x120, 0xA0, 0xAA, 0, 0, false, 0)));
        }
        if (titleOwnerSlot instanceof com.openggf.level.objects.AbstractObjectInstance owner) {
            // loc_2D8DC: Delete_Current_Sprite.
            com.openggf.level.objects.ObjectLifetimeOps.deleteNoRespawn(owner);
        }
    }

    @Override
    public void applyZonePlayerStateAfterTitleCard() {
        if (LevelFrameRuntimeAccess.enteringEncounter(GameServices.levelOrNull())) return;
        if (!hasSavedPlayerReturnState() && currentZone == Sonic3kZoneIds.ZONE_SOZ
                && currentAct == 0 && !bootstrap.isSkipIntro()) spawnSozFallingIntro(true);
        // The title-card caller also owns LBZ1's launch below the shared seam.
        // Saved-state returns must skip that spawn as well as the shared intros.
        if (hasSavedPlayerReturnState()) {
            return;
        }
        applyZonePlayerStateInternal(false);
        if (currentZone == Sonic3kZoneIds.ZONE_LBZ && currentAct == 0) {
            spawnLbz1GroundLaunchIntro(true);
        }
    }

    public void applyCompleteRunSegmentPlayerStateAfterTitleCard() {
        applyZonePlayerStateAfterTitleCard();
        releaseCompleteRunSegmentStartupLatchesAfterTitleCard();
    }

    private void releaseIczStartupObjectControlAfterTitleCard() {
        AbstractPlayableSprite player = GameServices.camera().getFocusedSprite();
        if (player == null) {
            return;
        }
        ObjectControlState.none().applyTo(player);
        player.setObjectMappingFrameControl(false);
        player.clearForcedInputMask();
    }

    private void releaseCompleteRunSegmentStartupLatchesAfterTitleCard() {
        if (currentZone == Sonic3kZoneIds.ZONE_ICZ && currentAct == 0
                && iczEvents != null && iczEvents.hasSonicSnowboardIntroPlayerMode()) {
            releaseIczStartupObjectControlAfterTitleCard();
        }
    }

    /**
     * Binds the carry trigger for complete-run handoffs into a carry-intro
     * zone (CNZ1 / MHZ1) without pre-running any Tails CPU tick.
     *
     * <p>The ROM's first gameplay frame of these segments is the CPU
     * <em>init</em> tick: {@code Tails_CPU_Control} dispatches routine 0 to
     * {@code loc_13A32} / {@code loc_13A8E}, which place Tails at the zone's
     * pickup coordinates and write {@code Tails_CPU_routine = $0C} before
     * {@code rts} (sonic3k.asm:26440-26476). Routine {@code $0C}'s body
     * ({@code loc_13FC2}: {@code x_vel=$100}, {@code sub_1459E} pickup, then
     * fall-through to {@code $0E}) only runs on the frame after that.
     *
     * <p>This previously pre-armed {@code $0C} on the assumption that the
     * recorded handoff began after ROM's init tick. The fixtures say
     * otherwise: MHZ complete-run row 0 records {@code cpu_routine 0x0C} with
     * Sonic still un-grabbed at the raw start location {@code (0xD8, 0x500)}
     * and {@code anim 0x05}, and CNZ complete-run row 0 records the same shape
     * at {@code (0x18, 0x600)}. Row 0 is therefore the init tick itself, and
     * pre-arming ran the {@code $0C} body a frame early — which offset the
     * carried player's x by one pixel for the rest of the carry and delayed
     * every downstream trigger that reads it.
     *
     * <p>Placement, the airborne status and the zeroed velocities all belong
     * to that init tick and are applied by {@code SidekickCpuController}'s own
     * INIT handler, so this only has to make sure the trigger is bound.
     */
    public void armCarryIntroHandoffAfterTitleCard() {
        AbstractPlayableSprite player = GameServices.camera().getFocusedSprite();
        SidekickCarryTrigger carryTrigger = GameServices.module().getSidekickCarryTrigger();
        if (player == null || carryTrigger == null) {
            return;
        }
        PlayerCharacter character = getPlayerCharacter();
        for (AbstractPlayableSprite sidekick : sidekickSpritesFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
            SidekickCpuController controller = sidekick.getCpuController();
            if (controller == null
                    || !carryTrigger.shouldEnterCarry(currentZone, currentAct, character)
                    || !carryTrigger.isLeaderAtIntroPosition(player)) {
                continue;
            }
            controller.setCarryTrigger(carryTrigger);
        }
    }

    private void spawnSozFallingIntro(boolean arm) {
        var manager = GameServices.level().getObjectManager();
        if (manager == null) return;
        for (var object : manager.getActiveObjects()) {
            if (object instanceof com.openggf.game.sonic3k.objects.SozFallingIntroInstance intro
                    && !intro.isDestroyed()) {
                if (arm) intro.arm();
                return;
            }
        }
        // loc_695A writes Dynamic_object_RAM+2*object_size: base3 + 2 = SST5.
        var intro = manager.createDynamicObjectAtSlot(() ->
                new com.openggf.game.sonic3k.objects.SozFallingIntroInstance(
                        new ObjectSpawn(0, 0, 0, 0, 0, false, 0)), 5);
        if (intro != null && arm) intro.arm();
    }

    private void spawnLbz1GroundLaunchIntro(boolean armImmediately) {
        ObjectManager objectManager = GameServices.level().getObjectManager();
        if (objectManager == null) {
            return;
        }
        for (ObjectInstance object : objectManager.getActiveObjects()) {
            if (object instanceof Lbz1GroundLaunchIntroInstance intro && !intro.isDestroyed()) {
                if (armImmediately) {
                    intro.applyInitialHoldForLevelStart();
                }
                return;
            }
        }
        ObjectSpawn spawn = new ObjectSpawn(0, 0, 0, 0, 0, false, 0);
        Lbz1GroundLaunchIntroInstance intro =
                objectManager.createDynamicObject(() -> new Lbz1GroundLaunchIntroInstance(spawn));
        if (intro != null && armImmediately) {
            intro.applyInitialHoldForLevelStart();
        }
    }

    /**
     * SpawnLevelMainSprites loc_6986 (sonic3k.asm:8275-8288): {@code $B00} and {@code $1601} for
     * every character; {@code $300} and {@code $900} only when {@code Player_mode} is Knuckles.
     */
    private boolean usesLevelIntroPlayerRun(int zone, int act) {
        // A hosted run can explicitly start with player control. The normal
        // entrance actor locks the pad and writes Right independently of any
        // held controls, including on a reload at a fenced lobby spawn.
        if (!com.openggf.game.session.GameplayRunRouting.currentPolicy().zoneIntros()) {
            return false;
        }
        if (zone == Sonic3kZoneIds.ZONE_HPZ && act == 1) {
            return true;
        }
        if (zone == Sonic3kZoneIds.ZONE_DEZ && act == 0) {
            return true;
        }
        return act == 0 && (zone == Sonic3kZoneIds.ZONE_CNZ || zone == Sonic3kZoneIds.ZONE_LRZ)
                && getPlayerCharacter() == PlayerCharacter.KNUCKLES;
    }

    /**
     * ROM start coordinates for a positioned entry that bypasses the native initial object walk.
     */
    private int[] romPlayerStartLocation() {
        var level = GameServices.levelOrNull();
        if (level != null && level.getGame() instanceof com.openggf.game.DynamicStartPositionProvider provider) {
            try {
                int[] start = provider.getStartPosition(currentZone, currentAct);
                if (start != null && start.length >= 2) {
                    return start;
                }
            } catch (java.io.IOException ignored) {
                // Fall through to the registered player's load position.
            }
        }
        var leader = GameServices.sprites().getMainPlayable();
        return leader == null ? null : new int[]{leader.getCentreX() & 0xFFFF, leader.getCentreY() & 0xFFFF};
    }

    private void spawnLevelIntroPlayerRun(boolean nativeInitialDispatch) {
        ObjectManager objectManager = GameServices.level().getObjectManager();
        if (objectManager == null || objectManager.getActiveObjects().stream()
                .anyMatch(o -> o instanceof LevelIntroPlayerRunInstance intro && !intro.isDestroyed())) {
            return;
        }
        // loc_69AE writes Dynamic_object_RAM + 2*object_size directly
        // (sonic3k.asm:8288-8289). Earlier open slots remain available.
        LevelIntroPlayerRunInstance intro = objectManager.createDynamicObjectAtSlot(
                () -> new LevelIntroPlayerRunInstance(
                        new ObjectSpawn(0, 0, 0, 0, 0, false, 0)), 5);
        // Obj_LevelIntro_PlayerRun (sonic3k.asm:89986-89992) captures
        // Player_1 after assembly, including solo Tails' later Y offset.
        if (intro != null && !nativeInitialDispatch) {
            int[] start = romPlayerStartLocation();
            if (start != null) {
                intro.captureStartTarget(start[0], start[1]);
            }
        }
    }

    /**
     * HCZ Act 1 intro: all characters start falling from near the top of the
     * level (Y=$0020). ROM: sonic3k.asm loc_6834–loc_6886.
     *
     * <ul>
     *   <li>Sonic/Tails: animation $1B (HURT_FALL — tumble/flail), airborne</li>
     *   <li>Knuckles: animation $21 (GLIDE_DROP), anim_frame 1, airborne</li>
     *   <li>Tails-alone (Player_mode 2): additionally sets jumping=true</li>
     *   <li>Player 2 (sidekick Tails): animation $1B, airborne, jumping=true</li>
     * </ul>
     */
    private void applyHcz1IntroState() {
        AbstractPlayableSprite player = GameServices.camera().getFocusedSprite();
        if (player == null) {
            return;
        }

        PlayerCharacter character = getPlayerCharacter();

        if (character == PlayerCharacter.KNUCKLES) {
            // loc_6834 (sonic3k.asm:8164-8177) seeds both animation bytes and
            // starts at the second mapping. Shipped FixBugs=0 clears the timer
            // through a0, while FixBugs=1 clears the player's timer through a1.
            int glideDrop = Sonic3kAnimationIds.GLIDE_DROP.id();
            player.setAnimationId(glideDrop);
            player.getAnimationManager().publishPreviousAnimationId(glideDrop);
            player.setAnimationFrameIndex(1);
            player.setForcedAnimationId(glideDrop);
        } else {
            // ROM: move.b #$1B,anim(a1)
            player.setForcedAnimationId(Sonic3kAnimationIds.HURT_FALL);
        }
        player.setAir(true);
        introFallActiveOnPlayer = true;

        // ROM: Tails alone (Player_mode == 2) gets jumping=1 so flight is available
        if (character == PlayerCharacter.TAILS_ALONE) {
            player.setJumping(true);
        }

        // Sidekick (Player 2): anim $1B, airborne, jumping=1
        // ROM: sonic3k.asm:8185–8190
        for (AbstractPlayableSprite sidekick : sidekickSpritesFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
            sidekick.setForcedAnimationId(Sonic3kAnimationIds.HURT_FALL);
            sidekick.setAir(true);
            sidekick.setJumping(true);
            introFallActiveOnSidekick = true;
        }

        LOG.info("HCZ1 intro: set falling state on player(s)");
    }

    /**
     * Simple falling intro shared by MGZ1 and LRZ1 (non-Knuckles).
     * ROM: sonic3k.asm loc_68A6.
     *
     * <p>Sets animation $1B (HURT_FALL) and airborne on both players.
     * Unlike HCZ1, no Knuckles-specific animation or jumping flag.
     */
    private void applySimpleFallingIntro(String zoneName) {
        AbstractPlayableSprite player = GameServices.camera().getFocusedSprite();
        if (player == null) {
            return;
        }

        applySimpleFallingIntroToMainPlayer(player);

        for (AbstractPlayableSprite sidekick : sidekickSpritesFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
            sidekick.setForcedAnimationId(Sonic3kAnimationIds.HURT_FALL);
            sidekick.setAir(true);
            introFallActiveOnSidekick = true;
        }

        LOG.info(zoneName + " intro: set falling state on player(s)");
    }

    private void applySimpleFallingIntroToMainPlayer(AbstractPlayableSprite player) {
        player.setForcedAnimationId(Sonic3kAnimationIds.HURT_FALL);
        player.setAir(true);
        introFallActiveOnPlayer = true;
    }

    // =========================================================================
    // S3K-specific accessors
    // =========================================================================

    public Sonic3kLoadBootstrap getBootstrap() {
        return bootstrap;
    }

    /** Returns the AIZ zone events handler, or null if not in AIZ. */
    public Sonic3kAIZEvents getAizEvents() {
        return aizEvents;
    }

    /** Returns the canonical FBZ event workspace, or null outside FBZ. */
    public Sonic3kFBZEvents getFbzEvents() { return fbzEvents; }

    @Override
    public void reconcileAfterRewindRestore() {
        if (aizEvents != null) {
            aizEvents.reconcileSequenceAfterRewindRestore();
        }
        // ZoneRuntimeRegistry restores FBZ's authoritative handler fields.
        // Reconcile only the adapter binding here; never restore a second sidecar.
        reconcileFbzRuntimeStateAfterRestore();
        reconcileFbzCloudsAfterObjectRestore();
        S3kRuntimeStates.currentSsz(GameServices.zoneRuntimeRegistry()).ifPresent(state -> {
            com.openggf.game.sonic3k.events.SszLaunchBackground.restore(GameServices.level(), state);
            // Pattern bytes are derived, unlike the captured retained nametable.
            // Recreate stage8's CPU fill and sheet bindings after all owners restore.
            if (state.actIndex() == 1 && state.endingPlane().revision() != 0)
                com.openggf.game.sonic3k.objects.SszEndingIslandMask.fillTiles(
                        GameServices.level().getObjectManager().getObjectServices());
        });
    }

    @Override
    public java.util.List<com.openggf.game.rewind.RewindSnapshottable<?>> extraRewindAdapters() {
        return java.util.List.of(
                new com.openggf.game.sonic3k.ending.EndingSceneResourceHandoff.GeometryAdapter(),
                new com.openggf.game.sonic3k.ending.EndingNativePlayerBinding.Adapter(),
                aizPreparedTransitionArt,
                new com.openggf.game.sonic3k.objects.AizTreeRevealStaticAdapter(),
                new com.openggf.game.sonic3k.objects.Aiz2BossEndSequenceStaticAdapter(),
                new Sonic3kLevelTriggerStaticAdapter(),
                new Sonic3kCheatFlagsRewindAdapter(),
                new com.openggf.game.sonic3k.features.HCZWaterSkimStaticAdapter(),
                new com.openggf.game.sonic3k.features.HCZWaterTunnelStaticAdapter(),
                new com.openggf.game.sonic3k.objects.HCZBreakableBarStaticAdapter(),
                new com.openggf.game.sonic3k.objects.HCZWaterRushPaletteCycleStaticAdapter(),
                new com.openggf.game.sonic3k.S3kCollisionLayoutRewindAdapter());
    }

    @Override
    public void setBossFlag(boolean value) {
        // MHZ and LRZ share the signpost release. Do not change camera gates
        // or the encounter IDs to represent a music lock.
        if (mhzEvents != null || currentZone == Sonic3kZoneIds.ZONE_LRZ) sharedBossMusicLock = value;
        if (currentZone == Sonic3kZoneIds.ZONE_DEZ) {
            com.openggf.game.sonic3k.runtime.S3kRuntimeStates.currentDez(GameServices.zoneRuntimeRegistry())
                    .ifPresent(state -> state.setBossFlag(value));
        }
        if (aizEvents != null) {
            aizEvents.setBossFlag(value);
        }
        if (cnzEvents != null) {
            cnzEvents.setBossFlag(value);
        }
    }

    @Override
    public void setEventsFg5(boolean value) {
        if (aizEvents != null) {
            aizEvents.setEventsFg5(value);
        }
        if (cnzEvents != null) {
            cnzEvents.setEventsFg5(value);
        }
        if (iczEvents != null) {
            iczEvents.setEventsFg5(value);
        }
    }

    @Override
    public void triggerScreenShake(int frames) {
        if (aizEvents != null) {
            aizEvents.triggerScreenShake(frames);
        }
        if (cnzEvents != null) {
            cnzEvents.triggerScreenShake(frames);
        }
        if (iczEvents != null) {
            iczEvents.triggerScreenShake(frames);
        }
    }

    @Override
    public void onBattleshipComplete() {
        if (aizEvents != null) {
            aizEvents.onBattleshipComplete();
        }
    }

    @Override
    public void onBossSmallComplete() {
        if (aizEvents != null) {
            aizEvents.onBossSmallComplete();
        }
    }

    @Override
    public boolean isFireTransitionActive() {
        return aizEvents != null && aizEvents.isFireTransitionActive();
    }

    @Override
    public boolean isAiz2ShipEndRefreshActive() {
        return aizEvents != null && aizEvents.isAiz2ShipEndRefreshActive();
    }

    public boolean isEventsFg5() {
        if (aizEvents != null) {
            return aizEvents.isEventsFg5();
        }
        return iczEvents != null && iczEvents.isEventsFg5();
    }

    @Override
    public boolean isAct2TransitionRequested() {
        if (aizEvents != null) {
            return aizEvents.isAct2TransitionRequested();
        }
        if (cnzEvents != null) {
            return cnzEvents.isAct2TransitionRequested();
        }
        return iczEvents != null && iczEvents.isAct2TransitionRequested();
    }

    /** Returns the CNZ zone events handler, or null if not in CNZ. */
    public Sonic3kCNZEvents getCnzEvents() {
        return cnzEvents;
    }

    @Override
    public void setMagneticState(Sonic3kFBZEvents.MagneticPolarity polarity, int timerPhase) {
        if (fbzEvents != null) fbzEvents.setMagneticState(polarity, timerPhase);
    }

    @Override
    public void setCloudRewindId(int index, com.openggf.game.rewind.identity.ObjectRefId id) {
        if (fbzEvents != null) fbzEvents.setCloudRewindId(index, id);
    }

    @Override
    public void setCloudCleanupTerminal(boolean value) {
        if (fbzEvents != null) fbzEvents.setCloudCleanupTerminal(value);
    }

    /** Installs the deterministic ROM-table cloud recreation implementation used after rewind restore. */
    public void installFbzCloudRecreationBatchFactory(FbzCloudRecreationBatchFactory factory) {
        this.fbzCloudRecreationBatchFactory = java.util.Objects.requireNonNull(factory, "factory");
    }

    private void reconcileFbzCloudsAfterObjectRestore() {
        if (fbzEvents == null || currentZone != Sonic3kZoneIds.ZONE_FBZ || currentAct != 1
                || !GameServices.hasRuntime()) return;
        ObjectManager objectManager = GameServices.level().getObjectManager();
        final class LiveResolver implements FbzCloudIdentityResolver {
            private com.openggf.game.rewind.identity.RewindIdentityTable identities;
            private LiveResolver() { refresh(); }
            @Override public boolean isLive(com.openggf.game.rewind.identity.ObjectRefId id) {
                return identities != null && identities.resolve(id) != null;
            }
            @Override public void refresh() {
                identities = objectManager == null ? null
                        : objectManager.captureIdentityContext().requireIdentityTable();
            }
        }
        FbzCloudRecreationBatchFactory factory = fbzCloudRecreationBatchFactory != null
                ? fbzCloudRecreationBatchFactory
                : FbzBossEventRewindLinks.recreationFactory(objectManager);
        fbzEvents.reconcileCloudsAfterObjectRestore(new LiveResolver(), factory);
    }

    void reconcileFbzRuntimeStateAfterRestore() {
        if (fbzEvents == null || currentZone != Sonic3kZoneIds.ZONE_FBZ || !GameServices.hasRuntime()) {
            ensureZoneRuntimeStateInstalled();
            return;
        }
        var registry = GameServices.zoneRuntimeRegistry();
        var current = registry.current();
        if (current instanceof FbzZoneRuntimeState restored
                && restored.zoneIndex() == currentZone && restored.actIndex() == currentAct
                && !restored.isBackedBy(fbzEvents)) {
            byte[] restoredBytes = restored.captureBytes();
            FbzZoneRuntimeState rebound = new FbzZoneRuntimeState(currentAct, getPlayerCharacter(), fbzEvents);
            rebound.restoreBytes(restoredBytes);
            registry.install(rebound);
            fbzEvents.reconcileRetainedPlaneState();
            return;
        }
        ensureZoneRuntimeStateInstalled();
        fbzEvents.reconcileRetainedPlaneState();
    }

    @Override
    public void setBossLoadPositionAdjustmentPending(boolean value) {
        if (fbzEvents != null) fbzEvents.setBossLoadPositionAdjustmentPending(value);
    }

    @Override
    public int getAct2ForegroundStage() {
        return fbzEvents == null ? 0 : fbzEvents.getAct2ForegroundStage();
    }

    @Override
    public void setAct2ForegroundStage(int stage) {
        if (fbzEvents != null) fbzEvents.setAct2ForegroundStage(stage);
    }

    @Override
    public int getBossBackgroundOffsetX() {
        return fbzEvents == null ? 0 : fbzEvents.getBossBackgroundOffsetX();
    }

    @Override
    public int getBossBackgroundOffsetY() {
        return fbzEvents == null ? 0 : fbzEvents.getBossBackgroundOffsetY();
    }

    @Override
    public void setBossBackgroundOffsets(int x, int y) {
        if (fbzEvents != null) fbzEvents.setBossBackgroundOffsets(x, y);
    }

    @Override
    public void setBossApproachMotionState(int x, int y, boolean collisionActive) {
        if (fbzEvents != null) fbzEvents.setBossApproachMotionState(x, y, collisionActive);
    }

    @Override
    public void setPlaneAssignmentMode(Sonic3kFBZEvents.PlaneAssignmentMode plane) {
        if (fbzEvents != null) fbzEvents.setPlaneAssignmentMode(plane);
    }

    @Override
    public void setCollisionMode(Sonic3kFBZEvents.CollisionMode collision, int cameraDiffX, int cameraDiffY) {
        if (fbzEvents != null) fbzEvents.setCollisionMode(collision, cameraDiffX, cameraDiffY);
    }

    /** Explicit fixture restoration; objects can only write the shake flag. */
    public void setScreenShakeState(boolean active, int offset, int phase) {
        if (fbzEvents != null) fbzEvents.setScreenShakeState(active, offset, phase);
    }

    @Override
    public void setScreenShakeActive(boolean active) {
        if (fbzEvents != null) fbzEvents.setScreenShakeActive(active);
    }

    @Override
    public boolean isScreenShakeActive() {
        return fbzEvents != null && fbzEvents.isScreenShakeActive();
    }

    @Override
    public void setPendingArenaChunkDestruction(int chunkWorldX, int chunkWorldY) {
        if (cnzEvents != null) {
            cnzEvents.setPendingArenaChunkDestruction(chunkWorldX, chunkWorldY);
        }
    }

    @Override
    public void setBossScrollState(int offsetY, int velocityY) {
        if (cnzEvents != null) {
            cnzEvents.setBossScrollState(offsetY, velocityY);
        }
    }

    @Override
    public void signalMinibossDefeatedForScrollControl() {
        if (cnzEvents != null) {
            cnzEvents.signalMinibossDefeatedForScrollControl();
        }
    }

    @Override
    public boolean consumeMinibossDefeatSignalForScrollControl() {
        return cnzEvents != null && cnzEvents.consumeMinibossDefeatSignalForScrollControl();
    }

    @Override
    public void advanceMinibossBackgroundRoutineAfterScrollSnap() {
        if (cnzEvents != null) {
            cnzEvents.advanceMinibossBackgroundRoutineAfterScrollSnap();
        }
    }

    public void ensureZoneRuntimeStateInstalled() {
        if (!GameServices.hasRuntime()) {
            return;
        }
        var current = GameServices.zoneRuntimeRegistry().current();
        if (current instanceof S3kZoneRuntimeState s3kState
                && s3kState.zoneIndex() == currentZone
                && s3kState.actIndex() == currentAct
                && currentRuntimeStateUsesThisEventInstance(s3kState)) {
            return;
        }
        installZoneRuntimeState(currentZone, currentAct);
    }

    private boolean currentRuntimeStateUsesThisEventInstance(S3kZoneRuntimeState state) {
        return switch (currentZone) {
            case Sonic3kZoneIds.ZONE_AIZ ->
                    state instanceof AizZoneRuntimeState aizState && aizState.isBackedBy(aizEvents);
            case Sonic3kZoneIds.ZONE_CNZ ->
                    state instanceof CnzZoneRuntimeState cnzState && cnzState.isBackedBy(cnzEvents);
            case Sonic3kZoneIds.ZONE_HCZ ->
                    state instanceof HczZoneRuntimeState hczState && hczState.isBackedBy(hczEvents);
            case Sonic3kZoneIds.ZONE_FBZ ->
                    state instanceof FbzZoneRuntimeState fbzState && fbzState.isBackedBy(fbzEvents);
            case Sonic3kZoneIds.ZONE_MGZ ->
                    state instanceof MgzZoneRuntimeState mgzState && mgzState.isBackedBy(mgzEvents);
            case Sonic3kZoneIds.ZONE_ICZ ->
                    state instanceof IczZoneRuntimeState iczState && iczState.isBackedBy(iczEvents);
            case Sonic3kZoneIds.ZONE_MHZ ->
                    state instanceof MhzZoneRuntimeState mhzState && mhzState.isBackedBy(mhzEvents);
            case Sonic3kZoneIds.ZONE_LBZ -> state instanceof LbzZoneRuntimeState lbzState && lbzState.isBackedBy(lbzEvents);
            case Sonic3kZoneIds.ZONE_SOZ -> state instanceof SozZoneRuntimeState;
            // Reinstalling would zero the Sky Sanctuary event bytes and re-run the screen init.
            case Sonic3kZoneIds.ZONE_SSZ ->
                    state instanceof com.openggf.game.sonic3k.runtime.SszZoneRuntimeState;
            case Sonic3kZoneIds.ZONE_INTRO_ENDING -> currentAct == 1
                    && state instanceof com.openggf.game.sonic3k.runtime.EndingZoneRuntimeState;
            // Reinstalling would zero the Doomsday words and allocate a second flight controller.
            case Sonic3kZoneIds.ZONE_DDZ -> state instanceof com.openggf.game.sonic3k.runtime.DdzZoneRuntimeState;
            case Sonic3kZoneIds.ZONE_LRZ ->
                    state instanceof com.openggf.game.sonic3k.runtime.LrzZoneRuntimeState;
            // Zone $16 is shared: act 0 is the Lava Reef boss act and act 1 Hidden Palace.
            // Reinstalling would reset Events_routine_fg/bg and drop a raised Events_fg_4/5.
            case Sonic3kZoneIds.ZONE_DEZ ->
                    state instanceof com.openggf.game.sonic3k.runtime.S3kDezZoneRuntimeState dezState
                            && dezState.actIndex() == currentAct;
            case Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA -> currentAct == 0
                    ? state instanceof com.openggf.game.sonic3k.runtime.DezFinalBossZoneRuntimeState
                    : state instanceof HpzZoneRuntimeState hpzState
                            && hpzState.zoneIndex() == currentZone && hpzState.actIndex() == currentAct;
            case Sonic3kZoneIds.ZONE_HPZ ->
                    currentAct == 0
                            ? state instanceof com.openggf.game.sonic3k.runtime.LrzZoneRuntimeState
                            : state instanceof HpzZoneRuntimeState hpzState
                                    && hpzState.zoneIndex() == currentZone
                                    && hpzState.actIndex() == currentAct;
            default -> false;
        };
    }

    @Override
    public void setWallGrabSuppressed(boolean value) {
        if (cnzEvents != null) {
            cnzEvents.setWallGrabSuppressed(value);
        }
    }

    @Override
    public void setWaterButtonArmed(boolean value) {
        if (cnzEvents != null) {
            cnzEvents.setWaterButtonArmed(value);
        }
    }

    @Override
    public boolean isWaterButtonArmed() {
        return cnzEvents != null && cnzEvents.isWaterButtonArmed();
    }

    @Override
    public void setWaterTargetY(int targetY) {
        if (cnzEvents != null) {
            cnzEvents.setWaterTargetY(targetY);
        }
    }

    @Override
    public void setWaterMeanLevel(int meanY) {
        if (cnzEvents != null) {
            cnzEvents.setWaterMeanLevel(meanY);
        }
    }

    @Override
    public void beginKnucklesTeleporterRoute() {
        if (cnzEvents != null) {
            cnzEvents.beginKnucklesTeleporterRoute();
        }
    }

    @Override
    public void endKnucklesTeleporterRoute() {
        if (cnzEvents != null) {
            cnzEvents.endKnucklesTeleporterRoute();
        }
    }

    @Override
    public void markTeleporterBeamSpawned() {
        if (cnzEvents != null) {
            cnzEvents.markTeleporterBeamSpawned();
        }
    }

    /** Returns the HCZ zone events handler, or null if not in HCZ. */
    public Sonic3kMGZEvents getMgzEvents() {
        return mgzEvents;
    }

    /** Returns the LBZ zone events handler, or null if not in LBZ. */
    public Sonic3kLBZEvents getLbzEvents() {
        return lbzEvents;
    }

    @Override
    public void triggerBossCollapseHandoff() {
        if (mgzEvents != null) {
            mgzEvents.triggerBossCollapseHandoff();
        }
    }

    @Override
    public void completeDrillingRobotnikFlee() {
        if (mgzEvents != null) {
            mgzEvents.completeDrillingRobotnikFlee();
        }
    }

    public Sonic3kHCZEvents getHczEvents() {
        return hczEvents;
    }

    public com.openggf.game.sonic3k.events.Sonic3kSOZEvents getSozEvents() {
        return sozEvents;
    }

    public Sonic3kICZEvents getIczEvents() {
        return iczEvents;
    }

    public Sonic3kMHZEvents getMhzEvents() {
        return mhzEvents;
    }

    @Override
    public void setHczBossFlag(boolean value) {
        if (hczEvents != null) {
            hczEvents.setBossFlag(value);
        }
    }

    /**
     * Sets/clears the pending post-transition cutscene flag for HCZ Act 1→2.
     */
    public void setHczPendingPostTransitionCutscene(boolean pending) {
        this.hczPendingPostTransitionCutscene = pending;
    }

    /**
     * Sets Events_fg_5 on the current zone's event handler.
     * ROM: Obj_LevelResultsCreate sets this for Act 1 zones (except AIZ and ICZ)
     * to trigger the background event act transition.
     */
    public void setEventsFg5ForActTransition() {
        if (cnzEvents != null) {
            cnzEvents.setEventsFg5(true);
        }
        if (hczEvents != null) {
            hczEvents.setEventsFg5(true);
        }
        if (fbzEvents != null) {
            fbzEvents.setEventsFg5(true);
        }
        if (mgzEvents != null) {
            mgzEvents.setEventsFg5(true);
        }
        if (mhzEvents != null) {
            mhzEvents.setActTransitionFlag(true);
        }
        if (lbzEvents != null) {
            lbzEvents.setEventsFg5(true);
        }
        if (lrzEvents != null) {
            lrzEvents.setEventsFg5(true);
        }
        if (currentZone == Sonic3kZoneIds.ZONE_DEZ) {
            S3kRuntimeStates.currentDez(GameServices.zoneRuntimeRegistry())
                    .ifPresent(com.openggf.game.sonic3k.runtime.S3kDezZoneRuntimeState::raiseEventsFg5);
        }
        // Other zones' event handlers will be added here as implemented.
    }

    @Override
    public int resultsCreateGateDispatches() {
        return cnzEvents != null && cnzEvents.isAwaitingSeamlessReloadSignal() ? 8 : 9;
    }

    @Override
    public void signalActTransition() {
        setEventsFg5ForActTransition();
    }

    @Override
    public void requestHczPostTransitionCutscene() {
        setHczPendingPostTransitionCutscene(true);
    }

    @Override
    public boolean restorePendingPostResultsPlayerControl() {
        boolean eventOwnedHczHandoff = hczPendingPostTransitionCutscene && !hasNativeHczPostResultsOwner();
        if (eventOwnedHczHandoff && hczEvents != null) {
            hczEvents.restorePostResultsPlayerControl();
        }
        if (mgzPendingPostTransitionRelease) {
            // The carried results owner clears its active transition state here.
            // Complete the event handoff; a retained EndSignControl restores
            // native P1/P2 from its own SST dispatch.
            releasePendingMgzPostTransition();
        }
        if (cnzPendingPostTransitionRelease) {
            // CNZ's retained Obj_EndSignControl follows the carried results
            // owner in the same Process_Sprites pass. Consume the modeled
            // _unkFAA8-clear publication directly instead of estimating its
            // arrival from elapsed frames.
            releasePendingCnzPostTransition();
        }
        return eventOwnedHczHandoff;
    }

    private boolean hasNativeHczPostResultsOwner() {
        var level = GameServices.levelOrNull();
        var objects = level == null ? null : level.getObjectManager();
        return HczMinibossEndSignControl.ownsPostResultsHandoff(objects);
    }

    /** loc_6A270 consumes the actual title-completion publication. */
    public void startNativeHczPostTransitionCarriers() {
        if (hczPendingPostTransitionCutscene && hczEvents != null) {
            hczPendingPostTransitionCutscene = false;
            // PostResultsControl owns the real carrier slots. Only the path
            // without that controller needs the event-driven fallback.
            GameServices.module().getTitleCardProvider().releaseInLevelPlayerControlLockOwnership();
        }
    }

    @Override
    public void preparePreloadedActTitleCardCompletion() {
        if (iczEvents != null) {
            iczEvents.preparePostTitleAct2SizeChange();
        }
        if (lbzEvents != null) {
            lbzEvents.preparePostTitleAct2SizeChange();
        }
    }

    @Override
    public void preparePreloadedActTitleCardRuntimeArtAdmission() {
        if (lbzEvents != null) {
            lbzEvents.prepareRetainedTitleAct2SizeChange();
        }
    }

    @Override
    public void loadLbzBigArmPostGatePlc() {
        if (lbzEvents != null) {
            lbzEvents.loadBigArmPostGatePlc();
        }
    }

    @Override
    public void startLbzBigArmTimedShake(int frames) {
        if (lbzEvents != null) {
            lbzEvents.startBigArmTimedShake(frames);
        }
    }

    @Override
    public int preloadedActCameraReleaseAdditionalDispatches() {
        return iczEvents == null
                ? S3kTransitionEventBridge.super
                        .preloadedActCameraReleaseAdditionalDispatches()
                : iczEvents.preloadedActCameraReleaseAdditionalDispatches();
    }

    @Override
    public void requestMgzPostTransitionRelease() {
        this.mgzPendingPostTransitionRelease = true;
    }

    @Override
    public void requestCnzPostTransitionRelease() {
        this.cnzPendingPostTransitionRelease = true;
        // Wait on the ROM-owned in-level title-card completion flag. A fixed
        // elapsed-frame estimate drifts when object-slot/Kos queue timing moves.
        this.cnzPendingPostTransitionAct2SizeFrames = -1;
        this.cnzPostTransitionAct2SizeActive = false;
        this.cnzAct2MaxXAccumulator = 0;
        this.cnzAct2MinYAccumulator = 0;
        this.cnzAct2MaxYAccumulator = 0;
    }

    /**
     * After the MGZ1 → MGZ2 seamless reload, release the player (and sidekicks)
     * from the signpost victory pose so normal play resumes. A retained native
     * EndSignControl owns P1/P2 restoration; this fallback also covers engine
     * followers and scenes without that owner.
     */
    private void releasePendingMgzPostTransition() {
        if (!mgzPendingPostTransitionRelease) {
            return;
        }
        if (currentZone != Sonic3kZoneIds.ZONE_MGZ || currentAct != 1) {
            return;
        }
        // MGZ1BGE_Transition reloads Act 2 behind the still-live
        // Obj_LevelResults owner. Retain both ending poses until that owner
        // clears _unkFAA8 at its actual post-tally exit.
        if (GameServices.gameState().isEndOfLevelActive()) {
            return;
        }
        mgzPendingPostTransitionRelease = false;
        if (mgzEvents != null) {
            // The retained EndSignControl next waits for the in-level title
            // card's End_of_level_flag before running Change_Act2Sizes. The
            // engine's shared results exit publishes that flag to trigger
            // seamless handlers; native MGZ1 results does not retain it after
            // Load_Level, so clear that consumed transition signal here.
            GameServices.gameState().setEndOfLevelFlag(false);
        }

        // Obj_EndSignControlAwaitStart (sonic3k.asm:180502-180508) calls
        // Restore_PlayerControl2 (sonic3k.asm:180455-180461) for native P1/P2. When that SST survived the reload, let its own dispatch
        // observe _unkFAA8 rather than writing WAIT from the results/event owner.
        var objectManager = GameServices.level().getObjectManager();
        boolean nativeControlOwnsRestore = objectManager != null
                && objectManager.activeObjectsOfType(S3kBossDefeatSignpostFlow.class).stream()
                        .anyMatch(flow -> !flow.isDestroyed());
        if (mgzEvents != null && !nativeControlOwnsRestore) {
            mgzEvents.armAct2LevelSizeChange();
        }
        PlayableEntity nativeP2 = playerQueryFromGameServices().nativeP2OrNull();
        AbstractPlayableSprite player = GameServices.camera().getFocusedSprite();
        if (player != null && !nativeControlOwnsRestore) {
            ObjectControlState.none().applyTo(player);
            player.setControlLocked(false);
            player.setForcedAnimationId(-1);
            player.setAnimationId(Sonic3kAnimationIds.WAIT);
        }
        for (AbstractPlayableSprite sidekick : sidekickSpritesFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
            if (nativeControlOwnsRestore && sidekick == nativeP2) {
                continue;
            }
            ObjectControlState.none().applyTo(sidekick);
            sidekick.setControlLocked(false);
            sidekick.setForcedAnimationId(-1);
            sidekick.setAnimationId(Sonic3kAnimationIds.WAIT);
        }
        LOG.info("MGZ: completed post-results event handoff after Act 1 → Act 2 reload");
    }

    /**
     * CNZ1's act reload happens while Obj_LevelResults and Obj_EndSignControl
     * are still alive in ROM. Later, LevelResults loc_2DD06 clears _unkFAA8 and
     * EndSignControlAwaitStart calls Restore_PlayerControl for P1/P2
     * (docs/skdisasm/sonic3k.asm:62748-62760,180498-180503,180450-180458).
     * The engine reload rebuilds the object manager, so this local handoff
     * consumes the results owner's publication boundary without retaining the
     * act-1 controller object.
     */
    private void releasePendingCnzPostTransition() {
        if (!cnzPendingPostTransitionRelease) {
            return;
        }
        cnzPendingPostTransitionRelease = false;

        AbstractPlayableSprite player = GameServices.camera().getFocusedSprite();
        if (player != null) {
            restoreControlAfterCnzActTransition(player);
        }
        for (AbstractPlayableSprite sidekick : sidekickSpritesFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
            restoreControlAfterCnzActTransition(sidekick);
        }
        LOG.info("CNZ: released player control after Act 1 → Act 2 results handoff");
    }

    private void restoreControlAfterCnzActTransition(AbstractPlayableSprite sprite) {
        ObjectControlState.none().applyTo(sprite);
        sprite.setControlLocked(false);
        sprite.setForcedAnimationId(-1);
        sprite.setAir(false);
        // Restore_PlayerControl2 writes both anim and prev_anim to WAIT ($05)
        // before clearing their frame state (docs/skdisasm/sonic3k.asm:180450-180458).
        sprite.setAnimationId(Sonic3kAnimationIds.WAIT);
    }

    /**
     * ROM: after the surviving EndSignControl object has restored control, its
     * DoStart phase waits for the in-level title-card End_of_level_flag, calls
     * Change_Act2Sizes, and spawns the gradual level-size children. CNZ's
     * seamless reload removes that object chain in the engine, so this bridge
     * mirrors the later Change_Act2Sizes/Obj_*Gradual sequence locally
     * (docs/skdisasm/sonic3k.asm:180506-180510,180666-180723,
     * 178154-178168,178192-178224,197460-197468).
     */
    private void updatePendingCnzAct2LevelSizeChange() {
        if (currentZone != Sonic3kZoneIds.ZONE_CNZ || currentAct != 1) {
            return;
        }
        if (cnzPendingPostTransitionAct2SizeFrames < 0) {
            if (!GameServices.gameState().isEndOfLevelFlag()) {
                return;
            }
            // Obj_TitleCardWait2 publishes completion (sonic3k.asm:62289-62324)
            // after CNZ's earlier EndSignControl slot has already run. This
            // bridge runs after both slots. Latch completion now and dispatch
            // the workers on the next object pass, when Obj_EndSignControlDoStart
            // (sonic3k.asm:180511-180515) calls Change_Act2Sizes.
            GameServices.gameState().setEndOfLevelFlag(false);
            cnzPendingPostTransitionAct2SizeFrames = 0;
            cnzPostTransitionAct2SizeActive = true;
            cnzAct2MaxXAccumulator = 0;
            cnzAct2MinYAccumulator = 0;
            cnzAct2MaxYAccumulator = 0;
            return;
        }
        if (!cnzPostTransitionAct2SizeActive) {
            return;
        }

        Camera camera = GameServices.cameraOrNull();
        if (camera == null) {
            return;
        }

        // Child1_Act2LevelSize (sonic3k.asm:180699-180706) creates
        // max-X and both Y workers. The live minimum X stays locked.
        boolean maxXDone = incrementCameraMaxXGradual(camera);
        boolean minYDone = decrementCameraMinYGradual(camera);
        boolean maxYDone = incrementCameraMaxYGradual(camera);
        camera.setMaxYTarget((short) CNZ2_CAMERA_MAX_Y);
        if (maxXDone && minYDone && maxYDone) {
            cnzPostTransitionAct2SizeActive = false;
        }
    }

    private boolean incrementCameraMaxXGradual(Camera camera) {
        int current = camera.getMaxX() & 0xFFFF;
        cnzAct2MaxXAccumulator += 0x4000;
        int delta = cnzAct2MaxXAccumulator >> 16;
        int next = current + delta;
        if (next >= CNZ2_CAMERA_MAX_X) {
            camera.setMaxX((short) CNZ2_CAMERA_MAX_X);
            return true;
        }
        camera.setMaxX((short) next);
        return false;
    }

    private boolean decrementCameraMinYGradual(Camera camera) {
        int current = camera.getMinY() & 0xFFFF;
        cnzAct2MinYAccumulator += 0x4000;
        int delta = cnzAct2MinYAccumulator >> 16;
        int next = current - delta;
        if (next <= CNZ2_CAMERA_MIN_Y) {
            camera.setMinY((short) CNZ2_CAMERA_MIN_Y);
            return true;
        }
        camera.setMinY((short) next);
        return false;
    }

    private boolean incrementCameraMaxYGradual(Camera camera) {
        int current = camera.getMaxY() & 0xFFFF;
        cnzAct2MaxYAccumulator += 0x8000;
        int delta = cnzAct2MaxYAccumulator >> 16;
        int next = current + delta;
        if (next >= CNZ2_CAMERA_MAX_Y) {
            camera.setMaxY((short) CNZ2_CAMERA_MAX_Y);
            return true;
        }
        camera.setMaxY((short) next);
        return false;
    }

    private List<AbstractPlayableSprite> sidekickSpritesFor(ObjectPlayerParticipationPolicy policy) {
        ObjectPlayerQuery query = playerQueryFromGameServices();
        PlayableEntity mainPlayer = query.mainPlayerOrNull();
        List<AbstractPlayableSprite> sidekicks = new ArrayList<>();
        for (PlayableEntity participant : query.playersFor(policy)) {
            if (participant != mainPlayer && participant instanceof AbstractPlayableSprite sidekick) {
                sidekicks.add(sidekick);
            }
        }
        return sidekicks;
    }

    private ObjectPlayerQuery playerQueryFromGameServices() {
        Camera camera = GameServices.cameraOrNull();
        AbstractPlayableSprite mainPlayer = camera != null ? camera.getFocusedSprite() : null;
        SpriteManager sprites = GameServices.spritesOrNull();
        List<? extends PlayableEntity> sidekicks = sprites != null
                ? List.copyOf(sprites.getSidekicks())
                : List.of();
        return new ObjectPlayerQuery(
                () -> mainPlayer,
                () -> sidekicks);
    }

    /**
     * Returns the current Dynamic_resize_routine value from the active zone
     * events handler. ROM: Saved2_dynamic_resize_routine.
     */
    public int getDynamicResizeRoutine() {
        if (aizEvents != null) {
            return aizEvents.getDynamicResizeRoutine();
        }
        if (cnzEvents != null) {
            return cnzEvents.getDynamicResizeRoutine();
        }
        if (hczEvents != null) {
            return hczEvents.getDynamicResizeRoutine();
        }
        if (iczEvents != null) {
            return iczEvents.getDynamicResizeRoutine();
        }
        if (mgzEvents != null) {
            return mgzEvents.getDynamicResizeRoutine();
        }
        return 0;
    }

    @Override
    public int checkpointDynamicResizeRoutine() {
        return getDynamicResizeRoutine();
    }

    /**
     * Restores the Dynamic_resize_routine after a big ring special stage return.
     * Must be called AFTER initLevel() (which resets it to 0).
     */
    public void setDynamicResizeRoutine(int routine) {
        if (aizEvents != null) {
            aizEvents.setDynamicResizeRoutine(routine);
        }
        if (cnzEvents != null) {
            cnzEvents.setDynamicResizeRoutine(routine);
        }
        if (hczEvents != null) {
            hczEvents.setDynamicResizeRoutine(routine);
        }
        if (iczEvents != null) {
            iczEvents.setDynamicResizeRoutine(routine);
        }
        if (mgzEvents != null) {
            mgzEvents.setDynamicResizeRoutine(routine);
        }
    }

    /**
     * S3K zone handlers maintain their own routine counters independently of
     * the base class fields. Override to read from the active zone handler so
     * callers (GameLoop bonus stage capture) get the correct value.
     */
    @Override
    public int getEventRoutineFg() {
        return getDynamicResizeRoutine();
    }

    /**
     * S3K zone handlers maintain their own BG routine counters independently of
     * the base class fields. CNZ now persists a local background routine for
     * save/restore parity, so callers must read from the active zone handler.
     */
    @Override
    public int getEventRoutineBg() {
        if (cnzEvents != null) {
            return cnzEvents.getBackgroundRoutine();
        }
        return super.getEventRoutineBg();
    }

    /**
     * Restores the event routine state after a bonus/special stage return.
     * Propagates to the active zone handler so its internal state machine
     * resumes from the saved position instead of replaying from 0.
     */
    @Override
    public void restoreEventRoutineState(int routineFg, int routineBg) {
        super.restoreEventRoutineState(routineFg, routineBg);
        setDynamicResizeRoutine(routineFg);
        if (cnzEvents != null) {
            cnzEvents.setBackgroundRoutine(routineBg);
        }
    }

    /**
     * Resets mutable state including static/global state in S3K event helpers.
     * Extends the base {@link AbstractLevelEventManager#resetState()} to also
     * clear cross-object cutscene refs, HCZ helper gates, AIZ fire/tree/intro
     * state, and other runtime handoff state that would otherwise leak across
     * level loads and test iterations.
     */
    @Override
    public void resetState() {
        super.resetState();
        resetMusic(-1);
        aizPreparedTransitionArt.reset();
        introFallActiveOnPlayer = false;
        introFallActiveOnSidekick = false;
        clearPostTransitionHandoffState();
        CutsceneKnucklesCnz2AInstance.clearActiveInstance();
        CutsceneKnucklesCnz2BInstance.clearActiveInstance();
        CutsceneKnucklesHcz2Instance.clearActiveInstance();
        HCZWaterTunnelHandler.reset();
        HCZWaterSkimHandler.reset();
        HCZWaterRushObjectInstance.HCZBreakableBarState.reset();
        HCZWaterRushObjectInstance.HCZWaterRushPaletteCycleGate.reset();
        Aiz2BossEndSequenceState.reset();
        AizCollapsingLogBridgeObjectInstance.setDrawBridgeBurnActive(false);
        AizHollowTreeObjectInstance.resetTreeRevealCounter();
        AizPlaneIntroInstance.resetIntroPhaseState();
        IczSnowboardArtLoader.reset();
        snowboardCustomArt.close();
    }

    @Override
    public void retainAizFireOverlay(byte[] tiles8x8) {
        aizPreparedTransitionArt.retainFireOverlay(tiles8x8);
    }

    @Override
    public byte[] aizFireOverlayCopy() {
        return aizPreparedTransitionArt.fireOverlayCopy();
    }

    @Override
    public int aizFireOverlayTileCount() {
        return aizPreparedTransitionArt.fireOverlayTileCount();
    }

    private void clearPostTransitionHandoffState() {
        hczPendingPostTransitionCutscene = false;
        mgzPendingPostTransitionRelease = false;
        cnzPendingPostTransitionRelease = false;
        cnzPendingPostTransitionAct2SizeFrames = 0;
        cnzPostTransitionAct2SizeActive = false;
        cnzAct2MaxXAccumulator = 0;
        cnzAct2MinYAccumulator = 0;
        cnzAct2MaxYAccumulator = 0;
    }
    /**
     * Intercepts pit death in S3K bonus stages (Gumball, Pachinko, Slots).
     * ROM: Obj_GumballMachine init does st (Disable_death_plane).w — bonus
     * stages don't kill the player for falling off the bottom. Instead,
     * falling through triggers the stage exit via the exit trigger child.
     * Player_Boundary_CheckBottom returns when Disable_death_plane is set;
     * suppressing death must not request an exit ahead of the stage's own objects.
     */
    @Override
    public boolean interceptPitDeath(AbstractPlayableSprite player) {
        if (mgzEvents != null && mgzEvents.isBossTransitionDeathPlaneDisabled()) {
            return true;
        }
        // ROM loc_6C4BE sets Disable_death_plane in the later MGZ end-boss
        // object slot. Player_LevelBound runs earlier in the same RunObjects
        // pass, so expose that already-determined write from the boss's native
        // routine/terrain state instead of briefly killing and reviving Sonic.
        ObjectManager objectManager = GameServices.levelOrNull() != null
                ? GameServices.levelOrNull().getObjectManager()
                : null;
        if (mgzEvents != null && objectManager != null
                && objectManager.activeObjectsOfType(MgzDrillingRobotnikInstance.class).stream()
                .anyMatch(MgzDrillingRobotnikInstance::willPublishDeathPlaneDisableThisObjectPass)) {
            return true;
        }
        if (objectManager != null
                && objectManager.activeObjectsOfType(LbzFinalBoss2Instance.class).stream()
                .anyMatch(LbzFinalBoss2Instance::hasPublishedDeathPlaneDisable)) {
            return true;
        }
        if (isInBonusStage()) {
            // ROM Player_Boundary_CheckBottom: Disable_death_plane bypasses
            // the kill only. loc_61076 owns the Gumball Restart_level_flag write.
            return true; // Suppress death
        }
        return false;
    }

    private boolean isInBonusStage() {
        return currentZone == Sonic3kZoneIds.ZONE_GUMBALL
                || currentZone == Sonic3kZoneIds.ZONE_GLOWING_SPHERE
                || currentZone == Sonic3kZoneIds.ZONE_SLOT_MACHINE;
    }

    // =========================================================================
    // RewindSnapshottable extra-state hooks (C.4)
    // =========================================================================

    /** Accessor for test/diagnostic use — returns the S3K zone event handler for AIZ. */
    public Sonic3kAIZEvents getAizEventsForTest()  { return aizEvents; }
    /** Accessor for test/diagnostic use — returns the S3K zone event handler for HCZ. */
    public Sonic3kHCZEvents getHczEventsForTest()  { return hczEvents; }
    public Sonic3kFBZEvents getFbzEventsForTest()  { return fbzEvents; }

    public com.openggf.game.sonic3k.events.Sonic3kLRZEvents getLrzEventsForTest() { return lrzEvents; }
    /** Accessor for test/diagnostic use — returns the S3K zone event handler for CNZ. */
    public Sonic3kCNZEvents getCnzEventsForTest()  { return cnzEvents; }
    /** Accessor for test/diagnostic use — returns the S3K zone event handler for MGZ. */
    public Sonic3kMGZEvents getMgzEventsForTest()  { return mgzEvents; }
    /** Accessor for test/diagnostic use — returns the S3K zone event handler for MHZ. */
    public Sonic3kMHZEvents getMhzEventsForTest()  { return mhzEvents; }

    @Override
    protected byte[] captureExtra() {
        // Layout:
        //   30 bytes  manager-level (bootstrap mode ordinal + 4 booleans + CNZ release/size counters + size-change state)
        //   1 byte    aiz handler present flag
        //   4 bytes   aiz schema payload length, when present
        //   N bytes   aiz schema payload, when present
        //   1 byte    hcz handler present flag
        //   4 bytes   hcz schema payload length, when present
        //   N bytes   hcz schema payload, when present
        //   1 byte    cnz handler present flag
        //   4 bytes   cnz schema payload length, when present
        //   N bytes   cnz schema payload, when present
        //   1 byte    mgz handler present flag
        //   4 bytes   mgz schema payload length, when present
        //   N bytes   mgz schema payload, when present
        //   1 byte    mhz handler present flag
        //   4 bytes   mhz schema payload length, when present
        //   N bytes   mhz schema payload, when present
        //   1 byte    icz handler present flag
        //   4 bytes   icz schema payload length, when present
        //   N bytes   icz schema payload, when present
        //   1 byte    lbz handler present flag
        //   4 bytes   lbz schema payload length, when present
        //   N bytes   lbz schema payload, when present
        //   28 bytes  fixed Breathing_bubbles/Breathing_bubbles_P2 sidecars
        //   4 bytes   fixed-air countdown owning zone
        //   4 bytes   fixed-air countdown owning act
        byte[] aizBytes = aizEvents != null ? aizEvents.captureAizState() : null;
        byte[] hczBytes = hczEvents != null ? hczEvents.captureHczState() : null;
        byte[] cnzBytes = cnzEvents != null ? ZoneEventSchemaSidecar.capture(cnzEvents) : null;
        byte[] mgzBytes = mgzEvents != null ? mgzEvents.captureMgzState() : null;
        byte[] mhzBytes = mhzEvents != null ? mhzEvents.captureMhzState() : null;
        byte[] iczBytes = iczEvents != null ? iczEvents.captureIczState() : null;
        byte[] lbzBytes = lbzEvents != null ? lbzEvents.captureLbzState() : null;
        int size = EXTRA_MANAGER_BYTES;
        size += aizBytes != null ? 1 + Integer.BYTES + aizBytes.length : 1;
        size += hczBytes != null ? 1 + Integer.BYTES + hczBytes.length : 1;
        size += cnzBytes != null ? 1 + Integer.BYTES + cnzBytes.length : 1;
        size += mgzBytes != null ? 1 + Integer.BYTES + mgzBytes.length : 1;
        size += mhzBytes != null ? 1 + Integer.BYTES + mhzBytes.length : 1;
        size += iczBytes != null ? 1 + Integer.BYTES + iczBytes.length : 1;
        size += lbzBytes != null ? 1 + Integer.BYTES + lbzBytes.length : 1;
        size += S3kFixedAirCountdownManager.REWIND_STATE_BYTES + 4 * Integer.BYTES + 2;
        java.nio.ByteBuffer buf = java.nio.ByteBuffer.allocate(size);
        // Manager-level
        buf.put((byte) bootstrap.mode().ordinal());
        buf.put((byte) (introFallActiveOnPlayer  ? 1 : 0));
        buf.put((byte) tailsSoloFlyInRoutine);
        buf.put((byte) (introFallActiveOnSidekick ? 1 : 0));
        buf.put((byte) (hczPendingPostTransitionCutscene ? 1 : 0));
        buf.put((byte) (mgzPendingPostTransitionRelease  ? 1 : 0));
        // Keep the existing four-byte snapshot field width for compatibility.
        buf.putInt(cnzPendingPostTransitionRelease ? 1 : 0);
        buf.putInt(cnzPendingPostTransitionAct2SizeFrames);
        buf.put((byte) (cnzPostTransitionAct2SizeActive ? 1 : 0));
        buf.putInt(0); // Reserved former CNZ min-X accumulator slot.
        buf.putInt(cnzAct2MaxXAccumulator);
        buf.putInt(cnzAct2MinYAccumulator);
        buf.putInt(cnzAct2MaxYAccumulator);
        // AIZ
        if (aizBytes != null) {
            buf.put((byte) 1);
            buf.putInt(aizBytes.length);
            buf.put(aizBytes);
        } else {
            buf.put((byte) 0);
        }
        // HCZ
        if (hczBytes != null) {
            buf.put((byte) 1);
            buf.putInt(hczBytes.length);
            buf.put(hczBytes);
        } else {
            buf.put((byte) 0);
        }
        // CNZ
        if (cnzBytes != null) {
            buf.put((byte) 1);
            buf.putInt(cnzBytes.length);
            buf.put(cnzBytes);
        } else {
            buf.put((byte) 0);
        }
        // MGZ
        if (mgzBytes != null) {
            buf.put((byte) 1);
            buf.putInt(mgzBytes.length);
            buf.put(mgzBytes);
        } else {
            buf.put((byte) 0);
        }
        // MHZ
        if (mhzBytes != null) {
            buf.put((byte) 1);
            buf.putInt(mhzBytes.length);
            buf.put(mhzBytes);
        } else {
            buf.put((byte) 0);
        }
        // ICZ
        if (iczBytes != null) {
            buf.put((byte) 1);
            buf.putInt(iczBytes.length);
            buf.put(iczBytes);
        } else {
            buf.put((byte) 0);
        }
        // LBZ
        if (lbzBytes != null) {
            buf.put((byte) 1);
            buf.putInt(lbzBytes.length);
            buf.put(lbzBytes);
        } else {
            buf.put((byte) 0);
        }
        fixedAirCountdownManager.writeRewindState(buf);
        buf.putInt(fixedAirCountdownZone);
        buf.putInt(fixedAirCountdownAct);
        buf.putInt(currentMusic);
        buf.put((byte) (sharedBossMusicLock ? 1 : 0));
        buf.putInt(sanctuaryMusicWait);
        buf.put((byte) (sanctuaryRestore ? 1 : 0));
        return buf.array();
    }

    @Override
    protected void restoreExtra(byte[] extra) {
        if (extra == null || extra.length < 5) {
            return;
        }
        if (!hasValidExtraFraming(extra)) {
            LOG.warning("Skipping malformed S3K level-event rewind extra: invalid sidecar framing");
            return;
        }
        java.nio.ByteBuffer buf = java.nio.ByteBuffer.wrap(extra);
        // Manager-level
        int modeOrdinal = buf.get() & 0xFF;
        Sonic3kLoadBootstrap.Mode[] modes = Sonic3kLoadBootstrap.Mode.values();
        Sonic3kLoadBootstrap.Mode mode = (modeOrdinal < modes.length) ? modes[modeOrdinal] : Sonic3kLoadBootstrap.Mode.NORMAL;
        bootstrap = new Sonic3kLoadBootstrap(mode, bootstrap.introStartPosition());
        introFallActiveOnPlayer           = buf.get() != 0;
        tailsSoloFlyInRoutine             = buf.get() & 0xFF;
        introFallActiveOnSidekick         = buf.get() != 0;
        hczPendingPostTransitionCutscene  = buf.get() != 0;
        mgzPendingPostTransitionRelease   = buf.get() != 0;
        cnzPendingPostTransitionRelease = buf.remaining() >= Integer.BYTES && buf.getInt() != 0;
        cnzPendingPostTransitionAct2SizeFrames = buf.remaining() >= Integer.BYTES ? buf.getInt() : 0;
        cnzPostTransitionAct2SizeActive = buf.remaining() >= 1 && buf.get() != 0;
        if (buf.remaining() >= Integer.BYTES) {
            buf.getInt(); // Former CNZ min-X accumulator.
        }
        cnzAct2MaxXAccumulator = buf.remaining() >= Integer.BYTES ? buf.getInt() : 0;
        cnzAct2MinYAccumulator = buf.remaining() >= Integer.BYTES ? buf.getInt() : 0;
        cnzAct2MaxYAccumulator = buf.remaining() >= Integer.BYTES ? buf.getInt() : 0;
        // AIZ
        if (buf.remaining() >= 1) {
            boolean aizPresent = buf.get() != 0;
            if (aizPresent) {
                if (buf.remaining() < Integer.BYTES) {
                    return;
                }
                int aizLength = buf.getInt();
                if (aizLength < 0 || buf.remaining() < aizLength) {
                    return;
                }
                byte[] bytes = new byte[aizLength];
                buf.get(bytes);
                if (aizEvents != null) {
                    restoreAizSidecar(bytes);
                }
            }
        }
        // HCZ
        if (buf.remaining() >= 1) {
            boolean hczPresent = buf.get() != 0;
            if (hczPresent) {
                if (buf.remaining() < Integer.BYTES) {
                    return;
                }
                int hczLength = buf.getInt();
                if (hczLength < 0 || buf.remaining() < hczLength) {
                    return;
                }
                byte[] bytes = new byte[hczLength];
                buf.get(bytes);
                if (hczEvents != null) {
                    restoreHczSidecar(bytes);
                }
            }
        }
        // CNZ
        if (buf.remaining() >= 1) {
            boolean cnzPresent = buf.get() != 0;
            if (cnzPresent) {
                if (buf.remaining() < Integer.BYTES) {
                    return;
                }
                int cnzLength = buf.getInt();
                if (cnzLength < 0 || buf.remaining() < cnzLength) {
                    return;
                }
                byte[] bytes = new byte[cnzLength];
                buf.get(bytes);
                if (cnzEvents != null) {
                    restoreCnzSidecar(bytes);
                }
            }
        }
        // MGZ
        if (buf.remaining() >= 1) {
            boolean mgzPresent = buf.get() != 0;
            if (mgzPresent) {
                if (buf.remaining() < Integer.BYTES) {
                    return;
                }
                int mgzLength = buf.getInt();
                if (mgzLength < 0 || buf.remaining() < mgzLength) {
                    return;
                }
                byte[] bytes = new byte[mgzLength];
                buf.get(bytes);
                if (mgzEvents != null) {
                    restoreMgzSidecar(bytes);
                }
            }
        }
        // MHZ
        if (buf.remaining() >= 1) {
            boolean mhzPresent = buf.get() != 0;
            if (mhzPresent) {
                if (buf.remaining() < Integer.BYTES) {
                    return;
                }
                int mhzLength = buf.getInt();
                if (mhzLength < 0 || buf.remaining() < mhzLength) {
                    return;
                }
                byte[] bytes = new byte[mhzLength];
                buf.get(bytes);
                if (mhzEvents != null) {
                    restoreMhzSidecar(bytes);
                }
            }
        }
        // ICZ
        if (buf.remaining() >= 1) {
            boolean iczPresent = buf.get() != 0;
            if (iczPresent) {
                if (buf.remaining() < Integer.BYTES) {
                    return;
                }
                int iczLength = buf.getInt();
                if (iczLength < 0 || buf.remaining() < iczLength) {
                    return;
                }
                byte[] bytes = new byte[iczLength];
                buf.get(bytes);
                if (iczEvents != null) {
                    restoreIczSidecar(bytes);
                }
            }
        }
        // LBZ
        if (buf.remaining() >= 1) {
            boolean lbzPresent = buf.get() != 0;
            if (lbzPresent) {
                if (buf.remaining() < Integer.BYTES) {
                    return;
                }
                int lbzLength = buf.getInt();
                if (lbzLength < 0 || buf.remaining() < lbzLength) {
                    return;
                }
                byte[] bytes = new byte[lbzLength];
                buf.get(bytes);
                if (lbzEvents != null) {
                    restoreLbzSidecar(bytes);
                }
            }
        }
        if (buf.remaining() >= S3kFixedAirCountdownManager.REWIND_STATE_BYTES) {
            fixedAirCountdownManager.readRewindState(buf);
        }
        resetMusic(-1);
        if (buf.remaining() >= 2 * Integer.BYTES) {
            fixedAirCountdownZone = buf.getInt();
            fixedAirCountdownAct = buf.getInt();
            if (buf.remaining() >= 2 * Integer.BYTES + 2) {
                currentMusic = buf.getInt();
                sharedBossMusicLock = buf.get() != 0;
                sanctuaryMusicWait = buf.getInt();
                sanctuaryRestore = buf.get() != 0;
            }
        } else {
            // Older snapshots predate the owner metadata. Treat the restored
            // countdown as unowned so a later init cannot mistake it for a
            // seamless continuation in the wrong zone.
            fixedAirCountdownZone = -1;
            fixedAirCountdownAct = -1;
        }
    }

    @Override
    public void restore(com.openggf.game.rewind.snapshot.LevelEventSnapshot snapshot) {
        byte[] extra = snapshot.extra();
        if ((hczEvents != null || aizEvents != null || mhzEvents != null || lbzEvents != null || iczEvents != null || mgzEvents != null) && extra != null && extra.length >= 5 && !hasValidExtraFraming(extra)) {
            LOG.warning("Skipping malformed S3K level-event snapshot before base-state restoration");
            return;
        }
        super.restore(snapshot);
    }

    private boolean hasValidExtraFraming(byte[] extra) {
        if (extra.length < 5) {
            return false;
        }
        if (extra.length < EXTRA_MANAGER_BYTES) {
            return true;
        }
        java.nio.ByteBuffer buf = java.nio.ByteBuffer.wrap(extra);
        buf.position(EXTRA_MANAGER_BYTES);
        if (!skipAizSidecar(buf)) {
            return false;
        }
        if (!skipHczSidecar(buf)) {
            return false;
        }
        if (!skipLengthPrefixedSidecar(buf,
                () -> expectedSidecarBytes(cnzEvents, Sonic3kLevelEventManager::newCnzFramingProbe))) {
            return false;
        }
        if (!skipMgzSidecar(buf)) {
            return false;
        }
        if (!skipMhzSidecar(buf)) {
            return false;
        }
        if (!skipIczSidecar(buf)) {
            return false;
        }
        if (!skipLbzSidecar(buf)) {
            return false;
        }
        return buf.remaining() == 0
                || buf.remaining() >= S3kFixedAirCountdownManager.REWIND_STATE_BYTES;
    }

    private static boolean skipLengthPrefixedSidecar(
            java.nio.ByteBuffer buf,
            java.util.function.IntSupplier expectedLength) {
        if (buf.remaining() < 1) {
            return true;
        }
        boolean present = buf.get() != 0;
        if (!present) {
            return true;
        }
        if (buf.remaining() < Integer.BYTES) {
            return false;
        }
        int length = buf.getInt();
        if (length != expectedLength.getAsInt() || buf.remaining() < length) {
            return false;
        }
        buf.position(buf.position() + length);
        return true;
    }

    private static int expectedSidecarBytes(
            Object handler,
            java.util.function.Supplier<Object> fallback) {
        return ZoneEventSchemaSidecar.capture(handler != null ? handler : fallback.get()).length;
    }

    private static boolean skipAizSidecar(java.nio.ByteBuffer buf) {
        if (buf.remaining() < 1 || buf.get() == 0) return true;
        if (buf.remaining() < 4) return false;
        int length = buf.getInt();
        if (length < 0 || length > buf.remaining()) return false;
        byte[] payload = new byte[length]; buf.get(payload);
        return Sonic3kAIZEvents.hasValidAizState(payload);
    }

    private static boolean skipHczSidecar(java.nio.ByteBuffer buf) {
        if (buf.remaining() < 1 || buf.get() == 0) {
            return true;
        }
        if (buf.remaining() < Integer.BYTES) {
            return false;
        }
        int length = buf.getInt();
        if (length < 0 || length > buf.remaining()) {
            return false;
        }
        byte[] payload = new byte[length];
        buf.get(payload);
        // Validate the whole composed payload before any manager scalar changes.
        return Sonic3kHCZEvents.hasValidHczState(payload);
    }

    private static Object newCnzFramingProbe() {
        Sonic3kCNZEvents probe = new Sonic3kCNZEvents();
        probe.init(0);
        return probe;
    }

    private static boolean skipMgzSidecar(java.nio.ByteBuffer buf) {
        if (buf.remaining() < 1 || buf.get() == 0) return true;
        if (buf.remaining() < 4) return false;
        int length = buf.getInt();
        if (length < 0 || length > buf.remaining()) return false;
        byte[] bytes = new byte[length];
        buf.get(bytes);
        return Sonic3kMGZEvents.hasValidMgzState(bytes);
    }

    private static boolean skipIczSidecar(java.nio.ByteBuffer buf) {
        if (buf.remaining() < 1 || buf.get() == 0) return true;
        if (buf.remaining() < 4) return false;
        int length = buf.getInt();
        if (length < 0 || length > buf.remaining()) return false;
        byte[] payload = new byte[length];
        buf.get(payload);
        return Sonic3kICZEvents.hasValidIczState(payload);
    }

    private boolean skipLbzSidecar(java.nio.ByteBuffer buf) {
        if (buf.remaining() < 1 || buf.get() == 0) return true;
        if (buf.remaining() < 4) return false;
        int length = buf.getInt();
        if (length < 0 || length > buf.remaining()) return false;
        byte[] bytes = new byte[length]; buf.get(bytes);
        return lbzEvents == null ? Sonic3kLBZEvents.hasValidLbzState(bytes) : lbzEvents.hasCompatibleLbzState(bytes);
    }

    private void restoreAizSidecar(byte[] bytes) {
        // restore() validates the whole composed payload on an isolated AIZ owner
        // before touching manager state. Apply uses the same field codecs, with no
        // runtime/service lookup; facade discard only clears derived references.
        // A target-dependent decode failure has no production path to roll back.
        aizEvents.restoreAizState(bytes);
        aizEvents.discardHardwareWorkFacadesAfterRewind();
    }

    private void restoreHczSidecar(byte[] bytes) {
        byte[] before = hczEvents.captureHczState();
        try {
            hczEvents.restoreHczState(bytes);
            hczEvents.discardHardwareWorkFacadesAfterRewind();
        } catch (RuntimeException e) {
            try {
                hczEvents.restoreHczState(before);
                hczEvents.discardHardwareWorkFacadesAfterRewind();
            } catch (RuntimeException rollbackFailure) {
                e.addSuppressed(rollbackFailure);
            }
            LOG.warning("Skipping malformed HCZ zone-event rewind sidecar: " + e.getMessage());
        }
    }

    private void restoreCnzSidecar(byte[] bytes) {
        byte[] before = ZoneEventSchemaSidecar.capture(cnzEvents);
        try {
            ZoneEventSchemaSidecar.restore(cnzEvents, bytes);
        } catch (RuntimeException e) {
            try {
                ZoneEventSchemaSidecar.restore(cnzEvents, before);
            } catch (RuntimeException rollbackFailure) {
                e.addSuppressed(rollbackFailure);
            }
            LOG.warning("Skipping malformed CNZ zone-event rewind sidecar: " + e.getMessage());
        }
    }

    private void restoreMgzSidecar(byte[] bytes) {
        // MGZ's complete payload has already passed the pre-restore validation.
        // Unexpected schema/runtime failures must reach the caller, not be swallowed.
        mgzEvents.restoreMgzState(bytes);
    }

    private void restoreMhzSidecar(byte[] bytes) { mhzEvents.restoreMhzState(bytes); }

    private static boolean skipMhzSidecar(java.nio.ByteBuffer buf) {
        if (buf.remaining() < 1 || buf.get() == 0) return true;
        if (buf.remaining() < 4) return false;
        int length = buf.getInt();
        if (length < 0 || length > buf.remaining()) return false;
        byte[] payload = new byte[length]; buf.get(payload);
        return Sonic3kMHZEvents.hasValidMhzState(payload);
    }

    private void restoreIczSidecar(byte[] bytes) {
        // hasValidExtraFraming validates the complete ICZ component before any
        // manager state changes. Unexpected restore/cleanup failures belong to
        // the caller; they must not become a logged malformed-input fallback.
        iczEvents.restoreIczState(bytes);
        iczEvents.discardHardwareWorkFacadesAfterRewind();
    }

    private void restoreLbzSidecar(byte[] bytes) {
        // Complete structural and bound-identity preflight already ran before
        // super.restore. Unexpected owner/service failures must abort restore.
        lbzEvents.restoreLbzState(bytes);
        lbzEvents.discardHardwareWorkFacadesAfterRewind();
    }
}

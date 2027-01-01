package com.openggf.game.sonic2;

import static com.openggf.game.sonic2.Sonic2RomAddresses.address;

import com.openggf.game.AbstractLevelInitProfile;
import com.openggf.game.InitStep;
import com.openggf.game.LevelLoadContext;
import com.openggf.game.LevelLoadRuntimeAccess;
import com.openggf.game.GameServices;
import com.openggf.game.ObjectArtOverlayProvider;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.internal.NativeFreshLevelLoadProfile;
import com.openggf.game.internal.NativeLevelLoadPlan;
import com.openggf.game.internal.TitleCardVintPublication;
import com.openggf.game.sonic2.titlecard.TitleCardManager;
import com.openggf.level.NativeLevelLoadAccess;
import com.openggf.game.sonic2.resources.Sonic2PlcService;
import com.openggf.game.sonic2.scroll.Sonic2Ripple;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.game.sonic2.resources.Sonic2RuntimePlcPublisher;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import com.openggf.game.sonic2.timing.Sonic2LevelMusicScheduler;
import com.openggf.game.sonic2.timing.Sonic2PreBgmTimingModel;
import com.openggf.game.resources.PlcLifecyclePhase;
import com.openggf.game.resources.SkippedPresentationPlcLifecycle;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.data.RetailRomRevision;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Phase;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;

import java.util.List;
import java.io.IOException;
import java.util.logging.Logger;

/**
 * Sonic 2 level initialization profile.
 * <p>
 * Aligned to the S2 {@code Level:} routine at {@code s2.asm:4757} (57 steps
 * across phases A-J). The teardown steps undo the state set up by that routine.
 * <p>
 * S2-specific characteristics:
 * <ul>
 *   <li>Single PLC queue ({@code LoadPLC}/{@code RunPLC_RAM})</li>
 *   <li>Dual-path collision model ({@code LoadCollisionIndexes} → PRIMARY + SECONDARY)</li>
 *   <li>Zone-specific setup: CPZ pylon ({@code ObjID_CPZPylon}), OOZ oil surface</li>
 *   <li>Player spawn BEFORE game state init (phases G→H)</li>
 *   <li>{@code Level_started_flag} set AFTER title card exit (phase J, step 56)</li>
 * </ul>
 *
 * @see <a href="docs/plans/2026-02-27-rom-driven-init-profiles-design.md">
 *      Design doc: Sonic 2 Level Init Profile (57 steps)</a>
 */
public class Sonic2LevelInitProfile extends AbstractLevelInitProfile implements
        com.openggf.game.internal.LevelMotionPresentation, NativeFreshLevelLoadProfile,
        com.openggf.game.internal.SpriteTablePublication.OnService {
    @Override
    public boolean collectsLevelPicture(PlcLifecyclePhase phase) {
        // Level_MainLoop (s2.asm:5088-5113) completes deformation and BuildSprites
        // before the next wait. Vint_Level (s2.asm:754-792) publishes that scroll,
        // sprite table and queued player art together. The fixBugs=1 alternate
        // table is for two-player mode, which has its own level profile.
        return phase == PlcLifecyclePhase.ORDINARY_LEVEL || phase == PlcLifecyclePhase.NORMAL_PAUSE;
    }

    @Override
    public boolean startsInactiveLevelRequestsAtLoopTail() {
        // Obj01_Gone writes Level_Inactive_flag inside RunObjects. Level_MainLoop
        // branches immediately, so the next interrupt belongs to Pal_FadeToBlack
        // (s2.asm:38346-38353,5095-5097,4764-4769,3370-3382).
        return true;
    }

    private static final Logger LOGGER = Logger.getLogger(
            Sonic2LevelInitProfile.class.getName());
    private static final int LEVEL_ENTRY_FADE_OUT_REQUEST = 0xF9;
    /** Fixed length of the s2.asm:5060-5066 title-card leave loop. */
    private static final int TITLE_CARD_LEAVE_LOOP_FRAMES = 25;

    /**
     * {@code Level:} dispatches {@code RunObjects} once at s2.asm:5006 -- after
     * {@code InitPlayers} (s2.asm:4945) and after the {@code ObjectsManager} /
     * {@code RingsManager} / {@code SpecialCNZBumpers} calls at s2.asm:5003-5005
     * -- before it arms the leave flags at s2.asm:5056-5058 and enters the
     * leave loop. That pass is not preceded by a {@code WaitForVint} of its
     * own: the previous vertical interrupt is the one at s2.asm:4923-4924, back
     * when the players did not yet exist. So the omitted presentation runs
     * {@code 1 + 25} player object passes but only the leave loop's 25
     * V-blanks, and the first of those V-blanks drains the queue built by this
     * leading pass.
     */
    private static final int TITLE_CARD_LEADING_OBJECT_PASSES = 1;

    private final Sonic2LevelEventManager levelEventManager;
    private final Sonic2PlayerArtModeAuthority playerArtModeAuthority;
    private final Sonic2LevelMusicScheduler levelMusicScheduler;
    private boolean priorWaterFlag;
    private Sonic2NativeTitleStart nativeTitleStart;

    public Sonic2LevelInitProfile(Sonic2LevelEventManager levelEventManager) {
        this(levelEventManager, () -> Sonic2PlayerArtModeAuthority.onePlayer(
                levelEventManager.getPlayerCharacter()).initialLifePlc(),
                new Sonic2LevelMusicScheduler());
    }

    public Sonic2LevelInitProfile(Sonic2LevelEventManager levelEventManager,
                                  Sonic2PlayerArtModeAuthority playerArtModeAuthority) {
        this(levelEventManager, playerArtModeAuthority,
                new Sonic2LevelMusicScheduler());
    }

    public Sonic2LevelInitProfile(Sonic2LevelEventManager levelEventManager,
                                  Sonic2PlayerArtModeAuthority playerArtModeAuthority,
                                  Sonic2LevelMusicScheduler levelMusicScheduler) {
        this.levelEventManager = levelEventManager;
        this.playerArtModeAuthority = playerArtModeAuthority;
        this.levelMusicScheduler = levelMusicScheduler;
    }

    @Override
    public NativeLevelLoadPlan freshLevelLoadPlan(LevelLoadContext context) {
        var manager = GameServices.level();
        if (!NativeLevelLoadAccess.hasPhaseAdmission(manager) || !context.permitsInitialProcessSpritesRequest()
                || !context.isShowTitleCard() || !(manager.getGame() instanceof Sonic2 game)
                || !(GameServices.module().getTitleCardProvider() instanceof TitleCardManager title)
                || GameServices.sprites().getSidekicks().size() > 1
                || GameServices.module().getZoneRegistry().modZoneRuntimeContribution(context.getLevelIndex()) != null) {
            return freshDisplayOnlyPlan(context);
        }
        try {
            var program = game.nativeLevelProgram();
            if (program == null) return null;
            context.setTitleCardRequiredInHeadlessMode(true);
            if (!NativeLevelLoadAccess.retainsTitlePresentation(manager, context)) return null;
            var start = new Sonic2NativeTitleStart(manager, context, program, title);
            nativeTitleStart = start;
            return start.plan(levelLoadSteps(context), () -> {
                start.close();
                if (nativeTitleStart == start) nativeTitleStart = null;
            });
        } catch (IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
    }

    private NativeLevelLoadPlan freshDisplayOnlyPlan(LevelLoadContext ctx) {
        var manager = GameServices.level();
        if (!NativeLevelLoadAccess.hasPhaseAdmission(manager)
                || !ctx.permitsInitialProcessSpritesRequest()
                || GameServices.module().getZoneRegistry().modZoneRuntimeContribution(ctx.getLevelIndex()) != null) {
            return null;
        }
        var rom = manager.getWorldSession().getDataSource().rom().orElse(null);
        if (rom == null) return null;
        try {
            var reader = RomByteReader.fromRom(rom);
            if (RetailRomRevision.detect(reader) != RetailRomRevision.S2_REV01) return null;
            var inputs = Sonic2LevelDisplayLoad.select(reader, ctx.getLevelIndex());
            var title = (TitleCardManager) GameServices.module().getTitleCardProvider();
            boolean callerOwnsTitle = manager.getTransitions().isResultsReturnCardOwnedByCaller();
            // The restart and results callers scope their title policy to the
            // load request. Select it before either can return from a HOLD.
            var selectedTitleRequest = NativeLevelLoadAccess.selectTitleRequest(manager, ctx);
            var steps = levelLoadSteps(ctx);
            var prefix = new java.util.ArrayList<InitStep>();
            var suffix = new java.util.ArrayList<InitStep>();
            boolean beforeDisplay = true;
            for (var step : steps) {
                if (step.name().equals("LoadLevelData")) beforeDisplay = false;
                if (step.name().equals("InitObjectSystem")) {
                    suffix.add(new InitStep(step.name(), step.romRoutine(), () -> {
                        var source = manager.getObjectManager();
                        int clock = source.getVblaCounter();
                        int phase = source.getVIntRunCounterPhaseOffset();
                        step.execute();
                        var destination = manager.getObjectManager();
                        destination.initVblaCounter(clock);
                        destination.initVIntRunCounterPhaseOffset(phase);
                    }));
                } else if (step.name().equals("RequestTitleCard")) {
                    suffix.add(new InitStep(step.name(), step.romRoutine(), selectedTitleRequest));
                } else {
                    (beforeDisplay ? prefix : suffix).add(step);
                }
            }
            suffix.add(new InitStep("PublishLevelDisplayCompletion",
                    "Level_TtlCard (s2.asm:4913-4924) starts the prepared title loop",
                    () -> {
                        if (callerOwnsTitle) manager.consumeTitleCardRequest();
                        NativeLevelLoadAccess.playerAssemblyReady(manager);
                        NativeLevelLoadAccess.titlePrefixPrepared(manager);
                    }));
            return new NativeLevelLoadPlan(List.of(
                    NativeLevelLoadPlan.Section.steps(prefix),
                    new NativeLevelLoadPlan.Section(Phase.DISPLAY_CLEAR, () -> inputs, () -> true,
                            List.of(new InitStep("ClearLevelDisplaySprites",
                                    "ClearScreen (s2.asm:1458-1484) clears the display's sprite table",
                                    () -> NativeLevelLoadAccess.clearLevelDisplaySprites(manager))),
                            List.of(new InitStep("PrepareLevelTitleArt",
                                    "LoadTitleCard (s2.asm:29221-29250) prepares the destination title art",
                                    () -> title.prepareLevelDisplayArt(manager.getCurrentZone())))),
                    NativeLevelLoadPlan.Section.steps(suffix)));
        } catch (IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
    }

    @Override
    public boolean resumesPendingLoadBeforeGameplay() {
        return nativeTitleStart == null || nativeTitleStart.preTitleDisplayPending();
    }

    @Override
    public boolean nativeCompletionConsumesTitleRow() {
        return nativeTitleStart != null;
    }

    @Override
    public void serviceLoadZeroRoutineVInt() {
        var level = GameServices.level();
        if (nativeTitleStart == null || nativeTitleStart.preTitleDisplayPending()) {
            NativeLevelLoadAccess.serviceZeroRoutineInitializationVInt(level);
            return;
        }
        var water = GameServices.waterOrNull();
        int zone = level.getFeatureZoneId();
        int act = level.getFeatureActId();
        if (water != null && water.isLiveWaterFlagSet(zone, act)) {
            // Vint_Lag (s2.asm:529-584) publishes the palette and retains the
            // previous sprite table. Neither branch drains player or title DMA.
            nativeTitleStart.publishWetZeroRoutinePalette(water, zone, act);
        } else {
            // Vint0_noWater (s2.asm:586-642), shipped fixBugs=0, uploads the
            // preceding SAT even in single-player. The fixed branch limits it to 2P.
            NativeLevelLoadAccess.publishInitialCpuSprites(level);
            TitleCardVintPublication.publish(GameServices.module().getTitleCardProvider());
        }
        NativeLevelLoadAccess.serviceZeroRoutineInitializationVInt(level);
    }

    @Override
    public List<InitStep> levelLoadSteps(LevelLoadContext ctx) {
        List<InitStep> steps = buildCoreSteps(ctx);
        if (!isPreviewCapture(ctx)) {
            steps.remove(1);
            steps.add(1, ioStep("ConfigureAudio",
                    "Configure the S2 request service before Level entry commands",
                    () -> GameServices.level().configureAudio()));
            steps.add(2, new InitStep("QueueLevelEntryFadeOut",
                    "S2 Level loc_3EC4: PlaySound(MusID_FadeOut) before ClearPLC",
                    () -> GameServices.level().beginLevelEntry()));
            steps.add(3, new InitStep("ScheduleLevelMusic",
                    "S2 Level load: arm the source-derived Level_PlayBgm boundary",
                    () -> scheduleLevelMusic(ctx)));
        }
        int initialPlcIndex = isPreviewCapture(ctx) ? 2 : 5;
        steps.add(initialPlcIndex, new InitStep("QueueInitialPlcs",
                "S2 Level: ClearPLC, level-header primary LoadPLC, LoadPLC Std2",
                () -> queueInitialPlcs(ctx)));
        // Level_ClrRam wipes MiscLevelVariables after the level's LoadPLC calls
        // (s2disasm/s2.asm:4806-4809), and RNG_seed lives inside that block
        // (s2disasm/s2.constants.asm:1412-1421,1467). Every act load therefore
        // starts from a zero seed, which RandomNumber's zero-sanity check turns
        // into $2A6D365A on the act's first draw (s2disasm/s2.asm:3975-3979).
        // Without this the seed carried across acts and every S2 RandomNumber
        // consumer downstream -- Obj28_InitRandom animal choice, the Egg Prison
        // release offsets, boss explosion offsets -- read a stream shifted by
        // the previous acts' draw count. Keep this S2-owned: S1 has the same
        // rule in its own profile and S3K clears a different range.
        steps.add(initialPlcIndex + 1, new InitStep("ResetRng",
                "S2 Level_ClrRam: clear RNG_seed with MiscLevelVariables",
                () -> {
                    var rng = GameServices.rngOrNull();
                    if (rng != null) {
                        rng.setSeed(0L);
                    }
                }));
        if (!isPreviewCapture(ctx)) {
            // Level (s2.asm:4857-4858) clears pending DMA before Level_LoadPal
            // and the first Vint_TitleCard, which services the now-empty queue.
            steps.add(initialPlcIndex + 2, new InitStep("DiscardPendingPlayerDma",
                    "S2 Level clears the pending player DMA before the title-card loop",
                    () -> {
                        var art = GameServices.dynamicArtLifecycleOrNull();
                        if (art != null) {
                            art.discardResidentPlayerArtForLevelLoad();
                        }
                    }));
        }
        if (ctx.isIncludePostLoadAssembly()) {
            if (!isPreviewCapture(ctx)) {
                steps.add(initialPlcIndex + 3, new InitStep("AssembleNativeSidekickRoster",
                        "S2 Level_ClrRam / InitPlayers: resolve fixed player slots before art",
                        () -> assembleNativeSidekickRoster(ctx)));
            }
            for (InitStep step : postLoadAssemblySteps(ctx)) {
                steps.add(step);
                if (!isPreviewCapture(ctx) && step.name().equals("InitCamera")) {
                    steps.add(new InitStep("InitLevelScroll",
                            "S2 LevelSizeLoad / DeformBgLayer: initialize the level's scroll state",
                            () -> initLevelScroll(ctx)));
                }
                if (!isPreviewCapture(ctx) && step.name().equals("SpawnSidekick")) {
                    steps.add(new InitStep("InitNativePlayerSpeedWords",
                            "S2 coalesced participant assembly: Obj01_Init / Obj02_Init",
                            () -> initializeParticipantSpeedWords(ctx)));
                }
            }
        }
        steps.add(new InitStep("InstallWaterSurfaceObjects",
                "Level_ChkWater (s2.asm:4954-4959) fills the two reserved surface slots", () -> {
                    var level = GameServices.level();
                    if (level.getZoneFeatureProvider() instanceof Sonic2ZoneFeatureProvider features) {
                        features.installWaterSurfaceObjects(level);
                    }
                }));
        return List.copyOf(steps);
    }

    private void assembleNativeSidekickRoster(LevelLoadContext ctx) {
        var world = LevelLoadRuntimeAccess.requireWorld(ctx);
        var sprites = LevelLoadRuntimeAccess.requireSprites(ctx);
        // Level_ClrRam (s2.asm:4806-4809) clears both player slots. InitPlayers
        // (s2.asm:5177-5196) leaves the second slot and its dust empty in
        // Sky Chase, Wing Fortress and Death Egg while keeping the selected team.
        if (world.getGameModule().isSidekickSuppressedForZone(world.getCurrentZone())) {
            sprites.removeTemporarySidekicks();
            SpriteManagerInternalAccess.retireAllSidekicksForRewind(sprites);
        } else {
            SpriteManagerInternalAccess.restoreRetiredSidekicksForReturn(sprites);
        }
    }

    private void initLevelScroll(LevelLoadContext ctx) {
        int zone = ctx.getLevel().getZoneIndex();
        if (zone == Sonic2ZoneConstants.ROM_ZONE_EHZ || zone == Sonic2ZoneConstants.ROM_ZONE_CPZ) {
            // Same-act restarts still reinitialize the cameras. InitCam_EHZ
            // (s2.asm:14926-14939) clears the ripple, InitCam_CPZ (s2.asm:15051-15059)
            // leaves it alone. A deferred load already ran the pre-upload scroll.
            GameServices.parallax().resetZoneState();
            if (zone == Sonic2ZoneConstants.ROM_ZONE_EHZ && nativeTitleStart == null) {
                var ripple = GameServices.module().getGameService(Sonic2Ripple.class);
                if (ripple != null) ripple.clear();
            }
        } else if (zone == Sonic2ZoneConstants.ROM_ZONE_SCZ) {
            // LevelSizeLoad (s2.asm:14665-14688) clears Dynamic_Resize_Routine,
            // and InitCam_SCZ (s2.asm:15090-15093) zeros the background words.
            // A death reload can keep the same zone/act key in the scroll owner.
            GameServices.parallax().resetZoneState();
            // The load's scroll call (s2.asm:4931-4932) follows LevelSizeLoad.
            // In SCZ, DeformBgLayer (s2.asm:15116-15120,15174-15184) skips
            // camera tracking but still reaches RunDynamicLevelEvents and then
            // SwScrl_SCZ, so LevEvents_SCZ_Routine1 (s2.asm:21842-21847)
            // arms Tornado_Velocity_X and the camera takes its first step
            // before any title-card object pass moves ObjB2 (loc_36776).
            var level = GameServices.level();
            GameServices.parallax().advanceCameraDrivenScroll(
                    level.getCurrentZone(), level.getCurrentAct(), GameServices.camera(), 0);
        }
    }

    private void initializeParticipantSpeedWords(LevelLoadContext ctx) {
        // Stock assembly is synchronous and has no speed-word consumer before this point.
        // Coalesces Obj01_Init (s2.asm:36187-36189) and
        // Obj02_Init (s2.asm:38907-38909);
        // it does not model pre-init RAM clear or exact first-RunObjects dispatch timing.
        var world = com.openggf.game.LevelLoadRuntimeAccess.requireWorld(ctx);
        var sprites = com.openggf.game.LevelLoadRuntimeAccess.requireSprites(ctx);
        var leader = sprites.getMainPlayable();
        if (leader != null) com.openggf.sprites.playable.PlayableSpriteInternalAccess.initializeNativeSpeedWords(leader, world);
        for (var follower : sprites.getSidekicks()) {
            com.openggf.sprites.playable.PlayableSpriteInternalAccess.initializeNativeSpeedWords(follower, world);
        }
    }

    @Override
    public void beginLevelEntry() {
        levelMusicScheduler.cancel();
        var level = GameServices.levelOrNull();
        var water = GameServices.waterOrNull();
        priorWaterFlag = level != null && level.getCurrentLevel() != null
                && water != null
                && water.isLiveWaterFlagSet(
                        level.getRomZoneId(), level.getRomActId());
        // Level (docs/s2disasm/s2.asm:4753-4765) writes MusID_FadeOut through
        // PlaySound/Sound_Queue.SFX0 before ClearPLC and Pal_FadeToBlack. The
        // negative Demo_mode_flag branch skips this only for credits demos;
        // Sonic 2's credits have no demo-level path in OpenGGF.
        GameServices.audio().playSfx(LEVEL_ENTRY_FADE_OUT_REQUEST);
    }

    private void scheduleLevelMusic(LevelLoadContext ctx) {
        var level = GameServices.levelOrNull();
        if (level == null) {
            levelMusicScheduler.cancel();
            return;
        }
        try {
            var music = level.prepareCurrentLevelMusic();
            if (music.isEmpty()) {
                levelMusicScheduler.cancel();
                return;
            }
            if (GameServices.module().getZoneRegistry()
                    .modZoneRuntimeContribution(ctx.getLevelIndex()) != null) {
                // Registered authored levels have opaque indices, not entries
                // in the ROM's LevelOrder table. Release their prepared request
                // at this ordered music step through the existing owner, which
                // also handles namespaced tracks and automatic-music controls.
                levelMusicScheduler.cancel();
                level.publishPreparedLevelMusic(music.getAsInt());
                return;
            }
            var region = Sonic2PreBgmTimingModel.Region.fromConfiguration(
                    GameServices.configuration().getString(SonicConfiguration.REGION));
            // The model costs ROM routines that key off Current_Zone /
            // Current_Act, so it needs the ROM ids, not the zone registry's
            // progression indices. This step runs before LoadLevelData, so the
            // loaded Level cannot supply them yet; read the destination pair
            // from the ROM's own LevelOrder table (s2disasm/s2.asm:28041,
            // read at s2.asm:27986) the way Sonic2.getZoneAct does.
            Rom rom = GameServices.rom().getRom();
            int levelOrderEntry = address(rom, Sonic2Constants.LEVEL_SELECT_ADDR)
                    + ctx.getLevelIndex() * 2;
            int romZoneId = Byte.toUnsignedInt(rom.readByte(levelOrderEntry));
            int romActId = Byte.toUnsignedInt(rom.readByte(levelOrderEntry + 1));
            var resolution = Sonic2PreBgmTimingModel.resolve(
                    rom, romZoneId, romActId,
                    playerArtModeAuthority.initialLifePlc(),
                    region, priorWaterFlag);
            if (resolution instanceof Sonic2PreBgmTimingModel.Resolved resolved) {
                // The engine reaches this seam where the old eager InitAudio
                // request ran.  The model costs the interrupt-masked body from
                // ClearScreen through Level_PlayBgm (s2.asm:4767-4911).
                levelMusicScheduler.arm(music.getAsInt(),
                        resolved.evidence().terminalRowBucket());
                return;
            }
            var unresolved = (Sonic2PreBgmTimingModel.Unresolved) resolution;
            levelMusicScheduler.cancel();
            LOGGER.warning(() -> "Refusing to arm S2 Level_PlayBgm: "
                    + unresolved.reason());
        } catch (IOException | RuntimeException failure) {
            levelMusicScheduler.cancel();
            LOGGER.warning(() -> "Refusing to arm S2 Level_PlayBgm: "
                    + failure.getMessage());
        }
    }

    @Override
    public void serviceLevelLoadVBlank() {
        levelMusicScheduler.serviceVBlank().ifPresent(musicId -> {
            if (GameServices.levelOrNull() != null) {
                GameServices.levelOrNull().publishPreparedLevelMusic(musicId);
            }
        });
    }

    @Override
    public void cancelPendingLevelLoadWork() {
        levelMusicScheduler.cancel();
        if (nativeTitleStart != null) {
            nativeTitleStart.close();
            nativeTitleStart = null;
        }
    }

    @Override
    public boolean isLevelMusicPublicationPending() {
        return levelMusicScheduler.pending();
    }

    private void queueInitialPlcs(LevelLoadContext ctx) {
        if (ctx.getLevel() == null || !com.openggf.game.resources.NativeLevelPlcPolicy.allows(ctx)) {
            return;
        }
        Sonic2PlcService plcService = GameServices.module().getGameService(Sonic2PlcService.class);
        if (plcService == null) {
            return;
        }
        try {
            Rom rom = GameServices.rom().getRom();
            int zone = ctx.getLevel().getZoneIndex();
            int offset = address(rom, Sonic2Constants.LEVEL_DATA_DIR) + zone * Sonic2Constants.LEVEL_DATA_DIR_ENTRY_SIZE;
            int primary = rom.readByte(offset) & 0xFF;
            // Retail 1P only queues the regional life cue for Player_mode == 2.
            java.util.OptionalInt lifePlc = playerArtModeAuthority.initialLifePlc();
            java.util.List<Sonic2PlcService.Operation> operations = new java.util.ArrayList<>();
            operations.add(Sonic2PlcService.clearOperation());
            if (primary != 0) operations.add(Sonic2PlcService.appendOperation(primary));
            operations.add(Sonic2PlcService.appendOperation(Sonic2Constants.PLC_STD2));
            lifePlc.ifPresent(id -> operations.add(Sonic2PlcService.appendOperation(id)));
            Sonic2PlcService.Operation[] transaction = operations.toArray(Sonic2PlcService.Operation[]::new);
            if (ObjectArtOverlayProvider.owner(GameServices.module().getObjectArtProvider())
                    instanceof Sonic2ObjectArtProvider artProvider
                    && GameServices.levelOrNull() != null
                    && GameServices.levelOrNull().getObjectRenderManager() != null) {
                Sonic2RuntimePlcPublisher.transact(artProvider, plcService,
                        GameServices.levelOrNull()::refreshObjectArtPatterns, transaction);
            } else {
                plcService.transact(transaction);
            }
        } catch (IOException failure) {
            throw new IllegalStateException("Failed to queue S2 initial PLCs", failure);
        }
    }

    @Override
    public void completeInitialPresentationPlcs() {
        if (!com.openggf.game.resources.NativeLevelPlcPolicy.allowsCurrent()) return;
        Sonic2PlcService plcService =
                GameServices.module().getGameService(Sonic2PlcService.class);
        if (plcService != null
                && GameServices.levelOrNull() != null
                && GameServices.levelOrNull().getCurrentLevel() != null) {
            try {
                completeInitialPresentationPlcs(
                        GameServices.rom().getRom(),
                        plcService,
                        GameServices.levelOrNull().getCurrentLevel().getZoneIndex());
            } catch (IOException failure) {
                throw new IllegalStateException(
                        "Failed to access S2 ROM for initial presentation PLCs",
                        failure);
            }
        }
    }

    static void completeInitialPresentationPlcs(
            Rom rom, Sonic2PlcService plcService, int zoneIndex) {
        SkippedPresentationPlcLifecycle.drain(
                plcService, PlcLifecyclePhase.LEVEL_TITLE_CARD,
                plcService::isBusy);
        try {
            int secondary = Sonic2PlcLoader.getZonePlcIds(rom, zoneIndex)[1];
            if (secondary != 0) {
                plcService.append(secondary);
            }
        } catch (IOException failure) {
            throw new IllegalStateException(
                    "Failed to append S2 post-title secondary PLC", failure);
        }
        // The secondary PLC enters the queue from loadZoneBlockMaps
        // (docs/s2disasm/s2.asm:20103-20110), which Level: calls at s2.asm:4939 --
        // still inside the title-card sequence. The title-card leave loop
        // (s2.asm:5060-5066) then runs VintID_TitleCard + RunPLC_RAM every frame
        // until TitleCard_Background unloads, before Level_StartGame /
        // Level_MainLoop (s2.asm:5086-5091). That loop is exactly 25 frames long,
        // fixed by the Obj34 leave routines and their RAM slot order
        // (s2.asm:27368-27374): TitleCard_Left runs Obj34_LeftPartOut for 5 frames
        // from titlecard_location $A (s2.asm:5058, 27518-27540: $A -> 6 -> 2 -> 0
        // -> -4 -> delete) and hands TitleCard_Bottom routine $10; Bottom runs
        // Obj34_BottomPartOut for frames 6..16, stepping titlecard_location by 4
        // until it reaches $28 (s2.asm:27542-27551); Background sits earlier in
        // slot order so it first sees routine $12 on frame 17 and runs
        // Obj34_BackgroundOutInit/Out for 9 frames, $F0 stepping by -$20 to -$30
        // (s2.asm:27587-27604), deleting itself on frame 25. A headless load omits
        // that presentation, so replay its PLC service here.
        SkippedPresentationPlcLifecycle.runIterations(
                plcService, PlcLifecyclePhase.LEVEL_TITLE_CARD,
                TITLE_CARD_LEAVE_LOOP_FRAMES);
    }

    @Override
    public int preLevelFadeOutFrames() {
        // Level: runs ClearPLC then Pal_FadeToBlack (s2.asm:4764-4765) before
        // it clears the screen, decompresses the title-card art and creates
        // Obj34 at s2.asm:4912. Pal_FadeToBlack is an unconditional
        // "move.w #$15,d4" dbf loop with one "bsr.w WaitForVint" per pass
        // (s2.asm:3370-3383), so it is 22 counted V-blank rows during which
        // the title card does not yet exist. Same shape as S1's PaletteFadeOut
        // (Sonic1LevelInitProfile.preLevelFadeOutFrames) -- the returning
        // level's card and its art therefore start 22 rows after the
        // results-screen handoff, not at it.
        return 22;
    }

    /**
     * The 25-frame title-card leave loop (s2.asm:5060-5066) runs after
     * InitPlayers (s2.asm:4945), so it is exactly the omitted presentation
     * window in which the player objects animate and load their DPLCs -- and
     * the leading s2.asm:5006 {@code RunObjects} pass, which runs with the
     * players already created, belongs to that window too.
     */
    @Override
    public int skippedPresentationPlayableFrames() {
        return TITLE_CARD_LEADING_OBJECT_PASSES + TITLE_CARD_LEAVE_LOOP_FRAMES;
    }

    /** {@inheritDoc} See {@link #TITLE_CARD_LEADING_OBJECT_PASSES}. */
    @Override
    public int skippedPresentationPlayableFramesBeforeFirstVBlank() {
        return TITLE_CARD_LEADING_OBJECT_PASSES;
    }

    @Override
    protected InitStep levelEventTeardownStep() {
        return new InitStep("ResetS2LevelEvents",
            "Undoes S2 zone event handlers (HTZ earthquake, boss arenas, CPZ/ARZ/CNZ events)",
            levelEventManager::resetState);
    }

    @Override
    protected InitStep perTestLeadStep() {
        return new InitStep("ResetS2LevelEvents",
            "Undoes S2 zone event handlers and object-level static state for test isolation",
            () -> {
                levelEventManager.resetState();
                ButtonVineTriggerManager.reset();
            });
    }
}

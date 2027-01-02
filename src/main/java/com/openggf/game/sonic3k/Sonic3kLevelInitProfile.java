package com.openggf.game.sonic3k;

import com.openggf.game.AbstractLevelInitProfile;
import com.openggf.game.InitStep;
import com.openggf.game.InitialProcessSpritesLifecycle;
import com.openggf.game.LevelLoadCause;
import com.openggf.game.LevelLoadContext;
import com.openggf.game.LevelLoadRuntimeAccess;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess;
import com.openggf.game.SidekickSpawnOffset;
import com.openggf.game.StaticFixup;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.AizKnucklesIntroInstance;
import com.openggf.game.sonic3k.objects.AizPlaneIntroInstance;
import com.openggf.game.sonic3k.objects.badniks.RhinobotBadnikInstance;
import com.openggf.level.LevelEntryInitialization;
import com.openggf.sprites.NativePositionOps;

import java.util.List;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;

/**
 * Sonic 3&K level initialization profile.
 * <p>
 * Aligned to the S3K {@code Level:} routine at {@code sonic3k.asm:7537} (65 steps
 * across phases A-Q). The teardown steps undo the state set up by that routine.
 * <p>
 * S3K-specific post-load characteristics:
 * <ul>
 *   <li>Sidekick X offset: -32px (ROM: {@code $20}), not S2's -40px</li>
 * </ul>
 */
public class Sonic3kLevelInitProfile extends AbstractLevelInitProfile
        implements com.openggf.game.internal.LevelMotionPresentation, com.openggf.game.internal.QueuedPatternDmaPublication,
        com.openggf.game.internal.SpriteTablePublication,
        com.openggf.game.internal.InitialLevelControllerPriming,
        com.openggf.game.internal.InitialLevelScrollPreparation,
        com.openggf.game.internal.NativeFreshLevelLoadProfile {
    private final Sonic3kLevelEventManager levelEventManager;
    private final Sonic3kFreshTitleCardSst freshTitleCardSst = new Sonic3kFreshTitleCardSst();
    private boolean nativeLoadScrollPrepared;

    private static final class FreshPhysicalClear implements Runnable {
        private final Sonic3kLevelInitProfile profile;
        private final LevelLoadContext context;
        private FreshPhysicalClear(Sonic3kLevelInitProfile profile, LevelLoadContext context) {
            this.profile = profile; this.context = context;
        }
        @Override public void run() {
            com.openggf.game.internal.NativePhysicalLevelLoad.clearFresh(
                    java.lang.invoke.MethodHandles.lookup(), this, profile, context);
            // LevelLoop (sonic3k.asm:7916-7928) branches back to Level on restart.
            // loc_5FC4 (sonic3k.asm:7543-7547) abandons both Kos queues before
            // Obj_TitleCardInit submits its archives. The outgoing world can
            // still queue art during our fade, so clear at the load boundary.
            // Fast hosted retries omit this title loop.
            if ((context.getLoadCause() == LevelLoadCause.FULL_DEATH_RELOAD
                    || context.getLoadCause() == LevelLoadCause.FULL_RESTART)
                    && context.isShowTitleCard()
                    && GameServices.level().runPolicy().deathRestart() == GameplayRunPolicy.DeathRestart.STOCK) {
                S3kRuntimeArtCoordinator.current().clearForLevelEntry();
            }
            // loc_60DE's Object_RAM clear (sonic3k.asm:7649-7652) also ends the last level's
            // Obj_TitleCard. An act that starts without a card would otherwise keep running it.
            var card = GameServices.module().getTitleCardProvider();
            if (card != null && !card.isComplete() && !callerOwnsTitle(GameServices.level())) card.reset();
        }
    }

    /** A bonus or results return installs its own card, possibly before the load. */
    private static boolean callerOwnsTitle(com.openggf.level.LevelManager manager) {
        var bonus = GameServices.bonusStageOrNull();
        boolean bonusActive = bonus != null && bonus.getActiveType() != null
                && bonus.getActiveType() != com.openggf.game.BonusStageType.NONE;
        return manager.isBonusStageReturn()
                || manager.getTransitions().isResultsReturnCardOwnedByCaller() || bonusActive;
    }

    Sonic3kFreshTitleCardSst freshTitleCardSst() { return freshTitleCardSst; }

    public Sonic3kLevelInitProfile(Sonic3kLevelEventManager levelEventManager) {
        this.levelEventManager = levelEventManager;
    }

    @Override
    public boolean startsInactiveLevelRequestsAtLoopTail() {
        // LevelLoop consumes Restart_level_flag after Process_Sprites
        // (sonic3k.asm:7925-7929).
        return true;
    }

    @Override
    public boolean continuesResultsLoadAfterFadeWait() {
        // SpecialStage_Results returns to Level; loc_5FF6's Pal_FadeToBlack
        // returns directly into loc_6000 (sonic3k.asm:7555-7568).
        return true;
    }

    @Override
    public com.openggf.game.internal.NativeLevelLoadPlan freshLevelLoadPlan(LevelLoadContext ctx) {
        var manager = GameServices.level();
        // Ordinary loads retain their synchronous assembly and rewindable title
        // boundary. An explicitly installed production phase client selects the
        // resumable execution of the same ROM work before any row is consulted.
        if (!com.openggf.level.NativeLevelLoadAccess.hasPhaseAdmission(manager)) return null;
        boolean callerOwnedTitle = callerOwnsTitle(manager);
        // The death fade branches back to Level, including the display
        // clear and the title's terrain handoff (sonic3k.asm:7555-7573,
        // 7760-7795). A titleless fast respawn never enters this path.
        boolean restart = ctx.getLoadCause() == LevelLoadCause.FULL_DEATH_RELOAD
                && ctx.isShowTitleCard() && manager.getTransitions().isLevelRoutineReentry();
        boolean nativeEntry = ctx.isQueueFreshLevelRuntimeArt() || callerOwnedTitle || restart;
        if (!ctx.permitsInitialProcessSpritesRequest() || !nativeEntry
                || GameServices.module().getZoneRegistry().modZoneRuntimeContribution(ctx.getLevelIndex()) != null
                || com.openggf.game.competition.NativeCompetitionRoster.from(manager.getWorldSession()) != null)
            return null;
        // Standalone headless loads omit the locked title loop. Keep their
        // immediate path; production handoffs explicitly retain its owner.
        boolean titleless = !callerOwnedTitle && com.openggf.level.NativeLevelLoadAccess.skipsInitialTitle(manager, ctx);
        if (!callerOwnedTitle && !titleless
                && !com.openggf.level.NativeLevelLoadAccess.retainsTitlePresentation(manager, ctx))
            return null;
        if (restart) ctx.setQueueFreshLevelRuntimeArt(true);
        ctx.setTitleCardRequiredInHeadlessMode(!titleless);
        nativeLoadScrollPrepared = false;
        try {
            var rom = manager.getWorldSession().getDataSource().rom().orElseThrow();
            var selected = new Sonic3k(rom).selectFreshLevelLoad(ctx.getLevelIndex());
            var selectedSst = freshTitleCardSst.select(ctx);
            Runnable defaultTitleRequest = com.openggf.level.NativeLevelLoadAccess.selectTitleRequest(manager, ctx);
            Runnable selectedTitleRequest = () -> {
                defaultTitleRequest.run();
                // The host already installed a bonus/results return card.
                // Retain its native handoff, without queuing a second card.
                if (callerOwnedTitle) manager.consumeTitleCardRequest();
            };
            var byName = new java.util.LinkedHashMap<String, InitStep>();
            for (var step : levelLoadSteps(ctx)) byName.put(step.name(), step);
            byName.put("PrepareFreshTitleCardSst", new InitStep("PrepareFreshTitleCardSst",
                    "loc_62B6: original immutable title installation selection", () -> freshTitleCardSst.prepare(selectedSst)));
            byName.put("RequestTitleCard", new InitStep("RequestTitleCard",
                    "loc_62B6: original caller-owned presentation selection", selectedTitleRequest));
            java.util.function.Function<String, InitStep> step = name -> java.util.Objects.requireNonNull(byName.get(name), name);
            var sections = new java.util.ArrayList<com.openggf.game.internal.NativeLevelLoadPlan.Section>();
            boolean[] waitsForTitle = {true};
            sections.add(new com.openggf.game.internal.NativeLevelLoadPlan.Section(
                    com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Phase.DISPLAY_CLEAR,
                    selected::displayInputs, () -> true,
                    List.of(step.apply("ClearFreshPhysicalDisplayRam")), List.of()));
            sections.add(com.openggf.game.internal.NativeLevelLoadPlan.Section.steps(List.of(
                    new InitStep("ClearNativeLevelFrameCounter", "loc_6000: clear Level_frame_counter after display unmask", () -> {
                        manager.setFrameCounter(0); GameServices.sprites().setFrameCounter(0);
                    }),
                    step.apply("ClearFreshLevelRng"), step.apply("ResetFreshLevelDmaQueue"),
                    step.apply("PrepareFreshTitleCardSst"), step.apply("InitGameModule"),
                    step.apply("SubmitFreshLevelTitlePlcs"), step.apply("InitAudio"),
                    ioStep("LoadNativeLevelPrefix", "Level prefix retains sources; terrain remains behind loc_7870", () -> {
                        var level = ((Sonic3k) manager.getGame()).loadFreshLevelPrefix(ctx.getLevelIndex(), selected);
                        ctx.setLevel(level);
                        com.openggf.level.NativeLevelLoadAccess.installPrefix(manager, level);
                        // loc_60DE clears the whole status byte with Object_RAM
                        // (sonic3k.asm:7649-7651), including source facing.
                        for (var sprite : GameServices.sprites().getAllSprites()) {
                            if (sprite instanceof AbstractPlayableSprite playable) {
                                PlayableSpriteInternalAccess.clearScriptedNativeStatus(playable);
                            }
                        }
                    }),
                    step.apply("InitAnimatedContent"),
                    ioStep("InstallTitleOnlyObjectSystem", "loc_62B6 precedes Load_Sprites", () -> {
                        freshTitleCardSst.beginPrefixOnly();
                        manager.initObjectManager();
                        manager.getObjectManager().reset(GameServices.camera().getX());
                    }), new InitStep("PrepareNativeTitleArtAdmission", "Prepare the selected object-art lease before Obj_TitleCard binds it", () ->
                            com.openggf.level.NativeLevelLoadAccess.initializeObjectArt(manager)),
                    step.apply("InitWater"), step.apply("RequestTitleCard"),
                    new InitStep("SelectNativeTitleLoop", "loc_62B6: retain actual title request or caller-owned bonus card", () -> {
                        waitsForTitle[0] = manager.getTransitions().isTitleCardRequested()
                                || callerOwnedTitle;
                    }))));
            sections.add(com.openggf.game.internal.NativeLevelLoadPlan.Section.waitFor(() ->
                    !waitsForTitle[0] || title().nativeFreshTitleWaitComplete()));
            var cameraAndTerrain = new java.util.ArrayList<InitStep>();
            cameraAndTerrain.add(new InitStep("ClearNativePlayerBodyBeforeStart", "loc_60DE Object_RAM clear precedes Get_PlayerStart", () ->
                    com.openggf.level.NativeLevelLoadAccess.preparePlayerStart(manager)));
            cameraAndTerrain.add(step.apply("SpawnPlayer"));
            cameraAndTerrain.add(step.apply("InitCamera"));
            cameraAndTerrain.add(new InitStep("PrepareNativeInitialScroll", "loc_6310: Get_LevelSizeStart then DeformBgLayer", () -> {
                prepareInitialLevelScroll(); nativeLoadScrollPrepared = true;
            }));
            if (byName.containsKey("RetainFreshWaterNemesisSchedule")) cameraAndTerrain.add(step.apply("RetainFreshWaterNemesisSchedule"));
            cameraAndTerrain.add(ioStep("QueueNativeLevelTerrain", "LoadLevelLoadBlock before loc_7870", () -> {
                if (waitsForTitle[0]) title().beginNativeFreshTerrainAfterQueueTail();
                else manager.getGame().queueFreshLevelRuntimeArt(ctx.getLevelIndex());
            }));
            sections.add(com.openggf.game.internal.NativeLevelLoadPlan.Section.steps(cameraAndTerrain));
            // loc_7870 (sonic3k.asm:9772-9780) always waits once before
            // testing the module queue, including when loc_62FE skipped the title.
            boolean[] terrainWaitServiced = {!titleless};
            sections.add(com.openggf.game.internal.NativeLevelLoadPlan.Section.waitFor(() ->
                    terrainWaitServiced[0] && !S3kRuntimeArtCoordinator.current().freshLevelArtWaitsForModuleQueue()));
            sections.add(new com.openggf.game.internal.NativeLevelLoadPlan.Section(
                    com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Phase.LEVEL_DATA_DECODE,
                    selected::dataInputs, () -> true,
                    List.of(ioStep("MaterializeNativeTerrain", "loc_6310: LoadLevelLoadBlock2", () -> {
                        if (waitsForTitle[0]) title().finishNativeFreshTerrainWait();
                        ((Sonic3kLevel) ctx.getLevel()).materializeTerrain();
                        com.openggf.level.NativeLevelLoadAccess.terrainMaterialized(manager);
                    })), List.of()));
            sections.add(new com.openggf.game.internal.NativeLevelLoadPlan.Section(
                    com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Phase.LEVEL_SETUP,
                    selected::setupInputs, () -> true,
                    List.of(new InitStep("ApplyDecodedVerticalWrap", "ScreenInit sets the wrap masks after layout decode", () ->
                                    com.openggf.level.NativeLevelLoadAccess.applyDecodedVerticalWrap(manager)),
                            step.apply("InitZoneFeatures"), step.apply("InitLevelEvents"), step.apply("InitBackgroundRenderer")),
                    List.of(new InitStep("InstallPostTitleFixedObjects", "loc_638E..63A4: fixed water/pollen before SpawnLevelMainSprites", () ->
                            com.openggf.level.objects.ObjectManagerInternalAccess.installDeferredFixedLevelObjects(manager.getObjectManager())))));
            var assembly = new java.util.ArrayList<InitStep>();
            assembly.add(step.apply("InitGameplayState"));
            assembly.add(new InitStep("PrepareNativePlayableArt", "SpawnLevelMainSprites owns player DPLC initialization", () ->
                    com.openggf.level.NativeLevelLoadAccess.initializePlayableArt(manager)));
            for (String name : List.of("InitPlayerAndCheckpoint", "PublishNativeCpuSavedEntryFlag",
                    "RestoreCheckpoint", "ResetPlayerState", "SpawnSidekick", "InitZonePlayerState", "InitRings", "RequestInitialProcessSprites"))
                assembly.add(step.apply(name));
            assembly.add(new InitStep("PublishNativePlayerAssembly", "SpawnLevelMainSprites precedes Load_Sprites", () ->
                    com.openggf.level.NativeLevelLoadAccess.playerAssemblyReady(manager)));
            assembly.add(new InitStep("PrepareNativeInitialPlacement", "loc_6468: SpawnLevelMainSprites, Load_Sprites and Load_Rings before Process_Sprites", () -> {
                // SSZ1_ScreenInit and SSZ1_BackgroundInit reserve the arrival
                // and clouds before Load_Sprites can claim the same slots
                // (sonic3k.asm:115897-115936,116431-116451,7880-7887).
                // The resumable load installs its layout here. The ordinary
                // initial pass prepares these same screen objects idempotently.
                levelEventManager.prepareInitialScreenObjects();
                com.openggf.level.NativeLevelLoadAccess.prepareInitialObjects(manager);
            }));
            sections.add(new com.openggf.game.internal.NativeLevelLoadPlan.Section(
                    com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Phase.INITIAL_PLACEMENT,
                    selected::initialObjectInputs, () -> true, assembly, List.of()));
            var presentation = new com.openggf.level.NativeLevelLoadAccess.InitialPresentation[1];
            var tail = new java.util.ArrayList<com.openggf.game.internal.NativeLevelLoadPlan.Section>();
            tail.add(new com.openggf.game.internal.NativeLevelLoadPlan.Section(
                    com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Phase.INITIAL_OBJECTS,
                    selected::initialObjectInputs, () -> true,
                    List.of(new InitStep("PrepareNativeInitialClockReads", "$647E Process_Sprites: an initial clock read precedes the reader's children", () ->
                            // Placement's and the pre-read operation's services precede this real read.
                            prepareInitialClockReads(manager.getObjectManager()))),
                    List.of(new InitStep("ProcessNativeInitialSprites", "loc_6468 initial Process_Sprites, before $6484 Render_Sprites", () ->
                            presentation[0] = com.openggf.level.NativeLevelLoadAccess.completeInitialObjects(manager, ctx)))));
            tail.add(new com.openggf.game.internal.NativeLevelLoadPlan.Section(
                    com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Phase.INITIAL_PRESENTATION,
                    selected::initialObjectInputs, () -> true,
                    List.of(new InitStep("PrepareNativeInitialSpriteTable", "$6484: CPU Render_Sprites before initial Animate_Tiles", () ->
                            presentation[0].prepare())),
                    List.of(new InitStep("AnimateNativeInitialTiles", "$648A: initial Animate_Tiles after Render_Sprites", () ->
                            presentation[0].complete()), step.apply("FinishFreshTitleCardSstInstallation"))));
            // Evaluated after placement commits, when the initial objects exist.
            return new com.openggf.game.internal.NativeLevelLoadPlan(sections,
                    initialClockReadOperation(manager::getObjectManager, selected::initialObjectInputs), tail,
                    titleless ? () -> terrainWaitServiced[0] = true : null);
        } catch (java.io.IOException failure) { throw new java.io.UncheckedIOException(failure); }
    }

    /**
     * The initial Process_Sprites pass (loc_647E) splits before the first
     * callback that reads V_int_run_count or the RNG, when one is live. The
     * returned operation does no work: services admitted in it are the ones
     * the ROM takes before that read. Obj_GumballMachine is the reviewed
     * reader (move.l V_int_run_count,RNG_seed at $60C7A, sonic3k.asm:127458-127466).
     * The supplier yields the operation at most once, then null.
     */
    static java.util.function.Supplier<com.openggf.game.internal.NativeLevelLoadPlan.Section> initialClockReadOperation(
            java.util.function.Supplier<com.openggf.level.objects.ObjectManager> objects,
            java.util.function.Supplier<com.openggf.game.internal.NativeLevelLoadInputs> inputs) {
        boolean[] offered = {false};
        return () -> {
            if (offered[0]) return null;
            offered[0] = true;
            if (objects.get().activeObjectsOfType(com.openggf.game.internal.NativeInitialClockRead.class).isEmpty()) return null;
            return new com.openggf.game.internal.NativeLevelLoadPlan.Section(
                    com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Phase.INITIAL_OBJECTS,
                    inputs, () -> true, List.of(), List.of());
        };
    }

    /** Performs each live initial reader's clock or RNG read, in slot order. */
    static void prepareInitialClockReads(com.openggf.level.objects.ObjectManager objects) {
        for (var reader : objects.activeObjectsOfType(com.openggf.game.internal.NativeInitialClockRead.class))
            reader.prepareInitialClockRead();
    }

    private com.openggf.game.sonic3k.titlecard.Sonic3kTitleCardManager title() {
        return (com.openggf.game.sonic3k.titlecard.Sonic3kTitleCardManager) GameServices.module().getTitleCardProvider();
    }

    @Override
    public void serviceLoadZeroRoutineVInt() {
        // VInt_0's loading interrupt does not service Nemesis, Kos queues, DMA,
        // title sprites or gameplay. The production clock owner alone advances.
        var objects = GameServices.level().getObjectManager();
        if (objects != null) objects.advanceVblaCounter();
        else com.openggf.game.session.EngineTiming.vIntRunCounter(
                com.openggf.game.session.EngineServices.current()).serviceRepresentedVBlank();
    }

    @Override
    public boolean publishesSpriteTable(com.openggf.game.resources.PlcLifecyclePhase phase) {
        // Shipped single-player VInt8/C/10 and Do_ControllerPal upload Sprite_table.
        // VInt0's single-player lag branch deliberately leaves VDP SAT untouched.
        // Special-stage tables and competition page flipping have separate scene owners;
        // the sanctuary results backdrop publishes its own table.
        return phase != null && switch (phase) {
            case ORDINARY_LEVEL, CREDITS_DEMO, LEVEL_TITLE_CARD, NORMAL_PAUSE,
                    PALETTE_FADE, CREDITS_DEMO_FADE -> true;
            default -> false;
        };
    }

    @Override
    public boolean updatesHudCounters(com.openggf.game.resources.PlcLifecyclePhase phase) {
        // VInt8/10 -> Do_Updates -> UpdateHUD. VIntC and fade handlers upload
        // the SAT but do not rewrite the numeric HUD tiles.
        return phase == com.openggf.game.resources.PlcLifecyclePhase.ORDINARY_LEVEL
                || phase == com.openggf.game.resources.PlcLifecyclePhase.CREDITS_DEMO
                || phase == com.openggf.game.resources.PlcLifecyclePhase.NORMAL_PAUSE;
    }

    @Override
    public boolean advancesHudTimer(com.openggf.game.resources.PlcLifecyclePhase phase) {
        return updatesHudCounters(phase)
                && phase != com.openggf.game.resources.PlcLifecyclePhase.NORMAL_PAUSE;
    }

    @Override
    public void serviceQueuedPatternDma(com.openggf.game.resources.PlcLifecyclePhase phase,
                                         boolean explicitDmaService,
                                         com.openggf.game.RuntimeArtCoordinator runtimeArtCoordinator,
                                         com.openggf.level.LevelManager levelManager) {
        // ROM: ordinary/credits LevelLoop arms VInt8 (7886 -> 701 -> 764),
        // title card loc_62CC arms C (7738 -> 797 -> 836), normal pause arms
        // 10 -> 8 (1551 -> 697). Fade12 and special1C reach DMA indirectly via
        // Do_ControllerPal (4908 -> 849 / 904 -> 929 -> 940). The tempting
        // inference that fade12 omits DMA is wrong: its callee owns the drain.
        // VInt0 lag (519 -> 567..647) omits it. VInt14's Sega loading loop is
        // not a level/title-card phase. Unsupported loops remain closed.
        boolean nativeHandler = phase != null && switch (phase) {
            case ORDINARY_LEVEL, CREDITS_DEMO, LEVEL_TITLE_CARD, NORMAL_PAUSE,
                    PALETTE_FADE, CREDITS_DEMO_FADE, SPECIAL_STAGE, SPECIAL_STAGE_PAUSE -> true;
            default -> false;
        };
        if (!explicitDmaService && !nativeHandler) return;
        // The caller's existing token guard guarantees exactly-once dispatch.
        recordVIntDma(phase, runtimeArtCoordinator, levelManager);
        if (levelManager != null
                && levelManager.getAnimatedPatternManager() instanceof Sonic3kLevelAnimationManager animator) {
            animator.publishAniPlcAtVBlank();
        }
        S3kRuntimeArtCoordinator.from(runtimeArtCoordinator).publishPatternModuleDma();
        // VInt8/10: Process_DMA_Queue -> SpecialVInt_Function -> VInt_DrawLevel
        // (sonic3k.asm, skdisasm 044fa46). VIntC and Do_ControllerPal DMA do not
        // call DrawLevel; a DMA-only declaration is not that additional authority.
        boolean drawsLevel = phase != null && switch (phase) {
            case ORDINARY_LEVEL, CREDITS_DEMO, NORMAL_PAUSE -> true;
            default -> false;
        };
        var objects = levelManager != null ? levelManager.getObjectManager() : null;
        var services = objects != null ? objects.getObjectServices() : null;
        var parallax = services != null ? services.parallaxManager() : null;
        if (drawsLevel && parallax != null
                && parallax.getHandler(levelManager.getCurrentZone())
                instanceof com.openggf.game.sonic3k.scroll.SwScrlSlots slots) {
            slots.publishBackgroundPlaneRows(levelManager);
        }
    }

    /** Resolve immutable ROM evidence once. This neither services a V-int nor touches its queue. */
    private static void bindDiagnosticRom(com.openggf.game.sonic3k.timing.S3kVIntDmaLedger ledger,
                                          com.openggf.level.objects.ObjectServices services) {
        if (!ledger.romBound() && services != null) {
            try {
                var reader = services.romReader();
                // An accepted image shorter than the pinned VInt_8 code prices nothing (ROM_UNSUPPORTED).
                ledger.bindRom(reader.size() < 0x6170 ? java.util.Optional.empty()
                        : com.openggf.game.sonic3k.timing.S3kVIntDma.VInt8Transfers.tryDecode(reader.slice(0, 0x6170)));
                // Byte-exact prefix through SpecialVInt_Array routine-0 rts ($4E80E), including all operands.
                ledger.bindVIntRom(reader.size() >= 0x4E810
                        && com.openggf.game.sonic3k.timing.S3kVIntInstructionCycles.romMatches(reader.slice(0, 0x4E810)));
            } catch (java.io.IOException failure) {
                throw new java.io.UncheckedIOException(failure);
            }
        }
    }

    /**
     * Records this V-int's Process_DMA_Queue work before the queues publish: object entries already submitted, then
     * Animate_Tiles uploads, then KosM completions (LevelLoop order). Diagnostic only; it decides nothing.
     */
    private static void recordVIntDma(com.openggf.game.resources.PlcLifecyclePhase phase,
                                      com.openggf.game.RuntimeArtCoordinator runtimeArtCoordinator,
                                      com.openggf.level.LevelManager levelManager) {
        var art = S3kRuntimeArtCoordinator.from(runtimeArtCoordinator);
        var ledger = art.vintDmaLedger();
        var services = levelManager != null && levelManager.getObjectManager() != null
                ? levelManager.getObjectManager().getObjectServices() : null;
        bindDiagnosticRom(ledger, services);
        var animateTiles = new java.util.ArrayList<com.openggf.game.sonic3k.timing.S3kVIntDmaLedger.QueuedEntry>();
        if (levelManager != null && levelManager.getAnimatedPatternManager() instanceof Sonic3kLevelAnimationManager animator) {
            for (int[] upload : animator.pendingAniPlcTransfers()) {
                animateTiles.add(new com.openggf.game.sonic3k.timing.S3kVIntDmaLedger.QueuedEntry(
                        com.openggf.game.sonic3k.timing.S3kVIntDmaLedger.Producer.ANIMATE_TILES,
                        upload[1] / 2, upload[0] * 32));
            }
        }
        // VInt_8: tst.b (Hyper_Sonic_flash_timer).w selects CPU CRAM writes instead of the palette DMA.
        boolean hyperFlash = services != null
                && services.playerQuery().mainPlayerOrNull() instanceof com.openggf.sprites.playable.AbstractPlayableSprite player
                && player.getSuperStateController() instanceof Sonic3kSuperStateController controller
                && controller.hyperFlashStateLive();
        // The console region is the configured REGION, the same owner FrameRateResolver and the ending credits read.
        String configuredRegion = services != null && services.configuration() != null
                ? services.configuration().getString(com.openggf.configuration.SonicConfiguration.REGION) : null;
        var region = "PAL".equalsIgnoreCase(configuredRegion)
                ? com.openggf.game.sonic3k.timing.S3kVIntDmaLedger.VideoRegion.PAL
                : "NTSC".equalsIgnoreCase(configuredRegion)
                        ? com.openggf.game.sonic3k.timing.S3kVIntDmaLedger.VideoRegion.NTSC
                        : com.openggf.game.sonic3k.timing.S3kVIntDmaLedger.VideoRegion.UNKNOWN;
        // Engine-owned inputs of the V-int instruction figure: the physical Kos queue and the level's Water_flag.
        Boolean levelHasWater = services != null && services.waterSystem() != null && levelManager != null
                ? services.waterSystem().hasWater(levelManager.getCurrentZone(), levelManager.getCurrentAct()) : null;
        var instructionInputs = new com.openggf.game.sonic3k.timing.S3kVIntDmaLedger.InstructionInputs(
                !art.directQueue().decompressionsPending(), levelHasWater);
        ledger.serviceVInt(phase, region, hyperFlash, animateTiles, art.pendingKosModuleDmaEntries(),
                instructionInputs);
    }

    @Override
    public void completeInitialPresentationPlcs() {
        var level = GameServices.levelOrNull();
        var world = level == null ? null : level.getWorldSession();
        if (world != null && com.openggf.game.session.WorldPlcLifecycleAccess.owned(world)
                instanceof Sonic3kLevelTitlePlcService plc) {
            plc.completeInitialPresentation();
        }
    }

    private void initAngelIslandMusic(LevelLoadContext ctx) throws java.io.IOException {
        var level = GameServices.level();
        // loc_61FC (sonic3k.asm:7705-7733) compares the whole byte once.
        // loc_978E sets bit 7 for the special-stage return until loc_64DC
        // (sonic3k.asm:12153-12157,7913). Standalone S3 omits the comparison.
        boolean resultsReturn = level.getTransitions().isResultsReturnCardOwnedByCaller();
        boolean beforeMiniboss = ctx.getCheckpointIndex() == 3 && !resultsReturn && !level.hasBigRingReturn()
                && !Sonic3kCartridgePolicy.isStandaloneS3(level.getWorldSession().getDataSource().rom().orElseThrow());
        int music = GameServices.module().getZoneRegistry().getMusicId(Sonic3kZoneIds.ZONE_AIZ, beforeMiniboss ? 0 : 1);
        levelEventManager.selectCurrentMusic(music);
        // A caller-owned return title publishes this selection at its own gate.
        if (!level.isSuppressNextMusicChange()) {
            level.configureAudio();
            if (!resultsReturn) level.publishPreparedLevelMusic(music);
        }
    }

    @Override
    public List<InitStep> levelLoadSteps(LevelLoadContext ctx) {
        List<InitStep> steps = buildCoreSteps(ctx);
        if (ctx.getLevelIndex() == com.openggf.level.LevelData.S3K_ANGEL_ISLAND_1.levelIndex()
                && Sonic3kBootstrapResolver.stageKnucklesIntro(Sonic3kZoneIds.ZONE_AIZ, 0)) {
            // Select the opening cue once, before the zone playlist can start.
            steps.replaceAll(step -> step.name().equals("InitAudio")
                    ? ioStep("InitAudio", "Knuckles opening theme", () -> {
                        var level = GameServices.level();
                        level.configureAudio();
                        level.publishPreparedLevelMusic(com.openggf.game.sonic3k.audio.Sonic3kMusic.KNUCKLES.id);
                    }) : step);
        } else if (ctx.getLevelIndex() == com.openggf.level.LevelData.S3K_ANGEL_ISLAND_2.levelIndex()) {
            steps.replaceAll(step -> step.name().equals("InitAudio")
                    ? ioStep("InitAudio", "loc_61FC: select Angel Island music", () -> initAngelIslandMusic(ctx))
                    : step);
        }
        if (ctx.permitsInitialProcessSpritesRequest()) {
            // Level/loc_6068 and loc_60DA fill Nem_decomp_queue before
            // loc_62B6 installs Obj_TitleCard, with no intervening VBlank.
            // Decode, preview, restoration and seamless loads do not run Level.
            steps.add(1, ioStep("SubmitFreshLevelTitlePlcs",
                    "Level/loc_6068, loc_60DA: submit before the loc_62CC wait",
                    () -> {
                        var world = com.openggf.game.LevelLoadRuntimeAccess.requireWorld(ctx);
                        var config = GameServices.configuration();
                        String character = com.openggf.game.session.ActiveGameplayTeamResolver
                                .resolveMainCharacterCode(world, config);
                        var plcs = com.openggf.game.session.WorldPlcLifecycleAccess.require(world, Sonic3kLevelTitlePlcService.class);
                        var playerArt = S3kPlayerArt.forCode(character, config);
                        if (GameServices.module().getZoneRegistry().modZoneRuntimeContribution(ctx.getLevelIndex()) != null)
                            plcs.beginFreshZoneTitle(playerArt);
                        else plcs.beginFreshZoneTitle(world.getCurrentZone(), world.getCurrentAct(), playerArt);
                    }));
        }
        steps.addFirst(new InitStep("PrepareFreshTitleCardSst",
                "Level/loc_62B6: fixed title owner precedes layout placement",
                () -> freshTitleCardSst.prepare(ctx)));
        if (ctx.permitsInitialProcessSpritesRequest()) {
            // Same fresh-Level gate: $610E clears $F700-$F7FF (the three DPLC previous-frame bytes) and $61C6 empties
            // DMA_queue, both before loc_62B6. Restoration, decode, preview and seamless continuation never run Level.
            steps.addFirst(new InitStep("ResetFreshLevelDmaQueue",
                    "Level/loc_60DE $610E clearRAM Tails_CPU_interact,$100; loc_61BE $61C6 DMA_queue reset",
                    () -> {
                        if (GameServices.runtimeArtCoordinator() instanceof S3kRuntimeArtCoordinator art) {
                            art.vintDmaLedger().resetAtFreshLevel();
                        }
                    }));
            // Level/loc_60DE clears Lag_frame_count ($F62A), $58 bytes:
            // RNG_seed at $F636 lies inside it, before any new sprite dispatch.
            // This includes ending/stage-return loads, but not preview, pure
            // decode/restoration or seamless in-place continuation.
            steps.addFirst(new InitStep("ClearFreshLevelRng",
                    "Level/loc_60DE: clearRAM Lag_frame_count,$58 includes RNG_seed",
                    () -> GameServices.rng().setSeed(0)));
            // addFirst AFTER RNG insertion: native loc_60DE input/Object_RAM clears precede Lag_frame_count.
            steps.addFirst(new InitStep("ClearFreshPhysicalDisplayRam",
                    "Level/loc_60DE: clearRAM Sprite_table_input,$400 and Object_RAM range",
                    new FreshPhysicalClear(this, ctx)));
        }
        if (ctx.isIncludePostLoadAssembly()) {
            steps.add(new InitStep("PublishNativeCpuSavedEntryFlag",
                    "Tails_Init/loc13A10: native fresh or saved entry eligibility",
                    () -> {
                        var level = GameServices.level();
                        var saved = level.getBigRingReturn();
                        boolean selectedSaved2 = saved != null
                                && level.getTransitions().isLastStarPostHitSet()
                                && saved.originZone() == level.getCurrentZone()
                                && saved.originAct() == level.getCurrentAct();
                        // Fresh/LevelSelect clears Last_star_post_hit (asm10039);
                        // real checkpoint/Saved2 return publishes its nonzero
                        // bank before Tails_Init copies it (asm26155). The
                        // existing captured flag must outlive bank consumption
                        // because the engine defers CPU routine zero until
                        // the following ordinary player pass.
                        if (ctx.hasCheckpoint() || selectedSaved2) level.setLastStarPostHit();
                        else level.clearLastStarPostHit();
                    }));
            steps.add(restoreCheckpointStep(ctx));
            steps.add(spawnPlayerStep(ctx));
            steps.add(resetPlayerStateStep(ctx));
            steps.add(initCameraStep(ctx));
            steps.add(new InitStep("PlaceScreenInit",
                    "Level/loc_6310: an in-run Level entry runs LevelSetup after the loc_7870 wait",
                    () -> {
                        if (GameServices.module().getLevelEventProvider() instanceof Sonic3kLevelEventManager events)
                            events.deferScreenInitToLevelSetup(ctx.isQueueFreshLevelRuntimeArt()
                                    || GameServices.level().isBonusStageReturn()
                                    || waitsForStockTitle(ctx));
                    }));
            InitStep events = initLevelEventsStep();
            steps.add(new InitStep(events.name(),
                    "LevelSetup: initialize events/background before Load_Sprites", () -> {
                        events.execute();
                        if (ctx.permitsInitialProcessSpritesRequest()) {
                            levelEventManager.initializeFreshHczBackground();
                        }
                    }));
            // BEGIN HCZ1_DIRECT_FF_FRESH: Level $6310 water producer after camera/ScreenInit.
            if (ctx.permitsInitialProcessSpritesRequest()) {
                steps.add(new InitStep("RetainFreshWaterNemesisSchedule",
                        "Level $6182/$6310: retain the actual stock HCZ1 direct-$FF water decision",
                        () -> {
                            var world = com.openggf.game.LevelLoadRuntimeAccess.requireWorld(ctx);
                            var manager = GameServices.level();
                            if (manager.getWorldSession() != world || manager.getCurrentLevel() != ctx.getLevel())
                                throw new IllegalStateException("Fresh water producer requires its actual loaded world");
                            if (ctx.getLevel() instanceof Sonic3kLevel level)
                                com.openggf.game.session.WorldPlcLifecycleAccess.require(
                                        world, Sonic3kLevelTitlePlcService.class)
                                        .recordFreshWaterSchedule(manager, level, GameServices.camera().getX());
                        }));
            }
            // END HCZ1_DIRECT_FF_FRESH
            steps.add(spawnSidekickStep());
            steps.add(initZonePlayerStateStep(ctx));
            steps.add(requestInitialProcessSpritesStep(ctx));
            if (!isPreviewCapture(ctx)) {
                steps.add(requestTitleCardStep(ctx));
            }
        }
        steps.add(new InitStep("FinishFreshTitleCardSstInstallation",
                "End the load-only fixed-slot installation scope",
                freshTitleCardSst::finishInstallation));
        return List.copyOf(steps);
    }

    /**
     * loc_62CC (sonic3k.asm:7769-7780) drains the title's four archives before LevelSetup
     * runs. FBZ2_ScreenInit (sonic3k.asm:109351-109371) then queues two more, which cannot
     * share the four-entry FIFO with them. Every stock Level entry that shows the card waits,
     * death restarts included. Fast hosted retries have no card and keep their timing.
     */
    private static boolean waitsForStockTitle(LevelLoadContext ctx) {
        var level = GameServices.level();
        return level.runPolicy().deathRestart() == GameplayRunPolicy.DeathRestart.STOCK
                && com.openggf.level.NativeLevelLoadAccess.retainsTitlePresentation(level, ctx);
    }

    /** True only while {@link #loadResultsBackdrop} runs its synchronous reload. */
    private static boolean resultsBackdropLoad;

    /**
     * Runs the engine's $1701 reload behind a Super Emerald results screen.
     * SpecialStage_Results' loc_2E16C (sonic3k.asm:63214-63225) rebuilds the
     * sanctuary through Load_Sprites and the level setup, without
     * SpawnLevelMainSprites, so it restores no powerup.
     */
    public static void loadResultsBackdrop(Runnable load) {
        boolean previous = resultsBackdropLoad;
        resultsBackdropLoad = true;
        try {
            load.run();
        } finally {
            resultsBackdropLoad = previous;
        }
    }

    /**
     * The Saved2 arm of SpawnLevelMainSprites_SpawnPowerup on a fresh $1701 load.
     * SSEntryFlash_GoSS runs Save_Level_Data2, which stores Player 1's
     * status_secondary in Saved2_status_secondary (sonic3k.asm:61792), and then
     * loc_618AC restarts into $1701 with Last_star_post_hit zero
     * (128465-128471). loc_63B4 clears Saved2 on such a load except for $1600,
     * $1700 and $1701 (7826-7849), and zone $17 reaches loc_69E0 (8303-8310).
     * There Saved_status_secondary is zero, so the Saved2 elemental bits give
     * the shield and the byte is cleared (8311-8355). A return with
     * Last_star_post_hit set restores the shield through BigRingReturnState
     * instead. The shrine refills Saved2 from Player 1 before it leaves:
     * the Super Emerald pedestal's loc_90926 (197843) and the exit pad's
     * loc_90C58 (198155).
     */
    static void restoreSaved2ShieldOnFreshSanctuaryLoad(
            com.openggf.level.LevelTransitionCoordinator transitions, AbstractPlayableSprite player) {
        var saved = transitions.getBigRingReturn();
        if (saved == null || transitions.isLastStarPostHitSet() || saved.savedShieldType() == null) {
            return;
        }
        if (player != null) {
            player.giveShield(saved.savedShieldType());
        }
        // clr.b (Saved2_status_secondary).w (sonic3k.asm:8318).
        setSaved2Shield(transitions, null);
    }

    /**
     * {@code move.b (Player_1+status_secondary).w,(Saved2_status_secondary).w}
     * outside Save_Level_Data2: the shrine's loc_90926 (sonic3k.asm:197843) and
     * loc_90C58 (198155). The engine keeps only the elemental shield the byte
     * carries, the bits loc_69E0 reads (8311-8322).
     */
    public static void saveSaved2StatusSecondary(
            com.openggf.level.LevelTransitionCoordinator transitions,
            com.openggf.game.PlayableEntity mainPlayer) {
        com.openggf.game.ShieldType shield = mainPlayer instanceof AbstractPlayableSprite player
                && player.hasShield() ? player.getShieldType() : null;
        setSaved2Shield(transitions, shield == com.openggf.game.ShieldType.BASIC ? null : shield);
    }

    static void setSaved2Shield(com.openggf.level.LevelTransitionCoordinator transitions,
                                com.openggf.game.ShieldType shield) {
        var saved = transitions.getBigRingReturn();
        if (saved != null) {
            transitions.saveBigRingReturn(saved.withSavedShieldType(shield),
                    transitions.getBigRingReturnRespawnState());
        }
    }

    // BEGIN HCZ1_DIRECT_FF_SELECTED_CANCEL: existing load-failure lifecycle revokes pending/committed authority.
    @Override
    public void cancelPendingLevelLoadWork() {
        freshTitleCardSst.finishInstallation();
        nativeLoadScrollPrepared = false;
        var manager = GameServices.levelOrNull();
        var world = manager != null ? manager.getWorldSession() : null;
        if (world != null && com.openggf.game.session.WorldPlcLifecycleAccess.owned(world)
                instanceof Sonic3kLevelTitlePlcService plc)
            plc.beginWaterScheduleSelection(true);
    }
    // END HCZ1_DIRECT_FF_SELECTED_CANCEL

    /**
     * ROM: SpawnLevelMainSprites zone-specific player state (sonic3k.asm:8164).
     * Runs after sidekick spawn so both main player and sidekicks exist.
     * Sets falling animation, airborne flag, and jumping for zone intros
     * (HCZ1, MGZ1, and LRZ1 non-Knuckles; SSZ has no corresponding branch).
     */
    protected InitStep initZonePlayerStateStep(LevelLoadContext ctx) {
        return new InitStep("InitZonePlayerState",
            "S3K: SpawnLevelMainSprites — zone-specific player animation/air state",
            () -> {
                // SpawnLevelMainSprites chooses intro scripts from the native
                // Current_zone_and_act word (sonic3k.asm:8175-8325). An authored
                // host's logical zone index does not identify a ROM script.
                if (!Sonic3kLevel.currentLevelHasStockRomZoneIdentity()) return;
                // Level loc_6460 clears Update_HUD_timer and Level_started_flag
                // before initial Process_Sprites for the $1701 hub. Existing
                // level/camera snapshots already own both captured values.
                if (Sonic3kLevelResourceProfile.isHpzSanctuary(
                        GameServices.level().getCurrentZone(), GameServices.level().getCurrentAct())) {
                    GameServices.level().getLevelGamestate().pauseTimer();
                    GameServices.camera().setLevelStarted(false);
                }
                var level = GameServices.level();
                boolean savedEntry = ctx.hasCheckpoint() || level.hasBigRingReturn() || level.isBonusStageReturn();
                int zone = level.getCurrentZone();
                int act = level.getCurrentAct();
                if (Sonic3kLevelResourceProfile.isHpzSanctuary(zone, act)
                        && !resultsBackdropLoad && !isSanctuaryResultsBackdrop(ctx, zone, act)) {
                    restoreSaved2ShieldOnFreshSanctuaryLoad(level.getTransitions(),
                            GameServices.sprites().getMainPlayable());
                }
                if (ctx.permitsInitialProcessSpritesRequest()
                        && !isSanctuaryResultsBackdrop(ctx, zone, act)
                        && !com.openggf.game.LevelLoadRuntimeAccess.hasSceneSpawnYOverride(ctx)
                        && levelEventManager.getPlayerCharacter() == PlayerCharacter.TAILS_ALONE
                        && zone != Sonic3kZoneIds.ZONE_SLOT_MACHINE) {
                    // loc_6B42 (sonic3k.asm:8415-8422) adds four after Get_LevelSizeStart.
                    // SpawnPlayers runs before the saved/bonus intro gates (sonic3k.asm:8143-8150).
                    // ICZ1's alternate start (loc_1BEC6, y_pos=$1E0) gets the same four.
                    var tails = GameServices.sprites().getMainPlayable();
                    if (tails != null) {
                        short startY = tails.getCentreY();
                        NativePositionOps.writeYPosPreserveSubpixel(tails, startY + 4);
                        LevelLoadRuntimeAccess.recordPrimaryPlayerAssemblyY(ctx, startY, tails.getCentreY());
                    }
                }
                levelEventManager.applyZonePlayerStateForLoad(savedEntry,
                        ctx.permitsInitialProcessSpritesRequest());
                if (savedEntry || !ctx.permitsInitialProcessSpritesRequest()
                        || !Sonic3kBootstrapResolver.useKnucklesPalmStart(zone, act)) return;
                // The view can widen on resume without reloading the opening shelf.
                var objects = level.getObjectManager();
                objects.objectQuery().activeObjectsOfType(RhinobotBadnikInstance.class)
                        .forEach(RhinobotBadnikInstance::waitForNativeView);
                if (!LevelEntryInitialization.isNewGame(level)) return;
                AizKnucklesIntroInstance.start(objects, GameServices.sprites().getMainPlayable());
                if (level.getAnimatedPatternManager() instanceof Sonic3kLevelAnimationManager animator) {
                    animator.includeOpeningActorsInFade();
                }
            });
    }

    private InitStep initCameraStep(LevelLoadContext ctx) {
        return new InitStep("InitCamera",
                "S3K Get_LevelSizeStart / HPZ special-stage hub camera",
                () -> {
                    GameServices.level().initCameraForLevel();
                    // Level loc_6404 sets Level_started_flag=1 for each fresh
                    // load, before scene initialization/loc_6460 can suppress
                    // it. In particular, a Saved2 origin return must not retain
                    // the sanctuary's zero. Later AIZ/ending scene owners and
                    // InitZonePlayerState retain their native clear authority.
                    GameServices.camera().setLevelStarted(true);
                    int zone = GameServices.level().getCurrentZone();
                    int act = GameServices.level().getCurrentAct();
                    Sonic3kLevelResourceProfile profile =
                            Sonic3kLevelResourceProfile.resolve(zone, act);
                    // Both synchronous and resumable Level assembly pass here.
                    // loc_6310 (sonic3k.asm:7791-7795) runs MoveCameraX/Y immediately
                    // after Get_LevelSizeStart, before any zone initialization.
                    // Results loc_2E16C goes straight to LevelSetup instead.
                    if (!isSanctuaryResultsBackdrop(ctx, zone, act)) {
                        if (ctx.permitsInitialProcessSpritesRequest()
                                && Sonic3kLevel.currentLevelHasStockRomZoneIdentity()
                                && GameServices.camera().getFocusedSprite() != null) {
                            var camera = GameServices.camera();
                            com.openggf.camera.NativeCameraInitialization.moveBeforeLevelSetup(camera);
                            // LevelSetup publishes the resulting words before either
                            // screen-init consumer (sonic3k.asm:102254-102255).
                            camera.copyLivePositionToScreenEventWords();
                        }
                        return;
                    }
                    // Fresh loc_1BF9C (sonic3k.asm:38305-38312) owns the start.
                    // Only results loc_2E16C (sonic3k.asm:63214-63225) selects
                    // the stage backdrop's $240; a fresh shrine is not results.
                    var reentryStage = GameServices.level().sanctuaryReentryStage();
                    if (reentryStage.isEmpty()) return;
                    Sonic3kLevelResourceProfile.CustomLevelResources resources =
                            profile.requireCustomResources();
                    var camera = GameServices.camera();
                    int cameraX = hpzReturnCameraX(reentryStage.getAsInt());
                    camera.setX((short) cameraX);
                    camera.setY((short) resources.cameraY());
                    camera.setXCopy((short) cameraX);
                    camera.setYCopy((short) resources.cameraY());
                });
    }

    private static boolean isSanctuaryResultsBackdrop(LevelLoadContext ctx, int zone, int act) {
        // loc_2E16C (sonic3k.asm:63214-63225) loads the results backdrop through
        // Load_Sprites and LevelSetup, without SpawnLevelMainSprites.
        return !ctx.hasCheckpoint()
                && Sonic3kLevelResourceProfile.isHpzSanctuary(zone, act)
                && GameServices.level().sanctuaryReentryStage().isPresent();
    }

    static int hpzReturnCameraX(int stageIndex) {
        return S3kSanctuaryRuntimeState.resultsCameraX(stageIndex);
    }

    @Override
    public void prepareInitialLevelScroll() {
        if (nativeLoadScrollPrepared) {
            nativeLoadScrollPrepared = false;
            return;
        }
        var level = GameServices.level();
        // An authored host's logical index is not a native ROM script identity.
        // Only Level: fresh stock assembly admitted the owning setup token;
        // special/results/preview/restoration loops carry no such admission.
        if (!(level.getCurrentLevel() instanceof Sonic3kLevel loaded)
                || !loaded.hasStockRomZoneIdentity()) return;
        // Level loc_6310 (sonic3k.asm:7791-7795) calls DeformBgLayer before LevelSetup and
        // the initial Process_Sprites/Render_Sprites pair. Reproduce the real
        // parallax dispatch once so its first published scroll is initialized.
        // InitCamera already owns the preceding MoveCameraX/Y on both load paths;
        // do not move again after LevelSetup or during derived reconstruction.
        level.recomputeParallaxOnlyForCurrentFrame();
    }

    @Override
    public InitialProcessSpritesLifecycle initialProcessSpritesLifecycle() {
        return InitialProcessSpritesLifecycle.LOAD_THEN_PROCESS_ONCE;
    }

    /**
     * ROM fresh-level assembly creates players and zone state before the
     * initial Load_Sprites/Process_Sprites setup sequence
     * (docs/skdisasm/sonic3k.asm:7881-7887, 7921-7938).
     */
    private InitStep requestInitialProcessSpritesStep(LevelLoadContext ctx) {
        return new InitStep("RequestInitialProcessSprites",
                "S3K: arm post-load Load_Sprites then Process_Sprites setup",
                () -> {
                    // Fresh Level loc_60DE clears ring timer/frame before the
                    // first Process_Sprites; core-only seamless loads skip this step.
                    if (GameServices.level().getAnimatedPatternManager() instanceof Sonic3kLevelAnimationManager animator)
                        animator.resetFreshLevelRingAnimation(ctx.getLoadCause());
                    else if (ctx.getLoadCause() != LevelLoadCause.SEAMLESS_HANDOFF)
                        Sonic3kLevelAnimationManager.releaseAbandonedLevelFade();
                    if (ctx.getLoadCause() == LevelLoadCause.SEAMLESS_HANDOFF
                            && GameServices.runtimeArtCoordinatorOrNull() instanceof S3kRuntimeArtCoordinator art) {
                        var objects = GameServices.level().getObjectManager();
                        if (objects != null) bindDiagnosticRom(art.vintDmaLedger(), objects.getObjectServices());
                    }
                    ctx.requestInitialProcessSpritesFromProfile(initialProcessSpritesLifecycle());
                });
    }

    /** S3K sidekick: -32px X, +4px Y (ROM: {@code player_pos - $20}, {@code player_pos + 4}). */
    @Override
    public SidekickSpawnOffset sidekickSpawnOffset() {
        return new SidekickSpawnOffset(-32, 4);
    }

    @Override
    public boolean preserveFreshGroundedStatusUntilFirstDispatch() {
        // ROM fresh-start frame 0 is already routine 2. Grounded control
        // selects Wait before Player_AnglePos detaches at the platform edge;
        // Animate_Sonic then publishes mapping $BA without an air-gravity tick
        // (sonic3k.asm:24780-24811; AniSonic05).
        return true;
    }

    @Override
    protected InitStep spawnSidekickStep() {
        return new InitStep("SpawnSidekick",
            "S3K: SpawnLevelMainSprites_SpawnPlayers — Tails at player_pos - $20, +4 Y",
            () -> {
                SidekickSpawnOffset offset = sidekickSpawnOffset();
                var level = GameServices.level();
                level.spawnSidekicks(offset.xOffset(), offset.yOffset());
                var world = level.getWorldSession();
                var sprites = GameServices.sprites();
                var leader = sprites.getMainPlayable();
                // Structural binding leaves start/continuation physics to the
                // existing load owners. The first native writer sets the bank.
                if (leader != null) PlayableSpriteInternalAccess.bindNativeSpeedOwner(leader, world);
                for (var follower : sprites.getSidekicks()) {
                    follower.setNativeSlotPresent(true);
                    PlayableSpriteInternalAccess.bindNativeSpeedOwner(follower, world);
                }
            });
    }

    /** S3K: title card request follows the normal post-load path. */
    @Override
    protected InitStep requestTitleCardStep(LevelLoadContext ctx) {
        return new InitStep("RequestTitleCard",
            "S3K: Obj_TitleCard",
            () -> {
                if (ctx.getZone() == 0x0D && ctx.getAct() == 1) {
                    // Obj_TitleCardInit deletes immediately at $D01. A caller
                    // omitting animation must not manufacture the ordinary
                    // omitted-title owner and its four KosM jobs first. Reach
                    // the existing semantic-suppression boundary instead.
                    var endingPresentation = new LevelLoadContext();
                    endingPresentation.setShowTitleCard(true);
                    GameServices.level().requestTitleCardIfNeeded(endingPresentation);
                } else GameServices.level().requestTitleCardIfNeeded(ctx);
            });
    }

    @Override
    protected InitStep levelEventTeardownStep() {
        return new InitStep("ResetS3kLevelEvents",
                "Undoes S3K LevelSetupArray dispatch and per-zone event handlers (AIZ, HCZ, etc.)",
                levelEventManager::resetState);
    }

    @Override
    protected InitStep perTestLeadStep() {
        return new InitStep("ResetAizIntroPhaseState",
                "Resets all AizPlaneIntroInstance static phase state (scroll, terrain swap, decompression)",
                AizPlaneIntroInstance::resetIntroPhaseState);
    }

    @Override
    protected List<StaticFixup> gameSpecificFixups() {
        return List.of(
                new StaticFixup("ResetAizIntroPhaseState",
                        "AIZ intro phase state persists across level loads",
                        AizPlaneIntroInstance::resetIntroPhaseState)
        );
    }
}

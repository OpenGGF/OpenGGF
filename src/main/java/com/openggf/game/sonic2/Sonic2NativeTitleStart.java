package com.openggf.game.sonic2;

import com.openggf.game.GameServices;
import com.openggf.game.InitStep;
import com.openggf.game.LevelLoadContext;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Phase;
import com.openggf.game.internal.NativeLevelLoadInputs;
import com.openggf.game.internal.NativeLevelLoadPlan;
import com.openggf.game.internal.NativeLevelLoadPlan.Section;
import com.openggf.game.sonic2.titlecard.TitleCardManager;
import com.openggf.level.LevelManager;
import com.openggf.level.NativeLevelLoadAccess;
import com.openggf.level.Palette;
import com.openggf.level.WaterSystem;
import com.openggf.sprites.managers.PlayableAnimationInternalAccess;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;
import com.openggf.sprites.playable.PlayableArchetype;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

final class Sonic2NativeTitleStart implements AutoCloseable {
    private static final int SONIC_ID = 0x01;
    private static final int TAILS_ID = 0x02;
    private static final int TITLE_OBJECT_ID = 0x34;

    private final LevelManager level;
    private final LevelLoadContext entry;
    private final Sonic2NativeLevelProgram program;
    private final TitleCardManager title;
    private final Sonic2InitialTitleObjects objects;
    private Sonic2Level prefix;
    private Runnable preparedArt;
    private int preparedPlayer;
    private boolean dispatchSidekick;
    private TitleCardManager.InitialTitleObjectPass titleObjects;
    private boolean titleObjectsDispatched;
    private boolean preTitleDisplayPending;
    private boolean underwaterPalettePublished;

    Sonic2NativeTitleStart(LevelManager level, LevelLoadContext entry,
                           Sonic2NativeLevelProgram program, TitleCardManager title) {
        this.level = level;
        this.entry = entry;
        this.program = program;
        this.title = title;
        objects = new Sonic2InitialTitleObjects(program.callbacks());
    }

    NativeLevelLoadPlan plan(List<InitStep> standardSteps, Runnable completed) throws IOException {
        var steps = new LinkedHashMap<String, InitStep>();
        for (var step : standardSteps) steps.put(step.name(), step);
        Runnable selectedTitleRequest = NativeLevelLoadAccess.selectTitleRequest(level, entry);
        boolean callerOwnsTitle = level.getTransitions().isResultsReturnCardOwnedByCaller();
        List<Section> leading = new ArrayList<>();
        leading.add(Section.steps(List.of(steps.get("InitGameModule"), steps.get("ConfigureAudio"),
                steps.get("QueueLevelEntryFadeOut"), steps.get("ScheduleLevelMusic"))));
        var display = program.display();
        if (display != null) {
            var inputs = display.selectZone(((Sonic2) level.getGame()).nativeTitleZone(entry.getLevelIndex()));
            leading.add(new Section(Phase.DISPLAY_CLEAR, () -> inputs, () -> true,
                    List.of(new InitStep("ClearLevelDisplaySprites",
                            "ClearScreen (kis2disasm/s2.asm:1563-1589) clears the display's sprite table", () -> {
                                preTitleDisplayPending = true;
                                NativeLevelLoadAccess.clearLevelDisplaySprites(level);
                            })),
                    List.of(new InitStep("PrepareLevelTitleArt",
                            "LoadTitleCard (kis2disasm/s2.asm:30667-30720) decodes the selected title art",
                            () -> title.prepareLevelDisplayArt(level.getCurrentZone())))));
        }
        leading.addAll(List.of(
                Section.steps(List.of(new InitStep("InstallNativeTitlePrefix",
                                "Level_TtlCard (s2.asm:4914-4945) uploads ROM patterns before the map load",
                                this::loadPrefix),
                        steps.get("QueueInitialPlcs"), steps.get("ResetRng"),
                        steps.get("AssembleNativeSidekickRoster"), new InitStep("InitObjectSystem",
                                steps.get("InitObjectSystem").romRoutine(),
                                () -> initializeTitleObjectSystem(steps.get("InitObjectSystem"))),
                        // The native title path selects individual load steps.
                        // Clear remaining requests before Level_LoadPal and the
                        // first title wait (s2.asm:4857-4860).
                        steps.get("DiscardPendingPlayerDma"),
                        // Level_InitWater (s2.asm:4826-4902) prepares water and
                        // its palette before the title waits and LoadZoneTiles.
                        steps.get("InitWater"),
                        new InitStep("StartNativeTitleWait",
                                "Level_TtlCard (s2.asm:4913-4915) arms the native title loop", () -> {
                                    selectedTitleRequest.run();
                                    preTitleDisplayPending = false;
                                    if (display != null) {
                                        if (callerOwnsTitle) level.consumeTitleCardRequest();
                                        NativeLevelLoadAccess.titlePrefixPrepared(level);
                                    }
                                })))));
        program.tileDecode().appendSections(leading, () -> prefix, title);
        var terrain = new InitStep("LoadNativeTerrain",
                "LoadZoneTiles return, maps and collision (s2.asm:4937-4945)", this::materializeTerrain);
        var setup = new ArrayList<InitStep>();
        if (program.maps() != null) {
            leading.add(phase(Phase.LEVEL_SETUP, program.maps(), List.of(terrain)));
        } else {
            setup.add(terrain);
        }
        setup.addAll(List.of(steps.get("InitGameplayState"), steps.get("InitZoneFeatures"),
                steps.get("InitArt"), steps.get("InitBackgroundRenderer"),
                steps.get("InitPlayerAndCheckpoint"), steps.get("RestoreCheckpoint"),
                steps.get("SpawnPlayer"), steps.get("ResetPlayerState"), steps.get("InitCamera"),
                steps.get("ResetSkyChaseScroll"), steps.get("InitLevelEvents"),
                steps.get("SpawnSidekick"), steps.get("InitNativePlayerSpeedWords")));
        leading.addAll(List.of(
                phase(Phase.LEVEL_SETUP, program.setup(), setup),
                phase(Phase.INITIAL_PLACEMENT, program.placement(), List.of(
                        steps.get("InstallWaterSurfaceObjects"), steps.get("InitRings"),
                        new InitStep("PrepareNativePlacement",
                                "Level_FromCheckpoint (s2.asm:4980-5008) populates the first RunObjects pass", () -> {
                                    NativeLevelLoadAccess.prepareInitialObjects(level);
                                    NativeLevelLoadAccess.playerAssemblyReady(level);
                                })))));
        InitStep build = new InitStep("BuildInitialSpriteTable",
                "Level_FromCheckpoint (s2.asm:5007-5009) builds sprites after RunObjects", () -> {
            NativeLevelLoadAccess.prepareInitialCpuSprites(level);
            title.prepareTitleCardPresentation();
        });
        InitStep animate = new InitStep("LoadInitialAnimatedArt",
                "AniArt_Load (s2.asm:86115-86123) selects the zone's first animation", () -> {
            GameServices.level().initAnimatedContent();
            title.completePreparedLockedIteration();
            completed.run();
        });
        // The stock level can take a dry Vint0 during AniArt_Load and
        // publish the newly built table. Lock-on owns a single operation.
        List<Section> tail = program.animation() == null
                ? List.of(phase(Phase.INITIAL_PRESENTATION, program.presentation(), List.of(build, animate)))
                : List.of(phase(Phase.INITIAL_PRESENTATION, program.presentation(), List.of(build)),
                        phase(Phase.INITIAL_PRESENTATION, program.animation(), List.of(animate)));
        return new NativeLevelLoadPlan(leading, this::nextCallback, tail);
    }

    private void initializeTitleObjectSystem(InitStep step) {
        if (program.display() == null) {
            step.execute();
            return;
        }
        var from = level.getObjectManager();
        int clock = from.getVblaCounter();
        int phase = from.getVIntRunCounterPhaseOffset();
        step.execute();
        var to = level.getObjectManager();
        to.initVblaCounter(clock);
        to.initVIntRunCounterPhaseOffset(phase);
    }

    boolean preTitleDisplayPending() {
        return preTitleDisplayPending;
    }

    void publishWetZeroRoutinePalette(WaterSystem water, int zone, int act) {
        // Vint_Lag (s2.asm:529-584) chooses its whole-screen palette from
        // Water_fullscreen_flag. The renderer still owns the waterline split.
        Palette[] underwater = water.captureFullScreenFlag(zone, act, GameServices.camera().getY())
                ? Objects.requireNonNull(water.getUnderwaterPalette(zone, act), "Missing level water palette")
                : null;
        if (underwater != null) underwaterPalettePublished = true;
        publishPalette(underwater);
        underwaterPalettePublished = underwater != null;
    }

    private void publishPalette(Palette[] underwater) {
        var graphics = GameServices.graphics();
        for (int line = 0; line < prefix.getPaletteCount(); line++) {
            graphics.cachePaletteTexture(underwater == null ? prefix.getPalette(line) : underwater[line], line);
        }
    }

    private void loadPrefix() {
        try {
            prefix = ((Sonic2) level.getGame()).loadFreshLevelPrefix(entry.getLevelIndex(), program.maps() != null);
            entry.setLevel(prefix);
            NativeLevelLoadAccess.installPrefix(level, prefix);
            // Level (s2.asm:4772-4773) clears the level clock after the
            // display mask. Only Level_MainLoop (s2.asm:5092) increments it.
            NativeLevelLoadAccess.clearGameplayEpoch(level);
            title.deferInitialSetup();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private void materializeTerrain() {
        try {
            prefix.materializeTerrain();
            NativeLevelLoadAccess.terrainMaterialized(level);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private void dispatchMainPlayer() {
        var sprites = GameServices.sprites();
        var player = sprites.getMainPlayable();
        if (player == null) throw new IllegalStateException("No main player in the prepared level");
        dispatchSidekick = !sprites.getSidekicks().isEmpty();
        level.prepareTouchResponseSnapshots();
        // Obj01_Init's addq.b #2,routine(a0) (s2.asm:36179-36180; lock-on
        // docs/kis2disasm/s2.asm:37780-37781) replaces the routine byte that
        // loc_60DE's slot clear left at zero, then falls through to Obj01_Control.
        // Leaving the zero override published hides a later death (routine 6)
        // from RunObjects' dead-player check (s2.asm:29805-29822).
        player.setObjectRoutineOverride(null);
        preparedArt = PlayableAnimationInternalAccess.prepareInitialNativeDplc(
                player.getAnimationManager(), () -> SpriteManagerInternalAccess.runInitialTitlePlayer(sprites, player));
    }

    private void dispatchSecondPlayer() {
        var sprites = GameServices.sprites();
        var sidekick = sprites.getSidekicks().getFirst();
        sidekick.setObjectRoutineOverride(null);
        preparedPlayer = TAILS_ID;
        preparedArt = PlayableAnimationInternalAccess.prepareInitialNativeDplc(
                sidekick.getAnimationManager(), () -> SpriteManagerInternalAccess.runInitialTitlePlayer(sprites, sidekick));
    }

    private Section nextCallback() {
        if (preparedPlayer == 0) {
            // InitPlayers_Alone (s2.asm:5201-5214) puts Obj02 in the first
            // slot for Tails alone. Resolve both cuts after roster assembly.
            var leader = Objects.requireNonNull(GameServices.sprites().getMainPlayable(), "prepared leader");
            preparedPlayer = PlayableArchetype.isTails(leader) ? TAILS_ID : SONIC_ID;
            return phase(Phase.INITIAL_OBJECTS,
                    program.callbacks().inputs(preparedPlayer, Sonic2InitialObjectInputs.Cut.DISPATCH),
                    List.of(new InitStep("DispatchInitialMainPlayer",
                            "RunObjects reaches the main player first (s2.asm:29805-29819)",
                            this::dispatchMainPlayer)));
        }
        if (preparedArt != null) {
            var art = preparedArt;
            preparedArt = null;
            return phase(Phase.INITIAL_OBJECTS,
                    program.callbacks().inputs(preparedPlayer, Sonic2InitialObjectInputs.Cut.PLAYABLE_ART_PUBLICATION),
                    List.of(new InitStep("SubmitInitialPlayableArt",
                            "The player routine tail submits its DPLC (s2.asm:36261-36265)", art)));
        }
        if (dispatchSidekick) {
            dispatchSidekick = false;
            return phase(Phase.INITIAL_OBJECTS,
                    program.callbacks().inputs(TAILS_ID, Sonic2InitialObjectInputs.Cut.DISPATCH),
                    List.of(new InitStep("DispatchInitialSidekick",
                            "RunObjects visits Obj02 after Obj01 (s2.asm:29805-29819)", this::dispatchSecondPlayer)));
        }
        if (!titleObjectsDispatched) {
            if (titleObjects == null) {
                return Section.steps(List.of(new InitStep("PrepareInitialTitleSlots",
                        "RunObjects reaches the title slots after the players (s2.asm:29805-29819)",
                        () -> titleObjects = title.prepareDeferredInitialTitleObjects())));
            }
            Runnable callback = titleObjects.prepareNextCallback();
            if (callback != null) {
                return phase(Phase.INITIAL_OBJECTS,
                        program.callbacks().inputs(TITLE_OBJECT_ID, Sonic2InitialObjectInputs.Cut.DISPATCH),
                        List.of(new InitStep("DispatchInitialTitleSlot",
                                "RunObject dispatches the next live Obj34 slot (s2.asm:29833-29846)", callback)));
            }
            titleObjectsDispatched = true;
            titleObjects = null;
            return Section.steps(List.of(new InitStep("PrepareInitialDynamicSlots",
                    "RunObject proceeds past the title slots (s2.asm:29833-29846)", () -> {
                        var sprites = GameServices.sprites();
                        objects.prepare(level.getObjectManager(), GameServices.camera().getX(),
                                sprites.getMainPlayable(), sprites.getSidekicks());
                    })));
        }
        return objects.nextCallback();
    }

    private static Section phase(Phase kind, NativeLevelLoadInputs input, List<InitStep> steps) {
        return new Section(kind, () -> input, () -> true, List.of(), steps);
    }

    @Override
    public void close() {
        preparedArt = null;
        titleObjects = null;
        try {
            if (underwaterPalettePublished && level.getCurrentLevel() == prefix) {
                underwaterPalettePublished = false;
                publishPalette(null);
            }
        } finally {
            try { objects.close(); }
            finally { title.cancelDeferredInitialSetup(); }
        }
    }
}

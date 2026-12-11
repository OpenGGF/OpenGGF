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
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

final class Sonic2NativeTitleStart implements AutoCloseable {
    private static final int MAIN_PLAYER_ID = 0x01;
    private static final int TITLE_OBJECT_ID = 0x34;

    private final LevelManager level;
    private final LevelLoadContext entry;
    private final Sonic2NativeLevelProgram program;
    private final TitleCardManager title;
    private final Sonic2InitialTitleObjects objects;
    private Sonic2Level prefix;
    private Runnable preparedArt;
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
        leading.addAll(List.of(
                phase(Phase.LEVEL_SETUP, program.setup(), List.of(
                        new InitStep("LoadNativeTerrain",
                                "LoadZoneTiles return, maps and collision (s2.asm:4937-4945)",
                                this::materializeTerrain),
                        steps.get("InitGameplayState"), steps.get("InitZoneFeatures"),
                        steps.get("InitArt"), steps.get("InitBackgroundRenderer"),
                        steps.get("InitPlayerAndCheckpoint"), steps.get("RestoreCheckpoint"),
                        steps.get("SpawnPlayer"), steps.get("ResetPlayerState"), steps.get("InitCamera"),
                        steps.get("ResetSkyChaseScroll"), steps.get("InitLevelEvents"),
                        steps.get("SpawnSidekick"), steps.get("InitNativePlayerSpeedWords"))),
                phase(Phase.INITIAL_PLACEMENT, program.placement(), List.of(
                        steps.get("InstallWaterSurfaceObjects"), steps.get("InitRings"),
                        new InitStep("PrepareNativePlacement",
                                "Level_FromCheckpoint (s2.asm:4980-5008) populates the first RunObjects pass", () -> {
                                    NativeLevelLoadAccess.prepareInitialObjects(level);
                                    NativeLevelLoadAccess.playerAssemblyReady(level);
                                }))),
                phase(Phase.INITIAL_OBJECTS, program.callbacks().inputs(MAIN_PLAYER_ID, Sonic2InitialObjectInputs.Cut.DISPATCH),
                        List.of(new InitStep("DispatchInitialMainPlayer",
                                "RunObjects reaches the main player first (s2.asm:29805-29819)",
                                this::dispatchMainPlayer)))));
        List<Section> tail = List.of(phase(Phase.INITIAL_PRESENTATION, program.presentation(),
                List.of(new InitStep("BuildInitialSpriteTable",
                                "Level_FromCheckpoint (s2.asm:4980-5009) builds sprites after RunObjects", () -> {
                            NativeLevelLoadAccess.prepareInitialCpuSprites(level);
                            GameServices.level().initAnimatedContent();
                            title.completeLockedIteration();
                            completed.run();
                        }))));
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
            prefix = ((Sonic2) level.getGame()).loadFreshLevelPrefix(entry.getLevelIndex());
            entry.setLevel(prefix);
            NativeLevelLoadAccess.installPrefix(level, prefix);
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
        if (!sprites.getSidekicks().isEmpty()) {
            throw new IllegalStateException("This initial pass has no qualified second player dispatch yet");
        }
        level.prepareTouchResponseSnapshots();
        // Obj01_Init's addq.b #2,routine(a0) (s2.asm:36179-36180; lock-on
        // docs/kis2disasm/s2.asm:37780-37781) replaces the routine byte that
        // loc_60DE's slot clear left at zero, then falls through to Obj01_Control.
        // Leaving the zero override published hides a later death (routine 6)
        // from RunObjects' dead-player check (s2.asm:29805-29822).
        player.setObjectRoutineOverride(null);
        preparedArt = PlayableAnimationInternalAccess.prepareInitialNativeDplc(
                player.getAnimationManager(), sprites::updateWithoutInput);
    }

    private Section nextCallback() {
        if (preparedArt != null) {
            var art = preparedArt;
            preparedArt = null;
            return phase(Phase.INITIAL_OBJECTS,
                    program.callbacks().inputs(MAIN_PLAYER_ID, Sonic2InitialObjectInputs.Cut.PLAYABLE_ART_PUBLICATION),
                    List.of(new InitStep("SubmitInitialPlayableArt",
                            "The player routine tail submits its DPLC (s2.asm:36261-36265)", art)));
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

package com.openggf;

import com.openggf.control.InputHandler;
import com.openggf.game.GameMode;
import com.openggf.game.PlayableEntity;
import com.openggf.game.ResultsScreen;
import com.openggf.game.TitleCardProvider;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission;
import com.openggf.game.resources.PlcLifecyclePhase;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.MhzPollenSpawnerInstance;
import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.graphics.FadeManager;
import com.openggf.graphics.GLCommand;
import com.openggf.level.NativeLevelLoadAccess;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.physics.Direction;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.RecordingFrameDriver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@RequiresRom(SonicGame.SONIC_3K)
class TestGameLoopFreshLevelHandoff {
    private GameplayModeContext context;
    private HeadlessTestFixture fixture;
    private GameLoop loop;

    @BeforeEach
    void setUp() throws Exception {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 1).build();
        context = SessionManager.getCurrentGameplayMode();
        loop = new GameLoop(new InputHandler());
        loop.changeGameModeWithoutRewindBoundary(GameMode.LEVEL);
    }

    @AfterEach
    void tearDown() {
        SessionManager.clear();
    }

    @Test
    void frozenGameplayFadeServicesEveryVintBeforeReloadCallback() {
        var objects = context.getLevelManager().getObjectManager();
        int incomingClock = objects.getVblaCounter();
        AtomicBoolean completed = new AtomicBoolean();
        var fade = context.getFadeManager();
        GameLoopPlcLifecycle.startToBlack(context, fade, () -> {
            assertEquals(incomingClock + 22, objects.getVblaCounter(),
                    "Pal_FadeToBlack's $15/dbf includes its final VSync before loading");
            completed.set(true);
        });
        int rows = 0;
        while (!completed.get() && rows++ < 64) {
            GameLoopPlcLifecycle.runLogicalIteration(context.plcFrameLifecycle(), context, true,
                    fade::update, frame -> {
                        if (!completed.get()) {
                            // The ordinary held body remains reachable on all
                            // nonterminal rows; it must not spend their tick twice.
                            LevelFrameStep.serviceHeldVBlank(LevelFrameContext.from(context), frame,
                                    objects::advanceVblaCounter);
                        }
                        return null;
                    });
        }
        assertTrue(completed.get());
        assertEquals(22, rows);
        assertEquals(incomingClock + 22, objects.getVblaCounter());
    }

    @Test
    void nativeLevelFadeDoesNotDispatchTheFinishedResultsBackdrop() throws Exception {
        var objects = context.getLevelManager().getObjectManager();
        int incomingClock = objects.getVblaCounter();
        var results = mock(ResultsScreen.class);
        when(results.isComplete()).thenReturn(true);
        doAnswer(invocation -> {
            objects.advanceVblaCounter();
            return null;
        }).when(results).update(anyInt(), any());
        set(get(loop, "specialStageLifecycle"), "resultsScreen", results);
        loop.changeGameModeWithoutRewindBoundary(GameMode.SPECIAL_STAGE_RESULTS);

        var fade = context.getFadeManager();
        GameLoopPlcLifecycle.startToBlack(context, fade, () -> { });
        loop.step();

        assertEquals(incomingClock + 1, objects.getVblaCounter());
        verify(results, never()).update(anyInt(), any());
    }

    @Test
    void realFadeCallbackKeepsItsOwnerAndDefersTheFourTitleArchives() throws Exception {
        var timing = context.hardwareTiming();
        int jobsBefore = timing.capture().jobs().size();
        long parentsBefore = moduleParents();
        AtomicBoolean loaded = new AtomicBoolean();
        var fade = context.getFadeManager();
        GameLoopPlcLifecycle.startToBlack(context, fade, () -> {
            invoke("doZoneAct", new Class<?>[]{int.class, int.class, int.class, boolean.class}, 1, 0, -1, false);
            loaded.set(true);
            assertEquals(jobsBefore, timing.capture().jobs().size(),
                    "the load callback submits neither title nor terrain work");
        });
        for (int n = 0; n < 64 && !loaded.get(); n++) {
            context.plcFrameLifecycle().runLogicalIteration(fade::update, frame -> {
                if (loaded.get()) {
                    assertTrue(frame.isOwnedBy(PlcLifecyclePhase.PALETTE_FADE),
                            "closing the fade owner cannot change this iteration's latched phase");
                    set(loop, "activePlcLifecycleFrame", frame);
                    assertEquals(false, invoke("prepareAdmittedIteration", new Class<?>[]{boolean.class, boolean.class}, false, false));
                    set(loop, "activePlcLifecycleFrame", null);
                    assertEquals(jobsBefore, timing.capture().jobs().size());
                }
                return null;
            });
        }
        assertTrue(loaded.get());
        assertTrue(context.getLevelManager().hasPendingFreshLevelTransitionBoundary());
        // Level has no Wait_VSync between Pal_FadeToBlack and the Obj_TitleCard
        // install (docs/skdisasm/sonic3k.asm:7556-7767), and a non-water lag
        // VInt sends no palette (VInt_0_NoWater, 633-670), so LoadPalette_Immediate's
        // line 0 (7698) first reaches CRAM on loc_62CC's first Wait_VSync
        // (7769-7772), with the title card already installed.
        assertEquals(FadeManager.FadeState.HOLD_BLACK, fade.getState(),
                "destination setup stays black until the title card is entered");
        assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
        loop.step();
        assertEquals(GameMode.TITLE_CARD, loop.getCurrentGameMode());
        assertEquals(FadeManager.FadeState.NONE, fade.getState(),
                "the entered title card shows LoadPalette_Immediate's line 0");
        assertEquals(parentsBefore + 4, moduleParents(), "Obj_TitleCardInit owns four ROM archives");
    }

    @Test
    void decodedLayoutDeterminesVerticalWrapBeforeFirstObjectPass() throws Exception {
        var level = context.getLevelManager();
        var setupWrapMask = new AtomicInteger(-1);
        NativeLevelLoadAccess.beginRepresentedTimingRun(level, phase -> {
            if (phase.phase() == NativeLevelLoadPhaseAdmission.Phase.LEVEL_SETUP) {
                assertEquals(16, level.getCurrentLevel().getLayerHeightBlocks(0));
                setupWrapMask.set(context.getCamera().screenYWrapValue());
            }
            return NativeLevelLoadPhaseAdmission.Decision.RESUME;
        });

        invoke("doZoneAct", new Class<?>[]{int.class, int.class, int.class, boolean.class},
                Sonic3kZoneIds.ZONE_ICZ, 0, -1, false);
        for (int row = 0; row < 2_000 && setupWrapMask.get() < 0; row++) {
            loop.step();
        }

        assertEquals(0x7FF, setupWrapMask.get(), "loc_53648 installs ICZ1's decoded wrap mask during ScreenInit");
    }

    @Test
    void liveLevelResumesDisplayClearBeforeItsFirstTitleWait() {
        var level = context.getLevelManager();
        var displayClear = new java.util.ArrayDeque<>(List.of(
                NativeLevelLoadPhaseAdmission.Decision.HOLD,
                NativeLevelLoadPhaseAdmission.Decision.VINT_0,
                NativeLevelLoadPhaseAdmission.Decision.RESUME));
        NativeLevelLoadAccess.beginRepresentedTimingRun(level, phase -> {
            assertEquals(NativeLevelLoadPhaseAdmission.Phase.DISPLAY_CLEAR, phase.phase());
            return displayClear.removeFirst();
        });
        long archivesBefore = moduleParents();
        invoke("doZoneAct", new Class<?>[]{int.class, int.class, int.class, boolean.class}, 1, 0, -1, false);

        assertEquals(2, displayClear.size(), "the prepared display clear consumed its initial HOLD");
        assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
        assertFalse(level.isTitleCardRequested());
        int clockBeforeResume = level.getObjectManager().getVblaCounter();

        loop.step();

        // loc_6000 returns before loc_62B6 publishes a title owner and loc_62CC
        // enters the first title VBlank (sonic3k.asm:7566-7573,7762-7775).
        assertTrue(displayClear.isEmpty(), "LEVEL must service and release the prepared phase");
        assertEquals(clockBeforeResume + 1, level.getObjectManager().getVblaCounter());
        assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
        assertTrue(level.isTitleCardRequested());
        assertEquals(archivesBefore, moduleParents(), "first title wait belongs to the next row");

        loop.step();

        assertEquals(GameMode.TITLE_CARD, loop.getCurrentGameMode());
        assertEquals(archivesBefore + 4, moduleParents());
    }

    @Test
    void nativePrefixClearsFacingBeforeTheTitleCanDispatch() throws Exception {
        var level = context.getLevelManager();
        fixture.sprite().setDirection(Direction.LEFT);
        NativeLevelLoadAccess.beginRepresentedTimingRun(level,
                phase -> NativeLevelLoadPhaseAdmission.Decision.RESUME);

        level.loadZoneAndActAtFreshTitleCardBoundary(Sonic3kZoneIds.ZONE_ICZ, 0);

        assertTrue(NativeLevelLoadAccess.isPending(level));
        assertEquals(0, fixture.sprite().getCentreX());
        assertEquals(Direction.RIGHT, fixture.sprite().getDirection(),
                "loc_60DE clears the player slot status before the title loop");
    }

    @Test
    void oldRingsRemainThroughInitialPublicationUntilTitleRelease() throws Exception {
        var level = context.getLevelManager();
        fixture.sprite().setRingCount(72);
        level.loadZoneAndActAtFreshTitleCardBoundary(1, 0);
        assertTrue(level.hasPendingFreshLevelTransitionBoundary());
        assertEquals(72, fixture.sprite().getRingCount(), "source count survives destination assembly");
        level.publishFreshLevelTransitionInitialBoundary();
        assertEquals(72, fixture.sprite().getRingCount(), "initial publication precedes loc_63B4");
        level.completeFreshLevelTransitionBoundary();
        assertEquals(0, fixture.sprite().getRingCount(), "title release publishes the destination count");
    }

    @Test
    void genericProviderRetainsItsFadeFromBlack() throws Exception {
        com.openggf.TitleCardLifecycleTestAccess.provider(loop, mock(TitleCardProvider.class));
        invoke("doZoneAct", new Class<?>[]{int.class, int.class, int.class, boolean.class}, 1, 0, -1, false);
        assertEquals(FadeManager.FadeState.FADING_FROM_BLACK, context.getFadeManager().getState());
    }

    @Test
    void recordingDriverRestoresPlayersThenRunsInitialPassWithoutAnExtraOrdinaryRow() throws Exception {
        var level = context.getLevelManager();
        level.loadZoneAndActAtFreshTitleCardBoundary(1, 0);
        Observer observer = level.getObjectManager().createDynamicObjectAtSlot(Observer::new, 90);
        assertNotNull(observer);
        RecordingFrameDriver driver = new RecordingFrameDriver(fixture.sprite());
        driver.stepFrame(false, false, false, false, false);
        assertTrue((Boolean) get(driver, "normalTitleCardActive"));
        for (int n = 0; n < 2_000 && (Boolean) get(driver, "normalTitleCardActive"); n++) {
            driver.stepFrame(false, false, false, false, false);
        }
        assertFalse((Boolean) get(driver, "normalTitleCardActive"));
        assertTrue(level.hasPendingFreshLevelTransitionBoundary());
        assertTrue(observer.playerPositions.isEmpty(), "held title players must not enter initial Process_Sprites");
        driver.stepFrame(false, false, false, false, false);
        assertTrue(level.hasPendingFreshLevelTransitionBoundary(), "the first ordinary boundary remains held");
        assertTrue(observer.playerPositions.isEmpty());
        driver.stepFrame(false, false, false, false, false);
        assertFalse(level.hasPendingFreshLevelTransitionBoundary());
        assertEquals(2, observer.playerPositions.size(),
                "loc_6468's no-VInt initial pass precedes this same iteration's LevelLoop pass");
        assertTrue(observer.playerPositions.stream().allMatch(y -> y != 0),
                "both passes see the destination player, not the held zeroed slot");
        assertHczInitialAndFirstOrdinaryPasses(observer);
        driver.stepFrame(false, false, false, false, false);
        assertEquals(3, observer.playerPositions.size(), "initial setup is consumed exactly once");
        assertEquals(new PlayerPass(0x0020, 0x3800, 0x0070), observer.playerPasses.get(2),
                "the second ordinary pass integrates the preceding $38 velocity");
    }

    @Test
    void representedLevelSetupInstallsMushroomHillPollenOnceBeforePlacement() throws Exception {
        var level = context.getLevelManager();
        var placement = new AtomicBoolean();
        NativeLevelLoadAccess.beginRepresentedTimingRun(level, phase -> {
            if (phase.phase() == NativeLevelLoadPhaseAdmission.Phase.INITIAL_PLACEMENT) {
                var pollen = level.getObjectManager().activeObjectsOfType(MhzPollenSpawnerInstance.class);
                assertEquals(1, pollen.size(), "loc_63A4 installs a single spawner before Load_Sprites");
                assertEquals(4, pollen.getFirst().getSlotIndex());
                placement.set(true);
            }
            return NativeLevelLoadPhaseAdmission.Decision.RESUME;
        });

        invoke("doZoneAct", new Class<?>[]{int.class, int.class, int.class, boolean.class},
                Sonic3kZoneIds.ZONE_MHZ, 0, -1, false);
        for (int row = 0; row < 2_000 && !placement.get(); row++) {
            loop.step();
        }
        assertTrue(placement.get(), "the titled load reaches initial placement");
    }

    @Test
    void titlelessContinuationServicesTerrainWaitsBeforeItsFirstOrdinaryRow() throws Exception {
        var level = context.getLevelManager();
        var displayClear = NativeLevelLoadPhaseAdmission.Phase.DISPLAY_CLEAR;
        var dataDecode = NativeLevelLoadPhaseAdmission.Phase.LEVEL_DATA_DECODE;
        var releaseDisplay = new AtomicBoolean();
        var releaseDecode = new AtomicBoolean();
        NativeLevelLoadAccess.beginRepresentedTimingRun(level, phase -> {
            boolean held = (phase.phase() == displayClear && !releaseDisplay.get())
                    || (phase.phase() == dataDecode && !releaseDecode.get());
            return held ? NativeLevelLoadPhaseAdmission.Decision.HOLD : NativeLevelLoadPhaseAdmission.Decision.RESUME;
        });
        int incomingClock = level.getObjectManager().getVblaCounter();

        int destination = Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA;
        invoke("doZoneAct", new Class<?>[]{int.class, int.class, int.class, boolean.class}, destination, 1, -1, false);

        assertTrue(NativeLevelLoadAccess.isTitlelessPending(level));
        assertEquals(displayClear, NativeLevelLoadAccess.pendingPhase(level).phase());
        loop.step();
        assertEquals(incomingClock, level.getObjectManager().getVblaCounter(), "a held clear services no ordinary VInt");
        releaseDisplay.set(true);
        loop.step();
        assertNull(NativeLevelLoadAccess.pendingPhase(level), "returning from display clear arms the first terrain wait");
        assertEquals(incomingClock, level.getObjectManager().getVblaCounter());
        assertFalse(level.getTransitions().isTitleCardRequested());

        for (int row = 0; row < 2_000 && NativeLevelLoadAccess.pendingPhase(level) == null; row++) {
            loop.step();
            assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
            assertEquals(0, level.getFrameCounter(), "VInt_C services terrain without entering LevelLoop");
            assertEquals(++incomingClock, level.getObjectManager().getVblaCounter());
        }
        var decode = NativeLevelLoadAccess.pendingPhase(level);
        assertNotNull(decode, "terrain service reaches LevelLoadBlock2");
        assertEquals(dataDecode, decode.phase());

        releaseDecode.set(true);
        loop.step();
        assertFalse(NativeLevelLoadAccess.isPending(level));
        assertFalse(level.hasPendingFreshLevelTransitionBoundary());
        assertEquals(incomingClock, level.getObjectManager().getVblaCounter());
        assertEquals(0, level.getFrameCounter(), "the final load row cannot also enter LevelLoop");
        var entryArchives = context.hardwareTiming().capture().jobs().stream()
                .filter(job -> job.kind() == HardwareWorkKind.KOS_MODULE_QUEUE && !job.claimed())
                .filter(job -> job.romSourceAddress() == Sonic3kConstants.ART_KOSM_HPZ_SMALL_EMERALDS_ADDR
                        || job.romSourceAddress() == Sonic3kConstants.ART_KOSM_TELEPORTER_ADDR)
                .toList();
        assertEquals(2, entryArchives.size(), "the initial pass queues both sanctuary archives");
        assertTrue(entryArchives.stream().allMatch(job -> job.exportableAcrossSegment() && !job.ready()),
                "entry art remains pending and eligible for exact destination completion");
        loop.step();
        assertEquals(incomingClock + 1, level.getObjectManager().getVblaCounter());
        assertEquals(1, level.getFrameCounter());
    }

    @Test
    void liveCompletionHonoursPauseAndRepeatsWithFreshPublicationState() throws Exception {
        var level = context.getLevelManager();
        for (int destination = 0; destination < 2; destination++) {
            invoke("doZoneAct", new Class<?>[]{int.class, int.class, int.class, boolean.class}, 1, destination, -1, false);
            Observer observer = level.getObjectManager().createDynamicObjectAtSlot(Observer::new, 90);
            assertNotNull(observer);
            loop.step();
            assertEquals(GameMode.TITLE_CARD, loop.getCurrentGameMode());
            for (int n = 0; n < 2_000 && loop.getCurrentGameMode() == GameMode.TITLE_CARD; n++) {
                loop.step();
            }
            assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
            assertTrue(level.hasPendingFreshLevelTransitionBoundary());
            assertEquals(true, invoke("isRewindBlocked", new Class<?>[]{}));
            assertTrue(observer.playerPositions.isEmpty());
            context.getGameStateManager().setGamePaused(true);
            loop.step();
            assertTrue(level.hasPendingFreshLevelTransitionBoundary());
            assertTrue(observer.playerPositions.isEmpty());
            context.getGameStateManager().setGamePaused(false);
            loop.step();
            assertTrue(level.hasPendingFreshLevelTransitionBoundary(), "pause cannot consume the first ordinary hold");
            loop.step();
            assertFalse(level.hasPendingFreshLevelTransitionBoundary());
            assertEquals(false, invoke("isRewindBlocked", new Class<?>[]{}));
            assertEquals(2, observer.playerPositions.size(), "restoration precedes initial and ordinary dispatch");
            if (destination == 0) {
                assertHczInitialAndFirstOrdinaryPasses(observer);
            }
            loop.step();
            assertEquals(3, observer.playerPositions.size());
            if (destination == 0) {
                assertEquals(new PlayerPass(0x0020, 0x3800, 0x0070), observer.playerPasses.get(2),
                        "pause and publication must not add a hidden physics pass");
            }
        }
    }

    private long moduleParents() {
        return context.hardwareTiming().capture().jobs().stream()
                .filter(job -> job.kind() == HardwareWorkKind.KOS_MODULE_QUEUE).count();
    }

    private Object invoke(String name, Class<?>[] types, Object... arguments) {
        try {
            Method method = GameLoop.class.getDeclaredMethod(name, types);
            method.setAccessible(true);
            return method.invoke(loop, arguments);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static Object get(Object owner, String name) throws Exception {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private static void set(Object owner, String name, Object value) {
        try {
            Field field = owner.getClass().getDeclaredField(name);
            field.setAccessible(true);
            field.set(owner, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void assertHczInitialAndFirstOrdinaryPasses(Observer observer) {
        // SpawnLevelMainSprites loc_6834 sets airborne; Sonic_Init returns.
        // The following LevelLoop MoveSprite adds $38 but integrates old y_vel.
        assertEquals(List.of(new PlayerPass(0x0020, 0x0000, 0x0000),
                        new PlayerPass(0x0020, 0x0000, 0x0038)), observer.playerPasses,
                "initial Process_Sprites is inert; the first ordinary pass applies gravity once");
    }

    private record PlayerPass(int centreY, int fractionY, int speedY) { }

    private static final class Observer extends AbstractObjectInstance {
        private final List<Integer> playerPositions = new ArrayList<>();
        private final List<PlayerPass> playerPasses = new ArrayList<>();
        Observer() {
            super(new ObjectSpawn(0, 0, 0, 0, 0, false, 0), "FreshBoundaryObserver");
            setRomWorldPositioned(false);
        }
        @Override public void update(int vIntRunCount, PlayableEntity player) {
            var playable = (AbstractPlayableSprite) player;
            playerPositions.add((int) playable.getCentreY());
            playerPasses.add(new PlayerPass(playable.getCentreY(),
                    playable.getYSubpixelRaw(), playable.getYSpeed() & 0xffff));
        }
        @Override public boolean isPersistent() { return true; }
        @Override public void appendRenderCommands(List<GLCommand> commands) {}
    }
}

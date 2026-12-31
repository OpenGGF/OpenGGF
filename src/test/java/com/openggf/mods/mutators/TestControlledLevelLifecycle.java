package com.openggf.mods.mutators;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.GameplayObservation.Phase;
import com.openggf.game.mode.ControlledFrameRuntime;
import com.openggf.game.mode.CourseControl;
import com.openggf.game.mode.GameplayFrameController;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.session.SessionManager;
import com.openggf.game.session.WorldSessionPolicyProvider;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_2)
class TestControlledLevelLifecycle {
    private final GameplayCaptureSession.Settings settings =
            new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, null, null);
    private MutatorWorldState policies;
    private Consumer<CourseControl> beforeFrame = course -> { };

    private void boot(GameplayCaptureSession session, boolean lab) throws Exception {
        var controller = new GameplayFrameController() {
            public boolean beforeTick(CourseControl course, LogicalInputSnapshot input) {
                beforeFrame.accept(course);
                return true;
            }
            public void afterTick(CourseControl course, boolean advanced) { }
        };
        var catalog = new MutatorCatalog(List.of(), new ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(),
                owners -> new ModStateSaveResult.Saved(), owners -> { }));
        WorldSessionPolicyProvider provider = world -> policies = new MutatorWorldState(world, catalog, null);
        session.decorateModule(base -> new DelegatingGameModule(base, "test:controlled") {
            @Override public GameplayFrameController gameplayFrameController() { return controller; }
            @Override public <T> T getGameService(Class<T> type) {
                return lab && type == WorldSessionPolicyProvider.class ? type.cast(provider) : super.getGameService(type);
            }
        });
        if (lab) session.enableLiveRewind();
        session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
        for (int i = 0; i < 120; i++) session.loop().stepPresentationFrame();
    }

    @Test void controllerCanSkipTheCardOnTheFirstRowOfItsRequestedZone() throws Exception {
        try (var session = new GameplayCaptureSession(settings)) {
            boot(session, false);
            var loop = session.loop();
            var level = GameServices.level();
            beforeFrame = course -> course.objectServices().levelManager().requestZoneAndAct(1, 0, true);
            loop.stepPresentationFrame();
            beforeFrame = CourseControl::finishInitialPresentation;
            for (int i = 0; i < 90 && level.getCurrentZone() == 0; i++) loop.stepPresentationFrame();
            assertEquals(1, level.getCurrentZone());
            assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
            assertTrue(level.isTitleCardRequested(), "the load must leave the card for beforeFrame");
            loop.stepPresentationFrame();
            assertFalse(level.isTitleCardRequested());
            assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
            assertFalse(ControlledFrameRuntime.isNativeTitlePresentationActive(SessionManager.getCurrentGameplayMode()));
        }
    }

    @Test void pitDeathRestartsTheActAndReleasesThePlayer() throws Exception {
        try (var session = new GameplayCaptureSession(settings)) {
            boot(session, false);
            var loop = session.loop();
            int lives = GameServices.gameState().getLives();
            assertTrue(session.player().applyPitDeath());
            for (int i = 0; i < 300 && loop.getCurrentGameMode() == GameMode.LEVEL; i++) loop.stepPresentationFrame();
            assertEquals(GameMode.TITLE_CARD, loop.getCurrentGameMode());
            for (int i = 0; i < 200 && loop.getCurrentGameMode() == GameMode.TITLE_CARD; i++) loop.stepPresentationFrame();
            assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
            assertFalse(GameServices.camera().getFocusedSprite().getDead());
            assertEquals(lives - 1, GameServices.gameState().getLives());
        }
    }

    @Test void presentationAndNativeTickBoundariesSurviveControlledRewind() throws Exception {
        try (var session = new GameplayCaptureSession(settings)) {
            boot(session, true);
            var loop = session.loop();
            var rewind = SessionManager.getCurrentGameplayMode().getRewindController();
            assertNotNull(rewind);
            // Override blocks host pacing. Each active native tick is followed by a
            // TRANSITION presentation, even though the player is still alive.
            loop.getInputHandler().setLogicalOverride(LogicalInputSnapshot.neutral());
            for (int i = 0; i < 40; i++) loop.stepPresentationFrame();
            assertEquals(Phase.TRANSITION, policies.capture().observation().phase());
            loop.getInputHandler().clearLogicalOverride();
            int target = rewind.currentFrame();
            long ticks = policies.capture().nativeTicks();
            assertTrue(session.player().applyPitDeath());
            // Resuming from PAUSED now reaches TRANSITION in observeTick itself.
            for (int i = 0; i < 40; i++) {
                loop.toggleUserPause();
                loop.stepPresentationFrame();
                loop.toggleUserPause();
                loop.stepPresentationFrame();
            }
            assertTrue(rewind.currentFrame() > target);
            rewind.seekTo(target);
            assertEquals(ticks, policies.capture().nativeTicks());
            assertFalse(GameServices.camera().getFocusedSprite().getDead());
        }
    }
}

package com.openggf.tools;

import com.openggf.GameLoop;
import com.openggf.GameLoopRewindTestAccess;
import com.openggf.control.InputHandler;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.game.BonusStageType;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.rewind.RewindBoundary;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.objects.PachinkoEnergyTrapObjectInstance;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@RequiresRom(SonicGame.SONIC_3K)
class TestRecordingFrameDriverBonusEntry {
    @ParameterizedTest
    @EnumSource(value = BonusStageType.class, names = {"GUMBALL", "GLOWING_SPHERE", "SLOT_MACHINE"})
    void queuedInvitationRunsProductionFadeAndTitleOnHeldRecordingRows(BonusStageType type) {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        var level = GameServices.level();
        var loop = new GameLoop(new InputHandler());
        loop.setGameplayMode(fixture.gameplayMode());
        loop.setGameMode(GameMode.LEVEL);
        var driver = new RecordingFrameDriver(fixture.sprite(), () -> loop);
        driver.setBk2Movie(movie(240, 0), 0);

        // Stand in for the request raised by the starpost child at the level-loop tail.
        level.requestBonusStageEntry(type);
        driver.skipFrameFromRecording();

        assertNull(level.getTransitions().peekBonusStageRequest());
        assertEquals(0, level.getCurrentZone());
        assertTrue(fixture.gameplayMode().getFadeManager().isActive());

        int destination = GameServices.module().getBonusStageProvider().getZoneId(type) >> 8;
        while (level.getCurrentZone() == 0 && driver.getRecordingFramesRemaining() > 1) {
            driver.skipFrameFromRecording();
            assertFalse(driver.didLastFrameRunGameplay());
        }
        assertEquals(destination, level.getCurrentZone());
        assertEquals(type, fixture.gameplayMode().getActiveBonusStageProvider().getActiveType());
        assertEquals(0, fixture.sprite().getCentreX(), "the fade completion retains cleared player slots");
        assertTrue(level.hasPendingFreshLevelTransitionBoundary());

        while (level.hasPendingFreshLevelTransitionBoundary() && driver.getRecordingFramesRemaining() > 1) {
            driver.skipFrameFromRecording();
        }
        assertFalse(level.hasPendingFreshLevelTransitionBoundary());
        assertNotEquals(0, fixture.sprite().getCentreX(), "the production title loop assembles the bonus player");
    }

    @Test
    void recordedPachinkoVisitUsesCaptureOwnerThroughTrapExitAndReturnTitle() throws Exception {
        var services = EngineServices.current();
        try (var boot = new HeadlessGameBoot(320, 224, services, new HeadlessGameBoot.NativeGlLifecycle() {
            @Override public void initialize(HeadlessGameBoot boot) { services.graphics().initHeadless(); }
            @Override public void close(HeadlessGameBoot boot) { }
        })) {
            GameLoop loop = boot.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0);
            var level = GameServices.level();
            level.skipPendingInitialTitleCardPresentation();
            level.consumeInLevelTitleCardRequest();
            var context = SessionManager.getCurrentGameplayMode();
            var input = loop.getInputHandler();
            var reportedBoundaries = new ArrayList<RewindBoundary>();
            GameLoopRewindTestAccess.observeBoundaries(loop, reportedBoundaries::add);
            var titleReleaseInputs = new ArrayList<Integer>();
            loop.setGameModeChangeListener((oldMode, newMode) -> {
                if (oldMode == GameMode.TITLE_CARD && newMode == GameMode.BONUS_STAGE) {
                    titleReleaseInputs.add(input.logical().player1().heldMask());
                }
            });
            var player = GameServices.camera().getFocusedSprite();
            var driver = new RecordingFrameDriver(player, () -> loop);
            driver.setBk2Movie(movie(600, AbstractPlayableSprite.INPUT_RIGHT), 0);

            level.requestBonusStageEntry(BonusStageType.GLOWING_SPHERE);
            driver.skipFrameFromRecording();
            while (loop.getCurrentGameMode() != GameMode.BONUS_STAGE
                    && driver.getRecordingFramesRemaining() > 0) {
                driver.skipFrameFromRecording();
            }
            assertEquals(GameMode.BONUS_STAGE, loop.getCurrentGameMode());
            assertSame(input, loop.getInputHandler(), "recording retains the boot's level-entry input owner");
            assertEquals(List.of(AbstractPlayableSprite.INPUT_RIGHT), titleReleaseInputs,
                    "the owning loop sees the recorded input on the title release row");
            assertFalse(input.hasLogicalOverride(), "the recorded title input is scoped to its row");

            var trap = level.getObjectManager().activeObjectsOfType(PachinkoEnergyTrapObjectInstance.class).getFirst();
            NativePositionOps.writeYPosPreserveSubpixel(player, trap.getY());
            player.setYSpeed((short) 0);
            while (loop.getCurrentGameMode() != GameMode.LEVEL
                    && driver.getRecordingFramesRemaining() > 0) {
                driver.stepFrameFromRecording();
            }
            assertTrue(trap.isExitRequested(), "the actual Pachinko trap requests the return");
            assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
            assertEquals(0, level.getCurrentZone());
            assertEquals(0, level.getCurrentAct());
            assertFalse(context.getActiveBonusStageProvider().hasBonusStages());
            assertSame(input, loop.getInputHandler());
            reportedBoundaries.clear();
            context.markRewindBoundary(RewindBoundary.LEVEL_LOAD);
            assertEquals(List.of(RewindBoundary.LEVEL_LOAD), reportedBoundaries,
                    "the recording visit must keep the capture loop's context reporter");
            do {
                driver.stepFrameFromRecording();
            } while (!driver.didLastFrameRunGameplay() && driver.getRecordingFramesRemaining() > 0);
            assertTrue(driver.didLastFrameRunGameplay(), "ordinary recording steps resume on return");
        }
    }

    private static Bk2Movie movie(int rows, int directionMask) {
        return new Bk2Movie(Path.of("bonus-entry.bk2"), "", Map.of(),
                IntStream.range(0, rows)
                        .mapToObj(i -> new Bk2FrameInput(i, directionMask, 0, false, "")).toList(), 1);
    }
}

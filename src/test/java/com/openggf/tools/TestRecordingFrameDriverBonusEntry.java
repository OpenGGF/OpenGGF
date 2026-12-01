package com.openggf.tools;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.game.BonusStageType;
import com.openggf.game.GameServices;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@RequiresRom(SonicGame.SONIC_3K)
class TestRecordingFrameDriverBonusEntry {
    @ParameterizedTest
    @EnumSource(value = BonusStageType.class, names = {"GUMBALL", "GLOWING_SPHERE", "SLOT_MACHINE"})
    void queuedInvitationRunsProductionFadeAndTitleOnHeldRecordingRows(BonusStageType type) {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        var level = GameServices.level();
        var driver = new RecordingFrameDriver(fixture.sprite());
        var movie = new Bk2Movie(Path.of("bonus-entry.bk2"), "", Map.of(),
                IntStream.range(0, 240).mapToObj(i -> new Bk2FrameInput(i, 0, 0, false, "")).toList(), 1);
        driver.setBk2Movie(movie, 0);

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
}

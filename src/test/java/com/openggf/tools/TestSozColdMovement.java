package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameServices;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindSnapshotDiff;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.objects.SozHyudoroControllerObjectInstance;
import com.openggf.game.sonic3k.objects.SozQuicksandObjectInstance;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.level.rings.LostRingObjectInstance;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.S3kMotionWindow;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.trace.TraceCharacterState;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Through first death on the original 320-pixel SOZ2 inputs. These are failed
 * attempts on the cartridge too. See tools/bizhawk/README.md for the observer.
 */
@RequiresRom(SonicGame.SONIC_3K)
@Tag("exhaustive-audit")
class TestSozColdMovement {
    @ParameterizedTest
    @CsvSource({
            "sonic,        6815, 2225aa43744da0f53e6f98024eb7df6febf9cd35dee56dcf9a1078750082c9b9",
            "tails,        6612, 37ebee4ff90f1c09fbd9e457e143b83d6e0f46937690d72d7d19001c33733b5a",
            "sonic-tails, 15103, d9ef7f65aabd0281cbebd8188b2db36eea320ba1215806604abd40aed3778d66",
            "knuckles,    11787, c36c70a4fde25b689be3089a8380eabd2457e34706a9d2fef17e8cf6a1424888"
    })
    void followsTheOriginalPadsThroughTheFirstGhostDeath(String roster, int death, String digest) throws Exception {
        String name = "soz2-cold-" + roster;
        boolean team = roster.equals("sonic-tails");
        var movie = new Bk2MovieLoader().loadMovieOrInputLog(Path.of("src/test/resources/routes/s3k", name + ".bk2"));
        var settings = new GameplayCaptureSession.Settings(320, team ? "sonic" : roster, team ? "tails" : "",
                "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, false);
            session.declareNativeLevelStart();
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 8, 1, settings);
            assertTrue(GameServices.level().consumePendingInitialProcessSpritesPass());
            assertEquals(320, GameServices.camera().getWidth());
            assertFalse(CrossGameFeatureProvider.isActive());
            assertEquals(team ? 1 : 0, GameServices.sprites().getRegisteredSidekicks().size());
            var motion = new S3kMotionWindow(name, -1, death + 2, team, digest);
            motion.observe(-1);
            for (int row = 0; row <= death; row++) {
                step(session, movie, row);
                motion.observe(row);
                assertEquals(row == death, session.player().getDead(), name + " input " + row);
                if (team) checkTeam(row);
                if (roster.equals("knuckles")) checkKnuckles(session, row);
                // Cross the ghost allocation, quicksand load, first spill, slot reuse and door push.
                if ((team && (row == 1427 || row == 1858 || row == 4274))
                        || (roster.equals("knuckles") && (row == 28 || row == 1153 || row == 1160 || row == 1804))) {
                    replay(session, movie, row);
                }
            }
            motion.verify();
            assertEquals(8, GameServices.level().getCurrentZone());
            assertEquals(1, GameServices.level().getCurrentAct());
            assertEquals(0, session.player().getRingCount());
            assertFalse(session.player().hasShield());
            assertEquals(5, S3kRuntimeStates.currentSoz(GameServices.zoneRuntimeRegistry())
                    .orElseThrow().lighting().darknessLevel());
        }
    }

    private static void checkTeam(int row) {
        var tails = GameServices.sprites().getRegisteredSidekicks().getFirst();
        var cpu = tails.getCpuController();
        switch (row) {
            case 851, 2394, 4226 -> assertEquals(8, cpu.getDiagnosticInteractId());
            case 1435, 1864 -> assertEquals(3, cpu.getDiagnosticInteractId());
            case 1865 -> assertEquals(2, cpu.getDiagnosticRomCpuRoutine());
            case 4281 -> assertEquals(0x21, TraceCharacterState.fromSprite(tails).statusByte());
            case 4282 -> assertEquals(0, TraceCharacterState.fromSprite(tails).statusByte() & 0x20);
        }
    }

    private static void checkKnuckles(GameplayCaptureSession session, int row) {
        var objects = GameServices.level().getObjectManager();
        switch (row) {
            case 34 -> assertEquals(9,
                    objects.activeObjectsOfType(SozHyudoroControllerObjectInstance.class).getFirst().getSlotIndex());
            case 1158, 1161 -> {
                var sand = objects.activeObjectsOfType(SozQuicksandObjectInstance.class).getFirst();
                assertEquals(6, sand.getSlotIndex());
                assertEquals(4, sand.romObjectCodePointerHighWord(), "running loc_400CA");
            }
            case 1811 -> assertEquals(List.of(4, 10, 11, 18),
                    objects.activeObjectsOfType(LostRingObjectInstance.class).stream()
                            .map(LostRingObjectInstance::getSlotIndex).sorted().toList());
            case 1984 -> assertEquals(0, session.player().getRingCount());
            case 1985 -> assertEquals(1, session.player().getRingCount());
        }
    }

    private static void step(GameplayCaptureSession session, Bk2Movie movie, int row) {
        session.step(movie.getFrame(row));
        GameServices.graphics().runPendingRenderThreadTasks();
    }

    private static void replay(GameplayCaptureSession session, Bk2Movie movie, int row) {
        var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        var saved = registry.capture();
        for (int next = row + 1; next <= row + 16; next++) step(session, movie, next);
        var expected = registry.capture();
        GameServices.level().getObjectManager().setRewindInPlaceRestoreEnabledForTest(false);
        registry.restore(saved);
        equalState(saved, registry.capture(), row);
        session.restoreInputHistory(movie.getFrame(row));
        for (int next = row + 1; next <= row + 16; next++) step(session, movie, next);
        equalState(expected, registry.capture(), row + 16);
        registry.restore(saved);
        session.restoreInputHistory(movie.getFrame(row));
    }

    private static void equalState(CompositeSnapshot expected, CompositeSnapshot actual, int row) {
        assertEquals(expected.entries().keySet(), actual.entries().keySet());
        for (var key : expected.entries().keySet()) {
            var diff = RewindSnapshotDiff.diffKey(key, expected.get(key), actual.get(key));
            assertTrue(diff.isEmpty(), () -> "SOZ2 at " + row + " " + key + " " + diff);
        }
    }
}

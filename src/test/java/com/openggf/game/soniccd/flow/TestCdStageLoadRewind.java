package com.openggf.game.soniccd.flow;

import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.objects.common.CdResults;
import org.junit.jupiter.api.Tag;
import com.openggf.camera.CameraPresentationAccess;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.rewind.RewindController;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.backupram.CdBackupRam;
import com.openggf.game.soniccd.backupram.CdBackupRamHost;
import com.openggf.game.soniccd.backupram.CdSaveRecord;
import com.openggf.game.soniccd.backupram.CdSaveVariables;
import com.openggf.game.soniccd.program.CdSceneCoordinator;
import com.openggf.game.soniccd.timetravel.CdTimeTravel;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_F10;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

@Tag("exhaustive-audit")
class TestCdStageLoadRewind {
    private static final int HISTORY_FRAMES = 8;

    @BeforeEach
    void enableLiveRewind() {
        var config = GameServices.configuration();
        config.setSessionOverride(SonicConfiguration.LIVE_REWIND_ENABLED, true);
        config.setSessionOverride(SonicConfiguration.LIVE_REWIND_KEY, GLFW_KEY_F10);
        config.setSessionOverride(SonicConfiguration.REWIND_BUDGET_SCOPE, "act");
        config.setSessionOverride(SonicConfiguration.REWIND_BUDGET_SECONDS, "unlimited");
        config.setSessionOverride(SonicConfiguration.LIVE_REWIND_TAPE_COAST_ENABLED, false);
    }

    @AfterEach
    void resetEnvironment() {
        TestEnvironment.resetAll();
    }

    @Test
    void sceneRewindFollowsTheCurrentBackupRamAcrossReplacement() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue())) {
            var scenes = new CdSceneCoordinator(() -> disc);
            var rewind = new RewindRegistry();
            rewind.register(scenes.rewindAdapter());
            var directLoad = rewind.capture();
            rewind.restore(directLoad);
            scenes.attachBackupRamHost(CdBackupRamHost.SESSION, 0); // Neither operation opened the flow.

            var flow = scenes.flow();
            var first = flow.backupRam();
            var initial = first.readVariables();
            var shared = first.rewindAdapter().capture();
            var before = rewind.capture();
            flow.setTitleFlags(initial.titleFlags() ^ 1);
            var after = rewind.capture();
            var progress = new CdSaveVariables(0x0309, 7, 0x70, 9, 0, 2, 7);
            first.writeVariables(progress);
            rewind.restore(directLoad);
            assertEquals(progress, first.readVariables());
            rewind.restore(after);
            assertSame(shared, first.rewindAdapter().capture());
            assertEquals(initial.titleFlags() ^ 1, flow.titleFlags());

            var replacement = CdBackupRam.open(first.readSave().encode(), CdBackupRamHost.SESSION, 128 * 1024);
            flow.attachBackupRam(replacement);
            first.writeVariables(progress);
            var other = new CdSaveVariables(0x040C, 0x0F, 0x70, 12, 0, 3, 0x1F);
            replacement.writeVariables(other);
            assertTrue(replacement.cartridge().write(CdSaveRecord.FILE_NAME, 0, CdSaveRecord.FILE_BLOCKS,
                    replacement.readSave().encode()));
            byte[] cartridge = replacement.cartridge().image();
            var replaced = rewind.capture();
            rewind.restore(before);
            assertEquals(initial.titleFlags(), flow.titleFlags());
            assertEquals(initial, replacement.readVariables());
            assertEquals(progress, first.readVariables(), "the old owner must remain detached");
            assertArrayEquals(cartridge, replacement.cartridge().image());
            assertArrayEquals(cartridge, replacement.rewindAdapter().capture().cartridge());
            rewind.restore(replaced);
            assertEquals(other, replacement.readVariables());
        }
    }

    @Test
    void heldRewindStopsAtTimeWarpArrival() throws Exception {
        try (var game = new CdFlowHarness(null)) {
            recordSourceHistory(game);
            game.place(0x1200, 0xB0, 0x1160, 0x69);
            var player = game.player();
            player.setAir(true);
            player.setXSpeed((short) 0x600);
            player.setGSpeed((short) 0x600);
            var time = game.timeTravel();
            time.touchTimePost(false);
            game.until(() -> time.warpTimer() != 0, 2, CdFlowHarness.RIGHT);
            // Advance the post timer to its trigger. The player routine still saves the carry and
            // requests the restart, and the program host runs the cutscene and loads R11D.
            for (int n = 0; n < 210 && time.warpTimer() < 210; n++) {
                time.vIntTick(false);
            }
            assertTrue(time.warpTimer() >= 210);
            assertHeldRewindStopsAtArrival(game, CdStagePayload.R11D);
        }
    }

    @Test
    void heldRewindStopsAtNextActArrival() throws Exception {
        var config = GameServices.configuration();
        config.setSessionOverride(SonicConfiguration.TEST_MODE_ENABLED, false);
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9");
        config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, "NATIVE");
        config.setSessionOverride(SonicConfiguration.WIDESCREEN_DORMANT_STYLE, "NORMAL");
        config.resolveDisplayAspect();
        try (var game = new CdFlowHarness(400, null)) {
            recordSourceHistory(game);
            assertTrue(CameraPresentationAccess.hasMargin(GameServices.camera()),
                    "the act-entry fade must coexist with dormant-object presentation");
            // Approach the disc's signpost with fewer than 50 rings so results lead directly to act 2.
            game.place(9728, 489, 9568, 393);
            game.until(() -> game.row().timerPaused(), 360, CdFlowHarness.RIGHT);
            game.until(() -> resultsRows() == 3, 360, CdFlowHarness.RIGHT);
            // Bring all three rows to their targets and start the tally, then use the real rewind key.
            game.idle(75);
            int before = controller(game).currentFrame();
            var input = game.loop.getInputHandler();
            input.handleKeyEvent(GLFW_KEY_F10, GLFW_PRESS);
            try {
                game.idle(HISTORY_FRAMES);
                assertTrue(controller(game).currentFrame() < before, "Rewind must run during the tally");
                assertEquals(3, resultsRows(), "The restored tally must still have its two extra rows");
            } finally {
                input.handleKeyEvent(GLFW_KEY_F10, GLFW_RELEASE);
            }
            assertHeldRewindStopsAtArrival(game, CdStagePayload.R12A);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void giantRingChoiceFollowsTheNewInputsAfterLiveRewind(boolean jumpAgain) throws Exception {
        try (var game = new CdFlowHarness(null)) {
            recordSourceHistory(game);
            game.player().addRings(50);
            game.place(9728, 489, 9568, 393);
            var flags = game.level().flags();
            var post = game.level().getObjects().stream().filter(o -> o.objectId() == 0x17).findFirst().orElseThrow();
            game.until(() -> game.player().getCentreX() >= post.x() - 48, 340, CdFlowHarness.RIGHT);
            int beforeJump = controller(game).currentFrame();
            jumpThroughRing(game);
            game.idle(4);

            var input = game.loop.getInputHandler();
            input.handleKeyEvent(GLFW_KEY_F10, GLFW_PRESS);
            try {
                game.idle(controller(game).currentFrame() - beforeJump);
                assertEquals(beforeJump, controller(game).currentFrame());
                assertFalse(flags.specialStage || flags.ctrlLocked || flags.scrollLock,
                        "rewinding the jump must also cancel the stage change and both locks");
            } finally {
                input.handleKeyEvent(GLFW_KEY_F10, GLFW_RELEASE);
            }
            if (jumpAgain) {
                jumpThroughRing(game);
                game.until(() -> game.loop.getCurrentGameMode() == GameMode.SPECIAL_STAGE, 2400, 0);
            } else {
                game.until(() -> game.row().timerPaused(), 60, CdFlowHarness.RIGHT);
                assertHeldRewindStopsAtArrival(game, CdStagePayload.R12A);
            }
        }
    }

    private static void jumpThroughRing(CdFlowHarness game) {
        var flags = game.level().flags();
        for (int i = 0; i < 25 && !flags.specialStage; i++) {
            game.step(CdFlowHarness.RIGHT, CdFlowHarness.A, false);
        }
        assertTrue(flags.specialStage && flags.ctrlLocked && flags.scrollLock);
    }

    private static int resultsRows() {
        return GameServices.level().getObjectManager().activeObjectsOfType(CdResults.class).size();
    }

    private static void recordSourceHistory(CdFlowHarness game) {
        game.newGame();
        game.until(() -> !game.row().ctrlLocked() && !game.row().fading(), 900, 0);
        game.idle(HISTORY_FRAMES);
        var source = controller(game);
        assertTrue(source != null && source.currentFrame() > source.earliestAvailableFrame(),
                "Palmtree Panic act 1 Present must have rewindable history");
    }

    private static void assertHeldRewindStopsAtArrival(CdFlowHarness game, CdStagePayload destination) {
        game.until(() -> game.loop.getCurrentGameMode() == GameMode.LEVEL
                && game.level() != null && game.level().payload() == destination
                && !game.row().ctrlLocked() && !game.row().fading()
                && controller(game) != null, 2400, 0);
        var arrival = state(game);
        assertEquals(0, controller(game).earliestAvailableFrame(), "the destination timeline starts at zero");

        game.idle(HISTORY_FRAMES);
        assertTrue(controller(game).currentFrame() > arrival.rewindFrame(), "the destination records new history");

        var input = game.loop.getInputHandler();
        input.handleKeyEvent(GLFW_KEY_F10, GLFW_PRESS);
        try {
            game.idle(controller(game).currentFrame());
            var floor = state(game);
            game.idle(HISTORY_FRAMES);
            assertEquals(new StageState(0, destination, floor.time(), floor.x(), floor.y(), floor.rings(),
                            arrival.timeTravel()),
                    state(game), "holding rewind past the floor leaves the destination at its start");
        } finally {
            input.handleKeyEvent(GLFW_KEY_F10, GLFW_RELEASE);
        }
    }

    private static RewindController controller(CdFlowHarness game) {
        return SessionManager.getCurrentGameplayMode().getRewindController();
    }

    private static StageState state(CdFlowHarness game) {
        var row = game.row();
        return new StageState(controller(game).currentFrame(), row.payload(), row.time(),
                row.x(), row.y(), row.rings(), game.timeTravel().capture());
    }

    private record StageState(int rewindFrame, CdStagePayload payload, long time, int x, int y, int rings,
                              CdTimeTravel.Snapshot timeTravel) { }
}

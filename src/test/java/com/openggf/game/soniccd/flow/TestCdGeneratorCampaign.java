package com.openggf.game.soniccd.flow;

import com.openggf.game.CanonicalAnimation;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.backupram.CdBackupRamHost;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.common.CdRobotGenerator;
import com.openggf.game.soniccd.program.CdProgramFlow;
import com.openggf.game.soniccd.program.CdProgramRequest;
import com.openggf.game.soniccd.program.CdSceneCoordinator;
import com.openggf.game.soniccd.program.CdStageExit;
import com.openggf.game.soniccd.player.CdAnimationIds;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Load the boss through the running program, including both signposts and results sequences. */
@Tag("exhaustive-audit")
class TestCdGeneratorCampaign {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    @AfterEach
    void reset() { TestEnvironment.resetAll(); }

    @Test
    void destroyingBothPastGeneratorsLeadsToTheGoodFutureBoss(@TempDir Path save) throws Exception {
        try (var game = campaign(save)) {
            game.newGame();
            playable(game, CdStagePayload.R11A);
            clearAct(game, CdStagePayload.R11A, CdStagePayload.R11B, CdStagePayload.R11C);
            playable(game, CdStagePayload.R12A);
            assertEquals(1, game.timeTravel().goodFutureFlags(), "act 1 credited");
            assertFalse(game.timeTravel().goodFuture(), "act 2 has its own generator");
            clearAct(game, CdStagePayload.R12A, CdStagePayload.R12B, CdStagePayload.R12C);
            playable(game, CdStagePayload.R13C);
            assertEquals(3, game.timeTravel().goodFutureFlags(), "both acts credited");
            assertTrue(game.level().flags().goodFuture);

            // Enter at the boss results callback. IPX must write the zone credit with the next zone.
            CdStageExit.actCleared(GameServices.level().getObjectManager().getObjectServices());
            assertEquals(1, game.scenes.flow().goodFutures());
        }
        try (var game = campaign(save)) {
            var flow = game.scenes.flow();
            assertEquals(1, flow.goodFutures(), "Good Future read from the saved game");
            var request = (CdProgramRequest.Stage) flow.titleExited(CdProgramFlow.EXIT_LOAD_GAME);
            assertEquals(CdStagePayload.R31A, request.payload());
            assertEquals(1, flow.goodFutures());
        }
    }

    @Test
    void goalClearsArmedTimePost(@TempDir Path save) throws Exception {
        try (var game = campaign(save)) {
            game.newGame();
            playable(game, CdStagePayload.R11A);
            var goal = game.level().getObjects().stream().filter(o -> o.objectId() == 0x16)
                    .findFirst().orElseThrow();
            game.place(goal.x() - 32, goal.y(), goal.x() - 160, goal.y() - 112);
            game.timeTravel().touchTimePost(true);
            game.idle(2);
            assertEquals(-1, game.timeTravel().warpDirection());
            game.pokePosition(goal.x(), goal.y(), goal.x() - 160, goal.y() - 112);
            game.idle(1);
            assertEquals(0, game.timeTravel().warpDirection());
            assertEquals(0, game.timeTravel().warpTimer());
            assertFalse(game.timeTravel().starsActive());
        }
    }

    private static CdFlowHarness campaign(Path save) throws Exception {
        return new CdFlowHarness(DISC.borrow(), module -> module.getGameService(CdSceneCoordinator.class)
                .attachBackupRamHost(CdBackupRamHost.durable(save), 0));
    }

    private static void clearAct(CdFlowHarness game, CdStagePayload present, CdStagePayload past, CdStagePayload future) {
        warp(game, true, past);
        var time = game.timeTravel();
        var spawn = game.level().getObjects().stream().filter(o -> o.objectId() == 0x2D)
                .findFirst().orElseThrow();
        game.place(spawn.x() - 0x80, spawn.y(), spawn.x() - 160, spawn.y() - 112);
        game.idle(2);
        var generator = GameServices.level().getObjectManager().activeObjectsOfType(CdRobotGenerator.class)
                .stream().findFirst().orElseThrow();
        assertFalse(time.goodFuture());
        assertEquals(0xFA, generator.getCollisionFlags());
        int score = game.row().score();
        var sonic = game.player();
        for (int i = 0; i < 30 && !time.goodFuture(); i++) {
            sonic.setCentreX((short) generator.getX());
            sonic.setCentreY((short) generator.getY());
            sonic.setAir(true);
            sonic.setRolling(true);
            sonic.setAnimationId(CdAnimationIds.resolve(sonic, CanonicalAnimation.ROLL));
            game.idle(1);
        }
        assertTrue(time.goodFuture(), "the rolling hit must reach the campaign");
        game.idle(45);
        assertEquals(score + 1500, game.row().score(), "one award per generator");
        warp(game, false, present);
        assertTrue(time.goodFuture());
        warp(game, false, future);
        assertTrue(game.level().flags().goodFuture);
        var post = game.level().getObjects().stream().filter(o -> o.objectId() == 0x17).findFirst().orElseThrow();

        game.place(post.x() - 0x40, post.y(), post.x() - 0xE0, post.y() - 0x60);
        game.until(() -> game.row().timerPaused(), 480, CdFlowHarness.RIGHT);
    }

    @Test
    void rememberedMonitorReturnsAsShell(@TempDir Path save) throws Exception {
        try (var game = campaign(save)) {
            game.newGame();
            playable(game, CdStagePayload.R11A);
            var objects = GameServices.level().getObjectManager();
            var type = com.openggf.game.soniccd.objects.common.CdMonitor.class;
            game.place(0x950, 0x4A0, 0x8B0, 0x430);
            game.idle(2);
            var box = objects.activeObjectsOfType(type).stream()
                    .filter(o -> o.getX() == 0x99A).findFirst().orElseThrow();
            assertEquals(0x46, box.getCollisionFlags());
            com.openggf.level.objects.ObjectLifetimeOps.markSpawnRemembered(objects, box.getSpawn());
            game.place(0xBA0, 0x400, 0xB00, 0x390);
            game.idle(3);
            assertFalse(objects.activeObjectsOfType(type).contains(box));
            game.place(0x950, 0x4A0, 0x8B0, 0x430);
            game.idle(2);
            var shell = objects.activeObjectsOfType(type).stream()
                    .filter(o -> o.getX() == 0x99A).findFirst().orElseThrow();
            assertEquals(0, shell.getCollisionFlags());
            assertEquals(0x11, shell.mapFrame());
        }
    }

    private static void warp(CdFlowHarness game, boolean past, CdStagePayload target) {
        // As in TestCdStageLoadRewind, start in open air and advance the post timer.
        // The live warp, destination choice, fade and program load must still run.
        game.place(0x1200, 0xB0, 0x1160, 0x69);
        var player = game.player();
        player.setAir(true);
        player.setRolling(false);
        player.setYSpeed((short) 0);
        player.setXSpeed((short) 0x600);
        player.setGSpeed((short) 0x600);
        var time = game.timeTravel();
        time.touchTimePost(past);
        game.until(() -> time.warpTimer() != 0, 4, CdFlowHarness.RIGHT);
        for (int n = 0; n < 210 && time.warpTimer() < 210; n++) time.vIntTick(false);
        assertTrue(time.warpTimer() >= 210);
        playable(game, target);
    }

    @Test
    void firstRampLocksReturnAtCameraThreshold(@TempDir Path save) throws Exception {
        try (var game = campaign(save)) {
            game.newGame();
            playable(game, CdStagePayload.R11A);
            var camera = GameServices.camera();
            game.place(0x8DF, 0x280, 0x83F, 0x210);
            game.idle(1);
            assertEquals(0, camera.getMinX());
            game.pokePosition(0x8E0, 0x280, 0x840, 0x210);
            game.idle(1);
            assertEquals(0x820, camera.getMinX());
            assertEquals(0x820, camera.getMinXTarget());
            camera.setMinX((short) 0x830);
            game.pokePosition(0x8E0, 0x280, 0x840, 0x210);
            game.idle(1);
            assertEquals(0x830, camera.getMinX());
        }
    }

    private static void playable(CdFlowHarness game, CdStagePayload target) {
        game.until(() -> game.loop.getCurrentGameMode() == GameMode.LEVEL && game.level() != null
                && game.level().payload() == target && !game.row().ctrlLocked() && !game.row().fading(), 3000, 0);

    }
}

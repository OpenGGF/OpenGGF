package com.openggf.game.soniccd.objects.common;

import com.openggf.game.CanonicalAnimation;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.player.CdAnimationIds;
import com.openggf.game.soniccd.timetravel.CdTimeTravel;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The past robot generator's hit is campaign progress: {@code move.b #1,goodFuture} writes the IPX byte
 * (Robot Generator/Main.asm:102; Main CPU Variables.inc:119) that a death reload and a warp keep
 * (Level/Main.asm:19-26). The results object credits that byte (Results/Main.asm:331-340). Palmtree Panic act 1 Past (R11B) on the USA disc.
 */
class TestCdRobotGeneratorProgress {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    private static final int GENERATOR_ID = 0x2D;

    @Test
    void generatorHitAndItsStageFlagFollowRewindAndDeathReload() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R11B);
            var sonic = GameServices.camera().getFocusedSprite();
            var time = CdTimeTravel.of(sonic.currentGameModule());
            assertFalse(time.goodFuture());
            assertFalse(level().flags().goodFuture);

            CdRobotGenerator generator = approachGenerator(runner, sonic);
            assertEquals(2, generator.routine(), "a past generator without the good future is active");
            assertEquals(0xFA, generator.getCollisionFlags());

            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            GameServices.level().getObjectManager().setRewindInPlaceRestoreEnabledForTest(false);
            var beforeHit = rewind.capture();
            hit(runner, sonic, generator);
            assertTrue(time.goodFuture(), "the hit writes the campaign goodFuture owner");
            assertTrue(level().flags().goodFuture, "and the stage's mirror for its other readers");
            var afterHit = rewind.capture();

            // A destructive restore before the hit clears the owner; the restored generator is live and hittable again.
            rewind.restore(beforeHit);
            assertFalse(time.goodFuture(), "restore before the hit");
            assertFalse(level().flags().goodFuture, "restore the stage flag before the hit");
            generator = liveGenerator();
            assertEquals(2, generator.routine());
            hit(runner, sonic, generator);
            assertTrue(time.goodFuture(), "the restored generator is hit again");
            rewind.restore(beforeHit);
            rewind.restore(afterHit);
            assertTrue(time.goodFuture(), "restore after the hit");
            assertTrue(level().flags().goodFuture, "restore the stage flag after the hit");

            // Death reload: LevelStart keeps goodFuture; the generator starts withered and inactive.
            GameServices.level().restartCurrentLevelAfterDeath();
            settle(runner);
            assertTrue(time.goodFuture(), "a death keeps the hit");
            assertTrue(level().flags().goodFuture, "the reloaded stage mirrors the owner");
            assertWithered(approachGenerator(runner, sonic));
        }
    }

    @Test
    void generatorShowsTheWreckWithoutLeavingTheArea() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R11B);
            var sonic = GameServices.camera().getFocusedSprite();
            var generator = approachGenerator(runner, sonic);
            hit(runner, sonic, generator);
            var requests = new java.util.ArrayList<Integer>();
            GameServices.audio().setRequestObserver((kind, id) -> requests.add(id));
            try {
                runner.stepIdleFrames(1);
                assertTrue(requests.contains(0x9E), "first scheduled explosion");
                runner.stepIdleFrames(47);
                assertEquals(6, generator.routine());
                assertFalse(requests.contains(0xD9));
                runner.stepIdleFrames(1);
                assertEquals(0, generator.routine());
                assertEquals(7, generator.mapFrame());
                assertEquals(generator.getSpawn().y(), generator.getY());
                runner.stepIdleFrames(1);
                assertTrue(generator == liveGenerator(), "the same object reinitializes");
                assertEquals(2, generator.routine());
                assertWithered(generator);
                assertEquals(1L, requests.stream().filter(id -> id == 0xD9).count());
            } finally {
                GameServices.audio().setRequestObserver(null);
            }
        }
    }

    @Test
    void allTimeStonesForceTheGoodFutureAtLevelStart() {
        var time = new CdTimeTravel(() -> false, () -> CdTimeTravel.ALL_TIME_STONES);
        time.levelStart(CdStagePayload.R11B);
        assertTrue(time.goodFuture(), "Level/Main.asm:22-26");
        var timeAttack = new CdTimeTravel(() -> true, () -> CdTimeTravel.ALL_TIME_STONES);
        timeAttack.levelStart(CdStagePayload.R11B);
        assertFalse(timeAttack.goodFuture(), "not in Time Attack (Level/Main.asm:24-25)");
    }

    private static void assertWithered(CdRobotGenerator generator) {
        // ObjRobotGenerator_Init: frame (goodFuture ? 0 : 2) + past, no collision (Robot Generator/Main.asm:69-85).
        assertEquals(1, generator.mapFrame(), "good-future past frame");
        assertEquals(0, generator.getCollisionFlags(), "inactive");
    }

    private static void hit(HeadlessTestRunner runner, AbstractPlayableSprite sonic, CdRobotGenerator generator) {
        for (int i = 0; i < 30 && generator.routine() == 2; i++) {
            sonic.setCentreX((short) generator.getX());
            sonic.setCentreY((short) generator.getY());
            sonic.setAir(true);
            sonic.setRolling(true);
            sonic.setAnimationId(CdAnimationIds.resolve(sonic, CanonicalAnimation.ROLL));
            runner.stepIdleFrames(1);
        }
        assertEquals(4, generator.routine(), "a rolling touch destroys the generator");
    }

    private static CdRobotGenerator approachGenerator(HeadlessTestRunner runner, AbstractPlayableSprite sonic) {
        ObjectSpawn spawn = level().getObjects().stream().filter(o -> o.objectId() == GENERATOR_ID)
                .findFirst().orElseThrow();
        sonic.setCentreX((short) (spawn.x() - 0x80));
        sonic.setCentreY((short) spawn.y());
        var camera = GameServices.camera();
        camera.updatePosition(true);
        GameServices.level().getObjectManager().reset(camera.getX());
        runner.stepIdleFrames(2);
        return liveGenerator();
    }

    private static CdRobotGenerator liveGenerator() {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(o -> o instanceof CdRobotGenerator && !o.isDestroyed()).map(CdRobotGenerator.class::cast)
                .findFirst().orElseThrow();
    }

    private static void settle(HeadlessTestRunner runner) {
        for (int i = 0; i < 240 && level().flags().ctrlLocked; i++) runner.stepIdleFrames(1);
    }

    private static CdLevel level() {
        return (CdLevel) GameServices.level().getCurrentLevel();
    }

    private static HeadlessTestRunner bootStage(HeadlessGameBoot boot, CdDiscDataSource disc, CdStagePayload payload)
            throws Exception {
        boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                SonicCdZoneRegistry.actIndex(payload));
        var runner = new HeadlessTestRunner(GameServices.camera().getFocusedSprite());
        settle(runner);
        return runner;
    }
}

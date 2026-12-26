package com.openggf.game.soniccd.objects;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.objects.ccz.CczIntroSpikes;
import com.openggf.game.soniccd.objects.ccz.CczPocket;
import com.openggf.game.soniccd.objects.common.CdCheckpoint;
import com.openggf.game.soniccd.objects.common.CdTimeStars;
import com.openggf.game.soniccd.timetravel.CdTimeTravel;
import com.openggf.game.soniccd.objects.shared.ObjSpikeChain;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Behavioral rewind-restore checks for dynamic Sonic CD children across forced destructive restores:
 * CczIntroSpikes shards (R31A), CdCheckpoint$Ball (R11A), CczPocket$Child (R32A), and ObjSpikeChain$Ball (R62A/C/D).
 */
class TestCdChildRestoreFidelity {
    @Test
    void introSpikeShardsRestoreMotionCollisionAndExpiry() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R31A);
            var sonic = GameServices.camera().getFocusedSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var amySpawn = level.getObjects().stream().filter(o -> o.objectId() == 0x32).findFirst().orElseThrow();
            moveTo(sonic, amySpawn.x() + 0x10, sonic.getCentreY());
            runner.stepIdleFrames(1);
            // Amy runs to X $3C0 and summons Metal Sonic, who flies across and shatters the $30 barriers.
            sonic.setCentreX((short) 0x400);
            for (int i = 0; i < 900 && shards().isEmpty(); i++) runner.stepIdleFrames(1);
            assertFalse(shards().isEmpty(), "Metal Sonic shattered an intro spike barrier into shards");

            Supplier<String> state = () -> active(CczIntroSpikes.class).stream()
                    .map(s -> s.getSlotIndex() + ":" + s.shardType() + ":" + s.routine() + ":"
                            + s.xPosition() + "." + s.xSubpixel() + "," + s.yPosition() + "." + s.ySubpixel()
                            + ":" + s.mapFrame() + ":" + s.lifetime() + ":" + s.getCollisionFlags())
                    .sorted().toList().toString();
            String before = state.get();
            assertRestoresAlike(runner, state, 24);
            assertNotEquals(before, state.get(), "shards move and age after restore");

            // IntroSpikesSetMotion sets lifetime $78 (objects/r3/intro.asm:725); restored shards must expire.
            for (int i = 0; i < 160 && !shards().isEmpty(); i++) runner.stepIdleFrames(1);
            assertTrue(shards().isEmpty(), "all restored shards expired");
        }
    }

    @Test
    void timeStarsKeepTheirFourTrailsDuringWarpAcceleration() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R51A);
            var sonic = GameServices.camera().getFocusedSprite();
            var travel = CdTimeTravel.of(sonic.currentGameModule());
            travel.touchTimePost(true);
            sonic.setGSpeed((short) 0x800);
            sonic.setXSpeed((short) 0x800);
            runner.stepIdleFrames(6);
            assertTrue(travel.starsActive());
            assertEquals(List.of(5, 6, 7, 8), active(CdTimeStars.class).stream()
                    .map(CdTimeStars::animation).sorted().toList());
            assertEquals(List.of(12, 13, 14, 15), active(CdTimeStars.class).stream()
                    .map(CdTimeStars::getSlotIndex).sorted().toList());
            Supplier<String> stars = () -> active(CdTimeStars.class).stream()
                    .map(s -> s.getSlotIndex() + ":" + s.animation() + ":" + s.mappingFrame()
                            + "@" + s.getX() + "," + s.getY()).sorted().toList().toString();
            String start = stars.get();
            assertRestoresAlike(runner, stars, 12);
            assertNotEquals(start, stars.get());
            assertEquals(4, active(CdTimeStars.class).size());
        }
    }

    @Test
    void checkpointBallRestoresLinkSpinAndAnimation() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R11A);
            var sonic = GameServices.camera().getFocusedSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var postSpawn = level.getObjects().stream().filter(o -> o.objectId() == 0x13).findFirst().orElseThrow();
            moveTo(sonic, postSpawn.x() - 0x40, postSpawn.y());
            runner.stepIdleFrames(2);
            assertFalse(active(CdCheckpoint.Ball.class).isEmpty(), "checkpoint post spawned its ball");

            Supplier<String> state = () -> active(CdCheckpoint.Ball.class).stream()
                    .map(b -> b.getSlotIndex() + ":" + b.active() + ":" + b.spun() + ":" + b.angle()
                            + ":" + b.getX() + "," + b.getY() + ":" + b.mapFrame())
                    .sorted().toList().toString();

            // 1) Unactivated restore preserves parent link so touching the post afterwards spins the ball.
            assertRestoresAlike(runner, state, 8);
            var requests = new ArrayList<Integer>();
            GameServices.audio().setRequestObserver((kind, id) -> requests.add(id));
            try {
                sonic.setCentreX((short) postSpawn.x());
                sonic.setCentreY((short) postSpawn.y());
                for (int i = 0; i < 20 && active(CdCheckpoint.Ball.class).stream().noneMatch(CdCheckpoint.Ball::active); i++) {
                    runner.stepIdleFrames(1);
                }
                assertTrue(active(CdCheckpoint.Ball.class).stream().anyMatch(CdCheckpoint.Ball::active),
                        "restored ball activates from its restored post");

                runner.stepIdleFrames(2);
                assertEquals(1L, requests.stream().filter(id -> id == 0xAE).count());
            } finally {
                GameServices.audio().setRequestObserver(null);
            }

            // 2) Mid-spin restore repeats the exact orbit and transition into animation.
            runner.stepIdleFrames(4);
            assertTrue(active(CdCheckpoint.Ball.class).stream().anyMatch(b -> b.active() && !b.spun()));
            assertRestoresAlike(runner, state, 32);

            // 3) Post-spin animation restore repeats exact frame timing via StageRewind.
            for (int i = 0; i < 40 && active(CdCheckpoint.Ball.class).stream().noneMatch(CdCheckpoint.Ball::spun); i++) {
                runner.stepIdleFrames(1);
            }
            assertTrue(active(CdCheckpoint.Ball.class).stream().anyMatch(CdCheckpoint.Ball::spun));
            runner.stepIdleFrames(3);
            assertRestoresAlike(runner, state, 24);
        }
    }

    @Test
    void pocketChildRestoresCaptureReleaseAndExpiry() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R32A);
            var sonic = GameServices.camera().getFocusedSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var pocketSpawn = level.getObjects().stream()
                    .filter(o -> o.objectId() == 0x2F && CczPocket.isMachine(o.subtype()))
                    .findFirst().orElseThrow();
            moveTo(sonic, pocketSpawn.x(), pocketSpawn.y() - 0x20);
            runner.stepIdleFrames(2);
            // Drop into ObjPocket_CheckPlayer's Y window [-$18, -$08) with non-negative Y velocity.
            sonic.setCentreX((short) pocketSpawn.x());
            sonic.setCentreY((short) (pocketSpawn.y() - 0x10));
            sonic.setAir(true);
            sonic.setYSpeed((short) 0x100);
            for (int i = 0; i < 30 && active(CczPocket.Child.class).isEmpty(); i++) runner.stepIdleFrames(1);
            assertFalse(active(CczPocket.Child.class).isEmpty(), "pocket spawned its glass-front child");
            assertTrue(sonic.isHidden() && sonic.isObjectControlled());

            // Child's CczObject.animator cursor is owned by CczObject's pending StageRewind; verify ownership,
            // routine progression, prize awards, player release and child expiry here.
            Supplier<String> state = () -> active(CczPocket.class).stream()
                    .map(p -> p.getSlotIndex() + ":" + p.routine() + ":" + p.timer() + ":" + p.prizes()
                            + ":" + p.caught() + ":" + p.mapFrame())
                    .sorted().toList()
                    + " " + active(CczPocket.Child.class).stream()
                    .map(c -> c.getSlotIndex() + ":" + c.routine() + ":" + c.xPosition() + "," + c.yPosition())
                    .sorted().toList()
                    + " " + sonic.isHidden() + ":" + sonic.isObjectControlled();

            assertRestoresAlike(runner, state, 120);
            assertFalse(sonic.isHidden(), "pocket released and unhid player after restore");
            assertFalse(sonic.isObjectControlled(), "pocket released player control after restore");
            assertTrue(active(CczPocket.Child.class).isEmpty(), "restored pocket child expired via finish()");
        }
    }

    @Test
    void spikeChainBallsRestoreRotationCollisionAndParentDespawn() throws Exception {
        verifySpikeChain(CdStagePayload.R62A, 5);
        verifySpikeChain(CdStagePayload.R62C, 6);
        verifySpikeChain(CdStagePayload.R62D, 6);
    }

    private static void verifySpikeChain(CdStagePayload payload, int expectedBalls) throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, payload);
            var sonic = GameServices.camera().getFocusedSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var chainSpawn = level.getObjects().stream().filter(o -> o.objectId() == 0x2D).findFirst().orElseThrow();
            moveTo(sonic, chainSpawn.x() - 0x60, chainSpawn.y());
            runner.stepIdleFrames(3);

            var chain = active(ObjSpikeChain.class).stream()
                    .filter(c -> c.getSpawn().x() == chainSpawn.x() && c.getSpawn().y() == chainSpawn.y())
                    .findFirst().orElseThrow();
            assertEquals(expectedBalls, chain.balls().size(), payload + " ball count");
            assertTrue(chain.balls().stream().allMatch(b -> b.getCollisionFlags() == 0xB9),
                    payload + " hurt collision flags");

            Supplier<String> state = () -> active(ObjSpikeChain.Ball.class).stream()
                    .map(b -> b.getSlotIndex() + ":" + b.getX() + "," + b.getY() + ":" + b.getCollisionFlags())
                    .sorted().toList().toString();
            String atCapture = state.get();
            assertRestoresAlike(runner, state, 24);
            assertNotEquals(atCapture, state.get(), payload + " balls kept rotating after restore");

            // Move camera far past CheckObjectDespawn range so the parent despawns; restored balls must expire.
            int farX = Math.max(0x100, chainSpawn.x() - 0x600);
            if (Math.abs(farX - chainSpawn.x()) < 0x400) farX = chainSpawn.x() + 0x600;
            sonic.setCentreX((short) farX);
            GameServices.camera().updatePosition(true);
            runner.stepIdleFrames(4);
            assertTrue(active(ObjSpikeChain.class).stream()
                            .noneMatch(c -> c.getSpawn().x() == chainSpawn.x() && c.getSpawn().y() == chainSpawn.y()),
                    payload + " parent despawned");
            assertTrue(active(ObjSpikeChain.Ball.class).stream()
                            .noneMatch(b -> b.getSpawn().x() == chainSpawn.x() && b.getSpawn().y() == chainSpawn.y()),
                    payload + " restored balls expired with despawned parent");
        }
    }

    private static List<CczIntroSpikes> shards() {
        return active(CczIntroSpikes.class).stream().filter(s -> s.shardType() > 0).toList();
    }

    /** Capture, run, restore twice destructively: each restored run repeats the first frame for frame. */
    private static void assertRestoresAlike(HeadlessTestRunner runner, Supplier<String> state, int frames) {
        var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        GameServices.level().getObjectManager().setRewindInPlaceRestoreEnabledForTest(false);
        String atCapture = state.get();
        var snapshot = rewind.capture();
        List<String> first = run(runner, state, frames);
        for (int pass = 1; pass <= 2; pass++) {
            rewind.restore(snapshot);
            assertEquals(atCapture, state.get(), "restore " + pass);
            assertEquals(first, run(runner, state, frames), "run after restore " + pass);
        }
    }

    private static List<String> run(HeadlessTestRunner runner, Supplier<String> state, int frames) {
        var states = new ArrayList<String>(frames);
        for (int i = 0; i < frames; i++) {
            runner.stepIdleFrames(1);
            states.add(state.get());
        }
        return states;
    }

    private static <T extends ObjectInstance> List<T> active(Class<T> type) {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(o -> type.isInstance(o) && !o.isDestroyed()).map(type::cast).toList();
    }

    private static void moveTo(AbstractPlayableSprite sonic, int x, int y) {
        sonic.setCentreX((short) x);
        sonic.setCentreY((short) y);
        var camera = GameServices.camera();
        camera.updatePosition(true);
        GameServices.level().getObjectManager().reset(camera.getX());
    }

    private static HeadlessTestRunner bootStage(HeadlessGameBoot boot, CdDiscDataSource disc, CdStagePayload payload)
            throws Exception {
        boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                SonicCdZoneRegistry.actIndex(payload));
        var sonic = GameServices.camera().getFocusedSprite();
        var level = (CdLevel) GameServices.level().getCurrentLevel();
        var runner = new HeadlessTestRunner(sonic);
        for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);
        return runner;
    }
}

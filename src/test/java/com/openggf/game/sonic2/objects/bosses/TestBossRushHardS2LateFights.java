package com.openggf.game.sonic2.objects.bosses;

import com.openggf.camera.Camera;
import com.openggf.game.GameRng;
import com.openggf.game.GameStateManager;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.sonic2.audio.Sonic2Sfx;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.SingletonResetExtension;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mockStatic;

/** Owner-level contacts and motion. The hosted route and its retries run separately. */
@ExtendWith(SingletonResetExtension.class)
class TestBossRushHardS2LateFights {
    private final List<Integer> sounds = new ArrayList<>();
    private final TestObjectServices services = new TestObjectServices() {
        private final ObjectRenderManager render = new ObjectRenderManager(null);

        @Override public void playSfx(int soundId) { sounds.add(soundId); }
        @Override public ObjectRenderManager renderManager() { return render; }
    };
    private ObjectManager objects;
    private AbstractPlayableSprite player;
    private int frame;

    private void enter(boolean hard, boolean tails, int playerX) {
        player = tails ? new Tails("tails", (short) 0, (short) 0) : new Sonic("sonic", (short) 0, (short) 0);
        NativePositionOps.writeXPosResetSubpixel(player, playerX);
        var policy = GameplayRunPolicy.isolatedAct();
        services.withCamera(new Camera()).withGameState(new GameStateManager())
                .withRng(new GameRng(GameRng.Flavour.S1_S2))
                .withRunPolicy(hard ? policy.withHardBosses() : policy).withIsolatedObjectManager();
        objects = services.objectManager();
        objects.reset(0);
    }

    private void tick(AbstractBossInstance boss) {
        boss.update(++frame, player);
    }

    private int until(AbstractBossInstance boss, int limit, BooleanSupplier done) {
        int start = frame;
        while (!done.getAsBoolean() && frame - start < limit) tick(boss);
        assertTrue(done.getAsBoolean(), () -> "Timeout at " + frame + " with " + boss.hitsRemaining()
                + " HP in " + boss.getState().routine + "/" + boss.getState().routineSecondary);
        return frame - start;
    }

    private void hit(AbstractBossInstance boss) {
        assertTrue(boss.acceptsPlayerAttack());
        int before = boss.hitsRemaining();
        boss.onPlayerAttack(player, null);
        boss.setServices(services); // re-admission must never refill a live owner
        assertFalse(boss.acceptsPlayerAttack());
        boss.onPlayerAttack(player, null);
        assertEquals(before - 1, boss.hitsRemaining(), "the second touch cannot bypass recovery");
    }

    @ParameterizedTest
    @CsvSource({"false, false", "true, false", "true, true"})
    void oilOceanRetractsBeforeTheMarkedBeamAndSurfacesAgain(boolean hard, boolean tails) {
        enter(hard, tails, 0x28C0);
        services.camera().setMaxX((short) 0x28C0);
        var boss = objects.createDynamicObject(() -> new Sonic2OOZBossInstance(
                new ObjectSpawn(0x2940, 0x2D0, Sonic2ObjectIds.OOZ_BOSS, 0, 0, false, 0)));
        var state = boss.getState();
        BooleanSupplier surface = () -> boss.getBossSubtypeForTesting() == 2
                && state.routineSecondary == 4 && boss.acceptsPlayerAttack();
        until(boss, 160, surface);
        assertEquals(hard ? 10 : 8, boss.hitsRemaining());
        hit(boss);
        until(boss, 180, () -> boss.getBossSubtypeForTesting() == 6);
        int chain = until(boss, 260, () -> boss.getBossSubtypeForTesting() == 4);
        assertEquals(hard ? 244 : 255, chain);
        assertFalse(boss.acceptsPlayerAttack());
        boss.onPlayerAttack(player, null);
        assertEquals(hard ? 9 : 7, boss.hitsRemaining(), "the chain and gun cannot take submarine damage");
        if (!hard) return;

        for (int i = 0; i < 8; i++) {
            until(boss, 1600, surface);
            hit(boss);
            tick(boss);
        }
        assertEquals(1, boss.hitsRemaining());
        assertEquals(24, sounds.stream().filter(s -> s == Sonic2Sfx.LASER_BURST.id).count());
        until(boss, 340, () -> sounds.contains(Sonic2Sfx.SPIKES_MOVE.id));
        int crest = boss.getY();
        until(boss, 65, () -> boss.getBossSubtypeForTesting() == 4);
        assertTrue(boss.getY() > crest && boss.getY() > 0x2D8, "the chain has disappeared into the oil");
        until(boss, 480, () -> sounds.contains(Sonic2Sfx.BEEP.id));
        int markedX = boss.getX();
        int markedY = boss.getY();
        NativePositionOps.writeXPosResetSubpixel(player, 0x29C0);
        for (int i = 0; i < 40; i++) {
            tick(boss);
            assertEquals(markedX, boss.getX());
            assertEquals(markedY, boss.getY());
        }
        var shot = objects.activeObjectsOfType(Sonic2OOZBossInstance.class).getLast();
        tick(shot);
        assertTrue(shot.getState().xVel < 0, "the locked shot ignores a late change of side");
        assertTrue(shot.getY() >= 0x250);
        // This shot and its waves occupy separate slots. Service them
        // alongside the gun until the far end of the platform clears.
        for (int i = 0; i < 100; i++) {
            tick(boss);
            for (var part : objects.activeObjectsOfType(Sonic2OOZBossInstance.class)) {
                if (!part.isDestroyed() && (part == shot || part.getBossSubtypeForTesting() == 8
                        && part.getState().routineSecondary == 4)) {
                    part.update(frame, player);
                }
            }
        }
        assertTrue(shot.isDestroyed());
        assertEquals(8, sounds.stream().filter(s -> s == Sonic2Sfx.LASER_FLOOR.id).count());
        assertTrue(objects.activeObjectsOfType(Sonic2OOZBossInstance.class).stream()
                .filter(part -> part.getBossSubtypeForTesting() == 8)
                .noneMatch(part -> part.getCollisionFlags() == 0x8B));
        until(boss, 500, surface);
        assertEquals(25, sounds.stream().filter(s -> s == Sonic2Sfx.LASER_BURST.id).count());
        hit(boss);
        tick(boss);
        assertTrue(boss.defeated());
        until(boss, 190, boss::hasRaisedBossDefeatedFlag);
        assertTrue(services.camera().getMaxX() > 0x28C0);
    }

    @ParameterizedTest
    @CsvSource({"false, false", "true, false", "true, true"})
    void metropolisBreaksSevenOrbsThenAcceptsHitsWithoutStoppingTheShip(boolean hard, boolean tails) {
        enter(hard, tails, 0x2B08);
        services.camera().setMaxX((short) 0x2AB0);
        var boss = objects.createDynamicObjectWithReservedSlot(() -> new Sonic2MTZBossInstance(
                new ObjectSpawn(0x2B50, 0x380, Sonic2ObjectIds.MTZ_BOSS, 0, 0, false, 0)));
        var orbs = objects.activeObjectsOfType(Sonic2MTZBossInstance.MTZBossOrb.class);
        assertEquals(7, orbs.size());
        assertEquals(hard ? 10 : 8, boss.hitsRemaining());
        // Orb 1 starts at angle $6C. Five full steps put it at $80
        // in Normal or $82 in Hard when displayed on pass six.
        for (int i = 0; i < 6; i++) tick(boss);
        assertEquals(hard ? -2 : 0, orbs.get(1).getX() - boss.getX());
        for (int i = 0; i < 7; i++) {
            until(boss, 330, () -> boss.getState().routine == 2);
            hit(boss);
            tick(boss);
            assertEquals(1, boss.getOrbBreakCount());
            var orb = orbs.get(i);
            assertEquals(0x87, orb.getCollisionFlags());
            until(boss, 64, () -> orb.getCollisionFlags() == 0xDA);
            orb.onPlayerAttack(player, null);
            until(boss, 4, orb::isDestroyed);
            assertEquals(0, boss.getOrbBreakCount());
        }
        until(boss, 100, () -> boss.getState().routine == 0xE);
        assertEquals(hard ? 3 : 1, boss.hitsRemaining());
        if (hard) {
            int approachVelocity = boss.getState().xVel;
            assertNotEquals(0, approachVelocity);
            hit(boss);
            tick(boss);
            assertEquals(approachVelocity, boss.getState().xVel);
            assertEquals(63, until(boss, 64, boss::acceptsPlayerAttack));
            hit(boss);
            until(boss, 350, () -> boss.getBossY() >= 0x4A0 && boss.getState().xVel != 0);
            assertTrue(sounds.contains(Sonic2Sfx.BEEP.id));
            var lasers = objects.activeObjectsOfType(Sonic2MTZBossInstance.MTZBossLaser.class);
            assertEquals(2, lasers.size());
            assertTrue(lasers.getFirst().getY() < lasers.getLast().getY());
            assertTrue(lasers.getLast().getY() < 0x490, "the low pass leaves a laser gap");
            until(boss, 145, () -> boss.getBossX() == 0x2B50);
            assertTrue(boss.getBossY() >= 0x4A0);
            assertEquals(0, boss.getOrbBreakCount());
        }
        hit(boss);
        tick(boss);
        assertTrue(boss.defeated());
        assertEquals(0x10, boss.getState().routine);
        until(boss, 250, () -> services.camera().getMaxX() > 0x2AB0);
    }

    @ParameterizedTest
    @CsvSource({"false, false", "true, false", "true, true"})
    void wingFortressSlidesThenLocksClearOfTheFirstAim(boolean hard, boolean tails) {
        enter(hard, tails, 0x2B80);
        var boss = objects.createDynamicObjectWithReservedSlot(() -> new Sonic2WFZBossInstance(
                new ObjectSpawn(0x2B80, 0x420, Sonic2ObjectIds.WFZ_BOSS, 0x92, 0, false, 0)));
        until(boss, 205, () -> boss.getCurrentRoutine() == 0x0A);
        assertEquals(hard ? 9 : 8, boss.hitsRemaining());
        assertEquals(hard ? 0x10D : 0x100, Math.abs(boss.getState().xVel));
        assertEquals(hard ? 101 : 113, until(boss, 120, () -> boss.getCurrentRoutine() == 0x0C));
        assertFalse(boss.acceptsPlayerAttack());
        until(boss, 65, boss::acceptsPlayerAttack);
        hit(boss);
        assertEquals(32, until(boss, 32, boss::acceptsPlayerAttack));
        if (!hard) return;

        for (int i = 0; i < 7; i++) {
            until(boss, 550, boss::acceptsPlayerAttack);
            hit(boss);
        }
        assertEquals(1, boss.hitsRemaining());
        until(boss, 640, () -> boss.getCurrentRoutine() == 0x20);
        assertTrue(sounds.contains(Sonic2Sfx.BEEP.id));
        int falseAim = boss.getX();
        assertTrue(boss.acceptsPlayerAttack());
        until(boss, 190, () -> boss.getCurrentRoutine() == 0x14);
        int lock = boss.getX();
        assertTrue(Math.abs(lock - falseAim) >= 0x60);
        // A moving top passes under the still hittable case before the
        // first damaging stage. No platform or underside collision is removed.
        var platforms = objects.activeObjectsOfType(Sonic2WFZBossInstance.WFZFloatingPlatform.class);
        assertEquals(3, platforms.size());
        tick(boss);
        var beam = objects.activeObjectsOfType(Sonic2WFZBossInstance.WFZLaser.class).getLast();
        until(boss, 155, () -> platforms.stream().anyMatch(p -> p.isTopSolidOnly() && p.isSolidFor(player)
                && Math.abs(p.getX() - lock) <= 16 && p.getY() - boss.getY() <= 120));
        assertTrue(boss.acceptsPlayerAttack());
        assertEquals(0, beam.getCollisionFlags());
        until(boss, 180, () -> boss.getCurrentRoutine() == 0x16);
        for (int i = 0; i < 64; i++) {
            tick(boss);
            assertEquals(lock, boss.getX());
            assertEquals(lock, beam.getX());
            assertNotEquals(0, beam.getCollisionFlags());
        }
        hit(boss);
        tick(boss);
        assertTrue(beam.isDestroyed());
        assertTrue(platforms.stream().allMatch(p -> p.isDestroyed()));
        assertEquals(240, until(boss, 240, boss::isDestroyed));
        assertEquals(0x720, services.camera().getMaxY());
        assertEquals(0x720, services.camera().getMaxYTarget());
    }

    @ParameterizedTest
    @CsvSource({"false, false", "true, false", "true, true"})
    void silverSonicPreservesBothEndpointsThroughTheLeapAndLowReturn(boolean hard, boolean tails) {
        enter(hard, tails, 0x2B0);
        services.camera().setX((short) 0x224);
        var boss = objects.createDynamicObjectWithReservedSlot(() -> new Sonic2MechaSonicInstance(
                new ObjectSpawn(0x348, 0xA0, Sonic2ObjectIds.MECHA_SONIC, 0x48, 0, false, 0)));
        var state = boss.getState();
        try (var floor = mockStatic(ObjectTerrainUtils.class)) {
            // Supply just the flat corridor. ObjAF performs its own descent,
            // jump, terrain snap and direction changes.
            floor.when(() -> ObjectTerrainUtils.checkFloorDist(anyInt(), anyInt(), anyInt()))
                    .thenAnswer(call -> new TerrainCheckResult(0x180 - call.<Integer>getArgument(1)
                            - call.<Integer>getArgument(2), (byte) 0, 1));
            until(boss, 330, boss::acceptsPlayerAttack);
            assertEquals(hard ? 10 : 8, boss.hitsRemaining());
            int ground = boss.getY();
            assertEquals(hard ? 90 : 100, until(boss, 105, () -> boss.getCurrentRoutine() == 0x0A));
            until(boss, 120, () -> state.xVel < 0);
            assertEquals(hard ? -2249 : -0x800, state.xVel);
            assertFalse(boss.acceptsPlayerAttack(), "a rolling ball is a hazard");
            until(boss, 70, () -> state.xVel == 0);
            assertEquals(0x244 << 16, state.xFixed);
            if (!hard) return;

            for (int i = 0; i < 9; i++) {
                until(boss, 480, boss::acceptsPlayerAttack);
                hit(boss);
            }
            assertEquals(1, boss.hitsRemaining());
            until(boss, 440, () -> state.yVel < 0);
            assertEquals(0x10, boss.getAttackSubRoutine());
            until(boss, 40, () -> boss.getY() <= ground - 75);
            until(boss, 70, () -> boss.getAttackSubRoutine() == 6);
            assertEquals(ground, boss.getY());
            int turn = boss.getX();
            assertTrue(turn == 0x244 || turn == 0x348);
            assertEquals(33, until(boss, 35, () -> state.xVel != 0), "the low return keeps its warning");
            assertFalse(boss.acceptsPlayerAttack());
            until(boss, 60, () -> state.xVel == 0);
            assertEquals(260, Math.abs(boss.getX() - turn));
            assertEquals(ground, boss.getY());
            assertTrue(objects.activeObjectsOfType(Sonic2MechaSonicInstance.MechaSonicSpikeball.class).isEmpty());
            until(boss, 100, boss::acceptsPlayerAttack);
            hit(boss);
            tick(boss);
            assertEquals(0xFF, boss.getDefeatTimer());
            tick(boss);
            assertEquals(0xFE, boss.getDefeatTimer());
            assertEquals(9, services.gameState().getCurrentBossId());
        }
    }

    @ParameterizedTest
    @CsvSource({"false, false", "true, false", "true, true"})
    void robotSharesHeadAndChestHealthAndCommitsToOneFinalLanding(boolean hard, boolean tails) {
        enter(hard, tails, 0x7A0);
        var boss = objects.createDynamicObjectWithReservedSlot(() -> new Sonic2DeathEggRobotInstance(
                new ObjectSpawn(0x840, 0x1C4, Sonic2ObjectIds.DEATH_EGG_ROBOT, 0, 0, false, 0)));
        var head = boss.getHead();
        assertEquals(0, head.getCollisionFlags());
        boss.setEggmanBoarded();
        until(boss, 380, boss::acceptsPlayerAttack);
        assertEquals(hard ? 14 : 12, boss.hitsRemaining(), "the rise must preserve Hard HP");
        assertNotEquals(0, head.getCollisionFlags());
        head.onPlayerAttack(player, null);
        boss.onPlayerAttack(player, null);
        assertEquals(hard ? 13 : 11, boss.hitsRemaining());
        assertEquals(0, head.getCollisionFlags());
        assertEquals(60, until(boss, 60, boss::acceptsPlayerAttack));
        int walkStart = boss.getX();
        int walkDuration = until(boss, 600, () -> boss.getBodyRoutine() == 0x0A);
        assertTrue(boss.getX() < walkStart);
        assertEquals(hard ? 528 : 585, walkDuration);
        if (!hard) return;

        for (int i = 0; i < 12; i++) {
            until(boss, 650, () -> boss.acceptsPlayerAttack() && boss.getY() >= 0x120);
            hit(boss);
            assertEquals(0, head.getCollisionFlags());
        }
        assertEquals(1, boss.hitsRemaining());
        until(boss, 750, () -> boss.getBodyRoutine() == 0x0A);
        tick(boss);
        assertEquals(2, boss.getCurrentAttack(), "select the marked jet stomp");
        until(boss, 420, () -> objects.activeObjectsOfType(Sonic2DeathEggRobotInstance.SensorChild.class)
                .stream().anyMatch(s -> !s.isDestroyed() && s.isLockOnActive()));
        var sensor = objects.activeObjectsOfType(Sonic2DeathEggRobotInstance.SensorChild.class)
                .stream().filter(s -> !s.isDestroyed()).findFirst().orElseThrow();
        int target = sensor.getX();
        assertEquals(0x7A0, target);
        NativePositionOps.writeXPosResetSubpixel(player, 0x820);
        for (int i = 0; i < 80; i++) {
            tick(boss);
            assertFalse(sensor.isDestroyed());
            assertEquals(target, sensor.getX());
        }
        tick(boss);
        assertTrue(sensor.isDestroyed());
        assertEquals(0, boss.getState().yVel, "the body reads the report on its following pass");
        tick(boss);
        assertEquals(target, boss.getX());
        assertEquals(0x800, boss.getState().yVel);
        until(boss, 116, () -> boss.getActionTimer() == 112);
        for (int i = 0; i < 100; i++) {
            tick(boss);
            assertTrue(boss.acceptsPlayerAttack());
            assertNotEquals(0, head.getCollisionFlags());
            assertTrue(boss.getChildComponents().stream().noneMatch(c ->
                    c instanceof Sonic2DeathEggRobotInstance.BombChild
                            || c instanceof Sonic2DeathEggRobotInstance.ForearmChild arm && arm.isPunching()));
        }
        until(boss, 20, () -> boss.getBodyRoutine() == 0x0A);
        tick(boss);
        assertNotEquals(2, boss.getCurrentAttack(), "a missed opening returns to the ground pattern");
        hit(boss);
        assertTrue(boss.defeated());
        assertTrue(services.gameState().isBossDefeatConfirmedThisStep());
        assertEquals(0, head.getCollisionFlags());
        assertEquals(0x0E, boss.getBodyRoutine());
    }
}

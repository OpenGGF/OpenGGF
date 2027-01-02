package com.openggf;

import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.objects.bosses.LbzEndBossInstance;
import com.openggf.game.sonic3k.objects.bosses.LbzEndBossInstance.LbzEndBossSpikeBallChild;
import com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss1Instance;
import com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss1Instance.MuzzleLaserChild;
import com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss1Instance.TurretSegmentChild;
import com.openggf.game.sonic3k.objects.bosses.LbzFinalBoss2Instance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.TouchResponseAttackable;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import openggf.bossrush.BossRushTestDriver;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

/** Assisted contact and handoff coverage. The runner is protected between contacts. */
@RequiresRom(SonicGame.SONIC_3K)
class TestBossRushHardS3kLaunchBaseRetry extends BossRushSceneFixture {
    @ParameterizedTest
    @CsvSource({"sonic,LBZ2,BEAM", "tails,LBZ2,BEAM", "knuckles,LBZ2K,BIGARM"})
    void bothFightsUseTheSameLevelWithTwoSeparateSplits(String runner, String first, String second)
            throws Exception {
        boot(false, List.of("s3k"));
        open(BossRushTestDriver.hard(runner, first, second));
        input.handleKeyEvent(right, GLFW_PRESS);
        until(driver::inFight, 4500, first);
        var source = GameServices.level();
        boolean knuckles = runner.equals("knuckles");
        if (knuckles) {
            beamRocket(true);
        } else {
            launcher();
        }
        until(() -> driver.splitIds().size() == 1, 100, "first defeat");
        assertEquals(List.of(first), driver.splitIds());
        assertFalse(driver.pitStopDueAfter(0));
        int stopped = loop.hostedRuns.hudTimeFrames();
        input.handleKeyEvent(right, GLFW_PRESS);
        for (int i = 0; i < 4500 && !(driver.currentEncounterId().equals(second) && driver.inFight()); i++) {
            assertEquals(stopped, loop.hostedRuns.hudTimeFrames(), "transfer is untimed");
            assertFalse(driver.restStopVisible());
            if (!knuckles && driver.currentEncounterId().equals(second)) {
                int frame = GameServices.level().getFrameCounter() % 83;
                input.handleKeyEvent(jump, frame >= 20 && frame < 64 ? GLFW_PRESS : GLFW_RELEASE);
            }
            advance();
        }
        input.handleKeyEvent(jump, GLFW_RELEASE);
        assertEquals(second, driver.currentEncounterId());
        assertTrue(driver.inFight());
        assertSame(source, GameServices.level());
        assertEquals(stopped, loop.hostedRuns.hudTimeFrames());
        if (knuckles) {
            bigArm();
        } else {
            beamRocket(false);
        }
        until(() -> driver.splitIds().size() == 2, 100, "second defeat");
        assertEquals(List.of(first, second), driver.splitIds());
        awaitVictoriousExit(first + " to " + second);
        assertTrue(driver.result().cleared());
        assertEquals(driver.result().totalFrames(), driver.splitFrames().stream().mapToInt(Integer::intValue).sum());
    }

    private void launcher() throws Exception {
        var boss = admitted(LbzEndBossInstance.class);
        until(() -> boss.getState().routine == 0x0A, 1500, "finish the rise");
        input.handleKeyEvent(right, GLFW_RELEASE);
        assertEquals(10, boss.getCollisionProperty());
        while (boss.getCollisionProperty() > 1) strike(boss);
        until(() -> boss.getState().routine == 0x0A && boss.getState().routineSecondary == 2,
                450, "double load");
        var platforms = boss.getPlatformChildrenForTests();
        assertFalse(platforms.isEmpty());
        var previous = List.copyOf(active(LbzEndBossSpikeBallChild.class));
        for (int i = 0; i < 32; i++) {
            assertEquals(0xC0, platforms.getFirst().getAngleForTests(), "keep the platform out");
            assertTrue(previous.containsAll(active(LbzEndBossSpikeBallChild.class)), "no early shot");
            advance();
        }
        var launched = active(LbzEndBossSpikeBallChild.class).stream()
                .filter(ball -> !previous.contains(ball)).toList();
        assertEquals(1, launched.size());
        var shot = launched.getFirst();
        assertEquals((shot.getRomSubtypeForTests() == 0 ? -0x600 : -0x400) * 21 / 20,
                shot.getXVelForTests());
        strike(boss);
    }

    private void beamRocket(boolean knuckles) throws Exception {
        var boss = admitted(LbzFinalBoss1Instance.class);
        until(() -> boss.getRoutine() == 4, 1500, "turret shuttle");
        input.handleKeyEvent(right, GLFW_RELEASE);
        assertEquals(knuckles ? 10 : 11, boss.getCollisionProperty());
        assertEquals(3, active(TurretSegmentChild.class).size());
        while (boss.getCollisionProperty() > 1) {
            strike(boss);
            until(() -> boss.getCollisionFlags() != 0, 40, "recoil and flash");
            int hp = boss.getCollisionProperty();
            assertEquals(hp > 5 ? 3 : hp > 1 ? 2 : 1, active(TurretSegmentChild.class).size());
        }
        assertEquals(0x0C, boss.getRoutine());
        until(() -> boss.getRoutine() == 0x0E, 180, "high sweep");
        assertEquals(knuckles ? 16 : 40, boss.getY() - GameServices.camera().getY());
        if (knuckles) {
            until(() -> active(MuzzleLaserChild.class).stream().anyMatch(MuzzleLaserChild::isFiredForTest),
                    85, "high warning followed by a live bolt");
            var shot = active(MuzzleLaserChild.class).stream()
                    .filter(MuzzleLaserChild::isFiredForTest).findFirst().orElseThrow();
            assertTrue(shot.getY() < GameServices.camera().getY() + 100);
            assertNotEquals(0, shot.getCollisionFlags());
        }
        until(() -> boss.getRoutine() == 0x12, 140, "exposed cockpit");
        assertEquals(knuckles ? 128 : 120, boss.getY() - GameServices.camera().getY());
        assertNotEquals(0, boss.getCollisionFlags());
        strike(boss);
    }

    private void bigArm() throws Exception {
        var boss = admitted(LbzFinalBoss2Instance.class);
        until(() -> boss.getCollisionFlags() != 0, 900, "arm graph ready");
        input.handleKeyEvent(right, GLFW_RELEASE);
        assertEquals(9, boss.getCollisionProperty());
        while (boss.getCollisionProperty() > 1) strike(boss);
        until(() -> boss.getRoutineForTest() == 0x2C, 1200, "high pass");
        assertEquals(0x326, Math.abs(boss.getXVelocityForTest()));
        until(() -> boss.getRoutineForTest() == 0x2E, 100, "high pause");
        assertEquals(48, boss.getY() - GameServices.camera().getY());
        assertEquals(0, boss.getXVelocityForTest());
        until(() -> boss.getRoutineForTest() == 0x30, 70, "low grab");
        assertEquals(128, boss.getY() - GameServices.camera().getY());
        until(() -> boss.getRoutineForTest() == 0x32, 80, "missed grab");
        assertFalse(boss.isGrabActiveForTest());
        assertEquals(0, boss.getXVelocityForTest());
        assertNotEquals(0, boss.getCollisionFlags());
        strike(boss);
    }

    private <T extends ObjectInstance & TouchResponseAttackable & TouchResponseProvider> void strike(T boss)
            throws Exception {
        until(() -> {
            var camera = GameServices.camera();
            int x = boss.getX() - camera.getX();
            int y = boss.getY() - camera.getY();
            return boss.getCollisionFlags() != 0 && x >= 16 && x <= 304 && y >= 16 && y <= 176;
        }, 2200, "live target on screen");
        int hp = boss.getCollisionProperty();
        duringObjectPass(() -> {
            boss.onPlayerAttack(player(), null);
            boss.onPlayerAttack(player(), null);
        });
        until(() -> boss.getCollisionProperty() < hp, 4, "native hit");
        assertEquals(hp - 1, boss.getCollisionProperty(), "a second contact during flash cannot score");
        assertEquals(0, boss.getCollisionFlags());
    }

    private <T extends ObjectInstance> T admitted(Class<T> type) throws Exception {
        until(() -> !active(type).isEmpty(), 1500, type.getSimpleName());
        return active(type).getFirst();
    }

    private <T extends ObjectInstance> List<T> active(Class<T> type) {
        return GameServices.level().getObjectManager().activeObjectsOfType(type);
    }

    private void until(BooleanSupplier ready, int budget, String phase) throws Exception {
        while (!ready.getAsBoolean() && budget-- > 0) advance();
        assertTrue(ready.getAsBoolean(), () -> driver.currentEncounterId() + " stalled at " + phase);
    }

    private void advance() throws Exception {
        player().setInvulnerableFrames(180);
        tick();
        assertFalse(player().getDead());
        assertNull(driver.ended);
        assertEquals(1, driver.loads);
        assertEquals(0, driver.handle.playerRings());
    }
}

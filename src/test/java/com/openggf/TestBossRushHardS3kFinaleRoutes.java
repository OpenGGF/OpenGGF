package com.openggf;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.objects.DdzEndBossObjectInstance;
import com.openggf.game.sonic3k.objects.LateIslandContacts;
import com.openggf.game.sonic3k.objects.bosses.SszMechaSonicObjectInstance;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import openggf.bossrush.BossRushTestDriver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.function.BooleanSupplier;

import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

/** Scripted contacts with a protected ground runner. Doomsday keeps live flight and ring drain. */
@RequiresRom(SonicGame.SONIC_3K)
class TestBossRushHardS3kFinaleRoutes extends BossRushSceneFixture {
    @ParameterizedTest
    @CsvSource({"sonic,SSZE,10", "knuckles,SSZK,9"})
    void mechaRecoversOnTheFloorAndKnucklesContinuesThroughSuper(String runner, String id, int hits)
            throws Exception {
        boolean linked = id.equals("SSZK");
        boot(false, List.of("s3k"));
        open(linked ? BossRushTestDriver.hard(runner, id, "SUPER") : BossRushTestDriver.hard(runner, id));
        approachRoom(id);
        var source = GameServices.level();
        var boss = source.getObjectManager().activeObjectsOfType(SszMechaSonicObjectInstance.class).getFirst();
        steerStop(0);
        until(() -> !player().isObjectControlled(), 600, "release the runner");
        assertEquals(hits, boss.getCollisionProperty());
        while (boss.getCollisionProperty() > 1) strike(boss);
        if (linked) {
            until(() -> boss.routineForTest() == 0x1E && boss.xVelForTest() == 0 && boss.yVelForTest() > 0,
                    1500, "brake above the pound");
        } else {
            until(() -> boss.routineForTest() == 0x1E && boss.yVelForTest() == -0x680,
                    1500, "high dive");
            until(() -> boss.routineForTest() == 0x24, 180, "low return pass");
        }
        until(() -> boss.routineForTest() == 0x2A, 180, "standing recovery");
        int floor = boss.getY();
        for (int i = 0; i < 24; i++) {
            assertEquals(floor, boss.getY());
            assertEquals(0x23, boss.getCollisionFlags());
            groundStep();
        }
        strike(boss);
        until(() -> driver.splitIds().size() == 1, 60, "first defeat");
        assertEquals(List.of(id), driver.splitIds());
        if (linked) {
            int stopped = loop.hostedRuns.hudTimeFrames();
            approachRoom("SUPER");
            assertSame(source, GameServices.level());
            assertSame(boss, source.getObjectManager().activeObjectsOfType(SszMechaSonicObjectInstance.class).getFirst());
            assertEquals(stopped, loop.hostedRuns.hudTimeFrames());
            assertEquals(8, boss.getCollisionProperty());
            steerStop(0);
            while (boss.getCollisionProperty() > 1) strike(boss);
            until(() -> boss.routineForTest() == 0x10 && boss.timerForTest() == 0x17 && boss.xVelForTest() == 0,
                    3000, "one last powered pass");
            assertNotEquals(0, boss.getCollisionFlags() & 0x80);
            until(() -> boss.routineForTest() == 0x30, 180, "exhausted landing");
            assertEquals(0, boss.getCollisionFlags() & 0x80);
            strike(boss);
            until(() -> driver.splitIds().size() == 2, 60, "second defeat");
            assertEquals(List.of(id, "SUPER"), driver.splitIds());
        }
        awaitVictoriousExit(id);
        assertTrue(driver.result().cleared());
    }

    private void strike(SszMechaSonicObjectInstance boss) throws Exception {
        int hits = boss.getCollisionProperty();
        for (int i = 0; i < 3_000 && hits == boss.getCollisionProperty(); i++) {
            if (vulnerable(boss)) {
                duringObjectPass(() -> {
                    if (vulnerable(boss)) boss.onPlayerAttack(player(), null);
                });
            }
            groundStep();
        }
        assertEquals(hits - 1, boss.getCollisionProperty(),
                () -> "no opening at " + hits + " HP, routine " + boss.routineForTest());
    }

    private static boolean vulnerable(SszMechaSonicObjectInstance boss) {
        int flags = boss.getCollisionFlags();
        var camera = GameServices.camera();
        int x = boss.getX() - camera.getX(), y = boss.getY() - camera.getY();
        return flags != 0 && (flags & 0x80) == 0 && x >= 12 && x < camera.getWidth() - 12
                && y >= 16 && y < camera.getHeight();
    }

    @Test
    void tailsEndsAtTheEscapeShipWithTheSameLevelAndTwoSplits() throws Exception {
        boot(false, List.of("s3k"));
        open(BossRushTestDriver.hard("tails", "GIANT", "CHASE"));
        var source = GameServices.level();
        for (String id : List.of("GIANT", "CHASE")) {
            approachRoom(id);
            assertSame(source, GameServices.level());
            for (int n = 0; n < 6_000 && !driver.step.bossDefeated(); n++) {
                for (var object : source.getObjectManager().getActiveObjects()) {
                    if (LateIslandContacts.available(object, GameServices.camera())) {
                        duringObjectPass(() -> LateIslandContacts.drive(object, player()));
                        break;
                    }
                }
                groundStep();
            }
            assertTrue(driver.step.bossDefeated(), id);
        }
        awaitVictoriousExit("Tails finishes at the escape ship");
        assertEquals(List.of("GIANT", "CHASE"), driver.splitIds());
        assertTrue(driver.result().cleared());
    }

    @Test
    void sonicCanCatchTheCarrierOnTheLastLaneWithTheEntryFuel() throws Exception {
        boot(false, List.of("s3k"));
        open(BossRushTestDriver.hard("sonic", "DDZ"));
        assertEquals(50, driver.handle.playerRings());
        steerStop(INPUT_RIGHT);
        advanceUntil(driver::inFight, 900, "powered flight");
        assertTrue(player().isSuperSonic());
        int up = GameServices.configuration().getInt(SonicConfiguration.UP);
        int down = GameServices.configuration().getInt(SonicConfiguration.DOWN);
        boolean chasing = false;
        boolean drained = false;
        for (int i = 0; i < 4_500 && !driver.step.bossDefeated(); i++) {
            for (var boss : GameServices.level().getObjectManager().activeObjectsOfType(DdzEndBossObjectInstance.class)) {
                if (LateIslandContacts.firing(boss)) {
                    // Only the redirects are assisted. The carrier's contact
                    // box, thrust, recoil and depleted fuel run in production.
                    duringObjectPass(() -> {
                        for (var part : GameServices.level().getObjectManager().getActiveObjects()) {
                            if (LateIslandContacts.missileHit(part)) break;
                        }
                    });
                } else if (LateIslandContacts.chasing(boss)) {
                    chasing = true;
                    int dy = boss.getY() + 0x40 - player().getCentreY();
                    input.handleKeyEvent(up, dy < -6 ? GLFW_PRESS : GLFW_RELEASE);
                    input.handleKeyEvent(down, dy > 6 ? GLFW_PRESS : GLFW_RELEASE);
                    steerStop(INPUT_RIGHT | (Math.abs(dy) <= 6 && (i & 1) == 0 ? INPUT_JUMP : 0));
                }
            }
            tick();
            drained |= driver.handle.playerRings() < 50;
            assertEquals(1, driver.loads);
            assertFalse(player().getDead());
        }
        assertTrue(chasing && drained);
        assertEquals(List.of("DDZ"), driver.splitIds());
        awaitVictoriousExit("Sonic finishes in flight");
        assertTrue(driver.result().cleared());
    }

    private void approachRoom(String id) throws Exception {
        for (int i = 0; i < 4_500 && !(id.equals(driver.currentEncounterId()) && driver.inFight()); i++) {
            boolean lift = id.equals("SSZK") && player().getCentreX() >= 0xF0 && i % 80 >= 8 && i % 80 < 58;
            steerStop(INPUT_RIGHT | (lift ? INPUT_JUMP : 0));
            groundStep();
        }
        assertEquals(id, driver.currentEncounterId());
        assertTrue(driver.inFight());
        steerStop(INPUT_RIGHT);
    }

    private void until(BooleanSupplier test, int limit, String phase) throws Exception {
        for (int i = 0; i < limit && !test.getAsBoolean(); i++) groundStep();
        assertTrue(test.getAsBoolean(), phase);
    }

    private void groundStep() throws Exception {
        player().setInvulnerableFrames(180);
        tick();
        assertEquals(1, driver.loads);
        assertFalse(player().getDead());
        assertFalse(driver.restStopVisible());
    }
}

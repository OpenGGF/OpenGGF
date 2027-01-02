package com.openggf;

import com.openggf.game.GameServices;
import com.openggf.game.sonic1.objects.bosses.Sonic1BossBlockInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1FZBossInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1SLZBossInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1ScrapEggmanInstance;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import openggf.bossrush.BossRushTestDriver;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.*;

/** Hosted Sonic 1 entrances, indirect hits and linked exits. */
@RequiresRom(SonicGame.SONIC_1)
class TestBossRushHardS1Routes extends BossRushClassicRoute {
    private void drive(int keys, int ticks) throws Exception {
        steerStop(keys);
        for (int i = 0; i < ticks; i++) tick();
    }

    @Test
    void wideSpringYardBuildsTheFloorBeforeTheRunnerArrives() throws Exception {
        screenWidth = 800;
        boot(false, List.of("s1"));
        open(BossRushTestDriver.hard("sonic", "SYZ"));
        drive(INPUT_RIGHT, 80);
        drive(0, 50);
        var blocks = GameServices.level().getObjectManager().activeObjectsOfType(Sonic1BossBlockInstance.class);
        assertFalse(blocks.isEmpty());
        assertNotNull(driver.activeArena());
        assertFalse(player().getDead());
        assertFalse(player().getAir());
        assertEquals(0x55E, player().getCentreY());
    }

    @Test
    void wideStarLightKeepsTheReturningBombUntilItHitsTheShip() throws Exception {
        screenWidth = 800;
        boot(false, List.of("s1"));
        open(BossRushTestDriver.hard("sonic", "SLZ"));
        drive(INPUT_RIGHT, 81);
        drive(0, 117);
        var ship = GameServices.level().getObjectManager().activeObjectsOfType(Sonic1SLZBossInstance.class).getFirst();
        assertEquals(10, ship.hitsRemaining());
        drive(INPUT_JUMP, 35);
        drive(0, 36);
        assertEquals(9, ship.hitsRemaining());
        assertFalse(player().getDead());
    }

    @Test
    void falseStepAndInitialButtonPressDoNotReleaseTheRunway() throws Exception {
        boot(false, List.of("s1"));
        open(BossRushTestDriver.hard("sonic", "SBZ", "FZ"));
        approach("SBZ");
        var eggman = GameServices.level().getObjectManager()
                .activeObjectsOfType(Sonic1ScrapEggmanInstance.class).getFirst();
        advanceUntil(() -> eggman.getX() < 0x2160, 300, "Eggman's first step");
        assertEquals(0x5A4, eggman.getY(), "the step precedes the jump");
        assertFalse(eggman.isSwitchPressed());
        assertTrue(driver.splitFrames().isEmpty());
        advanceUntil(eggman::isSwitchPressed, 140, "Eggman reaches the button");
        assertFalse(driver.step.bossDefeated());
        assertTrue(driver.splitFrames().isEmpty());
        advanceUntil(() -> driver.step.bossDefeated(), 4, "Eggman lands and signals the floor");
        assertEquals(0x59B, eggman.getY());
        assertEquals(List.of("SBZ"), driver.splitIds());
        depart("SBZ");
        approach("FZ");
        var objects = GameServices.level().getObjectManager();
        advanceUntil(() -> !objects.activeObjectsOfType(Sonic1FZBossInstance.class).isEmpty(), 180,
                "Final Zone controller appears");
        assertEquals(10, objects.activeObjectsOfType(Sonic1FZBossInstance.class).getFirst().hitsRemaining());
        assertEquals(List.of("SBZ"), driver.splitIds());
        assertEquals(1, driver.loads);
        assertEquals(0, driver.handle.playerRings());
        assertNull(driver.handle.playerShield());
    }
}

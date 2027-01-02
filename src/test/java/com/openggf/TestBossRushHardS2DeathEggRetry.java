package com.openggf;

import com.openggf.game.GameServices;
import com.openggf.game.sonic2.objects.bosses.Sonic2DeathEggRobotInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2MTZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2MechaSonicInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2OOZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2WFZBossInstance;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import openggf.bossrush.BossRushTestDriver;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Scripted contacts test the hosted handoffs, not controller-only clears. */
@RequiresRom(SonicGame.SONIC_2)
class TestBossRushHardS2DeathEggRetry extends BossRushClassicRoute {
    @ParameterizedTest
    @ValueSource(strings = {"sonic", "tails"})
    void lateArenasKeepHardAndRobotDeathRetriesSilverSonic(String runner) throws Exception {
        boot();
        open(BossRushTestDriver.hard(runner, "OOZ", "MTZ", "WFZ", "DEZ1", "DEZ2"));
        assertTrue(driver.ready.spec().policy().hardBosses());
        completeAndDepart("OOZ", Sonic2OOZBossInstance.class, 10);
        completeAndDepart("MTZ", Sonic2MTZBossInstance.class, 10);
        completeAndDepart("WFZ", Sonic2WFZBossInstance.class, 9);
        completeAndDepart("DEZ1", Sonic2MechaSonicInstance.class, 10);
        approach("DEZ2");
        assertEquals(List.of("OOZ", "MTZ", "WFZ", "DEZ1"), driver.splitIds());
        assertEquals(0, driver.handle.playerRings());
        killPlayer();
        int elapsed = loop.hostedRuns.hudTimeFrames();
        advanceUntil(() -> driver.loads == 2, 750, "retry the linked pair");
        assertEquals("DEZ1", driver.currentEncounterId());
        assertEquals(List.of("OOZ", "MTZ", "WFZ"), driver.splitIds());
        assertEquals(elapsed, loop.hostedRuns.hudTimeFrames());
        completeAndDepart("DEZ1", Sonic2MechaSonicInstance.class, 10);
        approach("DEZ2");
        checkOwner(Sonic2DeathEggRobotInstance.class, 14);
        resolve("DEZ2");
        awaitVictoriousExit("final robot defeat returns to results");
        assertEquals(List.of("OOZ", "MTZ", "WFZ", "DEZ1", "DEZ2"), driver.splitIds());
        assertEquals(1, driver.result().retries());
        assertTrue(driver.result().cleared());
    }

    private void completeAndDepart(String id, Class<? extends AbstractBossInstance> type, int hits) throws Exception {
        approach(id);
        checkOwner(type, hits);
        resolve(id);
        depart(id);
    }

    private void checkOwner(Class<? extends AbstractBossInstance> type, int hits) throws Exception {
        var objects = GameServices.level().getObjectManager();
        advanceUntil(() -> !objects.activeObjectsOfType(type).isEmpty(), 240, type.getSimpleName());
        assertEquals(hits, objects.activeObjectsOfType(type).getFirst().hitsRemaining());
        assertEquals(0, driver.handle.playerRings());
        assertNull(driver.handle.playerShield());
        assertFalse(driver.restStopVisible());
    }
}

package com.openggf;

import com.openggf.game.GameServices;
import com.openggf.game.sonic2.objects.bosses.Sonic2ARZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2CNZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2CPZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2HTZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2MCZBossInstance;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import openggf.bossrush.BossRushTestDriver;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Controller approaches to each cold arena. The separate full EHZ input run covers the drill car. */
@RequiresRom(SonicGame.SONIC_2)
class TestBossRushHardS2ArenaEntrances extends BossRushClassicRoute {
    private static Stream<Arguments> entries() {
        return Stream.of("sonic", "tails").flatMap(runner -> Stream.of(
                Arguments.of(runner, "CPZ", Sonic2CPZBossInstance.class),
                Arguments.of(runner, "ARZ", Sonic2ARZBossInstance.class),
                Arguments.of(runner, "CNZ", Sonic2CNZBossInstance.class),
                Arguments.of(runner, "HTZ", Sonic2HTZBossInstance.class),
                Arguments.of(runner, "MCZ", Sonic2MCZBossInstance.class)));
    }

    @ParameterizedTest(name = "{0} enters {1}")
    @MethodSource("entries")
    void reachesTheHardOwnerWithoutSupplies(String runner, String id, Class<? extends AbstractBossInstance> type)
            throws Exception {
        boot();
        open(BossRushTestDriver.hard(runner, id));
        approach(id);
        var objects = GameServices.level().getObjectManager();
        advanceUntil(() -> !objects.activeObjectsOfType(type).isEmpty(), 300, id + " boss spawns");
        assertEquals(10, objects.activeObjectsOfType(type).getFirst().hitsRemaining());
        assertEquals(0, driver.handle.playerRings());
        assertNull(driver.handle.playerShield());
        assertEquals(1, driver.loads);
        assertFalse(player().getDead());
        assertTrue(loop.hostedRuns.hudTimeFrames() > 0);
    }
}

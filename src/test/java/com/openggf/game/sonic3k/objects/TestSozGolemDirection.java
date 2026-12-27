package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestSozGolemDirection {
    @AfterEach
    void clearSession() {
        SessionManager.clear();
    }

    @Test
    void alignedPlayerDoesNotTurnALeftFacingGolem() throws ReflectiveOperationException {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_SOZ, 0).build();
        var player = fixture.sprite();
        var objects = GameServices.level().getObjectManager();
        var boss = ObjectConstructionContext.construct(objects.getObjectServices(),
                () -> new SozMinibossInstance(new ObjectSpawn(0x439D, 0x9F7, 0x97, 0, 0, false, 0)));
        boss.setServices(objects.getObjectServices());
        var phase = SozMinibossInstance.class.getDeclaredField("phase");
        phase.setAccessible(true);
        phase.setInt(boss, 2);
        var routine = SozMinibossInstance.class.getDeclaredField("routine");
        routine.setAccessible(true);
        routine.setInt(boss, 18);
        var timer = SozMinibossInstance.class.getDeclaredField("timer");
        timer.setAccessible(true);
        timer.setInt(boss, 0x60);
        player.setCentreX((short) boss.getX());
        boss.update(1, player);
        assertEquals(18, boss.routine());
        player.setCentreX((short) (boss.getX() + 1));
        boss.update(2, player);
        assertEquals(20, boss.routine());
    }
}

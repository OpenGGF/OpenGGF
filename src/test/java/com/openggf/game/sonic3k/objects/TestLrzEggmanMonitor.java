package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.LostRingObjectInstance;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestLrzEggmanMonitor {
    @AfterEach
    void clearSession() {
        SessionManager.clear();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void typeTwoAwardOnlyScattersWithoutAShield(boolean shield) {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_LRZ, 1).build();
        fixture.stepIdleFrames(1);
        var player = fixture.sprite();
        player.setRingCount(3);
        if (shield) player.giveShield(com.openggf.game.ShieldType.FIRE);
        var objects = GameServices.level().getObjectManager();
        var monitor = ObjectConstructionContext.construct(objects.getObjectServices(),
                () -> new Sonic3kMonitorObjectInstance(new ObjectSpawn(0x1050, 0x770, 1, 2, 0, true, 0x770)));
        monitor.setServices(objects.getObjectServices());
        monitor.applyPowerup(player);
        assertTrue(player.isHurt());
        assertFalse(player.getDead());
        assertFalse(player.hasShield());
        assertEquals(3, player.getRingCount());
        fixture.stepIdleFrames(1);
        assertEquals(shield ? 3 : 0, player.getRingCount());
        assertEquals(shield ? 0 : 3, objects.activeObjectsOfType(LostRingObjectInstance.class).size());
    }
}

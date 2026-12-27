package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.ShieldType;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestToxomisterCloudContacts {
    @AfterEach
    void clearSession() {
        SessionManager.clear();
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void fireShieldCannotAbsorbZeroRingDrain() {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_LRZ, 0).build();
        fixture.stepIdleFrames(1);
        var player = fixture.sprite();
        player.setRingCount(0);
        player.giveShield(ShieldType.FIRE);
        player.setAnimationId(0);
        var cloud = new ToxomisterCloudInstance(0xA8C, 0x924);
        cloud.setServices(GameServices.level().getObjectManager().getObjectServices());
        cloud.update(0, player);
        cloud.onTouchResponse(player, null, 1);
        cloud.update(1, player);
        assertEquals(8, cloud.routine());
        for (int tick = 2; tick <= 59; tick++) cloud.update(tick, player);
        assertFalse(player.getDead());
        assertTrue(player.hasShield());
        cloud.update(60, player);
        assertTrue(player.getDead());
        assertFalse(player.hasShield());
        assertEquals(-0x700, player.getYSpeed());
        assertTrue(cloud.puffsDispersing());
        assertTrue(cloud.shouldScatterPuffs(), "lethal drain sets the same scatter bit");
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void spinDashSignalsPuffsOneDispatchBeforeSlotRelease() {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_LRZ, 0).build();
        fixture.stepIdleFrames(1);
        var player = fixture.sprite();
        var cloud = new ToxomisterCloudInstance(0xA8C, 0x924);
        var objects = GameServices.level().getObjectManager();
        objects.addDynamicObject(cloud);
        cloud.update(0, player);
        player.setAnimationId(0);
        cloud.onTouchResponse(player, null, 1);
        cloud.update(1, player);
        assertEquals(8, cloud.routine());
        player.setAnimationId(9);
        cloud.update(2, player);
        assertTrue(cloud.puffsDispersing());
        assertFalse(cloud.isDestroyed());
        cloud.update(3, player);
        assertTrue(cloud.isDestroyed());
    }

    @Test
    void firstDispatchLeavesBothWaitsIntact() {
        var cloud = new ToxomisterCloudInstance(0xA8C, 0x924);
        var puff = new ToxomisterPuffInstance(12, 4, 4);
        puff.attachTo(cloud);
        cloud.update(1, null);
        puff.update(1, null);
        assertEquals(0x6F, cloud.timer());
        assertFalse(puff.open());
        puff.update(2, null);
        assertTrue(puff.open());
        for (int tick = 2; tick <= 112; tick++) cloud.update(tick, null);
        assertEquals(2, cloud.routine());
        assertEquals(0, cloud.timer());
        cloud.update(113, null);
        assertEquals(4, cloud.routine());
    }
}

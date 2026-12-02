package com.openggf.game.sonic2.objects.badniks;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.objects.TouchResponseProfile;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestNebulaBadnikInstance {
    @Test
    void nebulaUsesOwnDeleteBehindScreenInsteadOfManagerOutOfRange() {
        NebulaBadnikInstance nebula = new NebulaBadnikInstance(
                new ObjectSpawn(0x0560, 0x0070, 0x99, 0x12, 0, false, 0));

        assertTrue(nebula.isPersistent());
    }

    @Test
    void keepsCollisionSizeWhenTheBodyCrossesTheScreenTop() {
        var nebula = new NebulaBadnikInstance(
                new ObjectSpawn(0x0560, 0x000F, 0x99, 0x12, 0, false, 0));

        assertEquals(0x06, nebula.getCollisionFlags());
    }

    @Test
    void bombAllocatesAfterTheNebulaEvenWithFreeEarlierSlots() throws Exception {
        var services = new TestObjectServices().withIsolatedObjectManager();
        var nebula = new NebulaBadnikInstance(
                new ObjectSpawn(0x0560, 0x0070, 0x99, 0x12, 0, false, 0));
        nebula.setServices(services);
        nebula.setSlotIndex(40);
        var dropBomb = NebulaBadnikInstance.class.getDeclaredMethod("dropBomb");
        dropBomb.setAccessible(true);
        dropBomb.invoke(nebula);

        var bomb = services.objectManager().getActiveObjects().stream()
                .filter(BadnikProjectileInstance.class::isInstance)
                .map(BadnikProjectileInstance.class::cast).findFirst().orElseThrow();
        assertEquals(41, bomb.getSlotIndex());
        assertEquals(0, bomb.getCollisionFlags());
    }

    @Test
    void bombMovesWithTheIncomingVelocityBeforeApplyingGravity() {
        var spawn = new ObjectSpawn(0x0100, 0x0080, 0x98, 0x14, 0, false, 0);
        var bomb = new BadnikProjectileInstance(spawn, BadnikProjectileInstance.ProjectileType.NEBULA_BOMB,
                spawn.x(), spawn.y(), 0, 0xE0, true, false);
        bomb.deferFirstMovementForLoadSubObjectInit();
        bomb.update(0, null);

        bomb.update(1, null);
        assertEquals(0x0080, bomb.getY());
        bomb.update(2, null);
        assertEquals(0x0081, bomb.getY());
    }

    @Test
    void exposesStandardEnemyTouchResponseProfileWhileKeepingDynamicFlags() {
        NebulaBadnikInstance nebula = new NebulaBadnikInstance(
                new ObjectSpawn(0x0560, 0x0070, 0x99, 0x12, 0, false, 0));

        assertEquals(TouchResponseProfile.standardEnemy(), nebula.getTouchResponseProfile());
        assertEquals(0x06, nebula.getCollisionFlags());
    }
}

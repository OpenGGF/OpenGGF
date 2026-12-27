package com.openggf.game.sonic2.objects.bosses;

import com.openggf.camera.Camera;
import com.openggf.game.sonic2.objects.bosses.Sonic2DeathEggRobotInstance.BombChild;
import com.openggf.game.sonic2.objects.bosses.Sonic2DeathEggRobotInstance.ForearmChild;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestDeathEggMotion {
    private final TestObjectServices services = new TestObjectServices()
            .withCamera(new Camera()).withIsolatedObjectManager();
    private final Sonic2DeathEggRobotInstance boss = services.objectManager().createDynamicObject(
            () -> new Sonic2DeathEggRobotInstance(new ObjectSpawn(160, 112, 0xC7, 0, 0, false, 0)));

    @Test
    void bombCarriesItsFractionAcrossARewind() {
        var objects = services.objectManager();
        var bomb = objects.createDynamicObject(() -> new BombChild(boss, 100, 120, 0x60, -0x800));
        for (int i = 1; i <= 5; i++) bomb.update(i, null);
        var rewind = objects.rewindSnapshottable();
        rewind.restore(rewind.capture());
        var restored = objects.activeObjectsOfType(BombChild.class).getFirst();
        assertNotSame(bomb, restored);
        for (int i = 6; i <= 8; i++) restored.update(i, null);
        assertEquals(103, restored.getX());
    }

    @Test
    void fallingForearmMovesOncePerTurn() {
        var arm = new ForearmChild(boss, "arm", 4, true);
        int x = arm.getX();
        arm.startFalling(0x100, 0);
        arm.update(10, null);
        arm.update(10, null);
        assertEquals(x + 1, arm.getX());
    }
}

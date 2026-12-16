package com.openggf.game.sonic1.objects;

import com.openggf.game.GameServices;
import com.openggf.game.sonic1.Sonic1SwitchManager;
import com.openggf.level.objects.ObjectManager;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Exercise the counter-based unload pass with the actual REV01 placements and moving children. */
@RequiresRom(SonicGame.SONIC_1)
class TestSonic1ObjectRetirement {
    // Sonic1ZoneRegistry progression indices.
    private static final int SYZ = 2;
    private static final int LZ = 3;
    private HeadlessTestFixture fixture;
    private ObjectManager objects;
    private int tick;

    private void loadWindow(int zone, int act, int cameraX) {
        fixture = HeadlessTestFixture.builder().withZoneAndAct(zone, act).build();
        objects = GameServices.level().getObjectManager();
        fixture.camera().setX((short) cameraX);
        objects.reset(cameraX);
        executeAt(cameraX);
    }

    private void executeAt(int cameraX) {
        fixture.camera().setX((short) cameraX);
        objects.update(cameraX, fixture.sprite(), List.of(), ++tick, false);
    }

    private List<Sonic1LZConveyorObjectInstance> platforms(int group) {
        return objects.getActiveObjects().stream()
                .filter(Sonic1LZConveyorObjectInstance.class::isInstance)
                .map(Sonic1LZConveyorObjectInstance.class::cast)
                .filter(platform -> platform.getSpawn().subtype() >> 4 == group)
                .toList();
    }

    @Test
    void labyrinthGroupRetiresTogetherWhileTheRightWheelRemains() {
        loadWindow(LZ, 0, 0x1000);
        executeAt(0x10FF);
        assertEquals(8, platforms(0).size());
        assertTrue(platforms(0).stream().anyMatch(platform -> platform.getX() == 0x10BE));
        var wheel = objects.getActiveObjects().stream()
                .filter(o -> o instanceof Sonic1LZConveyorObjectInstance
                        && o.getSpawn().subtype() == 0x7F && o.getX() == 0x10B1)
                .findFirst().orElseThrow();

        executeAt(0x1100); // group base $1070 is outside, the right leg and wheel are inside
        assertEquals(0, platforms(0).size());
        assertTrue(objects.getActiveObjects().contains(wheel));
        executeAt(0x1180);
        assertFalse(objects.getActiveObjects().contains(wheel));
    }

    @Test
    void labyrinthActThreeKeepsTheWholeWideConveyorForOneExtraChunk() {
        loadWindow(LZ, 2, 0xC80);
        executeAt(0xE00); // group base $D00 is one chunk behind the window
        assertEquals(12, platforms(4).size());
        executeAt(0xE80);
        assertEquals(0, platforms(4).size());
    }

    @Test
    void extendedLabyrinthDoorRetiresWhenItsOriginLeavesTheWindow() {
        loadWindow(LZ, 2, 0x680);
        executeAt(0x77F);
        var door = objects.getActiveObjects().stream()
                .filter(o -> o instanceof Sonic1FloatingBlockObjectInstance && o.getSpawn().subtype() == 0xF0)
                .findFirst().orElseThrow();
        assertEquals(0x740, door.getX());
        executeAt(0x780); // fb_origX = $6C0, visible position = $740
        assertFalse(objects.getActiveObjects().contains(door));
    }

    @Test
    void orbitingSpringYardBallRetiresWhenItsPivotLeavesTheWindow() {
        loadWindow(SYZ, 2, 0x1200);
        executeAt(0x12FF);
        var ball = objects.getActiveObjects().stream()
                .filter(o -> o instanceof Sonic1BigSpikedBallObjectInstance
                        && o.getX() >= 0x1280 && o.getX() < 0x1300)
                .findFirst().orElseThrow();
        executeAt(0x1300); // pivot $1278 is outside while the ball is on the right of its orbit
        assertFalse(objects.getActiveObjects().contains(ball));
    }

    @Test
    void movingSpringYardTunnelBlockContinuesOutsideTheWindow() {
        // Keep the $1B78 floor switch outside the window so the test owns its input.
        loadWindow(SYZ, 2, 0x1C00);
        var block = objects.getActiveObjects().stream()
                .filter(o -> o instanceof Sonic1FloatingBlockObjectInstance && o.getX() == 0x1BB8)
                .findFirst().orElseThrow();
        GameServices.module().getGameService(Sonic1SwitchManager.class).setBit(0xF, 0);
        executeAt(0x1C00);
        assertEquals(0x1BB9, block.getX());
        executeAt(0x1D00);
        assertTrue(objects.getActiveObjects().contains(block));
        assertEquals(0x1BBA, block.getX());
    }
}

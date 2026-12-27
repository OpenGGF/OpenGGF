package com.openggf.game.sonic1.objects;

import com.openggf.game.GameServices;
import com.openggf.game.sonic1.Sonic1SwitchManager;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TouchCategory;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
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
    void tenthBumperRewardSurvivesCameraReturn() {
        loadWindow(SYZ, 0, 0x400);
        var bumper = firstBumper();
        int initial = GameServices.gameState().getScore();
        bounce(bumper, 9);
        assertEquals(initial + 90, GameServices.gameState().getScore());
        leaveAndReturn(0x400, bumper);
        var returned = firstBumper();
        assertNotSame(bumper, returned);
        bounce(returned, 2);
        assertEquals(initial + 100, GameServices.gameState().getScore());
    }

    @Test
    void untrackedBumperPaysOnEveryHit() {
        loadWindow(SYZ, 0, 0x400);
        var bumper = objects.createDynamicObject(() -> new Sonic1BumperObjectInstance(
                new ObjectSpawn(0x480, 0xF0, 0x47, 0, 0, false, 0)));
        int initial = GameServices.gameState().getScore();
        bounce(bumper, 11);
        assertEquals(initial + 110, GameServices.gameState().getScore());
    }

    private void leaveAndReturn(int startX, ObjectInstance original) {
        for (int dx : new int[]{0x80, 0x100, 0x180, 0x200, 0x180, 0x100, 0x80, 0}) {
            fixture.camera().setX((short) (startX + dx));
            objects.postCameraPlacementUpdate(startX + dx);
            executeAt(startX + dx);
            if (dx == 0x200) assertFalse(objects.getActiveObjects().contains(original));
        }
    }

    private Sonic1BumperObjectInstance firstBumper() {
        return objects.activeObjectsOfType(Sonic1BumperObjectInstance.class).stream()
                .filter(b -> b.getX() == 0x480).findFirst().orElseThrow();
    }

    private void bounce(Sonic1BumperObjectInstance bumper, int hits) {
        var hit = new TouchResponseResult(0x17, 8, 8, TouchCategory.SPECIAL);
        for (int i = 0; i < hits; i++) {
            bumper.onTouchResponse(fixture.sprite(), hit, tick);
            bumper.update(++tick, fixture.sprite());
        }
    }

    @ParameterizedTest
    @CsvSource({"0,0xE0,0x608,0x1A0,32", "2,0xF0,0x6C0,0x570,64"})
    void labyrinthDoorsRememberBothEndsOfTheirTravel(int act, int subtype, int x, int y, int steps) {
        int cameraX = (x & ~0x7F) - 0x80;
        loadWindow(LZ, act, cameraX);
        var door = door(subtype);
        int closedX = door.getX(), closedY = door.getY();
        var switches = GameServices.module().getGameService(Sonic1SwitchManager.class);
        switches.setBit(0, 0);
        door.update(++tick, fixture.sprite());
        switches.clearBit(0, 0);
        for (int i = 0; i < steps; i++) door.update(++tick, fixture.sprite());
        assertEquals(x, door.getX());
        assertEquals(y, door.getY());

        leaveAndReturn(cameraX, door);
        var reopened = door(subtype);
        assertNotSame(door, reopened);
        assertEquals(x, reopened.getX());
        assertEquals(y, reopened.getY());

        var open = objects.rewindSnapshottable().capture();
        switches.setBit(0, 7);
        reopened.update(++tick, fixture.sprite());
        switches.clearBit(0, 7);
        for (int i = 0; i < steps; i++) reopened.update(++tick, fixture.sprite());
        leaveAndReturn(cameraX, reopened);
        assertEquals(closedX, door(subtype).getX());
        assertEquals(closedY, door(subtype).getY());

        objects.rewindSnapshottable().restore(open);
        leaveAndReturn(cameraX, door(subtype));
        assertEquals(x, door(subtype).getX());
        assertEquals(y, door(subtype).getY());
    }

    private Sonic1FloatingBlockObjectInstance door(int subtype) {
        return objects.activeObjectsOfType(Sonic1FloatingBlockObjectInstance.class).stream()
                .filter(d -> d.getSpawn().subtype() == subtype).findFirst().orElseThrow();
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

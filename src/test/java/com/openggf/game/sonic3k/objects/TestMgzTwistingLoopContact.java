package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.rules.GameRules;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestMgzTwistingLoopContact {
    @AfterEach
    void tearDown() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @Test
    void theSpiralReplacesTheOldContactAndBothExitsKeepItsSlotAcrossRewind() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        var sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sonic.setGameRulesForTest(GameRules.SONIC_3K);
        var camera = new Camera(SonicConfigurationService.createStandalone());
        camera.setFocusedSprite(sonic);
        var services = new TestObjectServices().withCamera(camera)
                .withGameModule(GameModuleRegistry.getCurrent()).withGameState(GameServices.gameState());
        var objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        objects.reset(0);
        var spring = objects.createDynamicObjectAtSlot(() -> new Sonic3kSpringObjectInstance(
                new ObjectSpawn(40, 64, Sonic3kObjectIds.SPRING, 0, 0, false, 0)), 6);
        var spiral = objects.createDynamicObjectAtSlot(() -> new MGZTwistingLoopObjectInstance(
                new ObjectSpawn(160, 80, Sonic3kObjectIds.MGZ_TWISTING_LOOP, 2, 0, false, 0)), 17);
        sonic.setCentreX((short) 168);
        sonic.setCentreY((short) 84);
        sonic.setGSpeed((short) 0xC00);
        sonic.setLatchedSolidObject(Sonic3kObjectIds.SPRING, spring);
        sonic.setAngle((byte) 0);
        spiral.update(20, sonic);
        assertFalse(sonic.isObjectControlled());
        assertEquals(spring.getSlotIndex(), sonic.getInteractSlotIndex());

        sonic.setAngle((byte) 0x40);
        spiral.update(21, sonic);
        assertTrue(sonic.isOnObject());
        assertTrue(sonic.isObjectControlled());
        assertEquals(spiral.getSlotIndex(), sonic.getInteractSlotIndex());
        assertSame(spiral, sonic.getLatchedSolidObjectInstance());

        var sprites = new SpriteManager();
        sprites.addSprite(sonic);
        var playerSnapshot = sonic.captureRewindState();
        var objectsSnapshot = objects.rewindSnapshottable().capture();
        for (int tick = 22; tick < 32 && sonic.isOnObject(); tick++) spiral.update(tick, sonic);
        assertFalse(sonic.isOnObject());
        assertFalse(sonic.isObjectControlled());
        assertEquals(17, sonic.getInteractSlotIndex());

        objects.rewindSnapshottable().restore(objectsSnapshot);
        sonic.restoreRewindState(playerSnapshot);
        sprites.refreshLatchedSolidObjectsAfterRewindRestore(objects);
        var restored = assertInstanceOf(MGZTwistingLoopObjectInstance.class,
                NativeSstSlotAccess.currentOwner(objects, 17));
        assertNotSame(spiral, restored);
        assertSame(restored, sonic.getLatchedSolidObjectInstance());
        sonic.setJumpInputPressed(true, true);
        restored.update(22, sonic);
        assertFalse(sonic.isOnObject());
        assertTrue(sonic.getAir());
        assertEquals(0x800, sonic.getXSpeed());
        assertEquals(-0x200, sonic.getYSpeed());
        assertEquals(17, sonic.getInteractSlotIndex());
    }
}

package com.openggf.game.sonic1.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.rules.GameRules;
import com.openggf.game.session.SessionManager;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.sonic1.Sonic1SwitchManager;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestS1MovingBlockHandoff {
    private TestablePlayableSprite sonic;
    private ObjectManager objects;

    @BeforeEach
    void openSession() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_1);
        sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sonic.setGameRulesForTest(GameRules.SONIC_1);
        var camera = new Camera(SonicConfigurationService.createStandalone());
        camera.setFocusedSprite(sonic);
        var services = new TestObjectServices() {
            @Override
            public <T> T gameService(Class<T> type) {
                return gameModule().getGameService(type);
            }
        }.withCamera(camera).withGameModule(GameModuleRegistry.getCurrent())
                .withGameState(GameServices.gameState()).withSolidExecutionRegistry(new DefaultSolidExecutionRegistry());
        objects = new ObjectManager(List.of(), new Sonic1ObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.reset(0);
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
        sonic.setWidth(20);
        sonic.setHeight(38);
    }

    @AfterEach
    void closeSession() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @Test
    void labyrinthRaftAcceptsARiderOnlyAfterTheSwitchTurn() {
        var raft = objects.createDynamicObjectAtSlot(() -> new Sonic1MovingBlockObjectInstance(
                new ObjectSpawn(128, 112, Sonic1ObjectIds.MOVING_BLOCK, 7, 0, false, 112)), 49);
        raft.refreshPostCameraRenderState();
        sonic.setCentreY((short) (112 - 8 - sonic.getYRadius()));
        sonic.setYSpeed((short) 0x100);
        sonic.setAir(true);
        step(1, 128);
        assertNull(objects.getRidingObject(sonic), "hidden raft");
        GameServices.module().getGameService(Sonic1SwitchManager.class).setBit(2, 0);
        step(2, 128);
        assertNull(objects.getRidingObject(sonic), "switch changes the type but skips PlatformObject");
        step(3, 128);
        assertSame(raft, objects.getRidingObject(sonic));
    }

    @Test
    void briefSwitchPressPreservesTheStompersFallSpeed() {
        var chain = objects.createDynamicObjectAtSlot(() -> new Sonic1ChainedStomperObjectInstance(
                new ObjectSpawn(128, 32, Sonic1ObjectIds.CHAINED_STOMPER, 0x80, 0, false, 32)), 35);
        var switches = GameServices.module().getGameService(Sonic1SwitchManager.class);
        switches.setBit(0, 0);
        for (int i = 1; i <= 16; i++) step(i, 240);
        switches.clearBit(0, 0);
        for (int i = 17; i <= 20; i++) step(i, 240);
        switches.setBit(0, 0);
        step(21, 240);
        assertEquals(32 + 106, chain.getY());
        switches.clearBit(0, 0);
        step(22, 240);
        // Four falling turns added 4 * $70 to the velocity. The half-pixel rise
        // keeps it, so the next turn advances from $6A20 to $6BE0.
        assertEquals(32 + 107, chain.getY());
    }

    @ParameterizedTest
    @CsvSource({"112, 140, 127, 112, 111", "144, 116, 128, 143, 144"})
    void earlierPushBlockKeepsTheRideUntilThePreviousPlatformRunsExitPlatform(
            int pushX, int landingX, int transferX, int insideX, int exitX) {
        var push = objects.createDynamicObjectAtSlot(() -> new Sonic1PushBlockObjectInstance(
                new ObjectSpawn(pushX, 120, Sonic1ObjectIds.PUSH_BLOCK, 0, 0, false, 120)), 35);
        var platform = objects.createDynamicObjectAtSlot(() -> new Sonic1MovingBlockObjectInstance(
                new ObjectSpawn(128, 112, Sonic1ObjectIds.MOVING_BLOCK, 0, 0, false, 112)), 49);
        push.refreshPostCameraRenderState();
        platform.refreshPostCameraRenderState();

        // The collision tops coincide although the centres are eight pixels apart.
        sonic.setCentreY((short) (112 - 8 - sonic.getYRadius()));
        sonic.setYSpeed((short) 0x100);
        sonic.setAir(true);
        step(1, landingX);
        assertSame(platform, objects.getRidingObject(sonic));

        step(2, transferX);
        assertSame(push, objects.getRidingObject(sonic));
        assertTrue(objects.hasObjectStandingBit(sonic, push));
        assertFalse(objects.hasObjectStandingBit(sonic, platform));
        step(3, insideX);
        assertSame(push, objects.getRidingObject(sonic));
        assertEquals(112 - 9 - sonic.getYRadius(), sonic.getCentreY());

        // The previous platform can still clear the player's flag. The
        // push block ran first, so its own bit lasts until its next turn.
        step(4, exitX);
        assertFalse(sonic.isOnObject());
        assertNull(objects.getRidingObject(sonic));
        assertTrue(objects.hasObjectStandingBit(sonic, push));
        sonic.setAir(true);
        sonic.setYSpeed((short) -0x100);
        step(5, exitX);
        assertFalse(objects.hasObjectStandingBit(sonic, push));
    }

    private void step(int tick, int x) {
        sonic.setCentreX((short) x);
        objects.update(0, sonic, List.of(), tick, false, true, false);
    }
}

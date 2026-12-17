package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.rules.GameRules;
import com.openggf.game.session.SessionManager;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

class TestSszBridgeLanding {
    private TestablePlayableSprite sonic;
    private TestablePlayableSprite tails;
    private ObjectManager objects;

    @BeforeEach
    void openSession() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sonic.setGameRulesForTest(GameRules.SONIC_3K);
        tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        tails.setGameRulesForTest(GameRules.SONIC_3K);
        tails.setCpuControlled(true);
        tails.setRenderFlagOnScreen(true);
        var camera = new Camera(SonicConfigurationService.createStandalone());
        camera.setFocusedSprite(sonic);
        var services = new TestObjectServices().withCamera(camera).withSidekicks(List.of(tails))
                .withGameModule(GameModuleRegistry.getCurrent())
                .withGameState(GameServices.gameState()).withSolidExecutionRegistry(new DefaultSolidExecutionRegistry());
        objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.reset(0);
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
    }

    @AfterEach
    void closeSession() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @ParameterizedTest
    @CsvSource({"0, true, false, 1", "0, false, true, -1", "0, true, true, 1", "0x80, true, true, 0"})
    void landingChoosesTheRetreatingEdgeOnTheContactTurn(
            int subtype, boolean leadLands, boolean partnerLands, int retreat) {
        var placement = new ObjectSpawn(128, 112, Sonic3kObjectIds.SSZ_COLLAPSING_BRIDGE,
                subtype, 0, false, 112);
        var bridge = objects.createDynamicObjectAtSlot(() -> new SszCollapsingBridgeObjectInstance(placement), 21);
        bridge.refreshPostCameraRenderState();
        if (leadLands) {
            land(sonic, 116);
        }
        if (partnerLands) {
            land(tails, 140);
        }

        tick(1);
        assertEquals(leadLands, objects.hasObjectStandingBit(sonic, bridge));
        assertEquals(partnerLands, objects.hasObjectStandingBit(tails, bridge));
        if (retreat == 0) {
            assertNull(NativeSstSlotAccess.currentOwner(objects, 22));
        } else {
            // loc_44CDE (sonic3k.asm:90222-90233) allocates toward the
            // standing player first. Each later slot takes its first turn now.
            for (int i = 0; i < 4; i++) {
                var part = assertInstanceOf(SszBridgeDebrisObjectInstance.class,
                        NativeSstSlotAccess.currentOwner(objects, 22 + i));
                assertEquals(128 + retreat * (16 * i - 24), part.getX());
                assertEquals(6 * (i + 1) - 1, part.hangDelayForTest());
            }
        }

        // loc_44D22 (sonic3k.asm:90242-90248) starts counting on the next call.
        for (int tick = 2; tick <= 6; tick++) {
            tick(tick);
            assertEquals(128, bridge.getX());
            assertEquals(32, bridge.getSolidParams().halfWidth());
        }
        tick(7);
        assertEquals(128 + 8 * retreat, bridge.getX());
        assertEquals(retreat == 0 ? 32 : 24, bridge.getSolidParams().halfWidth());
        assertEquals(leadLands ? 116 : 140, (leadLands ? sonic : tails).getCentreX());
    }

    private void land(TestablePlayableSprite rider, int x) {
        rider.setWidth(20);
        rider.setHeight(38);
        rider.setCentreX((short) x);
        rider.setCentreY((short) (112 - 9 - rider.getYRadius()));
        rider.setYSpeed((short) 0x100);
        rider.setAir(true);
    }

    private void tick(int tick) {
        objects.update(0, sonic, List.of(tails), tick, false, true, false);
    }
}

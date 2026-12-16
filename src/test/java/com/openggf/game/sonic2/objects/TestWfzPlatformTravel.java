package com.openggf.game.sonic2.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.rules.GameRules;
import com.openggf.game.session.SessionManager;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.SmallMetalPformObjectInstance.SmallMetalPformChildInstance;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestWfzPlatformTravel {
    private TestablePlayableSprite sonic;
    private ObjectManager objects;

    @BeforeEach
    void openSession() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_2);
        sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sonic.setGameRulesForTest(GameRules.SONIC_2);
        var camera = new Camera(SonicConfigurationService.createStandalone());
        camera.setFocusedSprite(sonic);
        var services = new TestObjectServices().withCamera(camera).withGameModule(GameModuleRegistry.getCurrent())
                .withGameState(GameServices.gameState()).withSolidExecutionRegistry(new DefaultSolidExecutionRegistry());
        objects = new ObjectManager(List.of(), new Sonic2ObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.reset(0);
        sonic.setWidth(20);
        sonic.setHeight(38);
    }

    @AfterEach
    void closeSession() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @ParameterizedTest
    @CsvSource({"0x7E, -1", "0x80, 1"})
    void visiblePlatformAndRiderUseTheSameHeightOnTheSameTurn(int subtype, int step) {
        var spawn = new ObjectSpawn(128, 112, Sonic2ObjectIds.SMALL_METAL_PFORM, subtype, 0, false, 112);
        objects.createDynamicObjectAtSlot(() -> new SmallMetalPformObjectInstance(spawn, "lift"), 21);

        // ObjBD_Init (s2.asm:80598-80601) installs the timer and returns.
        tick(1);
        assertNull(NativeSstSlotAccess.currentOwner(objects, 22));
        tick(2);
        var deck = assertInstanceOf(SmallMetalPformChildInstance.class, NativeSstSlotAccess.currentOwner(objects, 22));
        // Ani_objBD (s2.asm:80712-80717) displays each of three frames for four turns,
        // then advances the routine without moving on that turn.
        for (int tick = 3; tick <= 15; tick++) {
            tick(tick);
            assertEquals(112, deck.getY());
        }

        sonic.setCentreX((short) 128);
        sonic.setCentreY((short) (112 - 5 - sonic.getYRadius()));
        sonic.setAir(true);
        sonic.setYSpeed((short) 0x100);
        tick(16);
        assertEquals(112 + step, deck.getY());
        assertTrue(objects.hasObjectStandingBit(sonic, deck));
        // PlatformObject_ChkYRange (s2.asm:35968-35985) leaves a one-pixel
        // gap on landing. MvSonicOnPtfm (s2.asm:35641-35665) closes it on carry.
        assertEquals(deck.getY() - 6, sonic.getCentreY() + sonic.getYRadius());
        tick(17);
        assertEquals(112 + 2 * step, deck.getY());
        assertEquals(deck.getY() - 5, sonic.getCentreY() + sonic.getYRadius());
    }

    @ParameterizedTest
    @CsvSource({"0, -1, 104", "1, 1, 153"})
    void catapultReturnsOnLaunchAndKeepsTheFractionForTheNextTrip(
            int flags, int direction, int secondTripX) {
        var spawn = new ObjectSpawn(128, 112, Sonic2ObjectIds.SPEED_LAUNCHER, 2, flags, false, 112);
        var catapult = objects.createDynamicObjectAtSlot(
                () -> new SpeedLauncherObjectInstance(spawn, "launcher"), 21);
        landAtHome(1);
        tick(2);
        tick(3);
        assertEquals(direction < 0 ? 103 : 152, catapult.getX());
        tick(4);
        assertTrue(sonic.getAir());
        assertEquals(direction * 0xD00, sonic.getXSpeed());
        assertEquals(-0x400, sonic.getYSpeed());
        // loc_3C034 (s2.asm:80983-81000) launches at the far end and
        // loc_3C062 (s2.asm:81001-81020) immediately moves back by four.
        assertEquals(128 + 28 * direction, catapult.getX());
        tick(5);
        assertEquals(128 + 24 * direction, catapult.getX());
        for (int tick = 6; tick <= 13; tick++) {
            tick(tick);
        }
        assertEquals(128, catapult.getX());

        // The first three moves total 37.5 pixels. The half pixel survives
        // the word-only return and changes the second acceleration step.
        landAtHome(14);
        tick(15);
        tick(16);
        assertEquals(secondTripX, catapult.getX());
        assertEquals(secondTripX, sonic.getCentreX());
    }

    private void landAtHome(int tick) {
        sonic.setCentreX((short) 128);
        sonic.setCentreY((short) (112 - 17 - sonic.getYRadius()));
        sonic.setYSpeed((short) 0x100);
        sonic.setAir(true);
        tick(tick);
        assertTrue(sonic.isOnObject());
    }

    private void tick(int tick) {
        objects.update(0, sonic, List.of(), tick, false, true, false);
    }
}

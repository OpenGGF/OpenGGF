package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.rewind.RewindSnapshotDiff;
import com.openggf.game.session.SessionManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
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
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestMhzPulleyLiftObjectInstance {
    private static final int X = 0xC0, Y = 0x70;
    private static final int LEFT = X - 0x32, RIGHT = X + 0x32;

    @BeforeEach
    void openGameplaySession() {
        // Restoring either rider also restores its session-owned speed shoes timer.
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
    }

    @AfterEach
    void closeGameplaySession() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @Test
    void holdingDownChangesThePoseOnlyAfterCaptureOnAnUnextendedHandle() {
        var world = new World();
        world.placeLift(0x20);
        fall(world.lead, LEFT);
        fall(world.partner, RIGHT);
        world.lead.setDirectionalInputPressed(false, true, false, false);
        world.step();
        assertEquals(0x90, world.lead.getMappingFrame());
        assertEquals(0x90, world.partner.getMappingFrame());
        world.step();
        assertEquals(0x91, world.lead.getMappingFrame());
        assertEquals(0x90, world.partner.getMappingFrame());
        assertEquals(Y + 60, world.lead.getCentreY());
        world.step();
        assertEquals(Y + 64, world.lead.getCentreY());
    }

    @ParameterizedTest
    @CsvSource({"false,1,21,true", "false,1,22,false", "false,2,21,false",
            "true,2,21,true", "true,3,21,false"})
    void windOnlyMovesAFallingPlayerIntoRangeIfItRunsBeforeThatHandle(
            boolean right, int windSlotOffset, int initialDistance, boolean grabbed) {
        var world = new World();
        int handle = right ? RIGHT : LEFT;
        world.placeLift(0x20);
        // NativeGust runs the production Cluckoid pressure routine. At this distance
        // it pushes six pixels left, into the last included pixel (+15) or just outside.
        world.manager.addDynamicObjectAtSlot(new NativeGustObjectInstance(
                new ObjectSpawn(handle + 185, Y + 60, 0, 0, 0, false, 0)), 0x20 + windSlotOffset);
        fall(world.lead, handle + initialDistance);
        world.step();
        assertEquals(grabbed, world.lead.isObjectControlled());
        assertEquals(grabbed ? handle : handle + initialDistance - 6, world.lead.getCentreX());
        assertEquals(grabbed ? Y + 60 : Y + 54, world.lead.getCentreY());
        assertEquals(grabbed ? 0 : 0x500, world.lead.getYSpeed());
        assertEquals(0x4700, world.lead.getXSubpixelRaw());
        assertEquals(0xBA00, world.lead.getYSubpixelRaw());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void onlyAdmittedHandlesGrabAndTheirRidersSurviveRecreation(int freeAfterRoot) {
        var world = new World();
        world.placeLift(world.manager.getLastDynamicSlotExclusive() - 1 - freeAfterRoot);
        fall(world.lead, LEFT);
        fall(world.partner, RIGHT);
        world.step();
        assertEquals(freeAfterRoot >= 1, world.lead.isObjectControlled());
        assertEquals(freeAfterRoot == 2, world.partner.isObjectControlled());
        assertEquals(1 + freeAfterRoot, world.manager.getActiveObjects().size());

        world.lead.setDirectionalInputPressed(false, true, false, false);
        world.partner.setDirectionalInputPressed(false, true, false, false);
        world.step();
        var held = world.rewind.capture();
        var lead = world.lead.captureRewindState();
        var partner = world.partner.captureRewindState();
        var oldRoot = world.manager.activeObjectsOfType(MhzPulleyLiftObjectInstance.class).getFirst();
        int heldY = world.lead.getCentreY(), heldPartnerY = world.partner.getCentreY();
        world.step();
        var expected = world.rewind.capture();
        int leadY = world.lead.getCentreY(), partnerY = world.partner.getCentreY();
        assertEquals(heldY + (freeAfterRoot >= 1 ? 4 : 0), leadY);
        assertEquals(heldPartnerY + (freeAfterRoot == 2 ? 4 : 0), partnerY);
        world.manager.setRewindInPlaceRestoreEnabledForTest(false);
        world.manager.getActiveObjects().stream().toList().forEach(world.manager::removeDynamicObject);
        world.lead.restoreRewindState(lead);
        world.partner.restoreRewindState(partner);
        world.rewind.restore(held);
        assertNotSame(oldRoot, world.manager.activeObjectsOfType(MhzPulleyLiftObjectInstance.class).getFirst());
        assertEquals(1 + freeAfterRoot, world.manager.getActiveObjects().size());
        world.step();
        var replay = world.rewind.capture();
        assertEquals(expected.entries().keySet(), replay.entries().keySet());
        for (var key : expected.entries().keySet()) {
            var diff = RewindSnapshotDiff.diffKey(key, expected.get(key), replay.get(key));
            assertTrue(diff.isEmpty(), diff::toString);
        }
        assertEquals(leadY, world.lead.getCentreY());
        assertEquals(partnerY, world.partner.getCentreY());
        assertEquals(freeAfterRoot >= 1, world.lead.isObjectControlled());
        assertEquals(freeAfterRoot == 2, world.partner.isObjectControlled());
    }

    private static void fall(TestablePlayableSprite player, int x) {
        player.setCentreX((short) x);
        player.setCentreY((short) (Y + 54));
        player.setSubpixelRaw(0x4700, 0xBA00);
        player.setAir(true);
        player.setYSpeed((short) 0x500);
    }

    private static final class World {
        final TestablePlayableSprite lead = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        final TestablePlayableSprite partner = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        final ObjectManager manager;
        final RewindRegistry rewind = new RewindRegistry();

        World() {
            var camera = new Camera(SonicConfigurationService.createStandalone());
            camera.setFocusedSprite(lead);
            var services = new TestObjectServices() {
                @Override public List<PlayableEntity> sidekicks() { return List.of(partner); }
                @Override public ObjectPlayerQuery playerQuery() { return new ObjectPlayerQuery(() -> lead, this::sidekicks); }
            };
            services.withCamera(camera).withGameState(GameServices.gameState())
                    .withGameModule(GameModuleRegistry.getCurrent());
            manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
            services.withDirectObjectManager(manager);
            manager.reset(0);
            rewind.register(manager.rewindSnapshottable());
        }

        void placeLift(int slot) {
            manager.addDynamicObjectAtSlot(new MhzPulleyLiftObjectInstance(
                    new ObjectSpawn(X, Y, 6, 10, 0, false, Y)), slot);
        }

        void step() {
            manager.update(0, lead, List.of(partner), 0, false);
        }
    }
}

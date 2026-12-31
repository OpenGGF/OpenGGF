package com.openggf.game.sonic3k.objects;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.events.S3kTransitionWriteSupport;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_HCZ;
import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestHydrocityActTransition {
    @Test
    void liveLevelMarkersKeepTheirSlotsAcrossTheRealBackgroundReload() throws Exception {
        // Positioned at the two Act 1 markers, outside the miniboss's vertical
        // load strip. Publish the same event as Obj_LevelResultsCreate.
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(ZONE_HCZ, 0)
                .startPosition((short) 0x3720, (short) 0x2E0).startPositionIsCentre().build();
        fixture.stepIdleFrames(2);
        var outgoing = GameServices.level().getObjectManager();
        var markers = List.copyOf(outgoing.activeObjectsOfType(Sonic3kPathSwapObjectInstance.class));
        assertEquals(List.of(0x3660, 0x3700), markers.stream().map(AbstractObjectInstance::getX).sorted().toList());
        var slots = markers.stream().map(AbstractObjectInstance::getSlotIndex).toList();
        fixture.camera().setMinY((short) 0x100);
        S3kTransitionWriteSupport.signalActTransition(outgoing.getObjectServices());
        for (int i = 0; i < 120 && GameServices.level().getCurrentAct() == 0; i++) {
            fixture.stepIdleFrames(1);
        }
        assertEquals(1, GameServices.level().getCurrentAct());
        var incoming = GameServices.level().getObjectManager();
        assertNotSame(outgoing, incoming);
        for (int i = 0; i < markers.size(); i++) {
            assertSame(markers.get(i), NativeSstSlotAccess.currentOwner(incoming, slots.get(i)));
        }
        assertEquals(List.of(0x60, 0x100), markers.stream().map(AbstractObjectInstance::getX).sorted().toList());
        assertEquals(0x100, fixture.camera().getMinY(), "minimum must wait for the gradual worker");
        // The old placement list is gone. The markers still retire on the
        // ordinary coarse-X boundary after crossing each $80 bucket.
        for (int x : List.of(0xFF, 0x100, 0x1FF, 0x200)) {
            fixture.camera().setX((short) x);
            incoming.update(x, fixture.sprite(), GameServices.sprites().getSidekicks(), 0, false);
            for (var marker : markers) {
                assertEquals(x < (marker.getX() & 0xFF80) + 0x100, incoming.getActiveObjects().contains(marker));
            }
        }
    }

    @Test
    void nativeCarrierDispatchAndGradualWorkersUseLaterSlotsAcrossRestore() throws Exception {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(ZONE_HCZ, 1).build();
        var events = (Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider();
        var manager = GameServices.level().getObjectManager();
        var primary = fixture.sprite();
        primary.setInWater(true);
        primary.setCentreX((short) (fixture.camera().getX() + 0xA0));
        primary.setCentreY((short) 0x824);
        fixture.camera().setMaxX((short) 0x400);
        fixture.camera().setMinY((short) 0x500);
        fixture.camera().setMaxY((short) 0x700);
        GameServices.gameState().setEndOfLevelFlag(true);
        events.requestHczPostTransitionCutscene();
        manager.createDynamicObjectAtSlot(() -> new HczMinibossEndSignControl.PostResultsControl(
                new ObjectSpawn(0, 0, 0, 0, 0, false, 0)), 31);
        dispatch(fixture, manager, events);
        var carrier = NativeSstSlotAccess.currentOwner(manager, 32);
        assertNotNull(carrier);
        assertEquals(0x824, carrier.getY());
        assertEquals(0x824, primary.getCentreY());
        assertTrue(manager.activeObjectsOfType(HczTransitionBubbleInstance.class).isEmpty());
        var registry = fixture.gameplayMode().getRewindRegistry();
        var snapshot = registry.capture();
        for (int pass = 0; pass < 2; pass++) {
            if (pass != 0) registry.restore(snapshot);
            dispatch(fixture, manager, events);
            assertEquals(0x826, primary.getCentreY());
            var bubbles = manager.activeObjectsOfType(HczTransitionBubbleInstance.class);
            assertEquals(1, bubbles.size());
            assertEquals(33, bubbles.getFirst().getSlotIndex());
            dispatch(fixture, manager, events);
            assertEquals(0x828, primary.getCentreY());
            assertFalse(primary.isObjectControlled());
            assertNull(NativeSstSlotAccess.currentOwner(manager, 32));
            assertEquals(List.of(35, 36, 37), manager.activeObjectsOfType(S3kCameraGradualObjectInstance.class)
                    .stream().map(AbstractObjectInstance::getSlotIndex).sorted().toList());
        }
        for (int frame = 3; frame <= 48; frame++) dispatch(fixture, manager, events);
        assertInstanceOf(HczMinibossEndSignControl.PostResultsControl.class,
                NativeSstSlotAccess.currentOwner(manager, 31));
        dispatch(fixture, manager, events);
        assertNull(NativeSstSlotAccess.currentOwner(manager, 31));
    }

    @Test
    void ownerlessHandoffAdvancesExactlyOnceWithoutNativeCarrierDuplication() throws Exception {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(ZONE_HCZ, 1).build();
        var events = (Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider();
        var manager = GameServices.level().getObjectManager();
        var primary = fixture.sprite();
        primary.setInWater(true);
        primary.setCentreY((short) 0x700);
        events.getHczEvents().startPostTransitionCutscene();
        dispatch(fixture, manager, events);
        assertEquals(0x700, primary.getCentreY());
        dispatch(fixture, manager, events);
        assertEquals(0x702, primary.getCentreY());
        assertEquals(1, manager.activeObjectsOfType(HczTransitionBubbleInstance.class).size());
    }

    @Test
    void extraFollowersDescendWithTheCarrierAndResumeAfterRewind() throws Exception {
        var config = GameServices.configuration();
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails,knuckles,tails");
        try {
            var fixture = HeadlessTestFixture.builder().withZoneAndAct(ZONE_HCZ, 1).build();
            fixture.stepIdleFrames(2);
            var events = (Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider();
            var objects = GameServices.level().getObjectManager();
            var followers = GameServices.sprites().getSidekicks();
            assertEquals(3, followers.size());
            fixture.sprite().setInWater(true);
            fixture.sprite().setCentreY((short) 0x824);
            for (var follower : followers) {
                follower.setControlLocked(true);
                follower.setInWater(true);
                follower.setCentreY((short) 0x824);
            }
            events.getHczEvents().startPostTransitionCutscene();
            dispatch(fixture, objects, events);
            var registry = fixture.gameplayMode().getRewindRegistry();
            var riding = registry.capture();
            for (int pass = 0; pass < 2; pass++) {
                if (pass == 1) registry.restore(riding);
                dispatch(fixture, objects, events);
                for (var follower : followers) assertEquals(0x826, follower.getCentreY(), follower.getCode());
                dispatch(fixture, objects, events);
                for (var follower : followers) {
                    assertEquals(0x828, follower.getCentreY());
                    assertFalse(follower.isControlLocked());
                    assertFalse(follower.isObjectControlled());
                    assertEquals(-1, follower.getForcedAnimationId());
                }
            }
        } finally {
            config.clearSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE);
        }
    }

    private static void dispatch(HeadlessTestFixture fixture, ObjectManager objects,
                                 Sonic3kLevelEventManager events) {
        events.updateFixedInLevelObjectsBeforeDynamicObjects();
        objects.update(fixture.camera().getX(), fixture.sprite(), GameServices.sprites().getSidekicks(),
                objects.getVblaCounter(), false);
    }
}

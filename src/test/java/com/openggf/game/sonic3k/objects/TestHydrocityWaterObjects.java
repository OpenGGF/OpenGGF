package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.features.HCZWaterTunnelHandler;
import com.openggf.game.sonic3k.objects.HCZWaterRushObjectInstance.HCZBreakableBarState;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestHydrocityWaterObjects {
    private final int savedBarBits = HCZBreakableBarState.getState();
    private TestablePlayableSprite player;
    private List<TestablePlayableSprite> companions = List.of();
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final HCZWaterTunnelHandler.Snapshot saved = HCZWaterTunnelHandler.snapshot();
    private ObjectManager objects;

    @BeforeEach
    void setUp() {
        HCZBreakableBarState.setState(0);
        var services = new TestObjectServices() {
            @Override public ObjectPlayerQuery playerQuery() {
                return new ObjectPlayerQuery(() -> player, () -> companions);
            }
        }.withCamera(camera).withWaterSystem(new WaterSystem() {
            @Override public boolean hasWater(int zoneId, int actId) { return true; }
            @Override public int getWaterLevelY(int zoneId, int actId) { return 0; }
        })
                .withGameModule(new Sonic3kGameModule());
        objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.reset(0);
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
        tunnel(false, false);
    }

    @AfterEach
    void tearDown() {
        HCZWaterTunnelHandler.restore(saved);
        HCZBreakableBarState.setState(savedBarBits);
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @Test
    void onlyWorldBubblesRebaseAndTheWobbleCentreIsSeparate() {
        objects.createDynamicObjectAtSlot(() -> new S3kAirCountdownObjectInstance(100, 100, 6, 0), 11);
        objects.createDynamicObjectAtSlot(() -> new S3kAirCountdownObjectInstance(100, 100, 1, 0, 1), 12);
        assertFalse(at(11).participatesInRomWorldTransitionOffset(), "the init slot has no render flags yet");
        step(0);
        assertTrue(at(11).participatesInRomWorldTransitionOffset());
        assertFalse(at(12).participatesInRomWorldTransitionOffset(), "the visible digit uses screen coordinates");
        at(11).offsetNativePositionWordsPreserveSubpixel(-0x40, 0);
        assertEquals(36, at(11).getX());
        step(1);
        assertEquals(100, at(11).getX(), "AirCountdown_Wobble still reads its original $34");
        assertEquals(98, at(11).getY());
    }

    @Test
    void transitionBubbleUsesTheCompletedSpritePassAndReleasesOnTheDeleteDispatch() {
        objects.createDynamicObjectAtSlot(() -> new HczTransitionBubbleInstance(100, 100, 100, 0, false), 11);
        step(0);
        camera.setX((short) 128);
        step(1);
        assertNotNull(owner(11), "the last display still saw the bubble");
        assertEquals(102, owner(11).getY(), "the last display still saw the bubble");
        camera.setX((short) 0);
        step(2);
        assertNull(owner(11), "the previous hidden pass deletes immediately");

        objects.createDynamicObjectAtSlot(() -> new HczTransitionBubbleInstance(100, 100, 100, 0, false), 11);
        step(3);
        for (int pass = 1; pass <= 0xC0; pass++) {
            camera.setY((short) (pass * 2));
            step(pass + 3);
        }
        assertNotNull(owner(11), "Obj_Wait publishes the delete routine after moving");
        assertEquals(100 + 0x180, owner(11).getY());
        step(0xC4);
        assertNull(owner(11));
    }

    @Test
    void eitherNativePlayerMovesTheBubbleOriginOncePerPassIncludingAcrossRestore() {
        objects.createDynamicObjectAtSlot(() -> new S3kAirCountdownObjectInstance(100, 100, 6, 0), 11);
        objects.createDynamicObjectAtSlot(() -> new S3kAirCountdownObjectInstance(100, 100, 6, 0, 0, false), 12);
        tunnel(false, true);
        step(0);
        assertEquals(104, at(11).getX());
        assertEquals(104, at(12).getX());
        tunnel(true, true);
        step(1);
        assertEquals(108, at(11).getX());
        var rewind = objects.rewindSnapshottable();
        var state = rewind.capture();
        for (int pass = 0; pass < 2; pass++) {
            if (pass != 0) rewind.restore(state);
            tunnel(true, false);
            step(2);
            tunnel(false, false);
            for (int i = 3; i <= 6; i++) step(i);
            // The three current steps persist. Wobble table entry 6 adds one.
            assertEquals(113, at(11).getX());
            assertEquals(113, at(12).getX());
            assertEquals(93, at(11).getY());
        }
    }

    @Test
    void fallingBehindTheCameraFreesTheSlotAfterTheCompletedSpritePass() {
        objects.createDynamicObjectAtSlot(() -> new S3kAirCountdownObjectInstance(100, 100, 6, 0), 11);
        step(0);
        camera.setX((short) 117);
        objects.refreshPostCameraRenderState();
        assertNotNull(at(11));
        step(1);
        assertNull(at(11));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void barSetsTheBitFromTheIncomingCoordinateBeforeClampingButReleasesByPlayer(boolean horizontal) {
        grab(12, horizontal ? 0xC0 : 0x40, 125, horizontal ? 90 : 125);
        assertEquals(120, horizontal ? player.getCentreX() : player.getCentreY());
        assertEquals(0x20, HCZBreakableBarState.getState());
        player.setJumpInputPressed(true, true);
        step(1);
        assertFalse(player.isObjectControlled());
        assertEquals(0x20, HCZBreakableBarState.getState());
    }

    @Test
    void verticalBarUsesItsOwnSlotThenUpdatesLaterPiecesOnTheBreakPass() {
        var bar = grab(12, 0, 125, 100);
        player.setJumpInputPressed(true, true);
        step(1);
        assertSame(bar, owner(12));
        assertEquals(72, bar.getY());
        assertEquals(80, owner(13).getY());
        assertEquals(104, owner(15).getX(), "no delay for piece four");
        assertNull(owner(20));
        assertNull(owner(4), "allocation starts after the bar");
        assertEquals(0, HCZBreakableBarState.getState());
        var rewind = objects.rewindSnapshottable();
        var state = rewind.capture();
        for (int pass = 0; pass < 2; pass++) {
            if (pass != 0) {
                camera.setX((short) 0);
                rewind.restore(state);
            }
            for (int frame = 2; frame <= 7; frame++) step(frame);
            assertEquals(100, owner(12).getX());
            step(8);
            assertEquals(104, owner(12).getX());
            camera.setX((short) 109);
            objects.refreshPostCameraRenderState();
            assertNotNull(owner(12));
            step(9);
            assertNull(owner(12), "the previous draw controls deletion");
            assertNotNull(owner(13));
        }
    }

    @Test
    void horizontalBarStopsAtTheLastAllocatableSlot() {
        var bar = grab(92, 0x80, 100, 90);
        player.setJumpInputPressed(true, true);
        step(1);
        assertEquals(72, bar.getX());
        assertEquals(80, owner(93).getX());
        assertNull(owner(4));
        for (int i = 2; i <= 8; i++) step(i);
        assertEquals(96, bar.getY());
        assertEquals(88, owner(93).getY());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void conveyorSpikeStaysForTheWholeBeltAndReleasesAtTheNextCameraChunk(boolean movingRight) {
        // Subtype 8 uses $22A8..$2458. The coarse camera origin trails by $80.
        camera.setX((short) (movingRight ? 0x24FF : 0x2080));
        var spawn = new ObjectSpawn(0x2380, 100, 0x3F, 8, 1, false, 100);
        var spike = objects.createDynamicObjectAtSlot(() -> new HCZConveyorSpikeObjectInstance(spawn), 12);
        step(0);
        assertSame(spike, owner(12));
        assertEquals(0x237E, spike.getX());
        assertEquals(0x8B, spike.getCollisionFlags());
        camera.setX((short) (movingRight ? 0x2500 : 0x207F));
        step(1);
        assertNull(owner(12));
        assertEquals(0, spike.getCollisionFlags());
    }

    @Test
    void fanLeavesOnlyWhenTheCameraCrossesTheNextChunk() {
        var spawn = new ObjectSpawn(0x200, 300, 0x39, 0, 0, false, 300);
        var fan = objects.createDynamicObjectAtSlot(() -> new HCZLargeFanObjectInstance(spawn), 12);
        camera.setX((short) 0x2FF);
        step(0);
        assertSame(fan, owner(12));
        assertEquals(3, HCZBreakableBarState.getState());
        camera.setX((short) 0x300);
        step(1);
        assertNull(owner(12));
        assertTrue(fan.isDestroyedRespawnable());
    }

    @Test
    void oneLargeBubbleRefillsBothPlayersOnTheSamePass() {
        player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        var tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        companions = List.of(tails);
        for (var actor : List.of(player, tails)) {
            actor.setInWater(true);
            actor.setCentreX((short) 128);
            actor.setCentreY((short) 104);
            actor.setXSpeed((short) 0x100);
        }
        var spawn = new ObjectSpawn(128, 128, 0x54, 2, 0, false, 128);
        var bubble = objects.createDynamicObjectAtSlot(() -> new BubblerObjectInstance(spawn), 12);
        for (int tick = 0; tick < 60; tick++) {
            objects.update(0, player, companions, tick, false);
            objects.refreshPostCameraRenderState();
        }
        assertEquals(96, bubble.getY());
        assertEquals(0x100, tails.getXSpeed());
        objects.update(0, player, companions, 60, false);
        for (var actor : List.of(player, tails)) {
            assertEquals(0, actor.getXSpeed());
            assertEquals(35, actor.getMoveLockTimer());
        }
    }

    @Test
    void aRisingBubbleRunsOnceBeforeTheFirstOffScreenDeletion() {
        // loc_2F952 starts with render_flags=$84, even below the camera.
        var spawn = new ObjectSpawn(140, 235, 0x54, 0, 0, false, 235);
        objects.createDynamicObjectAtSlot(() -> new BubblerObjectInstance(spawn), 12);
        step(0);
        assertNotNull(owner(12));
        assertEquals(234, owner(12).getY());
        var rewind = objects.rewindSnapshottable();
        var state = rewind.capture();
        for (int pass = 0; pass < 2; pass++) {
            if (pass != 0) rewind.restore(state);
            camera.setY((short) 32);
            step(1);
            assertNull(owner(12));
        }
    }

    @Test
    void duplicateBeltCannotClearTheOwnerIncludingAcrossRewind() {
        camera.setX((short) 0x2300);
        addBelt(12, 8);
        addBelt(13, 0x18);
        addBelt(14, 8);
        step(0);
        assertNotNull(owner(12));
        assertNotNull(owner(13)); // Same bounds, separate full subtype.
        assertNull(owner(14));
        var rewind = objects.rewindSnapshottable();
        var state = rewind.capture();
        for (int pass = 0; pass < 2; pass++) {
            if (pass != 0) {
                rewind.restore(state);
                camera.setX((short) 0x2300);
            }
            addBelt(11, 8);
            step(1);
            assertNull(owner(11));
            assertNotNull(owner(12));
            camera.setX((short) 0x2500);
            step(2);
            assertNull(owner(12));
            assertNull(owner(13));
        }
        camera.setX((short) 0x2300);
        addBelt(11, 8);
        step(3);
        assertNotNull(owner(11));
    }

    private void addBelt(int slot, int subtype) {
        var spawn = new ObjectSpawn(0x22A8, 100, 0x3E, subtype, 0, false, 100);
        objects.createDynamicObjectAtSlot(() -> new HCZConveyorBeltObjectInstance(spawn), slot);
    }

    private HCZBreakableBarObjectInstance grab(int slot, int subtype, int x, int y) {
        player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setCentreX((short) x);
        player.setCentreY((short) y);
        var spawn = new ObjectSpawn(100, 100, 0x36, subtype, 0, false, 100);
        var bar = objects.createDynamicObjectAtSlot(() -> new HCZBreakableBarObjectInstance(spawn), slot);
        step(0);
        assertTrue(player.isObjectControlled());
        return bar;
    }

    private AbstractObjectInstance owner(int slot) {
        return (AbstractObjectInstance) NativeSstSlotAccess.currentOwner(objects, slot);
    }

    private S3kAirCountdownObjectInstance at(int slot) {
        return (S3kAirCountdownObjectInstance) NativeSstSlotAccess.currentOwner(objects, slot);
    }

    private static void tunnel(boolean first, boolean second) {
        HCZWaterTunnelHandler.restore(new HCZWaterTunnelHandler.Snapshot(first, second, 0, 0, 0, 0));
    }

    private void step(int count) {
        objects.update(camera.getX(), null, List.of(), count, false);
        objects.refreshPostCameraRenderState();
    }
}

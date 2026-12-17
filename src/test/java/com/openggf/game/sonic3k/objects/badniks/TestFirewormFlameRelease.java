package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameRng;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestFirewormFlameRelease {
    private static final long SEED = 0xEED4A6EBL;
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final GameRng rng = new GameRng(GameRng.Flavour.S3K, SEED);
    private ObjectManager manager;
    private FirewormHeadInstance head;
    private int tick;

    @BeforeEach
    void setUp() throws IOException {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        var rom = TestEnvironment.currentRom();
        var services = new TestObjectServices().withCamera(camera).withRng(rng)
                .withGameModule(GameModuleRegistry.getCurrent())
                .withRom(rom).withRomReader(RomByteReader.fromRom(rom));
        manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.enableExecThenLoadPlacement();
        manager.enforceSlotLimit();
        manager.reset(0);
        // The SKL pointer set uses this ID for Fireworm in Lava Reef.
        var spawn = new ObjectSpawn(304, 128, Sonic3kObjectIds.HCZ_MINIBOSS, 0, 0, false, 0);
        head = manager.createDynamicObject(() -> new FirewormHeadInstance(spawn));
    }

    @AfterEach
    void tearDown() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @Test
    void flamePublishesItsInitialFrameBeforeStartingTheRandomHold() {
        // loc_8F81E (sonic3k.asm:196382-196385) creates the segments.
        // word_8F940 (sonic3k.asm:196478-196479) sets their waits before
        // loc_8F94E (sonic3k.asm:196486-196489) creates the flames.
        // The fourth travel step creates the segments. The first waits for $B to underflow.
        advance(4);
        assertEquals(4, head.segments().size());
        var first = head.segments().getFirst();
        advance(15);
        assertNull(first.flame());
        advance(16);
        var flame = first.flame();
        assertNotNull(flame);
        assertEquals(3, flame.mappingFrame());
        // byte_8FA56 (sonic3k.asm:196595-196596) gives each animation step four turns.
        for (int frame : new int[] {4, 5, 6}) {
            for (int turn = 0; turn < 4; turn++) {
                advance(tick);
                assertEquals(frame, flame.mappingFrame());
                assertEquals(SEED, rng.getSeed());
            }
        }
        advance(29);
        var expected = new GameRng(GameRng.Flavour.S3K, SEED);
        int timer = expected.nextRaw() & 0x3F;
        assertEquals(expected.getSeed(), rng.getSeed());
        assertEquals(7, flame.mappingFrame());
        assertEquals(timer, flame.holdTimer());
    }

    @Test
    void crossingTheCoarseBoundaryRetiresTheChainInSlotOrderEvenAfterRestore() {
        advance(61);
        assertEquals(4, manager.activeObjectsOfType(FirewormFlameInstance.class).size());
        assertTrue(head.getCentreX() < 256);
        assertTrue(head.segments().getLast().getCentreX() >= 256);
        // The camera's coarse-back edge moves to 256 on the last flame's first callback.
        camera.setX((short) 384);
        long before = rng.getSeed();
        advance(62);
        assertNotEquals(before, rng.getSeed(), "the final callback precedes Child_DrawTouch_Sprite");
        assertRetiring();
        var rewind = new RewindRegistry();
        rewind.register(manager.rewindSnapshottable());
        var snapshot = rewind.capture();
        long after = rng.getSeed();
        assertReleased();

        manager.setRewindInPlaceRestoreEnabledForTest(false);
        rewind.restore(snapshot);
        tick = 63;
        assertNotSame(head, manager.activeObjectsOfType(FirewormHeadInstance.class).getFirst());
        assertRetiring();
        assertReleased();
        assertEquals(after, rng.getSeed());
    }

    @Test
    void removingAHeadCannotLeavePersistentFlamesBehind() {
        advance(60);
        assertEquals(4, manager.activeObjectsOfType(FirewormFlameInstance.class).size());
        manager.removeDynamicObject(head);
        advance(61);
        for (var object : manager.getActiveObjects()) {
            assertFalse(object.publishesTouchResponseListEntryThisFrame());
        }
        advance(62);
        assertTrue(manager.activeObjectsOfType(FirewormFlameInstance.class).isEmpty());
    }

    private void assertRetiring() {
        assertEquals(9, manager.getActiveObjects().size());
        for (var object : manager.getActiveObjects()) {
            assertFalse(object.publishesTouchResponseListEntryThisFrame(), object.getClass()::getSimpleName);
        }
    }

    private void assertReleased() {
        camera.setX((short) 0);
        advance(63);
        assertTrue(manager.activeObjectsOfType(FirewormHeadInstance.class).isEmpty());
        assertTrue(manager.activeObjectsOfType(FirewormFlameInstance.class).isEmpty());
        assertEquals(4, manager.activeObjectsOfType(FirewormSegmentInstance.class).size());
    }

    private void advance(int through) {
        while (tick <= through) {
            manager.update(camera.getX(), null, List.of(), tick++, false);
            manager.refreshPostCameraRenderState();
        }
    }
}

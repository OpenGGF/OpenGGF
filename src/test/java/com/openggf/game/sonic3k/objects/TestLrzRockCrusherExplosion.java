package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.Rom;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameRng;
import com.openggf.game.GameServices;
import com.openggf.game.PlayableEntity;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.runtime.LrzZoneRuntimeState;
import com.openggf.game.zone.ZoneRuntimeRegistry;
import com.openggf.graphics.GLCommand;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.ChunkDesc;
import com.openggf.level.Level;
import com.openggf.level.LevelManager;
import com.openggf.level.Map;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@code loc_90310} / {@code Child6_CreateBossExplosion} / {@code Obj_BossExpControl1}
 * (sonic3k.asm:197269-197276, 176979-176982, 176750-176763, 176828-176873): when
 * {@code Obj_LRZRockCrusher} crosses its drop target it allocates an independent subtype-0
 * {@code Obj_CreateBossExplosion} SST after its own slot via {@code CreateChild6_Simple}.
 * That controller draws on its own same-pass turn only after child allocation succeeds, stays
 * fixed at the drop-crossing position independently of the crusher or camera range, and retires
 * one dispatch after its 31st explosion wait ends.
 */
class TestLrzRockCrusherExplosion {
    /** Native S3K team LRZ subtype-0 crusher X and drop-crossing Y (trace row 6340). */
    private static final int CRUSHER_X = 0x0FA0;
    private static final int CRUSHER_SPAWN_Y = 0x07F6;
    private static final int CROSSING_Y = 0x0856;
    private static final int CAM_X = 0x0EA0;
    private static final int CAM_Y = 0x06A0;
    private static final long NATIVE_SEED_BEFORE_6340 = 0xF2D93ED3L;

    /** {@code AniRaw_BossExplosion} (sonic3k.asm:176967). */
    private static final byte[] ANI_RAW_BOSS_EXPLOSION = {
            0, 0, 0, 1, 1, 1, 2, 2, 3, 3, 4, 4, 5, 4, (byte) 0xF4
    };

    private Camera camera;
    private GameRng rng;
    private TestablePlayableSprite player;
    private ObjectManager manager;
    private List<Integer> playedSfx;
    private int frame;

    @BeforeEach
    void setUp() throws IOException {
        var module = new Sonic3kGameModule();
        TestEnvironment.configureGameModuleFixture(module);
        GameServices.level().initializeCollisionOnly(openFloorLevel(), Sonic3kZoneIds.ZONE_LRZ, 0);
        camera = new Camera(SonicConfigurationService.createStandalone());
        player = new TestablePlayableSprite("sonic", (short) (CAM_X + 0xA0), (short) (CAM_Y + 0x70));
        camera.setFocusedSprite(player);
        camera.setMaxX((short) 0x1000);
        camera.setMaxY((short) CAM_Y);
        camera.setMaxYTarget((short) CAM_Y);
        camera.setX((short) CAM_X);
        camera.setY((short) CAM_Y);
        rng = new GameRng(GameRng.Flavour.S3K, NATIVE_SEED_BEFORE_6340);
        playedSfx = new ArrayList<>();
        var rom = mock(Rom.class);
        when(rom.readByte(anyInt())).thenAnswer(invocation -> {
            int offset = invocation.<Integer>getArgument(0) - Sonic3kConstants.ANI_RAW_BOSS_EXPLOSION_ADDR;
            if (offset >= 0 && offset < ANI_RAW_BOSS_EXPLOSION.length) {
                return ANI_RAW_BOSS_EXPLOSION[offset];
            }
            return (byte) 0;
        });
        var state = new LrzZoneRuntimeState(Sonic3kZoneIds.ZONE_LRZ, 0, PlayerCharacter.SONIC_AND_TAILS);
        var zoneRegistry = new ZoneRuntimeRegistry();
        zoneRegistry.install(state);
        var level = mock(LevelManager.class);
        when(level.getFrameCounter()).thenAnswer(invocation -> frame);
        var render = mock(ObjectRenderManager.class);
        var services = new TestObjectServices() {
            @Override public int romZoneId() { return Sonic3kZoneIds.ZONE_LRZ; }
            @Override public ObjectRenderManager renderManager() { return render; }
            @Override public void playSfx(int id) { playedSfx.add(id); }
        }.withLevelManager(level).withCamera(camera).withZoneRuntimeRegistry(zoneRegistry)
                .withGameModule(module).withGameState(GameServices.gameState()).withRng(rng).withRom(rom);
        manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null,
                GameServices.graphics(), camera, services);
        when(level.getObjectManager()).thenReturn(manager);
        manager.enableExecThenLoadPlacement();
        manager.enforceSlotLimit();
        manager.reset(CAM_X);
    }

    @AfterEach
    void tearDown() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @Test
    void dropCrossingAllocatesControllerAfterCrusherDrawsSamePassAndMatchesNativeSequence() {
        // Native LRZ team row 6340: crusher in slot 6, slot 7 free, slots 8..11 occupied, slot 12 free.
        var crusher = spawnAndAdvanceToDropThreshold(6);
        clearOtherObjectsExcept(crusher);
        var probeBetween = new SlotProbe();
        manager.createDynamicObjectAtSlot(() -> probeBetween, 8);
        for (int occupied = 9; occupied <= 11; occupied++) {
            manager.createDynamicObjectAtSlot(SlotProbe::new, occupied);
        }
        rng.setSeed(NATIVE_SEED_BEFORE_6340);
        playedSfx.clear();

        // Crossing pass (row 6340): crusher at slot 6 crosses 0x850 -> (0x0FA0, 0x0856),
        // spawns LrzRockCrusherExplosionController at slot 7, which runs on the SAME pass,
        // allocates S3kBossExplosionChild at slot 12 (skipping 8..11), and consumes 1 RNG draw.
        step();

        assertEquals(8, crusher.routine());
        assertEquals(CRUSHER_X, crusher.getCentreX());
        assertEquals(CROSSING_Y, crusher.getCentreY());

        var controller = assertControllerInSlot(7);
        assertEquals(CRUSHER_X, controller.getX());
        assertEquals(CROSSING_Y, controller.getY());
        assertFalse(controller.participatesInRomWorldTransitionOffset());

        var reference = new GameRng(GameRng.Flavour.S3K, NATIVE_SEED_BEFORE_6340);
        reference.nextRaw();
        assertEquals(reference.getSeed(), rng.getSeed(), "first draw happens on the crossing pass");
        assertEquals(reference.getSeed(), probeBetween.lastSeenSeed,
                "slot 8 sees the seed drawn on slot 7's turn");

        var firstExplosion = explosionIn(12);
        assertEquals(0x0F96, firstExplosion.getX(), "native row 6340 slot 12 x=3990");
        assertEquals(0x084F, firstExplosion.getY(), "native row 6340 slot 12 y=2127");
        assertEquals(2, firstExplosion.rawCursorForTest(),
                "slot 12 child also ran its first update on the same pass");
        assertEquals(1, playedSfx.stream().filter(id -> id == Sonic3kSfx.EXPLODE.id).count());

        // Advance through turns 1..93: draws land on turns 3, 6, ..., 90 (31 draws total),
        // controller stays fixed at (0x0FA0, 0x0856) while crusher drifts down, and slot 7
        // stays occupied on turn 93 (Go_Delete_Sprite) before freeing on turn 94.
        for (int turn = 1; turn <= 93; turn++) {
            step();
            if (turn < 93 && turn % 3 == 0) {
                reference.nextRaw();
            }
            assertEquals(reference.getSeed(), rng.getSeed(), "RNG at turn " + turn);
            assertSame(controller, NativeSstSlotAccess.currentOwner(manager, 7), "slot 7 at turn " + turn);
            assertEquals(CRUSHER_X, controller.getX());
            assertEquals(CROSSING_Y, controller.getY());
            if (turn == 3) {
                var secondExplosion = manager.activeObjectsOfType(S3kBossExplosionChild.class).stream()
                        .filter(child -> child != firstExplosion)
                        .findFirst().orElseThrow();
                assertEquals(0x0F8B, secondExplosion.getX(), "native row 6343 second explosion x");
                assertEquals(0x084C, secondExplosion.getY(), "native row 6343 second explosion y");
            }
        }
        assertTrue(crusher.getCentreY() > CROSSING_Y, "crusher drifted down while controller stayed fixed");
        assertEquals(31, playedSfx.stream().filter(id -> id == Sonic3kSfx.EXPLODE.id).count());

        // Turn 94 (row 6434): Go_Delete_Sprite finishes freeing slot 7 with no extra draw.
        step();
        assertNull(NativeSstSlotAccess.currentOwner(manager, 7));
        assertEquals(reference.getSeed(), rng.getSeed());
    }

    @Test
    void controllerSurvivesCrusherRemovalAndFarCameraScroll() {
        var crusher = spawnAndAdvanceToDropThreshold(6);
        clearOtherObjectsExcept(crusher);
        rng.setSeed(NATIVE_SEED_BEFORE_6340);

        step(); // turn 0: allocates controller at slot 7 and spawns explosion 1
        var controller = assertControllerInSlot(7);
        var reference = new GameRng(GameRng.Flavour.S3K, NATIVE_SEED_BEFORE_6340);
        reference.nextRaw();
        assertEquals(reference.getSeed(), rng.getSeed());

        // Destroy crusher immediately and move camera far beyond the $280 unload window.
        manager.removeDynamicObject(crusher);
        camera.setX((short) 0x0100);
        camera.setY((short) 0x0100);

        for (int turn = 1; turn <= 93; turn++) {
            step();
            if (turn < 93 && turn % 3 == 0) {
                reference.nextRaw();
            }
            assertSame(controller, NativeSstSlotAccess.currentOwner(manager, 7),
                    "controller must persist independently at turn " + turn);
            assertEquals(reference.getSeed(), rng.getSeed(), "RNG at turn " + turn);
        }
        step(); // turn 94
        assertNull(NativeSstSlotAccess.currentOwner(manager, 7));
        assertEquals(reference.getSeed(), rng.getSeed());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void slotPressureAfterCrusherNeverStealsLowerSlotsOrDrawsWithoutChildRoom(int roomAfterCrusher) {
        int lastSlot = manager.getLastDynamicSlotExclusive() - 1;
        int crusherSlot = lastSlot - roomAfterCrusher;
        var crusher = spawnAndAdvanceToDropThreshold(crusherSlot);
        clearOtherObjectsExcept(crusher);
        rng.setSeed(NATIVE_SEED_BEFORE_6340);
        playedSfx.clear();

        step(); // crossing pass: turn 0
        assertEquals(8, crusher.routine());
        assertEquals(NATIVE_SEED_BEFORE_6340, rng.getSeed(), "no RNG draw when no explosion child can allocate");
        assertTrue(manager.activeObjectsOfType(S3kBossExplosionChild.class).isEmpty());
        assertTrue(playedSfx.stream().noneMatch(id -> id == Sonic3kSfx.EXPLODE.id));

        if (roomAfterCrusher == 0) {
            assertTrue(manager.activeObjectsOfType(LrzRockCrusherExplosionController.class).isEmpty(),
                    "must not allocate controller into a lower hole");
            for (int turn = 1; turn <= 10; turn++) {
                step();
                assertEquals(NATIVE_SEED_BEFORE_6340, rng.getSeed());
            }
            return;
        }

        // roomAfterCrusher == 1: controller takes lastSlot, runs its full 94-turn timing with zero draws.
        var controller = assertControllerInSlot(lastSlot);
        for (int turn = 1; turn <= 93; turn++) {
            step();
            assertSame(controller, NativeSstSlotAccess.currentOwner(manager, lastSlot), "turn " + turn);
            assertEquals(NATIVE_SEED_BEFORE_6340, rng.getSeed(), "no RNG draw without room after controller");
            assertTrue(manager.activeObjectsOfType(S3kBossExplosionChild.class).isEmpty());
        }
        step(); // turn 94
        assertNull(NativeSstSlotAccess.currentOwner(manager, lastSlot));
        assertEquals(NATIVE_SEED_BEFORE_6340, rng.getSeed());
    }

    @Test
    void rewindRecreatesControllerInSameSlotAndMatchesForwardCadence() {
        var crusher = spawnAndAdvanceToDropThreshold(6);
        clearOtherObjectsExcept(crusher);
        rng.setSeed(NATIVE_SEED_BEFORE_6340);

        step(); // turn 0: 1st explosion
        step(); // turn 1: mid-wait (waitCounter = 1)
        var original = assertControllerInSlot(7);

        var rewind = new RewindRegistry();
        rewind.register(manager.rewindSnapshottable());
        rewind.register(rng);
        var snapshot = rewind.capture();
        int snapshotFrame = frame;

        List<Long> expectedSeeds = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            step();
            expectedSeeds.add(rng.getSeed());
        }
        int expectedChildCount = manager.activeObjectsOfType(S3kBossExplosionChild.class).size();

        manager.setRewindInPlaceRestoreEnabledForTest(false);
        manager.getActiveObjects().stream().toList().forEach(manager::removeDynamicObject);
        rewind.restore(snapshot);
        frame = snapshotFrame;

        var restored = assertControllerInSlot(7);
        assertNotSame(original, restored);
        assertEquals(CRUSHER_X, restored.getX());
        assertEquals(CROSSING_Y, restored.getY());
        assertFalse(restored.participatesInRomWorldTransitionOffset());

        List<Long> replayedSeeds = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            step();
            replayedSeeds.add(rng.getSeed());
        }
        assertEquals(expectedSeeds, replayedSeeds, "recreated controller must match forward RNG cadence");
        assertEquals(expectedChildCount, manager.activeObjectsOfType(S3kBossExplosionChild.class).size());
    }

    /**
     * Drives a real subtype-0 {@code LrzRockCrusherObjectInstance} through init, camera latch,
     * rumble, countdown, and drop until the pass immediately before {@code y_pos >= $850}.
     */
    private LrzRockCrusherObjectInstance spawnAndAdvanceToDropThreshold(int slot) {
        var crusher = manager.createDynamicObjectAtSlot(() -> new LrzRockCrusherObjectInstance(
                new ObjectSpawn(CRUSHER_X, CRUSHER_SPAWN_Y, Sonic3kObjectIds.SPIKER, 0, 0, false, 0)), slot);
        int safety = 0;
        while (crusher.routine() < 6) {
            step();
            assertTrue(++safety < 60, () -> "crusher failed to reach drop routine: init="
                    + crusher.initialised() + " routine=" + crusher.routine()
                    + " timer=" + crusher.timer() + " y=" + Integer.toHexString(crusher.getCentreY())
                    + " cam=(" + Integer.toHexString(camera.getX()) + "," + Integer.toHexString(camera.getY())
                    + ") w=" + camera.getWidth());
        }
        // Step through routine 6 until one more MoveSprite crosses DROP_TARGET_Y (0x850).
        // With spawn Y 0x07F6 (+1 rumble -> 0x07F7), step 29 lands at 0x084C and step 30 at 0x0856.
        for (int i = 0; i < 29; i++) {
            step();
            assertEquals(6, crusher.routine(), "crusher crossed drop target early at drop step " + i);
        }
        assertTrue(crusher.getCentreY() < 0x0850);
        return crusher;
    }

    private void clearOtherObjectsExcept(LrzRockCrusherObjectInstance crusher) {
        for (var object : List.copyOf(manager.getActiveObjects())) {
            if (object != crusher) {
                manager.removeDynamicObject(object);
            }
        }
    }

    private LrzRockCrusherExplosionController assertControllerInSlot(int slot) {
        var owner = NativeSstSlotAccess.currentOwner(manager, slot);
        assertTrue(owner instanceof LrzRockCrusherExplosionController,
                () -> "expected LrzRockCrusherExplosionController at slot " + slot + ", got " + owner);
        return (LrzRockCrusherExplosionController) owner;
    }

    private S3kBossExplosionChild explosionIn(int slot) {
        var owner = NativeSstSlotAccess.currentOwner(manager, slot);
        assertTrue(owner instanceof S3kBossExplosionChild,
                () -> "expected S3kBossExplosionChild at slot " + slot + ", got " + owner);
        return (S3kBossExplosionChild) owner;
    }

    private void step() {
        manager.update(camera.getX(), player, List.of(), frame);
        manager.refreshPostCameraRenderState();
        frame++;
    }

    /** Empty collision level so {@code ObjCheckFloorDist} returns no floor and lets the crusher drop. */
    private static Level openFloorLevel() {
        var map = new Map(2, 32, 20);
        var emptyBlock = new Block();
        for (int cy = 0; cy < 8; cy++) {
            for (int cx = 0; cx < 8; cx++) {
                emptyBlock.setChunkDesc(cx, cy, new ChunkDesc(0));
            }
        }
        var emptyChunk = new Chunk();
        Level level = mock(Level.class);
        when(level.getMap()).thenReturn(map);
        when(level.getBlockPixelSize()).thenReturn(128);
        when(level.getChunksPerBlockSide()).thenReturn(8);
        when(level.getLayerWidthBlocks(anyInt())).thenReturn(32);
        when(level.getLayerHeightBlocks(anyInt())).thenReturn(20);
        when(level.getBlockCount()).thenReturn(1);
        when(level.getBlock(anyInt())).thenReturn(emptyBlock);
        when(level.getChunk(anyInt())).thenReturn(emptyChunk);
        when(level.getChunkCount()).thenReturn(1);
        when(level.getMaxX()).thenReturn(0x2000);
        when(level.getMaxY()).thenReturn(0x1000);
        return level;
    }

    private static final class SlotProbe extends AbstractObjectInstance {
        private long lastSeenSeed = -1L;

        private SlotProbe() {
            super(new ObjectSpawn(CRUSHER_X, CROSSING_Y, 0, 0, 0, false, 0), "SlotProbe");
        }

        @Override
        public boolean isPersistent() {
            return true;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity playerEntity) {
            lastSeenSeed = services().rng().getSeed();
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }
}

package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameRng;
import com.openggf.game.GameServices;
import com.openggf.game.PlayableEntity;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.Sonic3kGameModule;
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
import com.openggf.level.SolidTile;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@code loc_90436} / {@code ChildObjDat_90658} / {@code loc_904BA}
 * (sonic3k.asm:197366-197398,197568-197571,197421-197443): lower LRZ rock-crusher pieces release
 * two {@code loc_43A6C} rock chips via {@code CreateChild3_NormalRepeated} at the piece's
 * pre-refresh position {@code (x_pos, y_pos + $C)} on every second {@code $38} bit-2 visit,
 * initialize velocities from {@code Random_Number} on each allocated child's own turn with no
 * motion or sprite submission on that turn, then run {@code loc_43A6C} from the next pass.
 */
class TestLrzRockCrusherChips {
    /** Knuckles LRZ subtype-2 crusher coordinates (V5 trace frame 480). */
    private static final int CRUSHER_X = 0x05A0;
    private static final int CRUSHER_Y = 0x081C;
    private static final int CAM_X = 0x04A0;
    private static final int CAM_Y = 0x0790;

    private Camera camera;
    private PatternSpriteRenderer renderer;
    private GameRng rng;
    private TestablePlayableSprite player;
    private ObjectManager manager;
    private int frame;

    @BeforeEach
    void setUp() {
        var module = new Sonic3kGameModule();
        TestEnvironment.configureGameModuleFixture(module);
        GameServices.level().initializeCollisionOnly(buriedFloorLevel(), Sonic3kZoneIds.ZONE_LRZ, 0);
        camera = new Camera(com.openggf.configuration.SonicConfigurationService.createStandalone());
        camera.setX((short) CAM_X);
        camera.setY((short) CAM_Y);
        camera.setMaxX((short) 0x1000);
        camera.setMaxY((short) CAM_Y);
        camera.setMaxYTarget((short) CAM_Y);
        player = new TestablePlayableSprite("knuckles", (short) (CAM_X + 0xA0), (short) (CAM_Y + 0x70));
        camera.setFocusedSprite(player);
        renderer = mock(PatternSpriteRenderer.class);
        var render = mock(ObjectRenderManager.class);
        when(render.getRenderer(anyString())).thenReturn(renderer);
        when(renderer.isReady()).thenReturn(true);
        rng = new GameRng(GameRng.Flavour.S3K, 0L);
        var state = new LrzZoneRuntimeState(Sonic3kZoneIds.ZONE_LRZ, 0, PlayerCharacter.KNUCKLES);
        var zoneRegistry = new ZoneRuntimeRegistry();
        zoneRegistry.install(state);
        var level = mock(LevelManager.class);
        when(level.getFrameCounter()).thenAnswer(invocation -> frame);
        var services = new TestObjectServices() {
            @Override public int romZoneId() { return Sonic3kZoneIds.ZONE_LRZ; }
            @Override public ObjectRenderManager renderManager() { return render; }
            @Override public void playSfx(int id) { }
        }.withLevelManager(level).withCamera(camera).withZoneRuntimeRegistry(zoneRegistry)
                .withGameModule(module).withGameState(GameServices.gameState()).withRng(rng);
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
    void lowerPiecesReleaseChipsOnNativeCadencePreRefreshCoordsAndOwnTurnRng() {
        // Slot 24 leaves holes before the crusher. The mask takes 25 and the pieces take 26..33.
        var crusher = spawnCrusher(24, 8);
        var rngProbe = new RngOrderProbe();
        manager.createDynamicObjectAtSlot(() -> rngProbe, 34);

        // Pass 0: crusher latches both camera limits -> routine 2, piecesReleased = true.
        // Pieces 0 & 2 fall into shake() (bit 2 was clear -> no chips yet, loads (1, 8)).
        step();
        assertTrue(crusher.piecesReleased());
        assertEquals(0L, rng.getSeed());
        assertTrue(activeChips().isEmpty());

        // Pass 1: crusher rumbles y 0x081C -> 0x081D; pieces 0 & 2 advance child_dy to $24
        // and refresh y to 0x0841.
        step();
        assertEquals(0L, rng.getSeed());
        assertTrue(activeChips().isEmpty());
        assertEquals(0x0841, pieceIn(26).getCentreY());
        assertEquals(0x0841, pieceIn(27).getCentreY());

        // Pass 2 (Knuckles V5 trace frame 528): crusher rumbles y 0x081D -> 0x081C;
        // pieces 0 & 2 hit the bit-2 / bit-1 chip trigger BEFORE Refresh_ChildPosition
        // updates their y to 0x0848, spawning four chips at y = 0x0841 + $0C = 0x084D.
        step();
        assertEquals(3, rngProbe.updates, "probe at slot 34 must have executed on pass 2");
        assertEquals(0L, rngProbe.lastSeenSeed,
                "RNG must not be consumed during the piece turn before the chips' own slots run");
        assertEquals(0x14A7ABBBL, rng.getSeed(), "four loc_904BA Random_Number draws from seed 0");
        assertEquals(0x0848, pieceIn(26).getCentreY(), "piece itself refreshed after spawning");

        assertEquals(List.of(35, 36, 37, 38),
                activeChips().stream().map(AbstractObjectInstance::getSlotIndex).sorted().toList(),
                () -> "active objects: " + manager.getActiveObjects().stream()
                        .map(o -> o.getClass().getSimpleName() + "@"
                                + (o instanceof AbstractObjectInstance a ? a.getSlotIndex() : -1))
                        .toList());
        LrzRockDebrisInstance c35 = chipIn(35).orElseThrow();
        LrzRockDebrisInstance c36 = chipIn(36).orElseThrow();
        LrzRockDebrisInstance c37 = chipIn(37).orElseThrow();
        LrzRockDebrisInstance c38 = chipIn(38).orElseThrow();
        assertEquals(4, activeChips().size(), "only subtypes 0 and 2 release on pass 2");

        // Pre-refresh coordinates + (0, $C), no motion and no sprite submission on loc_904BA turn.
        assertChipInitState(c35, 0x0584, 0x084D, 0, true);
        assertChipInitState(c36, 0x0584, 0x084D, 2, false);
        assertChipInitState(c37, 0x05BC, 0x084D, 0, true);
        assertChipInitState(c38, 0x05BC, 0x084D, 2, false);
        List<GLCommand> commands = new ArrayList<>();
        c35.appendRenderCommands(commands);
        verify(renderer, never()).drawFrameIndex(anyInt(), anyInt(), anyInt(), anyBoolean(), anyBoolean());

        // Pass 3 (trace frame 529): chips run loc_43A6C for the first time -> frame 1, MoveSprite, draw.
        step();
        assertEquals(0x14A7ABBBL, rng.getSeed(), "loc_43A6C consumes no RNG");
        assertEquals(0x0586, c35.getCentreX());
        assertEquals(0x0849, c35.getCentreY());
        assertEquals(0x0581, c36.getCentreX());
        assertEquals(0x0849, c36.getCentreY());
        assertEquals(0x05BE, c37.getCentreX());
        assertEquals(0x0849, c37.getCentreY());
        assertEquals(0x05B9, c38.getCentreX());
        assertEquals(0x0849, c38.getCentreY());
        for (LrzRockDebrisInstance chip : List.of(c35, c36, c37, c38)) {
            assertEquals(1, chip.mappingFrame());
            assertTrue(chip.submitsToSpritePass());
        }
        c35.appendRenderCommands(commands);
        verify(renderer).drawFrameIndex(1, 0x0586, 0x0849, false, false);

        // Passes 4..6 (trace frame 532 = pass 6): subtypes 4 and 6 release four chips at 0x057C/0x05C4, 0x084D.
        step();
        step();
        assertEquals(0x14A7ABBBL, rng.getSeed());
        step();
        assertEquals(0x5C920D1BL, rng.getSeed(), "four more draws on subtype 4 & 6 burst");
        assertChipInitState(chipIn(39).orElseThrow(), 0x057C, 0x084D, 0, true);
        assertChipInitState(chipIn(40).orElseThrow(), 0x057C, 0x084D, 2, false);
        assertChipInitState(chipIn(41).orElseThrow(), 0x05C4, 0x084D, 0, true);
        assertChipInitState(chipIn(42).orElseThrow(), 0x05C4, 0x084D, 2, false);

        // Passes 7..23: the intermediate shake cycle at pass 13/17 toggles bit 1 back to 0 without spawning;
        // upper pieces never spawn; next release for subtypes 0 & 2 lands on pass 24 (22 frames after pass 2).
        for (int pass = 7; pass <= 23; pass++) {
            step();
            assertEquals(0x5C920D1BL, rng.getSeed(), "no chips release on skipped cycle or upper pieces at pass " + pass);
        }
        long seedBeforeSecondBurst = rng.getSeed();
        GameRng expected = new GameRng(GameRng.Flavour.S3K, seedBeforeSecondBurst);
        for (int i = 0; i < 4; i++) {
            expected.nextRaw();
        }
        step(); // pass 24 (trace frame 550): second burst for subtypes 0 & 2.
        assertEquals(expected.getSeed(), rng.getSeed(), "22-frame bit-1 cadence triggers next burst");
        List<LrzRockDebrisInstance> freshlyInitialised = activeChips().stream()
                .filter(chip -> !chip.submitsToSpritePass())
                .toList();
        assertEquals(4, freshlyInitialised.size());
        assertTrue(freshlyInitialised.stream().allMatch(chip -> chip.getCentreY() == 0x084D));
    }

    @Test
    void offScreenCrusherChipRetainsRenderBitAcrossInitAndRewindsCleanly() {
        var crusher = spawnCrusher(24, 8);
        step(); // pass 0: release
        assertTrue(crusher.piecesReleased());
        step(); // pass 1: shake frame 1 (piece y -> 0x0841)
        // Camera Y = 0x0720 keeps the crusher (Y=0x081C) inside its rumble window
        // ((0x81C - 0x720 + 0x80) = 0x17C <= 0x200) while placing the spawned chips
        // (Y=0x084D, 4x4 box) strictly below the 224px viewport (bottom 0x0800).
        camera.setY((short) 0x0720);
        step(); // pass 2: chips run loc_904BA off-screen (render_flags bit 7 set, no Draw_Sprite)

        LrzRockDebrisInstance chip = chipIn(34).orElseThrow();
        assertFalse(chip.submitsToSpritePass(), "loc_904BA does not submit to Render_Sprites");
        long seedAfterInit = rng.getSeed();
        int expectedXVel = chip.xVel();
        int expectedYVel = chip.yVel();

        var rewind = new RewindRegistry();
        rewind.register(manager.rewindSnapshottable());
        var afterInitSnapshot = rewind.capture();
        int frameAfterInit = frame;

        // Pass 3: chip MUST survive its first loc_43A6C pass (bit 7 retained from loc_904BA),
        // move once, submit to Render_Sprites (which now clears bit 7 because it is off-screen).
        step();
        assertEquals(seedAfterInit, rng.getSeed());
        assertTrue(chipIn(34).isPresent(), "off-screen chip must survive first loc_43A6C pass");
        assertEquals(1, chip.mappingFrame());
        assertTrue(chip.submitsToSpritePass());
        assertEquals(expectedXVel, chip.xVel());
        assertEquals((short) (expectedYVel + 0x38), chip.yVel());
        int movedX = chip.getCentreX();
        int movedY = chip.getCentreY();

        // Pass 4: loc_43A6C sees cleared render_flags bit 7 and deletes the chip.
        step();
        assertTrue(chipIn(34).isEmpty(), "off-screen chip deletes on second loc_43A6C pass");

        // Force full recreate-on-restore back to afterInitSnapshot: must not re-run loc_904BA
        // or draw RNG again, must match the survive-then-delete lifecycle, and the restored
        // piece must preserve $38 bit 1 so the intermediate shake cycle at pass 13 stays silent.
        manager.setRewindInPlaceRestoreEnabledForTest(false);
        manager.getActiveObjects().stream().toList().forEach(manager::removeDynamicObject);
        rewind.restore(afterInitSnapshot);
        frame = frameAfterInit;
        LrzRockDebrisInstance restored = chipIn(34).orElseThrow();
        assertNotSame(chip, restored);
        assertFalse(restored.submitsToSpritePass());

        step(); // pass 3
        assertEquals(seedAfterInit, rng.getSeed(), "restored chip must not re-run loc_904BA RNG");
        assertTrue(chipIn(34).isPresent());
        assertEquals(movedX, restored.getCentreX());
        assertEquals(movedY, restored.getCentreY());
        assertEquals(1, restored.mappingFrame());

        step(); // pass 4
        assertTrue(chipIn(34).isEmpty());

        // Advance past pass 6 (subtypes 4 & 6 burst) and through pass 13 (restored subtypes 0 & 2
        // skipped cycle) to confirm $38 bit 1 survived rewind.
        step(); // pass 5
        step(); // pass 6: subtypes 4 & 6 burst
        long seedAfterPass6 = rng.getSeed();
        for (int pass = 7; pass <= 15; pass++) {
            step();
            assertEquals(seedAfterPass6, rng.getSeed(),
                    "restored piece bit 1 must keep intermediate shake cycle silent at pass " + pass);
        }
    }

    @Test
    void noRoomBeyondMaskAdmitsNoPiecesEvenWithHolesBeforeCrusher() {
        spawnCrusher(manager.getLastDynamicSlotExclusive() - 2, 0);
        assertTrue(manager.activeObjectsOfType(LrzRockCrusherPieceInstance.class).isEmpty());
        assertEquals(0, rng.getSeed());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void onlyTheAllocatedChipsConsumeRandomNumbers(int room) {
        int lastSlot = manager.getLastDynamicSlotExclusive() - 1;
        // One mask and eight pieces fill the slots after the crusher, except for room.
        spawnCrusher(lastSlot - 9 - room, 8);
        step();
        step();
        step();
        assertEquals(room, activeChips().size());
        if (room == 0) {
            assertEquals(0L, rng.getSeed());
            return;
        }
        var expected = new GameRng(GameRng.Flavour.S3K, 0L);
        int draw = expected.nextRaw();
        assertEquals(expected.getSeed(), rng.getSeed());
        var onlyChip = chipIn(lastSlot).orElseThrow();
        assertEquals(0, onlyChip.getSpawn().subtype());
        assertEquals(0x200 + (draw & 0x1FF), onlyChip.xVel());
        assertEquals(-(((draw >>> 16) & 0x1FF) + 0x300), onlyChip.yVel());
    }

    private LrzRockCrusherObjectInstance spawnCrusher(int slot, int pieceCount) {
        var crusher = manager.createDynamicObjectAtSlot(() -> new LrzRockCrusherObjectInstance(
                new ObjectSpawn(CRUSHER_X, CRUSHER_Y, Sonic3kObjectIds.SPIKER, 2, 0, false, 0)), slot);
        step();
        var pieces = manager.activeObjectsOfType(LrzRockCrusherPieceInstance.class);
        assertEquals(pieceCount, pieces.size());
        assertEquals(java.util.stream.IntStream.range(slot + 2, slot + 2 + pieceCount).boxed().toList(),
                pieces.stream().map(AbstractObjectInstance::getSlotIndex).sorted().toList(),
                "the mask and eight pieces must follow the crusher even with lower slots available");
        return crusher;
    }

    private void assertChipInitState(LrzRockDebrisInstance chip, int expectedX, int expectedY,
                                     int expectedSubtype, boolean expectPositiveXVel) {
        assertEquals(expectedX, chip.getCentreX());
        assertEquals(expectedY, chip.getCentreY());
        assertEquals(expectedSubtype, chip.getSpawn().subtype());
        assertEquals(0, chip.mappingFrame(), "loc_904BA leaves mapping_frame at 0");
        assertFalse(chip.submitsToSpritePass(), "loc_904BA does not call Draw_Sprite");
        if (expectPositiveXVel) {
            assertTrue(chip.xVel() >= 0x200 && chip.xVel() <= 0x3FF, "positive xVel: " + chip.xVel());
        } else {
            assertTrue(chip.xVel() <= -0x200 && chip.xVel() >= -0x3FF, "negative xVel: " + chip.xVel());
        }
        assertTrue(chip.yVel() <= -0x300 && chip.yVel() >= -0x4FF, "upward yVel: " + chip.yVel());
    }

    private void step() {
        manager.update(camera.getX(), player, List.of(), frame);
        manager.refreshPostCameraRenderState();
        frame++;
    }

    private LrzRockCrusherPieceInstance pieceIn(int slot) {
        return manager.getActiveObjects().stream()
                .filter(LrzRockCrusherPieceInstance.class::isInstance)
                .map(LrzRockCrusherPieceInstance.class::cast)
                .filter(object -> object.getSlotIndex() == slot)
                .findFirst().orElseThrow();
    }

    private Optional<LrzRockDebrisInstance> chipIn(int slot) {
        return manager.getActiveObjects().stream()
                .filter(LrzRockDebrisInstance.class::isInstance)
                .map(LrzRockDebrisInstance.class::cast)
                .filter(object -> object.getSlotIndex() == slot)
                .findFirst();
    }

    private List<LrzRockDebrisInstance> activeChips() {
        return manager.getActiveObjects().stream()
                .filter(LrzRockDebrisInstance.class::isInstance)
                .map(LrzRockDebrisInstance.class::cast)
                .toList();
    }

    /** Full-solid floor across the crusher's test area so {@code ObjCheckFloorDist} stays negative. */
    private static Level buriedFloorLevel() {
        var map = new Map(2, 16, 18);
        var block = new Block();
        for (int cy = 0; cy < 8; cy++) {
            for (int cx = 0; cx < 8; cx++) {
                block.setChunkDesc(cx, cy, new ChunkDesc(0xF001));
            }
        }
        for (int by = 0; by < 18; by++) {
            for (int bx = 0; bx < 16; bx++) {
                map.setValue(0, bx, by, (byte) 0);
            }
        }
        var chunk = new Chunk();
        chunk.setSolidTileIndex(1);
        chunk.setSolidTileAltIndex(1);
        byte[] heights = new byte[16];
        Arrays.fill(heights, (byte) 16);
        var solid = new SolidTile(1, heights, heights.clone(), (byte) 0);
        Level level = mock(Level.class);
        when(level.getMap()).thenReturn(map);
        when(level.getBlockPixelSize()).thenReturn(128);
        when(level.getChunksPerBlockSide()).thenReturn(8);
        when(level.getLayerWidthBlocks(anyInt())).thenReturn(16);
        when(level.getLayerHeightBlocks(anyInt())).thenReturn(18);
        when(level.getBlockCount()).thenReturn(1);
        when(level.getBlock(anyInt())).thenReturn(block);
        when(level.getChunk(1)).thenReturn(chunk);
        when(level.getChunkCount()).thenReturn(2);
        when(level.getSolidTile(1)).thenReturn(solid);
        when(level.getMaxX()).thenReturn(0x1000);
        when(level.getMaxY()).thenReturn(0x1000);
        return level;
    }

    /** Captures the live RNG seed at an intermediate SST slot between the pieces and spawned chips. */
    private static final class RngOrderProbe extends AbstractObjectInstance {
        private long lastSeenSeed = -1L;
        private int updates;

        private RngOrderProbe() {
            super(new ObjectSpawn(CRUSHER_X, CRUSHER_Y, 0, 0, 0, false, 0), "RngOrderProbe");
        }

        @Override
        public boolean isPersistent() {
            return true;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity playerEntity) {
            updates++;
            lastSeenSeed = services().rng().getSeed();
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }
}

package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameRng;
import com.openggf.game.GameServices;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.level.LevelManager;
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

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@code sub_439EC} (sonic3k.asm:89070-89101 at the pinned skdisasm): a grinding boulder throws a
 * {@code loc_43A6C} chip every fourth level frame while {@code render_flags} bit 7 -- written by the
 * previous Render_Sprites pass from the {@code $20 x $20} box -- is set, allocates the chip with
 * {@code AllocateObjectAfterCurrent} and only then draws {@code Random_Number}.
 */
class TestLrzSpikeBallChipThrow {
    private static final int LEFT = 0x0EB8;
    private static final int TOP = 0x018D;
    /** Swung X is {@code $44 + (cos(angle) asr 2)}; at angle 0 that is {@code $44 + $40}. */
    private static final int CENTRE_X = LEFT - 0x18;
    private static final int BASE_X = CENTRE_X - 0x40;
    private static final int BASE_Y = 0x0220;
    private static final long SEED = 0xEED4A6EBL;

    private final Camera camera = mock(Camera.class);
    private final GameRng rng = new GameRng(GameRng.Flavour.S3K, SEED);
    private TestablePlayableSprite player;
    private ObjectManager manager;
    private int frame;

    @BeforeEach
    void setUp() {
        var module = new Sonic3kGameModule();
        TestEnvironment.configureGameModuleFixture(module);
        player = new TestablePlayableSprite("sonic", (short) (LEFT + 0xA0), (short) (TOP + 0x70));
        var renderer = mock(PatternSpriteRenderer.class);
        var render = mock(ObjectRenderManager.class);
        when(render.getRenderer(anyString())).thenReturn(renderer);
        when(renderer.isReady()).thenReturn(true);
        when(camera.getWidth()).thenReturn((short) 320);
        when(camera.getHeight()).thenReturn((short) 224);
        when(camera.getX()).thenReturn((short) LEFT);
        when(camera.getY()).thenReturn((short) TOP);
        when(camera.getXCopy()).thenReturn((short) LEFT);
        when(camera.getYCopy()).thenReturn((short) TOP);
        when(camera.getFocusedSprite()).thenReturn(player);
        var level = mock(LevelManager.class);
        when(level.getFrameCounter()).thenAnswer(invocation -> frame);
        var services = new TestObjectServices() {
            @Override public int romZoneId() { return 9; }
            @Override public ObjectRenderManager renderManager() { return render; }
            @Override public void playSfx(int id) { }
        }.withLevelManager(level).withCamera(camera)
                .withGameModule(module).withGameState(GameServices.gameState()).withRng(rng);
        manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null,
                GameServices.graphics(), camera, services);
        when(level.getObjectManager()).thenReturn(manager);
        manager.enableExecThenLoadPlacement();
        manager.enforceSlotLimit();
        manager.reset(LEFT);
    }

    @AfterEach
    void tearDown() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @Test
    void boulderOverlappingTheLeftEdgeThrowsOneChipPerFourthFrame() {
        int slot = 30;
        manager.createDynamicObjectAtSlot(() -> new LrzSpikeBallObjectInstance(
                new ObjectSpawn(BASE_X, BASE_Y, 0x22, 0, 0, false, 0)), slot);

        // Frame 0 passes the clock gate, but the initializer's move.b #4,render_flags left bit 7
        // clear for this same-frame first pass (sonic3k.asm:88887).
        step();
        assertEquals(SEED, rng.getSeed());
        assertTrue(chipIn(slot + 1).isEmpty());
        int boulderX = boulder(slot).getCentreX();
        assertTrue(boulderX < LEFT && boulderX + 0x20 > LEFT,
                "the centre is off the left edge but the $20 render box overlaps it: " + boulderX);

        for (int i = 1; i < 4; i++) {
            step();
            assertEquals(SEED, rng.getSeed(), "Level_frame_counter & 3 gates frame " + i);
        }

        // Frame 4: the previous pass published bit 7 for the overlapping box, so exactly one
        // Random_Number draw follows a successful allocation.
        GameRng expected = new GameRng(GameRng.Flavour.S3K, SEED);
        int draw = expected.nextRaw();
        step();
        assertEquals(expected.getSeed(), rng.getSeed());
        int x = boulder(slot).getCentreX();
        int y = boulder(slot).getCentreY();
        LrzRockDebrisInstance chip = chipIn(slot + 1).orElseThrow();
        int xVel = (short) ((draw & 0x1FF) - 0x100);
        int yVel = (short) (((draw >>> 16) & 0x1FF) - 0x400);
        assertEquals(xVel, chip.xVel());
        assertEquals(yVel + 0x38, chip.yVel(), "MoveSprite already ran in the same-frame pass");
        assertEquals((x + (xVel >> 4) + (xVel >> 8)) & 0xFFFF, chip.getCentreX());
        assertEquals((y + 0x20 + (yVel >> 8)) & 0xFFFF, chip.getCentreY());
        assertTrue(chip.getCentreX() + 4 < LEFT);
        // loc_43A6C (sonic3k.asm:89105-89115) reads the chip's own bit 7 next turn.
        var rewind = new RewindRegistry();
        rewind.register(manager.rewindSnapshottable());
        var afterThrow = rewind.capture();
        int nextFrame = frame;
        step();
        assertTrue(chipIn(slot + 1).isEmpty());

        manager.setRewindInPlaceRestoreEnabledForTest(false);
        manager.getActiveObjects().stream().toList().forEach(manager::removeDynamicObject);
        rewind.restore(afterThrow);
        frame = nextFrame;
        assertNotSame(chip, chipIn(slot + 1).orElseThrow());
        step();
        assertTrue(chipIn(slot + 1).isEmpty(), "restored debris must not get a second creation pass");
        assertEquals(expected.getSeed(), rng.getSeed());
    }

    @Test
    void armedSwingKeepsItsSlotBeyondThePlacementWindowUntilItBreaksLoose() {
        int slot = 30;
        int anchor = player.getCentreX() + 0x40;
        manager.createDynamicObjectAtSlot(() -> new LrzSpikeBallObjectInstance(
                new ObjectSpawn(anchor, player.getCentreY(), 0x22, 0xC0, 0, false, 0)), slot);
        var boulder = boulder(slot);
        int farLeft = LEFT - 0x240;
        assertTrue(boulder.isCustomOutOfRange(farLeft));
        step();
        assertTrue(boulder.armed());
        assertFalse(boulder.rolling());
        assertFalse(boulder.isCustomOutOfRange(farLeft), "armed swings dispatch directly to Draw_Sprite");

        // loc_4385C and loc_4387E (sonic3k.asm:88933-88953) compare before decrementing
        // and keep decrementing on the pass that installs the rolling routine.
        when(camera.getX()).thenReturn((short) farLeft);
        when(camera.getXCopy()).thenReturn((short) farLeft);
        while (frame < 32) {
            step();
        }
        assertFalse(boulder(slot).rolling());
        assertEquals(0xC0, boulder.angle());
        step();
        assertTrue(boulder(slot).rolling());
        assertEquals(-0x400, boulder.xVel());
        assertEquals(0xBE, boulder.angle());
    }

    @Test
    void debugPlacementDoesNotArmAnOtherwiseEligibleSwing() {
        player.setDebugMode(true);
        manager.createDynamicObjectAtSlot(() -> new LrzSpikeBallObjectInstance(
                new ObjectSpawn(player.getCentreX() + 0x40, player.getCentreY(), 0x22, 0xC0, 0, false, 0)), 30);
        step();
        assertFalse(boulder(30).armed());
        player.setDebugMode(false);
        step();
        assertTrue(boulder(30).armed());
    }

    @Test
    void failedAllocationDrawsNoRandomNumber() {
        int slot = manager.getLastDynamicSlotExclusive() - 1;
        manager.createDynamicObjectAtSlot(() -> new LrzSpikeBallObjectInstance(
                new ObjectSpawn(LEFT + 0xA0, BASE_Y, 0x22, 0, 0, false, 0)), slot);
        for (int i = 0; i < 9; i++) {
            step();
        }
        // AllocateObjectAfterCurrent finds nothing above the last dynamic slot (bne locret_43A6A).
        assertEquals(SEED, rng.getSeed());
        assertFalse(manager.getActiveObjects().stream().anyMatch(LrzRockDebrisInstance.class::isInstance));
    }

    private void step() {
        manager.update(camera.getX(), player, List.of(), frame);
        manager.refreshPostCameraRenderState();
        frame++;
    }

    private LrzSpikeBallObjectInstance boulder(int slot) {
        return manager.getActiveObjects().stream()
                .filter(LrzSpikeBallObjectInstance.class::isInstance)
                .map(LrzSpikeBallObjectInstance.class::cast)
                .filter(object -> object.getSlotIndex() == slot).findFirst().orElseThrow();
    }

    private Optional<LrzRockDebrisInstance> chipIn(int slot) {
        return manager.getActiveObjects().stream()
                .filter(LrzRockDebrisInstance.class::isInstance)
                .map(LrzRockDebrisInstance.class::cast)
                .filter(object -> object.getSlotIndex() == slot).findFirst();
    }
}

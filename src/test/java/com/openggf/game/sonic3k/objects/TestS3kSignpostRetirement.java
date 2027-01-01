package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameStateManager;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestS3kSignpostRetirement {
    private final SonicConfigurationService config = SonicConfigurationService.createStandalone();
    private final Camera camera = new Camera(config);
    private final GameStateManager state = new GameStateManager();
    private final Sonic sonic = new Sonic("sonic", (short) 0, (short) 0);
    private final Tails tails = new Tails("tails", (short) 0, (short) 0);
    private final ObjectRenderManager art = mock(ObjectRenderManager.class);
    private int zone;
    private ObjectManager objects;
    private S3kSignpostInstance sign;
    private S3kSignpostStubChild stub;

    @BeforeEach
    void setUp() {
        var module = new Sonic3kGameModule();
        TestEnvironment.configureGameModuleFixture(module);
        camera.setFocusedSprite(sonic);
        var services = new TestObjectServices() {
            @Override public ObjectRenderManager renderManager() { return art; }
            @Override public int romZoneId() { return zone; }
        }.withCamera(camera).withConfiguration(config).withGameState(state)
                .withGameModule(module).withSidekicks(List.of(tails));
        objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0,
                null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.reset(0);
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        // Keep one lower slot for Obj_LevelResults so it cannot execute on allocation.
        sign = objects.createDynamicObjectAtSlot(() -> new S3kSignpostInstance(160, 0),
                objects.firstFreeDynamicSlot() + 1);
        sonic.setAir(false);
        tails.setAir(true);
    }

    @ParameterizedTest
    @CsvSource({"sonic,1,0", "knuckles,2,1"})
    void firstFallingPassTurnsTheSignAndRestartShowsTheFirstFace(String character, int face, int restart) {
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, character);
        var board = mock(PatternSpriteRenderer.class);
        when(art.getRenderer(Sonic3kObjectArtKeys.END_SIGN)).thenReturn(board);
        when(board.isReady()).thenReturn(true);
        // ObjSlot_EndSigns starts at mapping 0. Animate_Raw then increments
        // the cursor before looking up the next picture and holds it twice.
        int[] spin = {4, 5, 6, face, 4, 5, 6, 3, 4, 5, 6, restart, 4};
        for (int pass = 0; pass <= 2 * spin.length; pass++) {
            tick();
            sign.appendRenderCommands(List.of());
            int expected = pass == 0 ? 0 : spin[(pass - 1) / 2];
            verify(board, description(character + " sign at update " + pass))
                    .drawFrameIndex(expected, sign.getWorldX(), sign.getWorldY(), false, false);
            clearInvocations(board);
        }
    }

    private void reachResults() {
        try (var terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkFloorDist(anyInt(), anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(-1, (byte) 0, 0));
            for (int i = 0; i < 200 && !state.isEndOfLevelActive(); i++) tick();
        }
        assertTrue(state.isEndOfLevelActive());
        assertTrue(sonic.isObjectControlled());
        assertTrue(tails.isControlLocked());
        objects.removeDynamicObject(objects.activeObjectsOfType(S3kResultsScreenObjectInstance.class).getFirst());
        stub = objects.activeObjectsOfType(S3kSignpostStubChild.class).getFirst();
    }

    @AfterEach void resetBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        TestEnvironment.resetAll();
    }

    private void tick() {
        objects.update(camera.getX(), sonic, List.of(tails), 1, false);
    }

    @Test
    void onlyTheSignDrawsOnWithdrawalAndBothSlotsClearOnNextDispatch() {
        reachResults();
        var face = mock(PatternSpriteRenderer.class);
        var post = mock(PatternSpriteRenderer.class);
        when(art.getRenderer(Sonic3kObjectArtKeys.END_SIGN)).thenReturn(face);
        when(art.getRenderer(Sonic3kObjectArtKeys.SIGNPOST_STUB)).thenReturn(post);
        when(face.isReady()).thenReturn(true);
        when(post.isReady()).thenReturn(true);
        int parentSlot = sign.getSlotIndex(), childSlot = stub.getSlotIndex();
        assertEquals(parentSlot + 1, childSlot);
        state.setEndOfLevelActive(false);
        tails.setAir(false);
        camera.setY((short) (sign.getY() + 0x80));
        tick();
        assertSame(sign, S3kSignpostInstance.activeSignpost(objects));
        stub.appendRenderCommands(List.of());
        verify(post).drawFrameIndex(0, stub.getX(), stub.getY(), false, false);
        clearInvocations(post);

        camera.setY((short) (camera.getY() + 1));
        tick();
        assertSame(sign, NativeSstSlotAccess.currentOwner(objects, parentSlot));
        assertSame(stub, NativeSstSlotAccess.currentOwner(objects, childSlot));
        assertFalse(tails.isObjectControlled(), "the results latch had already cleared");
        var pending = objects.rewindSnapshottable().capture();
        for (int pass = 0; pass < 2; pass++) {
            if (pass == 1) {
                objects.resetForSynchronousActTransition(0);
                objects.rewindSnapshottable().restore(pending);
            }
            var owner = assertInstanceOf(S3kSignpostInstance.class, NativeSstSlotAccess.currentOwner(objects, parentSlot));
            var child = assertInstanceOf(S3kSignpostStubChild.class, NativeSstSlotAccess.currentOwner(objects, childSlot));
            if (pass == 1) {
                assertNotSame(sign, owner);
                assertNotSame(stub, child);
            }
            assertNull(S3kSignpostInstance.activeSignpost(objects));
            owner.appendRenderCommands(List.of());
            child.appendRenderCommands(List.of());
            verify(face).drawFrameIndex(anyInt(), eq(owner.getX()), eq(owner.getY()), eq(false), eq(false));
            verifyNoInteractions(post);
            clearInvocations(face);
            var spawn = new ObjectSpawn(owner.getX(), owner.getY(), Sonic3kObjectIds.HIDDEN_MONITOR,
                    3, 0, false, owner.getY());
            var marker = objects.createDynamicObject(() -> new S3kHiddenMonitorInstance(spawn));
            assertTrue(objects.firstFreeDynamicSlot() > childSlot);
            tick();
            assertFalse(marker.isDestroyed());
            assertTrue(objects.activeObjectsOfType(Sonic3kMonitorObjectInstance.class).isEmpty());
            assertNull(NativeSstSlotAccess.currentOwner(objects, parentSlot));
            assertNull(NativeSstSlotAccess.currentOwner(objects, childSlot));
            assertEquals(parentSlot, objects.firstFreeDynamicSlot());
        }
    }

    @Test
    void carriedSignAndStubMoveWithTheWorldBeforeTheirNextDispatch() {
        reachResults();
        int x = sign.getX(), y = sign.getY();
        // MGZ and CNZ carry persistent objects through the offset-only callback.
        sign.onCarriedAcrossSeamlessTransition(-64, 512);
        stub.onCarriedAcrossSeamlessTransition(-64, 512);
        camera.setY((short) 512);
        assertEquals(x - 64, sign.getX());
        assertEquals(y + 512, sign.getY());
        assertEquals(sign.getX(), stub.getX());
        assertEquals(sign.getY() + 0x18, stub.getY());
        tick();
        assertSame(sign, S3kSignpostInstance.activeSignpost(objects));
        assertEquals(y + 512, sign.getY());
    }

    @Test
    void deathEggSignFallsWithTheOpeningFloorThenStopsAtTheNextSurface() {
        reachResults();
        int start = sign.getY();
        state.setEndOfLevelActive(false);
        try (var terrain = mockStatic(ObjectTerrainUtils.class)) {
            var gap = new TerrainCheckResult(8, (byte) 0, 0);
            terrain.when(() -> ObjectTerrainUtils.checkFloorDist(eq(sign.getX()), anyInt(), eq(0x1E)))
                    .thenReturn(gap);
            tick();
            terrain.verifyNoInteractions();
            zone = Sonic3kZoneIds.ZONE_DEZ;
            for (int pass = 0; pass < 8; pass++) tick();
            // MoveSprite integrates the previous velocity before adding $38.
            assertEquals(start + 6, sign.getY());
            assertEquals(sign.getY() + 0x18, stub.getY());
            terrain.when(() -> ObjectTerrainUtils.checkFloorDist(sign.getX(), sign.getY(), 0x1E))
                    .thenReturn(new TerrainCheckResult(-2, (byte) 0, 0));
            tick();
            assertEquals(start + 4, sign.getY());
            tick();
            assertEquals(start + 4, sign.getY(), "the new fall starts with zero vertical speed");
        }
    }

    @Test
    void outOfRangeSignLeavesTheGroundedSidekickAloneEvenDuringResults() {
        reachResults();
        tails.setAir(false);
        tails.setXSpeed((short) 0x180);
        camera.setX((short) (sign.getX() + 0x100));
        tick();
        assertNull(S3kSignpostInstance.activeSignpost(objects));
        assertFalse(tails.isObjectControlled());
        assertEquals(0x180, tails.getXSpeed());
        tick();
        assertFalse(tails.isObjectControlled());
    }

    @Test
    void groundedSidekickStillReceivesTheEndingPoseInRangeDuringResults() {
        reachResults();
        tails.setAir(false);
        tails.setXSpeed((short) 0x180);
        tick();
        assertTrue(tails.isObjectControlled());
        assertFalse(tails.isControlLocked());
        assertEquals(0, tails.getXSpeed());
    }
}

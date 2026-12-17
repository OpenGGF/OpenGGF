package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.rewind.RewindSnapshotDiff;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestMhzStickyVine {
    private static final int X = 0xC0, Y = 0x70;
    private Camera camera;
    private TestablePlayableSprite player;
    private final RewindRegistry rewind = new RewindRegistry();
    private final PatternSpriteRenderer renderer = mock(PatternSpriteRenderer.class);
    private ObjectManager manager;

    @BeforeEach
    void setUp() {
        // Restoring the player also restores the session's speed shoes timer.
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        camera = new Camera(SonicConfigurationService.createStandalone());
        player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        camera.setFocusedSprite(player);
        var render = mock(ObjectRenderManager.class);
        when(render.getRenderer(Sonic3kObjectArtKeys.MHZ_STICKY_VINE)).thenReturn(renderer);
        when(renderer.isReady()).thenReturn(true);
        var services = new TestObjectServices() {
            @Override public ObjectRenderManager renderManager() { return render; }
            @Override public ObjectPlayerQuery playerQuery() { return new ObjectPlayerQuery(() -> player, List::of); }
        };
        services.withCamera(camera).withGameState(GameServices.gameState())
                .withGameModule(GameModuleRegistry.getCurrent());
        manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.reset(0);
        rewind.register(manager.rewindSnapshottable());
        player.setCentreX((short) (X + 8));
        player.setCentreY((short) Y);
        player.setAir(true);
    }

    @AfterEach
    void tearDown() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @Test
    void twoVinesAllocateInOrderAndOnlyTheChildrenDrawUntilTheSharedRangeTail() {
        var first = vine(20, X, Y);
        var second = vine(21, X + 16, Y + 48);
        step(0);
        assertEquals(4, manager.getActiveObjects().size());
        assertEquals(X, at(22).getX());
        assertEquals(X + 16, at(23).getX());
        first.appendRenderCommands(List.of());
        second.appendRenderCommands(List.of());
        verifyNoInteractions(renderer);
        at(22).appendRenderCommands(List.of());
        verify(renderer, times(8)).drawFrameIndex(0, X, Y, false, false);
        step(0x17F);
        assertEquals(4, manager.getActiveObjects().size());
        step(0x180);
        assertTrue(manager.getActiveObjects().isEmpty());
        assertTrue(first.isDestroyedRespawnable());
        assertTrue(second.isDestroyedRespawnable());
    }

    @Test
    void interveningVineReusesTheReferencedSlotDuringTheSamePass() {
        vine(19, X, Y);
        vine(20, X + 0x100, Y);
        step(0x180); // Init returns before the coarse range test.
        assertNotNull(at(21), "the first vine creates its display child");
        assertEquals(X, at(21).getX());
        var oldDisplay = at(22);
        assertEquals(X + 0x100, oldDisplay.getX());
        step(0x180); // The first pair retires, freeing 19 and 21.
        assertNull(at(21));
        assertSame(oldDisplay, at(22));
        vine(21, X + 0x200, Y);
        step(0x280); // Slot 20 must release 22 before slot 21 initializes.
        assertEquals(X + 0x200, at(22).getX());
        assertNull(at(23));
        assertEquals(2, manager.getActiveObjects().size());
    }

    @Test
    void noLaterSlotDeletesTheParentEvenWhenLowerSlotsAreVacant() {
        var root = vine(manager.getLastDynamicSlotExclusive() - 1, X, Y);
        step(0);
        assertTrue(manager.getActiveObjects().isEmpty());
        assertTrue(root.isDestroyed());
        assertFalse(root.isDestroyedRespawnable());
    }

    @Test
    void initCannotCaptureAndOnlyTheFollowingPassPullsAfterRewind() {
        var root = vine(20, X, Y);
        step(0);
        player.setCentreX((short) (X + 24));
        step(0);
        assertEquals(X + 24, player.getCentreX(), "init returns before the overlap scan");
        player.setCentreX((short) (X + 8));
        step(0);
        assertEquals(X + 8, player.getCentreX());
        var held = rewind.capture();
        var sprite = player.captureRewindState();
        var display = at(21);
        step(0);
        assertEquals(X + 7, player.getCentreX());
        assertEquals(0xC000, player.getXSubpixelRaw());
        var expected = rewind.capture();

        manager.setRewindInPlaceRestoreEnabledForTest(false);
        step(0x180);
        assertTrue(manager.getActiveObjects().isEmpty());
        player.restoreRewindState(sprite);
        rewind.restore(held);
        assertNotSame(root, at(20));
        assertNotSame(display, at(21));
        step(0);
        assertEquals(X + 7, player.getCentreX());
        assertEquals(0xC000, player.getXSubpixelRaw());
        var actual = rewind.capture();
        for (String key : expected.entries().keySet()) {
            var diff = RewindSnapshotDiff.diffKey(key, expected.get(key), actual.get(key));
            assertTrue(diff.isEmpty(), diff::toString);
        }
        at(21).appendRenderCommands(List.of());
        var order = inOrder(renderer);
        for (int i = 7; i >= 0; i--) order.verify(renderer).drawFrameIndex(0, X + i, Y, false, false);
    }

    @Test
    void retractionDrawsThePreviousFixedPointEndpointFromTipToAnchor() {
        vine(20, X, Y);
        step(0);
        step(0);
        player.setSpindash(true);
        step(0);
        player.setSpindash(false);
        for (int i = 0; i < 16; i++) {
            player.setCentreX((short) X);
            player.setCentreY((short) (Y - 8));
            player.setSubpixelRaw(0, 0x8000);
            step(0);
        }
        // The final vertical pull adds 1/8 pixel. The display reads
        // 104.625, 98.625 and 92.84375 before each retraction step.
        assertEquals(Y - 8, player.getCentreY());
        assertEquals(0xA000, player.getYSubpixelRaw());
        assertNotNull(at(21), "the display child drives the retraction");
        var order = inOrder(renderer);
        for (int tipY : List.of(105, 100, 95)) {
            step(0);
            at(21).appendRenderCommands(List.of());
            order.verify(renderer).drawFrameIndex(0, X, tipY, false, false);
            order.verify(renderer).drawFrameIndex(0, X, Y, false, false);
        }
        // With -$600 initial velocity and +$38 acceleration, pass 58
        // reaches Y. Pass 59 observes zero, 60 captures and 61 pulls.
        for (int pass = 4; pass <= 60; pass++) step(0);
        assertEquals(0xA000, player.getYSubpixelRaw());
        step(0);
        assertEquals(0xC000, player.getYSubpixelRaw());
    }

    private MhzStickyVineObjectInstance vine(int slot, int x, int y) {
        return manager.createDynamicObjectAtSlot(() -> new MhzStickyVineObjectInstance(
                new ObjectSpawn(x, y, 0x0A, 0, 0, false, y)), slot);
    }

    private AbstractObjectInstance at(int slot) {
        return NativeSstSlotAccess.currentOwner(manager, slot);
    }

    private void step(int cameraX) {
        camera.setX((short) cameraX);
        manager.update(cameraX, player, List.of(), 0, false);
    }
}

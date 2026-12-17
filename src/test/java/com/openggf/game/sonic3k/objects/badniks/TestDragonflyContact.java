package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameStateManager;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.game.sonic3k.objects.Sonic3kPointsObjectInstance;
import com.openggf.game.sonic3k.objects.badniks.DragonflyBadnikInstance.LinkedBodyChild;
import com.openggf.game.sonic3k.objects.badniks.DragonflyBadnikInstance.WingChild;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestDragonflyContact {
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final TestablePlayableSprite player = new TestablePlayableSprite("tails", (short) 180, (short) 120);
    private final RewindRegistry rewind = new RewindRegistry();
    private final PatternSpriteRenderer renderer = mock(PatternSpriteRenderer.class);
    private ObjectManager manager;
    private DragonflyBadnikInstance body;
    private int wingSlot;

    @BeforeEach
    void setUp() {
        camera.setFocusedSprite(player);
        var render = mock(ObjectRenderManager.class);
        when(render.getRenderer(Sonic3kObjectArtKeys.DRAGONFLY)).thenReturn(renderer);
        when(renderer.isReady()).thenReturn(true);
        var services = new TestObjectServices() {
            @Override public ObjectRenderManager renderManager() { return render; }
        };
        services.withCamera(camera).withGameState(new GameStateManager()).withGameModule(new Sonic3kGameModule());
        manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.enableExecThenLoadPlacement();
        manager.enforceSlotLimit();
        manager.reset(0);
        rewind.register(manager.rewindSnapshottable());
        manager.setRewindInPlaceRestoreEnabledForTest(false);
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
        body = manager.createDynamicObject(() -> new DragonflyBadnikInstance(
                new ObjectSpawn(160, 112, Sonic3kObjectIds.DRAGONFLY, 0, 0, false, 112)));
        body.update(0, null);
        body.refreshPostCameraRenderState();
        body.update(1, null);
        step();
        wingSlot = body.getSlotIndex() + 1;
        assertInstanceOf(WingChild.class, at(wingSlot));
        assertEquals(7, manager.activeObjectsOfType(LinkedBodyChild.class).size());
    }

    @AfterEach
    void resetCameraBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @Test
    void defeatedBodyKeepsEveryChildThroughTheScoreAllocation() {
        // Translate the relative motion at the MHZ Dragonfly hit to a fresh origin.
        for (int i = 0; i < 161; i++) step();
        assertEquals(150, body.getX());
        assertEquals(81, body.getY());
        assertEquals(0x98, assertInstanceOf(LinkedBodyChild.class, at(wingSlot + 1)).getCollisionFlags());
        at(wingSlot).appendRenderCommands(List.of());
        verify(renderer).drawFrameIndexForcedPriority(anyInt(), eq(150), eq(81), eq(false), eq(false), eq(-1), eq(true));
        clearInvocations(renderer);
        body.onPlayerAttack(player, null);
        step();
        var wing = assertInstanceOf(WingChild.class, at(wingSlot));
        wing.appendRenderCommands(List.of());
        assertEquals(150, wing.getX());
        assertEquals(81, wing.getY());
        int[] expectedX = {150, 153, 156, 160, 163, 166, 169};
        for (int i = 0; i < 7; i++) {
            var link = assertInstanceOf(LinkedBodyChild.class, at(wingSlot + i + 1));
            link.appendRenderCommands(List.of());
            assertEquals(expectedX[i], link.getX());
            assertEquals(93 + i * 5, link.getY());
            assertEquals(0, link.getCollisionFlags());
            assertFalse(link.publishesTouchResponseListEntryThisFrame());
        }
        verifyNoInteractions(renderer);
        assertTrue(manager.activeObjectsOfType(Sonic3kPointsObjectInstance.class).getFirst().getSlotIndex() > wingSlot + 7);
        step();
        for (int i = 0; i < 8; i++) assertNull(at(wingSlot + i));
    }

    @Test
    void rangeExitRunsTheActiveFamilyOnceButImmediatelyReleasesTheWaitingBody() {
        for (int i = 0; i < 248; i++) step();
        var waiting = manager.createDynamicObject(() -> new DragonflyBadnikInstance(
                new ObjectSpawn(160, 112, Sonic3kObjectIds.DRAGONFLY, 0, 0, false, 112)));
        camera.setX((short) 384);
        step();
        assertTrue(waiting.isDestroyedRespawnable());
        assertSame(body, at(wingSlot - 1));
        assertEquals(0, body.getCollisionFlags());
        assertFalse(body.publishesTouchResponseListEntryThisFrame());
        assertEquals(161, body.getX());
        assertEquals(161, at(wingSlot).getX());
        assertEquals(59, at(wingSlot).getY());
        for (int i = 1; i <= 7; i++) {
            var link = assertInstanceOf(LinkedBodyChild.class, at(wingSlot + i));
            assertEquals(49, link.getY());
            assertEquals(0, link.getCollisionFlags());
        }
        step();
        assertTrue(body.isDestroyedRespawnable());
        for (int i = -1; i < 8; i++) assertNull(at(wingSlot + i));
    }

    @Test
    void pendingChildrenRecreateWithoutAParentAndExpireOnTheNextDispatch() {
        var active = rewind.capture();
        manager.resetForSynchronousActTransition(0);
        rewind.restore(active);
        manager.validateRewindReferenceClosure();
        manager.removeDynamicObject(manager.activeObjectsOfType(DragonflyBadnikInstance.class).getFirst());
        step();
        var pending = rewind.capture();
        manager.resetForSynchronousActTransition(0);
        rewind.restore(pending);
        manager.validateRewindReferenceClosure();
        assertInstanceOf(WingChild.class, at(wingSlot));
        assertEquals(7, manager.activeObjectsOfType(LinkedBodyChild.class).size());
        step();
        for (int i = 0; i < 8; i++) assertNull(at(wingSlot + i));
    }

    @Test
    void returningLinkWaitsForExactWordEqualityEvenIfTheAnchorCrossesIt() {
        class Anchor extends AbstractObjectInstance implements DragonflyHoverReturnGate {
            int y = 112;
            Anchor() { super(new ObjectSpawn(160, 112, 0, 0, 0, false, 0), "Anchor"); }
            @Override public int getY() { return y; }
            @Override public boolean isHoverReturnGateOpen() { return true; }
            @Override public void appendRenderCommands(List<GLCommand> commands) { }
        }
        var anchor = new Anchor();
        var link = new LinkedBodyChild(body, anchor, 0, 0);
        for (int i = 0; i < 3; i++) link.update(i, null);
        assertTrue(link.isHoverReturnGateOpen());
        assertEquals(100, link.getY());
        anchor.y = 80;
        link.update(3, null);
        assertEquals(101, link.getY());
        anchor.y = 102;
        link.update(4, null);
        assertEquals(102, link.getY());
        anchor.y = 0xFFFA;
        link.update(5, null);
        assertFalse(link.isHoverReturnGateOpen());
        assertEquals(6, link.getY(), "The unsigned +12 target wrapped below the link");
    }

    private AbstractObjectInstance at(int slot) {
        return NativeSstSlotAccess.currentOwner(manager, slot);
    }

    private void step() {
        manager.update(camera.getX(), player, List.of(), 0, false);
    }
}

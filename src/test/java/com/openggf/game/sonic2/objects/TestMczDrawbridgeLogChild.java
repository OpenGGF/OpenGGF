package com.openggf.game.sonic2.objects;

import com.openggf.camera.Camera;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Obj81_Init (s2.asm:57063-57115) allocates its multi-sprite log child in the next free
 * slot; RunObjects dispatches that $81 child later in the same pass through the Obj81
 * entry (s2.asm:57044-57053), and loc_2A1B4 (s2.asm:57176-57194) deletes it before
 * deleting the drawbridge.
 */
class TestMczDrawbridgeLogChild {
    private ObjectManager manager;

    @BeforeEach
    void setUp() {
        GraphicsManager.getInstance().initHeadless();
        ObjectManager[] holder = {null};
        Camera camera = new Camera() {
            @Override public short getX() { return 0; }
            @Override public short getY() { return 0; }
            @Override public short getWidth() { return 320; }
            @Override public short getHeight() { return 224; }
            @Override public boolean isVerticalWrapEnabled() { return false; }
        };
        ObjectServices services = new StubObjectServices() {
            @Override public ObjectManager objectManager() { return holder[0]; }
            @Override public Camera camera() { return camera; }
        }.withPlayerQuery(new ObjectPlayerQuery(() -> null, List::of));
        manager = new ObjectManager(List.of(), new Sonic2ObjectRegistry(), 0, null, null,
                GraphicsManager.getInstance(), camera, services);
        holder[0] = manager;
        manager.reset(0);
    }

    @AfterEach
    void tearDown() {
        GraphicsManager.getInstance().resetState();
    }

    @Test
    void logChildIsARealSlotOwnerWithTheParentsId() {
        MCZDrawbridgeObjectInstance bridge = new MCZDrawbridgeObjectInstance(
                new ObjectSpawn(0x100, 0x160, Sonic2ObjectIds.MCZ_DRAWBRIDGE, 0, 0, false, 0x160), "drawbridge");
        manager.createDynamicObject(() -> bridge);
        int slot = bridge.getSlotIndex();
        manager.update(0, null, List.of(), 1, false);

        AbstractObjectInstance child = NativeSstSlotAccess.currentOwner(manager, slot + 1);
        assertTrue(child instanceof MCZDrawbridgeLogChildInstance, "AllocateObjectAfterCurrent fills the next free slot");
        assertEquals(Sonic2ObjectIds.MCZ_DRAWBRIDGE, child.getLiveObjectId(), "_move.b id(a0),id(a1)");

        manager.update(0, null, List.of(), 2, false);
        assertNull(NativeSstSlotAccess.currentOwner(manager, slot + 2), "the child is allocated once");
    }

    @Test
    void parentTailDeletesTheChildWithItself() {
        MCZDrawbridgeObjectInstance bridge = new MCZDrawbridgeObjectInstance(
                new ObjectSpawn(0x100, 0x160, Sonic2ObjectIds.MCZ_DRAWBRIDGE, 0, 0, false, 0x160), "drawbridge");
        manager.createDynamicObject(() -> bridge);
        int slot = bridge.getSlotIndex();
        manager.update(0, null, List.of(), 1, false);
        assertTrue(NativeSstSlotAccess.currentOwner(manager, slot + 1) instanceof MCZDrawbridgeLogChildInstance);

        manager.postCameraPlacementUpdate(0x800);
        manager.update(0x800, null, List.of(), 2, false);
        assertNull(NativeSstSlotAccess.currentOwner(manager, slot), "loc_2A1B4 deletes the drawbridge");
        assertNull(NativeSstSlotAccess.currentOwner(manager, slot + 1), "DeleteObject2 frees objoff_3C first");
    }
}

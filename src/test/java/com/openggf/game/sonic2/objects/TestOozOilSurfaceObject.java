package com.openggf.game.sonic2.objects;

import com.openggf.camera.Camera;
import com.openggf.game.LevelEventProvider;
import com.openggf.game.sonic2.Sonic2LevelEventManager;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Level_ChkWater (s2.asm:4965-4967) puts Obj07 into the reserved Oil slot ($FFB380),
 * so RunObjects dispatches an $07 callback after the players and before
 * Dynamic_Object_RAM on every pass, including the initial one.
 */
class TestOozOilSurfaceObject {
    private static final int OIL_SLOT = 0x0E;

    private ObjectManager manager;
    private Sonic2LevelEventManager events;

    @BeforeEach
    void setUp() {
        GraphicsManager.getInstance().initHeadless();
        events = mock(Sonic2LevelEventManager.class);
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
            @Override public LevelEventProvider levelEventProvider() { return events; }
            @Override public int romZoneId() { return Sonic2ZoneConstants.ROM_ZONE_OOZ; }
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
    void resetInstallsObj07InTheReservedOilSlot() {
        AbstractObjectInstance oil = NativeSstSlotAccess.currentOwner(manager, OIL_SLOT);
        assertTrue(oil instanceof OilSurfaceObjectInstance, "move.b #ObjID_Oil,(Oil+id).w");
        assertEquals(Sonic2ObjectIds.OIL, oil.getLiveObjectId());

        manager.reset(0x2000);
        assertTrue(NativeSstSlotAccess.currentOwner(manager, OIL_SLOT) instanceof OilSurfaceObjectInstance,
                "a placement reset rebuilds the level-owned slot, as a trace prelude reset does");
    }

    @Test
    void obj07RunsOncePerObjectPass() {
        manager.update(0, null, List.of(), 1, false);
        manager.postCameraPlacementUpdate(0x2000);
        manager.update(0x2000, null, List.of(), 2, false);

        verify(events, times(2)).runOilSurfaceObject();
        assertTrue(NativeSstSlotAccess.currentOwner(manager, OIL_SLOT) instanceof OilSurfaceObjectInstance,
                "the reserved slot never leaves with the camera");
    }
}

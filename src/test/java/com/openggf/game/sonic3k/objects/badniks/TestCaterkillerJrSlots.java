package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestCaterkillerJrSlots {
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final ObjectSpawn spawn = new ObjectSpawn(192, 128, Sonic3kObjectIds.CATERKILLER_JR, 0, 0, false, 0);
    private ObjectManager objects;

    @BeforeEach
    void start() {
        var services = new TestObjectServices().withCamera(camera).withGameModule(new Sonic3kGameModule());
        objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.reset(0);
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
    }

    @AfterEach
    void clearBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @Test
    void firstVisiblePassSetsUpThePlaceholderAndTheNextOneReleasesIt() {
        objects.createDynamicObjectAtSlot(() -> new CaterkillerJrHeadInstance(spawn), 12);
        step(0);
        step(1);
        assertNull(at(13));
        step(2);
        assertInstanceOf(CaterkillerJrBodyInstance.class, at(13));
        assertInstanceOf(CaterkillerJrBodyInstance.class, at(18));
        // First moving body has an eleven-count delay and starts its timer at $38.
        for (int i = 3; i < 71; i++) step(i);
        assertNull(at(19));
        step(71);
        assertNotNull(at(19));
        assertEquals(135, at(19).getX());
        assertEquals(at(13).getY(), at(19).getY());
        assertNull(at(11));
        for (int i = 72; i <= 75; i++) step(i);
        assertEquals(at(14).getX(), at(20).getX());
        assertEquals(at(14).getY(), at(20).getY());
    }

    @Test
    void pulseFollowsItsOwnBodyAcrossRewindAndHoldsTheSlotForTheDeletePass() {
        objects.createDynamicObjectAtSlot(() -> new CaterkillerJrBodyInstance(spawn, 0, 11), 17);
        objects.createDynamicObjectAtSlot(() -> new CaterkillerJrBodyInstance(spawn, 3, 0), 18);
        for (int i = 0; i < 69; i++) step(i);
        assertNull(at(19), "the thin segment never fires");
        step(69);
        assertNotNull(at(19), "the first tall segment needs a later slot");
        assertEquals(135, at(19).getX());
        var rewind = objects.rewindSnapshottable();
        var snapshot = rewind.capture();
        for (int pass = 0; pass < 2; pass++) {
            if (pass != 0) rewind.restore(snapshot);
            for (int i = 70; i <= 82; i++) {
                step(i);
                assertEquals(at(17).getX(), at(19).getX());
                assertEquals(at(17).getY(), at(19).getY());
            }
            step(83);
            assertNull(at(19));
            for (int i = 84; i < 96; i++) step(i);
            assertNull(at(19));
            step(96);
            assertNotNull(at(19));
        }
    }

    @Test
    void missingLaterSlotConsumesOneAttemptWithoutWrappingToTheFront() {
        int last = objects.getLastDynamicSlotExclusive() - 1;
        objects.createDynamicObjectAtSlot(() -> new CaterkillerJrBodyInstance(spawn, 0, 11), last - 1);
        var blocker = objects.createDynamicObjectAtSlot(() -> new CaterkillerJrBodyInstance(spawn, 3, 0), last);
        for (int i = 0; i <= 69; i++) step(i);
        assertSame(blocker, at(last));
        assertEquals(2, objects.getActiveObjects().size());
        objects.removeDynamicObject(blocker);
        for (int i = 70; i < 96; i++) step(i);
        assertNull(at(last));
        step(96);
        assertInstanceOf(CaterkillerJrBodyInstance.Pulse.class, at(last));
    }

    @Test
    void removingTheBodyLeavesItsPulseForOneLastDeleteDispatch() {
        var body = objects.createDynamicObjectAtSlot(() -> new CaterkillerJrBodyInstance(spawn, 0, 11), 17);
        for (int i = 0; i <= 69; i++) step(i);
        var pulse = assertInstanceOf(CaterkillerJrBodyInstance.Pulse.class, at(18));
        objects.removeDynamicObject(body);
        step(70);
        assertSame(pulse, at(18));
        var rewind = objects.rewindSnapshottable();
        var state = rewind.capture();
        step(71);
        assertNull(at(18));
        rewind.restore(state);
        assertNotNull(at(18));
        step(71);
        assertNull(at(18));
    }

    private ObjectInstance at(int slot) {
        return NativeSstSlotAccess.currentOwner(objects, slot);
    }

    private void step(int frame) {
        objects.update(0, null, List.of(), frame, false);
        objects.refreshPostCameraRenderState();
    }
}

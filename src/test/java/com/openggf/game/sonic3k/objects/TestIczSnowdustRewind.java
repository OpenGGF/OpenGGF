package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameStateManager;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestIczSnowdustRewind {
    @AfterEach
    void resetBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void snowdustKeepsItsOwnSlotAndMotionWhenTheEmitterRetires(boolean retire) {
        var camera = new Camera(SonicConfigurationService.createStandalone());
        camera.setX((short) 0x6F0);
        camera.setY((short) 0x2B8);
        var services = new TestObjectServices() {
            private final ObjectPlayerQuery players = new ObjectPlayerQuery(() -> null, List::of);
            @Override public ObjectPlayerQuery playerQuery() { return players; }
        }.withCamera(camera).withGameState(new GameStateManager()).withGameModule(new Sonic3kGameModule());
        var manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0,
                null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.reset(camera.getX());
        var rewind = new RewindRegistry();
        rewind.register(manager.rewindSnapshottable());
        rewind.register(services.rng());

        // The flake gets a lower slot and only starts on the next object pass.
        int slot = manager.firstFreeDynamicSlot();
        var spawn = new ObjectSpawn(0x6F0, 0x2B8, Sonic3kObjectIds.ICZ_SNOW_PILE, 0x18, 0, false, 0);
        var emitter = manager.createDynamicObjectAtSlot(() -> new IczSnowPileObjectInstance(spawn), slot + 1);
        Runnable step = () -> {
            manager.update(camera.getX(), null, List.of(), 0, false);
            manager.refreshPostCameraRenderState();
        };
        step.run();
        if (retire) {
            emitter.stopSnowdustEmitter();
            manager.removeDynamicObject(emitter);
        }
        for (int point = 0; point < 2; point++) {
            var original = flake(manager, slot);
            int startY = original.getY();
            var saved = rewind.capture();
            for (int i = 0; i < 6; i++) step.run();
            int x = original.getX(), y = original.getY();
            long rng = services.rng().getSeed();
            assertNotEquals(startY, y);
            manager.resetForSynchronousActTransition(camera.getX());
            rewind.restore(saved);
            var restored = flake(manager, slot);
            assertNotSame(original, restored);
            assertEquals(startY, restored.getY());
            assertEquals(retire, manager.activeObjectsOfType(IczSnowPileObjectInstance.class).isEmpty());
            for (int i = 0; i < 6; i++) step.run();
            assertEquals(x, restored.getX());
            assertEquals(y, restored.getY());
            assertEquals(rng, services.rng().getSeed());
        }
        // Let the flake's next drawn frame clear its retained on-screen bit.
        var last = flake(manager, slot);
        camera.setY((short) 0x100);
        for (int i = 0; i < 4; i++) step.run();
        assertTrue(last.isDestroyed());
        if (retire) assertEquals(slot, manager.firstFreeDynamicSlot());
    }

    private static AbstractObjectInstance flake(ObjectManager manager, int slot) {
        return manager.activeObjectsOfType(AbstractObjectInstance.class).stream()
                .filter(object -> object.getSlotIndex() == slot).findFirst()
                .orElseThrow(() -> new AssertionError("missing snowdust in slot " + slot));
    }
}

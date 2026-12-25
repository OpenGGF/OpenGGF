package com.openggf.game.sonic2.objects;

import com.openggf.camera.Camera;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.sonic2.ButtonVineTriggerManager;
import com.openggf.game.sonic2.Sonic2ObjectArtKeys;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class TestS2MtzLongPlatformCogGraphRewind {
    private final PatternSpriteRenderer renderer = mock(PatternSpriteRenderer.class);

    private ObjectManager createWorld(List<ObjectSpawn> placements) {
        var camera = new Camera();
        var art = mock(ObjectRenderManager.class);
        when(art.getRenderer(Sonic2ObjectArtKeys.MTZ_COG)).thenReturn(renderer);
        when(renderer.isReady()).thenReturn(true);
        var services = new TestObjectServices() {
            @Override public ObjectRenderManager renderManager() { return art; }
        }.withCamera(camera);
        var objects = new ObjectManager(placements, new Sonic2ObjectRegistry(),
                0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.reset(0);
        return objects;
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void eachCogContinuesReadingItsOwnMovingPlatform(boolean reuse) {
        // Both cogs start in the same place. Only the first platform moves.
        var objects = createWorld(List.of(platform(1), platform(2)));
        var rewind = new RewindRegistry();
        rewind.register(objects.rewindSnapshottable());
        objects.setRewindInPlaceRestoreEnabledForTest(reuse);
        var triggers = ButtonVineTriggerManager.snapshot();
        try {
            ButtonVineTriggerManager.reset();
            ButtonVineTriggerManager.setTrigger(1, true);
            for (int tick = 0; tick < 3; tick++) objects.update(tick, null, null, 0, false);
            var snapshot = rewind.capture();
            var slots = cogs(objects).stream().map(MTZLongPlatformCogInstance::getSlotIndex).toList();
            assertEquals(2, slots.size());
            for (int pass = 0; pass < 3; pass++) {
                if (pass > 0) rewind.restore(snapshot);
                var cogs = cogs(objects);
                assertEquals(slots, cogs.stream().map(MTZLongPlatformCogInstance::getSlotIndex).toList());
                // loc_26EA4 indexes byte_26EBA with distance & 7 (s2.asm:53200-53218).
                // Distances 6, 8, 10, 12 and 14 advance the first cog only.
                int tick = 3;
                for (int frame : new int[]{1, 0, 2, 2, 1}) {
                    assertDraw(cogs.getFirst(), frame);
                    assertDraw(cogs.getLast(), 0);
                    objects.update(tick++, null, null, 0, false);
                }
            }
        } finally {
            ButtonVineTriggerManager.restore(triggers);
        }
    }

    @Test
    void clearingOnePlatformDoesNotHandItsCogToAnotherAtTheSameLocation() {
        var objects = createWorld(List.of());
        var rewind = new RewindRegistry();
        rewind.register(objects.rewindSnapshottable());
        var retired = new MTZLongPlatformObjectInstance(platform(1));
        var moving = new MTZLongPlatformObjectInstance(platform(2));
        objects.addDynamicObject(retired);
        objects.addDynamicObject(moving);
        var triggers = ButtonVineTriggerManager.snapshot();
        try {
            ButtonVineTriggerManager.reset();
            ButtonVineTriggerManager.setTrigger(2, true);
            objects.update(0, null, null, 0, false);
            var before = cogs(objects);
            assertEquals(2, before.size());
            objects.removeDynamicObject(retired);
            var snapshot = rewind.capture();
            for (int pass = 0; pass < 2; pass++) {
                rewind.restore(snapshot);
                objects.update(1, null, null, 0, false);
                var after = cogs(objects);
                assertEquals(2, after.size());
                assertEquals(before.getFirst().getSlotIndex(), after.getFirst().getSlotIndex());
                assertDraw(after.getFirst(), 0);
                assertDraw(after.getLast(), 2);
            }
        } finally {
            ButtonVineTriggerManager.restore(triggers);
        }
    }

    private void assertDraw(MTZLongPlatformCogInstance cog, int frame) {
        cog.appendRenderCommands(List.of());
        verify(renderer).drawFrameIndex(frame, 0xCC, 0x94, true, false);
        clearInvocations(renderer);
    }

    private static ObjectSpawn platform(int button) {
        return new ObjectSpawn(0x100, 0x80, Sonic2ObjectIds.MTZ_LONG_PLATFORM, 0x80 | button,
                0, false, 0, button);
    }

    private static List<MTZLongPlatformCogInstance> cogs(ObjectManager objects) {
        return objects.getActiveObjects().stream().filter(MTZLongPlatformCogInstance.class::isInstance)
                .map(MTZLongPlatformCogInstance.class::cast)
                .sorted(Comparator.comparingInt(MTZLongPlatformCogInstance::getSlotIndex)).toList();
    }
}

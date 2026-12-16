package com.openggf.level;

import com.openggf.camera.Camera;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.FbzFloatingPlatformObjectInstance;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestFbzFloatingPlatformTransition {
    @AfterEach
    void tearDown() {
        TestEnvironment.resetAll();
    }

    @Test
    void lastActOnePlatformRebasesItsLiveWordsThenRetiresFromItsSavedOriginAfterRewind() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        var services = TestEnvironment.objectServices();
        Camera camera = mock(Camera.class);
        when(camera.getWidth()).thenReturn((short) 800);
        when(camera.getHeight()).thenReturn((short) 224);
        when(camera.getX()).thenReturn((short) 0x2D70);
        when(camera.getY()).thenReturn((short) 0x0540);
        var objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null,
                services.graphicsManager(), camera, services);
        var platform = new FbzFloatingPlatformObjectInstance(
                new ObjectSpawn(0x2CE0, 0x06F4, Sonic3kObjectIds.FBZ_FLOATING_PLATFORM, 0, 0, false, 0x06F4));
        objects.addDynamicObjectAtSlot(platform, 35);
        // Advance mode 0 to its peak so live Y differs from the saved $46.
        for (int angle = 0; angle <= 0x40; angle++) {
            objects.update(camera.getX(), null, List.of(), angle + 1, false);
        }
        var carried = objects.snapshotAllLiveSstObjectsForTransition();
        assertEquals(List.of(new TransitionSstOccupant(platform, 35)), carried);
        assertEquals(0x06FC, platform.getY());

        // FBZ1BGE_Normal (sonic3k.asm:108859-108867) retains every live SST.
        var request = SeamlessLevelTransitionRequest.builder(
                        SeamlessLevelTransitionRequest.TransitionType.RELOAD_TARGET_LEVEL)
                .objectSurvivalPolicy(SeamlessLevelTransitionRequest.ObjectSurvivalPolicy.ALL_LIVE_SST)
                .romWorldObjectOffsetRange(4, 94)
                .playerOffset(-0x2E00, 0)
                .build();
        LevelActTransitionExecutor.offsetCarriedObjectsForTransition(carried, request);
        when(camera.getX()).thenReturn((short) 0xFF70);
        assertEquals(0xFEE0, platform.getX());
        assertEquals(0x06FC, platform.getY());
        assertEquals(platform.getX(), platform.getSpawn().x());
        assertEquals(platform.getY(), platform.getSpawn().y());
        assertEquals(0x2CE0, platform.getOutOfRangeReferenceX());

        var rewind = objects.rewindSnapshottable();
        var boundary = rewind.capture();
        // loc_3A620 (sonic3k.asm:78237-78244) still bobs from $46. The saved
        // $44 fails the range check in loc_1B666 (sonic3k.asm:37412-37428).
        objects.update(camera.getX(), null, List.of(), 0x42, false);
        assertEquals(0x06FB, platform.getY());
        assertTrue(objects.snapshotAllLiveSstObjectsForTransition().isEmpty());

        rewind.restore(boundary);
        var restored = objects.activeObjectsOfType(FbzFloatingPlatformObjectInstance.class).getFirst();
        assertNotSame(platform, restored);
        assertEquals(35, restored.getSlotIndex());
        assertEquals(0xFEE0, restored.getX());
        assertEquals(0x2CE0, restored.getOutOfRangeReferenceX());
        objects.update(camera.getX(), null, List.of(), 0x42, false);
        assertEquals(platform.getY(), restored.getY());
        assertTrue(objects.snapshotAllLiveSstObjectsForTransition().isEmpty());
    }
}

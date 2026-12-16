package com.openggf.game.sonic3k.objects;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.CheckpointState;
import com.openggf.game.GameStateManager;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestHczMinibossWaterChild {
    private final RewindRegistry rewind = new RewindRegistry();
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final ObjectSpawn bossSpawn = new ObjectSpawn(0x3720, 0x580,
            Sonic3kObjectIds.HCZ_MINIBOSS, 0, 0, false, 0x580, 0);

    @AfterEach
    void resetCameraBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    private ObjectManager arena(List<ObjectSpawn> placements) {
        camera.setX((short) 0x3670);
        camera.setY((short) 0x500);
        var services = new TestObjectServices() {
            final CheckpointState checkpoint = mock(CheckpointState.class);
            final ObjectPlayerQuery query = new ObjectPlayerQuery(() -> null, List::of);
            @Override public CheckpointState checkpointState() { return checkpoint; }
            @Override public ObjectPlayerQuery playerQuery() { return query; }
        };
        services.withCamera(camera).withGameState(new GameStateManager())
                .withGameModule(new Sonic3kGameModule()).withWaterSystem(new WaterSystem())
                .withAudioManager(mock(AudioManager.class));
        var manager = new ObjectManager(placements, new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.enableExecThenLoadPlacement();
        manager.reset(camera.getX());
        manager.setRewindInPlaceRestoreEnabledForTest(false);
        rewind.register(manager.rewindSnapshottable());
        return manager;
    }

    private HczMinibossInstance restoreAtTrigger(ObjectManager manager) {
        manager.update(camera.getX(), null, List.of(), 0, false);
        var body = assertInstanceOf(HczMinibossInstance.class, manager.getActiveObjects().iterator().next());
        assertEquals(1, manager.getAllocatedSlotCount(), "outside the vertical trigger");
        camera.setY((short) 0x390);
        manager.update(camera.getX(), null, List.of(), 0, false);

        var saved = rewind.capture();
        manager.resetForSynchronousActTransition(camera.getX());
        rewind.restore(saved);
        var restored = manager.activeObjectsOfType(HczMinibossInstance.class).getFirst();
        assertNotSame(body, restored);
        manager.validateRewindReferenceClosure();
        return restored;
    }

    @Test
    void waterChildKeepsItsPlaceBeforeThePostAllocatesOrbitsAfterRewind() {
        var manager = arena(List.of(bossSpawn));
        int slot = restoreAtTrigger(manager).getSlotIndex();

        // Three gaps precede this checkpoint. The water effect and ordinary orbit take two.
        var post = new ObjectSpawn(0x36D0, 0x3E8, Sonic3kObjectIds.STAR_POST, 1, 0, false, 0);
        manager.createDynamicObjectAtSlot(() -> new Sonic3kStarPostObjectInstance(post), slot + 4);
        var player = mock(AbstractPlayableSprite.class);
        when(player.getCentreX()).thenReturn((short) post.x());
        when(player.getCentreY()).thenReturn((short) post.y());
        when(player.getRingCount()).thenReturn(20);
        manager.update(camera.getX(), player, List.of(), 0, false);
        var stars = manager.activeObjectsOfType(Sonic3kStarPostBonusStarChild.class).stream()
                .sorted(Comparator.comparingInt(AbstractObjectInstance::getSlotIndex)).toList();
        assertEquals(List.of(slot + 3, slot + 5, slot + 6, slot + 7),
                stars.stream().map(AbstractObjectInstance::getSlotIndex).toList());
        assertEquals(slot + 1, manager.activeObjectsOfType(HczMinibossInstance.WaterColumn.class)
                .getFirst().getSlotIndex());
        assertEquals(post.x(), stars.getFirst().getX(), "the lower slot waits until the next pass");
        assertEquals(post.x() - 1, stars.get(1).getX(), "the second star has already moved");
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void signHandoffKeepsWaterSlotUntilItsNextDispatchOnBothTimelines() {
        var manager = arena(List.of(bossSpawn));
        var boss = restoreAtTrigger(manager);
        int slot = boss.getSlotIndex();
        camera.setX((short) 0x3680);
        camera.setY((short) 0x638);
        for (int i = 0; i < 200 && boss.getCollisionFlags() == 0; i++) {
            manager.update(camera.getX(), null, List.of(), 0, false);
        }
        boss.collapseToFinalHit();
        boss.onPlayerAttack(null, null);
        assertTrue(boss.isDefeated());
        for (int i = 0; i < 70 && !boss.isDestroyed(); i++) {
            manager.update(camera.getX(), null, List.of(), 0, false);
        }
        assertEquals(slot, manager.activeObjectsOfType(HczMinibossEndSignControl.class).getFirst().getSlotIndex());
        assertEquals(slot + 1, manager.activeObjectsOfType(HczMinibossInstance.WaterColumn.class)
                .getFirst().getSlotIndex(), "Go_Delete_Sprite_2 keeps the column for its last dispatch");
        manager.validateRewindReferenceClosure();

        var saved = rewind.capture();
        for (int pass = 0; pass < 2; pass++) {
            if (pass == 1) {
                manager.resetForSynchronousActTransition(camera.getX());
                rewind.restore(saved);
            }
            assertFalse(manager.reserveDynamicSlot(slot + 1), "still claimed at the start of the next pass");
            manager.update(camera.getX(), null, List.of(), 0, false);
            assertTrue(manager.reserveDynamicSlot(slot + 1), "the next dispatch released the water slot");
            manager.releaseDynamicSlot(slot + 1);
        }
    }

    @Test
    void aFullTailCannotAllocateBeforeTheBodyOrRetryOnTheNextPass() {
        var manager = arena(List.of());
        int last = manager.getLastDynamicSlotExclusive() - 1;
        manager.createDynamicObjectAtSlot(() -> new HczMinibossInstance(bossSpawn), last - 1);
        assertTrue(manager.reserveDynamicSlot(last));
        camera.setY((short) 0x390);
        manager.update(camera.getX(), null, List.of(), 0, false);
        assertEquals(2, manager.getAllocatedSlotCount());
        manager.releaseDynamicSlot(last);
        manager.update(camera.getX(), null, List.of(), 0, false);
        assertEquals(1, manager.getAllocatedSlotCount());
    }
}

package com.openggf.game.sonic2.objects.bosses;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.game.GameStateManager;
import com.openggf.game.sonic2.events.Sonic2OOZEvents;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class TestOozExitRewind {
    @Test
    void defeatByTheRecreatedBossClosesTheWallAndEarlierStateReopensIt() {
        var camera = new Camera();
        var state = new GameStateManager();
        state.setCurrentBossId(8);
        var services = new TestObjectServices().withCamera(camera).withGameState(state)
                .withAudioManager(mock(AudioManager.class));
        var objects = new ObjectManager(List.of(), null, 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.reset(0);
        var events = new Sonic2OOZEvents() {
            @Override protected Camera camera() { return camera; }
            @Override protected GameStateManager gameState() { return state; }
            @Override protected void syncSidekickBoundsToCamera() {}
        };
        events.setEventRoutine(6);
        var original = objects.createDynamicObject(() -> new Sonic2OOZBossInstance(
                new ObjectSpawn(0x2940, 0x2D0, 0x55, 0, 0, false, 0)));
        original.updateBossLogic(0, null);
        // Isolate the final defeat tick, with the countdown at zero.
        original.getState().routineSecondary = 8;
        var rewind = objects.rewindSnapshottable();
        var before = state.capture();
        rewind.restore(rewind.capture());
        var boss = objects.activeObjectsOfType(Sonic2OOZBossInstance.class).getFirst();
        assertNotSame(original, boss);
        camera.setMinX((short) 0x2880);
        camera.setMaxX((short) 0x28C0);
        camera.setX((short) 0x28A0);
        boss.updateBossLogic(1, null);
        assertTrue(boss.hasRaisedBossDefeatedFlag());
        events.update(1, 1);
        assertEquals(0x28A0, camera.getMinX());
        state.restore(before);
        camera.setMinX((short) 0x2880);
        events.update(1, 2);
        assertEquals(0x2880, camera.getMinX());
    }
}

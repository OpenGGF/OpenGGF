package com.openggf.game.sonic2.events;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.game.sonic2.audio.Sonic2Sfx;
import com.openggf.game.sonic2.objects.bosses.Sonic2MCZBossInstance;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestMczRewindRumble {
    @Test
    void onlyTheRestoredDrillCanRequestRumbleOnTheNextBeat() {
        var camera = new Camera();
        var sound = mock(AudioManager.class);
        var level = mock(LevelManager.class);
        var services = new TestObjectServices().withCamera(camera).withAudioManager(sound);
        var objects = new ObjectManager(List.of(), null, 0, null, null, null, camera, services);
        when(level.getObjectManager()).thenReturn(objects);
        services.withDirectObjectManager(objects);
        objects.reset(0);
        var events = new Sonic2MCZEvents() {
            @Override protected AudioManager audio() { return sound; }
            @Override protected Camera camera() { return camera; }
            @Override protected LevelManager levelManager() { return level; }
            @Override protected void syncSidekickBoundsToCamera() {}
        };
        events.setEventRoutine(6);
        var original = objects.createDynamicObject(() -> new Sonic2MCZBossInstance(
                new ObjectSpawn(0x21A0, 0x560, 0x57, 0, 0, false, 0)));
        var rewind = objects.rewindSnapshottable();
        var init = rewind.capture();
        original.update(1, null);
        assertTrue(original.isScreenShaking());
        var falling = rewind.capture();
        rewind.restore(init);
        events.update(1, 32);
        verify(sound, never()).playSfx(Sonic2Sfx.RUMBLING_2.id);
        rewind.restore(falling);
        assertNotSame(original, objects.activeObjectsOfType(Sonic2MCZBossInstance.class).getFirst());
        events.update(1, 63);
        events.update(1, 64);
        verify(sound).playSfx(Sonic2Sfx.RUMBLING_2.id);
    }
}

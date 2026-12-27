package com.openggf.game.sonic2.objects.bosses;

import com.openggf.camera.Camera;
import com.openggf.game.sonic2.objects.bosses.Sonic2DeathEggRobotInstance.SensorChild;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestRobotOrder {
    private final TestObjectServices services = new TestObjectServices()
            .withCamera(new Camera()).withIsolatedObjectManager();
    private final Sonic2DeathEggRobotInstance boss = services.objectManager().createDynamicObject(
            () -> new Sonic2DeathEggRobotInstance(new ObjectSpawn(160, 112, 0xC7, 0, 0, false, 0)));

    @Test
    void reticleCarriesHalfAPixelThroughRewind() {
        var objects = services.objectManager();
        var sensor = objects.createDynamicObject(() -> new SensorChild(boss, 160, 112, 0x180, 0));
        var player = mock(AbstractPlayableSprite.class);
        when(player.getXSpeed()).thenReturn((short) 0x180);
        for (int i = 0; i < 5; i++) sensor.update(i, player);
        var rewind = objects.rewindSnapshottable();
        rewind.restore(rewind.capture());
        var restored = objects.activeObjectsOfType(SensorChild.class).getFirst();
        assertNotSame(sensor, restored);
        restored.update(5, player);
        assertEquals(163, restored.getX());
    }

    @Test
    void frontForearmGetsTheEarlierSlot() throws Exception {
        assertTrue(slot("frontForearm") < slot("frontLowerLeg"));
    }

    private int slot(String part) throws Exception {
        var field = boss.getClass().getDeclaredField(part);
        field.setAccessible(true);
        return ((AbstractObjectInstance) field.get(boss)).getSlotIndex();
    }

    @Test
    void walkSoundStartsTheNextKeyframe() throws Exception {
        var sound = mock(ObjectServices.class);
        boss.setServices(sound);
        var step = boss.getClass().getDeclaredMethod("stepGroupAnimation", int.class);
        step.setAccessible(true);
        for (int i = 0; i < 80; i++) step.invoke(boss, 4);
        verify(sound, never()).playSfx(anyInt());
        step.invoke(boss, 4);
        verify(sound).playSfx(anyInt());
    }
}

package com.openggf.game.sonic2.events;

import com.openggf.camera.Camera;
import com.openggf.level.WaterSystem;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.*;

class TestCpzWaterTrigger {
    @Test
    void delayedScrollKeepsTheWaterDownUntilTheCameraArrives() {
        Camera view = mock(Camera.class);
        WaterSystem water = mock(WaterSystem.class);
        var player = mock(AbstractPlayableSprite.class);
        when(view.getWidth()).thenReturn((short) 320);
        when(view.getFocusedSprite()).thenReturn(player);
        when(player.getCentreX()).thenReturn((short) 0x1E88);
        var events = new Sonic2CPZEvents() {
            @Override protected Camera camera() { return view; }
            @Override protected WaterSystem waterSystem() { return water; }
            @Override protected short bossCameraX() { return view.getX(); }
        };
        events.init(1);
        when(view.getX()).thenReturn((short) 0x1DDF);
        events.updatePrePhysics(1, 1);
        events.update(1, 1);
        verifyNoInteractions(water);
        when(view.getX()).thenReturn((short) 0x1DE0);
        events.updatePrePhysics(1, 2);
        verify(water).setWaterLevelTarget(0x0D, 1, 0x510);
    }
}

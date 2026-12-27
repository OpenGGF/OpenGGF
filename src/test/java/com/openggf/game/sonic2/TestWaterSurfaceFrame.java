package com.openggf.game.sonic2;

import com.openggf.camera.Camera;
import com.openggf.game.GameServices;
import com.openggf.game.sonic2.objects.WaterSurfaceObjectInstance;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.render.PatternSpriteRenderer;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.*;

class TestWaterSurfaceFrame {
    @Test
    void pausedDrawsUseTheLastObjectUpdateEvenWhenTheDisplayClockAdvances() throws Exception {
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        var surface = new WaterSurfaceObjectInstance(new ObjectSpawn(0, 0, 4, 0, 0, false, 0));
        surface.setServices(services);
        when(services.levelManager().getFeatureZoneId()).thenReturn(13);
        when(services.levelManager().getFeatureActId()).thenReturn(1);
        when(services.waterSystem().hasWater(13, 1)).thenReturn(true);
        when(services.waterSystem().getVisualWaterLevelY(13, 1)).thenReturn(64);
        var camera = mock(Camera.class);
        when(camera.getHeight()).thenReturn((short) 224);
        var water = new WaterSurfaceManager(13, 1, new Pattern[24], new Pattern[16]);
        var renderer = mock(PatternSpriteRenderer.class);
        when(renderer.isReady()).thenReturn(true);
        var output = WaterSurfaceManager.class.getDeclaredField("cpzRenderer");
        output.setAccessible(true);
        output.set(water, renderer);
        var initialized = WaterSurfaceManager.class.getDeclaredField("initialized");
        initialized.setAccessible(true);
        initialized.setBoolean(water, true);
        try (var game = mockStatic(GameServices.class)) {
            var levels = services.waterSystem();
            game.when(GameServices::water).thenReturn(levels);
            surface.update(0, null);
            surface.update(1, null);
            water.render(camera, 2, surface);
            water.render(camera, 4, surface);
            verify(renderer, times(2)).drawFrameIndex(1, -16, 64, false, false);
            surface.update(5, null);
            water.render(camera, 6, surface);
            verify(renderer).drawFrameIndex(0, -16, 64, false, false);
        }
    }
}

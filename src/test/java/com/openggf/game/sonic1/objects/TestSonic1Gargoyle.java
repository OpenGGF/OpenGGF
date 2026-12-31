package com.openggf.game.sonic1.objects;

import com.openggf.game.sonic1.objects.Sonic1GargoyleObjectInstance.Fireball;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.render.PatternSpriteRenderer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class TestSonic1Gargoyle {
    @Test
    void fireballsFaceTheirTravelDirectionAcrossRewind() {
        var services = mock(ObjectServices.class);
        var render = mock(ObjectRenderManager.class);
        var art = mock(PatternSpriteRenderer.class);
        when(services.renderManager()).thenReturn(render);
        when(render.getRenderer(ObjectArtKeys.LZ_GARGOYLE)).thenReturn(art);
        when(art.isReady()).thenReturn(true);

        for (boolean right : new boolean[]{false, true}) {
            var ball = new Fireball(100, 80, right);
            ball.setServices(services);
            ball.update(1, null);
            int dx = right ? 2 : -2;
            assertEquals(100 + dx, ball.getX());
            ball.appendRenderCommands(List.of());
            verify(art).drawFrameIndex(2, 100 + dx, 88, right, false, 0);

            var state = ball.captureRewindState();
            var restored = ball.recreateForRewind(new RewindRecreateContext(ball.getSpawn(), state, services));
            restored.setServices(services);
            restored.restoreRewindState(state);
            restored.update(8, null);
            assertEquals(100 + 2 * dx, restored.getX());
            restored.appendRenderCommands(List.of());
            verify(art).drawFrameIndex(3, 100 + 2 * dx, 88, right, false, 0);
        }
    }
}

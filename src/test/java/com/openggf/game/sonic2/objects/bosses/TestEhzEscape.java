package com.openggf.game.sonic2.objects.bosses;

import com.openggf.game.sonic2.Sonic2ObjectArtKeys;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.mockito.Mockito.*;

class TestEhzEscape {
    @Test
    void defeatPoseFinishesBeforeTheVehicleFliesAway() {
        var boss = ObjectConstructionContext.construct(new TestObjectServices(),
                () -> new Sonic2EHZBossInstance(new ObjectSpawn(120, 100, 0x56, 0, 0, false, 0)));
        boss.getState().x = 120;
        boss.getState().y = 100;
        var top = new EHZBossVehicleTop(boss);
        var art = mock(ObjectRenderManager.class);
        var renderer = mock(PatternSpriteRenderer.class);
        when(art.getRenderer(Sonic2ObjectArtKeys.EHZ_BOSS)).thenReturn(renderer);
        when(renderer.isReady()).thenReturn(true);
        top.setServices(new TestObjectServices() {
            @Override public ObjectRenderManager renderManager() { return art; }
        });
        top.setFlyingOff();
        for (int frame = 1; frame <= 162; frame++) {
            boss.getState().lastUpdatedVIntRunCount = frame;
            top.update(frame, null);
            if (frame == 160 || frame == 162) top.appendRenderCommands(List.of());
        }
        var order = inOrder(renderer);
        order.verify(renderer).drawFrameIndex(21, 120, 100, false, false, 0);
        order.verify(renderer).drawFrameIndex(16, 120, 100, false, false, 0);
    }
}

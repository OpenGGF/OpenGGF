package com.openggf.game.sonic2.objects.bosses;

import com.openggf.camera.Camera;
import com.openggf.game.sonic2.Sonic2ObjectArtKeys;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.*;
import com.openggf.level.render.PatternSpriteRenderer;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestHtzDefeat {
    final PatternSpriteRenderer renderer = mock(PatternSpriteRenderer.class);
    final TestObjectServices services = new TestObjectServices().withCamera(new Camera());
    final ObjectManager objects = new ObjectManager(List.of(), null, 0, null, null, null, services.camera(), services);
    int bursts;
    final Sonic2HTZBossInstance boss = new Sonic2HTZBossInstance(new ObjectSpawn(160, 112, 0x52, 0, 0, false, 0)) {
        @Override protected void spawnDefeatExplosion() { bursts++; }
    };

    TestHtzDefeat() {
        var level = mock(LevelManager.class, RETURNS_DEEP_STUBS);
        when(level.getObjectManager()).thenReturn(objects);
        when(level.getObjectRenderManager().getRenderer(Sonic2ObjectArtKeys.HTZ_BOSS)).thenReturn(renderer);
        when(renderer.isReady()).thenReturn(true);
        services.withLevelManager(level);
        objects.reset(0);
        boss.setServices(services);
    }

    static java.lang.reflect.Field field(String name) throws Exception {
        var field = Sonic2HTZBossInstance.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    @Test
    void smokeAndBrokenBodyStartAtThirty() throws Exception {
        boss.getState().defeated = true;
        boss.getState().routineSecondary = 8;
        field("defeatTimer").setInt(boss, 32);
        boss.update(31, null);
        boss.appendRenderCommands(new ArrayList<>());
        verify(renderer).drawFrameIndex(eq(1), anyInt(), anyInt(), anyBoolean(), eq(false));
        assertTrue(objects.activeObjectsOfType(HTZBossSmokeParticle.class).isEmpty());
        boss.update(32, null);
        boss.appendRenderCommands(new ArrayList<>());
        verify(renderer).drawFrameIndex(eq(16), anyInt(), anyInt(), anyBoolean(), eq(false));
        assertEquals(1, bursts);
        assertEquals(1, objects.activeObjectsOfType(HTZBossSmokeParticle.class).size());
    }
}

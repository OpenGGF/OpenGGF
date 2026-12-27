package com.openggf.game.sonic2.objects.bosses;

import org.junit.jupiter.api.Test;
import com.openggf.camera.Camera;
import com.openggf.data.RomByteReader;
import com.openggf.debug.DebugOverlayManager;
import com.openggf.game.rules.GameRules;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import static org.mockito.Mockito.*;

class TestMechaSonic {
    @Test
    void thrownSpikeHurtsOnTheTouchPass() {
        var boss = ObjectConstructionContext.construct(new TestObjectServices().withIsolatedObjectManager(),
                () -> new Sonic2MechaSonicInstance(new ObjectSpawn(160, 112, 0xAF, 0, 0, false, 0)));
        checkContact(new Sonic2MechaSonicInstance.MechaSonicSpikeball(boss, 100, 100, 0, 0));
    }

    static void checkContact(AbstractObjectInstance hazard) {
        var camera = new Camera();
        var services = new TestObjectServices().withCamera(camera).withDebugOverlay(mock(DebugOverlayManager.class));
        // Touch_Sizes (s2.asm:85271-85296), entry $18.
        byte[] sizes = new byte[0x19 * 2];
        sizes[0x30] = sizes[0x31] = 4;
        var table = new TouchResponseTable(RomByteReader.fromBytes(sizes), 0, 0x19);
        var objects = new ObjectManager(List.of(), null, 0, null, table, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.reset(0);
        objects.addDynamicObject(hazard);
        var partner = mock(AbstractPlayableSprite.class);
        when(partner.isCpuControlled()).thenReturn(true);
        when(partner.getGameRules()).thenReturn(GameRules.SONIC_2);
        when(partner.getYRadius()).thenReturn((short) 15);
        objects.update(0, null, List.of(), 1, false);
        when(partner.getCentreX()).thenReturn((short) hazard.getX());
        when(partner.getCentreY()).thenReturn((short) hazard.getY());
        objects.runTouchResponsesForPlayer(partner, 2, false);
        verify(partner).applyHurt(hazard.getX());
    }

    @Test
    void explosionUsesVIntAndEscapeLeavesMusicAlone() throws Exception {
        int[] bursts = {0};
        var boss = ObjectConstructionContext.construct(new TestObjectServices().withIsolatedObjectManager(),
                () -> new Sonic2MechaSonicInstance(new ObjectSpawn(160, 112, 0xAF, 0, 0, false, 0)) {
            @Override protected void spawnDefeatExplosion() { bursts[0]++; }
        });
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        when(services.levelEventProvider()).thenReturn(mock(com.openggf.game.sonic2.Sonic2LevelEventManager.class));
        boss.setServices(services);
        var timer = Sonic2MechaSonicInstance.class.getDeclaredField("defeatTimer");
        timer.setAccessible(true);
        timer.setInt(boss, 2);
        var tick = Sonic2MechaSonicInstance.class.getDeclaredMethod("updateDefeat", int.class);
        tick.setAccessible(true);
        tick.invoke(boss, 8);
        assertEquals(1, bursts[0]);
        tick.invoke(boss, 9);
        tick.invoke(boss, 10);
        verify(services, never()).playMusic(anyInt());
    }
}

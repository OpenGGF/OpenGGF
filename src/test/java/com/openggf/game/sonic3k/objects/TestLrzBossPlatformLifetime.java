package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.runtime.LrzZoneRuntimeState;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeObjectQueries;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@RequiresRom(SonicGame.SONIC_3K)
class TestLrzBossPlatformLifetime {
    @Test
    void debrisKeepsItsSlotUntilTheDispatchAfterLeavingTheCameraRange() {
        var camera = mock(Camera.class);
        var services = new StubObjectServices() {
            @Override public Camera camera() { return camera; }
        }.withIsolatedObjectManager().withPlayerQuery(new ObjectPlayerQuery(() -> null, List::of));
        var objects = services.objectManager();
        var zone = new LrzZoneRuntimeState(Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ, 0,
                PlayerCharacter.SONIC_ALONE);
        services.zoneRuntimeRegistry().install(zone);
        // sub_79FFE tests the object in the boss slot by position only.
        var target = LrzBossPlatformObjectInstance.floating(160);
        var platform = LrzBossPlatformObjectInstance.floating(160);
        objects.addDynamicObject(target);
        objects.addDynamicObject(platform);
        zone.bossAct().setBossSlot(target.getSlotIndex());
        platform.update(0, null);
        var fragment = objects.activeObjectsOfType(LrzBossPlatformObjectInstance.class).stream()
                .filter(child -> child != platform && child != target).findFirst().orElseThrow();
        fragment.update(0, null);
        int slot = fragment.getSlotIndex();
        AbstractObjectInstance.resetCameraBoundsForTests();
        fragment.update(1, null);
        assertFalse(fragment.isDestroyed());
        when(camera.getY()).thenReturn((short) 0x300);
        fragment.update(2, null);
        assertFalse(fragment.isDestroyed(), "Go_Delete_Sprite_3 only installs the next routine");
        assertSame(fragment, NativeObjectQueries.liveAtSlot(objects, slot, LrzBossPlatformObjectInstance.class));
        fragment.update(3, null);
        assertTrue(fragment.isDestroyed());
    }
}

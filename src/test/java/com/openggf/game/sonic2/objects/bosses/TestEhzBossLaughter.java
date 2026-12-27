package com.openggf.game.sonic2.objects.bosses;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;
import com.openggf.level.objects.ObjectAnimationState;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import static org.junit.jupiter.api.Assertions.*;

class TestEhzBossLaughter {
    @Test
    void aHarmlessJumpKeepsTheNormalFaceButPartnerHurtSelectsLaughter() throws Exception {
        var player = mock(AbstractPlayableSprite.class);
        var partner = mock(AbstractPlayableSprite.class);
        when(player.getAir()).thenReturn(true);
        var services = new TestObjectServices().withSidekicks(java.util.List.of(partner));
        var boss = ObjectConstructionContext.construct(services, () -> new Sonic2EHZBossInstance(
                new ObjectSpawn(0x2AF0, 0x2F8, 0x56, 0, 0, false, 0)));
        var top = new EHZBossVehicleTop(boss);
        top.setServices(services);
        var field = EHZBossVehicleTop.class.getDeclaredField("animationState");
        field.setAccessible(true);
        var animation = (ObjectAnimationState) field.get(top);
        boss.getState().lastUpdatedVIntRunCount = 1;
        top.update(1, player);
        assertEquals(1, animation.getMappingFrame());
        when(player.getAir()).thenReturn(false);
        when(partner.isHurt()).thenReturn(true);
        boss.getState().lastUpdatedVIntRunCount = 2;
        top.update(2, player);
        assertEquals(3, animation.getMappingFrame());
        boss.getState().invulnerabilityTimer = 0x1F;
        boss.getState().lastUpdatedVIntRunCount = 3;
        top.update(3, player);
        assertEquals(5, animation.getMappingFrame());
    }
}

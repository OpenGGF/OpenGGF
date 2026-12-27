package com.openggf.game.sonic2.objects.bosses;

import com.openggf.game.GameStateManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class TestRuinsHammer {
    private final AbstractPlayableSprite partner = mock(AbstractPlayableSprite.class);
    private final AbstractPlayableSprite lead = mock(AbstractPlayableSprite.class);

    private Sonic2ARZBossInstance createBoss() throws Exception {
        var boss = new Sonic2ARZBossInstance(new ObjectSpawn(0x2AE0, 0x388, 0x89, 0, 0, false, 0));
        boss.setServices(new TestObjectServices().withGameState(mock(GameStateManager.class))
                .withSidekicks(List.of(partner)));
        var init = Sonic2ARZBossInstance.class.getDeclaredMethod("finishInitialization");
        init.setAccessible(true);
        init.invoke(boss);
        return boss;
    }

    @Test
    void hammerTouchesCpuPartnerAtTheBottomOfTheHover() throws Exception {
        var boss = createBoss();
        var collision = Sonic2ARZBossInstance.class.getDeclaredField("bossCollisionRoutine");
        collision.setAccessible(true);
        collision.setInt(boss, 1);
        boss.getState().y = 0x38C;
        when(partner.isCpuControlled()).thenReturn(true);
        when(partner.getCentreX()).thenReturn((short) 0x2A90);
        // Three pixels inside the displayed hammer, one outside its unshifted box.
        int radius = partner.getYRadius();
        when(partner.getCentreY()).thenReturn((short) (0x390 + 17 + radius));
        boss.update(1, lead);
        verify(partner).applyHurt(0x2A90);
        verify(lead, never()).applyHurt(anyInt());
    }

    @Test
    void hurtPartnerStartsTheLaugh() throws Exception {
        var boss = createBoss();
        when(partner.isHurt()).thenReturn(true);
        var face = Sonic2ARZBossInstance.class.getDeclaredMethod("handleFace", AbstractPlayableSprite.class);
        face.setAccessible(true);
        face.invoke(boss, lead);
        var animation = Sonic2ARZBossInstance.class.getDeclaredField("bossAnim");
        animation.setAccessible(true);
        assertEquals(0x31, ((int[]) animation.get(boss))[3]);
    }
}

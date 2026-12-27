package com.openggf.game.sonic2.objects.bosses;

import com.openggf.game.sonic2.Sonic2ObjectArtKeys;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;

class TestCasinoBoss {
    private final Sonic2CNZBossInstance boss = new Sonic2CNZBossInstance(
            new ObjectSpawn(0x2A46, 0x654, 0x51, 0, 0, false, 0));
    private final PatternSpriteRenderer renderer = mock(PatternSpriteRenderer.class);
    private final AbstractPlayableSprite partner = mock(AbstractPlayableSprite.class);
    private final AbstractPlayableSprite lead = mock(AbstractPlayableSprite.class);

    TestCasinoBoss() {
        var level = mock(LevelManager.class, RETURNS_DEEP_STUBS);
        when(level.getObjectRenderManager().getRenderer(Sonic2ObjectArtKeys.CNZ_BOSS)).thenReturn(renderer);
        when(renderer.isReady()).thenReturn(true);
        boss.setServices(new TestObjectServices().withLevelManager(level).withSidekicks(List.of(partner)));
    }

    @Test
    void hitTakesPriorityOverTheHurtPartner() throws Exception {
        var tick = Sonic2CNZBossInstance.class.getDeclaredMethod("updateFaceAnimation", AbstractPlayableSprite.class);
        tick.setAccessible(true);
        when(partner.isHurt()).thenReturn(true);
        tick.invoke(boss, lead);
        expectPicture(8);
        boss.getState().invulnerabilityTimer = 48;
        boss.onHitTaken(3);
        for (int i = 0; i < 56; i++) tick.invoke(boss, lead);
        expectPicture(10);
        when(partner.isHurt()).thenReturn(false);
        tick.invoke(boss, lead);
        expectPicture(6);
    }

    @Test
    void generatorsDriftInOppositeDirectionsWhenFacingRight() throws Exception {
        var step = Sonic2CNZBossInstance.class.getDeclaredMethod("alignGeneratorPositions");
        step.setAccessible(true);
        step.invoke(boss);
        boss.getState().defeated = true;
        boss.getState().renderFlags = 1;
        var counter = Sonic2CNZBossInstance.class.getDeclaredField("bossCountdown");
        counter.setAccessible(true);
        for (int remaining = 120; remaining >= 60; remaining--) {
            counter.setInt(boss, remaining);
            step.invoke(boss);
            if (remaining == 120) {
                boss.appendRenderCommands(new ArrayList<>());
                verify(renderer).drawFrameIndex(2, 0x2A45, 0x654, true, false);
            }
        }
        boss.appendRenderCommands(new ArrayList<>());
        verify(renderer).drawFrameIndex(5, 0x2A47, 0x654, true, false);
    }

    private void expectPicture(int frame) {
        clearInvocations(renderer);
        boss.appendRenderCommands(new ArrayList<>());
        verify(renderer).drawFrameIndex(frame, 0x2A46, 0x654, false, false);
    }
}

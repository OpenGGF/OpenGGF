package com.openggf.game.sonic2.objects.bosses;

import com.openggf.game.GameStateManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.objects.TouchCategory;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class TestSonic2BossFaces {
    private final ObjectSpawn spawn = new ObjectSpawn(120, 100, 0, 0, 0, false, 0);
    private final AbstractPlayableSprite lead = mock(AbstractPlayableSprite.class);
    private final AbstractPlayableSprite partner = mock(AbstractPlayableSprite.class);
    private final PatternSpriteRenderer renderer = mock(PatternSpriteRenderer.class);
    private final TestObjectServices services;

    TestSonic2BossFaces() {
        var art = mock(ObjectRenderManager.class);
        when(art.getRenderer(anyString())).thenReturn(renderer);
        when(renderer.isReady()).thenReturn(true);
        services = new TestObjectServices() {
            @Override public ObjectRenderManager renderManager() { return art; }
        }.withGameState(mock(GameStateManager.class)).withSidekicks(List.of(partner));
    }

    @Test
    void emeraldHillAlsoSeesTheSecondPartner() {
        var boss = ObjectConstructionContext.construct(services, () -> new Sonic2EHZBossInstance(spawn));
        var top = new EHZBossVehicleTop(boss);
        top.setServices(services.withSidekicks(List.of(mock(AbstractPlayableSprite.class), partner)));
        when(partner.isHurt()).thenReturn(true);
        boss.getState().lastUpdatedVIntRunCount = 1;
        top.update(1, lead);
        drawEggpod(top, 18);
    }

    @Test
    void chemicalPlantLetsThePartnerInterruptHurtAndReturnsFromLaughAndDefeat() {
        var boss = new Sonic2CPZBossInstance(spawn);
        var face = new CPZBossRobotnik(spawn, boss);
        face.setServices(services);
        boss.getState().invulnerable = true;
        boss.getState().invulnerabilityTimer = 31;
        face.update(1, lead);
        drawEggpod(face, 5);
        boss.getState().invulnerabilityTimer--;
        when(partner.isHurt()).thenReturn(true);
        face.update(2, lead);
        drawEggpod(face, 3);
        when(partner.isHurt()).thenReturn(false);
        for (int i = 3; i <= 50; i++) face.update(i, lead);
        drawEggpod(face, 4);
        face.update(51, lead);
        drawEggpod(face, 1);
        face.setAnim(4);
        for (int i = 52; i <= 212; i++) face.update(i, lead);
        drawEggpod(face, 6);
        face.update(213, lead);
        drawEggpod(face, 1);
    }

    @Test
    void aquaticRuinWaitsForPartnerRecoveryBeforeLaughing() {
        var boss = new Sonic2ARZBossInstance(spawn);
        boss.setServices(services);
        boss.update(1, lead);
        when(partner.isHurt()).thenReturn(true);
        boss.update(2, lead);
        boss.update(3, lead);
        draw(boss, 0);
        when(partner.isHurt()).thenReturn(false);
        boss.update(4, lead);
        draw(boss, 2);
    }

    @Test
    void metropolisUsesTheHitAndBurntMappingsAndAnimatesTheLaugh() {
        var boss = new Sonic2MTZBossInstance(spawn);
        boss.setServices(services);
        boss.update(1, lead);
        when(partner.isHurt()).thenReturn(true);
        boss.update(2, lead);
        draw(boss, 14);
        when(partner.isHurt()).thenReturn(false);
        for (int i = 3; i <= 10; i++) boss.update(i, lead);
        draw(boss, 15);
        boss.onPlayerAttack(lead, null);
        boss.update(11, lead);
        draw(boss, 16);
        for (int i = 12; i <= 76; i++) boss.update(i, lead);
        draw(boss, 12);
        boss.collapseToFinalHit();
        boss.onPlayerAttack(lead, null);
        boss.update(77, lead);
        boss.update(78, lead);
        draw(boss, 17);
    }

    @Test
    void mysticCaveGrinSurvivesTheDrillsTurningUp() throws Exception {
        var boss = new Sonic2MCZBossInstance(spawn);
        boss.setServices(services);
        boss.update(1, lead);
        boss.getState().routineSecondary = 6;
        var countdown = Sonic2MCZBossInstance.class.getDeclaredField("countdown");
        countdown.setAccessible(true);
        countdown.setInt(boss, 0);
        boss.update(2, lead);
        boss.onTouchResponse(lead, new TouchResponseResult(0, 0, 0, TouchCategory.HURT), 3);
        boss.update(3, lead);
        assertEquals(0, boss.getState().routineSecondary);
        draw(boss, 16);
        for (int i = 4; i <= 11; i++) boss.update(i, lead);
        draw(boss, 17);
    }

    private void draw(AbstractObjectInstance boss, int mapping) {
        clearInvocations(renderer);
        boss.appendRenderCommands(List.of());
        verify(renderer).drawFrameIndex(eq(mapping), anyInt(), anyInt(), anyBoolean(), anyBoolean());
    }

    private void drawEggpod(AbstractObjectInstance face, int mapping) {
        clearInvocations(renderer);
        face.appendRenderCommands(List.of());
        verify(renderer).drawFrameIndex(eq(mapping), anyInt(), anyInt(), anyBoolean(), anyBoolean(), eq(0));
    }
}

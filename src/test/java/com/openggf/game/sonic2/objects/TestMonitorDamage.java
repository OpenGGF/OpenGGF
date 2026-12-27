package com.openggf.game.sonic2.objects;

import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.constants.Sonic2AnimationIds;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestMonitorDamage {
    private final AbstractPlayableSprite player = mock(AbstractPlayableSprite.class);
    private final ObjectServices services = mock(ObjectServices.class);
    private final ObjectManager objects = mock(ObjectManager.class);

    private void open(int type) {
        var contents = new MonitorContentsObjectInstance(140, 88, type, player);
        contents.setServices(services);
        contents.applyPowerup(player);
    }

    @Test
    void contentsUndoTheVerticalStepAndSpillAtTheObjectClockBeforeKnockback() {
        when(services.objectManager()).thenReturn(objects);
        when(objects.getVblaCounter()).thenReturn(300);
        when(player.getCentreY()).thenReturn((short) 120);
        when(player.getYSpeed()).thenReturn((short) 0x180);
        when(player.getRingCount()).thenReturn(5);
        open(3);
        var order = inOrder(player, services);
        order.verify(player).setCentreYPreserveSubpixel((short) 118);
        order.verify(player).setSubpixelRaw(0, 0x8000);
        order.verify(services).spawnLostRings(player, 300);
        order.verify(player).applyHurtOrDeath(140, false, true);
        when(player.hasShield()).thenReturn(true);
        open(0);
        verify(services, times(1)).spawnLostRings(any(), anyInt());
        verify(player, times(2)).applyHurtOrDeath(140, false, true);
    }

    @Test
    void emptyRingsCanKillButInvulnerabilityAndTheCampaignPartnerHaveSeparatePaths() {
        when(player.getInvulnerable()).thenReturn(true, false);
        open(3);
        verify(player, never()).setCentreYPreserveSubpixel(anyShort());
        open(3);
        when(services.gameModule()).thenReturn(new Sonic2GameModule());
        var query = mock(ObjectPlayerQuery.class);
        when(services.playerQuery()).thenReturn(query);
        when(query.nativeP2OrNull()).thenReturn(player);
        open(3);
        verify(player).applyHurtOrDeath(140, false, false);
        verify(player).applyHurt(140);
        verify(services, never()).spawnLostRings(any(), anyInt());
    }

    @Test
    void additionalCpuTeammateTakesKnockbackWithoutSpendingTheTeamsRingsOrLife() {
        when(services.gameModule()).thenReturn(new Sonic2GameModule());
        var query = mock(ObjectPlayerQuery.class);
        when(services.playerQuery()).thenReturn(query);
        when(query.nativeP2OrNull()).thenReturn(mock(AbstractPlayableSprite.class));
        when(player.isCpuControlled()).thenReturn(true);
        when(player.getRingCount()).thenReturn(5, 0);
        open(3);
        open(3);
        verify(player, times(2)).applyHurt(140);
        verify(services, never()).spawnLostRings(any(), anyInt());
        verify(player, never()).applyHurtOrDeath(anyInt(), anyBoolean(), anyBoolean());
    }

    @Test
    void aNearbyLauncherDoesNotTurnRollIntoANewLanding() {
        var box = new MonitorObjectInstance(new ObjectSpawn(160, 112, 0x26, 4, 0, true, 0x8070), "Monitor");
        box.setServices(services);
        when(services.objectManager()).thenReturn(objects);
        when(objects.getActiveObjects()).thenReturn(List.of(
                new OOZLauncherObjectInstance(new ObjectSpawn(128, 112, 0x3D, 0, 0, false, 112), "Launcher")));
        when(player.getAir()).thenReturn(true);
        when(player.getRolling()).thenReturn(true);
        when(player.getAnimationId()).thenReturn(Sonic2AnimationIds.ROLL.id());
        when(player.getGSpeed()).thenReturn((short) 1);
        when(player.getYSpeed()).thenReturn((short) 1);
        when(player.getCentreX()).thenReturn((short) 160);
        when(player.getCentreY()).thenReturn((short) 94);
        assertFalse(box.isSolidFor(player));
        when(objects.isRidingObject(player, box)).thenReturn(true);
        assertTrue(box.isSolidFor(player));
    }
}

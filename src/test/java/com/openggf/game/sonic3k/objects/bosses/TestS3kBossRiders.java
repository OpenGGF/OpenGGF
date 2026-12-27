package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import static com.openggf.game.sonic3k.objects.RiderTestAccess.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestS3kBossRiders {
    private static ObjectSpawn spawn(int subtype, int flags) {
        return new ObjectSpawn(128, 128, 0, subtype, flags, false, 0);
    }

    @Test
    void waterColumnPushesWithoutTakingControl() throws Exception {
        var boss = new HczEndBossInstance(spawn(0, 0));
        var column = new HczEndBossWaterColumn(boss, null);
        var player = mock(AbstractPlayableSprite.class);
        when(player.isObjectControlled()).thenReturn(true);
        when(player.getCentreX()).thenReturn((short) 128);
        when(player.getCentreY()).thenReturn((short) 128);
        assertEquals(true, call(column, "applyGrabAndCarry", player, 0, 128, 128, 0));
        verify(player).shiftY(-2);
        assertEquals(false, get(column, "player1Grabbed"));
    }

    @Test
    void followersShareOneAnimationAdvance() throws Exception {
        var boss = new LbzFinalBoss1Instance(spawn(0, 0));
        var svc = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        var player = mock(AbstractPlayableSprite.class);
        var other = mock(AbstractPlayableSprite.class);
        boss.setServices(svc);
        when(svc.playerQuery().playersFor(any())).thenReturn(java.util.List.of(player, other));
        set(boss, "sidekickExternalFrameTimer", 4);
        call(boss, "updateExternalPlayerSprites", (Object) null);
        assertEquals(3, get(boss, "sidekickExternalFrameTimer"));
        verify(player).setAnimationTick(3);
        verify(other).setAnimationTick(3);
    }

    @Test
    void watcherSurvivesTheDeathOfTheSecondPlayer() throws Exception {
        var boss = new LbzFinalBoss1Instance(spawn(0, 0));
        var svc = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        var player = mock(AbstractPlayableSprite.class);
        boss.setServices(svc);
        when(player.getDead()).thenReturn(true);
        when(svc.playerQuery().playersFor(any())).thenReturn(java.util.List.of(player));
        var ctor = Class.forName(LbzFinalBoss1Instance.class.getName() + "$P2EndingPoseWatcherChild").getDeclaredConstructor(LbzFinalBoss1Instance.class);
        ctor.setAccessible(true);
        var watcher = (com.openggf.level.objects.AbstractObjectInstance) ctor.newInstance(boss);
        watcher.update(1, null);
        assertFalse(watcher.isDestroyed());
    }
}

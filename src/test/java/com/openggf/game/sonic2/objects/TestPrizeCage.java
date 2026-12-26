package com.openggf.game.sonic2.objects;

import com.openggf.audio.GameSound;
import com.openggf.game.sonic2.Sonic2ZoneFeatureProvider;
import com.openggf.game.sonic2.slotmachine.CNZSlotMachineManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SolidContact;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestPrizeCage {
    private static final SolidContact TOP = new SolidContact(true, false, false, true, false);

    private static class Cage extends PointPokeyObjectInstance {
        boolean visible = true;
        AbstractObjectInstance prize;

        Cage(int mode) {
            super(new ObjectSpawn(160, 112, 0xD6, mode, 0, false, 0), "cage");
        }

        @Override protected boolean isWithinOnScreenRenderBounds() { return visible; }

        @Override
        protected <T extends AbstractObjectInstance> T spawnFreeChild(Supplier<T> factory) {
            T child = factory.get();
            prize = child;
            return child;
        }
    }

    @Test
    void busyReelsKeepTheRiderUntilPayoutAndScrollingAwayReleasesThem() {
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        when(services.worldSession()).thenReturn(null);
        when(services.levelManager().getFrameCounter()).thenReturn(1);
        var zone = mock(Sonic2ZoneFeatureProvider.class);
        var reels = mock(CNZSlotMachineManager.class);
        when(services.zoneFeatureProvider()).thenReturn(zone);
        when(zone.getSlotMachineManager()).thenReturn(reels);
        when(reels.isRunning()).thenReturn(true, false);
        when(reels.getReward()).thenReturn(3);
        var cage = new Cage(1);
        cage.setServices(services);
        var rider = mock(AbstractPlayableSprite.class);
        cage.onSolidContact(rider, TOP, 0);
        verify(services, never()).playSfx(GameSound.CASINO_BONUS);
        cage.update(16, rider);
        verify(services).playSfx(GameSound.CASINO_BONUS);
        assertNull(cage.prize);
        cage.update(17, rider);
        assertInstanceOf(RingPrizeObjectInstance.class, cage.prize);
        assertEquals(288, cage.prize.getX());
        assertEquals(112, cage.prize.getY());
        cage.visible = false;
        cage.update(18, rider);
        verify(rider).setYSpeed((short) 0x400);
        verify(rider).setOnObject(false);
    }

    @Test
    void prizesOutsideTheCameraSettleOnceAfterTheirDelay() {
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        when(services.worldSession()).thenReturn(null);
        var player = mock(AbstractPlayableSprite.class);
        when(player.getRingCount()).thenReturn(10);
        int[] pending = {2};
        var bomb = new BombPrizeObjectInstance(12000, 112, 11872, 112, 2, pending);
        var ring = new RingPrizeObjectInstance(12000, 112, 11872, 112, 2, pending);
        for (var prize : List.<AbstractObjectInstance>of(bomb, ring)) {
            prize.setServices(services);
            prize.update(1, player);
            assertFalse(prize.isDestroyed());
        }
        assertEquals(2, pending[0]);
        for (int pass = 2; pass <= 3; pass++) {
            bomb.update(pass, player);
            ring.update(pass, player);
            assertEquals(0, pending[0]);
        }
        verify(player).addRings(-1);
        verify(player).addRings(1);
    }

    @Test
    void simpleCageReleasesBothRidersAfterRewindWithoutPinningAnExtraFollower() {
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        var sonic = mock(AbstractPlayableSprite.class);
        var tails = mock(AbstractPlayableSprite.class);
        var extra = mock(AbstractPlayableSprite.class);
        when(services.worldSession()).thenReturn(null);
        when(services.playerQuery().mainPlayerOrNull()).thenReturn(sonic);
        when(services.playerQuery().nativeP2OrNull()).thenReturn(tails);
        when(services.playerQuery().sidekicks()).thenReturn(List.of(tails, extra));
        var cage = new Cage(0);
        cage.setServices(services);
        cage.onSolidContact(tails, TOP, 1);
        cage.onSolidContact(sonic, TOP, 1);
        cage.onSolidContact(extra, TOP, 1);
        verify(sonic).setRolling(true);
        verify(tails).setRolling(true);
        verify(extra, never()).setRolling(true);
        var occupied = cage.captureRewindState();
        cage.releasePlayersForVisualDirection();
        cage.restoreRewindState(occupied);
        cage.visible = false;
        cage.update(2, sonic);
        for (var rider : List.of(sonic, tails)) {
            verify(rider, times(2)).setYSpeed((short) 0x400);
            verify(rider, times(2)).setOnObject(false);
        }
    }
}

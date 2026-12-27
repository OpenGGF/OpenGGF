package com.openggf.game.sonic3k.objects;

import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.game.GameId;
import com.openggf.game.rewind.RewindRoundTripHarness;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.StubObjectServices;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestIczFallingIceSpikes {
    @Test
    void restoredFallKeepsItsFractionAndDisablesTouchBeforeRangeDeletion() {
        var harness = RewindRoundTripHarness.build(GameId.S3K);
        var manager = harness.objectManager();
        var spikes = manager.createDynamicObject(() -> new IczIceSpikesObjectInstance(
                new ObjectSpawn(160, 64, Sonic3kObjectIds.ICZ_ICE_SPIKES, 2, 0, false, 64)));
        var player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setCentreX((short) 160);
        ((StubObjectServices) manager.getObjectServices())
                .withPlayerQuery(new ObjectPlayerQuery(() -> player, List::of));
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
        try {
            for (int tick = 0; tick < 34; tick++) {
                spikes.update(tick, player);
                manager.refreshPostCameraRenderState();
            }
            harness.roundTrip();
            spikes = manager.activeObjectsOfType(IczIceSpikesObjectInstance.class).getFirst();
            AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
            for (int tick = 34; tick < 46; tick++) spikes.update(tick, player);
            assertEquals(64 + 71, spikes.getY());
            AbstractObjectInstance.updateCameraBounds(1024, 0, 1344, 224, 0);
            spikes.update(46, player);
            assertTrue(spikes.isPersistent());
            assertFalse(spikes.publishesTouchResponseListEntryThisFrame());
            spikes.update(47, player);
            assertTrue(spikes.isDestroyed());
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
            GraphicsManager.getInstance().resetState();
        }
    }

    @Test
    void subtypeTwoShakesThenAcceleratesAndRetiresBelowTheCamera() {
        int x = 0xB60;
        int y = 0x823;
        var spikes = new IczIceSpikesObjectInstance(
                new ObjectSpawn(x, y, Sonic3kObjectIds.ICZ_ICE_SPIKES, 2, 0, false, y));
        var player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setCentreX((short) (x - 32));
        AbstractObjectInstance.updateCameraBounds(x - 160, y - 64, x + 160, y + 160, 0);
        try {
            for (int tick = 0; tick < 3; tick++) {
                spikes.update(tick, player);
                spikes.refreshPostCameraRenderState();
            }
            assertFalse(spikes.publishesTouchResponseListEntryThisFrame());
            spikes.update(3, player);
            assertTrue(spikes.isShakeActiveForTesting());
            assertEquals(0x92, spikes.getCollisionFlags());
            for (int tick = 4; tick < 20; tick++) spikes.update(tick, player);
            assertTrue(spikes.isMoveTouchActiveForTesting());
            assertEquals(x, spikes.getX());
            for (int n = 1; n <= 55; n++) {
                spikes.update(19 + n, player);
                assertEquals(y + 0x38 * n * (n - 1) / 512, spikes.getY());
            }
            assertEquals(0, spikes.getCollisionFlags());
            assertFalse(spikes.isDestroyed());
            assertTrue(spikes.isPersistent(), "the manager must not turn pending deletion into a range unload");
            spikes.update(75, player);
            assertTrue(spikes.isDestroyed());
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }
}

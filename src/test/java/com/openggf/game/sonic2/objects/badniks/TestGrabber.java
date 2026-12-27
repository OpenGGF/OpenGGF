package com.openggf.game.sonic2.objects.badniks;

import com.openggf.level.objects.ExplosionObjectInstance;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestablePlayableSprite;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TestGrabber {
    private final TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
    private final TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
    private final TestObjectServices services = new TestObjectServices() {
        @Override public ObjectPlayerQuery playerQuery() {
            return new ObjectPlayerQuery(() -> sonic, () -> List.of(tails));
        }
    }.withIsolatedObjectManager();

    private GrabberBadnikInstance grabber() {
        var enemy = new GrabberBadnikInstance(new ObjectSpawn(160, 112, 0xA7, 0, 0, false, 0));
        enemy.setServices(services);
        services.objectManager().addDynamicObjectAtSlot(enemy, 0x30);
        return enemy;
    }

    @Test
    void loadingDoesNotSpendAPatrolTick() {
        var enemy = grabber();
        enemy.updateMovement(1, sonic);
        assertEquals(160, enemy.getX());
        enemy.updateMovement(2, sonic);
        assertEquals(159, enemy.getX());
    }

    @Test
    void partnerCanStartTheDiveAndBeCaught() {
        var enemy = grabber();
        tails.setCentreX((short) 160);
        tails.setCentreY((short) 128);
        for (int i = 1; i <= 22; ++i) enemy.updateMovement(i, sonic);
        assertTrue(tails.isObjectControlled());
        assertFalse(sonic.isObjectControlled());
    }

    @Test
    void fullControlSkipsTheLegContactDuringCatchUpFlight() {
        var enemy = grabber();
        tails.setCentreX((short) 160);
        tails.setCentreY((short) 128);
        tails.setXSpeed((short) 0x14B);
        com.openggf.sprites.playable.ObjectControlState.nativeBit7FullControl().applyTo(tails);
        for (int i = 1; i <= 22; ++i) enemy.updateMovement(i, sonic);
        assertEquals(0x14B, tails.getXSpeed());
    }

    @Test
    void timeoutReusesTheBodySlotOnTheLastBlink() throws Exception {
        var enemy = grabber();
        var grab = GrabberBadnikInstance.class.getDeclaredMethod("grabPlayer",
                com.openggf.sprites.playable.AbstractPlayableSprite.class);
        grab.setAccessible(true);
        grab.invoke(enemy, sonic);
        // First blink after one tick, then reload intervals 16 through 2.
        for (int i = 1; i < 136; ++i) enemy.updateMovement(i, sonic);
        assertFalse(enemy.isDestroyed());
        enemy.updateMovement(136, sonic);
        assertTrue(enemy.isDestroyed());
        var explosions = services.objectManager().activeObjectsOfType(ExplosionObjectInstance.class);
        assertEquals(1, explosions.size());
        assertEquals(0x30, explosions.getFirst().getSlotIndex());
    }

    @Test
    void missesRetainThePatrolTimer() throws Exception {
        var enemy = grabber();
        var timer = GrabberBadnikInstance.class.getDeclaredField("patrolTimer");
        timer.setAccessible(true);
        timer.setInt(enemy, 37);
        var resume = GrabberBadnikInstance.class.getDeclaredMethod("returnToPatrol");
        resume.setAccessible(true);
        resume.invoke(enemy);
        assertEquals(37, timer.getInt(enemy));
    }
}

package com.openggf.game.sonic1.objects;

import com.openggf.game.GameServices;
import com.openggf.game.sonic1.objects.badniks.Sonic1CannonballInstance;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.SharedLevel;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_1)
class TestSonic1Cannonball {
    private static SharedLevel sbz2;

    @BeforeAll
    static void load() throws IOException {
        sbz2 = SharedLevel.load(SonicGame.SONIC_1, 5, 1);
    }

    @AfterAll
    static void close() {
        if (sbz2 != null) sbz2.dispose();
    }

    @ParameterizedTest
    @CsvSource({
            // Impact X, launch Y, incoming and outgoing horizontal pixels per update.
            "0x1528, 0x298,  1,  1", // flat, raw angle $FF
            "0x1582, 0x298, -1,  1", // descending, $08
            "0x1640, 0x24F,  1, -1"  // ascending, $F8
    })
    void bounceUsesTheFloorAngleReturnedByObjFloorDist(int x, int y, int incoming, int outgoing) {
        var fixture = startAt(0x1600);
        var ball = launch(x - 4 * incoming, y, incoming, 8);
        for (int i = 0; i < 4; i++) tick(fixture);
        assertEquals(x, ball.getX());
        assertEquals(y, ball.getY(), "landing aligns the ball with the floor");
        var landed = ball.captureRewindState();
        tick(fixture);
        assertEquals(x + outgoing, ball.getX());
        assertEquals(y - 3, ball.getY(), "the first upward step uses -$300");
        ball.restoreRewindState(landed);
        ball.update(0, null);
        assertEquals(x + outgoing, ball.getX());
        assertEquals(y - 3, ball.getY());
    }

    @Test
    void theFuseAndItsExplosionKeepTheSameSlotOutsideTheHorizontalWindow() {
        var fixture = startAt(0x1790);
        var ball = launch(0x1524, 0x298, 1, 1);
        var objects = GameServices.level().getObjectManager();
        int slot = ball.getSlotIndex();
        tick(fixture);
        assertTrue(GameServices.camera().getX() - ball.getX() > 256);
        for (int i = 1; i < 60; i++) tick(fixture);
        assertFalse(ball.isDestroyed());
        assertEquals(0x20, objects.occupiedDynamicSlotIdsWithReservations().get(slot));
        tick(fixture);
        assertTrue(ball.isDestroyed(), "CBal_ChkExplode waits for the signed timer to underflow");
        assertEquals(0x3F, objects.occupiedDynamicSlotIdsWithReservations().get(slot));
        // Expl_Main initializes the explosion on the conversion pass. The five
        // eight-tick frames in ExItem_Animate begin on the following pass.
        for (int i = 1; i < 40; i++) tick(fixture);
        assertEquals(0x3F, objects.occupiedDynamicSlotIdsWithReservations().get(slot));
        tick(fixture);
        assertNotEquals(0x3F, objects.occupiedDynamicSlotIdsWithReservations().get(slot));
    }

    @Test
    void theBottomBoundaryIsInclusive() {
        var fixture = startAt(0x1600);
        int bottom = GameServices.camera().getMaxY() + 224;
        var edge = launch(0x1524, bottom, 1, 8);
        var below = launch(0x1524, bottom + 1, 1, 8);
        tick(fixture);
        assertFalse(edge.isDestroyed());
        assertTrue(below.isDestroyed());
    }

    private HeadlessTestFixture startAt(int playerX) {
        return HeadlessTestFixture.builder().withSharedLevel(sbz2)
                .startPosition((short) playerX, (short) 0x42C).startPositionIsCentre().build();
    }

    private Sonic1CannonballInstance launch(int x, int y, int direction, int seconds) {
        return GameServices.level().getObjectManager().createDynamicObject(
                () -> new Sonic1CannonballInstance(x, y, direction * 0x100, seconds));
    }

    private void tick(HeadlessTestFixture fixture) {
        fixture.stepFrame(false, false, false, false, false);
    }
}

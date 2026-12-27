package com.openggf.game.sonic2.bumpers;

import com.openggf.tests.TestablePlayableSprite;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestCampaignBumperEdges {
    @Test
    void shallowUpKeepsTheWordAngle() {
        assertEquals(0x20, CNZBumperManager.resolveAngleBounceOutAngle(0x100, 0x20));
    }

    @Test
    void centredHitUsesTheRightwardBounce() {
        var player = collide(100, 0);
        assertTrue(player.getXSpeed() > 0);
        assertTrue(player.getYSpeed() < 0);
    }

    @Test
    void onlyTheLastDuckFrameAvoidsTheOverheadBumper() {
        assertTrue(collide(80, 0x4C).getAir());
        assertFalse(collide(80, 0x4D).getAir());
    }

    private TestablePlayableSprite collide(int bumperY, int frame) {
        var player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setHeight(38);
        player.setCentreX((short) 100);
        player.setCentreY((short) 100);
        player.setXSpeed((short) 0x400);
        player.setMappingFrame(frame);
        player.setAir(false);
        var manager = new CNZBumperManager(List.of(new CNZBumperSpawn(0, 2, 100, bumperY)));
        manager.update(player, 0, CNZBumperManager.ZONE_CNZ);
        return player;
    }
}

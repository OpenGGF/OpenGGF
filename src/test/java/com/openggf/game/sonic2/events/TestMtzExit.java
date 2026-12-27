package com.openggf.game.sonic2.events;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TestMtzExit {
    @Test
    void partnerFollowsBothExitWalls() {
        var cam = new com.openggf.camera.Camera();
        cam.setMaxX((short) 0x2BF0);
        int[] bounds = new int[2];
        var events = new Sonic2MTZEvents() {
            @Override protected com.openggf.camera.Camera camera() { return cam; }
            @Override protected short bossWallX() { return 0x2AC0; }
            @Override protected void setSidekickBounds(Integer l, Integer r, Integer b) {
                bounds[0] = l;
                bounds[1] = r;
            }
        };
        events.setEventRoutine(8);
        events.update(2, 1);
        assertArrayEquals(new int[]{0x2AC0, 0x2BF0}, bounds);
    }
}

package com.openggf.game.sonic2.objects.badniks;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;

class TestShellcracker {
    @Test
    void returningClawRestoresTheBodyFrameImmediately() throws Exception {
        var crab = new ShellcrackerBadnikInstance(new ObjectSpawn(160, 112, 0x9F, 0, 0, false, 0));
        var frame = ShellcrackerBadnikInstance.class.getSuperclass().getDeclaredField("animFrame");
        frame.setAccessible(true);
        frame.setInt(crab, 3);
        crab.signalClawDone();
        assertEquals(0, frame.getInt(crab));
    }
}

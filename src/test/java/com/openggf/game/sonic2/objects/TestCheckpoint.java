package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import static org.mockito.Mockito.*;

class TestCheckpoint {
    @Test
    void checkpoint() throws Exception {
        var spinner = new CheckpointDongleInstance(new CheckpointObjectInstance(new ObjectSpawn(160, 112, 0x79, 0, 0, false, 0), "post"));
        assertEquals(4, spinner.getPriorityBucket());
        for (int i=0;i<32;i++) spinner.update(i, null);
        assertFalse(spinner.isDestroyed());
        spinner.update(32, null);
        assertTrue(spinner.isDestroyed());
    }
}

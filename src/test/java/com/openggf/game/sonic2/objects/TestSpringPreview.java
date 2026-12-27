package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.ObjectSpawn;

class TestSpringPreview {
    @Test
    void springPreview() throws Exception {
        int[] idle = {0, 3, 0, 7, 7};
        for (int type = 0; type < idle.length; type++) {
            var pose = Sonic2ObjectPreviews.preview(new ObjectSpawn(0, 0, 0x41, type << 4, 0, false, 0));
            assertEquals(idle[type], pose.parts().getFirst().frame());
        }
    }
}

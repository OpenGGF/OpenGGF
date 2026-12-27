package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import static org.mockito.Mockito.*;

class TestSpinFlash {
    @Test
    void spinFlash() throws Exception {
        var tube = new MTZSpinTubeObjectInstance(new ObjectSpawn(160, 112, 0x67, 0, 0, false, 0));
        var field = MTZSpinTubeObjectInstance.class.getDeclaredField("animationState");
        field.setAccessible(true);
        var animation = (ObjectAnimationState) field.get(tube);
        animation.setAnimId(1);
        for (int i = 0; i < 48; i++) animation.update();
        assertEquals(1, animation.getAnimId());
    }
}

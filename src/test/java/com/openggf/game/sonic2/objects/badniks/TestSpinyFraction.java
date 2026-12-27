package com.openggf.game.sonic2.objects.badniks;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import static org.mockito.Mockito.*;

class TestSpinyFraction {
    @Test
    void spinyFraction() throws Exception {
        var item = new SpinyBadnikInstance(new ObjectSpawn(160, 112, 0xA5, 0, 0, false, 0));
        var movingLeft = SpinyBadnikInstance.class.getDeclaredField("movingLeft");
        movingLeft.setAccessible(true);
        movingLeft.set(item, true);
        var step = SpinyBadnikInstance.class.getDeclaredMethod("updatePatrolling", AbstractPlayableSprite.class);
        step.setAccessible(true);
        step.invoke(item,new Object[]{null});
        assertEquals(159,item.getX());
    }
}

package com.openggf.game.sonic2.objects.badniks;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import java.util.List;
import static org.mockito.Mockito.*;

class TestBuzzerFlame {
    @Test
    void buzzerFlame() throws Exception {
        var bee = new BuzzerBadnikInstance(new ObjectSpawn(160, 112, 0x4B, 0, 0, false, 0));
        var ctor = BuzzerBadnikInstance.BuzzerFlameChild.class.getDeclaredConstructor(ObjectSpawn.class,BuzzerBadnikInstance.class);
        ctor.setAccessible(true);
        var jet = ctor.newInstance(new ObjectSpawn(160, 112, 0x4B, 0, 0, false, 0),bee);
        var s = mock(ObjectServices.class);
        jet.setServices(s);
        jet.appendRenderCommands(List.of());
        verify(s,never()).renderManager();
    }
}

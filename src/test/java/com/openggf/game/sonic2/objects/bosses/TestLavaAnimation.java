package com.openggf.game.sonic2.objects.bosses;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import static org.mockito.Mockito.*;

class TestLavaAnimation {
    @Test
    void lavaAnimation() throws Exception {
        var smoke = new HTZBossSmokeParticle(160,112);
        var f = HTZBossSmokeParticle.class.getDeclaredField("animFrame");
        f.setAccessible(true);
        for(int i=0;i<17;i++) smoke.update(i, null);
        assertEquals(0,f.getInt(smoke));
        smoke.update(17, null);
        assertEquals(1,f.getInt(smoke));
    }
}

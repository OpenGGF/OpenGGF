package com.openggf.game.sonic2.objects.bosses;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.game.PlayableEntity;
import java.util.List;
import static org.mockito.Mockito.*;

class TestPipeCursor {
    @Test void retractCursorDoesNotMoveTheControlSegment() {
        var boss = mock(Sonic2CPZBossInstance.class);
        when(boss.getY()).thenReturn(240);
        var item = new CPZBossPipe(new ObjectSpawn(160, 112, 0x5D, 0, 0, false, 0),boss);
        item.beginRetractFromPump();
        item.setServices(mock(ObjectServices.class, RETURNS_DEEP_STUBS));
        item.update(1, null);
        assertEquals(240,item.getPipeY());
        assertEquals(0x58,item.getPipeYOffset());
    }
}

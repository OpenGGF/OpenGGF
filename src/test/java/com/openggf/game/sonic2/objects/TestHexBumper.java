package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import static org.mockito.Mockito.*;

class TestHexBumper {
    @Test
    void nearDiagonalHitBouncesVertically() {
        var item = new HexBumperObjectInstance(new ObjectSpawn(160, 112, 0xD7, 0, 0, false, 0),"item");
        item.setServices(mock(ObjectServices.class, RETURNS_DEEP_STUBS));

        var p = mock(AbstractPlayableSprite.class);
        when(p.getCentreX()).thenReturn((short)140);
        when(p.getCentreY()).thenReturn((short)133);
        item.onTouchResponse(p, null, 1);
        item.update(1, p);
        verify(p).setYSpeed((short)0x800);
    }
}

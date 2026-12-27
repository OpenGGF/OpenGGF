package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.game.PlayableEntity;
import static org.mockito.Mockito.*;

class TestTurretVisibility {
    @Test
    void onlyArmsWhenVisible() throws Exception {
        var turret = spy(new WallTurretObjectInstance(new ObjectSpawn(160, 112, 0xB8, 0, 0, false, 0),"turret"));
        doReturn(false).when(turret).isWithinSolidContactBounds();
        var p = mock(AbstractPlayableSprite.class);
        when(p.getCentreX()).thenReturn((short)160);
        when(p.getCentreY()).thenReturn((short)160);
        var step = WallTurretObjectInstance.class.getDeclaredMethod("updateIdle",PlayableEntity.class);
        step.setAccessible(true);
        step.invoke(turret,p);
        var state = WallTurretObjectInstance.class.getDeclaredField("routine");
        state.setAccessible(true);
        assertEquals(2,state.getInt(turret));
        doReturn(true).when(turret).isWithinSolidContactBounds();
        step.invoke(turret, p);
        assertEquals(4, state.getInt(turret));
    }
}

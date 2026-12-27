package com.openggf.game.sonic2.events;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestHillBounds {
    @Test
    void defeatPublishesTheCurrentWallWithoutChangingVerticalBounds() {
        var item = spy(new Sonic2HTZEvents());
        item.setEventRoutine(18);
        var c = mock(com.openggf.camera.Camera.class);
        when(c.getMaxX()).thenReturn((short) 0x3400);
        doReturn(c).when(item).camera();
        var gs = mock(com.openggf.game.GameStateManager.class);
        when(gs.isBossDefeatedFlag()).thenReturn(true);
        doReturn(gs).when(item).gameState();
        doReturn((short) 0x3020).when(item).bossWallX();
        doNothing().when(item).setSidekickBounds(any(), any(), any());
        doNothing().when(item).syncSidekickBoundsToCamera();
        item.update(1, 1);
        verify(item).setSidekickBounds(0x3020, 0x3400, null);
    }
}

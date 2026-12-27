package com.openggf.game.sonic2.events;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestCasinoWalls {
    @Test
    void approachClosesOnlyTheRightWall() {
        var item = spy(new Sonic2CNZEvents());
        doReturn(mock(com.openggf.camera.Camera.class)).when(item).camera();
        doReturn(mock(com.openggf.level.LevelManager.class, RETURNS_DEEP_STUBS)).when(item).levelManager();
        doReturn(mock(com.openggf.game.mutation.ZoneLayoutMutationPipeline.class)).when(item).mutationPipeline();
        doReturn(true).when(item).beginBossApproach(anyInt(), anyInt(), anyInt());
        doReturn((short) 0x27C0).when(item).bossWallX();
        doNothing().when(item).setSidekickBounds(any(), any(), any());
        item.update(1, 1);
        assertTrue(item.isRightArenaWallPlaced());
        assertFalse(item.isLeftArenaWallPlaced());
    }
}

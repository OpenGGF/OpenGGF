package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.level.objects.ObjectServices;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestMadmoleDrillContact {
    private final AbstractPlayableSprite player = mock(AbstractPlayableSprite.class);

    private MadmoleBadnikInstance.SideDrillChild touch(int random) {
        var drill = new MadmoleBadnikInstance.SideDrillChild(128, 128, 0, false);
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        when(services.rng().nextRaw()).thenReturn(random);
        drill.setServices(services);
        drill.update(1, player);
        drill.onTouchResponse(player, null, 2);
        try (var terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkFloorDist(anyInt(), anyInt(), anyInt()))
                    .thenReturn(TerrainCheckResult.noCollision());
            drill.update(2, player);
        }
        return drill;
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 0x80})
    void superPlayerIsNeitherThrownNorCaptured(int random) {
        when(player.isSuperSonic()).thenReturn(true);
        touch(random);
        verify(player, never()).setAir(true);
    }

    @Test
    void controlLossEndsTheCarryBeforeMovementOrFloorContact() {
        var drill = touch(0x80);
        verify(player).setAir(true);
        int x = drill.getX();
        int y = drill.getY();
        // A different object has cleared object_control before the carry dispatch.
        when(player.isObjectControlled()).thenReturn(false);
        drill.update(3, player);
        assertEquals(x, drill.getX());
        assertEquals(y, drill.getY());
        drill.update(4, player);
        assertNotEquals(x, drill.getX());
    }

    @Test
    void touchingTheWallIsNotYetPenetration() {
        var drill = touch(0x80);
        when(player.isObjectControlled()).thenReturn(true);
        try (var terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkRightWallDist(anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(0, (byte) 0, 0), new TerrainCheckResult(-1, (byte) 0, 0));
            drill.update(3, player);
            verify(player, never()).setXSpeed(anyShort());
            drill.update(4, player);
            verify(player).setXSpeed((short) -0x380);
        }
    }
}

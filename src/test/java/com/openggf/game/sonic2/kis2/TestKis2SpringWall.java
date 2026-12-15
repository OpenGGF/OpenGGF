package com.openggf.game.sonic2.kis2;

import com.openggf.game.GameModule;
import com.openggf.game.patch.PatchContext;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.MTZSpringWallObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SolidContact;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

class TestKis2SpringWall {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void springWallCancelsGlideOnlyInTheLockOnProgram(boolean lockOn) {
        Sonic2GameModule stock = new Sonic2GameModule();
        GameModule host = lockOn ? new Kis2GameModule(stock, mock(PatchContext.class)) : stock;
        ObjectSpawn spawn = new ObjectSpawn(0x0100, 0x0200, Sonic2ObjectIds.MTZ_SPRING_WALL,
                0x01, 0x01, false, 0);
        var wall = (MTZSpringWallObjectInstance) host.createObjectRegistry().create(spawn);
        wall.setServices(new TestObjectServices().withGameModule(host).withIsolatedObjectManager());

        var player = new TestablePlayableSprite("knuckles", (short) 0, (short) 0);
        player.setCentreX((short) 0x00ED);
        player.setCentreY((short) 0x0200);
        player.setAir(true);
        player.setDoubleJumpFlag(4);
        player.setDoubleJumpProperty((byte) 3);
        player.setAnimationId(0x20);
        player.setForcedAnimationId(0x20);
        player.setAbilityMappingFrameControl(true);
        player.setMappingFrame(0xB7);

        wall.onSolidContact(player, new SolidContact(false, true, false, false, true), 0);

        assertEquals(-0x0800, player.getXSpeed());
        assertEquals(-0x0800, player.getYSpeed());
        assertEquals(-1, player.getGSpeed());
        assertEquals(0, player.getAnimationId());
        assertEquals(0xB7, player.getMappingFrame());
        assertEquals(3, player.getDoubleJumpProperty());
        assertEquals(lockOn ? 0 : 4, player.getDoubleJumpFlag());
        assertEquals(lockOn ? -1 : 0x20, player.getForcedAnimationId());
        assertEquals(!lockOn, player.isObjectMappingFrameControl());
    }
}

package com.openggf;

import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.objects.AizMinibossFlameChild;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import openggf.bossrush.BossRushTestDriver;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;

/** The runner is protected while inspecting the live hazard on each ROM floor. */
@RequiresRom(SonicGame.SONIC_3K)
class TestBossRushHardS3kAngelIslandFloor extends BossRushSceneFixture {
    @ParameterizedTest
    @CsvSource({"sonic,AIZ1,320", "tails,AIZ1,320", "knuckles,AIZ1K,426"})
    void firstBreathMarksTheActualFloorBeforeArming(String runner, String fight, int width) throws Exception {
        screenWidth = width;
        screenHeight = width == WIDTH ? HEIGHT : 240;
        boot(false, List.of("s3k"));
        open(BossRushTestDriver.hard(runner, fight));
        input.handleKeyEvent(right, GLFW_PRESS);
        advanceUntil(driver::inFight, 1800, fight + " arena lock");

        var level = GameServices.level();
        int centre = (runner.equals("knuckles") ? 0x10C0 : 0x10E0) + 160;
        AizMinibossFlameChild marker = null;
        for (int i = 0; i < 600 && marker == null; i++) {
            protectedTick();
            for (var flame : level.getObjectManager().activeObjectsOfType(AizMinibossFlameChild.class)) {
                if (flame.getX() == centre && flame.getCollisionFlags() == 0) marker = flame;
            }
        }
        assertNotNull(marker, "a real breath must arm the central warning");
        assertTrue(level.getObjectRenderManager().getRenderer(Sonic3kObjectArtKeys.AIZ_MINIBOSS_FLAME).isReady());
        int floor = marker.getY() + 8;
        assertEquals(0, ObjectTerrainUtils.checkObjectFloor(level, centre, floor, null).distance());
        int warning = 0;
        while (warning < 45 && marker.getCollisionFlags() == 0) {
            assertFalse(marker.isDestroyed());
            assertEquals(centre, marker.getX());
            warning++;
            protectedTick();
        }
        // Depending on the free child slot the birth pass may have already
        // dispatched its first warning update.
        assertTrue(warning == 42 || warning == 43, "visible warning frames " + warning);
        for (int i = 0; i < 18; i++) {
            assertEquals(centre, marker.getX());
            assertEquals(floor - 16, marker.getY());
            assertNotEquals(0, marker.getCollisionFlags());
            protectedTick();
        }
        assertTrue(marker.isDestroyed());
        assertEquals(0, ObjectTerrainUtils.checkObjectFloor(level, centre, floor, null).distance());
        assertEquals(0, driver.handle.playerRings());
    }

    private void protectedTick() throws Exception {
        player().setInvulnerableFrames(120);
        tick();
        assertFalse(player().getDead());
        assertNull(driver.ended);
    }
}

package com.openggf;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.sonic2.objects.bosses.Sonic2EHZBossInstance;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import openggf.bossrush.BossRushTestDriver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** Exercise the actual setup scene, cartridge event and hosted results. */
@RequiresRom(SonicGame.SONIC_2)
class TestBossRushHard extends BossRushSceneFixture {
    private void openSetup() throws Exception {
        List<String> installed = List.of("s2");
        boot(false, installed);
        driver = BossRushTestDriver.menu(installed);
        launch(driver, () -> driver.entered);
        advanceUntil(() -> !loop.resolveFadeManager().isActive(), 150, "visible setup");
        tick();
    }

    private void chooseTrial() throws Exception {
        openSetup();
        pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
        pressPad(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT);
        pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
        pressPad(GLFW_GAMEPAD_BUTTON_X);
        advanceUntil(() -> driver.loads == 1, 180, "hosted launch");
        assertEquals(List.of("EHZ"), driver.encounterIds());
        assertEquals(0, driver.handle.playerRings());
        assertEquals("OFF", driver.pitStops());
        assertNull(driver.handle.playerShield());
    }

    private static Sonic2EHZBossInstance drillCar() {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(Sonic2EHZBossInstance.class::isInstance)
                .map(Sonic2EHZBossInstance.class::cast).findFirst().orElse(null);
    }

    private void drive(int buttons, int frames) throws Exception {
        steerStop(buttons);
        for (int i = 0; i < frames; i++) tick();
    }

    @ParameterizedTest
    @ValueSource(ints = {WIDTH, 496, 800})
    void tenUnassistedHitsReachResultsAndSaveOnlyTheTrialTime(int width) throws Exception {
        screenWidth = width;
        chooseTrial();
        assertEquals(width, GameServices.configuration().getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
        assertEquals(width, CameraPresentationAccess.width(GameServices.camera()));
        // Run into the room, coast to a stop and take a full jump for each pass.
        // These are player inputs from a clear. No actor or camera writes.
        drive(INPUT_RIGHT, 75);
        drive(0, 426);
        var car = drillCar();
        assertNotNull(car);
        assertEquals(10, car.getCollisionProperty());
        for (int pass = 0; pass < 10; pass++) {
            drive(INPUT_JUMP, 56);
            assertEquals(9 - pass, car.getCollisionProperty(), "pass " + (pass + 1));
            assertEquals(0, driver.handle.playerRings());
            if (pass == 9) break;
            assertEquals(pass % 2 == 0 ? -0x300 : 0x300, car.getState().xVel);
            drive(0, (pass % 2 == 0 ? 204 : 208) - 56);
        }
        steerStop(0);
        assertTrue(driver.handle.bossDefeatPlaying());
        awaitVictoriousExit("hard fight returns after the defeat animation");
        assertTrue(driver.result().cleared());
        assertEquals(0, driver.result().retries());
        assertEquals(List.of(driver.result().totalFrames()), driver.splitFrames());
        assertEquals(driver.result().totalFrames(), driver.storedTotal());
        assertEquals(-1, driver.storedFullGameTotal("s2"));
    }

    @Test
    void missingTheFirstJumpCostsALifeAndResetsTheChallenge() throws Exception {
        chooseTrial();
        drive(INPUT_RIGHT, 75);
        steerStop(0);
        advanceUntil(() -> driver.step != null && driver.step.playerDead(), 600, "zero-ring contact");
        advanceUntil(() -> driver.loads == 2, 650, "native restart");
        assertEquals(0, driver.handle.playerRings());
        assertNull(driver.handle.playerShield());
        drive(INPUT_RIGHT, 75);
        steerStop(0);
        advanceUntil(() -> drillCar() != null && drillCar().getState().xVel < 0, 600, "second charge");
        assertEquals(10, drillCar().getCollisionProperty());
        assertEquals(-0x300, drillCar().getState().xVel);
        assertEquals(-1, driver.storedTotal());
    }

    @Test
    void switchingBackToSonic2RestoresThePlayersSettingsAndStockCar() throws Exception {
        openSetup();
        pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN); // Games
        pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN); // Starting rings
        pressPad(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT); // 4
        pressPad(GLFW_GAMEPAD_BUTTON_DPAD_UP);
        pressPad(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT); // Hard
        pressPad(GLFW_GAMEPAD_BUTTON_DPAD_LEFT); // Sonic 2
        pressPad(GLFW_GAMEPAD_BUTTON_DPAD_UP);
        pressPad(GLFW_GAMEPAD_BUTTON_X);
        advanceUntil(() -> driver.loads == 1, 180, "ordinary launch");
        assertTrue(driver.encounterIds().size() > 1);
        assertEquals(4, driver.handle.playerRings());
        drive(INPUT_RIGHT, 75);
        steerStop(0);
        advanceUntil(() -> drillCar() != null && drillCar().getState().xVel < 0, 600, "ordinary charge");
        assertEquals(8, drillCar().getCollisionProperty());
        assertEquals(-0x200, drillCar().getState().xVel);
    }
}

package com.openggf.game.sonic1.events;

import com.openggf.game.GameServices;
import com.openggf.game.sonic1.scroll.Sonic1ZoneConstants;
import com.openggf.level.objects.BreathingBubbleInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_1)
class TestSonic1FixedAirCountdown {
    private AbstractPlayableSprite sonic;
    private ObjectManager objects;
    private Sonic1LevelEventManager events;

    @BeforeEach
    void loadLabyrinth() {
        var game = HeadlessTestFixture.builder().withZoneAndAct(Sonic1ZoneConstants.ZONE_LZ, 0).build();
        sonic = game.sprite();
        objects = GameServices.level().getObjectManager();
        events = (Sonic1LevelEventManager) sonic.currentGameModule().getLevelEventProvider();
        int water = GameServices.water().getGameplayWaterLevelY(
                GameServices.level().getFeatureZoneId(), GameServices.level().getFeatureActId());
        GameServices.camera().setY((short) water);
        sonic.setCentreX((short) (GameServices.camera().getX() + 160));
        sonic.setCentreY((short) (water + 128));
        sonic.setInWater(true);
    }

    @ParameterizedTest
    @CsvSource({"17,29", "28,29", "42,43", "43,92", "55,92"})
    void recoveringAirCancelsOnlyTheNumberWaitingForAir(int recoverAfter, int deleteAt) {
        var air = sonic.getDrowningController();
        air.setRemainingAirFromFixedCountdown(10);
        air.spawnFixedCountdownBubble(5, false);
        var bubble = objects.getActiveObjects().stream()
                .filter(BreathingBubbleInstance.class::isInstance)
                .map(BreathingBubbleInstance.class::cast)
                .filter(b -> b.getCountdownNumber() == 5).findFirst().orElseThrow();
        int startY = bubble.getY();
        for (int step = 1; step <= deleteAt; step++) {
            bubble.update(step, sonic);
            assertEquals(step == deleteAt, bubble.isDestroyed(), "step " + step);
            if (step == 27) {
                assertEquals(startY - 15, bubble.getY(), "27 rises by -$88 before locking");
            }
            if (step == 28) {
                GameServices.camera().setY((short) (GameServices.camera().getY() + 2));
            }
            if (step == 29 && deleteAt > 29) {
                assertEquals(startY - 13, bubble.getY(), "the number stays fixed on screen");
            }
            if (step == recoverAfter) sonic.replenishAir();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void firstWarningAfterABreathIsNumberedAndKeepsTheOriginalSecond(boolean surface) {
        events.updateFixedInLevelObjectsBeforeDynamicObjects();
        var air = sonic.getDrowningController();
        air.setRemainingAirFromFixedCountdown(12);
        advanceCountdown(60 + 20);
        assertEquals(1, warnings(), "first warning at 12 seconds");
        if (surface) {
            sonic.updateWaterState(sonic.getCentreY() + 1);
            assertFalse(sonic.isInWater());
            sonic.updateWaterState(sonic.getCentreY() - 1);
            assertTrue(sonic.isInWater());
        } else {
            sonic.replenishAir();
        }
        assertEquals(30, air.getRemainingAir());
        air.setRemainingAirFromFixedCountdown(12);
        advanceCountdown(39);
        assertEquals(12, air.getRemainingAir(), "a breath leaves the second timer running");
        advanceCountdown(1);
        assertEquals(11, air.getRemainingAir());
        advanceCountdown(20);
        assertEquals(2, warnings(), "the second warning must also show five");
    }

    private void advanceCountdown(int steps) {
        for (int i = 0; i < steps; i++) events.updateFixedInLevelObjectsBeforeDynamicObjects();
    }

    private long warnings() {
        return objects.getActiveObjects().stream()
                .filter(o -> o instanceof BreathingBubbleInstance b && b.getCountdownNumber() == 5)
                .count();
    }
}

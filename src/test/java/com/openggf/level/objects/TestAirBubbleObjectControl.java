package com.openggf.level.objects;

import com.openggf.game.GameServices;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.objects.Sonic1BubblesObjectInstance;
import com.openggf.game.sonic1.scroll.Sonic1ZoneConstants;
import com.openggf.game.sonic2.objects.BubbleObjectInstance;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestAirBubbleObjectControl {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @RequiresRom(SonicGame.SONIC_1)
    void labyrinthBubbleChecksPlayerControl(boolean racing) {
        var game = HeadlessTestFixture.builder().withZoneAndAct(Sonic1ZoneConstants.ZONE_LZ, 0).build();
        checkBubble(racing, game.sprite(), new Sonic1BubblesObjectInstance(
                new ObjectSpawn(160, 0x600, 0x64, 2, 0, false, 0)));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @RequiresRom(SonicGame.SONIC_2)
    void aquaticRuinBubbleChecksPlayerControl(boolean racing) {
        var game = HeadlessTestFixture.builder().withZoneAndAct(Sonic2ZoneConstants.ZONE_ARZ, 0).build();
        checkBubble(racing, game.sprite(), new BubbleObjectInstance(160, 0x600, 2, 0));
    }

    private static void checkBubble(boolean racing, AbstractPlayableSprite player, AbstractObjectInstance bubble) {
        if (racing) SessionManager.getCurrentGameplayMode().beginGameplayRun(
                GameplayRunPolicy.competition(), GameServices.level().getCurrentZone(), 0);
        bubble.setServices(GameServices.level().getObjectManager().getObjectServices());
        AbstractObjectInstance.updateCameraBounds(0, 0x580, 320, 0x660, 0);
        try {
            // The large bubble grows through four 15-tick frames before it can be inhaled.
            for (int i = 0; i < 60; i++) {
                bubble.update(i, null);
            }
            player.setCentreX((short) bubble.getX());
            player.setCentreY((short) (bubble.getY() + 8));
            player.setInWater(true);
            assertTrue(player.applyDrownDeath());
            player.setYSpeed((short) 0x100);
            bubble.update(60, player);
            if (racing) {
                assertEquals(0, player.getYSpeed(), "published races let a drowned player inhale");
                return;
            }
            assertEquals(0x100, player.getYSpeed(), "a drowned player keeps sinking");

            var tails = new Tails("tails_p2", (short) 0, (short) 0);
            tails.setCpuControlled(true);
            tails.setCentreX(player.getCentreX());
            tails.setCentreY(player.getCentreY());
            tails.setInWater(true);
            tails.setYSpeed((short) 0x100);
            ObjectControlState.nativeBit7FullControl().applyTo(tails);
            bubble.update(61, tails);
            assertEquals(0x100, tails.getYSpeed(), "full control also blocks a living player");

            ObjectControlState.nativeBits0To6CpuAllowedMovementSuppressed().applyTo(tails);
            bubble.update(62, tails);
            assertEquals(0, tails.getYSpeed(), "$01 still allows the same bubble to be inhaled");
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }
}

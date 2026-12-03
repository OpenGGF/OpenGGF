package com.openggf.game.sonic3k.objects;

import com.openggf.game.soniccd.player.SonicCdRules;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.managers.PlayableSpriteMovement;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class TestObjectTimedChargeHandoffs {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aizVineGrabCancelsTimedCharge(boolean rolling) throws Exception {
        var handle = new AizVineHandleLogic.State();
        handle.x = 0x2000;
        handle.y = 0x0400;
        var player = chargingPlayer(handle.x, handle.y, rolling);
        AizVineHandleLogic.updatePlayers(handle, null, player, null, 0);
        assertTrue(player.isObjectControlled());
        assertEquals(0, movement(player).timedChargeTimer());
        assertEquals(rolling, player.getRolling(), "the grab preserves the ROM roll flag");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void mushroomHillPulleyGrabCancelsTimedCharge(boolean rolling) throws Exception {
        var pulley = new MhzPulleyLiftObjectInstance(new ObjectSpawn(0x1800, 0x0600, 0x06, 1, 0, false, 0));
        var player = chargingPlayer(0x17CE, 0x062C, rolling);
        player.setAir(true);
        player.setYSpeed((short) 0x200);
        pulley.update(0, player);
        assertTrue(player.isObjectControlled());
        assertEquals(0, movement(player).timedChargeTimer());
        assertEquals(rolling, player.getRolling());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void flyingBatteryTrapSpringLaunchCancelsTimedCharge(boolean rolling) throws Exception {
        var player = chargingPlayer(0x2000, 0x0400, rolling);
        FbzTrapSpringObjectInstance.launchPlayer(player, 0, new TestObjectServices());
        assertTrue(player.getAir());
        assertEquals(-0x1000, player.getYSpeed());
        assertEquals(0, movement(player).timedChargeTimer());
        assertEquals(rolling, player.getRolling());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void cluckoidWindExemptsTimedSpinDashButPushesDuringPeelOut(boolean rolling) throws Exception {
        var player = chargingPlayer(228, 100, rolling);
        CluckoidWindPressure.apply(100, 100, false, player);
        assertEquals(rolling ? 228 : 236, player.getCentreX());
        assertEquals(10, movement(player).timedChargeTimer());
        movement(player).cancelTimedCharge();
        CluckoidWindPressure.apply(100, 100, false, player);
        assertEquals(rolling ? 236 : 244, player.getCentreX(), "uncharged rolling is exposed to wind");
    }

    private static TestablePlayableSprite chargingPlayer(int x, int y, boolean rolling) throws Exception {
        var player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setGameRulesForTest(SonicCdRules.RULES);
        player.setRolling(rolling);
        player.setCentreX((short) x);
        player.setCentreY((short) y);
        // Seed the live movement timer at the collision boundary. Both charge
        // moves share this byte and select their mode with the roll flag.
        var timer = PlayableSpriteMovement.class.getDeclaredField("chargeTimer");
        timer.setAccessible(true);
        timer.setInt(movement(player), 10);
        return player;
    }

    private static PlayableSpriteMovement movement(TestablePlayableSprite player) {
        return (PlayableSpriteMovement) player.getMovementManager();
    }
}

package com.openggf;

import com.openggf.control.InputHandler;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestAizFireDeath {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void deathHoldsBothTheApproachAndTheAcceleratingCurtain(boolean rising) throws Exception {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0).withSkippedZoneIntro()
                .startPosition((short) 0x2FB8, (short) 0x36B).startPositionIsCentre().build();
        var loop = new GameLoop(new InputHandler());
        loop.setGameMode(GameMode.LEVEL);
        var events = ((Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider()).getAizEvents();
        for (int i = 0; i < 900 && (events.getFireTransitionFrames() == 0
                || rising && events.getFireRiseSpeed() == 0); i++) loop.step();
        assertTrue(events.getFireTransitionFrames() > 0);
        assertEquals(rising, events.getFireRiseSpeed() > 0);

        int y = events.getFireBgCopyFixed();
        int speed = events.getFireRiseSpeed();
        int phase = events.getFireWavePhase();
        int frames = events.getFireTransitionFrames();
        fixture.sprite().applyCrushDeath();
        for (int i = 0; i < 16; i++) loop.step();
        assertTrue(fixture.sprite().getDead());
        assertEquals(y, events.getFireBgCopyFixed());
        assertEquals(speed, events.getFireRiseSpeed());
        assertEquals(phase, events.getFireWavePhase());
        assertEquals(frames, events.getFireTransitionFrames());
    }
}

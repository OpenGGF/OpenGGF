package com.openggf.game.coop;

import com.openggf.control.CoopLocalInput;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameServices;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_2)
class TestCoopSharedScreen {
    @Test
    void fourPeopleMoveIndependentlyAndOnlyTheCollectorGetsTheRing() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails,sonic,tails", "off", null, null, null);
        var launch = new CoopLaunch(new GameplayLaunchTeam(CharacterKey.SONIC,
                List.of(CharacterKey.TAILS, CharacterKey.SONIC, CharacterKey.TAILS)), CoopLaunch.CameraRule.PACE);
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(launch::decorate);
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            assertNotNull(roster);
            assertEquals(4, roster.members().size());
            for (var player : roster.members()) {
                assertNull(player.getCpuController());
                assertFalse(player.isCpuControlled());
                assertNotNull(player.getSpriteRenderer());
            }
            for (int i = 0; i < 30; i++) step(session, CoopInputFrame.NEUTRAL);
            var primary = session.player();
            var p2 = roster.members().get(1);
            var p3 = roster.members().get(2);
            var p4 = roster.members().get(3);
            int x = primary.getCentreX(), left = p3.getCentreX(), y = p4.getCentreY();
            for (int i = 0; i < 24; i++) step(session, new CoopInputFrame(0, 8, 4, 0x10));
            assertEquals(x, primary.getCentreX());
            assertTrue(p3.getCentreX() < left);
            assertTrue(p4.getCentreY() < y);
            // Jump through the elevated first arc. The other three seats are idle.
            for (int i = 0; i < 40; i++) step(session, new CoopInputFrame(0, 8, 0, 0));
            for (int i = 0; i < 40; i++) step(session, new CoopInputFrame(0, 0x18, 0, 0));
            assertTrue(p2.getCentreX() > primary.getCentreX());
            assertTrue(p2.getRingCount() > 0, "P2 must collect an actual stage ring");
            assertEquals(0, primary.getRingCount());
            assertEquals(0, p3.getRingCount());
            assertEquals(0, p4.getRingCount());
            assertSame(primary, GameServices.camera().getFocusedSprite());
        }
    }

    static void step(GameplayCaptureSession session, CoopInputFrame frame) {
        CoopLocalInput.withFrame(session.loop().getInputHandler(), frame, session.loop()::step);
    }
}

package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.presentation.CharacterNameComposer;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.Sonic1CharacterFont;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Isolated
@RequiresRom(SonicGame.SONIC_1)
class TestSonic1BorrowedFinish {
    @ParameterizedTest
    @CsvSource({"tails,s2", "tails,s3k", "knuckles,s3k", "sonic,s3k"})
    void greenHillShowsTheFinishingPlayer(String start, String donor) throws Exception {
        var host = RomTestUtils.ensureSonic1RomAvailable();
        var source = donor.equals("s2")
                ? RomTestUtils.ensureSonic2RomAvailable() : RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(host != null && source != null, "Sonic 1 and " + donor + " ROMs required");
        boolean heroes = start.equals("sonic");
        var settings = new GameplayCaptureSession.Settings(320, start, heroes ? "tails,knuckles" : "",
                donor, source.toPath(), 0x2540, 0x360);
        try (var session = new GameplayCaptureSession(settings)) {
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.HEROES_MODE, heroes);
            config.setSessionOverride(SonicConfiguration.DISPLAY_COLOR_PROFILE, "RAW_RGB");
            config.setSessionOverride(SonicConfiguration.DISPLAY_COLOR_EXPANSION, "FULL");
            session.boot(host.toPath(), 0, 0, settings);
            for (int i = 0; i < 160; i++) {
                if (heroes && i == 100) SessionManager.getCurrentGameplayMode().getHeroesMode().requestSwitch(-1);
                session.step(null);
            }
            String leader = heroes ? "knuckles" : start;
            assertEquals(leader, session.player().characterKey().persisted());
            var right = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "");
            for (int i = 0; i < 400; i++) session.step(right);
            var image = session.render();

            // The settled Green Hill 1 board uses Tails' orange or Knuckles' red.
            int colour = leader.equals("tails") ? 0xFF9200 : 0xDB0024;
            int count = 0;
            for (int y = 146; y < 178; y++) for (int x = 137; x < 185; x++) {
                if ((image.argb(x, y) & 0xFFFFFF) == colour) count++;
            }
            assertTrue(count > 60, "missing " + leader + " on the sign");

            // Check the white strokes of every letter against the host title font.
            var name = CharacterNameComposer.compose(leader, Sonic1CharacterFont.title(GameServices.rom().getRom()),
                    Map.of(), 0).image();
            var pixels = name.pixels();
            int left = 128 - name.width() / 2;
            int strokes = 0;
            for (int y = 0; y < 16; y++) for (int x = 0; x < name.width(); x++) {
                if (pixels[y * name.width() + x] == 6) {
                    strokes++;
                    assertEquals(0xFFFFFF, image.argb(left + x, 52 + y) & 0xFFFFFF, leader);
                }
            }
            assertTrue(strokes > 0, "title letters have white strokes");
        }
    }
}

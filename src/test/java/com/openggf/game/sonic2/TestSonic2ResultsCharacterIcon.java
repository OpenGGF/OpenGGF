package com.openggf.game.sonic2;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.tests.SingletonResetExtension;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.util.PatternDecompressor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@code Load_EndOfAct} loads Tails' continue icon only when he plays alone. */
@RequiresRom(SonicGame.SONIC_2)
@Isolated
@ExtendWith(SingletonResetExtension.class)
class TestSonic2ResultsCharacterIcon {
    private static final int FIRST_ICON_TILE =
            Sonic2Constants.VRAM_BASE_MINI_CHARACTER - Sonic2Constants.VRAM_BASE_NUMBERS;

    @AfterEach
    void closeSession() {
        SessionManager.clear();
    }

    @ParameterizedTest(name = "{0} with [{1}]")
    @CsvSource({"sonic,'',false", "sonic,tails,false", "tails,'',true"})
    void resultsUseThePlayersContinueIcon(String main, String partner, boolean tailsIcon) throws IOException {
        GameServices.configuration().setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, main);
        GameServices.configuration().setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, partner);
        GameServices.module().createGame(TestEnvironment.currentRom());
        GraphicsManager.getInstance().initHeadless();
        var provider = (Sonic2ObjectArtProvider) GameServices.module().getObjectArtProvider();
        provider.loadArtForZone(Sonic2ZoneConstants.ROM_ZONE_CPZ);

        Pattern[] loaded = provider.getSheet(ObjectArtKeys.RESULTS).getPatterns();
        Pattern[] sonic = icon(Sonic2Constants.ART_NEM_MINI_SONIC_ADDR);
        Pattern[] tails = icon(Sonic2Constants.ART_NEM_MINI_TAILS_ADDR);
        assertTrue(differs(sonic, 0, tails), "the two ROM icons must differ for this test to mean anything");
        assertEquals(!tailsIcon, !differs(loaded, FIRST_ICON_TILE, sonic), "Sonic's icon");
        assertEquals(tailsIcon, !differs(loaded, FIRST_ICON_TILE, tails), "Tails' icon");
    }

    private static Pattern[] icon(int address) throws IOException {
        Pattern[] patterns = PatternDecompressor.nemesis(TestEnvironment.currentRom(), address);
        assertEquals(12, patterns.length, "continue icon tile count");
        return patterns;
    }

    private static boolean differs(Pattern[] sheet, int first, Pattern[] expected) {
        for (int tile = 0; tile < expected.length; tile++) {
            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 8; x++) {
                    if (sheet[first + tile].getPixel(x, y) != expected[tile].getPixel(x, y)) return true;
                }
            }
        }
        return false;
    }
}

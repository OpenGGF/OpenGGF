package com.openggf.game.sonic2;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.save.SaveSessionContext;
import com.openggf.game.save.SelectedTeam;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.level.Pattern;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.util.PatternDecompressor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mockStatic;

/**
 * The HUD life counter shows the lead character the way Level's PLC choice does:
 * {@code PlrList_Std1} leaves Sonic's counter, and {@code Player_mode} 2 (Tails alone)
 * loads {@code PlrList_TailsLife} over {@code ArtTile_ArtNem_life_counter}
 * (s2.asm:4793-4803, s2.asm:89488-89490).
 */
@RequiresRom(SonicGame.SONIC_2)
class TestSonic2LeadCharacterLivesIcon {
    private String previousMainCharacter;

    @AfterEach
    void tearDown() {
        if (previousMainCharacter != null) {
            GameServices.configuration().setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, previousMainCharacter);
        }
        SessionManager.clear();
    }

    @Test
    void tailsLeadLoadsTheTailsLifeCounter() throws Exception {
        Pattern[] hud = hudLivesFor("tails");
        Pattern[] tails = PatternDecompressor.nemesis(GameServices.rom().getRom(), Sonic2Constants.ART_NEM_TAILS_LIFE_ADDR);
        assertSamePixels(tails, hud);
    }

    @Test
    void sonicLeadKeepsTheSonicLifeCounter() throws Exception {
        Pattern[] hud = hudLivesFor("sonic");
        Pattern[] sonic = PatternDecompressor.nemesis(GameServices.rom().getRom(), Sonic2Constants.ART_NEM_SONIC_LIFE_ADDR);
        assertSamePixels(sonic, hud);
    }

    private Pattern[] hudLivesFor(String lead) throws Exception {
        var config = GameServices.configuration();
        previousMainCharacter = config.getString(SonicConfiguration.MAIN_CHARACTER_CODE);
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, lead);
        SessionManager.openGameplaySession(GameModuleRegistry.getCurrent(),
                SaveSessionContext.noSave("s2", new SelectedTeam(lead, List.of()), 0, 0));
        Sonic2ObjectArtProvider provider = new Sonic2ObjectArtProvider();
        try (MockedStatic<CrossGameFeatureProvider> donor = mockStatic(CrossGameFeatureProvider.class)) {
            donor.when(CrossGameFeatureProvider::isS3kDonorActive).thenReturn(false);
            provider.loadArtForZone(Sonic2ZoneConstants.ROM_ZONE_EHZ);
        }
        assertTrue(provider.getHudStaticArt().patterns().length >= provider.getHudLivesPatterns().length);
        return provider.getHudLivesPatterns();
    }

    private static void assertSamePixels(Pattern[] expected, Pattern[] actual) {
        assertEquals(expected.length, actual.length, "life counter tile count");
        for (int tile = 0; tile < expected.length; tile++) {
            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 8; x++) {
                    assertEquals(expected[tile].getPixel(x, y), actual[tile].getPixel(x, y),
                            "tile " + tile + " pixel (" + x + "," + y + ")");
                }
            }
        }
    }
}

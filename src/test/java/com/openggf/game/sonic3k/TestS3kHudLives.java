package com.openggf.game.sonic3k;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.graphics.PaletteUploadPresentation;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TestS3kHudLives {
    @Test
    void noSaveDrawsTheLiveByteAcrossBothRomBanksAndAfterRestore() throws Exception {
        var file = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(file != null, "S3K ROM required");
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(file.toPath(), Sonic3kZoneIds.ZONE_MGZ, 0, settings);
            // Let the initial palette fade finish before comparing foreground ink.
            for (int i = 0; i < 90; i++) {
                session.step(null);
                session.renderFrame();
            }
            var world = SessionManager.getCurrentWorldSession();
            assertFalse(S3kFullSaveGame.hasNativeSaveSlot(world));
            var rom = RomByteReader.fromRom(world.getDataSource().rom().orElseThrow());
            var state = GameServices.gameState();
            var start = state.capture();
            GameServices.configuration().setSessionOverride(SonicConfiguration.TRACE_SHOW_GAME_HUD, true);

            // Walk all 16 raw overflow tiles including the non-numeric debug glyphs.
            for (int lives : new int[]{3, 9, 10, 42, 99, 100, 111, 122, 133, 144, 155, 166, 177,
                    188, 199, 200, 211, 222, 233, 244, 255, 256}) {
                for (int i = state.getLives(); i < lives; i++) state.addLife();
                assertCounter(session, rom, lives & 0xFF);
                assertEquals(lives, state.getLives(), "drawing must not cap the live count");
            }
            state.restore(start);
            assertCounter(session, rom, 3);
        }
    }

    private static void assertCounter(GameplayCaptureSession session, RomByteReader rom, int count) {
        // The level publishes the HUD with its sprite table once per logic tick.
        session.step(null);
        GameServices.configuration().setSessionOverride(SonicConfiguration.TRACE_SHOW_GAME_HUD, false);
        var background = session.render();
        GameServices.configuration().setSessionOverride(SonicConfiguration.TRACE_SHOW_GAME_HUD, true);
        var frame = session.render();
        int[] palette = PaletteUploadPresentation.copyDisplayedPaletteArgb(GameServices.graphics(), 1);
        assertNotNull(palette);
        assertNotEquals(palette[1], palette[15], "visible debug ink and background");
        int visible = 0;
        // HUD_Lives (sonic3k.asm:18185-18238) indexes from ArtUnc_LivesDigits for both cells.
        for (int x = 0; x < 16; x++) {
            int tile = x < 8 ? count / 10 : count % 10;
            int source = Sonic3kConstants.ART_UNC_LIVES_DIGITS_ADDR + tile * 32;
            for (int y = 0; y < 8; y++) {
                int packed = rom.readU8(source + y * 4 + (x & 7) / 2);
                int ink = (x & 1) == 0 ? packed >>> 4 : packed & 15;
                int px = 48 + x, py = 208 + y;
                int under = background.argb(px, py) & 0xFFFFFF;
                int actual = frame.argb(px, py) & 0xFFFFFF;
                if (actual != under) visible++;
                int expected = ink == 0 || (x < 8 && tile == 0) ? under : palette[ink] & 0xFFFFFF;
                assertEquals(expected, actual,
                        () -> count + " lives at (" + px + ", " + py + "), tile " + tile);
            }
        }
        assertTrue(visible >= 8, "lives counter must add visible ink");
    }
}

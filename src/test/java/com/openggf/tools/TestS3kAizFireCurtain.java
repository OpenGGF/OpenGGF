package com.openggf.tools;

import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.events.FireCurtainStage;
import com.openggf.graphics.PaletteUploadPresentation;
import com.openggf.graphics.RgbaImage;
import com.openggf.level.Palette;
import com.openggf.level.PaletteDisplayColor;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kAizFireCurtain {
    @Test
    void endingTheGameDuringTheFireLeavesTheNextActTwoStartClear() throws Exception {
        var rom = RomTestUtils.ensureSonic3kRomAvailable().toPath();
        var arena = arenaSettings(320);
        try (var session = new GameplayCaptureSession(arena)) {
            session.boot(rom, 0, 0, arena);
            advanceTo(session, FireCurtainStage.AIZ2_REDRAW);
        }

        var fresh = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null,
                null, null, null, false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        try (var session = new GameplayCaptureSession(fresh)) {
            session.boot(rom, 0, 1, fresh);
            var events = (Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider();
            assertEquals(FireCurtainStage.INACTIVE, events.getAizEvents().getFireCurtainRenderState(224).stage());
        }
    }

    @ParameterizedTest
    @CsvSource({"400, true", "320, false"})
    void knucklesKeepsTheFlameColoursAcrossTheReload(int width, boolean prepared) throws Exception {
        // Start inside the arena. Neutral input lets the miniboss trigger the fire itself.
        var settings = arenaSettings(width);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0, settings);
            var level = GameServices.level();
            int installs = level.preparedLevelInstallCount();
            advanceTo(session, FireCurtainStage.AIZ1_RISING);
            session.renderFrame(); // Sample the flame strip before the terrain tables change.
            if (!prepared) {
                level.discardPreparedLevelLoad();
            }

            // AIZ1_AIZ2_Transition (sonic3k.asm:104678-104683) sets the flame colours.
            // loc_4FD62 (sonic3k.asm:104776-104797) restores the same six words.
            // The dense flames use line 4 entries 2–6. The torch cycles entry 1.
            var flames = Set.of(rgb(0x006E), rgb(0x00AE), rgb(0x00CE), rgb(0x02EE), rgb(0x0AEE));
            advanceTo(session, FireCurtainStage.AIZ1_FINISH);
            assertEquals(flames, centreColours(session.render()), "before reload");
            advanceTo(session, FireCurtainStage.AIZ2_REDRAW);
            assertEquals(1, level.getCurrentAct());
            assertEquals(installs + (prepared ? 1 : 0), level.preparedLevelInstallCount());
            var first = session.render();
            assertEquals(width, first.width());
            assertEquals(320, GameServices.camera().getWidth());
            assertEquals(flames, centreColours(first), "first picture of the new layout");
            session.step(null);
            assertEquals(flames, centreColours(session.render()), "next palette publication");

            // loc_50160 (sonic3k.asm:105124-105140) restores the darker colours
            // only once the flames subside. Entry 6 changes from $0AEE to $000C.
            advanceTo(session, FireCurtainStage.AIZ2_BG_REDRAW);
            session.step(null);
            var line = PaletteUploadPresentation.copyDisplayedPaletteArgb(GameServices.graphics(), 3);
            assertNotNull(line);
            assertEquals(rgb(0x000C), line[6] & 0xFFFFFF, "after the fire clears");
            assertFalse(session.player().getDead());
        }
    }

    private static GameplayCaptureSession.Settings arenaSettings(int width) {
        return new GameplayCaptureSession.Settings(width, "knuckles", "", "off", null,
                0x2FB8, 0x36B, null, false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
    }

    private static void advanceTo(GameplayCaptureSession session, FireCurtainStage stage) {
        var events = (Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider();
        for (int frame = 0; frame < 900; frame++) {
            session.step(null);
            if (events.getAizEvents().getFireCurtainRenderState(224).stage() == stage) {
                return;
            }
        }
        fail("Did not reach " + stage);
    }

    private static int rgb(int word) {
        var colour = new Palette.Color();
        colour.fromSegaFormat(word);
        return PaletteDisplayColor.packed(colour, GameServices.graphics());
    }

    private static Set<Integer> centreColours(RgbaImage picture) {
        // The middle of the arena excludes the HUD and the widescreen margins.
        Set<Integer> colours = new HashSet<>();
        for (int y = 64; y < 160; y++) {
            for (int x = picture.width() / 2 - 128; x < picture.width() / 2 + 128; x++) {
                colours.add(picture.argb(x, y) & 0xFFFFFF);
            }
        }
        return colours;
    }
}

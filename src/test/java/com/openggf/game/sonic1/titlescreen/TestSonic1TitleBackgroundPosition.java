package com.openggf.game.sonic1.titlescreen;

import com.openggf.game.TitleScreenProvider;
import com.openggf.level.scroll.ZoneScrollHandler;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** GM_Title's LevelSizeLoad and DeformLayers, on both releases. */
@RequiresRom(SonicGame.SONIC_1)
class TestSonic1TitleBackgroundPosition {
    private static final int HILL_LINE = 120;

    @ParameterizedTest
    @CsvSource({"sonic1.rom.path,s1.gen,8,1", "sonic1.rev00.rom.path,s1-r0.gen,14,0"})
    void backgroundSitsAtGreenHillsStartAndWaitsForTheHiddenPlayer(String property, String name,
            int height, int cloudStep) throws Exception {
        Path rom = Path.of(System.getProperty(property, name));
        assumeTrue(Files.isRegularFile(rom), () -> "Missing original ROM: " + rom);
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "none", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(rom, 0, 0, settings);
            var title = assertInstanceOf(Sonic1TitleScreenManager.class, session.loop().getTitleScreenProvider());
            for (int i = 0; i < 600 && title.getState() != TitleScreenProvider.State.ACTIVE; i++) session.step(null);
            var handler = (ZoneScrollHandler) field(title, "scrollHandler");
            int[] lines = (int[]) field(title, "horizScrollBuf");
            // The hidden player starts at X 80 and moves 2 px a pass: the camera follows from X 162.
            for (int pass = 1; pass <= 45; pass++) {
                session.step(null);
                assertEquals(height, handler.getVscrollFactorBG(), "background Y, pass " + pass);
                assertEquals(Math.max(0, pass - 41), -(short) lines[HILL_LINE], "hills, pass " + pass);
                if (pass <= 41) assertEquals((pass + 1) * cloudStep, -(short) lines[0], "top cloud, pass " + pass);
            }
        }
    }

    private static Object field(Sonic1TitleScreenManager title, String name) throws Exception {
        var field = Sonic1TitleScreenManager.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(title);
    }
}

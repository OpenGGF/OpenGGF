package com.openggf.game.modzone;

import com.openggf.data.Rom;
import com.openggf.game.GameId;
import com.openggf.game.GameModuleRegistry;
import com.openggf.level.scroll.ZoneScrollHandler;
import com.openggf.tests.RomTestUtils;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Every background of the three games works without the events of its act, and rewinds. */
class TestStockBackgrounds {
    private static final int SCREEN = 224;

    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void everyBackgroundMovesWithTheCameraAndReplaysAfterARewind(GameId game) throws Exception {
        File file = switch (game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            default -> RomTestUtils.ensureSonic3kRomAvailable();
        };
        assumeTrue(file != null, "Needs the " + game + " ROM");
        var module = GameModuleRegistry.createStockModule(game);
        var provider = module.getModLevelSettingsProvider();
        var zones = new HashSet<Integer>();
        var labels = new HashSet<String>();
        var failures = new ArrayList<String>();
        var still = new ArrayList<String>();
        try (var rom = new Rom()) {
            assertTrue(rom.open(file.getAbsolutePath()));
            for (var option : provider.stockScrollSources()) {
                zones.add(option.source().zone());
                assertTrue(labels.add(option.label()), "two backgrounds are called " + option.label());
                var settings = ModLevelSettings.DEFAULT.withBackground(option.source());
                var scroll = provider.create(settings, rom).scroll();
                scroll.init(200, 0, 288);
                run(scroll, 0, 40);
                Object saved = scroll.captureRewindState();
                var expected = run(scroll, 40, 80);
                run(scroll, 300, 340);
                scroll.restoreRewindState(saved);
                var again = run(scroll, 40, 80);
                for (int i = 0; i < expected.size(); i++) if (!Arrays.equals(expected.get(i), again.get(i))) {
                    failures.add(option.label() + " differs after a rewind, frame " + (40 + i));
                    break;
                }
                if (expected.stream().map(Arrays::hashCode).distinct().count() == 1) still.add(option.label());
            }
        }
        assertEquals(List.of(), failures);
        // In Death Egg DEZ1_BackgroundInit and DEZ2_BackgroundInit clear the background's place and nothing moves it again.
        assertEquals(game == GameId.S3K ? List.of("Death Egg Act 1", "Death Egg Act 2", "Gumball", "Death Egg Boss") : List.of(), still, "backgrounds that stand still");
        var without = new ArrayList<Integer>();
        for (int zone = 0; zone < module.getZoneRegistry().getZoneCount(); zone++) if (!zones.contains(zone)) without.add(zone);
        // The ending and the slot machine draw theirs by their own rules.
        assertEquals(game == GameId.S3K ? List.of(13, 21) : List.of(), without, "zones without a background");
    }

    /** What the screen would show: the background's place on every line and its height. */
    private static List<int[]> run(ZoneScrollHandler scroll, int from, int to) {
        var frames = new ArrayList<int[]>();
        for (int frame = from; frame < to; frame++) {
            int[] words = new int[SCREEN];
            scroll.update(words, frame * 6, 288, frame, 200);
            int[] shown = new int[SCREEN + 2];
            for (int line = 0; line < SCREEN; line++) shown[line] = (short) words[line];
            shown[SCREEN] = scroll.getVscrollFactorBG();
            shown[SCREEN + 1] = scroll.getBgCameraX();
            frames.add(shown);
        }
        return frames;
    }
}

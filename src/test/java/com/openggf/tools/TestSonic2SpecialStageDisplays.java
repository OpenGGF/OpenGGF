package com.openggf.tools;

import com.openggf.capture.GlReadPixelsGrabber;
import com.openggf.configuration.ConfigCatalog;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.SpecialStageViewport;
import com.openggf.game.sonic2.Sonic2SpecialStageProvider;
import com.openggf.game.sonic2.kis2.Kis2SpecialStageProvider;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlDriver;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT;
import static org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT;
import static org.lwjgl.opengl.GL11.glClear;
import static org.lwjgl.opengl.GL11.glViewport;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** The special stage's displays only draw: whatever is on the screen, the stage underneath is the same one. */
class TestSonic2SpecialStageDisplays {
    private static final Path RECORDING = Path.of("src/test/resources/traces/s2/special_stage"),
            KNUCKLES = Path.of("src/test/resources/traces/kis2/runs/kis2-full-run-all-emeralds/ss");
    /** The row that shows the runners' counters for the first time, or a little later, and the line below them. */
    private static final int COUNTERS_FROM = 330, COUNTERS_END = 48;
    private static final String ORIGINAL = "ORIGINAL", LOCK_ON = System.getProperty("kis2.rom.path", "");

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void changingTheDisplayEverySecondLeavesTheRecordingUntouched() throws Exception {
        List<Long> original = states(List.of(ORIGINAL), 320);
        List<Long> swapped = states(ConfigCatalog.meta(SonicConfiguration.S2_SPECIAL_STAGE_DISPLAY).choices(), 400);
        assertEquals(original.size(), swapped.size());
        for (int row = 0; row < original.size(); row++) {
            assertEquals(original.get(row), swapped.get(row), "the stage after row " + row);
        }
    }

    /** The ROM's own columns stay as they are, there is stage on both sides of them, and only the counters may move out. */
    @ParameterizedTest
    @CsvSource({"400, 6000", "800, 1500"})
    @RequiresRom(SonicGame.SONIC_2)
    void aWideScreenOnlyAddsToTheRomsPicture(int width, int rows) throws Exception {
        int left = (width - 256) / 2;
        play(RECORDING, width, rows, (row, stage, recording) -> {
            if (row < COUNTERS_FROM || row % 61 != 0) return;
            byte[] narrow = picture(stage, ORIGINAL, 320, false);
            byte[] wide = picture(stage, ORIGINAL, width, false);
            byte[] corners = picture(stage, ORIGINAL, width, true);
            int missing = 0, changed = 0, bars = 0, empty = 0, elsewhere = 0;
            for (int i = 0; i < 320 * 224; i++) {
                int x = i % 320 - 32;
                boolean rom = x >= 0 && x < 256;
                if (rom == (colour(narrow, i) == 0)) {
                    if (rom) missing++; else bars++;
                }
                if (rom && colour(narrow, i) != colour(wide, i / 320 * width + left + x)) changed++;
            }
            for (int i = 0; i < width * 224; i++) {
                int x = i % width - left;
                if ((x < 0 || x >= 256) && colour(wide, i) == 0) empty++;
                if (223 - i / width >= COUNTERS_END && colour(wide, i) != colour(corners, i)) elsewhere++;
            }
            // Bombs and the START banner's flags have some black in them.
            assertTrue(missing < 256 * 224 / 10, "row " + row + ": " + missing + " black pixels in the ROM's own picture");
            assertTrue(empty < left * 2 * 224 / 10, "row " + row + ": " + empty + " black pixels beside it");
            assertEquals(0, changed, "row " + row + ": pixels of the ROM's picture that changed");
            assertEquals(0, bars, "row " + row + ": pixels beside the ROM's picture on a screen of its own shape");
            assertEquals(0, elsewhere, "row " + row + ": pixels that moved with the counters");
            assertFalse(Arrays.equals(wide, corners), "row " + row + ": the counters stay where they are");
        });
    }

    /** A change of display moves nothing: every white dot of the counters is where the original has it. */
    @ParameterizedTest
    @CsvSource({"320, false", "400, false", "800, true"})
    @RequiresRom(SonicGame.SONIC_2)
    void theCountersStayInPlaceInEveryDisplay(int width, boolean edges) throws Exception {
        countersStayInPlace(RECORDING, width, edges);
    }

    /** He has a stage of his own from the lock-on cartridge, with one counter in the middle. Only Modern puts his name on it. */
    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void knucklesHasEveryDisplayToo() throws Exception {
        assumeTrue(!LOCK_ON.isBlank(), "KiS2 lock-on ROM not available");
        countersStayInPlace(KNUCKLES, 400, true);
    }

    private static void countersStayInPlace(Path run, int width, boolean edges) throws Exception {
        int[] figures = {0};
        play(run, width, 1500, (row, stage, recording) -> {
            if (row < COUNTERS_FROM || row % 61 != 0 && row % 61 != 55) return;
            // Leave out the stars, which are crosses of five dots: Modern's sky has other ones.
            byte[] original = picture(stage, ORIGINAL, width, edges);
            int[] white = IntStream.range((224 - COUNTERS_END) * width, 224 * width).filter(i -> colour(original, i) == 0xFFFFFF)
                    .filter(i -> bright(original, width, i, 2, 255) > 5).toArray();
            assertTrue(white.length > 60, "row " + row + ": only " + white.length + " white dots");
            // RINGS starts 19.5 dots to the left of the middle. The first figure ends 31.5 to the right of it, the next one 8 further on.
            int before = figures[0];
            figures[0] = (IntStream.of(white).map(i -> i % width).max().orElseThrow() - width / 2 - 24) / 8;
            if (row % 61 == 55) return;
            for (String display : ConfigCatalog.meta(SonicConfiguration.S2_SPECIAL_STAGE_DISPLAY).choices()) {
                byte[] seen = picture(stage, display, width, edges);
                // Modern writes the same in letters of its own, with softer edges that may lie a dot out. Its figures also swell with every ring.
                boolean modern = display.equals("MODERN");
                int reach = modern ? 1 : 0, least = modern ? 160 : 255;
                long kept = IntStream.of(white).filter(i -> bright(seen, width, i, reach, least) > 0).count();
                assertTrue(kept > white.length * (modern ? 0.95 : 0.97), "row " + row + ", " + display + ": " + kept + " of " + white.length + " white dots");
                if (run != KNUCKLES) continue;
                int[] red = redAboveHisRings(seen, width);
                assertEquals(modern, red.length > 60, "row " + row + ", " + display + ": his name");
                // With one figure more his name takes a moment to slide along.
                if (red.length == 0 || figures[0] != before) continue;
                double name = (IntStream.of(red).map(i -> i % width).min().orElseThrow() + IntStream.of(red).map(i -> i % width).max().orElseThrow() + 1) / 2.0;
                assertEquals(width / 2 + 6 + figures[0] * 4, name, 1, "row " + row + ": the middle of his name over that of RINGS and its figures");
            }
        });
    }

    private static int[] redAboveHisRings(byte[] picture, int width) {
        return IntStream.range((224 - 24) * width, (224 - 16) * width).filter(i -> Math.abs(i % width - width / 2) < 40).filter(i -> {
            int c = colour(picture, i);
            return c >> 16 > 160 && (c >> 8 & 255) < 90 && (c & 255) < 90;
        }).toArray();
    }

    /** Every turn moves the sky on by whole pictures, so that on a straight one of its diamonds is right ahead again. */
    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void modernsSkyIsInTheMiddleOnEveryStraight() throws Exception {
        play(RECORDING, 400, 2100, (row, stage, recording) -> {
            if (row != 480 && row != 900 && row != 2100) return;
            byte[] seen = picture(stage, "MODERN", 400, false);
            double across = 0, along = 0;
            for (int i = (224 - 62) * 400; i < (224 - 30) * 400; i++) {
                int c = colour(seen, i);
                double green = Math.max(0, (c >> 8 & 255) - Math.max(c >> 16, c & 255) - 20), turn = (i % 400 + 0.5 - 200) / 35 * 2 * Math.PI;
                across += green * Math.sin(turn);
                along += green * Math.cos(turn);
            }
            assertTrue(Math.hypot(across, along) > 20_000, "row " + row + ": too few green diamonds to tell");
            assertEquals(0, Math.atan2(across, along) / (2 * Math.PI) * 35, 2, "row " + row + ": dots from the nearest diamond to the middle");
        });
    }

    /**
     * The ROM moves its rings once a picture, like the arch they hang on. In 3D both move all the time, and must do so together,
     * even if the display is chosen while the rings are on their way.
     */
    @ParameterizedTest
    @ValueSource(ints = {1640, 1690})
    @RequiresRom(SonicGame.SONIC_2)
    void aCheckpointsRingsComeWithTheirArch(int from) throws Exception {
        List<int[]> rom = new ArrayList<>(), smooth = new ArrayList<>();
        play(RECORDING, 320, 1715, (row, stage, recording) -> {
            if (row < from) return;
            byte[] original = picture(stage, ORIGINAL, 320, false), seen = picture(stage, "3D_HIGH", 320, false);
            // They flash in four colours. Only this one is nowhere else on the screen.
            if (row < 1702) return;
            rom.add(purple(original));
            smooth.add(purple(seen));
        });
        double off = 0;
        for (int i = 0; i < rom.size(); i++) {
            int[] now = smooth.get(i);
            off += (double) ((now[1] - now[0]) - (rom.get(i)[1] - rom.get(i)[0])) / rom.size();
            if (i > 0) assertTrue(now[1] - now[0] > smooth.get(i - 1)[1] - smooth.get(i - 1)[0], "the rings stand still in picture " + i);
        }
        assertEquals(0, off, 4, "dots that the arch of rings is wider than the ROM's");
    }

    /** The first and the last column with the purple of a checkpoint's rings. */
    private static int[] purple(byte[] picture) {
        int[] columns = IntStream.range(0, 320 * 224).filter(i -> {
            int c = colour(picture, i);
            return c >> 16 > 180 && (c >> 8 & 255) < 60 && (c & 255) > 180;
        }).map(i -> i % 320).toArray();
        assertTrue(columns.length > 100, "only " + columns.length + " purple dots");
        return new int[] {IntStream.of(columns).min().orElseThrow(), IntStream.of(columns).max().orElseThrow()};
    }

    /** How many dots within {@code reach} of one have at least this much of every colour. */
    private static int bright(byte[] picture, int width, int pixel, int reach, int least) {
        int found = 0;
        for (int y = Math.max(0, pixel / width - reach); y <= Math.min(223, pixel / width + reach); y++) {
            for (int x = Math.max(0, pixel % width - reach); x <= Math.min(width - 1, pixel % width + reach); x++) {
                int c = colour(picture, y * width + x);
                if (Math.min(c >> 16, Math.min(c >> 8 & 255, c & 255)) >= least) found++;
            }
        }
        return found;
    }

    /** Another thread gets a display ready the first time. Until then the one before goes on, and nothing else is ever seen. */
    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void aDisplayStaysOnTheScreenUntilTheNextIsReady() throws Exception {
        play(RECORDING, 400, COUNTERS_FROM, (row, stage, recording) -> {
            if (row < COUNTERS_FROM) return;
            long[] now = {row * 1_000_000_000L / 60};
            stage.displayClock(() -> now[0]);
            picture(stage, "MODERN", 400, false);
            for (boolean paused : new boolean[] {false, true}) {
                for (int i = 0; i < 6; i++) recording.step();
                stage.displayPaused(paused);
                byte[] held = picture(stage, "MODERN", 400, false);
                now[0] += 20_000_000;
                assertEquals(paused, Arrays.equals(held, picture(stage, "MODERN", 400, false)), paused ? "it moves during a pause" : "it stands still between two updates");
            }
            stage.displayClock(null);
            byte[] modern = picture(stage, "MODERN", 400, false), next;
            int waited = 0;
            for (long began = System.nanoTime(); Arrays.equals(modern, next = picture(stage, "3D_HIGH", 400, false)); waited++) {
                assertTrue(System.nanoTime() - began < 60_000_000_000L, "3D never appears");
            }
            assertTrue(waited > 1, "nobody saw Modern while 3D was being opened");
            assertTrue(Arrays.equals(next, picture(stage, "3D_HIGH", 400, false)), "something else came before 3D");
            assertFalse(Arrays.equals(next, picture(stage, "3D_LOW", 400, false)), "the next change waits as well");
            assertTrue(Arrays.equals(modern, picture(stage, "MODERN", 400, false)), "Modern comes back different");
        });
    }

    /**
     * Making the sides of the wide original takes a phone a quarter of a second, so that must not come in the middle of a
     * stage. Only the last picture behind the white screen has a track, and the original and Modern take turns there.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    @RequiresRom(SonicGame.SONIC_2)
    void theWideOriginalIsReadyWhenTheWhiteScreenGoes(int skipped) throws Exception {
        int[] hidden = {0}, seen = {0};
        play(RECORDING, 400, COUNTERS_FROM, (row, stage, recording) -> {
            if (stage.isEntryFadeToWhiteActive() || seen[0] == 30) return;
            if (!stage.isEntryPresentationReady()) {
                if (hidden[0]++ >= skipped) draw(stage, "MODERN", 400);
                return;
            }
            var driver = GL.driver();
            var calls = mock(GlDriver.class, delegatesTo(driver));
            GL.install(calls);
            try {
                draw(stage, ORIGINAL, 400);
            } finally {
                GL.install(driver);
            }
            verify(calls, never().description("a shader made for picture " + seen[0])).glCreateProgram();
            seen[0]++;
        });
        assertEquals(30, seen[0], "pictures");
    }

    /** The checksum of the whole stage after every row, with the displays taking turns on the screen. */
    private static List<Long> states(List<String> displays, int width) throws Exception {
        List<Long> states = new ArrayList<>();
        play(RECORDING, width, Integer.MAX_VALUE, (row, stage, recording) -> {
            draw(stage, displays.get(row / 60 % displays.size()), width);
            states.add(recording.state());
        });
        return states;
    }

    private interface Row {
        void played(int row, Sonic2SpecialStageProvider stage, SpecialStageRecording recording) throws Exception;
    }

    /** Plays a recorded stage, or its first {@code rows}. */
    private static void play(Path run, int width, int rows, Row row) throws Exception {
        var config = GameServices.configuration();
        try (HeadlessGameBoot boot = new HeadlessGameBoot(width, 224, width, 224)) {
            config.clearSessionOverrides();
            if (run == KNUCKLES) {
                config.setSessionOverride(SonicConfiguration.SONIC_2_ROM, LOCK_ON);
                GameServices.rom().reloadCatalogue();
            }
            List<String> team = SpecialStageRecording.team(run);
            config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, team.get(0));
            config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, team.get(1));
            config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
            config.setSessionOverride(SonicConfiguration.DISPLAY_HUD_ANCHOR, "DEFAULT");
            boot.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0);
            var stage = (Sonic2SpecialStageProvider) GameServices.module().getSpecialStageProvider();
            assertEquals(run == KNUCKLES, stage instanceof Kis2SpecialStageProvider);
            var recording = new SpecialStageRecording(run, stage);
            for (int number = 0; number <= Math.min(rows, recording.finishRow()); number++) {
                long now = number * 1_000_000_000L / 60;
                stage.displayClock(() -> now);
                recording.step();
                row.played(number, stage, recording);
            }
        } finally {
            config.clearSessionOverrides();
            if (run == KNUCKLES) GameServices.rom().reloadCatalogue();
        }
    }

    private static void draw(Sonic2SpecialStageProvider stage, String display, int width) {
        GameServices.configuration().setSessionOverride(SonicConfiguration.S2_SPECIAL_STAGE_DISPLAY, display);
        GameServices.graphics().setProjectionWidth(width);
        GameServices.graphics().setProjectionMatrixBuffer(OrthoMatrix.ortho2D(0, width, 0, 224));
        GameServices.graphics().setViewport(0, 0, width, 224);
        glViewport(0, 0, width, 224);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        GameServices.camera().setX((short) 0);
        GameServices.camera().setY((short) 0);
        stage.setSpecialStageViewport(SpecialStageViewport.fromLogicalWidth(width));
        stage.draw();
        GameServices.graphics().flush();
    }

    private static byte[] picture(Sonic2SpecialStageProvider stage, String display, int width, boolean countersAtTheEdges) {
        GameServices.configuration().setSessionOverride(SonicConfiguration.DISPLAY_HUD_ANCHOR,
                countersAtTheEdges ? "LEFT_EDGE" : "DEFAULT");
        draw(stage, display, width);
        try (var grabber = new GlReadPixelsGrabber(width, 224)) {
            return grabber.grab().clone();
        }
    }

    private static int colour(byte[] picture, int pixel) {
        return (picture[pixel * 4] & 255) << 16 | (picture[pixel * 4 + 1] & 255) << 8 | picture[pixel * 4 + 2] & 255;
    }
}

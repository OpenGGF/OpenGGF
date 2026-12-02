package com.openggf.tools;

import com.openggf.game.save.SavePaths;
import com.openggf.tests.ExampleMutatorsPackage;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestSessionOutputPaths;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * {@code --pictures-per-frame} with and without {@code --interpolation}: the same run filmed at four
 * pictures per logic frame repeats its exact picture when interpolation is off and draws four
 * different production-blended pictures when it is on, with identical gameplay either way.
 */
@RequiresRom(SonicGame.SONIC_3K)
class TestGameplayCaptureInterpolation {
    private static final int PICTURES = 4;
    private static final int FIRST = 110;
    private static final int FRAMES = 120;
    @TempDir Path lab;

    @Test
    void interpolatedPicturesBlendThroughTheProductionPathAndLeaveGameplayExact() throws Exception {
        Path rom = RomTestUtils.ensureSonic3kRomAvailable().toPath();
        Path root = TestSessionOutputPaths.diagnostics("gameplay-capture-interpolation");
        Files.createDirectories(root);
        Path input = root.resolve("input.txt");
        InputLogAuthorTool.author(FRAMES + " R", input, "s3k");

        GameplayCaptureTool.Report exact;
        try {
            exact = capture(rom, input, root.resolve("exact"), false);
        } catch (IllegalStateException | UnsatisfiedLinkError glUnavailable) {
            assumeTrue(false, "offscreen GL unavailable: " + glUnavailable.getMessage());
            return;
        }
        GameplayCaptureTool.Report blended = capture(rom, input, root.resolve("blended"), true);

        int captured = FRAMES - FIRST;
        assertEquals(captured * PICTURES, exact.pngCount());
        assertEquals(captured * PICTURES, blended.pngCount());
        List<String> state = Files.readAllLines(exact.stateCsv(), StandardCharsets.UTF_8);
        assertEquals(state, Files.readAllLines(blended.stateCsv(), StandardCharsets.UTF_8),
                "interpolation is render-only: both captures step the same gameplay");

        List<String> exactPictures = Files.readAllLines(exact.outDir().resolve("pictures.csv"), StandardCharsets.UTF_8);
        List<String> blendedPictures = Files.readAllLines(blended.outDir().resolve("pictures.csv"), StandardCharsets.UTF_8);
        assertEquals("picture,frame,phase,alpha,outcome,file", exactPictures.get(0));
        assertEquals(captured * PICTURES + 1, exactPictures.size());
        assertEquals(exactPictures.size(), blendedPictures.size());

        int cameraColumn = List.of(state.get(0).split(",")).indexOf("cam_x");
        int checked = 0;
        for (int frame = FIRST; frame < FRAMES; frame++) {
            byte[][] repeated = pictures(exact.outDir(), frame);
            for (int phase = 0; phase < PICTURES; phase++) {
                String[] row = exactPictures.get(1 + (frame - FIRST) * PICTURES + phase).split(",", -1);
                assertEquals(List.of(Integer.toString(frame), Integer.toString(phase), "", "EXACT"),
                        List.of(row).subList(1, 5));
                assertArrayEquals(repeated[0], repeated[phase], "exact picture repeats at frame " + frame);
            }
            int cameraStep = Integer.parseInt(state.get(frame + 1).split(",")[cameraColumn])
                    - Integer.parseInt(state.get(frame).split(",")[cameraColumn]);
            if (cameraStep < PICTURES) continue;
            // The camera moved at least one pixel per picture, so every phase is a different picture.
            byte[][] phased = pictures(blended.outDir(), frame);
            Set<Integer> distinct = new HashSet<>();
            for (int phase = 0; phase < PICTURES; phase++) {
                String[] row = blendedPictures.get(1 + (frame - FIRST) * PICTURES + phase).split(",", -1);
                assertEquals(Double.toString((double) phase / PICTURES), row[3]);
                assertEquals("BLENDED", row[4], "production outcome at frame " + frame + " phase " + phase);
                distinct.add(Arrays.hashCode(phased[phase]));
                assertFalse(Arrays.equals(repeated[0], phased[phase]),
                        "a blended picture trails the exact one at frame " + frame + " phase " + phase);
            }
            assertEquals(PICTURES, distinct.size(), "four different pictures at frame " + frame);
            checked++;
        }
        assertTrue(checked > 0, "the run must reach a camera step of " + PICTURES + " pixels or more");
    }

    @ParameterizedTest
    @ValueSource(ints = {25, 50, 125, 150, 175})
    void interactiveSpeedUsesTheSameNativePairsAsPhasedCapture(int speed) throws Exception {
        Path rom = RomTestUtils.ensureSonic3kRomAvailable().toPath();
        Path root = TestSessionOutputPaths.diagnostics("game-speed-smoothing-" + speed);
        Path jar = ExampleMutatorsPackage.build(lab);
        Files.createDirectories(root);
        Path nativeInput = root.resolve("native.txt");
        Path pacedInput = root.resolve("paced.txt");
        int firstService = ((FIRST + 1) * 100 + speed - 1) / speed - 1;
        int services = ((FRAMES + 1) * 100 - 1) / speed;
        boolean checkAudio = speed == 25;
        int captureFrom = checkAudio ? 0 : firstService;
        InputLogAuthorTool.author(FRAMES + " R", nativeInput, "s3k");
        InputLogAuthorTool.author(services + " R", pacedInput, "s3k");

        String[] base = {"--game", "s3k", "--rom", rom.toString(), "--zone", "aiz", "--act", "1",
                "--sidekick", "none", "--mod", jar.toString(), "--no-video"};
        var oracle = run(base, "--input", nativeInput.toString(), "--capture-from", Integer.toString(FIRST),
                "--pictures-per-frame", "4", "--interpolation", "--out-dir", root.resolve("oracle").toString());
        String[] paced = joined(base, "--input", pacedInput.toString(), "--capture-from", Integer.toString(captureFrom),
                "--interactive-pacing", "--mutator", "game-speed:percent=" + speed + ",audio=true");
        if (checkAudio) paced = joined(paced, "--audio");
        var blended = run(paced, "--interpolation", "--out-dir", root.resolve("blended").toString());

        var nativeRows = Files.readAllLines(oracle.stateCsv());
        var pacedRows = Files.readAllLines(blended.stateCsv());
        var manifest = Files.readAllLines(blended.outDir().resolve("pictures.csv"));
        assertEquals(services + 1, pacedRows.size());
        assertEquals(services - captureFrom + 1, manifest.size());
        for (int service = firstService; service < services; service++) {
            int budget = (service + 1) * speed;
            int nativeFrame = budget / 100 - 1;
            int phase = budget % 100 / 25;
            assertEquals(withoutFrame(nativeRows.get(nativeFrame + 1)), withoutFrame(pacedRows.get(service + 1)));
            String[] row = manifest.get(1 + service - captureFrom).split(",", -1);
            assertEquals(Double.toString(phase / 4.0), row[3]);
            assertEquals("BLENDED", row[4], "renderer at speed " + speed + ", service " + service);
            assertArrayEquals(frame(oracle.outDir(), "%05d-%02d.png", nativeFrame, phase),
                    Files.readAllBytes(blended.outDir().resolve(row[5])),
                    "same native pair and alpha at speed " + speed + ", service " + service);
        }

        if (checkAudio) {
            var exact = run(paced, "--out-dir", root.resolve("exact").toString());
            var nativeExact = run(base, "--input", nativeInput.toString(), "--capture-from", Integer.toString(FIRST),
                    "--out-dir", root.resolve("native-exact").toString());
            assertEquals(-1, Files.mismatch(exact.stateCsv(), blended.stateCsv()), "native state");
            Path audio = blended.outDir().resolve("audio.wav");
            assertEquals(44 + services * 800 * 4L, Files.size(audio), "one stereo PCM packet per 60 Hz presentation");
            assertEquals(-1, Files.mismatch(exact.outDir().resolve("audio.wav"), audio), "offline PCM and duration");
            Set<Integer> distinct = new HashSet<>();
            for (int phase = 0; phase < 4; phase++) {
                int service = firstService + phase;
                byte[] latest = frame(nativeExact.outDir(), "%05d.png", FIRST);
                assertArrayEquals(latest, frame(exact.outDir(), "%05d.png", service),
                        "opt-out repeats the exact native picture");
                distinct.add(Arrays.hashCode(frame(blended.outDir(), "%05d.png", service)));
            }
            assertEquals(4, distinct.size(), "the presented pixels advance on every quarter-speed picture");
        }
    }

    private static String withoutFrame(String row) {
        return row.substring(row.indexOf(',') + 1);
    }

    private static byte[] frame(Path outDir, String pattern, Object... indices) throws Exception {
        return Files.readAllBytes(outDir.resolve("frames").resolve(String.format(Locale.ROOT, pattern, indices)));
    }

    private GameplayCaptureTool.Report run(String[] base, String... flags) throws Exception {
        String previous = System.getProperty(SavePaths.ROOT_PROPERTY);
        System.setProperty(SavePaths.ROOT_PROPERTY, lab.resolve("saves").toString());
        try {
            return GameplayCaptureTool.run(GameplayCaptureTool.Arguments.parse(joined(base, flags)));
        } finally {
            if (previous == null) System.clearProperty(SavePaths.ROOT_PROPERTY);
            else System.setProperty(SavePaths.ROOT_PROPERTY, previous);
        }
    }

    private static String[] joined(String[] base, String... flags) {
        return java.util.stream.Stream.concat(Arrays.stream(base), Arrays.stream(flags)).toArray(String[]::new);
    }

    @Test
    void aSessionWithoutTheOptInRefusesPhasedPicturesAndStaysExact() throws Exception {
        Path rom = RomTestUtils.ensureSonic3kRomAvailable().toPath();
        GameplayCaptureSession.Settings settings = new GameplayCaptureSession.Settings(
                320, "sonic", "", "off", null, null, null);
        try (GameplayCaptureSession session = new GameplayCaptureSession(settings)) {
            try {
                session.boot(rom, 0, 0, settings);
            } catch (IllegalStateException | UnsatisfiedLinkError glUnavailable) {
                assumeTrue(false, "offscreen GL unavailable: " + glUnavailable.getMessage());
                return;
            }
            for (int i = 0; i < 3; i++) session.step(null);
            assertThrows(IllegalStateException.class,
                    () -> session.render(com.openggf.level.PictureSelection.between(0.5)));
            var first = session.render();
            var second = session.render();
            assertArrayEquals(first.pixels(), second.pixels(), "the default picture is exact and repeatable");
        }
    }

    private static GameplayCaptureTool.Report capture(Path rom, Path input, Path outDir, boolean interpolation)
            throws Exception {
        List<String> flags = new java.util.ArrayList<>(List.of(
                "--game", "s3k", "--rom", rom.toString(), "--zone", "aiz", "--act", "1", "--sidekick", "none",
                "--input", input.toString(), "--capture-from", Integer.toString(FIRST),
                "--pictures-per-frame", Integer.toString(PICTURES), "--no-video", "--out-dir", outDir.toString()));
        if (interpolation) flags.add("--interpolation");
        return GameplayCaptureTool.run(GameplayCaptureTool.Arguments.parse(flags.toArray(String[]::new)));
    }

    private static byte[][] pictures(Path outDir, int frame) throws Exception {
        byte[][] files = new byte[PICTURES][];
        for (int phase = 0; phase < PICTURES; phase++) {
            files[phase] = Files.readAllBytes(outDir.resolve("frames")
                    .resolve(String.format(java.util.Locale.ROOT, "%05d-%02d.png", frame, phase)));
        }
        return files;
    }
}

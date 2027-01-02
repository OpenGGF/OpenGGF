package com.openggf;

import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.Chunk;
import com.openggf.level.PaletteDisplayColor;
import com.openggf.level.PreparedLevelWorkerTestSync;
import com.openggf.level.RunwayBackgroundProbe;
import com.openggf.mods.run.RunArea;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunSpec;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestSessionOutputPaths;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.openggf.TestHostedCartridgeHandoff.*;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Compare the player's actual extended wait against a separately booted native
 * Green Hill background, with no runway edits, rebase, preview or destination.
 * Origin: Boss Rush widescreen review, 13 December 2026.
 */
@RequiresRom(SonicGame.SONIC_1)
class TestRunwayBackgroundContinuity {
    private static final int TICKS = 15 * 60;
    // Deform_GHZ (_inc/DeformLayers (REV01).asm:127-144) assigns 40 lines to
    // the hills and waterfalls after the clouds and mountains, shifted by BG Y.
    private static final int HILLS = 112;
    private static final int HEIGHT = 40;

    private record Sample(int x, int y, int frame, int top, int[] pixels) { }

    private record GreenHill(File rom, File next, GameplayCaptureSession.Settings settings, RunSpec spec, Path output) {
        RunHandle release(GameplayCaptureSession session) throws Exception {
            var handle = openSource(session, settings, rom, spec, GameId.S2, next, new ArrayList<>());
            defeatSource(session, output, 0x2960);
            return handle;
        }
    }

    private static GreenHill greenHill(int width) throws Exception {
        var rom = RomTestUtils.ensureSonic1RomAvailable();
        var next = RomTestUtils.ensureSonic2RomAvailable();
        assumeTrue(PresentationOffscreenTestContext.requested() && rom != null && next != null);
        int logicalWidth = width == 426 ? 400 : width;
        var settings = new GameplayCaptureSession.Settings(logicalWidth, "sonic", "", "off", null, null, null);
        var spec = new RunSpec(GameId.S1.code(), GHZ.zone(), GHZ.act(), "sonic",
                GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros(),
                RunArea.entryAt(GHZ.centreX(), GHZ.centreY()));
        var output = TestSessionOutputPaths.diagnostics("boss-rush-wait-" + width);
        Files.createDirectories(output);
        return new GreenHill(rom, next, settings, spec, output);
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 426})
    void everyWaitPictureMatchesNativeGreenHill(int width) throws Exception {
        var route = greenHill(width);
        var wait = new ArrayList<Sample>(TICKS);
        int maskedTicks = 0;
        int wraps = 0;
        try (var session = new GameplayCaptureSession(route.settings(), width)) {
            var handle = route.release(session);
            equipRunner(handle);
            var probe = new RunwayBackgroundProbe();
            probe.register(width);
            var camera = GameServices.camera();
            int previous = camera.getX();
            int period = GameServices.level().getCurrentLevel().getChunksPerBlockSide() * Chunk.CHUNK_WIDTH;
            try (var hold = PreparedLevelWorkerTestSync.holdWorker()) {
                handle.startRunway(GHZ_STRIP);
                assertTrue(handle.prepareEncounter(new RunHandle.Destination("s2", EHZ_APPROACH)));
                for (int tick = 0; tick < TICKS; tick++) {
                    step(session, INPUT_RIGHT);
                    var image = session.render();
                    assertFalse(handle.encounterReady());
                    assertNull(handle.runwayJoin());
                    // Infer wraps from the camera, independently of the runway's scroll
                    // accumulator. Held right cannot retreat. SH_MoveCameraRight
                    // (_inc/ScrollHoriz & ScrollVertical.asm:59-62) limits the step to 16.
                    int x = camera.getX() + wraps * period;
                    if (x < previous) {
                        wraps++;
                        x += period;
                    }
                    assertTrue(x >= previous && x - previous <= 16, "discontinuous X at " + tick);
                    assertEquals(wraps * period, probe.wrappedDistance());
                    previous = x;
                    int top = HILLS - probe.backgroundY();
                    if (probe.maskVisible()) maskedTicks++;
                    if (captureTick(tick)) {
                        System.out.printf("Wait %d tick=%d camera=%04X,%04X continuous=%04X rows=%d..%d%n",
                                width, tick, camera.getX(), camera.getY(), x, top, top + HEIGHT - 1);
                        save(image, route.output(), "wait", tick);
                    }
                    // Palms and flowers now overlap these scanlines. Compare
                    // the whole rear pass before foreground occlusion and
                    // independently check the native cover in the final draw,
                    // once the ground the run started on has scrolled away.
                    if (tick % 30 == 0 && com.openggf.level.LevelFrameRuntimeAccess.runwayOwnsPicture(
                            GameServices.level())) com.openggf.level.RunwayGroundCheck.verifyNativeCover(image);
                    wait.add(new Sample(x, camera.getY(), GameServices.level().getFrameCounter(), top,
                            Arrays.copyOfRange(probe.last().pixels(), top * width, (top + HEIGHT) * width)));
                }
            }
            PreparedLevelWorkerTestSync.awaitSubmittedWork();
            assertTrue(wraps >= 10, "the wait must cross repeated strip boundaries");
        }

        int widestWaterfall = 0;
        try (var session = new GameplayCaptureSession(route.settings(), width)) {
            route.release(session);
            var probe = new RunwayBackgroundProbe();
            probe.register(width);
            for (int tick = 0; tick < wait.size(); tick++) {
                var sample = wait.get(tick);
                probe.advanceNativeBackground(sample.x(), sample.y());
                session.renderFrame();
                assertEquals(sample.frame(), GameServices.level().getFrameCounter());
                assertEquals(sample.top(), HILLS - probe.backgroundY());
                var reference = probe.last();
                int start = sample.top() * width;
                int mismatch = Arrays.mismatch(reference.pixels(), start, start + HEIGHT * width,
                        sample.pixels(), 0, sample.pixels().length);
                if (mismatch >= 0) {
                    fail("Width %d tick %d camera $%04X, pixel (%d,%d) native=%08X wait=%08X".formatted(
                            width, tick, sample.x(), mismatch % width, sample.top() + mismatch / width,
                            reference.pixels()[start + mismatch], sample.pixels()[mismatch]));
                }
                // Sample the middle of the falls on scanline 128 on this route.
                int span = waterfallWidth(reference, sample.top() + 24);
                widestWaterfall = Math.max(widestWaterfall, span);
                if (captureTick(tick)) {
                    System.out.printf("Native %d tick=%d waterfall=%d output pixels%n", width, tick, span);
                    save(reference, route.output(), "native", tick);
                }
            }
        }
        System.out.printf("Compared %d frames at %d, %d wraps, %d masked, widest waterfall %d px%n",
                TICKS, width, wraps, maskedTicks, widestWaterfall);
        assertEquals(0, maskedTicks, "the departing fight must not hide the playable runway");
        assertTrue(widestWaterfall >= Chunk.CHUNK_WIDTH, "matched a native four-colour waterfall");
    }

    private record Crossing(int departure, List<int[]> pictures) { }

    @ParameterizedTest
    @ValueSource(ints = {320, 426})
    void changingWhenTheWorkerFinishesCannotChangeTheSameDeparture(int width) throws Exception {
        var route = greenHill(width);
        var early = crossing(route, width, false);
        var late = crossing(route, width, true);
        assertEquals(early.departure(), late.departure(), "publish on the same running stride");
        assertEquals(early.pictures().size(), late.pictures().size(), "last outgoing column");
        for (int i = 0; i < early.pictures().size(); i++) {
            assertArrayEquals(early.pictures().get(i), late.pictures().get(i),
                    "width " + width + " on picture " + (i - 1) + " relative to publication");
        }
    }

    /** Release the real build on successive steps. Keep moving until the third
     * wrap in both runs so even the outgoing sky must have the same phase. */
    private static Crossing crossing(GreenHill route, int width, boolean later) throws Exception {
        var target = new RunHandle.Destination("s2", EHZ_APPROACH);
        try (var session = new GameplayCaptureSession(route.settings(), width)) {
            var handle = route.release(session);
            equipRunner(handle);
            var probe = new RunwayBackgroundProbe();
            int period = GameServices.level().getCurrentLevel().getChunksPerBlockSide() * Chunk.CHUNK_WIDTH;
            int tick = 0;
            try (var hold = PreparedLevelWorkerTestSync.holdWorker()) {
                handle.startRunway(GHZ_STRIP);
                assertTrue(handle.prepareEncounter(target));
                while (probe.wrappedDistance() == 0 && tick < TICKS) {
                    step(session, INPUT_RIGHT);
                    session.renderFrame();
                    tick++;
                }
                assertEquals(period, probe.wrappedDistance());
                if (later) {
                    step(session, INPUT_RIGHT);
                    session.renderFrame();
                    tick++;
                }
            }
            PreparedLevelWorkerTestSync.awaitSubmittedWork();
            while ((probe.wrappedDistance() < 3 * period || !handle.encounterReady()) && tick < TICKS) {
                step(session, INPUT_RIGHT);
                session.renderFrame();
                tick++;
            }
            assertEquals(3 * period, probe.wrappedDistance());
            var pictures = new ArrayList<int[]>();
            pictures.add(ScreenshotCapture.captureFramebuffer(width, 224).pixels());
            assertTrue(handle.advanceEncounter(target));
            for (int i = 0; i < 2 * 60; i++) {
                step(session, INPUT_RIGHT);
                pictures.add(session.render().pixels());
                var join = handle.runwayJoin();
                assertNotNull(join);
                if (join.x() <= 0) {
                    System.out.printf("Same departure %d later=%s tick=%d pictures=%d%n",
                            width, later, tick, pictures.size());
                    return new Crossing(tick, pictures);
                }
            }
            return fail("The last outgoing column never left the screen");
        }
    }

    // PalCycle_GHZ (_inc/PaletteCycle.asm:47-67) rotates line 3, entries
    // 8..B. Require the reference to contain the textured water in question.
    private static int waterfallWidth(RgbaImage image, int y) {
        var palette = GameServices.level().getCurrentLevel().getPalette(2);
        int[] water = new int[4];
        for (int i = 0; i < water.length; i++) {
            water[i] = PaletteDisplayColor.packed(palette.getColor(8 + i), GameServices.graphics());
        }
        int span = 0, longest = 0, seen = 0;
        for (int x = 0; x < image.width(); x++) {
            int rgb = image.argb(x, y) & 0xffffff;
            int index = 0;
            while (index < water.length && water[index] != rgb) index++;
            if (index == water.length) {
                span = seen = 0;
            } else {
                span++;
                seen |= 1 << index;
                if (seen == (1 << water.length) - 1) longest = Math.max(longest, span);
            }
        }
        return longest;
    }

    private static boolean captureTick(int tick) {
        return Boolean.getBoolean("openggf.test.trackFrames")
                && (tick == 0 || tick == 1 || tick == 11 || tick == 21 || tick == 22 || tick == 23
                || tick <= 212 && tick % 53 == 0 || tick == TICKS - 1);
    }

    private static void save(RgbaImage image, Path directory, String kind, int tick) throws Exception {
        ScreenshotCapture.savePNG(image, directory.resolve("%s-%03d.png".formatted(kind, tick)));
    }
}

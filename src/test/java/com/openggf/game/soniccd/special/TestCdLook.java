package com.openggf.game.soniccd.special;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.soniccd.CdReleaseVariant;
import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.tools.PresentationOffscreenTestContext;
import com.openggf.tools.StageLookCheck;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.openggf.game.soniccd.special.CdLookFrame.*;
import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;

/** Exercises the actual look and its clock without disc art, a disc image or a window. */
class TestCdLook {
    private final CdLookMotion stills = new CdLookMotion();

    @Test
    void evenMotionWithBurstsOfUpdatesAndLatePictures() {
        double[] drawLate = {0, .0031, .0004, .0018, .0034};
        double[] updateLate = {0, 0, .008, 0, .004, 0, 0, 0, .020, 0, .004, 0, 0};
        for (int hz : new int[]{60, 120, 144}) {
            var motion = new CdLookMotion();
            int row = 0;
            double step = 20.0 / hz;
            CdLookFrame last = null;
            for (int n = 0; n < 10 * hz; n++) {
                double now = n / (double) hz + drawLate[n % drawLate.length];
                while (row / 60.0 + updateLate[row % updateLate.length] <= now) {
                    wait(motion, row++, now);
                }
                var f = motion.show(now, List.of());
                if (n > 2 * hz) {
                    String label = hz + " Hz, picture " + n;
                    assertEquals(step, f.eye.x() - last.eye.x(), step * .05, label);
                    assertEquals(6 * step, Math.IEEEremainder(f.eye.yaw() - last.eye.yaw(), 512), step * .3, label);
                    assertEquals(8 * step, Math.IEEEremainder(f.scroll[0] - last.scroll[0], 512), step * .41, label);
                    assertEquals(-6 * step, Math.IEEEremainder(f.scroll[1] - last.scroll[1], 96), step * .3, label);
                    assertEquals(n * step, f.eye.x(), .2, label);
                }
                last = f;
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"USA,,60,60", "USA,,60,144", "JAPAN,,60,60", "JAPAN,,60,144",
            "EUROPE,,50,50", "EUROPE,,50,60", "EUROPE,,50,120", "EUROPE,,50,144",
            "EUROPE,NTSC,60,120", "USA,PAL,50,60"})
    void followsTheSpriteCopyOnEveryBeatAndHoldsOnPause(CdReleaseVariant disc, String override,
                                                         int video, int hz, @TempDir Path directory) {
        var config = SonicConfigurationService.createStandalone(directory);
        if (override != null) config.setSessionOverride(SonicConfiguration.REGION, override);
        var motion = new CdLookMotion();
        motion.start(CdLookHost.videoRate(disc, config));
        int row = 0;
        for (int n = 0; n < hz * 2; n++) {
            while (row * hz <= n * video) {
                wait(motion, row, row / (double) video);
                row++;
            }
            var f = motion.show(n / (double) hz, List.of());
            assertEquals(n * video / (3.0 * hz), f.eye.x(), 1e-5);
            assertEquals(n * video / (3 * hz), f.tick.update());
            assertEquals(n / (double) hz, f.time, 1e-5);
        }
        motion.paused(true);
        assertEquals(motion.show(2, List.of()).eye, motion.show(8, List.of()).eye);
        wait(motion, row, 9);
        assertEquals(row / 3.0, motion.show(9, List.of()).eye.x());
        wait(motion, 3, 10);
        var rewound = motion.show(10, List.of());
        assertEquals(1, rewound.eye.x());
        assertEquals(3.0 / video, rewound.time, 1e-9);
    }

    // The first row in this test is a CopySprites wait.
    private static void wait(CdLookMotion motion, int row, double time) {
        motion.accept(row, pose(row / 3), pose(row / 3 + 1), row % 3, time);
    }

    private static Tick pose(int n) {
        return new Tick(n, new Eye(n, 0, 352, n * 6 % 512, 352), 1, 0, 100, 6,
                null, List.of(), List.of(), new float[]{n * 8 % 512, -128 - n % 16 * 6});
    }

    @Test
    void fliesOutPastTheEdgeBeforeGoingBehindTheEye() {
        Tick a = passing(11, 54, -105, 174), b = passing(12, 84, 244, 103);
        Actor first = stills.between(a, b, 0, List.of()).actors.getFirst();
        assertEquals(-105, first.x(), 1e-6);
        assertEquals(174, first.y(), 1e-6);
        var next = stills.between(a, b, .15, List.of()).actors.getFirst();
        assertTrue(next.x() < -200 && next.y() > first.y());
        assertEquals(49.8, next.scaleX() * first.size().width(), 1e-6);
        assertEquals(41.05, next.scaleY() * first.size().height(), 1e-6);
        for (double t : new double[]{.34, .5, .8, 1}) {
            assertTrue(stills.between(a, b, t, List.of()).actors.isEmpty());
        }
    }

    private static Tick passing(int tick, int y, int xOnScreen, int yOnScreen) {
        var actor = new Actor(Kind.UFO, 0, 0, 0, null, xOnScreen, yOnScreen,
                tick == 11 ? new Size(48, 40) : new Size(60, 47));
        var ufo = new Flight(0, false, 1, 1, 0, tick, 18, y);
        return new Tick(tick, new Eye(0, 0, 352, 0, 352), 1, 0, 100, 1, null,
                List.of(ufo), List.of(actor), new float[256]);
    }

    @Test
    void filtersAcrossStampsAndKeepsTheCountersSharp() throws Exception {
        // M has to scale its 448 lines up by a non-integer factor.
        int scale = 3, width = 400 * scale, height = 224 * scale;
        var sky = new LookImage(0, 512, 352, 0, 0, new byte[512 * 352]);
        var badge = new LookImage(1, 8, 8, 0, 0, new byte[64]);
        Arrays.fill(badge.pixels, (byte) 33);
        var art = new byte[CdStampFloor.stampSpaceBytes()];
        Arrays.fill(art, 512, 1024, (byte) 0x12);
        var map = striped(art);
        try (var ignored = PresentationOffscreenTestContext.openConfigured(width, height,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE);
             var check = new StageLookCheck<>("CD", () -> new CdPlainLook(map, false), sky, false)) {
            for (int lines : new int[]{224, 448, 0, -1}) {
                var target = new LookTarget(0, 0, 0, width, height, 400, Math.max(lines, 0), 1, lines < 0 ? 224 : height);
                for (int step = 0; step < 3; step++) {
                    var view = new Eye(2048.5 + step * .3, 2048.5, 352, step * 3, 352);
                    var tick = new Tick(step, view, 1, 0, 100, 6, map.at(0, step), List.of(), List.of(), new float[256]);
                    var f = stills.between(tick, tick, 0,
                            List.of(new Actor(Kind.HUD, 0, 0, 0, badge, -70, 10, Size.UNIT)));
                    f.palette[17 * 3] = 1;
                    f.palette[18 * 3 + (step == 2 ? 1 : 2)] = 1;
                    f.palette[33 * 3 + 1] = 1;
                    byte[] pixels = check.draw(lines + " lines, " + step, f, target, true);
                    // A one-dot stripe must average to half brightness on the far floor.
                    int second = step == 2 ? 1 : 2;
                    for (int x = 150 * scale; x <= 250 * scale; x += 5) {
                        int at = 4 * ((height - 1 - scale * 139) * width + x);
                        assertEquals(128, pixels[at] & 255, 2, "sparkle at " + x);
                        assertEquals(128, pixels[at + second] & 255, 2);
                    }
                    // Close stripes keep both palette colours in L and M. H still
                    // averages dot edges, even when its scene drops to 224 lines.
                    boolean red = false, other = false, gap = false, mixed = false;
                    for (int y = scale * (lines == 448 ? 176 : 196); y < height; y++) {
                        for (int x = 100 * scale; x < 300 * scale; x++) {
                            int at = 4 * ((height - 1 - y) * width + x);
                            int a = pixels[at] & 255, b = pixels[at + second] & 255;
                            if (a == 255 && b == 0) red = true;
                            else if (a == 0 && b == 255) other = true;
                            else if (a == 0 && b == 0) gap = true;
                            else mixed = true;
                        }
                    }
                    assertTrue(red && other, "missing stripe at " + lines);
                    assertEquals(step == 1, gap, "transparent fan stamp at " + lines);
                    assertEquals(lines <= 0, mixed, "near stripe filtering at " + lines);
                    for (int x = 0; x < 12 * scale; x++) {
                        int at = 4 * ((height - 1 - 11 * scale) * width + x);
                        assertEquals(x >= 2 * scale && x < 10 * scale ? 255 : 0, pixels[at + 1] & 255, "counter at " + x);
                    }
                }
            }
        }
    }

    @Test
    void nothingShinesThroughBetweenTheTilesOfACounter() throws Exception {
        var map = striped(new byte[CdStampFloor.stampSpaceBytes()]);
        var sky = new LookImage(0, 512, 352, 0, 0, new byte[512 * 352]);
        var tile = new LookImage(1, 8, 8, 0, 0, new byte[64]);
        Arrays.fill(tile.pixels, (byte) 33);
        try (var ignored = PresentationOffscreenTestContext.openConfigured(800, 448,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE);
             var check = new StageLookCheck<>("CD", () -> new CdPlainLook(map, false), sky, false)) {
            // A window seldom has a whole number of pixels for each of the 224 lines.
            for (int height : new int[]{300, 333, 437}) {
                int width = 800;
                var target = new LookTarget(0, 0, 0, width, height, 224f * width / height, 224, 1);
                var tick = new Tick(0, new Eye(2048, 2048, 352, 0, 352), 0, 0, 0, 0, map.at(0, 0), List.of(), List.of(), new float[256]);
                List<Actor> tiles = new ArrayList<>();
                for (int i = 0; i < 12; i++) tiles.add(new Actor(Kind.HUD, i, 0, 0, tile, 40 + i % 6 * 8, 8 + i / 6 * 8, Size.UNIT));
                var frame = stills.between(tick, tick, 0, tiles);
                frame.palette[33 * 3 + 1] = 1;
                byte[] pixels = check.draw("tiles in " + height + " lines", frame, target, true);
                int whole = 0, part = 0;
                for (int i = 1; i < width * height * 4; i += 4) {
                    if (pixels[i] == -1) whole++;
                    else if (pixels[i] != 0) part++;
                }
                float dot = height / 224f;
                assertEquals(48 * 16 * dot * dot, whole, 64 * dot, "the counter at " + height);
                assertEquals(0, part, "pixels that show what is behind the counter at " + height);
            }
        }
    }

    @Test
    void distantStripesStayDistinctAcrossTheRoadAndBlendAlongIt() throws Exception {
        // Two columns of 8x8 cells in the middle of each stamp form a 16-dot red rail.
        var art = new byte[CdStampFloor.stampSpaceBytes()];
        Arrays.fill(art, 512, 1024, (byte) 0x22);
        Arrays.fill(art, 512 + 128, 512 + 384, (byte) 0x11);
        var map = striped(art);
        var sky = new LookImage(0, 512, 352, 0, 0, new byte[512 * 352]);
        try (var ignored = PresentationOffscreenTestContext.openConfigured(800, 448,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE);
             var check = new StageLookCheck<>("CD", () -> new CdPlainLook(map, false), sky, false)) {
            for (int scale = 1; scale <= 2; scale++) {
                int width = 400 * scale, height = 224 * scale;
                var target = new LookTarget(0, 0, 0, width, height, 400, height, 1);
                // At these rows the middle pixel spans about 33 dots ahead and just 2–4 across.
                int row = scale == 1 ? 141 : 275;
                for (int yaw : new int[]{0, 128}) {
                    var view = new Eye(2064, 2048, 352, yaw, 352);
                    var tick = new Tick(0, view, 0, 0, 0, 0, map.at(0, 0), List.of(), List.of(), new float[256]);
                    var frame = stills.between(tick, tick, 0, List.of());
                    frame.palette[17 * 3] = 1;
                    frame.palette[18 * 3 + 2] = 1;
                    byte[] pixels = check.draw(height + " lines at " + yaw, frame, target, true);
                    int at = 4 * ((height - 1 - row) * width + width / 2);
                    int red = pixels[at] & 255;
                    if (yaw == 0) assertEquals(255, red, 20, "looking down the rail at " + height);
                    else assertEquals(128, red, 12, "looking across the rails at " + height);
                }
            }
        }
    }

    @Test
    void secretCourseDoesNotPutRailsInTheEmptyBorder() {
        byte[] types = new byte[512];
        types[2] = types[511] = 1;
        short[] cells = new short[128 * 128];
        cells[0] = (short) 0xffff;
        cells[1] = 2 << 2;
        var map = new CdLookMap(new byte[CdStampFloor.stampSpaceBytes()], types, cells, new int[0][], new int[0][]);
        var course = new CdCourse(map, 7);
        assertEquals(List.of(new CdCourse.Machine(CdCourse.Part.RAIL, 48, 16, 0)), course.machines);
    }

    @Test
    void aLauncherFiresOnceForEachTimeHeRollsAcrossIt() {
        byte[] types = new byte[512];
        types[2] = 7;
        short[] cells = new short[128 * 128];
        for (int i : new int[]{0, 1, 128, 129}) cells[i] = 2 << 2;
        var course = new CdCourse(new CdLookMap(new byte[CdStampFloor.stampSpaceBytes()], types, cells, new int[0][], new int[0][]), 0);
        var first = new CdMachineHit[course.machines.size()];
        assertEquals(1, first.length);
        for (var back : new CdMachineHit[]{null, new CdMachineHit(20, 40, CdCourse.Part.LAUNCHER, 30, 30, null)}) {
            var hits = back;
            for (int update = 12; update >= 10; update--) hits = new CdMachineHit(update, update + 20, CdCourse.Part.LAUNCHER, 30, 30, hits);
            CdMachines.contacts(course, hits, first);
            assertEquals(back == null ? 10 : 20, first[0].update());
        }
    }

    @Test
    void seventhPoolStaysCrimsonInTheDistantMapEvenUnderAPlatform() {
        // An empty stamp beside one shaded by the platform. The two
        // transparent inks are green, but the water behind them is red.
        byte[] art = new byte[CdStampFloor.stampSpaceBytes()];
        Arrays.fill(art, 512, 1024, (byte) 0x88);
        byte[] types = new byte[512];
        types[1] = 3;
        short[] cells = new short[128 * 128];
        cells[1] = 4;
        var map = new CdLookMap(art, types, cells, new int[0][], new int[0][]);
        short[] palette = new short[32];
        palette[0] = palette[16] = 0x040;
        palette[24] = 0x40e;
        byte[] water = new CdCourseAtlas(new CdCourse(map, 6), palette).distant;
        assertEquals(255, water[0] & 255);
        assertEquals(0, water[1]);
        assertEquals(73, water[2]);
        int shade = 8 * 4;
        int red = water[shade] & 255;
        assertTrue(red > 90 && red < 160, "Shaded red " + red);
        assertEquals(0, water[shade + 1]);
        assertEquals(red * 2 / 7, water[shade + 2], 1);
    }

    @Test
    void warningStripesFaceOneAnotherOnMirroredBanks() throws Exception {
        // Two copies of the same fitting as on the two banks in the first course.
        // The right-hand stamp is mirrored before the turn. An inverse turn
        // alone puts the chevrons on the wrong side of the plate.
        byte[] art = new byte[CdStampFloor.stampSpaceBytes()];
        Arrays.fill(art, 10 * 512, 11 * 512, (byte) 0x55);
        short[] cells = new short[128 * 128];
        cells[64 * 128 + 63] = (short) (0x6000 | 10 << 2);
        cells[64 * 128 + 64] = (short) (0xE000 | 10 << 2);
        var map = new CdLookMap(art, new byte[512], cells, new int[0][], new int[0][]);
        var eye = new Eye(2048, 2096, 352, 0, 352);
        var tick = new Tick(1, eye, 1, 0, 100, 6, map.at(0, 0), List.of(), List.of(), new float[256]);
        var frame = stills.between(tick, tick, 0, List.of());
        frame.plainPalette[18 * 3] = frame.plainPalette[18 * 3 + 1] = 1;
        try (var ignored = PresentationOffscreenTestContext.openConfigured(400, 224,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE);
             var scene = new CdScene(new CdCourse(map, 0), new short[16]);
             var output = new LookKit.Canvas(false)) {
            output.begin(400, 224);
            glClearColor(0, 0, 0, 0);
            glClear(GL_COLOR_BUFFER_BIT);
            scene.begin(frame, new LookTarget(0, 0, 0, 400, 224, 400, 0, 1));
            scene.environment(scene.track.distant);
            scene.road(scene.track.distant);
            var pixels = ByteBuffer.allocateDirect(80 * 16 * 4);
            glReadPixels(160, 29, 80, 16, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
            int left = 0, right = 0;
            for (int i = 0; i < 80 * 16; i++) {
                if ((pixels.get(4 * i) & 255) < 170 || (pixels.get(4 * i + 1) & 255) < 140
                        || (pixels.get(4 * i + 2) & 255) > 80) continue;
                int x = i % 80 - 40;
                assertTrue(x >= -13 && x < 13, "Warning stripe facing away at " + x);
                if (x < 0) left++;
                else right++;
            }
            assertTrue(left > 20 && right > 20, "Yellow pixels on each bank " + left + ", " + right);
        }
    }

    @Test
    void farPoolsContinueIntoTheSeaEvenBeyondTheCornersOfTheMap() throws Exception {
        // The left half has the disc's coloured pool stamps. On the right the
        // stamps are unwritten. At this distance only the reflection remains.
        byte[] art = new byte[CdStampFloor.stampSpaceBytes()];
        Arrays.fill(art, 512, 1024, (byte) 0xbb);
        short[] cells = new short[128 * 128];
        for (int y = 0; y < 128; y++) Arrays.fill(cells, y * 128, y * 128 + 64, (short) 4);
        var map = new CdLookMap(art, new byte[512], cells, new int[0][], new int[0][]);
        var eye = new Eye(2048, 2048, 352, 0, 352);
        var tick = new Tick(1, eye, 1, 0, 100, 6, map.at(0, 0), List.of(), List.of(), new float[256]);
        var frame = stills.between(tick, tick, 0, List.of());
        try (var ignored = PresentationOffscreenTestContext.openConfigured(800, 224,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE);
             var scene = new CdScene(new CdCourse(map, 1), new short[16]);
             var sea = new LookKit.Canvas(false);
             var output = new LookKit.Canvas(false)) {
            sea.begin(400, 112);
            glClearColor(0.25f, 0.50f, 1, 0);
            glClear(GL_COLOR_BUFFER_BIT);
            int reflection = sea.finish();
            output.begin(800, 224);
            glClearColor(0, 0, 0, 0);
            glClear(GL_COLOR_BUFFER_BIT);
            scene.begin(frame, new LookTarget(0, 0, 0, 800, 224, 800, 0, 1));
            scene.environment(reflection);
            scene.road(reflection);
            // Near the camera the second course's deep blue must show
            // through the reflection, on both sides of the stamp boundary.
            var near = ByteBuffer.allocateDirect(24 * 4);
            glReadPixels(388, 8, 24, 1, GL_RGBA, GL_UNSIGNED_BYTE, near);
            for (int i = 0; i < near.capacity(); i += 4) {
                int red = near.get(i) & 255, blue = near.get(i + 2) & 255;
                assertTrue(blue > 150 && 4 * red < blue, "Water lost its blue at " + i / 4 + ": " + red + ", " + blue);
            }
            var top = ByteBuffer.allocateDirect(800 * 12 * 4);
            glReadPixels(0, 84, 800, 12, GL_RGBA, GL_UNSIGNED_BYTE, top);
            for (int i = 0; i < top.capacity(); i += 4) {
                assertEquals(64, top.get(i) & 255, 1);
                assertEquals(128, top.get(i + 1) & 255, 1);
                assertEquals(255, top.get(i + 2) & 255, 1);
            }
        }
    }

    private static CdLookMap striped(byte[] art) {
        var map = new short[128 * 128];
        Arrays.fill(map, (short) 4);
        return new CdLookMap(art, new byte[512], map, new int[0][], new int[][]{{2 * (64 * 128 + 64), 4, 0, 0x2004}});
    }
}

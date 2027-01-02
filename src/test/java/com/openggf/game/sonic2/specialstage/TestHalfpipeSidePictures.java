package com.openggf.game.sonic2.specialstage;

import com.openggf.data.Rom;
import com.openggf.game.sonic2.specialstage.look.HalfpipePictures;
import com.openggf.game.sonic2.specialstage.look.HalfpipeTrack;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** What a wider screen adds to the ROM's 56 track pictures, measured against the pictures themselves. */
class TestHalfpipeSidePictures {
    private static final int PICTURES = Sonic2SpecialStageConstants.TRACK_FRAME_COUNT, LINES = HalfpipePictures.LINES;
    private static final int DOTS = HalfpipePictures.DOTS, ACROSS = 4;
    private static Sonic2SpecialStageDataLoader loader;

    @BeforeAll
    static void originalRom() throws Exception {
        var file = RomTestUtils.ensureSonic2RomAvailable();
        assumeTrue(file != null, "Original S2 ROM required");
        var rom = new Rom();
        assertTrue(rom.open(file.getAbsolutePath()));
        loader = new Sonic2SpecialStageDataLoader(rom);
    }

    @Test
    void thePipeIsTheOneInTheRomsPictures() throws Exception {
        try (var ignored = context()) {
            byte[] drawn = HalfpipePictures.draw(new HalfpipeTrack(Sonic2SpecialStageSidePictures.SAMPLE_LAYOUT),
                    Sonic2SpecialStageSidePictures.views(), DOTS);
            double sum = 0, least = 1;
            int worst = 0;
            for (int picture = 0; picture < PICTURES; picture++) {
                byte[] rom = rom(picture);
                int same = 0;
                for (int i = 0; i < rom.length; i++) {
                    if (paint(rom[i]) == paint(drawn[picture * rom.length + i])) same++;
                }
                double part = (double) same / rom.length;
                sum += part;
                if (part < least) {
                    least = part;
                    worst = picture;
                }
            }
            assertTrue(sum / PICTURES > 0.94, "the pipe matches only " + sum / PICTURES + " of the ROM's pictures");
            assertTrue(least > 0.88, "picture " + worst + " matches only " + least);
        }
    }

    @Test
    void bothSidesMeetTheRomsEdgesInEveryPicture() throws Exception {
        int width = 400, side = Sonic2SpecialStageSidePictures.dots(width);
        try (var ignored = context()) {
            byte[] sides = new Sonic2SpecialStageSidePictures(loader).sides(width);
            for (int picture = 0; picture < PICTURES; picture++) {
                byte[] rom = rom(picture);
                for (int right = 0; right < 2; right++) {
                    int edge = right * (DOTS - 1), inwards = 1 - right * 2, apart = 0, usual = 0;
                    for (int line = 0; line < LINES; line++) {
                        if (paint(rom[line * DOTS + edge]) != paint(side(sides, width, picture, side - 1 + right, line))) apart++;
                    }
                    for (int dot = edge; dot != edge + 8 * inwards; dot += inwards) {
                        int change = 0;
                        for (int line = 0; line < LINES; line++) {
                            if (paint(rom[line * DOTS + dot]) != paint(rom[line * DOTS + dot + inwards])) change++;
                        }
                        usual = Math.max(usual, change);
                    }
                    assertTrue(apart <= usual + 5, "picture " + picture + ", " + (right == 0 ? "left" : "right") + " side: "
                            + apart + " lines change colour at the join, and " + usual + " between dots beside it");
                }
            }
        }
    }

    @Test
    void theWallFillsTheBottomCornersOfEveryScreen() throws Exception {
        try (var ignored = context()) {
            for (int width : new int[] {320, 400, 498, 528, 800}) {
                byte[] sides = new Sonic2SpecialStageSidePictures(loader).sides(width);
                for (int picture = 0; picture < PICTURES; picture++) {
                    for (int line = LINES / 2; line < LINES; line++) {
                        for (int dot = 0; dot < Sonic2SpecialStageSidePictures.dots(width) * 2; dot++) {
                            assertNotEquals(0, side(sides, width, picture, dot, line),
                                    "a hole in picture " + picture + " at " + width + " columns, dot " + dot + ", line " + line);
                        }
                    }
                }
            }
        }
    }

    /** The ROM's picture has the ring well inside its edges, and its next one does not have it any more. */
    @Test
    void aRingOnAStraightLeavesPastTheEdgesOfTheScreen() throws Exception {
        int[] straight = Sonic2SpecialStageDataLoader.getSegmentAnimation(HalfpipeTrack.Kind.STRAIGHT.ordinal());
        try (var ignored = context()) {
            for (int width : new int[] {400, 528, 800}) {
                byte[] sides = new Sonic2SpecialStageSidePictures(loader).sides(width);
                int side = Sonic2SpecialStageSidePictures.dots(width);
                for (int k = 0; k < straight.length; k++) {
                    int striped = 0;
                    for (int dot = 0; dot < side * 2; dot++) {
                        if (paint(side(sides, width, straight[k], dot, LINES - 1)) == 2) striped++;
                    }
                    if (k % 4 == 1) assertTrue(striped > 60, "the ring is missing at " + width + " columns");
                    else assertEquals(0, striped, "a ring too many at " + width + " columns");
                }
            }
        }
    }

    /** The table's own entries show how well the rule for what comes nearer than its first one works. */
    @Test
    void objectsNearerThanTheTableKeepToItsLine() throws Exception {
        Sonic2PerspectiveData table = new Sonic2PerspectiveData();
        table.load(loader);
        double off = 0;
        int count = 0;
        for (int picture = 0; picture < PICTURES; picture++) {
            // A byte cannot hold the nearest radius of the steepest pictures.
            if (table.getEntry(picture, 1).yRadius == 0xFF) continue;
            for (int angle = 0; angle <= 0x80; angle += 0x10) {
                int[] real = table.getEntry(picture, 1).calculateScreenPosition(angle, false);
                int[] made = table.nearer(picture, 2, angle, false), mirrored = table.nearer(picture, 2, 0x80 - angle, true);
                off += Math.hypot(made[0] - real[0], made[1] - real[1]);
                count++;
                assertTrue(Math.abs(256 - made[0] - mirrored[0]) <= 1 && Math.abs(made[1] - mirrored[1]) <= 1, "a left turn mirrors a right one");
            }
        }
        assertTrue(off / count < 10, "objects land " + off / count + " pixels from their place on average");
    }

    private static PresentationOffscreenTestContext context() {
        return PresentationOffscreenTestContext.openConfigured(16, 16, PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE);
    }

    private static byte[] rom(int picture) throws IOException {
        return Sonic2SpecialStageSidePictures.romPicture(loader, picture);
    }

    /** One of the new dots, counting on from the left side to the right. */
    private static byte side(byte[] sides, int width, int picture, int dot, int line) {
        int stored = Sonic2SpecialStageSidePictures.dots(width) * 2;
        return sides[(picture / ACROSS * LINES + line) * stored * ACROSS + picture % ACROSS * stored + dot];
    }

    private static int paint(byte entry) {
        return Sonic2SpecialStageSidePictures.paint(entry);
    }
}

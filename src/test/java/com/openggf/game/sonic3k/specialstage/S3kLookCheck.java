package com.openggf.game.sonic3k.specialstage;

import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookPace;
import com.openggf.game.specialstage.look.LookSprite;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.modern.Copies;
import com.openggf.game.specialstage.look.modern.Floats;
import com.openggf.tools.PresentationOffscreenTestContext;
import com.openggf.tools.StageLookCheck;

import java.nio.ByteBuffer;
import java.util.Arrays;

import static com.openggf.game.sonic3k.specialstage.S3kSpecialStageBall.*;
import static com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageConstants.*;
import static com.openggf.platform.gl.GL.*;

/** Run the ball and its shader on either GL API without needing a ROM. */
final class S3kLookCheck {
    public static void main(String[] args) throws Exception {
        try (var ignored = PresentationOffscreenTestContext.open(800, 224)) {
            run();
            System.out.println("Passed on " + glGetString(GL_VERSION));
        }
    }

    static void run() throws Exception {
        var stars = new LookImage(0, 512, 256, 0, 0, new byte[512 * 256]);
        // Fill most of an atlas row on the first draw. A fresh look on a
        // later picture will place the striped sprite at the other end.
        var empty = new LookImage(1, 800, 8, 0, 0, new byte[800 * 8]);
        var tile = new LookImage(2, 16, 16, 8, 8, new byte[256]);
        Arrays.fill(tile.pixels, (byte) 65);
        byte[] stripes = tile.pixels.clone();
        for (int i = 0; i < stripes.length; i += 2) stripes[i] = 0;
        try (var check = new StageLookCheck<>("Blue Spheres", S3kPlainLook::new, stars, false)) {
            for (int width : new int[]{320, 400, 528, 800}) {
                for (int lines : new int[]{224, 448, 0}) {
                    var target = new LookTarget(0, 0, 0, width, 224, width, lines, 1);
                    for (int row = 0; row < 48; row++) {
                        double angle = Math.max(0, row - 16) * 8.0;
                        var view = new S3kLookMotion.View(row, 0, -Math.min(row / 16.0, 1), angle, 4 * row, 160, 170, 0, -1);
                        var frame = new S3kLookFrame(view, 56);
                        frame.palette[56 * 3] = 1;
                        frame.palette[60 * 3 + 2] = 1;
                        frame.palette[65 * 3 + 1] = 1;
                        if (row == 0) {
                            frame.shadows = empty;
                        } else {
                            frame.people.add(new LookSprite(1, LookSprite.Role.SONIC, tile, 160, 160, row, '\0', 0));
                            var dot = new LookImage(2 + row, 16, 16, 8, 8, stripes);
                            frame.cells.add(new S3kLookFrame.Cell(0, 2, row * 5 + .35f, 40,
                                    .73f + .007f * row, row > 24 ? 0 : S3kSpecialStageBall.DOWN, dot, 8, 0));
                        }
                        String what = width + " columns, " + lines + " lines, picture " + row;
                        byte[] seen = check.draw(what, frame, target, row % 7 == 0);
                        if (row == 0 && width == 320 && lines == 224) checkFloor(seen);
                        if (seen != null) checkCentres(seen, width, view);
                        if (row == 0 && width == 320 && lines == 0) checkCrest(check, frame, tile, target);
                    }
                }
            }
        }
        checkBeads();
        modern(stars, tile);
    }

    /** Check the actual bead vertices, straight, halfway round a corner, and flying up after the last blue. */
    private static void checkBeads() throws Exception {
        var target = new LookTarget(0, 0, 0, 800, 224, 800, 0, 1);
        LookKit.begin(target);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_BLEND);
        glClearColor(0, 0, 0, 0);
        var dot = ByteBuffer.allocateDirect(4);
        try (var program = new LookKit.Program("spheres/bead.vert", "spheres/check-bead.frag");
             var discs = new Copies(new int[0], new float[0], new int[]{4, 4}, 1)) {
            for (double[] sample : new double[][]{{2, 1.25, 0, 0}, {-4, 4, 0, 0}, {-2, 3, 32, 0}, {2, 1, 0, 46}}) {
                double angle = sample[2], rise = sample[3];
                var view = new S3kLookMotion.View(0, 0, 0, angle, 0, 0, 0, rise, 0);
                var cell = S3kSpecialStageBall.at(angle).cell(sample[0], sample[1]);
                double x = cell.x() - 160, y = cell.y() - 112, scale = cell.depth() / FOCAL;
                double r = S3kLookHost.radius(cell.depth());

                // We know the depth, so we can go straight back along the ray to the original cell.
                double right = x * scale, up = -(FOCAL + y) * scale * PITCH, ahead = (FOCAL - y) * scale * PITCH;
                double nx = right / CENTRES, ny = (DOWN + up) / CENTRES, nz = (ahead - AHEAD) / CENTRES;
                double lift = rise * scale * PITCH, out = right * (view.spread() - 1);
                double height = CENTRES + Math.max(0, out * nx + lift * (ny + nz));
                S3kModernLook.balls(program, new S3kLookFrame(view, 56), target)
                        .set("uCentre", (float) (right + out), (float) (up + lift), (float) (ahead + lift), (float) cell.depth())
                        .set("uNormal", (float) nx, (float) ny, (float) nz, (float) height);

                // The shader gets only the projected drawing and its order relative to the horizon.
                glClear(GL_COLOR_BUFFER_BIT);
                x *= view.spread();
                y -= rise;
                discs.of(new Floats().add(x, y, r, r, 2, 1, RADIUS - cell.facing(), r)).draw(GL_TRIANGLE_STRIP);
                glReadPixels((int) (400 + x), (int) (112 - y), 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, dot);
                for (int i = 0; i < 3; i++) {
                    if ((dot.get(i) & 255) < 128) throw new AssertionError("Wrong sphere " +
                            new String[]{"centre", "normal", "depth"}[i] + " at " + Arrays.toString(sample));
                }
            }
        }
    }

    /** A blue sphere outside the original picture turns red on the very next picture. */
    private static void modern(LookImage stars, LookImage tile) throws Exception {
        var pace = new LookPace();
        // Like the larger planet, this mark occupies the corners of four tiles.
        for (int y = 26; y < 38; y++) Arrays.fill(stars.pixels, y * stars.width + 130, y * stars.width + 142, (byte) 41);
        try (var check = new StageLookCheck<>("Modern", () -> new S3kModernLook(pace), stars, true)) {
            for (int width : new int[]{400, 800}) {
                var target = new LookTarget(0, 0, 0, width, 224, width, 0, 1);
                var view = new S3kLookMotion.View(100, 0, 0, 36, 17, 145, 165, 0, 0);
                var frame = new S3kLookFrame(view, 56);
                frame.plainPalette[56 * 3 + 1] = frame.plainPalette[60 * 3] = 1;
                Arrays.fill(frame.plainPalette, 41 * 3, 43 * 3, 1);
                frame.palette[65 * 3 + 1] = 1;
                frame.people.add(new LookSprite(1, LookSprite.Role.SONIC, tile, 160, 145, 0, '\0', 0));
                frame.overlay.add(new LookSprite(2, LookSprite.Role.BANNER, tile, 160, 104, 0, '\0', 0));
                frame.overlay.add(new LookSprite(3, LookSprite.Role.HUD, tile, 72, 8, 0, '\0', 0));
                frame.overlay.add(new LookSprite(4, LookSprite.Role.NUMBER, tile, 16, 8, 123, '\0', 0));
                for (int type : new int[]{2, 1}) {
                    frame.cells.clear();
                    float x = 160 - width / 2f + 26;
                    int bumper = type == 2 ? 6 : 16;
                    for (int kind : new int[]{type, 3, 4, 5, 6, 13}) {
                        frame.cells.add(new S3kLookFrame.Cell(kind, kind, x, 132, 1, 2380, tile, kind == 3 ? bumper : 14, kind == 1 ? 1 : 0.2f));
                        x += 48;
                    }
                    byte[] seen = check.draw("Modern " + width + " cell " + type, frame, target, true);
                    // Centre at (136,32), scrolled 4 * 36 columns right and 17 lines up.
                    int planet = 4 * ((223 - 14) * width + width / 2 + 119);
                    if ((seen[planet] & 255) < 90) throw new AssertionError("Planet split at a tile boundary");
                    // Its heart is pale, so take the average of the crystal.
                    int[] sum = new int[3];
                    for (int i = 0; i < 13 * 13 * 3; i++) {
                        sum[i % 3] += seen[4 * ((223 - 138 + i / 39) * width + 20 + i / 3 % 13) + i % 3] & 255;
                    }
                    int red = sum[0] / 169, green = sum[1] / 169, blue = sum[2] / 169;
                    if ((type == 2 ? blue - Math.max(red, green) : red - blue) < 100) {
                        throw new AssertionError("Wrong sphere at left edge, cell " + type + ", RGB " + red + " " + green + " " + blue);
                    }
                    checkStar(seen, width, bumper);
                    if (width == 400 && type == 1) {
                        // The first stone on the far side is still wholly below the horizon.
                        frame.cells.add(new S3kLookFrame.Cell(7, 13, 160, 35, 1, 1700, tile, 6, 0));
                        byte[] hidden = check.draw("Emerald behind the ball", frame, target, true);
                        if (!Arrays.equals(seen, hidden)) throw new AssertionError("Emerald visible through the ball");
                        checkChaosEmerald(check, view, tile, target);
                        checkTurning(check, view, tile, target);
                    }
                    if (width == 800 && type == 1) checkCounter(check, pace, frame, target, seen);
                }
            }
        }
    }

    /** The red starts in the heart of a blue sphere. It reaches the glow around it last. */
    private static void checkTurning(StageLookCheck<S3kLookFrame> check, S3kLookMotion.View view,
                                     LookImage tile, LookTarget target) throws Exception {
        var frame = new S3kLookFrame(view, 56);
        boolean[][] red = {{false, false}, {true, false}, {true, true}};
        for (int i = 0; i < red.length; i++) {
            float change = 0.5f + 0.25f * i;
            frame.cells.clear();
            frame.cells.add(new S3kLookFrame.Cell(0, i == 0 ? CELL_TOUCHED : CELL_RED, 160, 132, 1, 2380, tile, 14, change));
            byte[] seen = check.draw("A sphere turning red at " + change, frame, target, true);
            for (int part = 0; part < 2; part++) {
                int at = 4 * ((223 - 132) * target.width + target.width / 2 + 18 * part);
                int more = (seen[at] & 255) - (seen[at + 2] & 255);
                if ((red[i][part] ? more : -more) < 40) {
                    throw new AssertionError((part == 0 ? "The heart" : "The glow") + " of a sphere at " + change + " has " + more + " more red than blue");
                }
            }
        }
    }

    /** Put blue only in the palest shade. It should fill the table as the green stone tips up. */
    private static void checkChaosEmerald(StageLookCheck<S3kLookFrame> check, S3kLookMotion.View view,
                                         LookImage tile, LookTarget target) throws Exception {
        var frame = new S3kLookFrame(view, 56);
        for (int i = 0; i < 4; i++) frame.plainPalette[(50 + i) * 3 + 1] = 1 - i * .15f;
        frame.plainPalette[50 * 3 + 2] = 1;
        for (double ahead : new double[]{4.2, 1.7, .38}) {
            var p = S3kSpecialStageBall.at(0).project(0, ahead);
            float r = (float) S3kLookHost.radius(CELL_CHAOS_EMERALD, p.depth());
            frame.cells.clear();
            frame.cells.add(new S3kLookFrame.Cell(0, CELL_CHAOS_EMERALD, 160, 100, 1, p.facing(), tile, r, 0));
            byte[] seen = check.draw("Chaos Emerald at " + ahead, frame, target, true);
            int width = 0, height = 0, above = 0, below = 0, white = 0, rim = 0;
            for (int y = -14; y < 14; y++) for (int x = -14; x < 14; x++) {
                int at = 4 * ((223 - 100 - y) * target.width + target.width / 2 + x);
                if ((seen[at + 1] & 255) > 100) {
                    if (y == 0) width++;
                    if (x == 0) height++;
                }
                if (x < -4 || x >= 4) continue;
                int red = seen[at] & 255, blue = seen[at + 2] & 255;
                if (y >= -4 && y < 4 && blue - red > 70) {
                    if (y < 0) above++;
                    else below++;
                }
                // At its closest only the table catches white. The narrow rim below it stays pale blue.
                if (y >= .2 * r && y < .74 * r && red > 210) white++;
                if (y >= .77 * r && y < .95 * r && red < 150 && blue > 94) rim++;
            }
            // The corresponding drawings in Map_SStageChaosEmerald (sonic3k.asm:13470-13471)
            // are 8, 20 and 26 dots across. Leave room for the bevel and glints.
            boolean far = ahead > 2, close = ahead < 1;
            int size = far ? 8 : close ? 26 : 20;
            boolean tipped = far ? below > above + 5 : close ? white >= 20 && rim >= 8 : Math.min(above, below) >= 12;
            if (Math.abs(width - size) > 2 || Math.abs(height - size) > 2 || !tipped) {
                throw new AssertionError("Chaos Emerald at " + ahead + " is " + width + "x" + height
                        + ", pale dots above " + above + ", below " + below + ", white " + white + ", rim " + rim);
            }
        }
    }

    /** Follow the centre of the red paint inside the second sphere as it approaches. */
    private static void checkStar(byte[] pixels, int width, int radius) {
        double total = 0;
        int count = 0;
        for (int y = -radius; y < radius; y++) for (int x = -radius; x < radius; x++) {
            if (Math.hypot(x + 0.5, y + 0.5) > 0.94 * radius) continue;
            int at = 4 * ((223 - 132 - y) * width + 74 + x);
            if ((pixels[at] & 255) - (pixels[at + 2] & 255) > 80) {
                total += y + 0.5;
                count++;
            }
        }
        if (count == 0 || (radius == 6 ? total >= 0 : total / count < 5)) {
            throw new AssertionError("Bumper star at radius " + radius + " centred at " + total / count);
        }
    }

    /** Give the scene half the pixels. The digits and icon inside the opaque panel should be unchanged. */
    private static void checkCounter(StageLookCheck<S3kLookFrame> check, LookPace pace, S3kLookFrame frame,
                                     LookTarget target, byte[] full) throws Exception {
        for (int i = 1; i <= 8; i++) pace.picture(i / 30.0);
        while (pace.timing()) {
            var size = pace.scaled(target);
            pace.took(size.height == target.height ? 0.020 : 0.011, size.width * size.height);
        }
        byte[] reduced = check.draw("Modern on a slow device", frame, target, true);
        if (Arrays.equals(full, reduced)) throw new AssertionError("Scene did not shrink");
        for (int y = 13; y <= 27; y++) {
            int at = 4 * ((223 - y) * target.width + 266);
            if (!Arrays.equals(full, at, at + 64 * 4, reduced, at, at + 64 * 4)) {
                throw new AssertionError("The counter went through the resize filter");
            }
        }
    }

    /** The bottom of a sprite must not appear all at once as its centre crosses the horizon. */
    private static void checkCrest(StageLookCheck<S3kLookFrame> check, S3kLookFrame frame,
                                   LookImage tile, LookTarget target) throws Exception {
        double crest = S3kSpecialStageBall.RADIUS;
        frame.cells.add(new S3kLookFrame.Cell(0, 2, 160, 26, 1, crest - .001, tile, 8, 0));
        byte[] far = check.draw("Just behind the horizon", frame, target, true);
        frame.cells.set(0, new S3kLookFrame.Cell(0, 2, 160, 26, 1, crest + .001, tile, 8, 0));
        byte[] near = check.draw("Just over the horizon", frame, target, true);
        if (!Arrays.equals(far, near)) throw new AssertionError("A sprite popped up at the horizon");
    }

    /** A sphere above the middle of a near square sees its own colour underneath, even in a turn. */
    private static void checkCentres(byte[] seen, int width, S3kLookMotion.View view) {
        var ball = S3kSpecialStageBall.at(view.angle());
        for (int x = -3; x < 3; x++) for (int y = -4; y < 3; y++) {
            double east = x + .5 - view.x(), north = view.y() - y - .5;
            if (east * east + north * north > 9) continue;
            var centre = ball.cell(east, north);
            int column = (int) Math.floor(centre.x()) + width / 2 - 160;
            int line = (int) Math.floor(centre.y());
            if (column < 0 || column >= width || line < 60 || line >= 224 || centre.behind()) continue;
            int at = 4 * ((223 - line) * width + column);
            int channel = ((x + y) & 1) * 2;
            if (seen[at + channel] >= 0 && seen[at + 1] == 0) {
                throw new AssertionError("Cell " + x + "," + y + " slid off its colour at " + view);
            }
        }
    }

    /** Compare the GPU's inverse with the CPU version already measured against all nine ROM pictures. */
    private static void checkFloor(byte[] seen) {
        var floor = S3kSpecialStageBall.floor(0);
        int different = 0;
        for (int y = 0; y < 224; y++) for (int x = 0; x < 320; x++) {
            int at = ((223 - y) * 320 + x) * 4;
            int drawn = seen[at] < 0 ? 1 : seen[at + 2] < 0 ? 2 : 0;
            int index = floor.index(x, y);
            int expected = index == 0 ? 0 : index < 12 ? 1 : 2;
            if (drawn != expected) different++;
        }
        // The smooth picture samples pixel centres. The ROM samples 3/16 of a line higher up.
        if (different > 320 * 224 / 100) throw new AssertionError("Wrong checker or sky at " + different + " pixels");
    }
}

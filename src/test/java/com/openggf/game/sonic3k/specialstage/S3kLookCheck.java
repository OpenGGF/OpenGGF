package com.openggf.game.sonic3k.specialstage;

import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookSprite;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.tools.PresentationOffscreenTestContext;
import com.openggf.tools.StageLookCheck;

import java.util.Arrays;

import static com.openggf.platform.gl.GL.GL_VERSION;
import static com.openggf.platform.gl.GL.glGetString;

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
                                    .73f + .007f * row, row > 24 ? 0 : S3kSpecialStageBall.DOWN, dot));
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
    }

    /** The bottom of a sprite must not appear all at once as its centre crosses the horizon. */
    private static void checkCrest(StageLookCheck<S3kLookFrame> check, S3kLookFrame frame,
                                   LookImage tile, LookTarget target) throws Exception {
        double crest = S3kSpecialStageBall.RADIUS;
        frame.cells.add(new S3kLookFrame.Cell(0, 2, 160, 26, 1, crest - .001, tile));
        byte[] far = check.draw("Just behind the horizon", frame, target, true);
        frame.cells.set(0, new S3kLookFrame.Cell(0, 2, 160, 26, 1, crest + .001, tile));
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

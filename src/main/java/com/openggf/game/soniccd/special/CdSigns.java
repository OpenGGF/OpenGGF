package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.modern.Copies;
import com.openggf.game.specialstage.look.modern.Floats;
import com.openggf.game.specialstage.look.modern.Lettering;
import com.openggf.game.specialstage.look.modern.ModernScene;

import java.io.IOException;

import static com.openggf.game.soniccd.special.CdLookFrame.Kind.*;
import static com.openggf.platform.gl.GL.*;

/** The title and the three counts. Positions are in the artwork's 256 columns. */
final class CdSigns extends Lettering {
    private static final double[] GOLD = {1, 0.96, 0.035}, BLUE = {0.24, 0.57, 1};
    private static final String[] DIGITS = {"0","1","2","3","4","5","6","7","8","9"};
    private final short[] lower, upper;
    private final LookKit.Program program;
    private final Floats panels = new Floats();
    private final Copies shapes;

    CdSigns(ModernScene<?> scene, CdSpecialStageAssets assets) throws IOException {
        super(scene);
        lower = assets.wordTable("NumTilesLower");
        upper = assets.wordTable("NumTilesUpper");
        program = scene.keep(new LookKit.Program("modern/disc.vert", "cd/sign.frag"));
        shapes = scene.keep(new Copies(new int[0], null, new int[]{4, 4}, 12));
        scene.rehearse(false, () -> {
            program.use();
            shapes.rehearse(GL_TRIANGLE_STRIP);
        });
    }

    void draw(CdLookFrame frame, LookTarget target) {
        list.clear();
        panels.clear();
        double left = (target.logicalWidth - 256) / 2;
        for (var a : frame.cast.reversed()) {
            if (a.kind() == BAR) panel(1, a.x(), a.y() - 24, 12, 88);
            if (a.kind() == TEXT) title(a.x(), a.y(), left);
        }
        // NumTilesUpper (scddisasm/src/Special Stage/Main.asm:3101-3127)
        // uses the same tile for zero and nine. Read the lower halves, at the
        // anchors of the screen's actual counts, including the two clock marks.
        boolean time = false;
        for (var a : frame.counters) {
            double x = a.x() + left;
            int tile = a.picture();
            if (a.y() == 8) {
                if (a.id() == 2) {
                    panel(4, a.x() + 9, 16.5, 10, 8.5);
                    fit("UFO", x + 9, 16.5, 15.7, 5, 0.65, BLUE, 0.4);
                    panel(5, a.x() + 20.5, 20.7, 3.5, 3.5);
                } else if (tile == (upper[10] & 65535) || tile == (upper[11] & 65535)) {
                    panel(tile == (upper[10] & 65535) ? 6 : 7, a.x() + 4, 12.8, 4.2, 2.8);
                }
            } else if (!time && (a.id() == 9 || a.id() == 10)) {
                fit("TIME", x + 12, 19.5, 23.4, 6.8, 0.55, GOLD, 0.94);
                time = true;
            } else if (a.id() == 23) {
                fit("RINGS", x + 15.5, 19.5, 30.8, 6.8, 0.64, GOLD, 0.94);
            } else {
                for (int n = 0; n < 10; n++) if (tile == (lower[n] & 65535)) {
                    word(DIGITS[n], x + 3.75, 17.15, false, 0.68, 0.73, 0, WHITE, 1.04);
                    break;
                }
            }
        }
        if (!panels.empty()) {
            glEnable(GL_BLEND);
            glBlendFuncSeparate(GL_ONE, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE);
            program.use().set("uScale", 2 / target.logicalWidth, -2 / 224f).fade(frame);
            shapes.of(panels).draw(GL_TRIANGLE_STRIP);
            glDisable(GL_BLEND);
        }
        print(frame, target);
    }

    private void panel(int kind, double x, double y, double w, double h) {
        panels.add(x - 128, y - 112, w, h, kind, 1, 0, 0);
    }

    private void title(double x, double y, double left) {
        panel(2, x + 8, y + 31.5, 64, 4.5);
        panel(3, x - 1.5, y, 7.5, 25);
        // A 54-dot initial with six-dot crossbars. Stretching an ordinary
        // letter to that height would more than double the stroke.
        for (int i = 0; i < 2; i++) panel(8, x - 66, y - 29 + i * 56, 7.7, 28);
        x += left;
        fit("PECIAL", x - 33.5, y - 13, 48, 21.4, 1.65, GOLD, 0.71);
        fit("TAGE", x - 41, y + 11, 34.5, 21.4, 1.65, GOLD, 0.71);
        fit("SONIC", x - 41, y + 31.5, 20, 6.3, 0.73, WHITE, 0.35);
        fit("THE", x - 22.5, y + 31.5, 12, 6.3, 0.73, WHITE, 0.35);
        fit("HEDGEHOG", x + 3.5, y + 31.5, 34.5, 6.3, 0.73, WHITE, 0.35);
        fit("CD", x + 29, y + 31.5, 8.4, 6.3, 0.73, WHITE, 0.35);
    }

    private void fit(String s, double x, double y, double w, double h, double gap, double[] paint, double line) {
        boolean small = h < 9;
        double scale = (w - (s.length() - 1) * gap) / width(s, small, 1, 0);
        word(s, x, y, small, scale, h / (small ? 7 : TALL), gap, paint, line);
    }
}

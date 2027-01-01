package com.openggf.game.sonic3k.specialstage;

import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookSprite;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.modern.Copies;
import com.openggf.game.specialstage.look.modern.Floats;
import com.openggf.game.specialstage.look.modern.Lettering;
import com.openggf.game.specialstage.look.modern.ModernScene;

import java.io.IOException;

import static com.openggf.platform.gl.GL.*;

/** The two counters and both halves of a message, in the spaces the ROM gives them. */
final class S3kSigns extends Lettering {
    private static final double[] BLUE_GREY = {0.31, 0.39, 0.58};
    private final Floats panels = new Floats();
    private final LookKit.Program program;
    private final Copies boxes;

    S3kSigns(ModernScene scene) throws IOException {
        super(scene);
        program = new LookKit.Program("spheres/disc.vert", "spheres/counter.frag");
        boxes = new Copies(new int[0], new float[0], new int[] {4, 4}, 4);
        scene.rehearse(false, () -> {
            program.use();
            boxes.rehearse(GL_TRIANGLE_STRIP);
        });
    }

    void draw(S3kLookFrame frame, LookTarget target) {
        list.clear();
        panels.clear();
        for (LookSprite sprite : frame.overlay) {
            double x = target.screenX(sprite.x);
            switch (sprite.role) {
                case HUD -> panels.add(sprite.x + 12 + (sprite.picture == 0 ? -27 : 27) - 160,
                        sprite.y + 12 - 112, 40, 12, sprite.picture, 1, 0, 0);
                case NUMBER -> {
                    int count = Math.clamp(sprite.picture, 0, 999);
                    for (int i = 3; i > 0; i--, count /= 10) {
                        word(Integer.toString(count % 10), x + 16 * i, sprite.y + 12, false, 1.21, 0.85, 0, WHITE, 1.12);
                    }
                }
                case BANNER -> banner(x, sprite.y, sprite.picture, target.logicalWidth / 2);
                default -> { }
            }
        }
        if (!panels.empty()) {
            glEnable(GL_BLEND);
            glBlendFuncSeparate(GL_ONE, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE);
            program.use().set("uScale", 2 / target.logicalWidth, -2 / 224f).fade(frame);
            boxes.of(panels).draw(GL_TRIANGLE_STRIP);
            glDisable(GL_BLEND);
        }
        print(frame, target);
    }

    private void banner(double x, double y, int picture, double middle) {
        switch (picture) {
            case 0 -> {
                title("GET", x - 52, y);
                title("BLUE", x - 16, y);
            }
            case 1 -> title("SPHERES", x + 36, y);
            case 2 -> title("PERF", x - 12, y);
            case 3 -> title("ECT", x + 16, y);
        }
        int side = (picture & 1) == 0 ? -1 : 1;
        double end = x + side * (picture < 2 ? 72 : 36);
        panels.add(end - middle, y - 112, 7.5, 7.5, 2, 1, 0, 0);
        wing(end - side * 7, y + 1, side * 0.335, 0.36, WHITE, 1.8, BLUE_GREY);
    }

    private void title(String text, double x, double y) {
        word(text, x, y, false, 0.61, 0.86, 1.91, WHITE, 1.46);
    }

    @Override public void close() {
        super.close();
        boxes.close();
        program.close();
    }
}

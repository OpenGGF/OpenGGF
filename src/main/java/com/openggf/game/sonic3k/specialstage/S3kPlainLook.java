package com.openggf.game.sonic3k.specialstage;

import com.openggf.game.specialstage.look.LookArt;
import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.StageLook;

import java.util.Queue;

import static com.openggf.game.sonic3k.specialstage.S3kSpecialStageBall.*;
import static com.openggf.platform.gl.GL.*;

/** A ray through each floor pixel, with the ROM's own flat colours, stars and sprites. */
final class S3kPlainLook implements StageLook<S3kLookFrame> {
    // Change in the normal's projection half a cell either side of the horizon.
    private static final double HALF_CELL = Math.sqrt(TANGENT_SQUARED) * Math.sin(CELL / 2);

    private LookKit.Screen screen;
    private LookKit.Program sky, ball, layer;
    private LookKit.Sprites sprites;
    private LookKit.Canvas dots;
    private int stars;

    @Override public void open(LookArt art, Queue<Step> steps) {
        steps.addAll(LookKit.Program.inSteps("common/fullscreen.vert", "spheres/ball.frag", made -> ball = made));
        steps.add(() -> sky = new LookKit.Program("common/fullscreen.vert", "spheres/stars.frag"));
        steps.add(() -> layer = new LookKit.Program("common/fullscreen.vert", "plain/layer.frag"));
        steps.add(() -> sprites = new LookKit.Sprites(false));
        steps.add(() -> {
            screen = new LookKit.Screen();
            dots = new LookKit.Canvas(1);
            stars = LookKit.entries(art.sky());
        });
    }

    @Override public void draw(S3kLookFrame frame, LookTarget target) {
        sprites.begin(frame, target, true);
        var view = frame.view;
        sky.use().texture("uSky", 0, stars).texture("uPalette", 1, sprites.palette())
                .set("uScroll", (float) (4 * view.angle()), (float) view.skyY()).set("uWidth", target.logicalWidth);
        screen.draw();

        // Behind the horizon a sphere still peeks over the top. Let the ball cut it off.
        cells(frame, target, true);
        sprites.flush();
        glDisable(GL_BLEND);
        boolean coarse = target.trackLines > 0;
        if (coarse) {
            dots.begin(Math.round(target.logicalWidth * target.trackLines / 224), target.trackLines);
            glClearColor(0, 0, 0, 0);
            glClear(GL_COLOR_BUFFER_BIT);
        }
        double a = view.angle() * Math.PI / 128;
        ball.use().texture("uPalette", 0, sprites.palette()).set("uFirst", frame.firstColour)
                .set("uWidth", target.logicalWidth).set("uFine", coarse ? 0 : 1)
                .set("uEye", (float) DOWN, (float) AHEAD, (float) FOCAL)
                .set("uRadius", (float) RADIUS, (float) TANGENT_SQUARED)
                .set("uCell", (float) CELL).set("uHeading", (float) Math.cos(a), (float) Math.sin(a))
                .set("uPosition", (float) (view.x() % 2), (float) (view.y() % 2));
        screen.draw();
        if (coarse) {
            int floor = dots.finish();
            LookKit.begin(target);
            glEnable(GL_BLEND);
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            layer.use().texture("uPicture", 0, floor);
            screen.draw();
        }

        sprites.add(frame.shadows, target.screenX(0), 0, 1, 0, -1, 0, 0, 0, 0.5f);
        cells(frame, target, false);
        for (var person : frame.people) sprites.original(person);
        for (var sign : frame.overlay) sprites.original(sign);
        sprites.flush();
    }

    private void cells(S3kLookFrame frame, LookTarget target, boolean behind) {
        for (var cell : frame.cells) {
            // A flat sprite reaches a few dots below the horizon even when its
            // centre is on the crest. Ease those dots in as it comes over. The
            // part above the horizon is always opaque in at least one pass.
            double near = (cell.facing() - RADIUS) / HALF_CELL;
            float alpha = (float) Math.clamp(1 + (behind ? -near : near), 0, 1);
            if (alpha > 0) {
                sprites.add(cell.image(), target.screenX(cell.x()), cell.y(), cell.scale(), 0, -1, 1, 1, 1, alpha);
            }
        }
    }

    @Override public void close() {
        glDeleteTextures(stars);
        sprites.close();
        layer.close();
        sky.close();
        ball.close();
        dots.close();
        screen.close();
    }
}

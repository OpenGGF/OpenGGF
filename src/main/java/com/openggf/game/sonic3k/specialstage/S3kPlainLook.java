package com.openggf.game.sonic3k.specialstage;

import com.openggf.game.specialstage.look.LookArt;
import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.StageLook;

import java.io.IOException;

import static com.openggf.game.sonic3k.specialstage.S3kSpecialStageBall.*;
import static com.openggf.platform.gl.GL.*;

/** A ray through each floor pixel, with the ROM's own flat colours, stars and sprites. */
final class S3kPlainLook implements StageLook<S3kLookFrame> {
    private LookKit.Screen screen;
    private LookKit.Program sky, ball, layer;
    private LookKit.Sprites sprites;
    private LookKit.Canvas dots;
    private int stars;

    @Override public void open(LookArt art) throws IOException {
        ball = new LookKit.Program("common/fullscreen.vert", "spheres/ball.frag");
        sky = new LookKit.Program("common/fullscreen.vert", "spheres/stars.frag");
        layer = new LookKit.Program("common/fullscreen.vert", "plain/layer.frag");
        sprites = new LookKit.Sprites(false);
        screen = new LookKit.Screen();
        dots = new LookKit.Canvas(false);
        stars = LookKit.entries(art.sky());
    }

    @Override public void rehearse() {
        dots.begin(16, 16);
        ball.use().texture("uPalette", 0, sprites.palette());
        screen.draw();
        sky.use().texture("uSky", 0, stars).texture("uPalette", 1, sprites.palette());
        screen.draw();
        glEnable(GL_BLEND);
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        layer.use().texture("uPicture", 0, stars);
        screen.draw();
        sprites.rehearse();
        dots.close();
    }

    @Override public void draw(S3kLookFrame frame, LookTarget target) {
        sprites.begin(frame, target);
        var view = frame.view;
        boolean smooth = target.trackLines == 0;
        int lines = smooth ? target.sceneLines : target.trackLines, drawn = 0;
        // A phone would have to put the screen aside to draw this in the middle of it, so it comes first.
        if (!smooth || lines < target.height) {
            dots.begin(Math.round(target.logicalWidth * lines / 224), lines);
            glClearColor(0, 0, 0, 0);
            glClear(GL_COLOR_BUFFER_BIT);
            drawFloor(frame, target, smooth);
            drawn = dots.finish();
            LookKit.begin(target);
        }
        sky.use().texture("uSky", 0, stars).texture("uPalette", 1, sprites.palette())
                .set("uScroll", (float) (4 * view.angle()), (float) view.skyY()).set("uWidth", target.logicalWidth);
        screen.draw();

        // Behind the horizon a sphere still peeks over the top. Let the ball cut it off.
        cells(frame, target, true);
        sprites.flush();
        if (drawn == 0) {
            glDisable(GL_BLEND);
            drawFloor(frame, target, true);
        } else {
            glEnable(GL_BLEND);
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            layer.use().texture("uPicture", 0, drawn).set("uSmooth", smooth ? 1f : 0f);
            screen.draw();
        }

        sprites.add(frame.shadows, target.screenX(0), 0, 1, 0, -1, 0, 0, 0, 0.5f);
        cells(frame, target, false);
        for (var person : frame.people) sprites.original(person);
        for (var sign : frame.overlay) sprites.original(sign);
        sprites.flush();
    }

    private void drawFloor(S3kLookFrame frame, LookTarget target, boolean smooth) {
        frame.surface(ball.use(), target).texture("uPalette", 0, sprites.palette()).set("uFirst", frame.firstColour)
                .set("uFine", smooth ? 1 : 0);
        screen.draw();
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

package com.openggf.game.sonic2.specialstage.look;

import com.openggf.game.specialstage.look.LookArt;
import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookSprite;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.StageLook;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Queue;

import static com.openggf.platform.gl.GL.*;

/**
 * The ROM's own picture redrawn as shapes: same colours, same flat shading, same sprites, smooth
 * and sharp at any size.
 *
 * <p>The ROM drew its track in dots two pixels wide and two high, 112 lines of them, under sprites and
 * counters with 224. Given a number of lines, this draws the track in hard-edged dots of the same shape and
 * leaves the sprites and counters at the screen's own resolution.</p>
 */
public final class PlainLook implements StageLook<HalfpipeFrame> {
    /** Nothing nearer to the camera than this many radii is drawn. */
    private static final double NEAR = 0.3;

    private LookKit.Program sky, layer, present;
    private PlainPipe pipe;
    private LookKit.Screen screen;
    private LookKit.Sprites sprites;
    /** Only one of the first two is in use at a time, and only that one takes up memory. */
    private LookKit.Canvas smooth, hard, dots;
    private int skyTexture, colours;
    private final ByteBuffer colourBytes = ByteBuffer.allocateDirect(64 * 4);
    private final HalfpipeTrack.Pose pose = new HalfpipeTrack.Pose();
    private final double[] at = new double[3], spot = new double[3];

    @Override public void open(LookArt art, Queue<Step> steps) {
        LookKit.Program[] pipes = new LookKit.Program[2];
        steps.addAll(List.of(
                () -> sky = new LookKit.Program("common/fullscreen.vert", "plain/sky.frag"),
                () -> layer = new LookKit.Program("common/fullscreen.vert", "plain/layer.frag"),
                () -> present = new LookKit.Program("common/fullscreen.vert", "common/present.frag"),
                () -> pipes[0] = PlainPipe.pipeProgram(),
                () -> pipes[1] = PlainPipe.shapeProgram(),
                () -> pipe = new PlainPipe(pipes[0], pipes[1]),
                () -> sprites = new LookKit.Sprites(),
                () -> {
                    screen = new LookKit.Screen();
                    smooth = new LookKit.Canvas(4);
                    hard = new LookKit.Canvas(1);
                    dots = new LookKit.Canvas(1);
                    skyTexture = LookKit.entries(art.sky());
                    colours = glGenTextures();
                    glBindTexture(GL_TEXTURE_2D, colours);
                    LookKit.filter(GL_NEAREST, GL_CLAMP_TO_EDGE);
                }));
    }

    @Override public void draw(HalfpipeFrame frame, LookTarget target) {
        LookKit.Canvas canvas = target.trackLines > 0 ? hard : smooth;
        (target.trackLines > 0 ? smooth : hard).close();
        if (target.trackLines > 0) {
            // At 224 lines a dot is one pixel of a sprite.
            dots.begin(Math.round(target.logicalWidth / LookTarget.H32_PIXEL_ASPECT * target.trackLines / 224), target.trackLines);
            glClearColor(0, 0, 0, 0);
            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            pipe.draw(frame, target, false);
            glDisable(GL_DEPTH_TEST);
            int track = dots.finish();
            canvas.begin(target.width, target.height);
            glDisable(GL_BLEND);
            drawSky(frame, target);
            glEnable(GL_BLEND);
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            layer.use().texture("uPicture", 0, track);
            screen.draw();
        } else {
            canvas.begin(target.width, target.height);
            glClear(GL_DEPTH_BUFFER_BIT);
            drawSky(frame, target);
            pipe.draw(frame, target, true);
            glDisable(GL_DEPTH_TEST);
        }
        drawSprites(frame, target);
        int picture = canvas.finish();
        LookKit.begin(target);
        glDisable(GL_BLEND);
        present.use().texture("uPicture", 0, picture).fade(frame);
        screen.draw();
    }

    private void drawSky(HalfpipeFrame frame, LookTarget target) {
        colourBytes.clear();
        for (int i = 0; i < 64; i++) {
            for (int c = 0; c < 3; c++) colourBytes.put((byte) Math.round(frame.plainPalette[i * 3 + c] * 255));
            colourBytes.put((byte) 255);
        }
        colourBytes.flip();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, colours);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 64, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, colourBytes);
        sky.use().texture("uSky", 0, skyTexture).texture("uColours", 1, colours)
                .set("uScroll", frame.skyScrollX, frame.skyScrollY).set("uWidth", target.logicalWidth);
        screen.draw();
    }

    private void drawSprites(HalfpipeFrame frame, LookTarget target) {
        sprites.begin(frame, target, false);
        float middle = target.logicalWidth / 2;
        for (HalfpipeFrame.Item item : frame.items) {
            if (item.shadow == null) continue;
            double angle = Math.toRadians(item.degrees);
            frame.track.pose(item.s, pose).at(Math.sin(angle) * HalfpipeTrack.SHADOW_RADIUS,
                    -Math.cos(angle) * HalfpipeTrack.SHADOW_RADIUS, 0, at);
            add(frame, target, item.shadow, at);
        }
        for (HalfpipeFrame.Player player : frame.players) {
            sprites.add(player.shadow, middle + player.shadowX, player.shadowY, 1, 0, -1, 1, 1, 1, 1);
        }
        // The ROM shows rings and bombs behind the runners until one is touched, then its sparkle or blast in front.
        addItems(frame, target, false);
        for (HalfpipeFrame.Player player : frame.players) {
            if (!player.visible) continue;
            sprites.add(player.body, middle + player.screenX, player.screenY, 1, 0, -1, 1, 1, 1, 1);
            sprites.add(player.tails, middle + player.screenX, player.screenY, 1, 0, -1, 1, 1, 1, 1);
        }
        addItems(frame, target, true);
        for (LookSprite ring : frame.spilledRings) sprites.original(ring);
        for (LookSprite sprite : frame.overlay) sprites.original(sprite);
        sprites.flush();
    }

    private void addItems(HalfpipeFrame frame, LookTarget target, boolean touched) {
        for (HalfpipeFrame.Item item : frame.items) {
            if (item.sprite != null && item.touched == touched) add(frame, target, item.sprite.image, item.world);
        }
    }

    private void add(HalfpipeFrame frame, LookTarget target, LookImage image, double[] world) {
        frame.camera.project(world, target.logicalWidth, spot);
        if (spot[2] > NEAR) sprites.add(image, (float) spot[0], (float) spot[1], 1, 0, -1, 1, 1, 1, 1);
    }

    @Override public void close() {
        for (LookKit.Program program : new LookKit.Program[] {sky, layer, present}) program.close();
        screen.close();
        pipe.close();
        sprites.close();
        for (LookKit.Canvas canvas : new LookKit.Canvas[] {smooth, hard, dots}) canvas.close();
        glDeleteTextures(skyTexture);
        glDeleteTextures(colours);
    }
}

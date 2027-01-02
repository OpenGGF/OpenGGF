package com.openggf.game.sonic2.specialstage.look;

import com.openggf.game.specialstage.look.LookArt;
import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookSprite;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.StageLook;

import java.io.IOException;
import java.nio.ByteBuffer;

import static com.openggf.platform.gl.GL.*;

/**
 * The ROM's own picture redrawn as shapes: same colours, same flat shading, same sprites, smooth
 * and sharp at any size.
 *
 * <p>The ROM drew its track in dots two pixels wide and two high, 112 lines of them, under sprites and
 * counters with 224. Given a number of lines, this draws the track in hard-edged dots of the same shape. The
 * sky, the sprites and the counters always have the screen's own resolution.</p>
 */
public final class PlainLook implements StageLook<HalfpipeFrame> {
    /** Nothing nearer to the camera than this many radii is drawn. */
    private static final double NEAR = 0.3;

    private LookKit.Program sky, layer;
    private PlainPipe pipe;
    private LookKit.Screen screen;
    private LookKit.Sprites sprites;
    private LookKit.Canvas track;
    private int skyTexture, colours;
    private final ByteBuffer colourBytes = ByteBuffer.allocateDirect(64 * 4);
    private final HalfpipeTrack.Pose pose = new HalfpipeTrack.Pose();
    private final double[] at = new double[3], spot = new double[3];

    @Override public void open(LookArt art) throws IOException {
        sky = new LookKit.Program("common/fullscreen.vert", "plain/sky.frag");
        layer = new LookKit.Program("common/fullscreen.vert", "plain/layer.frag");
        pipe = new PlainPipe();
        sprites = new LookKit.Sprites(true);
        screen = new LookKit.Screen();
        track = new LookKit.Canvas(true);
        skyTexture = LookKit.entries(art.sky());
        colours = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, colours);
        LookKit.filter(GL_NEAREST, GL_CLAMP_TO_EDGE);
    }

    @Override public void rehearse() {
        track.begin(16, 16);
        pipe.rehearse();
        glDisable(GL_DEPTH_TEST);
        sky.use().texture("uSky", 0, skyTexture).texture("uColours", 1, colours);
        screen.draw();
        glEnable(GL_BLEND);
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        layer.use().texture("uPicture", 0, skyTexture);
        screen.draw();
        sprites.rehearse();
        track.close();
    }

    @Override public void draw(HalfpipeFrame frame, LookTarget target) {
        boolean smooth = target.trackLines == 0;
        LookTarget scene = target.scene();
        if (smooth) track.begin(scene.width, scene.height, LookKit.samples(target.height < LookKit.FINE));
        // At 224 lines a dot is one pixel of a sprite.
        else track.begin(Math.round(target.logicalWidth / LookTarget.H32_PIXEL_ASPECT * target.trackLines / 224), target.trackLines);
        glClearColor(0, 0, 0, 0);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        pipe.draw(frame, scene, smooth);
        glDisable(GL_DEPTH_TEST);
        int drawn = track.finish();

        LookKit.begin(target);
        drawSky(frame, target);
        glEnable(GL_BLEND);
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        layer.use().texture("uPicture", 0, drawn).set("uSmooth", smooth ? 1f : 0f).fade(frame);
        screen.draw();
        drawSprites(frame, target);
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
                .set("uScroll", frame.skyScrollX, frame.skyScrollY).set("uWidth", target.logicalWidth).fade(frame);
        screen.draw();
    }

    private void drawSprites(HalfpipeFrame frame, LookTarget target) {
        sprites.begin(frame, target);
        float middle = target.logicalWidth / 2;
        for (HalfpipeFrame.Item item : frame.items) {
            if (item.shadow == null) continue;
            double angle = Math.toRadians(item.degrees);
            frame.track.pose(item.s, pose).at(Math.sin(angle) * HalfpipeTrack.SHADOW_RADIUS,
                    -Math.cos(angle) * HalfpipeTrack.SHADOW_RADIUS, 0, at);
            add(frame, target, item.shadow, at);
        }
        addArchRings(frame, target);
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
        for (LookSprite sprite : frame.overlay) if (sprite.role != LookSprite.Role.RAINBOW) sprites.original(sprite);
        sprites.flush();
    }

    /** The checkpoint's rings. The ROM moves them once a picture, like its arches. Here they stay round the balls and grow with them. */
    private void addArchRings(HalfpipeFrame frame, LookTarget target) {
        for (HalfpipeFrame.Event e : frame.events) {
            if (e.kind != HalfpipeFrame.EventKind.CHECKPOINT || frame.archRing == null) continue;
            double size = 2 * HalfpipeTrack.BALL_RING * HalfpipeCamera.FOCAL / tall(frame.archRing);
            for (int i = 0; i < HalfpipeTrack.BALLS; i++) {
                frame.track.ball(e.s, i, at);
                frame.track.pose(at[2], pose).at(at[0], at[1], 0, at);
                frame.camera.project(at, target.logicalWidth, spot);
                if (spot[2] > NEAR) sprites.add(frame.archRing, (float) spot[0], (float) spot[1], (float) (size / spot[2]), 0, -1, 1, 1, 1, 1);
            }
        }
    }

    /** The lines between the top and the bottom of what a picture shows. */
    private static int tall(LookImage image) {
        int first = 0, last = image.pixels.length - 1;
        while (first < last && image.pixels[first] == 0) first++;
        while (last > first && image.pixels[last] == 0) last--;
        return last / image.width - first / image.width + 1;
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
        sky.close();
        layer.close();
        screen.close();
        pipe.close();
        sprites.close();
        track.close();
        glDeleteTextures(skyTexture);
        glDeleteTextures(colours);
    }
}

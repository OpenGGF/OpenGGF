package com.openggf.game.sonic2.specialstage.look.modern;

import com.openggf.game.sonic2.specialstage.look.HalfpipeArt;
import com.openggf.game.sonic2.specialstage.look.HalfpipeCamera;
import com.openggf.game.sonic2.specialstage.look.HalfpipeTrack;
import com.openggf.game.sonic2.specialstage.look.LookKit;

import static com.openggf.platform.gl.GL.*;

/**
 * The night sky. As in the ROM it stands still up and down however steep the track is, and only on hills it rolls: twice
 * round, down the screen on a rise and up on a drop, so that the bright band comes by when the track opens up.
 */
final class Sky implements AutoCloseable {
    /**
     * How many lines the ROM has rolled its sky by, one picture of the track after the other, and where in a hill's
     * segment the first of them is on the screen (SSTrack_SetVscroll, s2.asm:9320-9443).
     */
    private static final double[] RISE = {0, 5, 10, 32, 88, 144, 200, 256, 312, 368, 412, 458, 492, 509, 512};
    private static final double[] DROP = {0, 3, 20, 54, 100, 144, 200, 256, 312, 368, 424, 480, 502, 512};
    private static final double RISE_FROM = 7.6, DROP_FROM = 8.6;
    /**
     * From one great diamond to the next, in lines. The ROM moves its sky by exactly two of its pictures in every turn
     * (SSPlaneB_SetHorizOffset, s2.asm:9242-9313), so that on a straight there is always one right ahead.
     */
    private static final double REPEAT = HalfpipeTrack.TURN * HalfpipeTrack.TURN_RATE * HalfpipeCamera.FOCAL / 2;
    /** The sky as it is seen through the pipe's glass is this many times smaller than the picture. */
    private static final int COARSE = 3;

    private final Scene scene;
    private final Brush sky;
    private Textures.Ramp lines;
    private final int ramp = glGenTextures(), noise = glGenTextures();
    private final LookKit.Canvas beyond = new LookKit.Canvas(1);
    private double lean;

    Sky(Scene scene, HalfpipeArt art) {
        this.scene = scene;
        sky = scene.brush("sky", "sky");
        Textures.noise(noise, scene.making);
        scene.making.add(() -> {
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, ramp);
            LookKit.filter(GL_LINEAR, GL_CLAMP_TO_EDGE);
            lines = new Textures.Ramp(art.sky());
        });
        scene.rehearse(true, sky, scene.screen::draw);
    }

    /** Draw the small one, for the glass, and share it with the scene. {@code newLean}: how far the camera leans, in radians. */
    void prepare(double newLean) {
        lean = newLean;
        lines.mix(ramp, scene.frame.plainPalette);
        scene.share(ramp, noise, 0);
        beyond.begin(Math.max(1, scene.target.width / COARSE), Math.max(1, scene.target.height / COARSE));
        glDisable(GL_DEPTH_TEST);
        draw(false);
        scene.share(ramp, noise, beyond.finish());
    }

    /** Behind everything that is drawn already. */
    void draw() {
        draw(true);
    }

    private void draw(boolean whole) {
        HalfpipeCamera c = scene.frame.camera;
        glDisable(GL_BLEND);
        scene.use(sky).set("uLens", (float) (scene.target.logicalWidth / 2 / HalfpipeCamera.FOCAL), (float) (112 / HalfpipeCamera.FOCAL),
                        (float) (-(HalfpipeCamera.CENTRE_Y - 112) / 112))
                .set("uLean", (float) Math.cos(lean), (float) Math.sin(lean)).set("uWhole", whole ? 1f : 0f)
                .set("uTurned", (float) (c.heading * HalfpipeCamera.FOCAL), (float) rolled()).set("uRepeat", (float) REPEAT)
                .colour("uGem0", scene.frame, 8).colour("uGem1", scene.frame, 5).colour("uGem2", scene.frame, 6).colour("uGem3", scene.frame, 3);
        scene.screen.draw();
    }

    /** How many lines the sky has rolled down the screen by now. */
    private double rolled() {
        HalfpipeTrack track = scene.frame.track;
        double at = scene.frame.s - Math.floor(scene.frame.s / track.length()) * track.length(), rolled = 0;
        for (HalfpipeTrack.Segment hill : track.segments()) {
            double in = at - hill.start();
            if (hill.kind() == HalfpipeTrack.Kind.TURN_THEN_RISE) rolled += smooth(RISE, in - RISE_FROM);
            if (hill.kind() == HalfpipeTrack.Kind.TURN_THEN_DROP) rolled -= smooth(DROP, in - DROP_FROM);
        }
        return rolled;
    }

    /** The ROM moves the sky in uneven steps that its slow pictures hide. This is the same way, without a corner in it. */
    private static double smooth(double[] table, double at) {
        int k = (int) Math.floor(at);
        double f = at - k, g = 1 - f;
        double[] weights = {g * g * g / 6, (3 * f * f * f - 6 * f * f + 4) / 6, (3 * g * g * g - 6 * g * g + 4) / 6, f * f * f / 6};
        double sum = 0;
        for (int i = 0; i < 4; i++) sum += weights[i] * table[Math.clamp(k - 1 + i, 0, table.length - 1)];
        return sum;
    }

    @Override public void close() {
        beyond.close();
        glDeleteTextures(ramp);
        glDeleteTextures(noise);
    }
}

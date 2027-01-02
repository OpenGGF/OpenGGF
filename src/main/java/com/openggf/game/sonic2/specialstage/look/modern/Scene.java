package com.openggf.game.sonic2.specialstage.look.modern;

import com.openggf.game.sonic2.specialstage.look.HalfpipeCamera;
import com.openggf.game.sonic2.specialstage.look.HalfpipeFrame;
import com.openggf.game.sonic2.specialstage.look.HalfpipePath;
import com.openggf.game.specialstage.look.LookArt;
import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.modern.Brush;
import com.openggf.game.specialstage.look.modern.ModernScene;
import com.openggf.game.specialstage.look.modern.Noise;

import static com.openggf.game.sonic2.specialstage.look.HalfpipeFrame.PIPE;
import static com.openggf.game.sonic2.specialstage.look.HalfpipeFrame.RINGS;
import static com.openggf.game.sonic2.specialstage.look.HalfpipeFrame.STRIPE;
import static com.openggf.game.sonic2.specialstage.look.HalfpipeFrame.YELLOW;

/** The half-pipe's camera, and its track for shaders that include {@code halfpipe/scene.glsl}. */
final class Scene extends ModernScene<HalfpipeFrame> {
    /** How much track there is, in pictures behind and ahead of the camera, and into how many rows each is cut. */
    static final int BEHIND = 1, AHEAD = 32, PER_PICTURE = 4;
    /** From here on the track comes out of the night: it is drawn over the sky, and clearer the nearer it is. */
    static final int LAST = 25;

    final HalfpipePath path = keep(new HalfpipePath(BEHIND + 1, AHEAD + 4));
    /** Shaders measure along the track from here, a little before the camera, to keep their numbers small. */
    double base;
    /** True while the last stretch of the track is drawn. */
    boolean last;
    /** The checkpoint's light on its way down the pipe: its place past the base, and its strength. */
    double wave, waveLight;
    /**
     * How much narrower the screen shows this picture than it is reckoned. The picture is laid out for a TV, whose pixels
     * were wider than they were high, as the stage's camera is. The original's picture has square ones, and this must lie
     * exactly where that does; but what is round there is round here.
     */
    double widen;

    private final SkyRamp sky;
    private final int beyond;

    Scene(LookArt art) {
        sky = keep(new SkyRamp(art.sky()));
        texture("uPath", path.texture);
        texture("uSkyRamp", sky.texture);
        texture("uNoise", keep(new Noise()).texture);
        beyond = texture("uBeyond", 0);
        fact("uTrackRange", path::range);
        fact("uNow", (program, name) -> program.set(name, (float) (frame.s - base)));
        fact("uEnd", (program, name) -> program.set(name, (float) (frame.s - base + AHEAD - 0.3)));
        fact("uWave", (program, name) -> program.set(name, (float) wave, (float) waveLight));
        fact("uFlash", this::flash);
        for (int i = 0; i < 3; i++) {
            colour("uPipe" + i, PIPE[i]);
            colour("uStripe" + i, STRIPE[i]);
        }
        colour("uYellow", YELLOW);
    }

    @Override public void begin(HalfpipeFrame newFrame, LookTarget newTarget) {
        base = Math.floor(newFrame.s * PER_PICTURE) / PER_PICTURE;
        widen = newTarget.logicalWidth / 224.0 * newTarget.height / newTarget.width;
        lensWide = widen * HalfpipeCamera.FOCAL / (newTarget.logicalWidth / 2);
        lensHigh = HalfpipeCamera.FOCAL / 112;
        HalfpipeCamera camera = newFrame.camera;
        camera.viewProjection(newTarget.logicalWidth, viewProjection);
        for (int i = 0; i < 3; i++) {
            right[i] = camera.right[i];
            up[i] = camera.up[i];
            forward[i] = camera.forward[i];
        }
        path.update(newFrame, base);
        sky.mix(newFrame.plainPalette);
        super.begin(newFrame, newTarget);
    }

    /** The sky as it is seen through the pipe's glass. */
    void beyond(int texture) {
        share(beyond, texture);
    }

    @Override public LookKit.Program use(Brush brush) {
        return super.use(brush).set("uLast", last ? 1f : 0f);
    }

    /** Rings have a gold of their own for the ROM's yellow; any other colour of its rings is a checkpoint's. */
    private void flash(LookKit.Program program, String name) {
        float r = frame.plainPalette[RINGS * 3], g = frame.plainPalette[RINGS * 3 + 1], b = frame.plainPalette[RINGS * 3 + 2];
        program.set(name, r, g, b, r > 0.5 && g > 0.5 && b < 0.5 ? 0 : 1);
    }
}

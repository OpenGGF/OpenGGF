package com.openggf.game.sonic2.specialstage.look.modern;

import com.openggf.game.sonic2.specialstage.look.HalfpipeCamera;
import com.openggf.game.sonic2.specialstage.look.HalfpipeFrame;
import com.openggf.game.sonic2.specialstage.look.HalfpipeLook;
import com.openggf.game.sonic2.specialstage.look.HalfpipeTarget;
import com.openggf.game.sonic2.specialstage.look.LookKit;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.function.Consumer;

import static com.openggf.game.sonic2.specialstage.look.HalfpipeFrame.PIPE;
import static com.openggf.game.sonic2.specialstage.look.HalfpipeFrame.RINGS;
import static com.openggf.game.sonic2.specialstage.look.HalfpipeFrame.STRIPE;
import static com.openggf.game.sonic2.specialstage.look.HalfpipeFrame.YELLOW;
import static com.openggf.platform.gl.GL.*;

/** What every part of the picture shares: the frame, where it is counted from, and the ways to lay things over each other. */
final class Scene implements AutoCloseable {
    /** How much track there is, in pictures behind and ahead of the camera, and into how many rows each is cut. */
    static final int BEHIND = 1, AHEAD = 32, PER_PICTURE = 4;
    /** From here on the track comes out of the night: it is drawn over the sky, and clearer the nearer it is. */
    static final int LAST = 25;

    final Path path = new Path(BEHIND + 1, AHEAD + 4);
    final LookKit.Screen screen = new LookKit.Screen();
    HalfpipeFrame frame;
    HalfpipeTarget target;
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

    /** The steps that make every part of the look, and those of {@link #rehearse}, which come after all of them. */
    final Queue<HalfpipeLook.Step> making;
    final List<HalfpipeLook.Step> rehearsing = new ArrayList<>();
    private final LookKit.Canvas aside;

    private final List<Brush> brushes = new ArrayList<>();
    private final int[] shared = new int[3];

    private final String[] without;

    /** @param without what the shaders are to leave out, for tests of speed */
    Scene(Queue<HalfpipeLook.Step> making, int samples, String... without) {
        this.making = making;
        this.without = without;
        aside = new LookKit.Canvas(samples);
    }

    /** A program of the scene, closed with it. */
    Brush brush(String vertex, String fragment) {
        Brush brush = new Brush(vertex, fragment, without);
        brushes.add(brush);
        making.addAll(brush.steps());
        return brush;
    }

    /** A program that keeps to itself. Whoever takes it closes it. */
    void program(String vertex, String fragment, Consumer<LookKit.Program> taker) {
        making.addAll(LookKit.Program.inSteps(vertex, fragment, taker));
    }

    /**
     * A driver may finish a program only when it first draws. So everything draws once beforehand, aside, at no size
     * and the way it does later.
     */
    void rehearse(boolean solid, Runnable draw) {
        rehearsing.add(() -> {
            aside.begin(16, 16);
            glEnable(GL_DEPTH_TEST);
            if (solid) solid();
            else clear();
            draw.run();
        });
    }

    void rehearse(boolean solid, Brush brush, Runnable draw) {
        rehearse(solid, () -> {
            brush.program.use();
            draw.run();
        });
    }

    void begin(HalfpipeFrame newFrame, HalfpipeTarget newTarget) {
        frame = newFrame;
        target = newTarget;
        base = Math.floor(frame.s * PER_PICTURE) / PER_PICTURE;
        widen = target.logicalWidth / 224.0 * target.height / target.width;
        path.update(frame, target, base);
        for (Brush each : brushes) each.told = false;
    }

    /** The textures that belong to the whole scene: the sky's colours, the noise, and the sky as it is seen through glass. */
    void share(int skyRamp, int noise, int beyond) {
        shared[0] = skyRamp;
        shared[1] = noise;
        shared[2] = beyond;
        for (int i = 0; i < shared.length; i++) {
            glActiveTexture(GL_TEXTURE0 + 1 + i);
            glBindTexture(GL_TEXTURE_2D, shared[i]);
        }
    }

    LookKit.Program use(Brush brush) {
        LookKit.Program program = brush.program.use();
        path.bind();
        if (brush.asksLast) program.set("uLast", last ? 1f : 0f);
        if (brush.told) return program;
        brush.told = true;
        for (String name : brush.asks) {
            switch (name) {
                case "uTrackRange" -> program.set(name, path.first, Path.FINE, path.samples - 1);
                case "uViewProjection" -> program.matrix(name, path.viewProjection);
                case "uRight" -> along(program, name, frame.camera.right);
                case "uUp" -> along(program, name, frame.camera.up);
                case "uForward" -> along(program, name, frame.camera.forward);
                case "uNow" -> program.set(name, (float) (frame.s - base));
                case "uEnd" -> program.set(name, (float) (frame.s - base + AHEAD - 0.3));
                case "uTime" -> program.set(name, (float) frame.time);
                case "uLens2" -> program.set(name, (float) (widen * HalfpipeCamera.FOCAL / (target.logicalWidth / 2)), (float) (HalfpipeCamera.FOCAL / 112));
                case "uWave" -> program.set(name, (float) wave, (float) waveLight);
                case "uFlash" -> flash(program, name);
                case "uPipe0" -> program.colour(name, frame, PIPE[0]);
                case "uPipe1" -> program.colour(name, frame, PIPE[1]);
                case "uPipe2" -> program.colour(name, frame, PIPE[2]);
                case "uStripe0" -> program.colour(name, frame, STRIPE[0]);
                case "uStripe1" -> program.colour(name, frame, STRIPE[1]);
                case "uStripe2" -> program.colour(name, frame, STRIPE[2]);
                case "uYellow" -> program.colour(name, frame, YELLOW);
                default -> throw new IllegalStateException(name);
            }
        }
        return program;
    }

    private static void along(LookKit.Program program, String name, double[] way) {
        program.set(name, (float) way[0], (float) way[1], (float) way[2]);
    }

    /** Rings have a gold of their own for the ROM's yellow; any other colour of its rings is a checkpoint's. */
    private void flash(LookKit.Program program, String name) {
        float r = frame.plainPalette[RINGS * 3], g = frame.plainPalette[RINGS * 3 + 1], b = frame.plainPalette[RINGS * 3 + 2];
        program.set(name, r, g, b, r > 0.5 && g > 0.5 && b < 0.5 ? 0 : 1);
    }

    void solid() {
        glDisable(GL_BLEND);
        glDepthMask(true);
    }

    /** Colours arrive already multiplied by how much they hide; what glows underneath goes on glowing. */
    void clear() {
        glEnable(GL_BLEND);
        glBlendFuncSeparate(GL_ONE, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE_MINUS_SRC_ALPHA);
        glDepthMask(false);
    }

    @Override public void close() {
        for (Brush each : brushes) each.close();
        path.close();
        screen.close();
        aside.close();
    }
}

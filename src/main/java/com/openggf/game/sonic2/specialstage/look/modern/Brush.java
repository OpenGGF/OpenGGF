package com.openggf.game.sonic2.specialstage.look.modern;

import com.openggf.game.sonic2.specialstage.look.HalfpipeLook;
import com.openggf.game.sonic2.specialstage.look.LookKit;

import java.util.Arrays;
import java.util.List;

import static com.openggf.platform.gl.GL.*;

/**
 * One of the scene's programs. The scene has much to tell that is the same for all of them; each is told once
 * a picture, and only what its shaders ask for. The {@link #steps} that make it have to come first.
 */
final class Brush implements AutoCloseable {
    private static final String[] SHARED = {"uTrackRange", "uViewProjection", "uRight", "uUp", "uForward", "uNow", "uEnd", "uTime", "uLens2",
            "uWave", "uFlash", "uPipe0", "uPipe1", "uPipe2", "uStripe0", "uStripe1", "uStripe2", "uYellow"};

    private final String vertex, fragment;
    private final String[] defined;
    LookKit.Program program;
    String[] asks;
    boolean asksLast;
    /** Whether it has been told for this picture. */
    boolean told;

    /** Names of files in {@code modern/}. */
    Brush(String vertex, String fragment, String... defined) {
        this.vertex = vertex;
        this.fragment = fragment;
        this.defined = defined;
    }

    List<HalfpipeLook.Step> steps() {
        return LookKit.Program.inSteps("modern/" + vertex + ".vert", "modern/" + fragment + ".frag", this::take, defined);
    }

    private void take(LookKit.Program made) {
        program = made;
        program.use().set("uPath", 0).set("uSkyRamp", 1).set("uNoise", 2).set("uBeyond", 3);
        int id = glGetInteger(GL_CURRENT_PROGRAM);
        asks = Arrays.stream(SHARED).filter(each -> glGetUniformLocation(id, each) >= 0).toArray(String[]::new);
        asksLast = glGetUniformLocation(id, "uLast") >= 0;
    }

    @Override public void close() {
        program.close();
    }
}

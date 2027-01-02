package com.openggf.game.sonic2.specialstage.look.modern;

import com.openggf.game.specialstage.look.LookKit;

import java.io.IOException;
import java.util.Arrays;

import static com.openggf.platform.gl.GL.*;

/**
 * One of the scene's programs. The scene has much to tell that is the same for all of them; each is told once
 * a picture, and only what its shaders ask for.
 */
final class Brush implements AutoCloseable {
    private static final String[] SHARED = {"uTrackRange", "uViewProjection", "uRight", "uUp", "uForward", "uNow", "uEnd", "uTime", "uLens2",
            "uWave", "uFlash", "uPipe0", "uPipe1", "uPipe2", "uStripe0", "uStripe1", "uStripe2", "uYellow"};

    final LookKit.Program program;
    final String[] asks;
    final boolean asksLast;
    /** Whether it has been told for this picture. */
    boolean told;

    /** Names of files in {@code modern/}. */
    Brush(String vertex, String fragment) throws IOException {
        program = new LookKit.Program("modern/" + vertex + ".vert", "modern/" + fragment + ".frag");
        program.use().set("uPath", 0).set("uSkyRamp", 1).set("uNoise", 2).set("uBeyond", 3);
        int id = glGetInteger(GL_CURRENT_PROGRAM);
        asks = Arrays.stream(SHARED).filter(each -> glGetUniformLocation(id, each) >= 0).toArray(String[]::new);
        asksLast = glGetUniformLocation(id, "uLast") >= 0;
    }

    @Override public void close() {
        program.close();
    }
}

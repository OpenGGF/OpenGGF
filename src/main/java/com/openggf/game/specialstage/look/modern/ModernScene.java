package com.openggf.game.specialstage.look.modern;

import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookPace;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.StageLook;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.function.Consumer;

import static com.openggf.platform.gl.GL.*;

/** Draw calls, offscreen first draws and the blend modes shared by Modern displays. */
public class ModernScene implements AutoCloseable {
    public final LookKit.Screen screen = new LookKit.Screen();
    /** The steps that make every part of the look, and those of {@link #rehearse}, which come after all of them. */
    public final Queue<StageLook.Step> making;
    public final List<StageLook.Step> rehearsing = new ArrayList<>();
    private final LookKit.Canvas aside;

    public ModernScene(Queue<StageLook.Step> making, int samples) {
        this.making = making;
        aside = new LookKit.Canvas(samples);
    }

    /** A program that keeps to itself. Whoever takes it closes it. */
    public void program(String vertex, String fragment, Consumer<LookKit.Program> taker) {
        making.addAll(LookKit.Program.inSteps(vertex, fragment, taker));
    }

    /**
     * A driver may finish a program only when it first draws. So everything draws once beforehand, aside, at no size
     * and the way it does later.
     */
    public void rehearse(boolean solid, Runnable draw) {
        rehearsing.add(() -> {
            aside.begin(16, 16);
            glEnable(GL_DEPTH_TEST);
            if (solid) solid();
            else clear();
            draw.run();
        });
    }

    public void time(LookPace pace, LookTarget target, Runnable draw) {
        glFinish();
        long begun = System.nanoTime();
        draw.run();
        glFinish();
        pace.took((System.nanoTime() - begun) / 1e9, (double) target.width * target.height);
    }

    public void solid() {
        glDisable(GL_BLEND);
        glDepthMask(true);
    }

    /** Colours arrive already multiplied by how much they hide; what glows underneath goes on glowing. */
    public void clear() {
        glEnable(GL_BLEND);
        glBlendFuncSeparate(GL_ONE, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE_MINUS_SRC_ALPHA);
        glDepthMask(false);
    }

    @Override public void close() {
        screen.close();
        aside.close();
    }
}

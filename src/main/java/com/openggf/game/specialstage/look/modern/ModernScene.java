package com.openggf.game.specialstage.look.modern;

import com.openggf.game.specialstage.look.LookKit;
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
    private final LookKit.Canvas aside = new LookKit.Canvas(true);

    public ModernScene(Queue<StageLook.Step> making) {
        this.making = making;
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
            aside.begin(16, 16, LookKit.samples(false));
            glEnable(GL_DEPTH_TEST);
            if (solid) solid();
            else clear();
            draw.run();
        });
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

package com.openggf.game.specialstage.look.modern;

import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.StageLook;

import java.util.ArrayList;
import java.util.List;

import static com.openggf.platform.gl.GL.*;

/** Draw calls, offscreen first draws and the blend modes shared by Modern displays. */
public class ModernScene implements AutoCloseable {
    public final LookKit.Screen screen = new LookKit.Screen();
    public final List<Runnable> rehearsals = new ArrayList<>();
    private final LookKit.Canvas aside = new LookKit.Canvas(true);

    /** Everything draws once beforehand, aside, at no size and the way it does later. */
    public void rehearse(boolean solid, Runnable draw) {
        rehearsals.add(() -> {
            aside.begin(16, 16, LookKit.samples(false));
            glEnable(GL_DEPTH_TEST);
            if (solid) solid();
            else clear();
            draw.run();
        });
    }

    /** See {@link StageLook#rehearse}. */
    public void rehearse() {
        rehearsals.forEach(Runnable::run);
        aside.close();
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

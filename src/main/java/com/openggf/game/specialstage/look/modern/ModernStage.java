package com.openggf.game.specialstage.look.modern;

import com.openggf.game.specialstage.look.LookArt;
import com.openggf.game.specialstage.look.LookFrame;
import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.StageLook;

import java.io.IOException;

import static com.openggf.platform.gl.GL.*;

/**
 * A Modern display, and the order of its picture, which is the same in every game. The scene is drawn once with smooth
 * edges. What shines goes into the picture's alpha, which then makes the glow around it. Counters and messages follow on
 * the finished picture, as sharp as the screen.
 */
public abstract class ModernStage<F extends LookFrame, S extends ModernScene<F>> implements StageLook<F> {
    protected S scene;
    protected Actors actors;
    protected F frame;
    /** The scene's own picture. See {@link ModernScene#target}. */
    protected LookTarget target;
    private Glow glow;

    protected abstract S newScene(LookArt art) throws IOException;

    /** Make everything else that the picture needs, for the scene to keep. */
    protected abstract void furnish(LookArt art) throws IOException;

    /** Palette entry of the ground, which throws some of its colour up at whoever stands on it. */
    protected abstract int ground();

    /** Find out what this picture shows, and {@link Actors#want} everybody in it. */
    protected abstract void gather();

    /** Draw what the scene reads, such as a small picture of the sky. */
    protected void prepare() { }

    /** Whether something here is so thin that even a phone must smooth it. */
    protected boolean thin() {
        return false;
    }

    /** Draw the scene. It begins {@link ModernScene#solid}, with an empty depth buffer. */
    protected abstract void paint();

    /** Counters and messages, straight onto the screen. */
    protected abstract void write(LookTarget screen);

    @Override public final void open(LookArt art) throws IOException {
        scene = newScene(art);
        glow = scene.keep(new Glow(scene));
        actors = scene.keep(new Actors(scene));
        furnish(art);
    }

    @Override public final void rehearse() {
        scene.rehearse();
    }

    @Override public void draw(F newFrame, LookTarget screen) {
        frame = newFrame;
        target = screen.scene();
        scene.begin(frame, target);
        actors.begin(frame, target, screen.height, ground());
        gather();
        actors.paint();
        prepare();
        scene.solid();
        glow.begin(target, LookKit.samples(thin()));
        glEnable(GL_DEPTH_TEST);
        glBlendEquationSeparate(GL_FUNC_ADD, GL_FUNC_ADD);
        paint();
        scene.solid();
        glDisable(GL_DEPTH_TEST);
        glow.finish(frame, target, screen);
        write(screen);
    }

    @Override public final void close() {
        scene.close();
    }
}

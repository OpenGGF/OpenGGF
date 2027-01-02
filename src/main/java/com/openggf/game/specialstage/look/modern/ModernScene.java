package com.openggf.game.specialstage.look.modern;

import com.openggf.game.specialstage.look.LookFrame;
import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookState;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.StageLook;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.openggf.platform.gl.GL.*;

/**
 * What every part of a Modern picture shares: the frame, the camera, the programs with all that they ask about the two,
 * and the ways to lay things over each other. Places are counted from the camera's eye.
 *
 * <p>A game adds its own facts and textures in its constructor, before it makes the first {@link #brush}.</p>
 */
public abstract class ModernScene<F extends LookFrame> extends LookKit.Keeper {
    /** Something that holds for a whole picture and that many shaders ask for. */
    protected interface Fact {
        void tell(LookKit.Program program, String name);
    }

    /** From this one on, the texture units belong to the whole scene. Those before it are for whoever draws. */
    private static final int SHARED = 3;

    public final LookKit.Screen screen = keep(new LookKit.Screen());
    public F frame;
    /** The scene's own picture. A slower device draws it smaller than the screen. */
    public LookTarget target;
    public final float[] viewProjection = new float[16];
    /** The camera's axes. */
    public final double[] right = {1, 0, 0}, up = {0, 1, 0}, forward = {0, 0, -1};
    /** Clip space per unit at distance 1, for what is to be round on the screen. */
    protected double lensWide, lensHigh;

    private final LookKit.Canvas aside = keep(new LookKit.Canvas(true));
    private final Map<String, Fact> facts = new LinkedHashMap<>();
    private final List<String> shared = new ArrayList<>();
    private final int[] textures = new int[LookState.UNITS - SHARED];
    private final List<Brush> brushes = new ArrayList<>();
    private final List<Runnable> rehearsals = new ArrayList<>();

    protected ModernScene() {
        fact("uViewProjection", (program, name) -> program.matrix(name, viewProjection));
        fact("uRight", (program, name) -> program.vector(name, right));
        fact("uUp", (program, name) -> program.vector(name, up));
        fact("uForward", (program, name) -> program.vector(name, forward));
        fact("uLens2", (program, name) -> program.set(name, (float) lensWide, (float) lensHigh));
        fact("uTime", (program, name) -> program.set(name, (float) frame.time));
    }

    protected final void fact(String name, Fact fact) {
        facts.put(name, fact);
    }

    /** A colour of the ROM's palette. */
    protected final void colour(String name, int entry) {
        fact(name, (program, its) -> program.colour(its, frame, entry));
    }

    /** A texture that every shader finds under this name. Returns its place for {@link #share}. */
    protected final int texture(String name, int texture) {
        textures[shared.size()] = texture;
        shared.add(name);
        return shared.size() - 1;
    }

    /** From now on there is another texture in that place. */
    protected final void share(int place, int texture) {
        textures[place] = texture;
        glActiveTexture(GL_TEXTURE0 + SHARED + place);
        glBindTexture(GL_TEXTURE_2D, texture);
    }

    /** Paths and names as in {@link LookKit.Program}. */
    public final Brush brush(String vertex, String fragment, String... defined) throws IOException {
        Brush brush = keep(new Brush(vertex, fragment, facts, defined));
        brush.program.use();
        for (int i = 0; i < shared.size(); i++) brush.program.set(shared.get(i), SHARED + i);
        brushes.add(brush);
        return brush;
    }

    /** Make it the current program. */
    public LookKit.Program use(Brush brush) {
        return brush.use();
    }

    /** Start a picture. A game works out its camera here. */
    public void begin(F newFrame, LookTarget newTarget) {
        frame = newFrame;
        target = newTarget;
        brushes.forEach(Brush::forget);
        for (int i = 0; i < shared.size(); i++) share(i, textures[i]);
    }

    /** Everything draws once beforehand, aside, at no size and the way it does later. See {@link StageLook#rehearse}. */
    public final void rehearse(boolean solid, Runnable draw) {
        rehearse(() -> {
            aside.begin(16, 16, LookKit.samples(false));
            glEnable(GL_DEPTH_TEST);
            if (solid) solid();
            else clear();
            draw.run();
        });
    }

    public final void rehearse(boolean solid, Brush brush, Runnable draw) {
        rehearse(solid, () -> {
            brush.program.use();
            draw.run();
        });
    }

    final void rehearse(Runnable draw) {
        rehearsals.add(draw);
    }

    final void rehearse() {
        rehearsals.forEach(Runnable::run);
        aside.close();
    }

    public final void solid() {
        glDisable(GL_BLEND);
        glDepthMask(true);
    }

    /** Colours arrive already multiplied by how much they hide; what glows underneath goes on glowing. */
    public final void clear() {
        glEnable(GL_BLEND);
        glBlendFuncSeparate(GL_ONE, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE_MINUS_SRC_ALPHA);
        glDepthMask(false);
    }
}

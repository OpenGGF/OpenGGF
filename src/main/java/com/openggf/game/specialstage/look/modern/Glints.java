package com.openggf.game.specialstage.look.modern;

import java.io.IOException;

import static com.openggf.platform.gl.GL.GL_TRIANGLE_STRIP;

/** Draws {@link Sparks}. {@link Sparks#FIRE} needs the scene to share {@link Noise} as {@code uNoise}. */
public final class Glints {
    private final ModernScene<?> scene;
    private final Brush brush;
    private final Copies copies;

    /** @param room for about twice as many as there ever are at once */
    public Glints(ModernScene<?> scene, int room) throws IOException {
        this.scene = scene;
        brush = scene.brush("modern/glint.vert", "modern/glint.frag");
        copies = scene.keep(new Copies(new int[0], new float[0], new int[] {4, 4, 4, 1}, room));
        scene.rehearse(false, brush, () -> copies.rehearse(GL_TRIANGLE_STRIP));
    }

    public void draw(Floats some) {
        if (some.empty()) return;
        scene.clear();
        scene.use(brush);
        copies.of(some).draw(GL_TRIANGLE_STRIP);
    }
}

package com.openggf.game.specialstage.look.modern;

import com.openggf.game.specialstage.look.LookKit;

import java.io.IOException;

import static com.openggf.platform.gl.GL.GL_TRIANGLE_STRIP;

/** Gold rings that stand up and are round wherever they are on the screen. */
public final class Rings {
    private final ModernScene<?> scene;
    private final Brush brush;
    private final Copies copies;
    private final Floats list = new Floats();

    /**
     * @param fragment includes {@code modern/gold.glsl}
     * @param room     for about twice as many as there ever are at once
     */
    public Rings(ModernScene<?> scene, String fragment, int room) throws IOException {
        this.scene = scene;
        brush = scene.brush("modern/ring.vert", fragment);
        copies = scene.keep(new Copies(new int[] {3, 3}, Jewels.ring(36, 12, 0.22), new int[] {4, 3}, room));
        scene.rehearse(true, brush, () -> copies.rehearse(GL_TRIANGLE_STRIP));
    }

    public void clear() {
        list.clear();
    }

    /**
     * @param turn   round its upright axis, in radians
     * @param tipped then towards us
     * @param near   it is drawn where it is, but hides what is beyond this part of its distance
     */
    public void add(double x, double y, double z, double radius, double turn, double tipped, double near) {
        list.add(x, y, z, radius, turn, tipped, near);
    }

    /** All that came since {@link #clear}, once for every inset: how much thinner their wire is, in radii. */
    public void draw(double... insets) {
        if (list.empty()) return;
        LookKit.Program program = scene.use(brush);
        copies.of(list);
        for (double inset : insets) {
            program.set("uInset", (float) inset);
            copies.draw(GL_TRIANGLE_STRIP);
        }
    }
}

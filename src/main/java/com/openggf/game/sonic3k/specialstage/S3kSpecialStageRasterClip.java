package com.openggf.game.sonic3k.specialstage;

import com.openggf.game.SpecialStageViewport;
import com.openggf.graphics.GLCommandable;

import java.util.Objects;

import static com.openggf.platform.gl.GL.GL_SCISSOR_BOX;
import static com.openggf.platform.gl.GL.GL_SCISSOR_TEST;
import static com.openggf.platform.gl.GL.GL_VIEWPORT;
import static com.openggf.platform.gl.GL.glDisable;
import static com.openggf.platform.gl.GL.glEnable;
import static com.openggf.platform.gl.GL.glGetIntegerv;
import static com.openggf.platform.gl.GL.glIsEnabled;
import static com.openggf.platform.gl.GL.glScissor;

/**
 * Destination clip for the Sonic 3 &amp; Knuckles Blue Spheres playfield: the
 * centred native H40 display ({@value SpecialStageViewport#NATIVE_WIDTH}x224).
 *
 * <p>Blue Spheres scrolls its starfield BG plane with one extra tile column and
 * row ({@code 41x29} tiles = {@code 328x232} px) so sub-tile H/V scroll never
 * leaves gaps. On the Mega Drive VDP the H40 raster ends at 320 pixels; in
 * widescreen pillarbox presentation, that extra 8-pixel column otherwise paints
 * a blue starfield strip into the right margin (and into the left margin while
 * turning with non-zero sub-tile scroll).</p>
 *
 * <p>Deferred and nested: {@link #begin()} intersects any scissor already active,
 * and {@link #end()} restores it, including on command failure or discard.</p>
 */
final class S3kSpecialStageRasterClip {
    private final int logicalWidth;
    private final int x;
    private final int[] previous = new int[4];
    private boolean enabled;
    private boolean armed;

    private final GLCommandable begin = (cameraX, cameraY, cameraWidth, cameraHeight) -> open();
    private final GLCommandable end = new GLCommandable() {
        @Override public void execute(int cameraX, int cameraY, int cameraWidth, int cameraHeight) { restore(); }
        @Override public void unwindAfterFailure(int cameraX, int cameraY, int cameraWidth, int cameraHeight) { restore(); }
        @Override public void discard() { restore(); }
    };

    S3kSpecialStageRasterClip(SpecialStageViewport viewport) {
        Objects.requireNonNull(viewport, "viewport");
        this.logicalWidth = Math.max(SpecialStageViewport.NATIVE_WIDTH, viewport.logicalWidth());
        this.x = viewport.outerOriginX();
    }

    GLCommandable begin() {
        return begin;
    }

    GLCommandable end() {
        return end;
    }

    /** Physical scissor box {@code [left, bottom, right, top]} for the centred 320px raster. */
    static int[] physicalBox(int[] actualViewport, int logicalWidth, int x) {
        int clampedLogical = Math.max(SpecialStageViewport.NATIVE_WIDTH, logicalWidth);
        double sx = actualViewport[2] / (double) clampedLogical;
        int left = actualViewport[0] + (int) Math.round(x * sx);
        int right = actualViewport[0] + (int) Math.round((x + SpecialStageViewport.NATIVE_WIDTH) * sx);
        int bottom = actualViewport[1];
        int top = actualViewport[1] + actualViewport[3];
        return new int[] {left, bottom, right, top};
    }

    private void open() {
        int[] actualViewport = new int[4];
        glGetIntegerv(GL_VIEWPORT, actualViewport);
        glGetIntegerv(GL_SCISSOR_BOX, previous);
        enabled = glIsEnabled(GL_SCISSOR_TEST);
        armed = true;
        int[] box = physicalBox(actualViewport, logicalWidth, x);
        int left = box[0], bottom = box[1], right = box[2], top = box[3];
        if (enabled) {
            left = Math.max(left, previous[0]);
            right = Math.min(right, previous[0] + previous[2]);
            bottom = Math.max(bottom, previous[1]);
            top = Math.min(top, previous[1] + previous[3]);
        }
        glScissor(left, bottom, Math.max(0, right - left), Math.max(0, top - bottom));
        glEnable(GL_SCISSOR_TEST);
    }

    private void restore() {
        if (!armed) return;
        glScissor(previous[0], previous[1], previous[2], previous[3]);
        if (enabled) glEnable(GL_SCISSOR_TEST); else glDisable(GL_SCISSOR_TEST);
        armed = false;
    }
}

package com.openggf.game.sonic2.specialstage.look;

import java.io.IOException;
import java.util.List;

/**
 * One way of drawing the Sonic 2 half-pipe.
 *
 * <p>A look only draws. The stage, its timing, input, collisions, replays and rewinds never see
 * it, so any look can replace any other in the middle of a stage.</p>
 *
 * <p>All calls come with the GL context current. The host saves and restores the engine's GL
 * state around each one, so a look may change what it likes. It must run on OpenGL ES 3.0 as
 * well as on desktop GL, through {@code com.openggf.platform.gl.GL}. Shader files carry no
 * {@code #version} line; the loader adds it.</p>
 *
 * <p>No Sega art may ship with the engine. Pictures come from {@link HalfpipeArt}, which reads
 * the player's own ROM; everything else must be geometry, shader code or original artwork.</p>
 */
public interface HalfpipeLook {
    /**
     * What creates the shaders, meshes and textures. Every step runs once, in this order, before the first picture.
     * When a player changes the display in the middle of a stage they are spread over many pictures, and the game must
     * not stop for any of them: one step makes one shader program, or takes no longer than that.
     */
    List<Step> open(HalfpipeArt art);

    interface Step {
        void run() throws IOException;
    }

    /**
     * Draw one picture covering the whole target. On entry the target's framebuffer and viewport
     * are bound, blending, depth test, culling and scissor are off, and colour and depth writes
     * are on. The target has no depth buffer you may rely on.
     */
    void draw(HalfpipeFrame frame, HalfpipeTarget target);

    /** Delete everything that the steps and {@link #draw} created. Every step has run by then. */
    void close();
}

package com.openggf.game.specialstage.look;

import java.io.IOException;

/**
 * One way of drawing a special stage from pictures of type {@code F}.
 *
 * <p>A look only draws. The stage, its timing, input, collisions, replays and rewinds never see
 * it, so any look can replace any other in the middle of a stage.</p>
 *
 * <p>All calls come with the GL context current. The host saves and restores the engine's GL
 * state around each one, so a look may change what it likes. It must run on OpenGL ES 3.0 as
 * well as on desktop GL, through {@code com.openggf.platform.gl.GL}. Shader files carry no
 * {@code #version} line; the loader adds it.</p>
 *
 * <p>No Sega art may ship with the engine. Pictures come from {@link LookArt}, which reads
 * the player's own ROM; everything else must be geometry, shader code or original artwork.</p>
 */
public interface StageLook<F extends LookFrame> {
    /**
     * Create the shaders, meshes and textures. When a player changes the display in the middle of a stage, a thread of
     * its own does this while the display before goes on. So this may read nothing that the game changes, and it must
     * leave no framebuffer behind, for that would work only on the thread that made it.
     */
    void open(LookArt art) throws IOException;

    /**
     * Draw with everything once where nobody sees it, and leave no framebuffer behind. A driver may finish a program only
     * when it first draws, so the thread that has opened a look on the side does this next.
     */
    default void rehearse() { }

    /**
     * Draw one picture covering the whole target. On entry the target's framebuffer and viewport
     * are bound, blending, depth test, culling and scissor are off, and colour and depth writes
     * are on. The target has no depth buffer you may rely on.
     */
    void draw(F frame, LookTarget target);

    /** Delete everything that the other three created. */
    void close();
}

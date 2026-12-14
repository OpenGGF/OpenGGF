package com.openggf.level.render;

import com.openggf.game.mutators.TransientMutatorPolicySource.Entry;
import com.openggf.graphics.GLCommandable;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternRenderCommand;
import com.openggf.graphics.ShaderProgram;
import com.openggf.level.Chunk;
import com.openggf.level.objects.HudProfileAccess;
import com.openggf.mods.mutators.ScenePresentationPolicy;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.List;
import org.lwjgl.BufferUtils;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL12.GL_BGRA;
import static org.lwjgl.opengl.GL12.GL_UNSIGNED_INT_8_8_8_8_REV;
import static org.lwjgl.opengl.GL13.*;
import static org.lwjgl.opengl.GL14.*;
import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL21.GL_PIXEL_UNPACK_BUFFER;
import static org.lwjgl.opengl.GL21.GL_PIXEL_UNPACK_BUFFER_BINDING;
import static org.lwjgl.opengl.GL30.*;

/** Private world composition. Terrain filtering finishes before the sprite pass; HUD is outside it. */
public final class ScenePresentationPass {
    private ShaderProgram shader;
    private int vao, worldFbo, worldTexture, terrainFbo, terrainTexture, sceneryTexture;
    private int width, height;
    private int retainedTerrainTexture, retainedWidth, retainedHeight;
    private int floorTexture, floorPhase;
    private int skyFbo;
    private int actorTexture;
    private IntBuffer actorUpload, floorUpload;
    private ZonePictureSource.Picture floorSource;
    // Match LineRate in shader_scene_presentation.frag. The normal logical
    // height is 224. A taller offscreen surface repeats the last supported row.
    private static final int LINE_RATE_CAPACITY = 240;
    private float[] parallax;
    private int[] previousLines;
    private int previousX;

    /** Immutable draw input. Resolving or drawing it never advances the presentation clock. */
    public record Frame(boolean negative, boolean mirrorX, boolean mirrorY, float scaleX, float scaleY,
                        float shakeX, float shakeY, float anchorX, float anchorY,
                        int outline, int sceneryIndex) {
        public static Frame stock(float anchorX, float anchorY) {
            return new Frame(false, false, false, 1, 1, 0, 0, anchorX, anchorY, -1, -1);
        }
        public boolean active() {
            return negative || mirrorX || mirrorY || scaleX != 1 || scaleY != 1
                    || shakeX != 0 || shakeY != 0 || outline >= 0 || sceneryIndex >= 0;
        }
        public Frame withoutScenery() {
            return new Frame(negative, mirrorX, mirrorY, scaleX, scaleY, shakeX, shakeY,
                    anchorX, anchorY, outline, -1);
        }
        /** Inverse picture transform, in logical top-left coordinates, also used by pixel tests. */
        public float[] source(float x, float y, int logicalWidth, int logicalHeight) {
            x = (x - shakeX - anchorX) / scaleX + anchorX;
            y = (y - shakeY - anchorY) / scaleY + anchorY;
            return new float[]{mirrorX ? logicalWidth - x : x, mirrorY ? logicalHeight - y : y};
        }
    }

    /** Already resolved input intent; the render pass neither reads nor remaps controllers. */
    public record Input(boolean horizontal, boolean vertical, boolean action) { }

    public static Frame resolve(List<Entry> entries, Input input, float anchorX, float anchorY) {
        boolean negative = false, mirrorX = false, mirrorY = false;
        float sx = 1, sy = 1, shakeX = 0, shakeY = 0;
        int outline = -1, scenery = -1;
        Input resolved = input == null ? new Input(false, false, false) : input;
        for (var entry : entries) {
            if (entry.remainingPresentations() <= 0 || !(entry.policy() instanceof ScenePresentationPolicy policy)) continue;
            double phase = Math.floorMod(entry.agePresentations(), policy.periodPresentations())
                    * (Math.PI * 2 / policy.periodPresentations());
            float amount = policy.magnitude() * .01f;
            switch (policy.mode()) {
                case NEGATIVE -> negative = !negative;
                case MIRROR_HORIZONTAL -> mirrorX = !mirrorX;
                case MIRROR_VERTICAL -> mirrorY = !mirrorY;
                case SHAKE -> {
                    shakeX += (float) Math.sin(phase * 7) * policy.magnitude();
                    shakeY += (float) Math.sin(phase * 11) * policy.magnitude();
                }
                case ZOOM -> {
                    float zoom = 1 + (float) Math.sin(phase) * amount;
                    sx *= zoom; sy *= zoom;
                }
                case INPUT_SQUASH -> {
                    float deformation = resolved.horizontal() == resolved.vertical() ? 0
                            : resolved.horizontal() ? amount : -amount;
                    if (resolved.action()) deformation = -amount;
                    sx *= 1 + deformation; sy *= 1 - deformation;
                }
                case OUTLINE -> outline = Math.max(outline, policy.magnitude());
                case SCENERY -> scenery = policy.sceneryIndex();
            }
        }
        return new Frame(negative, mirrorX, mirrorY, clamp(sx, .92f, 1.08f), clamp(sy, .92f, 1.08f),
                clamp(shakeX, -6, 6), clamp(shakeY, -6, 6), anchorX, anchorY, outline, scenery);
    }

    private static float clamp(float value, float low, float high) { return Math.max(low, Math.min(high, value)); }

    /** One queued world's immutable routing; native producers are captured at submission time. */
    public Scope open(GraphicsManager graphics, Frame frame, ZonePictureSource.Picture scenery,
                      int logicalWidth, int logicalHeight) {
        return new Scope(graphics, frame, scenery, logicalWidth, logicalHeight);
    }

    private static GLCommandable guardedCommand(Runnable action, Runnable abort) {
        return new GLCommandable() {
            // Both GraphicsManager queues unwind the failed command too,
            // and keep any cleanup failures suppressed on the first error.
            @Override public void execute(int cx, int cy, int cw, int ch) { action.run(); }
            @Override public void discard() { abort.run(); }
        };
    }

    public final class Scope {
        private final GraphicsManager graphics;
        private final Frame frame;
        private final ZonePictureSource.Picture scenery;
        private final int logicalWidth, logicalHeight;
        private State saved;
        private boolean terrainOpen;
        private Scope(GraphicsManager graphics, Frame frame, ZonePictureSource.Picture scenery,
                      int logicalWidth, int logicalHeight) {
            this.graphics = graphics; this.frame = frame; this.scenery = scenery;
            this.logicalWidth = logicalWidth; this.logicalHeight = logicalHeight;
        }
        public GLCommandable beginCommand() { return command(this::begin); }
        public GLCommandable beginTerrainCommand() { return command(this::beginTerrain); }
        public GLCommandable endTerrainCommand() { return command(this::endTerrain); }
        public GLCommandable endCommand() { return command(this::end); }
        private GLCommandable command(Runnable action) {
            return guardedCommand(action, this::abort);
        }
        private void begin() {
            saved = new State(graphics);
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
            ensureResources(saved.viewport[2], saved.viewport[3]);
            glDisable(GL_SCISSOR_TEST);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, saved.drawFbo);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, worldFbo);
            glBlitFramebuffer(saved.viewport[0], saved.viewport[1], saved.viewport[0] + width,
                    saved.viewport[1] + height, 0, 0, width, height, GL_COLOR_BUFFER_BIT, GL_NEAREST);
            glBindFramebuffer(GL_FRAMEBUFFER, worldFbo);
            glViewport(0, 0, width, height);
            graphics.setViewport(0, 0, width, height);
            if (scenery != null) {
                drawScenery(scenery, logicalWidth, logicalHeight, 1f);
            }
            PatternRenderCommand.resetFrameState();
        }
        private void beginTerrain() {
            if (frame.outline() < 0) {
                return;
            }
            terrainOpen = true;
            glBindFramebuffer(GL_FRAMEBUFFER, terrainFbo);
            glDisable(GL_SCISSOR_TEST);
            glClearColor(0, 0, 0, 0);
            glColorMask(true, true, true, true);
            glClear(GL_COLOR_BUFFER_BIT);
        }
        private void endTerrain() {
            if (!terrainOpen) {
                return;
            }
            terrainOpen = false;
            glBindFramebuffer(GL_FRAMEBUFFER, worldFbo);
            glViewport(0, 0, width, height);
            drawTexture(terrainTexture, Frame.stock(frame.anchorX(), frame.anchorY()), logicalWidth,
                    logicalHeight, frame.outline(), true, saved.clearColor);
        }
        private void end() {
            try {
                endTerrain();
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, saved.drawFbo);
                glViewport(saved.viewport[0], saved.viewport[1], width, height);
                drawTexture(worldTexture, frame, logicalWidth, logicalHeight, -1, false, saved.clearColor);
            } finally {
                abort();
            }
        }
        private void abort() {
            if (saved == null) {
                return;
            }

            State restore = saved;
            saved = null;
            terrainOpen = false;

            try {
                restore.restore(graphics);
            } finally {
                PatternRenderCommand.resetFrameState();
            }
        }
    }

    /** Immediate equivalent for offscreen clients; production native commands use queued scopes. */
    public void render(GraphicsManager graphics, Frame frame, ZonePictureSource.Picture scenery,
                       Runnable terrain, Runnable sprites, int cameraX, int cameraY, int logicalWidth, int logicalHeight) {
        Scope scope = open(graphics, frame, scenery, logicalWidth, logicalHeight);
        try {
            scope.begin(); scope.beginTerrain();
            graphics.executeCapturedCommands(terrain, cameraX, cameraY, logicalWidth, logicalHeight);
            scope.endTerrain();
            graphics.executeCapturedCommands(sprites, cameraX, cameraY, logicalWidth, logicalHeight);
            scope.end();
        } finally { scope.abort(); }
    }

    private void ensureResources(int newWidth, int newHeight) {
        if (newWidth < 1 || newHeight < 1) throw new IllegalArgumentException("Empty scene viewport");
        ensureShader();
        if (worldFbo != 0 && newWidth == width && newHeight == height) return;
        destroyBuffers(); width = newWidth; height = newHeight;
        try {
            worldTexture = texture(width, height); worldFbo = framebuffer(worldTexture);
            terrainTexture = texture(width, height); terrainFbo = framebuffer(terrainTexture);
            sceneryTexture = glGenTextures();
        } catch (RuntimeException | Error failure) { destroyBuffers(); throw failure; }
    }

    private void ensureShader() {
        if (shader != null) return;
        try { shader = new ShaderProgram(ShaderProgram.FULLSCREEN_VERTEX_SHADER, "shaders/shader_scene_presentation.frag"); }
        catch (IOException e) { throw new UncheckedIOException(e); }
        vao = glGenVertexArrays();
    }

    /** Prime the actual output format at hosted level start. The zero-width
     * strip discards every fragment, preserving the launch picture. */
    public void prepareRunway(GraphicsManager graphics, int width, int height) {
        if (shader != null || retainedTerrainTexture != 0 || width <= 0 || height <= 0) return;
        var saved = new State(graphics);
        int sky = 0, scratch = 0, scratchFbo = 0;
        try {
            ensureShader();
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
            sky = texture(width + 4 * Chunk.CHUNK_WIDTH, height);
            glViewport(0, 0, width, height);
            floorTexture = texture(16, 2 * height);
            actorTexture = glGenTextures();
            parallax = new float[Math.min(height, LINE_RATE_CAPACITY)];
            var blank = new ZonePictureSource.Picture(80, 80, new int[80 * 80]);
            drawTexture(sky, Frame.stock(0, 0), width, height,
                    -1, false, new float[4], 1, 0, 0, 0, height / 2, 16, blank, width / 2, height / 2);
            // The empty strip above exits before the first texture sample.
            // Exercise the visible path and a runner subimage update on an
            // isolated target while the hosted level is still launching.
            scratch = texture(width, height);
            scratchFbo = framebuffer(scratch);
            drawTexture(sky, Frame.stock(0, 0), width, height,
                    -1, false, new float[4], 1, width, 0, 0, height / 2, 16, blank, width / 2, height / 2);
            // Execute the actual capture and wipe into the isolated target.
            // The shader alone does not exercise HudScope's framebuffer
            // attachment, state save and command path on first use.
            retainedTerrainTexture = sky;
            var scope = runwayHud(graphics, width, height, null);
            scope.beginCommand().execute(0, 0, width, height);
            scope.endCommand().execute(0, 0, width, height);
            drawHud(floorTexture, sky, width, height, width / 2);
        } finally {
            retainedTerrainTexture = 0;
            if (hudTargets != null) hudTargets.release();
            hudTargets = null;
            if (scratchFbo != 0) glDeleteFramebuffers(scratchFbo);
            if (scratch != 0) glDeleteTextures(scratch);
            if (sky != 0) glDeleteTextures(sky);
            if (floorTexture != 0) glDeleteTextures(floorTexture);
            if (actorTexture != 0) glDeleteTextures(actorTexture);
            actorUpload = null;
            floorTexture = actorTexture = 0;
            parallax = null;
            saved.restore(graphics);
            PatternRenderCommand.resetFrameState();
        }
    }

    /** Copies the displayed terrain, including any background blend, before sprite submission. */
    public void retainTerrain() {
        // A cancelled cartridge approach can return to ordinary terrain
        // retention without ever transferring its sky and sprite textures.
        if (skyFbo != 0) releaseRetainedTerrain();
        int[] viewport = new int[4];
        glGetIntegerv(GL_VIEWPORT, viewport);
        if (viewport[2] <= 0 || viewport[3] <= 0) return;
        int binding = glGetInteger(GL_TEXTURE_BINDING_2D);
        int readFbo = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        if (retainedTerrainTexture == 0) retainedTerrainTexture = glGenTextures();
        glBindFramebuffer(GL_READ_FRAMEBUFFER, glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING));
        glBindTexture(GL_TEXTURE_2D, retainedTerrainTexture);
        try {
            if (retainedWidth != viewport[2] || retainedHeight != viewport[3]) {
                retainedWidth = viewport[2];
                retainedHeight = viewport[3];
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
                glCopyTexImage2D(GL_TEXTURE_2D, 0, GL_RGB8, viewport[0], viewport[1],
                        retainedWidth, retainedHeight, 0);
            } else {
                glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, viewport[0], viewport[1],
                        retainedWidth, retainedHeight);
            }
        } finally {
            glBindTexture(GL_TEXTURE_2D, binding);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, readFbo);
        }
    }

    // The source HUD holds its own palette after its level atlas goes
    // away. Clear the second target to transparent every draw. This also
    // lets pixels between incoming glyphs reveal the incoming scenery.
    private static final int HUD_WIPE = -1;
    private HudTargets hudTargets;

    private static final class HudTargets {
        final int width, height;
        int previous, current, fbo;

        HudTargets(int width, int height, HudTargets outgoing, GraphicsManager graphics) {
            this.width = width;
            this.height = height;
            try {
                previous = texture(width, height);
                current = texture(width, height);
                fbo = framebuffer(previous);
                if (outgoing != null) {
                    // A resize after publication has no source atlas to draw again.
                    // Preserve the top-aligned cells at 1:1 and clear any new margins.
                    glClear(GL_COLOR_BUFFER_BIT);
                    glBindFramebuffer(GL_READ_FRAMEBUFFER, outgoing.fbo);
                    glFramebufferTexture2D(GL_READ_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D,
                            outgoing.previous, 0);
                    int dx = HudProfileAccess.nativeOriginX(graphics, width)
                            - HudProfileAccess.nativeOriginX(graphics, outgoing.width);
                    glBlitFramebuffer(0, 0, outgoing.width, outgoing.height,
                            dx, height - outgoing.height, dx + outgoing.width, height,
                            GL_COLOR_BUFFER_BIT, GL_NEAREST);
                }
            } catch (RuntimeException | Error failure) {
                release();
                throw failure;
            }
        }

        void release() {
            if (fbo != 0) glDeleteFramebuffers(fbo);
            if (previous != 0) glDeleteTextures(previous);
            if (current != 0) glDeleteTextures(current);
        }
    }

    /** Null edge captures the outgoing HUD. A displayed edge replays it
     * through the same logical column test as the two banks. */
    public HudScope runwayHud(GraphicsManager graphics, int width, int height, Integer edge) {
        return new HudScope(graphics, width, height, edge);
    }

    public final class HudScope {
        private final GraphicsManager graphics;
        private final int logicalWidth, logicalHeight;
        private final Integer edge;
        private State saved;

        private HudScope(GraphicsManager graphics, int width, int height, Integer edge) {
            this.graphics = graphics;
            this.logicalWidth = width;
            this.logicalHeight = height;
            this.edge = edge;
        }

        public GLCommandable beginCommand() { return guardedCommand(this::begin, this::abort); }
        public GLCommandable endCommand() { return guardedCommand(this::end, this::abort); }

        private void begin() {
            if (!hasRetainedTerrain() || edge != null && hudTargets == null) return;
            saved = new State(graphics);
            ensureShader();
            glDisable(GL_SCISSOR_TEST);
            glColorMask(true, true, true, true);
            glClearColor(0, 0, 0, 0);
            if (hudTargets == null || hudTargets.width != logicalWidth || hudTargets.height != logicalHeight) {
                glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
                var old = hudTargets;
                hudTargets = new HudTargets(logicalWidth, logicalHeight, edge == null ? null : old, graphics);
                if (old != null) old.release();
            }
            glBindFramebuffer(GL_FRAMEBUFFER, hudTargets.fbo);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D,
                    edge == null ? hudTargets.previous : hudTargets.current, 0);
            glViewport(0, 0, logicalWidth, logicalHeight);
            graphics.setViewport(0, 0, logicalWidth, logicalHeight);
            glClear(GL_COLOR_BUFFER_BIT);
            PatternRenderCommand.resetFrameState();
        }

        private void end() {
            if (saved == null) return;
            try {
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, saved.drawFbo);
                glViewport(saved.viewport[0], saved.viewport[1], saved.viewport[2], saved.viewport[3]);
                drawHud(hudTargets.previous, hudTargets.current, logicalWidth, logicalHeight,
                        edge == null ? logicalWidth : edge);
            } finally {
                abort();
            }
        }

        private void abort() {
            if (saved == null) return;
            State restore = saved;
            saved = null;
            try { restore.restore(graphics); }
            finally { PatternRenderCommand.resetFrameState(); }
        }
    }

    private void drawHud(int previous, int current, int width, int height, int edge) {
        glActiveTexture(GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_2D, previous);
        drawTexture(current, Frame.stock(0, 0), width, height, -1, true, new float[4],
                1, edge, 0, 0, 0, HUD_WIPE, null, 0, 0);
    }

    /** The retained planes use the source pass's already-linked program. */
    private void takeBlendProgramFrom(ScenePresentationPass source) {
        if (source == this || shader != null || source.shader == null) return;
        shader = source.shader;
        vao = source.vao;
        source.shader = null;
        source.vao = 0;
    }

    /** Transfer the compositing program and its retained planes with the source view. */
    public void takeTerrainFrom(ScenePresentationPass source) {
        if (source == this) return;
        releaseRetainedTerrain();
        takeBlendProgramFrom(source);
        hudTargets = source.hudTargets;
        source.hudTargets = null;
        skyFbo = source.skyFbo;
        source.skyFbo = 0;
        retainedTerrainTexture = source.retainedTerrainTexture;
        retainedWidth = source.retainedWidth;
        retainedHeight = source.retainedHeight;
        source.retainedTerrainTexture = source.retainedWidth = source.retainedHeight = 0;
        floorTexture = source.floorTexture;
        actorTexture = source.actorTexture;
        actorUpload = source.actorUpload;
        source.actorUpload = null;
        source.floorUpload = null;
        source.actorTexture = 0;
        floorPhase = source.floorPhase;
        floorSource = source.floorSource;
        parallax = source.parallax;
        source.floorTexture = 0;
        source.floorSource = null;
        source.parallax = null;
    }

    public boolean hasRetainedTerrain() {
        return retainedTerrainTexture != 0;
    }

    public boolean hasRunwayStrip() {
        return shader != null && skyFbo != 0 && floorSource != null && actorTexture != 0;
    }

    public void releaseRetainedTerrain() {
        if (hudTargets != null) hudTargets.release();
        hudTargets = null;
        if (skyFbo != 0) glDeleteFramebuffers(skyFbo);
        skyFbo = 0;
        if (retainedTerrainTexture != 0) glDeleteTextures(retainedTerrainTexture);
        retainedTerrainTexture = retainedWidth = retainedHeight = 0;
        if (actorTexture != 0) glDeleteTextures(actorTexture);
        actorTexture = 0;
        actorUpload = null;
        floorUpload = null;
        if (floorTexture != 0) glDeleteTextures(floorTexture);
        floorTexture = 0;
        floorSource = null;
        previousLines = null;
        parallax = null;
    }

    public void blendPicture(GraphicsManager graphics, ZonePictureSource.Picture picture, float opacity) {
        if (opacity <= 0) return;
        var saved = new State(graphics);
        try {
            ensureShader();
            if (sceneryTexture == 0) sceneryTexture = glGenTextures();
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
            drawScenery(picture, picture.width(), picture.height(), opacity);
        } finally {
            saved.restore(graphics);
            PatternRenderCommand.resetFrameState();
        }
    }

    /**
     * The join starts beyond the right edge. Preserve the exact displayed
     * area and draw an extra four cells with the same native scroll inputs.
     * Sampling a viewport-sized colour copy alone would stretch its last texel.
     */
    private void retainSky(GraphicsManager graphics, int width, int height) {
        var saved = new State(graphics);
        try {
            int extent = width + 4 * Chunk.CHUNK_WIDTH;
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            if (skyFbo == 0 || retainedWidth != extent || retainedHeight != height) {
                releaseRetainedTerrain();
                retainedWidth = extent;
                retainedHeight = height;
                retainedTerrainTexture = texture(extent, height);
                skyFbo = framebuffer(retainedTerrainTexture);
            }
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, skyFbo);
            glDisable(GL_SCISSOR_TEST);
            glDisable(GL_DEPTH_TEST);
            glDisable(GL_STENCIL_TEST);
            glDisable(GL_CULL_FACE);
            glColorMask(true, true, true, true);
            glViewport(0, 0, extent, height);
            graphics.setViewport(0, 0, extent, height);
            // Replay onto an empty RGBA target with the same state as
            // the rear priority pass. MAX against zero copies the colour.
            // No additional shader variant, scissored draw or readback.
            glEnable(GL_BLEND);
            glBlendEquation(GL_MAX);
            glBlendFunc(GL_ONE, GL_ONE);
            glClearColor(0, 0, 0, 0);
            glClear(GL_COLOR_BUFFER_BIT);
            var background = graphics.getBackgroundRenderer();
            if (background == null) throw new IllegalStateException("Runway requires a live rear plane");
            background.renderRunwayExtension(extent);
        } finally {
            saved.restore(graphics);
            PatternRenderCommand.resetFrameState();
        }
    }

    /** Keep the sprite-free sky separate from the full-height ROM column. */
    public void retainRunway(GraphicsManager graphics, ZonePictureSource.Picture ground,
                             ZonePictureSource.Picture actor, int phase, int travel, int[] scroll, int width, int height) {
        retainSky(graphics, width, height);
        // A seeded sky is useful for the HUD pass, but cannot satisfy
        // hasRunwayStrip() or advance the parallax sample before the bank.
        if (ground == null) return;
        floorPhase = phase;
        if (floorSource != ground) {
            var saved = new State(graphics);
            try {
                ensureShader();
                if (floorTexture == 0) floorTexture = glGenTextures();
                if (actorTexture == 0) actorTexture = glGenTextures();
                glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
                glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
                glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
                glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
                boolean resize = floorSource == null || floorSource.width() != ground.width()
                        || floorSource.height() != ground.height();
                if (floorUpload == null || resize) floorUpload = BufferUtils.createIntBuffer(ground.width() * ground.height());
                uploadPicture(ground, floorTexture, floorUpload, resize);
                if (floorSource == null) {
                    parallax = new float[Math.min(height, LINE_RATE_CAPACITY)];
                    previousLines = null;
                    if (actor != null) {
                        // Populate the final runner texture against the real
                        // output before readiness. The zero edge is invisible.
                        drawTexture(retainedTerrainTexture, Frame.stock(0, 0), width, height,
                                -1, false, new float[4], 1, 0, 0, 0, height / 2,
                                ground.width(), actor, width / 2, height / 2);
                    }
                }
                floorSource = ground;
            } finally {
                saved.restore(graphics);
                PatternRenderCommand.resetFrameState();
            }
        }
        if (scroll == null) return;
        int span = travel - previousX;
        if (previousLines == null || previousLines.length != scroll.length) {
            previousLines = scroll.clone();
            previousX = travel;
        } else if (Math.floorDiv(travel, Chunk.CHUNK_WIDTH) != Math.floorDiv(previousX, Chunk.CHUNK_WIDTH)) {
            // Anchor both samples to ground crossings. Starting the interval
            // on worker completion made identical departures scroll differently.
            // A stride can overshoot the boundary. Use the actual distance to
            // convert each displayed row's low word into a scroll rate.
            for (int i = 0; i < Math.min(parallax.length, scroll.length); i++) {
                int delta = (short) (previousLines[i] - scroll[i]);
                parallax[i] = Math.clamp(delta / (float) span, 0, 1);
            }
            System.arraycopy(scroll, 0, previousLines, 0, scroll.length);
            previousX = travel;
        }
    }

    /** Draw the part of the moving ground still left of a fixed world-space edge. */
    public void drawRunway(GraphicsManager graphics, int edge, int dx, int dy, int floor, int period,
                           int logicalWidth, int logicalHeight, ZonePictureSource.Picture actor,
                           int playerX, int playerY) {
        if (retainedTerrainTexture == 0 || edge <= 0) return;
        var saved = new State(graphics);
        try {
            ensureShader();
            drawTexture(retainedTerrainTexture, Frame.stock(0, 0), logicalWidth, logicalHeight, -1,
                    false, new float[]{0, 0, 0, 1}, 1, edge, dx, dy, floor, period, actor, playerX, playerY);
        } finally {
            saved.restore(graphics);
            PatternRenderCommand.resetFrameState();
        }
    }

    public void blendRetainedTerrain(GraphicsManager graphics, float opacity) {
        if (retainedTerrainTexture == 0 || opacity <= 0) return;
        var saved = new State(graphics);
        try {
            ensureShader();
            drawTexture(retainedTerrainTexture, Frame.stock(0, 0), retainedWidth, retainedHeight, -1,
                    true, new float[]{0, 0, 0, 1}, opacity);
        } finally {
            saved.restore(graphics);
            PatternRenderCommand.resetFrameState();
        }
    }

    private static int texture(int width, int height) {
        int texture = glGenTextures();
        try {
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, texture);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null);
            return texture;
        } catch (RuntimeException | Error failure) { glDeleteTextures(texture); throw failure; }
    }

    private static int framebuffer(int texture) {
        int fbo = glGenFramebuffers();
        try {
            glBindFramebuffer(GL_FRAMEBUFFER, fbo);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
            if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
                throw new IllegalStateException("Scene presentation framebuffer is incomplete");
            return fbo;
        } catch (RuntimeException | Error failure) { glDeleteFramebuffers(fbo); throw failure; }
    }

    private void drawScenery(ZonePictureSource.Picture picture, int logicalWidth, int logicalHeight, float opacity) {
        uploadPicture(picture, sceneryTexture);
        drawTexture(sceneryTexture, Frame.stock(0, 0), logicalWidth, logicalHeight, -1, opacity < 1f,
                new float[]{0, 0, 0, 1}, opacity);
    }

    private static void uploadPicture(ZonePictureSource.Picture picture, int texture) {
        IntBuffer pixels = BufferUtils.createIntBuffer(picture.width() * picture.height());
        uploadPicture(picture, texture, pixels, true);
    }

    private static void uploadPicture(ZonePictureSource.Picture picture, int texture,
                                      IntBuffer pixels, boolean allocate) {
        pixels.clear();
        // Packed BGRA reversed reads each native int as 0xAARRGGBB. Copy
        // complete rows upside down without four byte writes per pixel.
        for (int y = picture.height() - 1; y >= 0; y--) {
            pixels.put(picture.argb(), y * picture.width(), picture.width());
        }
        pixels.flip(); glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, texture);
        if (!allocate) {
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, picture.width(), picture.height(), GL_BGRA, GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
            return;
        }
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, picture.width(), picture.height(), 0, GL_BGRA, GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
    }

    private void drawTexture(int texture, Frame frame, int logicalWidth, int logicalHeight,
                             int outline, boolean blend, float[] backdrop) {
        drawTexture(texture, frame, logicalWidth, logicalHeight, outline, blend, backdrop, 1f);
    }

    private void drawTexture(int texture, Frame frame, int logicalWidth, int logicalHeight,
                             int outline, boolean blend, float[] backdrop, float opacity) {
        drawTexture(texture, frame, logicalWidth, logicalHeight, outline, blend, backdrop, opacity, 0, 0, 0, 0, 0, null, 0, 0);
    }

    private void drawTexture(int texture, Frame frame, int logicalWidth, int logicalHeight,
                             int outline, boolean blend, float[] backdrop, float opacity,
                             int edge, int dx, int dy, int floor, int period, ZonePictureSource.Picture actor,
                             int playerX, int playerY) {
        glDisable(GL_DEPTH_TEST); glDisable(GL_STENCIL_TEST); glDisable(GL_SCISSOR_TEST); glDisable(GL_CULL_FACE);
        glColorMask(true, true, true, true);
        if (blend) {
            glEnable(GL_BLEND); glBlendEquationSeparate(GL_FUNC_ADD, GL_FUNC_ADD);
            glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE);
        } else glDisable(GL_BLEND);
        shader.use(); int program = shader.getProgramId();
        int[] viewport = new int[4]; glGetIntegerv(GL_VIEWPORT, viewport);
        glUniform4f(glGetUniformLocation(program, "Viewport"), viewport[0], viewport[1], viewport[2], viewport[3]);
        glUniform2f(glGetUniformLocation(program, "LogicalSize"), logicalWidth, logicalHeight);
        glUniform2f(glGetUniformLocation(program, "Anchor"), frame.anchorX(), frame.anchorY());
        glUniform2f(glGetUniformLocation(program, "Scale"), frame.scaleX(), frame.scaleY());
        glUniform2f(glGetUniformLocation(program, "Shake"), frame.shakeX(), frame.shakeY());
        glUniform2i(glGetUniformLocation(program, "Mirror"), frame.mirrorX() ? 1 : 0, frame.mirrorY() ? 1 : 0);
        glUniform1i(glGetUniformLocation(program, "Negative"), frame.negative() ? 1 : 0);
        glUniform1i(glGetUniformLocation(program, "Outline"), outline);
        glUniform1f(glGetUniformLocation(program, "Opacity"), opacity);
        glUniform4i(glGetUniformLocation(program, "Runway"), edge, dx, dy, floor);
        glUniform1i(glGetUniformLocation(program, "Period"), period);
        if (period == HUD_WIPE) {
            glUniform1i(glGetUniformLocation(program, "FloorImage"), 1);
        } else if (period > 0) {
            if (actor != null) {
                glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
                glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
                glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
                glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
                int size = actor.width() * actor.height();
                boolean allocate = actorUpload == null || actorUpload.capacity() != size;
                if (allocate) actorUpload = BufferUtils.createIntBuffer(size);
                uploadPicture(actor, actorTexture, actorUpload, allocate);
            }
            // Keep the sampler layout stable even after the runner has
            // emerged from behind the join. Empty bounds suppress sampling.
            glActiveTexture(GL_TEXTURE2);
            glBindTexture(GL_TEXTURE_2D, actorTexture);
            glUniform1i(glGetUniformLocation(program, "Runner"), 2);
            glUniform4i(glGetUniformLocation(program, "RunnerBounds"), playerX, playerY,
                    actor == null ? 0 : actor.width(), actor == null ? 0 : actor.height());
            glActiveTexture(GL_TEXTURE1);
            glBindTexture(GL_TEXTURE_2D, floorTexture);
            glUniform1i(glGetUniformLocation(program, "FloorImage"), 1);
            glUniform1i(glGetUniformLocation(program, "FloorPhase"), floorPhase);
            glUniform1fv(glGetUniformLocation(program, "LineRate"), parallax);
        }
        glUniform4f(glGetUniformLocation(program, "Backdrop"), backdrop[0], backdrop[1], backdrop[2], backdrop[3]);
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, texture);
        glUniform1i(glGetUniformLocation(program, "World"), 0);
        glBindVertexArray(vao); glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
        PatternRenderCommand.resetFrameState();
    }

    public void cleanup() {
        destroyBuffers();
        releaseRetainedTerrain();
        if (shader != null) {
            int program = glGetInteger(GL_CURRENT_PROGRAM), ownedProgram = shader.getProgramId();
            shader.cleanup(); shader = null;
            if (program != ownedProgram) glUseProgram(program);
        }
        if (vao != 0) { glDeleteVertexArrays(vao); vao = 0; }
    }
    private void destroyBuffers() {
        if (worldFbo != 0) glDeleteFramebuffers(worldFbo);
        if (terrainFbo != 0) glDeleteFramebuffers(terrainFbo);
        if (worldTexture != 0) glDeleteTextures(worldTexture);
        if (terrainTexture != 0) glDeleteTextures(terrainTexture);
        if (sceneryTexture != 0) glDeleteTextures(sceneryTexture);
        worldFbo = terrainFbo = worldTexture = terrainTexture = sceneryTexture = 0;
    }

    /** Captures only state this pass and its nested native producers can disturb. */
    private static final class State {
        final int drawFbo = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING),
                readFbo = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);

        final int program = glGetInteger(GL_CURRENT_PROGRAM),
                vao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        final int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE),
                arrayBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);

        final int renderbuffer = glGetInteger(GL_RENDERBUFFER_BINDING),
                unpackBuffer = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING),
                unpackAlignment = glGetInteger(GL_UNPACK_ALIGNMENT),
                unpackRowLength = glGetInteger(GL_UNPACK_ROW_LENGTH),
                unpackSkipRows = glGetInteger(GL_UNPACK_SKIP_ROWS),
                unpackSkipPixels = glGetInteger(GL_UNPACK_SKIP_PIXELS);

        final int[] viewport = new int[4],
                cachedViewport = new int[4],
                scissorBox = new int[4],
                textures = new int[7],
                textures1d = new int[7];
        final float[] clearColor = new float[4];
        final boolean[] colorMask = new boolean[4];

        final boolean blend = glIsEnabled(GL_BLEND),
                depth = glIsEnabled(GL_DEPTH_TEST),
                scissor = glIsEnabled(GL_SCISSOR_TEST),
                stencil = glIsEnabled(GL_STENCIL_TEST),
                cull = glIsEnabled(GL_CULL_FACE);
        final int srcRgb = glGetInteger(GL_BLEND_SRC_RGB),
                dstRgb = glGetInteger(GL_BLEND_DST_RGB),
                srcAlpha = glGetInteger(GL_BLEND_SRC_ALPHA),
                dstAlpha = glGetInteger(GL_BLEND_DST_ALPHA),
                eqRgb = glGetInteger(GL_BLEND_EQUATION_RGB),
                eqAlpha = glGetInteger(GL_BLEND_EQUATION_ALPHA);

        final boolean waterShader,
                underwaterBackground,
                spritePriority;

        State(GraphicsManager graphics) {
            waterShader = graphics.getWaterShaderProgram() != null
                    && graphics.getShaderProgram() == graphics.getWaterShaderProgram();
            underwaterBackground = graphics.isUseUnderwaterPaletteForBackground();
            spritePriority = graphics.isUseSpritePriorityShader();

            glGetIntegerv(GL_VIEWPORT, viewport);
            glGetIntegerv(GL_SCISSOR_BOX, scissorBox);
            glGetFloatv(GL_COLOR_CLEAR_VALUE, clearColor);
            ByteBuffer mask = BufferUtils.createByteBuffer(4);
            glGetBooleanv(GL_COLOR_WRITEMASK, mask);
            for (int i = 0; i < 4; i++) {
                colorMask[i] = mask.get(i) != 0;
            }

            cachedViewport[0] = graphics.getViewportX();
            cachedViewport[1] = graphics.getViewportY();
            cachedViewport[2] = graphics.getViewportWidth();
            cachedViewport[3] = graphics.getViewportHeight();

            for (int i = 0; i < textures.length; i++) {
                glActiveTexture(GL_TEXTURE0 + i);
                textures[i] = glGetInteger(GL_TEXTURE_BINDING_2D);
                textures1d[i] = glGetInteger(GL_TEXTURE_BINDING_1D);
            }
            glActiveTexture(activeTexture);
        }

        void restore(GraphicsManager graphics) {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, drawFbo);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, readFbo);
            glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            glScissor(scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3]);
            graphics.setViewport(cachedViewport[0], cachedViewport[1], cachedViewport[2], cachedViewport[3]);
            glClearColor(clearColor[0], clearColor[1], clearColor[2], clearColor[3]);
            glColorMask(colorMask[0], colorMask[1], colorMask[2], colorMask[3]);

            glBindVertexArray(vao);
            org.lwjgl.opengl.GL15.glBindBuffer(GL_ARRAY_BUFFER, arrayBuffer);
            glUseProgram(program);
            glBindRenderbuffer(GL_RENDERBUFFER, renderbuffer);
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpackBuffer);
            glPixelStorei(GL_UNPACK_ALIGNMENT, unpackAlignment);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, unpackRowLength);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, unpackSkipRows);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, unpackSkipPixels);

            graphics.setUseWaterShader(waterShader);
            graphics.setUseUnderwaterPaletteForBackground(underwaterBackground);
            graphics.setUseSpritePriorityShader(spritePriority);

            for (int i = 0; i < textures.length; i++) {
                glActiveTexture(GL_TEXTURE0 + i);
                glBindTexture(GL_TEXTURE_2D, textures[i]);
                glBindTexture(GL_TEXTURE_1D, textures1d[i]);
            }
            glActiveTexture(activeTexture);

            glBlendEquationSeparate(eqRgb, eqAlpha);
            glBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            enabled(GL_BLEND, blend);
            enabled(GL_DEPTH_TEST, depth);
            enabled(GL_SCISSOR_TEST, scissor);
            enabled(GL_STENCIL_TEST, stencil);
            enabled(GL_CULL_FACE, cull);
        }

        private static void enabled(int capability, boolean value) {
            if (value) {
                glEnable(capability);
            } else {
                glDisable(capability);
            }
        }
    }
}

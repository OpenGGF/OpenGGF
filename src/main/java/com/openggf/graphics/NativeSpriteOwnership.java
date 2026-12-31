package com.openggf.graphics;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.logging.Logger;

import static com.openggf.platform.gl.GL.*;

/**
 * One native SAT draw's opaque-source coverage. An opted-in host's default stencil is
 * scratch coverage. Other targets either preserve their stencil or borrow a temporary
 * attachment from {@link NativeSpriteScratch} while the queued scope executes.
 */
final class NativeSpriteOwnership implements AutoCloseable {
    private static final Logger LOGGER = Logger.getLogger(NativeSpriteOwnership.class.getName());
    private static final int GL_DEPTH = 0x1801;
    private static final int GL_OUT_OF_MEMORY = 0x505;
    private static final int GL_CONTEXT_LOST = 0x507;
    /** One line for each kind of error; a repeating one would otherwise fill the log. */
    private static final Set<Integer> earlierErrorsLogged = new HashSet<>();

    /** One contiguous source-order span; 255 remains the unclaimed stencil value. */
    record Layer<T>(int rank, boolean ghost, List<T> entries) { }

    @FunctionalInterface
    interface LayerSelection {
        void select(int rank, boolean ghost);
    }

    /** Plan completely before opening a scope or emitting any native commands. */
    static <T> List<Layer<T>> layers(List<T> frontToBack, Predicate<T> isGhost) {
        java.util.Objects.requireNonNull(frontToBack, "native layers");
        java.util.Objects.requireNonNull(isGhost, "ghost predicate");
        var ranges = ranges(frontToBack.size(), index -> isGhost.test(frontToBack.get(index)));
        if (ranges.isEmpty()) return List.of();
        var layers = new ArrayList<Layer<T>>(ranges.size());
        for (var range : ranges) {
            layers.add(new Layer<>(range.rank(), range.ghost(),
                    List.copyOf(frontToBack.subList(range.start(), range.end()))));
        }
        return List.copyOf(layers);
    }

    record Range(int rank, boolean ghost, int start, int end) { }

    static List<Range> ranges(int count, java.util.function.IntPredicate isGhost) {
        if (count == 0) return List.of();
        int start = 0;
        boolean ghost = isGhost.test(0);
        List<Range> ranges = null;
        for (int index = 1; index < count; index++) {
            boolean nextGhost = isGhost.test(index);
            if (nextGhost == ghost) continue;
            if (ranges == null) ranges = new ArrayList<>();
            addRange(ranges, ghost, start, index);
            start = index;
            ghost = nextGhost;
        }
        if (ranges == null) {
            return ghost ? List.of(new Range(0, true, 0, count)) : List.of();
        }
        addRange(ranges, ghost, start, count);
        return ranges;
    }

    private static void addRange(List<Range> ranges, boolean ghost, int start, int end) {
        if (ranges.size() >= 255)
            throw new IllegalArgumentException("Native ghost replay exceeds 255 ordered spans");
        ranges.add(new Range(ranges.size(), ghost, start, end));
    }

    /** Real spans own source coverage first; ghosts then blend back-to-front without owning it. */
    static <T> void replayLayers(List<Layer<T>> layers, LayerSelection selection, Consumer<List<T>> emitter) {
        for (Layer<T> layer : layers) if (!layer.ghost()) {
            selection.select(layer.rank(), false);
            emitter.accept(layer.entries());
        }
        for (int index = layers.size() - 1; index >= 0; index--) {
            Layer<T> layer = layers.get(index);
            if (!layer.ghost()) continue;
            selection.select(layer.rank(), true);
            emitter.accept(layer.entries().reversed());
        }
    }

    /** Deferred commands live outside the published GraphicsManager declaration. */
    static final class Commands {
        private NativeSpriteOwnership scope;
        private final java.util.function.Consumer<NativeSpriteOwnership> activate;
        final GLCommandable begin;
        final GLCommandable end = new GLCommandable() {
            @Override public void execute(int x, int y, int width, int height) { close(); }
            @Override public void discard() { close(); }
            @Override public void unwindAfterFailure(int x, int y, int width, int height) { close(); }
        };

        Commands(GraphicsManager graphics, java.util.function.Consumer<NativeSpriteOwnership> activate) {
            this(graphics, activate, false);
        }

        Commands(GraphicsManager graphics, java.util.function.Consumer<NativeSpriteOwnership> activate, boolean layered) {
            this.activate = activate;
            begin = (x, y, width, height) -> {
                if (graphics.nativeSpriteOwnershipActive()) throw new IllegalStateException("Native sprite scope already executing");
                if (graphics.getSpritePriorityShaderProgram() == null) throw new IllegalStateException("Native sprite priority shader unavailable");
                int[] viewport = graphics.ownedSceneViewport();
                if (viewport == null) viewport = graphics.nativeSpriteScratch().ownedTargetViewport();
                scope = open(graphics, layered, viewport);
                activate.accept(scope);
            };
        }

        GLCommandable layer(int rank, boolean ghost) {
            return (x, y, width, height) -> {
                if (scope == null) throw new IllegalStateException("Native sprite layer has no executing scope");
                scope.selectLayer(rank, ghost);
            };
        }

        private void close() {
            if (scope == null) return;
            try { scope.close(); }
            finally { activate.accept(null); scope = null; }
        }
    }

    private static final boolean CHECK_GL_ERRORS = NativeSpriteOwnership.class.desiredAssertionStatus();

    private final GraphicsManager graphics;
    private final boolean layered;
    private final CallerState caller;
    private final int[] viewport;
    private final NativeSpriteScratch scratch;
    private int ownedStencil;
    private int originalDepthRenderbuffer;
    private boolean attached;
    private boolean backedUp;
    private boolean contentsChanged;
    private boolean begun;
    private boolean closed;

    private NativeSpriteOwnership(GraphicsManager graphics, boolean layered, int[] hostViewport) {
        this.graphics = graphics;
        this.layered = layered;
        this.scratch = graphics.nativeSpriteScratch();
        caller = hostViewport == null ? new CallerState() : null;
        viewport = caller == null ? hostViewport : integers(GL_VIEWPORT, 4);
    }

    /** Full state capture remains the contract for standalone and foreign draws. */
    private static final class CallerState {
        private final int drawFramebuffer = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        private final int readFramebuffer = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        private final int renderbuffer = glGetInteger(GL_RENDERBUFFER_BINDING);
        private final int program = glGetInteger(GL_CURRENT_PROGRAM);
        private final int vertexArray = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        private final int arrayBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        private final int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
        private final int shadowSampler;
        private final int priorityTexture;
        private final int[] textures = new int[7];
        private final int[] scissor = integers(GL_SCISSOR_BOX, 4);
        private final boolean scissorEnabled = glIsEnabled(GL_SCISSOR_TEST);
        private final boolean stencilEnabled = glIsEnabled(GL_STENCIL_TEST);
        private final boolean depthEnabled = glIsEnabled(GL_DEPTH_TEST);
        private final boolean depthWrite = glGetBoolean(GL_DEPTH_WRITEMASK);
        private final boolean blendEnabled = glIsEnabled(GL_BLEND);
        private final int blendSrcRgb = glGetInteger(GL_BLEND_SRC_RGB);
        private final int blendDstRgb = glGetInteger(GL_BLEND_DST_RGB);
        private final int blendSrcAlpha = glGetInteger(GL_BLEND_SRC_ALPHA);
        private final int blendDstAlpha = glGetInteger(GL_BLEND_DST_ALPHA);
        private final int blendEquationRgb = glGetInteger(GL_BLEND_EQUATION_RGB);
        private final int blendEquationAlpha = glGetInteger(GL_BLEND_EQUATION_ALPHA);
        private final int clearStencil = glGetInteger(GL_STENCIL_CLEAR_VALUE);
        private final Face front = Face.capture(false);
        private final Face back = Face.capture(true);

        CallerState() {
            for (int unit = 0; unit < textures.length; unit++) {
                glActiveTexture(GL_TEXTURE0 + unit);
                textures[unit] = glGetInteger(GL_TEXTURE_BINDING_2D);
            }
            // Unit 6 is active here. OpenGL 3.3 exposes SAMPLER_BINDING through
            // the active texture unit, not the indexed query supported by newer GL.
            shadowSampler = glGetInteger(GL_SAMPLER_BINDING);
            if (driver() instanceof com.openggf.platform.gl.GlesState) {
                glActiveTexture(GL_TEXTURE0 + 15);
                priorityTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
            } else {
                priorityTexture = -1;
            }
            glActiveTexture(activeTexture);
        }
    }

    static NativeSpriteOwnership open(GraphicsManager graphics) {
        return open(graphics, false, null);
    }

    private static NativeSpriteOwnership open(GraphicsManager graphics, boolean layered, int[] hostViewport) {
        if (hostViewport == null) logEarlierErrors();
        NativeSpriteOwnership scope = new NativeSpriteOwnership(graphics, layered, hostViewport);
        try {
            scope.begin();
            return scope;
        } catch (RuntimeException | Error failure) {
            try { scope.close(); } catch (RuntimeException | Error cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
    }

    /**
     * GL keeps an error until somebody asks for it, so without this the checks below
     * blame, and stop the game for, whatever an unrelated earlier call left behind.
     * GL ignored the call that failed, so drawing can go on. Running out of memory or
     * losing the context is different: what is on the card is no longer known.
     * The limit stops a broken driver from holding the game here for ever.
     */
    private static void logEarlierErrors() {
        for (int count = 0, error; count < 8 && (error = glGetError()) != GL_NO_ERROR; count++) {
            if (error == GL_OUT_OF_MEMORY || error == GL_CONTEXT_LOST) {
                throw new IllegalStateException("before the native sprite pass: GL error 0x" + Integer.toHexString(error));
            }
            if (earlierErrorsLogged.add(error)) {
                LOGGER.warning("A graphics call before this sprite pass failed: GL error 0x"
                        + Integer.toHexString(error));
            }
        }
    }

    private void begin() {
        if (viewport[0] < 0 || viewport[1] < 0 || viewport[2] <= 0 || viewport[3] <= 0) {
            throw new IllegalStateException("Native SAT ownership requires a nonnegative, nonempty viewport");
        }
        if (caller != null) {
            int bits = stencilBits(caller.drawFramebuffer);
            if (bits != 0 && bits != 8) {
                throw new IllegalStateException("Native SAT ownership requires an 8-bit stencil image, found " + bits);
            }
            if (caller.drawFramebuffer == 0 && bits == 0) {
                throw new IllegalStateException("The native SAT default framebuffer has no stencil image");
            }
            if (caller.drawFramebuffer != 0 || !scratch.ownsDefaultStencil()) {
                preparePreservedCoverage(bits);
            }
        }
        // Drop renderer tracking without disabling attributes on the caller's VAO.
        PatternRenderCommand.resetFrameState();
        glEnable(GL_SCISSOR_TEST);
        glScissor(viewport[0], viewport[1], viewport[2], viewport[3]);
        glStencilMask(0xFF);
        glClearStencil(layered ? 255 : 0);
        contentsChanged = true;
        glClear(GL_STENCIL_BUFFER_BIT);
        if (caller != null || CHECK_GL_ERRORS) {
            requireNoError("clearing native SAT coverage");
        }
        restoreScissor();
        glEnable(GL_STENCIL_TEST);
        glStencilFunc(layered ? GL_LESS : GL_EQUAL, 0, 0xFF);
        glStencilOp(GL_KEEP, GL_KEEP, layered ? GL_REPLACE : GL_INCR);
        glDisable(GL_DEPTH_TEST);
        glDepthMask(false);
        glBlendEquationSeparate(GL_FUNC_ADD, GL_FUNC_ADD);
        begun = true;
    }

    private void preparePreservedCoverage(int bits) {
        int samples = glGetInteger(GL_SAMPLES);
        int format = bits == 0 ? GL_STENCIL_INDEX8 : stencilFormat();
        int width = viewport[2];
        int height = viewport[3];
        if (bits == 0 && glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT,
                GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE) == GL_RENDERBUFFER) {
            originalDepthRenderbuffer = glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER,
                    GL_DEPTH_ATTACHMENT, GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
            glBindRenderbuffer(GL_RENDERBUFFER, originalDepthRenderbuffer);
            width = glGetRenderbufferParameteri(GL_RENDERBUFFER, GL_RENDERBUFFER_WIDTH);
            height = glGetRenderbufferParameteri(GL_RENDERBUFFER, GL_RENDERBUFFER_HEIGHT);
            samples = glGetRenderbufferParameteri(GL_RENDERBUFFER, GL_RENDERBUFFER_SAMPLES);
            format = GL_DEPTH24_STENCIL8;
        } else if (bits == 0) {
            width = Math.addExact(viewport[0], viewport[2]);
            height = Math.addExact(viewport[1], viewport[3]);
        }
        ownedStencil = scratch.renderbuffer(format, samples, width, height);
        glDisable(GL_SCISSOR_TEST);
        if (bits == 0) {
            // Separate foreign depth and scratch stencil images are not guaranteed supported.
            // Temporarily replace renderbuffer depth with the same packed scratch image;
            // the detached foreign image is never cleared, copied, or drawn into.
            // Mark before either attachment call so begin failures restore both attachments.
            attached = true;
            if (originalDepthRenderbuffer != 0) {
                glFramebufferRenderbuffer(GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, ownedStencil);
            }
            glFramebufferRenderbuffer(GL_DRAW_FRAMEBUFFER, GL_STENCIL_ATTACHMENT, GL_RENDERBUFFER, ownedStencil);
            requireComplete(GL_DRAW_FRAMEBUFFER);
        } else {
            // Keep foreign stencil attachments and their full viewport contents intact.
            scratch.bindBackup(format == GL_STENCIL_INDEX8 ? GL_STENCIL_ATTACHMENT : GL_DEPTH_STENCIL_ATTACHMENT);
            glDrawBuffers(GL_NONE);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, scratch.backupFramebuffer());
            glReadBuffer(GL_NONE);
            requireComplete(GL_DRAW_FRAMEBUFFER);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, caller.drawFramebuffer);
            glBlitFramebuffer(viewport[0], viewport[1], viewport[0] + viewport[2], viewport[1] + viewport[3],
                    0, 0, viewport[2], viewport[3], GL_STENCIL_BUFFER_BIT, GL_NEAREST);
            requireNoError("saving native SAT stencil contents");
            backedUp = true;
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, caller.drawFramebuffer);
        }
        glBindFramebuffer(GL_READ_FRAMEBUFFER, caller.readFramebuffer);
        glBindRenderbuffer(GL_RENDERBUFFER, caller.renderbuffer);
    }

    private void selectLayer(int rank, boolean ghost) {
        if (!layered || rank < 0 || rank >= 255) throw new IllegalStateException("Invalid native sprite layer rank");
        // LESS compares the incoming rank with the frontmost opaque native rank.
        // Ghosts retain that test but can never change the native coverage image.
        glStencilFunc(GL_LESS, rank, 0xFF);
        glStencilMask(ghost ? 0 : 0xFF);
        glStencilOp(GL_KEEP, GL_KEEP, ghost ? GL_KEEP : GL_REPLACE);
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        try {
            PatternRenderCommand.cleanupFrameState(graphics);
            if (backedUp && contentsChanged) {
                glDisable(GL_SCISSOR_TEST);
                glBindFramebuffer(GL_READ_FRAMEBUFFER, scratch.backupFramebuffer());
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, caller.drawFramebuffer);
                glBlitFramebuffer(0, 0, viewport[2], viewport[3], viewport[0], viewport[1],
                        viewport[0] + viewport[2], viewport[1] + viewport[3], GL_STENCIL_BUFFER_BIT, GL_NEAREST);
                requireNoError("restoring native SAT stencil contents");
            }
        } finally {
            if (caller == null) {
                restoreHostState();
            } else {
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, caller.drawFramebuffer);
                if (attached) {
                    glFramebufferRenderbuffer(GL_DRAW_FRAMEBUFFER, GL_STENCIL_ATTACHMENT, GL_RENDERBUFFER, 0);
                    if (originalDepthRenderbuffer != 0) {
                        glFramebufferRenderbuffer(GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT,
                                GL_RENDERBUFFER, originalDepthRenderbuffer);
                    }
                }
                glBindFramebuffer(GL_READ_FRAMEBUFFER, caller.readFramebuffer);
                glBindRenderbuffer(GL_RENDERBUFFER, caller.renderbuffer);
                // A failed begin may leave scratch storage or attachments half specified; the
                // next scope recreates them. Completed scopes keep the context-owned images.
                if (!begun) scratch.delete();
                caller.front.restore(GL_FRONT);
                caller.back.restore(GL_BACK);
                glClearStencil(caller.clearStencil);
                enable(GL_STENCIL_TEST, caller.stencilEnabled);
                enable(GL_DEPTH_TEST, caller.depthEnabled);
                glDepthMask(caller.depthWrite);
                glBlendEquationSeparate(caller.blendEquationRgb, caller.blendEquationAlpha);
                glBlendFuncSeparate(caller.blendSrcRgb, caller.blendDstRgb, caller.blendSrcAlpha, caller.blendDstAlpha);
                enable(GL_BLEND, caller.blendEnabled);
                restoreScissor();
                glBindVertexArray(caller.vertexArray);
                glBindBuffer(GL_ARRAY_BUFFER, caller.arrayBuffer);
                glUseProgram(caller.program);
                glBindSampler(6, caller.shadowSampler);
                for (int unit = 0; unit < caller.textures.length; unit++) {
                    glActiveTexture(GL_TEXTURE0 + unit);
                    glBindTexture(GL_TEXTURE_2D, caller.textures[unit]);
                }
                if (caller.priorityTexture != -1) {
                    glActiveTexture(GL_TEXTURE0 + 15);
                    glBindTexture(GL_TEXTURE_2D, caller.priorityTexture);
                }
                glActiveTexture(caller.activeTexture);
            }
            // Future pattern commands must bind their own state.
            PatternRenderCommand.resetFrameState();
        }
    }

    private void restoreScissor() {
        if (caller == null) {
            glDisable(GL_SCISSOR_TEST);
        } else {
            glScissor(caller.scissor[0], caller.scissor[1], caller.scissor[2], caller.scissor[3]);
            enable(GL_SCISSOR_TEST, caller.scissorEnabled);
        }
    }

    /** The stock scene owns its stencil and subsequent draws bind their own resources. */
    private void restoreHostState() {
        glStencilFunc(GL_ALWAYS, 0, -1);
        glStencilMask(-1);
        glStencilOp(GL_KEEP, GL_KEEP, GL_KEEP);
        glClearStencil(0);
        glDisable(GL_STENCIL_TEST);
        glDepthMask(true);
        glDisable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        restoreScissor();
        glBindVertexArray(0);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glUseProgram(0);
        glActiveTexture(GL_TEXTURE0);
    }

    /** Named images retain their format; window-system stencil needs no depth backup. */
    private int stencilFormat() {
        if (caller.drawFramebuffer == 0) {
            // Desktop can blit only the stencil aspect even with a different depth
            // representation. GLES requires matching formats for this blit.
            if (!isEmbedded()) return GL_STENCIL_INDEX8;
            int depthType = glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, GL_DEPTH,
                    GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE);
            int depthBits = depthType == GL_NONE ? 0
                    : glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, GL_DEPTH,
                            GL_FRAMEBUFFER_ATTACHMENT_DEPTH_SIZE);
            return stencilFormatForDepth(depthBits);
        }
        int kind = glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, GL_STENCIL_ATTACHMENT,
                GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE);
        if (kind == GL_RENDERBUFFER) {
            int object = glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, GL_STENCIL_ATTACHMENT,
                    GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
            glBindRenderbuffer(GL_RENDERBUFFER, object);
            try { return glGetRenderbufferParameteri(GL_RENDERBUFFER, GL_RENDERBUFFER_INTERNAL_FORMAT); }
            finally { glBindRenderbuffer(GL_RENDERBUFFER, caller.renderbuffer); }
        }
        if (kind == GL_TEXTURE) {
            int depthBits = glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER,
                    GL_STENCIL_ATTACHMENT, GL_FRAMEBUFFER_ATTACHMENT_DEPTH_SIZE);
            return stencilFormatForDepth(depthBits);
        }
        throw new IllegalStateException("Unsupported native SAT stencil attachment type: " + kind);
    }

    private static int stencilFormatForDepth(int depthBits) {
        return switch (depthBits) {
            case 0 -> GL_STENCIL_INDEX8;
            case 24 -> GL_DEPTH24_STENCIL8;
            case 32 -> GL_DEPTH32F_STENCIL8;
            default -> throw new IllegalStateException("Unsupported native SAT stencil attachment depth: " + depthBits);
        };
    }

    static int stencilBits() {
        return stencilBits(glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING));
    }

    static int stencilBits(int drawFramebuffer) {
        int attachment = drawFramebuffer == 0 ? GL_STENCIL : GL_STENCIL_ATTACHMENT;
        int kind = glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, attachment,
                GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE);
        return kind == GL_NONE ? 0 : glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, attachment,
                GL_FRAMEBUFFER_ATTACHMENT_STENCIL_SIZE);
    }

    private static int[] integers(int name, int size) {
        int[] values = new int[size]; glGetIntegerv(name, values); return values;
    }

    private static void enable(int capability, boolean enabled) {
        if (enabled) glEnable(capability); else glDisable(capability);
    }

    private static void requireComplete(int target) {
        int status = glCheckFramebufferStatus(target);
        if (status != GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("Native SAT stencil framebuffer is incomplete: 0x" + Integer.toHexString(status));
        }
    }

    private static void requireNoError(String operation) {
        int error = glGetError();
        if (error != GL_NO_ERROR) throw new IllegalStateException(operation + ": GL error 0x" + Integer.toHexString(error));
    }

    private record Face(int function, int reference, int valueMask, int writeMask, int fail, int depthFail, int pass) {
        static Face capture(boolean back) {
            return new Face(glGetInteger(back ? GL_STENCIL_BACK_FUNC : GL_STENCIL_FUNC),
                    glGetInteger(back ? GL_STENCIL_BACK_REF : GL_STENCIL_REF),
                    glGetInteger(back ? GL_STENCIL_BACK_VALUE_MASK : GL_STENCIL_VALUE_MASK),
                    glGetInteger(back ? GL_STENCIL_BACK_WRITEMASK : GL_STENCIL_WRITEMASK),
                    glGetInteger(back ? GL_STENCIL_BACK_FAIL : GL_STENCIL_FAIL),
                    glGetInteger(back ? GL_STENCIL_BACK_PASS_DEPTH_FAIL : GL_STENCIL_PASS_DEPTH_FAIL),
                    glGetInteger(back ? GL_STENCIL_BACK_PASS_DEPTH_PASS : GL_STENCIL_PASS_DEPTH_PASS));
        }
        void restore(int face) {
            glStencilFuncSeparate(face, function, reference, valueMask);
            glStencilMaskSeparate(face, writeMask);
            glStencilOpSeparate(face, fail, depthFail, pass);
        }
    }
}

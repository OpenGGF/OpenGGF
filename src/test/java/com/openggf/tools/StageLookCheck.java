package com.openggf.tools;

import com.openggf.game.specialstage.look.LookArt;
import com.openggf.game.specialstage.look.LookFrame;
import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.StageLook;
import com.openggf.platform.gl.GlAside;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.function.Supplier;

import static com.openggf.platform.gl.GL.*;

/** Compare a running special stage display with a fresh one on the same frames, including GL ownership. */
public final class StageLookCheck<F extends LookFrame> implements AutoCloseable {
    private static final int FRAMEBUFFERS = 2;
    private final int[] before = leftovers();
    private final String name;
    private final Supplier<StageLook<F>> maker;
    private final LookImage sky;
    private final boolean usesDepth;
    private final StageLook<F> look;

    public StageLookCheck(String name, Supplier<StageLook<F>> maker, LookImage sky, boolean usesDepth) throws Exception {
        this.name = name;
        this.maker = maker;
        this.sky = sky;
        this.usesDepth = usesDepth;
        look = open(false);
    }

    /** Run every frame. On a checked frame, read its pixels and compare the other paths too. */
    public byte[] draw(String what, F frame, LookTarget target, boolean check) throws Exception {
        draw(what, look, frame, target);
        if (!check) return null;
        byte[] seen = read(target);
        boolean blank = true;
        for (int i = 4; i < seen.length && blank; i++) blank = seen[i] == seen[i % 4];
        if (blank && frame.fade == LookFrame.Fade.NONE) throw new AssertionError(what + ": nothing drawn");
        draw(what, look, frame, target);
        same(what + ": different the second time", seen, read(target));
        StageLook<F> fresh = open(true);
        try {
            draw(what, fresh, frame, target);
            same(what + ": different when it has just been switched on", seen, read(target));
        } finally {
            fresh.close();
        }
        return seen;
    }

    /** Run a frame and read a part of the screen. */
    byte[] draw(String what, F frame, LookTarget target, LookTarget part) {
        draw(what, look, frame, target);
        return read(part);
    }

    @Override public void close() {
        look.close();
        error(name + ", closing");
        int[] after = leftovers();
        for (int i = 0; i < after.length; i++) after[i] -= before[i];
        if (Arrays.stream(after).anyMatch(count -> count != 0)) {
            throw new AssertionError(name + " left GL objects behind (textures, buffers, framebuffers, renderbuffers, "
                    + "vertex arrays, shaders and programs): " + Arrays.toString(after));
        }
    }

    /** @param aside on another thread, as when a player switches in the middle of a stage */
    private StageLook<F> open(boolean aside) throws Exception {
        StageLook<F> look = maker.get();
        LookArt art = new LookArt(sky);
        GlAside opening = !aside ? null : GlAside.start(() -> {
            int framebuffers = leftovers()[FRAMEBUFFERS];
            look.open(art);
            error(name + ", opening on another thread");
            look.rehearse();
            error(name + ", rehearsing");
            // Only this thread could delete them. To the game's context the same name may be one of its own.
            if (leftovers()[FRAMEBUFFERS] != framebuffers) throw new AssertionError(name + " left a framebuffer in the other context");
        });
        if (opening != null) opening.close();
        else look.open(art);
        error("Opening");
        return look;
    }

    private void draw(String what, StageLook<F> look, F frame, LookTarget target) {
        for (int capability : new int[] {GL_BLEND, GL_DEPTH_TEST, GL_CULL_FACE, GL_SCISSOR_TEST, GL_STENCIL_TEST}) glDisable(capability);
        glColorMask(true, true, true, true);
        glDepthMask(true);
        glBindFramebuffer(GL_FRAMEBUFFER, target.framebuffer);
        glViewport(target.x, target.y, target.width, target.height);
        look.draw(frame, target);
        error(what);
        if (glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) != target.framebuffer) {
            glBindFramebuffer(GL_FRAMEBUFFER, target.framebuffer);
        }
    }

    private static void error(String what) {
        int error = glGetError();
        if (error != 0) throw new AssertionError(what + ": GL error 0x" + Integer.toHexString(error));
    }

    private static byte[] read(LookTarget target) {
        ByteBuffer pixels = ByteBuffer.allocateDirect(target.width * target.height * 4);
        glReadPixels(target.x, target.y, target.width, target.height, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        byte[] bytes = new byte[pixels.capacity()];
        pixels.get(bytes);
        return bytes;
    }

    /**
     * A driver may skip hidden parts by a rough guess at their depth, and now and then a few dots at the far
     * end come out differently. On AMD, {@code AMD_DEBUG=nohyperz} takes every such difference away.
     */
    private void same(String complaint, byte[] a, byte[] b) {
        if (!usesDepth) {
            if (!Arrays.equals(a, b)) throw new AssertionError(complaint);
            return;
        }
        int different = 0;
        for (int i = 0; i < a.length; i++) if (Math.abs((a[i] & 255) - (b[i] & 255)) > 1) different++;
        if (different > a.length / 4000) throw new AssertionError(complaint + ": " + different + " of " + a.length + " channels");
    }

    /** How many of the low names of each kind are taken. A driver gives out the lowest free name. */
    private static int[] leftovers() {
        glUseProgram(0); // a deleted program lives on while it is the current one
        int[] taken = new int[6];
        int[][] names = new int[6][300];
        for (int i = 0; i < 300; i++) {
            names[0][i] = glGenTextures();
            names[1][i] = glGenBuffers();
            names[FRAMEBUFFERS][i] = glGenFramebuffers();
            names[3][i] = glGenRenderbuffers();
            names[4][i] = glGenVertexArrays();
            names[5][i] = glCreateProgram();
        }
        for (int i = 0; i < 300; i++) {
            glDeleteTextures(names[0][i]);
            glDeleteBuffers(names[1][i]);
            glDeleteFramebuffers(names[FRAMEBUFFERS][i]);
            glDeleteRenderbuffers(names[3][i]);
            glDeleteVertexArrays(names[4][i]);
            glDeleteProgram(names[5][i]);
        }
        for (int kind = 0; kind < 6; kind++) taken[kind] = names[kind][299] - 300;
        return taken;
    }
}

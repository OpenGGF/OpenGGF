package com.openggf.platform.gl;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;

import static com.openggf.platform.gl.GL.*;
import static java.lang.Float.floatToRawIntBits;

/**
 * Android's sole context owner. Native state is unknown on entry. Simple bindings
 * can be replaced several times between uses (especially by pass cleanup).
 * Commit them at their first consumer. Draw and data operations are never queued.
 * Desktop, editor and capture hosts with other native GL writers use their raw driver.
 */
public final class GlesState implements GlDriver {
    private static final int UNKNOWN = -1;
    private final GlDriver gl;
    private final UniformValues uniforms = new UniformValues();
    private int program = UNKNOWN, array = UNKNOWN, buffer = UNKNOWN, unit = UNKNOWN;
    private int boundProgram = UNKNOWN, boundArray = UNKNOWN, boundBuffer = UNKNOWN, boundUnit = UNKNOWN;
    private int read = UNKNOWN, draw = UNKNOWN, maxTextureSize;
    private final int[] textures = new int[16];
    private final Attribute[] attributes = new Attribute[128];

    // A VAO owns its inputs, including the ARRAY_BUFFER current at pointer
    // specification. Bound the cache independently of driver-generated names.
    private static final class Attribute {
        int array, index, buffer = UNKNOWN, size, type, stride;
        int enabled = UNKNOWN, divisor = UNKNOWN;
        boolean normalized;
        long offset;
    }

    private Attribute attribute(int index) {
        bindArray();
        if (boundArray == UNKNOWN) return null;
        int slot = (boundArray * 13 + index) & (attributes.length - 1);
        Attribute a = attributes[slot];
        if (a == null) attributes[slot] = a = new Attribute();
        if (a.array != boundArray || a.index != index) {
            a.array = boundArray;
            a.index = index;
            a.buffer = a.enabled = a.divisor = UNKNOWN;
        }
        return a;
    }

    private final Rect viewport = new Rect(), scissor = new Rect();
    private final Rect factors = new Rect(), equations = new Rect();
    private final Rect stencilFunction = new Rect(), stencilOperation = new Rect();
    private final Rect stencilWrite = new Rect(), stencilClear = new Rect();
    private final Rect clearColor = new Rect(), colorMask = new Rect();
    private final Rect requestedFunction = new Rect(), requestedOperation = new Rect();
    private final Rect requestedWrite = new Rect();
    private int depthWrite = UNKNOWN, requestedDepth = UNKNOWN;

    public GlesState(GlDriver gl) {
        this.gl = gl;
        Arrays.fill(textures, UNKNOWN);
    }

    /** Complete pending bindings before handing this context to a different owner. */
    public void flushBindings() {
        useProgram();
        bindArray();
        bindBuffer();
        selectUnit();
        applyTests();
        applyStencil();
        applyDepth();
    }

    private static final class Rect {
        boolean known;
        int x, y, w, h;

        boolean set(int a, int b, int c, int d) {
            if (known && x == a && y == b && w == c && h == d) return false;
            x = a;
            y = b;
            w = c;
            h = d;
            known = true;
            return true;
        }

        void copy(int[] out) {
            out[0] = x;
            out[1] = y;
            out[2] = w;
            out[3] = h;
        }
    }

    @Override public void glUseProgram(int id) {
        program = id;
        uniforms.use(id);
    }

    private void useProgram() {
        if (program != UNKNOWN && program != boundProgram) gl.glUseProgram(boundProgram = program);
    }

    @Override public void glBindVertexArray(int id) {
        array = id;
    }

    private void bindArray() {
        if (array != UNKNOWN && array != boundArray) gl.glBindVertexArray(boundArray = array);
    }

    @Override public void glBindBuffer(int target, int id) {
        if (target == GL_ARRAY_BUFFER) {
            buffer = id;
        } else {
            bindArray(); // Element-array bindings belong to the VAO.
            gl.glBindBuffer(target, id);
        }
    }

    private void bindBuffer() {
        if (buffer != UNKNOWN && buffer != boundBuffer) gl.glBindBuffer(GL_ARRAY_BUFFER, boundBuffer = buffer);
    }

    @Override public void glActiveTexture(int texture) {
        unit = texture;
    }

    private void selectUnit() {
        if (unit != UNKNOWN && unit != boundUnit) gl.glActiveTexture(boundUnit = unit);
    }

    private int slot() {
        if (unit == UNKNOWN) unit = boundUnit = gl.glGetInteger(GL_ACTIVE_TEXTURE);
        return unit - GL_TEXTURE0;
    }

    @Override public void glBindTexture(int target, int texture) {
        if (target == GL_TEXTURE_2D) {
            int index = slot();
            if (index >= 0 && index < textures.length) {
                if (textures[index] == texture) return;
                textures[index] = texture;
            }
        }
        selectUnit();
        gl.glBindTexture(target, texture);
    }

    @Override public void glBindFramebuffer(int target, int framebuffer) {
        boolean reads = target == GL_FRAMEBUFFER || target == GL_READ_FRAMEBUFFER;
        boolean draws = target == GL_FRAMEBUFFER || target == GL_DRAW_FRAMEBUFFER;
        if ((reads || draws) && (!reads || read == framebuffer) && (!draws || draw == framebuffer)) return;
        gl.glBindFramebuffer(target, framebuffer);
        if (reads) read = framebuffer;
        if (draws) draw = framebuffer;
    }

    // Each bit is a separate test. A clear observes scissor but ignores blending,
    // stencil testing and depth testing. Draws observe all four.
    private static final int SCISSOR = 1;
    private int known, enabled, dirty, issued, driverEnabled;

    private static int bit(int cap) {
        return switch (cap) {
            case GL_SCISSOR_TEST -> SCISSOR;
            case GL_BLEND -> 2;
            case GL_DEPTH_TEST -> 4;
            case GL_STENCIL_TEST -> 8;
            default -> 0;
        };
    }

    @Override public boolean glIsEnabled(int cap) {
        int flag = bit(cap);
        if (flag == 0) return gl.glIsEnabled(cap);
        if ((known & flag) == 0) {
            if (gl.glIsEnabled(cap)) {
                enabled |= flag;
                driverEnabled |= flag;
            }
            issued |= flag;
            known |= flag;
        }
        return (enabled & flag) != 0;
    }

    @Override public void glEnable(int cap) { set(cap, true); }
    @Override public void glDisable(int cap) { set(cap, false); }

    private void set(int cap, boolean on) {
        int flag = bit(cap);
        if (flag == 0) {
            if (on) gl.glEnable(cap);
            else gl.glDisable(cap);
            return;
        }
        known |= flag;
        enabled = on ? enabled | flag : enabled & ~flag;
        if ((issued & flag) != 0 && ((driverEnabled ^ enabled) & flag) == 0) dirty &= ~flag;
        else dirty |= flag;
    }

    private void apply(int cap) {
        int flag = bit(cap);
        if ((dirty & flag) == 0) return;
        if ((enabled & flag) != 0) gl.glEnable(cap);
        else gl.glDisable(cap);
        issued |= flag;
        driverEnabled = (driverEnabled & ~flag) | (enabled & flag);
        dirty &= ~flag;
    }

    private void applyTests() {
        if (dirty == 0) return;
        apply(GL_SCISSOR_TEST);
        apply(GL_BLEND);
        apply(GL_DEPTH_TEST);
        apply(GL_STENCIL_TEST);
    }

    private void beforeDraw() {
        useProgram();
        bindArray();
        applyTests();
        if ((known & ~enabled & bit(GL_STENCIL_TEST)) == 0) applyStencil();
        if ((known & ~enabled & bit(GL_DEPTH_TEST)) == 0) applyDepth();
    }

    private void applyStencilMask() {
        if (requestedWrite.known && stencilWrite.set(requestedWrite.x, 0, 0, 0)) {
            gl.glStencilMask(requestedWrite.x);
        }
    }

    private void applyStencil() {
        applyStencilMask();
        Rect f = requestedFunction;
        if (f.known && stencilFunction.set(f.x, f.y, f.w, 0)) gl.glStencilFunc(f.x, f.y, f.w);
        Rect op = requestedOperation;
        if (op.known && stencilOperation.set(op.x, op.y, op.w, 0)) gl.glStencilOp(op.x, op.y, op.w);
    }

    private void applyDepth() {
        if (requestedDepth != UNKNOWN && requestedDepth != depthWrite) {
            gl.glDepthMask(requestedDepth != 0);
            depthWrite = requestedDepth;
        }
    }

    @Override public void glBlendFunc(int src, int dst) {
        if (factors.set(src, dst, src, dst)) gl.glBlendFunc(src, dst);
    }

    @Override public void glBlendFuncSeparate(int sr, int dr, int sa, int da) {
        if (factors.set(sr, dr, sa, da)) gl.glBlendFuncSeparate(sr, dr, sa, da);
    }

    @Override public void glBlendEquation(int mode) {
        if (equations.set(mode, mode, 0, 0)) gl.glBlendEquation(mode);
    }

    @Override public void glBlendEquationSeparate(int rgb, int alpha) {
        if (equations.set(rgb, alpha, 0, 0)) gl.glBlendEquationSeparate(rgb, alpha);
    }

    @Override public void glDepthMask(boolean flag) {
        requestedDepth = flag ? 1 : 0;
    }

    @Override public void glGetIntegerv(int pname, int[] params) {
        if (pname == GL_VIEWPORT && viewport.known) viewport.copy(params);
        else if (pname == GL_SCISSOR_BOX && scissor.known) scissor.copy(params);
        else {
            flushBindings();
            gl.glGetIntegerv(pname, params);
        }
    }

    @Override public int glGetInteger(int pname) {
        if (factors.known) {
            switch (pname) {
                case GL_BLEND_SRC_RGB: return factors.x;
                case GL_BLEND_DST_RGB: return factors.y;
                case GL_BLEND_SRC_ALPHA: return factors.w;
                case GL_BLEND_DST_ALPHA: return factors.h;
            }
        }
        if (equations.known) {
            if (pname == GL_BLEND_EQUATION_RGB) return equations.x;
            if (pname == GL_BLEND_EQUATION_ALPHA) return equations.y;
        }
        if (pname == GL_STENCIL_CLEAR_VALUE && stencilClear.known) return stencilClear.x;
        switch (pname) {
            case GL_MAX_TEXTURE_SIZE:
                if (maxTextureSize == 0) maxTextureSize = gl.glGetInteger(pname);
                return maxTextureSize;
            case GL_DRAW_FRAMEBUFFER_BINDING:
                if (draw == UNKNOWN) draw = gl.glGetInteger(pname);
                return draw;
            case GL_READ_FRAMEBUFFER_BINDING:
                if (read == UNKNOWN) read = gl.glGetInteger(pname);
                return read;
            case GL_CURRENT_PROGRAM:
                if (program != UNKNOWN) return program;
                break;
            case GL_ARRAY_BUFFER_BINDING:
                if (buffer != UNKNOWN) return buffer;
                break;
            case GL_VERTEX_ARRAY_BINDING:
                if (array != UNKNOWN) return array;
                break;
            case GL_ACTIVE_TEXTURE:
                if (unit != UNKNOWN) return unit;
                break;
            case GL_SAMPLER_BINDING:
                selectUnit();
                break;
            case GL_TEXTURE_BINDING_2D:
                int i = slot();
                if (i >= 0 && i < textures.length && textures[i] != UNKNOWN) return textures[i];
                selectUnit();
                break;
            default:
                if (bit(pname) != 0) return glIsEnabled(pname) ? 1 : 0;
                applyStencil();
                applyDepth();
        }
        return gl.glGetInteger(pname);
    }

    @Override public void initializeContext() { gl.initializeContext(); }
    @Override public GlAside.Context aside() { return gl.aside(); }
    @Override public Object contextIdentity() { return gl.contextIdentity(); }
    @Override public boolean isEmbedded() { return gl.isEmbedded(); }
    @Override public int maxAnisotropy() { return gl.maxAnisotropy(); }
    @Override public int desktopGlslVersion() { return gl.desktopGlslVersion(); }
    @Override public boolean supportsPixelPackBuffers() { return gl.supportsPixelPackBuffers(); }
    @Override public boolean supportsPixelUnpackOffsets() { return gl.supportsPixelUnpackOffsets(); }
    @Override public void glAttachShader(int program, int shader) { gl.glAttachShader(program, shader); }
    @Override public void glBindAttribLocation(int program, int index, CharSequence name) {
        gl.glBindAttribLocation(program, index, name);
    }

    @Override public void glBindRenderbuffer(int target, int renderbuffer) { gl.glBindRenderbuffer(target, renderbuffer); }
    @Override public void glBindSampler(int unit, int sampler) { gl.glBindSampler(unit, sampler); }
    @Override public void glBlitFramebuffer(int srcX0, int srcY0, int srcX1, int srcY1, int dstX0, int dstY0, int dstX1, int dstY1, int mask, int filter) {
        apply(GL_SCISSOR_TEST);
        gl.glBlitFramebuffer(srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, mask, filter);
    }

    @Override public void glInvalidateFramebuffer(int target, int[] attachments) { gl.glInvalidateFramebuffer(target, attachments); }

    @Override public void glBufferData(int target, FloatBuffer data, int usage) {
        bindBuffer();
        gl.glBufferData(target, data, usage);
    }

    @Override public void glBufferData(int target, long size, int usage) {
        bindBuffer();
        gl.glBufferData(target, size, usage);
    }

    @Override public void glBufferSubData(int target, long offset, ByteBuffer data) {
        bindBuffer();
        gl.glBufferSubData(target, offset, data);
    }

    @Override public void glBufferSubData(int target, long offset, FloatBuffer data) {
        bindBuffer();
        gl.glBufferSubData(target, offset, data);
    }

    @Override public void glCopyTexImage2D(int target, int level, int internalformat, int x, int y, int width, int height, int border) {
        selectUnit();
        gl.glCopyTexImage2D(target, level, internalformat, x, y, width, height, border);
    }

    @Override public void glCopyTexSubImage2D(int target, int level, int xoffset, int yoffset, int x, int y, int width, int height) {
        selectUnit();
        gl.glCopyTexSubImage2D(target, level, xoffset, yoffset, x, y, width, height);
    }

    @Override public int glCheckFramebufferStatus(int target) { return gl.glCheckFramebufferStatus(target); }
    @Override public void glClear(int mask) {
        apply(GL_SCISSOR_TEST);
        if ((mask & GL_STENCIL_BUFFER_BIT) != 0) applyStencilMask();
        if ((mask & GL_DEPTH_BUFFER_BIT) != 0) applyDepth();
        gl.glClear(mask);
    }

    @Override public void glClearBufferfv(int buffer, int drawbuffer, FloatBuffer value) {
        apply(GL_SCISSOR_TEST);
        applyDepth();
        gl.glClearBufferfv(buffer, drawbuffer, value);
    }

    @Override public void glClearColor(float red, float green, float blue, float alpha) {
        if (!clearColor.set(floatToRawIntBits(red), floatToRawIntBits(green), floatToRawIntBits(blue), floatToRawIntBits(alpha))) return;
        if (!(red >= 0 && red <= 1 && green >= 0 && green <= 1
                && blue >= 0 && blue <= 1 && alpha >= 0 && alpha <= 1)) clearColor.known = false;
        gl.glClearColor(red, green, blue, alpha);
    }

    @Override public void glClearStencil(int s) {
        if (!stencilClear.set(s, 0, 0, 0)) return;
        gl.glClearStencil(s);
    }

    @Override public int glClientWaitSync(long sync, int flags, long timeout) {
        return gl.glClientWaitSync(sync, flags, timeout);
    }

    @Override public void glColorMask(boolean red, boolean green, boolean blue, boolean alpha) {
        if (!colorMask.set(red ? 1 : 0, green ? 1 : 0, blue ? 1 : 0, alpha ? 1 : 0)) return;
        gl.glColorMask(red, green, blue, alpha);
    }

    @Override public void glCompileShader(int shader) { gl.glCompileShader(shader); }
    @Override public int glCreateProgram() { return gl.glCreateProgram(); }
    @Override public int glCreateShader(int type) { return gl.glCreateShader(type); }
    @Override public void glDeleteBuffers(int buffer) {
        bindBuffer();
        bindArray();
        if (boundBuffer == buffer) this.buffer = boundBuffer = 0;
        for (Attribute a : attributes) {
            if (a != null && a.buffer == buffer) a.buffer = UNKNOWN;
        }
        gl.glDeleteBuffers(buffer);
    }

    @Override public void glDeleteFramebuffers(int framebuffer) {
        // A read-only binding can survive deletion on some drivers. Query
        // each affected target once the next time it is observed.
        if (read == framebuffer) read = UNKNOWN;
        if (draw == framebuffer) draw = UNKNOWN;
        gl.glDeleteFramebuffers(framebuffer);
    }

    @Override public void glDeleteProgram(int program) {
        useProgram();
        uniforms.invalidate();
        gl.glDeleteProgram(program);
    }

    @Override public void glDeleteRenderbuffers(int renderbuffer) { gl.glDeleteRenderbuffers(renderbuffer); }
    @Override public void glDeleteShader(int shader) { gl.glDeleteShader(shader); }
    @Override public void glDeleteSync(long sync) { gl.glDeleteSync(sync); }
    @Override public void glDeleteTextures(int texture) {
        for (int i = 0; i < textures.length; i++) {
            if (textures[i] == texture) textures[i] = 0;
        }
        gl.glDeleteTextures(texture);
    }

    @Override public void glDeleteVertexArrays(int array) {
        bindArray();
        if (boundArray == array) this.array = boundArray = 0;
        for (Attribute a : attributes) {
            if (a != null && a.array == array) a.array = UNKNOWN;
        }
        gl.glDeleteVertexArrays(array);
    }

    @Override public void glDetachShader(int program, int shader) { gl.glDetachShader(program, shader); }
    @Override public void glDisableVertexAttribArray(int index) {
        Attribute a = attribute(index);
        if (a != null) {
            if (a.enabled == 0) return;
            a.enabled = 0;
        }
        gl.glDisableVertexAttribArray(index);
    }

    @Override public void glDrawArrays(int mode, int first, int count) {
        beforeDraw();
        gl.glDrawArrays(mode, first, count);
    }

    @Override public void glDrawArraysInstanced(int mode, int first, int count, int primcount) {
        beforeDraw();
        gl.glDrawArraysInstanced(mode, first, count, primcount);
    }

    @Override public void glDrawBuffers(int buf) { gl.glDrawBuffers(buf); }
    @Override public void glEnableVertexAttribArray(int index) {
        Attribute a = attribute(index);
        if (a != null) {
            if (a.enabled == 1) return;
            a.enabled = 1;
        }
        gl.glEnableVertexAttribArray(index);
    }

    @Override public long glFenceSync(int condition, int flags) { return gl.glFenceSync(condition, flags); }
    @Override public void glFinish() {
        flushBindings();
        gl.glFinish();
    }

    @Override public void glFlush() {
        flushBindings();
        gl.glFlush();
    }

    @Override public void glFramebufferRenderbuffer(int target, int attachment, int renderbuffertarget, int renderbuffer) {
        gl.glFramebufferRenderbuffer(target, attachment, renderbuffertarget, renderbuffer);
    }

    @Override public void glFramebufferTexture2D(int target, int attachment, int textarget, int texture, int level) {
        gl.glFramebufferTexture2D(target, attachment, textarget, texture, level);
    }

    @Override public int glGenBuffers() { return gl.glGenBuffers(); }
    @Override public int glGenFramebuffers() { return gl.glGenFramebuffers(); }
    @Override public int glGenRenderbuffers() { return gl.glGenRenderbuffers(); }
    @Override public int glGenTextures() { return gl.glGenTextures(); }
    @Override public int glGenVertexArrays() { return gl.glGenVertexArrays(); }
    @Override public void glGenerateMipmap(int target) {
        selectUnit();
        gl.glGenerateMipmap(target);
    }

    @Override public int glGetAttribLocation(int program, CharSequence name) {
        return gl.glGetAttribLocation(program, name);
    }

    @Override public boolean glGetBoolean(int pname) {
        if (pname == GL_DEPTH_WRITEMASK && requestedDepth != UNKNOWN) return requestedDepth != 0;
        if (bit(pname) != 0) return glIsEnabled(pname);
        flushBindings();
        return gl.glGetBoolean(pname);
    }

    @Override public void glGetBooleanv(int pname, ByteBuffer params) {
        flushBindings();
        gl.glGetBooleanv(pname, params);
    }

    @Override public int glGetError() {
        flushBindings();
        return gl.glGetError();
    }

    @Override public void glGetFloatv(int pname, float[] params) {
        if (pname == GL_COLOR_CLEAR_VALUE && clearColor.known) {
            params[0] = Float.intBitsToFloat(clearColor.x);
            params[1] = Float.intBitsToFloat(clearColor.y);
            params[2] = Float.intBitsToFloat(clearColor.w);
            params[3] = Float.intBitsToFloat(clearColor.h);
            return;
        }
        flushBindings();
        gl.glGetFloatv(pname, params);
    }

    @Override public int glGetFramebufferAttachmentParameteri(int target, int attachment, int pname) {
        return gl.glGetFramebufferAttachmentParameteri(target, attachment, pname);
    }

    @Override public void glGetIntegerv(int pname, IntBuffer params) {
        flushBindings();
        gl.glGetIntegerv(pname, params);
    }

    @Override public String glGetProgramInfoLog(int program) { return gl.glGetProgramInfoLog(program); }
    @Override public int glGetProgrami(int program, int pname) { return gl.glGetProgrami(program, pname); }
    @Override public int glGetRenderbufferParameteri(int target, int pname) {
        return gl.glGetRenderbufferParameteri(target, pname);
    }

    @Override public String glGetShaderInfoLog(int shader) { return gl.glGetShaderInfoLog(shader); }
    @Override public int glGetShaderi(int shader, int pname) { return gl.glGetShaderi(shader, pname); }
    @Override public String glGetString(int name) { return gl.glGetString(name); }
    @Override public int glGetTexParameteri(int target, int pname) {
        selectUnit();
        return gl.glGetTexParameteri(target, pname);
    }

    @Override public int glGetUniformLocation(int program, CharSequence name) {
        return gl.glGetUniformLocation(program, name);
    }

    @Override public float glGetUniformf(int program, int location) { return gl.glGetUniformf(program, location); }
    @Override public int glGetUniformi(int program, int location) { return gl.glGetUniformi(program, location); }
    @Override public boolean glIsTexture(int texture) { return gl.glIsTexture(texture); }
    @Override public void glLinkProgram(int program) {
        useProgram();
        uniforms.invalidate();
        gl.glLinkProgram(program);
    }

    @Override public ByteBuffer glMapBufferRange(int target, long offset, long length, int access, ByteBuffer reuse) {
        bindBuffer();
        return gl.glMapBufferRange(target, offset, length, access, reuse);
    }

    @Override public void glPixelStorei(int pname, int param) { gl.glPixelStorei(pname, param); }
    @Override public void glReadBuffer(int src) { gl.glReadBuffer(src); }
    @Override public void glReadPixels(int x, int y, int width, int height, int format, int type, ByteBuffer pixels) {
        gl.glReadPixels(x, y, width, height, format, type, pixels);
    }

    @Override public void glReadPixels(int x, int y, int width, int height, int format, int type, long pixels) {
        gl.glReadPixels(x, y, width, height, format, type, pixels);
    }

    @Override public void glRenderbufferStorage(int target, int internalformat, int width, int height) {
        gl.glRenderbufferStorage(target, internalformat, width, height);
    }

    @Override public void glRenderbufferStorageMultisample(int target, int samples, int internalformat, int width, int height) {
        gl.glRenderbufferStorageMultisample(target, samples, internalformat, width, height);
    }

    @Override public void glScissor(int x, int y, int width, int height) {
        if (!scissor.set(x, y, width, height)) return;
        gl.glScissor(x, y, width, height);
    }

    @Override public void glShaderSource(int shader, CharSequence string) { gl.glShaderSource(shader, string); }
    @Override public void glStencilFunc(int func, int ref, int mask) {
        requestedFunction.set(func, ref, mask, 0);
    }

    @Override public void glStencilFuncSeparate(int face, int func, int ref, int mask) {
        applyStencil();
        requestedFunction.known = stencilFunction.known = false;
        gl.glStencilFuncSeparate(face, func, ref, mask);
    }

    @Override public void glStencilMask(int mask) {
        requestedWrite.set(mask, 0, 0, 0);
    }

    @Override public void glStencilMaskSeparate(int face, int mask) {
        applyStencil();
        requestedWrite.known = stencilWrite.known = false;
        gl.glStencilMaskSeparate(face, mask);
    }

    @Override public void glStencilOp(int sfail, int dpfail, int dppass) {
        requestedOperation.set(sfail, dpfail, dppass, 0);
    }

    @Override public void glStencilOpSeparate(int face, int sfail, int dpfail, int dppass) {
        applyStencil();
        requestedOperation.known = stencilOperation.known = false;
        gl.glStencilOpSeparate(face, sfail, dpfail, dppass);
    }

    @Override public void glTexImage2D(int target, int level, int internalformat, int width, int height, int border, int format, int type, ByteBuffer pixels) {
        selectUnit();
        gl.glTexImage2D(target, level, internalformat, width, height, border, format, type, pixels);
    }

    @Override public void glTexImage2D(int target, int level, int internalformat, int width, int height, int border, int format, int type, FloatBuffer pixels) {
        selectUnit();
        gl.glTexImage2D(target, level, internalformat, width, height, border, format, type, pixels);
    }

    @Override public void glTexParameteri(int target, int pname, int param) {
        selectUnit();
        gl.glTexParameteri(target, pname, param);
    }

    @Override public void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width, int height, int format, int type, ByteBuffer pixels) {
        selectUnit();
        gl.glTexSubImage2D(target, level, xoffset, yoffset, width, height, format, type, pixels);
    }

    @Override public void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width, int height, int format, int type, FloatBuffer pixels) {
        selectUnit();
        gl.glTexSubImage2D(target, level, xoffset, yoffset, width, height, format, type, pixels);
    }

    @Override public void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width, int height, int format, int type, long pixels) {
        selectUnit();
        gl.glTexSubImage2D(target, level, xoffset, yoffset, width, height, format, type, pixels);
    }

    @Override public void glUniform1f(int location, float v0) {
        if (!uniforms.changed(location, floatToRawIntBits(v0))) return;
        useProgram();
        gl.glUniform1f(location, v0);
    }

    @Override public void glUniform1i(int location, int v0) {
        if (!uniforms.changed(location, v0)) return;
        useProgram();
        gl.glUniform1i(location, v0);
    }

    @Override public void glUniform1ui(int location, int v0) {
        if (!uniforms.changed(location, v0)) return;
        useProgram();
        gl.glUniform1ui(location, v0);
    }

    @Override public void glUniform2f(int location, float v0, float v1) {
        if (!uniforms.changed(location, floatToRawIntBits(v0), floatToRawIntBits(v1), 0, 0)) return;
        useProgram();
        gl.glUniform2f(location, v0, v1);
    }

    @Override public void glUniform2i(int location, int v0, int v1) {
        if (!uniforms.changed(location, v0, v1, 0, 0)) return;
        useProgram();
        gl.glUniform2i(location, v0, v1);
    }

    @Override public void glUniform3f(int location, float v0, float v1, float v2) {
        if (!uniforms.changed(location, floatToRawIntBits(v0), floatToRawIntBits(v1), floatToRawIntBits(v2), 0)) return;
        useProgram();
        gl.glUniform3f(location, v0, v1, v2);
    }

    @Override public void glUniform4f(int location, float v0, float v1, float v2, float v3) {
        if (!uniforms.changed(location, floatToRawIntBits(v0), floatToRawIntBits(v1), floatToRawIntBits(v2), floatToRawIntBits(v3))) return;
        useProgram();
        gl.glUniform4f(location, v0, v1, v2, v3);
    }

    @Override public void glUniform4i(int location, int v0, int v1, int v2, int v3) {
        if (!uniforms.changed(location, v0, v1, v2, v3)) return;
        useProgram();
        gl.glUniform4i(location, v0, v1, v2, v3);
    }

    @Override public void glUniform1fv(int location, float[] value) {
        uniforms.invalidate();
        useProgram();
        gl.glUniform1fv(location, value);
    }

    @Override public void glUniformMatrix4fv(int location, boolean transpose, float[] value) {
        if (!uniforms.matrixChanged(location, transpose, value)) return;
        useProgram();
        gl.glUniformMatrix4fv(location, transpose, value);
    }

    @Override public boolean glUnmapBuffer(int target) {
        bindBuffer();
        return gl.glUnmapBuffer(target);
    }

    @Override public void glVertexAttribDivisor(int index, int divisor) {
        Attribute a = attribute(index);
        if (a != null) {
            if (a.divisor == divisor) return;
            a.divisor = divisor;
        }
        gl.glVertexAttribDivisor(index, divisor);
    }

    @Override public void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, long pointer) {
        Attribute a = attribute(index);
        if (a != null && buffer != UNKNOWN && buffer != 0) {
            if (a.buffer == buffer && a.size == size && a.type == type && a.normalized == normalized
                    && a.stride == stride && a.offset == pointer) return;
            a.buffer = buffer;
            a.size = size;
            a.type = type;
            a.normalized = normalized;
            a.stride = stride;
            a.offset = pointer;
        } else if (a != null) {
            a.buffer = UNKNOWN;
        }
        bindBuffer();
        gl.glVertexAttribPointer(index, size, type, normalized, stride, pointer);
    }

    @Override public void glViewport(int x, int y, int w, int h) {
        if (!viewport.set(x, y, w, h)) return;
        gl.glViewport(x, y, w, h);
    }
}

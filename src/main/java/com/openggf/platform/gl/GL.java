package com.openggf.platform.gl;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.Objects;
import java.util.ServiceLoader;

/** The engine's GL entry points. The host owns the current context and driver. A {@link GlAside} has its own. */
public final class GL {
    private GL() {}

    private static volatile GlDriver installed;
    /** How many threads besides the engine's are drawing. Each of them sees at least itself, as it starts after this has changed. */
    static int asides;

    /** Install before starting the engine. Offscreen hosts may replace it after retiring their context. */
    public static void install(GlDriver driver) {
        installed = Objects.requireNonNull(driver);
    }

    public static GlDriver driver() {
        if (asides != 0 && Thread.currentThread() instanceof GlAside.Worker worker) return worker.driver;
        GlDriver current = installed;
        return current != null ? current : desktopDefault();
    }

    private static synchronized GlDriver desktopDefault() {
        if (installed == null) {
            var providers = ServiceLoader.load(GlDriver.class, GlDriver.class.getClassLoader()).iterator();
            if (!providers.hasNext()) throw new IllegalStateException("The host must install a GL driver");
            installed = providers.next();
        }
        return installed;
    }

    public static void createCapabilities() {
        driver().initializeContext();
    }

    public static Object getCapabilities() {
        return driver().contextIdentity();
    }

    public static boolean supportsPixelPackBuffers() {
        return driver().supportsPixelPackBuffers();
    }

    public static int maxAnisotropy() {
        return driver().maxAnisotropy();
    }

    public static boolean isEmbedded() {
        return driver().isEmbedded();
    }

    public static int desktopGlslVersion() {
        return driver().desktopGlslVersion();
    }

    public static final int GL_2D = 0x600;
    public static final int GL_ACTIVE_TEXTURE = 0x84E0;
    public static final int GL_ALREADY_SIGNALED = 0x911A;
    public static final int GL_TIMEOUT_EXPIRED = 0x911B;
    public static final int GL_WAIT_FAILED = 0x911D;
    public static final int GL_ARRAY_BUFFER = 0x8892;
    public static final int GL_ARRAY_BUFFER_BINDING = 0x8894;
    public static final int GL_BACK = 0x405;
    public static final int GL_BACK_LEFT = 0x402;
    public static final int GL_BLEND = 0xBE2;
    public static final int GL_BLEND_DST_ALPHA = 0x80CA;
    public static final int GL_BLEND_DST_RGB = 0x80C8;
    public static final int GL_BLEND_EQUATION_ALPHA = 0x883D;
    public static final int GL_BLEND_EQUATION_RGB = 0x8009;
    public static final int GL_BLEND_SRC_ALPHA = 0x80CB;
    public static final int GL_BLEND_SRC_RGB = 0x80C9;
    public static final int GL_CLAMP_TO_BORDER = 0x812D;
    public static final int GL_CLAMP_TO_EDGE = 0x812F;
    public static final int GL_COLOR = 0x1800;
    public static final int GL_COLOR_ATTACHMENT0 = 0x8CE0;
    public static final int GL_COLOR_BUFFER_BIT = 0x4000;
    public static final int GL_COLOR_CLEAR_VALUE = 0xC22;
    public static final int GL_COLOR_LOGIC_OP = 0xBF2;
    public static final int GL_COLOR_WRITEMASK = 0xC23;
    public static final int GL_COMPILE_STATUS = 0x8B81;
    public static final int GL_CONDITION_SATISFIED = 0x911C;
    public static final int GL_CULL_FACE = 0xB44;
    public static final int GL_CURRENT_PROGRAM = 0x8B8D;
    public static final int GL_DEPTH24_STENCIL8 = 0x88F0;
    public static final int GL_DEPTH32F_STENCIL8 = 0x8CAD;
    public static final int GL_DEPTH_ATTACHMENT = 0x8D00;
    public static final int GL_DEPTH_BUFFER_BIT = 0x100;
    public static final int GL_DEPTH_COMPONENT16 = 0x81A5;
    public static final int GL_DEPTH_COMPONENT32F = 0x8CAC;
    public static final int GL_DEPTH_STENCIL_ATTACHMENT = 0x821A;
    public static final int GL_DEPTH_TEST = 0xB71;
    public static final int GL_DEPTH_WRITEMASK = 0xB72;
    public static final int GL_DITHER = 0xBD0;
    public static final int GL_DOUBLEBUFFER = 0xC32;
    public static final int GL_DRAW_BUFFER0 = 0x8825;
    public static final int GL_DRAW_FRAMEBUFFER = 0x8CA9;
    public static final int GL_DRAW_FRAMEBUFFER_BINDING = 0x8CA6;
    public static final int GL_DYNAMIC_DRAW = 0x88E8;
    public static final int GL_EQUAL = 0x202;
    public static final int GL_ALWAYS = 0x207;
    public static final int GL_FLOAT = 0x1406;
    public static final int GL_FRAGMENT_SHADER = 0x8B30;
    public static final int GL_FRAMEBUFFER = 0x8D40;
    public static final int GL_FRAMEBUFFER_ATTACHMENT_DEPTH_SIZE = 0x8216;
    public static final int GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME = 0x8CD1;
    public static final int GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE = 0x8CD0;
    public static final int GL_FRAMEBUFFER_ATTACHMENT_STENCIL_SIZE = 0x8217;
    public static final int GL_FRAMEBUFFER_BINDING = 0x8CA6;
    public static final int GL_FRAMEBUFFER_COMPLETE = 0x8CD5;
    public static final int GL_FRAMEBUFFER_SRGB = 0x8DB9;
    public static final int GL_FRONT = 0x404;
    public static final int GL_FRONT_LEFT = 0x400;
    public static final int GL_FUNC_ADD = 0x8006;
    public static final int GL_FUNC_REVERSE_SUBTRACT = 0x800B;
    public static final int GL_INCR = 0x1E02;
    public static final int GL_INVALID_OPERATION = 0x502;
    public static final int GL_KEEP = 0x1E00;
    public static final int GL_LESS = 0x201;
    public static final int GL_LINEAR = 0x2601;
    public static final int GL_LINEAR_MIPMAP_LINEAR = 0x2703;
    public static final int GL_LINES = 0x1;
    public static final int GL_LINE_LOOP = 0x2;
    public static final int GL_LINE_STRIP = 0x3;
    public static final int GL_LINK_STATUS = 0x8B82;
    public static final int GL_MAP_READ_BIT = 0x1;
    public static final int GL_MAX = 0x8008;
    public static final int GL_MAX_COLOR_ATTACHMENTS = 0x8CDF;
    public static final int GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS = 0x8B4D;
    public static final int GL_MAX_TEXTURE_MAX_ANISOTROPY = 0x84FF;
    public static final int GL_MAX_TEXTURE_SIZE = 0xD33;
    public static final int GL_MIRRORED_REPEAT = 0x8370;
    public static final int GL_NEAREST = 0x2600;
    public static final int GL_NONE = 0;
    public static final int GL_NO_ERROR = 0;
    public static final int GL_ONE = 1;
    public static final int GL_ONE_MINUS_SRC_ALPHA = 0x303;
    public static final int GL_PACK_ALIGNMENT = 0xD05;
    public static final int GL_PIXEL_PACK_BUFFER = 0x88EB;
    public static final int GL_PIXEL_PACK_BUFFER_BINDING = 0x88ED;
    public static final int GL_PIXEL_UNPACK_BUFFER = 0x88EC;
    public static final int GL_PIXEL_UNPACK_BUFFER_BINDING = 0x88EF;
    public static final int GL_POINTS = 0x0;
    public static final int GL_R32F = 0x822E;
    public static final int GL_R8 = 0x8229;
    public static final int GL_RASTERIZER_DISCARD = 0x8C89;
    public static final int GL_READ_BUFFER = 0xC02;
    public static final int GL_READ_FRAMEBUFFER = 0x8CA8;
    public static final int GL_READ_FRAMEBUFFER_BINDING = 0x8CAA;
    public static final int GL_RED = 0x1903;
    public static final int GL_RENDERBUFFER = 0x8D41;
    public static final int GL_RENDERBUFFER_BINDING = 0x8CA7;
    public static final int GL_RENDERBUFFER_HEIGHT = 0x8D43;
    public static final int GL_RENDERBUFFER_INTERNAL_FORMAT = 0x8D44;
    public static final int GL_RENDERBUFFER_SAMPLES = 0x8CAB;
    public static final int GL_RENDERBUFFER_WIDTH = 0x8D42;
    public static final int GL_REPEAT = 0x2901;
    public static final int GL_REPLACE = 0x1E01;
    public static final int GL_RGBA = 0x1908;
    public static final int GL_RGB = 0x1907;
    public static final int GL_RGB8 = 0x8051;
    public static final int GL_RGBA8 = 0x8058;
    public static final int GL_SAMPLER_BINDING = 0x8919;
    public static final int GL_SAMPLES = 0x80A9;
    public static final int GL_SCISSOR_BOX = 0xC10;
    public static final int GL_SCISSOR_TEST = 0xC11;
    public static final int GL_SRC_ALPHA = 0x302;
    public static final int GL_SRC_COLOR = 0x300;
    public static final int GL_STATIC_DRAW = 0x88E4;
    public static final int GL_STENCIL = 0x1802;
    public static final int GL_STENCIL_ATTACHMENT = 0x8D20;
    public static final int GL_STENCIL_BACK_FAIL = 0x8801;
    public static final int GL_STENCIL_BACK_FUNC = 0x8800;
    public static final int GL_STENCIL_BACK_PASS_DEPTH_FAIL = 0x8802;
    public static final int GL_STENCIL_BACK_PASS_DEPTH_PASS = 0x8803;
    public static final int GL_STENCIL_BACK_REF = 0x8CA3;
    public static final int GL_STENCIL_BACK_VALUE_MASK = 0x8CA4;
    public static final int GL_STENCIL_BACK_WRITEMASK = 0x8CA5;
    public static final int GL_STENCIL_BUFFER_BIT = 0x400;
    public static final int GL_STENCIL_CLEAR_VALUE = 0xB91;
    public static final int GL_STENCIL_FAIL = 0xB94;
    public static final int GL_STENCIL_FUNC = 0xB92;
    public static final int GL_STENCIL_INDEX8 = 0x8D48;
    public static final int GL_STENCIL_PASS_DEPTH_FAIL = 0xB95;
    public static final int GL_STENCIL_PASS_DEPTH_PASS = 0xB96;
    public static final int GL_STENCIL_REF = 0xB97;
    public static final int GL_STENCIL_TEST = 0xB90;
    public static final int GL_STENCIL_VALUE_MASK = 0xB93;
    public static final int GL_STENCIL_WRITEMASK = 0xB98;
    public static final int GL_STREAM_DRAW = 0x88E0;
    public static final int GL_STREAM_READ = 0x88E1;
    public static final int GL_SYNC_GPU_COMMANDS_COMPLETE = 0x9117;
    public static final int GL_TEXTURE = 0x1702;
    public static final int GL_TEXTURE0 = 0x84C0;
    public static final int GL_TEXTURE1 = 0x84C1;
    public static final int GL_TEXTURE2 = 0x84C2;
    public static final int GL_TEXTURE3 = 0x84C3;
    public static final int GL_TEXTURE4 = 0x84C4;
    public static final int GL_TEXTURE5 = 0x84C5;
    public static final int GL_TEXTURE6 = 0x84C6;
    public static final int GL_TEXTURE7 = 0x84C7;
    public static final int GL_TEXTURE8 = 0x84C8;
    public static final int GL_TEXTURE_2D = 0xDE1;
    public static final int GL_TEXTURE_BINDING_2D = 0x8069;
    public static final int GL_TEXTURE_MAG_FILTER = 0x2800;
    public static final int GL_TEXTURE_MAX_ANISOTROPY = 0x84FE;
    public static final int GL_TEXTURE_MIN_FILTER = 0x2801;
    public static final int GL_TEXTURE_WRAP_S = 0x2802;
    public static final int GL_TEXTURE_WRAP_T = 0x2803;
    public static final int GL_TRIANGLES = 0x4;
    public static final int GL_TRIANGLE_FAN = 0x6;
    public static final int GL_TRIANGLE_STRIP = 0x5;
    public static final int GL_UNPACK_ALIGNMENT = 0xCF5;
    public static final int GL_UNPACK_ROW_LENGTH = 0xCF2;
    public static final int GL_UNPACK_SKIP_PIXELS = 0xCF4;
    public static final int GL_UNPACK_SKIP_ROWS = 0xCF3;
    public static final int GL_UNSIGNED_BYTE = 0x1401;
    public static final int GL_RENDERER = 0x1F01;
    public static final int GL_EXTENSIONS = 0x1F03;
    public static final int GL_VERSION = 0x1F02;
    public static final int GL_VERTEX_ARRAY_BINDING = 0x85B5;
    public static final int GL_VERTEX_SHADER = 0x8B31;
    public static final int GL_VIEWPORT = 0xBA2;
    public static final int GL_ZERO = 0;

    public static void glActiveTexture(int texture) {
        driver().glActiveTexture(texture);
    }

    public static void glAttachShader(int program, int shader) {
        driver().glAttachShader(program, shader);
    }

    public static void glBindAttribLocation(int program, int index, CharSequence name) {
        driver().glBindAttribLocation(program, index, name);
    }

    public static void glBindBuffer(int target, int buffer) {
        driver().glBindBuffer(target, buffer);
    }

    public static void glBindFramebuffer(int target, int framebuffer) {
        driver().glBindFramebuffer(target, framebuffer);
    }

    public static void glBindRenderbuffer(int target, int renderbuffer) {
        driver().glBindRenderbuffer(target, renderbuffer);
    }

    public static void glBindSampler(int unit, int sampler) {
        driver().glBindSampler(unit, sampler);
    }

    public static void glBindTexture(int target, int texture) {
        driver().glBindTexture(target, texture);
    }

    public static void glBindVertexArray(int array) {
        driver().glBindVertexArray(array);
    }

    public static void glBlendEquation(int mode) {
        driver().glBlendEquation(mode);
    }

    public static void glBlendEquationSeparate(int modeRGB, int modeAlpha) {
        driver().glBlendEquationSeparate(modeRGB, modeAlpha);
    }

    public static void glBlendFunc(int sfactor, int dfactor) {
        driver().glBlendFunc(sfactor, dfactor);
    }

    public static void glBlendFuncSeparate(int sfactorRGB, int dfactorRGB, int sfactorAlpha, int dfactorAlpha) {
        driver().glBlendFuncSeparate(sfactorRGB, dfactorRGB, sfactorAlpha, dfactorAlpha);
    }

    public static void glBlitFramebuffer(int srcX0, int srcY0, int srcX1, int srcY1, int dstX0, int dstY0, int dstX1, int dstY1, int mask, int filter) {
        driver().glBlitFramebuffer(srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, mask, filter);
    }

    public static void glBufferData(int target, FloatBuffer data, int usage) {
        driver().glBufferData(target, data, usage);
    }

    public static void glBufferData(int target, long size, int usage) {
        driver().glBufferData(target, size, usage);
    }

    public static void glBufferSubData(int target, long offset, ByteBuffer data) {
        driver().glBufferSubData(target, offset, data);
    }

    public static void glBufferSubData(int target, long offset, FloatBuffer data) {
        driver().glBufferSubData(target, offset, data);
    }

    public static void glCopyTexImage2D(int target, int level, int internalformat, int x, int y, int width, int height, int border) {
        driver().glCopyTexImage2D(target, level, internalformat, x, y, width, height, border);
    }

    public static void glCopyTexSubImage2D(int target, int level, int xoffset, int yoffset, int x, int y, int width, int height) {
        driver().glCopyTexSubImage2D(target, level, xoffset, yoffset, x, y, width, height);
    }

    public static int glCheckFramebufferStatus(int target) {
        return driver().glCheckFramebufferStatus(target);
    }

    public static void glClear(int mask) {
        driver().glClear(mask);
    }

    public static void glClearBufferfv(int buffer, int drawbuffer, FloatBuffer value) {
        driver().glClearBufferfv(buffer, drawbuffer, value);
    }

    public static void glClearColor(float red, float green, float blue, float alpha) {
        driver().glClearColor(red, green, blue, alpha);
    }

    public static void glClearStencil(int s) {
        driver().glClearStencil(s);
    }

    public static int glClientWaitSync(long sync, int flags, long timeout) {
        return driver().glClientWaitSync(sync, flags, timeout);
    }

    public static void glColorMask(boolean red, boolean green, boolean blue, boolean alpha) {
        driver().glColorMask(red, green, blue, alpha);
    }

    public static void glCompileShader(int shader) {
        driver().glCompileShader(shader);
    }

    public static int glCreateProgram() {
        return driver().glCreateProgram();
    }

    public static int glCreateShader(int type) {
        return driver().glCreateShader(type);
    }

    public static void glDeleteBuffers(int buffer) {
        driver().glDeleteBuffers(buffer);
    }

    public static void glDeleteFramebuffers(int framebuffer) {
        driver().glDeleteFramebuffers(framebuffer);
    }

    public static void glDeleteProgram(int program) {
        driver().glDeleteProgram(program);
    }

    public static void glDeleteRenderbuffers(int renderbuffer) {
        driver().glDeleteRenderbuffers(renderbuffer);
    }

    public static void glDeleteShader(int shader) {
        driver().glDeleteShader(shader);
    }

    public static void glDeleteSync(long sync) {
        driver().glDeleteSync(sync);
    }

    public static void glDeleteTextures(int texture) {
        driver().glDeleteTextures(texture);
    }

    public static void glDeleteVertexArrays(int array) {
        driver().glDeleteVertexArrays(array);
    }

    public static void glDepthMask(boolean flag) {
        driver().glDepthMask(flag);
    }

    public static void glDetachShader(int program, int shader) {
        driver().glDetachShader(program, shader);
    }

    public static void glDisable(int target) {
        driver().glDisable(target);
    }

    public static void glDisableVertexAttribArray(int index) {
        driver().glDisableVertexAttribArray(index);
    }

    public static void glDrawArrays(int mode, int first, int count) {
        driver().glDrawArrays(mode, first, count);
    }

    public static void glDrawArraysInstanced(int mode, int first, int count, int primcount) {
        driver().glDrawArraysInstanced(mode, first, count, primcount);
    }

    public static void glDrawBuffers(int buf) {
        driver().glDrawBuffers(buf);
    }

    public static void glEnable(int target) {
        driver().glEnable(target);
    }

    public static void glEnableVertexAttribArray(int index) {
        driver().glEnableVertexAttribArray(index);
    }

    public static long glFenceSync(int condition, int flags) {
        return driver().glFenceSync(condition, flags);
    }

    public static void glFinish() {
        driver().glFinish();
    }

    public static void glFlush() {
        driver().glFlush();
    }

    public static void glFramebufferRenderbuffer(int target, int attachment, int renderbuffertarget, int renderbuffer) {
        driver().glFramebufferRenderbuffer(target, attachment, renderbuffertarget, renderbuffer);
    }

    public static void glFramebufferTexture2D(int target, int attachment, int textarget, int texture, int level) {
        driver().glFramebufferTexture2D(target, attachment, textarget, texture, level);
    }

    public static int glGenBuffers() {
        return driver().glGenBuffers();
    }

    public static int glGenFramebuffers() {
        return driver().glGenFramebuffers();
    }

    public static int glGenRenderbuffers() {
        return driver().glGenRenderbuffers();
    }

    public static int glGenTextures() {
        return driver().glGenTextures();
    }

    public static int glGenVertexArrays() {
        return driver().glGenVertexArrays();
    }

    public static void glGenerateMipmap(int target) {
        driver().glGenerateMipmap(target);
    }

    public static int glGetAttribLocation(int program, CharSequence name) {
        return driver().glGetAttribLocation(program, name);
    }

    public static boolean glGetBoolean(int pname) {
        return driver().glGetBoolean(pname);
    }

    public static void glGetBooleanv(int pname, ByteBuffer params) {
        driver().glGetBooleanv(pname, params);
    }

    public static int glGetError() {
        return driver().glGetError();
    }

    public static void glGetFloatv(int pname, float[] params) {
        driver().glGetFloatv(pname, params);
    }

    public static int glGetFramebufferAttachmentParameteri(int target, int attachment, int pname) {
        return driver().glGetFramebufferAttachmentParameteri(target, attachment, pname);
    }

    public static int glGetInteger(int pname) {
        return driver().glGetInteger(pname);
    }

    public static void glGetIntegerv(int pname, IntBuffer params) {
        driver().glGetIntegerv(pname, params);
    }

    public static void glGetIntegerv(int pname, int[] params) {
        driver().glGetIntegerv(pname, params);
    }

    public static String glGetProgramInfoLog(int program) {
        return driver().glGetProgramInfoLog(program);
    }

    public static int glGetProgrami(int program, int pname) {
        return driver().glGetProgrami(program, pname);
    }

    public static int glGetRenderbufferParameteri(int target, int pname) {
        return driver().glGetRenderbufferParameteri(target, pname);
    }

    public static String glGetShaderInfoLog(int shader) {
        return driver().glGetShaderInfoLog(shader);
    }

    public static int glGetShaderi(int shader, int pname) {
        return driver().glGetShaderi(shader, pname);
    }

    public static String glGetString(int name) {
        return driver().glGetString(name);
    }

    public static int glGetTexParameteri(int target, int pname) {
        return driver().glGetTexParameteri(target, pname);
    }

    public static int glGetUniformLocation(int program, CharSequence name) {
        return driver().glGetUniformLocation(program, name);
    }

    public static float glGetUniformf(int program, int location) {
        return driver().glGetUniformf(program, location);
    }

    public static int glGetUniformi(int program, int location) {
        return driver().glGetUniformi(program, location);
    }

    public static void glInvalidateFramebuffer(int target, int[] attachments) {
        driver().glInvalidateFramebuffer(target, attachments);
    }

    public static boolean glIsEnabled(int cap) {
        return driver().glIsEnabled(cap);
    }

    public static boolean glIsTexture(int texture) {
        return driver().glIsTexture(texture);
    }

    public static void glLinkProgram(int program) {
        driver().glLinkProgram(program);
    }

    public static ByteBuffer glMapBufferRange(int target, long offset, long length, int access, ByteBuffer reuse) {
        return driver().glMapBufferRange(target, offset, length, access, reuse);
    }

    public static void glPixelStorei(int pname, int param) {
        driver().glPixelStorei(pname, param);
    }

    public static void glReadBuffer(int src) {
        driver().glReadBuffer(src);
    }

    public static void glReadPixels(int x, int y, int width, int height, int format, int type, ByteBuffer pixels) {
        driver().glReadPixels(x, y, width, height, format, type, pixels);
    }

    public static void glReadPixels(int x, int y, int width, int height, int format, int type, long pixels) {
        driver().glReadPixels(x, y, width, height, format, type, pixels);
    }

    public static void glRenderbufferStorage(int target, int internalformat, int width, int height) {
        driver().glRenderbufferStorage(target, internalformat, width, height);
    }

    public static void glRenderbufferStorageMultisample(int target, int samples, int internalformat, int width, int height) {
        driver().glRenderbufferStorageMultisample(target, samples, internalformat, width, height);
    }

    public static void glScissor(int x, int y, int width, int height) {
        driver().glScissor(x, y, width, height);
    }

    public static void glShaderSource(int shader, CharSequence string) {
        driver().glShaderSource(shader, string);
    }

    public static void glStencilFunc(int func, int ref, int mask) {
        driver().glStencilFunc(func, ref, mask);
    }

    public static void glStencilFuncSeparate(int face, int func, int ref, int mask) {
        driver().glStencilFuncSeparate(face, func, ref, mask);
    }

    public static void glStencilMask(int mask) {
        driver().glStencilMask(mask);
    }

    public static void glStencilMaskSeparate(int face, int mask) {
        driver().glStencilMaskSeparate(face, mask);
    }

    public static void glStencilOp(int sfail, int dpfail, int dppass) {
        driver().glStencilOp(sfail, dpfail, dppass);
    }

    public static void glStencilOpSeparate(int face, int sfail, int dpfail, int dppass) {
        driver().glStencilOpSeparate(face, sfail, dpfail, dppass);
    }

    public static void glTexImage2D(int target, int level, int internalformat, int width, int height, int border, int format, int type, ByteBuffer pixels) {
        driver().glTexImage2D(target, level, internalformat, width, height, border, format, type, pixels);
    }

    public static void glTexImage2D(int target, int level, int internalformat, int width, int height, int border, int format, int type, FloatBuffer pixels) {
        driver().glTexImage2D(target, level, internalformat, width, height, border, format, type, pixels);
    }

    public static void glTexParameteri(int target, int pname, int param) {
        driver().glTexParameteri(target, pname, param);
    }

    public static void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width, int height, int format, int type, ByteBuffer pixels) {
        driver().glTexSubImage2D(target, level, xoffset, yoffset, width, height, format, type, pixels);
    }

    public static void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width, int height, int format, int type, FloatBuffer pixels) {
        driver().glTexSubImage2D(target, level, xoffset, yoffset, width, height, format, type, pixels);
    }

    public static void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width, int height, int format, int type, long pixels) {
        driver().glTexSubImage2D(target, level, xoffset, yoffset, width, height, format, type, pixels);
    }

    public static void glUniform1f(int location, float v0) {
        driver().glUniform1f(location, v0);
    }

    public static void glUniform1i(int location, int v0) {
        driver().glUniform1i(location, v0);
    }

    public static void glUniform1ui(int location, int v0) {
        driver().glUniform1ui(location, v0);
    }

    public static void glUniform2f(int location, float v0, float v1) {
        driver().glUniform2f(location, v0, v1);
    }

    public static void glUniform2i(int location, int v0, int v1) {
        driver().glUniform2i(location, v0, v1);
    }

    public static void glUniform3f(int location, float v0, float v1, float v2) {
        driver().glUniform3f(location, v0, v1, v2);
    }

    public static void glUniform4f(int location, float v0, float v1, float v2, float v3) {
        driver().glUniform4f(location, v0, v1, v2, v3);
    }

    public static void glUniform4i(int location, int v0, int v1, int v2, int v3) {
        driver().glUniform4i(location, v0, v1, v2, v3);
    }

    public static void glUniform1fv(int location, float[] value) {
        driver().glUniform1fv(location, value);
    }

    public static void glUniformMatrix4fv(int location, boolean transpose, float[] value) {
        driver().glUniformMatrix4fv(location, transpose, value);
    }

    public static boolean glUnmapBuffer(int target) {
        return driver().glUnmapBuffer(target);
    }

    public static void glUseProgram(int program) {
        driver().glUseProgram(program);
    }

    public static void glVertexAttribDivisor(int index, int divisor) {
        driver().glVertexAttribDivisor(index, divisor);
    }

    public static void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, long pointer) {
        driver().glVertexAttribPointer(index, size, type, normalized, stride, pointer);
    }

    public static void glViewport(int x, int y, int w, int h) {
        driver().glViewport(x, y, w, h);
    }
}

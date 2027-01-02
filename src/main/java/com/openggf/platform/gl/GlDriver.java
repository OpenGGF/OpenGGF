package com.openggf.platform.gl;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/**
 * Host binding for the renderer. Every call is made on the current GL context thread.
 * NIO arguments are direct, native-order buffers. Read and write from the current position
 * through the limit without changing either. Null pixel data allocates texture storage.
 * Array inputs start at index zero. Array outputs are sized by the caller for the
 * requested state. Buffer sizes and GPU buffer offsets are in bytes. A GPU offset
 * supplied as a long is never a client address. GLES bindings with int-sized offsets
 * should narrow with a range check. Sync handles and timeouts remain long.
 * Shader names and sources supplied by the renderer are strings.
 * Scalar and single-object convenience methods can use reusable one-element scratch.
 */
public interface GlDriver {
    /** Context setup hook for desktop callers which have already made a native context current. */
    default void initializeContext() {}

    /** Returns the same token while this context is alive and a fresh token after recreation. */
    Object contextIdentity();

    /** True for ES contexts. Used for GLSL headers and default-framebuffer conventions. */
    boolean isEmbedded();

    /**
     * Largest supported anisotropy for a texture. A value of one leaves ordinary filtering in place.
     * Both Android and desktop ES expose the extension list as a single string. Desktop core doesn't.
     */
    default int maxAnisotropy() {
        if (!isEmbedded()) return 1;
        String extensions = glGetString(GL.GL_EXTENSIONS);
        return extensions != null && (" " + extensions + " ").contains(" GL_EXT_texture_filter_anisotropic ")
                ? glGetInteger(GL.GL_MAX_TEXTURE_MAX_ANISOTROPY) : 1;
    }

    /** GLSL version for desktop shader source. ES contexts use their own header. */
    default int desktopGlslVersion() { return 410; }

    /**
     * Another context for another thread, which shares programs, buffers, textures and renderbuffers with the one that
     * is current here. Null where there can be none.
     */
    default GlAside.Context aside() { return null; }

    /** The unsupported case preserves the legacy desktop readback fallback. */
    default boolean supportsPixelPackBuffers() { return true; }

    /** Whether the host binding can pass GPU buffer offsets to texture uploads. */
    default boolean supportsPixelUnpackOffsets() { return true; }

    void glActiveTexture(int texture);

    void glAttachShader(int program, int shader);

    void glBindAttribLocation(int program, int index, CharSequence name);

    void glBindBuffer(int target, int buffer);

    void glBindFramebuffer(int target, int framebuffer);

    void glBindRenderbuffer(int target, int renderbuffer);

    void glBindSampler(int unit, int sampler);

    void glBindTexture(int target, int texture);

    void glBindVertexArray(int array);

    void glBlendEquation(int mode);

    void glBlendEquationSeparate(int modeRGB, int modeAlpha);

    void glBlendFunc(int sfactor, int dfactor);

    void glBlendFuncSeparate(int sfactorRGB, int dfactorRGB, int sfactorAlpha, int dfactorAlpha);

    void glBlitFramebuffer(int srcX0, int srcY0, int srcX1, int srcY1, int dstX0, int dstY0, int dstX1, int dstY1, int mask, int filter);

    void glBufferData(int target, FloatBuffer data, int usage);

    void glBufferData(int target, long size, int usage);

    void glBufferSubData(int target, long offset, ByteBuffer data);

    void glBufferSubData(int target, long offset, FloatBuffer data);

    void glCopyTexImage2D(int target, int level, int internalformat, int x, int y, int width, int height, int border);

    void glCopyTexSubImage2D(int target, int level, int xoffset, int yoffset, int x, int y, int width, int height);

    int glCheckFramebufferStatus(int target);

    void glClear(int mask);

    void glClearBufferfv(int buffer, int drawbuffer, FloatBuffer value);

    void glClearColor(float red, float green, float blue, float alpha);

    void glClearStencil(int s);

    int glClientWaitSync(long sync, int flags, long timeout);

    void glColorMask(boolean red, boolean green, boolean blue, boolean alpha);

    void glCompileShader(int shader);

    int glCreateProgram();

    int glCreateShader(int type);

    void glDeleteBuffers(int buffer);

    void glDeleteFramebuffers(int framebuffer);

    void glDeleteProgram(int program);

    void glDeleteRenderbuffers(int renderbuffer);

    void glDeleteShader(int shader);

    void glDeleteSync(long sync);

    void glDeleteTextures(int texture);

    void glDeleteVertexArrays(int array);

    void glDepthMask(boolean flag);

    void glDetachShader(int program, int shader);

    void glDisable(int target);

    void glDisableVertexAttribArray(int index);

    void glDrawArrays(int mode, int first, int count);

    void glDrawArraysInstanced(int mode, int first, int count, int primcount);

    /** Sets one draw-buffer slot. GLES30 takes count 1 and one enum. */
    void glDrawBuffers(int buf);

    void glEnable(int target);

    void glEnableVertexAttribArray(int index);

    long glFenceSync(int condition, int flags);

    void glFinish();

    void glFlush();

    void glFramebufferRenderbuffer(int target, int attachment, int renderbuffertarget, int renderbuffer);

    void glFramebufferTexture2D(int target, int attachment, int textarget, int texture, int level);

    int glGenBuffers();

    int glGenFramebuffers();

    int glGenRenderbuffers();

    int glGenTextures();

    int glGenVertexArrays();

    void glGenerateMipmap(int target);

    int glGetAttribLocation(int program, CharSequence name);

    boolean glGetBoolean(int pname);

    /** Writes one byte per GL boolean. COLOR_WRITEMASK uses four bytes. */
    void glGetBooleanv(int pname, ByteBuffer params);

    int glGetError();

    void glGetFloatv(int pname, float[] params);

    int glGetFramebufferAttachmentParameteri(int target, int attachment, int pname);

    int glGetInteger(int pname);

    void glGetIntegerv(int pname, IntBuffer params);

    void glGetIntegerv(int pname, int[] params);

    String glGetProgramInfoLog(int program);

    int glGetProgrami(int program, int pname);

    int glGetRenderbufferParameteri(int target, int pname);

    String glGetShaderInfoLog(int shader);

    int glGetShaderi(int shader, int pname);

    String glGetString(int name);

    int glGetTexParameteri(int target, int pname);

    int glGetUniformLocation(int program, CharSequence name);

    float glGetUniformf(int program, int location);

    int glGetUniformi(int program, int location);

    /**
     * Says that nobody needs what these attachments of the bound framebuffer hold. A phone's chip draws in tiles, and then
     * neither fetches them from memory nor stores them there. It is only a hint, so a host without it does nothing.
     */
    default void glInvalidateFramebuffer(int target, int[] attachments) {}

    boolean glIsEnabled(int cap);

    boolean glIsTexture(int texture);

    void glLinkProgram(int program);

    /**
     * Returns the mapped bytes, or null if mapping failed. The previous view is
     * an optional binding reuse hint. Its storage is invalid after unmap.
     */
    ByteBuffer glMapBufferRange(int target, long offset, long length, int access, ByteBuffer reuse);

    void glPixelStorei(int pname, int param);

    void glReadBuffer(int src);

    void glReadPixels(int x, int y, int width, int height, int format, int type, ByteBuffer pixels);

    void glReadPixels(int x, int y, int width, int height, int format, int type, long pixels);

    void glRenderbufferStorage(int target, int internalformat, int width, int height);

    void glRenderbufferStorageMultisample(int target, int samples, int internalformat, int width, int height);

    void glScissor(int x, int y, int width, int height);

    void glShaderSource(int shader, CharSequence string);

    void glStencilFunc(int func, int ref, int mask);

    void glStencilFuncSeparate(int face, int func, int ref, int mask);

    void glStencilMask(int mask);

    void glStencilMaskSeparate(int face, int mask);

    void glStencilOp(int sfail, int dpfail, int dppass);

    void glStencilOpSeparate(int face, int sfail, int dpfail, int dppass);

    void glTexImage2D(int target, int level, int internalformat, int width, int height, int border, int format, int type, ByteBuffer pixels);

    void glTexImage2D(int target, int level, int internalformat, int width, int height, int border, int format, int type, FloatBuffer pixels);

    void glTexParameteri(int target, int pname, int param);

    void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width, int height, int format, int type, ByteBuffer pixels);

    void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width, int height, int format, int type, FloatBuffer pixels);

    void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width, int height, int format, int type, long pixels);

    void glUniform1f(int location, float v0);

    void glUniform1i(int location, int v0);

    void glUniform1ui(int location, int v0);

    void glUniform2f(int location, float v0, float v1);

    void glUniform2i(int location, int v0, int v1);

    void glUniform3f(int location, float v0, float v1, float v2);

    void glUniform4f(int location, float v0, float v1, float v2, float v3);

    void glUniform4i(int location, int v0, int v1, int v2, int v3);

    void glUniform1fv(int location, float[] value);

    /** Column-major matrices. Count is value.length / 16 and transpose is false. */
    void glUniformMatrix4fv(int location, boolean transpose, float[] value);

    boolean glUnmapBuffer(int target);

    void glUseProgram(int program);

    void glVertexAttribDivisor(int index, int divisor);

    void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, long pointer);

    void glViewport(int x, int y, int w, int h);
}

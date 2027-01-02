package com.openggf.desktop;

import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlAside;
import com.openggf.platform.gl.GlDriver;
import org.lwjgl.system.NativeResource;
import org.lwjgl.opengles.GLES;
import org.lwjgl.opengles.GLES20;
import org.lwjgl.opengles.GLES30;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/** ES 3.0 binding for Linux windows and offscreen rendering. Android supplies its own GLES30 binding. */
final class LwjglGlesDriver implements GlDriver {
    /**
     * The context is already current on this thread. Desktop hosts can also write
     * native state outside the renderer, so do not install Android's GlesState cache.
     */
    static NativeResource bindCurrent() {
        GlDriver previous = GL.driver();
        LwjglGlesDriver driver = new LwjglGlesDriver();
        driver.initializeContext();
        GL.install(driver);
        return () -> {
            GL.install(previous);
            GLES.setCapabilities(null);
        };
    }

    // EGL may grant a window without the requested stencil. Native sprite
    // coverage needs eight bits and cannot attach scratch storage to a window.
    static boolean hasWindowStencil() {
        return GLES20.glGetInteger(GLES20.GL_STENCIL_BITS) == 8;
    }

    @Override public void initializeContext() {
        if (!GLES.createCapabilities().GLES30) {
            GLES.setCapabilities(null);
            throw new IllegalStateException("OpenGL ES 3.0 required");
        }
    }

    @Override public Object contextIdentity() {
        return GLES.getCapabilities();
    }

    @Override public GlAside.Context aside() {
        var capabilities = GLES.getCapabilities();
        return DesktopAside.open(new LwjglGlesDriver(), () -> GLES.setCapabilities(capabilities), () -> GLES.setCapabilities(null));
    }

    @Override public boolean isEmbedded() {
        return true;
    }

    @Override public void glActiveTexture(int texture) {
        GLES20.glActiveTexture(texture);
    }

    @Override public void glAttachShader(int program, int shader) {
        GLES20.glAttachShader(program, shader);
    }

    @Override public void glBindAttribLocation(int program, int index, CharSequence name) {
        GLES20.glBindAttribLocation(program, index, name);
    }

    @Override public void glBindBuffer(int target, int buffer) {
        GLES20.glBindBuffer(target, buffer);
    }

    @Override public void glBindFramebuffer(int target, int framebuffer) {
        GLES20.glBindFramebuffer(target, framebuffer);
    }

    @Override public void glBindRenderbuffer(int target, int renderbuffer) {
        GLES20.glBindRenderbuffer(target, renderbuffer);
    }

    @Override public void glBindSampler(int unit, int sampler) {
        GLES30.glBindSampler(unit, sampler);
    }

    @Override public void glBindTexture(int target, int texture) {
        GLES20.glBindTexture(target, texture);
    }

    @Override public void glBindVertexArray(int array) {
        GLES30.glBindVertexArray(array);
    }

    @Override public void glBlendEquation(int mode) {
        GLES20.glBlendEquation(mode);
    }

    @Override public void glBlendEquationSeparate(int modeRGB, int modeAlpha) {
        GLES20.glBlendEquationSeparate(modeRGB, modeAlpha);
    }

    @Override public void glBlendFunc(int sfactor, int dfactor) {
        GLES20.glBlendFunc(sfactor, dfactor);
    }

    @Override public void glBlendFuncSeparate(int sfactorRGB, int dfactorRGB, int sfactorAlpha, int dfactorAlpha) {
        GLES20.glBlendFuncSeparate(sfactorRGB, dfactorRGB, sfactorAlpha, dfactorAlpha);
    }

    @Override public void glBlitFramebuffer(int srcX0, int srcY0, int srcX1, int srcY1, int dstX0, int dstY0, int dstX1, int dstY1, int mask, int filter) {
        GLES30.glBlitFramebuffer(srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, mask, filter);
    }

    @Override public void glBufferData(int target, FloatBuffer data, int usage) {
        GLES20.glBufferData(target, data, usage);
    }

    @Override public void glBufferData(int target, long size, int usage) {
        GLES20.glBufferData(target, size, usage);
    }

    @Override public void glBufferSubData(int target, long offset, ByteBuffer data) {
        GLES20.glBufferSubData(target, offset, data);
    }

    @Override public void glBufferSubData(int target, long offset, FloatBuffer data) {
        GLES20.glBufferSubData(target, offset, data);
    }

    @Override public void glCopyTexImage2D(int target, int level, int internalformat, int x, int y, int width, int height, int border) {
        GLES20.glCopyTexImage2D(target, level, internalformat, x, y, width, height, border);
    }

    @Override public void glCopyTexSubImage2D(int target, int level, int xoffset, int yoffset, int x, int y, int width, int height) {
        GLES20.glCopyTexSubImage2D(target, level, xoffset, yoffset, x, y, width, height);
    }

    @Override public int glCheckFramebufferStatus(int target) {
        return GLES20.glCheckFramebufferStatus(target);
    }

    @Override public void glClear(int mask) {
        GLES20.glClear(mask);
    }

    @Override public void glClearBufferfv(int buffer, int drawbuffer, FloatBuffer value) {
        GLES30.glClearBufferfv(buffer, drawbuffer, value);
    }

    @Override public void glClearColor(float red, float green, float blue, float alpha) {
        GLES20.glClearColor(red, green, blue, alpha);
    }

    @Override public void glClearStencil(int s) {
        GLES20.glClearStencil(s);
    }

    @Override public int glClientWaitSync(long sync, int flags, long timeout) {
        return GLES30.glClientWaitSync(sync, flags, timeout);
    }

    @Override public void glColorMask(boolean red, boolean green, boolean blue, boolean alpha) {
        GLES20.glColorMask(red, green, blue, alpha);
    }

    @Override public void glCompileShader(int shader) {
        GLES20.glCompileShader(shader);
    }

    @Override public int glCreateProgram() {
        return GLES20.glCreateProgram();
    }

    @Override public int glCreateShader(int type) {
        return GLES20.glCreateShader(type);
    }

    @Override public void glDeleteBuffers(int buffer) {
        GLES20.glDeleteBuffers(buffer);
    }

    @Override public void glDeleteFramebuffers(int framebuffer) {
        GLES20.glDeleteFramebuffers(framebuffer);
    }

    @Override public void glDeleteProgram(int program) {
        GLES20.glDeleteProgram(program);
    }

    @Override public void glDeleteRenderbuffers(int renderbuffer) {
        GLES20.glDeleteRenderbuffers(renderbuffer);
    }

    @Override public void glDeleteShader(int shader) {
        GLES20.glDeleteShader(shader);
    }

    @Override public void glDeleteSync(long sync) {
        GLES30.glDeleteSync(sync);
    }

    @Override public void glDeleteTextures(int texture) {
        GLES20.glDeleteTextures(texture);
    }

    @Override public void glDeleteVertexArrays(int array) {
        GLES30.glDeleteVertexArrays(array);
    }

    @Override public void glDepthMask(boolean flag) {
        GLES20.glDepthMask(flag);
    }

    @Override public void glDetachShader(int program, int shader) {
        GLES20.glDetachShader(program, shader);
    }

    @Override public void glDisable(int target) {
        GLES20.glDisable(target);
    }

    @Override public void glDisableVertexAttribArray(int index) {
        GLES20.glDisableVertexAttribArray(index);
    }

    @Override public void glDrawArrays(int mode, int first, int count) {
        GLES20.glDrawArrays(mode, first, count);
    }

    @Override public void glDrawArraysInstanced(int mode, int first, int count, int primcount) {
        GLES30.glDrawArraysInstanced(mode, first, count, primcount);
    }

    @Override public void glDrawBuffers(int buf) {
        GLES30.glDrawBuffers(buf);
    }

    @Override public void glEnable(int target) {
        GLES20.glEnable(target);
    }

    @Override public void glEnableVertexAttribArray(int index) {
        GLES20.glEnableVertexAttribArray(index);
    }

    @Override public long glFenceSync(int condition, int flags) {
        return GLES30.glFenceSync(condition, flags);
    }

    @Override public void glFinish() {
        GLES20.glFinish();
    }

    @Override public void glFlush() {
        GLES20.glFlush();
    }

    @Override public void glFramebufferRenderbuffer(int target, int attachment, int renderbuffertarget, int renderbuffer) {
        GLES20.glFramebufferRenderbuffer(target, attachment, renderbuffertarget, renderbuffer);
    }

    @Override public void glFramebufferTexture2D(int target, int attachment, int textarget, int texture, int level) {
        GLES20.glFramebufferTexture2D(target, attachment, textarget, texture, level);
    }

    @Override public int glGenBuffers() {
        return GLES20.glGenBuffers();
    }

    @Override public int glGenFramebuffers() {
        return GLES20.glGenFramebuffers();
    }

    @Override public int glGenRenderbuffers() {
        return GLES20.glGenRenderbuffers();
    }

    @Override public int glGenTextures() {
        return GLES20.glGenTextures();
    }

    @Override public int glGenVertexArrays() {
        return GLES30.glGenVertexArrays();
    }

    @Override public void glGenerateMipmap(int target) {
        GLES20.glGenerateMipmap(target);
    }

    @Override public int glGetAttribLocation(int program, CharSequence name) {
        return GLES20.glGetAttribLocation(program, name);
    }

    @Override public boolean glGetBoolean(int pname) {
        return GLES20.glGetBoolean(pname);
    }

    @Override public void glGetBooleanv(int pname, ByteBuffer params) {
        GLES20.glGetBooleanv(pname, params);
    }

    @Override public int glGetError() {
        return GLES20.glGetError();
    }

    @Override public void glGetFloatv(int pname, float[] params) {
        GLES20.glGetFloatv(pname, params);
    }

    @Override public int glGetFramebufferAttachmentParameteri(int target, int attachment, int pname) {
        return GLES20.glGetFramebufferAttachmentParameteri(target, attachment, pname);
    }

    @Override public int glGetInteger(int pname) {
        return GLES20.glGetInteger(pname);
    }

    @Override public void glGetIntegerv(int pname, IntBuffer params) {
        GLES20.glGetIntegerv(pname, params);
    }

    @Override public void glGetIntegerv(int pname, int[] params) {
        GLES20.glGetIntegerv(pname, params);
    }

    @Override public String glGetProgramInfoLog(int program) {
        return GLES20.glGetProgramInfoLog(program);
    }

    @Override public int glGetProgrami(int program, int pname) {
        return GLES20.glGetProgrami(program, pname);
    }

    @Override public int glGetRenderbufferParameteri(int target, int pname) {
        return GLES20.glGetRenderbufferParameteri(target, pname);
    }

    @Override public String glGetShaderInfoLog(int shader) {
        return GLES20.glGetShaderInfoLog(shader);
    }

    @Override public int glGetShaderi(int shader, int pname) {
        return GLES20.glGetShaderi(shader, pname);
    }

    @Override public String glGetString(int name) {
        return GLES20.glGetString(name);
    }

    @Override public int glGetTexParameteri(int target, int pname) {
        return GLES20.glGetTexParameteri(target, pname);
    }

    @Override public int glGetUniformLocation(int program, CharSequence name) {
        return GLES20.glGetUniformLocation(program, name);
    }

    @Override public float glGetUniformf(int program, int location) {
        return GLES20.glGetUniformf(program, location);
    }

    @Override public int glGetUniformi(int program, int location) {
        return GLES20.glGetUniformi(program, location);
    }

    @Override public void glInvalidateFramebuffer(int target, int[] attachments) {
        GLES30.glInvalidateFramebuffer(target, attachments);
    }

    @Override public boolean glIsEnabled(int cap) {
        return GLES20.glIsEnabled(cap);
    }

    @Override public boolean glIsTexture(int texture) {
        return GLES20.glIsTexture(texture);
    }

    @Override public void glLinkProgram(int program) {
        GLES20.glLinkProgram(program);
    }

    @Override public ByteBuffer glMapBufferRange(int target, long offset, long length, int access, ByteBuffer reuse) {
        return GLES30.glMapBufferRange(target, offset, length, access, reuse);
    }

    @Override public void glPixelStorei(int pname, int param) {
        GLES20.glPixelStorei(pname, param);
    }

    @Override public void glReadBuffer(int src) {
        GLES30.glReadBuffer(src);
    }

    @Override public void glReadPixels(int x, int y, int width, int height, int format, int type, ByteBuffer pixels) {
        GLES20.glReadPixels(x, y, width, height, format, type, pixels);
    }

    @Override public void glReadPixels(int x, int y, int width, int height, int format, int type, long pixels) {
        GLES20.glReadPixels(x, y, width, height, format, type, pixels);
    }

    @Override public void glRenderbufferStorage(int target, int internalformat, int width, int height) {
        GLES20.glRenderbufferStorage(target, internalformat, width, height);
    }

    @Override public void glRenderbufferStorageMultisample(int target, int samples, int internalformat, int width, int height) {
        GLES30.glRenderbufferStorageMultisample(target, samples, internalformat, width, height);
    }

    @Override public void glScissor(int x, int y, int width, int height) {
        GLES20.glScissor(x, y, width, height);
    }

    @Override public void glShaderSource(int shader, CharSequence string) {
        GLES20.glShaderSource(shader, string);
    }

    @Override public void glStencilFunc(int func, int ref, int mask) {
        GLES20.glStencilFunc(func, ref, mask);
    }

    @Override public void glStencilFuncSeparate(int face, int func, int ref, int mask) {
        GLES20.glStencilFuncSeparate(face, func, ref, mask);
    }

    @Override public void glStencilMask(int mask) {
        GLES20.glStencilMask(mask);
    }

    @Override public void glStencilMaskSeparate(int face, int mask) {
        GLES20.glStencilMaskSeparate(face, mask);
    }

    @Override public void glStencilOp(int sfail, int dpfail, int dppass) {
        GLES20.glStencilOp(sfail, dpfail, dppass);
    }

    @Override public void glStencilOpSeparate(int face, int sfail, int dpfail, int dppass) {
        GLES20.glStencilOpSeparate(face, sfail, dpfail, dppass);
    }

    @Override public void glTexImage2D(int target, int level, int internalformat, int width, int height, int border, int format, int type, ByteBuffer pixels) {
        GLES20.glTexImage2D(target, level, internalformat, width, height, border, format, type, pixels);
    }

    @Override public void glTexImage2D(int target, int level, int internalformat, int width, int height, int border, int format, int type, FloatBuffer pixels) {
        GLES20.glTexImage2D(target, level, internalformat, width, height, border, format, type, pixels);
    }

    @Override public void glTexParameteri(int target, int pname, int param) {
        GLES20.glTexParameteri(target, pname, param);
    }

    @Override public void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width, int height, int format, int type, ByteBuffer pixels) {
        GLES20.glTexSubImage2D(target, level, xoffset, yoffset, width, height, format, type, pixels);
    }

    @Override public void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width, int height, int format, int type, FloatBuffer pixels) {
        GLES20.glTexSubImage2D(target, level, xoffset, yoffset, width, height, format, type, pixels);
    }

    @Override public void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width, int height, int format, int type, long pixels) {
        GLES20.glTexSubImage2D(target, level, xoffset, yoffset, width, height, format, type, pixels);
    }

    @Override public void glUniform1f(int location, float v0) {
        GLES20.glUniform1f(location, v0);
    }

    @Override public void glUniform1i(int location, int v0) {
        GLES20.glUniform1i(location, v0);
    }

    @Override public void glUniform1ui(int location, int v0) {
        GLES30.glUniform1ui(location, v0);
    }

    @Override public void glUniform2f(int location, float v0, float v1) {
        GLES20.glUniform2f(location, v0, v1);
    }

    @Override public void glUniform2i(int location, int v0, int v1) {
        GLES20.glUniform2i(location, v0, v1);
    }

    @Override public void glUniform3f(int location, float v0, float v1, float v2) {
        GLES20.glUniform3f(location, v0, v1, v2);
    }

    @Override public void glUniform4f(int location, float v0, float v1, float v2, float v3) {
        GLES20.glUniform4f(location, v0, v1, v2, v3);
    }

    @Override public void glUniform4i(int location, int v0, int v1, int v2, int v3) {
        GLES20.glUniform4i(location, v0, v1, v2, v3);
    }

    @Override public void glUniform1fv(int location, float[] value) {
        GLES20.glUniform1fv(location, value);
    }

    @Override public void glUniformMatrix4fv(int location, boolean transpose, float[] value) {
        GLES20.glUniformMatrix4fv(location, transpose, value);
    }

    @Override public boolean glUnmapBuffer(int target) {
        return GLES30.glUnmapBuffer(target);
    }

    @Override public void glUseProgram(int program) {
        GLES20.glUseProgram(program);
    }

    @Override public void glVertexAttribDivisor(int index, int divisor) {
        GLES30.glVertexAttribDivisor(index, divisor);
    }

    @Override public void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, long pointer) {
        GLES20.glVertexAttribPointer(index, size, type, normalized, stride, pointer);
    }

    @Override public void glViewport(int x, int y, int w, int h) {
        GLES20.glViewport(x, y, w, h);
    }
}

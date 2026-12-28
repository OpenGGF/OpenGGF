package com.openggf.android;

import android.opengl.GLES30;

import com.openggf.platform.gl.GlDriver;
import com.openggf.platform.PerformanceReport;
import static com.openggf.platform.FrameDiagnostics.Phase.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/** JNI bindings provided by Android for the engine's OpenGL ES 3.0 operations. */
final class AndroidGlDriver implements GlDriver {
    private final ScalarUniforms uniforms = new ScalarUniforms();
    private final Object identity = new Object();
    private final int[] integers = new int[16];
    private final float[] floats = new float[16];
    private final boolean[] booleans = new boolean[4];

    @Override public Object contextIdentity() { return identity; }
    @Override public boolean isEmbedded() { return true; }
    @Override public boolean supportsPixelUnpackOffsets() { return false; }

    @Override public void glActiveTexture(int texture) {
        GLES30.glActiveTexture(texture);
    }

    @Override public void glAttachShader(int program, int shader) {
        GLES30.glAttachShader(program, shader);
    }

    @Override public void glBindAttribLocation(int program, int index, CharSequence name) {
        GLES30.glBindAttribLocation(program, index, name.toString());
    }

    @Override public void glBindBuffer(int target, int buffer) {
        GLES30.glBindBuffer(target, buffer);
    }

    @Override public void glBindFramebuffer(int target, int framebuffer) {
        long start = PerformanceReport.beginGl();
        GLES30.glBindFramebuffer(target, framebuffer);
        if (start >= 0) PerformanceReport.endGl(start, DRAW_SUBMIT);
    }

    @Override public void glBindRenderbuffer(int target, int renderbuffer) {
        GLES30.glBindRenderbuffer(target, renderbuffer);
    }

    @Override public void glBindSampler(int unit, int sampler) {
        GLES30.glBindSampler(unit, sampler);
    }

    @Override public void glBindTexture(int target, int texture) {
        GLES30.glBindTexture(target, texture);
    }

    @Override public void glBindVertexArray(int array) {
        GLES30.glBindVertexArray(array);
    }

    @Override public void glBlendEquation(int mode) {
        GLES30.glBlendEquation(mode);
    }

    @Override public void glBlendEquationSeparate(int modeRGB, int modeAlpha) {
        GLES30.glBlendEquationSeparate(modeRGB, modeAlpha);
    }

    @Override public void glBlendFunc(int sfactor, int dfactor) {
        GLES30.glBlendFunc(sfactor, dfactor);
    }

    @Override public void glBlendFuncSeparate(int sfactorRGB, int dfactorRGB, int sfactorAlpha, int dfactorAlpha) {
        GLES30.glBlendFuncSeparate(sfactorRGB, dfactorRGB, sfactorAlpha, dfactorAlpha);
    }

    @Override public void glBlitFramebuffer(int srcX0, int srcY0, int srcX1, int srcY1, int dstX0, int dstY0, int dstX1, int dstY1, int mask, int filter) {
        long start = PerformanceReport.beginGl();
        GLES30.glBlitFramebuffer(srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, mask, filter);
        if (start >= 0) PerformanceReport.endGl(start, DRAW_SUBMIT);
    }

    @Override public void glBufferData(int target, FloatBuffer data, int usage) {
        long start = PerformanceReport.beginGl();
        GLES30.glBufferData(target, data.remaining() * Float.BYTES, data, usage);
        if (start >= 0) PerformanceReport.endGl(start, DRAW_BUFFER);
    }

    @Override public void glBufferData(int target, long size, int usage) {
        long start = PerformanceReport.beginGl();
        GLES30.glBufferData(target, Math.toIntExact(size), null, usage);
        if (start >= 0) PerformanceReport.endGl(start, DRAW_BUFFER);
    }

    @Override public void glBufferSubData(int target, long offset, ByteBuffer data) {
        long start = PerformanceReport.beginGl();
        GLES30.glBufferSubData(target, Math.toIntExact(offset), data.remaining(), data);
        if (start >= 0) PerformanceReport.endGl(start, DRAW_BUFFER);
    }

    @Override public void glBufferSubData(int target, long offset, FloatBuffer data) {
        long start = PerformanceReport.beginGl();
        GLES30.glBufferSubData(target, Math.toIntExact(offset), Math.multiplyExact(data.remaining(), Float.BYTES), data);
        if (start >= 0) PerformanceReport.endGl(start, DRAW_BUFFER);
    }

    @Override public void glCopyTexImage2D(int target, int level, int internalformat, int x, int y, int width, int height, int border) {
        long start = PerformanceReport.beginGl();
        GLES30.glCopyTexImage2D(target, level, internalformat, x, y, width, height, border);
        if (start >= 0) PerformanceReport.endGl(start, DRAW_TEXTURE);
    }

    @Override public void glCopyTexSubImage2D(int target, int level, int xoffset, int yoffset, int x, int y, int width, int height) {
        long start = PerformanceReport.beginGl();
        GLES30.glCopyTexSubImage2D(target, level, xoffset, yoffset, x, y, width, height);
        if (start >= 0) PerformanceReport.endGl(start, DRAW_TEXTURE);
    }

    @Override public int glCheckFramebufferStatus(int target) {
        return GLES30.glCheckFramebufferStatus(target);
    }

    @Override public void glClear(int mask) {
        long start = PerformanceReport.beginGl();
        GLES30.glClear(mask);
        if (start >= 0) PerformanceReport.endGl(start, DRAW_SUBMIT);
    }

    @Override public void glClearBufferfv(int buffer, int drawbuffer, FloatBuffer value) {
        long start = PerformanceReport.beginGl();
        GLES30.glClearBufferfv(buffer, drawbuffer, value);
        if (start >= 0) PerformanceReport.endGl(start, DRAW_SUBMIT);
    }

    @Override public void glClearColor(float red, float green, float blue, float alpha) {
        GLES30.glClearColor(red, green, blue, alpha);
    }

    @Override public void glClearStencil(int s) {
        GLES30.glClearStencil(s);
    }

    @Override public int glClientWaitSync(long sync, int flags, long timeout) {
        return GLES30.glClientWaitSync(sync, flags, timeout);
    }

    @Override public void glColorMask(boolean red, boolean green, boolean blue, boolean alpha) {
        GLES30.glColorMask(red, green, blue, alpha);
    }

    @Override public void glCompileShader(int shader) {
        GLES30.glCompileShader(shader);
    }

    @Override public int glCreateProgram() {
        return GLES30.glCreateProgram();
    }

    @Override public int glCreateShader(int type) {
        return GLES30.glCreateShader(type);
    }

    @Override public void glDeleteBuffers(int buffer) {
        integers[0] = buffer;
        GLES30.glDeleteBuffers(1, integers, 0);
    }

    @Override public void glDeleteFramebuffers(int framebuffer) {
        integers[0] = framebuffer;
        GLES30.glDeleteFramebuffers(1, integers, 0);
    }

    @Override public void glDeleteProgram(int program) {
        uniforms.invalidate();
        GLES30.glDeleteProgram(program);
    }

    @Override public void glDeleteRenderbuffers(int renderbuffer) {
        integers[0] = renderbuffer;
        GLES30.glDeleteRenderbuffers(1, integers, 0);
    }

    @Override public void glDeleteShader(int shader) {
        GLES30.glDeleteShader(shader);
    }

    @Override public void glDeleteSync(long sync) {
        GLES30.glDeleteSync(sync);
    }

    @Override public void glDeleteTextures(int texture) {
        integers[0] = texture;
        GLES30.glDeleteTextures(1, integers, 0);
    }

    @Override public void glDeleteVertexArrays(int array) {
        integers[0] = array;
        GLES30.glDeleteVertexArrays(1, integers, 0);
    }

    @Override public void glDepthMask(boolean flag) {
        GLES30.glDepthMask(flag);
    }

    @Override public void glDetachShader(int program, int shader) {
        GLES30.glDetachShader(program, shader);
    }

    @Override public void glDisable(int target) {
        GLES30.glDisable(target);
    }

    @Override public void glDisableVertexAttribArray(int index) {
        GLES30.glDisableVertexAttribArray(index);
    }

    @Override public void glDrawArrays(int mode, int first, int count) {
        long start = PerformanceReport.beginGl();
        GLES30.glDrawArrays(mode, first, count);
        if (start >= 0) PerformanceReport.endGl(start, DRAW_SUBMIT);
    }

    @Override public void glDrawArraysInstanced(int mode, int first, int count, int primcount) {
        long start = PerformanceReport.beginGl();
        GLES30.glDrawArraysInstanced(mode, first, count, primcount);
        if (start >= 0) PerformanceReport.endGl(start, DRAW_SUBMIT);
    }

    @Override public void glDrawBuffers(int buf) {
        integers[0] = buf;
        long start = PerformanceReport.beginGl();
        GLES30.glDrawBuffers(1, integers, 0);
        if (start >= 0) PerformanceReport.endGl(start, DRAW_SUBMIT);
    }

    @Override public void glEnable(int target) {
        GLES30.glEnable(target);
    }

    @Override public void glEnableVertexAttribArray(int index) {
        GLES30.glEnableVertexAttribArray(index);
    }

    @Override public long glFenceSync(int condition, int flags) {
        return GLES30.glFenceSync(condition, flags);
    }

    @Override public void glFinish() {
        GLES30.glFinish();
    }

    @Override public void glFlush() {
        GLES30.glFlush();
    }

    @Override public void glFramebufferRenderbuffer(int target, int attachment, int renderbuffertarget, int renderbuffer) {
        long start = PerformanceReport.beginGl();
        GLES30.glFramebufferRenderbuffer(target, attachment, renderbuffertarget, renderbuffer);
        if (start >= 0) PerformanceReport.endGl(start, DRAW_SUBMIT);
    }

    @Override public void glFramebufferTexture2D(int target, int attachment, int textarget, int texture, int level) {
        long start = PerformanceReport.beginGl();
        GLES30.glFramebufferTexture2D(target, attachment, textarget, texture, level);
        if (start >= 0) PerformanceReport.endGl(start, DRAW_SUBMIT);
    }

    @Override public int glGenBuffers() {
        GLES30.glGenBuffers(1, integers, 0);
        return integers[0];
    }

    @Override public int glGenFramebuffers() {
        GLES30.glGenFramebuffers(1, integers, 0);
        return integers[0];
    }

    @Override public int glGenRenderbuffers() {
        GLES30.glGenRenderbuffers(1, integers, 0);
        return integers[0];
    }

    @Override public int glGenTextures() {
        GLES30.glGenTextures(1, integers, 0);
        return integers[0];
    }

    @Override public int glGenVertexArrays() {
        GLES30.glGenVertexArrays(1, integers, 0);
        return integers[0];
    }

    @Override public void glGenerateMipmap(int target) {
        GLES30.glGenerateMipmap(target);
    }

    @Override public int glGetAttribLocation(int program, CharSequence name) {
        return GLES30.glGetAttribLocation(program, name.toString());
    }

    @Override public boolean glGetBoolean(int pname) {
        GLES30.glGetBooleanv(pname, booleans, 0);
        return booleans[0];
    }

    @Override public void glGetBooleanv(int pname, ByteBuffer params) {
        GLES30.glGetBooleanv(pname, booleans, 0);
        int count = pname == GLES30.GL_COLOR_WRITEMASK ? 4 : 1;
        for (int i = 0; i < count; i++) params.put(params.position() + i, (byte) (booleans[i] ? 1 : 0));
    }

    @Override public int glGetError() {
        return GLES30.glGetError();
    }

    @Override public void glGetFloatv(int pname, float[] params) {
        GLES30.glGetFloatv(pname, params, 0);
    }

    @Override public int glGetFramebufferAttachmentParameteri(int target, int attachment, int pname) {
        GLES30.glGetFramebufferAttachmentParameteriv(target, attachment, pname, integers, 0);
        return integers[0];
    }

    @Override public int glGetInteger(int pname) {
        GLES30.glGetIntegerv(pname, integers, 0);
        return integers[0];
    }

    @Override public void glGetIntegerv(int pname, IntBuffer params) {
        GLES30.glGetIntegerv(pname, params);
    }

    @Override public void glGetIntegerv(int pname, int[] params) {
        GLES30.glGetIntegerv(pname, params, 0);
    }

    @Override public String glGetProgramInfoLog(int program) {
        return GLES30.glGetProgramInfoLog(program);
    }

    @Override public int glGetProgrami(int program, int pname) {
        GLES30.glGetProgramiv(program, pname, integers, 0);
        return integers[0];
    }

    @Override public int glGetRenderbufferParameteri(int target, int pname) {
        GLES30.glGetRenderbufferParameteriv(target, pname, integers, 0);
        return integers[0];
    }

    @Override public String glGetShaderInfoLog(int shader) {
        return GLES30.glGetShaderInfoLog(shader);
    }

    @Override public int glGetShaderi(int shader, int pname) {
        GLES30.glGetShaderiv(shader, pname, integers, 0);
        return integers[0];
    }

    @Override public String glGetString(int name) {
        return GLES30.glGetString(name);
    }

    @Override public int glGetTexParameteri(int target, int pname) {
        GLES30.glGetTexParameteriv(target, pname, integers, 0);
        return integers[0];
    }

    @Override public int glGetUniformLocation(int program, CharSequence name) {
        return GLES30.glGetUniformLocation(program, name.toString());
    }

    @Override public float glGetUniformf(int program, int location) {
        GLES30.glGetUniformfv(program, location, floats, 0);
        return floats[0];
    }

    @Override public int glGetUniformi(int program, int location) {
        GLES30.glGetUniformiv(program, location, integers, 0);
        return integers[0];
    }

    @Override public boolean glIsEnabled(int cap) {
        return GLES30.glIsEnabled(cap);
    }

    @Override public boolean glIsTexture(int texture) {
        return GLES30.glIsTexture(texture);
    }

    @Override public void glLinkProgram(int program) {
        uniforms.invalidate();
        GLES30.glLinkProgram(program);
    }

    @Override public ByteBuffer glMapBufferRange(int target, long offset, long length, int access, ByteBuffer reuse) {
        var mapping = (ByteBuffer) GLES30.glMapBufferRange(target, Math.toIntExact(offset),
                Math.toIntExact(length), access);
        return mapping == null ? null : mapping.order(ByteOrder.nativeOrder());
    }

    @Override public void glPixelStorei(int pname, int param) {
        GLES30.glPixelStorei(pname, param);
    }

    @Override public void glReadBuffer(int src) {
        GLES30.glReadBuffer(src);
    }

    @Override public void glReadPixels(int x, int y, int width, int height, int format, int type, ByteBuffer pixels) {
        GLES30.glReadPixels(x, y, width, height, format, type, pixels);
    }

    @Override public void glReadPixels(int x, int y, int width, int height, int format, int type, long pixels) {
        GLES30.glReadPixels(x, y, width, height, format, type, Math.toIntExact(pixels));
    }

    @Override public void glRenderbufferStorage(int target, int internalformat, int width, int height) {
        GLES30.glRenderbufferStorage(target, internalformat, width, height);
    }

    @Override public void glRenderbufferStorageMultisample(int target, int samples, int internalformat, int width, int height) {
        GLES30.glRenderbufferStorageMultisample(target, samples, internalformat, width, height);
    }

    @Override public void glScissor(int x, int y, int width, int height) {
        GLES30.glScissor(x, y, width, height);
    }

    @Override public void glShaderSource(int shader, CharSequence string) {
        GLES30.glShaderSource(shader, string.toString());
    }

    @Override public void glStencilFunc(int func, int ref, int mask) {
        GLES30.glStencilFunc(func, ref, mask);
    }

    @Override public void glStencilFuncSeparate(int face, int func, int ref, int mask) {
        GLES30.glStencilFuncSeparate(face, func, ref, mask);
    }

    @Override public void glStencilMask(int mask) {
        GLES30.glStencilMask(mask);
    }

    @Override public void glStencilMaskSeparate(int face, int mask) {
        GLES30.glStencilMaskSeparate(face, mask);
    }

    @Override public void glStencilOp(int sfail, int dpfail, int dppass) {
        GLES30.glStencilOp(sfail, dpfail, dppass);
    }

    @Override public void glStencilOpSeparate(int face, int sfail, int dpfail, int dppass) {
        GLES30.glStencilOpSeparate(face, sfail, dpfail, dppass);
    }

    @Override public void glTexImage2D(int target, int level, int internalformat, int width, int height, int border, int format, int type, ByteBuffer pixels) {
        long start = PerformanceReport.beginGl();
        GLES30.glTexImage2D(target, level, internalformat, width, height, border, format, type, pixels);
        if (start >= 0) PerformanceReport.endGl(start, DRAW_TEXTURE);
    }

    @Override public void glTexImage2D(int target, int level, int internalformat, int width, int height, int border, int format, int type, FloatBuffer pixels) {
        long start = PerformanceReport.beginGl();
        GLES30.glTexImage2D(target, level, internalformat, width, height, border, format, type, pixels);
        if (start >= 0) PerformanceReport.endGl(start, DRAW_TEXTURE);
    }

    @Override public void glTexParameteri(int target, int pname, int param) {
        GLES30.glTexParameteri(target, pname, param);
    }

    @Override public void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width, int height, int format, int type, ByteBuffer pixels) {
        long start = PerformanceReport.beginGl();
        GLES30.glTexSubImage2D(target, level, xoffset, yoffset, width, height, format, type, pixels);
        if (start >= 0) PerformanceReport.endGl(start, DRAW_TEXTURE);
    }

    @Override public void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width, int height, int format, int type, FloatBuffer pixels) {
        long start = PerformanceReport.beginGl();
        GLES30.glTexSubImage2D(target, level, xoffset, yoffset, width, height, format, type, pixels);
        if (start >= 0) PerformanceReport.endGl(start, DRAW_TEXTURE);
    }

    @Override public void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width, int height, int format, int type, long pixels) {
        throw new UnsupportedOperationException("The Android GLES binding has no pixel-unpack offset overload");
    }

    @Override public void glUniform1f(int location, float v0) {
        if (!uniforms.changed(location, Float.floatToRawIntBits(v0))) return;
        GLES30.glUniform1f(location, v0);
    }

    @Override public void glUniform1i(int location, int v0) {
        if (!uniforms.changed(location, v0)) return;
        GLES30.glUniform1i(location, v0);
    }

    @Override public void glUniform1ui(int location, int v0) {
        GLES30.glUniform1ui(location, v0);
    }

    @Override public void glUniform2f(int location, float v0, float v1) {
        GLES30.glUniform2f(location, v0, v1);
    }

    @Override public void glUniform2i(int location, int v0, int v1) {
        GLES30.glUniform2i(location, v0, v1);
    }

    @Override public void glUniform3f(int location, float v0, float v1, float v2) {
        GLES30.glUniform3f(location, v0, v1, v2);
    }

    @Override public void glUniform4f(int location, float v0, float v1, float v2, float v3) {
        GLES30.glUniform4f(location, v0, v1, v2, v3);
    }

    @Override public void glUniform4i(int location, int v0, int v1, int v2, int v3) {
        GLES30.glUniform4i(location, v0, v1, v2, v3);
    }

    @Override public void glUniform1fv(int location, float[] value) {
        uniforms.invalidate();
        GLES30.glUniform1fv(location, value.length, value, 0);
    }

    @Override public void glUniformMatrix4fv(int location, boolean transpose, float[] value) {
        GLES30.glUniformMatrix4fv(location, value.length / 16, transpose, value, 0);
    }

    @Override public boolean glUnmapBuffer(int target) {
        return GLES30.glUnmapBuffer(target);
    }

    @Override public void glUseProgram(int program) {
        uniforms.use(program);
        GLES30.glUseProgram(program);
    }

    @Override public void glVertexAttribDivisor(int index, int divisor) {
        GLES30.glVertexAttribDivisor(index, divisor);
    }

    @Override public void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, long pointer) {
        GLES30.glVertexAttribPointer(index, size, type, normalized, stride, Math.toIntExact(pointer));
    }

    @Override public void glViewport(int x, int y, int w, int h) {
        GLES30.glViewport(x, y, w, h);
    }
}

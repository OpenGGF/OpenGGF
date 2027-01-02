package com.openggf.desktop;

import com.openggf.platform.gl.GlAside;
import com.openggf.platform.gl.GlDriver;
import com.openggf.platform.gl.GlFrameProfile;
import org.lwjgl.opengl.*;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/** Desktop GL binding. LWJGL holds the capabilities of the current context. */
public sealed class LwjglGlDriver implements GlDriver, GlFrameProfile.Source permits BenchmarkGlDriver {
    @Override public GlFrameProfile beginFrameProfile() {
        return new BenchmarkGlDriver(this);
    }

    @Override public void initializeContext() {
        GL.createCapabilities();
    }

    @Override public Object contextIdentity() {
        return GL.getCapabilities();
    }

    @Override public GlAside.Context aside() {
        var capabilities = GL.getCapabilities();
        return DesktopAside.open(new LwjglGlDriver(), () -> GL.setCapabilities(capabilities), () -> GL.setCapabilities(null));
    }

    @Override public boolean isEmbedded() {
        return false;
    }

    @Override public int maxAnisotropy() {
        var caps = GL.getCapabilities();
        return caps.OpenGL46 || caps.GL_ARB_texture_filter_anisotropic || caps.GL_EXT_texture_filter_anisotropic
                ? GL11.glGetInteger(GL46.GL_MAX_TEXTURE_MAX_ANISOTROPY) : 1;
    }

    @Override public int desktopGlslVersion() {
        return DesktopGlProfile.current().glslVersion();
    }

    @Override public boolean supportsPixelPackBuffers() {
        return GL.getCapabilities().OpenGL21;
    }

    @Override public void glActiveTexture(int texture) {
        GL13.glActiveTexture(texture);
    }

    @Override public void glAttachShader(int program, int shader) {
        GL20.glAttachShader(program, shader);
    }

    @Override public void glBindAttribLocation(int program, int index, CharSequence name) {
        GL20.glBindAttribLocation(program, index, name);
    }

    @Override public void glBindBuffer(int target, int buffer) {
        GL15.glBindBuffer(target, buffer);
    }

    @Override public void glBindFramebuffer(int target, int framebuffer) {
        GL30.glBindFramebuffer(target, framebuffer);
    }

    @Override public void glBindRenderbuffer(int target, int renderbuffer) {
        GL30.glBindRenderbuffer(target, renderbuffer);
    }

    @Override public void glBindSampler(int unit, int sampler) {
        GL33.glBindSampler(unit, sampler);
    }

    @Override public void glBindTexture(int target, int texture) {
        GL11.glBindTexture(target, texture);
    }

    @Override public void glBindVertexArray(int array) {
        GL30.glBindVertexArray(array);
    }

    @Override public void glBlendEquation(int mode) {
        GL14.glBlendEquation(mode);
    }

    @Override public void glBlendEquationSeparate(int modeRGB, int modeAlpha) {
        GL20.glBlendEquationSeparate(modeRGB, modeAlpha);
    }

    @Override public void glBlendFunc(int sfactor, int dfactor) {
        GL11.glBlendFunc(sfactor, dfactor);
    }

    @Override public void glBlendFuncSeparate(int sfactorRGB, int dfactorRGB, int sfactorAlpha, int dfactorAlpha) {
        GL14.glBlendFuncSeparate(sfactorRGB, dfactorRGB, sfactorAlpha, dfactorAlpha);
    }

    @Override public void glBlitFramebuffer(int srcX0, int srcY0, int srcX1, int srcY1, int dstX0, int dstY0, int dstX1, int dstY1, int mask, int filter) {
        GL30.glBlitFramebuffer(srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, mask, filter);
    }

    @Override public void glBufferData(int target, FloatBuffer data, int usage) {
        GL15.glBufferData(target, data, usage);
    }

    @Override public void glBufferData(int target, long size, int usage) {
        GL15.glBufferData(target, size, usage);
    }

    @Override public void glBufferSubData(int target, long offset, ByteBuffer data) {
        GL15.glBufferSubData(target, offset, data);
    }

    @Override public void glBufferSubData(int target, long offset, FloatBuffer data) {
        GL15.glBufferSubData(target, offset, data);
    }

    @Override public void glCopyTexImage2D(int target, int level, int internalformat, int x, int y, int width, int height, int border) {
        GL11.glCopyTexImage2D(target, level, internalformat, x, y, width, height, border);
    }

    @Override public void glCopyTexSubImage2D(int target, int level, int xoffset, int yoffset, int x, int y, int width, int height) {
        GL11.glCopyTexSubImage2D(target, level, xoffset, yoffset, x, y, width, height);
    }

    @Override public int glCheckFramebufferStatus(int target) {
        return GL30.glCheckFramebufferStatus(target);
    }

    @Override public void glClear(int mask) {
        GL11.glClear(mask);
    }

    @Override public void glClearBufferfv(int buffer, int drawbuffer, FloatBuffer value) {
        GL30.glClearBufferfv(buffer, drawbuffer, value);
    }

    @Override public void glClearColor(float red, float green, float blue, float alpha) {
        GL11.glClearColor(red, green, blue, alpha);
    }

    @Override public void glClearStencil(int s) {
        GL11.glClearStencil(s);
    }

    @Override public int glClientWaitSync(long sync, int flags, long timeout) {
        return GL32.glClientWaitSync(sync, flags, timeout);
    }

    @Override public void glColorMask(boolean red, boolean green, boolean blue, boolean alpha) {
        GL11.glColorMask(red, green, blue, alpha);
    }

    @Override public void glCompileShader(int shader) {
        GL20.glCompileShader(shader);
    }

    @Override public int glCreateProgram() {
        return GL20.glCreateProgram();
    }

    @Override public int glCreateShader(int type) {
        return GL20.glCreateShader(type);
    }

    @Override public void glDeleteBuffers(int buffer) {
        GL15.glDeleteBuffers(buffer);
    }

    @Override public void glDeleteFramebuffers(int framebuffer) {
        GL30.glDeleteFramebuffers(framebuffer);
    }

    @Override public void glDeleteProgram(int program) {
        GL20.glDeleteProgram(program);
    }

    @Override public void glDeleteRenderbuffers(int renderbuffer) {
        GL30.glDeleteRenderbuffers(renderbuffer);
    }

    @Override public void glDeleteShader(int shader) {
        GL20.glDeleteShader(shader);
    }

    @Override public void glDeleteSync(long sync) {
        GL32.glDeleteSync(sync);
    }

    @Override public void glDeleteTextures(int texture) {
        GL11.glDeleteTextures(texture);
    }

    @Override public void glDeleteVertexArrays(int array) {
        GL30.glDeleteVertexArrays(array);
    }

    @Override public void glDepthMask(boolean flag) {
        GL11.glDepthMask(flag);
    }

    @Override public void glDetachShader(int program, int shader) {
        GL20.glDetachShader(program, shader);
    }

    @Override public void glDisable(int target) {
        GL11.glDisable(target);
    }

    @Override public void glDisableVertexAttribArray(int index) {
        GL20.glDisableVertexAttribArray(index);
    }

    @Override public void glDrawArrays(int mode, int first, int count) {
        GL11.glDrawArrays(mode, first, count);
    }

    @Override public void glDrawArraysInstanced(int mode, int first, int count, int primcount) {
        GL31.glDrawArraysInstanced(mode, first, count, primcount);
    }

    @Override public void glDrawBuffers(int buf) {
        GL20.glDrawBuffers(buf);
    }

    @Override public void glEnable(int target) {
        GL11.glEnable(target);
    }

    @Override public void glEnableVertexAttribArray(int index) {
        GL20.glEnableVertexAttribArray(index);
    }

    @Override public long glFenceSync(int condition, int flags) {
        return GL32.glFenceSync(condition, flags);
    }

    @Override public void glFinish() {
        GL11.glFinish();
    }

    @Override public void glFlush() {
        GL11.glFlush();
    }

    @Override public void glFramebufferRenderbuffer(int target, int attachment, int renderbuffertarget, int renderbuffer) {
        GL30.glFramebufferRenderbuffer(target, attachment, renderbuffertarget, renderbuffer);
    }

    @Override public void glFramebufferTexture2D(int target, int attachment, int textarget, int texture, int level) {
        GL30.glFramebufferTexture2D(target, attachment, textarget, texture, level);
    }

    @Override public int glGenBuffers() {
        return GL15.glGenBuffers();
    }

    @Override public int glGenFramebuffers() {
        return GL30.glGenFramebuffers();
    }

    @Override public int glGenRenderbuffers() {
        return GL30.glGenRenderbuffers();
    }

    @Override public int glGenTextures() {
        return GL11.glGenTextures();
    }

    @Override public int glGenVertexArrays() {
        return GL30.glGenVertexArrays();
    }

    @Override public void glGenerateMipmap(int target) {
        GL30.glGenerateMipmap(target);
    }

    @Override public int glGetAttribLocation(int program, CharSequence name) {
        return GL20.glGetAttribLocation(program, name);
    }

    @Override public boolean glGetBoolean(int pname) {
        return GL11.glGetBoolean(pname);
    }

    @Override public void glGetBooleanv(int pname, ByteBuffer params) {
        GL11.glGetBooleanv(pname, params);
    }

    @Override public int glGetError() {
        return GL11.glGetError();
    }

    @Override public void glGetFloatv(int pname, float[] params) {
        GL11.glGetFloatv(pname, params);
    }

    @Override public int glGetFramebufferAttachmentParameteri(int target, int attachment, int pname) {
        return GL30.glGetFramebufferAttachmentParameteri(target, attachment, pname);
    }

    @Override public int glGetInteger(int pname) {
        return GL11.glGetInteger(pname);
    }

    @Override public void glGetIntegerv(int pname, IntBuffer params) {
        GL11.glGetIntegerv(pname, params);
    }

    @Override public void glGetIntegerv(int pname, int[] params) {
        GL11.glGetIntegerv(pname, params);
    }

    @Override public String glGetProgramInfoLog(int program) {
        return GL20.glGetProgramInfoLog(program);
    }

    @Override public int glGetProgrami(int program, int pname) {
        return GL20.glGetProgrami(program, pname);
    }

    @Override public int glGetRenderbufferParameteri(int target, int pname) {
        return GL30.glGetRenderbufferParameteri(target, pname);
    }

    @Override public String glGetShaderInfoLog(int shader) {
        return GL20.glGetShaderInfoLog(shader);
    }

    @Override public int glGetShaderi(int shader, int pname) {
        return GL20.glGetShaderi(shader, pname);
    }

    @Override public String glGetString(int name) {
        return GL11.glGetString(name);
    }

    @Override public int glGetTexParameteri(int target, int pname) {
        return GL11.glGetTexParameteri(target, pname);
    }

    @Override public int glGetUniformLocation(int program, CharSequence name) {
        return GL20.glGetUniformLocation(program, name);
    }

    @Override public float glGetUniformf(int program, int location) {
        return GL20.glGetUniformf(program, location);
    }

    @Override public int glGetUniformi(int program, int location) {
        return GL20.glGetUniformi(program, location);
    }

    @Override public boolean glIsEnabled(int cap) {
        return GL11.glIsEnabled(cap);
    }

    @Override public boolean glIsTexture(int texture) {
        return GL11.glIsTexture(texture);
    }

    @Override public void glLinkProgram(int program) {
        GL20.glLinkProgram(program);
    }

    @Override public ByteBuffer glMapBufferRange(int target, long offset, long length, int access, ByteBuffer reuse) {
        return GL30.glMapBufferRange(target, offset, length, access, reuse);
    }

    @Override public void glPixelStorei(int pname, int param) {
        GL11.glPixelStorei(pname, param);
    }

    @Override public void glReadBuffer(int src) {
        GL11.glReadBuffer(src);
    }

    @Override public void glReadPixels(int x, int y, int width, int height, int format, int type, ByteBuffer pixels) {
        GL11.glReadPixels(x, y, width, height, format, type, pixels);
    }

    @Override public void glReadPixels(int x, int y, int width, int height, int format, int type, long pixels) {
        GL11.glReadPixels(x, y, width, height, format, type, pixels);
    }

    @Override public void glRenderbufferStorage(int target, int internalformat, int width, int height) {
        GL30.glRenderbufferStorage(target, internalformat, width, height);
    }

    @Override public void glRenderbufferStorageMultisample(int target, int samples, int internalformat, int width, int height) {
        GL30.glRenderbufferStorageMultisample(target, samples, internalformat, width, height);
    }

    @Override public void glScissor(int x, int y, int width, int height) {
        GL11.glScissor(x, y, width, height);
    }

    @Override public void glShaderSource(int shader, CharSequence string) {
        GL20.glShaderSource(shader, string);
    }

    @Override public void glStencilFunc(int func, int ref, int mask) {
        GL11.glStencilFunc(func, ref, mask);
    }

    @Override public void glStencilFuncSeparate(int face, int func, int ref, int mask) {
        GL20.glStencilFuncSeparate(face, func, ref, mask);
    }

    @Override public void glStencilMask(int mask) {
        GL11.glStencilMask(mask);
    }

    @Override public void glStencilMaskSeparate(int face, int mask) {
        GL20.glStencilMaskSeparate(face, mask);
    }

    @Override public void glStencilOp(int sfail, int dpfail, int dppass) {
        GL11.glStencilOp(sfail, dpfail, dppass);
    }

    @Override public void glStencilOpSeparate(int face, int sfail, int dpfail, int dppass) {
        GL20.glStencilOpSeparate(face, sfail, dpfail, dppass);
    }

    @Override public void glTexImage2D(int target, int level, int internalformat, int width, int height, int border, int format, int type, ByteBuffer pixels) {
        GL11.glTexImage2D(target, level, internalformat, width, height, border, format, type, pixels);
    }

    @Override public void glTexImage2D(int target, int level, int internalformat, int width, int height, int border, int format, int type, FloatBuffer pixels) {
        GL11.glTexImage2D(target, level, internalformat, width, height, border, format, type, pixels);
    }

    @Override public void glTexParameteri(int target, int pname, int param) {
        GL11.glTexParameteri(target, pname, param);
    }

    @Override public void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width, int height, int format, int type, ByteBuffer pixels) {
        GL11.glTexSubImage2D(target, level, xoffset, yoffset, width, height, format, type, pixels);
    }

    @Override public void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width, int height, int format, int type, FloatBuffer pixels) {
        GL11.glTexSubImage2D(target, level, xoffset, yoffset, width, height, format, type, pixels);
    }

    @Override public void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width, int height, int format, int type, long pixels) {
        GL11.glTexSubImage2D(target, level, xoffset, yoffset, width, height, format, type, pixels);
    }

    @Override public void glUniform1f(int location, float v0) {
        GL20.glUniform1f(location, v0);
    }

    @Override public void glUniform1i(int location, int v0) {
        GL20.glUniform1i(location, v0);
    }

    @Override public void glUniform1ui(int location, int v0) {
        GL30.glUniform1ui(location, v0);
    }

    @Override public void glUniform2f(int location, float v0, float v1) {
        GL20.glUniform2f(location, v0, v1);
    }

    @Override public void glUniform2i(int location, int v0, int v1) {
        GL20.glUniform2i(location, v0, v1);
    }

    @Override public void glUniform3f(int location, float v0, float v1, float v2) {
        GL20.glUniform3f(location, v0, v1, v2);
    }

    @Override public void glUniform4f(int location, float v0, float v1, float v2, float v3) {
        GL20.glUniform4f(location, v0, v1, v2, v3);
    }

    @Override public void glUniform4i(int location, int v0, int v1, int v2, int v3) {
        GL20.glUniform4i(location, v0, v1, v2, v3);
    }

    @Override public void glUniform1fv(int location, float[] value) {
        GL20.glUniform1fv(location, value);
    }

    @Override public void glUniformMatrix4fv(int location, boolean transpose, float[] value) {
        GL20.glUniformMatrix4fv(location, transpose, value);
    }

    @Override public boolean glUnmapBuffer(int target) {
        return GL15.glUnmapBuffer(target);
    }

    @Override public void glUseProgram(int program) {
        GL20.glUseProgram(program);
    }

    @Override public void glVertexAttribDivisor(int index, int divisor) {
        GL33.glVertexAttribDivisor(index, divisor);
    }

    @Override public void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, long pointer) {
        GL20.glVertexAttribPointer(index, size, type, normalized, stride, pointer);
    }

    @Override public void glViewport(int x, int y, int w, int h) {
        GL11.glViewport(x, y, w, h);
    }
}

package com.openggf.desktop;

import com.openggf.platform.memory.MemoryStack;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/** Test build only (#1819): asks the graphics driver for errors around every call and names the call that failed. */
public final class CheckedGlDriver extends LwjglGlDriver {
    private static final Object[] NONE = {};
    private static final int LIMIT = 24;
    private static final Map<String, String> FOUND = new LinkedHashMap<>();
    private static final ArrayDeque<String> EVENTS = new ArrayDeque<>();
    private static final long START = System.nanoTime();
    private static String card = "unknown";
    private static long calls;
    private int waiting;
    private boolean ready;

    @Override public void initializeContext() {
        super.initializeContext();
        start();
    }

    /** The game's own window makes its context without calling initializeContext, so the first call starts this. */
    private void start() {
        ready = true;
        int[] left = new int[4];
        for (int i = 0; i < left.length; i++) left[i] = super.glGetError();
        card = super.glGetString(0x1F00) + " | " + super.glGetString(0x1F01) + " | " + super.glGetString(0x1F02)
                + " | samples " + super.glGetInteger(0x80A9) + " | draw buffer 0x" + Integer.toHexString(super.glGetInteger(0x8825))
                + " | double buffered " + super.glGetBoolean(0x0C32) + " | errors before start " + Arrays.toString(left);
        note("context ready");
        while (super.glGetError() != 0) note("the card queries themselves left an error");
        save();
    }

    /** Something that happened to the window, kept so an error can be placed in time. */
    public static void note(String event) {
        if (EVENTS.size() == 16) EVENTS.removeFirst();
        EVENTS.addLast(seconds() + "s " + event);
    }

    /** One line per different failing place, for the crash report and graphics-check.txt. */
    public static String summary() {
        var text = new StringBuilder("card: ").append(card).append("\ncalls checked: ").append(calls)
                .append("\nwindow events: ").append(EVENTS).append("\ndifferent errors: ").append(FOUND.size());
        FOUND.values().forEach(each -> text.append("\n\n").append(each));
        return text.toString();
    }

    /** Checks around window calls that do not come through this class. */
    public static void window(String name, Runnable call) {
        var driver = com.openggf.platform.gl.GL.driver() instanceof CheckedGlDriver checked && checked.ready ? checked : null;
        if (driver != null) driver.before(name);
        call.run();
        if (driver != null) driver.after(name, () -> NONE);
    }

    private static String seconds() { return String.format(java.util.Locale.ROOT, "%.2f", (System.nanoTime() - START) / 1e9); }

    @Override public int glGetError() {
        int error = waiting != 0 ? waiting : super.glGetError();
        waiting = 0;
        return error;
    }

    private void before(String name) {
        if (!ready) start();
        read("BEFORE " + name + " (left by something outside the game's own calls)", () -> NONE);
    }

    private void after(String name, Supplier<Object[]> arguments) {
        calls++;
        read(name, arguments);
    }

    private void read(String name, Supplier<Object[]> arguments) {
        for (int i = 0; i < 4; i++) {
            int error = super.glGetError();
            if (error == 0) return;
            // The game still sees the error where it would have seen it before.
            if (waiting == 0) waiting = error;
            record(error, name, arguments);
        }
    }

    private void record(int error, String name, Supplier<Object[]> arguments) {
        var where = new StringBuilder();
        int shown = 0;
        for (var frame : new Throwable().getStackTrace()) {
            if (frame.getClassName().endsWith("CheckedGlDriver") || frame.getClassName().endsWith("platform.gl.GL")) continue;
            if (shown++ == 14) break;
            where.append("\n    at ").append(frame);
        }
        String key = error + name + where;
        if (FOUND.containsKey(key) || FOUND.size() >= LIMIT) return;
        var values = new StringBuilder();
        for (Object each : arguments.get()) {
            String value = each instanceof Integer number ? number + "/0x" + Integer.toHexString(number)
                    : each instanceof float[] || each instanceof int[] ? "array" : String.valueOf(each);
            values.append(values.isEmpty() ? "" : ", ").append(value.length() > 60 ? value.substring(0, 60) : value);
        }
        // Raw state reads, so a failure here is not taken for one of the game's.
        String state = "draw fbo " + super.glGetInteger(0x8CA6) + " read fbo " + super.glGetInteger(0x8CAA)
                + " program " + super.glGetInteger(0x8B8D) + " vao " + super.glGetInteger(0x85B5)
                + " array buffer " + super.glGetInteger(0x8894) + " unpack buffer " + super.glGetInteger(0x88EF)
                + " draw buffer 0x" + Integer.toHexString(super.glGetInteger(0x8825))
                + " fbo status 0x" + Integer.toHexString(super.glCheckFramebufferStatus(0x8CA9));
        while (super.glGetError() != 0) { /* only from the reads above */ }
        FOUND.put(key, "error 0x" + Integer.toHexString(error) + " at " + seconds() + "s, call " + calls + ": " + name
                + "(" + values + ")\n    " + state + "\n    window events so far: " + EVENTS + where);
        save();
    }

    private static void save() {
        try {
            Files.createDirectories(Path.of("crash-reports"));
            Files.writeString(Path.of("crash-reports", "graphics-check.txt"), "OpenGGF graphics check\n" + summary() + "\n");
        } catch (java.io.IOException unwritable) {
            System.err.println("Could not save graphics-check.txt: " + unwritable);
        }
    }

    @Override public void glActiveTexture(int texture) {
        before("glActiveTexture");
        super.glActiveTexture(texture);
        after("glActiveTexture", () -> new Object[] {texture});
    }

    @Override public void glAttachShader(int program, int shader) {
        before("glAttachShader");
        super.glAttachShader(program, shader);
        after("glAttachShader", () -> new Object[] {program, shader});
    }

    @Override public void glBindAttribLocation(int program, int index, CharSequence name) {
        before("glBindAttribLocation");
        super.glBindAttribLocation(program, index, name);
        after("glBindAttribLocation", () -> new Object[] {program, index, name});
    }

    @Override public void glBindBuffer(int target, int buffer) {
        before("glBindBuffer");
        super.glBindBuffer(target, buffer);
        after("glBindBuffer", () -> new Object[] {target, buffer});
    }

    @Override public void glBindFramebuffer(int target, int framebuffer) {
        before("glBindFramebuffer");
        super.glBindFramebuffer(target, framebuffer);
        after("glBindFramebuffer", () -> new Object[] {target, framebuffer});
    }

    @Override public void glBindRenderbuffer(int target, int renderbuffer) {
        before("glBindRenderbuffer");
        super.glBindRenderbuffer(target, renderbuffer);
        after("glBindRenderbuffer", () -> new Object[] {target, renderbuffer});
    }

    @Override public void glBindSampler(int unit, int sampler) {
        before("glBindSampler");
        super.glBindSampler(unit, sampler);
        after("glBindSampler", () -> new Object[] {unit, sampler});
    }

    @Override public void glBindTexture(int target, int texture) {
        before("glBindTexture");
        super.glBindTexture(target, texture);
        after("glBindTexture", () -> new Object[] {target, texture});
    }

    @Override public void glBindVertexArray(int array) {
        before("glBindVertexArray");
        super.glBindVertexArray(array);
        after("glBindVertexArray", () -> new Object[] {array});
    }

    @Override public void glBlendEquation(int mode) {
        before("glBlendEquation");
        super.glBlendEquation(mode);
        after("glBlendEquation", () -> new Object[] {mode});
    }

    @Override public void glBlendEquationSeparate(int modeRGB, int modeAlpha) {
        before("glBlendEquationSeparate");
        super.glBlendEquationSeparate(modeRGB, modeAlpha);
        after("glBlendEquationSeparate", () -> new Object[] {modeRGB, modeAlpha});
    }

    @Override public void glBlendFunc(int sfactor, int dfactor) {
        before("glBlendFunc");
        super.glBlendFunc(sfactor, dfactor);
        after("glBlendFunc", () -> new Object[] {sfactor, dfactor});
    }

    @Override public void glBlendFuncSeparate(int sfactorRGB, int dfactorRGB, int sfactorAlpha, int dfactorAlpha) {
        before("glBlendFuncSeparate");
        super.glBlendFuncSeparate(sfactorRGB, dfactorRGB, sfactorAlpha, dfactorAlpha);
        after("glBlendFuncSeparate", () -> new Object[] {sfactorRGB, dfactorRGB, sfactorAlpha, dfactorAlpha});
    }

    @Override public void glBlitFramebuffer(int srcX0, int srcY0, int srcX1, int srcY1, int dstX0, int dstY0, int dstX1, int dstY1, int mask, int filter) {
        before("glBlitFramebuffer");
        super.glBlitFramebuffer(srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, mask, filter);
        after("glBlitFramebuffer", () -> new Object[] {srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, mask, filter});
    }

    @Override public void glBufferData(int target, FloatBuffer data, int usage) {
        before("glBufferData");
        super.glBufferData(target, data, usage);
        after("glBufferData", () -> new Object[] {target, data, usage});
    }

    @Override public void glBufferData(int target, long size, int usage) {
        before("glBufferData");
        super.glBufferData(target, size, usage);
        after("glBufferData", () -> new Object[] {target, size, usage});
    }

    @Override public void glBufferSubData(int target, long offset, ByteBuffer data) {
        before("glBufferSubData");
        super.glBufferSubData(target, offset, data);
        after("glBufferSubData", () -> new Object[] {target, offset, data});
    }

    @Override public void glBufferSubData(int target, long offset, FloatBuffer data) {
        before("glBufferSubData");
        super.glBufferSubData(target, offset, data);
        after("glBufferSubData", () -> new Object[] {target, offset, data});
    }

    @Override public void glCopyTexImage2D(int target, int level, int internalformat, int x, int y, int width, int height, int border) {
        before("glCopyTexImage2D");
        super.glCopyTexImage2D(target, level, internalformat, x, y, width, height, border);
        after("glCopyTexImage2D", () -> new Object[] {target, level, internalformat, x, y, width, height, border});
    }

    @Override public void glCopyTexSubImage2D(int target, int level, int xoffset, int yoffset, int x, int y, int width, int height) {
        before("glCopyTexSubImage2D");
        super.glCopyTexSubImage2D(target, level, xoffset, yoffset, x, y, width, height);
        after("glCopyTexSubImage2D", () -> new Object[] {target, level, xoffset, yoffset, x, y, width, height});
    }

    @Override public int glCheckFramebufferStatus(int target) {
        before("glCheckFramebufferStatus");
        var result = super.glCheckFramebufferStatus(target);
        after("glCheckFramebufferStatus", () -> new Object[] {target});
        return result;
    }

    @Override public void glClear(int mask) {
        before("glClear");
        super.glClear(mask);
        after("glClear", () -> new Object[] {mask});
    }

    @Override public void glClearBufferfv(int buffer, int drawbuffer, FloatBuffer value) {
        before("glClearBufferfv");
        super.glClearBufferfv(buffer, drawbuffer, value);
        after("glClearBufferfv", () -> new Object[] {buffer, drawbuffer, value});
    }

    @Override public void glClearColor(float red, float green, float blue, float alpha) {
        before("glClearColor");
        super.glClearColor(red, green, blue, alpha);
        after("glClearColor", () -> new Object[] {red, green, blue, alpha});
    }

    @Override public void glClearStencil(int s) {
        before("glClearStencil");
        super.glClearStencil(s);
        after("glClearStencil", () -> new Object[] {s});
    }

    @Override public int glClientWaitSync(long sync, int flags, long timeout) {
        before("glClientWaitSync");
        var result = super.glClientWaitSync(sync, flags, timeout);
        after("glClientWaitSync", () -> new Object[] {sync, flags, timeout});
        return result;
    }

    @Override public void glColorMask(boolean red, boolean green, boolean blue, boolean alpha) {
        before("glColorMask");
        super.glColorMask(red, green, blue, alpha);
        after("glColorMask", () -> new Object[] {red, green, blue, alpha});
    }

    @Override public void glCompileShader(int shader) {
        before("glCompileShader");
        super.glCompileShader(shader);
        after("glCompileShader", () -> new Object[] {shader});
    }

    @Override public int glCreateProgram() {
        before("glCreateProgram");
        var result = super.glCreateProgram();
        after("glCreateProgram", () -> NONE);
        return result;
    }

    @Override public int glCreateShader(int type) {
        before("glCreateShader");
        var result = super.glCreateShader(type);
        after("glCreateShader", () -> new Object[] {type});
        return result;
    }

    @Override public void glDeleteBuffers(int buffer) {
        before("glDeleteBuffers");
        super.glDeleteBuffers(buffer);
        after("glDeleteBuffers", () -> new Object[] {buffer});
    }

    @Override public void glDeleteFramebuffers(int framebuffer) {
        before("glDeleteFramebuffers");
        super.glDeleteFramebuffers(framebuffer);
        after("glDeleteFramebuffers", () -> new Object[] {framebuffer});
    }

    @Override public void glDeleteProgram(int program) {
        before("glDeleteProgram");
        super.glDeleteProgram(program);
        after("glDeleteProgram", () -> new Object[] {program});
    }

    @Override public void glDeleteRenderbuffers(int renderbuffer) {
        before("glDeleteRenderbuffers");
        super.glDeleteRenderbuffers(renderbuffer);
        after("glDeleteRenderbuffers", () -> new Object[] {renderbuffer});
    }

    @Override public void glDeleteShader(int shader) {
        before("glDeleteShader");
        super.glDeleteShader(shader);
        after("glDeleteShader", () -> new Object[] {shader});
    }

    @Override public void glDeleteSync(long sync) {
        before("glDeleteSync");
        super.glDeleteSync(sync);
        after("glDeleteSync", () -> new Object[] {sync});
    }

    @Override public void glDeleteTextures(int texture) {
        before("glDeleteTextures");
        super.glDeleteTextures(texture);
        after("glDeleteTextures", () -> new Object[] {texture});
    }

    @Override public void glDeleteVertexArrays(int array) {
        before("glDeleteVertexArrays");
        super.glDeleteVertexArrays(array);
        after("glDeleteVertexArrays", () -> new Object[] {array});
    }

    @Override public void glDepthMask(boolean flag) {
        before("glDepthMask");
        super.glDepthMask(flag);
        after("glDepthMask", () -> new Object[] {flag});
    }

    @Override public void glDetachShader(int program, int shader) {
        before("glDetachShader");
        super.glDetachShader(program, shader);
        after("glDetachShader", () -> new Object[] {program, shader});
    }

    @Override public void glDisable(int target) {
        before("glDisable");
        super.glDisable(target);
        after("glDisable", () -> new Object[] {target});
    }

    @Override public void glDisableVertexAttribArray(int index) {
        before("glDisableVertexAttribArray");
        super.glDisableVertexAttribArray(index);
        after("glDisableVertexAttribArray", () -> new Object[] {index});
    }

    @Override public void glDrawArrays(int mode, int first, int count) {
        before("glDrawArrays");
        super.glDrawArrays(mode, first, count);
        after("glDrawArrays", () -> new Object[] {mode, first, count});
    }

    @Override public void glDrawArraysInstanced(int mode, int first, int count, int primcount) {
        before("glDrawArraysInstanced");
        super.glDrawArraysInstanced(mode, first, count, primcount);
        after("glDrawArraysInstanced", () -> new Object[] {mode, first, count, primcount});
    }

    @Override public void glDrawBuffers(int buf) {
        before("glDrawBuffers");
        super.glDrawBuffers(buf);
        after("glDrawBuffers", () -> new Object[] {buf});
    }

    @Override public void glEnable(int target) {
        before("glEnable");
        super.glEnable(target);
        after("glEnable", () -> new Object[] {target});
    }

    @Override public void glEnableVertexAttribArray(int index) {
        before("glEnableVertexAttribArray");
        super.glEnableVertexAttribArray(index);
        after("glEnableVertexAttribArray", () -> new Object[] {index});
    }

    @Override public long glFenceSync(int condition, int flags) {
        before("glFenceSync");
        var result = super.glFenceSync(condition, flags);
        after("glFenceSync", () -> new Object[] {condition, flags});
        return result;
    }

    @Override public void glFinish() {
        before("glFinish");
        super.glFinish();
        after("glFinish", () -> NONE);
    }

    @Override public void glFlush() {
        before("glFlush");
        super.glFlush();
        after("glFlush", () -> NONE);
    }

    @Override public void glFramebufferRenderbuffer(int target, int attachment, int renderbuffertarget, int renderbuffer) {
        before("glFramebufferRenderbuffer");
        super.glFramebufferRenderbuffer(target, attachment, renderbuffertarget, renderbuffer);
        after("glFramebufferRenderbuffer", () -> new Object[] {target, attachment, renderbuffertarget, renderbuffer});
    }

    @Override public void glFramebufferTexture2D(int target, int attachment, int textarget, int texture, int level) {
        before("glFramebufferTexture2D");
        super.glFramebufferTexture2D(target, attachment, textarget, texture, level);
        after("glFramebufferTexture2D", () -> new Object[] {target, attachment, textarget, texture, level});
    }

    @Override public int glGenBuffers() {
        before("glGenBuffers");
        var result = super.glGenBuffers();
        after("glGenBuffers", () -> NONE);
        return result;
    }

    @Override public int glGenFramebuffers() {
        before("glGenFramebuffers");
        var result = super.glGenFramebuffers();
        after("glGenFramebuffers", () -> NONE);
        return result;
    }

    @Override public int glGenRenderbuffers() {
        before("glGenRenderbuffers");
        var result = super.glGenRenderbuffers();
        after("glGenRenderbuffers", () -> NONE);
        return result;
    }

    @Override public int glGenTextures() {
        before("glGenTextures");
        var result = super.glGenTextures();
        after("glGenTextures", () -> NONE);
        return result;
    }

    @Override public int glGenVertexArrays() {
        before("glGenVertexArrays");
        var result = super.glGenVertexArrays();
        after("glGenVertexArrays", () -> NONE);
        return result;
    }

    @Override public void glGenerateMipmap(int target) {
        before("glGenerateMipmap");
        super.glGenerateMipmap(target);
        after("glGenerateMipmap", () -> new Object[] {target});
    }

    @Override public int glGetAttribLocation(int program, CharSequence name) {
        before("glGetAttribLocation");
        var result = super.glGetAttribLocation(program, name);
        after("glGetAttribLocation", () -> new Object[] {program, name});
        return result;
    }

    @Override public boolean glGetBoolean(int pname) {
        before("glGetBoolean");
        var result = super.glGetBoolean(pname);
        after("glGetBoolean", () -> new Object[] {pname});
        return result;
    }

    @Override public void glGetBooleanv(int pname, ByteBuffer params) {
        before("glGetBooleanv");
        super.glGetBooleanv(pname, params);
        after("glGetBooleanv", () -> new Object[] {pname, params});
    }

    @Override public void glGetFloatv(int pname, float[] params) {
        before("glGetFloatv");
        super.glGetFloatv(pname, params);
        after("glGetFloatv", () -> new Object[] {pname, params});
    }

    @Override public int glGetFramebufferAttachmentParameteri(int target, int attachment, int pname) {
        before("glGetFramebufferAttachmentParameteri");
        var result = super.glGetFramebufferAttachmentParameteri(target, attachment, pname);
        after("glGetFramebufferAttachmentParameteri", () -> new Object[] {target, attachment, pname});
        return result;
    }

    @Override public int glGetInteger(int pname) {
        before("glGetInteger");
        var result = super.glGetInteger(pname);
        after("glGetInteger", () -> new Object[] {pname});
        return result;
    }

    @Override public void glGetIntegerv(int pname, IntBuffer params) {
        before("glGetIntegerv");
        super.glGetIntegerv(pname, params);
        after("glGetIntegerv", () -> new Object[] {pname, params});
    }

    @Override public void glGetIntegerv(int pname, int[] params) {
        before("glGetIntegerv");
        super.glGetIntegerv(pname, params);
        after("glGetIntegerv", () -> new Object[] {pname, params});
    }

    @Override public String glGetProgramInfoLog(int program) {
        before("glGetProgramInfoLog");
        var result = super.glGetProgramInfoLog(program);
        after("glGetProgramInfoLog", () -> new Object[] {program});
        return result;
    }

    @Override public int glGetProgrami(int program, int pname) {
        before("glGetProgrami");
        var result = super.glGetProgrami(program, pname);
        after("glGetProgrami", () -> new Object[] {program, pname});
        return result;
    }

    @Override public int glGetRenderbufferParameteri(int target, int pname) {
        before("glGetRenderbufferParameteri");
        var result = super.glGetRenderbufferParameteri(target, pname);
        after("glGetRenderbufferParameteri", () -> new Object[] {target, pname});
        return result;
    }

    @Override public String glGetShaderInfoLog(int shader) {
        before("glGetShaderInfoLog");
        var result = super.glGetShaderInfoLog(shader);
        after("glGetShaderInfoLog", () -> new Object[] {shader});
        return result;
    }

    @Override public int glGetShaderi(int shader, int pname) {
        before("glGetShaderi");
        var result = super.glGetShaderi(shader, pname);
        after("glGetShaderi", () -> new Object[] {shader, pname});
        return result;
    }

    @Override public String glGetString(int name) {
        before("glGetString");
        var result = super.glGetString(name);
        after("glGetString", () -> new Object[] {name});
        return result;
    }

    @Override public int glGetTexParameteri(int target, int pname) {
        before("glGetTexParameteri");
        var result = super.glGetTexParameteri(target, pname);
        after("glGetTexParameteri", () -> new Object[] {target, pname});
        return result;
    }

    @Override public int glGetUniformLocation(int program, CharSequence name) {
        before("glGetUniformLocation");
        var result = super.glGetUniformLocation(program, name);
        after("glGetUniformLocation", () -> new Object[] {program, name});
        return result;
    }

    @Override public float glGetUniformf(int program, int location) {
        before("glGetUniformf");
        var result = super.glGetUniformf(program, location);
        after("glGetUniformf", () -> new Object[] {program, location});
        return result;
    }

    @Override public int glGetUniformi(int program, int location) {
        before("glGetUniformi");
        var result = super.glGetUniformi(program, location);
        after("glGetUniformi", () -> new Object[] {program, location});
        return result;
    }

    @Override public boolean glIsEnabled(int cap) {
        before("glIsEnabled");
        var result = super.glIsEnabled(cap);
        after("glIsEnabled", () -> new Object[] {cap});
        return result;
    }

    @Override public boolean glIsTexture(int texture) {
        before("glIsTexture");
        var result = super.glIsTexture(texture);
        after("glIsTexture", () -> new Object[] {texture});
        return result;
    }

    @Override public void glLinkProgram(int program) {
        before("glLinkProgram");
        super.glLinkProgram(program);
        after("glLinkProgram", () -> new Object[] {program});
    }

    @Override public ByteBuffer glMapBufferRange(int target, long offset, long length, int access, ByteBuffer reuse) {
        before("glMapBufferRange");
        var result = super.glMapBufferRange(target, offset, length, access, reuse);
        after("glMapBufferRange", () -> new Object[] {target, offset, length, access, reuse});
        return result;
    }

    @Override public void glPixelStorei(int pname, int param) {
        before("glPixelStorei");
        super.glPixelStorei(pname, param);
        after("glPixelStorei", () -> new Object[] {pname, param});
    }

    @Override public void glReadBuffer(int src) {
        before("glReadBuffer");
        super.glReadBuffer(src);
        after("glReadBuffer", () -> new Object[] {src});
    }

    @Override public void glReadPixels(int x, int y, int width, int height, int format, int type, ByteBuffer pixels) {
        before("glReadPixels");
        super.glReadPixels(x, y, width, height, format, type, pixels);
        after("glReadPixels", () -> new Object[] {x, y, width, height, format, type, pixels});
    }

    @Override public void glReadPixels(int x, int y, int width, int height, int format, int type, long pixels) {
        before("glReadPixels");
        super.glReadPixels(x, y, width, height, format, type, pixels);
        after("glReadPixels", () -> new Object[] {x, y, width, height, format, type, pixels});
    }

    @Override public void glRenderbufferStorage(int target, int internalformat, int width, int height) {
        before("glRenderbufferStorage");
        super.glRenderbufferStorage(target, internalformat, width, height);
        after("glRenderbufferStorage", () -> new Object[] {target, internalformat, width, height});
    }

    @Override public void glRenderbufferStorageMultisample(int target, int samples, int internalformat, int width, int height) {
        before("glRenderbufferStorageMultisample");
        super.glRenderbufferStorageMultisample(target, samples, internalformat, width, height);
        after("glRenderbufferStorageMultisample", () -> new Object[] {target, samples, internalformat, width, height});
    }

    @Override public void glScissor(int x, int y, int width, int height) {
        before("glScissor");
        super.glScissor(x, y, width, height);
        after("glScissor", () -> new Object[] {x, y, width, height});
    }

    @Override public void glShaderSource(int shader, CharSequence string) {
        before("glShaderSource");
        super.glShaderSource(shader, string);
        after("glShaderSource", () -> new Object[] {shader, "string"});
    }

    @Override public void glStencilFunc(int func, int ref, int mask) {
        before("glStencilFunc");
        super.glStencilFunc(func, ref, mask);
        after("glStencilFunc", () -> new Object[] {func, ref, mask});
    }

    @Override public void glStencilFuncSeparate(int face, int func, int ref, int mask) {
        before("glStencilFuncSeparate");
        super.glStencilFuncSeparate(face, func, ref, mask);
        after("glStencilFuncSeparate", () -> new Object[] {face, func, ref, mask});
    }

    @Override public void glStencilMask(int mask) {
        before("glStencilMask");
        super.glStencilMask(mask);
        after("glStencilMask", () -> new Object[] {mask});
    }

    @Override public void glStencilMaskSeparate(int face, int mask) {
        before("glStencilMaskSeparate");
        super.glStencilMaskSeparate(face, mask);
        after("glStencilMaskSeparate", () -> new Object[] {face, mask});
    }

    @Override public void glStencilOp(int sfail, int dpfail, int dppass) {
        before("glStencilOp");
        super.glStencilOp(sfail, dpfail, dppass);
        after("glStencilOp", () -> new Object[] {sfail, dpfail, dppass});
    }

    @Override public void glStencilOpSeparate(int face, int sfail, int dpfail, int dppass) {
        before("glStencilOpSeparate");
        super.glStencilOpSeparate(face, sfail, dpfail, dppass);
        after("glStencilOpSeparate", () -> new Object[] {face, sfail, dpfail, dppass});
    }

    @Override public void glTexImage2D(int target, int level, int internalformat, int width, int height, int border, int format, int type, ByteBuffer pixels) {
        before("glTexImage2D");
        super.glTexImage2D(target, level, internalformat, width, height, border, format, type, pixels);
        after("glTexImage2D", () -> new Object[] {target, level, internalformat, width, height, border, format, type, pixels});
    }

    @Override public void glTexImage2D(int target, int level, int internalformat, int width, int height, int border, int format, int type, FloatBuffer pixels) {
        before("glTexImage2D");
        super.glTexImage2D(target, level, internalformat, width, height, border, format, type, pixels);
        after("glTexImage2D", () -> new Object[] {target, level, internalformat, width, height, border, format, type, pixels});
    }

    @Override public void glTexParameteri(int target, int pname, int param) {
        before("glTexParameteri");
        super.glTexParameteri(target, pname, param);
        after("glTexParameteri", () -> new Object[] {target, pname, param});
    }

    @Override public void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width, int height, int format, int type, ByteBuffer pixels) {
        before("glTexSubImage2D");
        super.glTexSubImage2D(target, level, xoffset, yoffset, width, height, format, type, pixels);
        after("glTexSubImage2D", () -> new Object[] {target, level, xoffset, yoffset, width, height, format, type, pixels});
    }

    @Override public void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width, int height, int format, int type, FloatBuffer pixels) {
        before("glTexSubImage2D");
        super.glTexSubImage2D(target, level, xoffset, yoffset, width, height, format, type, pixels);
        after("glTexSubImage2D", () -> new Object[] {target, level, xoffset, yoffset, width, height, format, type, pixels});
    }

    @Override public void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width, int height, int format, int type, long pixels) {
        before("glTexSubImage2D");
        super.glTexSubImage2D(target, level, xoffset, yoffset, width, height, format, type, pixels);
        after("glTexSubImage2D", () -> new Object[] {target, level, xoffset, yoffset, width, height, format, type, pixels});
    }

    @Override public void glUniform1f(int location, float v0) {
        before("glUniform1f");
        super.glUniform1f(location, v0);
        after("glUniform1f", () -> new Object[] {location, v0});
    }

    @Override public void glUniform1i(int location, int v0) {
        before("glUniform1i");
        super.glUniform1i(location, v0);
        after("glUniform1i", () -> new Object[] {location, v0});
    }

    @Override public void glUniform1ui(int location, int v0) {
        before("glUniform1ui");
        super.glUniform1ui(location, v0);
        after("glUniform1ui", () -> new Object[] {location, v0});
    }

    @Override public void glUniform2f(int location, float v0, float v1) {
        before("glUniform2f");
        super.glUniform2f(location, v0, v1);
        after("glUniform2f", () -> new Object[] {location, v0, v1});
    }

    @Override public void glUniform2i(int location, int v0, int v1) {
        before("glUniform2i");
        super.glUniform2i(location, v0, v1);
        after("glUniform2i", () -> new Object[] {location, v0, v1});
    }

    @Override public void glUniform3f(int location, float v0, float v1, float v2) {
        before("glUniform3f");
        super.glUniform3f(location, v0, v1, v2);
        after("glUniform3f", () -> new Object[] {location, v0, v1, v2});
    }

    @Override public void glUniform4f(int location, float v0, float v1, float v2, float v3) {
        before("glUniform4f");
        super.glUniform4f(location, v0, v1, v2, v3);
        after("glUniform4f", () -> new Object[] {location, v0, v1, v2, v3});
    }

    @Override public void glUniform4i(int location, int v0, int v1, int v2, int v3) {
        before("glUniform4i");
        super.glUniform4i(location, v0, v1, v2, v3);
        after("glUniform4i", () -> new Object[] {location, v0, v1, v2, v3});
    }

    @Override public void glUniform1fv(int location, float[] value) {
        before("glUniform1fv");
        super.glUniform1fv(location, value);
        after("glUniform1fv", () -> new Object[] {location, value});
    }

    @Override public void glUniformMatrix4fv(int location, boolean transpose, float[] value) {
        before("glUniformMatrix4fv");
        super.glUniformMatrix4fv(location, transpose, value);
        after("glUniformMatrix4fv", () -> new Object[] {location, transpose, value});
    }

    @Override public boolean glUnmapBuffer(int target) {
        before("glUnmapBuffer");
        var result = super.glUnmapBuffer(target);
        after("glUnmapBuffer", () -> new Object[] {target});
        return result;
    }

    @Override public void glUseProgram(int program) {
        before("glUseProgram");
        super.glUseProgram(program);
        after("glUseProgram", () -> new Object[] {program});
    }

    @Override public void glVertexAttribDivisor(int index, int divisor) {
        before("glVertexAttribDivisor");
        super.glVertexAttribDivisor(index, divisor);
        after("glVertexAttribDivisor", () -> new Object[] {index, divisor});
    }

    @Override public void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, long pointer) {
        before("glVertexAttribPointer");
        super.glVertexAttribPointer(index, size, type, normalized, stride, pointer);
        after("glVertexAttribPointer", () -> new Object[] {index, size, type, normalized, stride, pointer});
    }

    @Override public void glViewport(int x, int y, int w, int h) {
        before("glViewport");
        super.glViewport(x, y, w, h);
        after("glViewport", () -> new Object[] {x, y, w, h});
    }
}

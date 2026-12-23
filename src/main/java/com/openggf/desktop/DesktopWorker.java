package com.openggf.desktop;

import com.openggf.isolation.WorkerPlatform;
import com.openggf.platform.RuntimeMemory;
import com.openggf.platform.VorbisDecoder;
import com.openggf.platform.gl.GL;
import com.openggf.platform.memory.NativePointers;
import com.openggf.tools.SurfacelessEglContext;

import java.nio.file.Path;
import java.util.Locale;

/** Software rendering only. Never connects to a display server, OpenAL, or a hardware driver. */
public final class DesktopWorker implements WorkerPlatform {
    @Override public boolean privateFiles() { return true; }
    @Override public NativePointers nativePointers() { return new LwjglNativeMemory(); }
    @Override public RuntimeMemory runtimeMemory() { return new DesktopRuntimeMemory(); }
    @Override public VorbisDecoder vorbisDecoder() { return new StbVorbisDecoder(); }
    @Override public Thread virtualWorker(String name, Runnable task) { return DesktopThreads.virtual(name, task); }

    @Override public AutoCloseable openOffscreen(int width, int height) throws Exception {
        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        AutoCloseable context = os.startsWith("linux")
                ? SurfacelessEglContext.create(width, height, true)
                : SoftwareMesaContext.open(Path.of(System.getProperty("java.home"), "bin",
                        os.startsWith("windows") ? "osmesa.dll" : "libOSMesa.dylib"), width, height);
        try {
            GL.install(new LwjglGlDriver());
            GL.createCapabilities();
            return context;
        } catch (RuntimeException | Error failure) {
            context.close();
            throw failure;
        }
    }
}

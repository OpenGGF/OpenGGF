package com.openggf.desktop;

import org.lwjgl.opengl.GL;
import org.lwjgl.system.Configuration;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.nio.file.FileSystems;
import java.nio.file.Path;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;

/**
 * Single-use software OpenGL context for a restricted game process. Load the
 * exact staged library by absolute path. GLFW's platform search can resolve a
 * different library and the null backend still has platform-specific names.
 */
final class SoftwareMesaContext implements AutoCloseable {
    // GL/osmesa.h, OSMesaCreateContextAttribs, OSMesaMakeCurrent.
    private static final int FORMAT = 0x22, DEPTH_BITS = 0x30, STENCIL_BITS = 0x31;
    private static final int PROFILE = 0x33, CORE = 0x34, MAJOR = 0x36, MINOR = 0x37;
    private static final int RGBA = 0x1908, UNSIGNED_BYTE = 0x1401;

    private final Arena storage;
    private final MethodHandle destroy;
    private final MemorySegment context;

    static SoftwareMesaContext open(Path library, int width, int height) {
        if (library.getFileSystem() != FileSystems.getDefault() || !library.isAbsolute()) {
            throw new IllegalArgumentException("Absolute local software renderer path required");
        }
        Configuration.OPENGL_EXPLICIT_INIT.set(true);
        // JDK 25's Path overload calls toRealPath(), which enumerates ancestors
        // outside the Windows worker's grants. Pass the supervisor-validated
        // absolute filename directly to the OS loader. Never search by basename.
        // Mesa may register process-lifetime thread destructors. Each session has its own JVM.
        var symbols = SymbolLookup.libraryLookup(library.toString(), Arena.global());
        var arena = Arena.ofConfined();
        try {
            return new SoftwareMesaContext(symbols, arena, width, height);
        } catch (RuntimeException | Error failure) {
            arena.close();
            throw failure;
        }
    }

    private SoftwareMesaContext(SymbolLookup symbols, Arena arena, int width, int height) {
        storage = arena;
        var linker = Linker.nativeLinker();
        var create = linker.downcallHandle(symbols.findOrThrow("OSMesaCreateContextAttribs"),
                FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS));
        var bind = linker.downcallHandle(symbols.findOrThrow("OSMesaMakeCurrent"),
                FunctionDescriptor.of(JAVA_BYTE, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT));
        var resolve = linker.downcallHandle(symbols.findOrThrow("OSMesaGetProcAddress"),
                FunctionDescriptor.of(ADDRESS, ADDRESS));
        destroy = linker.downcallHandle(symbols.findOrThrow("OSMesaDestroyContext"),
                FunctionDescriptor.ofVoid(ADDRESS));
        var attributes = arena.allocateFrom(JAVA_INT, FORMAT, RGBA, DEPTH_BITS, 24, STENCIL_BITS, 8,
                PROFILE, CORE, MAJOR, 4, MINOR, 1, 0);
        var pixels = arena.allocate(Math.multiplyExact((long) width * height, 4L), 16);
        context = (MemorySegment) call(create, attributes, MemorySegment.NULL);
        if (context.equals(MemorySegment.NULL)) throw new IllegalStateException("OSMesa context unavailable");
        try {
            if ((byte) call(bind, context, pixels, UNSIGNED_BYTE, width, height) == 0) {
                throw new IllegalStateException("OSMesa framebuffer unavailable");
            }
            GL.create(name -> ((MemorySegment) call(resolve, MemorySegment.ofBuffer(name))).address());
        } catch (RuntimeException | Error failure) {
            call(destroy, context);
            throw failure;
        }
    }

    private static Object call(MethodHandle function, Object... arguments) {
        try {
            return function.invokeWithArguments(arguments);
        } catch (Error error) {
            throw error;
        } catch (Throwable failure) {
            throw new IllegalStateException("Software OpenGL binding failed", failure);
        }
    }

    @Override public void close() {
        try {
            GL.setCapabilities(null);
            GL.destroy();
        } finally {
            try { call(destroy, context); }
            finally { storage.close(); }
        }
    }
}

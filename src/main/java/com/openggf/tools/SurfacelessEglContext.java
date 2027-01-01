package com.openggf.tools;

import com.openggf.desktop.DesktopGlProfile;
import com.openggf.desktop.LwjglGlesDriver;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.NativeResource;

/** Capture tools select surfaceless EGL explicitly. The desktop owns the native context. */
final class SurfacelessEglContext implements AutoCloseable {
    static final String PROPERTY = "openggf.headless.gl";
    static final String SURFACELESS = "surfaceless-egl";

    static final String API_PROPERTY = "openggf.headless.egl.api";
    private final NativeResource context;
    private NativeResource binding;
    private boolean modern;

    private SurfacelessEglContext(NativeResource context) {
        this.context = context;
    }

    static boolean requested() {
        String value = System.getProperty(PROPERTY, "");
        if (value.isEmpty()) return false;
        if (!SURFACELESS.equals(value)) {
            throw new IllegalArgumentException(PROPERTY + " supports only " + SURFACELESS + ": " + value);
        }
        return true;
    }

    /** Creates and makes current a pbuffer-backed context, or throws without a display fallback. */
    static SurfacelessEglContext create(int width, int height, boolean coreProfile) {
        return create(width, height, coreProfile, false);
    }

    static SurfacelessEglContext create(int width, int height, boolean coreProfile, boolean embedded) {
        return new SurfacelessEglContext(DesktopGlProfile.createSurfacelessContext(width, height, coreProfile, embedded));
    }

    static boolean embeddedRequested() {
        return switch (System.getProperty(API_PROPERTY, "desktop")) {
            case "desktop" -> false;
            case "es" -> true;
            default -> throw new IllegalArgumentException(API_PROPERTY + " supports desktop and es");
        };
    }

    /** For capture hosts that draw entirely through the shared renderer. */
    static SurfacelessEglContext openRenderer(int width, int height, boolean coreProfile) {
        boolean embedded = embeddedRequested();
        var egl = create(width, height, coreProfile, embedded);
        try {
            egl.modern = embedded || coreProfile;
            if (embedded) {
                egl.binding = LwjglGlesDriver.bindCurrent();
            } else {
                GL.createCapabilities();
                egl.binding = () -> GL.setCapabilities(null);
            }
            return egl;
        } catch (RuntimeException | Error failure) {
            try {
                egl.close();
            } catch (RuntimeException | Error cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    boolean modern() { return modern; }

    @Override public void close() {
        try {
            if (binding != null) binding.free();
        } finally {
            context.close();
        }
    }
}

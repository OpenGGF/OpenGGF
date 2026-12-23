package com.openggf.tools;

import com.openggf.desktop.DesktopGlProfile;
import org.lwjgl.system.NativeResource;

/** Capture tools select surfaceless EGL explicitly. The desktop owns the native context. */
final class SurfacelessEglContext implements AutoCloseable {
    static final String PROPERTY = "openggf.headless.gl";
    static final String SURFACELESS = "surfaceless-egl";

    private final NativeResource context;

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

    @Override public void close() { context.close(); }
}

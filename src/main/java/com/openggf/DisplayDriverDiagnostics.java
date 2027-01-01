package com.openggf;

import com.openggf.graphics.ShaderLoader;

import java.util.function.Consumer;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import static com.openggf.platform.gl.GL.GL_RENDERER;
import static com.openggf.platform.gl.GL.GL_VERSION;
import static com.openggf.platform.gl.GL.glGetString;

/** Inspect the driver of the current game window once, before loading a game. */
public final class DisplayDriverDiagnostics {
    // Intel lists the OpenGL fix in package 15.33.47.5059. GL_VERSION normally
    // reports the Windows file version (10.18.10.5059) after "Build".
    // https://www.intel.com/content/www/us/en/support/articles/000033969/graphics.html
    private static final int FIXED_BUILD = 5059;
    private static final String FIXED_DRIVER = "10.18.10." + FIXED_BUILD;
    private static final Pattern IVY_BRIDGE = Pattern.compile(
            "Intel(?:\\(R\\))? HD Graphics (?:2500|4000)", Pattern.CASE_INSENSITIVE);
    private static final Pattern INTEL_BUILD = Pattern.compile(
            "\\bBuild\\s+((?:10\\.18\\.10|15\\.33(?:\\.\\d{1,2}(?:\\.64)?)?)\\.([1-9]\\d{3}))\\s*$",
            Pattern.CASE_INSENSITIVE);

    /** Read once while the window is healthy, for crash reports written after it may not be. */
    private static volatile String card = "";

    private DisplayDriverDiagnostics() { }

    /** Cached renderer and driver for reports, or an empty string before identification. */
    public static String card() { return card; }

    static void reportCurrent(Logger log, DisplayHotkeyToasts toasts) {
        String version = glGetString(GL_VERSION);
        String renderer = glGetString(GL_RENDERER);
        card = renderer == null || renderer.isBlank() ? ""
                : renderer + ", " + (version == null || version.isBlank() ? "unknown" : version);
        log.info(() -> "OpenGL " + version + " on " + renderer
                + ", shader target " + ShaderLoader.versionHeader().lines().findFirst().orElseThrow());
        warnIfAffected(System.getProperty("os.name"), renderer, version, log::warning, toasts);
    }

    static void warnIfAffected(String os, String renderer, String version,
                               Consumer<String> warn, DisplayHotkeyToasts toasts) {
        if (!"Windows 10".equalsIgnoreCase(os) || renderer == null || version == null
                || !IVY_BRIDGE.matcher(renderer.strip()).matches()) return;
        var build = INTEL_BUILD.matcher(version);
        if (!build.find() || Integer.parseInt(build.group(2)) >= FIXED_BUILD) return;

        warn.accept(renderer + " driver " + build.group(1) + " can slow down OpenGL on Windows 10. "
                + "Update to " + FIXED_DRIVER + " or later (Intel package 15.33.47." + FIXED_BUILD + "). "
                + "https://www.intel.com/content/www/us/en/support/articles/000033969/graphics.html");
        toasts.suggestIntelDriver(FIXED_DRIVER);
    }
}

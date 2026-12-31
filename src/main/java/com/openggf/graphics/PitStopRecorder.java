package com.openggf.graphics;

import com.openggf.game.crash.CrashReportFile;
import com.openggf.version.AppVersion;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.logging.Logger;

import static com.openggf.platform.gl.GL.*;

/** Temporary desktop diagnostic for #1831. All access is on the render thread. */
public final class PitStopRecorder implements GLCommandable {
    private static int reports;
    private final int number = reports;
    private final GraphicsManager graphics;
    private final String scene;
    private final Set<String> paths = new LinkedHashSet<>();
    private int queued, missing, noPalette, draws;
    private int previousError, setupError, drawError;
    private String state;

    private PitStopRecorder(GraphicsManager graphics, String scene) {
        this.graphics = graphics;
        this.scene = scene;
    }

    // Queue both markers even when every lookup misses and no batch is emitted.
    public static PitStopRecorder begin(GraphicsManager graphics, String scene) {
        if (reports >= 10 || isEmbedded()) return null;
        reports++;
        var sample = new PitStopRecorder(graphics, scene);
        graphics.registerCommand((x, y, w, h) -> {
            sample.previousError = glGetError();
            graphics.pitStopDraw = sample;
        });
        graphics.pitStopSubmission = sample;
        return sample;
    }

    public void end() {
        graphics.pitStopSubmission = null;
        graphics.registerCommand(this);
    }

    void tile(PatternAtlas.Entry entry, Integer palette) {
        if (entry == null) missing++;
        else if (palette == null) noPalette++;
        else queued++;
    }

    void solidTiles(int count) { queued += count; }

    void beforeDraw(String path) {
        paths.add(path);
        if (draws++ == 0) state = state();
        if (setupError == GL_NO_ERROR) setupError = glGetError();
    }

    void afterDraw() {
        if (drawError == GL_NO_ERROR) drawError = glGetError();
    }

    private static String rectangle(int name) {
        int[] values = new int[4];
        glGetIntegerv(name, values);
        return Arrays.toString(values);
    }

    private String state() {
        return "hostSceneActive=" + (graphics.ownedSceneViewport() != null)
                + " viewport=" + rectangle(GL_VIEWPORT)
                + "\nscissor=" + glIsEnabled(GL_SCISSOR_TEST) + " box=" + rectangle(GL_SCISSOR_BOX)
                + "\nstencil=" + glIsEnabled(GL_STENCIL_TEST) + " func=" + glGetInteger(GL_STENCIL_FUNC)
                + " ref=" + glGetInteger(GL_STENCIL_REF) + " mask=" + glGetInteger(GL_STENCIL_VALUE_MASK)
                + "\ndepth=" + glIsEnabled(GL_DEPTH_TEST) + " write=" + glGetInteger(GL_DEPTH_WRITEMASK)
                + "\nblend=" + glIsEnabled(GL_BLEND) + " src=" + glGetInteger(GL_BLEND_SRC_RGB)
                + " dst=" + glGetInteger(GL_BLEND_DST_RGB);
    }

    @Override public void discard() {
        if (graphics.pitStopDraw == this) graphics.pitStopDraw = null;
    }

    @Override public void execute(int x, int y, int width, int height) {
        discard();
        var text = "OpenGGF " + AppVersion.get()
                + "\nGPU=" + glGetString(GL_RENDERER) + "\nOpenGL/driver=" + glGetString(GL_VERSION)
                + "\n" + scene + " picture=" + width + "x" + height
                + "\ntiles queued=" + queued + " skipped=" + (missing + noPalette)
                + " missingAtlas=" + missing + " missingPalette=" + noPalette
                + "\npath=" + (paths.isEmpty() ? "none" : String.join(",", paths)) + " draws=" + draws
                + "\nglGetError beforePass=0x" + Integer.toHexString(previousError)
                + (draws == 0 ? " draw=n/a" : " setup=0x" + Integer.toHexString(setupError)
                        + " draw=0x" + Integer.toHexString(drawError))
                + "\n" + (state == null ? state() : state) + "\n";
        try {
            var directory = Files.createDirectories(CrashReportFile.DEFAULT_DIRECTORY);
            Files.writeString(directory.resolve("pit-stop-" + System.currentTimeMillis() + "-" + number + ".txt"),
                    text, StandardOpenOption.CREATE_NEW);
        } catch (IOException | SecurityException failure) {
            Logger.getLogger(PitStopRecorder.class.getName()).warning("Could not save pit stop report");
        }
    }
}

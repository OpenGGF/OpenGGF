package com.openggf.mods.scene.host;

import com.openggf.BenchLoop;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.mods.scene.SceneCanvas;
import java.io.IOException;
import java.util.List;

/** Access only in the standalone APK. GL always belongs to the trusted process. */
public final class BenchRenderer implements AutoCloseable {
    private final SceneRenderer renderer = new SceneRenderer();
    private final int[] viewport = {0, 0, BenchLoop.WIDTH, BenchLoop.HEIGHT};
    // SceneRenderer already converts the scene's downward Y axis to screen space.
    private final float[] projection = OrthoMatrix.ortho2D(0, BenchLoop.WIDTH, 0, BenchLoop.HEIGHT);

    public BenchRenderer() throws IOException {
        renderer.init();
    }

    public void render(List<SceneDrawOp> ops) {
        renderer.render(ops, projection, BenchLoop.WIDTH, BenchLoop.HEIGHT, viewport);
    }

    public static void replay(SceneCanvas canvas, List<SceneDrawOp> ops) {
        ((RecordingCanvas) canvas).ops().addAll(ops);
    }

    @Override public void close() {
        renderer.cleanup();
    }
}

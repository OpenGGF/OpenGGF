package typinghog.play;

import com.openggf.camera.Camera;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.LevelManager;
import com.openggf.stageplay.runtime.DirectedWorldPresenter;

/**
 * Draw-only projection of the held native world. Delegates to the supported
 * {@link DirectedWorldPresenter} facade without referencing internal presentation owners.
 */
final class SectionPresentation implements AutoCloseable {
    private final DirectedWorldPresenter world = new DirectedWorldPresenter();

    void draw(GraphicsManager graphics, LevelManager level, Camera camera) {
        if (graphics == null || level == null || camera == null) return;
        world.draw(graphics, level, camera);
    }

    @Override public void close() {
        world.close();
    }
}

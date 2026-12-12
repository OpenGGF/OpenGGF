package starpost.realtown;

import com.openggf.camera.Camera;
import com.openggf.game.render.SpecialRenderEffect;
import com.openggf.game.render.SpecialRenderEffectContext;
import com.openggf.game.render.SpecialRenderEffectStage;
import com.openggf.graphics.GraphicsManager;

/**
 * Draw-only layers an act's director binds around the native sprites: scenery after the
 * foreground (buildings and decks that characters pass in front of) and an overlay after every
 * sprite (the HUD, dialogue and the rider's pose, which nothing in the level may cover).
 * A new act runtime clears both; directors rebind them from their update.
 */
public final class ActLayers {
    @FunctionalInterface
    public interface Layer { void draw(GraphicsManager graphics, Camera camera); }

    private Layer scenery, overlay;

    public void bindScenery(Layer layer) { scenery = layer; }
    public void bindOverlay(Layer layer) { overlay = layer; }
    public void clear() { scenery = null; overlay = null; }

    public SpecialRenderEffect sceneryEffect() {
        return new SpecialRenderEffect() {
            public SpecialRenderEffectStage stage() { return SpecialRenderEffectStage.AFTER_FOREGROUND; }
            public void render(SpecialRenderEffectContext frame) {
                Layer current = scenery;
                if (current != null) current.draw(frame.graphicsManager(), frame.camera());
            }
        };
    }

    public SpecialRenderEffect overlayEffect() {
        return new SpecialRenderEffect() {
            public SpecialRenderEffectStage stage() { return SpecialRenderEffectStage.AFTER_SPRITES; }
            public void render(SpecialRenderEffectContext frame) {
                Layer current = overlay;
                if (current != null) current.draw(frame.graphicsManager(), frame.camera());
            }
        };
    }
}

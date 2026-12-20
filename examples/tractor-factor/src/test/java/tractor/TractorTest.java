package tractor;

import com.openggf.mods.run.RunHandle;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.scene.SceneSpriteSet;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The tractor must follow the contact surface even in acts with reverse gravity. */
class TractorTest {
    private final Tractor tractor = new Tractor(new Driver(), new int[16]);
    private final Garage garage = new Garage(false, 0);

    @Test void rearAndFrontTyresFollowTheNormalThroughALoop() {
        contact(0,   false, false, 19, -12, 19, 15, 19);
        contact(192, false, false, 19, 19, 12, 19, -15);
        contact(128, false, false, 19, 12, -19, -15, -19);
        contact(64,  false, false, 19, -19, -12, -19, 15);
        contact(0,   true,  false, 14, 11, 14, -16, 14);
        contact(0,   false, true,  19, -12, -20, 15, -20);
        contact(192, true,  true,  14, 14, 10, 14, -17);
    }

    private void contact(int angle, boolean left, boolean reversed, int radius, int ax, int ay, int bx, int by) {
        var motion = new RunHandle.PlayerMotion(angle, 0, 0, 0, radius, false, left, reversed, radius == 14, false);
        var sprite = tractor.drive(garage, motion, 1, 0, false);
        assertEquals(Pixels.INK, sprite.image().pixel(sprite.originX() + ax, sprite.originY() + ay));
        assertEquals(Pixels.INK, sprite.image().pixel(sprite.originX() + bx, sprite.originY() + by));
    }

    private static final class Driver implements SceneSpriteSet {
        @Override public int frameCount() { return 1; }
        @Override public SceneSprite frame(int n) { return SceneSprite.of(new SceneImage(1, 1, new int[]{Pixels.BLUE})); }
        @Override public int[] animationFrames(int id) { return new int[]{0}; }
        @Override public int animationDelay(int id) { return 1; }
    }
}

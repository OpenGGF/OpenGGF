package tractor;

import com.openggf.mods.run.RunHandle;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.scene.SceneSpriteSet;
import org.junit.jupiter.api.Test;

import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

/** The tractor must follow the contact surface even in acts with reverse gravity. */
class TractorTest {
    private final Tractor tractor = new Tractor(new Driver(), new int[16]);
    private final Garage garage = new Garage(false, 0);

    @Test void allSixtyFourBuildsLookDifferentAndFitOnePalette() {
        var pictures = new HashSet<IntBuffer>();
        for (int mask = 0; mask < 64; mask++) {
            tractor.preview(6, mask, 7, true, false);
            int[] pixels = tractor.picture().image().pixels();
            assertTrue(Arrays.stream(pixels).filter(c -> c != 0).distinct().count() <= 15,
                    "too many colours for build " + mask);
            assertTrue(pictures.add(IntBuffer.wrap(pixels)), "invisible part on build " + mask);
        }
    }

    @Test void poweringUpOnlyChangesTheRider() {
        var normal = new RunHandle.PlayerMotion(0, 0, 0, 0, 19,
                false, false, false, false, false, true, false);
        var powered = new RunHandle.PlayerMotion(0, 0, 0, 0, 19,
                false, false, false, false, false, true, true);
        int[] before = tractor.drive(garage, normal, 1, 0, false).image().pixels();
        int[] after = tractor.drive(garage, powered, 1, 0, false).image().pixels();
        int changed = 0;
        for (int i = 0; i < before.length; i++) {
            if (before[i] == after[i]) continue;
            int expected = switch (before[i]) {
                case Pixels.NAVY -> Pixels.ORANGE;
                case Pixels.BLUE -> Pixels.GOLD;
                case Pixels.SKY -> Pixels.WHITE;
                default -> fail("changed a colour outside the driver's blue ramp");
            };
            assertEquals(expected, after[i]);
            changed++;
        }
        assertEquals(3, changed, "all three shades of the test driver's quills");
    }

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
        var motion = new RunHandle.PlayerMotion(angle, 0, 0, 0, radius,
                false, left, reversed, radius == 14, false, false, false);
        var sprite = tractor.drive(garage, motion, 1, 0, false);
        assertEquals(Pixels.INK, sprite.image().pixel(sprite.originX() + ax, sprite.originY() + ay));
        assertEquals(Pixels.INK, sprite.image().pixel(sprite.originX() + bx, sprite.originY() + by));
    }

    private static final class Driver implements SceneSpriteSet {
        @Override public int frameCount() { return 1; }
        @Override public SceneSprite frame(int n) {
            return SceneSprite.of(new SceneImage(3, 1, new int[]{Pixels.NAVY, Pixels.BLUE, Pixels.SKY}));
        }
        @Override public int[] animationFrames(int id) { return new int[]{0}; }
        @Override public int animationDelay(int id) { return 1; }
    }
}

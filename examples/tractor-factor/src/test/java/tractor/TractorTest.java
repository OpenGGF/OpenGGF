package tractor;

import com.openggf.game.CharacterPresentation;
import com.openggf.mods.run.PlayerPose;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunStep;
import com.openggf.mods.scene.SceneAudio;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.scene.SceneSpriteSet;
import org.junit.jupiter.api.Test;

import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The tractor must follow the contact surface even in acts with reverse gravity. */
class TractorTest {
    private final Tractor tractor = new Tractor(new Driver(), new int[16]);
    private final Garage garage = new Garage(false, 0);

    @Test void drivingOverlayFollowsTheFirstStepOfEachAttempt() {
        var player = new GarageTest.Player() {
            int retries;
            @Override public void retry() { retries++; }
            @Override public PlayerMotion playerMotion() { return GarageTest.motion(0, false); }
            @Override public void setPlayerSprite(SceneSprite sprite) { }
            @Override public void setSignpostFace(CharacterPresentation.SignFrame face) { }
        };
        var run = new TractorRun(tractor, false, new BarnBand(new SceneAudio() {
            @Override public void playMusic(int id) { fail(); }
            @Override public void playSfx(int id) { fail(); }
            @Override public void fadeOutMusic() { fail(); }
            @Override public void stopMusic() { fail(); }
        }));
        run.handle = player;
        var spec = new Itinerary(List.of("s1")).current().spec();
        var start = new RunLevelStart(spec, "", false, 0, 0, false);
        var pose = new PlayerPose(80, 944, 0, false, false, 2, false);
        var first = new RunStep(0, 0, false, pose, false, -1, false);
        assertFalse(run.showOverlay());
        run.onLevelReady(start);
        assertFalse(run.showOverlay(), "title card");
        run.paused = true;
        assertTrue(run.showOverlay(), "focus loss must leave a visible resume menu");
        run.paused = false;
        run.afterStep(first);
        assertTrue(run.showOverlay());

        run.retry();
        assertEquals(1, player.retries);
        assertFalse(run.showOverlay(), "outgoing attempt");
        run.afterStep(new RunStep(1, 0, false, pose, false, -1, false));
        assertFalse(run.showOverlay(), "a final old pose cannot undo the retry");
        run.onLevelReady(start);
        assertFalse(run.showOverlay(), "reload");
        run.afterStep(first);
        assertTrue(run.showOverlay(), "first step after retry");

        run.onLevelReady(new RunLevelStart(spec, "", false, 0, 0, true));
        assertFalse(run.showOverlay(), "fast restart");
        run.afterStep(first);
        assertTrue(run.showOverlay(), "first step after a crash");
    }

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

    @Test void theNitroJetAndBladeFollowTheTractorAndStayInItsPalette() {
        var player = new GarageTest.Player();
        garage.nitro.controls(false, false);
        garage.nitro.controls(true, false);
        garage.nitro.request(player, false);
        garage.nitro.step(0);
        int mid = tractor.picture().originX();
        var right = tractor.drive(garage, GarageTest.motion(0, false), 4, 0, false).image();
        assertEquals(Pixels.WHITE, right.pixel(mid - 33, mid + 7));
        assertEquals(Pixels.CYAN, right.pixel(mid + 30, mid + 15));
        var ceiling = tractor.drive(garage, GarageTest.motion(128, false), 4, 0, false).image();
        assertEquals(Pixels.WHITE, ceiling.pixel(mid + 33, mid - 7));
        assertEquals(Pixels.CYAN, ceiling.pixel(mid - 30, mid - 15));
        assertTrue(Arrays.stream(ceiling.pixels()).filter(c -> c != 0).distinct().count() <= 15);
        garage.nitro.step(0);
        var coast = tractor.drive(garage, GarageTest.motion(0, false), 4, 0, false).image();
        assertEquals(0, coast.pixel(mid - 33, mid + 7));
        assertEquals(0, coast.pixel(mid + 30, mid + 15));
    }

    @Test void theSameEmptyTractorGetsTheSignInEveryGame() {
        byte[] original = FinishSign.portrait("s1").face().pixels();
        assertEquals(48 * 32, original.length);
        assertEquals(15, original[7 * 48 + 15], "gold showing through the empty cab");
        assertEquals(12, original[16 * 48 + 32], "red paint on the bonnet");
        // Translate S1 indices to the other hosts' native colours, leaving the blue ramp unused.
        byte[] sequel = {0, 1, -1, -1, -1, -1, 6, 7, 8, 9, 10, -1, 12, 13, -1, 14};
        byte[] lockedOn = {0, 15, -1, -1, -1, -1, 1, 12, 13, 14, 10, -1, 6, 7, -1, 9};
        var s2 = FinishSign.portrait("s2").face().pixels();
        var s3k = FinishSign.portrait("s3k").face().pixels();
        for (int i = 0; i < original.length; i++) {
            assertEquals(sequel[original[i]], s2[i]);
            assertEquals(lockedOn[original[i]], s3k[i]);
        }
        assertArrayEquals(original, FinishSign.portrait("scd").face().pixels());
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

    @Test void descendingSwitchbackShowsBothHeadlightsBetweenOppositeProfiles() {
        var motion = new RunHandle.PlayerMotion(14, 0x1800, 0, 0, 19,
                false, false, false, false, false, true, false);
        int mid = tractor.picture().originX();
        var right = tractor.drive(garage, motion, 4, 0, Tractor.Bend.downhill(16, 16), false).image().pixels();
        var front = tractor.drive(garage, motion, 4, 0, Tractor.Bend.downhill(-2, 16), false).image();
        assertEquals(Pixels.GOLD, front.pixel(mid - 9, mid + 3));
        assertEquals(Pixels.GOLD, front.pixel(mid + 9, mid + 3));
        assertTrue(Arrays.stream(front.pixels()).filter(c -> c != 0).distinct().count() <= 15);
        var left = tractor.drive(garage, motion, 4, 0, Tractor.Bend.downhill(-24, 16), false).image().pixels();
        var leftBank = new RunHandle.PlayerMotion(242, 0x1800, 0, 0, 19,
                false, true, false, false, false, true, false);
        assertFalse(Arrays.equals(right, left));
        assertArrayEquals(tractor.drive(garage, leftBank, 4, 0, false).image().pixels(), left);
        var out = tractor.drive(garage, motion, 4, 0, Tractor.Bend.downhill(12, -3), false);
        assertArrayEquals(right, out.image().pixels());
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

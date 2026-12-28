package com.openggf.level;

import com.openggf.game.GameServices;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.level.scroll.ScrollProjection;
import com.openggf.level.scroll.ScrollProjectionPhase;
import com.openggf.level.scroll.ScrollView;
import com.openggf.tests.TestEnvironment;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Sonic CD stops a zone's scroll while its title card leaves, in a time warp and when the player dies. A NATIVE
 * widescreen picture held at the level's edge samples the background away from the native camera, so the stopped scroll
 * has to show the same background there as the frame before it, or the backdrop jumps as the scroll stops and starts.
 */
class TestSonicCdStoppedScrollPicture {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    @BeforeEach
    @AfterEach
    void reset() { TestEnvironment.resetAll(); }

    @ParameterizedTest(name = "zone {0}, stage {1}")
    @CsvSource({"0,0", "0,1", "1,0", "2,0", "2,4", "3,0", "4,0", "5,0", "6,0"})
    void aStoppedScrollKeepsTheBackgroundOfAWidePictureHeldAtTheEdge(int zone, int stage) throws Exception {
        var settings = new GameplayCaptureSession.Settings(528, "sonic", "", "off", null, null, null, null,
                false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        var disc = DISC.borrow();
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(disc, new SonicCdGameModule(), zone, stage, settings);
            var level = GameServices.level();
            var flags = ((CdLevel) level.getCurrentLevel()).flags();
            for (int i = 0; i < 90; i++) session.step(null);
            assertFalse(flags.scrollLock, "the scroll runs before the check");
            int x = level.camera.getX(), y = level.camera.getY();
            ScrollProjectionPhase running = level.parallaxManager.projectionPhase();
            assertNotNull(running);

            flags.scrollLock = true;
            session.step(null);
            assertEquals(x, level.camera.getX());
            assertEquals(y, level.camera.getY());
            ScrollProjectionPhase stopped = level.parallaxManager.projectionPhase();

            int[] here = sample(stopped, x, y).horizontal();
            assertArrayEquals(level.parallaxManager.getHScrollForShader(), here, "the native view keeps its words");
            for (int dx : new int[]{0, 16, 40, 104, 240}) {
                int[] words = sample(stopped, x + dx, y).horizontal();
                assertArrayEquals(sample(running, x + dx, y).horizontal(), words, "the picture " + dx + " pixels away");
                if (dx >= 40) assertFalse(Arrays.equals(background(here), background(words)), "layers still have rates");
            }
            assertEquals(sample(stopped, x, y).backgroundY(), sample(stopped, x, y + 64).backgroundY(),
                    "a stopped scroll leaves the background's Y alone");
        }
    }

    private static ScrollProjection sample(ScrollProjectionPhase phase, int x, int y) {
        return phase.sample(new ScrollView(x, y, 320, 224));
    }

    private static int[] background(int[] words) { return Arrays.stream(words).map(word -> word & 0xFFFF).toArray(); }
}

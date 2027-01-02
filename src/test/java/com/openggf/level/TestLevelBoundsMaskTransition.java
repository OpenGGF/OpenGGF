package com.openggf.level;

import com.openggf.graphics.ArenaMaskState;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TestLevelBoundsMaskTransition {
    @Test void visiblePixelsFadeOnLockWhileExistingWingsStayOpaque() {
        var transition = new LevelBoundsMaskTransition();
        transition.advance(new ArenaMaskState(100, 700, 0), 0, 800);
        assertEquals(1, transition.sample().opacityAt(20));
        transition.advance(new ArenaMaskState(240, 560, 1), 0, 800);
        assertEquals(1, transition.sample().opacityAt(20));
        assertEquals(1f/23, transition.sample().opacityAt(150), 0.0001);
        var saved = transition.capture();
        for(int tick=2;tick<=23;tick++) transition.advance(new ArenaMaskState(240,560,tick),0,800);
        assertEquals(1,transition.sample().opacityAt(150),0.0001);
        transition.restore(saved);
        assertEquals(1f/23,transition.sample().opacityAt(150),0.0001);
        transition.advance(new ArenaMaskState(240,560,1),0,800);
        assertEquals(saved,transition.capture(),"pause/draw repeats must not advance fade");
        for(int tick=2;tick<=23;tick++) transition.advance(new ArenaMaskState(240,560,tick),0,800);
        assertEquals(1,transition.sample().opacityAt(150),0.0001);
        for(int tick=46;tick<=135;tick++) transition.advance(new ArenaMaskState(0,800,tick),0,800);
        assertFalse(transition.sample().visible(800));
    }
    @Test void movingCameraDoesNotTurnActivationFadeIntoASpatialWipe() {
        var transition = new LevelBoundsMaskTransition();
        transition.advance(new ArenaMaskState(0, 800, 0), 1000, 800);
        for (int tick = 1; tick <= 23; tick++) {
            transition.advance(new ArenaMaskState(240 + tick * 8, 560 + tick * 8, tick), 1000 - tick * 8, 800);
            for (int x = 0; x < 228; x++) {
                assertEquals(Math.min(1f, tick / 23f), transition.sample().opacityAt(x), 0.000001,
                        "all already-visible left columns must fade together despite camera movement");
            }
            assertEquals(0, transition.sample().opacityAt(240 + tick * 8));
        }
    }

    @Test void nextEffectiveLockCrossfadesFromDisplayedShapeWithOneProgressValue() {
        var transition = new LevelBoundsMaskTransition();
        transition.advance(new ArenaMaskState(0,800,0),0,800);
        for (int tick=1; tick<=10; tick++) {
            transition.advance(new ArenaMaskState(tick*4,800,tick),0,800);
        }
        float existing = transition.sample().opacityAt(0);
        transition.advance(new ArenaMaskState(240,800,11),0,800);
        assertEquals(existing + (1-existing)/23, transition.sample().opacityAt(0), 0.000001);
        assertEquals(1f/23, transition.sample().opacityAt(239), 0.000001);
        for (int tick=12; tick<=33; tick++) {
            transition.advance(new ArenaMaskState(240,800,tick),0,800);
            float progress = (tick-10)/23f;
            assertEquals(existing+(1-existing)*progress, transition.sample().opacityAt(0), 0.000001);
            assertEquals(progress, transition.sample().opacityAt(239), 0.000001);
        }
        for (int x=0; x<240; x++) assertEquals(1,transition.sample().opacityAt(x));
        assertEquals(0,transition.sample().opacityAt(240));
    }

    @Test void reversalUsesDisplayedOpacityAndEdgesHaveIndependentDeadlines() {
        var transition = new LevelBoundsMaskTransition();
        transition.advance(new ArenaMaskState(0,800,0),0,800);
        for (int tick=1; tick<=10; tick++) transition.advance(new ArenaMaskState(240,560,tick),0,800);
        float displayed=transition.sample().opacityAt(20);
        transition.advance(new ArenaMaskState(0,560,11),0,800);
        assertEquals(displayed*22/23,transition.sample().opacityAt(20),0.000001);
        float releasing=transition.sample().opacityAt(20);
        transition.advance(new ArenaMaskState(240,560,12),0,800);
        assertEquals(releasing+(1-releasing)/23,transition.sample().opacityAt(20),0.000001);
        for(int tick=13;tick<=23;tick++) transition.advance(new ArenaMaskState(240,560,tick),0,800);
        assertEquals(1,transition.sample().opacityAt(799));
        assertTrue(transition.sample().opacityAt(20)<1);
    }

    @Test void revealingTheApproachDoesNotSkipTheRightEdgeFade() {
        var transition = new LevelBoundsMaskTransition();
        var corridor = new LevelBoundsMaskGeometry.Bounds(0, 308, 200);
        transition.advance(new ArenaMaskState(0, 527, 0), 100, 528);
        transition.advance(new ArenaMaskState(0, 528, 1), 100, 528, true, corridor.keepRightFade(100, 528));
        assertEquals(22f / 23, transition.sample().opacityAt(527), 0.000001);
    }

    @Test void openingTheSecondRoomClearsBothWingsWhenTheViewFits() {
        var transition = new LevelBoundsMaskTransition();
        int width = 426;
        var held = ArenaMaskState.fromBounds(0x100, 0x100, 203, width, 1, false);
        transition.advance(held, 203, width);
        assertTrue(transition.sample().visible(width));
        var saved = transition.capture();
        for (int pass = 0; pass < 2; pass++) {
            transition.restore(saved);
            for (int x = 203; x <= 470; x += 6) {
                var wide = ArenaMaskState.fromBounds(0x100, 0x240, x, width, x, false);
                transition.advance(wide, x, width, true);
                var sample = transition.sample();
                assertEquals(Math.max(0, 0x100 - x), sample.left());
                assertEquals(x < 0x100, sample.visible(width), "pan X " + x);
                for (int column = 0; column < width; column++) {
                    assertEquals(x + column < 0x100 ? 1f : 0f, sample.opacityAt(column), "pan X " + x);
                }
            }
        }
    }

    @Test void worldProjectionRewindAndTeleportPreserveTheirContracts() {
        var transition=new LevelBoundsMaskTransition();
        transition.advance(new ArenaMaskState(0,800,0),0,800);
        for(int tick=1;tick<=10;tick++) transition.advance(new ArenaMaskState(240,560,tick),0,800);
        var saved=transition.capture();
        transition.advance(new ArenaMaskState(232,552,11),8,800);
        var replay=transition.sample();
        assertEquals(11f/23,replay.opacityAt(231),0.000001);
        assertEquals(0,replay.opacityAt(232));
        transition.restore(saved);
        transition.advance(new ArenaMaskState(232,552,11),8,800);
        assertEquals(replay,transition.sample());
        transition.advance(new ArenaMaskState(0,800,12),10000,800);
        assertFalse(transition.sample().visible(800));
    }

    @Test void newlyExposedWorldColumnsInheritFadeRatherThanArrivingOpaque() {
        var transition = new LevelBoundsMaskTransition();
        transition.advance(new ArenaMaskState(0,800,0),0,800);
        transition.advance(new ArenaMaskState(100,800,1),-100,800);
        assertEquals(1f/23,transition.sample().opacityAt(20),0.0001,
                "a newly covered world column fades instead of sweeping in opaque");
        assertEquals(0,transition.sample().opacityAt(120),"unmasked viewport column remains clear");
        transition.resetForMissingSnapshot();
        assertNull(transition.sample());
        var fresh = transition.capture();
        assertNotNull(fresh, "registry captures before the first prepared scene must be valid");
        transition.advance(new ArenaMaskState(100,700,2),0,800);
        transition.restore(fresh);
        assertNull(transition.sample());
    }

    @Test void exactRowsSurviveSettledFramesCameraMotionInterruptionAndRewind() {
        var transition = new LevelBoundsMaskTransition();
        for (int tick = 0; tick < 4; tick++) {
            assertRow(advance(transition, -2, 805, tick, 1000 - tick, 800),
                    tick, 800, x -> 0f);
        }

        for (int tick = 4; tick <= 12; tick++) {
            int shift = tick - 4;
            float progress = (tick - 3) / 23f;
            assertRow(advance(transition, 240 + shift, 560 + shift, tick, 997 - shift, 800),
                    tick, 800, x -> x < 240 + shift || x >= 560 + shift ? progress : 0f);
        }

        var saved = transition.capture();
        runInterruptedLockAndRelease(transition);
        var released = transition.capture();
        transition.restore(saved);
        runInterruptedLockAndRelease(transition);
        assertEquals(released, transition.capture());

        assertRow(advance(transition, 10, 100, 70, 10000, 320), 70, 320, x -> 0f);
        assertRow(advance(transition, 20, 150, 71, 10001, 320), 71, 320, x -> 0f);
    }

    @Test void aSettledMaskWithUnchangedScreenBoundsStillReprojectsOnCameraMotion() {
        var transition = new LevelBoundsMaskTransition();
        assertRow(advance(transition, 240, 560, 0, 1000, 800), 0, 800,
                x -> x < 240 || x >= 560 ? 1f : 0f);
        var settled = transition.capture();

        assertRow(advance(transition, 240, 560, 1, 1010, 800), 1, 800, x -> {
            if (x < 230 || x >= 560) return 1f;
            if (x < 240) return 1f / 23;
            return x >= 550 ? 1f - 1f / 23 : 0f;
        });
        var moved = transition.capture();

        transition.restore(settled);
        advance(transition, 240, 560, 1, 1010, 800);
        assertEquals(moved, transition.capture());
    }

    private static void runInterruptedLockAndRelease(LevelBoundsMaskTransition transition) {
        float oldOpacity = 9 / 23f;
        for (int tick = 13; tick <= 38; tick++) {
            float leftProgress = Math.min(23, tick - 12) / 23f;
            float rightProgress = Math.min(23, tick - 3) / 23f;
            assertRow(advance(transition, 100, 568, tick, 989, 800), tick, 800, x -> {
                if (x < 100) return oldOpacity + (1 - oldOpacity) * leftProgress;
                if (x < 248) return oldOpacity + (0 - oldOpacity) * leftProgress;
                return x >= 568 ? rightProgress : 0f;
            });
        }
        // Once the whole view fits, even a dissolving old wing would
        // cover legal play space. Release it on the first full frame.
        for (int tick = 39; tick <= 61; tick++) {
            assertRow(advance(transition, 0, 800, tick, 989, 800), tick, 800, x -> 0f);
        }
        assertRow(advance(transition, 0, 800, 62, 1003, 800), 62, 800, x -> 0f);
        assertRow(advance(transition, -1, 802, 63, 1010, 800), 63, 800, x -> 0f);
    }

    private static ArenaMaskState advance(LevelBoundsMaskTransition transition,
            int left, int right, int tick, int camera, int width) {
        transition.advance(new ArenaMaskState(left, right, tick), camera, width);
        var snapshot = transition.capture();
        assertEquals(camera, snapshot.cameraX());
        assertEquals(width, snapshot.width());
        assertEquals(tick, snapshot.tick());
        assertEquals(left, snapshot.sample().left());
        assertEquals(right, snapshot.sample().right());
        return transition.sample();
    }

    private static void assertRow(ArenaMaskState sample, int tick, int width,
            java.util.function.IntFunction<Float> expected) {
        assertEquals(tick, sample.noiseFrame());
        for (int x = 0; x < width; x++) {
            assertEquals(expected.apply(x).floatValue(), sample.opacityAt(x), "tick " + tick + ", column " + x);
        }
    }
}

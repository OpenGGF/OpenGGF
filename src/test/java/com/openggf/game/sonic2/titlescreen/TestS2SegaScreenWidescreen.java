package com.openggf.game.sonic2.titlescreen;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure unit tests for Sonic 2's SEGA screen Giant Sonic widescreen motion math
 * (GitHub #1190). Verifies that 320 px stays frame-for-frame identical to the
 * original schedule while wider viewports extend both dashes cleanly across
 * both real screen edges without shifting the centred logo crossing.
 */
class TestS2SegaScreenWidescreen {

    @Test
    void native320ScheduleIsExactFrameForFrame() {
        assertEquals(0, TitleScreenManager.segaRun1EntryExtraFrames(320));
        assertNull(TitleScreenManager.resolveSegaGiantSonicPose(0, 320));

        // Run 1: frames 1..12, centerX = 360 - 32 * frame, hFlip = true
        for (int frame = 1; frame <= 12; frame++) {
            var pose = TitleScreenManager.resolveSegaGiantSonicPose(frame, 320);
            assertNotNull(pose, "frame " + frame);
            assertEquals((frame - 1) & 3, pose.localFrame(), "frame " + frame);
            assertEquals(360 - 32 * frame, pose.centerX(), "frame " + frame);
            assertTrue(pose.hFlip(), "frame " + frame);
        }

        // Mid-wipe gap: frames 13..53
        for (int frame = 13; frame <= 53; frame++) {
            assertNull(TitleScreenManager.resolveSegaGiantSonicPose(frame, 320), "gap frame " + frame);
        }

        // Run 2: frames 54..65, centerX = -64 + 32 * (step + 1), hFlip = false
        for (int frame = 54; frame <= 65; frame++) {
            int step = frame - 54;
            var pose = TitleScreenManager.resolveSegaGiantSonicPose(frame, 320);
            assertNotNull(pose, "frame " + frame);
            assertEquals(step & 3, pose.localFrame(), "frame " + frame);
            assertEquals(-64 + 32 * (step + 1), pose.centerX(), "frame " + frame);
            assertFalse(pose.hFlip(), "frame " + frame);
        }

        // End-wipe / hold: frames 66..120
        for (int frame = 66; frame <= 120; frame++) {
            assertNull(TitleScreenManager.resolveSegaGiantSonicPose(frame, 320), "post frame " + frame);
        }
    }

    @Test
    void wideViewportsEnterAndExitOffBothRealEdgesWhileKeepingLogoAlignment() {
        int[] widths = {352, 400, 426, 528, 800};
        for (int vw : widths) {
            int ox = (vw - 320) / 2;
            int leadIn = TitleScreenManager.segaRun1EntryExtraFrames(vw);
            assertTrue(leadIn >= 1, "expected positive lead-in at width " + vw);

            // Run 1 starts on timer == 1 partially inside the real right edge,
            // and 1 step earlier would be completely off the right edge.
            var firstRun1 = TitleScreenManager.resolveSegaGiantSonicPose(1, vw);
            assertNotNull(firstRun1, "run1 start at width " + vw);
            assertTrue(firstRun1.hFlip());
            int firstLeftEdge = ox + firstRun1.centerX() - 32;
            assertTrue(firstLeftEdge < vw, "run1 should be visible on frame 1 at width " + vw);
            assertTrue(firstLeftEdge + 32 >= vw, "previous step must be off right edge at width " + vw);

            // On core frames 1..12 (timer = leadIn + 1 .. leadIn + 12), Sonic crosses the
            // centred 320 px logo at the exact same positions and animation frames as at 320 px.
            for (int core = 1; core <= 12; core++) {
                var nativePose = TitleScreenManager.resolveSegaGiantSonicPose(core, 320);
                var widePose = TitleScreenManager.resolveSegaGiantSonicPose(core + leadIn, vw);
                assertEquals(nativePose, widePose, "run1 core frame " + core + " at width " + vw);
            }

            // Find end of Run 1: last visible frame crosses real left edge, next is null.
            int t = 1;
            TitleScreenManager.SegaGiantSonicPose lastRun1 = null;
            while (true) {
                var pose = TitleScreenManager.resolveSegaGiantSonicPose(t, vw);
                if (pose == null) break;
                assertTrue(pose.hFlip());
                lastRun1 = pose;
                t++;
            }
            assertNotNull(lastRun1);
            int lastRun1RightEdge = ox + lastRun1.centerX() + 32;
            assertTrue(lastRun1RightEdge > 0 && lastRun1RightEdge <= 32,
                    "run1 should exit smoothly off x=0 at width " + vw + ", rightEdge=" + lastRun1RightEdge);

            // There must be a clean gap before Run 2 starts.
            int gapStart = t;
            while (TitleScreenManager.resolveSegaGiantSonicPose(t, vw) == null) {
                t++;
                assertTrue(t < 100, "run2 never started at width " + vw);
            }
            assertTrue(t > gapStart, "expected clean gap between runs at width " + vw);

            // Run 2 starts partially inside real left edge; previous step would be off left edge.
            var firstRun2 = TitleScreenManager.resolveSegaGiantSonicPose(t, vw);
            assertNotNull(firstRun2);
            assertFalse(firstRun2.hFlip());
            int firstRun2RightEdge = ox + firstRun2.centerX() + 32;
            assertTrue(firstRun2RightEdge > 0 && firstRun2RightEdge <= 32,
                    "run2 should enter smoothly from x=0 at width " + vw + ", rightEdge=" + firstRun2RightEdge);

            // On core frames 54..65, Sonic crosses the centred logo at the exact same positions as at 320 px.
            for (int core = 54; core <= 65; core++) {
                var nativePose = TitleScreenManager.resolveSegaGiantSonicPose(core, 320);
                var widePose = TitleScreenManager.resolveSegaGiantSonicPose(core + leadIn, vw);
                assertEquals(nativePose, widePose, "run2 core frame " + core + " at width " + vw);
            }

            // Find end of Run 2: last visible frame crosses real right edge, next is null,
            // and finishes well before SEGA chant (core frame 106).
            TitleScreenManager.SegaGiantSonicPose lastRun2 = null;
            while (true) {
                var pose = TitleScreenManager.resolveSegaGiantSonicPose(t, vw);
                if (pose == null) break;
                assertFalse(pose.hFlip());
                lastRun2 = pose;
                t++;
            }
            assertNotNull(lastRun2);
            int lastRun2LeftEdge = ox + lastRun2.centerX() - 32;
            assertTrue(lastRun2LeftEdge < vw && lastRun2LeftEdge + 32 >= vw,
                    "run2 should exit smoothly off right edge at width " + vw + ", leftEdge=" + lastRun2LeftEdge);
            assertTrue(t - leadIn < 106, "run2 must finish before SEGA chant at width " + vw);
        }
    }
}

package openggf.racing.server.master;

import com.openggf.net.hub.TrackValidationProfile;
import openggf.timeattack.TimeAttackTrackCatalog;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestBundledProfileSource {
    @Test
    void loadsBundledTableAndDegradesOnUnknownTracks() {
        BundledProfileSource source = new BundledProfileSource();
        TrackValidationProfile aiz1 = source.profileFor("s3k", 0, 0).orElseThrow();
        assertTrue(aiz1.levelWidthPx() > 1000);
        assertTrue(aiz1.levelHeightPx() > 200);
        assertEquals(TrackValidationProfile.GLOBAL_SPEED_CEILING_PX_PER_FRAME,
                aiz1.maxSpeedPxPerFrame());
        assertTrue(source.profileFor("s2", 0, 0).orElseThrow().maxSwapSources() > 0);
        assertTrue(source.profileFor("s3k", 99, 0).isEmpty());
        assertTrue(source.profileFor("nope", 0, 0).isEmpty());
    }

    @Test
    void arenaKeysHaveSeparateLapProfiles() {
        var source = new BundledProfileSource();
        for (int i = 0; i < 5; i++) {
            var profile = source.profileFor(com.openggf.net.protocol.TrackKey.parse("s3k:arena:" + i)).orElseThrow();
            assertEquals(5, profile.lapCount());
            assertEquals(12, profile.maxSwapSources());
        }
        assertTrue(source.profileFor(com.openggf.net.protocol.TrackKey.parse("s3k:arena:5")).isEmpty());
    }

    @Test
    void doomsdayAdmitsTheFlightPastTheLayoutAndItsLevelWrap() {
        // The DDZ flight controller flies past the layout width and wraps the level by $2000 once
        // the camera reaches $7400 (loc_81726, sonic3k.asm:173259-173511): the bundled bounds
        // must admit that flight, so they are not the exporter's layout width.
        var profile = new BundledProfileSource().profileFor("s3k", 12, 0).orElseThrow();
        assertEquals(0x2000, profile.wrapWidthPx());
        var violations = new java.util.ArrayList<String>();
        // The route past the layout edge, then a stream across the $2000 wrap.
        for (int[] xs : new int[][] {{2600, 2630}, {29_830, 29_845, 21_653, 21_670}}) {
            var validator = new com.openggf.net.hub.GhostStreamValidator(profile, () -> 0,
                    (kind, detail) -> violations.add(kind + ": " + detail));
            validator.onAttemptStart(1);
            for (int i = 0; i < xs.length; i++) {
                assertEquals(com.openggf.net.hub.GhostStreamValidator.Verdict.ACCEPT, frame(validator, i, xs[i]),
                        "x=" + xs[i]);
            }
        }
        assertEquals(java.util.List.of(), violations);
    }

    private static com.openggf.net.hub.GhostStreamValidator.Verdict frame(
            com.openggf.net.hub.GhostStreamValidator validator, int index, int x) {
        byte[] data = new byte[com.openggf.net.ghost.GhostFrameCodec.BYTES];
        com.openggf.net.ghost.GhostFrameCodec.encode(
                new com.openggf.net.ghost.GhostFrame(x, 400, 0, false, false, false, 0, false), data, 0);
        return validator.onBatch(new com.openggf.net.protocol.GhostPackets.FramesBatch(1, index, 1, data));
    }

    @Test
    void everyEligibleTimeAttackActHasBounds() {
        // The master admits vote pools and track updates only for eligible acts with bounds, so the
        // regenerated table (TrackProfileExportTool) must cover the whole eligible catalog.
        BundledProfileSource source = new BundledProfileSource();
        for (String game : new String[] {"s1", "s2", "s3k"}) {
            for (TimeAttackTrackCatalog.Track track : TimeAttackTrackCatalog.eligibleFor(game)) {
                assertTrue(source.profileFor(game, track.zone(), track.act()).isPresent(),
                        "no bundled bounds for " + track.key() + " " + track.label());
            }
        }
    }
}

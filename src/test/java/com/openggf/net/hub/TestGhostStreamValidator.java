package com.openggf.net.hub;

import com.openggf.net.ghost.GhostFrame;
import com.openggf.net.ghost.GhostFrameCodec;
import com.openggf.net.protocol.GhostPackets;
import org.junit.jupiter.api.Test;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestGhostStreamValidator {
    private static final TrackValidationProfile PROFILE =
            new TrackValidationProfile(0x2A00, 0x0800, 16, 60);

    private long now = 100_000;
    private final List<String> violations = new ArrayList<>();

    private GhostStreamValidator validator(TrackValidationProfile profile) {
        return new GhostStreamValidator(profile, () -> now,
                (kind, detail) -> violations.add(kind));
    }

    private static byte[] frames(int startX, int step, int count) {
        byte[] data = new byte[count * GhostFrameCodec.BYTES];
        for (int i = 0; i < count; i++) {
            GhostFrameCodec.encode(new GhostFrame(startX + i * step, 0x0100, 1,
                    false, false, false, 2, false), data, i * GhostFrameCodec.BYTES);
        }
        return data;
    }

    private static GhostPackets.FramesBatch batch(int attemptId, int startIndex,
                                                   byte[] frameData) {
        return GhostPackets.decodeFrames(
                GhostPackets.encodeFrames(attemptId, startIndex, frameData));
    }

    private static String hash(byte[]... chunks) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        for (byte[] chunk : chunks) digest.update(chunk);
        return HexFormat.of().formatHex(digest.digest());
    }

    @Test
    void acceptsContiguousLegitimateStream() {
        GhostStreamValidator v = validator(PROFILE);
        v.onAttemptStart(1);
        for (int i = 0; i < 20; i++) {
            now += 50;
            assertEquals(GhostStreamValidator.Verdict.ACCEPT,
                    v.onBatch(batch(1, i * 3, frames(100 + i * 6, 2, 3))));
        }
        assertEquals(0, v.violationCount());
        assertFalse(v.isAttemptFlagged());
    }

    @Test
    void dropsStaleAttemptSilentlyAndResetsOnNewAttempt() {
        GhostStreamValidator v = validator(PROFILE);
        v.onAttemptStart(2);
        assertEquals(GhostStreamValidator.Verdict.ACCEPT,
                v.onBatch(batch(2, 0, frames(100, 2, 3))));
        assertEquals(GhostStreamValidator.Verdict.DROP,
                v.onBatch(batch(1, 0, frames(100, 2, 3))));
        assertTrue(violations.isEmpty());
        v.onAttemptStart(3);
        assertEquals(GhostStreamValidator.Verdict.ACCEPT,
                v.onBatch(batch(3, 0, frames(500, 2, 3))));
    }

    @Test
    void newAttemptMustStartAtFrameZero() {
        GhostStreamValidator v = validator(PROFILE);
        v.onAttemptStart(1);
        assertEquals(GhostStreamValidator.Verdict.DROP,
                v.onBatch(batch(1, 30, frames(100, 2, 3))));
        assertEquals(List.of("frame-gap"), violations);
    }

    @Test
    void frameGapViolates() {
        GhostStreamValidator v = validator(PROFILE);
        v.onAttemptStart(1);
        v.onBatch(batch(1, 0, frames(100, 2, 3)));
        assertEquals(GhostStreamValidator.Verdict.DROP,
                v.onBatch(batch(1, 9, frames(112, 2, 3))));
        assertEquals(List.of("frame-gap"), violations);
    }

    @Test
    void teleportViolatesSpeedCapAcrossBatchBoundary() {
        GhostStreamValidator v = validator(PROFILE);
        v.onAttemptStart(1);
        v.onBatch(batch(1, 0, frames(100, 2, 3)));
        assertEquals(GhostStreamValidator.Verdict.DROP,
                v.onBatch(batch(1, 3, frames(604, 2, 3))));
        assertEquals(List.of("speed"), violations);
    }

    @Test
    void rejectedLateFrameDoesNotSpendAcceptedStreamRateBudget() {
        GhostStreamValidator v = validator(PROFILE);
        v.onAttemptStart(1);
        now += 5_000;
        for (int index = 0; index < 294; index += 3) {
            assertNotEquals(GhostStreamValidator.Verdict.DROP,
                    v.onBatch(batch(1, index, frames(100 + index * 2, 2, 3))));
        }

        byte[] invalid = frames(688, 2, 3);
        GhostFrameCodec.encode(new GhostFrame(5_000, 0x0100, 1,
                false, false, false, 2, false), invalid, 2 * GhostFrameCodec.BYTES);
        assertEquals(GhostStreamValidator.Verdict.DROP, v.onBatch(batch(1, 294, invalid)));
        assertNotEquals(GhostStreamValidator.Verdict.DROP,
                v.onBatch(batch(1, 294, frames(688, 2, 3))));
        assertNotEquals(GhostStreamValidator.Verdict.DROP,
                v.onBatch(batch(1, 297, frames(694, 2, 3))));
    }

    @Test
    void outOfBoundsViolatesOnlyWithProfile() {
        GhostStreamValidator withProfile = validator(PROFILE);
        withProfile.onAttemptStart(1);
        assertEquals(GhostStreamValidator.Verdict.ACCEPT,
                withProfile.onBatch(batch(1, 0, frames(0x2A30, 2, 3))));
        assertEquals(GhostStreamValidator.Verdict.DROP,
                withProfile.onBatch(batch(1, 3, frames(0x2A3E, 2, 3))));
        assertEquals(List.of("bounds"), violations);

        violations.clear();
        GhostStreamValidator degraded = validator(null);
        degraded.onAttemptStart(1);
        assertEquals(GhostStreamValidator.Verdict.ACCEPT,
                degraded.onBatch(batch(1, 0, frames(0x2A3E, 2, 3))));
        assertTrue(violations.isEmpty());
    }

    @Test
    void pacingFlagsSlowMotionButStillRelays() {
        GhostStreamValidator v = validator(PROFILE);
        v.onAttemptStart(1);
        v.onBatch(batch(1, 0, frames(100, 2, 3)));
        now += 10_000;
        assertEquals(GhostStreamValidator.Verdict.ACCEPT_FLAGGED,
                v.onBatch(batch(1, 3, frames(106, 2, 3))));
        assertTrue(v.isAttemptFlagged());
        assertEquals(List.of("pacing"), violations);
        v.onAttemptStart(2);
        v.onBatch(batch(2, 0, frames(100, 2, 3)));
        assertFalse(v.isAttemptFlagged());
    }

    @Test
    void rateCapViolatesOnSustainedOverSixtyFps() {
        GhostStreamValidator v = validator(PROFILE);
        v.onAttemptStart(1);
        int index = 0;
        boolean rateTripped = false;
        for (int i = 0; i < 200 && !rateTripped; i++) {
            GhostStreamValidator.Verdict verdict =
                    v.onBatch(batch(1, index, frames(100 + index * 2, 2, 3)));
            if (verdict != GhostStreamValidator.Verdict.ACCEPT) {
                rateTripped = true;
                assertTrue(violations.contains("rate-cap"));
            } else {
                index += 3;
            }
        }
        assertTrue(rateTripped);
    }

    @Test
    void rejectsStreamThatRunsAheadOfWallClockInsideTokenBurst() {
        GhostStreamValidator v = validator(PROFILE);
        v.onAttemptStart(1);
        for (int start = 0; start < 12; start += 3) {
            assertEquals(GhostStreamValidator.Verdict.ACCEPT,
                    v.onBatch(batch(1, start, frames(100 + start * 2, 2, 3))));
        }

        assertEquals(GhostStreamValidator.Verdict.DROP,
                v.onBatch(batch(1, 12, frames(124, 2, 3))));
        assertEquals(List.of("rate-cap"), violations);
    }

    @Test
    void updateProfileTightensChecksWithoutResettingStreamState() {
        GhostStreamValidator v = validator(null);
        v.onAttemptStart(1);
        v.onBatch(batch(1, 0, frames(0x29F0, 2, 3)));
        v.updateProfile(PROFILE);
        assertEquals(GhostStreamValidator.Verdict.ACCEPT,
                v.onBatch(batch(1, 3, frames(0x29F6, 2, 3))));
        byte[] outOfLevel = new byte[GhostFrameCodec.BYTES];
        GhostFrameCodec.encode(new GhostFrame(0x2A00 + 65, 0x0100, 1,
                false, false, false, 2, false), outOfLevel, 0);
        assertEquals(GhostStreamValidator.Verdict.DROP,
                v.onBatch(batch(1, 6, outOfLevel)));
        assertFalse(violations.isEmpty());
    }

    @Test
    void tenViolationsKick() {
        GhostStreamValidator v = validator(PROFILE);
        v.onAttemptStart(1);
        v.onBatch(batch(1, 0, frames(100, 2, 3)));
        GhostStreamValidator.Verdict last = GhostStreamValidator.Verdict.ACCEPT;
        for (int i = 0; i < 10; i++) {
            last = v.onBatch(batch(1, 999, frames(100, 2, 3)));
        }
        assertEquals(GhostStreamValidator.Verdict.KICK, last);
        assertEquals(10, v.violationCount());
    }

    @Test
    void finishRequiresServerObservedStartContiguousFramesAndMatchingHash() throws Exception {
        GhostStreamValidator v = validator(PROFILE);
        byte[] first = frames(100, 2, 2);
        byte[] last = frames(104, 2, 1);
        String hash = hash(first, last);
        assertFalse(v.hasFinishEvidence(1, 2, hash));

        v.onAttemptStart(1);
        assertFalse(v.hasFinishEvidence(1, 2, hash));
        v.onBatch(batch(1, 0, first));
        assertFalse(v.hasFinishEvidence(1, 2, hash));
        v.onBatch(batch(1, 2, last));
        assertFalse(v.hasFinishEvidence(1, 2, "00".repeat(32)));

        GhostStreamValidator matching = validator(PROFILE);
        matching.onAttemptStart(1);
        matching.onBatch(batch(1, 0, first));
        matching.onBatch(batch(1, 2, last));
        assertTrue(matching.hasFinishEvidence(1, 2, hash));
    }

    @Test
    void pacingClockStartsAtAttemptStartNotFirstBatch() throws Exception {
        GhostStreamValidator v = validator(PROFILE);
        v.onAttemptStart(1);
        now += 10_000;
        assertEquals(GhostStreamValidator.Verdict.ACCEPT_FLAGGED,
                v.onBatch(batch(1, 0, frames(100, 2, 3))));
        assertFalse(v.hasFinishEvidence(1, 2, hash(frames(100, 2, 3))));
    }

    /** A start heard {@code delay} ms late, with every frame played meanwhile behind it. */
    private GhostStreamValidator heardLate(long delay, int frames) {
        GhostStreamValidator v = validator(PROFILE);
        v.onAttemptStart(1, now - delay);
        for (int index = 0; index < frames; index += 3) {
            assertEquals(GhostStreamValidator.Verdict.ACCEPT,
                    v.onBatch(batch(1, index, frames(100 + index * 2, 2, 3))));
        }
        return v;
    }

    @Test
    void lateStartAllowsOnlyTheFramesThatFitTheDelay() {
        GhostStreamValidator v = heardLate(1_000, 78); // 12 + 1000 ms at 66/s
        assertEquals(GhostStreamValidator.Verdict.DROP, v.onBatch(batch(1, 78, frames(256, 2, 3))));
        assertEquals(List.of("rate-cap"), violations);
    }

    @Test
    void lateStartAllowanceStopsAtTwoSeconds() {
        GhostStreamValidator v = heardLate(60_000, 144); // 12 + 2000 ms at 66/s
        assertEquals(GhostStreamValidator.Verdict.DROP, v.onBatch(batch(1, 144, frames(388, 2, 3))));
        assertEquals(List.of("rate-cap"), violations);
    }

    @Test
    void slowMotionIsMeasuredFromTheMovedStart() {
        // 144 frames need two seconds before the message, so 3.5 s later is 5.5 s of play.
        GhostStreamValidator v = heardLate(2_000, 144);
        now += 3_500;
        assertEquals(GhostStreamValidator.Verdict.ACCEPT_FLAGGED,
                v.onBatch(batch(1, 144, frames(388, 2, 3))));
        assertEquals(List.of("pacing"), violations);
    }

    @Test
    void movedStartDoesNotLengthenTheAllowedCountdown() {
        long go = now;
        GhostStreamValidator onTime = heardLate(0, 0);
        GhostStreamValidator late = heardLate(2_000, 144);
        for (GhostStreamValidator v : List.of(onTime, late)) {
            assertTrue(v.plausibleClockStart(144, go));
            assertFalse(v.plausibleClockStart(145, go));
        }
    }

    @Test
    void onlyAnEarlyStreamMayCarryOnAfterRejection() {
        GhostStreamValidator v = validator(PROFILE);
        v.onAttemptStart(1);
        v.onBatch(batch(1, 0, frames(100, 2, 3)));
        GhostStreamValidator.Verdict last = null;
        for (int i = 0; i < GhostStreamValidator.KICK_THRESHOLD; i++) {
            now += 50;
            last = v.onBatch(batch(1, 3 + i * 3, frames(1_000, 2, 3)));
        }
        assertEquals(GhostStreamValidator.Verdict.KICK, last, "a teleporting stream");
        assertEquals("speed", violations.getFirst());
    }

    @Test
    void streamContinuingPastARejectedBatchIsOneViolation() throws Exception {
        GhostStreamValidator v = heardLate(0, 12);
        for (int index = 12; index < 120; index += 3) {
            assertEquals(GhostStreamValidator.Verdict.DROP,
                    v.onBatch(batch(1, index, frames(100 + index * 2, 2, 3))));
        }
        assertFalse(v.hasFinishEvidence(1, 119, hash(frames(100, 2, 120))));
        assertEquals(List.of("rate-cap"), violations);

        v.onBatch(batch(1, 200, frames(500, 2, 3)));
        assertEquals(List.of("rate-cap", "frame-gap"), violations, "a jump is a new fault");
        v.onAttemptStart(2);
        v.onBatch(batch(2, 120, frames(340, 2, 3)));
        assertEquals(3, violations.size(), "a new attempt forgets the old stream");
    }
}

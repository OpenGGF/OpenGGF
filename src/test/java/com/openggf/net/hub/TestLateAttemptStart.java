package com.openggf.net.hub;

import com.openggf.net.client.ClientHandshake;
import com.openggf.net.ghost.GhostFrame;
import com.openggf.net.ghost.GhostFrameCodec;
import com.openggf.net.identity.PlayerIdentity;
import com.openggf.net.protocol.ControlMessage;
import com.openggf.net.protocol.GhostPackets;
import openggf.racing.protocol.ControlCodec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A network stall at GO delivers AttemptStart and the frames queued behind it together.
 * Batches are three frames, 50 ms apart, as {@code GhostStreamPublisher} sends them.
 */
class TestLateAttemptStart {
    private static final String FP = "0.6:cafe1234";
    private static final int BATCH = GhostPackets.MAX_UPSTREAM_FRAMES_PER_PACKET;

    @TempDir Path dir;
    private long now = 1_000_000;

    @ParameterizedTest
    @ValueSource(ints = {0, 200, 400, 1_000, 1_900})
    void raceStartedOnTimeButHeardLateFinishesWithItsOwnTime(int delay) throws Exception {
        Race race = new Race("ACT", "COMPETITION");
        race.stream(delay, 1_200, 60);
        assertNull(race.connection.closedReason);
        race.finish(1_199);
        assertEquals(1, race.room.round().results().size());
        assertEquals(1_199, race.room.round().results().getFirst().timeFrames());
    }

    @Test
    void timeAttackRetryHeardLateStillCounts() throws Exception {
        Race race = new Race("ACT", "TIME_ATTACK");
        now += 30_000;
        race.stream(1_500, 600, 60);
        race.finish(599);
        assertNull(race.connection.closedReason);
        assertEquals(1, race.room.round().results().size());
    }

    @Test
    void arenaReleaseBeforeGoMayBeHeardLateToo() throws Exception {
        Race race = new Race("ARENA", "COMPETITION");
        now -= 3_000;
        race.stream(1_500, 600, 60);
        assertNull(race.connection.closedReason);
        assertEquals(599, race.room.hub().latestValidatedFrame(race.slot));
    }

    @ParameterizedTest
    @CsvSource({"COMPETITION,0,1200,120", "COMPETITION,1900,1200,120",
            "TIME_ATTACK,0,1200,120", "TIME_ATTACK,2000,1200,120", "TIME_ATTACK,0,3600,70"})
    void sustainedSpeedUpIsRejectedAndCannotFinish(String mode, int delay, int frames, int fps)
            throws Exception {
        Race race = new Race("ACT", mode);
        if ("TIME_ATTACK".equals(mode)) now += 30_000;
        race.stream(delay, frames, fps);
        assertTrue(race.room.hub().latestValidatedFrame(race.slot) < frames - 1);
        race.finish(frames - 1);
        assertTrue(race.room.round().results().isEmpty());
    }

    @Test
    void sustainedSpeedUpStillDisconnects() throws Exception {
        Race race = new Race("ACT", "TIME_ATTACK");
        race.stream(0, 1_200, 120);
        assertEquals("ghost stream violations", race.connection.closedReason);
    }

    @Test
    void framesCannotRunAheadOfTheRoundsOwnStart() throws Exception {
        // At GO nothing can have been played yet, so the delay allowance must not open.
        Race race = new Race("ACT", "COMPETITION");
        race.start();
        for (int frame = 0; frame < 60; frame += BATCH) race.batch(frame);
        assertEquals(GhostStreamValidator.MAX_FRAME_LEAD - 1,
                race.room.hub().latestValidatedFrame(race.slot));
    }

    @Test
    void oneRejectedBatchDoesNotDisconnectAPlayerWhoKeepsStreaming() throws Exception {
        Race race = new Race("ACT", "TIME_ATTACK");
        now += 30_000;
        race.stream(5_000, 1_800, 60);
        assertNull(race.connection.closedReason, "every later batch follows the same fault");
        race.finish(1_799);
        assertTrue(race.room.round().results().isEmpty(), "a stream with a hole never counts");
        assertNull(race.connection.closedReason);

        race.attempt++;
        race.stream(0, 600, 60);
        race.finish(599);
        assertEquals(1, race.room.round().results().size(), "the next attempt is unaffected");
    }

    /** One admitted player in a running round. */
    private final class Race {
        final RoomHost room;
        final FakeHubConnection connection = new FakeHubConnection();
        final String token;
        final int slot;
        int attempt = 1;
        private MessageDigest digest;

        Race(String kind, String mode) throws Exception {
            String game = "ARENA".equals(kind) ? "s3k" : "s2";
            room = new RoomHost(new RoomHostConfig("test", game, 0, 0, "OPEN", null, 8, FP),
                    PlayerIdentity.loadOrCreate(dir.resolve("host")), () -> now,
                    (trackGame, zone, act) -> java.util.Optional.of(
                            new TrackValidationProfile(0x3000, 0x0800, 16, 60)));
            room.configureTrackIdentity(kind, mode);
            ClientHandshake handshake = new ClientHandshake(
                    PlayerIdentity.loadOrCreate(dir.resolve("a")), "A", FP);
            room.onConnected(connection);
            room.onText(connection, ControlCodec.encode(null, handshake.hello()));
            room.onText(connection, ControlCodec.encode(null,
                    handshake.onWelcome((ControlMessage.Welcome) last(ControlMessage.Welcome.class))));
            var joined = (ControlMessage.JoinAccepted) last(ControlMessage.JoinAccepted.class);
            token = joined.sessionToken();
            slot = joined.playerSlot();
            assertTrue(room.requestStartRound(new ControlMessage.RoundConfig(
                    game, 0, 0, 600, "OPEN", null, kind, mode,
                    "ARENA".equals(kind) ? "ITEMS" : "NORMAL", 30)));
            now = ((ControlMessage.RoundStart) last(ControlMessage.RoundStart.class))
                    .countdownEndsAtHubMillis();
        }

        /** Plays from now at {@code fps}; the host hears nothing for the first {@code delay} ms. */
        void stream(int delay, int frames, int fps) throws Exception {
            long began = now;
            now = began + delay;
            start();
            for (int frame = 0; frame < frames; frame += BATCH) {
                now = Math.max(now, began + (frame + BATCH) * 1000L / fps);
                batch(frame);
            }
        }

        void start() throws Exception {
            digest = MessageDigest.getInstance("SHA-256");
            send(new ControlMessage.AttemptStart(attempt));
        }

        void batch(int first) {
            byte[] data = new byte[BATCH * GhostFrameCodec.BYTES];
            for (int i = 0; i < BATCH; i++) {
                GhostFrameCodec.encode(new GhostFrame(100 + first + i, 200, 1,
                        false, false, false, 0, false), data, i * GhostFrameCodec.BYTES);
            }
            digest.update(data);
            room.onBinary(connection, GhostPackets.encodeFrames(attempt, first, data));
        }

        void finish(int finishFrame) {
            send(new ControlMessage.AttemptFinish(attempt, finishFrame, 0, finishFrame,
                    List.of(), List.of(), "ab".repeat(32),
                    HexFormat.of().formatHex(digest.digest()), null));
        }

        private void send(ControlMessage message) {
            room.onText(connection, ControlCodec.encode(token, message));
        }

        private ControlMessage last(Class<? extends ControlMessage> type) {
            return connection.text.stream().map(text -> ControlCodec.decode(text).message())
                    .filter(type::isInstance).reduce((first, second) -> second).orElseThrow();
        }
    }
}

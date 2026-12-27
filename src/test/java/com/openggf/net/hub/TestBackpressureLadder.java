package com.openggf.net.hub;

import com.openggf.net.ghost.GhostFrame;
import com.openggf.net.ghost.GhostFrameCodec;
import com.openggf.net.protocol.GhostPackets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestBackpressureLadder {
    static final class SlowConnection extends FakeHubConnection {
        int queued;

        @Override
        public int queuedBytes() {
            return queued;
        }
    }

    private long now = 50_000;
    private GhostHub hub;
    private final SlowConnection slow = new SlowConnection();
    private final FakeHubConnection healthy = new FakeHubConnection();
    private final FakeHubConnection sender = new FakeHubConnection();

    @BeforeEach
    void setUp() {
        hub = new GhostHub(() -> now, TrackValidationProfileSource.none(),
                (slot, fingerprint, kind, detail) -> { }, true);
        hub.setTrack("s3k", 0, 0);
        hub.addPlayer(0, "sender", sender);
        hub.addPlayer(1, "slow", slow);
        hub.addPlayer(2, "healthy", healthy);
        hub.onAttemptStart(0, 1);
        hub.onAttemptStart(1, 1);
        hub.onAttemptStart(2, 1);
    }

    private void streamNearEveryone(int startIndex) {
        byte[] data = new byte[3 * GhostFrameCodec.BYTES];
        for (int i = 0; i < 3; i++) {
            GhostFrameCodec.encode(new GhostFrame(1000 + startIndex + i, 256,
                    1, false, false, false, 2, false), data,
                    i * GhostFrameCodec.BYTES);
        }
        hub.onBinary(0, GhostPackets.encodeFrames(1, startIndex, data));
        if (startIndex == 0) {
            byte[] near = new byte[GhostFrameCodec.BYTES];
            GhostFrameCodec.encode(new GhostFrame(1010, 256, 1, false, false,
                    false, 2, false), near, 0);
            hub.onBinary(1, GhostPackets.encodeFrames(1, 0, near.clone()));
            hub.onBinary(2, GhostPackets.encodeFrames(1, 0, near.clone()));
        }
    }

    @Test
    void rosterOnlyStageSuppressesAggregates() {
        streamNearEveryone(0);
        slow.queued = GhostHub.BP_ROSTER_ONLY_BYTES + 1;
        hub.tick();
        assertTrue(slow.binary.stream().noneMatch(packet ->
                (packet[0] & 0xFF) == GhostPackets.TYPE_GHOST_AGGREGATE));
        assertTrue(healthy.binary.stream().anyMatch(packet ->
                (packet[0] & 0xFF) == GhostPackets.TYPE_GHOST_AGGREGATE));
    }

    @Test
    void finishBurstsCannotReuseTheDegradedRosterTick() {
        slow.queued = GhostHub.BP_DEGRADE_BYTES + 1;
        hub.onAttemptFinished(0, 1);
        assertTrue(slow.binary.isEmpty(), "tick zero is not a periodic snapshot");
        assertEquals(1, healthy.binary.size());

        for (int tick = 1; tick < 2 * GhostHub.ROSTER_INTERVAL_TICKS; tick++) hub.tick();
        assertTrue(slow.binary.isEmpty());
        hub.tick();
        assertEquals(1, slow.binary.size());
        assertEquals(GhostPackets.ROSTER_STATUS_FINISHED,
                GhostPackets.decodeRoster(slow.binary.getFirst()).getFirst().status());

        hub.onAttemptFinished(1, 1);
        hub.onAttemptFinished(2, 1);
        assertEquals(1, slow.binary.size(), "only the scheduled snapshot goes to the slow peer");
        assertEquals(5, healthy.binary.size(), "three finishes and two periodic snapshots");

        hub.removePlayer(0);
        hub.onAttemptStart(2, 2);
        hub.onAttemptReset(2, 2);
        for (int tick = 0; tick < 2 * GhostHub.ROSTER_INTERVAL_TICKS; tick++) hub.tick();
        assertEquals(2, slow.binary.size());
        assertEquals(List.of(
                new GhostPackets.RosterEntry(1, 0, 0, GhostPackets.ROSTER_STATUS_FINISHED),
                new GhostPackets.RosterEntry(2, 0, 0, GhostPackets.ROSTER_STATUS_IDLE)),
                GhostPackets.decodeRoster(slow.binary.getLast()));
    }

    @Test
    void smallRoomRefreshesOnlyThePeerThatMissedAFinish() {
        GhostHub direct = new GhostHub(() -> now, TrackValidationProfileSource.none(),
                (slot, fingerprint, kind, detail) -> { });
        direct.addPlayer(0, "runner", sender);
        direct.addPlayer(1, "slow", slow);
        direct.addPlayer(2, "healthy", healthy);
        slow.queued = GhostHub.BP_ROSTER_ONLY_BYTES + 1;
        direct.tick();
        direct.onAttemptFinished(0, 1);
        direct.onAttemptFinished(2, 1);
        assertTrue(slow.binary.isEmpty());
        assertEquals(2, healthy.binary.size());

        direct.removePlayer(2);
        slow.queued = GhostHub.BP_DEGRADE_BYTES;
        direct.tick();
        assertEquals(1, slow.binary.size());
        assertEquals(List.of(
                new GhostPackets.RosterEntry(0, 0, 0, GhostPackets.ROSTER_STATUS_FINISHED),
                new GhostPackets.RosterEntry(1, 0, 0, GhostPackets.ROSTER_STATUS_IDLE)),
                GhostPackets.decodeRoster(slow.binary.getFirst()));
        for (int tick = 0; tick < 2 * GhostHub.ROSTER_INTERVAL_TICKS; tick++) direct.tick();
        assertEquals(1, slow.binary.size());
        assertEquals(2, sender.binary.size(), "no extra snapshots for a healthy direct peer");
    }

    @Test
    void disconnectStageClosesImmediatelyOnHugeQueue() {
        slow.queued = GhostHub.BP_DISCONNECT_BYTES + 1;
        hub.tick();
        assertNotNull(slow.closedReason);
    }

    @Test
    void sustainedDegradeDisconnects() {
        slow.queued = GhostHub.BP_DEGRADE_BYTES + 1;
        for (int i = 0; i <= GhostHub.BP_SUSTAINED_MILLIS / 50; i++) {
            hub.tick();
            now += 50;
        }
        assertNotNull(slow.closedReason);
    }

    @Test
    void recoveryClearsTheSustainedClock() {
        slow.queued = GhostHub.BP_DEGRADE_BYTES + 1;
        for (int i = 0; i < 100; i++) {
            hub.tick();
            now += 50;
        }
        slow.queued = 0;
        for (int i = 0; i < 700; i++) {
            hub.tick();
            now += 50;
        }
        assertNull(slow.closedReason);
    }
}

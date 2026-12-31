package com.openggf.net.hub;

import com.openggf.net.client.RemoteGhostRegistry;
import com.openggf.net.ghost.GhostFrame;
import com.openggf.net.ghost.GhostFrameCodec;
import com.openggf.net.protocol.ControlMessage;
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

    private GhostHub directRoomWithMissedFinish() {
        GhostHub direct = new GhostHub(() -> now, TrackValidationProfileSource.none(),
                (slot, fingerprint, kind, detail) -> { throw new AssertionError(detail); });
        direct.addPlayer(0, "finisher", sender);
        direct.addPlayer(1, "slow", slow);
        direct.addPlayer(2, "healthy", healthy);
        direct.addPlayer(3, "runner", new FakeHubConnection());
        direct.onAttemptStart(0, 1);
        for (int i = 0; i < 2 * GhostHub.ROSTER_INTERVAL_TICKS; i++) direct.tick();
        slow.queued = GhostHub.BP_DEGRADE_BYTES + 1;
        direct.onAttemptReset(0, 1);
        direct.onAttemptFinished(0, 1);
        direct.onAttemptStart(3, 1);
        return direct;
    }

    private void stream(GhostHub direct, int slot, int startIndex) {
        byte[] data = new byte[3 * GhostFrameCodec.BYTES];
        for (int i = 0; i < 3; i++) {
            GhostFrameCodec.encode(new GhostFrame(10_000 + startIndex + i, 256,
                    1, false, false, false, 2, false), data, i * GhostFrameCodec.BYTES);
        }
        direct.onBinary(slot, GhostPackets.encodeFrames(1, startIndex, data));
        now += 50;
    }

    private static int runnerStatusAfterPlayback(FakeHubConnection peer, int localSlot) {
        RemoteGhostRegistry registry = new RemoteGhostRegistry();
        for (int slot = 0; slot < 4; slot++) {
            registry.onPlayerUpsert(new ControlMessage.PlayerInfo(slot, "fp" + slot, "P" + slot, "sonic", false));
        }
        for (byte[] packet : peer.binary) {
            if (packet[0] == GhostPackets.TYPE_ROSTER) registry.onRoster(GhostPackets.decodeRoster(packet));
            else registry.onAggregate(GhostPackets.decodeAggregate(packet));
        }
        for (int frame = 0; frame < 240; frame++) registry.advanceAll(localSlot);
        return registry.farPlayers(localSlot).stream().filter(player -> player.slot() == 3)
                .findFirst().orElseThrow().status();
    }

    @Test
    void directRecoveryDoesNotLeaveAResetRunnerOnTheRoster() {
        GhostHub direct = directRoomWithMissedFinish();
        stream(direct, 3, 0);
        slow.queued = 0;
        direct.tick();
        assertEquals(GhostPackets.ROSTER_STATUS_RUNNING, runnerStatusAfterPlayback(slow, 1));
        for (int i = 1; i <= 4; i++) {
            stream(direct, 3, 3 * i);
            direct.tick();
        }
        direct.onAttemptReset(3, 1);
        for (int tick = 0; tick < 80; tick++) direct.tick();

        assertEquals(GhostPackets.ROSTER_STATUS_IDLE, runnerStatusAfterPlayback(healthy, 2));
        assertEquals(GhostPackets.ROSTER_STATUS_IDLE, runnerStatusAfterPlayback(slow, 1));
        assertEquals(6, healthy.binary.size(), "one finish and five aggregates");
        assertEquals(7, slow.binary.size(), "one additional correction");
    }

    @Test
    void resetBeforeDirectRecoveryNeedsOnlyThePendingRoster() {
        GhostHub direct = directRoomWithMissedFinish();
        stream(direct, 3, 0);
        direct.onAttemptReset(3, 1);
        direct.tick();
        slow.queued = 0;
        direct.tick();
        direct.tick();

        assertEquals(GhostPackets.ROSTER_STATUS_IDLE, runnerStatusAfterPlayback(slow, 1));
        assertEquals(2, slow.binary.size(), "one aggregate and one recovery roster");
        assertEquals(2, healthy.binary.size(), "the finish already showed an idle runner");
    }

    @Test
    void directCorrectionsCoalesceAndWaitForTheDegradedTick() {
        GhostHub direct = directRoomWithMissedFinish();
        direct.onAttemptStart(2, 1);
        stream(direct, 2, 0);
        stream(direct, 3, 0);
        slow.queued = 0;
        direct.tick();
        assertEquals(2, slow.binary.size());

        slow.queued = GhostHub.BP_ROSTER_ONLY_BYTES + 1;
        direct.onAttemptReset(2, 1);
        direct.onAttemptReset(3, 1);
        while (direct.tickCount() < 4 * GhostHub.ROSTER_INTERVAL_TICKS - 1) direct.tick();
        assertEquals(2, slow.binary.size());
        direct.tick();
        slow.queued = 0;
        direct.tick();
        assertEquals(3, slow.binary.size(), "both resets use one scheduled correction");
        List<GhostPackets.RosterEntry> roster = GhostPackets.decodeRoster(slow.binary.getLast());
        assertEquals(GhostPackets.ROSTER_STATUS_IDLE, roster.get(2).status());
        assertEquals(GhostPackets.ROSTER_STATUS_IDLE, roster.get(3).status());
        assertEquals(2, sender.binary.size(), "no corrections for a peer shown both slots idle");
    }

    @Test
    void directFinishSupersedesTheResetWithoutAnExtraTickRoster() {
        GhostHub direct = directRoomWithMissedFinish();
        stream(direct, 3, 0);
        slow.queued = 0;
        direct.tick();
        direct.onAttemptReset(3, 1);
        direct.onAttemptFinished(3, 1);
        assertEquals(GhostPackets.ROSTER_STATUS_FINISHED, runnerStatusAfterPlayback(slow, 1));
        direct.tick();
        assertEquals(3, slow.binary.size(), "one aggregate, recovery and the new finish");
        assertEquals(3, healthy.binary.size());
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

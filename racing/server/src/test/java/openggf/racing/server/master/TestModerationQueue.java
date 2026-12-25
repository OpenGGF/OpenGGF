package openggf.racing.server.master;

import com.openggf.net.client.ClientHandshake;
import com.openggf.net.hub.HubConnection;
import com.openggf.net.hub.TrackValidationProfileSource;
import com.openggf.net.identity.PlayerIdentity;
import com.openggf.net.protocol.ControlMessage;
import com.openggf.net.protocol.VerdictCodec;
import openggf.racing.protocol.ControlCodec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Failed verification checks go to moderators: the real identity store, trust ladder and
 * moderation queue, with no mocks. Covers the owner's decisions of 18 December 2026.
 */
class TestModerationQueue {
    private static final String PLAYER = "a".repeat(64);
    private static final String OTHER = "b".repeat(64);
    private static final String WORKER = "c".repeat(64);
    private static final long DAY = 24L * 3_600_000L;

    /** One master's moderation state over a database file that outlives it. */
    private static final class Master implements AutoCloseable {
        final long[] now;
        final SqliteIdentityStore store;
        final TrustLadder ladder;
        final VerdictConsequences consequences;
        final ModerationQueue moderation;

        Master(Path db, long[] now) {
            this.now = now;
            store = new SqliteIdentityStore(db);
            ladder = new TrustLadder(store, new NewIdentityCache(100, 60_000, () -> now[0]),
                    TrustLadder.Thresholds.defaults(), () -> now[0]);
            consequences = new VerdictConsequences(store, ladder, () -> now[0], 0);
            moderation = consequences.moderation();
        }

        /** Old enough with ten clean rounds: ESTABLISHED. */
        void establish(String fingerprint) {
            store.establishForTest(fingerprint, now[0] - 3 * DAY, now[0], 10);
            assertEquals(TrustLadder.Tier.ESTABLISHED, ladder.tierOf(fingerprint));
        }

        /** A worker's accepted failed verdict on a spot-checked official-room finish. */
        boolean fail(String fingerprint, int attempt) {
            VerificationJobQueue.Job job = job(fingerprint, attempt, now[0]);
            return consequences.apply(new IdentityStore.VerdictRecord(fingerprint,
                    job.attemptRef(), job.inputRecordingHashHex(),
                    VerdictCodec.RESULT_FAIL_DIVERGENT, "sig", now[0]), WORKER, job);
        }

        int cleanRounds(String fingerprint) {
            return store.find(fingerprint).map(IdentityStore.IdentityRecord::cleanRounds).orElse(0);
        }

        @Override
        public void close() {
            store.close();
        }
    }

    static VerificationJobQueue.Job job(String fingerprint, int attempt, long now) {
        return new VerificationJobQueue.Job("vj-" + attempt, "official-s3k-classics", 0,
                fingerprint, "official-s3k-classics#0#p#" + attempt, "0.6:cafe", "s3k:0:0",
                "sonic", 100, 1, 101, Integer.toHexString(attempt).repeat(64).substring(0, 64),
                "ee".repeat(32), true, now);
    }

    @Test
    void aFailedCheckOpensAnItemButNeitherBansNorWipesCleanRounds(@TempDir Path dir) {
        long[] now = {100 * DAY};
        try (Master master = new Master(dir.resolve("ids.db"), now)) {
            master.establish(PLAYER);

            assertFalse(master.fail(PLAYER, 1), "the time is still rejected");

            IdentityStore.ModerationItemRecord item = master.store.moderationItems().getFirst();
            assertTrue(item.open());
            assertEquals(PLAYER, item.fingerprint());
            assertEquals("official-s3k-classics", item.roomId());
            assertEquals("s3k:0:0", item.trackKey());
            assertEquals("vj-1", item.jobId());
            assertEquals(job(PLAYER, 1, now[0]).inputRecordingHashHex(), item.recordingHash());
            assertEquals(VerdictCodec.RESULT_FAIL_DIVERGENT, item.result());
            assertEquals(WORKER, item.workerId());
            assertEquals(now[0], item.openedAtMillis());

            assertEquals(TrustLadder.Tier.ESTABLISHED, master.ladder.tierOf(PLAYER));
            assertEquals(10, master.cleanRounds(PLAYER));
            assertFalse(master.ladder.isBanned(PLAYER));
            assertFalse(master.ladder.isSoftBanned(PLAYER));
            assertEquals(List.of(), master.store.activeSanctions(PLAYER, now[0]));
            assertEquals(1, master.store.verdictsFor(PLAYER).size());
        }
    }

    @Test
    void aSecondFailedCheckInsideTheWindowSoftBansUntilDecided(@TempDir Path dir) {
        long[] now = {100 * DAY};
        try (Master master = new Master(dir.resolve("ids.db"), now)) {
            master.establish(PLAYER);
            master.fail(PLAYER, 1);
            now[0] += 31 * DAY;
            master.fail(PLAYER, 2);
            assertFalse(master.ladder.isSoftBanned(PLAYER),
                    "two failures more than 30 days apart do not soft-ban");
            assertEquals(10, master.cleanRounds(PLAYER));

            now[0] += DAY;
            master.fail(PLAYER, 3);
            assertTrue(master.ladder.isSoftBanned(PLAYER));
            assertFalse(master.ladder.isBanned(PLAYER), "a soft ban is not the BAN tier");
            assertEquals(0, master.cleanRounds(PLAYER), "clean rounds are held during review");
            assertFalse(master.ladder.canCreateRoom(PLAYER));
            IdentityStore.SoftBanRecord ban = master.store.softBans().getFirst();
            assertTrue(ban.active());
            assertEquals(3, ban.triggerItemId());

            now[0] += TrustLadder.ACCRUAL_MIN_INTERVAL_MILLIS + 1;
            master.ladder.onCleanRound(PLAYER);
            assertEquals(0, master.cleanRounds(PLAYER), "a soft-banned identity earns nothing");

            now[0] += 365 * DAY;
            assertTrue(master.ladder.isSoftBanned(PLAYER), "only a decision ends a soft ban");
        }
    }

    @Test
    void clearingTheLastOpenItemLiftsTheSoftBanAndRestoresCleanRounds(@TempDir Path dir) {
        long[] now = {100 * DAY};
        try (Master master = new Master(dir.resolve("ids.db"), now)) {
            master.establish(PLAYER);
            master.fail(PLAYER, 1);
            master.fail(PLAYER, 2);
            assertTrue(master.ladder.isSoftBanned(PLAYER));
            assertEquals(TrustLadder.Tier.NEW, master.ladder.tierOf(PLAYER));

            ModerationQueue.Decision first = master.moderation.decide(1,
                    ModerationQueue.Outcome.CLEAR, "alice", "worker ran a stale build");
            assertEquals(1, first.openItemsLeft());
            assertFalse(first.softBanLifted());
            assertTrue(master.ladder.isSoftBanned(PLAYER), "one item is still open");

            ModerationQueue.Decision second = master.moderation.decide(2,
                    ModerationQueue.Outcome.CLEAR, "alice", "same stale build");
            assertTrue(second.softBanLifted());
            assertEquals(10, second.cleanRoundsRestored());
            assertFalse(master.ladder.isSoftBanned(PLAYER));
            assertEquals(10, master.cleanRounds(PLAYER));
            assertEquals(TrustLadder.Tier.ESTABLISHED, master.ladder.tierOf(PLAYER));

            IdentityStore.ModerationItemRecord decided = master.store.moderationItem(2).orElseThrow();
            assertEquals("CLEAR", decided.outcome());
            assertEquals("alice", decided.decidedBy());
            assertEquals("same stale build", decided.decisionReason());
            IdentityStore.SoftBanRecord lifted = master.store.softBans().getFirst();
            assertFalse(lifted.active());
            assertEquals("alice", lifted.liftedBy());
            assertThrows(ModerationQueue.Refused.class, () -> master.moderation.decide(2,
                    ModerationQueue.Outcome.CONFIRM, "bob", "again"), "a decision is final");
            assertThrows(ModerationQueue.Refused.class, () -> master.moderation.decide(99,
                    ModerationQueue.Outcome.CLEAR, "bob", "no such item"));
        }
    }

    @Test
    void confirmingBansAndLiftBanRestoresTheTier(@TempDir Path dir) {
        long[] now = {100 * DAY};
        try (Master master = new Master(dir.resolve("ids.db"), now)) {
            master.establish(PLAYER);
            master.fail(PLAYER, 1);
            master.moderation.decide(1, ModerationQueue.Outcome.CONFIRM, "alice",
                    "recording shows a speed hack");
            assertEquals(TrustLadder.Tier.SANCTIONED, master.ladder.tierOf(PLAYER));
            assertTrue(master.ladder.isBanned(PLAYER));
            assertEquals(0, master.cleanRounds(PLAYER));

            TrustLadder.BanLift lift = master.moderation.liftBan(PLAYER, "bob", "appeal upheld");
            assertEquals(1, lift.bansLifted());
            assertEquals(10, lift.cleanRoundsRestored());
            assertEquals(TrustLadder.Tier.ESTABLISHED, lift.tier());
            assertFalse(master.ladder.isBanned(PLAYER));
            assertEquals(10, master.cleanRounds(PLAYER));
            assertThrows(ModerationQueue.Refused.class,
                    () -> master.moderation.liftBan(PLAYER, "bob", "twice"));

            // A ban from before moderation existed discarded clean rounds outright. Lifting it
            // still ends the SANCTIONED tier; nothing recorded the old rounds to return.
            master.establish(OTHER);
            master.store.addSanction(new IdentityStore.SanctionRecord(OTHER, "BAN",
                    "cheat verdict: FAIL_DIVERGENT", "verifier:" + WORKER, now[0],
                    Long.MAX_VALUE));
            master.store.resetCleanRounds(OTHER);
            assertEquals(TrustLadder.Tier.SANCTIONED, master.ladder.tierOf(OTHER));
            TrustLadder.BanLift old = master.moderation.liftBan(OTHER, "bob", "old ban reviewed");
            assertEquals(new TrustLadder.BanLift(1, 0, TrustLadder.Tier.NEW), old);
            assertFalse(master.ladder.isBanned(OTHER));
        }
    }

    @Test
    void heldRoundsReturnOnlyOnceNeitherABanNorASoftBanRemains(@TempDir Path dir) {
        long[] now = {100 * DAY};
        try (Master master = new Master(dir.resolve("ids.db"), now)) {
            master.establish(PLAYER);
            master.fail(PLAYER, 1);
            master.fail(PLAYER, 2);
            master.moderation.decide(1, ModerationQueue.Outcome.CONFIRM, "alice", "speed hack");
            assertTrue(master.ladder.isBanned(PLAYER));
            assertTrue(master.ladder.isSoftBanned(PLAYER), "item 2 is still open");

            TrustLadder.BanLift lift = master.moderation.liftBan(PLAYER, "bob", "appeal upheld");
            assertEquals(0, lift.cleanRoundsRestored(), "the soft ban still holds them");
            assertTrue(master.ladder.isSoftBanned(PLAYER));

            ModerationQueue.Decision last = master.moderation.decide(2,
                    ModerationQueue.Outcome.CLEAR, "bob", "same appeal");
            assertEquals(10, last.cleanRoundsRestored());
            assertEquals(TrustLadder.Tier.ESTABLISHED, master.ladder.tierOf(PLAYER));
        }
    }

    @Test
    void moderationStateSurvivesARestart(@TempDir Path dir) {
        long[] now = {100 * DAY};
        Path db = dir.resolve("ids.db");
        try (Master master = new Master(db, now)) {
            master.establish(PLAYER);
            master.establish(OTHER);
            master.fail(PLAYER, 1);
            master.fail(PLAYER, 2);
            master.fail(OTHER, 3);
            master.moderation.decide(3, ModerationQueue.Outcome.CONFIRM, "alice", "speed hack");
        }
        try (Master master = new Master(db, now)) {
            assertTrue(master.ladder.isSoftBanned(PLAYER), "a restart keeps the soft ban");
            assertTrue(master.ladder.isBanned(OTHER));
            assertEquals(2, master.store.moderationItems().stream()
                    .filter(IdentityStore.ModerationItemRecord::open).count());
            master.moderation.decide(1, ModerationQueue.Outcome.CLEAR, "bob", "false positive");
            master.moderation.decide(2, ModerationQueue.Outcome.CLEAR, "bob", "false positive");
            master.moderation.liftBan(OTHER, "bob", "appeal upheld");
        }
        try (Master master = new Master(db, now)) {
            assertFalse(master.ladder.isSoftBanned(PLAYER));
            assertFalse(master.ladder.isBanned(OTHER));
            assertEquals(10, master.cleanRounds(PLAYER));
            assertEquals(10, master.cleanRounds(OTHER));
            assertEquals(TrustLadder.Tier.ESTABLISHED, master.ladder.tierOf(OTHER));
            assertEquals(3, master.store.moderationItems().size(), "decided items stay as history");
            assertFalse(master.store.softBans().getFirst().active());
        }
    }

    @Test
    void aSoftBannedMemberCannotReadyInARelayRoom(@TempDir Path dir) throws Exception {
        long[] now = {100 * DAY};
        try (Master master = new Master(dir.resolve("ids.db"), now)) {
            MasterConfig config = MasterConfig.defaults();
            RelayRoomManager manager = new RelayRoomManager(
                    PlayerIdentity.loadOrCreate(dir.resolve("master")), master.ladder,
                    TrackValidationProfileSource.none(), List.of(Runnable::run),
                    Runnable::run, () -> now[0], (roomId, count) -> { },
                    (roomId, owner, zone, act) -> { }, config,
                    new VerificationJobQueue(() -> now[0], 1000), master.consequences);
            try {
                PlayerIdentity suspect = PlayerIdentity.loadOrCreate(dir.resolve("suspect"));
                PlayerIdentity friend = PlayerIdentity.loadOrCreate(dir.resolve("friend"));
                SessionRegistry.RoomEntry entry = new SessionRegistry(() -> now[0], config)
                        .create(new ControlMessage.RoomDescriptor(
                                        "Casual", "s3k", 0, 0, "OPEN", null, 8, false),
                                "RELAY", friend.fingerprint(), "host", 0, "0.6:cafe");
                manager.createRelayRoom(entry);
                var access = manager.find(entry.roomId()).orElseThrow();
                Connection suspectConnection = admit(manager, access, entry.roomId(), suspect, "S");
                Connection friendConnection = admit(manager, access, entry.roomId(), friend, "F");
                master.fail(suspect.fingerprint(), 1);
                master.fail(suspect.fingerprint(), 2);
                assertTrue(master.ladder.isSoftBanned(suspect.fingerprint()));

                String token = last(suspectConnection, ControlMessage.JoinAccepted.class).sessionToken();
                access.room().onText(suspectConnection, ControlCodec.encode(token,
                        new ControlMessage.SetReady(true)));
                assertEquals(TrustLadder.SOFT_BAN_REFUSAL,
                        last(suspectConnection, ControlMessage.Kick.class).reason());
                assertTrue(suspectConnection.closed);
                assertEquals(1, access.room().playerCount());
                assertFalse(friendConnection.text.stream()
                        .map(text -> ControlCodec.decode(text).message())
                        .anyMatch(message -> message instanceof ControlMessage.PlayerReady ready
                                && ready.ready()), "the refused ready was never applied");

                String friendToken = last(friendConnection, ControlMessage.JoinAccepted.class)
                        .sessionToken();
                access.room().onText(friendConnection, ControlCodec.encode(friendToken,
                        new ControlMessage.SetReady(true)));
                assertTrue(last(friendConnection, ControlMessage.PlayerReady.class).ready(),
                        "anyone else still readies");
                assertNull(friendConnection.closeReason);
            } finally {
                manager.close();
            }
        }
    }

    private static final class Connection implements HubConnection,
            com.openggf.net.hub.HandshakeTransport {
        final List<String> text = new ArrayList<>();
        boolean closed;
        String closeReason;

        @Override public String authenticationBinding() {
            return com.openggf.net.protocol.AuthenticationTranscript.LOCAL_PLAINTEXT;
        }
        @Override public com.openggf.net.protocol.AuthenticationTranscript.Role authenticationRole() {
            return com.openggf.net.protocol.AuthenticationTranscript.Role.ROOM_RELAY;
        }
        @Override public void sendText(String value) { text.add(value); }
        @Override public void sendBinary(byte[] data) { }
        @Override public void close(String reason) {
            closed = true;
            closeReason = reason;
        }
        @Override public String remoteHost() { return "127.0.0.1"; }
    }

    private static Connection admit(RelayRoomManager manager, RelayRoomManager.RoomAccess access,
                                    String roomId, PlayerIdentity identity, String name)
            throws Exception {
        Connection connection = new Connection();
        manager.attach(connection, roomId, identity.fingerprint(), name,
                access.room().instanceId(), "test-route", 1);
        ClientHandshake handshake = new ClientHandshake(identity, name, "", "0.6:cafe", null,
                com.openggf.net.protocol.AuthenticationTranscript.Role.ROOM_RELAY,
                () -> com.openggf.net.protocol.AuthenticationTranscript.LOCAL_PLAINTEXT,
                "test-route", 1);
        access.room().onText(connection, ControlCodec.encode(null, handshake.hello()));
        access.room().onText(connection, ControlCodec.encode(null,
                handshake.onWelcome(last(connection, ControlMessage.Welcome.class))));
        return connection;
    }

    private static <T extends ControlMessage> T last(Connection connection, Class<T> type) {
        for (int index = connection.text.size() - 1; index >= 0; index--) {
            ControlMessage message = ControlCodec.decode(connection.text.get(index)).message();
            if (type.isInstance(message)) return type.cast(message);
        }
        throw new AssertionError("missing " + type.getSimpleName());
    }
}

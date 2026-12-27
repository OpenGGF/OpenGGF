package openggf.racing.server.master;

import com.openggf.net.ghost.GhostFrame;
import com.openggf.net.client.ClientHandshake;
import com.openggf.net.client.GhostStreamPublisher;
import com.openggf.net.hub.HubConnection;
import com.openggf.net.hub.HostRoundEngine;
import com.openggf.net.hub.TrackValidationProfileSource;
import com.openggf.net.identity.PlayerIdentity;
import openggf.racing.protocol.ControlCodec;
import com.openggf.net.protocol.ControlMessage;
import com.openggf.net.protocol.VerdictCodec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestSpotCheck {
    private final List<RelayRoomManager> ownedManagers = new ArrayList<>();

    private RelayRoomManager own(RelayRoomManager manager) {
        ownedManagers.add(manager);
        return manager;
    }

    @org.junit.jupiter.api.AfterEach
    void closeManagers() { ownedManagers.forEach(RelayRoomManager::close); }

    private static final class Connection implements HubConnection, com.openggf.net.hub.HandshakeTransport {
        @Override public String authenticationBinding() { return com.openggf.net.protocol.AuthenticationTranscript.LOCAL_PLAINTEXT; }
        @Override public com.openggf.net.protocol.AuthenticationTranscript.Role authenticationRole() {
            return com.openggf.net.protocol.AuthenticationTranscript.Role.ROOM_RELAY;
        }
        final List<String> text = new ArrayList<>();
        @Override public void sendText(String value) { text.add(value); }
        @Override public void sendBinary(byte[] data) { }
        @Override public void close(String reason) { }
        @Override public String remoteHost() { return "127.0.0.1"; }
    }

    @Test
    void retainedResultReservesSlotAndKeepsSpotCheckOnOriginalIdentity(@TempDir Path dir) throws Exception {
        long[] now = {1_000_000};
        Path yaml = dir.resolve("master.yaml");
        Files.writeString(yaml, "plaintextForTest: true\nspotCheckTopTimes: 1\n");
        MasterConfig config = MasterConfig.load(yaml);
        try (SqliteIdentityStore store = new SqliteIdentityStore(dir.resolve("ids.db"))) {
            TrustLadder ladder = new TrustLadder(store,
                    new NewIdentityCache(100, 60_000, () -> now[0]),
                    config.thresholds(), () -> now[0]);
            VerificationJobQueue jobs = new VerificationJobQueue(() -> now[0], 1000);
            VerifierRegistry verifiers = new VerifierRegistry(() -> now[0], 60_000);
            PlayerIdentity worker = PlayerIdentity.loadOrCreate(dir.resolve("worker"));
            verifiers.register(worker.publicKeyEncoded(), Set.of("0.6:cafe"));
            PlayerIdentity masterIdentity = PlayerIdentity.loadOrCreate(dir.resolve("master"));
            RelayRoomManager manager = own(new RelayRoomManager(
                    masterIdentity, ladder,
                    TrackValidationProfileSource.none(), List.of(Runnable::run),
                    Runnable::run, () -> now[0], (roomId, count) -> { },
                    (roomId, owner, zone, act) -> { }, config, jobs,
                    new VerdictConsequences(store, ladder, () -> now[0], 0), verifiers));
            PlayerIdentity original = PlayerIdentity.loadOrCreate(dir.resolve("original"));
            PlayerIdentity replacement = PlayerIdentity.loadOrCreate(dir.resolve("replacement"));
            SessionRegistry.RoomEntry entry = openOfficial(manager, config, now, masterIdentity);
            var access = manager.find(entry.roomId()).orElseThrow();
            Connection oldConnection = admit(manager, access, entry.roomId(), original, "Old");
            String oldToken = last(oldConnection,
                    ControlMessage.JoinAccepted.class).sessionToken();
            assertTrue(access.room().requestStartRound(ROUND));
            now[0] += 3_000;
            access.room().tick();
            finish(access, oldConnection, oldToken, 1, 100, 5,
                    "aa".repeat(32), 100, now);
            access.room().onDisconnected(oldConnection);
            Connection newConnection = admit(manager, access, entry.roomId(),
                    replacement, "New");
            assertEquals(1, last(newConnection, ControlMessage.JoinAccepted.class).playerSlot(),
                    "the original finish reserves slot 0 until the next round");

            now[0] += 10_000 + HostRoundEngine.FINISH_GRACE_MILLIS + 1;
            manager.tickAll();
            VerificationJobQueue.Job job = jobs.find("vj-1").orElseThrow();
            assertEquals(original.fingerprint(), job.identityFingerprint());
            assertFalse(newConnection.text.stream()
                    .map(text -> ControlCodec.decode(text).message())
                    .anyMatch(ControlMessage.RecordingRequest.class::isInstance));
        }
    }

    @Test
    void selectsOriginalFinishesThrottlesAndNeverMutatesCasualStandings(
            @TempDir Path dir) throws Exception {
        long[] now = {1_000_000};
        Path yaml = dir.resolve("master.yaml");
        Files.writeString(yaml, "plaintextForTest: true\nspotCheckTopTimes: 2\n");
        MasterConfig config = MasterConfig.load(yaml);
        try (SqliteIdentityStore store = new SqliteIdentityStore(dir.resolve("ids.db"))) {
            TrustLadder ladder = new TrustLadder(store,
                    new NewIdentityCache(100, 60_000, () -> now[0]),
                    config.thresholds(), () -> now[0]);
            VerificationJobQueue jobs = new VerificationJobQueue(() -> now[0], 1000);
            VerdictConsequences consequences = new VerdictConsequences(
                    store, ladder, () -> now[0], 0);
            VerifierRegistry verifiers = new VerifierRegistry(() -> now[0], 60_000);
            PlayerIdentity worker = PlayerIdentity.loadOrCreate(dir.resolve("worker"));
            verifiers.register(worker.publicKeyEncoded(), Set.of("0.6:cafe"));
            PlayerIdentity masterIdentity = PlayerIdentity.loadOrCreate(dir.resolve("master"));
            RelayRoomManager manager = own(new RelayRoomManager(
                    masterIdentity, ladder,
                    TrackValidationProfileSource.none(), List.of(Runnable::run),
                    Runnable::run, () -> now[0], (roomId, count) -> { },
                    (roomId, owner, zone, act) -> { }, config, jobs,
                    consequences, verifiers));
            PlayerIdentity first = PlayerIdentity.loadOrCreate(dir.resolve("first"));
            PlayerIdentity second = PlayerIdentity.loadOrCreate(dir.resolve("second"));
            SessionRegistry.RoomEntry entry = openOfficial(manager, config, now, masterIdentity);
            var access = manager.find(entry.roomId()).orElseThrow();
            Connection firstConnection = admit(manager, access, entry.roomId(), first, "A");
            Connection secondConnection = admit(manager, access, entry.roomId(), second, "B");
            String firstToken = last(firstConnection,
                    ControlMessage.JoinAccepted.class).sessionToken();
            // The master starts an official room's rounds; nobody in it is an owner.
            assertTrue(access.room().requestStartRound(ROUND));
            now[0] += 3_000;
            access.room().tick();
            String secondToken = last(secondConnection,
                    ControlMessage.JoinAccepted.class).sessionToken();
            ControlMessage.AttemptFinish firstFinish = finish(
                    access, firstConnection, firstToken, 1, 100, 5,
                    "aa".repeat(32), 100, now);
            ControlMessage.AttemptFinish secondFinish = finish(
                    access, secondConnection, secondToken, 1, 120, 7,
                    "bb".repeat(32), 300, now);
            now[0] += 10_000 + HostRoundEngine.FINISH_GRACE_MILLIS + 1;
            manager.tickAll();

            assertEquals(2, jobs.size());
            VerificationJobQueue.Job firstJob = jobs.find("vj-1").orElseThrow();
            VerificationJobQueue.Job secondJob = jobs.find("vj-2").orElseThrow();
            assertEquals(true, firstJob.spotCheck());
            assertEquals(firstFinish.inputRecordingHashHex(),
                    firstJob.inputRecordingHashHex());
            assertEquals(firstFinish.ghostStreamHashHex(), firstJob.ghostStreamHashHex());
            assertEquals(firstFinish.clockStartFrame(), firstJob.firstInputFrame());
            assertEquals(secondFinish.finishFrame(), secondJob.finishFrame());
            List<ControlMessage.StandingsRow> before = access.room().round().standings();

            jobs.onRecordingUploaded("aa".repeat(32), first.fingerprint());
            VerificationJobQueue.Job leased = jobs.lease("worker", Set.of("0.6:cafe"))
                    .orElseThrow();
            jobs.complete(leased.jobId(), "worker").orElseThrow();
            consequences.apply(new IdentityStore.VerdictRecord(
                    first.fingerprint(), leased.attemptRef(), "aa".repeat(32),
                    VerdictCodec.RESULT_FAIL_DIVERGENT, "sig", now[0]), "worker", leased);
            manager.onVerdict(leased, false);
            assertEquals(before, access.room().round().standings());
            assertFalse(ladder.isBanned(first.fingerprint()),
                    "a failed spot check goes to a moderator instead of banning");
            IdentityStore.ModerationItemRecord item = store.moderationItems().getFirst();
            assertEquals(leased.jobId(), item.jobId());
            assertEquals(entry.roomId(), item.roomId());
            assertTrue(item.open());

            now[0] += config.uploadDeadlineSeconds() * 1000L + 1;
            assertEquals(1, manager.voidExpiredUploads());
            assertEquals(before, access.room().round().standings());
            assertEquals(1, store.verdictsFor(second.fingerprint()).size());

            now[0] += HostRoundEngine.ROUND_END_LINGER_MILLIS;
            manager.tickAll();
            access.room().requestStartRound(new ControlMessage.RoundConfig(
                    "s3k", 0, 0, 1, "OPEN", null));
            now[0] += 3_000;
            access.room().tick();
            finish(access, firstConnection, firstToken, 2, 90, 1,
                    "cc".repeat(32), 500, now);
            now[0] += 1_001;
            manager.tickAll();
            assertEquals(2, jobs.size(), "hourly throttle must suppress repeat spot-check");
        }
    }

    @Test
    void playerMadeCasualRoomsAreNeverSpotChecked(@TempDir Path dir) throws Exception {
        long[] now = {1_000_000};
        Path yaml = dir.resolve("master.yaml");
        Files.writeString(yaml, "plaintextForTest: true\nspotCheckTopTimes: 2\n");
        MasterConfig config = MasterConfig.load(yaml);
        try (SqliteIdentityStore store = new SqliteIdentityStore(dir.resolve("ids.db"))) {
            TrustLadder ladder = new TrustLadder(store,
                    new NewIdentityCache(100, 60_000, () -> now[0]),
                    config.thresholds(), () -> now[0]);
            VerificationJobQueue jobs = new VerificationJobQueue(() -> now[0], 1000);
            VerifierRegistry verifiers = new VerifierRegistry(() -> now[0], 60_000);
            PlayerIdentity worker = PlayerIdentity.loadOrCreate(dir.resolve("worker"));
            verifiers.register(worker.publicKeyEncoded(), Set.of("0.6:cafe"));
            RelayRoomManager manager = own(new RelayRoomManager(
                    PlayerIdentity.loadOrCreate(dir.resolve("master")), ladder,
                    TrackValidationProfileSource.none(), List.of(Runnable::run),
                    Runnable::run, () -> now[0], (roomId, count) -> { },
                    (roomId, owner, zone, act) -> { }, config, jobs,
                    new VerdictConsequences(store, ladder, () -> now[0], 0), verifiers));
            PlayerIdentity first = PlayerIdentity.loadOrCreate(dir.resolve("first"));
            PlayerIdentity second = PlayerIdentity.loadOrCreate(dir.resolve("second"));
            SessionRegistry.RoomEntry entry = new SessionRegistry(() -> now[0], config)
                    .create(new ControlMessage.RoomDescriptor(
                                    "Casual", "s3k", 0, 0, "OPEN", null, 8, false),
                            "RELAY", first.fingerprint(), "host", 0, "0.6:cafe");
            manager.createRelayRoom(entry);
            var access = manager.find(entry.roomId()).orElseThrow();
            Connection firstConnection = admit(manager, access, entry.roomId(), first, "A");
            Connection secondConnection = admit(manager, access, entry.roomId(), second, "B");
            assertTrue(access.room().requestStartRound(ROUND));
            now[0] += 3_000;
            access.room().tick();
            ControlMessage.AttemptFinish firstFinish = finish(access, firstConnection,
                    last(firstConnection, ControlMessage.JoinAccepted.class).sessionToken(),
                    1, 100, 5, "aa".repeat(32), 100, now);
            finish(access, secondConnection,
                    last(secondConnection, ControlMessage.JoinAccepted.class).sessionToken(),
                    1, 120, 7, "bb".repeat(32), 300, now);
            now[0] += 10_000 + HostRoundEngine.FINISH_GRACE_MILLIS + 1;
            manager.tickAll();
            assertEquals(HostRoundEngine.Phase.ROUND_END, access.room().round().phase());
            assertEquals(0, jobs.size(), "a player's own room is never spot-checked");

            // Nor does any other caller get a spot check of a casual finish there.
            manager.requestVerification(entry.roomId(), 0, first.fingerprint(), firstFinish,
                    "s3k:0:0", "sonic", "0.6:cafe", true);
            assertEquals(0, jobs.size());
            assertFalse(firstConnection.text.stream()
                    .map(text -> ControlCodec.decode(text).message())
                    .anyMatch(ControlMessage.RecordingRequest.class::isInstance));
        }
    }

    @Test
    void officialRoomCleanRoundsNeedTwoAdmittedFinishers(@TempDir Path dir) throws Exception {
        long[] now = {1_000_000};
        MasterConfig config = MasterConfig.defaults();
        try (SqliteIdentityStore store = new SqliteIdentityStore(dir.resolve("ids.db"))) {
            TrustLadder ladder = new TrustLadder(store,
                    new NewIdentityCache(100, 60_000, () -> now[0]),
                    config.thresholds(), () -> now[0]);
            PlayerIdentity masterIdentity = PlayerIdentity.loadOrCreate(dir.resolve("master"));
            RelayRoomManager manager = own(new RelayRoomManager(masterIdentity, ladder,
                    TrackValidationProfileSource.none(), List.of(Runnable::run),
                    Runnable::run, () -> now[0], (roomId, count) -> { },
                    (roomId, owner, zone, act) -> { }, config,
                    new VerificationJobQueue(() -> now[0], 1000),
                    new VerdictConsequences(store, ladder, () -> now[0], 0)));
            PlayerIdentity first = PlayerIdentity.loadOrCreate(dir.resolve("first"));
            PlayerIdentity second = PlayerIdentity.loadOrCreate(dir.resolve("second"));
            SessionRegistry.RoomEntry entry = openOfficial(manager, config, now, masterIdentity);
            var access = manager.find(entry.roomId()).orElseThrow();
            Connection firstConnection = admit(manager, access, entry.roomId(), first, "A");
            Connection secondConnection = admit(manager, access, entry.roomId(), second, "B");
            String firstToken = last(firstConnection, ControlMessage.JoinAccepted.class)
                    .sessionToken();
            String secondToken = last(secondConnection, ControlMessage.JoinAccepted.class)
                    .sessionToken();

            // Round one: only the first player finishes. Alone, that earns nothing.
            assertTrue(access.room().requestStartRound(ROUND));
            now[0] += 3_000;
            access.room().tick();
            finish(access, firstConnection, firstToken, 1, 100, 5, "aa".repeat(32), 100, now);
            now[0] += 10_000 + HostRoundEngine.FINISH_GRACE_MILLIS + 1;
            manager.tickAll();
            assertEquals(HostRoundEngine.Phase.ROUND_END, access.room().round().phase());
            assertEquals(0, cleanRounds(store, first.fingerprint()),
                    "a solo finish in an official room earns no clean round");
            assertEquals(0, cleanRounds(store, second.fingerprint()));

            // Round two: both finish, so both earn one.
            now[0] += HostRoundEngine.ROUND_END_LINGER_MILLIS;
            manager.tickAll();
            assertTrue(access.room().requestStartRound(ROUND));
            now[0] += 3_000;
            access.room().tick();
            finish(access, firstConnection, firstToken, 2, 100, 5, "cc".repeat(32), 100, now);
            finish(access, secondConnection, secondToken, 1, 120, 7, "dd".repeat(32), 300, now);
            now[0] += 10_000 + HostRoundEngine.FINISH_GRACE_MILLIS + 1;
            manager.tickAll();
            assertEquals(HostRoundEngine.Phase.ROUND_END, access.room().round().phase());
            assertEquals(1, cleanRounds(store, first.fingerprint()));
            assertEquals(1, cleanRounds(store, second.fingerprint()));

            // A player's own room keeps the plain rule: a solo finish counts.
            PlayerIdentity solo = PlayerIdentity.loadOrCreate(dir.resolve("solo"));
            SessionRegistry.RoomEntry casual = new SessionRegistry(() -> now[0], config)
                    .create(new ControlMessage.RoomDescriptor(
                                    "Casual", "s3k", 0, 0, "OPEN", null, 8, false),
                            "RELAY", solo.fingerprint(), "host", 0, "0.6:cafe");
            manager.createRelayRoom(casual);
            var own = manager.find(casual.roomId()).orElseThrow();
            Connection soloConnection = admit(manager, own, casual.roomId(), solo, "S");
            assertTrue(own.room().requestStartRound(ROUND));
            now[0] += 3_000;
            own.room().tick();
            finish(own, soloConnection, last(soloConnection, ControlMessage.JoinAccepted.class)
                    .sessionToken(), 1, 100, 5, "ee".repeat(32), 100, now);
            now[0] += 10_000 + HostRoundEngine.FINISH_GRACE_MILLIS + 1;
            manager.tickAll();
            assertEquals(1, cleanRounds(store, solo.fingerprint()));
        }
    }

    @Test
    void officialCreditUsesDistinctAdmittedFinishersAtRoundEnd(@TempDir Path dir) throws Exception {
        long[] now = {1_000_000};
        MasterConfig config = MasterConfig.defaults();
        ArrayDeque<Runnable> broker = new ArrayDeque<>();
        try (SqliteIdentityStore store = new SqliteIdentityStore(dir.resolve("ids.db"))) {
            TrustLadder ladder = new TrustLadder(store, new NewIdentityCache(100, 60_000, () -> now[0]),
                    config.thresholds(), () -> now[0]);
            PlayerIdentity master = PlayerIdentity.loadOrCreate(dir.resolve("master"));
            RelayRoomManager manager = own(new RelayRoomManager(master, ladder,
                    TrackValidationProfileSource.none(), List.of(Runnable::run),
                    broker::addLast, () -> now[0], (roomId, count) -> { }));
            String roomId = openOfficial(manager, config, now, master).roomId();
            var access = manager.find(roomId).orElseThrow();
            var room = access.room();
            PlayerIdentity first = PlayerIdentity.loadOrCreate(dir.resolve("first"));
            PlayerIdentity second = PlayerIdentity.loadOrCreate(dir.resolve("second"));
            Connection a = admit(manager, access, roomId, first, "A");
            Connection b = admit(manager, access, roomId, second, "B");
            String tokenB = last(b, ControlMessage.JoinAccepted.class).sessionToken();

            assertTrue(room.requestStartRound(ROUND));
            now[0] += HostRoundEngine.COUNTDOWN_MILLIS;
            room.tick();
            finish(access, a, last(a, ControlMessage.JoinAccepted.class).sessionToken(),
                    1, 100, 5, "aa".repeat(32), 100, now);
            var finishB = finish(access, b, tokenB, 1, 120, 7, "bb".repeat(32), 300, now);
            // Repeating the finish is a violation, but the accepted result still counts for A.
            room.onText(b, ControlCodec.encode(tokenB, finishB));
            now[0] = room.round().snapshot().deadlineHubMillis() + HostRoundEngine.FINISH_GRACE_MILLIS + 1;
            manager.tickAll();
            manager.tickAll();
            assertEquals(2, broker.size(), "one callback per member, including the unclean finisher");
            assertEquals(0, cleanRounds(store, first.fingerprint()));
            room.onDisconnected(a);
            while (!broker.isEmpty()) broker.removeFirst().run();
            assertEquals(1, cleanRounds(store, first.fingerprint()), "leaving after round end keeps credit");
            assertEquals(0, cleanRounds(store, second.fingerprint()));

            // In the next round B finishes on two connections. A leaves just before the
            // transition, so only one distinct finisher remains alongside an idle player.
            Connection backA = admit(manager, access, roomId, first, "A");
            admit(manager, access, roomId, PlayerIdentity.loadOrCreate(dir.resolve("idle")), "Idle");
            assertTrue(room.requestStartRound(ROUND));
            now[0] += HostRoundEngine.COUNTDOWN_MILLIS;
            room.tick();
            finish(access, backA, last(backA, ControlMessage.JoinAccepted.class).sessionToken(),
                    1, 100, 5, "cc".repeat(32), 100, now);
            finish(access, b, tokenB, 2, 120, 7, "dd".repeat(32), 300, now);
            room.onDisconnected(b);
            Connection backB = admit(manager, access, roomId, second, "B");
            finish(access, backB, last(backB, ControlMessage.JoinAccepted.class).sessionToken(),
                    1, 110, 7, "ee".repeat(32), 300, now);
            assertEquals(3, room.round().standings().size());
            now[0] = room.round().snapshot().deadlineHubMillis() + HostRoundEngine.FINISH_GRACE_MILLIS;
            manager.tickAll();
            assertTrue(broker.isEmpty(), "the last millisecond of grace is still in the round");
            room.onDisconnected(backA);
            now[0]++;
            manager.tickAll();
            assertEquals(2, broker.size());
            while (!broker.isEmpty()) broker.removeFirst().run();
            assertEquals(0, cleanRounds(store, second.fingerprint()),
                    "neither a retained result nor a reconnect supplies another admitted identity");
        }
    }

    private static final ControlMessage.RoundConfig ROUND =
            new ControlMessage.RoundConfig("s3k", 0, 0, 10, "OPEN", null);

    /** Opens a master-owned official room the way {@link OfficialRoomDirector} does. */
    private static SessionRegistry.RoomEntry openOfficial(RelayRoomManager manager,
                                                          MasterConfig config, long[] now,
                                                          PlayerIdentity master) throws Exception {
        OfficialRoomConfig official = new OfficialRoomConfig("s3k-check", "Official", "s3k",
                List.of("s3k:0:0"), 8, 1, OfficialRoomConfig.NextTrack.ROTATION, "0.6:cafe");
        SessionRegistry.RoomEntry entry = new SessionRegistry(() -> now[0], config)
                .reserveOfficial(official.roomId(), 0, official.descriptor(config.chatModeLimit()),
                        master.fingerprint(), official.determinismFingerprint(),
                        official.voteTrackKeys(), "official-instance");
        manager.prepareOfficialRoom(entry, official).join().publish(null);
        return entry;
    }

    private static int cleanRounds(SqliteIdentityStore store, String fingerprint) {
        return store.find(fingerprint).map(IdentityStore.IdentityRecord::cleanRounds).orElse(0);
    }

    private static ControlMessage.AttemptFinish finish(
            RelayRoomManager.RoomAccess access, Connection connection, String token,
            int attemptId, int timeFrames, int firstInputFrame, String inputHash,
            int startX, long[] now) {
        int finishFrame = firstInputFrame + timeFrames;
        GhostStreamPublisher publisher = new GhostStreamPublisher(
                packet -> access.room().onBinary(connection, packet));
        access.room().onText(connection, ControlCodec.encode(token,
                new ControlMessage.AttemptStart(attemptId)));
        publisher.beginAttempt(attemptId);
        for (int frame = 0; frame <= finishFrame; frame++) {
            now[0] += 17;
            publisher.onFrame(new GhostFrame(startX + frame, 200, 1,
                    false, false, false, 2, false));
        }
        publisher.finishAttempt();
        ControlMessage.AttemptFinish finish = new ControlMessage.AttemptFinish(
                attemptId, timeFrames, firstInputFrame, finishFrame, inputHash,
                HexFormat.of().formatHex(publisher.streamHashSha256()), null);
        access.room().onText(connection, ControlCodec.encode(token, finish));
        return finish;
    }

    private static Connection admit(RelayRoomManager manager,
                                    RelayRoomManager.RoomAccess access,
                                    String roomId, PlayerIdentity identity, String name)
            throws Exception {
        Connection connection = new Connection();
        manager.attach(connection, roomId, identity.fingerprint(), name,
                access.room().instanceId(), "test-route", 1);
        ClientHandshake handshake = new ClientHandshake(identity, name, "", "0.6:cafe", null, com.openggf.net.protocol.AuthenticationTranscript.Role.ROOM_RELAY,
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

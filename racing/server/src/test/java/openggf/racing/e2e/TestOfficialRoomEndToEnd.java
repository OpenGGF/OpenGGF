package openggf.racing.e2e;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.net.client.GhostStreamPublisher;
import com.openggf.net.client.MasterClient;
import com.openggf.net.client.RaceClient;
import com.openggf.net.client.RaceConnection;
import com.openggf.net.ghost.GhostFrame;
import com.openggf.net.hub.GhostStreamValidator;
import com.openggf.net.hub.HostRoundEngine;
import com.openggf.net.identity.PlayerIdentity;
import com.openggf.net.protocol.ControlMessage;
import com.openggf.net.protocol.GhostPackets;
import openggf.racing.server.master.ControlledMasterServer;
import openggf.racing.server.master.IdentityStore;
import openggf.racing.server.master.MasterServer;
import openggf.racing.server.master.OfficialRoomConfig;
import openggf.racing.server.master.TestMasterServer;
import openggf.racing.server.master.TrustLadder;
import openggf.racing.server.master.VerificationJobQueue;
import openggf.timeattack.mp.OfficialRooms;
import openggf.timeattack.mp.RoomCloseNotice;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Real-loopback acceptance gate for an official room: it is listed first from start-up, a NEW
 * player joins it, readies and races with nobody hosting, earns no clean round for finishing
 * alone, the next track of the rotation follows (and the browser lists it from the
 * announcement), the room outlives everyone leaving for a rejoin, and an operator's close tells
 * its players why they left. A player soft-banned by repeated failed checks is removed, can still
 * browse, and is refused when joining or creating a room.
 */
@Timeout(120)
class TestOfficialRoomEndToEnd {
    private static final String FP = "0.6:cafe";
    private static final OfficialRoomConfig ROOM = new OfficialRoomConfig("s3k-classics",
            "Official S3K", "s3k", List.of("s3k:0:0", "s3k:1:0"), 16, 1,
            OfficialRoomConfig.NextTrack.ROTATION, FP);
    private static final String ROOM_ID = OfficialRooms.roomId("s3k-classics");
    private final List<MasterClient> clients = new ArrayList<>();
    private MasterServer server;

    @AfterEach
    void tearDown() {
        clients.forEach(MasterClient::close);
        if (server != null) server.close();
    }

    @Test
    void newPlayerRacesAnOwnerlessRotatingRoomThatOutlivesItsPlayers(@TempDir Path dir) throws Exception {
        ControlledMasterServer controlled = new ControlledMasterServer();
        server = controlled.start(TestMasterServer.testConfig().withOfficialRooms(List.of(ROOM)), dir);

        // A player's own room lists after the official room, which was open before anyone came.
        PlayerIdentity hostIdentity = PlayerIdentity.loadOrCreate(dir.resolve("host"));
        MasterClient hostMaster = connect(hostIdentity, "HOST");
        onBroker(() -> server.establishForTest(hostIdentity.fingerprint()));
        String playerRoom = hostMaster.createRoom(new ControlMessage.RoomDescriptor(
                "Mine", "s3k", 0, 0, "OPEN", null, 8, false), "RELAY", 0, FP)
                .get(10, TimeUnit.SECONDS).roomId();
        PlayerIdentity browserIdentity = PlayerIdentity.loadOrCreate(dir.resolve("browser"));
        MasterClient browser = connect(browserIdentity, "BROWSER");
        List<ControlMessage.RoomSummary> listed = browser.listRooms("s3k", 0).get(10, TimeUnit.SECONDS).rooms();
        assertEquals(List.of(ROOM_ID, playerRoom), listed.stream().map(ControlMessage.RoomSummary::roomId).toList());
        ControlMessage.RoomSummary official = listed.getFirst();
        assertEquals("Official S3K", official.name());
        assertEquals("RELAY", official.routing());
        assertEquals("QUICK_CHAT", official.chatMode());
        assertFalse(official.verified());
        assertEquals(0, official.playerCount());

        // A NEW identity (never established) joins like any player.
        PlayerIdentity newIdentity = PlayerIdentity.loadOrCreate(dir.resolve("new"));
        RaceConnection player = connect(newIdentity, "NEWBIE").joinRoom(ROOM_ID, newIdentity, "NEWBIE", FP)
                .get(15, TimeUnit.SECONDS);
        assertNotNull(player.joinAccepted());

        // Nobody holds owner powers: start, ready rule and chat mode requests change nothing.
        player.sendControl(new ControlMessage.SetReadyRule("AUTO"));
        player.sendControl(new ControlMessage.SetChatMode("OFF"));
        player.sendControl(new ControlMessage.RoundConfigure(
                new ControlMessage.RoundConfig("s3k", 0, 0, 60, "OPEN", null)));
        player.sendControl(new ControlMessage.RoomInviteRequest(1));
        player.sendControl(new ControlMessage.Ping(77));
        List<RaceClient.InboundEvent> beforePong = new ArrayList<>();
        await(player, event -> {
            beforePong.add(event);
            return event instanceof RaceClient.Control control
                    && control.message() instanceof ControlMessage.Pong pong && pong.t0ClientMillis() == 77;
        }, 10_000);
        assertTrue(beforePong.stream().noneMatch(event -> event instanceof RaceClient.Control control
                && (control.message() instanceof ControlMessage.RoundStart
                || control.message() instanceof ControlMessage.ChatModeState state && "OFF".equals(state.mode())
                || control.message() instanceof ControlMessage.ReadyRule rule && "AUTO".equals(rule.rule()))),
                "a member of an official room must not start rounds or change its rules");
        assertTrue(beforePong.stream().anyMatch(event -> event instanceof RaceClient.Control control
                && control.message() instanceof ControlMessage.RoomInviteRejected));

        // Readying is enough: the master starts the round on the room's first track.
        player.sendControl(new ControlMessage.SetReady(true));
        ControlMessage.RoundStart first = (ControlMessage.RoundStart)
                awaitControl(player, ControlMessage.RoundStart.class, 10_000);
        assertEquals(0, first.config().zone());
        assertEquals(60, first.config().windowSeconds());
        controlled.finishCountdown(ROOM_ID);
        runAttempt(player, controlled, 1, 22, 100);
        controlled.advanceRaceTime(ROOM_ID, 60_000 + HostRoundEngine.FINISH_GRACE_MILLIS + 1);
        awaitControl(player, ControlMessage.RoundEnd.class, 10_000);
        // Any credit is handed to the broker from the round's tick, so once the room loop and
        // then the broker have drained, a missing credit is final.
        drainRoomLoop();
        assertEquals(0, onBrokerValue(() -> server.cleanRoundsForTest(newIdentity.fingerprint())),
                "a solo finish in an official room earns no clean round");

        // After the results the rotation announces the next track, and the next ready starts it.
        controlled.advance(HostRoundEngine.ROUND_END_LINGER_MILLIS);
        ControlMessage.TrackVoteResult planned = (ControlMessage.TrackVoteResult)
                awaitControl(player, ControlMessage.TrackVoteResult.class, 10_000);
        assertEquals("s3k:1:0", planned.trackKey());
        // The browser lists the announced track while the lobby waits, not the one just raced.
        controlled.tick(ROOM_ID);
        assertListedTrack(browser, 1, 0, "the browser lists the track the lobby announced");
        player.sendControl(new ControlMessage.SetReady(true));
        ControlMessage.RoundStart second = (ControlMessage.RoundStart)
                awaitControl(player, ControlMessage.RoundStart.class, 10_000);
        assertEquals(1, second.config().zone());
        assertEquals(0, second.config().act());
        controlled.tick(ROOM_ID);
        controlled.advance(2_000);
        assertListedTrack(browser, 1, 0, "the browser lists the track the room races now");

        // Everyone leaves: the room stays open and listed, and the player can come back.
        player.close();
        awaitEmptyRoom();
        controlled.publishPlayerCounts(ROOM_ID);
        assertTrue(server.relays().find(ROOM_ID).isPresent());
        controlled.advance(2_000);
        ControlMessage.RoomSummary empty = browser.listRooms("s3k", 0).get(10, TimeUnit.SECONDS).rooms().getFirst();
        assertEquals(ROOM_ID, empty.roomId());
        assertEquals(0, empty.playerCount());
        RaceConnection back = connect(newIdentity, "NEWBIE").joinRoom(ROOM_ID, newIdentity, "NEWBIE", FP)
                .get(15, TimeUnit.SECONDS);
        assertNotNull(back.joinAccepted());
        back.close();
    }

    @Test
    void operatorCanDistinguishRetriesFinishersAndEarlyExits(@TempDir Path dir) throws Exception {
        ControlledMasterServer controlled = new ControlledMasterServer();
        // Keep the controlled time advances in one UTC stats day, even on a midnight CI run.
        controlled.advance(java.time.Instant.parse("2026-12-25T12:00:00Z").toEpochMilli()
                - System.currentTimeMillis());
        server = controlled.start(TestMasterServer.testConfig().withOfficialRooms(List.of(ROOM)), dir);
        PlayerIdentity a = PlayerIdentity.loadOrCreate(dir.resolve("a"));
        PlayerIdentity b = PlayerIdentity.loadOrCreate(dir.resolve("b"));
        PlayerIdentity c = PlayerIdentity.loadOrCreate(dir.resolve("c"));
        RaceConnection first = connect(a, "FIRST").joinRoom(ROOM_ID, a, "FIRST", FP).get(15, TimeUnit.SECONDS);
        RaceConnection second = connect(b, "SECOND").joinRoom(ROOM_ID, b, "SECOND", FP).get(15, TimeUnit.SECONDS);
        MasterClient browser = connect(c, "BROWSER");
        browser.listRooms("s3k", 0).get(10, TimeUnit.SECONDS);
        assertEquals(2, stats().at("/now/players").asInt(), "browsing does not count as playing");
        first.sendControl(new ControlMessage.SetReady(true));
        second.sendControl(new ControlMessage.SetReady(true));
        awaitControl(first, ControlMessage.RoundStart.class, 10_000);
        awaitControl(second, ControlMessage.RoundStart.class, 10_000);
        controlled.finishCountdown(ROOM_ID);

        second.sendControl(new ControlMessage.AttemptStart(1));
        second.sendControl(new ControlMessage.Ping(1));
        awaitControl(second, ControlMessage.Pong.class, 10_000);
        assertEquals(1, stats().at("/now/racing").asInt());
        runAttempt(first, controlled, 1, 20, 100);
        runAttempt(first, controlled, 2, 25, 100); // valid slower finish, no new score
        second.sendControl(new ControlMessage.AttemptReset(1));
        runAttempt(second, controlled, 2, 22, 110);
        assertEquals(0, stats().at("/now/racing").intValue());

        RaceConnection late = browser.joinRoom(ROOM_ID, c, "BROWSER", FP).get(15, TimeUnit.SECONDS);
        late.sendControl(new ControlMessage.AttemptStart(1));
        // No streamed frames to support this finish. Do not trust the coarse FINISHED roster flag.
        late.sendControl(new ControlMessage.AttemptFinish(1, 22, 7, 29,
                "ab".repeat(32), "cd".repeat(32), null));
        late.sendControl(new ControlMessage.Ping(2));
        awaitControl(late, ControlMessage.Pong.class, 10_000);
        late.close();
        await(first, event -> event instanceof RaceClient.Control control
                && control.message() instanceof ControlMessage.PlayerLeft left
                && left.slot() == late.joinAccepted().playerSlot(), 10_000);
        controlled.advanceRaceTime(ROOM_ID, 60_000 + HostRoundEngine.FINISH_GRACE_MILLIS + 1);
        awaitControl(first, ControlMessage.RoundEnd.class, 10_000);
        drainRoomLoop();

        JsonNode report = stats();
        assertFalse(report.toString().contains(a.fingerprint()));
        assertFalse(report.toString().contains("BROWSER"));
        JsonNode day = report.at("/days/0");
        assertEquals(2, day.get("peakRacing").intValue());
        assertEquals(1, day.get("estimatedPlayersWithRaceIssues").intValue());
        JsonNode counts = day.get("totals");
        assertEquals(3, counts.get("ENTRIES").intValue());
        assertEquals(5, counts.get("ATTEMPTS").intValue());
        assertEquals(1, counts.get("RESETS").intValue());
        assertEquals(2, counts.get("FINISHED").intValue());
        assertEquals(1, counts.get("FINISH_REJECTED").intValue());
        assertEquals(1, counts.get("LEFT_UNFINISHED").intValue());
        assertEquals(0, counts.get("REMOVALS").intValue());
        assertEquals(0, counts.get("NO_FINISH").intValue());
        assertEquals(1, counts.get("ROUNDS_WITH_OVERLAP").intValue());
        assertEquals(1, counts.get("ROUNDS_WITH_TWO_FINISHERS").intValue());
        assertEquals(2, day.get("byGroup").get("official/s3k").get("FINISHED").intValue());
    }

    @Test
    void ghostKickAndBrokerSanctionEachCountAsOneRemoval(@TempDir Path dir) throws Exception {
        ControlledMasterServer controlled = new ControlledMasterServer();
        controlled.advance(java.time.Instant.parse("2026-12-25T12:00:00Z").toEpochMilli()
                - System.currentTimeMillis());
        server = controlled.start(TestMasterServer.testConfig().withOfficialRooms(List.of(ROOM)), dir);
        PlayerIdentity a = PlayerIdentity.loadOrCreate(dir.resolve("a"));
        PlayerIdentity b = PlayerIdentity.loadOrCreate(dir.resolve("b"));
        RaceConnection first = connect(a, "FIRST").joinRoom(ROOM_ID, a, "FIRST", FP).get(15, TimeUnit.SECONDS);
        RaceConnection second = connect(b, "SECOND").joinRoom(ROOM_ID, b, "SECOND", FP).get(15, TimeUnit.SECONDS);
        first.sendControl(new ControlMessage.SetReady(true));
        second.sendControl(new ControlMessage.SetReady(true));
        awaitControl(first, ControlMessage.RoundStart.class, 10_000);
        controlled.finishCountdown(ROOM_ID);
        first.sendControl(new ControlMessage.AttemptStart(1));
        for (int i = 0; i < GhostStreamValidator.KICK_THRESHOLD; i++) {
            first.sendBinary(new byte[]{GhostPackets.TYPE_GHOST_FRAMES});
        }
        awaitControl(second, ControlMessage.PlayerLeft.class, 10_000);
        onBroker(() -> server.sanction(new IdentityStore.SanctionRecord(b.fingerprint(), "BAN",
                "test", "operator", 0, Long.MAX_VALUE)));
        awaitEmptyRoom();
        JsonNode report = stats();
        assertEquals(0, report.at("/now/players").intValue());
        var counts = report.at("/days/0/totals");
        assertEquals(GhostStreamValidator.KICK_THRESHOLD, counts.get("INVALID_GHOST").intValue());
        assertEquals(2, counts.get("REMOVALS").intValue());
        assertEquals(1, counts.get("LEFT_UNFINISHED").intValue());
        assertEquals(1, counts.get("LEFT_WITHOUT_START").intValue());
    }

    private JsonNode stats() throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            URI url = URI.create("http://127.0.0.1:" + server.adminPort() + "/admin/stats");
            var response = client.send(HttpRequest.newBuilder(url)
                    .header("Authorization", "Bearer secret-admin-token").GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode(), response.body());
            return new ObjectMapper().readTree(response.body());
        }
    }

    @Test
    void oneReadyPlayerStartsTheRoundOnceTheLobbyWaitRunsOut(@TempDir Path dir) throws Exception {
        ControlledMasterServer controlled = new ControlledMasterServer();
        server = controlled.start(TestMasterServer.testConfig().withOfficialRooms(List.of(ROOM)), dir);
        PlayerIdentity readyIdentity = PlayerIdentity.loadOrCreate(dir.resolve("ready"));
        PlayerIdentity idleIdentity = PlayerIdentity.loadOrCreate(dir.resolve("idle"));
        RaceConnection ready = connect(readyIdentity, "READY").joinRoom(ROOM_ID, readyIdentity, "READY", FP)
                .get(15, TimeUnit.SECONDS);
        RaceConnection idle = connect(idleIdentity, "IDLE").joinRoom(ROOM_ID, idleIdentity, "IDLE", FP)
                .get(15, TimeUnit.SECONDS);
        await(ready, event -> event instanceof RaceClient.Control control
                && control.message() instanceof ControlMessage.PlayerUpsert upsert
                && upsert.player().displayName().equals("IDLE"), 10_000);

        // One of two ready: the room waits for the other, but not for ever.
        ready.sendControl(new ControlMessage.SetReady(true));
        await(idle, event -> event instanceof RaceClient.Control control
                && control.message() instanceof ControlMessage.PlayerReady flag && flag.ready(), 10_000);
        controlled.tick(ROOM_ID);
        controlled.advance(OfficialRooms.AUTO_START_WAIT_MILLIS - 5_000);
        controlled.tick(ROOM_ID);
        ready.sendControl(new ControlMessage.Ping(5));
        List<RaceClient.InboundEvent> waiting = new ArrayList<>();
        await(ready, event -> {
            waiting.add(event);
            return event instanceof RaceClient.Control control
                    && control.message() instanceof ControlMessage.Pong pong && pong.t0ClientMillis() == 5;
        }, 10_000);
        assertTrue(waiting.stream().noneMatch(event -> event instanceof RaceClient.Control control
                && control.message() instanceof ControlMessage.RoundStart), "the lobby wait has not run out");
        controlled.advance(5_000);
        controlled.tick(ROOM_ID);
        awaitControl(ready, ControlMessage.RoundStart.class, 10_000);
        awaitControl(idle, ControlMessage.RoundStart.class, 10_000);
        ready.close();
        idle.close();
    }

    @Test
    void anOperatorCloseTellsItsPlayersTheServerClosedTheRoom(@TempDir Path dir) throws Exception {
        server = new ControlledMasterServer().start(
                TestMasterServer.testConfig().withOfficialRooms(List.of(ROOM)), dir);
        PlayerIdentity identity = PlayerIdentity.loadOrCreate(dir.resolve("player"));
        RaceConnection player = connect(identity, "PLAYER").joinRoom(ROOM_ID, identity, "PLAYER", FP)
                .get(15, TimeUnit.SECONDS);
        assertNotNull(player.joinAccepted());

        // racing-server official-rooms close: the admin endpoint the command calls.
        URI close = URI.create("http://127.0.0.1:" + server.adminPort() + "/admin/official-room/close");
        try (HttpClient http = HttpClient.newHttpClient()) {
            HttpResponse<String> response = http.send(HttpRequest.newBuilder(close)
                    .header("Authorization", "Bearer secret-admin-token")
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            "{\"id\":\"s3k-classics\",\"reason\":\"maintenance\"}")).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode(), response.body());
        }
        RaceClient.Disconnected closed = (RaceClient.Disconnected)
                await(player, RaceClient.Disconnected.class::isInstance, 10_000);
        assertEquals(RoomCloseNotice.OPERATOR_CLOSED_REASON, closed.reason(),
                "the relay closes with the room's reason, not a bare socket close");
        assertEquals(RoomCloseNotice.OPERATOR_CLOSED, RoomCloseNotice.notice(closed.reason()));
    }

    /** Lists the browser's first page (rate-limited per member) and checks the official room's track. */
    private void assertListedTrack(MasterClient browser, int zone, int act, String message) throws Exception {
        ControlMessage.RoomSummary listed = browser.listRooms("s3k", 0).get(10, TimeUnit.SECONDS)
                .rooms().getFirst();
        assertEquals(ROOM_ID, listed.roomId());
        assertEquals(zone + ":" + act, listed.zone() + ":" + listed.act(), message);
    }

    @Test
    void aSoftBannedPlayerIsRemovedAndRefusedButCanStillBrowse(@TempDir Path dir) throws Exception {
        ControlledMasterServer controlled = new ControlledMasterServer();
        server = controlled.start(TestMasterServer.testConfig().withOfficialRooms(List.of(ROOM)), dir);
        PlayerIdentity suspect = PlayerIdentity.loadOrCreate(dir.resolve("suspect"));
        PlayerIdentity friend = PlayerIdentity.loadOrCreate(dir.resolve("friend"));
        onBroker(() -> server.establishForTest(suspect.fingerprint()));
        RaceConnection suspectRoom = connect(suspect, "SUSPECT")
                .joinRoom(ROOM_ID, suspect, "SUSPECT", FP).get(15, TimeUnit.SECONDS);
        RaceConnection friendRoom = connect(friend, "FRIEND")
                .joinRoom(ROOM_ID, friend, "FRIEND", FP).get(15, TimeUnit.SECONDS);

        // One failed check opens a moderation item and changes nothing for the player.
        onBroker(() -> server.failCheckForTest(job(suspect, 1), WORKER));
        suspectRoom.sendControl(new ControlMessage.SetReady(true));
        suspectRoom.sendControl(new ControlMessage.Ping(1));
        List<RaceClient.InboundEvent> afterFirst = new ArrayList<>();
        await(suspectRoom, event -> {
            afterFirst.add(event);
            return event instanceof RaceClient.Control control
                    && control.message() instanceof ControlMessage.Pong pong && pong.t0ClientMillis() == 1;
        }, 10_000);
        assertTrue(afterFirst.stream().noneMatch(event -> event instanceof RaceClient.Disconnected
                || event instanceof RaceClient.Control control
                && control.message() instanceof ControlMessage.Kick), "one failed check is no ban");
        suspectRoom.sendControl(new ControlMessage.SetReady(false));

        // A second inside the window soft-bans: the master removes the player and says why.
        onBroker(() -> server.failCheckForTest(job(suspect, 2), WORKER));
        ControlMessage.Kick kick = (ControlMessage.Kick)
                awaitControl(suspectRoom, ControlMessage.Kick.class, 10_000);
        assertEquals(TrustLadder.SOFT_BAN_REFUSAL, kick.reason());
        friendRoom.sendControl(new ControlMessage.Ping(3));
        await(friendRoom, event -> event instanceof RaceClient.Control control
                && control.message() instanceof ControlMessage.Pong pong && pong.t0ClientMillis() == 3, 10_000);

        // Browsing still works; joining and creating are refused with the same reason.
        MasterClient browsing = connect(suspect, "SUSPECT");
        assertEquals(ROOM_ID, browsing.listRooms("s3k", 0).get(10, TimeUnit.SECONDS)
                .rooms().getFirst().roomId());
        assertEquals(TrustLadder.SOFT_BAN_REFUSAL, rejection(() -> browsing.createRoom(
                new ControlMessage.RoomDescriptor("Mine", "s3k", 0, 0, "OPEN", null, 8, false),
                "RELAY", 0, FP).get(10, TimeUnit.SECONDS)));
        assertEquals(TrustLadder.SOFT_BAN_REFUSAL, rejection(() -> browsing.joinRoom(
                ROOM_ID, suspect, "SUSPECT", FP).get(15, TimeUnit.SECONDS)));
        assertEquals(ROOM_ID, connect(suspect, "SUSPECT").listRooms("s3k", 0)
                .get(10, TimeUnit.SECONDS).rooms().getFirst().roomId(), "browsing survives a refusal");
        friendRoom.close();
    }

    private static final String WORKER = "cd".repeat(32);

    private static VerificationJobQueue.Job job(PlayerIdentity identity, int attempt) {
        return new VerificationJobQueue.Job("vj-" + attempt, ROOM_ID, 0, identity.fingerprint(),
                ROOM_ID + "#1#" + attempt, FP, "s3k:0:0", "sonic", 100, 1, 101,
                String.format("%064x", attempt), "ee".repeat(32), true, System.currentTimeMillis());
    }

    /** The refusal reason a client request failed with. */
    private static String rejection(java.util.concurrent.Callable<?> request) {
        Throwable failure = assertThrows(java.util.concurrent.ExecutionException.class, request::call);
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof RaceClient.JoinRejectedException rejected) return rejected.getMessage();
        }
        throw new AssertionError("not a refusal", failure);
    }

    /** Runs an empty task on the official room's loop, so everything queued before it has run. */
    private void drainRoomLoop() throws Exception {
        var access = server.relays().find(ROOM_ID).orElseThrow();
        CompletableFuture<Void> drained = new CompletableFuture<>();
        access.loop().execute(() -> drained.complete(null));
        drained.get(5, TimeUnit.SECONDS);
    }

    private <T> T onBrokerValue(java.util.function.Supplier<T> query) throws Exception {
        CompletableFuture<T> result = new CompletableFuture<>();
        server.execute(() -> result.complete(query.get()));
        return result.get(5, TimeUnit.SECONDS);
    }

    private MasterClient connect(PlayerIdentity identity, String name) throws Exception {
        MasterClient client = MasterClient.connect("ws://127.0.0.1:" + server.port() + "/master",
                identity, name, FP, null).get(15, TimeUnit.SECONDS);
        clients.add(client);
        return client;
    }

    private void onBroker(Runnable action) throws Exception {
        CompletableFuture<Void> done = new CompletableFuture<>();
        server.execute(() -> {
            action.run();
            done.complete(null);
        });
        done.get(5, TimeUnit.SECONDS);
    }

    /** Waits on the room's own loop until the departed player's connection is gone. */
    private void awaitEmptyRoom() throws Exception {
        var access = server.relays().find(ROOM_ID).orElseThrow();
        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            CompletableFuture<Integer> count = new CompletableFuture<>();
            access.loop().execute(() -> count.complete(access.room().playerCount()));
            if (count.get(5, TimeUnit.SECONDS) == 0) return;
            Thread.sleep(20);
        }
        throw new AssertionError("the player never left the room");
    }

    private static void runAttempt(RaceConnection connection, ControlledMasterServer controlled,
                                   int attempt, int timeFrames, int x) throws Exception {
        GhostStreamPublisher publisher = new GhostStreamPublisher(connection::sendBinary);
        connection.sendControl(new ControlMessage.AttemptStart(attempt));
        connection.sendControl(new ControlMessage.Ping(x));
        await(connection, event -> event instanceof RaceClient.Control control
                && control.message() instanceof ControlMessage.Pong pong
                && pong.t0ClientMillis() == x, 10_000);
        controlled.advanceRaceTime(ROOM_ID, 500);
        publisher.beginAttempt(attempt);
        for (int frame = 0; frame < 30; frame++) {
            publisher.onFrame(new GhostFrame(x + frame, 100, 1, false, false, false, 2, false));
        }
        publisher.finishAttempt();
        int finishFrame = publisher.framesPublished() - 1;
        connection.sendControl(new ControlMessage.AttemptFinish(attempt, timeFrames,
                finishFrame - timeFrames, finishFrame, "ab".repeat(32),
                HexFormat.of().formatHex(publisher.streamHashSha256()), null));
        // The room handles one connection's messages in order: the pong proves the finish landed
        // before the test moves the clock past the deadline.
        connection.sendControl(new ControlMessage.Ping(x + 1));
        await(connection, event -> event instanceof RaceClient.Control control
                && control.message() instanceof ControlMessage.Pong pong
                && pong.t0ClientMillis() == x + 1, 10_000);
    }

    private static ControlMessage awaitControl(RaceConnection connection, Class<?> type,
                                               long timeoutMillis) throws Exception {
        return ((RaceClient.Control) await(connection, event -> event instanceof RaceClient.Control control
                && type.isInstance(control.message()), timeoutMillis)).message();
    }

    private static RaceClient.InboundEvent await(RaceConnection connection,
                                                 Predicate<RaceClient.InboundEvent> match,
                                                 long timeoutMillis) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        while (System.currentTimeMillis() < deadline) {
            for (RaceClient.InboundEvent event : connection.drainInbound()) {
                if (match.test(event)) return event;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("timed out waiting for room event");
    }
}

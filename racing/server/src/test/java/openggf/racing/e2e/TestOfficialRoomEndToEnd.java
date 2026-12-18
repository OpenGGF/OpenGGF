package openggf.racing.e2e;

import com.openggf.net.client.GhostStreamPublisher;
import com.openggf.net.client.MasterClient;
import com.openggf.net.client.RaceClient;
import com.openggf.net.client.RaceConnection;
import com.openggf.net.ghost.GhostFrame;
import com.openggf.net.hub.HostRoundEngine;
import com.openggf.net.identity.PlayerIdentity;
import com.openggf.net.protocol.ControlMessage;
import openggf.racing.server.master.ControlledMasterServer;
import openggf.racing.server.master.MasterServer;
import openggf.racing.server.master.OfficialRoomConfig;
import openggf.racing.server.master.TestMasterServer;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Real-loopback acceptance gate for an official room: it is listed first from start-up, a NEW
 * player joins it, readies and races with nobody hosting, earns a clean round, the next track of
 * the rotation follows (and the browser lists it from the announcement), the room outlives
 * everyone leaving for a rejoin, and an operator's close tells its players why they left.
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
        runAttempt(player, controlled, 22, 100);
        controlled.advanceRaceTime(ROOM_ID, 60_000 + HostRoundEngine.FINISH_GRACE_MILLIS + 1);
        awaitControl(player, ControlMessage.RoundEnd.class, 10_000);
        awaitBroker(() -> server.cleanRoundsForTest(newIdentity.fingerprint()) == 1,
                "a NEW player's clean relay round counts toward trust");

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

    private void awaitBroker(java.util.function.BooleanSupplier condition, String message) throws Exception {
        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            CompletableFuture<Boolean> met = new CompletableFuture<>();
            server.execute(() -> met.complete(condition.getAsBoolean()));
            if (met.get(5, TimeUnit.SECONDS)) return;
            Thread.sleep(20);
        }
        throw new AssertionError(message);
    }

    private static void runAttempt(RaceConnection connection, ControlledMasterServer controlled,
                                   int timeFrames, int x) throws Exception {
        GhostStreamPublisher publisher = new GhostStreamPublisher(connection::sendBinary);
        connection.sendControl(new ControlMessage.AttemptStart(1));
        connection.sendControl(new ControlMessage.Ping(x));
        await(connection, event -> event instanceof RaceClient.Control control
                && control.message() instanceof ControlMessage.Pong pong
                && pong.t0ClientMillis() == x, 10_000);
        controlled.advanceRaceTime(ROOM_ID, 500);
        publisher.beginAttempt(1);
        for (int frame = 0; frame < 30; frame++) {
            publisher.onFrame(new GhostFrame(x + frame, 100, 1, false, false, false, 2, false));
        }
        publisher.finishAttempt();
        int finishFrame = publisher.framesPublished() - 1;
        connection.sendControl(new ControlMessage.AttemptFinish(1, timeFrames,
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

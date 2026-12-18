package openggf.racing.server.master;

import openggf.timeattack.mp.OfficialRooms;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Official rooms on a real master: configuration, supervision, restarts and the admin actions. */
@Timeout(60)
class TestOfficialRooms {
    private static final String FP = "0.8.0:beef";
    private static final OfficialRoomConfig S2 = new OfficialRoomConfig("s2-classics", "Official S2", "s2",
            List.of("s2:0:0", "s2:1:0", "s2:2:0"), 16, 5, OfficialRoomConfig.NextTrack.VOTE, FP);
    private MasterServer server;

    @AfterEach
    void tearDown() {
        if (server != null) server.close();
    }

    @Test
    void configurationIsMinimalStrictAndReadableInlineOrFromItsOwnFile(@TempDir Path dir) throws Exception {
        Path yaml = dir.resolve("master.yaml");
        Files.writeString(yaml, """
                officialRooms:
                  - id: s3k-classics
                    name: Official S3K
                    game: s3k
                    tracks: [s3k:0:0, s3k:1:0]
                    determinismFingerprint: "0.8.0:1234"
                """);
        OfficialRoomConfig room = MasterConfig.load(yaml).officialRooms().getFirst();
        assertEquals("official-s3k-classics", room.roomId());
        assertEquals(OfficialRoomConfig.DEFAULT_MAX_PLAYERS, room.maxPlayers());
        assertEquals(OfficialRoomConfig.DEFAULT_WINDOW_MINUTES, room.windowMinutes());
        assertEquals(OfficialRoomConfig.NextTrack.ROTATION, room.nextTrack());
        assertEquals(List.of(), room.voteTrackKeys());
        assertEquals(300, room.roundConfig("s3k:1:0").windowSeconds());

        Files.writeString(dir.resolve("official-rooms.yaml"), """
                - id: s2-classics
                  name: Official S2
                  game: s2
                  tracks: [s2:0:0, s2:1:0, s2:2:0]
                  nextTrack: VOTE
                  maxPlayers: 32
                  windowMinutes: 2
                  determinismFingerprint: "0.8.0:beef"
                """);
        Files.writeString(yaml, "officialRoomsFile: official-rooms.yaml\n");
        OfficialRoomConfig fromFile = MasterConfig.load(yaml).officialRooms().getFirst();
        assertEquals(S2.tracks(), fromFile.voteTrackKeys());
        assertEquals(32, fromFile.maxPlayers());
        assertEquals(List.of(), MasterConfig.load(write(dir, "port: 27900\n")).officialRooms());

        String valid = "  - id: room\n    name: Room\n    game: s3k\n    tracks: [s3k:0:0]\n"
                + "    determinismFingerprint: \"0.8.0:1\"\n";
        List<String> invalid = List.of(
                valid + "    host: someone\n",                                   // unknown field
                valid.replace("    determinismFingerprint: \"0.8.0:1\"\n", ""),  // fingerprint required
                valid.replace("s3k:0:0", "s2:0:0"),                              // another game's track
                valid.replace("s3k:0:0", "s3k:arena:0"),                         // arenas are not Time Attack
                valid.replace("[s3k:0:0]", "[s3k:0:0, s3k:0:0]"),                // repeated track
                valid + "    nextTrack: VOTE\n",                                 // a vote needs three tracks
                valid + "    windowMinutes: 11\n",
                valid + "    maxPlayers: 0\n",
                valid.replace("id: room", "id: Room!"),
                valid + valid);                                                  // duplicate id
        for (String rooms : invalid) {
            assertThrows(IOException.class, () -> MasterConfig.load(write(dir, "officialRooms:\n" + rooms)), rooms);
        }
        Files.writeString(yaml, "officialRoomsFile: official-rooms.yaml\nofficialRooms: []\n");
        assertThrows(IOException.class, () -> MasterConfig.load(yaml));
        Files.writeString(yaml, "officialRoomsFile: nowhere.yaml\n");
        assertThrows(IOException.class, () -> MasterConfig.load(yaml));
        assertThrows(IllegalArgumentException.class, () -> new OfficialRoomConfig("x", "X", "s2",
                List.of("s2:8:0"), 16, 5, OfficialRoomConfig.NextTrack.ROTATION, FP),
                "Sky Chase ends on its own exit and races solo only");
    }

    @Test
    void roomsOpenAtStartAndARestartReopensThem(@TempDir Path dir) throws Exception {
        server = MasterServer.start(TestMasterServer.testConfig().withOfficialRooms(List.of(S2)), dir);
        assertTrue(onBroker(() -> server.officialRooms().allOpen()));
        assertTrue(server.relays().find(S2.roomId()).isPresent());
        server.close();
        assertTrue(server.relays().find(S2.roomId()).isEmpty());

        server = MasterServer.start(TestMasterServer.testConfig().withOfficialRooms(List.of(S2)), dir);
        assertTrue(server.relays().find(S2.roomId()).isPresent(), "a restart reopens configured rooms");
        assertTrue(OfficialRooms.isOfficial(S2.roomId()));
    }

    @Test
    void aStoppedRoomReopensAfterItsDelayAndOperatorsCanCloseAndReopenIt(@TempDir Path dir) throws Exception {
        ControlledMasterServer controlled = new ControlledMasterServer();
        server = controlled.start(TestMasterServer.testConfig().withOfficialRooms(List.of(S2)), dir);

        assertTrue(onBroker(() -> server.relays().retire(S2.roomId(), "room loop failed")));
        awaitStatus(status -> !status.open() && "official room stopped".equals(status.lastProblem()));
        controlled.advance(OfficialRoomDirector.REOPEN_DELAY_MILLIS);
        awaitStatus(OfficialRoomDirector.Status::open);

        try (HttpClient http = HttpClient.newHttpClient()) {
            assertEquals(404, admin(http, "close", "{\"id\":\"nope\",\"reason\":\"test\"}").statusCode());
            assertEquals(200, admin(http, "close", "{\"id\":\"s2-classics\",\"reason\":\"maintenance\"}").statusCode());
            assertTrue(server.relays().find(S2.roomId()).isEmpty());
            controlled.advance(OfficialRoomDirector.MAX_REOPEN_DELAY_MILLIS);
            Thread.sleep(1_500);
            OfficialRoomDirector.Status closed = onBroker(() -> server.officialRooms().status().getFirst());
            assertTrue(closed.closedByAdmin());
            assertFalse(closed.open(), "an operator's close outlasts the reopen delay");
            HttpResponse<String> list = http.send(HttpRequest.newBuilder(adminUri("list"))
                    .header("Authorization", "Bearer secret-admin-token").GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertTrue(list.body().contains("\"closedByAdmin\" : true"), list.body());

            assertEquals(200, admin(http, "reopen", "{\"id\":\"s2-classics\",\"reason\":\"done\"}").statusCode());
            awaitStatus(OfficialRoomDirector.Status::open);
        }
        String audit = Files.readString(dir.resolve("admin-audit.jsonl"));
        assertTrue(audit.contains("official-room:close") && audit.contains("maintenance")
                && audit.contains("official-room:reopen"));
    }

    private HttpResponse<String> admin(HttpClient http, String action, String body) throws Exception {
        return http.send(HttpRequest.newBuilder(adminUri(action))
                .header("Authorization", "Bearer secret-admin-token")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI adminUri(String action) {
        return URI.create("http://127.0.0.1:" + server.adminPort() + "/admin/official-room/" + action);
    }

    private void awaitStatus(Predicate<OfficialRoomDirector.Status> condition) throws Exception {
        long deadline = System.currentTimeMillis() + 15_000;
        while (System.currentTimeMillis() < deadline) {
            if (condition.test(onBroker(() -> server.officialRooms().status().getFirst()))) return;
            Thread.sleep(50);
        }
        throw new AssertionError("official room status never matched: "
                + onBroker(() -> server.officialRooms().status().getFirst()));
    }

    private <T> T onBroker(Supplier<T> query) throws Exception {
        CompletableFuture<T> result = new CompletableFuture<>();
        server.execute(() -> result.complete(query.get()));
        return result.get(5, TimeUnit.SECONDS);
    }

    private static Path write(Path dir, String yaml) throws IOException {
        Path file = dir.resolve("candidate.yaml");
        Files.writeString(file, yaml);
        return file;
    }
}

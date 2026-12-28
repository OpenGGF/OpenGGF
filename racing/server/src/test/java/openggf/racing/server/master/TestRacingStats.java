package openggf.racing.server.master;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.net.client.MasterClient;
import com.openggf.net.hub.RoomRoundAccess.Activity;
import com.openggf.net.identity.PlayerIdentity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static openggf.racing.server.master.RacingStats.Metric.*;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(45)
class TestRacingStats {
    private static final String PLAYER = "b7".repeat(32);
    private static final long NOON = Instant.parse("2026-12-25T12:00:00Z").toEpochMilli();

    @Test
    void simultaneousConnectionsAndRejoinsDoNotInflateTheAudience(@TempDir Path dir) throws Exception {
        try (var file = new RacingStatsFile(dir, () -> NOON)) {
            var one = file.stats().observe(null);
            var two = file.stats().observe(null);
            for (var room : java.util.List.of(one, two)) {
                room.accept(Activity.JOINED, PLAYER);
                room.accept(Activity.ROUND_STARTED, null);
                room.accept(Activity.ATTEMPT_STARTED, PLAYER);
            }
            assertEquals(new RacingStats.Live(1, 1, 2), file.report().now());
            one.accept(Activity.FINISHED, PLAYER);
            one.accept(Activity.LEFT, PLAYER);
            assertEquals(new RacingStats.Live(1, 1, 1), file.report().now());
            one.accept(Activity.JOINED, PLAYER);
            one.accept(Activity.ATTEMPT_STARTED, PLAYER);
            one.accept(Activity.FINISHED, PLAYER);
            one.accept(Activity.ROUND_ENDED, null);
            two.accept(Activity.ROUND_ENDED, null);
            two.accept(Activity.START_REFUSED, PLAYER);
            two.accept(Activity.START_REFUSED, PLAYER);
            two.accept(Activity.ROUND_STARTED, null);
            two.accept(Activity.ATTEMPT_STARTED, PLAYER);
            two.accept(Activity.CLOSED, null);
            two.accept(Activity.LEFT, PLAYER);
            one.accept(Activity.CLOSED, null);

            assertEquals(new RacingStats.Live(0, 0, 0), file.report().now());
            var day = file.report().days().getFirst();
            assertEquals(1, day.estimatedPlayers());
            assertEquals(1, day.estimatedRacers());
            assertEquals(1, day.estimatedFinishers());
            assertEquals(1, day.estimatedPlayersWithRaceIssues());
            assertEquals(3, day.totals().get(JOINS));
            assertEquals(2, day.totals().get(START_REFUSED));
            assertEquals(0, day.totals().get(ROUNDS_WITH_OVERLAP));
            assertEquals(0, day.totals().get(ROUNDS_WITH_TWO_FINISHERS));
            assertEquals(2, day.byGroup().get("playerRelays").get(FINISHED));
            assertEquals(1, day.totals().get(NO_FINISH));
            assertEquals(1, day.totals().get(INTERRUPTED));
            assertTrue(RacingStatsMain.format(file.report()).contains("2/3 finished (67%)"));
        }
        assertFalse(Files.readString(dir.resolve("racing-stats.json")).contains(PLAYER));
    }

    @Test
    void leavingBeforeTheFirstStartDoesNotIncludeSpectatingAfterARaceOrShutdown(@TempDir Path dir) {
        try (var file = new RacingStatsFile(dir, () -> NOON)) {
            var room = file.stats().observe(null);
            room.accept(Activity.ADMISSION_RATE_LIMITED, null);
            room.accept(Activity.JOINED, PLAYER);
            room.accept(Activity.LEFT, PLAYER);
            room.accept(Activity.JOINED, PLAYER);
            room.accept(Activity.ROUND_STARTED, null);
            room.accept(Activity.ATTEMPT_STARTED, PLAYER);
            room.accept(Activity.ATTEMPT_RESET, PLAYER);
            room.accept(Activity.ROUND_ENDED, null);
            room.accept(Activity.LEFT, PLAYER);
            room.accept(Activity.JOINED, PLAYER);
            file.stats().stopping();
            room.accept(Activity.LEFT, PLAYER);
            var totals = file.report().days().getFirst().totals();
            assertEquals(1, totals.get(JOIN_RATE_LIMITED));
            assertEquals(0, totals.get(ROOM_ADMISSION_REJECTED));
            assertEquals(1, totals.get(LEFT_WITHOUT_START));
            assertEquals(1, totals.get(NO_FINISH));
            assertEquals(0, totals.get(LEFT_UNFINISHED));
            assertEquals(3, totals.get(JOINS));
        }
    }

    @Test
    void restartKeepsDailyDeduplicationButNeverRestoresPhantomPlayers(@TempDir Path dir) {
        var clock = new AtomicLong(NOON);
        try (var file = new RacingStatsFile(dir, clock::get)) {
            var room = file.stats().observe(null);
            room.accept(Activity.JOINED, PLAYER);
            room.accept(Activity.ROUND_STARTED, null);
            room.accept(Activity.ATTEMPT_STARTED, PLAYER);
            file.stats().stopping();
            room.accept(Activity.LEFT, PLAYER);
        }
        try (var file = new RacingStatsFile(dir, clock::get)) {
            assertEquals("ok", file.report().persistence());
            assertEquals(new RacingStats.Live(0, 0, 0), file.report().now());
            var room = file.stats().observe(null);
            room.accept(Activity.JOINED, PLAYER);
            room.accept(Activity.ROUND_STARTED, null);
            room.accept(Activity.ATTEMPT_STARTED, PLAYER);
            var today = file.report().days().getFirst();
            assertEquals(2, today.totals().get(JOINS));
            assertEquals(1, today.totals().get(INTERRUPTED));
            assertEquals(0, today.totals().get(LEFT_UNFINISHED));
            assertEquals(1, today.estimatedRacers());
            clock.addAndGet(TimeUnit.DAYS.toMillis(1));
            room.accept(Activity.FINISHED, PLAYER);
            assertEquals(today, file.report().days().getLast());
            var next = file.report().days().getFirst();
            assertEquals("2026-12-26", next.dateUtc());
            assertEquals(1, next.peakRacing());
            assertEquals(1, next.estimatedPlayers());
            assertEquals(1, next.totals().get(FINISHED));
            assertEquals(0, next.totals().get(JOINS));
            room.accept(Activity.CLOSED, null);
            for (int i = 0; i < RacingStats.DAYS - 1; i++) {
                clock.addAndGet(TimeUnit.DAYS.toMillis(1));
                file.flush();
            }
            assertEquals(RacingStats.DAYS, file.report().days().size());
            assertEquals(next, file.report().days().getLast());
        }
        clock.addAndGet(TimeUnit.DAYS.toMillis(RacingStats.DAYS));
        try (var file = new RacingStatsFile(dir, clock::get)) {
            assertEquals(1, file.report().days().size());
            assertEquals(0, file.report().days().getFirst().estimatedPlayers());
        }
    }

    @Test
    void syntacticallyValidButIncompleteHistoryIsNeverServedOrOverwritten(@TempDir Path dir) throws Exception {
        var mapper = new ObjectMapper();
        var checkpoint = new RacingStats(() -> NOON).checkpoint();
        checkpoint.days().getFirst().totals().remove(JOINS);
        Path path = dir.resolve("racing-stats.json");
        byte[] incomplete = mapper.writeValueAsBytes(checkpoint);
        Files.write(path, incomplete);
        try (var file = new RacingStatsFile(dir, () -> NOON)) {
            assertEquals("memory-only", file.report().persistence());
            assertTrue(RacingStatsMain.format(file.report()).contains("No resolved entries"));
        }
        assertArrayEquals(incomplete, Files.readAllBytes(path));
    }

    @Test
    void badHistoryAndWriteFailuresLeaveTheServerUsable(@TempDir Path dir) throws Exception {
        Path path = dir.resolve("racing-stats.json");
        Files.writeString(path, "truncated");
        try (var server = MasterServer.start(TestMasterServer.testConfig(), dir)) {
            assertEquals("memory-only", server.stats().persistence());
        }
        assertEquals("truncated", Files.readString(path));
        Path later = dir.resolve("later");
        try (var file = new RacingStatsFile(later, () -> NOON)) {
            file.stats().count(TRANSPORT_ERROR);
            file.flush();
            assertEquals("write-failed", file.report().persistence());
            Files.createDirectories(later);
            file.flush();
            assertEquals("ok", file.report().persistence());
        }
        try (var file = new RacingStatsFile(later, () -> NOON)) {
            assertEquals(1, file.report().days().getFirst().totals().get(TRANSPORT_ERROR));
        }
    }

    @Test
    void authenticatedReadOnlyCommandCountsMismatchWithoutLeakingIdentity(@TempDir Path dir) throws Exception {
        var room = new OfficialRoomConfig("test", "Room", "s1", java.util.List.of("s1:0:0"),
                16, 5, OfficialRoomConfig.NextTrack.ROTATION, "0.8:afc7");
        var config = TestMasterServer.testConfig().withOfficialRooms(java.util.List.of(room));
        var id = PlayerIdentity.loadOrCreate(dir.resolve("player"));
        try (var server = MasterServer.start(config, dir, () -> NOON);
             var http = HttpClient.newHttpClient();
             var client = MasterClient.connect("ws://127.0.0.1:" + server.port() + "/master",
                     id, "UNIQUE-NAME", "other:1234", null).get(10, TimeUnit.SECONDS)) {
            assertThrows(ExecutionException.class, () -> client.requestJoin(room.roomId()).get(10, TimeUnit.SECONDS));
            var uri = URI.create("http://127.0.0.1:" + server.adminPort() + "/admin/stats");
            var request = HttpRequest.newBuilder(uri);
            assertEquals(401, http.send(request.GET().build(), HttpResponse.BodyHandlers.discarding()).statusCode());
            request.header("Authorization", "Bearer " + config.adminToken());
            assertEquals(405, http.send(request.POST(HttpRequest.BodyPublishers.noBody()).build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode());
            assertEquals(404, http.send(request.uri(URI.create(uri + "/anything")).GET().build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode());
            assertEquals(400, http.send(request.uri(URI.create(uri + "?format=raw")).GET().build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode());
            var response = http.send(request.uri(uri).GET().build(), HttpResponse.BodyHandlers.discarding());
            assertEquals("no-store", response.headers().firstValue("Cache-Control").orElseThrow());

            Path yaml = dir.resolve("master.yaml");
            Files.writeString(yaml, "adminPort: " + server.adminPort() + "\nadminTokenFile: admin.secret\n");
            Files.writeString(dir.resolve("admin.secret"), config.adminToken());
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            PrintStream out = new PrintStream(output);
            assertEquals(0, RacingStatsMain.run(new String[]{"--config", yaml.toString()}, out, out));
            assertTrue(output.toString().contains("build or ROM mismatch 1"));
            assertTrue(output.toString().contains("0 players in 0 rooms"));
            output.reset();
            assertEquals(0, RacingStatsMain.run(new String[]{"--config", yaml.toString(), "--json"}, out, out));
            var json = new ObjectMapper().readTree(output.toString());
            assertEquals(1, json.at("/days/0/totals/BUILD_OR_ROM_MISMATCH").intValue());
            assertEquals(1, json.at("/days/0/totals/MASTER_ADMISSIONS").intValue());
            assertEquals(0, json.at("/days/0/totals/JOINS").intValue());
            assertFalse(output.toString().contains("UNIQUE-NAME"));
            assertFalse(output.toString().contains(config.adminToken()));
            assertFalse(output.toString().contains(id.fingerprint()));
            assertEquals(2, RacingStatsMain.run(new String[]{}, out, out));
            Files.writeString(dir.resolve("admin.secret"), "wrong");
            assertEquals(1, RacingStatsMain.run(new String[]{"--config", yaml.toString()}, out, out));
        }
        assertFalse(Files.exists(dir.resolve("admin-audit.jsonl")));
        String saved = Files.readString(dir.resolve("racing-stats.json"));
        assertFalse(saved.contains(id.fingerprint()));
        assertFalse(saved.contains("UNIQUE-NAME"));
        try (var server = MasterServer.start(config, dir, () -> NOON)) {
            assertEquals(1, server.stats().days().getFirst().totals().get(BUILD_OR_ROM_MISMATCH));
        }
    }
}

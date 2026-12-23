package openggf.racing.server.master;

import com.openggf.mods.run.DeterminismFingerprint;
import openggf.timeattack.mp.OfficialRooms;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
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

/** Official rooms on a real master: configuration, supervision, restarts and the operator command. */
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
    void determinismFingerprintMustHaveTheShapePlayersReport(@TempDir Path dir) throws Exception {
        // DeterminismFingerprint is what players report and 'racing-server fingerprint' prints:
        // every readable ROM's fingerprint, release or prerelease build, opens a room.
        for (int checksum = 1; checksum <= 0xFFFF; checksum++) {
            room(new DeterminismFingerprint("0.8.0", checksum).asString());
        }
        for (String version : List.of("0.8.prerelease-99887ce01", "0.8.prerelease-99887ce01-dirty", "dev")) {
            for (int checksum : new int[] {1, 0xf, 0x10, 0xfff, 0x1000, 0xafc7, 0xd951, 0x98af, 0xffff}) {
                room(new DeterminismFingerprint(version, checksum).asString());
            }
        }

        // Anything else would start the master and then refuse every player.
        List<String> refused = List.of(
                "0.8.0:xxxx",                                   // a placeholder
                "regenerate at cutover (S1, checksum afc7)",    // the launch template's placeholder
                "0.8.0:0",                                      // a player whose ROM checksum failed
                "0.8.0:0afc",                                   // the engine never pads the checksum
                "0.8.0:AFC7",                                   // nor writes it in capitals
                "0.8.0:afc71",                                  // a checksum is 16 bits
                "0.8.0:afc7:1", "0.8.0", ":afc7", "0.8.0 :afc7", "0.8.0:afc7 ", "afc7");
        for (String fingerprint : refused) {
            IllegalArgumentException invalid = assertThrows(IllegalArgumentException.class,
                    () -> room(fingerprint), fingerprint);
            assertTrue(invalid.getMessage().contains("racing-server fingerprint"), invalid.getMessage());
        }
        assertFalse(assertThrows(IllegalArgumentException.class, () -> room("0.8.0:xxxx")).getMessage()
                .contains("xxxx"), "the message never echoes the value");

        // The 0.8 launch template stops the master at start until each value is regenerated, and
        // opens once each room has its game's fingerprint (racing/deploy/README.md, cutover step 3).
        String template = Files.readString(Path.of("racing/deploy/amp-production/official-rooms.launch.yaml"));
        Files.writeString(dir.resolve("official-rooms.yaml"), template);
        Path yaml = write(dir, "officialRoomsFile: official-rooms.yaml\n");
        IOException unedited = assertThrows(IOException.class, () -> MasterConfig.load(yaml));
        assertTrue(unedited.getMessage().contains("entry 1: official room s1-rotation: determinismFingerprint"),
                unedited.getMessage());
        String regenerated = template.replaceAll("\"regenerate at cutover \\(S1[^\"]*\"", "\"0.8.0:afc7\"")
                .replaceAll("\"regenerate at cutover \\(S2[^\"]*\"", "\"0.8.0:d951\"")
                .replaceAll("\"regenerate at cutover \\(S3K[^\"]*\"", "\"0.8.0:98af\"");
        Files.writeString(dir.resolve("official-rooms.yaml"), regenerated);
        List<OfficialRoomConfig> launch = MasterConfig.load(yaml).officialRooms();
        assertEquals(List.of("s1-rotation", "s2-rotation", "s3k-rotation"),
                launch.stream().map(OfficialRoomConfig::id).toList());
        assertEquals(List.of(256, 256, 256), launch.stream().map(OfficialRoomConfig::maxPlayers).toList(),
                "0.8 launches with 256-player rooms");
    }

    private static OfficialRoomConfig room(String fingerprint) {
        return new OfficialRoomConfig("s1-rotation", "Sonic 1 Act Rotation", "s1", List.of("s1:0:0"), 16, 5,
                OfficialRoomConfig.NextTrack.ROTATION, fingerprint);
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

        Path config = operatorConfig(dir.resolve("operator"));
        StringBuilder output = new StringBuilder();
        assertEquals(2, officialRooms(config, output, "close", "--id", "s2-classics"), output.toString());
        assertTrue(output.toString().contains("Missing --reason"), output.toString());
        assertEquals(1, officialRooms(config, output, "close", "--id", "nope", "--reason", "test"));
        assertTrue(output.toString().contains("Refused (404)"), output.toString());
        assertEquals(0, officialRooms(config, output, "close", "--id", "s2-classics",
                "--reason", "maintenance"), output.toString());
        assertTrue(server.relays().find(S2.roomId()).isEmpty());
        controlled.advance(OfficialRoomDirector.MAX_REOPEN_DELAY_MILLIS);
        Thread.sleep(1_500);
        OfficialRoomDirector.Status closed = onBroker(() -> server.officialRooms().status().getFirst());
        assertTrue(closed.closedByAdmin());
        assertFalse(closed.open(), "an operator's close outlasts the reopen delay");
        assertEquals(0, officialRooms(config, output, "list"), output.toString());
        assertTrue(output.toString().contains("\"closedByAdmin\" : true"), output.toString());
        assertFalse(output.toString().contains("secret-admin-token"), "the command never prints the token");

        assertEquals(0, officialRooms(config, output, "reopen", "--id", "s2-classics", "--reason", "done"),
                output.toString());
        awaitStatus(OfficialRoomDirector.Status::open);
        String audit = Files.readString(dir.resolve("admin-audit.jsonl"));
        assertTrue(audit.contains("official-room:close") && audit.contains("maintenance")
                && audit.contains("official-room:reopen"));
    }

    /** The operator's view: the admin port and token come from a master YAML, as on the host. */
    private Path operatorConfig(Path dir) throws IOException {
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("operator-admin.secret"), "secret-admin-token\n");
        Path config = dir.resolve("operator.yaml");
        Files.writeString(config, "adminPort: " + server.adminPort()
                + "\nadminTokenFile: operator-admin.secret\n");
        return config;
    }

    private static int officialRooms(Path config, StringBuilder output, String... command) {
        var out = new java.io.ByteArrayOutputStream();
        var err = new java.io.ByteArrayOutputStream();
        String[] args = new String[command.length + 2];
        args[0] = "--config";
        args[1] = config.toString();
        System.arraycopy(command, 0, args, 2, command.length);
        int status = OfficialRoomsMain.run(args, new java.io.PrintStream(out, true),
                new java.io.PrintStream(err, true));
        output.setLength(0);
        output.append(out).append(err);
        return status;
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

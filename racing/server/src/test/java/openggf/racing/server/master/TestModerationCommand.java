package openggf.racing.server.master;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.net.client.MasterClient;
import com.openggf.net.identity.PlayerIdentity;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import openggf.racing.server.verifier.AttemptReplayHarness;
import openggf.timeattack.AttemptInputRecording;
import openggf.timeattack.AttemptStartDescriptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The moderator's view of failed verification checks on a real master: the {@code moderation}
 * command lists items, clears or confirms them and lifts bans through the admin listener, every
 * decision lands in the audit log, and the outcome survives a restart.
 */
@Timeout(60)
class TestModerationCommand {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String PLAYER = "ab".repeat(32);
    private static final String WORKER = "cd".repeat(32);
    private static final String OTHER_WORKER = "ef".repeat(32);
    private MasterServer server;

    @AfterEach
    void tearDown() {
        if (server != null) server.close();
    }

    @Test
    void moderatorsListDecideAndLiftBansAcrossRestarts(@TempDir Path dir) throws Exception {
        server = MasterServer.start(TestMasterServer.testConfig(), dir);
        int established = onBroker(() -> {
            server.establishForTest(PLAYER);
            return server.cleanRoundsForTest(PLAYER);
        });
        assertTrue(established > 0);

        // One failed check: an open item, no soft ban, clean rounds untouched.
        run(() -> server.failCheckForTest(job(1), WORKER));
        assertFalse(onBroker(() -> server.isSoftBanned(PLAYER)));
        assertEquals(established, onBroker(() -> server.cleanRoundsForTest(PLAYER)));
        // The second inside the window soft-bans and holds the clean rounds.
        run(() -> server.failCheckForTest(job(2), OTHER_WORKER));
        assertTrue(onBroker(() -> server.isSoftBanned(PLAYER)));
        assertEquals(0, onBroker(() -> server.cleanRoundsForTest(PLAYER)));

        server = restart(dir);
        assertTrue(onBroker(() -> server.isSoftBanned(PLAYER)), "the soft ban survives a restart");
        Path config = operatorConfig(dir.resolve("operator"));
        StringBuilder output = new StringBuilder();
        assertEquals(0, moderation(config, output, "list"), output.toString());
        assertTrue(output.toString().contains("\"jobId\" : \"vj-1\"")
                && output.toString().contains("\"jobId\" : \"vj-2\"")
                && output.toString().contains("\"active\" : true"), output.toString());
        assertHistory(config, List.of("vj-1"), List.of(PLAYER), "list", "--worker", WORKER);
        assertEquals(1, moderation(config, output, "list", "--worker", "nope"));
        assertTrue(output.toString().contains("Refused (400)"), output.toString());
        assertEquals(0, moderation(config, output, "bans"), output.toString());
        assertEquals(2, JSON.readTree(output.toString()).at("/softBans/0/triggerItem").asLong());

        // Clearing one item keeps the soft ban; clearing the last lifts it and restores rounds.
        assertEquals(2, moderation(config, output, "decide", "--item", "1", "--outcome", "clear",
                "--by", "mod-a"), "a decision without a reason is a usage error");
        assertEquals(1, moderation(config, output, "decide", "--item", "1", "--outcome", "maybe",
                "--by", "mod-a", "--reason", "x"));
        assertTrue(output.toString().contains("Refused (400)"), output.toString());
        assertEquals(1, moderation(config, output, "decide", "--item", "99", "--outcome", "clear",
                "--by", "mod-a", "--reason", "x"));
        assertTrue(output.toString().contains("Refused (404)"), output.toString());
        assertFalse(Files.exists(dir.resolve("admin-audit.jsonl")));
        assertEquals(0, moderation(config, output, "decide", "--item", "1", "--outcome", "clear",
                "--by", "mod-a", "--reason", "desync on a known-bad track"), output.toString());
        assertTrue(output.toString().contains("1 open item(s) left"), output.toString());
        assertTrue(onBroker(() -> server.isSoftBanned(PLAYER)));
        assertEquals(1, moderation(config, output, "decide", "--item", "1", "--outcome", "clear",
                "--by", "mod-a", "--reason", "again"));
        assertTrue(output.toString().contains("Refused (409): moderation item already decided: clear"),
                output.toString());
        assertEquals(0, moderation(config, output, "decide", "--item", "2", "--outcome", "clear",
                "--by", "mod-a", "--reason", "same desync"), output.toString());
        assertTrue(output.toString().contains("soft ban lifted; restored " + established
                + " clean round(s)"), output.toString());
        assertFalse(onBroker(() -> server.isSoftBanned(PLAYER)));
        assertEquals(established, onBroker(() -> server.cleanRoundsForTest(PLAYER)));

        // A confirmed item bans; lifting the ban restores the tier.
        run(() -> server.failCheckForTest(job(3), WORKER));
        assertEquals(0, moderation(config, output, "decide", "--item", "3", "--outcome",
                "CONFIRM", "--by", "mod-b", "--reason", "edited inputs"), output.toString());
        assertTrue(output.toString().contains("identity banned"), output.toString());
        assertEquals(TrustLadder.Tier.SANCTIONED, onBroker(() -> server.tierOf(PLAYER)));
        assertEquals(0, onBroker(() -> server.cleanRoundsForTest(PLAYER)));

        server = restart(dir);
        assertEquals(TrustLadder.Tier.SANCTIONED, onBroker(() -> server.tierOf(PLAYER)),
                "the ban survives a restart");
        config = operatorConfig(dir.resolve("operator"));
        assertEquals(0, moderation(config, output, "bans"), output.toString());
        var active = JSON.readTree(output.toString());
        assertTrue(active.get("softBans").isEmpty());
        assertEquals(3, active.at("/bans/0/moderationItem").asLong());
        assertTrue(active.at("/bans/0/expiresAt").isNull());
        assertEquals(0, moderation(config, output, "lift-ban", "--fingerprint", PLAYER,
                "--by", "mod-c", "--reason", "appeal upheld"), output.toString());
        assertTrue(output.toString().contains("lifted 1 ban(s); restored " + established
                + " clean round(s); tier ESTABLISHED"), output.toString());
        assertEquals(1, moderation(config, output, "lift-ban", "--fingerprint", PLAYER,
                "--by", "mod-c", "--reason", "again"));
        assertTrue(output.toString().contains("Refused (404)"), output.toString());

        server = restart(dir);
        assertEquals(TrustLadder.Tier.ESTABLISHED, onBroker(() -> server.tierOf(PLAYER)));
        assertEquals(established, onBroker(() -> server.cleanRoundsForTest(PLAYER)));
        String audit = Files.readString(dir.resolve("admin-audit.jsonl"));
        assertEquals(2, count(audit, "moderation:clear"), audit);
        assertEquals(1, count(audit, "moderation:confirm"), audit);
        assertEquals(1, count(audit, "moderation:lift-ban"), audit);
        assertTrue(audit.contains("appeal upheld") && audit.contains("mod-b"), audit);
        assertFalse(audit.contains("secret-admin-token"));
    }

    @Test
    void workerFiltersOnlyItemsAndIdentityFiltersBothHistories(@TempDir Path dir) throws Exception {
        server = MasterServer.start(TestMasterServer.testConfig(), dir);
        String other = "01".repeat(32);
        run(() -> {
            server.failCheckForTest(job(1), WORKER);
            server.failCheckForTest(job(other, 2), WORKER);
            server.failCheckForTest(job(3), OTHER_WORKER);
            server.failCheckForTest(job(other, 4), WORKER);
        });
        Path config = operatorConfig(dir.resolve("operator"));
        assertHistory(config, List.of("vj-1", "vj-2", "vj-3", "vj-4"),
                List.of(PLAYER, other), "list");
        assertHistory(config, List.of("vj-3"), List.of(PLAYER, other),
                "list", "--worker", OTHER_WORKER);
        assertHistory(config, List.of("vj-1", "vj-3"), List.of(PLAYER),
                "list", "--fingerprint", PLAYER);
        assertHistory(config, List.of("vj-1"), List.of(PLAYER),
                "list", "--fingerprint", PLAYER, "--worker", WORKER);
        assertHistory(config, List.of(), List.of(other),
                "list", "--fingerprint", other, "--worker", OTHER_WORKER);
        assertHistory(config, List.of(), List.of(), "list", "--fingerprint", "00".repeat(32));
        StringBuilder output = new StringBuilder();
        assertEquals(0, moderation(config, output, "bans", "--fingerprint", other, "--status", "all"));
        var history = JSON.readTree(output.toString());
        assertEquals(List.of(other), history.required("softBans").findValuesAsText("fingerprint"));
        assertTrue(history.required("bans").isEmpty());
    }

    private static void assertHistory(Path config, List<String> jobs, List<String> bans,
                                      String... command) throws IOException {
        StringBuilder output = new StringBuilder();
        assertEquals(0, moderation(config, output, command), output.toString());
        var result = JSON.readTree(output.toString());
        assertEquals(jobs, result.required("items").findValuesAsText("jobId"));
        assertEquals(bans, result.required("softBans").findValuesAsText("fingerprint"));
    }

    @Test
    void failedAuditLeavesTheItemOpen(@TempDir Path dir) throws Exception {
        server = MasterServer.start(TestMasterServer.testConfig(), dir);
        run(() -> server.failCheckForTest(job(1), WORKER));
        Files.createDirectory(dir.resolve("admin-audit.jsonl"));
        Path config = operatorConfig(dir.resolve("operator"));
        StringBuilder output = new StringBuilder();
        assertEquals(1, moderation(config, output, "decide", "--item", "1", "--outcome", "clear",
                "--by", "mod-a", "--reason", "known desync"));
        assertTrue(output.toString().contains("Refused (500)"), output.toString());
        assertTrue(onBroker(() -> server.moderationItem(1).orElseThrow().open()));
    }

    @Test
    void namedManualBanAndLookupWorkWithoutAVerifierAndKeepHistory(@TempDir Path dir) throws Exception {
        AtomicLong now = new AtomicLong(System.currentTimeMillis());
        server = MasterServer.start(TestMasterServer.testConfig(), dir, now::get);
        Path config = operatorConfig(dir.resolve("operator"));
        StringBuilder output = new StringBuilder();
        var identity = PlayerIdentity.loadOrCreate(dir.resolve("player"));
        String key = identity.fingerprint();
        try (var client = MasterClient.connect("ws://127.0.0.1:" + server.port() + "/master",
                identity, "PLAYER", "0.8:cafe", null).get(15, TimeUnit.SECONDS)) {
            assertEquals(0, moderation(config, output, "lookup", "--name", "player"));
            assertEquals(key, JSON.readTree(output.toString()).at("/players/0/fingerprint").asText());
            for (String bad : new String[]{"0h", "-1d", "typo"}) {
                assertEquals(1, moderation(config, output, "ban", "--fingerprint", key, "--by", "mod",
                        "--reason", "test", "--duration", bad));
            }
            assertFalse(onBroker(() -> server.hasActiveBan(key)));
            assertEquals(0, moderation(config, output, "ban", "--fingerprint", key, "--by", "mod",
                    "--reason", "abuse report", "--duration", "2h"), output.toString());
            assertTrue(onBroker(() -> server.hasActiveBan(key)));
            assertEquals(1, moderation(config, output, "ban", "--fingerprint", key, "--by", "mod",
                    "--reason", "repeat", "--duration", "permanent"));
            assertTrue(output.toString().contains("409"));
        }
        assertEquals(0, moderation(config, output, "bans", "--fingerprint", PLAYER));
        assertTrue(JSON.readTree(output.toString()).get("bans").isEmpty());
        assertEquals(0, moderation(config, output, "bans", "--fingerprint", key));
        var ban = JSON.readTree(output.toString()).at("/bans/0");
        assertEquals("PLAYER", ban.get("displayName").asText());
        assertEquals("active", ban.get("status").asText());
        assertTrue(ban.get("moderationItem").isNull());
        assertFalse(ban.get("recordingAvailable").asBoolean());
        assertEquals("moderator:mod", ban.get("issuer").asText());
        now.addAndGet(TimeUnit.HOURS.toMillis(2));
        assertEquals(0, moderation(config, output, "bans"));
        assertTrue(JSON.readTree(output.toString()).get("bans").isEmpty());
        assertEquals(0, moderation(config, output, "ban", "--fingerprint", key, "--by", "mod",
                "--reason", "another report", "--duration", "permanent"));
        assertEquals(0, moderation(config, output, "lift-ban", "--fingerprint", key,
                "--by", "appeals", "--reason", "mistaken identity"));
        assertEquals(0, moderation(config, output, "bans", "--status", "all"));
        var history = JSON.readTree(output.toString()).get("bans");
        assertEquals(2, history.size());
        assertEquals("lifted", history.get(0).get("status").asText());
        assertEquals("mistaken identity", history.get(0).get("liftReason").asText());
        assertEquals("expired", history.get(1).get("status").asText());
        assertEquals(0, moderation(config, output, "bans", "--status", "all", "--fingerprint", key));
        assertEquals(history, JSON.readTree(output.toString()).get("bans"));
        String audit = Files.readString(dir.resolve("admin-audit.jsonl"));
        assertEquals(2, count(audit, "moderation:ban"));
        assertTrue(audit.contains("abuse report") && audit.contains("2h"));
    }

    @Test
    void exportUsesOnlyTheChosenItemsOriginalClaimAndIntactUpload(@TempDir Path dir) throws Exception {
        server = MasterServer.start(TestMasterServer.testConfig(), dir);
        var input = new AttemptInputRecording(new AttemptStartDescriptor("s3k", 0, 0, "sonic", "0.8:cafe"));
        input.appendFrame(8, false);
        String hash = HexFormat.of().formatHex(input.sha256());
        var job = new VerificationJobQueue.Job("chosen", "race", 0, PLAYER, "race#2#4",
                "0.8:cafe", "s3k:0:0", "sonic", 60, 0, 60, hash, "de".repeat(32), true, 10);
        server.recordingBlobs().put(hash, input.encode());
        run(() -> {
            server.failCheckForTest(job, WORKER);
            server.failCheckForTest(job(2), OTHER_WORKER);
        });
        server = restart(dir);
        Path config = operatorConfig(dir.resolve("operator"));
        StringBuilder output = new StringBuilder();
        assertEquals(0, moderation(config, output, "list"));
        var items = JSON.readTree(output.toString()).get("items");
        assertTrue(items.get(0).get("recordingAvailable").asBoolean());
        assertFalse(items.get(1).get("recordingAvailable").asBoolean());
        assertEquals(0, moderation(config, output, "decide", "--item", "1", "--outcome", "confirm",
                "--by", "mod", "--reason", "reviewed"));
        assertEquals(0, moderation(config, output, "bans"));
        assertTrue(JSON.readTree(output.toString()).at("/bans/0/recordingAvailable").asBoolean());
        Path file = dir.resolve("case.json");
        String[] export = {"export", "--item", "1", "--out", file.toString(),
                "--by", "reviewer", "--reason", "appeal"};
        Path denied = dir.resolve("denied.yaml");
        Files.writeString(denied, "adminPort: " + server.adminPort() + "\nadminToken: wrong\n");
        assertEquals(1, moderation(denied, output, export));
        assertTrue(output.toString().contains("401"));
        assertFalse(Files.exists(file));
        assertEquals(0, moderation(config, output, export), output.toString());
        assertFalse(output.toString().contains(hash));
        var evidence = ModerationEvidence.read(file);
        assertEquals("CONFIRM", evidence.item().outcome());
        assertEquals(job, evidence.claim());
        assertArrayEquals(input.encode(), evidence.recording());
        if (Files.getFileStore(dir).supportsFileAttributeView("posix")) {
            assertEquals("rw-------", java.nio.file.attribute.PosixFilePermissions.toString(
                    Files.getPosixFilePermissions(file)));
        }
        var altered = JSON.readTree(file.toFile());
        ((com.fasterxml.jackson.databind.node.ObjectNode) altered.get("claim")).put("attemptRef", "other");
        Path broken = dir.resolve("altered.json");
        JSON.writeValue(broken.toFile(), altered);
        assertThrows(IOException.class, () -> ModerationEvidence.read(broken));
        assertEquals(1, moderation(config, output, export), "never overwrite an export");
        server.recordingBlobs().put(hash, new byte[]{0});
        export[4] = dir.resolve("other.json").toString();
        assertEquals(1, moderation(config, output, export));
        assertTrue(output.toString().contains("409"), output.toString());
        export[2] = "2";
        assertEquals(1, moderation(config, output, export));
        assertTrue(output.toString().contains("410"), output.toString());
        assertFalse(Files.exists(dir.resolve("other.json")));
        String audit = Files.readString(dir.resolve("admin-audit.jsonl"));
        assertEquals(1, count(audit, "moderation:export"));
        assertTrue(audit.contains("reviewer") && audit.contains(hash));
    }

    @Test
    void failedAuditStopsManualBanAndEvidenceRelease(@TempDir Path dir) throws Exception {
        server = MasterServer.start(TestMasterServer.testConfig(), dir);
        var input = new AttemptInputRecording(new AttemptStartDescriptor("s1", 0, 0, "sonic", "fp"));
        input.appendFrame(8, false);
        String hash = HexFormat.of().formatHex(input.sha256());
        server.recordingBlobs().put(hash, input.encode());
        run(() -> server.failCheckForTest(new VerificationJobQueue.Job("job", "room", 0,
                PLAYER, "room#1#0", "fp", "s1:0:0", "sonic", 60, 0, 60, hash,
                "de".repeat(32), true, 10), WORKER));
        Files.createDirectory(dir.resolve("admin-audit.jsonl"));
        Path config = operatorConfig(dir.resolve("operator"));
        var output = new StringBuilder();
        assertEquals(1, moderation(config, output, "ban", "--fingerprint", PLAYER,
                "--by", "mod", "--reason", "report", "--duration", "1h"));
        assertTrue(output.toString().contains("500"));
        assertFalse(onBroker(() -> server.hasActiveBan(PLAYER)));
        Path file = dir.resolve("protected.json");
        assertEquals(1, moderation(config, output, "export", "--item", "1", "--out", file.toString(),
                "--by", "mod", "--reason", "review"));
        assertTrue(output.toString().contains("500"));
        assertFalse(output.toString().contains(hash));
        assertFalse(Files.exists(file));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void offlineReviewNeedsNoMasterAndRejectsDamageOrMissingSwapDecisions(@TempDir Path dir) throws Exception {
        Path rom = Path.of(System.getProperty("sonic1.rom.path", "s1.gen"));
        String fp = AttemptReplayHarness.fingerprintForRom(rom);
        var input = new AttemptInputRecording(new AttemptStartDescriptor("s1", 0, 0, "sonic", fp));
        for (int i = 0; i < 45; i++) input.appendFrame(8, false);
        String hash = HexFormat.of().formatHex(input.sha256());
        var item = new IdentityStore.ModerationItemRecord(34, PLAYER, "room", "s1:0:0",
                "review", "room#1#0", hash, "FAIL_DIVERGENT", WORKER, 100, 0, null, null, null);
        var job = new VerificationJobQueue.Job("review", "room", 0, PLAYER, "room#1#0", fp, "s1:0:0",
                "sonic", 61, 1, 62, hash, "de".repeat(32), true, 10);
        Path file = dir.resolve("review.json");
        String[] replay = {"replay", "--file", file.toString(), "--rom", rom.toString()};
        var result = new ByteArrayOutputStream();
        var stream = new PrintStream(result);
        JSON.writeValue(file.toFile(), new ModerationEvidence(1, item, job, input.encode()));
        assertEquals(0, ModerationMain.run(replay, stream, stream), result.toString());
        assertTrue(result.toString().contains("Replayed 45 frames"));
        assertTrue(result.toString().contains("Local comparison FAIL_DIVERGENT"));
        Path existing = Files.writeString(dir.resolve("existing.mp4"), "untouched");
        assertEquals(1, ModerationMain.run(new String[]{"replay", "--file", file.toString(),
                "--rom", rom.toString(), "--video", existing.toString()}, stream, stream));
        assertEquals("untouched", Files.readString(existing));
        result.reset();
        JSON.writeValue(file.toFile(), new ModerationEvidence(1, item, null, input.encode()));
        assertEquals(0, ModerationMain.run(replay, stream, stream), result.toString());
        assertTrue(result.toString().contains("Playback only"));
        var other = new VerificationJobQueue.Job("review", "room", 0, PLAYER, "room#1#0", fp, "s1:0:0",
                "sonic", 61, 1, 62, hash, "de".repeat(32), true, 10, List.of(
                        new VerificationJobQueue.SwapReceipt(7, 1, 2, "FALLBACK", null)));
        JSON.writeValue(file.toFile(), new ModerationEvidence(1, item, other, input.encode()));
        assertEquals(1, ModerationMain.run(replay, stream, stream));
        assertTrue(result.toString().contains("matching host decisions"));
        Files.writeString(file, Files.readString(file).replace(hash, "0".repeat(64)));
        assertThrows(IOException.class, () -> ModerationEvidence.read(file));
        assertEquals(1, ModerationMain.run(replay, stream, stream));
    }

    @Test
    void usageErrorsNeverReachTheMaster(@TempDir Path dir) throws Exception {
        Path config = dir.resolve("unused.yaml");
        Files.writeString(config, "adminPort: 1\n");
        StringBuilder output = new StringBuilder();
        assertEquals(2, moderation(config, output, "ban"));
        assertEquals(2, moderation(config, output, "ban", "--name", "Player", "--duration",
                "7d", "--by", "moderator", "--reason", "report"));
        assertEquals(2, moderation(config, output, "export", "--item", "1", "--out", "file"));
        assertEquals(2, moderation(config, output, "bans", "--worker", WORKER));
        assertEquals(2, moderation(config, output, "list", "--everything", "yes"));
        assertEquals(2, moderation(config, output, "lift-ban", "--fingerprint", PLAYER,
                "--by", "mod"));
        assertTrue(output.toString().contains("usage: racing-server moderation"),
                output.toString());
    }

    private static VerificationJobQueue.Job job(int attempt) {
        return job(PLAYER, attempt);
    }

    private static VerificationJobQueue.Job job(String player, int attempt) {
        return new VerificationJobQueue.Job("vj-" + attempt, "official-s3k-classics", 0, player,
                "official-s3k-classics#1#" + attempt, "0.6:cafe", "s3k:0:0", "sonic", 100, 1,
                101, String.format("%064x", attempt), "ee".repeat(32), true,
                System.currentTimeMillis());
    }

    private MasterServer restart(Path dir) throws Exception {
        server.close();
        server = null;
        return MasterServer.start(TestMasterServer.testConfig(), dir);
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

    private static int moderation(Path config, StringBuilder output, String... command) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        String[] args = new String[command.length + 2];
        args[0] = "--config";
        args[1] = config.toString();
        System.arraycopy(command, 0, args, 2, command.length);
        int status = ModerationMain.run(args, new PrintStream(out, true),
                new PrintStream(err, true));
        output.setLength(0);
        output.append(out).append(err);
        assertFalse(output.toString().contains("secret-admin-token"),
                "the command never prints the admin token");
        return status;
    }

    private static int count(String text, String needle) {
        int count = 0;
        for (int at = text.indexOf(needle); at >= 0; at = text.indexOf(needle, at + 1)) count++;
        return count;
    }

    private void run(Runnable task) throws Exception {
        onBroker(() -> {
            task.run();
            return null;
        });
    }

    private <T> T onBroker(Supplier<T> query) throws Exception {
        CompletableFuture<T> result = new CompletableFuture<>();
        server.execute(() -> {
            try {
                result.complete(query.get());
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
            }
        });
        return result.get(5, TimeUnit.SECONDS);
    }
}

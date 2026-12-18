package openggf.racing.server.master;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The moderator's view of failed verification checks on a real master: the {@code moderation}
 * command lists items, clears or confirms them and lifts bans through the admin listener, every
 * decision lands in the audit log, and the outcome survives a restart.
 */
@Timeout(60)
class TestModerationCommand {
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
        assertEquals(0, moderation(config, output, "list", "--worker", WORKER), output.toString());
        assertTrue(output.toString().contains("vj-1") && !output.toString().contains("vj-2"),
                output.toString());
        assertEquals(0, moderation(config, output, "list", "--fingerprint", "00".repeat(32)));
        assertFalse(output.toString().contains("vj-1"), output.toString());
        assertEquals(1, moderation(config, output, "list", "--worker", "nope"));
        assertTrue(output.toString().contains("Refused (400)"), output.toString());

        // Clearing one item keeps the soft ban; clearing the last lifts it and restores rounds.
        assertEquals(2, moderation(config, output, "decide", "--item", "1", "--outcome", "clear",
                "--by", "mod-a"), "a decision without a reason is a usage error");
        assertEquals(1, moderation(config, output, "decide", "--item", "1", "--outcome", "maybe",
                "--by", "mod-a", "--reason", "x"));
        assertTrue(output.toString().contains("Refused (400)"), output.toString());
        assertEquals(1, moderation(config, output, "decide", "--item", "99", "--outcome", "clear",
                "--by", "mod-a", "--reason", "x"));
        assertTrue(output.toString().contains("Refused (404)"), output.toString());
        assertEquals(0, moderation(config, output, "decide", "--item", "1", "--outcome", "clear",
                "--by", "mod-a", "--reason", "desync on a known-bad track"), output.toString());
        assertTrue(output.toString().contains("1 open item(s) left"), output.toString());
        assertTrue(onBroker(() -> server.isSoftBanned(PLAYER)));
        assertEquals(1, moderation(config, output, "decide", "--item", "1", "--outcome", "clear",
                "--by", "mod-a", "--reason", "again"));
        assertTrue(output.toString().contains("Refused (409)"), output.toString());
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
    void usageErrorsNeverReachTheMaster(@TempDir Path dir) throws Exception {
        Path config = dir.resolve("unused.yaml");
        Files.writeString(config, "adminPort: 1\n");
        StringBuilder output = new StringBuilder();
        assertEquals(2, moderation(config, output, "ban"));
        assertEquals(2, moderation(config, output, "list", "--everything", "yes"));
        assertEquals(2, moderation(config, output, "lift-ban", "--fingerprint", PLAYER,
                "--by", "mod"));
        assertTrue(output.toString().contains("usage: racing-server moderation"),
                output.toString());
    }

    private static VerificationJobQueue.Job job(int attempt) {
        return new VerificationJobQueue.Job("vj-" + attempt, "official-s3k-classics", 0, PLAYER,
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

package openggf.racing.server.master;

import com.openggf.net.client.ClientHandshake;
import com.openggf.net.identity.PlayerIdentity;
import openggf.racing.protocol.ControlCodec;
import com.openggf.net.protocol.ControlMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(60)
public class TestMasterServer {
    private MasterServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.close();
        }
    }

    public static MasterConfig testConfig() {
        MasterConfig defaults = MasterConfig.defaults();
        return new MasterConfig(0, null, null, true, "ids.db", 0,
                "secret-admin-token", defaults.establishedAgeHours(),
                defaults.establishedCleanRounds(), defaults.trustedAgeDays(),
                defaults.trustedCleanRounds(), 8, 8, false,
                defaults.maxRoomsPerIdentity(), defaults.maxRoomsPerIp(),
                defaults.roomHeartbeatTimeoutSeconds(), defaults.browserPageSize(),
                defaults.identityGcInactiveDays(), defaults.newIdentityCacheSize(),
                defaults.newIdentityCacheTtlMinutes());
    }

    static final class Probe implements WebSocket.Listener {
        final BlockingQueue<String> texts = new LinkedBlockingQueue<>();
        private final StringBuilder partial = new StringBuilder();

        @Override
        public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
            partial.append(data);
            if (last) {
                texts.add(partial.toString());
                partial.setLength(0);
            }
            socket.request(1);
            return null;
        }
    }

    private ControlMessage await(Probe probe, Class<?> type) throws Exception {
        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            String text = probe.texts.poll(250, TimeUnit.MILLISECONDS);
            if (text != null) {
                ControlMessage message = ControlCodec.decode(text).message();
                if (type.isInstance(message)) {
                    return message;
                }
            }
        }
        throw new AssertionError("timed out waiting for " + type.getSimpleName());
    }

    @Test
    void maintenanceRunsAgainAfterATransientFailure() {
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        Runnable task = MasterServer.recurring(() -> {
            if (calls.incrementAndGet() == 1) throw new IllegalStateException("transient storage failure");
        });
        task.run();
        task.run();
        assertEquals(2, calls.get());
    }

    @Test
    void malformedSanctionsAreRefusedWithoutAnAuditRecord(@TempDir Path dir) throws Exception {
        server = MasterServer.start(testConfig(), dir);
        String id = PlayerIdentity.loadOrCreate(dir.resolve("player")).fingerprint();
        String request = """
                {"fingerprint":"%s","type":"BAN","reason":"invalid","durationHours":%s}
                """;
        var client = HttpClient.newHttpClient();
        var endpoint = URI.create("http://127.0.0.1:" + server.adminPort() + "/admin/sanction");
        org.junit.jupiter.api.Assertions.assertAll(
                List.of("null", request.formatted("abc", 1), request.formatted(id, -1), request.formatted(id, 0.5),
                        request.formatted(id, "0.00000000000000000001"), request.formatted(id, "1.00000000000000000001"))
                        .stream().<org.junit.jupiter.api.function.Executable>map(body -> () -> {
                            var response = client.send(HttpRequest.newBuilder(endpoint)
                                    .header("Authorization", "Bearer secret-admin-token")
                                    .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                                    HttpResponse.BodyHandlers.ofString());
                            assertEquals(400, response.statusCode(), body);
                        }));
        assertFalse(Files.exists(dir.resolve("admin-audit.jsonl")));
        try (SqliteIdentityStore store = new SqliteIdentityStore(dir.resolve("ids.db"))) {
            assertTrue(store.activeSanctions(id, System.currentTimeMillis()).isEmpty());
        }
    }

    @Test
    void healthIsAuthenticatedReadOnlyAndRejectsMutatingMethods(@TempDir Path dir)
            throws Exception {
        server = MasterServer.start(testConfig(), dir);
        URI health = URI.create("http://127.0.0.1:" + server.adminPort() + "/admin/health");
        try (HttpClient client = HttpClient.newHttpClient()) {
            assertEquals(401, client.send(HttpRequest.newBuilder(health).GET().build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode());
            HttpRequest.Builder authorized = HttpRequest.newBuilder(health)
                    .header("Authorization", "Bearer secret-admin-token");
            assertEquals(204, client.send(authorized.GET().build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode());
            assertEquals(405, client.send(authorized.POST(HttpRequest.BodyPublishers.noBody()).build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode());
        }
        assertFalse(Files.exists(dir.resolve("admin-audit.jsonl")),
                "readiness must not add audit records on every probe");
        Path config = dir.resolve("health.yaml");
        Path token = dir.resolve("admin.secret");
        Files.writeString(config, "adminPort: " + server.adminPort()
                + "\nadminTokenFile: admin.secret\n");
        Files.writeString(token, "secret-admin-token\n");
        assertEquals(0, MasterHealthCheckMain.check(new String[] {"--config", config.toString()}));
        Files.writeString(token, "wrong-token\n");
        assertEquals(1, MasterHealthCheckMain.check(new String[] {"--config", config.toString()}));
        Files.writeString(token, "secret-admin-token\n");
        server.close();
        assertEquals(1, MasterHealthCheckMain.check(new String[] {"--config", config.toString()}));
        assertEquals(1, MasterHealthCheckMain.check(new String[] {}));
    }

    @Test
    void browsesOverRealSocketWithIdentityPow(@TempDir Path dir) throws Exception {
        server = MasterServer.start(testConfig(), dir);
        // A refused attack-mode write must leave the ordinary single-challenge handshake intact.
        Files.createDirectory(dir.resolve("admin-audit.jsonl"));
        var rejected = HttpClient.newHttpClient().send(HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + server.adminPort() + "/admin/attack-mode"))
                .header("Authorization", "Bearer secret-admin-token")
                .POST(HttpRequest.BodyPublishers.ofString("{\"enabled\":true}")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(500, rejected.statusCode());
        PlayerIdentity identity = PlayerIdentity.loadOrCreate(dir.resolve("id"));
        ClientHandshake handshake = new ClientHandshake(identity, "A", "0.6:cafe", null,
                com.openggf.net.protocol.AuthenticationTranscript.Role.MASTER,
                () -> com.openggf.net.protocol.AuthenticationTranscript.LOCAL_PLAINTEXT);
        Probe probe = new Probe();
        WebSocket socket = HttpClient.newHttpClient().newWebSocketBuilder()
                .buildAsync(URI.create("ws://127.0.0.1:" + server.port() + "/master"), probe)
                .get(10, TimeUnit.SECONDS);
        socket.sendText(ControlCodec.encode(null, handshake.hello()), true).join();
        ControlMessage.Welcome welcome = (ControlMessage.Welcome) await(
                probe, ControlMessage.Welcome.class);
        socket.sendText(ControlCodec.encode(null, handshake.onWelcome(welcome)), true).join();
        ControlMessage.PowChallenge challenge = (ControlMessage.PowChallenge) await(
                probe, ControlMessage.PowChallenge.class);
        socket.sendText(ControlCodec.encode(null, new ControlMessage.PowSolution("IDENTITY",
                identity.creationPowNonce(challenge.difficultyBits()))), true).join();
        ControlMessage.JoinAccepted accepted = (ControlMessage.JoinAccepted) await(
                probe, ControlMessage.JoinAccepted.class);

        socket.sendText(ControlCodec.encode(accepted.sessionToken(),
                new ControlMessage.RoomListRequest(null, 0)), true).join();
        ControlMessage.RoomListResult list = (ControlMessage.RoomListResult) await(
                probe, ControlMessage.RoomListResult.class);
        assertTrue(list.rooms().isEmpty());
        socket.sendClose(WebSocket.NORMAL_CLOSURE, "done").join();
    }

    @Test
    void adminEndpointSanctionsAndRequiresAuthorization(@TempDir Path dir) throws Exception {
        server = MasterServer.start(testConfig(), dir);
        HttpClient client = HttpClient.newHttpClient();
        HttpResponse<String> unauthorized = client.send(HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + server.adminPort()
                                + "/admin/attack-mode"))
                        .POST(HttpRequest.BodyPublishers.ofString("{\"enabled\":true}"))
                        .build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(401, unauthorized.statusCode());

        HttpResponse<String> ok = client.send(HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + server.adminPort()
                                + "/admin/sanction"))
                        .header("Authorization", "Bearer secret-admin-token")
                        .POST(HttpRequest.BodyPublishers.ofString("""
                                {"fingerprint":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","type":"BAN","reason":"cheating","durationHours":0}
                                """))
                        .build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, ok.statusCode());
        assertTrue(java.nio.file.Files.readString(dir.resolve("admin-audit.jsonl"))
                .contains("cheating"));
    }

    private Path operatorConfig(Path dir) throws Exception {
        Path config = dir.resolve("operator.yaml");
        Files.writeString(dir.resolve("operator-admin.secret"), "secret-admin-token\n");
        Files.writeString(config, "adminPort: " + server.adminPort()
                + "\nadminTokenFile: operator-admin.secret\n");
        return config;
    }

    private static int hostAdmission(Path config, StringBuilder output, String... command) {
        var out = new java.io.ByteArrayOutputStream();
        var err = new java.io.ByteArrayOutputStream();
        String[] args = new String[command.length + 2];
        args[0] = "--config";
        args[1] = config.toString();
        System.arraycopy(command, 0, args, 2, command.length);
        int status = HostAdmissionMain.run(args, new java.io.PrintStream(out, true),
                new java.io.PrintStream(err, true));
        output.setLength(0);
        output.append(out).append(err);
        return status;
    }

    private com.openggf.net.client.MasterClient connectClient(PlayerIdentity identity)
            throws Exception {
        return com.openggf.net.client.MasterClient.connect(
                "ws://127.0.0.1:" + server.port() + "/master", identity, "HOST", "0.6:cafe", null)
                .get(15, TimeUnit.SECONDS);
    }

    private java.util.concurrent.CompletableFuture<ControlMessage.RoomCreated> createRelay(
            com.openggf.net.client.MasterClient client) {
        return client.createRoom(new ControlMessage.RoomDescriptor("First", "s3k", 0, 0,
                "OPEN", null, 8, false), "RELAY", 0, "0.6:cafe");
    }

    @Test
    void operatorHostAdmissionIsAuditedSurvivesRestartAndCanBeWithdrawn(@TempDir Path dir)
            throws Exception {
        server = MasterServer.start(testConfig(), dir);
        PlayerIdentity host = PlayerIdentity.loadOrCreate(dir.resolve("host"));
        String fingerprint = host.fingerprint();
        Path audit = dir.resolve("admin-audit.jsonl");
        URI grant = URI.create("http://127.0.0.1:" + server.adminPort()
                + "/admin/host-admission/grant");
        try (HttpClient client = HttpClient.newHttpClient()) {
            String body = "{\"fingerprint\":\"" + fingerprint + "\",\"identityCheck\":\"call\","
                    + "\"reason\":\"launch\"}";
            assertEquals(401, client.send(HttpRequest.newBuilder(grant)
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode());
            assertEquals(400, client.send(HttpRequest.newBuilder(grant)
                    .header("Authorization", "Bearer secret-admin-token")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode(),
                    "an admission names the operator who approved it");
        }
        Path config = operatorConfig(dir);
        StringBuilder output = new StringBuilder();
        assertEquals(1, hostAdmission(config, output, "withdraw", "--fingerprint", fingerprint,
                "--withdrawn-by", "Operator B", "--reason", "nothing to withdraw"));
        assertFalse(Files.exists(audit), "refused requests leave no audit record");

        assertEquals(0, hostAdmission(config, output, "grant", "--fingerprint", fingerprint,
                "--approved-by", "Operator A", "--identity-check", "fingerprint read back on a call",
                "--reason", "launch host"), output.toString());
        assertEquals(1, hostAdmission(config, output, "grant", "--fingerprint", fingerprint,
                "--approved-by", "Operator A", "--identity-check", "again", "--reason", "again"));
        assertTrue(output.toString().contains("already has an active host admission"), output.toString());
        List<String> granted = Files.readAllLines(audit);
        assertEquals(1, granted.size(), granted.toString());
        for (String field : List.of("\"action\":\"host-admission:grant\"", fingerprint,
                "Operator A", "fingerprint read back on a call", "launch host")) {
            assertTrue(granted.getFirst().contains(field), granted.getFirst());
        }

        server.close();
        server = MasterServer.start(testConfig(), dir);
        config = operatorConfig(dir);
        assertEquals(0, hostAdmission(config, output, "list"));
        assertTrue(output.toString().contains(fingerprint) && output.toString().contains("\"active\" : true"),
                output.toString());
        try (var client = connectClient(host)) {
            assertNotNull(createRelay(client).get(10, TimeUnit.SECONDS).roomId(),
                    "the admitted host creates the first room after a restart");
        }

        assertEquals(0, hostAdmission(config, output, "withdraw", "--fingerprint", fingerprint,
                "--withdrawn-by", "Operator B", "--reason", "ordinary hosts exist"), output.toString());
        assertTrue(Files.readString(audit).contains("\"action\":\"host-admission:withdraw\""));
        server.close();
        server = MasterServer.start(testConfig(), dir);
        try (var client = connectClient(host)) {
            var refused = assertThrows(java.util.concurrent.ExecutionException.class,
                    () -> createRelay(client).get(10, TimeUnit.SECONDS));
            assertTrue(String.valueOf(refused.getCause().getMessage())
                    .contains("new identities cannot create rooms"), refused.toString());
        }
    }

    @Test
    void operatorVerifierEnrollmentIsAuditedSurvivesRestartAndRevokesOneWorker(
            @TempDir Path dir) throws Exception {
        server = MasterServer.start(testConfig(), dir);
        PlayerIdentity worker = PlayerIdentity.loadOrCreate(dir.resolve("worker"));
        String fingerprint = worker.fingerprint();
        Path audit = dir.resolve("admin-audit.jsonl");
        Path config = operatorConfig(dir);
        StringBuilder output = new StringBuilder();

        assertEquals(2, verifierEnrollment(config, output, "enroll", "--fingerprint", fingerprint,
                "--enrolled-by", "Operator A", "--reason", "no operator named"));
        assertEquals(1, verifierEnrollment(config, output, "revoke", "--fingerprint", fingerprint,
                "--revoked-by", "Operator A", "--reason", "nothing to revoke"));
        assertFalse(Files.exists(audit), "refused requests leave no audit record");
        assertThrows(VerifierRegistry.NotEnrolledException.class, () -> onBroker(() ->
                server.verifiers().register(worker.publicKeyEncoded(), java.util.Set.of("fp"))));

        assertEquals(0, verifierEnrollment(config, output, "enroll", "--fingerprint", fingerprint,
                "--enrolled-by", "Operator A", "--operated-by", "pilot NAS",
                "--reason", "first worker"), output.toString());
        assertEquals(1, verifierEnrollment(config, output, "enroll", "--fingerprint", fingerprint,
                "--enrolled-by", "Operator A", "--operated-by", "pilot NAS", "--reason", "again"));
        assertTrue(output.toString().contains("already enrolled"), output.toString());

        server.close();
        server = MasterServer.start(testConfig(), dir);
        config = operatorConfig(dir);
        String jobId = onBroker(() -> {
            server.verifiers().register(worker.publicKeyEncoded(), java.util.Set.of("fp"));
            String id = server.verificationJobs().submit(new VerificationJobQueue.Job(null, "r", 1,
                    "player", "r#1#2", "fp", "s3k:0:0", "sonic", 100, 1, 101,
                    "aa", "bb", false, 0), Long.MAX_VALUE);
            server.verificationJobs().onRecordingUploaded("aa", "player");
            server.verificationJobs().lease(fingerprint, java.util.Set.of("fp")).orElseThrow();
            return id;
        });
        assertEquals(0, verifierEnrollment(config, output, "list"));
        assertTrue(output.toString().contains(fingerprint)
                && output.toString().contains("\"active\" : true")
                && output.toString().contains("\"registered\" : true")
                && output.toString().contains("pilot NAS"), output.toString());

        assertEquals(0, verifierEnrollment(config, output, "revoke", "--fingerprint", fingerprint,
                "--revoked-by", "Operator B", "--reason", "host decommissioned"), output.toString());
        assertTrue(output.toString().contains("returned 1 leased job"), output.toString());
        assertEquals(VerificationJobQueue.State.QUEUED,
                onBroker(() -> server.verificationJobs().stateOf(jobId)),
                "a revoked worker's lease returns to the queue at once");
        assertTrue(onBroker(() -> server.verifiers().registered(fingerprint)).isEmpty());
        String log = Files.readString(audit);
        for (String field : List.of("\"action\":\"verifier-enrollment:enroll\"",
                "\"action\":\"verifier-enrollment:revoke\"", "pilot NAS", "host decommissioned")) {
            assertTrue(log.contains(field), log);
        }

        server.close();
        server = MasterServer.start(testConfig(), dir);
        assertThrows(VerifierRegistry.NotEnrolledException.class, () -> onBroker(() ->
                server.verifiers().register(worker.publicKeyEncoded(), java.util.Set.of("fp"))),
                "revocation survives a restart");
    }

    private <T> T onBroker(java.util.concurrent.Callable<T> action) throws Exception {
        var result = new java.util.concurrent.CompletableFuture<T>();
        server.execute(() -> {
            try {
                result.complete(action.call());
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
            }
        });
        try {
            return result.get(10, TimeUnit.SECONDS);
        } catch (java.util.concurrent.ExecutionException failure) {
            if (failure.getCause() instanceof RuntimeException runtime) throw runtime;
            throw failure;
        }
    }

    private static int verifierEnrollment(Path config, StringBuilder output, String... command) {
        var out = new java.io.ByteArrayOutputStream();
        var err = new java.io.ByteArrayOutputStream();
        String[] args = new String[command.length + 2];
        args[0] = "--config";
        args[1] = config.toString();
        System.arraycopy(command, 0, args, 2, command.length);
        int status = VerifierEnrollmentMain.run(args, new java.io.PrintStream(out, true),
                new java.io.PrintStream(err, true));
        output.setLength(0);
        output.append(out).append(err);
        return status;
    }

    @Test
    void failedAdminAuditDoesNotCommitSanction(@TempDir Path dir) throws Exception {
        server = MasterServer.start(testConfig(), dir);
        Files.createDirectory(dir.resolve("admin-audit.jsonl"));
        PlayerIdentity player = PlayerIdentity.loadOrCreate(dir.resolve("player"));

        HttpResponse<String> result = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + server.adminPort()
                                + "/admin/sanction"))
                        .header("Authorization", "Bearer secret-admin-token")
                        .POST(HttpRequest.BodyPublishers.ofString("{\"fingerprint\":\""
                                + player.fingerprint() + "\",\"type\":\"BAN\","
                                + "\"reason\":\"audit-failure\",\"durationHours\":0}"))
                        .build(), HttpResponse.BodyHandlers.ofString());

        assertEquals(500, result.statusCode());
        try (SqliteIdentityStore store = new SqliteIdentityStore(dir.resolve("ids.db"))) {
            assertTrue(store.activeSanctions(player.fingerprint(), System.currentTimeMillis())
                    .isEmpty(), "an unaudited admin request must not sanction the player");
        }
    }

    @Test
    void adminTimeoutImmediatelyRevokesAnActiveSession(@TempDir Path dir) throws Exception {
        server = MasterServer.start(testConfig(), dir);
        PlayerIdentity identity = PlayerIdentity.loadOrCreate(dir.resolve("id"));
        ClientHandshake handshake = new ClientHandshake(identity, "A", "0.6:cafe", null,
                com.openggf.net.protocol.AuthenticationTranscript.Role.MASTER,
                () -> com.openggf.net.protocol.AuthenticationTranscript.LOCAL_PLAINTEXT);
        Probe probe = new Probe();
        WebSocket socket = HttpClient.newHttpClient().newWebSocketBuilder()
                .buildAsync(URI.create("ws://127.0.0.1:" + server.port() + "/master"), probe)
                .get(10, TimeUnit.SECONDS);
        socket.sendText(ControlCodec.encode(null, handshake.hello()), true).join();
        ControlMessage.Welcome welcome = (ControlMessage.Welcome) await(
                probe, ControlMessage.Welcome.class);
        socket.sendText(ControlCodec.encode(null, handshake.onWelcome(welcome)), true).join();
        ControlMessage.PowChallenge challenge = (ControlMessage.PowChallenge) await(
                probe, ControlMessage.PowChallenge.class);
        socket.sendText(ControlCodec.encode(null, new ControlMessage.PowSolution("IDENTITY",
                identity.creationPowNonce(challenge.difficultyBits()))), true).join();
        String token = ((ControlMessage.JoinAccepted) await(probe,
                ControlMessage.JoinAccepted.class)).sessionToken();

        HttpResponse<String> result = HttpClient.newHttpClient().send(HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + server.adminPort()
                                + "/admin/sanction"))
                        .header("Authorization", "Bearer secret-admin-token")
                        .POST(HttpRequest.BodyPublishers.ofString("{\"fingerprint\":\""
                                + identity.fingerprint() + "\",\"type\":\"TIMEOUT\","
                                + "\"reason\":\"spam\",\"durationHours\":1}"))
                        .build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, result.statusCode());
        assertTrue(server.broker().fingerprintForSessionToken(token).isEmpty());
    }
}

package openggf.racing.server.verifier;

import com.openggf.net.identity.PlayerIdentity;
import com.openggf.net.protocol.VerdictCodec;
import openggf.racing.server.master.MasterConfig;
import openggf.racing.server.master.MasterServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The verifier's HTTP transport against the real master routes over loopback. */
@Timeout(60)
class TestHttpMasterApiAgainstMaster {
    private static final String HASH = "0".repeat(64);
    private static final String ADMIN_TOKEN = "secret-admin-token";

    @TempDir Path dir;

    @Test
    void realMasterRefusesAVerdictForAJobItNoLongerHoldsAsConflict() throws Exception {
        try (MasterServer master = MasterServer.start(MasterConfig.load(yaml()),
                dir.resolve("master"))) {
            PlayerIdentity identity = PlayerIdentity.loadOrCreate(dir.resolve("worker"));
            HttpMasterApi api = new HttpMasterApi("http://127.0.0.1:" + master.port(),
                    "register-me", false, identity::sign);
            assertEquals(200, admin(master, "enroll", identity.fingerprint()).statusCode());
            api.register(identity.publicKeyEncoded(), Set.of("fp"));
            assertEquals(Optional.empty(), api.pollJobJson(), "an empty queue answers 204");
            api.heartbeat();

            // MasterHttpRoutes answers 409 for a job it no longer tracks, exactly as for a
            // voided or re-leased one (TestMasterHttpRoutes pins those paths); the worker
            // must see a refused verdict rather than a failed cycle.
            byte[] signature = identity.sign(VerdictCodec.canonicalBytes(
                    "vj-gone", "r#1#1", HASH, VerdictCodec.RESULT_PASS));
            assertFalse(api.postVerdict("vj-gone", VerdictCodec.RESULT_PASS, signature));
        }
    }

    @Test
    void realMasterAdmitsOnlyEnrolledWorkersAndRevocationStopsOneWorkerAlone()
            throws Exception {
        try (MasterServer master = MasterServer.start(MasterConfig.load(yaml()),
                dir.resolve("master"))) {
            String base = "http://127.0.0.1:" + master.port();
            PlayerIdentity first = PlayerIdentity.loadOrCreate(dir.resolve("first"));
            PlayerIdentity second = PlayerIdentity.loadOrCreate(dir.resolve("second"));
            HttpMasterApi firstApi = new HttpMasterApi(base, "register-me", false, first::sign);
            HttpMasterApi secondApi = new HttpMasterApi(base, "register-me", false, second::sign);

            // The shared registration token alone admits nobody.
            IllegalStateException refused = assertThrows(IllegalStateException.class,
                    () -> firstApi.register(first.publicKeyEncoded(), Set.of("fp")));
            assertTrue(refused.getMessage().contains(first.fingerprint()));

            assertEquals(200, admin(master, "enroll", first.fingerprint()).statusCode());
            assertEquals(200, admin(master, "enroll", second.fingerprint()).statusCode());
            assertEquals(409, admin(master, "enroll", first.fingerprint()).statusCode());
            firstApi.register(first.publicKeyEncoded(), Set.of("fp"));
            secondApi.register(second.publicKeyEncoded(), Set.of("fp"));

            assertEquals(200, admin(master, "revoke", first.fingerprint()).statusCode());
            assertThrows(IllegalStateException.class, firstApi::heartbeat,
                    "a revoked worker's token stops working at once");
            assertThrows(IllegalStateException.class, firstApi::pollJobJson,
                    "re-registration of a revoked key is refused");
            secondApi.heartbeat();
            assertEquals(Optional.empty(), secondApi.pollJobJson(),
                    "other workers keep running");
            assertEquals(404, admin(master, "revoke", first.fingerprint()).statusCode());
        }
    }

    private Path yaml() throws Exception {
        Path yaml = dir.resolve("master.yaml");
        Files.writeString(yaml, """
                port: 0
                adminPort: 0
                adminToken: %s
                plaintextForTest: true
                dbPath: ids.db
                verifierRegistrationToken: register-me
                """.formatted(ADMIN_TOKEN));
        return yaml;
    }

    private static HttpResponse<String> admin(MasterServer master, String action,
                                              String fingerprint) throws Exception {
        String body = "enroll".equals(action)
                ? "{\"fingerprint\":\"" + fingerprint + "\",\"enrolledBy\":\"test operator\","
                + "\"operatedBy\":\"test worker host\",\"reason\":\"pilot worker\"}"
                : "{\"fingerprint\":\"" + fingerprint + "\",\"revokedBy\":\"test operator\","
                + "\"reason\":\"credential rotation\"}";
        try (HttpClient http = HttpClient.newHttpClient()) {
            return http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"
                                    + master.adminPort() + "/admin/verifier-enrollment/" + action))
                            .header("Authorization", "Bearer " + ADMIN_TOKEN)
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                    HttpResponse.BodyHandlers.ofString());
        }
    }
}

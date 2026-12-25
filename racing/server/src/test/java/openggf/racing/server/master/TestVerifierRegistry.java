package openggf.racing.server.master;

import com.openggf.net.identity.PlayerIdentity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestVerifierRegistry {

    @Test
    void registerComputesWorkerIdAndIssuesToken(@TempDir Path dir) throws Exception {
        PlayerIdentity identity = PlayerIdentity.loadOrCreate(dir);
        VerifierRegistry registry = new VerifierRegistry(() -> 0, 100);
        VerifierRegistry.Worker worker = registry.register(
                identity.publicKeyEncoded(), Set.of("0.6:cafe"));
        assertEquals(identity.fingerprint(), worker.workerId());
        assertTrue(registry.authenticate(worker.workerId(), worker.workerToken()).isPresent());
        assertTrue(registry.authenticate(worker.workerId(), "wrong").isEmpty());
    }

    @Test
    void staleWorkerNotAvailableUntilReregister(@TempDir Path dir) throws Exception {
        long[] now = {0};
        PlayerIdentity identity = PlayerIdentity.loadOrCreate(dir);
        VerifierRegistry registry = new VerifierRegistry(() -> now[0], 10);
        VerifierRegistry.Worker worker = registry.register(
                identity.publicKeyEncoded(), Set.of("0.6:cafe"));
        assertTrue(registry.verifierAvailable("0.6:cafe"));
        now[0] = 11;
        assertFalse(registry.verifierAvailable("0.6:cafe"));
        assertTrue(registry.authenticate(worker.workerId(), worker.workerToken()).isEmpty());
        registry.register(identity.publicKeyEncoded(), Set.of("0.6:cafe"));
        assertTrue(registry.verifierAvailable("0.6:cafe"));
    }

    @Test
    void onlyEnrolledKeysRegisterAndRevocationIsPerWorker(@TempDir Path dir) throws Exception {
        PlayerIdentity first = PlayerIdentity.loadOrCreate(dir.resolve("first"));
        PlayerIdentity second = PlayerIdentity.loadOrCreate(dir.resolve("second"));
        java.util.Set<String> enrolled = new java.util.HashSet<>();
        VerifierRegistry registry = new VerifierRegistry(() -> 0, 100, enrolled::contains);

        assertThrows(VerifierRegistry.NotEnrolledException.class,
                () -> registry.register(first.publicKeyEncoded(), Set.of("0.6:cafe")));
        assertFalse(registry.verifierAvailable("0.6:cafe"));

        enrolled.add(first.fingerprint());
        enrolled.add(second.fingerprint());
        VerifierRegistry.Worker a = registry.register(first.publicKeyEncoded(), Set.of("0.6:cafe"));
        VerifierRegistry.Worker b = registry.register(second.publicKeyEncoded(), Set.of("0.6:cafe"));

        assertTrue(registry.revoke(a.workerId()));
        assertTrue(registry.authenticate(a.workerId(), a.workerToken()).isEmpty());
        assertTrue(registry.authenticate(b.workerId(), b.workerToken()).isPresent());
        assertTrue(registry.verifierAvailable("0.6:cafe"), "the other worker stays available");

        enrolled.remove(first.fingerprint());
        assertThrows(VerifierRegistry.NotEnrolledException.class,
                () -> registry.register(first.publicKeyEncoded(), Set.of("0.6:cafe")),
                "a revoked key cannot simply register again");
        enrolled.add(first.fingerprint());
        VerifierRegistry.Worker again = registry.register(first.publicKeyEncoded(),
                Set.of("0.6:cafe"));
        assertFalse(again.workerToken().equals(a.workerToken()),
                "re-enrollment issues a new worker token");
    }

    @Test
    void enrollmentWithdrawnInTheStoreEndsTheSessionOnItsNextRequest(@TempDir Path dir)
            throws Exception {
        PlayerIdentity identity = PlayerIdentity.loadOrCreate(dir);
        java.util.Set<String> enrolled = new java.util.HashSet<>(Set.of(identity.fingerprint()));
        VerifierRegistry registry = new VerifierRegistry(() -> 0, 100, enrolled::contains);
        VerifierRegistry.Worker worker = registry.register(identity.publicKeyEncoded(),
                Set.of("0.6:cafe"));
        enrolled.clear();
        assertTrue(registry.authenticate(worker.workerId(), worker.workerToken()).isEmpty());
        assertFalse(registry.verifierAvailable("0.6:cafe"));
    }
}

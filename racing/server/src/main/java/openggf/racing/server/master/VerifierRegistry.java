package openggf.racing.server.master;

import com.openggf.net.identity.PlayerIdentity;

import java.security.SecureRandom;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * Broker-loop registry of authenticated verifier identities and capabilities.
 *
 * <p>Each worker is its own credential: an operator enrolls the fingerprint of the worker's
 * signing key, and only an enrolled key registers. Enrollment is checked again on every
 * authenticated request, so revoking it stops the worker even before {@link #revoke} runs.
 */
public final class VerifierRegistry {
    public record Worker(String workerId, byte[] publicKeyEncoded, String workerToken,
                         Set<String> fingerprints, long lastSeenMillis) {
        public Worker {
            publicKeyEncoded = Arrays.copyOf(publicKeyEncoded, publicKeyEncoded.length);
            fingerprints = Set.copyOf(fingerprints);
        }

        @Override
        public byte[] publicKeyEncoded() {
            return Arrays.copyOf(publicKeyEncoded, publicKeyEncoded.length);
        }
    }

    /** Registration by a key that has no active enrollment on this master. */
    public static final class NotEnrolledException extends RuntimeException {
        NotEnrolledException(String workerId) {
            super("verifier key " + workerId + " is not enrolled", null, false, false);
        }
    }

    private final LongSupplier clock;
    private final long staleAfterMillis;
    private final Predicate<String> enrolled;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Worker> workers = new LinkedHashMap<>();

    /** A registry that treats every key as enrolled: isolated tests and tools only. */
    public VerifierRegistry(LongSupplier clock, long staleAfterMillis) {
        this(clock, staleAfterMillis, workerId -> true);
    }

    /** {@code enrolled} answers whether a worker key fingerprint has an active enrollment. */
    public VerifierRegistry(LongSupplier clock, long staleAfterMillis,
                            Predicate<String> enrolled) {
        this.clock = clock;
        this.staleAfterMillis = staleAfterMillis;
        this.enrolled = java.util.Objects.requireNonNull(enrolled, "enrolled");
    }

    public boolean isEnrolled(String workerId) {
        return enrolled.test(workerId);
    }

    /** Registers an enrolled key; throws {@link NotEnrolledException} for any other key. */
    public Worker register(byte[] publicKeyEncoded, Set<String> fingerprints) {
        String workerId = PlayerIdentity.fingerprintOf(publicKeyEncoded);
        if (!enrolled.test(workerId)) {
            workers.remove(workerId);
            throw new NotEnrolledException(workerId);
        }
        Worker existing = workers.get(workerId);
        String token = existing == null ? newToken() : existing.workerToken();
        Worker worker = new Worker(workerId, publicKeyEncoded, token,
                fingerprints, clock.getAsLong());
        workers.put(workerId, worker);
        return worker;
    }

    public Optional<Worker> authenticate(String workerId, String workerToken) {
        Worker worker = workers.get(workerId);
        if (worker == null || !worker.workerToken().equals(workerToken)
                || stale(worker)) {
            return Optional.empty();
        }
        if (!enrolled.test(workerId)) {
            workers.remove(workerId);
            return Optional.empty();
        }
        Worker refreshed = new Worker(worker.workerId(), worker.publicKeyEncoded(),
                worker.workerToken(), worker.fingerprints(), clock.getAsLong());
        workers.put(workerId, refreshed);
        return Optional.of(refreshed);
    }

    /** The live registration of {@code workerId}, if any. */
    public Optional<Worker> registered(String workerId) {
        Worker worker = workers.get(workerId);
        return worker == null || stale(worker) ? Optional.empty() : Optional.of(worker);
    }

    /**
     * Drops a worker's registration so its token stops working at once. The caller also
     * returns the worker's leased jobs to the queue; see {@link VerificationJobQueue#releaseLeasesOf}.
     */
    public boolean revoke(String workerId) {
        return workers.remove(workerId) != null;
    }

    public boolean verifierAvailable(String determinismFingerprint) {
        return workers.values().stream().anyMatch(worker -> !stale(worker)
                && worker.fingerprints().contains(determinismFingerprint));
    }

    public int expireStale() {
        int before = workers.size();
        workers.values().removeIf(this::stale);
        return before - workers.size();
    }

    private boolean stale(Worker worker) {
        return clock.getAsLong() - worker.lastSeenMillis() > staleAfterMillis;
    }

    private String newToken() {
        byte[] bytes = new byte[16];
        random.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}

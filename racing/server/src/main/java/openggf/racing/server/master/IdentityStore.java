package openggf.racing.server.master;

import java.util.List;
import java.util.Optional;

/** Durable identity, trust, and sanction persistence seam. */
public interface IdentityStore extends AutoCloseable {
    record IdentityRecord(String fingerprint, long firstSeenMillis, long lastSeenMillis,
                          String displayName, String tier, int cleanRounds) {
    }

    record SanctionRecord(String fingerprint, String type, String reason, String issuer,
                          long issuedAtMillis, long expiryMillis) {
    }

    record VerdictRecord(String fingerprint, String attemptRef,
                         String inputRecordingHashHex, String result,
                         String verifierSignatureBase64, long timestampMillis) {
    }

    /**
     * An operator's audited admission of one identity as a room host. A record is active
     * while {@code withdrawnAtMillis} is zero; withdrawn records stay as history.
     */
    record HostAdmissionRecord(String fingerprint, String approvedBy, String identityCheck,
                               String reason, long grantedAtMillis, long withdrawnAtMillis,
                               String withdrawnBy, String withdrawalReason) {
        public boolean active() {
            return withdrawnAtMillis == 0;
        }
    }

    Optional<IdentityRecord> find(String fingerprint);

    void persistOnDurableEvent(String fingerprint, long firstSeenMillis, long nowMillis);

    void recordCleanRound(String fingerprint, long nowMillis);

    void resetCleanRounds(String fingerprint);

    void setDisplayName(String fingerprint, String displayName);

    void setTier(String fingerprint, String tier);

    void addSanction(SanctionRecord sanction);

    List<SanctionRecord> activeSanctions(String fingerprint, long nowMillis);

    void addVerdict(VerdictRecord verdict);

    List<VerdictRecord> verdictsFor(String fingerprint);

    int gcInactiveNewIdentities(long inactiveSinceMillis);

    /** Records an active admission; returns false when the identity already has one. */
    boolean addHostAdmission(HostAdmissionRecord admission);

    Optional<HostAdmissionRecord> activeHostAdmission(String fingerprint);

    /** Withdraws the active admission, keeping it as history; returns false when none is active. */
    boolean withdrawHostAdmission(String fingerprint, String withdrawnBy, String reason,
                                  long nowMillis);

    /** Every admission, active and withdrawn, oldest first. */
    List<HostAdmissionRecord> hostAdmissions();

    @Override
    void close();
}

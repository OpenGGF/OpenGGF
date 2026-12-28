package openggf.racing.server.master;

import java.util.List;
import java.util.Optional;

/** Durable identity, trust, and sanction persistence seam. */
public interface IdentityStore extends AutoCloseable {
    record IdentityRecord(String fingerprint, long firstSeenMillis, long lastSeenMillis,
                          String displayName, String tier, int cleanRounds) {
    }

    record SanctionRecord(String fingerprint, String type, String reason, String issuer,
                          long issuedAtMillis, long expiryMillis, Long moderationItem) {
        public SanctionRecord(String fingerprint, String type, String reason, String issuer,
                              long issuedAtMillis, long expiryMillis) {
            this(fingerprint, type, reason, issuer, issuedAtMillis, expiryMillis, null);
        }
    }

    /** A ban and any subsequent lift. Older and manual bans have no linked item. */
    record BanRecord(long id, SanctionRecord sanction, String displayName, String recordingHash,
                     long liftedAtMillis, String liftedBy, String liftReason) { }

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

    /**
     * An operator's audited enrollment of one verifier signing key, identified by its key
     * fingerprint. Only an enrolled key may register as a worker. A record is active while
     * {@code revokedAtMillis} is zero; revoked records stay as history.
     */
    record VerifierEnrollmentRecord(String workerId, String enrolledBy, String operatedBy,
                                    String reason, long enrolledAtMillis, long revokedAtMillis,
                                    String revokedBy, String revocationReason) {
        public boolean active() {
            return revokedAtMillis == 0;
        }
    }

    /**
     * One failed verification check waiting for, or given, a moderator's decision. The item is
     * open while {@code decidedAtMillis} is zero; a decision stamps it and the row stays as
     * history. {@code outcome} is {@code CLEAR} or {@code CONFIRM} once decided.
     */
    record ModerationItemRecord(long id, String fingerprint, String roomId, String trackKey,
                                String jobId, String attemptRef, String recordingHash,
                                String result, String workerId, long openedAtMillis,
                                long decidedAtMillis, String outcome, String decidedBy,
                                String decisionReason) {
        public boolean open() {
            return decidedAtMillis == 0;
        }
    }

    /**
     * A soft ban: the identity may connect and browse but not create, join or ready in a room.
     * It is active while {@code liftedAtMillis} is zero; lifting stamps the row.
     */
    record SoftBanRecord(long id, String fingerprint, long startedAtMillis, long triggerItemId,
                         long liftedAtMillis, String liftedBy, String liftReason) {
        public boolean active() {
            return liftedAtMillis == 0;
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

    /** Records an active enrollment; returns false when the key already has one. */
    boolean addVerifierEnrollment(VerifierEnrollmentRecord enrollment);

    Optional<VerifierEnrollmentRecord> activeVerifierEnrollment(String workerId);

    /** Revokes the active enrollment, keeping it as history; returns false when none is active. */
    boolean revokeVerifierEnrollment(String workerId, String revokedBy, String reason,
                                     long nowMillis);

    /** Every enrollment, active and revoked, oldest first. */
    List<VerifierEnrollmentRecord> verifierEnrollments();

    /**
     * Stamps every active BAN of {@code fingerprint} as lifted, keeping the sanction rows; a
     * lifted ban no longer counts as active. Returns how many bans were lifted.
     */
    int liftActiveBans(String fingerprint, String liftedBy, String reason, long nowMillis);

    /**
     * Moves the identity's clean rounds into an open hold for {@code cause}, leaving it with
     * none. Returns the rounds held; nothing is recorded when it had none.
     */
    int holdCleanRounds(String fingerprint, String cause, long nowMillis);

    /** Returns every open hold's rounds to the identity, stamping the holds; returns the total. */
    int releaseCleanRoundHolds(String fingerprint, String releasedBy, String reason,
                               long nowMillis);

    /** Records a review without a saved verifier claim. */
    default long openModerationItem(ModerationItemRecord item) {
        return openModerationItem(item, null);
    }

    /** Records a review and its original claim together, returning the review id. */
    long openModerationItem(ModerationItemRecord item, VerificationJobQueue.Job claim);

    Optional<ModerationItemRecord> moderationItem(long id);

    /** Every moderation item, open and decided, oldest first. */
    default List<ModerationItemRecord> moderationItems() {
        return moderationItems(null, null);
    }

    /** Open and decided items, oldest first. Each non-null filter must match exactly. */
    List<ModerationItemRecord> moderationItems(String fingerprint, String workerId);

    /** Open items of {@code fingerprint} opened at or after {@code sinceMillis}. */
    int openModerationItemsSince(String fingerprint, long sinceMillis);

    /** Stamps an open item with its decision; returns false when it was not open. */
    boolean decideModerationItem(long id, String outcome, String decidedBy, String reason,
                                 long nowMillis);

    /** Starts a soft ban; returns false when the identity already has an active one. */
    boolean startSoftBan(String fingerprint, long triggerItemId, long nowMillis);

    /** Lifts the active soft ban, keeping it as history; returns false when none is active. */
    boolean liftSoftBan(String fingerprint, String liftedBy, String reason, long nowMillis);

    /** Every soft ban, active and lifted, oldest first. */
    default List<SoftBanRecord> softBans() {
        return softBans(null);
    }

    /** Active and lifted bans, oldest first, for this identity or all identities if null. */
    List<SoftBanRecord> softBans(String fingerprint);

    @Override
    void close();
}

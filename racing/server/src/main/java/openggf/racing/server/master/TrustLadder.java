package openggf.racing.server.master;

import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Server-side trust attestation based on both observed age and clean participation.
 *
 * <p>An operator's audited host admission is the only other route to room creation: it
 * floors one identity at {@link Tier#ESTABLISHED}, the lowest tier that may create a casual
 * room, so a fresh service can open its first room. It never grants {@link Tier#TRUSTED}
 * (verified rooms), any sanction still wins, and a ban withdraws it. The thresholds that
 * apply to everyone else are unchanged.
 */
public final class TrustLadder {
    public enum Tier { NEW, ESTABLISHED, TRUSTED, SANCTIONED }

    public static final long NEW_CHAT_MUTE_MILLIS = 5 * 60_000L;
    public static final long ACCRUAL_MIN_INTERVAL_MILLIS = 5 * 60_000L;
    private static final java.util.regex.Pattern FINGERPRINT =
            java.util.regex.Pattern.compile("[0-9a-f]{64}");

    public record Thresholds(long establishedAgeMillis, int establishedCleanRounds,
                             long trustedAgeMillis, int trustedCleanRounds) {
        public Thresholds {
            if (establishedAgeMillis < 0 || establishedCleanRounds < 0
                    || trustedAgeMillis < establishedAgeMillis
                    || trustedCleanRounds < establishedCleanRounds) {
                throw new IllegalArgumentException("invalid trust thresholds");
            }
        }

        public static Thresholds defaults() {
            return new Thresholds(48L * 3_600_000, 10,
                    14L * 24 * 3_600_000, 50);
        }
    }

    private final IdentityStore store;
    private final NewIdentityCache cache;
    private final Thresholds thresholds;
    private final LongSupplier clock;
    private final Map<String, Long> lastAccrualMillis = new HashMap<>();

    public TrustLadder(IdentityStore store, NewIdentityCache cache, Thresholds thresholds,
                       LongSupplier clock) {
        this.store = store;
        this.cache = cache;
        this.thresholds = thresholds;
        this.clock = clock;
    }

    public Tier tierOf(String fingerprint) {
        long now = clock.getAsLong();
        if (store.activeSanctions(fingerprint, now).stream()
                .anyMatch(sanction -> "BAN".equals(sanction.type())
                        || "TIMEOUT".equals(sanction.type()))) {
            return Tier.SANCTIONED;
        }
        IdentityStore.IdentityRecord record = store.find(fingerprint).orElse(null);
        if (record == null) {
            long firstSeen = cache.firstSeenOf(fingerprint);
            if (store.activeHostAdmission(fingerprint).isEmpty()) {
                return Tier.NEW;
            }
            // Admission writes the identity row; restore it if it is ever missing.
            store.persistOnDurableEvent(fingerprint, firstSeen, now);
            record = store.find(fingerprint).orElseThrow();
        }
        long age = Math.max(0, now - record.firstSeenMillis());
        Tier computed;
        if (age >= thresholds.trustedAgeMillis()
                && record.cleanRounds() >= thresholds.trustedCleanRounds()) {
            computed = Tier.TRUSTED;
        } else if (age >= thresholds.establishedAgeMillis()
                && record.cleanRounds() >= thresholds.establishedCleanRounds()) {
            computed = Tier.ESTABLISHED;
        } else if (store.activeHostAdmission(fingerprint).isPresent()) {
            computed = Tier.ESTABLISHED;
        } else {
            computed = Tier.NEW;
        }
        if (!computed.name().equals(record.tier())) {
            store.setTier(fingerprint, computed.name());
        }
        return computed;
    }

    public void onCleanRound(String fingerprint) {
        if (isBanned(fingerprint)) {
            return;
        }
        long now = clock.getAsLong();
        Long previous = lastAccrualMillis.get(fingerprint);
        if (previous != null && now - previous < ACCRUAL_MIN_INTERVAL_MILLIS) {
            return;
        }
        long firstSeen = store.find(fingerprint)
                .map(IdentityStore.IdentityRecord::firstSeenMillis)
                .orElseGet(() -> cache.firstSeenOf(fingerprint));
        store.persistOnDurableEvent(fingerprint, firstSeen, now);
        store.recordCleanRound(fingerprint, now);
        lastAccrualMillis.put(fingerprint, now);
        tierOf(fingerprint);
    }

    public void onDisplayNameClaim(String fingerprint, String displayName) {
        long now = clock.getAsLong();
        long firstSeen = store.find(fingerprint)
                .map(IdentityStore.IdentityRecord::firstSeenMillis)
                .orElseGet(() -> cache.firstSeenOf(fingerprint));
        store.persistOnDurableEvent(fingerprint, firstSeen, now);
        store.setDisplayName(fingerprint, displayName);
    }

    public void sanction(IdentityStore.SanctionRecord record) {
        long now = clock.getAsLong();
        long firstSeen = store.find(record.fingerprint())
                .map(IdentityStore.IdentityRecord::firstSeenMillis)
                .orElseGet(() -> cache.firstSeenOf(record.fingerprint()));
        store.persistOnDurableEvent(record.fingerprint(), firstSeen, now);
        store.addSanction(record);
        if ("BAN".equals(record.type())) {
            // A ban ends an operator admission too; hosting again needs a new review.
            store.withdrawHostAdmission(record.fingerprint(), record.issuer(),
                    "BAN: " + record.reason(), now);
            store.setTier(record.fingerprint(), Tier.NEW.name());
            store.resetCleanRounds(record.fingerprint());
            lastAccrualMillis.remove(record.fingerprint());
        }
    }

    /**
     * Why {@code fingerprint} cannot receive a host admission now, or null when it can.
     * Only a NEW, unsanctioned identity without an active admission needs one.
     */
    public String hostAdmissionProblem(String fingerprint) {
        if (fingerprint == null || !FINGERPRINT.matcher(fingerprint).matches()) {
            return "fingerprint must be 64 lowercase hexadecimal characters";
        }
        Tier tier = tierOf(fingerprint);
        if (tier == Tier.SANCTIONED) {
            return "identity is sanctioned";
        }
        if (store.activeHostAdmission(fingerprint).isPresent()) {
            return "identity already has an active host admission";
        }
        if (tier != Tier.NEW) {
            return "identity can already create rooms";
        }
        return null;
    }

    /** Admits one reviewed identity as a casual room host; see the class notes. */
    public void admitHost(String fingerprint, String approvedBy, String identityCheck,
                          String reason) {
        String problem = hostAdmissionProblem(fingerprint);
        if (problem != null) {
            throw new IllegalStateException(problem);
        }
        long now = clock.getAsLong();
        long firstSeen = store.find(fingerprint)
                .map(IdentityStore.IdentityRecord::firstSeenMillis)
                .orElseGet(() -> cache.firstSeenOf(fingerprint));
        store.persistOnDurableEvent(fingerprint, firstSeen, now);
        if (!store.addHostAdmission(new IdentityStore.HostAdmissionRecord(fingerprint,
                approvedBy, identityCheck, reason, now, 0, null, null))) {
            throw new IllegalStateException("identity already has an active host admission");
        }
        tierOf(fingerprint);
    }

    /** Withdraws an active host admission; returns false when there was none. */
    public boolean withdrawHostAdmission(String fingerprint, String withdrawnBy, String reason) {
        boolean withdrawn = store.withdrawHostAdmission(fingerprint, withdrawnBy, reason,
                clock.getAsLong());
        if (withdrawn) {
            tierOf(fingerprint);
        }
        return withdrawn;
    }

    public boolean isBanned(String fingerprint) {
        return tierOf(fingerprint) == Tier.SANCTIONED;
    }

    public boolean canCreateRoom(String fingerprint) {
        Tier tier = tierOf(fingerprint);
        return tier != Tier.NEW && tier != Tier.SANCTIONED;
    }

    public boolean canChatYet(String fingerprint, long memberSinceMillis) {
        Tier tier = tierOf(fingerprint);
        return tier != Tier.SANCTIONED && (tier != Tier.NEW
                || clock.getAsLong() - memberSinceMillis > NEW_CHAT_MUTE_MILLIS);
    }
}

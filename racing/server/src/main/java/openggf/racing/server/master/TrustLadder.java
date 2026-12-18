package openggf.racing.server.master;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Server-side trust attestation based on both observed age and clean participation.
 *
 * <p>An operator's audited host admission is the only other route to room creation: it
 * floors one identity at {@link Tier#ESTABLISHED}, the lowest tier that may create a casual
 * room, so a fresh service can open its first room. It never grants {@link Tier#TRUSTED}
 * (verified rooms), any sanction still wins, and a ban withdraws it. The thresholds that
 * apply to everyone else are unchanged.
 *
 * <p>A <em>soft ban</em> is separate from the tiers. While a moderator reviews repeated failed
 * verification checks ({@link ModerationQueue}), the identity may connect and browse but may
 * not create, join or ready in a room, and its clean rounds are held. A ban holds clean
 * rounds the same way instead of discarding them. Held rounds return once the identity has
 * neither an active ban nor an active soft ban, so a cleared review or a lifted ban restores
 * the tier they earned.
 */
public final class TrustLadder {
    public enum Tier { NEW, ESTABLISHED, TRUSTED, SANCTIONED }

    public static final long NEW_CHAT_MUTE_MILLIS = 5 * 60_000L;
    /**
     * Shown to a soft-banned player when a room create, join or ready is refused, and as the
     * reason it leaves a room it was in. It must make sense after "Kicked from the room: ".
     */
    public static final String SOFT_BAN_REFUSAL =
            "account on hold while a moderator reviews failed verification checks";
    static final String HOLD_SOFT_BAN = "soft-ban";
    static final String HOLD_BAN = "ban";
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
    // Read from room loops (the ready gate), written only on the broker loop with the store.
    private final Set<String> softBanned = ConcurrentHashMap.newKeySet();

    /** What lifting a ban did. */
    public record BanLift(int bansLifted, int cleanRoundsRestored, Tier tier) { }

    public TrustLadder(IdentityStore store, NewIdentityCache cache, Thresholds thresholds,
                       LongSupplier clock) {
        this.store = store;
        this.cache = cache;
        this.thresholds = thresholds;
        this.clock = clock;
        for (IdentityStore.SoftBanRecord ban : store.softBans()) {
            if (ban.active()) softBanned.add(ban.fingerprint());
        }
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
        if (isBanned(fingerprint) || isSoftBanned(fingerprint)) {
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
            // The banned identity loses its clean rounds, but they are held, not discarded,
            // so lifting a wrongful ban can return them.
            store.holdCleanRounds(record.fingerprint(), HOLD_BAN, now);
            lastAccrualMillis.remove(record.fingerprint());
        }
    }

    /** Whether a soft ban is active; safe to call from any thread. */
    public boolean isSoftBanned(String fingerprint) {
        return fingerprint != null && softBanned.contains(fingerprint);
    }

    /**
     * Starts a soft ban and holds the identity's clean rounds; returns false when one is
     * already active. Runs on the broker loop.
     */
    boolean startSoftBan(String fingerprint, long triggerItemId) {
        long now = clock.getAsLong();
        persist(fingerprint, now);
        if (!store.startSoftBan(fingerprint, triggerItemId, now)) {
            softBanned.add(fingerprint);
            return false;
        }
        softBanned.add(fingerprint);
        store.holdCleanRounds(fingerprint, HOLD_SOFT_BAN, now);
        lastAccrualMillis.remove(fingerprint);
        tierOf(fingerprint);
        return true;
    }

    /**
     * Lifts an active soft ban, then returns held clean rounds unless a ban is still active.
     * Returns the rounds restored, or -1 when no soft ban was active. Runs on the broker loop.
     */
    int liftSoftBan(String fingerprint, String liftedBy, String reason) {
        long now = clock.getAsLong();
        if (!store.liftSoftBan(fingerprint, liftedBy, reason, now)) {
            softBanned.remove(fingerprint);
            return -1;
        }
        softBanned.remove(fingerprint);
        return releaseHoldsIfClear(fingerprint, liftedBy, reason);
    }

    /**
     * Lifts every active BAN of the identity, including one issued before bans held clean
     * rounds, and recomputes its tier. Held rounds return unless a soft ban is still active.
     * Returns null when there was no active ban. Runs on the broker loop.
     */
    BanLift liftBan(String fingerprint, String liftedBy, String reason) {
        int lifted = store.liftActiveBans(fingerprint, liftedBy, reason, clock.getAsLong());
        if (lifted == 0) {
            return null;
        }
        int restored = releaseHoldsIfClear(fingerprint, liftedBy, reason);
        return new BanLift(lifted, restored, tierOf(fingerprint));
    }

    /** Whether an active BAN (not a timeout) applies to the identity now. */
    boolean hasActiveBan(String fingerprint) {
        return store.activeSanctions(fingerprint, clock.getAsLong()).stream()
                .anyMatch(sanction -> "BAN".equals(sanction.type()));
    }

    private int releaseHoldsIfClear(String fingerprint, String by, String reason) {
        long now = clock.getAsLong();
        if (isSoftBanned(fingerprint) || hasActiveBan(fingerprint)) {
            return 0;
        }
        persist(fingerprint, now);
        int restored = store.releaseCleanRoundHolds(fingerprint, by, reason, now);
        tierOf(fingerprint);
        return restored;
    }

    private void persist(String fingerprint, long now) {
        long firstSeen = store.find(fingerprint)
                .map(IdentityStore.IdentityRecord::firstSeenMillis)
                .orElseGet(() -> cache.firstSeenOf(fingerprint));
        store.persistOnDurableEvent(fingerprint, firstSeen, now);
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

package openggf.racing.server.master;

import com.openggf.net.protocol.VerdictCodec;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * Review of failed verification checks. Confined to the broker loop, like the identity store.
 *
 * <p>A failed check never bans by itself. It rejects the time (the room is told the verdict
 * failed, as before) and opens a {@link IdentityStore.ModerationItemRecord} naming the identity,
 * room, track, job, recording hash and worker. When an identity has at least
 * {@link Policy#softBanFailedChecks()} undecided items opened within
 * {@link Policy#softBanWindowMillis()} of the newest, it is soft-banned (see
 * {@link TrustLadder}). The soft ban lasts until a moderator has decided every open item of the
 * identity; it never expires on its own.
 *
 * <p>A moderator decides each item: {@link Outcome#CLEAR} dismisses it, and once no open item
 * remains the soft ban lifts and held clean rounds return. {@link Outcome#CONFIRM} issues a
 * BAN through {@link TrustLadder#sanction}. A BAN, including one issued before this queue
 * existed, is lifted with {@link #liftBan}. Every step stamps a row and keeps it as history.
 */
final class ModerationQueue {
    /** A moderator's decision on one item. */
    enum Outcome {
        CLEAR, CONFIRM;

        static Outcome parse(String value) {
            if (value != null) {
                for (Outcome outcome : values()) {
                    if (outcome.name().equalsIgnoreCase(value.strip())) return outcome;
                }
            }
            throw new IllegalArgumentException("outcome must be clear or confirm");
        }

        String label() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * When repeated failed checks soft-ban an identity, and how long a confirmed check bans for
     * ({@code confirmBanMillis <= 0} means permanent).
     */
    record Policy(int softBanFailedChecks, long softBanWindowMillis, long confirmBanMillis) {
        Policy {
            if (softBanFailedChecks < 2) {
                throw new IllegalArgumentException("a soft ban needs at least two failed checks");
            }
            if (softBanWindowMillis <= 0) {
                throw new IllegalArgumentException("the soft-ban window must be positive");
            }
        }

        static Policy of(MasterConfig config) {
            return new Policy(config.softBanFailedChecks(),
                    config.softBanWindowDays() * 24L * 3_600_000L,
                    config.cheatBanDays() <= 0 ? 0 : config.cheatBanDays() * 24L * 3_600_000L);
        }

        static Policy defaults(long confirmBanMillis) {
            MasterConfig defaults = MasterConfig.defaults();
            return new Policy(defaults.softBanFailedChecks(),
                    defaults.softBanWindowDays() * 24L * 3_600_000L, confirmBanMillis);
        }
    }

    /** What a decision changed. */
    record Decision(IdentityStore.ModerationItemRecord item, int openItemsLeft,
                    boolean softBanLifted, int cleanRoundsRestored) { }

    /** A decision the moderator must correct; carries the reason. */
    static final class Refused extends RuntimeException {
        final boolean missing;

        Refused(boolean missing, String message) {
            super(message, null, false, false);
            this.missing = missing;
        }
    }

    private final IdentityStore store;
    private final TrustLadder ladder;
    private final LongSupplier clock;
    private final Policy policy;

    ModerationQueue(IdentityStore store, TrustLadder ladder, LongSupplier clock, Policy policy) {
        this.store = Objects.requireNonNull(store, "store");
        this.ladder = Objects.requireNonNull(ladder, "ladder");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.policy = Objects.requireNonNull(policy, "policy");
    }

    Policy policy() {
        return policy;
    }

    /**
     * Opens an item for one accepted failed verdict on {@code job}. Returns true when this
     * item started a soft ban.
     */
    boolean onFailedCheck(VerificationJobQueue.Job job, IdentityStore.VerdictRecord verdict,
                          String workerId) {
        if (!VerdictCodec.isFail(verdict.result())) {
            throw new IllegalArgumentException("only a failed verdict opens a moderation item");
        }
        Objects.requireNonNull(job, "a failed verdict needs its job");
        long now = clock.getAsLong();
        String fingerprint = verdict.fingerprint();
        long id = store.openModerationItem(new IdentityStore.ModerationItemRecord(0, fingerprint,
                job.roomId(), job.trackKey(), job.jobId(), job.attemptRef(),
                job.inputRecordingHashHex(), verdict.result(),
                Objects.requireNonNull(workerId, "workerId"), now, 0, null, null, null));
        int recent = store.openModerationItemsSince(fingerprint,
                saturatingSubtract(now, policy.softBanWindowMillis()));
        return recent >= policy.softBanFailedChecks() && ladder.startSoftBan(fingerprint, id);
    }

    List<IdentityStore.ModerationItemRecord> items() {
        return store.moderationItems();
    }

    List<IdentityStore.SoftBanRecord> softBans() {
        return store.softBans();
    }

    /** Decides one open item; throws {@link Refused} for a missing or decided item. */
    Decision decide(long itemId, Outcome outcome, String decidedBy, String reason) {
        IdentityStore.ModerationItemRecord item = store.moderationItem(itemId)
                .orElseThrow(() -> new Refused(true, "no moderation item with this id"));
        if (!item.open()) {
            throw new Refused(false, "moderation item already decided: " + item.outcome());
        }
        long now = clock.getAsLong();
        if (!store.decideModerationItem(itemId, outcome.name(), decidedBy, reason, now)) {
            throw new Refused(false, "moderation item already decided");
        }
        String fingerprint = item.fingerprint();
        if (outcome == Outcome.CONFIRM) {
            long expiry = policy.confirmBanMillis() <= 0 ? Long.MAX_VALUE
                    : saturatingAdd(now, policy.confirmBanMillis());
            ladder.sanction(new IdentityStore.SanctionRecord(fingerprint, "BAN",
                    "moderation item " + itemId + " confirmed (" + item.result() + "): " + reason,
                    "moderator:" + decidedBy, now, expiry));
        }
        int openLeft = store.openModerationItemsSince(fingerprint, Long.MIN_VALUE);
        boolean lifted = false;
        int restored = 0;
        if (openLeft == 0 && ladder.isSoftBanned(fingerprint)) {
            // The last open item is decided: the soft ban ends. After a confirmation the ban
            // that replaced it keeps the held rounds.
            restored = ladder.liftSoftBan(fingerprint, decidedBy,
                    "moderation item " + itemId + " " + outcome.label() + ": " + reason);
            lifted = restored >= 0;
            restored = Math.max(0, restored);
        }
        IdentityStore.ModerationItemRecord decided = store.moderationItem(itemId).orElseThrow();
        return new Decision(decided, openLeft, lifted, restored);
    }

    /** Lifts every active BAN of {@code fingerprint}; throws {@link Refused} when none is. */
    TrustLadder.BanLift liftBan(String fingerprint, String liftedBy, String reason) {
        TrustLadder.BanLift lift = ladder.liftBan(fingerprint, liftedBy, reason);
        if (lift == null) {
            throw new Refused(true, "no active ban for this identity");
        }
        return lift;
    }

    private static long saturatingAdd(long left, long right) {
        try {
            return Math.addExact(left, right);
        } catch (ArithmeticException overflow) {
            return Long.MAX_VALUE;
        }
    }

    private static long saturatingSubtract(long left, long right) {
        try {
            return Math.subtractExact(left, right);
        } catch (ArithmeticException overflow) {
            return Long.MIN_VALUE;
        }
    }
}

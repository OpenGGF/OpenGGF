package openggf.racing.server.master;

import com.openggf.net.protocol.VerdictCodec;

import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * Persists verdicts and applies all trust consequences at one boundary. A failed check never
 * bans here: it opens a moderation item ({@link ModerationQueue}), which may soft-ban an
 * identity with repeated failures until a moderator decides.
 */
public final class VerdictConsequences {
    private final IdentityStore store;
    private final ModerationQueue moderation;

    VerdictConsequences(IdentityStore store, ModerationQueue moderation) {
        this.store = Objects.requireNonNull(store, "store");
        this.moderation = Objects.requireNonNull(moderation, "moderation");
    }

    /**
     * A standalone boundary with the default soft-ban policy; {@code cheatBanMillis} is how
     * long a moderator's confirmation bans for ({@code <= 0} means permanent).
     */
    public VerdictConsequences(IdentityStore store, TrustLadder ladder,
                               LongSupplier clock, long cheatBanMillis) {
        this(store, new ModerationQueue(store, ladder, clock,
                ModerationQueue.Policy.defaults(cheatBanMillis)));
    }

    /** Records a verdict that cannot fail a check: a pass or a void. */
    public boolean apply(IdentityStore.VerdictRecord verdict, String workerId) {
        return apply(verdict, workerId, null);
    }

    /**
     * Records the verdict for {@code job}. A failure opens a moderation item and needs the job
     * it judged. Returns whether the verdict passed.
     */
    public boolean apply(IdentityStore.VerdictRecord verdict, String workerId,
                         VerificationJobQueue.Job job) {
        record(verdict, job);
        return afterRecording(verdict, workerId, job);
    }

    void record(IdentityStore.VerdictRecord verdict, VerificationJobQueue.Job job) {
        if (!VerdictCodec.isWorkerResult(verdict.result())
                && !VerdictCodec.RESULT_VOID_NO_UPLOAD.equals(verdict.result())
                && !VerdictCodec.RESULT_VOID_VERIFIER_UNAVAILABLE.equals(verdict.result())) {
            throw new IllegalArgumentException("unknown verdict result");
        }
        if (VerdictCodec.isFail(verdict.result()) && job == null) {
            throw new IllegalArgumentException("a failed verdict needs its job");
        }
        store.addVerdict(verdict);
    }

    boolean afterRecording(IdentityStore.VerdictRecord verdict, String workerId, VerificationJobQueue.Job job) {
        if (VerdictCodec.isFail(verdict.result())) {
            moderation.onFailedCheck(job, verdict, Objects.requireNonNull(workerId, "workerId"));
        }
        return VerdictCodec.isPass(verdict.result());
    }

    ModerationQueue moderation() {
        return moderation;
    }
}

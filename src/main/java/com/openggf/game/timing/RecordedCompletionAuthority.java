package com.openggf.game.timing;

import java.util.List;
import java.util.Map;

/**
 * Narrow capability that may admit final readiness for already-submitted,
 * already-prepared production work.
 */
public interface RecordedCompletionAuthority {
    /**
     * Selects the kinds for which this recorded stream owns final readiness.
     * The selection is fixed before production submits any work.
     */
    void configureAdmissionPolicies(
            Map<HardwareWorkKind, HardwareReadinessAdmissionPolicy> admissionPolicies);

    /**
     * Establishes the hardware-relative identity base for kinds whose
     * production ledger has not yet submitted work.
     *
     * <p>This is a one-time structural-session bootstrap for standalone
     * segments. It cannot renumber an existing production submission.
     */
    void initializeOrdinalBases(Map<HardwareWorkKind, Long> firstOrdinals);

    /**
     * Accounts for a recorded span that production either never submitted or
     * independently completed and claimed in full.
     *
     * <p>This releases nothing. It neither creates, prepares, completes nor
     * retires a job: it only moves the number the next production submission
     * will be allocated, so that a later completion can be matched on the same
     * ordinal axis the recording used. Every release still has to satisfy the
     * full kind, ordinal, fingerprint and boundary match afterwards.
     *
     * <p>An untouched span must begin at the production cursor. A fully claimed
     * span must end just before it, and its fingerprints must match the claimed
     * jobs; nothing changes. All kinds are checked before any cursor moves.
     */
    void advanceOrdinalCursorAcrossRecordedSpan(
            Map<HardwareWorkKind, RecordedOrdinalSpan> spans);

    void admitRecordedCompletion(
            HardwareServiceBoundary boundary,
            HardwareWorkKind kind,
            long ordinal,
            String submissionFingerprint);

    /**
     * Admits a prepared loop tail deferred until after the current VInt.
     * The replay port proves either a suppressed held-counter row or the
     * paired final child and parent of an interrupted ordinary loop.
     *
     * <p>This capability bypasses only the ordinary last-serviced-boundary
     * equality. The replay port must prove a compiled current-row
     * {@link HardwareServiceBoundary#PRE_MAIN_LOOP} edge before invoking it.
     */
    void admitRecordedDeferredCompletion(
            HardwareServiceBoundary boundary,
            HardwareWorkKind kind,
            long ordinal,
            String submissionFingerprint);

    List<PendingRecordedSubmission> pendingSubmissions();

    /** Transfers pending exports to their matched destination edges without releasing readiness. */
    void retainPendingExports(List<PendingRecordedSubmission> exports);

    void endRecordedAdmission();

    /**
     * Declares whether recorded row authority currently represents a trace row.
     *
     * <p>{@code HardwareTimingReplayPort.enterUnrepresentedGap} deactivates row
     * authority while production crosses a movie frame with no represented row,
     * and its contract is that "production hardware work may continue, but no
     * recorded completion edge may be applied until the next beginRawFrame"
     * (HardwareTimingReplayPort:120-126). A gap job normally uses native
     * readiness. A pending production export can instead transfer to a
     * matching destination edge on handoff.
     */
    default void setRecordedRowRepresentation(boolean representingRecordedRow) {
    }
}

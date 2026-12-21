package com.openggf.audio.presentation;

import com.openggf.audio.StreamedMusicPort.TrackRef;
import com.openggf.audio.rewind.AudioCommand;
import com.openggf.audio.presentation.AudioPresentationCommandResolver.AppliedOutcome;
import com.openggf.audio.presentation.AudioPresentationCommandResolver.OutcomeReservation;
import com.openggf.audio.presentation.AudioPresentationCommandResolver.OutcomeSeal;

import java.util.function.Consumer;

/** Optional game-owned participant in one forward presentation transaction. */
public interface AudioPresentationForwardService {
    Snapshot snapshot();

    void restore(Snapshot snapshot);

    ForwardBoundary beginForwardBoundary();

    /** The driver reached its native restore flag or committed an override restore command. */
    default void onMusicOverrideRestored() { }

    interface Snapshot { }

    interface ForwardBoundary {
        /** Supplies the presentation owner's gate before this request cycle. */
        default void setSfxBlockedBeforeDispatch(boolean blocked) { }

        void service(Consumer<AudioCommand> commandSink);

        /** Optional package belonging to the single dispatched music command. */
        default TrackRef packageTrack() { return null; }

        /** Signed semitone adjustment to the SFX header selected by this dispatch. */
        default int sfxHeaderTranspose() { return 0; }

        /** Native control selected by this bridge, independent of music resolution. */
        default AudioPresentationCommand.NativePause nativePauseRequest() { return null; }

        /** Acknowledges only the session's actual native pause/resume invocation. */
        default void onNativePauseConsumed() { }

        void reserveOutcome(OutcomeReservation reservation);

        void applyOutcome(AppliedOutcome outcome);

        /** Native SFX stop observed during this transaction's driver service. */
        default void onSfxTrackStop() { }

        void prepareCommit();

        CommittedReceipt commit();

        void publishDiagnostics(CommittedReceipt receipt);

        void rollback();
    }

    interface CommittedReceipt {
        OutcomeSeal sealFor(AppliedOutcome outcome);
    }
}

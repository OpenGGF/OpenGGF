package com.openggf.audio;

import com.openggf.audio.presentation.AudioPresentationCommand;
import com.openggf.audio.presentation.AudioPresentationCommandResolver.AppliedOutcome;
import com.openggf.audio.presentation.AudioPresentationCommandResolver.OutcomeReservation;
import com.openggf.audio.presentation.AudioPresentationForwardService;
import com.openggf.audio.rewind.AudioCommand;

import java.util.function.Consumer;

/** Pause flag for drivers whose ordinary sound commands use the direct ingress. */
final class NativePauseForwardService implements AudioPresentationForwardService, AudioNativePauseAccess.Mailbox {
    private Boolean pending;

    private record State(Boolean pending) implements Snapshot { }

    @Override public void submitNativePause(boolean paused) { pending = paused; }

    @Override public Snapshot snapshot() { return new State(pending); }

    @Override public void restore(Snapshot snapshot) {
        if (!(snapshot instanceof State state)) {
            throw new IllegalArgumentException("incompatible native pause mailbox snapshot");
        }
        pending = state.pending();
    }

    @Override public ForwardBoundary beginForwardBoundary() {
        Boolean before = pending;
        return new ForwardBoundary() {
            @Override public void service(Consumer<AudioCommand> commandSink) { }

            @Override public AudioPresentationCommand.NativePause nativePauseRequest() {
                return before == null ? null : new AudioPresentationCommand.NativePause(before);
            }

            @Override public void onNativePauseConsumed() { pending = null; }

            @Override public void reserveOutcome(OutcomeReservation reservation) {
                throw new IllegalStateException("pause mailbox cannot select an ordinary command");
            }

            @Override public void applyOutcome(AppliedOutcome outcome) {
                throw new IllegalStateException("pause mailbox has no ordinary command outcome");
            }

            @Override public void prepareCommit() { }
            @Override public CommittedReceipt commit() { return null; }
            @Override public void publishDiagnostics(CommittedReceipt receipt) { }
            @Override public void rollback() { pending = before; }
        };
    }
}

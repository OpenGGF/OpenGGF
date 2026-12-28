package com.openggf.net.hub;

import com.openggf.net.protocol.ControlMessage;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Internal relay bridge for result ownership without expanding the mod-facing room API. */
public final class RoomRoundAccess {
    public record Result(int slot, String participantId, String fingerprint,
                         String character, ControlMessage.AttemptFinish finish) { }

    private RoomRoundAccess() { }

    /** Events on the room loop, after the host has decided what to accept. */
    public enum Activity {
        JOINED, LEFT, REMOVED, CLOSED, ADMISSION_REJECTED, ADMISSION_RATE_LIMITED, ADMISSION_TIMEOUT, FULL,
        ROUND_STARTED, ROUND_ENDED, ATTEMPT_STARTED, ATTEMPT_RESET, START_REFUSED,
        FINISHED, FINISH_REJECTED, INVALID_ATTEMPT, INVALID_GHOST
    }

    /**
     * Install before publishing a relay. The second argument is the admitted identity for
     * member events only. The observer must never block the room or affect its decisions.
     */
    public static void observeActivity(RoomHost room, BiConsumer<Activity, String> observer) {
        room.setActivityObserver(observer);
    }

    /** Relay peers may be removed by the broker or ghost validator outside RoomHost.drop. */
    public static void disconnected(RoomHost room, HubConnection peer, boolean removedByHost) {
        room.onDisconnected(peer, removedByHost);
    }

    public static void configureIdentity(RoomHost room, ControlMessage.RoomDescriptor descriptor) {
        room.configureIdentity(descriptor);
    }
    /**
     * Plans the next round's track as a closed vote would and tells the room; only between rounds
     * in the lobby. Read and called on the owning room thread.
     */
    public static boolean planNextRound(RoomHost room, ControlMessage.RoundConfig next) {
        return room.round().planNextRound(next);
    }

    public static void publishUnverifiedTimeAttack(RoomHost room, boolean publish) {
        room.round().setPublishUnverifiedStandings(publish);
    }
    public static List<Result> results(RoomHost room) {
        return room.round().results().stream()
                .map(result -> new Result(result.slot(), result.participantId(),
                        result.fingerprint(), result.character(), result.finish()))
                .toList();
    }

    public static void onVerdictForParticipant(RoomHost room, String participantId,
                                                int attemptId, String recordingHash,
                                                boolean pass) {
        if (!pass) room.round().results().stream().filter(r -> r.participantId().equals(participantId)
                && r.finish().attemptId() == attemptId && r.finish().inputRecordingHashHex().equals(recordingHash))
                .findFirst().ifPresent(r -> room.taintSwaps(r.slot()));
        room.round().onVerdictForParticipant(participantId, attemptId,
                recordingHash, pass);
    }

    public static void onPendingResultExpiry(RoomHost room,
                                              Consumer<Result> listener) {
        room.round().setPendingResultExpiryListener(result -> listener.accept(new Result(
                result.slot(), result.participantId(), result.fingerprint(),
                result.character(), result.finish())));
    }

    /** Read on the owning room thread; never substitutes the current round for a missing launch. */
    public static ControlMessage.RaceLaunch frozenLaunchForParticipant(RoomHost room, int slot, String participantId) {
        return room.frozenLaunchForParticipant(slot, participantId);
    }

    public static String participantIdForSlot(RoomHost room, int slot,
                                               String fingerprint) {
        return room.participantIdForSlot(slot, fingerprint);
    }

    /**
     * Lets the master refuse readying to identities it no longer lets race: {@code refusal}
     * returns the reason, or null to allow. Called before the room is published; the
     * function is read on the owning room thread.
     */
    public static void refuseParticipation(RoomHost room,
                                           java.util.function.Function<String, String> refusal) {
        room.setParticipationRefusal(refusal);
    }

    /** Kicks every connection of {@code fingerprint} with {@code reason}; on the room thread. */
    public static int removeIdentity(RoomHost room, String fingerprint, String reason) {
        return room.removeIdentity(fingerprint, reason);
    }

    public static void sendToParticipantInSlot(RoomHost room, int slot,
                                                String participantId,
                                                ControlMessage message) {
        room.sendToParticipantInSlot(slot, participantId, message);
    }
}

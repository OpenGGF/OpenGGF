package com.openggf.net.client;

import com.openggf.net.ghost.GhostFrame;
import com.openggf.net.protocol.ControlMessage;
import com.openggf.net.protocol.GhostPackets;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;

/** Per-slot remote playback routing with room roster metadata. */
@com.openggf.game.ModApi
public final class RemoteGhostRegistry {
    @com.openggf.game.ModApi
    public record RemoteGhost(int slot, String displayName, String character,
                              RemoteGhostPlayback.RenderState state) {
    }

    @com.openggf.game.ModApi
    public record FarPlayer(int slot, String displayName, String character,
                            int cellX, int cellY, int status) { }

    private record Roster(String fingerprint, String displayName, String character) {
    }

    // Allow short jitter stalls, then return to the current coarse roster position.
    private static final int STALE_PLAYBACK_FRAMES = 120;
    private int wrapWidth, wrapHeight;
    /** Sets the local track's loop dimensions; zero means an axis does not wrap. */
    public void configureGeometry(int width, int height) {
        if (width < 0 || height < 0) throw new IllegalArgumentException("negative wrap geometry");
        wrapWidth = width; wrapHeight = height;
        playbacks.values().forEach(p -> p.geometry(width, height));
    }
    private final Map<Integer, Integer> quietFrames = new LinkedHashMap<>();
    private final Map<Integer, RemoteGhostPlayback> playbacks = new LinkedHashMap<>();
    private final Map<Integer, Roster> roster = new LinkedHashMap<>();
    private final Map<Integer, GhostPackets.RosterEntry> rosterState =
            new LinkedHashMap<>();

    public void onAggregate(GhostPackets.Aggregate aggregate) {
        for (GhostPackets.AggregateEntry entry : aggregate.entries()) {
            if (!roster.containsKey(entry.playerSlot())) {
                continue;
            }
            quietFrames.put(entry.playerSlot(), 0);
            playbacks.computeIfAbsent(entry.playerSlot(), ignored -> { var p = new RemoteGhostPlayback(); p.geometry(wrapWidth, wrapHeight); return p; })
                    .onEntry(entry);
        }
    }

    /** A connection's initial snapshot establishes a fresh playback baseline. */
    public void onRoomState(List<ControlMessage.PlayerInfo> players) {
        reset();
        roster.clear();
        for (ControlMessage.PlayerInfo player : players) {
            onPlayerUpsert(player);
        }
    }

    public void onPlayerUpsert(ControlMessage.PlayerInfo player) {
        roster.entrySet().stream()
                .filter(entry -> entry.getKey() != player.slot()
                        && entry.getValue().fingerprint().equals(player.fingerprint()))
                .map(Map.Entry::getKey)
                .toList()
                .forEach(this::onPlayerLeft);
        Roster previous = roster.get(player.slot());
        if (previous != null && !previous.fingerprint().equals(player.fingerprint())) {
            onPlayerLeft(player.slot());
        }
        roster.put(player.slot(), new Roster(player.fingerprint(), player.displayName(), player.character()));
    }

    public void onPlayerLeft(int slot) {
        roster.remove(slot);
        playbacks.remove(slot);
        quietFrames.remove(slot);
        rosterState.remove(slot);
    }

    public void reset() {
        playbacks.clear();
        quietFrames.clear();
        rosterState.clear();
    }

    public void onRoster(List<GhostPackets.RosterEntry> entries) {
        rosterState.clear();
        for (GhostPackets.RosterEntry entry : entries) {
            if (!roster.containsKey(entry.playerSlot())) continue;
            rosterState.put(entry.playerSlot(), entry);
        }
    }

    public List<FarPlayer> farPlayers(int excludeSlot) {
        List<FarPlayer> far = new ArrayList<>();
        for (Map.Entry<Integer, GhostPackets.RosterEntry> entry : rosterState.entrySet()) {
            int slot = entry.getKey();
            if (slot == excludeSlot || playbacks.containsKey(slot)) {
                continue;
            }
            Roster info = roster.getOrDefault(slot, new Roster("", "?", "sonic"));
            GhostPackets.RosterEntry coarse = entry.getValue();
            far.add(new FarPlayer(slot, info.displayName(), info.character(),
                    coarse.cellX(), coarse.cellY(), coarse.status()));
        }
        return List.copyOf(far);
    }

    public List<RemoteGhost> advanceAll(int excludeSlot) {
        return advanceAll(excludeSlot, false, null);
    }

    /**
     * Advances playback and omits streams that have exhausted their buffered and
     * extrapolated poses, allowing a presenter to fade its last drawn pose.
     */
    public List<RemoteGhost> advanceStreaming(int excludeSlot) {
        return advanceAll(excludeSlot, true, null);
    }

    /** Delivers each real remote sample crossed by playback, never a projected or frozen pose. */
    public List<RemoteGhost> advanceLobby(int excludeSlot, BiConsumer<String, GhostFrame> onSample) {
        return advanceAll(excludeSlot, false, onSample);
    }

    private List<RemoteGhost> advanceAll(int excludeSlot, boolean omitStalled, BiConsumer<String, GhostFrame> onSample) {
        quietFrames.replaceAll((slot, age) -> age + 1);
        playbacks.entrySet().removeIf(entry -> quietFrames.getOrDefault(entry.getKey(), 0)
                > STALE_PLAYBACK_FRAMES || attemptEnded(entry.getKey(), entry.getValue()));
        quietFrames.keySet().retainAll(playbacks.keySet());
        List<RemoteGhost> ghosts = new ArrayList<>();
        for (Map.Entry<Integer, RemoteGhostPlayback> entry : playbacks.entrySet()) {
            if (entry.getKey() == excludeSlot) {
                continue;
            }
            // The roster owns identity. A new occupant of a recycled slot starts fresh.
            Roster info = roster.get(entry.getKey());
            if (info == null) continue;
            Optional<RemoteGhostPlayback.RenderState> state = entry.getValue().advance(onSample == null
                    ? null : frame -> onSample.accept(info.fingerprint(), frame));
            if (state.isPresent() && (!omitStalled || !entry.getValue().isStalled()
                    || entry.getValue().hasPendingFrames())) {
                ghosts.add(new RemoteGhost(entry.getKey(), info.displayName(),
                        info.character(), state.get()));
            }
        }
        return List.copyOf(ghosts);
    }

    /**
     * A stalled ghost whose roster status left RUNNING has finished or reset,
     * so it returns to the coarse roster instead of freezing at half opacity
     * until the quiet cutoff. A playback still draining frames is never dropped,
     * including one whose late tail arrived after it stalled.
     */
    private boolean attemptEnded(int slot, RemoteGhostPlayback playback) {
        GhostPackets.RosterEntry status = rosterState.get(slot);
        return playback.isStalled() && !playback.hasPendingFrames() && status != null
                && (status.status() & 0x0F) != GhostPackets.ROSTER_STATUS_RUNNING;
    }
}

package com.openggf.game.resources;

import com.openggf.sprites.render.PlayerResidentBanks;
import com.openggf.sprites.render.PlayerSpriteRenderer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Pending playable-bank writes owned by the production DMA service. */
final class PlayerBankDmaQueue {
    private final Map<PlayerSpriteRenderer, Integer> requestedFrames = new LinkedHashMap<>();
    private final Map<PlayerSpriteRenderer, BankState> residentBanks = new LinkedHashMap<>();
    private final List<Transfer> pending = new ArrayList<>();

    record Transfer(PlayerSpriteRenderer renderer, int frame) { }

    record BankState(PlayerResidentBanks.Snapshot initial, PlayerResidentBanks.Snapshot resident) { }

    record State(Map<PlayerSpriteRenderer, Integer> requestedFrames,
                 Map<PlayerSpriteRenderer, BankState> residentBanks,
                 List<Transfer> pending) {
        State {
            requestedFrames = Map.copyOf(requestedFrames);
            residentBanks = Map.copyOf(residentBanks);
            pending = List.copyOf(pending);
        }
    }

    void submit(PlayerSpriteRenderer renderer, int frame) {
        if (frame < 0) {
            return;
        }
        // LoadSonicDynPLC / LoadTailsDynPLC update the last-requested word
        // before queueing, including mapping entries that request no tiles.
        Integer previous = requestedFrames.put(renderer, frame);
        if (previous != null && previous == frame) {
            return;
        }
        var cues = renderer.dplcFrame(frame);
        if (cues != null && !cues.requests().isEmpty()) {
            residentBanks.computeIfAbsent(renderer, bank -> {
                var initial = PlayerResidentBanks.capture(bank);
                return new BankState(initial, initial);
            });
            pending.add(new Transfer(renderer, frame));
        }
    }

    void drain() {
        for (Transfer transfer : pending) {
            PlayerResidentBanks.applyQueuedFrame(transfer.renderer(), transfer.frame());
            residentBanks.computeIfPresent(transfer.renderer(), (renderer, state) ->
                    new BankState(state.initial(), PlayerResidentBanks.capture(renderer)));
        }
        pending.clear();
    }

    void resetForLevelLoad() {
        discardPending();
        requestedFrames.clear();
        residentBanks.clear();
    }

    void discardPending() {
        pending.clear();
    }

    State capture() {
        return new State(requestedFrames, residentBanks, pending);
    }

    void restore(State state) {
        // Restore a newly visited bank to its pre-transfer contents when
        // rewinding to a point before its first submission.
        for (var entry : residentBanks.entrySet()) {
            if (!state.residentBanks().containsKey(entry.getKey())) {
                PlayerResidentBanks.restore(entry.getKey(), entry.getValue().initial());
            }
        }
        resetForLevelLoad();
        requestedFrames.putAll(state.requestedFrames());
        residentBanks.putAll(state.residentBanks());
        pending.addAll(state.pending());
        residentBanks.forEach((renderer, bank) -> PlayerResidentBanks.restore(renderer, bank.resident()));
    }
}

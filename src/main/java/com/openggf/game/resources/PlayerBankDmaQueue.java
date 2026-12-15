package com.openggf.game.resources;

import com.openggf.sprites.render.PlayerResidentBanks;
import com.openggf.sprites.render.PlayerSpriteRenderer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Pending playable-bank writes owned by the production DMA service. */
final class PlayerBankDmaQueue {
    // A player can be recreated before rewind, and two slots can play the
    // same character. Only the slot and its art owner survive that change.
    record Bank(String slot, String owner) { }

    record Transfer(Bank bank, int frame) { }

    record BankState(PlayerResidentBanks.Snapshot initial, PlayerResidentBanks.Snapshot resident) { }

    record State(Map<Bank, Integer> requestedFrames, Map<Bank, BankState> residentBanks,
                 List<Transfer> pending) {
        State {
            requestedFrames = Map.copyOf(requestedFrames);
            residentBanks = Map.copyOf(residentBanks);
            pending = List.copyOf(pending);
        }
    }

    private final Map<Bank, PlayerSpriteRenderer> bindings = new HashMap<>();
    private final Map<Bank, Integer> requestedFrames = new HashMap<>();
    private final Map<Bank, BankState> residentBanks = new HashMap<>();
    private final List<Transfer> pending = new ArrayList<>();

    Bank bind(String slot, String owner, PlayerSpriteRenderer renderer) {
        var bank = new Bank(slot, owner);
        var previous = bindings.put(bank, renderer);
        var state = residentBanks.get(bank);
        if (renderer != previous && state != null) {
            // A mid-level art refresh keeps the resident tiles. The pending
            // mapping still waits for the next DMA service.
            PlayerResidentBanks.restore(renderer, state.resident());
        }
        return bank;
    }

    void submit(Bank bank, int frame) {
        if (frame < 0) {
            return;
        }
        // LoadSonicDynPLC / LoadTailsDynPLC update the last-requested word
        // before queueing, including mapping entries that request no tiles.
        Integer previous = requestedFrames.put(bank, frame);
        if (previous != null && previous == frame) {
            return;
        }
        var renderer = bindings.get(bank);
        var cues = renderer.dplcFrame(frame);
        if (cues != null && !cues.requests().isEmpty()) {
            residentBanks.computeIfAbsent(bank, key -> {
                var initial = PlayerResidentBanks.capture(renderer);
                return new BankState(initial, initial);
            });
            pending.add(new Transfer(bank, frame));
        }
    }

    void drain() {
        for (var transfer : pending) {
            var renderer = bindings.get(transfer.bank());
            PlayerResidentBanks.applyQueuedFrame(renderer, transfer.frame());
            var initial = residentBanks.get(transfer.bank()).initial();
            residentBanks.put(transfer.bank(), new BankState(initial, PlayerResidentBanks.capture(renderer)));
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
        // Rewind can precede the first submission to a bank.
        residentBanks.forEach((bank, tiles) -> {
            if (!state.residentBanks().containsKey(bank)) {
                PlayerResidentBanks.restore(bindings.get(bank), tiles.initial());
            }
        });
        resetForLevelLoad();
        requestedFrames.putAll(state.requestedFrames());
        residentBanks.putAll(state.residentBanks());
        pending.addAll(state.pending());
        residentBanks.forEach((bank, tiles) -> PlayerResidentBanks.restore(bindings.get(bank), tiles.resident()));
    }
}

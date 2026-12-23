package com.openggf.game.resources;

import com.openggf.sprites.render.PlayerResidentBanks;
import com.openggf.sprites.render.PlayerResidentBanks.Pose;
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

    record Transfer(Bank bank, Pose pose) { }

    record BankState(PlayerResidentBanks.Snapshot initial, PlayerResidentBanks.Snapshot resident,
                     Pose pose) { }

    record State(Map<Bank, Pose> requestedPoses, Map<Bank, BankState> residentBanks,
                 List<Transfer> pending) {
        State {
            requestedPoses = Map.copyOf(requestedPoses);
            residentBanks = Map.copyOf(residentBanks);
            pending = List.copyOf(pending);
        }
    }

    private final Map<Bank, PlayerSpriteRenderer> bindings = new HashMap<>();
    private final Map<Bank, Pose> requestedPoses = new HashMap<>();
    private final Map<Bank, BankState> residentBanks = new HashMap<>();
    private final List<Transfer> pending = new ArrayList<>();

    Bank bind(String slot, String owner, PlayerSpriteRenderer renderer) {
        var bank = new Bank(slot, owner);
        var previous = bindings.put(bank, renderer);
        var state = residentBanks.get(bank);
        if (renderer != previous && state != null) {
            // A mid-level art refresh keeps the resident tiles. The pending
            // mapping still waits for the next DMA service.
            restoreBank(renderer, state);
        }
        return bank;
    }

    void submit(Bank bank, Pose pose) {
        if (pose.frame() < 0) return;
        Pose previous = requestedPoses.put(bank, pose);
        if (pose.equals(previous)) return;

        var renderer = bindings.get(bank);
        var state = residentBanks.get(bank);
        // A turn without a tile change still changes the pose to hold on the next load.
        if (state != null && state.resident().lastFrame() == pose.frame() && !pose.equals(state.pose())) {
            publish(bank, state.initial(), state.resident(), pose);
        }
        // LoadSonicDynPLC / LoadTailsDynPLC deduplicate on mapping alone, even for empty cues.
        if (previous != null && previous.frame() == pose.frame()) return;
        var cues = renderer.dplcFrame(pose.frame());
        if (cues != null && !cues.requests().isEmpty()) {
            residentBanks.computeIfAbsent(bank, key -> {
                var initial = PlayerResidentBanks.capture(renderer);
                return new BankState(initial, initial, null);
            });
            pending.add(new Transfer(bank, pose));
        }
    }

    void drain() {
        for (var transfer : pending) {
            var bank = transfer.bank();
            var renderer = bindings.get(bank);
            var pose = transfer.pose();
            PlayerResidentBanks.applyQueuedFrame(renderer, pose.frame());
            // A held transfer can have a newer facing without a second tile request.
            var latest = requestedPoses.get(bank);
            if (latest.frame() == pose.frame()) pose = latest;
            publish(bank, residentBanks.get(bank).initial(), PlayerResidentBanks.capture(renderer), pose);
        }
        pending.clear();
    }

    private void publish(Bank bank, PlayerResidentBanks.Snapshot initial,
                         PlayerResidentBanks.Snapshot resident, Pose pose) {
        residentBanks.put(bank, new BankState(initial, resident, pose));
        PlayerResidentBanks.publishPose(bindings.get(bank), pose);
    }

    private static void restoreBank(PlayerSpriteRenderer renderer, BankState state) {
        PlayerResidentBanks.restore(renderer, state.resident());
        PlayerResidentBanks.publishPose(renderer, state.pose());
    }

    void resetForLevelLoad() {
        discardPending();
        requestedPoses.clear();
        residentBanks.clear();
    }

    void discardPending() {
        pending.clear();
    }

    State capture() {
        return new State(requestedPoses, residentBanks, pending);
    }

    void restore(State state) {
        // Rewind can precede the first submission to a bank.
        residentBanks.forEach((bank, tiles) -> {
            if (!state.residentBanks().containsKey(bank)) {
                PlayerResidentBanks.restore(bindings.get(bank), tiles.initial());
                PlayerResidentBanks.publishPose(bindings.get(bank), null);
            }
        });
        resetForLevelLoad();
        requestedPoses.putAll(state.requestedPoses());
        residentBanks.putAll(state.residentBanks());
        pending.addAll(state.pending());
        residentBanks.forEach((bank, tiles) -> restoreBank(bindings.get(bank), tiles));
    }
}

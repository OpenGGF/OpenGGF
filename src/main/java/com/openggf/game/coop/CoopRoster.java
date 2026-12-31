package com.openggf.game.coop;

import com.openggf.control.PlayerInputState;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameplayLaunchTeam;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** World-owned human seats. Neither the camera nor a device change can reorder them. */
public final class CoopRoster {
    public record Seat(int slot, String bodyCode, CharacterKey character) { }
    public record Controls(long tick, CoopInputFrame previous, CoopInputFrame held) { }

    private final List<Seat> seats;
    private final PlayerInputState[] inputs;
    private Controls controls;

    public CoopRoster(GameplayLaunchTeam team) {
        int size = 1 + team.sidekicks().size();
        if (size < 2 || size > 4) throw new IllegalArgumentException("Co-op needs two to four players");
        var members = new ArrayList<Seat>(size);
        members.add(new Seat(0, team.main().persisted(), team.main()));
        for (int slot = 1; slot < size; slot++) {
            var character = team.sidekicks().get(slot - 1);
            members.add(new Seat(slot, character.persisted() + "_p" + (slot + 1), character));
        }
        seats = List.copyOf(members);
        inputs = new PlayerInputState[size];
        resetControls();
    }

    public List<Seat> seats() { return seats; }
    public Controls controls() { return controls; }
    public PlayerInputState input(int slot) { return inputs[slot]; }

    /** Commit one complete row, once per actual tick. Never called for assembly or waiting. */
    public void admit(CoopInputFrame frame) {
        restoreControls(new Controls(controls.tick() + 1, controls.held(), Objects.requireNonNull(frame)));
    }

    void resetControls() {
        controls = new Controls(0, CoopInputFrame.NEUTRAL, CoopInputFrame.NEUTRAL);
        Arrays.fill(inputs, PlayerInputState.neutral());
    }

    void restoreControls(Controls restored) {
        controls = restored;
        for (int slot = 0; slot < inputs.length; slot++) {
            inputs[slot] = controls.held().input(slot, controls.previous());
        }
    }
}

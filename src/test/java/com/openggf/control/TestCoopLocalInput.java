package com.openggf.control;

import com.openggf.game.CharacterKey;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.coop.CoopInputFrame;
import com.openggf.game.coop.CoopRoster;
import com.openggf.game.coop.CoopSession;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestCoopLocalInput {
    @Test
    void briefFourthPadTapSurvivesAndUnpluggingTheFirstDoesNotMoveAnyone() {
        var bindings = new InputBindings(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16,
                true, .35, "auto", "auto", -1, -1, -1);
        var pads = new ArrayList<>(List.of(pad(2, -1), pad(4, 1), pad(7, -1), pad(9, 0)));
        var input = new InputHandler(() -> bindings, () -> List.copyOf(pads));
        var sonic = CharacterKey.SONIC;
        CoopLocalInput.bind(input, new CoopRoster(new GameplayLaunchTeam(sonic, List.of(sonic, sonic, sonic)), CoopSession.CameraRule.PACE));
        assertEquals(new CoopInputFrame(4, 8, 4, 0), read(input));
        pads.set(3, pad(9, 1));
        input.pollPhysicalGamepads();
        pads.set(3, pad(9, 0));
        input.pollPhysicalGamepads();
        assertEquals(8, read(input).p4());
        assertEquals(0, read(input).p4());
        pads.removeFirst();
        assertEquals(new CoopInputFrame(0, 8, 4, 0), read(input));
        pads.add(pad(2, -1));
        assertEquals(new CoopInputFrame(4, 8, 4, 0), read(input));
    }

    @Test
    void onlyTheSealedRowCanSupplyGameplayKeys() {
        var input = new InputHandler(com.openggf.InputBindingFactory.standaloneSupplier(), List::of);
        var sonic = CharacterKey.SONIC;
        CoopLocalInput.bind(input, new CoopRoster(new GameplayLaunchTeam(sonic, List.of(sonic)), CoopSession.CameraRule.PACE));
        var start = input.currentBindings().p1Start();
        input.handleKeyEvent(start, org.lwjgl.glfw.GLFW.GLFW_PRESS);
        int legacyPause = org.lwjgl.glfw.GLFW.GLFW_KEY_P;
        input.handleKeyEvent(legacyPause, org.lwjgl.glfw.GLFW.GLFW_PRESS);
        CoopLocalInput.withFrame(input, CoopInputFrame.NEUTRAL, () -> {
            try (var ignored = InputHandlerInternalAccess.openInputPass(input)) {
                CoopLocalInput.prepare(input, -1, legacyPause);
                org.junit.jupiter.api.Assertions.assertTrue(CoopLocalInput.admit(input));
                org.junit.jupiter.api.Assertions.assertFalse(input.isKeyPressed(legacyPause));
                org.junit.jupiter.api.Assertions.assertFalse(input.logical().menuAccept());
                org.junit.jupiter.api.Assertions.assertFalse(input.isKeyDown(start));
                org.junit.jupiter.api.Assertions.assertFalse(input.isKeyPressed(start));
            }
        });
        org.junit.jupiter.api.Assertions.assertTrue(input.isKeyDown(start));
    }

    private static GamepadStateSource.DeviceState pad(int id, int x) {
        return GamepadStateSource.DeviceState.connected(id, "test", new boolean[0], x, 0);
    }

    private static CoopInputFrame read(InputHandler input) {
        try (var ignored = InputHandlerInternalAccess.openInputPass(input)) {
            input.refreshLogicalSnapshot();
            org.junit.jupiter.api.Assertions.assertTrue(CoopLocalInput.admit(input));
            var result = CoopLocalInput.read(input);
            input.update();
            return result;
        }
    }
}

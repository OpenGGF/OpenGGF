package com.openggf.game.coop;

import com.openggf.control.CoopInputFrame;
import com.openggf.InputBindingFactory;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.*;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestCoopLobby {
    private List<GamepadStateSource.DeviceState> devices = List.of();
    private InputHandler input;
    private CoopLobby lobby;

    private void open(Path root, String game) {
        var config = SonicConfigurationService.createStandalone(root);
        config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
        input = new InputHandler(InputBindingFactory.supplier(config), () -> devices);
        lobby = new CoopLobby(game, game);
        frame();
    }

    private void frame() {
        input.refreshLogicalSnapshot();
        lobby.update(input);
        input.update();
    }

    private void press(int key) {
        input.handleKeyEvent(key, GLFW_PRESS);
        frame();
        input.handleKeyEvent(key, GLFW_RELEASE);
        frame();
    }

    private GamepadStateSource.DeviceState pad(int id, int button) {
        boolean[] pressed = new boolean[15];
        if (button >= 0) pressed[button] = true;
        return GamepadStateSource.DeviceState.connected(id, "Xbox", pressed, 0, 0);
    }

    private void pads(int a, int b) {
        devices = List.of(pad(4, a), pad(7, b));
        frame();
        devices = List.of(pad(4, -1), pad(7, -1));
        frame();
    }

    @Test void campaignStartsKeepNativeActIndicesAndNeverExposeBonusScreens() {
        assertEquals(19, CoopStartChoice.stock(GameId.S1).size());
        assertEquals(20, CoopStartChoice.stock(GameId.S2).size());
        var locked = CoopStartChoice.stock(GameId.S3K);
        assertEquals(28, locked.size());
        assertTrue(locked.stream().noneMatch(row -> row.zone() >= 13 && row.zone() < 22));
        var disc = CoopStartChoice.stock(GameId.SCD);
        assertEquals(21, disc.size());
        assertEquals(List.of(0, 4, 9), disc.stream().limit(3).map(CoopStartChoice::act).toList());
        assertTrue(disc.stream().allMatch(choice -> choice.contentDigest() == null));
    }

    @Test void refusedStartKeepsThePartyAndAllowsAnAlternative(@TempDir Path root) {
        open(root, "s2");
        var extra = new CoopStartChoice("Local", GameId.S2, 0, 1, "ab".repeat(32));
        lobby.addStarts(List.of(extra));

        for (int round = 0; round < 2; round++) {
            press(GLFW_KEY_SPACE);
            press(GLFW_KEY_RIGHT_SHIFT);
        }
        press(GLFW_KEY_LEFT);
        press(GLFW_KEY_UP);
        press(GLFW_KEY_ENTER);
        assertFalse(lobby.closed());
        press(GLFW_KEY_ENTER);
        assertEquals(extra.start(), lobby.result().start());
        var devices = lobby.devices();
        lobby.refuseStart("Content changed");
        frame(); // The reopened menu observes the Start release before the next press.
        assertFalse(lobby.closed());
        assertNull(lobby.result());
        press(GLFW_KEY_RIGHT);
        press(GLFW_KEY_DOWN);
        press(GLFW_KEY_SPACE);
        press(GLFW_KEY_ENTER);
        assertEquals(CoopSession.Start.BEGINNING, lobby.result().start());
        assertEquals(devices, lobby.devices());
    }

    @Test void onlyReadyP1CanPickAnActAndOnlyThisSessionRemembersIt(@TempDir Path root) {
        var memory = new CoopStartPicker.Memory();
        open(root, "s2");
        lobby.rememberStarts(memory);
        pads(0, 0);
        pads(0, 0);
        pads(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT, -1);
        pads(-1, GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
        pads(GLFW_GAMEPAD_BUTTON_DPAD_DOWN, -1);
        pads(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT, -1);
        pads(0, -1);
        pads(7, -1);
        var chosen = new CoopSession.Start(1, 1);
        assertEquals(chosen, lobby.result().start());
        for (int i = 0; i < 2; i++) {
            open(root, "s2");
            if (i == 0) lobby.rememberStarts(memory);
            pads(0, 0);
            pads(0, 0);
            pads(GLFW_GAMEPAD_BUTTON_DPAD_LEFT, -1);
            pads(GLFW_GAMEPAD_BUTTON_DPAD_DOWN, -1);
            pads(1, -1);
            pads(7, -1);
            assertEquals(i == 0 ? chosen : CoopSession.Start.BEGINNING, lobby.result().start());
        }
    }

    @Test void pressedOrderSurvivesMixedFourPlayerLaunch(@TempDir Path root) {
        open(root, "s3k");
        pads(-1, 0);
        press(GLFW_KEY_RIGHT_SHIFT);
        pads(0, -1);
        press(GLFW_KEY_SPACE);
        pads(0, 0);
        press(GLFW_KEY_RIGHT_SHIFT);
        press(GLFW_KEY_SPACE);
        pads(7, -1);
        assertFalse(lobby.closed());
        pads(-1, 7);
        assertEquals(GameId.S3K, lobby.result().game());
        assertEquals(CoopSession.CameraRule.PACE, lobby.result().camera());
        assertEquals(List.of(7, CoopDevices.KEYS_TWO, 4, CoopDevices.KEYS_ONE), lobby.devices());
        var team = lobby.result().team();
        assertEquals(List.of(CharacterKey.TAILS, CharacterKey.KNUCKLES, CharacterKey.SONIC), team.sidekicks());
        CoopLocalInput.bind(input, new CoopRoster(team, CoopSession.CameraRule.PACE));
        CoopLocalInput.assign(input, lobby.devices());
        devices = List.of(pad(4, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT), pad(7, GLFW_GAMEPAD_BUTTON_DPAD_LEFT));
        input.handleKeyEvent(GLFW_KEY_UP, GLFW_PRESS);
        input.handleKeyEvent(GLFW_KEY_K, GLFW_PRESS);
        input.refreshLogicalSnapshot();
        assertTrue(CoopLocalInput.admit(input));
        assertEquals(new CoopInputFrame(4, 2, 8, 1), CoopLocalInput.read(input));
    }

    @Test void readyThenChoosingThenOutAndOnlyEmptyCanBackOut(@TempDir Path root) {
        open(root, "s1");
        pads(0, 0);
        pads(0, 0);
        pads(1, -1);
        assertEquals(2, lobby.devices().size());
        pads(1, -1);
        assertEquals(List.of(7), lobby.devices());
        pads(1, -1);
        assertFalse(lobby.closed());
        pads(-1, 1);
        pads(-1, 1);
        assertTrue(lobby.closed());
        assertNull(lobby.result());
    }

    @Test void oneKeyboardCanPickCharactersAndCamera(@TempDir Path root) {
        open(root, "s2");
        press(GLFW_KEY_SPACE);
        press(GLFW_KEY_RIGHT_SHIFT);
        press(GLFW_KEY_DOWN);
        press(GLFW_KEY_RIGHT);
        press(GLFW_KEY_SPACE);
        press(GLFW_KEY_ENTER);
        assertFalse(lobby.closed());
        press(GLFW_KEY_RIGHT_SHIFT);
        press(GLFW_KEY_ENTER);
        assertEquals(CoopSession.CameraRule.P1, lobby.result().camera());
        assertEquals(CharacterKey.TAILS, lobby.result().team().main());
        assertFalse(lobby.result().rules().specialStageEntry());
        assertFalse(lobby.result().rules().bonusStageEntry());
    }
    private void play(int first, int second) {
        devices = List.of(pad(4, first), pad(7, second));
        input.refreshLogicalSnapshot();
        CoopLocalInput.sampleMenu(input, false);
        CoopLocalInput.applyMenu(input);
        if (!CoopLocalInput.pause(input).paused()) assertTrue(CoopLocalInput.admit(input));
        input.update();
    }

    @Test void eitherPadPausesAndReconnectionDoesNotMoveOtherSeats(@TempDir Path root) {
        open(root, "s2");
        pads(0, 0);
        pads(0, 0);
        pads(7, -1);
        var roster = new CoopRoster(lobby.result().team(), CoopSession.CameraRule.PACE);
        CoopLocalInput.bind(input, roster);
        CoopLocalInput.assign(input, lobby.devices());
        var menu = assertInstanceOf(CoopPause.class, CoopLocalInput.pause(input));
        play(-1, -1);
        play(-1, GLFW_GAMEPAD_BUTTON_START);
        assertTrue(menu.paused());
        play(-1, -1);
        play(GLFW_GAMEPAD_BUTTON_START, -1);
        assertFalse(menu.paused());
        devices = List.of(pad(4, -1));
        input.refreshLogicalSnapshot();
        CoopLocalInput.sampleMenu(input, false);
        CoopLocalInput.applyMenu(input);
        if (!CoopLocalInput.pause(input).paused()) assertTrue(CoopLocalInput.admit(input));
        input.update();
        assertTrue(menu.paused());
        assertEquals(1, menu.missing());
        play(-1, -1);
        play(-1, GLFW_GAMEPAD_BUTTON_START);
        assertFalse(menu.paused());
        assertEquals(0, roster.controls().tick());
        play(-1, -1);
        play(-1, GLFW_GAMEPAD_BUTTON_START);
        play(-1, GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
        play(-1, GLFW_GAMEPAD_BUTTON_A);
        play(-1, -1);
        play(-1, GLFW_GAMEPAD_BUTTON_A);
        assertFalse(menu.paused());
        assertTrue(roster.vacant(1));
        assertEquals(1, roster.activeCount());
        roster.resetControls();
        assertTrue(roster.returns().retired(1));
        play(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT, GLFW_GAMEPAD_BUTTON_DPAD_LEFT);
        assertEquals(new CoopInputFrame(8, 0, 0, 0), CoopLocalInput.read(input));
    }

    @Test void inactiveWindowAndAnUnpluggedPadEachBlockResume(@TempDir Path root) {
        open(root, "s2");
        pads(0, 0);
        pads(0, 0);
        pads(7, -1);
        var roster = new CoopRoster(lobby.result().team(), CoopSession.CameraRule.PACE);
        CoopLocalInput.bind(input, roster);
        CoopLocalInput.assign(input, lobby.devices());
        var menu = assertInstanceOf(CoopPause.class, CoopLocalInput.pause(input));
        play(-1, -1);
        assertTrue(CoopLocalInput.windowActive(input, false));
        assertFalse(menu.paused(), "The host requests a pause between passes");
        CoopLocalInput.applyMenu(input);
        assertTrue(menu.paused());
        play(GLFW_GAMEPAD_BUTTON_START, -1);
        assertTrue(menu.paused());
        assertTrue(CoopLocalInput.windowActive(input, true));
        devices = List.of(pad(4, -1));
        input.refreshLogicalSnapshot();
        CoopLocalInput.sampleMenu(input, false);
        CoopLocalInput.applyMenu(input);
        assertEquals(1, menu.missing());
        assertEquals(1, CoopLocalInput.pass(input));
        assertThrows(IllegalStateException.class, () -> menu.apply(new CoopEvent(1, CoopEvent.Kind.RESUME, 0, 2)));
        play(-1, -1);
        play(-1, GLFW_GAMEPAD_BUTTON_START);
        assertFalse(menu.paused());
    }

    @Test void aHeldActionStaysHeldAtTheSpecialStageInputBoundary(@TempDir Path root) {
        open(root, "s2");
        var roster = new CoopRoster(new com.openggf.game.GameplayLaunchTeam(
                CharacterKey.SONIC, List.of(CharacterKey.TAILS)), CoopSession.CameraRule.PACE);
        CoopLocalInput.bind(input, roster);
        var held = new CoopInputFrame(0x40, 0x10, 0, 0);
        CoopLocalInput.withFrame(input, held, () -> {
            assertTrue(CoopLocalInput.admit(input));
            roster.admit(CoopLocalInput.read(input), CoopLocalInput.previous(input));
            assertNotEquals(0, roster.input(0).actionPressedMask());
        });
        roster.resetControls();
        for (int i = 0; i < 600; i++) {
            CoopLocalInput.withFrame(input, held, () -> {
                assertTrue(CoopLocalInput.admit(input));
                var stage = com.openggf.game.SpecialStageInputMapper.map(input.logical());
                assertEquals(0x40, stage.p1Held());
                assertEquals(0x10, stage.p2Held());
                assertEquals(0, stage.p1Pressed());
            });
        }
        assertEquals(601, CoopLocalInput.pass(input));
        assertEquals(0, roster.controls().tick());
    }

    @Test void departingPilotKeepsSeatInputsOnTheirOwnBodies(@TempDir Path root) {
        open(root, "scd");
        pads(0, 0);
        pads(0, 0);
        pads(7, -1);
        var roster = new CoopRoster(lobby.result().team(), CoopSession.CameraRule.PACE);
        CoopLocalInput.bind(input, roster);
        CoopLocalInput.assign(input, lobby.devices());
        var menu = assertInstanceOf(CoopPause.class, CoopLocalInput.pause(input));
        var rows = java.util.stream.IntStream.range(0, 5)
                .mapToObj(i -> new CoopInputFrame(4, 8, 0, 0)).toList();
        assertTrue(CoopLocalInput.assemble(i -> i == 2 ? java.util.OptionalInt.empty()
                : java.util.OptionalInt.of(0)).isEmpty());
        for (int i = 0; i < rows.size(); i++) {
            if (i == 2) {
                assertThrows(IllegalStateException.class, () -> menu.apply(new CoopEvent(1, CoopEvent.Kind.LEAVE, 0)));
                menu.apply(new CoopEvent(2, CoopEvent.Kind.LEAVE, 0, 1));
            }
            int pilot = i < 2 ? 4 : 8;
            CoopLocalInput.withFrame(input, rows.get(i), () -> {
                assertTrue(CoopLocalInput.admit(input));
                assertEquals(new CoopInputFrame(4, 8, 0, 0), CoopLocalInput.read(input));
                assertEquals(pilot, CoopInputFrame.encode(input.logical().player1()));
                roster.admit(CoopLocalInput.read(input), CoopLocalInput.previous(input));
                assertEquals(pilot == 4 ? 4 : 0, CoopInputFrame.encode(roster.input(0)));
                assertEquals(8, CoopInputFrame.encode(roster.input(1)));
            });
            assertEquals(i + 1, CoopLocalInput.pass(input));
        }
        play(GLFW_GAMEPAD_BUTTON_DPAD_LEFT, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT);
        assertEquals(new CoopInputFrame(0, 8, 0, 0), CoopLocalInput.read(input));
        assertEquals(8, CoopInputFrame.encode(input.logical().player1()));
        assertThrows(IllegalStateException.class, () -> menu.apply(new CoopEvent(6, CoopEvent.Kind.LEAVE, 1)));
    }
}

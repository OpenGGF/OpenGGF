package com.openggf.control;

import com.openggf.InputBindingFactory;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.platform.text.Composition;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** Real callback/poll -> scoped owner -> acknowledgment boundary, independent of scene drain. */
class TestOrderedPhysicalGameplayInput {
    private final SonicConfigurationService config = SonicConfigurationService.createStandalone();
    private final Pads pads = new Pads();
    private final InputHandler input;
    TestOrderedPhysicalGameplayInput() {
        config.setConfigValue(SonicConfiguration.P1_A, GLFW_KEY_SPACE);
        config.setConfigValue(SonicConfiguration.P1_B, GLFW_KEY_Z);
        config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
        config.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER1, "auto");
        config.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER2, "none");
        input = new InputHandler(InputBindingFactory.supplier(config), pads);
        sample();
    }
    private void key(int code, boolean down) { input.handleKeyEvent(code, down ? GLFW_PRESS : GLFW_RELEASE); }
    private PlayerInputState sample() {
        try (var pass = InputHandlerInternalAccess.openInputPass(input)) {
            input.refreshLogicalSnapshot();
            var result = input.logical().player1();
            input.update();
            return result;
        }
    }
    @Test void triggerTapsSurviveBetweenPollsAndShareOneHeroesSwitchEdgeWithTheLegacyKeys() {
        pads.leftTrigger = 1;
        input.pollPhysicalGamepads();
        pads.leftTrigger = -1;
        input.pollPhysicalGamepads();
        assertEquals(InputActionMasks.ACTION_X, sample().actionPressedMask());
        assertEquals(-1, input.heroesSwitchPress(GLFW_KEY_A, GLFW_KEY_S));
        assertFalse(input.logical().player1().startHeld());
        assertEquals(PlayerInputState.neutral(), sample());
        assertEquals(0, input.heroesSwitchPress(GLFW_KEY_A, GLFW_KEY_S));
        key(GLFW_KEY_A, true);
        pads.rightTrigger = 1;
        try (var pass = InputHandlerInternalAccess.openInputPass(input)) {
            input.refreshLogicalSnapshot();
            assertEquals(InputActionMasks.ACTION_Z, input.logical().player1().actionPressedMask());
            assertEquals(0, input.heroesSwitchPress(GLFW_KEY_A, GLFW_KEY_S), "opposite directions cancel");
            input.update();
        }
    }
    @Test void callbackTapSurvivesPhysicalSceneDrainAndHostHandoff() {
        key(GLFW_KEY_SPACE, true); key(GLFW_KEY_SPACE, false);
        assertEquals(2, input.capturePhysicalInput().events().size());
        try (var host = InputHandlerInternalAccess.openHostInputPass(input)) {
            input.refreshLogicalSnapshot();
            assertFalse(input.isPhysicalKeyDown(GLFW_KEY_SPACE));
            assertEquals(0, input.logical().player1().actionHeldMask(), "host still sees physical held state");
            host.handoff(() -> {
                var pressed = sample();
                assertEquals(InputActionMasks.ACTION_A, pressed.actionHeldMask());
                assertEquals(InputActionMasks.ACTION_A, pressed.actionPressedMask());
            });
        }
        assertEquals(PlayerInputState.neutral(), sample(), "ordered release follows on the next owner pass");
        assertEquals(PlayerInputState.neutral(), sample());
    }
    @Test void repeatedTapsRetainOrderAndSimultaneousKeysShareTheFirstSample() {
        key(GLFW_KEY_SPACE, true); key(GLFW_KEY_Z, true);
        key(GLFW_KEY_SPACE, false); key(GLFW_KEY_Z, false);
        key(GLFW_KEY_SPACE, true); key(GLFW_KEY_SPACE, false);
        assertEquals(InputActionMasks.ACTION_A | InputActionMasks.ACTION_B, sample().actionPressedMask());
        assertEquals(PlayerInputState.neutral(), sample());
        assertEquals(InputActionMasks.ACTION_A, sample().actionPressedMask());
        assertEquals(PlayerInputState.neutral(), sample());
    }
    @Test void padTapBetweenLogicalSamplesSurvivesAllObservedPolls() {
        pads.b = true; input.pollPhysicalGamepads();
        pads.b = false; input.pollPhysicalGamepads();
        assertEquals(InputActionMasks.ACTION_B, sample().actionPressedMask());
        assertEquals(PlayerInputState.neutral(), sample());
    }
    @Test void textClaimAfterHostObservationDiscardsKeyboardTapButKeepsPadTap() {
        key(GLFW_KEY_SPACE, true); key(GLFW_KEY_SPACE, false);
        pads.b = true; input.pollPhysicalGamepads();
        pads.b = false; input.pollPhysicalGamepads();
        try (var host = InputHandlerInternalAccess.openHostInputPass(input)) {
            input.refreshLogicalSnapshot(); input.captureKeyboardText();
            host.handoff(() -> assertEquals(InputActionMasks.ACTION_B, sample().actionPressedMask()));
        }
        for (int i = 0; i < 4; i++) assertEquals(PlayerInputState.neutral(), sample());
    }
    @Test void textClaimWithdrawnBeforeRefreshCannotResurrectAnEarlierTap() {
        key(GLFW_KEY_SPACE, true); key(GLFW_KEY_SPACE, false);
        Object owner = new Object();
        var lease = InputHandlerInternalAccess.captureKeyboardText(input, owner);
        lease.close(); InputHandlerInternalAccess.releaseKeyboardText(input, owner);
        for (int i = 0; i < 4; i++) assertEquals(PlayerInputState.neutral(), sample());
    }
    @Test void compositionDiscardsTapsQueuedBeforeItStarted() {
        for (int tap = 0; tap < 3; tap++) { key(GLFW_KEY_SPACE, true); key(GLFW_KEY_SPACE, false); }
        var text = InputHandlerInternalAccess.textInput(input);
        text.claim(this);
        text.preedit(Composition.fromCodepoints(new int[] {'a'}, new int[] {1}, 0, 0));
        assertEquals(PlayerInputState.neutral(), sample());
        text.preedit(Composition.EMPTY); text.endEvents();
        for (int i = 0; i < 8; i++) assertEquals(PlayerInputState.neutral(), sample());
    }
    @Test void modalHostAcknowledgmentDiscardsTheWholePendingSequence() {
        key(GLFW_KEY_SPACE, true); key(GLFW_KEY_SPACE, false);
        key(GLFW_KEY_SPACE, true); key(GLFW_KEY_SPACE, false);
        try (var host = InputHandlerInternalAccess.openHostInputPass(input)) {
            input.refreshLogicalSnapshot(); input.update();
        }
        for (int i = 0; i < 4; i++) assertEquals(PlayerInputState.neutral(), sample());
    }
    @Test void abortedConsumerDoesNotAcknowledgeItsSelectedPrefix() {
        key(GLFW_KEY_SPACE, true); key(GLFW_KEY_SPACE, false);
        try (var pass = InputHandlerInternalAccess.openInputPass(input)) {
            input.refreshLogicalSnapshot(); input.refreshLogicalSnapshot();
            assertEquals(InputActionMasks.ACTION_A, input.logical().player1().actionPressedMask());
        }
        assertEquals(InputActionMasks.ACTION_A, sample().actionPressedMask());
        assertEquals(PlayerInputState.neutral(), sample());
    }
    @Test void replayPublicationAndReleaseDiscardPendingKeyboardAndPadTaps() {
        key(GLFW_KEY_SPACE, true); key(GLFW_KEY_SPACE, false);
        pads.b = true; input.pollPhysicalGamepads(); pads.b = false; input.pollPhysicalGamepads();
        var recorded = LogicalInputSnapshot.neutral();
        try (var pass = InputHandlerInternalAccess.openInputPass(input)) {
            input.refreshLogicalSnapshot(); input.setLogicalOverride(recorded);
            input.refreshLogicalSnapshot(); assertSame(recorded, input.logical());
            input.clearLogicalOverride(); input.refreshLogicalSnapshot();
            assertEquals(PlayerInputState.neutral(), input.logical().player1());
        }
        assertEquals(PlayerInputState.neutral(), sample());
    }
    @Test void controllerClaimDiscardsPadSequenceWithoutTakingKeyboardSequence() {
        pads.b = true; input.pollPhysicalGamepads(); pads.b = false; input.pollPhysicalGamepads();
        key(GLFW_KEY_SPACE, true); key(GLFW_KEY_SPACE, false);
        InputHandlerInternalAccess.suppressGamepad(input, true);
        assertEquals(InputActionMasks.ACTION_A, sample().actionPressedMask());
        InputHandlerInternalAccess.suppressGamepad(input, false);
        assertEquals(PlayerInputState.neutral(), sample());
    }
    @Test void focusClearInvalidatesTheSequenceRatherThanAdmittingGhostPresses() {
        key(GLFW_KEY_SPACE, true); key(GLFW_KEY_SPACE, false);
        input.clearKeyState();
        assertEquals(PlayerInputState.neutral(), sample());
        key(GLFW_KEY_SPACE, true);
        assertEquals(InputActionMasks.ACTION_A, sample().actionPressedMask());
    }
    @Test void keyboardPlayersShareSimultaneousAdmissionWithoutSharingTheirControls() {
        config.setConfigValue(SonicConfiguration.P2_A, GLFW_KEY_F); sample();
        key(GLFW_KEY_SPACE, true); key(GLFW_KEY_F, true);
        key(GLFW_KEY_SPACE, false); key(GLFW_KEY_F, false);
        try (var pass = InputHandlerInternalAccess.openInputPass(input)) {
            input.refreshLogicalSnapshot();
            assertEquals(InputActionMasks.ACTION_A, input.logical().player1().actionPressedMask());
            assertEquals(InputActionMasks.ACTION_A, input.logical().player2().actionPressedMask());
            input.update();
        }
        assertEquals(PlayerInputState.neutral(), sample());
    }
    @Test void observedStickTapUsesTheExistingDeadzoneAndDirectionMapping() {
        pads.x = 1; input.pollPhysicalGamepads();
        pads.x = 0; input.pollPhysicalGamepads();
        assertEquals(com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT, sample().pressedMask());
        assertEquals(PlayerInputState.neutral(), sample());
    }
    @Test void retiringAControllerDiscardsItsPendingTapsButKeepsKeyboardInput() {
        pads.b = true; input.pollPhysicalGamepads(); pads.b = false; input.pollPhysicalGamepads();
        key(GLFW_KEY_SPACE, true); key(GLFW_KEY_SPACE, false);
        pads.connected = false; input.pollPhysicalGamepads();
        assertEquals(InputActionMasks.ACTION_A, sample().actionPressedMask());
        assertEquals(PlayerInputState.neutral(), sample());
    }
    @Test void bindingChangeRebaselinesRatherThanReinterpretingAnOldTap() {
        key(GLFW_KEY_SPACE, true); key(GLFW_KEY_SPACE, false);
        config.setConfigValue(SonicConfiguration.P1_A, GLFW_KEY_X);
        assertEquals(PlayerInputState.neutral(), sample());
        key(GLFW_KEY_X, true);
        assertEquals(InputActionMasks.ACTION_A, sample().actionPressedMask());
    }
    @Test void overflowingAnUnacknowledgedIntervalCannotInventAPartialTap() {
        for (int i = 0; i < 2050; i++) { key(GLFW_KEY_SPACE, true); key(GLFW_KEY_SPACE, false); }
        assertEquals(PlayerInputState.neutral(), sample());
        key(GLFW_KEY_SPACE, true);
        assertEquals(InputActionMasks.ACTION_A, sample().actionPressedMask());
    }
    @Test void releasedFixedMenuKeysKeepTheirUIAuthorityOverReboundGameplayActions() {
        config.setConfigValue(SonicConfiguration.P1_C, GLFW_KEY_ENTER);
        config.setConfigValue(SonicConfiguration.RIGHT, GLFW_KEY_LEFT);
        config.setConfigValue(SonicConfiguration.LEFT, GLFW_KEY_RIGHT);
        sample();
        key(GLFW_KEY_ENTER, true); key(GLFW_KEY_LEFT, true);
        key(GLFW_KEY_ENTER, false); key(GLFW_KEY_LEFT, false);
        try (var pass = InputHandlerInternalAccess.openInputPass(input)) {
            input.refreshLogicalSnapshot();
            assertTrue(MenuInput.accept(input));
            assertFalse(MenuInput.back(input), "fixed Enter must not become gameplay C/Back");
            assertTrue(MenuInput.left(input));
            assertFalse(MenuInput.right(input), "fixed Left must not become gameplay Right");
            assertFalse(MenuInput.textAccept(input), "physical text controls do not borrow gameplay admission");
            input.update();
        }
        assertEquals(PlayerInputState.neutral(), sample());
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void fixedEnterRemainsPhysicalDuringNeutralReplayWhetherGameplayBoundOrUnbound(boolean bound) {
        config.resetToDefaults(); // Standalone config otherwise inherits the local P2 Start = Enter.
        config.setConfigValue(SonicConfiguration.START, -1);
        config.setConfigValue(SonicConfiguration.P2_START, -1);
        config.setConfigValue(SonicConfiguration.P1_C, bound ? GLFW_KEY_ENTER : -1);
        sample();
        assertEquals(bound ? GLFW_KEY_ENTER : -1, input.currentBindings().p1C());
        assertEquals(-1, input.currentBindings().p1Start());
        assertEquals(-1, input.currentBindings().p2Start());
        input.setLogicalOverride(LogicalInputSnapshot.neutral());
        key(GLFW_KEY_ENTER, true);
        try (var pass = InputHandlerInternalAccess.openInputPass(input)) {
            input.refreshLogicalSnapshot();
            assertEquals(PlayerInputState.neutral(), input.logical().player1());
            assertTrue(input.isPhysicalKeyPressed(GLFW_KEY_ENTER));
            assertTrue(MenuInput.accept(input), "fixed Enter must retain physical authority under replay");
            assertTrue(MenuInput.textAccept(input), "text controls remain independently physical");
            key(GLFW_KEY_ENTER, false);
            input.refreshLogicalSnapshot();
            assertFalse(MenuInput.accept(input), "a same-pass physical release withdraws confirmation");
            assertFalse(MenuInput.textAccept(input));
            input.update();
        }
        input.clearLogicalOverride();
        assertEquals(PlayerInputState.neutral(), sample(), "replay-owned physical input must not leak");
    }

    @Test void initiallyHeldReleaseRepressAndOpposingDirectionsKeepTheirOrderedSamples() {
        int left = config.getInt(SonicConfiguration.LEFT);
        int right = config.getInt(SonicConfiguration.RIGHT);
        key(left, true);
        assertEquals(com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT, sample().pressedMask());
        key(left, false); key(left, true); key(right, true);
        assertEquals(0, sample().heldMask(), "initially held release cannot collapse into its repress");
        var both = sample();
        assertEquals(com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT
                | com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT, both.heldMask());
        assertEquals(both.heldMask(), both.pressedMask());
        assertEquals(0, sample().pressedMask());
    }

    @Test void nativeMenuReadsShareAdmissionWhileHostAndTextReadsStayPhysical() {
        int left = config.getInt(SonicConfiguration.LEFT);
        int down = config.getInt(SonicConfiguration.DOWN);
        key(left, true); key(left, false); key(down, true);
        try (var host = InputHandlerInternalAccess.openHostInputPass(input)) {
            input.refreshLogicalSnapshot();
            assertTrue(input.isKeyPressed(down), "host shortcuts still observe the physical edge");
            host.handoff(() -> {
                try (var pass = InputHandlerInternalAccess.openInputPass(input)) {
                    input.refreshLogicalSnapshot();
                    assertTrue(input.isPhysicalKeyPressed(down));
                    assertTrue(MenuInput.textDown(input), "text UI has an independent physical owner");
                    assertFalse(InputHandlerInternalAccess.nativeMenuKeyPressed(input, down));
                    assertFalse(input.isDirectionHeld(down,
                            com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_DOWN));
                    assertTrue(InputHandlerInternalAccess.nativeMenuKeyPressed(input, left));
                    input.refreshLogicalSnapshot();
                    assertFalse(InputHandlerInternalAccess.nativeMenuKeyPressed(input, down),
                            "rereading cannot pull a later edge into this prefix");
                    input.update();
                }
            });
        }
        try (var pass = InputHandlerInternalAccess.openInputPass(input)) {
            input.refreshLogicalSnapshot();
            assertTrue(InputHandlerInternalAccess.nativeMenuKeyPressed(input, down));
            assertTrue(input.isDirectionHeld(down,
                    com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_DOWN));
            assertFalse(input.isPhysicalKeyPressed(down), "the host edge was already acknowledged");
            input.update();
        }
        try (var pass = InputHandlerInternalAccess.openInputPass(input)) {
            input.refreshLogicalSnapshot();
            assertFalse(InputHandlerInternalAccess.nativeMenuKeyPressed(input, down), "held is not another edge");
            input.update();
        }
    }

    @Test void nativeMenuReplayAndTextClaimsCannotReintroduceLiveBoundKeyEdges() {
        int down = config.getInt(SonicConfiguration.DOWN);
        key(down, true);
        input.setLogicalOverride(LogicalInputSnapshot.neutral());
        try (var pass = InputHandlerInternalAccess.openInputPass(input)) {
            input.refreshLogicalSnapshot();
            assertFalse(InputHandlerInternalAccess.nativeMenuKeyPressed(input, down));
            assertFalse(input.isDirectionHeld(down,
                    com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_DOWN));
            assertTrue(MenuInput.textDown(input));
            input.clearLogicalOverride();
            input.refreshLogicalSnapshot();
            assertFalse(InputHandlerInternalAccess.nativeMenuKeyPressed(input, down));
            input.update();
        }
        key(down, false); key(down, true);
        input.captureKeyboardText();
        try (var pass = InputHandlerInternalAccess.openInputPass(input)) {
            input.refreshLogicalSnapshot();
            assertFalse(InputHandlerInternalAccess.nativeMenuKeyPressed(input, down));
            assertFalse(input.isDirectionHeld(down,
                    com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_DOWN));
            input.update();
        }
    }

    private static final class Pads implements GamepadStateSource {
        boolean b;
        boolean connected = true;
        float x;
        float leftTrigger = -1, rightTrigger = -1;
        public List<DeviceState> pollDevices() {
            if (!connected) return List.of();
            boolean[] buttons = new boolean[GLFW_GAMEPAD_BUTTON_LAST + 1];
            buttons[GLFW_GAMEPAD_BUTTON_A] = b;
            return List.of(DeviceState.connected(0, "pad", buttons,
                    new float[]{x, 0, 0, 0, leftTrigger, rightTrigger}));
        }
    }

    /** Discarding everything at once must equal discarding each control in turn. */
    @Test
    void discardingAllControlsMatchesDiscardingEachOne() {
        var random = new java.util.Random(7);
        for (int round = 0; round < 200; round++) {
            var whole = new OrderedGameplayInput();
            var each = new OrderedGameplayInput();
            OrderedGameplayInput.Sample wholeSample = null, eachSample = null;
            // Some rounds pass the journal's 4096-transition limit without an acknowledgment.
            int steps = round % 20 == 0 ? 6000 : 120;
            for (int step = 0; step < steps; step++) {
                int operation = random.nextInt(steps == 6000 && step < 5900 ? 1 : 12);
                if (operation < 8) {
                    int control = random.nextInt(OrderedGameplayInput.CONTROL_COUNT);
                    boolean down = random.nextBoolean();
                    whole.observe(control, down);
                    each.observe(control, down);
                } else if (operation == 8) {
                    wholeSample = whole.sample();
                    eachSample = each.sample();
                } else if (operation == 9 && wholeSample != null) {
                    whole.acknowledge(wholeSample);
                    each.acknowledge(eachSample);
                    wholeSample = eachSample = null;
                } else if (operation >= 10) {
                    whole.discardAll(wholeSample);
                    each.discard(control -> true, eachSample);
                    each.acknowledge(new OrderedGameplayInput.Sample(null, each.sample().held, 0));
                }
                if (wholeSample != null) {
                    assertEquals(eachSample.previous, wholeSample.previous);
                    assertEquals(eachSample.held, wholeSample.held);
                }
                if (steps == 120 || step >= 5900) {
                    var expected = each.sample();
                    var actual = whole.sample();
                    assertEquals(expected.previous, actual.previous);
                    assertEquals(expected.held, actual.held);
                    assertEquals(expected.through, actual.through);
                }
            }
        }
    }
}

package com.openggf.control;

import com.openggf.platform.HostGamepads;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.Objects;

import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_AXIS_LEFT_TRIGGER;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_A;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_B;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_BACK;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_DPAD_DOWN;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_DPAD_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_DPAD_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_DPAD_UP;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_LEFT_BUMPER;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_THUMB;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_START;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_X;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_Y;

public class GamepadInputManager {
    private final GamepadStateSource stateSource;
    private List<GamepadStateSource.DeviceState> physicalDevices = List.of();
    private boolean physicalSampleSinceLogicalPoll;
    private PlayerInputState previousP1 = PlayerInputState.neutral();
    private PlayerInputState previousP2 = PlayerInputState.neutral();
    private boolean previousDebugModeButtonHeld;
    private boolean debugModeTogglePressed;
    private boolean rewindHeld;
    private boolean previousBackButtonHeld;
    private boolean backButtonPressed;
    private boolean previousFrameStepButtonHeld;
    private boolean frameStepTogglePressed;
    // Presentation history is per physical device, independent of gameplay mappings
    // and replay overrides. Connecting a pad establishes a baseline, not an action.
    private final Map<Integer, Long> presentationHeld = new HashMap<>();
    private final Set<Integer> connectedIdsScratch = new HashSet<>();
    private boolean presentationPress;
    private String presentationName = "";
    private List<GamepadStateSource.DeviceState> lastObservedDevices;
    private InputBindings lastObservedBindings;
    private GameplayObservation lastObservation;
    private static final List<Integer> NO_OWNERS = List.of(-1, -1);
    private static final List<Integer> TOUCH_OWNERS = List.of(TouchControls.DEVICE_ID, -1);
    private static final GameplayObservation NEUTRAL_OBSERVATION =
            new GameplayObservation(LogicalInputSnapshot.neutral(), NO_OWNERS);

    private ControllerPromptStyle presentationStyle = ControllerPromptStyle.forName("");
    // Pads currently assigned to logical players, for per-player button prompts.
    private final ControllerPromptStyle[] playerStyles = new ControllerPromptStyle[2];
    private final boolean[] playerPrimary = new boolean[2];

    /** Physical buttons that produce the logical Genesis actions; prompts and mapping share them. */
    static final int ACTION_A_BUTTON = GLFW_GAMEPAD_BUTTON_X;
    static final int ACTION_B_BUTTON = GLFW_GAMEPAD_BUTTON_A;
    static final int ACTION_C_BUTTON = GLFW_GAMEPAD_BUTTON_B;
    // The triggers keep their Heroes directions. North and the bumpers retain their host shortcuts.
    static final int ACTION_X_AXIS = GLFW_GAMEPAD_AXIS_LEFT_TRIGGER;
    static final int ACTION_Y_BUTTON = GLFW_GAMEPAD_BUTTON_RIGHT_THUMB;
    static final int ACTION_Z_AXIS = GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER;
    static final int START_BUTTON = GLFW_GAMEPAD_BUTTON_START;
    static final int REWIND_BUTTON = GLFW_GAMEPAD_BUTTON_LEFT_BUMPER;
    /** Trigger axes rest at -1; past this they count as pulled. */
    static final float TRIGGER_PULLED = 0.5f;

    ControllerPromptStyle presentationStyle() { return presentationStyle; }

    /** Prompt family of the pad assigned to a logical player at the last poll, or null. */
    ControllerPromptStyle playerStyle(int player) { return playerStyles[player]; }

    /** Whether that player's pad is the primary pad, which owns the shared rewind bumper. */
    boolean playerPadIsPrimary(int player) { return playerPrimary[player]; }

    public GamepadInputManager(GamepadStateSource stateSource) {
        this.stateSource = Objects.requireNonNull(stateSource, "stateSource");
    }

    // Only the host's scoped input pass may roll back an unacknowledged mapping.
    // Physical observation and prompt-family history are deliberately independent.
    record LogicalHistory(PlayerInputState p1, PlayerInputState p2,
                          boolean debugHeld, boolean debugPressed, boolean rewind,
                          boolean backHeld, boolean backPressed, boolean stepHeld, boolean stepPressed) {
        LogicalHistory withPlayerStatesFrom(LogicalHistory observed) {
            return new LogicalHistory(observed.p1, observed.p2, debugHeld, debugPressed, rewind,
                    backHeld, backPressed, stepHeld, stepPressed);
        }
    }

    LogicalHistory logicalHistory() {
        return new LogicalHistory(previousP1, previousP2,
                previousDebugModeButtonHeld, debugModeTogglePressed, rewindHeld,
                previousBackButtonHeld, backButtonPressed, previousFrameStepButtonHeld, frameStepTogglePressed);
    }

    void restoreLogicalHistory(LogicalHistory history) {
        previousP1 = history.p1(); previousP2 = history.p2();
        previousDebugModeButtonHeld = history.debugHeld(); debugModeTogglePressed = history.debugPressed();
        rewindHeld = history.rewind();
        previousBackButtonHeld = history.backHeld(); backButtonPressed = history.backPressed();
        previousFrameStepButtonHeld = history.stepHeld(); frameStepTogglePressed = history.stepPressed();
    }

    public LogicalInputSnapshot poll(InputBindings bindings) {
        List<GamepadStateSource.DeviceState> connected = physicalSampleSinceLogicalPoll
                ? physicalDevices : pollPhysicalDevices(bindings);
        physicalSampleSinceLogicalPoll = false;
        boolean touch = touchPadActive();
        if (bindings == null || (!bindings.controllerEnabled() && !touch)) {
            resetPreviousStates();
            return LogicalInputSnapshot.ofPlayers(PlayerInputState.neutral(), PlayerInputState.neutral());
        }

        trackPresentation(connected, bindings.controllerDeadzone());
        int nextPad = 0;
        java.util.Arrays.fill(playerStyles, null);
        java.util.Arrays.fill(playerPrimary, false);

        PlayerInputState p1 = PlayerInputState.neutral();
        if (touch || (isAuto(bindings.controllerPlayer1()) && nextPad < connected.size())) {
            assign(0, connected.get(nextPad), nextPad == 0);
            p1 = mapDevice(connected.get(nextPad++), bindings.controllerDeadzone(), previousP1);
        }

        PlayerInputState p2 = PlayerInputState.neutral();
        if (isAuto(bindings.controllerPlayer2()) && nextPad < connected.size()) {
            assign(1, connected.get(nextPad), nextPad == 0);
            p2 = mapDevice(connected.get(nextPad), bindings.controllerDeadzone(), previousP2);
        }

        previousP1 = p1;
        previousP2 = p2;

        GamepadStateSource.DeviceState primary = connected.isEmpty() ? null : connected.get(0);
        boolean debugModeHeld = primary != null && primary.buttonDown(GLFW_GAMEPAD_BUTTON_Y);
        debugModeTogglePressed = debugModeHeld && !previousDebugModeButtonHeld;
        previousDebugModeButtonHeld = debugModeHeld;
        rewindHeld = primary != null && primary.buttonDown(REWIND_BUTTON);

        boolean backButtonHeld = primary != null && primary.buttonDown(GLFW_GAMEPAD_BUTTON_BACK);
        backButtonPressed = backButtonHeld && !previousBackButtonHeld;
        previousBackButtonHeld = backButtonHeld;

        boolean frameStepButtonHeld = primary != null && primary.buttonDown(GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER);
        frameStepTogglePressed = frameStepButtonHeld && !previousFrameStepButtonHeld;
        previousFrameStepButtonHeld = frameStepButtonHeld;

        return LogicalInputSnapshot.ofPlayers(p1, p2);
    }

    /**
     * Edge-triggered: true only on the frame the North face button (Y / Triangle)
     * transitions to held on the primary connected pad. Mirrors the Debug Movement
     * toggle keyboard binding ({@code debug.keys.debugMode}).
     */
    public boolean isDebugModeTogglePressed() {
        return debugModeTogglePressed;
    }

    /**
     * Held state of the left bumper (L1) on the primary connected pad. Mirrors the
     * live-rewind hold-key keyboard binding ({@code rewind.liveKey}).
     */
    public boolean isRewindHeld() {
        return rewindHeld;
    }

    /**
     * Edge-triggered: true only on the frame the Back/Select/View button transitions
     * to held on the primary connected pad. Mirrors the main-menu options-panel Tab
     * toggle ({@link com.openggf.game.MasterTitleScreen} / {@link com.openggf.game.LaunchConfigPanel}).
     */
    public boolean isBackButtonPressed() {
        return backButtonPressed;
    }

    /**
     * Edge-triggered: true only on the frame the right bumper (RB/R1) transitions to
     * held on the primary connected pad. Mirrors the frame-advance keyboard binding
     * ({@code debug.keys.frameStep}).
     */
    public boolean isFrameStepTogglePressed() {
        return frameStepTogglePressed;
    }

    boolean hasPresentationPress() {
        return presentationPress;
    }

    private void trackPresentation(List<GamepadStateSource.DeviceState> connected, double deadzone) {
        presentationPress = false;
        boolean hasHardware = false;
        for (int i = 0, n = connected.size(); i < n; i++) {
            if (connected.get(i).joystickId() != TouchControls.DEVICE_ID) {
                hasHardware = true;
                break;
            }
        }
        if (!hasHardware) {
            if (!presentationHeld.isEmpty()) presentationHeld.clear();
            return;
        }
        connectedIdsScratch.clear();
        for (int d = 0, n = connected.size(); d < n; d++) {
            GamepadStateSource.DeviceState device = connected.get(d);
            int id = device.joystickId();
            if (id == TouchControls.DEVICE_ID) continue;
            connectedIdsScratch.add(id);
            Long previous = presentationHeld.get(id);
            long held = 0;
            for (int i = 0; i < 32; i++) {
                if (device.buttonDown(i)) {
                    held |= 1L << i;
                }
            }
            // Hysteresis requires returning toward centre before the same stick
            // direction can count again, avoiding prompt flicker at the deadzone.
            float ly = device.leftY();
            float lx = device.leftX();
            long prevBits = previous != null ? previous : 0L;
            if (-ly > ((prevBits & (1L << 32)) != 0 ? deadzone * 0.5 : deadzone)) held |= 1L << 32;
            if (ly > ((prevBits & (1L << 33)) != 0 ? deadzone * 0.5 : deadzone)) held |= 1L << 33;
            if (-lx > ((prevBits & (1L << 34)) != 0 ? deadzone * 0.5 : deadzone)) held |= 1L << 34;
            if (lx > ((prevBits & (1L << 35)) != 0 ? deadzone * 0.5 : deadzone)) held |= 1L << 35;
            if (device.leftTrigger() > TRIGGER_PULLED) held |= 1L << 36;
            if (device.rightTrigger() > TRIGGER_PULLED) held |= 1L << 37;
            if ((previous != null && (held & ~previous) != 0)
                    || (stateSource instanceof TouchControls && previous == null && held != 0)) {
                presentationPress = true;
                if (!presentationName.equals(device.name())) {
                    presentationName = device.name();
                    presentationStyle = ControllerPromptStyle.forName(presentationName);
                }
            }
            presentationHeld.put(id, held);
        }
        presentationHeld.keySet().retainAll(connectedIdsScratch);
    }

    private void assign(int player, GamepadStateSource.DeviceState device, boolean primary) {
        playerStyles[player] = device.joystickId() == TouchControls.DEVICE_ID
                ? ControllerPromptStyle.TOUCH : ControllerPromptStyle.forName(device.name());
        playerPrimary[player] = primary;
    }

    /**
     * Samples complete physical devices independently of Genesis assignments. The outer
     * event loop may call this more often than simulation ticks; the next logical poll
     * reuses this sample once, then resumes sampling if no new event-loop poll occurred.
     */
    List<GamepadStateSource.DeviceState> pollPhysicalDevices(InputBindings bindings) {
        var devices = stateSource instanceof TouchControls touch
                ? touch.pollDevices(bindings != null && bindings.controllerEnabled(),
                        bindings != null && !isAuto(bindings.controllerPlayer1())) : stateSource.pollDevices();
        if (devices.isEmpty()) {
            physicalDevices = List.of();
            physicalSampleSinceLogicalPoll = true;
            return physicalDevices;
        }
        boolean allConnected = true;
        for (int i = 0, n = devices.size(); i < n; i++) {
            var device = devices.get(i);
            if (device == null || !device.connected()) {
                allConnected = false;
                break;
            }
        }
        if (allConnected) {
            physicalDevices = List.copyOf(devices);
        } else {
            List<GamepadStateSource.DeviceState> connected = new ArrayList<>(devices.size());
            for (int i = 0, n = devices.size(); i < n; i++) {
                var device = devices.get(i);
                if (device != null && device.connected()) {
                    connected.add(device);
                }
            }
            physicalDevices = List.copyOf(connected);
        }
        physicalSampleSinceLogicalPoll = true;
        return physicalDevices;
    }

    // Touch supplies a single virtual player-one pad. Only hardware pads follow
    // controller preferences, both here and in ordered gameplay observations: taking
    // player one away from them leaves touch there and the first pad to player two.
    private boolean touchPadActive() {
        return stateSource instanceof TouchControls && !physicalDevices.isEmpty()
                && physicalDevices.getFirst().joystickId() == TouchControls.DEVICE_ID;
    }

    /** Semantic held observations for the host journal; never advances logical or shortcut history. */
    record GameplayObservation(LogicalInputSnapshot players, List<Integer> owners) { }

    GameplayObservation observedPlayers(InputBindings bindings) {
        if (physicalDevices == lastObservedDevices && bindings == lastObservedBindings && lastObservation != null) {
            return lastObservation;
        }
        boolean touch = touchPadActive();
        GameplayObservation observation;
        if (!bindings.controllerEnabled() && !touch) {
            observation = NEUTRAL_OBSERVATION;
        } else if (physicalDevices.isEmpty()) {
            observation = NEUTRAL_OBSERVATION;
        } else {
            int next = 0;
            int owner1 = -1, owner2 = -1;
            PlayerInputState p1 = PlayerInputState.neutral(), p2 = PlayerInputState.neutral();
            if (touch || (isAuto(bindings.controllerPlayer1()) && next < physicalDevices.size())) {
                owner1 = physicalDevices.get(next).joystickId();
                p1 = mapDevice(physicalDevices.get(next++), bindings.controllerDeadzone(), PlayerInputState.neutral());
            }
            if (isAuto(bindings.controllerPlayer2()) && next < physicalDevices.size()) {
                owner2 = physicalDevices.get(next).joystickId();
                p2 = mapDevice(physicalDevices.get(next), bindings.controllerDeadzone(), PlayerInputState.neutral());
            }
            List<Integer> owners = (owner1 == -1 && owner2 == -1) ? NO_OWNERS
                    : (owner1 == TouchControls.DEVICE_ID && owner2 == -1) ? TOUCH_OWNERS
                    : List.of(owner1, owner2);
            observation = new GameplayObservation(LogicalInputSnapshot.ofPlayers(p1, p2), owners);
        }
        lastObservedDevices = physicalDevices;
        lastObservedBindings = bindings;
        lastObservation = observation;
        return observation;
    }

    /** Most recently sampled physical state, including controls unused by Genesis. */
    public List<GamepadStateSource.DeviceState> physicalDevices() {
        return physicalDevices;
    }

    static PlayerInputState mapDevice(
            GamepadStateSource.DeviceState device,
            double deadzone,
            PlayerInputState previous) {
        int heldMask = directionMask(device, deadzone);
        int actionHeldMask = actionMask(device);
        boolean startHeld = device.buttonDown(START_BUTTON);

        int pressedMask = heldMask & ~previous.heldMask();
        int actionPressedMask = actionHeldMask & ~previous.actionHeldMask();
        boolean startPressed = startHeld && !previous.startHeld();

        return PlayerInputState.of(
                heldMask,
                pressedMask,
                actionHeldMask,
                actionPressedMask,
                startHeld,
                startPressed);
    }

    private static int directionMask(GamepadStateSource.DeviceState device, double deadzone) {
        int mask = 0;
        if (device.buttonDown(GLFW_GAMEPAD_BUTTON_DPAD_UP) || device.leftY() < -deadzone) {
            mask |= AbstractPlayableSprite.INPUT_UP;
        }
        if (device.buttonDown(GLFW_GAMEPAD_BUTTON_DPAD_DOWN) || device.leftY() > deadzone) {
            mask |= AbstractPlayableSprite.INPUT_DOWN;
        }
        if (device.buttonDown(GLFW_GAMEPAD_BUTTON_DPAD_LEFT) || device.leftX() < -deadzone) {
            mask |= AbstractPlayableSprite.INPUT_LEFT;
        }
        if (device.buttonDown(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT) || device.leftX() > deadzone) {
            mask |= AbstractPlayableSprite.INPUT_RIGHT;
        }
        return mask;
    }

    /** Recreate a standard pad from a worker's logical controls, independent of its keyboard bindings. */
    public static HostGamepads.Sample virtualPad(int id, int directions, int actions, boolean start) {
        boolean[] buttons = new boolean[WindowInputCodes.GAMEPAD_BUTTON_LAST + 1];
        buttons[GLFW_GAMEPAD_BUTTON_DPAD_UP] = (directions & AbstractPlayableSprite.INPUT_UP) != 0;
        buttons[GLFW_GAMEPAD_BUTTON_DPAD_DOWN] = (directions & AbstractPlayableSprite.INPUT_DOWN) != 0;
        buttons[GLFW_GAMEPAD_BUTTON_DPAD_LEFT] = (directions & AbstractPlayableSprite.INPUT_LEFT) != 0;
        buttons[GLFW_GAMEPAD_BUTTON_DPAD_RIGHT] = (directions & AbstractPlayableSprite.INPUT_RIGHT) != 0;
        buttons[ACTION_A_BUTTON] = (actions & InputActionMasks.ACTION_A) != 0;
        buttons[ACTION_B_BUTTON] = (actions & InputActionMasks.ACTION_B) != 0;
        buttons[ACTION_C_BUTTON] = (actions & InputActionMasks.ACTION_C) != 0;
        buttons[ACTION_Y_BUTTON] = (actions & InputActionMasks.ACTION_Y) != 0;
        buttons[START_BUTTON] = start;
        float[] axes = new float[6];
        axes[ACTION_X_AXIS] = (actions & InputActionMasks.ACTION_X) != 0 ? 1 : -1;
        axes[ACTION_Z_AXIS] = (actions & InputActionMasks.ACTION_Z) != 0 ? 1 : -1;
        return new HostGamepads.Sample(id, "Player " + (id + 1), buttons, axes);
    }

    private static int actionMask(GamepadStateSource.DeviceState device) {
        int mask = 0;
        if (device.buttonDown(ACTION_A_BUTTON)) {
            mask |= InputActionMasks.ACTION_A;
        }
        if (device.buttonDown(ACTION_B_BUTTON)) {
            mask |= InputActionMasks.ACTION_B;
        }
        if (device.buttonDown(ACTION_C_BUTTON)) {
            mask |= InputActionMasks.ACTION_C;
        }
        if (device.leftTrigger() > TRIGGER_PULLED) mask |= InputActionMasks.ACTION_X;
        if (device.buttonDown(ACTION_Y_BUTTON)) mask |= InputActionMasks.ACTION_Y;
        if (device.rightTrigger() > TRIGGER_PULLED) mask |= InputActionMasks.ACTION_Z;
        return mask;
    }

    static boolean isAuto(String assignment) {
        return assignment != null && "auto".equalsIgnoreCase(assignment.trim());
    }

    private void resetPreviousStates() {
        java.util.Arrays.fill(playerStyles, null);
        java.util.Arrays.fill(playerPrimary, false);
        presentationHeld.clear();
        presentationPress = false;
        previousP1 = PlayerInputState.neutral();
        previousP2 = PlayerInputState.neutral();
        previousDebugModeButtonHeld = false;
        debugModeTogglePressed = false;
        rewindHeld = false;
        previousBackButtonHeld = false;
        backButtonPressed = false;
        previousFrameStepButtonHeld = false;
        frameStepTogglePressed = false;
    }
}

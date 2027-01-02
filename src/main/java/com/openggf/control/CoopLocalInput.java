package com.openggf.control;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Physical routing stays with the input host, outside rewind. Once a pad takes
 * a seat, unplugging it leaves that seat neutral without moving any other pad.
 */
public final class CoopLocalInput {
    /** The game maps seat rows to its native ports and owns rewind and pause decisions. */
    public interface Party {
        int seatCount();
        boolean vacant(int seat);
        CoopInputFrame restoredInput();
        LogicalInputSnapshot project(CoopInputFrame row, CoopInputFrame previous);
        Menu createMenu(java.util.function.LongSupplier pass);
    }

    public interface Menu {
        boolean paused();
        boolean ending();
        int missing();
        void requestPause();
        void queue(int missing, int seat, int edge);
        void betweenPasses(boolean active);
    }

    private static final int UNASSIGNED = Integer.MIN_VALUE;
    private final Party roster;
    private final int[] owners;
    private final PlayerInputState[] pads;
    private CoopInputFrame injected;
    private SeatSource source;
    private CoopInputFrame candidate;

    public static boolean bound(InputHandler handler) { return handler != null && handler.coop != null; }
    // This clock belongs to the whole play session. Neither level assembly nor rewind resets it.
    private long pass;
    private CoopInputFrame previous = CoopInputFrame.NEUTRAL;
    private CoopInputFrame current = CoopInputFrame.NEUTRAL;
    private boolean assigned;
    private final CoopDevices buttons = new CoopDevices();
    private final java.util.Map<Integer, Integer> menuHeld = new java.util.HashMap<>();
    private final Menu pause;

    public static boolean local(InputHandler handler) {
        return handler != null && handler.coop != null && handler.coop.assigned;
    }

    public static Menu pause(InputHandler handler) {
        return local(handler) ? handler.coop.pause : null;
    }

    public static long pass(InputHandler handler) {
        return handler.coop.pass;
    }

    private boolean windowActive = true;

    public static boolean windowActive(InputHandler handler, boolean active) {
        if (!local(handler)) return false;
        var host = handler.coop;
        handler.clearKeyState();
        host.windowActive = active;
        if (!active) host.pause.requestPause();
        return true;
    }

    public static void applyMenu(InputHandler handler) {
        if (local(handler)) handler.coop.pause.betweenPasses(handler.coop.windowActive);
    }

    public static void sampleMenu(InputHandler handler, boolean continueScreen) {
        if (local(handler)) handler.coop.pollMenu(handler, continueScreen);
    }

    private void pollMenu(InputHandler handler, boolean continueScreen) {
        var edges = buttons.sample(handler);
        // Capture by physical device before a reconnect can transfer a seat.
        if (pause.paused()) buttons.blockHeldButtons(menuHeld);
        int missing = -1, seat = -1, edge = 0;
        for (int i = 0; i < owners.length; i++) {
            if (roster.vacant(i)) continue;
            if (missing < 0 && !edges.containsKey(owners[i])) missing = i;
            int pressed = edges.getOrDefault(owners[i], 0);
            // The native Continue countdown only accepts Start. Back can still pause it.
            if (continueScreen && !pause.paused()) {
                pressed = (pressed & CoopDevices.BACK) == 0 ? 0 : CoopDevices.START;
            }
            // A direction from an earlier seat must never swallow another player's Start.
            if (pressed != 0 && (seat < 0 || (pressed & CoopDevices.START) != 0 && (edge & CoopDevices.START) == 0)) {
                seat = i;
                edge = pressed;
            }
        }
        if (missing >= 0 && missing == pause.missing()) {
            for (var entry : edges.entrySet()) {
                if (!claimed(entry.getKey())
                        && (entry.getValue() & (CoopDevices.ACCEPT | CoopDevices.START)) != 0) {
                    // A departure can be rewound. Physical ownership cannot.
                    for (int i = 0; i < owners.length; i++) {
                        if (owners[i] == entry.getKey()) release(i);
                    }
                    owners[missing] = entry.getKey();
                    pads[missing] = PlayerInputState.neutral();
                    return;
                }
            }
        }
        pause.queue(missing, seat, windowActive ? edge : 0);
    }
    private PlayerInputState one = PlayerInputState.neutral(), two = PlayerInputState.neutral();

    public static void assign(InputHandler handler, List<Integer> devices) {
        var host = handler.coop;
        if (host == null) return;
        if (host.owners.length != devices.size() || devices.stream().distinct().count() != devices.size())
            throw new IllegalArgumentException("Each co-op player needs a different device");
        for (int i = 0; i < devices.size(); i++) host.owners[i] = devices.get(i);
        host.assigned = true;
        Arrays.fill(host.pads, PlayerInputState.neutral());
        handler.discardOrderedGameplayInput();
    }

    void keyboards(PlayerInputState first, PlayerInputState second) {
        one = first;
        two = second;
    }

    PlayerInputState keyboard(int seat) {
        int id = assigned ? owners[seat] : seat == 0 ? CoopDevices.KEYS_ONE : seat == 1 ? CoopDevices.KEYS_TWO : UNASSIGNED;
        return id == CoopDevices.KEYS_ONE ? one : id == CoopDevices.KEYS_TWO ? two : PlayerInputState.neutral();
    }

    private CoopLocalInput(Party roster) {
        this.roster = roster;
        pause = roster.createMenu(() -> pass);
        owners = new int[roster.seatCount()];
        Arrays.fill(owners, UNASSIGNED);
        pads = new PlayerInputState[owners.length];
        Arrays.fill(pads, PlayerInputState.neutral());
    }

    public static void bind(InputHandler handler, Party roster) {
        if (handler == null || (handler.coop == null ? null : handler.coop.roster) == roster) return;
        handler.discardOrderedGameplayInput();
        handler.coop = roster == null ? null : new CoopLocalInput(roster);
    }

    void observe(List<GamepadStateSource.DeviceState> devices, InputBindings bindings, OrderedGameplayInput ordered) {
        for (int slot = 0; slot < pads.length; slot++) {
            var device = deviceFor(slot, devices, bindings);
            pads[slot] = device == null ? PlayerInputState.neutral()
                    : GamepadInputManager.mapDevice(device, bindings.controllerDeadzone(), pads[slot]);
            ordered.observePlayer(slot, pads[slot]);
        }
    }

    private GamepadStateSource.DeviceState deviceFor(int slot, List<GamepadStateSource.DeviceState> devices,
                                                       InputBindings bindings) {
        for (var device : devices) {
            int id = device.joystickId();
            if (assigned) {
                if (device.connected() && owners[slot] == id) return device;
                continue;
            }
            if (id == TouchControls.DEVICE_ID) {
                if (slot != 0) continue;
            } else if (!bindings.controllerEnabled()
                    || slot == 0 && !GamepadInputManager.isAuto(bindings.controllerPlayer1())
                    || slot == 1 && !GamepadInputManager.isAuto(bindings.controllerPlayer2())) continue;
            if (owners[slot] == id) return device;
            if (owners[slot] == UNASSIGNED && !claimed(id)) {
                owners[slot] = id;
                return device;
            }
        }
        return null;
    }

    private void release(int slot) {
        owners[slot] = UNASSIGNED;
        pads[slot] = PlayerInputState.neutral();
    }

    private boolean claimed(int id) {
        for (int i = 0; i < owners.length; i++) if (!roster.vacant(i) && owners[i] == id) return true;
        return false;
    }

    LogicalInputSnapshot primaryPads() {
        return LogicalInputSnapshot.ofPlayers(pads[0], pads[1]);
    }

    /** Empty means the row must wait. An absent local seat instead supplies a neutral sample. */
    @FunctionalInterface
    public interface SeatSource {
        OptionalInt held(int seat);
    }

    public static Optional<CoopInputFrame> assemble(SeatSource source) {
        var a = source.held(0);
        var b = source.held(1);
        var c = source.held(2);
        var d = source.held(3);
        if (a.isEmpty() || b.isEmpty() || c.isEmpty() || d.isEmpty()) return Optional.empty();
        return Optional.of(new CoopInputFrame(a.getAsInt(), b.getAsInt(), c.getAsInt(), d.getAsInt()));
    }

    LogicalInputSnapshot devices(OrderedGameplayInput.Sample admission, boolean muted, LogicalInputSnapshot override) {
        if (source != null) {
            candidate = assemble(source).orElse(null);
        } else {
            candidate = assemble(slot -> {
                if (slot >= pads.length || roster.vacant(slot)) return OptionalInt.of(0);
                // Two-seat overrides cannot supply a four-human movie. A full
                // recording must use withFrame, never invent P3/P4 input.
                if (override != null) return switch (slot) {
                    case 0 -> OptionalInt.of(CoopInputFrame.encode(override.player1()));
                    case 1 -> OptionalInt.of(CoopInputFrame.encode(override.player2()));
                    default -> OptionalInt.empty();
                };
                var pad = muted ? PlayerInputState.neutral() : admission == null ? pads[slot] : admission.player(slot);
                int raw = CoopInputFrame.encode(pad.merge(keyboard(slot)));
                int device = owners[slot];
                int blocked = raw & menuHeld.getOrDefault(device, 0);
                if (blocked == 0) menuHeld.remove(device);
                else menuHeld.put(device, blocked);
                return OptionalInt.of(raw & ~blocked);
            }).orElse(null);
        }
        return candidate == null ? LogicalInputSnapshot.neutral() : project(candidate);
    }

    private LogicalInputSnapshot project(CoopInputFrame row) {
        var prior = resume == null ? current : resume;
        return roster.project(row, prior);
    }

    public static void prepare(InputHandler handler, int legacyJump, int legacyPause) {
        // Credit screens also recognize the old Jump and host Pause bindings,
        // which can differ from the two pads' A and Start buttons.
        handler.noteLegacyGameKeys(legacyJump, legacyPause);
        // A native publication can suppress refresh. Never reuse an earlier
        // candidate when its owner did not publish a complete four-seat row.
        handler.coop.candidate = null;
        handler.refreshLogicalSnapshot();
    }

    /** The loop is the sole owner of this decision, once per input pass. */
    public static boolean admit(InputHandler handler) {
        var host = Objects.requireNonNull(handler.coop);
        var row = host.injected == null ? host.candidate : host.injected;
        if (row == null) return false;
        host.previous = host.resume == null ? host.current : host.resume;
        host.resume = null;
        host.current = row;
        handler.sealCoopRow();
        host.pass++;
        return true;
    }

    /** A temporarily unavailable seat holds the entire pass, including transitions. */
    public static void withSeats(InputHandler handler, SeatSource source, Runnable step) {
        var host = Objects.requireNonNull(handler.coop, "Co-op is not active");
        if (host.source != null || host.injected != null) throw new IllegalStateException("Nested co-op input");
        host.source = Objects.requireNonNull(source);
        try {
            step.run();
        } finally {
            host.source = null;
        }
    }

    // Rewind consumes host passes, but the controls used while seeking must
    // not create presses on release. Preserve the pass number and seat order.
    private CoopInputFrame resume;

    void afterRewind() {
        resume = roster.restoredInput();
        if (!assigned) return;
        // The next menu poll holds play for any restored seat without a unique device.
        for (int i = 0; i < owners.length; i++) {
            if (owners[i] == UNASSIGNED || roster.vacant(i)) continue;
            for (int j = i + 1; j < owners.length; j++) {
                if (owners[i] == owners[j]) release(j);
            }
        }
    }

    /** A recording already contains a complete row. The native pass borrows its logical projection. */
    public static void withFrame(InputHandler handler, CoopInputFrame frame, Runnable step) {
        var host = Objects.requireNonNull(handler.coop, "Co-op is not active");
        if (host.source != null || host.injected != null) throw new IllegalStateException("Nested co-op input");
        host.injected = Objects.requireNonNull(frame);
        try {
            handler.withNativeInput(host.project(frame), () -> { step.run(); return null; });
        } finally {
            host.injected = null;
        }
    }

    public static CoopInputFrame read(InputHandler handler) {
        return handler == null || handler.coop == null ? CoopInputFrame.NEUTRAL : handler.coop.current;
    }

    public static CoopInputFrame previous(InputHandler handler) {
        return handler == null || handler.coop == null ? CoopInputFrame.NEUTRAL : handler.coop.previous;
    }
}

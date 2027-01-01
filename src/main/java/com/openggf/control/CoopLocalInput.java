package com.openggf.control;

import com.openggf.game.coop.CoopInputFrame;
import com.openggf.game.coop.CoopRoster;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Physical routing stays with the input host, outside rewind. Once a pad takes
 * a seat, unplugging it leaves that seat neutral without moving any other pad.
 */
public final class CoopLocalInput {
    private static final int UNASSIGNED = Integer.MIN_VALUE;
    private final CoopRoster roster;
    private final int[] owners;
    private final PlayerInputState[] pads;
    private CoopInputFrame injected;
    private boolean assigned;
    private final CoopDevices buttons = new CoopDevices();
    private final com.openggf.game.coop.CoopPause pause;

    public static boolean local(InputHandler handler) {
        return handler != null && handler.coop != null && handler.coop.assigned;
    }

    public static com.openggf.game.coop.CoopPause pause(InputHandler handler) {
        return local(handler) ? handler.coop.pause : null;
    }

    private int controller(int slot) {
        if (!assigned) return slot;
        if (slot == 0) return roster.pilot();
        return roster.vacant(slot) || slot == roster.pilot() ? -1 : slot;
    }

    public static void sampleMenu(InputHandler handler) {
        if (local(handler)) handler.coop.pollMenu(handler);
    }

    private void pollMenu(InputHandler handler) {
        var edges = buttons.sample(handler);
        int missing = -1, seat = -1, edge = 0;
        for (int i = 0; i < owners.length; i++) {
            if (roster.vacant(i)) continue;
            if (missing < 0 && !edges.containsKey(owners[i])) missing = i;
            if (seat < 0 && edges.getOrDefault(owners[i], 0) != 0) {
                seat = i;
                edge = edges.get(owners[i]);
            }
        }
        if (missing >= 0 && missing == pause.missing()) {
            for (var entry : edges.entrySet()) {
                if (!claimed(entry.getKey())
                        && (entry.getValue() & (CoopDevices.ACCEPT | CoopDevices.START)) != 0) {
                    owners[missing] = entry.getKey();
                    return;
                }
            }
        }
        pause.sample(missing, seat, edge);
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
        int source = controller(seat);
        if (source < 0) return PlayerInputState.neutral();
        int id = assigned ? owners[source] : seat == 0 ? CoopDevices.KEYS_ONE : seat == 1 ? CoopDevices.KEYS_TWO : UNASSIGNED;
        return id == CoopDevices.KEYS_ONE ? one : id == CoopDevices.KEYS_TWO ? two : PlayerInputState.neutral();
    }

    private CoopLocalInput(CoopRoster roster) {
        this.roster = roster;
        pause = new com.openggf.game.coop.CoopPause(roster);
        owners = new int[roster.seats().size()];
        Arrays.fill(owners, UNASSIGNED);
        pads = new PlayerInputState[owners.length];
        Arrays.fill(pads, PlayerInputState.neutral());
    }

    public static void bindGameplay(InputHandler handler, com.openggf.game.session.GameplayModeContext gameplay) {
        bind(handler, gameplay == null ? null : CoopRoster.from(gameplay.getWorldSession()));
    }

    public static void bind(InputHandler handler, CoopRoster roster) {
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
                int source = controller(slot);
                if (source >= 0 && device.connected() && owners[source] == id) return device;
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

    private boolean claimed(int id) {
        for (int i = 0; i < owners.length; i++) if (!roster.vacant(i) && owners[i] == id) return true;
        return false;
    }

    LogicalInputSnapshot primaryPads() {
        return LogicalInputSnapshot.ofPlayers(pads[0], pads[1]);
    }

    /** Headless and remote callers provide the whole row, never a partial update. */
    public static void withFrame(InputHandler handler, CoopInputFrame frame, Runnable step) {
        var host = Objects.requireNonNull(handler.coop, "Co-op is not active");
        if (host.injected != null) throw new IllegalStateException("Nested co-op input");
        var previous = host.roster.controls().held();
        var logical = LogicalInputSnapshot.ofPlayers(frame.input(0, previous), frame.input(1, previous));
        host.injected = frame;
        try {
            handler.withNativeInput(logical, () -> { step.run(); return null; });
        } finally {
            host.injected = null;
        }
    }

    @FunctionalInterface
    public interface SeatSource {
        int held(int seat);
    }

    public static CoopInputFrame assemble(SeatSource source) {
        return new CoopInputFrame(source.held(0), source.held(1), source.held(2), source.held(3));
    }

    public static CoopInputFrame read(InputHandler handler) {
        if (handler == null) return CoopInputFrame.NEUTRAL;
        var host = handler.coop;
        if (host != null && host.injected != null) return assemble(host.injected::held);
        return assemble(seat -> switch (seat) {
            case 0 -> CoopInputFrame.encode(handler.logical().player1());
            case 1 -> CoopInputFrame.encode(handler.logical().player2());
            default -> handler.extraPadHeld(seat);
        });
    }

    int held(int slot, OrderedGameplayInput.Sample admission) {
        if (slot >= pads.length) return 0;
        return CoopInputFrame.encode((admission == null ? pads[slot] : admission.player(slot)).merge(keyboard(slot)));
    }
}

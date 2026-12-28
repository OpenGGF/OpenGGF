package com.openggf.isolation;

import com.openggf.InputBindingFactory;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadInputManager;
import com.openggf.control.PlayerInputState;
import com.openggf.isolation.multiplayer.LogicalControllerMask;
import com.openggf.mods.scene.SceneKeys;
import com.openggf.platform.HostGamepads;
import com.openggf.platform.HostWindow;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;

/** Two logical pads, rewind, menu actions and a viewport pointer. No host key log or clipboard. */
public record SessionInput(int first, int second, boolean rewind, boolean back, boolean details, int x, int y,
                           boolean pressed, int wheel, SessionKeyboard typing) {
    public static final SessionInput NONE = new SessionInput(0, 0, false, false, -1, -1, false, 0);

    public SessionInput(int first, int second, boolean rewind, boolean back, int x, int y,
                        boolean pressed, int wheel) {
        this(first, second, rewind, back, false, x, y, pressed, wheel, SessionKeyboard.OFF);
    }

    public SessionInput {
        java.util.Objects.requireNonNull(typing);
        if (!LogicalControllerMask.isValid(first | second)) {
            throw new IllegalArgumentException("Invalid button mask");
        }
        if (x < 0 || y < 0 || x >= SessionWire.WIDTH || y >= SessionWire.HEIGHT) {
            x = -1;
            y = -1;
            pressed = false;
            wheel = 0;
        }
        wheel = Math.max(-8, Math.min(8, wheel));
    }

    public static int mask(PlayerInputState pad) {
        return LogicalControllerMask.fromComponents(pad.heldMask() | pad.pressedMask(),
                pad.actionHeldMask() | pad.actionPressedMask(), pad.startHeld() || pad.startPressed());
    }

    /** Only the pad masks are exchanged. Menu actions stay local and paired games never receive typing. */
    public SessionInput paired(int playerOne, int playerTwo) {
        return new SessionInput(playerOne, playerTwo, rewind, back, details, x, y, pressed, wheel, SessionKeyboard.OFF);
    }

    void write(DataOutputStream out) throws IOException {
        out.writeShort(first);
        out.writeShort(second);
        out.writeBoolean(rewind);
        out.writeBoolean(back);
        out.writeBoolean(details);
        out.writeShort(x);
        out.writeShort(y);
        out.writeBoolean(pressed);
        out.writeByte(wheel);
        typing.write(out);
    }

    static SessionInput read(DataInputStream in) throws IOException {
        return new SessionInput(in.readUnsignedShort(), in.readUnsignedShort(), in.readBoolean(),
                in.readBoolean(), in.readBoolean(), in.readShort(), in.readShort(), in.readBoolean(), in.readByte(),
                SessionKeyboard.read(in));
    }

    static final class Dispatch implements HostGamepads {
        private final int startKey;
        private final int rewindKey;
        private final boolean[] down = new boolean[512];
        private final boolean[] last = new boolean[512];
        private SessionInput previous = NONE;
        private List<Sample> pads = List.of(pad(0, 0), pad(1, 0));

        Dispatch(SonicConfigurationService config) {
            var bindings = InputBindingFactory.fromConfig(config);
            startKey = bindings.p1Start() < down.length ? bindings.p1Start() : -1;
            rewindKey = bindings.rewindKey();
        }

        private static Sample pad(int id, int mask) {
            return GamepadInputManager.virtualPad(id, LogicalControllerMask.directionMask(mask),
                    LogicalControllerMask.compactActionMask(mask), LogicalControllerMask.startHeld(mask));
        }

        @Override public List<Sample> pollDevices() { return pads; }

        void deliver(HostWindow.Events events, SessionInput next) {
            // Older scenes read the worker's Enter key to confirm. Send P1 Start through
            // that binding alone so a scene that owns Enter doesn't also receive pad Start.
            if (next.first != previous.first || next.second != previous.second) {
                int first = startKey < 0 ? next.first : next.first & ~LogicalControllerMask.START;
                pads = List.of(pad(0, first), pad(1, next.second));
            }
            java.util.Arrays.fill(down, false);
            next.typing.contribute(down);
            if (startKey >= 0 && LogicalControllerMask.startHeld(next.first)) down[startKey] = true;
            if (next.rewind && rewindKey >= 0 && rewindKey < down.length) down[rewindKey] = true;
            if (next.back) down[SceneKeys.ESCAPE] = true;
            if (next.details) down[SceneKeys.F1] = true;
            for (int key = 0; key < down.length; key++) {
                if (down[key] != last[key]) {
                    events.key(key, down[key] ? 1 : 0, 0);
                    last[key] = down[key];
                }
            }
            next.typing.type(events);
            if (next.x != previous.x || next.y != previous.y) events.pointerMoved(next.x, next.y);
            if (next.pressed != previous.pressed) events.pointerButton(0, next.pressed ? 1 : 0);
            if (next.wheel != 0) events.scroll(0, next.wheel);
            previous = next;
        }
    }
}

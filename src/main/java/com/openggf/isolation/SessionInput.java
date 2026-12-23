package com.openggf.isolation;

import com.openggf.InputBindingFactory;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.PlayerInputState;
import com.openggf.mods.scene.SceneKeys;
import com.openggf.platform.HostWindow;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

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
        if (((first | second) & ~255) != 0) throw new IllegalArgumentException("Invalid button mask");
        if (x < 0 || y < 0 || x >= SessionWire.WIDTH || y >= SessionWire.HEIGHT) {
            x = -1;
            y = -1;
            pressed = false;
            wheel = 0;
        }
        wheel = Math.max(-8, Math.min(8, wheel));
    }

    public static int mask(PlayerInputState pad) {
        return ((pad.heldMask() | pad.pressedMask()) & 15)
                | ((pad.actionHeldMask() | pad.actionPressedMask()) << 4)
                | (pad.startHeld() || pad.startPressed() ? 128 : 0);
    }

    /** Only the pad masks are exchanged. Menu actions stay local and paired games never receive typing. */
    public SessionInput paired(int playerOne, int playerTwo) {
        return new SessionInput(playerOne, playerTwo, rewind, back, details, x, y, pressed, wheel, SessionKeyboard.OFF);
    }

    void write(DataOutputStream out) throws IOException {
        out.writeByte(first);
        out.writeByte(second);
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
        return new SessionInput(in.readUnsignedByte(), in.readUnsignedByte(), in.readBoolean(),
                in.readBoolean(), in.readBoolean(), in.readShort(), in.readShort(), in.readBoolean(), in.readByte(),
                SessionKeyboard.read(in));
    }

    static final class Dispatch {
        private final int[] keys;
        private final boolean[] down = new boolean[512];
        private final boolean[] last = new boolean[512];
        private SessionInput previous = NONE;
        Dispatch(SonicConfigurationService config) {
            var b = InputBindingFactory.fromConfig(config);
            keys = new int[] { b.p1Up(), b.p1Down(), b.p1Left(), b.p1Right(), b.p1A(), b.p1B(),
                    b.p1C(), b.p1Start(), b.p2Up(), b.p2Down(), b.p2Left(), b.p2Right(), b.p2A(),
                    b.p2B(), b.p2C(), b.p2Start(), b.rewindKey(), SceneKeys.ESCAPE, SceneKeys.F1 };
        }
        void deliver(HostWindow.Events events, SessionInput next) {
            int after = next.bits();
            java.util.Arrays.fill(down, false);
            next.typing.contribute(down);
            for (int i = 0; i < keys.length; i++) {
                int bit = 1 << i;
                if (keys[i] >= 0 && keys[i] < down.length && (after & bit) != 0) down[keys[i]] = true;
            }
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

    private int bits() {
        return first | (second << 8) | (rewind ? 1 << 16 : 0) | (back ? 1 << 17 : 0)
                | (details ? 1 << 18 : 0);
    }
}

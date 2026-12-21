package com.openggf.mods.scene.host;

import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneKeys;
import com.openggf.mods.scene.SceneMouse;

import java.nio.ByteBuffer;

/** One forwarded scene tick. Only the host maps the pad, touch, edges and menu repeat. */
public final class SceneSessionInput {
    private static final int LAST_KEY = SceneKeys.RIGHT_ALT;
    private final byte[] keys = new byte[LAST_KEY + 1];
    private LogicalInputSnapshot logical = LogicalInputSnapshot.neutral();
    private SceneMouse mouse = SceneMouse.none();
    private int held, pressed, repeated;
    private int startKey = -1;
    private boolean startKeyRead;

    public LogicalInputSnapshot logical() { return logical; }
    SceneMouse mouse() { return mouse; }
    int held() { return held; }
    int pressed() { return pressed; }
    int repeated() { return repeated; }
    public boolean takeStartKeyRead() {
        boolean claimed = startKeyRead;
        startKeyRead = false;
        return claimed;
    }

    boolean keyDown(int key) { return key(key, 1); }
    boolean keyPressed(int key) { return key(key, 2); }

    private boolean key(int key, int bit) {
        if (key < 0 || key > LAST_KEY) return false;
        if (key == startKey) startKeyRead = true;
        return (keys[key] & bit) != 0;
    }

    /** Only an actual key read by the worker can claim the keyboard Start binding. */
    public static void claimStartKey(SceneContext scene) {
        ModSceneHost.claimSessionStartKey(scene);
    }

    public static int capture(SceneContext scene, ByteBuffer target) {
        target.clear();
        ModSceneHost.writeSessionInput(scene, target);
        return target.position();
    }

    static void write(ByteBuffer out, InputHandler handler, LogicalInputSnapshot state,
                      SceneMouse pointer, int held, int pressed, int repeated) {
        writePlayer(out, state.player1());
        writePlayer(out, state.player2());
        out.putInt(bit(state.menuUp(), 0) | bit(state.menuDown(), 1)
                | bit(state.menuLeft(), 2) | bit(state.menuRight(), 3)
                | bit(state.menuAccept(), 4) | bit(state.menuBack(), 5) | bit(state.menuStart(), 6)
                | bit(state.anyActionPressed(), 7) | bit(state.debugModeTogglePressed(), 8)
                | bit(state.debugShiftDown(), 9) | bit(state.debugControlDown(), 10)
                | bit(state.debugAltDown(), 11) | bit(state.debugSuperDown(), 12));
        out.putInt(held).putInt(pressed).putInt(repeated);
        out.putInt(pointer.x()).putInt(pointer.y()).putInt(pointer.wheel());
        out.putInt(bit(pointer.inside(), 0) | bit(pointer.moved(), 1)
                | bit(pointer.leftDown(), 2) | bit(pointer.leftPressed(), 3) | bit(pointer.leftReleased(), 4)
                | bit(pointer.rightDown(), 5) | bit(pointer.rightPressed(), 6) | bit(pointer.rightReleased(), 7)
                | bit(pointer.lastInputWasMouse(), 8));
        out.putInt(handler == null ? -1 : InputHandlerInternalAccess.player1StartKey(handler));
        for (int k = 0; k <= LAST_KEY; k++) {
            out.put(handler == null ? (byte) 0 : (byte) (bit(handler.isKeyDown(k), 0)
                    | bit(handler.isKeyPressed(k), 1)));
        }
    }

    public void read(ByteBuffer in) {
        PlayerInputState first = readPlayer(in), second = readPlayer(in);
        int menu = in.getInt();
        logical = new LogicalInputSnapshot(first, second, has(menu, 0), has(menu, 1), has(menu, 2),
                has(menu, 3), has(menu, 4), has(menu, 5), has(menu, 6), has(menu, 7), has(menu, 8),
                has(menu, 9), has(menu, 10), has(menu, 11), has(menu, 12));
        held = in.getInt();
        pressed = in.getInt();
        repeated = in.getInt();
        int x = in.getInt(), y = in.getInt(), wheel = in.getInt(), flags = in.getInt();
        mouse = SceneMouses.create(x, y, has(flags, 0), has(flags, 1), has(flags, 2), has(flags, 3),
                has(flags, 4), has(flags, 5), has(flags, 6), has(flags, 7), wheel, has(flags, 8));
        startKey = in.getInt();
        in.get(keys);
        if (in.hasRemaining()) throw new IllegalArgumentException("Unexpected scene input");
    }

    private static void writePlayer(ByteBuffer out, PlayerInputState pad) {
        out.putInt(pad.heldMask()).putInt(pad.pressedMask())
                .putInt(pad.actionHeldMask()).putInt(pad.actionPressedMask())
                .putInt(bit(pad.startHeld(), 0) | bit(pad.startPressed(), 1));
    }

    private static PlayerInputState readPlayer(ByteBuffer in) {
        int held = in.getInt(), pressed = in.getInt(), actions = in.getInt(), edges = in.getInt();
        int start = in.getInt();
        return PlayerInputState.of(held, pressed, actions, edges, has(start, 0), has(start, 1));
    }

    private static int bit(boolean value, int shift) { return value ? 1 << shift : 0; }
    private static boolean has(int bits, int shift) { return (bits & 1 << shift) != 0; }
}

package com.openggf.isolation;

import com.openggf.control.InputHandler;
import com.openggf.mods.scene.SceneKeys;
import com.openggf.platform.HostWindow;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/** Optional local typing game controls. No clipboard, system shortcuts, host key codes or peer traffic. */
public record SessionKeyboard(long held, String text) {
    static final SessionKeyboard OFF = new SessionKeyboard(0, "");
    private static final int MAX_TEXT = 16;
    // Keep this table in wire order. These are logical game keys, not OS scancodes.
    private static final int[] KEYS = keys();

    private static int[] keys() {
        int[] extra = {SceneKeys.SPACE, SceneKeys.ENTER, SceneKeys.BACKSPACE, SceneKeys.TAB, SceneKeys.DELETE,
                SceneKeys.UP, SceneKeys.DOWN, SceneKeys.LEFT, SceneKeys.RIGHT, SceneKeys.LEFT_SHIFT,
                SceneKeys.RIGHT_SHIFT, SceneKeys.PERIOD, SceneKeys.COMMA, SceneKeys.MINUS, SceneKeys.EQUAL,
                SceneKeys.SEMICOLON, SceneKeys.APOSTROPHE, SceneKeys.SLASH, SceneKeys.KP_ENTER};
        int[] keys = new int[36 + extra.length];
        for (int n = 0; n < 26; n++) keys[n] = SceneKeys.A + n;
        for (int n = 0; n < 10; n++) keys[26 + n] = SceneKeys.DIGIT_0 + n;
        System.arraycopy(extra, 0, keys, 36, extra.length);
        return keys;
    }

    public SessionKeyboard {
        if (text.length() > MAX_TEXT || !text.chars().allMatch(c -> c >= 32 && c <= 126)) {
            throw new IllegalArgumentException("Unsupported game text");
        }
    }

    static SessionKeyboard sample(InputHandler input) {
        String typed = input.consumeTypedText();
        if (input.isControlDown() || input.isAltDown() || input.isSuperDown()) return OFF;
        long mask = 0;
        for (int n = 0; n < KEYS.length; n++) {
            if (input.isKeyDown(KEYS[n]) || input.isKeyPressed(KEYS[n])) mask |= 1L << n;
        }
        var ascii = new StringBuilder();
        for (int n = 0; n < typed.length() && ascii.length() < MAX_TEXT; n++) {
            char c = typed.charAt(n);
            if (c >= 32 && c <= 126) ascii.append(c);
        }
        return new SessionKeyboard(mask, ascii.toString());
    }

    SessionKeyboard append(SessionKeyboard next) {
        if (this == OFF) return next;
        var joined = text + next.text;
        return new SessionKeyboard(held | next.held, joined.substring(0, Math.min(joined.length(), MAX_TEXT)));
    }

    SessionKeyboard repeat() { return text.isEmpty() ? this : new SessionKeyboard(held, ""); }

    void write(DataOutputStream out) throws IOException {
        out.writeBoolean(held != 0 || !text.isEmpty());
        if (held == 0 && text.isEmpty()) return;
        out.writeLong(held);
        out.writeByte(text.length());
        out.writeBytes(text);
    }

    static SessionKeyboard read(DataInputStream in) throws IOException {
        if (!in.readBoolean()) return OFF;
        long mask = in.readLong();
        if ((mask >>> KEYS.length) != 0) throw new IOException("Invalid game keys");
        byte[] text = new byte[SessionWire.bounded(in.readUnsignedByte(), 0, MAX_TEXT)];
        in.readFully(text);
        return new SessionKeyboard(mask, new String(text, java.nio.charset.StandardCharsets.US_ASCII));
    }

    void contribute(boolean[] keys) {
        for (int i = 0; i < KEYS.length; i++) if ((held & (1L << i)) != 0) keys[KEYS[i]] = true;
    }

    void type(HostWindow.Events events) {
        for (int i = 0; i < text.length(); i++) events.character(text.charAt(i));
    }
}

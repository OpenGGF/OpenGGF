package com.openggf.editor.sprite;

import com.openggf.editor.sprite.SpriteStudioSession.Clip;

/**
 * What was copied last, shared by sprites, looks and the ground so that art can go from one to the other.
 * The game's own picture of a character or object stays in its look, because looks are shared without it:
 * anywhere else only what the creator drew arrives.
 */
public final class SpriteStudioClipboard {
    /** The piece as it was copied, and without the game's own picture; that one is null when nothing is left of it. */
    private Clip copied, drawn;
    /** The look the piece came from, or null. */
    private String look;

    public boolean empty() { return copied == null; }

    /** The piece for a sprite or the ground, or null when there is none for them. */
    public Clip clip() { return drawn; }

    /** The piece for the look {@code key}, or for a sprite when that is null. */
    Clip clip(String key) { return comesFrom(key) ? copied : drawn; }

    /** Whether something of the piece stays behind when it goes to the look {@code key}, or to a sprite or the ground when that is null. */
    public boolean trimmed(String key) { return copied != drawn && !comesFrom(key); }

    private boolean comesFrom(String key) { return look != null && look.equals(key); }

    /** Another project opens, maybe of another game: only what the creator drew comes along. */
    void leaveGameArt() {
        copied = drawn;
        look = null;
    }

    public void clip(Clip copied) { this.copied = drawn = copied; look = null; }

    /** Keeps a piece of the look {@code key}, whose pixels are the game's own where they equal {@code original}. */
    void clip(Clip copied, byte[] original, String key) {
        byte[] pixels = copied.pixels();
        boolean left = false, gone = false;
        for (int i = 0; i < pixels.length; i++) if (pixels[i] != 0) {
            if (pixels[i] != original[i]) { left = true; continue; }
            pixels[i] = 0;
            gone = true;
        }
        this.copied = copied;
        drawn = !gone ? copied : left ? new Clip(copied.x(), copied.y(), copied.width(), copied.height(), pixels, copied.colors()) : null;
        look = key;
    }
}

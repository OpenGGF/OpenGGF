package com.openggf.level;

import com.openggf.graphics.SpritePresentation.Frame;

/** Checkpoints share immutable picture columns and omit transient motion metadata. */
final class SpriteFrameRewindPack {
    record Packed(Frame decode) {
        private static final Packed EMPTY = new Packed(Frame.empty());

        int tileCount() { return decode.tileCount(); }

        boolean sharesStorageWith(Packed other) {
            return decode.sharesStorageWith(other.decode);
        }
    }

    Packed pack(Frame frame, Packed... previous) {
        Frame held = frame.forRewind(previous.length,
                index -> previous[index] == null ? null : previous[index].decode());
        return held == Frame.empty() ? Packed.EMPTY : new Packed(held);
    }
}

package com.openggf.level.objects.creation;

import java.util.ArrayList;
import java.util.List;

/** A game-owned picture and the creator's edits. No paths, ROM addresses or decoded art. */
public record PoseReference(String game, String sheet, int pose, String hash, List<Integer> changes) {
    public PoseReference {
        CreationDefinition.requireId(game);
        CreationDefinition.requireId(sheet);
        if (pose < 0 || pose > 255 || !hash.matches("[0-9a-f]{64}"))
            throw new IllegalArgumentException("Invalid game pose");
        changes = List.copyOf(changes);
        int previous = -1;
        for (int change : changes) {
            // The same row-major offset and colour encoding as LookSet, including explicit erasures.
            int offset = change >> 4;
            if (offset <= previous || offset >= CreationDefinition.MAX_SIZE * CreationDefinition.MAX_SIZE)
                throw new IllegalArgumentException("Invalid game pose edit");
            previous = offset;
        }
    }

    byte[] apply(byte[] original, int size) {
        byte[] view = original == null ? new byte[size] : original.clone();
        for (int change : changes) {
            int offset = change >> 4;
            if (offset >= size || original != null && original[offset] == (change & 15))
                throw new IllegalArgumentException("Invalid or redundant game pose edit");
            view[offset] = (byte) (change & 15);
        }
        return view;
    }

    PoseReference edited(byte[] original, byte[] pixels) {
        if (original == null || pixels.length != original.length)
            throw new IllegalArgumentException("Load the matching game pose before editing");
        var edits = new ArrayList<Integer>();
        for (int i = 0; i < pixels.length; i++) {
            if (pixels[i] < 0 || pixels[i] > 15) throw new IllegalArgumentException("Invalid game pose ink");
            if (pixels[i] != original[i]) edits.add(i << 4 | pixels[i]);
        }
        return new PoseReference(game, sheet, pose, hash, edits);
    }
}

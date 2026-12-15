package com.openggf.graphics;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Picture-only ownership aligned with the packed frame's tile indices. */
public final class MotionPacket {
    public enum Anchoring { FOLLOW, WORLD, SCREEN }
    public sealed interface Binding permits Owner, Screen { }
    /** Screen geometry has no world anchor or owner identity. */
    public enum Screen implements Binding { INSTANCE }
    /** Keys are opaque equality tokens supplied by the level presenter. */
    public record Owner(Object key, int x, int y, Anchoring anchoring) implements Binding {
        public Owner { Objects.requireNonNull(key); Objects.requireNonNull(anchoring); }
    }

    /** One-based owner slots; zero marks a tile with no motion binding. */
    static final class TileBindings {
        final int[] motionOwner;
        final Binding[] bindings;
        final Object collection;

        TileBindings(int[] motionOwner, Binding[] bindings, Object collection) {
            this.motionOwner = motionOwner;
            this.bindings = bindings;
            this.collection = collection;
        }

        Binding binding(int index) {
            int slot = motionOwner[index];
            return slot == 0 ? null : bindings[slot - 1];
        }
    }

    private final int cameraX, cameraY;
    private final Map<Object, Owner> owners;
    private final TileBindings tiles;

    MotionPacket(int cameraX, int cameraY, TileBindings tiles) {
        this.cameraX = cameraX;
        this.cameraY = cameraY;
        this.tiles = tiles;
        if (tiles == null) {
            owners = Map.of();
        } else {
            var retained = new HashMap<Object, Owner>();
            for (int slot : tiles.motionOwner) {
                if (slot != 0 && tiles.bindings[slot - 1] instanceof Owner owner)
                    retained.put(owner.key(), owner);
            }
            owners = Map.copyOf(retained);
        }
    }

    private MotionPacket(int cameraX, int cameraY, Map<Object, Owner> owners) {
        this.cameraX = cameraX;
        this.cameraY = cameraY;
        this.owners = owners;
        this.tiles = null;
    }

    /** Retire the per-tile column once only anchors are needed for pairing. */
    public MotionPacket anchorsOnly() { return new MotionPacket(cameraX, cameraY, owners); }
    public int cameraX() { return cameraX; }
    public int cameraY() { return cameraY; }
    public Map<Object, Owner> owners() { return owners; }
    public boolean screen(int index) { return tiles != null && tiles.binding(index) == Screen.INSTANCE; }
    public Owner owner(int index) {
        return tiles != null && tiles.binding(index) instanceof Owner owner ? owner : null;
    }

    Binding binding(SpritePresentation.Frame frame, int index) {
        var source = frame.motion;
        // The shared binding table identifies descendants of this exact picture.
        return tiles != null && source != null && tiles.bindings == source.bindings ? source.binding(index) : null;
    }
}

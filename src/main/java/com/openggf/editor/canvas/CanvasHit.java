package com.openggf.editor.canvas;

/** What the pointer is over in the level view. {@code id} is a placement ID for objects and rings, else -1. */
public record CanvasHit(Kind kind, int id, Handle handle) {
    public enum Kind { OBJECT, RING, REGION_HANDLE, START, LEVEL_EDGE, WATER }

    /** A grip on a rectangle: which sides it moves, as -1 (left/top), 0 or 1 (right/bottom). */
    public enum Handle {
        NW(-1, -1), N(0, -1), NE(1, -1), E(1, 0), SE(1, 1), S(0, 1), SW(-1, 1), W(-1, 0);

        public final int dx, dy;

        Handle(int dx, int dy) { this.dx = dx; this.dy = dy; }
    }

    public static final java.util.List<Handle> HANDLES = java.util.List.of(Handle.values());

    public boolean placement() { return kind == Kind.OBJECT || kind == Kind.RING; }
}

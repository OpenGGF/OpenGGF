package com.openggf.graphics;

import com.openggf.ExternalContentMode;
import com.openggf.ExternalContentPolicy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/** Engine collection bridge. The disabled path creates no owner table or sidecar. */
public final class SpriteMotionInternalAccess {
    // NORMAL exposes the host's allowsExternalCode() capability without a graphics -> gameplay
    // dependency. Never use the active session policy here: desktop restrictions must not skip checks.
    private static final boolean EXTERNAL_CODE_POSSIBLE =
            new ExternalContentPolicy(ExternalContentMode.NORMAL).mayImportMods();

    private SpriteMotionInternalAccess() { }
    static final class Collection {
        final Object identity = new Object();
        final java.util.Map<Object, MotionPacket.Owner> anchors = new java.util.HashMap<>();
    }
    private static void engineCaller() {
        if (!EXTERNAL_CODE_POSSIBLE) return;
        if (com.openggf.util.EngineCallerAccess.callerOutside(SpriteMotionInternalAccess.class).getClassLoader()
                != SpriteMotionInternalAccess.class.getClassLoader())
            throw new SecurityException("Motion ownership belongs to the engine presenter");
    }
    public static void installCameraOffset(GraphicsManager graphics, SpriteMotionProjection.Offset camera) {
        engineCaller();
        graphics.sceneMotionOffset = camera;
    }
    public static void withProjection(GraphicsManager graphics, SpriteMotionProjection projection, Runnable draw) {
        engineCaller();
        var previous = graphics.spriteMotionProjection;
        graphics.spriteMotionProjection = projection;
        try { draw.run(); }
        finally { graphics.spriteMotionProjection = previous; }
    }
    public static void clearProjection(GraphicsManager graphics) {
        engineCaller();
        graphics.spriteMotionProjection = null;
        graphics.sceneMotionOffset = null;
    }
    public static SpriteMotionProjection.Offset cameraOffset(GraphicsManager graphics) {
        return graphics.sceneMotionOffset == null ? SpriteMotionProjection.Offset.ZERO : graphics.sceneMotionOffset;
    }
    public static SpriteMotionProjection.Offset offset(GraphicsManager graphics, SpritePresentation.Frame frame, int index) {
        var projection = graphics.spriteMotionProjection;
        return projection == null ? SpriteMotionProjection.Offset.ZERO : projection.offset(frame, index);
    }
    public record Capture(SpritePresentation.Frame frame, MotionPacket motion) { }

    public static Capture collect(GraphicsManager graphics, int cameraX, int cameraY,
                                  Supplier<SpritePresentation.Frame> producer) {
        engineCaller();
        if (graphics.spriteMotionCollection != null) throw new IllegalStateException("Nested motion collection");
        var collection = new Collection();
        graphics.spriteMotionCollection = collection;
        try {
            var frame = producer.get();
            var bindings = frame.motion;
            if (bindings != null && bindings.collection != collection.identity) bindings = null;
            return new Capture(frame, new MotionPacket(cameraX, cameraY, bindings));
        } finally {
            graphics.spriteMotionCollection = null;
            graphics.spriteMotionOwner = null;
        }
    }
    public static boolean collecting(GraphicsManager graphics) {
        return graphics != null && graphics.spriteMotionCollection != null;
    }
    public static void withOwner(GraphicsManager graphics, MotionPacket.Binding owner, Runnable draw) {
        if (!collecting(graphics)) { draw.run(); return; }
        engineCaller();
        withCollectedOwner(graphics, owner, draw);
    }

    // Package-private: sprite replay already carries an engine-captured owner.
    // Callers must have an active motion collection.
    static void withCollectedOwner(GraphicsManager graphics, MotionPacket.Binding owner, Runnable draw) {
        var previous = graphics.spriteMotionOwner;
        graphics.spriteMotionOwner = owner instanceof MotionPacket.Owner anchor
                ? graphics.spriteMotionCollection.anchors.computeIfAbsent(anchor.key(), ignored -> anchor) : owner;
        try { draw.run(); }
        finally { graphics.spriteMotionOwner = previous; }
    }
    /** Collects a filtered, replaced or reordered picture with its source indices. */
    public static final class Replacements {
        private final SpritePresentation.Frame source;
        private final List<SpritePresentation.Tile> tiles = new ArrayList<>();
        private int[] motionOwner;

        public Replacements(SpritePresentation.Frame source) {
            this.source = Objects.requireNonNull(source);
        }

        public int size() { return tiles.size(); }

        public void replacement(int sourceIndex, SpritePresentation.Tile replacement) {
            int index = size();
            tiles.add(Objects.requireNonNull(replacement));
            if (source.motion == null) return;
            int slot = source.motion.motionOwner[sourceIndex];
            if (slot != 0) {
                reserveOwners(size());
                motionOwner[index] = slot;
            }
        }

        public void addAll(Replacements other) {
            if (source != other.source) throw new IllegalArgumentException("Different source pictures");
            int start = size();
            tiles.addAll(other.tiles);
            if (other.motionOwner != null && other.size() != 0) {
                reserveOwners(size());
                System.arraycopy(other.motionOwner, 0, motionOwner, start, Math.min(other.size(), other.motionOwner.length));
            }
        }

        public void clear() {
            if (motionOwner != null) Arrays.fill(motionOwner, 0, Math.min(size(), motionOwner.length), 0);
            tiles.clear();
        }

        private void reserveOwners(int size) {
            if (motionOwner == null) motionOwner = new int[Math.max(16, size)];
            else if (motionOwner.length < size)
                motionOwner = Arrays.copyOf(motionOwner, Math.max(motionOwner.length * 2, size));
        }

        public SpritePresentation.Frame frame(List<SpritePresentation.Primitive> primitives,
                                              Map<Integer, SpritePresentation.PatternVersion> versions) {
            var motion = motionOwner == null ? null : new MotionPacket.TileBindings(
                    Arrays.copyOf(motionOwner, size()), source.motion.bindings, source.motion.collection);
            return new SpritePresentation.Frame(tiles, primitives, versions, motion);
        }
    }
}

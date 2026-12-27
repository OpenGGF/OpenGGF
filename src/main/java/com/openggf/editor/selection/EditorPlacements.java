package com.openggf.editor.selection;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties;

/** Where a placement sits: regions grow right and down from x/y, everything else is centred on it. */
public final class EditorPlacements {
    private EditorPlacements() { }

    /** World rectangle; {@code right} and {@code bottom} are exclusive. */
    public record Box(int x, int y, int width, int height) {
        public int right() { return x + width; }
        public int bottom() { return y + height; }
        public boolean contains(int px, int py) { return px >= x && py >= y && px < right() && py < bottom(); }
        public boolean intersects(Box other) {
            return x < other.right() && other.x < right() && y < other.bottom() && other.y < bottom();
        }
    }

    /**
     * Whether two layouts are the same apart from the size of custom sprites. That size follows the
     * drawing, which has its own history, so resizing a drawing must not block undo in the level.
     */
    static boolean sameLayout(com.openggf.level.MutableLevel.ObjectBackedRingState left,
                              com.openggf.level.MutableLevel.ObjectBackedRingState right) {
        if (!left.rings().equals(right.rings()) || !left.mapping().equals(right.mapping())
                || left.objects().size() != right.objects().size()) return false;
        for (int i = 0; i < left.objects().size(); i++) {
            ObjectSpawn a = left.objects().get(i), b = right.objects().get(i);
            if (a.equals(b)) continue;
            if (!(a.authoredProperties() instanceof AuthoredObjectProperties.Creation own)
                    || !(b.authoredProperties() instanceof AuthoredObjectProperties.Creation other)
                    || !own.creationId().equals(other.creationId())
                    || !a.equals(com.openggf.editor.properties.EditorGizmoPlacements.withProperties(b, own))) return false;
        }
        return true;
    }

    /** Camera, music, warp and Stageplay areas: a rectangle the player walks into. */
    public static boolean isRegion(ObjectSpawn spawn) {
        return switch (spawn.authoredProperties()) {
            case AuthoredObjectProperties.CameraZone ignored -> true;
            case AuthoredObjectProperties.MusicZone ignored -> true;
            case AuthoredObjectProperties.Warp ignored -> true;
            case AuthoredObjectProperties.StageplayTrigger ignored -> true;
            case null, default -> false;
        };
    }

    /** The authored rectangle, or null for a placement whose size only its art knows. */
    public static Box authoredBox(ObjectSpawn spawn) {
        var properties = spawn.authoredProperties();
        if (properties == null) return null;
        return isRegion(spawn) ? new Box(spawn.x(), spawn.y(), properties.width(), properties.height())
                : new Box(spawn.x() - properties.width() / 2, spawn.y() - properties.height() / 2, properties.width(), properties.height());
    }

    /** The same region with another size. */
    public static AuthoredObjectProperties resized(AuthoredObjectProperties properties, int width, int height) {
        return switch (properties) {
            case AuthoredObjectProperties.CameraZone z -> new AuthoredObjectProperties.CameraZone(width, height,
                    z.minX(), z.maxX(), z.minY(), z.maxY(), z.releaseCondition(), z.releaseAt());
            case AuthoredObjectProperties.MusicZone z -> new AuthoredObjectProperties.MusicZone(width, height, z.music(), z.once());
            case AuthoredObjectProperties.Warp z -> new AuthoredObjectProperties.Warp(width, height, z.link(), z.twoWay());
            case AuthoredObjectProperties.StageplayTrigger z -> new AuthoredObjectProperties.StageplayTrigger(width, height,
                    z.resource(), z.trigger(), z.blocking(), z.once(), z.consume());
            default -> throw new IllegalArgumentException("This placement has no size to drag");
        };
    }
}

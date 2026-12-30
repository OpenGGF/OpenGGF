package com.openggf.level.objects.creation;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/**
 * One custom sprite a creator drew: indexed frames, animations by role, a hitbox and a behaviour.
 * {@code palette} selects a level palette line (0..3) or, from {@link #CUSTOM_PALETTE}, one of the
 * library's own palettes.
 */
public record CreationDefinition(String id, String name, int width, int height, int palette, List<Frame> frames,
                                 List<Animation> animations, Hitbox hitbox, CreationBehaviour behaviour) {
    public static final int CUSTOM_PALETTE = 4;
    public static final int MIN_SIZE = 8;
    public static final int MAX_SIZE = 128;
    public static final int MAX_FRAMES = 32;
    public static final int MAX_STEPS = 64;
    public static final int MAX_NAME = 48;

    /** When an animation plays. Every creation has an {@code IDLE}; other roles fall back to it. */
    public enum Role { IDLE, MOVE, ACTION, HURT, DEFEAT }
    public enum Loop { LOOP, PING_PONG, ONCE }

    /** One picture: a palette index 0..15 per pixel in rows from the top left; 0 is transparent. */
    public static final class Frame {
        private final byte[] pixels;
        private final PoseReference reference;
        /** Only present on a live editor or play view. Never part of file identity or the codec. */
        private final Frame original;

        public Frame(byte[] pixels) {
            this.pixels = pixels.clone();
            for (byte pixel : this.pixels)
                if (pixel < 0 || pixel > 15) throw new IllegalArgumentException("Creation pixels are palette indices 0..15");
            reference = null;
            original = null;
        }

        private Frame(PoseReference reference, int size, Frame original) {
            this.reference = Objects.requireNonNull(reference);
            this.original = original;
            pixels = reference.apply(original == null ? null : original.pixels, size);
        }

        /** File readers do not need media. The unresolved view contains only the creator's ink. */
        public static Frame linked(PoseReference reference, int size) {
            if (size < 1 || size > MAX_SIZE * MAX_SIZE) throw new IllegalArgumentException("Invalid game pose size");
            return new Frame(reference, size, null);
        }

        public PoseReference reference() { return reference; }
        public boolean ready() { return reference == null || original != null; }

        /** Called after the game has verified this pose's source, dimensions and signature. */
        public Frame resolve(Frame source) {
            if (source.reference != null || source.length() != length()) throw new IllegalArgumentException("Wrong game pose");
            return new Frame(reference, length(), source);
        }

        public Frame edited(byte[] next) {
            return reference == null ? new Frame(next)
                    : new Frame(reference.edited(original == null ? null : original.pixels, next), length(), original);
        }

        /** Reset only this pose. Keep the link, including when this frame was duplicated. */
        public Frame restored() {
            if (reference == null || reference.changes().isEmpty()) return this;
            return new Frame(new PoseReference(reference.game(), reference.sheet(), reference.pose(),
                    reference.hash(), List.of()), length(), original);
        }

        /** For copying to a drawing, generated covers and other views that may leave this game. */
        public Frame authored() { return original == null ? this : linked(reference, length()); }

        public byte[] pixels() { return pixels.clone(); }
        public int pixel(int offset) { return pixels[offset]; }
        public int length() { return pixels.length; }

        @Override public boolean equals(Object other) {
            if (!(other instanceof Frame that)) return false;
            return reference == null ? that.reference == null && Arrays.equals(pixels, that.pixels)
                    : length() == that.length() && reference.equals(that.reference);
        }
        @Override public int hashCode() { return reference == null ? Arrays.hashCode(pixels) : reference.hashCode(); }
    }

    /** One frame held for {@code duration} sixtieths of a second. */
    public record Step(int frame, int duration) {
        public Step {
            if (frame < 0 || frame >= MAX_FRAMES) throw new IllegalArgumentException("Animation frame is out of range");
            if (duration < 1 || duration > 600) throw new IllegalArgumentException("Animation step must last 1..600 frames");
        }
    }

    public record Animation(Role role, Loop loop, List<Step> steps) {
        public Animation {
            Objects.requireNonNull(role, "role");
            Objects.requireNonNull(loop, "loop");
            steps = List.copyOf(steps);
            if (steps.isEmpty() || steps.size() > MAX_STEPS)
                throw new IllegalArgumentException("An animation has 1.." + MAX_STEPS + " steps");
        }
    }

    /** Touch and solid area in picture pixels from the top left, before flips. */
    public record Hitbox(int x, int y, int width, int height) { }

    public CreationDefinition {
        id = requireId(id);
        name = requireName(name);
        requireSize(width, "width");
        requireSize(height, "height");
        if (palette < 0 || palette >= CUSTOM_PALETTE + CreationLibrary.MAX_PALETTES)
            throw new IllegalArgumentException("Creation palette is out of range");
        frames = List.copyOf(frames);
        if (frames.isEmpty() || frames.size() > MAX_FRAMES)
            throw new IllegalArgumentException("A creation has 1.." + MAX_FRAMES + " frames");
        for (Frame frame : frames)
            if (frame.length() != width * height) throw new IllegalArgumentException("Every frame must match the creation size");
        animations = List.copyOf(animations);
        var roles = new HashSet<Role>();
        for (Animation animation : animations) {
            if (!roles.add(animation.role())) throw new IllegalArgumentException("A creation has one animation per role");
            for (Step step : animation.steps())
                if (step.frame() >= frames.size()) throw new IllegalArgumentException("Animation step names a missing frame");
        }
        if (!roles.contains(Role.IDLE)) throw new IllegalArgumentException("A creation needs an idle animation");
        Objects.requireNonNull(hitbox, "hitbox");
        if (hitbox.x() < 0 || hitbox.y() < 0 || hitbox.width() < 1 || hitbox.height() < 1
                || (long) hitbox.x() + hitbox.width() > width || (long) hitbox.y() + hitbox.height() > height)
            throw new IllegalArgumentException("The hitbox must lie inside the picture");
        Objects.requireNonNull(behaviour, "behaviour");
    }

    /** A blank one-frame creation with a full-size hitbox. */
    public static CreationDefinition blank(String id, String name, int width, int height, int palette,
                                           CreationBehaviour behaviour) {
        requireSize(width, "width");
        requireSize(height, "height");
        return new CreationDefinition(id, name, width, height, palette, List.of(new Frame(new byte[width * height])),
                List.of(new Animation(Role.IDLE, Loop.LOOP, List.of(new Step(0, 8)))),
                new Hitbox(0, 0, width, height), behaviour);
    }

    public Animation animation(Role role) {
        Animation idle = null;
        for (int i = 0; i < animations.size(); i++) {
            Animation animation = animations.get(i);
            if (animation.role() == role) return animation;
            if (animation.role() == Role.IDLE) idle = animation;
        }
        return idle;
    }

    public boolean usesGameArt() { return frames.stream().anyMatch(frame -> frame.reference() != null); }

    public boolean usesCustomPalette() { return palette >= CUSTOM_PALETTE; }

    /** 8x8 tiles in all pictures, before duplicate tiles are shared. */
    public int tiles() { return frames.size() * (width / 8) * (height / 8); }

    /** The same creation drawn in another palette. */
    public CreationDefinition withPalette(int next) {
        return next == palette ? this : new CreationDefinition(id, name, width, height, next, frames, animations, hitbox, behaviour);
    }

    public static String requireId(String id) {
        if (id == null || !id.matches("[a-z0-9][a-z0-9-]{0,63}"))
            throw new IllegalArgumentException("A creation id has 1..64 lower-case letters, digits or hyphens");
        return id;
    }

    static String requireName(String name) {
        if (name == null || name.isBlank() || name.codePointCount(0, name.length()) > MAX_NAME
                || name.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("A name has 1.." + MAX_NAME + " printable characters");
        return name;
    }

    private static void requireSize(int size, String label) {
        if (size < MIN_SIZE || size > MAX_SIZE || size % 8 != 0)
            throw new IllegalArgumentException("Creation " + label + " must be a multiple of 8 from 8 to 128");
    }
}

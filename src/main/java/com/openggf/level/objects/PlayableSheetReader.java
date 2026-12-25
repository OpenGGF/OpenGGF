package com.openggf.level.objects;

import com.openggf.game.ModApi;
import com.openggf.game.ModKeySyntax;
import com.openggf.io.ModInputLimits;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Strict bounded reader for the canonical GGFP playable-sheet container v2. */
@ModApi
public final class PlayableSheetReader {
    static final int BASE = tag("BASE"), META = tag("META"), FRAM = tag("FRAM"),
            ANIM = tag("ANIM"), APND = tag("APND"), NFRM = tag("NFRM");
    private PlayableSheetReader() {}

    public static PlayableSheet read(byte[] bytes) throws IOException {
        return read(bytes, ModInputLimits.production());
    }

    public static PlayableSheet read(byte[] bytes, ModInputLimits limits) throws IOException {
        Objects.requireNonNull(bytes, "bytes"); Objects.requireNonNull(limits, "limits");
        if (bytes.length > limits.maxAssetBytes()) throw invalid("container exceeds byte limit");
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            if (in.readInt() != tag("GGFP")) throw invalid("bad magic");
            if (in.readUnsignedShort() != 2) throw invalid("unsupported version");
            int sectionCount = in.readUnsignedShort();
            if (sectionCount < 4 || sectionCount > 64) throw invalid("invalid section count");
            LinkedHashMap<Integer, byte[]> sections = new LinkedHashMap<>();
            for (int i = 0; i < sectionCount; i++) {
                int tag = in.readInt();
                long rawLength = Integer.toUnsignedLong(in.readInt());
                if (rawLength > limits.maxAssetBytes() || rawLength > in.available()) {
                    throw invalid("invalid section length");
                }
                byte[] payload = in.readNBytes((int) rawLength);
                if (sections.putIfAbsent(tag, payload) != null) throw invalid("duplicate section");
            }
            if (in.read() != -1) throw invalid("trailing bytes");
            requireOrder(sections.keySet());
            byte[] basePayload = required(sections, BASE);
            byte[] metaPayload = required(sections, META);
            byte[] framePayload = required(sections, FRAM);
            byte[] animPayload = required(sections, ANIM);
            for (int tag : sections.keySet()) {
                if (tag != BASE && tag != META && tag != FRAM && tag != ANIM && tag != APND && tag != NFRM
                        && (tag & 0x80000000) == 0) throw invalid("unknown required section");
            }
            byte[] ggfs = parseBase(basePayload, limits);
            BakedSheetReader.BakedSheet base = BakedSheetReader.read(ggfs, limits);
            Meta meta = parseMeta(metaPayload, limits);
            List<Frame> frames = parseFrames(framePayload, base.frames().size(), base.patterns().length,
                    meta.bankSize(), limits);
            Map<String, Animation> animations = parseAnimations(animPayload, frames.size(), limits);
            Map<String, List<Integer>> appendages = sections.containsKey(APND)
                    ? parseAppendages(sections.get(APND), frames.size(), limits) : Map.of();
            return new PlayableSheet(ggfs, meta, frames, animations, appendages,
                    sections.containsKey(NFRM) ? parseNativeFrames(sections.get(NFRM), frames.size()) : Map.of());
        } catch (EOFException failure) {
            throw invalid("truncated container", failure);
        }
    }

    private static byte[] parseBase(byte[] payload, ModInputLimits limits) throws IOException {
        try (DataInputStream in = input(payload)) {
            long length = Integer.toUnsignedLong(in.readInt());
            if (length == 0 || length > limits.maxAssetBytes() || length != in.available())
                throw invalid("BASE embedded length mismatch");
            return in.readNBytes((int) length);
        }
    }

    private static Meta parseMeta(byte[] payload, ModInputLimits limits) throws IOException {
        if (payload.length != 12) throw invalid("META length");
        try (DataInputStream in = input(payload)) {
            long basePattern = Integer.toUnsignedLong(in.readInt());
            long bank = Integer.toUnsignedLong(in.readInt());
            int palette = in.readUnsignedByte(), flags = in.readUnsignedByte(), reserved = in.readUnsignedShort();
            if (basePattern > Integer.MAX_VALUE || bank == 0 || bank > Integer.MAX_VALUE
                    || basePattern + bank > Integer.MAX_VALUE || palette > 3
                    || flags != 0 || reserved != 0) throw invalid("invalid META");
            long bankLimit = Math.min(limits.maxSheetPatterns(),
                    com.openggf.graphics.PatternAtlasRange.SIDEKICK_BANKS.size());
            if (bank > bankLimit) throw invalid("bank size exceeds limit");
            return new Meta((int) basePattern, (int) bank, palette);
        }
    }

    private static List<Frame> parseFrames(byte[] payload, int expectedFrames, int patterns,
                                            int bankSize, ModInputLimits limits) throws IOException {
        try (DataInputStream in = input(payload)) {
            int count = in.readUnsignedShort();
            if (count != expectedFrames || count > limits.maxSheetFrames()) throw invalid("FRAM count mismatch");
            ArrayList<Frame> result = new ArrayList<>(count); long totalRuns = 0;
            for (int i = 0; i < count; i++) {
                int ox = in.readShort(), oy = in.readShort();
                int width = in.readUnsignedShort(), height = in.readUnsignedShort(), runCount = in.readUnsignedShort();
                if (width == 0 || height == 0 || runCount == 0 || (totalRuns += runCount) > limits.maxSheetPieces())
                    throw invalid("invalid playable frame");
                ArrayList<DplcRun> runs = new ArrayList<>(runCount);
                for (int r = 0; r < runCount; r++) {
                    int source = in.readUnsignedShort(), tiles = in.readUnsignedShort(), offset = in.readUnsignedShort();
                    if (tiles == 0 || source + (long) tiles > patterns || offset + (long) tiles > bankSize)
                        throw invalid("DPLC span out of bounds");
                    runs.add(new DplcRun(source, tiles, offset));
                }
                result.add(new Frame(ox, oy, width, height, runs));
            }
            requireEnd(in, "FRAM"); return List.copyOf(result);
        }
    }

    /** Locomotion cycles with four native slope sets. */
    private static final Set<String> SLOPE_KEYS = Set.of("WALK", "RUN", "PEELOUT");

    private static Map<String, Animation> parseAnimations(byte[] payload, int frames,
                                                           ModInputLimits limits) throws IOException {
        try (DataInputStream in = input(payload)) {
            int count = in.readUnsignedShort();
            if (count > limits.maxSheetFrames()) throw invalid("animation count exceeds limit");
            LinkedHashMap<String, Animation> result = new LinkedHashMap<>(); String prior = null;
            long totalSteps = 0;
            for (int i = 0; i < count; i++) {
                String key = string(in);
                try { com.openggf.game.CanonicalAnimation.valueOf(key); }
                catch (IllegalArgumentException rejected) { throw invalid("invalid animation key", rejected); }
                if (prior != null && compareUtf8(prior, key) >= 0) throw invalid("animation keys not sorted/unique");
                prior = key; int steps = in.readUnsignedShort();
                if (steps == 0 || (totalSteps += steps) > limits.maxSheetPieces()) throw invalid("invalid animation step count");
                ArrayList<AnimationStep> values = new ArrayList<>(steps);
                for (int s = 0; s < steps; s++) {
                    int frame = in.readUnsignedShort(), duration = in.readUnsignedShort();
                    int flags = in.readUnsignedByte(), reserved = in.readUnsignedByte();
                    if (frame >= frames || duration == 0 || (flags & ~1) != 0 || reserved != 0
                            || (flags == 1 && s + 1 != steps))
                        throw invalid("invalid animation step");
                    values.add(new AnimationStep(frame, duration, (flags & 1) != 0));
                }
                int speed = in.readUnsignedByte();
                int end = in.readUnsignedByte();
                int loopBackSteps = end == 3 ? in.readUnsignedShort() : 0;
                String next = string(in);
                int slopeCount = in.readUnsignedByte();
                if (speed > 1 || end > 3
                        || (end == 3 && (loopBackSteps == 0 || loopBackSteps > steps))
                        || (slopeCount != 0 && slopeCount != 4))
                    throw invalid("invalid animation metadata");
                try { com.openggf.game.CanonicalAnimation.valueOf(next); }
                catch (IllegalArgumentException e) { throw invalid("invalid next animation", e); }
                totalSteps += (long) slopeCount * steps;
                if (totalSteps > limits.maxSheetPieces()) throw invalid("slope frames exceed limit");
                List<List<Integer>> slopes = new ArrayList<>();
                for (int a = 0; a < slopeCount; a++) {
                    List<Integer> set = new ArrayList<>();
                    for (int f = 0; f < steps; f++) {
                        int index = in.readUnsignedShort();
                        if (index >= frames) throw invalid("dangling slope frame");
                        set.add(index);
                    }
                    slopes.add(List.copyOf(set));
                }
                if (slopeCount != 0 && (!SLOPE_KEYS.contains(key)
                        || speed == 0 || steps % 2 != 0)) throw invalid("invalid slope animation");
                if (speed == 1 && values.stream().anyMatch(step -> step.duration() != 1))
                    throw invalid("speed-driven steps require unit duration");
                boolean nativeSpeed = Set.of("WALK", "RUN", "PEELOUT", "ROLL", "ROLL2", "PUSH").contains(key);
                if ((speed == 1) != nativeSpeed)
                    throw invalid("locomotion requires native speed timing; other poses require fixed durations");
                result.put(key, new Animation(values, speed == 1,
                        switch (end) {
                            case 0 -> com.openggf.sprites.animation.SpriteAnimationEndAction.LOOP;
                            case 1 -> com.openggf.sprites.animation.SpriteAnimationEndAction.HOLD;
                            case 2 -> com.openggf.sprites.animation.SpriteAnimationEndAction.SWITCH;
                            case 3 -> com.openggf.sprites.animation.SpriteAnimationEndAction.LOOP_BACK;
                            default -> throw invalid("invalid end action");
                        },
                        next, slopes, loopBackSteps));
            }
            if (!result.containsKey("WAIT")) throw invalid("animation table requires WAIT");
            for (var animation : result.values()) {
                if (animation.endAction() == com.openggf.sprites.animation.SpriteAnimationEndAction.SWITCH
                        && !result.containsKey(animation.nextAnimation())) throw invalid("missing next animation");
            }
            requireEnd(in, "ANIM"); return Collections.unmodifiableMap(result);
        }
    }

    private static Map<String, List<Integer>> parseAppendages(byte[] payload, int frames,
                                                               ModInputLimits limits) throws IOException {
        try (DataInputStream in = input(payload)) {
            int count = in.readUnsignedShort();
            if (count > limits.maxSheetFrames()) throw invalid("appendage count exceeds limit");
            LinkedHashMap<String, List<Integer>> result = new LinkedHashMap<>(); String prior = null;
            long total = 0;
            for (int i = 0; i < count; i++) {
                String key = string(in);
                try { ModKeySyntax.requireDisplayKey(key); }
                catch (IllegalArgumentException rejected) { throw invalid("invalid appendage key", rejected); }
                if (prior != null && compareUtf8(prior, key) >= 0) throw invalid("appendage keys not sorted/unique");
                prior = key; int frameCount = in.readUnsignedShort();
                if (frameCount == 0 || (total += frameCount) > limits.maxSheetPieces()) throw invalid("invalid appendage frame count");
                ArrayList<Integer> indices = new ArrayList<>(frameCount);
                for (int f = 0; f < frameCount; f++) { int index = in.readUnsignedShort(); if (index >= frames) throw invalid("dangling appendage frame"); indices.add(index); }
                result.put(key, List.copyOf(indices));
            }
            requireEnd(in, "APND"); return Collections.unmodifiableMap(result);
        }
    }

    private static Map<String, Integer> parseNativeFrames(byte[] payload, int frames) throws IOException {
        try (var in = input(payload)) {
            int count = in.readUnsignedShort();
            if (count > 1024) throw invalid("too many native poses");
            var result = new LinkedHashMap<String, Integer>();
            String prior = null;
            for (int i = 0; i < count; i++) {
                String key = string(in);
                if (!key.matches("[a-z][a-z0-9-]*/[a-z0-9-]+") || key.length() > 128
                        || prior != null && compareUtf8(prior, key) >= 0) throw invalid("invalid native pose key/order");
                int frame = in.readUnsignedShort();
                if (frame >= frames) throw invalid("dangling native pose frame");
                result.put(key, frame); prior = key;
            }
            requireEnd(in, "NFRM");
            return Collections.unmodifiableMap(result);
        }
    }

    private static void requireOrder(Set<Integer> tags) throws IOException {
        List<Integer> list = new ArrayList<>(tags);
        if (list.size() < 4 || list.get(0) != BASE || list.get(1) != META || list.get(2) != FRAM || list.get(3) != ANIM)
            throw invalid("required sections out of order");
        boolean sawOptionalUnknown = false, sawNativeFrames = false;
        for (int i = 4; i < list.size(); i++) {
            int tag = list.get(i);
            if (tag == APND || tag == NFRM) {
                if (sawOptionalUnknown || tag == APND && sawNativeFrames) throw invalid("optional known section out of order");
                if (tag == NFRM) sawNativeFrames = true;
            }
            else { sawOptionalUnknown = true; if ((tag & 0x80000000) == 0) throw invalid("unknown required section"); }
        }
    }

    private static byte[] required(Map<Integer, byte[]> sections, int tag) throws IOException { byte[] value = sections.get(tag); if (value == null) throw invalid("missing required section"); return value; }
    private static DataInputStream input(byte[] bytes) { return new DataInputStream(new ByteArrayInputStream(bytes)); }
    private static void requireEnd(DataInputStream in, String section) throws IOException { if (in.read() != -1) throw invalid("trailing " + section + " bytes"); }
    private static String string(DataInputStream in) throws IOException {
        int length = in.readUnsignedShort(); if (length == 0) throw invalid("empty key"); byte[] bytes = in.readNBytes(length); if (bytes.length != length) throw new EOFException();
        try { return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString(); }
        catch (CharacterCodingException e) { throw invalid("invalid UTF-8", e); }
    }
    static int compareUtf8(String left, String right) {
        byte[] a = left.getBytes(StandardCharsets.UTF_8), b = right.getBytes(StandardCharsets.UTF_8);
        int length = Math.min(a.length, b.length);
        for (int i = 0; i < length; i++) {
            int compared = Integer.compare(Byte.toUnsignedInt(a[i]), Byte.toUnsignedInt(b[i]));
            if (compared != 0) return compared;
        }
        return Integer.compare(a.length, b.length);
    }
    static int tag(String value) { byte[] b = value.getBytes(StandardCharsets.US_ASCII); return ByteBuffer.wrap(b).getInt(); }
    private static IOException invalid(String message) { return new IOException("Invalid playable sheet: " + message); }
    private static IOException invalid(String message, Throwable cause) { return new IOException("Invalid playable sheet: " + message, cause); }

    @ModApi public record Meta(int basePatternIndex, int bankSize, int paletteLine) {}
    @ModApi public record DplcRun(int sourceTile, int tileCount, int bankOffset) {}
    @ModApi public record Frame(int originX, int originY, int collisionWidth, int collisionHeight, List<DplcRun> runs) { public Frame { runs = List.copyOf(runs); } }
    @ModApi public record AnimationStep(int frameIndex, int duration, boolean loop) {}
    /** loopBackSteps counts final authored steps, before duration expansion; zero for other endings. */
    @ModApi public record Animation(List<AnimationStep> steps, boolean speedDriven,
            com.openggf.sprites.animation.SpriteAnimationEndAction endAction,
            String nextAnimation, List<List<Integer>> slopes, int loopBackSteps) {
        public Animation {
            steps = List.copyOf(steps);
            slopes = slopes.stream().map(List::copyOf).toList();
        }
        public Animation(List<AnimationStep> steps, boolean speedDriven,
                com.openggf.sprites.animation.SpriteAnimationEndAction endAction,
                String nextAnimation, List<List<Integer>> slopes) {
            this(steps, speedDriven, endAction, nextAnimation, slopes, 0);
        }
        public Animation(List<AnimationStep> steps) {
            this(steps, false, steps.getLast().loop()
                    ? com.openggf.sprites.animation.SpriteAnimationEndAction.LOOP
                    : com.openggf.sprites.animation.SpriteAnimationEndAction.HOLD, "WAIT", List.of());
        }
    }
    @ModApi public record PlayableSheet(byte[] baseSheetV1, Meta meta, List<Frame> frames,
            Map<String, Animation> animations, Map<String, List<Integer>> appendages, Map<String, Integer> nativeFrames) {
        public PlayableSheet(byte[] baseSheetV1, Meta meta, List<Frame> frames, Map<String, Animation> animations, Map<String, List<Integer>> appendages) {
            this(baseSheetV1, meta, frames, animations, appendages, Map.of());
        }
        public PlayableSheet {
            nativeFrames = Map.copyOf(nativeFrames);
            baseSheetV1 = baseSheetV1.clone();
            frames = List.copyOf(frames);
            animations = Collections.unmodifiableMap(new LinkedHashMap<>(animations));
            LinkedHashMap<String, List<Integer>> appendageCopy = new LinkedHashMap<>();
            appendages.forEach((key, value) -> appendageCopy.put(key, List.copyOf(value)));
            appendages = Collections.unmodifiableMap(appendageCopy);
        }
        @Override public byte[] baseSheetV1() { return baseSheetV1.clone(); }
        @Override public boolean equals(Object other) { return other instanceof PlayableSheet that
                && Arrays.equals(baseSheetV1, that.baseSheetV1) && meta.equals(that.meta)
                && frames.equals(that.frames) && animations.equals(that.animations)
                && appendages.equals(that.appendages) && nativeFrames.equals(that.nativeFrames); }
        @Override public int hashCode() { return Objects.hash(Arrays.hashCode(baseSheetV1), meta, frames, animations, appendages, nativeFrames); }
    }
}

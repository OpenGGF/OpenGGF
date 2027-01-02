package com.openggf.editor.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.game.ModKeySyntax;
import com.openggf.game.SfxTarget;
import com.openggf.io.ModAssetRoot;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.Set;

/**
 * Custom music and effects (WAV/OGG) and baked art overrides (.ggfs) attached to an editor project.
 *
 * <p>Paths are normalized and relative to the containing {@code .ogfproject} file's parent folder.
 * On export, {@link EditorCampaignExportService} validates formats and size budgets, copies the
 * files into the mod JAR, generates {@code audio/audio-manifest.yaml}, and populates
 * {@code audioOverrides}, {@code sfxOverrides} and {@code artOverrides} in the mod manifest.
 */
public record EditorProjectMedia(List<CustomTrack> tracks, Map<String, String> artOverrides,
                                 Map<String, String> soundEffects) {
    public EditorProjectMedia(List<CustomTrack> tracks, Map<String, String> artOverrides) {
        this(tracks, artOverrides, Map.of());
    }

    /** Sentinel owner used in {@code ExportMusic.Track} when a level picks its own custom track. */
    public static final String PROJECT_MUSIC_OWNER = "project";
    public static final int MAX_TRACKS = 64;
    public static final int MAX_ART_OVERRIDES = 256;
    public static final int MAX_SOUND_EFFECTS = 256;
    public static final EditorProjectMedia EMPTY = new EditorProjectMedia(List.of(), Map.of());

    /** One custom WAV or OGG track carried by the project. */
    public record CustomTrack(
            String localName,
            String assetPath,
            boolean loop,
            long loopStartFrame,
            OptionalLong loopEndFrame,
            float gain,
            boolean tempoEffects,
            Integer overrideStockMusicId,
            String displayName) {
        public CustomTrack(String localName, String assetPath, boolean loop) {
            this(localName, assetPath, loop, 0L, OptionalLong.empty(), 1.0f, false, null, null);
        }

        public CustomTrack(
                String localName,
                String assetPath,
                boolean loop,
                long loopStartFrame,
                OptionalLong loopEndFrame,
                float gain,
                boolean tempoEffects,
                Integer overrideStockMusicId) {
            this(localName, assetPath, loop, loopStartFrame, loopEndFrame, gain, tempoEffects,
                    overrideStockMusicId, null);
        }

        public CustomTrack {
            localName = ModKeySyntax.requireLocalName(localName);
            assetPath = requireRelativeAudioPath(assetPath);
            Objects.requireNonNull(loopEndFrame, "loopEndFrame");
            if (!Float.isFinite(gain) || gain < 0.0f || gain > 4.0f) {
                throw new IllegalArgumentException("Track gain must be finite and in 0..4");
            }
            if (loopStartFrame < 0) {
                throw new IllegalArgumentException("loopStartFrame must be nonnegative");
            }
            if (!loop && (loopStartFrame != 0 || loopEndFrame.isPresent())) {
                throw new IllegalArgumentException("Non-looping tracks require loopStartFrame 0 and no loopEndFrame");
            }
            if (loop && loopEndFrame.isPresent() && loopEndFrame.getAsLong() <= loopStartFrame) {
                throw new IllegalArgumentException("loopEndFrame must exceed loopStartFrame");
            }
            if (overrideStockMusicId != null && (overrideStockMusicId < 0 || overrideStockMusicId > 0xFFFF)) {
                throw new IllegalArgumentException("overrideStockMusicId must be in 0..65535");
            }
            if (displayName != null) {
                String trimmed = displayName.strip();
                if (trimmed.isEmpty()) {
                    displayName = null;
                } else if (trimmed.length() > 128 || trimmed.codePoints().anyMatch(Character::isISOControl)) {
                    throw new IllegalArgumentException("Track displayName must be bounded printable text");
                } else {
                    displayName = trimmed;
                }
            }
        }

        /** Human-friendly label shown in the music list (custom display name or prettified key). */
        public String label() {
            return displayName != null && !displayName.isBlank()
                    ? displayName
                    : suggestDisplayName(localName);
        }

        /**
         * Turns a filename stem or slug such as {@code coast-theme} or {@code emerald_boss_2} into
         * a friendly track name ({@code Coast Theme}, {@code Emerald Boss 2}).
         */
        public static String suggestDisplayName(String raw) {
            if (raw == null) return "Custom Track";
            String spaced = raw.replace('-', ' ').replace('_', ' ').strip().replaceAll("\\s+", " ");
            if (spaced.isEmpty()) return "Custom Track";
            StringBuilder out = new StringBuilder(spaced.length());
            boolean wordStart = true;
            for (int i = 0; i < spaced.length(); ) {
                int cp = spaced.codePointAt(i);
                i += Character.charCount(cp);
                if (Character.isWhitespace(cp)) {
                    out.append(' ');
                    wordStart = true;
                } else if (wordStart) {
                    out.appendCodePoint(Character.toTitleCase(cp));
                    wordStart = false;
                } else {
                    out.appendCodePoint(cp);
                }
            }
            return out.toString();
        }
    }

    public EditorProjectMedia {
        tracks = List.copyOf(Objects.requireNonNull(tracks, "tracks"));
        Objects.requireNonNull(artOverrides, "artOverrides");
        if (tracks.size() > MAX_TRACKS) {
            throw new IllegalArgumentException("A project supports at most " + MAX_TRACKS + " custom tracks");
        }
        if (artOverrides.size() > MAX_ART_OVERRIDES) {
            throw new IllegalArgumentException("A project supports at most " + MAX_ART_OVERRIDES + " art overrides");
        }
        Set<String> trackNames = new HashSet<>();
        for (CustomTrack track : tracks) {
            if (!trackNames.add(track.localName())) {
                throw new IllegalArgumentException("Duplicate custom track id: " + track.localName());
            }
        }
        Map<String, String> validatedArt = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : artOverrides.entrySet()) {
            String key = requireArtKey(entry.getKey());
            String path = requireRelativeArtPath(entry.getValue());
            validatedArt.put(key, path);
        }
        artOverrides = Collections.unmodifiableMap(validatedArt);
        if (soundEffects.size() > MAX_SOUND_EFFECTS) {
            throw new IllegalArgumentException("Too many project sound effects");
        }
        var sounds = new java.util.TreeMap<String, String>();
        soundEffects.forEach((cue, path) -> sounds.put(new SfxTarget(0, cue).cue(), requireRelativeAudioPath(path)));
        soundEffects = Collections.unmodifiableMap(sounds);
    }

    public boolean isEmpty() {
        return tracks.isEmpty() && artOverrides.isEmpty() && soundEffects.isEmpty();
    }

    public CustomTrack findTrack(String localName) {
        if (localName == null) return null;
        for (CustomTrack track : tracks) {
            if (track.localName().equals(localName)) return track;
        }
        return null;
    }

    public EditorProjectMedia withTrack(CustomTrack track) {
        Objects.requireNonNull(track, "track");
        List<CustomTrack> next = new ArrayList<>(tracks);
        for (int i = 0; i < next.size(); i++) {
            if (next.get(i).localName().equals(track.localName())) {
                next.set(i, track);
                return new EditorProjectMedia(next, artOverrides, soundEffects);
            }
        }
        next.add(track);
        return new EditorProjectMedia(next, artOverrides, soundEffects);
    }

    public EditorProjectMedia withoutTrack(String localName) {
        return new EditorProjectMedia(
                tracks.stream().filter(t -> !t.localName().equals(localName)).toList(),
                artOverrides, soundEffects);
    }

    public EditorProjectMedia withArtOverride(String key, String relativePath) {
        Map<String, String> next = new LinkedHashMap<>(artOverrides);
        next.put(requireArtKey(key), requireRelativeArtPath(relativePath));
        return new EditorProjectMedia(tracks, next, soundEffects);
    }

    public EditorProjectMedia withoutArtOverride(String key) {
        Map<String, String> next = new LinkedHashMap<>(artOverrides);
        next.remove(key);
        return new EditorProjectMedia(tracks, next, soundEffects);
    }

    public EditorProjectMedia withSoundEffect(String cue, String relativePath) {
        var next = new LinkedHashMap<>(soundEffects);
        next.put(cue, relativePath);
        return new EditorProjectMedia(tracks, artOverrides, next);
    }

    public EditorProjectMedia withoutSoundEffect(String cue) {
        var next = new LinkedHashMap<>(soundEffects);
        next.remove(cue);
        return new EditorProjectMedia(tracks, artOverrides, next);
    }

    /** Share a file across several cues. Different acts can reuse the same relative filename. */
    public record EffectClip(String path, String localName, String assetPath, List<SfxTarget> targets) { }

    public List<EffectClip> effectClips(int act) {
        Map<String, List<SfxTarget>> byFile = new LinkedHashMap<>();
        soundEffects.forEach((cue, path) -> byFile.computeIfAbsent(path, ignored -> new ArrayList<>())
                .add(new SfxTarget(act, cue)));
        var clips = new ArrayList<EffectClip>();
        byFile.forEach((path, targets) -> {
            String name = "act-" + act + "-clip-" + (clips.size() + 1);
            String ext = path.toLowerCase(Locale.ROOT).endsWith(".ogg") ? ".ogg" : ".wav";
            clips.add(new EffectClip(path, name, "audio/effects/" + name + ext, List.copyOf(targets)));
        });
        return List.copyOf(clips);
    }

    public static ObjectNode toJson(EditorProjectMedia media) {
        Objects.requireNonNull(media, "media");
        ObjectNode root = JsonNodeFactory.instance.objectNode();
        ArrayNode trackArray = root.putArray("tracks");
        for (CustomTrack track : media.tracks()) {
            ObjectNode node = trackArray.addObject();
            node.put("localName", track.localName());
            node.put("assetPath", track.assetPath());
            node.put("loop", track.loop());
            node.put("loopStartFrame", track.loopStartFrame());
            if (track.loopEndFrame().isPresent()) {
                node.put("loopEndFrame", track.loopEndFrame().getAsLong());
            } else {
                node.putNull("loopEndFrame");
            }
            node.put("gain", track.gain());
            node.put("tempoEffects", track.tempoEffects());
            if (track.overrideStockMusicId() != null) {
                node.put("overrideStockMusicId", track.overrideStockMusicId());
            } else {
                node.putNull("overrideStockMusicId");
            }
            if (track.displayName() != null) {
                node.put("displayName", track.displayName());
            }
        }
        ObjectNode artNode = root.putObject("artOverrides");
        for (Map.Entry<String, String> entry : media.artOverrides().entrySet()) {
            artNode.put(entry.getKey(), entry.getValue());
        }
        if (!media.soundEffects().isEmpty()) {
            var effects = root.putObject("soundEffects");
            media.soundEffects().forEach(effects::put);
        }
        return root;
    }

    public static EditorProjectMedia parse(JsonNode node) throws IOException {
        if (node == null || node.isNull()) {
            return EMPTY;
        }
        if (!node.isObject() || node.size() != (node.has("soundEffects") ? 3 : 2)
                || !node.has("tracks") || !node.has("artOverrides")) {
            throw new IOException("Project media requires tracks, artOverrides and optional soundEffects");
        }
        JsonNode tracksNode = node.get("tracks");
        if (!tracksNode.isArray() || tracksNode.size() > MAX_TRACKS) {
            throw new IOException("Project media tracks must be a list of at most " + MAX_TRACKS);
        }
        List<CustomTrack> tracks = new ArrayList<>(tracksNode.size());
        Set<String> trackFields = Set.of("localName", "assetPath", "loop", "loopStartFrame",
                "loopEndFrame", "gain", "tempoEffects", "overrideStockMusicId");
        Set<String> allowedTrackFields = Set.of("localName", "assetPath", "loop", "loopStartFrame",
                "loopEndFrame", "gain", "tempoEffects", "overrideStockMusicId", "displayName");
        try {
            for (JsonNode item : tracksNode) {
                if (!item.isObject()) {
                    throw new IOException("Custom track must be an object");
                }
                for (String f : trackFields) {
                    if (!item.has(f)) throw new IOException("Missing custom track field: " + f);
                }
                var fieldNames = item.fieldNames();
                while (fieldNames.hasNext()) {
                    String fn = fieldNames.next();
                    if (!allowedTrackFields.contains(fn)) {
                        throw new IOException("Unknown custom track field: " + fn);
                    }
                }
                String localName = text(item.get("localName"), "localName");
                String assetPath = text(item.get("assetPath"), "assetPath");
                boolean loop = bool(item.get("loop"), "loop");
                long loopStart = wholeLong(item.get("loopStartFrame"), "loopStartFrame");
                JsonNode endNode = item.get("loopEndFrame");
                OptionalLong loopEnd = endNode.isNull()
                        ? OptionalLong.empty()
                        : OptionalLong.of(wholeLong(endNode, "loopEndFrame"));
                float gain = finiteFloat(item.get("gain"), "gain");
                boolean tempoEffects = bool(item.get("tempoEffects"), "tempoEffects");
                JsonNode overrideNode = item.get("overrideStockMusicId");
                Integer overrideId = overrideNode.isNull() ? null : wholeInt(overrideNode, "overrideStockMusicId");
                JsonNode displayNode = item.get("displayName");
                String displayName = (displayNode == null || displayNode.isNull())
                        ? null : text(displayNode, "displayName");
                tracks.add(new CustomTrack(localName, assetPath, loop, loopStart, loopEnd,
                        gain, tempoEffects, overrideId, displayName));
            }
            JsonNode artNode = node.get("artOverrides");
            if (!artNode.isObject() || artNode.size() > MAX_ART_OVERRIDES) {
                throw new IOException("Project artOverrides must be an object of at most " + MAX_ART_OVERRIDES);
            }
            Map<String, String> art = new LinkedHashMap<>();
            var fields = artNode.fields();
            while (fields.hasNext()) {
                var entry = fields.next();
                art.put(entry.getKey(), text(entry.getValue(), "artOverride path"));
            }
            Map<String, String> sounds = new LinkedHashMap<>();
            JsonNode soundNode = node.get("soundEffects");
            if (soundNode != null) {
                if (!soundNode.isObject() || soundNode.size() > MAX_SOUND_EFFECTS) {
                    throw new IOException("Project soundEffects must be a bounded mapping");
                }
                for (var entry : soundNode.properties()) {
                    sounds.put(entry.getKey(), text(entry.getValue(), "sound effect file"));
                }
            }
            return new EditorProjectMedia(tracks, art, sounds);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid project media: " + invalid.getMessage(), invalid);
        }
    }

    private static String requireRelativeAudioPath(String path) {
        String normalized = ModAssetRoot.requireNormalizedEntry(Objects.requireNonNull(path, "assetPath"));
        String lower = normalized.toLowerCase(Locale.ROOT);
        if (!lower.endsWith(".wav") && !lower.endsWith(".ogg")) {
            throw new IllegalArgumentException("Custom music must be a WAV (.wav) or OGG Vorbis (.ogg) file: " + path);
        }
        if (normalized.length() > 512) {
            throw new IllegalArgumentException("Custom music path exceeds 512 characters");
        }
        return normalized;
    }

    private static String requireArtKey(String key) {
        if (key == null || key.isBlank() || key.length() > 256
                || key.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Art override key must be bounded printable text");
        }
        return key;
    }

    private static String requireRelativeArtPath(String path) {
        String normalized = ModAssetRoot.requireNormalizedEntry(Objects.requireNonNull(path, "artOverridePath"));
        if (!normalized.toLowerCase(Locale.ROOT).endsWith(".ggfs")) {
            throw new IllegalArgumentException("Art override must be a baked .ggfs sheet: " + path);
        }
        if (normalized.length() > 512) {
            throw new IllegalArgumentException("Art override path exceeds 512 characters");
        }
        return normalized;
    }

    private static String text(JsonNode node, String field) throws IOException {
        if (node == null || !node.isTextual()) {
            throw new IOException("Media " + field + " must be text");
        }
        return node.textValue();
    }

    private static boolean bool(JsonNode node, String field) throws IOException {
        if (node == null || !node.isBoolean()) {
            throw new IOException("Media " + field + " must be true or false");
        }
        return node.booleanValue();
    }

    private static long wholeLong(JsonNode node, String field) throws IOException {
        if (node == null || !node.isIntegralNumber() || !node.canConvertToLong()) {
            throw new IOException("Media " + field + " must be a whole number");
        }
        return node.longValue();
    }

    private static int wholeInt(JsonNode node, String field) throws IOException {
        if (node == null || !node.isIntegralNumber() || !node.canConvertToInt()) {
            throw new IOException("Media " + field + " must be a whole number");
        }
        return node.intValue();
    }

    private static float finiteFloat(JsonNode node, String field) throws IOException {
        if (node == null || !node.isNumber() || !Double.isFinite(node.doubleValue())) {
            throw new IOException("Media " + field + " must be a finite number");
        }
        return (float) node.doubleValue();
    }
}

package com.openggf.graphics.text;

import com.openggf.serialization.EngineMappers;

import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.Character.UnicodeScript;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Host font fallback chains, read from {@code fonts/host-fonts.json}. A language needs no
 * code: its script's faces apply automatically, and a manifest entry can prefer a variant
 * (for example Han glyph forms) or reserve a taller line for it.
 */
final class FontRegistry {
    static final String MANIFEST = "fonts/host-fonts.json";

    private record Entry(Map<TextFace, HostFace> faces, List<String> preferredFor, boolean fallback) { }

    private final Map<TextFace, NativeFace> natives = new EnumMap<>(TextFace.class);
    private final List<Entry> entries = new ArrayList<>();
    private record Selection(TextFace role, java.util.Locale locale) { }
    private record Faces(List<HostFace> preferred, List<HostFace> chain) { }
    private final Map<Selection, Faces> selections = new ConcurrentHashMap<>();
    private final boolean nativeLettering;

    FontRegistry(JsonNode manifest) {
        this(manifest, 1);
    }

    /** {@code scale} multiplies the pixel sizes of the manifest's OpenType faces. */
    FontRegistry(JsonNode manifest, double scale) {
        boolean lettering = false;
        for (TextFace role : TextFace.values()) natives.put(role, new NativeFace(role));
        for (JsonNode node : manifest.path("faces")) {
            String id = node.path("id").asText();
            String format = node.path("format").asText();
            List<String> preferred = new ArrayList<>();
            node.path("preferredFor").forEach(tag -> preferred.add(tag.asText()));
            boolean fallback = node.path("fallback").asBoolean(true);
            Map<TextFace, HostFace> faces = new EnumMap<>(TextFace.class);
            switch (format) {
                case "native" -> {
                    faces.putAll(natives);
                    lettering = true;
                }
                case "bdf", "hex" -> {
                    String resource = node.path("resource").asText();
                    BitmapFace face = new BitmapFace(id,
                            () -> format.equals("bdf") ? BitmapFontTables.bdf(resource) : BitmapFontTables.hex(resource),
                            node.path("ascent").asInt(), node.path("descent").asInt(),
                            node.path("overlayMarks").asBoolean(false));
                    for (TextFace role : TextFace.values()) faces.put(role, face);
                }
                case "opentype" -> {
                    Set<UnicodeScript> scripts = new HashSet<>();
                    node.path("scripts").forEach(script -> scripts.add(UnicodeScript.valueOf(script.asText())));
                    for (TextFace role : TextFace.values()) {
                        JsonNode size = node.path("roles").path((role == TextFace.FIXED ? TextFace.COMPACT : role).name());
                        if (size.isMissingNode()) continue;
                        faces.put(role, new LazyOpenTypeFace(id + "/" + role.name().toLowerCase(java.util.Locale.ROOT),
                                size.path("resource").asText(),
                                Math.max(1, (int) Math.round(size.path("pixels").asInt() * scale)), scripts));
                    }
                }
                default -> throw new IllegalArgumentException("Unknown host font format " + format + " for " + id);
            }
            entries.add(new Entry(faces, List.copyOf(preferred), fallback));
        }
        nativeLettering = lettering;
    }

    static FontRegistry bundled() {
        return read(MANIFEST, 1);
    }

    static FontRegistry read(String manifest, double scale) {
        try (InputStream in = FontRegistry.class.getClassLoader().getResourceAsStream(manifest)) {
            if (in == null) throw new IOException("missing resource " + manifest);
            return new FontRegistry(EngineMappers.json().readTree(in), scale);
        } catch (IOException e) {
            throw new UncheckedIOException("host font manifest " + manifest + " is unreadable", e);
        }
    }

    /** Whether the menu's own pixel lettering comes first; a window with its own fonts leaves it out. */
    boolean nativeLettering() {
        return nativeLettering;
    }

    NativeFace nativeFace(TextFace role) {
        return natives.get(role);
    }

    /** Native lettering first (when the manifest lists it), then language-preferred faces, then the general fallbacks. */
    List<HostFace> chain(TextFace role, TextLanguage language) {
        return faces(role, language).chain();
    }

    List<HostFace> preferred(TextFace role, TextLanguage language) {
        return faces(role, language).preferred();
    }

    // Manifest matching uses the whole locale (including script and region), never bidi direction.
    private Faces faces(TextFace role, TextLanguage language) {
        return selections.computeIfAbsent(new Selection(role, language.locale()), key -> {
            List<HostFace> preferred = selectPreferred(role, language);
            LinkedHashMap<HostFace, Boolean> ordered = new LinkedHashMap<>();
            if (nativeLettering) ordered.put(natives.get(role), true);
            preferred.forEach(face -> ordered.put(face, true));
            for (Entry entry : entries) {
                HostFace face = entry.faces().get(role);
                if (face != null && entry.fallback()) ordered.putIfAbsent(face, true);
            }
            return new Faces(preferred, List.copyOf(ordered.keySet()));
        });
    }

    /** Faces whose manifest entry names this language, most specific match first. */
    private List<HostFace> selectPreferred(TextFace role, TextLanguage language) {
        record Scored(HostFace face, int score, int order) { }
        List<Scored> scored = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            HostFace face = entry.faces().get(role);
            if (face == null) continue;
            int best = entry.preferredFor().stream().mapToInt(language::match).max().orElse(0);
            if (best > 0) scored.add(new Scored(face, best, i));
        }
        scored.sort(Comparator.comparingInt(Scored::score).reversed().thenComparingInt(Scored::order));
        return scored.stream().map(Scored::face).toList();
    }
}

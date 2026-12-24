package com.openggf.tools.modsdk;

import com.fasterxml.jackson.databind.JsonNode;
import com.openggf.StockMusicDomains;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.ModAudioLaunchBudget;
import com.openggf.mods.PcmData;
import com.openggf.mods.PcmDecoder;
import com.openggf.tools.modsdk.AirImportReport.Fate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Turns {@code audio/audio_replacements.json} and its Ogg files into an OpenGGF music pack.
 *
 * <p>A.I.R. names a sound by its S3&amp;K sound ID in hex, sometimes with a variant after it that the player
 * chooses in the options. OpenGGF has one slot for each track, so the variant A.I.R. plays by default wins.
 */
final class AirMusic {
    /** Stock music ID to the A.I.R. keys that can fill it, best first. */
    private static final Map<Integer, List<String>> SLOTS = slots();
    private static final Pattern NUMBERED = Pattern.compile("([0-9a-fA-F]{2})(_.+)?");

    private record Entry(String key, String file, String path, boolean loops, long loopStart, double gain) { }
    private record Track(String id, String asset, boolean loop, long loopStart, double gain, boolean tempoEffects) { }
    private record Decoded(byte[] ogg, PcmData pcm) { }

    private final AirMod mod;
    private final AirImportReport report;
    private final ModInputLimits limits = ModInputLimits.production();
    private final Map<String, Entry> entries = new LinkedHashMap<>();
    /** Keys whose file cannot be used, with the reason. */
    private final Map<String, String> broken = new HashMap<>();

    private AirMusic(AirMod mod, AirImportReport report) {
        this.mod = mod;
        this.report = report;
    }

    /** Writes the tracks and audio manifest, and returns {@code audioOverrides}: stock ID to local track ID. */
    static Map<Integer, String> convert(AirMod mod, Path resources, AirImportReport report) throws IOException {
        if (!mod.contains("audio/audio_replacements.json")) return Map.of();
        JsonNode json;
        try {
            json = mod.json("audio/audio_replacements.json");
        } catch (IOException unreadable) {
            report.add(Fate.MISSING, 1, "sound list", unreadable.getMessage());
            return Map.of();
        }
        var music = new AirMusic(mod, report);
        music.readEntries(json);
        return music.write(resources);
    }

    private static Map<Integer, List<String>> slots() {
        var slots = new TreeMap<Integer, List<String>>();
        for (int id = 0x01; id <= 0x32; id++) slots.put(id, List.of("%02X".formatted(id)));
        for (int id : new int[] {0x07, 0x08, 0x0B, 0x0C, 0x0D, 0x0E, 0x26, 0x2D})
            slots.put(id, List.of("%02X".formatted(id), "%02X_proto".formatted(id)));
        for (int id : new int[] {0x28, 0x2A, 0x2C, 0x32})
            slots.put(id, List.of("%02X".formatted(id), "%02X_sonic3".formatted(id)));
        // OpenGGF asks for either ID depending on the boss. A.I.R. plays one theme for both.
        slots.put(0x18, List.of("18", "2E_sonic3", "2E"));
        slots.put(0x2E, List.of("18", "2E_sonic3", "2E"));
        slots.put(0x1C, List.of("1C_speedup", "1C_speedup45", "1C"));
        slots.put(0x1F, List.of("1F", "1F_sonic3", "1F_proto"));
        slots.put(0x25, List.of("25_sonic3", "25"));
        // 0x33 is the S&K credits here. In A.I.R. the credits are DC, and 33 is the ring sound.
        slots.put(0x33, List.of("DC"));
        return slots;
    }

    private void readEntries(JsonNode json) {
        json.properties().forEach(property -> {
            JsonNode value = property.getValue();
            if (!value.isObject()) return;
            String key = canonical(property.getKey());
            String file = value.path("File").asText("");
            // The unused rows of A.I.R.'s own template.
            if (file.equals("...") || file.isEmpty() && !value.has("Source")) return;
            String path = file.isEmpty() ? null : mod.resolve("audio", file);
            if (value.has("Source")) broken.put(key, "it plays game sequence data, not an Ogg file");
            else if (path == null) broken.put(key, "`" + file + "` is not in the mod");
            // Only sounds of type Music loop. LoopStart counts the file's own samples, whatever its rate.
            entries.put(key, new Entry(key, file, path, value.path("Type").asText("").equals("Music"),
                    wholeNumber(value.path("LoopStart").asText("")), number(value.path("Volume").asText(""))));
        });
    }

    private static String canonical(String key) {
        var matcher = NUMBERED.matcher(key);
        if (!matcher.matches()) return key;
        String variant = matcher.group(2);
        return matcher.group(1).toUpperCase(Locale.ROOT) + (variant == null ? "" : variant.toLowerCase(Locale.ROOT));
    }

    private static long wholeNumber(String text) {
        String number = text.strip();
        try { return Math.max(0, number.matches("0[xX].+") ? Long.decode(number) : Long.parseLong(number)); }
        catch (NumberFormatException none) { return 0; }
    }

    private static double number(String text) {
        try {
            double value = Double.parseDouble(text.strip());
            return Double.isFinite(value) ? value : 1;
        } catch (NumberFormatException none) { return 1; }
    }

    private Map<Integer, String> write(Path resources) throws IOException {
        var overrides = new TreeMap<Integer, String>();
        var tracks = new LinkedHashMap<String, Track>();
        var assets = new HashMap<String, String>();
        var budget = new ModAudioLaunchBudget(limits);
        Path audio = resources.resolve("audio");
        for (var slot : SLOTS.entrySet()) {
            for (String key : slot.getValue()) {
                if (tracks.containsKey(key)) {
                    overrides.put(slot.getKey(), tracks.get(key).id());
                    break;
                }
                Decoded sound = decode(key);
                if (sound == null) continue;
                String id = "air-" + key.toLowerCase(Locale.ROOT).replace('_', '-');
                // Mods often use one file for several tracks.
                String asset = assets.get(entries.get(key).path());
                if (asset == null) {
                    asset = "audio/" + id + ".ogg";
                    assets.put(entries.get(key).path(), asset);
                    Files.createDirectories(audio);
                    Files.write(resources.resolve(asset), sound.ogg());
                }
                budget.add(sound.ogg(), sound.pcm());
                tracks.put(key, track(entries.get(key), id, asset, sound.pcm().sampleCount() / sound.pcm().channels()));
                overrides.put(slot.getKey(), id);
                break;
            }
        }
        reportTracks(tracks, overrides);
        reportLeftovers(tracks);
        if (tracks.isEmpty()) return overrides;
        if (budget.exceeded()) report.check(budget.advice() + " Loop a shorter recording or make some tracks mono.");
        Files.writeString(audio.resolve("audio-manifest.yaml"), "formatVersion: 1\ntracks:\n" + tracks.values().stream()
                .map(track -> """
                          - id: %s
                            assetPath: %s
                            loop: %s
                            loopStartFrame: %d
                            gain: %s
                            tempoEffects: %s
                        """.formatted(track.id(), track.asset(), track.loop(), track.loopStart(), track.gain(), track.tempoEffects()))
                .collect(Collectors.joining()) + "sfx: []\n", StandardCharsets.UTF_8);
        return overrides;
    }

    /** The key's file, decoded within the engine's limits, or null after noting why it can't be used. */
    private Decoded decode(String key) throws IOException {
        Entry entry = entries.get(key);
        if (entry == null || broken.containsKey(key)) return null;
        byte[] ogg = mod.read(entry.path());
        if (ogg.length < 4 || ogg[0] != 'O' || ogg[1] != 'g' || ogg[2] != 'g' || ogg[3] != 'S') {
            broken.put(key, "`" + entry.file() + "` is not an Ogg file");
            return null;
        }
        try {
            return new Decoded(ogg, new PcmDecoder().decode("audio/track.ogg", ogg, limits));
        } catch (IOException | ArithmeticException rejected) {
            broken.put(key, "OpenGGF can't play `" + entry.file() + "`: " + rejected.getMessage());
            return null;
        }
    }

    private Track track(Entry entry, String id, String asset, long frames) {
        boolean loop = entry.loops();
        if (loop && entry.loopStart() >= frames) {
            loop = false;
            report.check("`" + entry.file() + "` starts its loop after its own end, so it plays once. "
                    + "Set the loop in audio/audio-manifest.yaml.");
        }
        double gain = Math.clamp(entry.gain(), limits.minAudioGain(), limits.maxAudioGain());
        // A.I.R. only changes tempo for speed shoes when the mod has a fast version of the track.
        String fast = entry.key() + "_fast";
        return new Track(id, asset, loop, loop ? entry.loopStart() : 0, gain,
                entries.containsKey(fast) && !broken.containsKey(fast));
    }

    private void reportTracks(Map<String, Track> tracks, Map<Integer, String> overrides) {
        Map<Integer, String> names = StockMusicDomains.tracks("s3k").stream()
                .collect(Collectors.toMap(StockMusicDomains.Track::id, StockMusicDomains.Track::label));
        tracks.forEach((key, track) -> report.add(Fate.CARRIED, 1, "music track",
                "`" + entries.get(key).file() + "` replaces " + overrides.entrySet().stream()
                        .filter(slot -> slot.getValue().equals(track.id())).map(slot -> names.get(slot.getKey()))
                        .collect(Collectors.joining(" and "))));
    }

    private void reportLeftovers(Map<String, Track> tracks) {
        var known = SLOTS.values().stream().flatMap(List::stream).collect(Collectors.toSet());
        List<String> scripted = new ArrayList<>();
        for (Entry entry : entries.values()) {
            String key = entry.key();
            if (tracks.containsKey(key)) continue;
            String base = key.endsWith("_fast") ? key.substring(0, key.length() - 5) : null;
            String reason = broken.get(key);
            String file = "`" + entry.file() + "` (" + key + ")";
            if (base != null && tracks.containsKey(base)) {
                report.add(Fate.LEFT_OUT, 1, "fast track", file + ". OpenGGF speeds up the normal track, which also raises its pitch");
            } else if (known.contains(key) || base != null && known.contains(base)) {
                if (reason != null) report.add(Fate.MISSING, 1, "music track", key + ": " + reason);
                else if (base != null && (!entries.containsKey(base) || broken.containsKey(base)))
                    report.add(Fate.MISSING, 1, "fast track", file + ". OpenGGF needs the normal track, which "
                            + (broken.containsKey(base) ? "can't be used" : "isn't in the mod"));
                else report.add(Fate.LEFT_OUT, 1, "alternate track", file + ". OpenGGF has one slot for each track");
            } else if (key.equals("2E_proto") || key.equals("supertheme_sonic2")) {
                report.add(Fate.MISSING, 1, "Super theme", file + ". OpenGGF plays the invincibility music");
            } else if (key.equals("FF")) {
                report.add(Fate.MISSING, 1, "SEGA chant", file + ". OpenGGF has no slot for it");
            } else if (key.matches("[0-9A-F]{2}") && Integer.parseInt(key, 16) >= 0x33 && Integer.parseInt(key, 16) <= 0xDB) {
                report.add(Fate.MISSING, 1, "sound effect", file + ". A patch can't replace the game's sound effects");
            } else {
                scripted.add(file);
            }
        }
        report.add(Fate.LEFT_OUT, scripted.size(), "A.I.R.-only sound",
                String.join(", ", scripted) + ". Only A.I.R. or a scripted mod plays these");
    }
}

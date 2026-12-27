package com.openggf.tools.modsdk;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.io.DirectoryAccess;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.io.SnapshotModAssetRoot;
import com.openggf.serialization.EngineMappers;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/**
 * One Sonic 3 A.I.R. mod opened for reading, from its folder or a zip of it.
 *
 * <p>Written from A.I.R.'s modding manual and checked against how the game behaves; no A.I.R. code is used.
 * Mods are made on Windows, so file lookups ignore case. Unpacking limits are the engine's own.
 */
final class AirMod implements AutoCloseable {
    /** A.I.R.'s reader allows comments, a trailing comma, raw control characters and text after the end. */
    private static final ObjectMapper JSON = EngineMappers.json(JsonFactory.builder()
            .enable(JsonReadFeature.ALLOW_JAVA_COMMENTS)
            .enable(JsonReadFeature.ALLOW_TRAILING_COMMA)
            .enable(JsonReadFeature.ALLOW_UNESCAPED_CONTROL_CHARS).build());

    /** The import stops and nothing is written. The message is shown to the author as it is. */
    static final class Refused extends IOException {
        Refused(String message) { super(message); }
    }

    private final SnapshotModAssetRoot files;
    /** Lower-case path inside the mod to the real entry name, in A.I.R.'s loading order. */
    private final TreeMap<String, String> entries = new TreeMap<>();
    private final String folder;
    private final JsonNode manifest;

    private AirMod(SnapshotModAssetRoot files, String archiveName) throws IOException {
        this.files = files;
        List<String> names = files.validatedEntryNames();
        String root = findRoot(names);
        for (String name : names) {
            if (name.startsWith(root)) entries.put(name.substring(root.length()).toLowerCase(Locale.ROOT), name);
        }
        folder = root.isEmpty() ? archiveName
                : root.substring(root.lastIndexOf('/', root.length() - 2) + 1, root.length() - 1);
        manifest = json("mod.json");
    }

    static AirMod open(Path source) throws IOException {
        Path input = source.toAbsolutePath().normalize();
        String name = String.valueOf(input.getFileName());
        ModInputLimits limits = ModInputLimits.production();
        SnapshotModAssetRoot files;
        if (Files.isDirectory(input)) {
            files = ModAssetRoot.snapshotDirectory(input.getParent(), input, limits, DirectoryAccess.DEVELOPMENT);
        } else if (!Files.exists(input)) {
            throw new Refused("There is no file or folder at " + source + ".");
        } else if (name.toLowerCase(Locale.ROOT).endsWith(".zip")) {
            files = ModAssetRoot.jar(input.getParent(), input, limits);
            name = name.substring(0, name.length() - 4);
        } else {
            throw new Refused("import-air reads a folder or a .zip. Unpack \"" + name + "\", then give it the folder.");
        }
        try {
            return new AirMod(files, name);
        } catch (IOException | RuntimeException failure) {
            files.close();
            throw failure;
        }
    }

    private static String findRoot(List<String> names) throws Refused {
        List<String> roots = names.stream()
                .filter(name -> ("/" + name).toLowerCase(Locale.ROOT).endsWith("/mod.json") && !name.startsWith("__MACOSX/"))
                .map(name -> name.substring(0, name.length() - "mod.json".length())).toList();
        List<String> outer = roots.stream()
                .filter(root -> roots.stream().noneMatch(other -> !other.equals(root) && root.startsWith(other)))
                .sorted().toList();
        if (outer.isEmpty()) throw new Refused("There is no mod.json here, so this isn't a Sonic 3 A.I.R. mod.");
        if (outer.size() > 1) {
            throw new Refused("There are " + outer.size() + " mods here:\n  " + String.join("\n  ", outer)
                    + "\nUnpack them and import one folder at a time.");
        }
        return outer.getFirst();
    }

    /** Name of the folder holding mod.json, or of the archive when it is at the top. */
    String folder() { return folder; }

    /** A value from mod.json's Metadata as one clean line, or an empty string. */
    String metadata(String key) {
        return manifest.path("Metadata").path(key).asText("")
                .replaceAll("[\\p{Cc}\\p{Cs}\\uFEFF\\u2028\\u2029]+", " ").strip();
    }

    JsonNode manifest() { return manifest; }

    /** Lower-case paths of the files below a folder with this extension, in loading order. */
    List<String> list(String directory, String extension) {
        return entries.subMap(directory + "/", directory + "0").keySet().stream()
                .filter(path -> path.endsWith(extension)).toList();
    }

    boolean scripted() { return entries.keySet().stream().anyMatch(path -> path.endsWith(".lemon")); }

    boolean contains(String path) { return entries.containsKey(path); }

    /** The path a mod file means by {@code reference}, or null when it leaves the mod or does not exist. */
    String resolve(String directory, String reference) {
        var parts = new ArrayDeque<String>(List.of(directory.split("/")));
        for (String part : reference.toLowerCase(Locale.ROOT).split("[/\\\\]")) {
            if (part.isEmpty() || part.equals(".")) continue;
            if (!part.equals("..")) parts.addLast(part);
            else if (parts.pollLast() == null) return null;
        }
        String path = String.join("/", parts);
        return entries.containsKey(path) ? path : null;
    }

    byte[] read(String path) throws IOException {
        return files.readBounded(entries.get(path), files.limits().maxAssetBytes());
    }

    /** Reads a JSON object, or throws with a reason fit for the report. */
    JsonNode json(String path) throws IOException {
        byte[] bytes = files.readBounded(entries.get(path), files.limits().maxMetadataBytes());
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException notUtf8) {
            text = new String(bytes, Charset.forName("windows-1252"));
        }
        try {
            JsonNode node = JSON.readTree(text.startsWith("\uFEFF") ? text.substring(1) : text);
            if (node != null && node.isObject()) return node;
        } catch (JsonProcessingException malformed) {
            throw new IOException(path + " is not readable JSON: " + malformed.getOriginalMessage(), malformed);
        }
        throw new IOException(path + " does not hold a JSON object");
    }

    @Override public void close() throws IOException { files.close(); }
}

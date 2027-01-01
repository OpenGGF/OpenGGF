package com.openggf.editor.project;

import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.stageplay.StageplayDocument;
import com.openggf.stageplay.StageplayStore;
import com.openggf.stageplay.runtime.StageplayAssets;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** Finds and copies the files that the scenes of a project need, and no others. */
public final class EditorCampaignResources {
    private EditorCampaignResources() { }

    public static void copy(Path sourceProjectParent, Path staging, List<String> resources) throws IOException {
        Path output = staging.toAbsolutePath().normalize();
        if (Files.isSymbolicLink(output) || !Files.isDirectory(output, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Scene export staging must be an owned regular directory");
        for (var file : collect(sourceProjectParent, resources).entrySet()) publish(output, file.getKey(), file.getValue(), limit(file.getKey()));
    }

    /** The named scenes and every file they need, by their path from the project's folder. */
    public static Map<String, byte[]> collect(Path sourceProjectParent, List<String> resources) throws IOException {
        var scenes = new LinkedHashSet<>(List.copyOf(resources));
        var files = new LinkedHashMap<String, byte[]>();
        if (scenes.isEmpty()) return files;
        if (scenes.size() > StageplayAssets.MAX_ASSETS) throw new IOException("Too many authored scene resources");
        Path source = sourceProjectParent.toAbsolutePath().normalize();
        long total = 0;
        for (String scene : scenes) {
            ModAssetRoot.requireNormalizedEntry(scene);
            if (!scene.endsWith(".stageplay")) throw new IOException("Authored scene must end in .stageplay: " + scene);
            byte[] documentBytes = files.containsKey(scene) ? files.get(scene) : read(source, scene);
            var decoded = StageplayStore.decodeScene(documentBytes);
            var document = decoded.document();
            String prefix = scene.contains("/") ? scene.substring(0, scene.lastIndexOf('/') + 1) : "";
            var paths = new LinkedHashSet<String>();
            paths.add(scene);
            for (String image : StageplayAssets.imagePaths(document)) paths.add(resolve(prefix, image));
            for (String picture : decoded.staging().picturePaths()) paths.add(resolve(prefix, picture));
            for (var cue : document.audio()) if (cue.kind() == StageplayDocument.AudioKind.VOICE)
                paths.add(resolve(prefix, cue.asset()));
            if (!document.set().levelProject().isEmpty()) paths.add(resolve(prefix, document.set().levelProject()));
            for (var change : document.sceneChanges()) if (!change.set().levelProject().isEmpty())
                paths.add(resolve(prefix, change.set().levelProject()));
            for (String path : paths) {
                if (files.containsKey(path)) continue;
                if (files.size() >= StageplayAssets.MAX_ASSETS) throw new IOException("Scene dependencies exceed the asset count budget");
                byte[] bytes = path.equals(scene) ? documentBytes : read(source, path);
                total += bytes.length;
                if (total > StageplayAssets.MAX_TOTAL_BYTES) throw new IOException("Scene assets exceed the 64 MiB export budget");
                files.put(path, bytes);
            }
        }
        return files;
    }

    private static byte[] read(Path source, String path) throws IOException { return read(source, path, limit(path), "scene"); }

    /** Resolve a project media reference without permitting links anywhere inside the project. */
    public static Path resolveMedia(Path folder, String relativePath, String label) throws IOException {
        if (folder == null) {
            throw new IOException("Save the project before exporting attached media: " + relativePath);
        }
        String normalized = ModAssetRoot.requireNormalizedEntry(relativePath);
        Path resolved = folder.resolve(normalized).normalize();
        if (!resolved.startsWith(folder)) {
            throw new IOException(label + " escapes the project folder: " + relativePath);
        }
        Path current = folder;
        for (Path part : folder.relativize(resolved)) {
            current = current.resolve(part);
            if (Files.isSymbolicLink(current)) {
                throw new IOException(label + " cannot follow symbolic links: " + relativePath);
            }
        }
        if (!Files.isRegularFile(resolved, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Missing " + label + " file: " + relativePath
                    + ". Place the file inside the project folder or remove the reference.");
        }
        return resolved;
    }

    /** Read bounded media for packaging, validation or remix. */
    public static byte[] read(Path folder, String relativePath, long maxBytes, String label) throws IOException {
        Path resolved = resolveMedia(folder, relativePath, label);
        long size = Files.size(resolved);
        if (size > maxBytes) {
            throw new IOException(EditorCampaignExportService.formatSizeExceeded(relativePath, size, maxBytes));
        }
        try (var input = Files.newInputStream(resolved, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = input.readNBytes(Math.toIntExact(maxBytes + 1));
            if (bytes.length > maxBytes) {
                throw new IOException(EditorCampaignExportService.formatSizeExceeded(relativePath, bytes.length, maxBytes));
            }
            return bytes;
        }
    }

    private static long limit(String path) {
        return path.toLowerCase(java.util.Locale.ROOT).endsWith(".ogfproject") ? ModInputLimits.production().maxAssetBytes() : StageplayAssets.MAX_ENCODED_BYTES;
    }

    private static String resolve(String prefix, String relative) {
        return ModAssetRoot.requireNormalizedEntry(prefix + ModAssetRoot.requireNormalizedEntry(relative));
    }

    private static void publish(Path output, String entry, byte[] bytes, long maximum) throws IOException {
        Path destination = output.resolve(ModAssetRoot.requireNormalizedEntry(entry));
        Path current = output;
        for (Path component : output.relativize(destination)) {
            current = current.resolve(component);
            if (Files.isSymbolicLink(current)) throw new IOException("Scene export cannot follow staged symbolic links: " + entry);
        }
        if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) {
            if (!Files.isRegularFile(destination, LinkOption.NOFOLLOW_LINKS) || Files.size(destination) > maximum)
                throw new IOException("Scene asset collides with staged content: " + entry);
            try (var input = Files.newInputStream(destination)) {
                if (!Arrays.equals(bytes, input.readNBytes(Math.toIntExact(maximum + 1))))
                    throw new IOException("Different campaign projects provide conflicting scene assets: " + entry);
            }
            return;
        }
        Files.createDirectories(destination.getParent());
        Files.write(destination, bytes, StandardOpenOption.CREATE_NEW);
    }
}

package com.openggf.editor.project;

import com.openggf.io.ModAssetRoot;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** Reads single files a project names, whatever else lies in its folder. */
final class ProjectFolder {
    private ProjectFolder() { }

    /** The bytes of {@code relativePath}, which may not lead through a link or be larger than {@code maxBytes}. */
    static byte[] read(Path folder, String relativePath, long maxBytes, String label) throws IOException {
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
}

package com.openggf.android;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.CancellationSignal;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Takes temporary picker grants and creates complete private files before releasing them. */
final class RomImport {
    private static final long MIB = 1024L * 1024;
    private static final long MAX_CARTRIDGE_BYTES = 32 * MIB;
    private static final long MAX_CHD_BYTES = 1024 * MIB;
    private static final long STORAGE_RESERVE = 64 * MIB;
    private static final long SPACE_CHECK_INTERVAL = 4 * MIB;
    private static final int MAX_NAME_BYTES = 200;

    record Result(List<Path> files, int failed, String reason) {}
    private record Metadata(String name, long size) {}

    private RomImport() {}

    /** One temporary directory and cancellation signal per selection. A stalled provider
     * cannot hold the picker lock or delete files belonging to a later request. */
    static final class ModCopy {
        private final CancellationSignal signal = new CancellationSignal();
        private volatile boolean cancelled;
        private volatile InputStream input;
        private volatile Path directory;

        void cancel() {
            cancelled = true;
            new Thread(() -> {
                try {
                    signal.cancel();
                    var stream = input;
                    if (stream != null) stream.close();
                } catch (IOException unavailable) {
                    Log.w("OpenGGF", "Document stream already closed");
                } finally {
                    discard();
                }
            }, "OpenGGF cancel import").start();
        }

        void discard() {
            Path root = directory;
            if (root != null) clearModCache(root);
        }

        private void check() throws IOException {
            if (cancelled) throw new IOException("Document import cancelled");
        }

        private InputStream open(ContentResolver resolver, Uri uri) throws IOException {
            check();
            var file = resolver.openAssetFileDescriptor(uri, "r", signal);
            if (file == null) throw new IOException("No document");
            try {
                check();
                return input = file.createInputStream();
            } catch (IOException failure) {
                file.close();
                throw failure;
            }
        }
    }

    private static boolean swept;

    private static synchronized Path modDirectory(File cache) throws IOException {
        Path root = cache.toPath().resolve("mod-picker");
        if (!swept) {
            clearModCache(root);
            swept = true;
        }
        return Files.createTempDirectory(Files.createDirectories(root), "request-");
    }

    /** A short-lived, opaque picker copy. The ordinary ROM and mod directories are never staging areas. */
    static Result mod(Context context, Intent selection, ModCopy request) {
        var uri = selection.getData();
        // Copy opaque documents on every sideload API. Only the worker can admit Java code.
        if (!BuildConfig.SIDELOAD_CODE || uri == null
                || !ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            return new Result(List.of(), 1, "Choose one mod document.");
        }
        var resolver = context.getContentResolver();
        try {
            var info = metadata(resolver, uri, null, request.signal);
            request.check();
            if (!List.of(".jar", ".ggfmod").contains(extension(info.name()))) {
                return new Result(List.of(), 1, "Choose a .jar or .ggfmod package.");
            }
            File cache = context.getCacheDir();
            request.directory = modDirectory(cache);
            request.check();
            var file = copyFile(resolver, uri, info, cache, request.directory, 128 * MIB, request);
            request.check();
            return new Result(List.of(file), 0, "");
        } catch (IOException | SecurityException | android.os.OperationCanceledException error) {
            return new Result(List.of(), 1, "Cannot read this package.");
        } finally {
            request.input = null;
            if (request.cancelled) request.discard();
        }
    }

    private static void clearModCache(Path root) {
        if (!Files.isDirectory(root, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return;
        try (var paths = Files.walk(root, 3)) {
            // The directory belongs exclusively to the picker. Never follow a link to a document.
            paths.sorted(java.util.Comparator.reverseOrder()).forEach(RomImport::deleteTemporary);
        } catch (IOException | java.io.UncheckedIOException unavailable) {
            Log.w("OpenGGF", "Temporary picker storage unavailable");
        }
    }

    static Result copy(Context context, Intent selection, boolean folder) {
        ContentResolver resolver = context.getContentResolver();
        var files = new LinkedHashSet<Path>();
        int failed = 0;
        String reason = null;
        try {
            Map<Uri, String> documents = folder ? children(resolver, selection.getData()) : selectedFiles(selection);
            File storage = context.getNoBackupFilesDir();
            Path root = Files.createDirectories(storage.toPath().resolve("roms"));
            for (var document : documents.entrySet()) {
                Metadata metadata = metadata(resolver, document.getKey(), document.getValue());
                try {
                    files.add(copyFile(resolver, document.getKey(), metadata, storage, root));
                } catch (IOException | RuntimeException unreadable) {
                    failed++;
                    if (reason == null) reason = metadata.name() + ": " + failureReason(unreadable);
                }
            }
        } catch (IOException | RuntimeException inaccessible) {
            failed++;
            if (reason == null) reason = failureReason(inaccessible);
        }
        return new Result(Collections.unmodifiableList(new ArrayList<>(files)), failed, reason);
    }

    private static Map<Uri, String> selectedFiles(Intent selection) {
        var result = new LinkedHashMap<Uri, String>();
        if (selection.getData() != null) result.put(selection.getData(), null);
        var clip = selection.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri uri = clip.getItemAt(i).getUri();
                if (uri != null) result.put(uri, null);
            }
        }
        return result;
    }

    private static Map<Uri, String> children(ContentResolver resolver, Uri tree) {
        if (tree == null) return Collections.emptyMap();
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree,
                DocumentsContract.getTreeDocumentId(tree));
        var result = new LinkedHashMap<Uri, String>();
        try (Cursor cursor = resolver.query(children, new String[] {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            while (cursor != null && cursor.moveToNext()) {
                String id = cursor.getString(0);
                String name = cursor.getString(2);
                if (id != null && name != null && isGameImage(name)
                        && !DocumentsContract.Document.MIME_TYPE_DIR.equals(cursor.getString(1))) {
                    result.put(DocumentsContract.buildDocumentUriUsingTree(tree, id), name);
                }
            }
        }
        return result;
    }

    private static Metadata metadata(ContentResolver resolver, Uri uri, String listedName) {
        return metadata(resolver, uri, listedName, null);
    }

    private static Metadata metadata(ContentResolver resolver, Uri uri, String listedName, CancellationSignal signal) {
        String name = listedName;
        long size = -1;
        try (Cursor cursor = resolver.query(uri, new String[] {
                OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null, signal)) {
            if (cursor != null && cursor.moveToFirst()) {
                int nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (name == null && nameColumn >= 0) name = cursor.getString(nameColumn);
                if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) size = cursor.getLong(sizeColumn);
            }
        } catch (RuntimeException unavailable) {
            // A readable stream can still be available without provider metadata.
        }
        return new Metadata(sanitize(name), size);
    }

    private static Path copyFile(ContentResolver resolver, Uri uri, Metadata metadata, File storage, Path root)
            throws IOException {
        long limit = extension(metadata.name()).equals(".chd") ? MAX_CHD_BYTES : MAX_CARTRIDGE_BYTES;
        return copyFile(resolver, uri, metadata, storage, root, limit, null);
    }

    private static Path copyFile(ContentResolver resolver, Uri uri, Metadata metadata, File storage, Path root,
                                 long limit, ModCopy request) throws IOException {
        checkSize(metadata.size(), limit);
        availableSpace(storage, Math.max(0, metadata.size()));

        // The digest directory is only known after streaming. Stage on the same filesystem.
        Path staged = Files.createTempFile(root, ".import-", ".tmp");
        try {
            MessageDigest digest = sha256();
            long total = 0;
            long checkedThrough = 0;
            try (var input = request == null ? resolver.openInputStream(uri) : request.open(resolver, uri);
                 var output = Files.newOutputStream(staged)) {
                if (input == null) throw new IOException("The provider returned no file data.");
                if (request != null) request.check();
                byte[] buffer = new byte[64 * 1024];
                for (int count; (count = input.read(buffer)) != -1;) {
                    if (request != null) request.check();
                    long next = total + count;
                    checkSize(next, limit);
                    if (next > checkedThrough) {
                        checkedThrough = total + Math.min(SPACE_CHECK_INTERVAL, availableSpace(storage, count));
                    }
                    output.write(buffer, 0, count);
                    digest.update(buffer, 0, count);
                    total = next;
                }
            }
            if (request != null) request.check();
            return install(root, staged, metadata.name(), digest.digest(), total);
        } finally {
            deleteTemporary(staged);
        }
    }

    private static synchronized Path install(Path root, Path staged, String name, byte[] digest, long size)
            throws IOException {
        String hash = hex(digest);
        Path directory = Files.createDirectories(root.resolve(hash.substring(0, 16)));
        try (var existing = Files.list(directory)) {
            var candidates = existing.iterator();
            while (candidates.hasNext()) {
                Path candidate = candidates.next();
                if (!candidate.getFileName().toString().startsWith(".import-")
                        && Files.isRegularFile(candidate) && Files.size(candidate) == size
                        && MessageDigest.isEqual(digest, hashFile(candidate))) {
                    return candidate;
                }
            }
        }
        Path destination = directory.resolve(name);
        if (Files.exists(destination)) {
            // Preserve both files in the unlikely event of a hash-prefix and name collision.
            destination = directory.resolve(sanitize(hash + extension(name)));
            if (Files.exists(destination)) throw new IOException("An import with the same name already exists.");
        }
        Path temporary = Files.createTempFile(directory, ".import-", ".tmp");
        try {
            Files.move(staged, temporary, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            deleteTemporary(temporary);
        }
    }

    private static byte[] hashFile(Path file) throws IOException {
        MessageDigest digest = sha256();
        try (var input = Files.newInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            for (int count; (count = input.read(buffer)) != -1;) digest.update(buffer, 0, count);
        }
        return digest.digest();
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    private static String hex(byte[] digest) {
        char[] digits = "0123456789abcdef".toCharArray();
        char[] encoded = new char[2 * digest.length];
        for (int i = 0; i < digest.length; i++) {
            encoded[2 * i] = digits[(digest[i] & 0xff) >>> 4];
            encoded[2 * i + 1] = digits[digest[i] & 0xf];
        }
        return new String(encoded);
    }

    private static void checkSize(long size, long limit) throws IOException {
        if (size > limit) {
            throw new IOException(limit == MAX_CHD_BYTES
                    ? "CHD files must be 1 GiB or smaller." : "Cartridge images must be 32 MiB or smaller.");
        }
    }

    private static long availableSpace(File storage, long bytes) throws IOException {
        long usable = storage.getUsableSpace() - STORAGE_RESERVE;
        if (usable < bytes) {
            throw new IOException("Free up storage for the file and at least 64 MiB of working space.");
        }
        return usable;
    }

    private static void deleteTemporary(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException | RuntimeException cleanupFailure) {
            Log.w("OpenGGF", "Could not remove a temporary ROM import", cleanupFailure);
        }
    }

    private static String sanitize(String name) {
        if (name == null) return "game.gen";
        name = name.replaceAll("[/\\\\\\p{Cntrl}]", "_").trim();
        if (name.isEmpty() || name.equals(".") || name.equals("..")) return "game.gen";
        if (name.startsWith(".import-")) name = "_" + name;
        int dot = name.lastIndexOf('.');
        String suffix = dot > 0 && name.length() - dot <= 16 ? name.substring(dot) : "";
        String stem = name.substring(0, name.length() - suffix.length());
        return truncate(stem, MAX_NAME_BYTES - suffix.getBytes(StandardCharsets.UTF_8).length) + suffix;
    }

    private static String truncate(String name, int limit) {
        byte[] bytes = name.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= limit) return name;
        while ((bytes[limit] & 0xc0) == 0x80) limit--;
        return new String(bytes, 0, limit, StandardCharsets.UTF_8);
    }

    private static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot).toLowerCase(Locale.ROOT);
    }

    private static boolean isGameImage(String name) {
        return switch (extension(name)) {
            case ".gen", ".md", ".bin", ".smd", ".sms", ".gg", ".chd", ".rom", ".32x" -> true;
            default -> false;
        };
    }

    private static String failureReason(Exception failure) {
        if (failure instanceof SecurityException) return "The file provider denied access. Select the file again.";
        return failure.getMessage() == null ? "The selected file could not be read." : failure.getMessage();
    }
}

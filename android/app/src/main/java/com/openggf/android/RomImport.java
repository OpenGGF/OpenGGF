package com.openggf.android;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

/** Takes temporary picker grants and creates complete private files before releasing them. */
final class RomImport {
    private static final long MAX_IMAGE_BYTES = 16 * 1024 * 1024;
    record Result(List<Path> files, int failed) {}

    private RomImport() {}

    static Result copy(Context context, Intent selection, boolean folder) {
        ContentResolver resolver = context.getContentResolver();
        List<Path> files = new ArrayList<>();
        int failed = 0;
        try {
            var documents = new LinkedHashSet<Uri>();
            if (folder) {
                documents.addAll(children(resolver, selection.getData()));
            } else {
                if (selection.getData() != null) documents.add(selection.getData());
                var clip = selection.getClipData();
                if (clip != null) {
                    for (int i = 0; i < clip.getItemCount(); i++) {
                        Uri uri = clip.getItemAt(i).getUri();
                        if (uri != null) documents.add(uri);
                    }
                }
            }
            Path root = Files.createDirectories(context.getNoBackupFilesDir().toPath().resolve("roms"));
            for (Uri document : documents) {
                try {
                    files.add(copyFile(resolver, document, root));
                } catch (IOException | SecurityException unreadable) {
                    failed++;
                }
            }
        } catch (IOException | RuntimeException inaccessible) {
            failed++;
        }
        return new Result(Collections.unmodifiableList(files), failed);
    }

    private static List<Uri> children(ContentResolver resolver, Uri tree) {
        if (tree == null) return Collections.emptyList();
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree,
                DocumentsContract.getTreeDocumentId(tree));
        var result = new ArrayList<Uri>();
        try (Cursor cursor = resolver.query(children, new String[] {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_MIME_TYPE}, null, null, null)) {
            while (cursor != null && cursor.moveToNext()) {
                if (!DocumentsContract.Document.MIME_TYPE_DIR.equals(cursor.getString(1))) {
                    result.add(DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(0)));
                }
            }
        }
        return result;
    }

    private static Path copyFile(ContentResolver resolver, Uri uri, Path root) throws IOException {
        String name = displayName(resolver, uri);
        Path directory = Files.createTempDirectory(root, "import-");
        Path copy = directory.resolve(name);
        boolean complete = false;
        try {
            try (var input = resolver.openInputStream(uri); var output = Files.newOutputStream(copy)) {
                if (input == null) throw new IOException("The provider returned no stream");
                byte[] buffer = new byte[32 * 1024];
                long total = 0;
                for (int count; (count = input.read(buffer)) != -1;) {
                    total += count;
                    if (total > MAX_IMAGE_BYTES) throw new IOException("File exceeds the cartridge size limit");
                    output.write(buffer, 0, count);
                }
            }
            complete = true;
            return copy;
        } finally {
            if (!complete) {
                Files.deleteIfExists(copy);
                Files.deleteIfExists(directory);
            }
        }
    }

    private static String displayName(ContentResolver resolver, Uri uri) {
        String name = null;
        try (Cursor cursor = resolver.query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            int column = cursor == null ? -1 : cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
            if (column >= 0 && cursor.moveToFirst() && cursor.getString(column) != null) {
                name = cursor.getString(column).replaceAll("[/\\\\\\p{Cntrl}]", "_");
            }
        } catch (RuntimeException unavailable) {
            // Some providers expose a readable stream without supporting a metadata query.
        }
        if (name == null || name.trim().isEmpty() || name.equals(".") || name.equals("..")) {
            return "game.gen";
        }
        return name;
    }

}

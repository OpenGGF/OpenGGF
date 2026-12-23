package com.openggf.android;

import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** A single disposable document. No system registration, storage permission or user files. */
final class ModDocumentCheck extends ContentProvider {
    private final Path document;
    private final CountDownLatch waiting = new CountDownLatch(1);
    private final CountDownLatch resume = new CountDownLatch(1);
    private boolean opened;

    private ModDocumentCheck(Path document) { this.document = document; }

    static Path importData(Context app, Path file) throws IOException {
        var provider = new ModDocumentCheck(file);
        var resolver = ContentResolver.wrap(provider);
        var context = new ContextWrapper(app) {
            @Override public File getCacheDir() { return file.getParent().toFile(); }
            @Override public ContentResolver getContentResolver() { return resolver; }
        };
        var chosen = new Intent().setData(Uri.parse("content://test.invalid/item/1"));
        // The original provider ignores cancellation. A new selection must still finish and
        // remain intact when the stalled request eventually returns.
        var stalled = new RomImport.ModCopy();
        var prior = new java.util.concurrent.FutureTask<>(() -> RomImport.mod(context,
                new Intent().setData(Uri.parse("content://test.invalid/stalled")), stalled));
        new Thread(prior, "Test stalled document").start();
        RomImport.Result imported;
        try {
            if (!provider.waiting.await(5, TimeUnit.SECONDS)) throw new AssertionError("Copy never started");
            stalled.cancel();
            imported = RomImport.mod(context, chosen, new RomImport.ModCopy());
            provider.resume.countDown();
            if (!prior.get(5, TimeUnit.SECONDS).files().isEmpty())
                throw new AssertionError("Cancelled picker delivered a late result");
        } catch (InterruptedException | java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            throw new AssertionError(e);
        } finally {
            provider.resume.countDown();
        }
        if (!provider.opened || imported.failed() != 0 || imported.files().size() != 1) {
            throw new AssertionError("Picker refused a data-only package");
        }
        var copy = imported.files().get(0);
        if (!copy.startsWith(file.getParent().resolve("mod-picker"))
                || !com.openggf.isolation.SessionPlan.Artifact.local(file).sha256()
                .equals(com.openggf.isolation.SessionPlan.Artifact.local(copy).sha256())) {
            throw new AssertionError("Missing or changed picker copy");
        }
        provider.opened = false;
        var rejected = RomImport.mod(context, new Intent().setData(Uri.fromFile(file.toFile())),
                new RomImport.ModCopy());
        if (rejected.failed() != 1 || provider.opened) throw new AssertionError("Accepted a file URI");
        return copy;
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return "application/java-archive"; }

    @Override public Cursor query(Uri uri, String[] projection, String where, String[] args, String order) {
        var cursor = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        cursor.addRow(new Object[]{"data.jar", null});
        return cursor;
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException();
        if ("/stalled".equals(uri.getPath())) {
            waiting.countDown();
            try {
                if (!resume.await(10, TimeUnit.SECONDS)) throw new AssertionError("Second copy stalled");
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
        }
        opened = true;
        return ParcelFileDescriptor.open(document.toFile(), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String where, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String where, String[] args) {
        throw new UnsupportedOperationException();
    }
}

package com.openggf.android;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.util.Log;

import com.openggf.mods.catalogue.ModCatalogue;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.platform.PickedModPackage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

/** One document per visit. The session owns the pending request across activity recreation. */
final class ModPackagePicker {
    static final int REQUEST = 3;
    // Signed package, list, cover, signature and room for ZIP headers.
    static final long LIMIT = ModCatalogue.MAX_PACKAGE_BYTES + ModCatalogue.MAX_BYTES
            + ModShelf.MAX_COVER_BYTES + 64 + 64 * 1024;
    private CompletableFuture<PickedModPackage> pending;

    synchronized CompletableFuture<PickedModPackage> begin() {
        if (pending != null) throw new IllegalStateException("Already choosing a package");
        pending = new CompletableFuture<>();
        return pending;
    }

    @SuppressWarnings("deprecation")
    void open(Activity activity) {
        try {
            activity.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQUEST);
        } catch (ActivityNotFoundException | SecurityException failure) {
            var result = take();
            if (result != null) result.completeExceptionally(failure);
        }
    }

    private synchronized CompletableFuture<PickedModPackage> take() {
        var result = pending;
        pending = null;
        return result;
    }

    void cancel() {
        var result = take();
        if (result != null) result.complete(null);
    }

    void finish(Context app, Uri uri) {
        if (uri == null) {
            cancel();
            return;
        }
        var result = take();
        if (result == null || result.isDone()) return;
        new Thread(() -> {
            try {
                var copy = copy(app, uri, result);
                if (!result.complete(copy)) copy.close();
            } catch (IOException | SecurityException | IllegalArgumentException | android.os.OperationCanceledException failure) {
                result.completeExceptionally(failure);
            }
        }, "OpenGGF package import").start();
    }

    private static PickedModPackage copy(Context app, Uri uri, CompletableFuture<?> result) throws IOException {
        if (!"content".equals(uri.getScheme())) throw new IOException("Expected a document");
        var file = new Temporary(Files.createTempFile(app.getCacheDir().toPath(), "mod-", ".zip"));
        boolean complete = false;
        try {
            try (var in = app.getContentResolver().openInputStream(uri);
                 var out = Files.newOutputStream(file.file())) {
                if (in == null) throw new IOException("Document unavailable");
                byte[] buffer = new byte[32768];
                long remaining = LIMIT;
                for (int n; (n = in.read(buffer)) != -1;) {
                    if (result.isCancelled()) throw new IOException("Cancelled");
                    if (n > remaining) throw new IOException("Mod package too large");
                    out.write(buffer, 0, n);
                    remaining -= n;
                }
            }
            complete = true;
            return file;
        } finally {
            if (!complete) file.close();
        }
    }

    private record Temporary(Path file) implements PickedModPackage {
        @Override public void close() {
            try {
                Files.deleteIfExists(file);
            } catch (IOException failure) {
                Log.w("OpenGGF", "Could not remove temporary package", failure);
            }
        }
    }
}

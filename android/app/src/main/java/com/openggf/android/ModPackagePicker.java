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
import java.util.BitSet;
import java.util.concurrent.CompletableFuture;

/** One document per visit. The session owns the pending request across activity recreation. */
final class ModPackagePicker {
    /** MainActivity uses codes 1 to 3 itself. Android returns the low 16 bits. */
    static final int FIRST_REQUEST = 4;
    record Request(int code, CompletableFuture<PickedModPackage> result) { }
    // Signed package, list, cover, signature and room for ZIP headers.
    static final long LIMIT = ModCatalogue.MAX_PACKAGE_BYTES + ModCatalogue.MAX_BYTES
            + ModShelf.MAX_COVER_BYTES + 64 + 64 * 1024;
    // Cancellation ends the caller's wait, but Android can still deliver its document later.
    private final BitSet outstanding = new BitSet();
    private Request pending;

    synchronized Request begin() {
        if (pending != null && !pending.result().isDone()) {
            throw new IllegalStateException("Already choosing a package");
        }
        int code = outstanding.nextClearBit(FIRST_REQUEST);
        if (code > 0xffff) throw new IllegalStateException("No free document request codes");
        outstanding.set(code);
        pending = new Request(code, new CompletableFuture<>());
        return pending;
    }

    @SuppressWarnings("deprecation")
    void open(Activity activity, Request request) {
        if (request.result().isDone()) {
            take(request.code());
            return;
        }
        try {
            activity.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), request.code());
        } catch (ActivityNotFoundException | SecurityException failure) {
            take(request.code());
            request.result().completeExceptionally(failure);
        }
    }

    private synchronized CompletableFuture<PickedModPackage> take(int code) {
        outstanding.clear(code);
        if (pending == null || pending.code() != code) return null;
        var result = pending.result();
        pending = null;
        return result;
    }

    void finish(int code, Context app, Uri uri) {
        var result = take(code);
        if (result == null || result.isDone()) return;
        if (uri == null) {
            result.complete(null);
            return;
        }
        new Thread(() -> {
            try {
                var copy = copy(app, uri, result);
                if (!result.complete(copy)) copy.close();
            } catch (IOException | SecurityException | IllegalArgumentException
                     | android.os.OperationCanceledException | IllegalStateException
                     | NullPointerException | UnsupportedOperationException failure) {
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

package com.openggf.isolation;

import com.openggf.mods.catalogue.ModCatalogue.Release;

import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Check WebZone's inventory and decoded assets in a fresh worker, before committing the download. */
final class DataPackCheck {
    private DataPackCheck() { }

    static void verify(SessionLauncher launcher, Path file, Release expected) throws IOException {
        if (launcher == null) throw new IOException("No isolated data pack worker");
        var artifact = SessionPlan.Artifact.dataPack(expected, () -> Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS));
        try (var endpoint = launcher.launch()) {
            var request = new FutureTask<Void>(() -> {
                var in = new DataInputStream(endpoint.input());
                var out = new DataOutputStream(new BufferedOutputStream(endpoint.output(), 65536));
                SessionWire.sendVersion(out);
                SessionWire.expect(in.readInt(), SessionWire.HELLO);
                SessionWire.checkPack(out, artifact);
                SessionWire.expect(in.readInt(), SessionWire.PACK_CHECKED);
                return null;
            });
            SessionClient.start("data-pack-check", request);
            try {
                request.get(60, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException("Data pack check cancelled");
            } catch (ExecutionException | TimeoutException failure) {
                throw new IOException("Worker could not verify the data pack", failure);
            } finally {
                // Closing the transport also unblocks either direction if the worker stalls.
                request.cancel(true);
            }
        }
    }
}

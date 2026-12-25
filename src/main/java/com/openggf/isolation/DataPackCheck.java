package com.openggf.isolation;

import com.openggf.mods.catalogue.ModCatalogue.Release;

import java.io.BufferedInputStream;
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

/** Check downloaded content in a disposable worker before committing it to the library. */
final class DataPackCheck {
    private DataPackCheck() { }

    static void verify(SessionLauncher launcher, Path file, Release expected) throws IOException {
        if (launcher == null) throw new IOException("No isolated data pack worker");
        var artifact = SessionPlan.Artifact.dataPack(expected, () -> Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS));
        check(launcher, out -> SessionWire.checkPack(out, artifact));
    }

    static final class Incompatible extends IOException {
        Incompatible(IOException cause) { super("Marketplace compatibility check failed", cause); }
    }

    static void marketplace(SessionLauncher launcher, java.util.List<SessionPlan.Artifact> artifacts) throws IOException {
        try {
            check(launcher, out -> {
                out.writeByte(SessionWire.CHECK_MARKET);
                SessionWire.writePlan(out, new SessionPlan(artifacts, java.util.List.of(), true),
                        new byte[0], SessionSettings.DEFAULT);
            });
        } catch (IOException rejected) {
            throw new Incompatible(rejected);
        }
    }

    @FunctionalInterface private interface Request { void send(DataOutputStream out) throws IOException; }

    private static void check(SessionLauncher launcher, Request send) throws IOException {
        ask(launcher, (in, out) -> {
            send.send(out);
            SessionWire.expect(in.readInt(), SessionWire.PACK_CHECKED);
            return null;
        });
    }

    /** No worker came up, so nothing has been learned about the package. */
    static final class NoWorker extends IOException {
        NoWorker(Throwable cause) { super("No isolated worker", cause); }
    }

    @FunctionalInterface interface Question<T> { T ask(DataInputStream in, DataOutputStream out) throws IOException; }

    /** Put one question to a disposable worker. */
    static <T> T ask(SessionLauncher launcher, Question<T> question) throws IOException {
        if (launcher == null) throw new NoWorker(null);
        SessionTransport opened;
        try { opened = launcher.launch(); }
        catch (IOException unavailable) { throw new NoWorker(unavailable); }
        var greeted = new java.util.concurrent.atomic.AtomicBoolean();
        try (var endpoint = opened) {
            var request = new FutureTask<T>(() -> {
                var in = new DataInputStream(new BufferedInputStream(endpoint.input(), 65536));
                var out = new DataOutputStream(new BufferedOutputStream(endpoint.output(), 65536));
                SessionWire.sendVersion(out);
                SessionWire.expect(in.readInt(), SessionWire.HELLO);
                greeted.set(true);
                return question.ask(in, out);
            });
            SessionClient.start("data-pack-check", request);
            try {
                return request.get(60, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException("Data pack check cancelled");
            } catch (ExecutionException | TimeoutException failure) {
                if (!greeted.get()) throw new NoWorker(failure);
                throw new IOException("Worker could not verify the selection", failure);
            } finally {
                // Closing the transport also unblocks either direction if the worker stalls.
                request.cancel(true);
            }
        }
    }
}

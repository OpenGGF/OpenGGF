package com.openggf.isolation;

import com.openggf.Engine;
import com.openggf.platform.StorageLocations;
import com.openggf.platform.VorbisDecoder;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** Entry shared by the installed worker and the isolated Android service. */
public final class SessionWorker {
    private SessionWorker() { }

    /** Called once after the OS has established the disposable security principal. */
    public static void run(WorkerPlatform platform, InputStream input, OutputStream output) throws IOException {
        var in = new DataInputStream(new BufferedInputStream(input, 65536));
        var out = new DataOutputStream(new BufferedOutputStream(output, 65536));
        SessionWire.checkVersion(in);
        // A menu hint for cooperative packages. No authority is derived from this property.
        // The OS already restricted this process before the player sent any game data.
        System.setProperty("openggf.isolatedSession", "true");
        boolean files = platform.privateFiles();
        Path root = files ? Files.createTempDirectory("game-") : Path.of("/isolated-game");
        var saves = platform.saveRoot(root);
        var storage = new StorageLocations() {
            @Override public Path files() { return root; }
            @Override public Path workingDirectory() { return root; }
            @Override public Path saves() { return saves; }
        };
        out.writeInt(SessionWire.HELLO);
        out.flush();
        int request = in.readUnsignedByte();
        if (request == SessionWire.CHECK_PACK) {
            // No game host is installed for this short-lived request. Android has no desktop fallback.
            VorbisDecoder.install(platform.vorbisDecoder());
            try {
                WorkerPayload.checkPack(in, storage.mods(), files);
            } finally {
                VorbisDecoder.clear();
            }
            out.writeInt(SessionWire.PACK_CHECKED);
            out.flush();
            return;
        }
        if (request == SessionWire.READ_LEVEL) {
            VorbisDecoder.install(platform.vorbisDecoder());
            try {
                WorkerPayload.readLevel(in, out, storage.mods(), files);
            } finally {
                VorbisDecoder.clear();
            }
            out.flush();
            return;
        }
        if (request == SessionWire.CHECK_MARKET) {
            if (!(platform instanceof com.openggf.mods.code.IsolatedModLoader loader))
                throw new IOException("No platform bytecode loader");
            try (var payload = WorkerPayload.read(in, storage.mods(), files)) {
                payload.checkCompatibility(loader);
            }
            out.writeInt(SessionWire.PACK_CHECKED);
            out.flush();
            return;
        }
        SessionWire.expect(request, SessionWire.START_GAME);
        try (var payload = WorkerPayload.read(in, storage.mods(), files)) {
            WorkerSaves.restore(storage.saves(), payload.save());
            var host = new WorkerHost(platform, storage, payload, in, out);
            Engine.run(host);
            if (host.saveRequested()) WorkerSaves.send(saves, out);
        }
    }
}

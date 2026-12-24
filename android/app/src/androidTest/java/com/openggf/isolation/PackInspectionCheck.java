package com.openggf.isolation;

import com.openggf.mods.catalogue.ModCatalogue;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Hold the reader after the handshake until Binder has reported worker death. */
public final class PackInspectionCheck {
    private PackInspectionCheck() { }

    public static void verify(SessionTransport worker, Path file, ModCatalogue.Release listing,
                              Runnable awaitExit) throws IOException {
        var in = new DataInputStream(worker.input());
        var out = new DataOutputStream(worker.output());
        SessionWire.sendVersion(out);
        SessionWire.expect(in.readInt(), SessionWire.HELLO);
        SessionWire.checkPack(out, SessionPlan.Artifact.dataPack(listing, () -> Files.newInputStream(file)));
        awaitExit.run();
        SessionWire.expect(in.readInt(), SessionWire.PACK_CHECKED);
        if (in.read() != -1) throw new AssertionError("Expected EOF after inspection");
    }
}

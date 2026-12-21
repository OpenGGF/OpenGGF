package com.openggf.isolation;

import com.openggf.data.PhysicalImage;
import com.openggf.data.RomFingerprint;
import com.openggf.data.RomIdentity;
import com.openggf.data.RomIdentityTable;
import com.openggf.data.RomImageCatalogue;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.io.SnapshotModAssetRoot;
import com.openggf.mods.DefaultModRepositoryScanner;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModManifestException;
import com.openggf.mods.ModManifestParser;
import com.openggf.platform.HexBytes;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;

import static com.openggf.isolation.SessionWire.bounded;

/** Process-local startup data. Only the worker unpacks, parses and loads mods. */
record WorkerPayload(boolean hub, SessionSettings settings, List<ModDescriptor> mods,
                     RomImageCatalogue catalogue, RomIdentity primary,
                     byte[] save) implements AutoCloseable {

    static WorkerPayload read(DataInputStream input, Path modsRoot, boolean files) throws IOException {
        SessionSettings settings = SessionSettings.read(input);
        boolean hub = input.readBoolean();
        var mods = new ArrayList<ModDescriptor>();
        var ids = new HashSet<String>();
        boolean complete = false;
        try {
            int count = bounded(input.readUnsignedByte(), 1, SessionPlan.MAX_PACKAGES);
            int allowance = SessionPlan.MAX_TOTAL_BYTES;
            for (int i = 0; i < count; i++) {
                int size = bounded(input.readInt(), 1, Math.min(SessionPlan.MAX_PACKAGE_BYTES, allowance));
                allowance -= size;
                byte[] pin = new byte[64];
                input.readFully(pin);
                String digest = new String(pin, StandardCharsets.US_ASCII);
                Path label = modsRoot.resolve(i + ".jar");
                var descriptor = receive(input, files, label, size, digest);
                mods.add(descriptor);
                if (!ids.add(descriptor.manifest().id())) throw new IOException("Duplicate mod identity");
            }
            int images = bounded(input.readUnsignedByte(), hub ? 0 : 1, SessionPlan.GAMES.size());
            RomIdentity primary = null;
            var explicit = new EnumMap<RomIdentity, PhysicalImage>(RomIdentity.class);
            for (int i = 0; i < images; i++) {
                var game = SessionPlan.GAMES.get(bounded(input.readUnsignedByte(), 0, SessionPlan.GAMES.size() - 1));
                if (i == 0) primary = game;
                byte[] data = new byte[bounded(input.readInt(), 1, 4 << 20)];
                input.readFully(data);
                if (explicit.containsKey(game) || RomIdentityTable.verify(game, RomFingerprint.of(data)).isEmpty()) {
                    throw new IOException("Invalid cartridge grant");
                }
                explicit.put(game, PhysicalImage.ofBytes(Path.of(game.name() + ".gen"), data));
            }
            var result = new WorkerPayload(hub, settings, List.copyOf(mods),
                    new RomImageCatalogue(List.copyOf(explicit.values()), explicit, false), primary,
                    SessionWire.readSave(input));
            complete = true;
            return result;
        } finally {
            if (!complete) release(mods);
        }
    }

    private static ModDescriptor receive(DataInputStream input, boolean files, Path label, int size, String pin)
            throws IOException {
        ModInputLimits limits = ModInputLimits.production();
        SnapshotModAssetRoot snapshot;
        if (files) {
            Files.createDirectories(label.getParent());
            try (var out = Files.newOutputStream(label, StandardOpenOption.CREATE_NEW)) {
                byte[] buffer = new byte[65536];
                for (int left = size; left > 0;) {
                    int n = Math.min(left, buffer.length);
                    input.readFully(buffer, 0, n);
                    out.write(buffer, 0, n);
                    left -= n;
                }
            }
            try {
                snapshot = ModAssetRoot.jar(label.getParent(), label, limits, size);
            } finally {
                Files.deleteIfExists(label);
            }
        } else {
            byte[] archive = new byte[size];
            input.readFully(archive);
            if (!HexBytes.format(SessionPlan.digest().digest(archive)).equals(pin)) throw new IOException("Bad pin");
            snapshot = new WorkerArchive(label, archive);
        }
        try {
            if (!pin.equals(snapshot.immutableSha256())) throw new IOException("Bad package hash");
            var manifest = new ModManifestParser(limits).parse(snapshot.readBounded(
                    DefaultModRepositoryScanner.MANIFEST_PATH, limits.maxMetadataBytes()));
            boolean code = snapshot.validatedEntryNames().stream()
                    .anyMatch(name -> name.endsWith(".class") || name.endsWith(".dex"));
            if (!code && manifest.entrypoint() != null) throw new IOException("Missing mod code");
            return new ModDescriptor(label, manifest, pin, code, List.of(), snapshot);
        } catch (ModManifestException | RuntimeException | IOException error) {
            snapshot.close();
            throw new IOException("Invalid session package", error);
        }
    }

    @Override public void close() { release(mods); }

    private static void release(List<ModDescriptor> mods) {
        for (var descriptor : mods) {
            try { descriptor.retainedSource().close(); } catch (IOException ignored) { }
        }
    }
}

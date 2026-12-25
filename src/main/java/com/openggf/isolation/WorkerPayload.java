package com.openggf.isolation;

import com.openggf.ContentImportService;
import com.openggf.data.PhysicalImage;
import com.openggf.data.RomFingerprint;
import com.openggf.data.RomIdentity;
import com.openggf.data.RomIdentityTable;
import com.openggf.data.RomImageCatalogue;
import com.openggf.game.GameId;
import com.openggf.io.ModAssetSnapshot;
import com.openggf.io.ModInputLimits;
import com.openggf.io.ModLimitExceededException;
import com.openggf.io.SnapshotModAssetRoot;
import com.openggf.mods.DefaultModRepositoryScanner;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModManifestException;
import com.openggf.mods.ModManifestParser;
import com.openggf.mods.catalogue.CataloguePack;
import com.openggf.mods.catalogue.ModCatalogue;
import com.openggf.mods.code.IsolatedModLoader;
import com.openggf.platform.HexBytes;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;

import static com.openggf.isolation.SessionWire.bounded;

/** Process-local startup data. Only the worker unpacks, parses and loads mods. */
record WorkerPayload(boolean hub, SessionSettings settings, List<ModDescriptor> mods,
                     RomImageCatalogue catalogue, RomIdentity primary,
                     byte[] save) implements AutoCloseable {

    static void checkPack(DataInputStream input, Path modsRoot, boolean files) throws IOException {
        int size = bounded(input.readInt(), 1, (int) ModCatalogue.MAX_PACKAGE_BYTES);
        var pack = receive(input, files, modsRoot.resolve("check.jar"), size, true);
        pack.retainedSource().close();
    }

    /** Says what a package is, with the same checks as an import in the author's own build. Runs no code of it. */
    static void readLevel(DataInputStream input, DataOutputStream output, Path modsRoot, boolean files) throws IOException {
        int size = bounded(input.readInt(), 1, SessionPlan.MAX_PACKAGE_BYTES);
        SharedLevelCard card = null;
        SessionWire.LevelAnswer answer;
        try {
            var mod = receive(input, files, modsRoot.resolve("level.jar"), size, false);
            try (var source = mod.retainedSource()) {
                var read = mod.containsCode() ? null : ContentImportService.readPackage(
                        mod.jarPath(), mod.manifest(), source, ModInputLimits.production());
                if (read != null && read.sharedLevel()
                        && SessionPlan.GAMES.stream().anyMatch(game -> game.name().equalsIgnoreCase(mod.manifest().baseGame()))) {
                    var info = read.shareInfo();
                    card = new SharedLevelCard(mod.sha256(), mod.manifest().id(), GameId.fromCode(mod.manifest().baseGame()),
                            info.title(), info.author(), info.description(), read.campaignLevelCount(),
                            info.remixAllowed() && info.remixProjectEntry() != null, read.cover());
                }
            }
            answer = card == null ? SessionWire.LevelAnswer.OTHER_PACKAGE : SessionWire.LevelAnswer.LEVEL;
        } catch (IOException refused) {
            answer = refused instanceof ModLimitExceededException || refused.getCause() instanceof ModLimitExceededException
                    ? SessionWire.LevelAnswer.TOO_BIG
                    : refused instanceof ContentImportService.ImportException || refused.getCause() instanceof ModManifestException
                    ? SessionWire.LevelAnswer.INVALID : SessionWire.LevelAnswer.DAMAGED;
        }
        output.writeByte(answer.ordinal());
        if (card != null) card.write(output);
    }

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
                Path label = modsRoot.resolve(i + ".jar");
                var descriptor = receive(input, files, label, size, false);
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

    private static ModDescriptor receive(DataInputStream input, boolean files, Path label, int size, boolean checking)
            throws IOException {
        byte[] digest = new byte[64];
        input.readFully(digest);
        String pin = new String(digest, StandardCharsets.US_ASCII);
        int mode = bounded(input.readUnsignedByte(), 0, 2); // Unclassified, content or code.
        var listing = SessionWire.readListing(input);
        if (checking && listing == null) throw new IOException("Missing signed pack listing");
        if (listing != null && (size != listing.size() || !listing.sha256().equals(pin)))
            throw new IOException("Data pack pin mismatch");
        ModInputLimits limits = listing == null ? ModInputLimits.production() : CataloguePack.LIMITS;
        SnapshotModAssetRoot snapshot;
        if (files) {
            snapshot = ModAssetSnapshot.receiveJar(input, size, pin, limits);
        } else {
            byte[] archive = new byte[size];
            input.readFully(archive);
            if (!HexBytes.format(SessionPlan.digest().digest(archive)).equals(pin)) throw new IOException("Bad pin");
            snapshot = new WorkerArchive(label, archive, limits);
        }
        try {
            if (!pin.equals(snapshot.immutableSha256())) throw new IOException("Bad package hash");
            if (listing != null) {
                var manifest = CataloguePack.verifySessionPack(snapshot, size, listing, checking);
                return new ModDescriptor(label, manifest, pin, false, List.of(), snapshot);
            }
            var manifest = new ModManifestParser(limits).parse(snapshot.readBounded(
                    DefaultModRepositoryScanner.MANIFEST_PATH, limits.maxMetadataBytes()));
            boolean code = snapshot.validatedEntryNames().stream()
                    .anyMatch(name -> name.endsWith(".class") || name.endsWith(".dex"));
            if (mode != 0 && code != (mode == 2)) throw new IOException("Signed package mode mismatch");
            if (!code && manifest.entrypoint() != null) throw new IOException("Missing mod code");
            return new ModDescriptor(label, manifest, pin, code, List.of(), snapshot);
        } catch (ModManifestException | RuntimeException | IOException error) {
            snapshot.close();
            throw new IOException("Invalid session package", error);
        }
    }

    /** Link in dependency order without running entrypoints or receiving the player's media or saves. */
    void checkCompatibility(IsolatedModLoader loader) throws IOException {
        var linked = new java.util.HashMap<String, IsolatedModLoader.Linked>();
        for (var mod : mods) {
            if (!mod.containsCode()) continue;
            var dependencies = new ArrayList<IsolatedModLoader.Linked>();
            for (var dependency : mod.manifest().dependencies()) {
                var owner = linked.get(dependency.id());
                if (owner != null) dependencies.add(owner);
            }
            linked.put(mod.manifest().id(), loader.link(mod, mod.retainedSource(), dependencies));
        }
    }

    @Override public void close() { release(mods); }

    private static void release(List<ModDescriptor> mods) {
        for (var descriptor : mods) {
            try { descriptor.retainedSource().close(); } catch (IOException ignored) { }
        }
    }
}

package com.openggf.isolation;

import com.openggf.data.RomByteReader;
import com.openggf.data.RomFingerprint;
import com.openggf.data.RomIdentity;
import com.openggf.data.RomIdentityTable;
import com.openggf.mods.catalogue.ModCatalogue;
import com.openggf.platform.HexBytes;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/** A host-approved, ordered set of opaque artifacts and explicit cartridge grants. */
public record SessionPlan(List<Artifact> artifacts, List<Cartridge> cartridges, boolean startAtHub) {
    static final int MAX_PACKAGES = 32;
    static final int MAX_PACKAGE_BYTES = 128 << 20;
    static final int MAX_TOTAL_BYTES = 192 << 20;
    static final List<RomIdentity> GAMES = List.of(RomIdentity.S1, RomIdentity.S2, RomIdentity.S3K);

    public SessionPlan {
        artifacts = List.copyOf(artifacts);
        cartridges = List.copyOf(cartridges);
        if (artifacts.isEmpty() || artifacts.size() > MAX_PACKAGES
                || (!startAtHub && cartridges.isEmpty())) throw new IllegalArgumentException("Invalid selection");
        long total = 0;
        var selected = new HashSet<String>();
        for (Artifact artifact : artifacts) {
            total += artifact.size();
            if (!selected.add(artifact.sha256()) || total > MAX_TOTAL_BYTES) {
                throw new IllegalArgumentException("Duplicate or oversized package selection");
            }
        }
        var grants = new HashSet<RomIdentity>();
        for (Cartridge image : cartridges) {
            if (!grants.add(image.game())) throw new IllegalArgumentException("Duplicate cartridge");
        }
    }

    @FunctionalInterface
    public interface Source { InputStream open() throws IOException; }

    /** No manifest parsing in the player. Only approved, bounded bytes enter the stream. */
    public record Artifact(long size, String sha256, Source source, ModCatalogue.Release dataPack, Boolean expectedCode) {
        public Artifact(long size, String sha256, Source source) {
            this(size, sha256, source, null, null);
        }

        static Artifact dataPack(ModCatalogue.Release release, Source source) {
            return new Artifact(release.size(), release.sha256(), source, release, false);
        }

        public Artifact {
            Objects.requireNonNull(source);
            if (size < 1 || size > MAX_PACKAGE_BYTES || !sha256.matches("[0-9a-f]{64}")) {
                throw new IllegalArgumentException("Bad artifact pin");
            }
            if (dataPack != null && (size != dataPack.size() || !sha256.equals(dataPack.sha256()))) {
                throw new IllegalArgumentException("Data pack pin mismatch");
            }
        }

        /** Pin a file selected by the user. Recheck the exact stream on each use. */
        public static Artifact local(Path file) throws IOException {
            BasicFileAttributes stat = Files.readAttributes(file, BasicFileAttributes.class,
                    LinkOption.NOFOLLOW_LINKS);
            if (!stat.isRegularFile() || stat.size() < 1 || stat.size() > MAX_PACKAGE_BYTES) {
                throw new IOException("Invalid package file");
            }
            Source source = () -> Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS);
            return new Artifact(stat.size(), transfer(source, (int) stat.size(), null), source);
        }

        void send(DataOutputStream output) throws IOException {
            output.writeInt((int) size);
            output.write(sha256.getBytes(StandardCharsets.US_ASCII));
            output.writeByte(expectedCode == null ? 0 : expectedCode ? 2 : 1);
            SessionWire.writeListing(output, dataPack);
            if (!sha256.equals(transfer(source, (int) size, output))) {
                throw new IOException("Package changed since selection");
            }
        }

        private static String transfer(Source source, int remaining, DataOutputStream destination) throws IOException {
            MessageDigest digest = digest();
            byte[] buffer = new byte[64 * 1024];
            try (InputStream input = source.open()) {
                while (remaining > 0) {
                    int count = input.read(buffer, 0, Math.min(buffer.length, remaining));
                    if (count <= 0) throw new IOException("Short package");
                    digest.update(buffer, 0, count);
                    if (destination != null) destination.write(buffer, 0, count);
                    remaining -= count;
                }
                if (input.read() != -1) throw new IOException("Excess package bytes");
            }
            return HexBytes.format(digest.digest());
        }
    }

    /** A logical image view. Paths, unrelated lock-on halves and directory listings stay private. */
    public static final class Cartridge {
        private final RomIdentity game;
        private final byte[] bytes;
        public Cartridge(RomIdentity game, RomByteReader reader) {
            if (!GAMES.contains(game) || reader.size() > (4 << 20)) throw new IllegalArgumentException();
            this.game = game;
            bytes = reader.slice(0, reader.size());
            if (RomIdentityTable.verify(game, RomFingerprint.of(bytes)).isEmpty()) {
                throw new IllegalArgumentException("Unrecognised cartridge");
            }
        }
        public RomIdentity game() { return game; }
        void send(DataOutputStream out) throws IOException {
            out.writeByte(GAMES.indexOf(game));
            out.writeInt(bytes.length);
            out.write(bytes);
        }
    }

    /** Ordering, grant set and cartridge revision are part of the save and multiplayer identity. */
    public String profile() {
        return saveProfile(false);
    }

    /** A paired guest may share the host's installation. Only the wire identity is shared. */
    String saveProfile(boolean guest) {
        var digest = digest();
        digest.update(guest ? (byte) 2 : (byte) 1);
        digest.update((byte) artifacts.size());
        for (Artifact artifact : artifacts) digest.update(artifact.sha256.getBytes(StandardCharsets.US_ASCII));
        for (Cartridge cartridge : cartridges) {
            digest.update((byte) GAMES.indexOf(cartridge.game()));
            digest.update(digest().digest(cartridge.bytes));
        }
        return HexBytes.format(digest.digest());
    }

    static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}

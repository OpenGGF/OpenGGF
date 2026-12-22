package com.openggf.mods.catalogue;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.security.Signature;
import java.time.Instant;
import java.util.Arrays;
import java.util.Set;

/**
 * Single externally pinned key for the local catalogue. Authenticate the exact bytes before
 * parsing. The last signed index is also the rollback floor, even after its expiry.
 */
public final class CatalogueVerifier {
    public static final String INDEX = "catalogue.json";
    public static final String SIGNATURE = "catalogue.sig";
    private static final int SIGNATURE_BYTES = 64;
    private final PublicKey trustedKey;
    private final Path state;

    /** Use one private, persistent state directory per catalogue, outside the distribution. */
    public CatalogueVerifier(PublicKey trustedKey, Path state) {
        this.trustedKey = trustedKey;
        this.state = state.toAbsolutePath().normalize();
    }

    public ModCatalogue accept(Path repository, Instant now) throws IOException {
        Path root = repository.toRealPath();
        byte[] bytes = read(root.resolve(INDEX), ModCatalogue.MAX_BYTES);
        byte[] signature = read(root.resolve(SIGNATURE), SIGNATURE_BYTES);
        ModCatalogue next = authenticate(bytes, signature);
        if (!Instant.parse(next.expires()).isAfter(now)) throw new IOException("Catalogue has expired");

        // Resolve an existing parent first, so an alias cannot make us create state inside the repo.
        Path ancestor = state;
        while (ancestor.getParent() != null && Files.notExists(ancestor, LinkOption.NOFOLLOW_LINKS))
            ancestor = ancestor.getParent();
        if (state.startsWith(root) || Files.isSymbolicLink(state) || ancestor.toRealPath().startsWith(root))
            throw new IOException("Keep catalogue state outside the repository");
        Files.createDirectories(state);
        if (Files.isSymbolicLink(state) || state.toRealPath().startsWith(root))
            throw new IOException("Keep catalogue state outside the repository");
        try (var channel = FileChannel.open(state.resolve("catalogue.lock"), StandardOpenOption.CREATE,
                StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
             var lock = channel.tryLock()) {
            if (lock == null) throw new IOException("Catalogue state is busy");
            Path saved = state.resolve("last-accepted");
            if (!Files.notExists(saved, LinkOption.NOFOLLOW_LINKS)) {
                byte[] previous = read(saved, SIGNATURE_BYTES + ModCatalogue.MAX_BYTES);
                if (previous.length <= SIGNATURE_BYTES) throw new IOException("Invalid catalogue state");
                byte[] priorBytes = Arrays.copyOfRange(previous, SIGNATURE_BYTES, previous.length);
                ModCatalogue prior = authenticate(priorBytes, Arrays.copyOf(previous, SIGNATURE_BYTES));
                if (next.revision() < prior.revision()) throw new IOException("Catalogue rollback refused");
                if (next.revision() == prior.revision()) {
                    if (!Arrays.equals(bytes, priorBytes)) throw new IOException("Catalogue revision reused with different bytes");
                    return next;
                }
                if (!Set.copyOf(next.revokedSha256()).containsAll(prior.revokedSha256()))
                    throw new IOException("Catalogue dropped a previous revocation");
            }
            // Advance on trusted metadata, independently of package availability. A missing
            // download must never make a withdrawn package eligible again.
            Path pending = Files.createTempFile(state, ".catalogue-", ".tmp");
            try {
                try (var out = Files.newOutputStream(pending)) {
                    out.write(signature);
                    out.write(bytes);
                }
                Files.move(pending, saved, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(pending);
            }
        } catch (OverlappingFileLockException busy) {
            throw new IOException("Catalogue state is busy", busy);
        }
        return next;
    }

    private ModCatalogue authenticate(byte[] bytes, byte[] signature) throws IOException {
        try {
            Signature verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(trustedKey);
            verifier.update(bytes);
            if (signature.length != SIGNATURE_BYTES || !verifier.verify(signature))
                throw new IOException("Invalid catalogue signature");
        } catch (GeneralSecurityException failure) {
            throw new IOException("Cannot verify catalogue signature", failure);
        }
        return ModCatalogue.decode(bytes);
    }

    private static byte[] read(Path path, int limit) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Expected regular file " + path.getFileName());
        try (var in = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = in.readNBytes(limit + 1);
            if (bytes.length > limit) throw new IOException("Oversized " + path.getFileName());
            return bytes;
        }
    }
}

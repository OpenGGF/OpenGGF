package com.openggf.mods.catalogue;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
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
import java.util.Objects;
import java.util.Set;

import static com.openggf.mods.catalogue.CatalogueFiles.read;

/**
 * Single externally pinned key for a catalogue. Authenticate the exact bytes before
 * parsing. The last signed index is also the rollback floor, even after its expiry.
 */
public final class CatalogueVerifier {
    public static final String INDEX = "catalogue.json";
    public static final String SIGNATURE = "catalogue.sig";
    private static final int SIGNATURE_BYTES = 64;
    private static final String WITHDRAWALS = "withdrawn.sha256";
    @FunctionalInterface
    interface Key {
        boolean verify(byte[] bytes, byte[] signature) throws GeneralSecurityException;
    }
    private final Key key;
    private final Path state;

    /** Use one private, persistent state directory per catalogue, outside the distribution. */
    public CatalogueVerifier(PublicKey trustedKey, Path state) {
        this((bytes, signature) -> {
            Signature verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(trustedKey);
            verifier.update(bytes);
            return verifier.verify(signature);
        }, state);
    }

    CatalogueVerifier(Key key, Path state) {
        this.key = Objects.requireNonNull(key);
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
        return advance(next, bytes, signature);
    }

    ModCatalogue accept(byte[] bytes, byte[] signature, Instant now) throws IOException {
        ModCatalogue next = authenticate(bytes, signature);
        if (!Instant.parse(next.expires()).isAfter(now)) throw new IOException("Catalogue has expired");
        return advance(next, bytes, signature);
    }

    @FunctionalInterface
    interface Operation<T> {
        T run() throws IOException;
    }

    /** Serialize changes to both the withdrawal floor and the installed-version pointers. */
    <T> T locked(Operation<T> operation) throws IOException {
        return locked(state, operation);
    }

    static <T> T locked(Path state, Operation<T> operation) throws IOException {
        if (!Files.isDirectory(state, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Invalid catalogue state directory");
        try (var channel = FileChannel.open(state.resolve("catalogue.lock"), StandardOpenOption.CREATE,
                StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
             var lock = channel.tryLock()) {
            if (lock == null) throw new IOException("Catalogue state is busy");
            return operation.run();
        } catch (OverlappingFileLockException busy) {
            throw new IOException("Catalogue state is busy", busy);
        }
    }

    record Receipt(ModCatalogue index, byte[] signed) { }

    /** Expired bytes still establish revocations, the rollback floor and offline descriptions. */
    Receipt cached() throws IOException {
        return receipt(state.resolve("last-accepted"));
    }

    /** Local deny-only state. No key or feed is needed and no package can be admitted from it. */
    static Set<String> withdrawals(Path state) throws IOException {
        Path file = state.resolve(WITHDRAWALS);
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) {
            if (!Files.notExists(state.resolve("last-accepted"), LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Reconnect the signed catalogue to recover withdrawals");
            return Set.of();
        }
        byte[] bytes = read(file, ModCatalogue.MAX_WITHDRAWALS * 65);
        if (bytes.length % 65 != 0) throw new IOException("Truncated withdrawal list");
        var hashes = new java.util.HashSet<String>();
        for (int i = 0; i < bytes.length; i += 65) {
            String hash = new String(bytes, i, 64, StandardCharsets.US_ASCII);
            if (bytes[i + 64] != '\n' || !hash.matches("[0-9a-f]{64}") || !hashes.add(hash))
                throw new IOException("Invalid withdrawal list");
        }
        return Set.copyOf(hashes);
    }

    /** Also upgrade a legacy signed receipt when the trusted key is available. Caller holds the lock. */
    Set<String> sessionWithdrawals() throws IOException {
        if (Files.notExists(state.resolve("last-accepted"), LinkOption.NOFOLLOW_LINKS)) return withdrawals(state);
        var signed = cached().index();
        if (Files.notExists(state.resolve(WITHDRAWALS), LinkOption.NOFOLLOW_LINKS)) remember(signed);
        var persisted = withdrawals(state);
        if (!persisted.containsAll(signed.revokedSha256())) throw new IOException("Incomplete withdrawal list");
        return persisted;
    }

    private void remember(ModCatalogue index) throws IOException {
        if (!Files.notExists(state.resolve(WITHDRAWALS), LinkOption.NOFOLLOW_LINKS)) {
            var previous = withdrawals(state);
            if (!Set.copyOf(index.revokedSha256()).containsAll(previous))
                throw new IOException("Catalogue dropped a persisted revocation");
            if (previous.size() == index.revokedSha256().size()) return;
        }
        var data = new StringBuilder();
        for (String hash : index.revokedSha256()) data.append(hash).append('\n');
        CatalogueFiles.atomicWrite(state.resolve(WITHDRAWALS), data.toString().getBytes(StandardCharsets.US_ASCII));
    }

    Receipt receipt(Path path) throws IOException {
        byte[] signed = read(path, SIGNATURE_BYTES + ModCatalogue.MAX_BYTES);
        if (signed.length <= SIGNATURE_BYTES) throw new IOException("Invalid catalogue state");
        byte[] json = Arrays.copyOfRange(signed, SIGNATURE_BYTES, signed.length);
        return new Receipt(authenticate(json, Arrays.copyOf(signed, SIGNATURE_BYTES)), signed);
    }

    private ModCatalogue advance(ModCatalogue next, byte[] bytes, byte[] signature) throws IOException {
        return locked(() -> {
            Path saved = state.resolve("last-accepted");
            if (!Files.notExists(saved, LinkOption.NOFOLLOW_LINKS)) {
                Receipt previous = cached();
                ModCatalogue prior = previous.index();
                if (next.revision() < prior.revision()) throw new IOException("Catalogue rollback refused");
                if (next.revision() == prior.revision()) {
                    if (!Arrays.equals(bytes, Arrays.copyOfRange(previous.signed(), SIGNATURE_BYTES, previous.signed().length)))
                        throw new IOException("Catalogue revision reused with different bytes");
                    remember(next);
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
                // If interrupted between moves, retaining extra denials is safe.
                remember(next);
                Files.move(pending, saved, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(pending);
            }
            return next;
        });
    }

    private ModCatalogue authenticate(byte[] bytes, byte[] signature) throws IOException {
        try {
            if (bytes.length > ModCatalogue.MAX_BYTES || signature.length != SIGNATURE_BYTES || !key.verify(bytes, signature))
                throw new IOException("Invalid catalogue signature");
        } catch (GeneralSecurityException failure) {
            throw new IOException("Cannot verify catalogue signature", failure);
        }
        return ModCatalogue.decode(bytes);
    }
}

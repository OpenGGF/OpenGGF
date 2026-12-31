package com.openggf.mods.catalogue;

import com.openggf.mods.catalogue.ModCatalogue.Official;
import com.openggf.mods.marketplace.ModShelf.Failure;
import com.openggf.mods.marketplace.ModShelf.ShelfException;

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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
    private final Key codeKey;
    /** Lists which passed their signatures, by the digest of their receipt. */
    private final Map<String, ModCatalogue> authenticated = new HashMap<>();
    private final Path state;

    /** Use one private, persistent state directory per catalogue, outside the distribution. */
    public CatalogueVerifier(PublicKey trustedKey, Path state) {
        this(ed25519(trustedKey), state);
    }

    CatalogueVerifier(Key key, Path state) { this(key, null, state); }

    /**
     * @param codeKey accepts the signature on each official package. The list key alone can then only
     *                renew, list and withdraw: it can never introduce code. Null for lists of data packs.
     */
    CatalogueVerifier(Key key, Key codeKey, Path state) {
        this.codeKey = codeKey;
        this.key = Objects.requireNonNull(key);
        this.state = state.toAbsolutePath().normalize();
    }

    /** Whether this list holds OpenGGF's own code mods, not data packs. */
    boolean official() { return codeKey != null; }

    static Key ed25519(PublicKey trustedKey) {
        return (bytes, signature) -> {
            Signature verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(trustedKey);
            verifier.update(bytes);
            return verifier.verify(signature);
        };
    }

    /**
     * Each kind has several pinned keys: the one in use, a spare, and every one used before. So a change of
     * key strands nobody, and older lists, installed copies and withdrawals stay valid.
     */
    static Key anyOf(List<Key> keys) {
        var pinned = List.copyOf(keys);
        if (pinned.isEmpty()) throw new IllegalArgumentException("Expected at least one pinned key");
        return (bytes, signature) -> {
            for (Key key : pinned) if (key.verify(bytes, signature)) return true;
            return false;
        };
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
        if (!Instant.parse(next.expires()).isAfter(now))
            throw new ShelfException(Failure.LIST_EXPIRED, "Catalogue has expired");
        return advance(next, bytes, signature);
    }

    /**
     * The list which came with a local file. It may have expired, because the code signature on its
     * package has not. {@link #adopt} still lets a newer list raise the withdrawal floor.
     */
    Receipt imported(byte[] bytes, byte[] signature) throws IOException {
        ModCatalogue list = authenticate(bytes, signature);
        return new Receipt(list, signed(bytes, signature));
    }

    private static byte[] signed(byte[] bytes, byte[] signature) {
        byte[] signed = Arrays.copyOf(signature, SIGNATURE_BYTES + bytes.length);
        System.arraycopy(bytes, 0, signed, SIGNATURE_BYTES, bytes.length);
        return signed;
    }

    void adopt(Receipt imported) throws IOException {
        Path saved = state.resolve("last-accepted");
        if (Files.exists(saved, LinkOption.NOFOLLOW_LINKS)
                && imported.index().revision() < floor().revision()) return;
        advance(imported.index(), Arrays.copyOfRange(imported.signed(), SIGNATURE_BYTES, imported.signed().length),
                Arrays.copyOf(imported.signed(), SIGNATURE_BYTES));
    }

    @FunctionalInterface
    interface Operation<T> {
        T run() throws IOException;
    }

    /** Threads here take turns. Another process is refused. Serialize changes to both the withdrawal floor and the installed-version pointers. */
    synchronized <T> T locked(Operation<T> operation) throws IOException {
        return locked(state, operation);
    }

    /** Also for local state which has no trusted key on this launch. */
    static <T> T locked(Path state, Operation<T> operation) throws IOException {
        if (!Files.isDirectory(state, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Invalid catalogue state directory");
        try (var channel = FileChannel.open(state.resolve("catalogue.lock"), StandardOpenOption.CREATE,
                StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
             var lock = channel.tryLock()) {
            if (lock == null) throw new ShelfException(Failure.BUSY, "Catalogue state is busy");
            return operation.run();
        } catch (OverlappingFileLockException busy) {
            throw new ShelfException(Failure.BUSY, "Catalogue state is busy", 0, busy);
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

    /**
     * The last accepted list, or null when there is none or another version of OpenGGF saved it in a
     * form this one cannot read. {@link #advance} still holds the next list to that one's withdrawals.
     */
    Receipt last() throws IOException {
        if (Files.notExists(state.resolve("last-accepted"), LinkOption.NOFOLLOW_LINKS)) return null;
        try {
            return cached();
        } catch (IOException unreadable) {
            floor();
            return null;
        }
    }

    /** Fails for a saved list our key did not sign, because what it withdrew is then unknown. */
    private ModCatalogue.Floor floor() throws IOException {
        byte[] signed = saved(state.resolve("last-accepted"));
        byte[] json = Arrays.copyOfRange(signed, SIGNATURE_BYTES, signed.length);
        byte[] signature = Arrays.copyOf(signed, SIGNATURE_BYTES);
        try {
            return authenticate(json, signature).floor();
        } catch (IOException unreadable) {
            requireListKey(json, signature);
            return ModCatalogue.floor(json);
        }
    }

    Receipt receipt(Path path) throws IOException {
        byte[] signed = saved(path);
        byte[] json = Arrays.copyOfRange(signed, SIGNATURE_BYTES, signed.length);
        return new Receipt(authenticate(json, Arrays.copyOf(signed, SIGNATURE_BYTES)), signed);
    }

    private static byte[] saved(Path path) throws IOException {
        byte[] signed = read(path, SIGNATURE_BYTES + ModCatalogue.MAX_BYTES);
        if (signed.length <= SIGNATURE_BYTES) throw new IOException("Invalid catalogue state");
        return signed;
    }

    private ModCatalogue advance(ModCatalogue next, byte[] bytes, byte[] signature) throws IOException {
        return locked(() -> {
            Path saved = state.resolve("last-accepted");
            if (!Files.notExists(saved, LinkOption.NOFOLLOW_LINKS)) {
                var prior = floor();
                if (next.revision() < prior.revision()) throw new IOException("Catalogue rollback refused");
                if (next.revision() == prior.revision()) {
                    byte[] previous = saved(saved);
                    if (!Arrays.equals(bytes, Arrays.copyOfRange(previous, SIGNATURE_BYTES, previous.length)))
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

    /** Every page of the shelf reads these lists again, and an official list holds one signature per mod. */
    private synchronized ModCatalogue authenticate(byte[] bytes, byte[] signature) throws IOException {
        if (signature.length != SIGNATURE_BYTES) throw new IOException("Invalid catalogue signature");
        String receipt = CatalogueFiles.sha256(signed(bytes, signature));
        ModCatalogue list = authenticated.get(receipt);
        if (list == null) {
            list = verify(bytes, signature);
            authenticated.put(receipt, list);
        }
        return list;
    }

    /** Forgets every list except these receipts, which are the ones still in use. */
    synchronized void retain(Set<String> receipts) { authenticated.keySet().retainAll(receipts); }

    private void requireListKey(byte[] bytes, byte[] signature) throws IOException {
        try {
            if (bytes.length > ModCatalogue.MAX_BYTES || !key.verify(bytes, signature))
                throw new IOException("Invalid catalogue signature");
        } catch (GeneralSecurityException failure) {
            throw new IOException("Cannot verify catalogue signature", failure);
        }
    }

    private ModCatalogue verify(byte[] bytes, byte[] signature) throws IOException {
        requireListKey(bytes, signature);
        ModCatalogue list = ModCatalogue.decode(bytes);
        // Never let one kind of list stand in for the other, even if they shared a key.
        if ((codeKey != null) != (list.formatVersion() == ModCatalogue.OFFICIAL_FORMAT))
            throw new IOException("Unexpected kind of catalogue");
        try {
            for (int i = 0; i < list.official().size(); i++) {
                Official item = list.official().get(i);
                if (!codeKey.verify(Official.statement(list.releases().get(i), item.minimumEngine(), item.unavailable(),
                        item.requires(), item.whatsNew()), item.signatureBytes()))
                    throw new IOException("Invalid code signature for " + item.id());
            }
        } catch (GeneralSecurityException failure) {
            throw new IOException("Cannot verify code signature", failure);
        }
        return list;
    }
}

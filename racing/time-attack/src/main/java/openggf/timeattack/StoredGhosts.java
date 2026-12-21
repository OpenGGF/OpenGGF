package openggf.timeattack;

import com.openggf.mods.ModStorage;
import openggf.timeattack.ghost.GhostFileCodec;
import openggf.timeattack.ghost.GhostRecording;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Solo bests in the mod's own {@link ModStorage}, for sessions that cannot reach a host directory
 * (the isolated worker). Each record is one snapshot file holding the ghost and its matching input
 * recording, so the pair is published by a single atomic {@link ModStorage#writeBytes} and a failed
 * write leaves the previous snapshot whole. Only the best is kept: no history, no imports.
 *
 * <p>The worker's save area is shared by every mod (8 MiB, 256 files), so Time Attack's ghosts stay
 * within {@link #MAX_FILES} snapshots and {@link #MAX_TOTAL_BYTES}; a save past either fails and the
 * stored records stay usable.
 */
final class StoredGhosts {
    /** Snapshot files: {@code ghost-<40 hex>.ggfbest}, 54 characters, inside ModStorage's name rules. */
    static final String PREFIX = "ghost-", SUFFIX = ".ggfbest";
    static final int MAX_FILES = 24;
    static final int MAX_TOTAL_BYTES = 2 << 20;
    static final int FORMAT_VERSION = 1;
    private static final long MAGIC = 0x4747465441425354L; // GGFTABST, big endian
    static final int MAX_SNAPSHOT_BYTES = Long.BYTES + 2 + 4 + GhostFileCodec.MAX_FILE_BYTES
            + 4 + AttemptInputRecording.MAX_ENCODED_BYTES;
    private static final int HASH_NAME_CHARS = 40;

    /** A validated snapshot: the ghost and the exact input bytes its header hash names. */
    record Snapshot(GhostRecording ghost, byte[] inputs) { }

    /** A save the storage budget refuses; the stored records are untouched. */
    static final class StorageFull extends IOException {
        StorageFull() { super("Time Attack ghost storage is full"); }
    }

    private final ModStorage storage;

    StoredGhosts(ModStorage storage) { this.storage = Objects.requireNonNull(storage, "storage"); }

    Optional<GhostRecording> load(GhostStore.RecordKey key) throws IOException {
        String name = nameFor(key);
        Optional<byte[]> stored = read(name);
        if (stored.isEmpty()) {
            if (names().contains(name)) throw new IOException("Stored ghost could not be read");
            return Optional.empty();
        }
        return Optional.of(decode(stored.orElseThrow(), name).ghost());
    }

    /**
     * Publishes {@code candidate} with its already-validated inputs when it beats the stored best.
     * A stored snapshot that cannot be read or validated is preserved and never overwritten.
     */
    GhostStore.SaveResult save(GhostStore.RecordKey key, GhostRecording candidate, byte[] encodedInputs) throws IOException {
        String name = nameFor(key);
        List<String> names = names();
        if (names.contains(name)) {
            Snapshot existing;
            try {
                existing = decode(read(name).orElseThrow(() -> new IOException("Stored ghost could not be read")), name);
            } catch (IOException rejected) {
                throw new GhostStore.RejectedPrimary(rejected);
            }
            if (existing.ghost().header().finalTimeFrames() <= candidate.header().finalTimeFrames())
                return new GhostStore.SaveResult(GhostStore.SaveStatus.NOT_BEST, "");
        }
        byte[] snapshot = encode(candidate, encodedInputs);
        // The bytes about to be published pass the same validation every later load applies.
        Snapshot verified = decode(snapshot, name);
        if (!candidate.header().equals(verified.ghost().header())
                || !Arrays.equals(candidate.frameData(), verified.ghost().frameData()))
            throw new IOException("Ghost snapshot verification failed");
        long total = snapshot.length;
        int files = 1;
        for (String other : names) {
            if (other.equals(name)) continue;
            files++;
            // An unreadable file still occupies the shared budget; count it at its largest.
            total += read(other).map(bytes -> bytes.length).orElse(MAX_SNAPSHOT_BYTES);
        }
        if (files > MAX_FILES || total > MAX_TOTAL_BYTES) throw new StorageFull();
        boolean written;
        try {
            written = storage.writeBytes(name, snapshot);
        } catch (RuntimeException failure) {
            throw new IOException("Ghost storage write failed", failure);
        }
        if (!written) throw new IOException("Ghost storage write refused");
        return new GhostStore.SaveResult(GhostStore.SaveStatus.SAVED, "");
    }

    /** The stored input recording whose SHA-256 is {@code hashHex}, from a validated snapshot. */
    Optional<byte[]> findInputs(String hashHex) throws IOException {
        int scanned = 0;
        for (String name : names()) {
            if (++scanned > MAX_FILES) throw new IOException("Recording scan limit exceeded");
            Optional<byte[]> stored = read(name);
            if (stored.isEmpty()) continue;
            try {
                Snapshot snapshot = decode(stored.orElseThrow(), name);
                if (GhostStore.hex(snapshot.ghost().header().inputRecordingHash()).equalsIgnoreCase(hashHex))
                    return Optional.of(snapshot.inputs().clone());
            } catch (IOException invalid) { /* A rejected snapshot stays untouched; keep looking. */ }
        }
        return Optional.empty();
    }

    static String nameFor(GhostStore.RecordKey key) {
        String identity = String.join("\n", key.gameId(), key.kind().name(), Integer.toString(key.zone()),
                Integer.toString(key.act()), key.character(), Integer.toString(key.laps()), key.monitors().name());
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8));
            return PREFIX + GhostStore.hex(digest).substring(0, HASH_NAME_CHARS) + SUFFIX;
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException("SHA-256 unavailable", missing);
        }
    }

    static byte[] encode(GhostRecording ghost, byte[] inputs) throws IOException {
        byte[] encodedGhost = GhostFileCodec.encode(ghost);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(Long.BYTES + 10 + encodedGhost.length + inputs.length);
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeLong(MAGIC);
            out.writeShort(FORMAT_VERSION);
            out.writeInt(encodedGhost.length);
            out.write(encodedGhost);
            out.writeInt(inputs.length);
            out.write(inputs);
        }
        return bytes.toByteArray();
    }

    /**
     * Full validation: framing, the ghost codec, the snapshot belonging to the record its name was
     * derived from, and the inputs being the recording the ghost's hash and route name.
     */
    static Snapshot decode(byte[] snapshot, String name) throws IOException {
        if (snapshot.length > MAX_SNAPSHOT_BYTES) throw new IOException("Ghost snapshot exceeds byte limit");
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(snapshot))) {
            if (in.readLong() != MAGIC) throw new IOException("Not a Time Attack ghost snapshot");
            if (in.readUnsignedShort() != FORMAT_VERSION) throw new IOException("Unsupported ghost snapshot version");
            byte[] ghostBytes = section(in, GhostFileCodec.MAX_FILE_BYTES);
            byte[] inputs = section(in, AttemptInputRecording.MAX_ENCODED_BYTES);
            if (in.read() != -1) throw new IOException("Ghost snapshot has trailing bytes");
            GhostRecording ghost = GhostFileCodec.decode(ghostBytes);
            GhostStore.RecordKey key = GhostStore.RecordKey.of(ghost.header());
            if (!nameFor(key).equals(name)) throw new IOException("Ghost snapshot does not match its saved identity");
            AttemptInputRecording recording = AttemptInputRecording.decodeChecked(inputs);
            if (!Arrays.equals(recording.sha256(), ghost.header().inputRecordingHash()))
                throw new IOException("Ghost snapshot inputs do not match its ghost");
            if (!GhostStore.sameRoute(ghost.header(), recording.start()))
                throw new IOException("Ghost snapshot inputs describe another route");
            return new Snapshot(ghost, inputs);
        } catch (RuntimeException invalid) {
            throw new IOException("Invalid ghost snapshot", invalid);
        }
    }

    private static byte[] section(DataInputStream in, int limit) throws IOException {
        int length = in.readInt();
        if (length < 1 || length > limit) throw new IOException("Invalid ghost snapshot section length");
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return bytes;
    }

    private List<String> names() throws IOException {
        List<String> all;
        try {
            all = storage.list();
        } catch (RuntimeException failure) {
            throw new IOException("Ghost storage could not be listed", failure);
        }
        List<String> ghosts = new ArrayList<>();
        for (String name : all) if (name.startsWith(PREFIX) && name.endsWith(SUFFIX)) ghosts.add(name);
        return ghosts;
    }

    private Optional<byte[]> read(String name) throws IOException {
        try {
            return storage.readBytes(name);
        } catch (RuntimeException failure) {
            throw new IOException("Ghost storage could not be read", failure);
        }
    }
}

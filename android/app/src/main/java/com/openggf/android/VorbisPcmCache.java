package com.openggf.android;

import android.util.Log;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Decoded Vorbis PCM kept in the app cache folder, keyed by the SHA-256 of the encoded clip.
 * MediaCodec decodes clips one after another at startup; a hit returns the PCM that the same
 * decoder produced before (name: encoded SHA-256, format version, rate and channels), checked against its stored SHA-256, so the samples are identical.
 * Android may clear the folder at any time; a missing or damaged entry just decodes again.
 */
final class VorbisPcmCache {
    private static final int MAGIC = 0x4F504331; // "OPC1"
    private static final int FORMAT_VERSION = 1;
    private static final long MAX_BYTES = 128L << 20;
    private final Path directory;

    VorbisPcmCache(Path directory) {
        this.directory = directory;
    }

    static String key(ByteBuffer encoded) {
        MessageDigest digest = sha256();
        ByteBuffer view = encoded.duplicate();
        view.position(0);
        digest.update(view);
        StringBuilder hex = new StringBuilder(64);
        for (byte b : digest.digest()) hex.append(Character.forDigit(b >> 4 & 15, 16)).append(Character.forDigit(b & 15, 16));
        return hex.toString();
    }

    /** The cached samples for this clip and format, or null when none are usable. */
    short[] read(String key, int rate, int channels, int frames) {
        Path file = file(key, rate, channels);
        if (!Files.isRegularFile(file)) return null;
        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file), 1 << 16))) {
            if (in.readInt() != MAGIC || in.readInt() != rate || in.readInt() != channels
                    || in.readInt() != frames) {
                throw new IOException("Cached PCM header does not match the stream");
            }
            byte[] expected = new byte[32];
            in.readFully(expected);
            byte[] raw = new byte[Math.multiplyExact(Math.multiplyExact(frames, channels), Short.BYTES)];
            in.readFully(raw);
            if (in.read() != -1) throw new IOException("Cached PCM has trailing bytes");
            if (!Arrays.equals(expected, sha256().digest(raw))) throw new IOException("Cached PCM digest mismatch");
            short[] samples = new short[raw.length / Short.BYTES];
            ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples);
            return samples;
        } catch (IOException | RuntimeException error) {
            Log.w("OpenGGF", "Discarding cached Vorbis PCM " + key, error);
            delete(file);
            return null;
        }
    }

    /** Stores {@code samples} (position 0 to limit) for later starts. Failures only skip caching. */
    void write(String key, int rate, int channels, int frames, ShortBuffer samples) {
        Path temp = null;
        try {
            Files.createDirectories(directory);
            ShortBuffer view = samples.duplicate();
            view.position(0);
            ByteBuffer raw = ByteBuffer.allocate(view.remaining() * Short.BYTES).order(ByteOrder.LITTLE_ENDIAN);
            raw.asShortBuffer().put(view);
            byte[] bytes = raw.array();
            temp = Files.createTempFile(directory, key, ".tmp");
            try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temp), 1 << 16))) {
                out.writeInt(MAGIC);
                out.writeInt(rate);
                out.writeInt(channels);
                out.writeInt(frames);
                out.write(sha256().digest(bytes));
                out.write(bytes);
            }
            Files.move(temp, file(key, rate, channels), StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
            temp = null;
            trim();
        } catch (IOException | RuntimeException error) {
            Log.w("OpenGGF", "Cannot cache Vorbis PCM", error);
        } finally {
            if (temp != null) delete(temp);
        }
    }

    // A decoder or format change gets new names, so old data is never read back.
    private Path file(String key, int rate, int channels) {
        return directory.resolve(key + "-v" + FORMAT_VERSION + "-" + rate + "-" + channels + ".pcm");
    }

    // Oldest entries go first once the folder passes its size limit.
    private void trim() throws IOException {
        List<Path> files;
        try (Stream<Path> listing = Files.list(directory)) {
            files = listing.filter(path -> path.getFileName().toString().endsWith(".pcm"))
                    .sorted(Comparator.comparingLong(VorbisPcmCache::modified).reversed())
                    .collect(Collectors.toList());
        }
        long total = 0;
        for (Path file : files) {
            total += Files.size(file);
            if (total > MAX_BYTES) delete(file);
        }
    }

    private static long modified(Path file) {
        try {
            return Files.getLastModifiedTime(file).toMillis();
        } catch (IOException error) {
            return 0;
        }
    }

    private static void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}

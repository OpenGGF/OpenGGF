package com.openggf.isolation;

import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.io.SnapshotModAssetRoot;
import com.openggf.platform.HexBytes;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** For isolated UIDs with no writable filesystem. Never constructed by the player. */
final class WorkerArchive implements SnapshotModAssetRoot {
    private static final int MAX_INFLATED_BYTES = 64 << 20;
    private final ModInputLimits limits;
    private final Map<String, byte[]> entries = new LinkedHashMap<>();
    private final String hash;
    private final Path label;
    private long read;
    private boolean closed;

    WorkerArchive(Path label, byte[] bytes) throws IOException {
        this(label, bytes, ModInputLimits.production());
    }

    WorkerArchive(Path label, byte[] bytes, ModInputLimits limits) throws IOException {
        this.limits = limits;
        this.label = label;
        hash = HexBytes.format(SessionPlan.digest().digest(bytes));
        int total = 0;
        long names = 0;
        var folded = new HashSet<String>();
        try (var input = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            byte[] buffer = new byte[8192];
            for (ZipEntry entry; (entry = input.getNextEntry()) != null;) {
                String name = entry.getName();
                int length = name.getBytes(StandardCharsets.UTF_8).length;
                if (entry.isDirectory()) name = name.substring(0, name.length() - 1);
                try {
                    ModAssetRoot.requireNormalizedEntry(name);
                } catch (IllegalArgumentException e) {
                    throw new IOException("Invalid package entry", e);
                }
                if (length > limits.maxEntryNameBytes() || (names += length) > limits.maxAggregateEntryNameBytes()
                        || !folded.add(name.toLowerCase(Locale.ROOT)) || folded.size() > limits.maxJarEntries()) {
                    throw new IOException("Invalid package directory");
                }
                var out = new ByteArrayOutputStream();
                for (int n; (n = input.read(buffer)) != -1;) {
                    if (entry.isDirectory() || (total += n) > MAX_INFLATED_BYTES
                            || out.size() + n > limits.maxAssetBytes()) throw new IOException("Package size limit");
                    out.write(buffer, 0, n);
                }
                if (!entry.isDirectory()) entries.put(name, out.toByteArray());
            }
        }
    }

    @Override public synchronized byte[] readBounded(String name, long maxBytes) throws IOException {
        byte[] bytes = entries.get(ModAssetRoot.requireNormalizedEntry(name));
        if (closed || bytes == null || maxBytes <= 0 || bytes.length > maxBytes
                || read + bytes.length > limits.maxModValidationBytes()) throw new IOException("Asset unavailable");
        read += bytes.length;
        return bytes.clone();
    }

    @Override public synchronized List<String> validatedEntryNames() { return List.copyOf(entries.keySet()); }
    @Override public String immutableSha256() { return hash; }
    @Override public Path immutableContentPath() { return label; }
    @Override public String describe() { return "isolated archive"; }
    @Override public ModInputLimits limits() { return limits; }
    @Override public synchronized void close() { entries.clear(); closed = true; }
}

package com.openggf.isolation;

import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.io.SnapshotModAssetRoot;
import com.openggf.platform.HexBytes;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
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
        var local = new LinkedHashMap<String, ZipEntry>();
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
                local.put(entry.getName(), entry);
            }
        }
        checkDirectory(bytes, local);
    }

    /** ZipInputStream stops at the first non-local header, including EOF after a truncated download.
     * The session's byte and entry limits fit classic, single-disk ZIP. Require its directory and
     * check the names, offsets and decoded entry metadata without inflating anything a second time. */
    private static void checkDirectory(byte[] bytes, Map<String, ZipEntry> local) throws IOException {
        ByteBuffer zip = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int end = bytes.length - ZipEntry.ENDHDR;
        int earliest = Math.max(0, end - 0xffff);
        while (end >= earliest && (zip.getInt(end) != ZipEntry.ENDSIG
                || zip.getChar(end + ZipEntry.ENDCOM) != bytes.length - end - ZipEntry.ENDHDR)) end--;
        if (end < earliest || zip.getInt(end + 4) != 0 || zip.getChar(end + ZipEntry.ENDTOT) != local.size()
                || zip.getChar(end + ZipEntry.ENDSUB) != local.size()) throw new IOException("Incomplete ZIP");
        int start = zip.getInt(end + ZipEntry.ENDOFF);
        if (start < 0 || start > end || zip.getInt(end + ZipEntry.ENDSIZ) != end - start)
            throw new IOException("Invalid ZIP directory bounds");
        int offset = start;
        while (offset < end) {
            if (end - offset < ZipEntry.CENHDR || zip.getInt(offset) != ZipEntry.CENSIG)
                throw new IOException("Truncated ZIP directory");
            int name = offset + ZipEntry.CENHDR;
            int length = zip.getChar(offset + ZipEntry.CENNAM);
            int next = name + length + zip.getChar(offset + ZipEntry.CENEXT) + zip.getChar(offset + ZipEntry.CENCOM);
            int header = zip.getInt(offset + ZipEntry.CENOFF);
            if (next > end || header < 0 || header > start - ZipEntry.LOCHDR - length
                    || zip.getInt(header) != ZipEntry.LOCSIG || zip.getChar(header + ZipEntry.LOCNAM) != length)
                throw new IOException("Invalid ZIP entry bounds");
            String key = new String(bytes, name, length, StandardCharsets.UTF_8);
            ZipEntry entry = local.remove(key);
            if (entry == null || !key.equals(new String(bytes, header + ZipEntry.LOCHDR, length, StandardCharsets.UTF_8))
                    || zip.getChar(offset + ZipEntry.CENHOW) != entry.getMethod()
                    || zip.getInt(offset + ZipEntry.CENCRC) != (int) entry.getCrc()
                    || zip.getInt(offset + ZipEntry.CENSIZ) != entry.getCompressedSize()
                    || zip.getInt(offset + ZipEntry.CENLEN) != entry.getSize())
                throw new IOException("ZIP directories disagree");
            offset = next;
        }
        if (!local.isEmpty()) throw new IOException("Missing ZIP entry");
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

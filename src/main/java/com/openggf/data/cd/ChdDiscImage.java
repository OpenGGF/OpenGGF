package com.openggf.data.cd;

import com.openggf.platform.HexBytes;
import com.openggf.data.cd.chd.ChdFormatException;
import com.openggf.data.cd.chd.ChdHunkDecoder;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Read-only, positional access to a CD-ROM CHD (MAME "Compressed Hunks of Data", version 5), presented with
 * the same geometry as the BINARY CUE set it was made from. The container is untrusted input: every size and
 * offset is bounded before allocation or reading, and nothing is read past the end of the file.
 *
 * <p>Format, from MAME's {@code chd.cpp}/{@code cdrom.cpp}/{@code chdcodec.cpp} and libchdr (BSD-3-Clause):
 * a 124-byte big-endian header; a hunk map (uncompressed four-byte entries, or the v5 Huffman-coded map
 * whose decoded twelve-byte entries are checked by CRC-16); a metadata chain whose {@code CHT2}/{@code CHTR}
 * entries describe each track. Each CD frame occupies a 2448-byte unit: 2352 sector bytes then 96 subcode
 * bytes. Audio samples are stored big-endian and are returned here byte-swapped to the Red Book
 * little-endian order a BINARY file holds. Each track's frames start on a four-frame boundary
 * (MAME's {@code CD_TRACK_PADDING}); the padding frames belong to no track. A pregap whose {@code PGTYPE}
 * carries the {@code V} prefix is stored ahead of the track's INDEX 01, like a CUE {@code INDEX 00} gap;
 * one without it has no stored frames, like a CUE {@code PREGAP}.
 *
 * <p>Supported compressors: {@code cdzl} (deflate), {@code cdlz} (LZMA), {@code cdfl} (FLAC) and
 * {@code cdzs} (Zstandard), plus uncompressed CHDs. Delta CHDs that need a parent, versions other than 5,
 * non-CD CHDs, MODE2 and GD-ROM tracks, and other codecs are refused by name. Hunk CRC-16s are verified on
 * every decode; the header's overall SHA-1 is checked against the raw-data SHA-1 and the metadata at open,
 * and {@link #verifyDataSha1()} checks the raw-data SHA-1 against every decoded hunk. chdman writes neither
 * digest nor hunk CRCs into an uncompressed CHD, so such a file is checked only by its content identity.
 *
 * @see <a href="https://github.com/mamedev/mame/blob/master/src/lib/util/chd.cpp">MAME chd.cpp</a>
 * @see <a href="https://github.com/rtissera/libchdr">libchdr</a>
 */
public final class ChdDiscImage implements DiscImage {
    static final byte[] TAG = "MComprHD".getBytes(StandardCharsets.US_ASCII);
    private static final int HEADER_BYTES = 124;
    private static final int FRAME_BYTES = ChdHunkDecoder.FRAME_BYTES;
    private static final int TRACK_PADDING = 4;
    private static final int MAX_FRAMES = 450_000;
    private static final int MAX_HUNK_FRAMES = 256;
    private static final int MAX_METADATA_ENTRIES = 1024;
    private static final int MAX_METADATA_BYTES = 4096;
    private static final int CACHED_HUNKS = 8;
    /** Hunks decoded together by one multi-hunk read: about 1.2 MB of reused scratch for CD hunks. */
    private static final int BATCH_HUNKS = 64;
    private static final int TAG_CHT2 = tag("CHT2");
    private static final int TAG_CHTR = tag("CHTR");
    private static final int TAG_CHCD = tag("CHCD");
    private static final int TAG_CHGT = tag("CHGT");
    private static final int TAG_CHGD = tag("CHGD");
    private static final int TAG_DVD = tag("DVD ");
    private static final int MDFLAGS_CHECKSUM = 0x01;
    private static final Pattern CHT2 = Pattern.compile("TRACK:(\\d{1,2}) TYPE:(\\S+) SUBTYPE:(\\S+) FRAMES:(\\d{1,7})"
            + " PREGAP:(\\d{1,7}) PGTYPE:(\\S+) PGSUB:(\\S+) POSTGAP:(\\d{1,7})");
    private static final Pattern CHTR = Pattern.compile("TRACK:(\\d{1,2}) TYPE:(\\S+) SUBTYPE:(\\S+) FRAMES:(\\d{1,7})");

    private record Stamp(long size, FileTime modified, Object key) {
        static Stamp read(Path path) throws IOException {
            BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
            if (!attributes.isRegularFile()) {
                throw new IOException("Disc input is not a regular file: " + path.getFileName());
            }
            return new Stamp(attributes.size(), attributes.lastModifiedTime(), attributes.fileKey());
        }
    }

    private record TrackSpec(int number, DiscTrack.Mode mode, long frames, long pregap, boolean pregapStored) { }

    private final Path path;
    private final String name;
    private final Stamp stamp;
    private final FileChannel channel;
    private final ChdHunkDecoder decoder;
    private final byte[] rawSha1;
    private final byte[] overallSha1;
    private final byte[] descriptorBytes;
    private final List<DiscTrack> tracks;
    private final long[] storedStartByTrack;
    private final List<SourceFile> sourceFiles;
    /**
     * Recently decoded hunks in access order, at most {@link #CACHED_HUNKS}. A full cache hands its
     * least recently used buffer to the next decode, so streaming (CDDA refills, identity hashing)
     * allocates no hunk buffers once the cache is warm.
     */
    private final Map<Integer, byte[]> cache = new LinkedHashMap<>(16, 0.75f, true);
    /** Bounded scratch for multi-hunk reads, decoded in parallel and copied out before reuse. */
    private byte[][] batch;
    private boolean closed;

    private ChdDiscImage(Path path, Stamp stamp, FileChannel channel, ChdHunkDecoder decoder, byte[] rawSha1,
                         byte[] overallSha1, byte[] descriptorBytes, List<DiscTrack> tracks,
                         long[] storedStartByTrack) {
        this.path = path;
        this.name = path.getFileName().toString();
        this.stamp = stamp;
        this.channel = channel;
        this.decoder = decoder;
        this.rawSha1 = rawSha1;
        this.overallSha1 = overallSha1;
        this.descriptorBytes = descriptorBytes;
        this.tracks = List.copyOf(tracks);
        this.storedStartByTrack = storedStartByTrack;
        this.sourceFiles = List.of(new SourceFile());
    }

    /** Opens and validates a CD-ROM CHD; refuses every form this reader does not support, by name. */
    public static ChdDiscImage open(Path chd) throws IOException {
        Objects.requireNonNull(chd);
        Path path = chd.toRealPath();
        Stamp stamp = Stamp.read(path);
        FileChannel channel = FileChannel.open(path, StandardOpenOption.READ);
        try {
            ChdDiscImage image = parse(path, stamp, channel);
            if (!stamp.equals(Stamp.read(path)) || channel.size() != stamp.size()) {
                throw new IOException("CHD changed while opening");
            }
            return image;
        } catch (IOException | RuntimeException failure) {
            try {
                channel.close();
            } catch (IOException closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            if (failure instanceof ArithmeticException) {
                throw new ChdFormatException("CHD geometry overflow", failure);
            }
            throw failure;
        }
    }

    private static ChdDiscImage parse(Path path, Stamp stamp, FileChannel channel) throws IOException {
        long fileSize = stamp.size();
        if (fileSize < 16) {
            throw new ChdFormatException("CHD header is truncated");
        }
        ByteBuffer prefix = ByteBuffer.wrap(read(channel, fileSize, 0, 16));
        byte[] tag = new byte[8];
        prefix.get(tag);
        if (!Arrays.equals(tag, TAG)) {
            throw new ChdFormatException("Not a CHD file");
        }
        long headerLength = Integer.toUnsignedLong(prefix.getInt());
        long version = Integer.toUnsignedLong(prefix.getInt());
        if (version != 5) {
            throw new ChdFormatException("CHD version " + version + " is not supported; convert it to version 5 with "
                    + "chdman (chdman copy)");
        }
        if (headerLength != HEADER_BYTES || fileSize < HEADER_BYTES) {
            throw new ChdFormatException("CHD v5 header is truncated or has the wrong length");
        }
        ByteBuffer header = ByteBuffer.wrap(read(channel, fileSize, 0, HEADER_BYTES));
        header.position(16);
        int[] compressors = new int[4];
        for (int i = 0; i < 4; i++) {
            compressors[i] = header.getInt();
        }
        long logicalBytes = header.getLong();
        long mapOffset = header.getLong();
        long metaOffset = header.getLong();
        long hunkBytes = Integer.toUnsignedLong(header.getInt());
        long unitBytes = Integer.toUnsignedLong(header.getInt());
        byte[] rawSha1 = new byte[20];
        byte[] sha1 = new byte[20];
        byte[] parentSha1 = new byte[20];
        header.get(rawSha1);
        header.get(sha1);
        header.get(parentSha1);
        if (!allZero(parentSha1)) {
            throw new ChdFormatException("This CHD is a delta of a parent CHD, which is not supported; "
                    + "make a standalone CHD with chdman");
        }
        if (unitBytes != FRAME_BYTES || hunkBytes == 0 || hunkBytes % FRAME_BYTES != 0
                || hunkBytes > (long) FRAME_BYTES * MAX_HUNK_FRAMES) {
            throw new ChdFormatException("Not a CD-ROM CHD (unit " + unitBytes + " bytes, hunk " + hunkBytes + " bytes)");
        }
        if (logicalBytes <= 0 || logicalBytes % FRAME_BYTES != 0
                || logicalBytes > (long) FRAME_BYTES * (MAX_FRAMES + 99L * TRACK_PADDING)) {
            throw new ChdFormatException("CHD logical size is not a CD's");
        }
        long hunkCount = (logicalBytes + hunkBytes - 1) / hunkBytes;
        Metadata metadata = readMetadata(channel, fileSize, metaOffset);
        // chdman writes no digests into an uncompressed CHD (both all zero); there is nothing to check.
        boolean digests = !allZero(rawSha1) || !allZero(sha1);
        if (digests && !Arrays.equals(sha1, metadata.overallSha1(rawSha1))) {
            throw new ChdFormatException("CHD header SHA-1 does not match its raw-data SHA-1 and metadata");
        }
        List<TrackSpec> specs = metadata.tracks();
        long[] storedStart = new long[specs.size()];
        List<DiscTrack> tracks = new ArrayList<>();
        long chdFrame = 0;
        long nextDiscFrame = 0;
        for (int i = 0; i < specs.size(); i++) {
            TrackSpec spec = specs.get(i);
            long stored = spec.pregapStored() ? spec.pregap() : 0;
            long synthetic = spec.pregapStored() ? 0 : spec.pregap();
            long programFrames = spec.frames() - stored;
            if (programFrames <= 0) {
                throw new ChdFormatException("CHD track " + spec.number() + " has no program frames");
            }
            storedStart[i] = chdFrame;
            long discStart = i == 0 ? 0 : Math.addExact(nextDiscFrame, Math.addExact(synthetic, stored));
            tracks.add(new DiscTrack(spec.number(), spec.mode(), path.getFileName().toString(),
                    stored > 0 ? OptionalLong.of(0) : OptionalLong.empty(), stored, synthetic, programFrames, discStart));
            nextDiscFrame = Math.addExact(discStart, programFrames);
            long padded = Math.multiplyExact((spec.frames() + TRACK_PADDING - 1) / TRACK_PADDING, (long) TRACK_PADDING);
            chdFrame = Math.addExact(chdFrame, padded);
        }
        if (Math.multiplyExact(chdFrame, (long) FRAME_BYTES) > logicalBytes) {
            throw new ChdFormatException("CHD tracks extend past its logical size");
        }
        ChdHunkDecoder decoder = ChdHunkDecoder.open(channel, fileSize, compressors, (int) hunkBytes,
                (int) hunkCount, logicalBytes, mapOffset);
        return new ChdDiscImage(path, stamp, channel, decoder, rawSha1, sha1, metadata.descriptor(), tracks,
                storedStart);
    }

    private record Metadata(List<TrackSpec> tracks, byte[] descriptor, List<byte[]> checksummed) {
        byte[] overallSha1(byte[] rawSha1) {
            MessageDigest digest = sha1();
            digest.update(rawSha1);
            List<byte[]> sorted = new ArrayList<>(checksummed);
            sorted.sort(Arrays::compareUnsigned);
            for (byte[] entry : sorted) {
                digest.update(entry);
            }
            return digest.digest();
        }
    }

    private static Metadata readMetadata(FileChannel channel, long fileSize, long offset) throws IOException {
        List<TrackSpec> specs = new ArrayList<>();
        List<byte[]> checksummed = new ArrayList<>();
        java.io.ByteArrayOutputStream descriptor = new java.io.ByteArrayOutputStream();
        boolean legacy = false;
        boolean gd = false;
        int entries = 0;
        while (offset != 0) {
            if (++entries > MAX_METADATA_ENTRIES) {
                throw new ChdFormatException("CHD metadata chain is too long");
            }
            if (offset < HEADER_BYTES || offset > fileSize - 16) {
                throw new ChdFormatException("CHD metadata entry lies outside the file");
            }
            ByteBuffer header = ByteBuffer.wrap(read(channel, fileSize, offset, 16));
            int tag = header.getInt();
            int flagsAndLength = header.getInt();
            int flags = flagsAndLength >>> 24;
            int length = flagsAndLength & 0xFFFFFF;
            long next = header.getLong();
            if (length > MAX_METADATA_BYTES && (tag == TAG_CHT2 || tag == TAG_CHTR)) {
                throw new ChdFormatException("CHD track metadata entry is too large");
            }
            if (length > fileSize - offset - 16) {
                throw new ChdFormatException("CHD metadata entry runs past the end of the file");
            }
            boolean track = tag == TAG_CHT2 || tag == TAG_CHTR;
            byte[] data = null;
            if (track || (flags & MDFLAGS_CHECKSUM) != 0) {
                if (length > 16 * 1024 * 1024) {
                    throw new ChdFormatException("CHD metadata entry is too large");
                }
                data = read(channel, fileSize, offset + 16, length);
            }
            if ((flags & MDFLAGS_CHECKSUM) != 0) {
                byte[] entry = new byte[24];
                ByteBuffer.wrap(entry).putInt(tag).put(sha1().digest(data));
                checksummed.add(entry);
            }
            if (track) {
                specs.add(trackSpec(tag, data));
                descriptor.write(ByteBuffer.allocate(4).putInt(tag).array());
                descriptor.write(data);
            }
            legacy |= tag == TAG_CHCD;
            gd |= tag == TAG_CHGT || tag == TAG_CHGD;
            if (next != 0 && next <= offset) {
                throw new ChdFormatException("CHD metadata chain does not move forward");
            }
            offset = next;
        }
        if (gd) {
            throw new ChdFormatException("GD-ROM CHDs are not supported; Sonic CD is a Sega CD disc");
        }
        if (specs.isEmpty()) {
            throw new ChdFormatException(legacy ? "CHD uses the legacy binary CD metadata; convert it with chdman"
                    : "Not a CD-ROM CHD (no CD track metadata)");
        }
        specs.sort(Comparator.comparingInt(TrackSpec::number));
        for (int i = 0; i < specs.size(); i++) {
            if (specs.get(i).number() != i + 1) {
                throw new ChdFormatException("CHD track metadata is not numbered 1 to " + specs.size());
            }
        }
        if (specs.size() > 99) {
            throw new ChdFormatException("CHD has more than 99 tracks");
        }
        long total = 0;
        for (TrackSpec spec : specs) {
            total = Math.addExact(total, spec.frames());
        }
        if (total > MAX_FRAMES) {
            throw new ChdFormatException("CHD tracks exceed a CD's length");
        }
        return new Metadata(specs, descriptor.toByteArray(), checksummed);
    }

    private static TrackSpec trackSpec(int tag, byte[] data) throws ChdFormatException {
        int length = data.length;
        while (length > 0 && data[length - 1] == 0) {
            length--;
        }
        String text = new String(data, 0, length, StandardCharsets.US_ASCII);
        Matcher matcher = (tag == TAG_CHT2 ? CHT2 : CHTR).matcher(text);
        if (!matcher.matches()) {
            throw new ChdFormatException("Malformed CHD track metadata: " + text.substring(0, Math.min(80, text.length())));
        }
        int number = Integer.parseInt(matcher.group(1));
        DiscTrack.Mode mode = mode(matcher.group(2), number);
        String subtype = matcher.group(3);
        if (!subtype.equals("NONE") && !subtype.equals("RW") && !subtype.equals("RW_RAW")) {
            throw new ChdFormatException("CHD track " + number + " has unsupported subcode type " + subtype);
        }
        long frames = Long.parseLong(matcher.group(4));
        long pregap = 0;
        boolean stored = false;
        if (tag == TAG_CHT2) {
            pregap = Long.parseLong(matcher.group(5));
            String pregapType = matcher.group(6);
            stored = pregapType.startsWith("V");
            if (Long.parseLong(matcher.group(8)) != 0) {
                throw new ChdFormatException("CHD track " + number + " has a postgap, which is not supported");
            }
            if (stored && pregap > 0 && mode(pregapType.substring(1), number) != mode) {
                throw new ChdFormatException("CHD track " + number + " stores a pregap of another mode");
            }
            if (pregap > frames && stored) {
                throw new ChdFormatException("CHD track " + number + " pregap exceeds its frames");
            }
        }
        if (number < 1 || frames <= 0 || frames > MAX_FRAMES || pregap > MAX_FRAMES) {
            throw new ChdFormatException("CHD track " + number + " has invalid geometry");
        }
        return new TrackSpec(number, mode, frames, pregap, stored);
    }

    private static DiscTrack.Mode mode(String type, int number) throws ChdFormatException {
        return switch (type) {
            case "AUDIO" -> DiscTrack.Mode.AUDIO;
            case "MODE1_RAW", "MODE1/2352" -> DiscTrack.Mode.MODE1_2352;
            case "MODE1", "MODE1/2048" -> DiscTrack.Mode.MODE1_2048;
            default -> throw new ChdFormatException("CHD track " + number + " type " + type + " is not supported");
        };
    }

    private static int tag(String text) {
        return ByteBuffer.wrap(text.getBytes(StandardCharsets.US_ASCII)).getInt();
    }

    private static boolean allZero(byte[] bytes) {
        for (byte b : bytes) {
            if (b != 0) {
                return false;
            }
        }
        return true;
    }

    static byte[] read(FileChannel channel, long fileSize, long position, int length) throws IOException {
        if (position < 0 || length < 0 || position > fileSize || length > fileSize - position) {
            throw new ChdFormatException("CHD read lies outside the file");
        }
        ByteBuffer buffer = ByteBuffer.allocate(length);
        while (buffer.hasRemaining()) {
            int count = channel.read(buffer, position + buffer.position());
            if (count <= 0) {
                throw new IOException("Truncated or unreadable CHD file");
            }
        }
        return buffer.array();
    }

    private static MessageDigest sha1() {
        try {
            return MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("JVM has no SHA-1", exception);
        }
    }

    /** The header's overall SHA-1 (raw data plus checksummed metadata), checked at open; zeros when absent. */
    public String overallSha1Hex() {
        return HexBytes.format(overallSha1);
    }

    /** Whether every hunk this CHD decodes is checked against its CRC-16 (a compressed CHD's map). */
    public boolean hunksChecksummed() {
        return decoder.checksummed();
    }

    /** Unverified raw-data SHA-1 declared by the CHD v5 header. */
    public String rawDataSha1Hex() {
        return HexBytes.format(rawSha1);
    }

    @Override
    public List<DiscTrack> tracks() {
        return tracks;
    }

    @Override
    public DiscTrack track(int number) {
        return tracks.get(trackIndex(number));
    }

    private int trackIndex(int number) {
        int index = number - 1;
        if (index < 0 || index >= tracks.size()) {
            throw new IllegalArgumentException("No track " + number);
        }
        return index;
    }

    @Override
    public synchronized Path descriptorPath() throws IOException {
        checkOpen();
        return path;
    }

    @Override
    public synchronized byte[] readDescriptorBytes() throws IOException {
        checkOpen();
        return descriptorBytes.clone();
    }

    @Override
    public synchronized void requireDescriptor(Path descriptor) throws IOException {
        checkOpen();
        if (!path.equals(Objects.requireNonNull(descriptor).toRealPath())) {
            throw new IOException("CHD does not match the open disc owner");
        }
    }

    @Override
    public synchronized List<SourceFile> sourceFiles() throws IOException {
        checkOpen();
        return sourceFiles;
    }

    /** The CHD file itself, read through the retained handle. */
    public final class SourceFile implements DiscImage.SourceFile {
        private SourceFile() { }

        @Override public Path path() { return path; }
        @Override public long bytes() { return stamp.size(); }

        @Override
        public byte[] read(long offset, int length) throws IOException {
            synchronized (ChdDiscImage.this) {
                CueDiscImage.checkRange(offset, length, bytes());
                checkOpen();
                byte[] result = ChdDiscImage.read(channel, stamp.size(), offset, length);
                checkOpen();
                return result;
            }
        }

        @Override
        public void readInto(long offset, byte[] target, int targetOffset, int length) throws IOException {
            synchronized (ChdDiscImage.this) {
                CueDiscImage.checkRange(offset, length, bytes());
                Objects.checkFromIndexSize(targetOffset, length, target.length);
                checkOpen();
                ByteBuffer buffer = ByteBuffer.wrap(target, targetOffset, length);
                while (buffer.hasRemaining()) {
                    int count = channel.read(buffer, offset + (buffer.position() - targetOffset));
                    if (count <= 0) {
                        throw new IOException("Truncated or unreadable CHD file");
                    }
                }
                checkOpen();
            }
        }
    }

    @Override
    public synchronized byte[] readMode1Bytes(int number, long byteOffset, int length) throws IOException {
        DiscTrack track = track(number);
        if (!track.mode().isMode1()) {
            throw new IllegalArgumentException("Track is not MODE1");
        }
        CueDiscImage.checkRange(byteOffset, length, track.userDataBytes());
        checkOpen();
        byte[] result = new byte[length];
        if (length > 0) {
            long start = storedFrame(number, track, byteOffset / 2048);
            int skip = (int) (byteOffset % 2048);
            int sectors = (skip + length + 2047) / 2048;
            int dataOffset = track.mode().userDataOffset();
            boolean raw = track.mode() == DiscTrack.Mode.MODE1_2352;
            readStoredFrames(start, sectors, (data, within, count, first) -> {
                // Only the first sector can start partway through its user data.
                int inSector = first == 0 ? skip : 0;
                int copied = Math.max(0, first * 2048 - skip);
                for (int i = 0; i < count; i++, within += FRAME_BYTES) {
                    if (raw) {
                        validateMode1(data, within);
                    }
                    int bytes = Math.min(length - copied, 2048 - inSector);
                    System.arraycopy(data, within + dataOffset + inSector, result, copied, bytes);
                    copied += bytes;
                    inSector = 0;
                }
            });
        }
        checkOpen();
        return result;
    }

    @Override
    public synchronized byte[] readAudioFrames(int number, long firstFrame, int frameCount) throws IOException {
        if (track(number).mode() != DiscTrack.Mode.AUDIO) {
            throw new IllegalArgumentException("Track is not AUDIO");
        }
        return readRawFrames(number, firstFrame, frameCount);
    }

    @Override
    public synchronized byte[] readRawFrames(int number, long firstFrame, int frameCount) throws IOException {
        DiscTrack track = track(number);
        int frameBytes = track.mode().frameBytes();
        if (frameCount < 0 || frameCount > MAX_READ_BYTES / frameBytes
                || firstFrame < -track.pregapFrames() || firstFrame > track.programFrames()
                || frameCount > track.programFrames() - firstFrame) {
            throw new IllegalArgumentException("Frame range outside track or read limit");
        }
        checkOpen();
        byte[] result = new byte[frameCount * frameBytes];
        rawFramesInto(number, track, firstFrame, frameCount, result, 0);
        checkOpen();
        return result;
    }

    @Override
    public synchronized void readRawFramesInto(int number, long firstFrame, int frameCount, byte[] dest,
                                               int destOffset) throws IOException {
        DiscTrack track = track(number);
        int frameBytes = track.mode().frameBytes();
        if (frameCount < 0 || frameCount > MAX_READ_BYTES / frameBytes
                || firstFrame < -track.pregapFrames() || firstFrame > track.programFrames()
                || frameCount > track.programFrames() - firstFrame) {
            throw new IllegalArgumentException("Frame range outside track or read limit");
        }
        Objects.checkFromIndexSize(destOffset, frameCount * frameBytes, dest.length);
        checkOpen();
        rawFramesInto(number, track, firstFrame, frameCount, dest, destOffset);
        checkOpen();
    }

    private void rawFramesInto(int number, DiscTrack track, long firstFrame, int frameCount, byte[] dest,
                               int destOffset) throws IOException {
        int frameBytes = track.mode().frameBytes();
        long storedStart = -track.filePregapFrames();
        int syntheticFrames = firstFrame < storedStart ? (int) Math.min(frameCount, storedStart - firstFrame) : 0;
        if (syntheticFrames > 0 && track.mode() != DiscTrack.Mode.AUDIO) {
            throw new IOException("Synthetic MODE1 raw frames have no stored representation");
        }
        // Synthetic pregap frames are silence.
        Arrays.fill(dest, destOffset, destOffset + syntheticFrames * frameBytes, (byte) 0);
        int remaining = frameCount - syntheticFrames;
        if (remaining > 0) {
            framesInto(number, track, firstFrame + syntheticFrames, remaining, dest,
                    destOffset + syntheticFrames * frameBytes);
        }
    }

    private long storedFrame(int number, DiscTrack track, long frame) {
        return Math.addExact(storedStartByTrack[trackIndex(number)], Math.addExact(track.filePregapFrames(), frame));
    }

    /** Stored frames from INDEX01-relative first, data bytes only, audio swapped to little-endian. */
    private void framesInto(int number, DiscTrack track, long first, int count, byte[] dest, int destOffset)
            throws IOException {
        int frameBytes = track.mode().frameBytes();
        boolean audio = track.mode() == DiscTrack.Mode.AUDIO;
        readStoredFrames(storedFrame(number, track, first), count, (data, within, frames, offset) ->
                copyFrames(data, within, frames, frameBytes, audio, dest, destOffset + offset * frameBytes));
    }

    @FunctionalInterface
    private interface FrameCopy {
        /** Copy a contiguous part of one hunk. The destination offset counts frames, not bytes. */
        void copy(byte[] data, int byteOffset, int frames, int frameOffset) throws IOException;
    }

    /** Decode missing hunks together, then copy their requested frames in disc order before cache reuse. */
    private void readStoredFrames(long chdFrame, int count, FrameCopy copy) throws IOException {
        int hunkFrames = decoder.hunkBytes() / FRAME_BYTES;
        int firstHunk = Math.toIntExact(chdFrame / hunkFrames);
        int lastHunk = Math.toIntExact((chdFrame + count - 1) / hunkFrames);
        int within = (int) (chdFrame % hunkFrames) * FRAME_BYTES;
        if (firstHunk == lastHunk) {
            copy.copy(hunk(firstHunk), within, count, 0);
            return;
        }
        int copied = 0;
        int hunkBytes = decoder.hunkBytes();
        byte[][] scratch = batch(Math.min(BATCH_HUNKS, lastHunk - firstHunk + 1));
        int[] missing = new int[scratch.length];
        byte[][] data = new byte[scratch.length][];
        for (int batchFirst = firstHunk; batchFirst <= lastHunk; batchFirst += scratch.length) {
            int size = Math.min(scratch.length, lastHunk - batchFirst + 1);
            int missingCount = 0;
            for (int i = 0; i < size; i++) {
                data[i] = cache.get(batchFirst + i);
                if (data[i] == null) {
                    data[i] = scratch[missingCount];
                    missing[missingCount++] = batchFirst + i;
                }
            }
            if (missingCount > 0) {
                decoder.readManyInto(missing, missingCount, scratch);
            }
            for (int i = 0; i < size; i++) {
                int frames = Math.min(count, (hunkBytes - within) / FRAME_BYTES);
                copy.copy(data[i], within, frames, copied);
                copied += frames;
                count -= frames;
                within = 0;
            }
            // Keep the most recently decoded hunks for the next sequential read.
            for (int i = Math.max(0, missingCount - CACHED_HUNKS); i < missingCount; i++) {
                byte[] slot = cacheSlot();
                System.arraycopy(scratch[i], 0, slot, 0, hunkBytes);
                cache.put(missing[i], slot);
            }
            Arrays.fill(data, null);
        }
    }

    private static void copyFrames(byte[] data, int within, int count, int frameBytes, boolean audio,
                                   byte[] dest, int destOffset) {
        for (int i = 0; i < count; i++, within += FRAME_BYTES, destOffset += frameBytes) {
            if (audio) {
                for (int b = 0; b < frameBytes; b += 2) {
                    dest[destOffset + b] = data[within + b + 1];
                    dest[destOffset + b + 1] = data[within + b];
                }
            } else {
                System.arraycopy(data, within, dest, destOffset, frameBytes);
            }
        }
    }

    /** One decoded hunk, valid until the next hunk is decoded into the cache. */
    private byte[] hunk(int index) throws IOException {
        byte[] data = cache.get(index);
        if (data == null) {
            // A failed decode leaves the evicted slot out of the cache.
            data = cacheSlot();
            decoder.readInto(index, data);
            cache.put(index, data);
        }
        return data;
    }

    /** A buffer for a new cache entry: the least recently used entry's once the cache is full. */
    private byte[] cacheSlot() {
        if (cache.size() < CACHED_HUNKS) {
            return new byte[decoder.hunkBytes()];
        }
        Iterator<byte[]> eldest = cache.values().iterator();
        byte[] slot = eldest.next();
        eldest.remove();
        return slot;
    }

    /** The multi-hunk scratch, grown to at least {@code size} buffers and bounded by {@link #BATCH_HUNKS}. */
    private byte[][] batch(int size) {
        if (batch == null || batch.length < size) {
            byte[][] grown = new byte[size][];
            int kept = batch == null ? 0 : batch.length;
            if (kept > 0) {
                System.arraycopy(batch, 0, grown, 0, kept);
            }
            for (int i = kept; i < size; i++) {
                grown[i] = new byte[decoder.hunkBytes()];
            }
            batch = grown;
        }
        return batch;
    }

    /**
     * Decodes every hunk and compares the SHA-1 of the logical data with the header's raw-data SHA-1.
     * Returns false, checking nothing, for a CHD that carries no digests (chdman's uncompressed form).
     */
    public synchronized boolean verifyDataSha1() throws IOException {
        checkOpen();
        if (allZero(rawSha1)) {
            return false;
        }
        MessageDigest digest = sha1();
        long logical = decoder.logicalBytes();
        // Decode through one bounded, reused batch: the whole image streams through a few MB.
        byte[][] scratch = batch(BATCH_HUNKS);
        int[] indices = new int[scratch.length];
        for (int first = 0; first < decoder.hunkCount(); first += scratch.length) {
            int size = Math.min(scratch.length, decoder.hunkCount() - first);
            for (int i = 0; i < size; i++) {
                indices[i] = first + i;
            }
            decoder.readManyInto(indices, size, scratch);
            for (int i = 0; i < size; i++) {
                long remaining = logical - (long) indices[i] * decoder.hunkBytes();
                digest.update(scratch[i], 0, (int) Math.min(decoder.hunkBytes(), remaining));
            }
        }
        if (!Arrays.equals(digest.digest(), rawSha1)) {
            throw new ChdFormatException("CHD raw-data SHA-1 mismatch");
        }
        checkOpen();
        return true;
    }

    /** The compressor tags this CHD declares, e.g. {@code [cdlz, cdzl, cdfl]}; empty when uncompressed. */
    public List<String> compressors() {
        return decoder.compressorNames();
    }

    @Override
    public synchronized void checkTrack(int number) throws IOException {
        trackIndex(number);
        checkOpen();
    }

    private void checkOpen() throws IOException {
        if (closed || !channel.isOpen()) {
            throw new IOException("Disc image is closed");
        }
        // The path stamp covers size, modification time and identity in one metadata read.
        // Where the provider supplies no file key, also check the size of the retained handle.
        if (!stamp.equals(Stamp.read(path)) || (stamp.key() == null && channel.size() != stamp.size())) {
            throw new IOException("Disc input changed since open: " + name);
        }
    }

    private static void validateMode1(byte[] sector, int offset) throws IOException {
        if (sector[offset] != 0 || sector[offset + 11] != 0 || sector[offset + 15] != 1) {
            throw new IOException("Invalid MODE1/2352 sector header");
        }
        for (int i = 1; i <= 10; i++) {
            if (sector[offset + i] != (byte) 0xff) {
                throw new IOException("Invalid MODE1/2352 sync pattern");
            }
        }
    }

    @Override
    public synchronized void close() throws IOException {
        if (closed) {
            return;
        }
        closed = true;
        cache.clear();
        batch = null;
        decoder.close();
        channel.close();
    }
}

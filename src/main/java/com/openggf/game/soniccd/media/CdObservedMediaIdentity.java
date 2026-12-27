package com.openggf.game.soniccd.media;

import com.openggf.game.internal.MediaCheckProgress;
import com.openggf.platform.HexBytes;
import com.openggf.data.cd.DiscImage;
import com.openggf.data.cd.DiscTrack;
import com.openggf.data.cd.chd.ChdFormatException;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * Frozen observations of all supplied tracks, not an authenticity certificate.
 * scd-cue-layout-content-v1 hashes track number, stored mode, disc INDEX01, program,
 * stored-gap and synthetic-gap lengths, then the SHA-256 of stored gap+program frames.
 * Fields use big-endian DataOutput widths, the mode uses writeUTF, and the digest is 32 raw bytes.
 * File names, file grouping, file-relative indexes, CATALOG and CUE text are excluded.
 * Raw/cooked MODE1 and stored/synthetic gaps remain distinct. No physical-TOC equivalence is claimed.
 * An optional original container is caller-supplied provenance, not proof that it produced these files.
 * The definition is container-independent: a CHD whose tracks decode to the same stored frames, gaps and
 * layout as a BIN/CUE set yields the same normalized digest. {@code cue} records the parsed layout bytes
 * (the CUE text, or a CHD's track metadata) and {@code binaryFiles} the stored files (BINs, or the CHD);
 * neither enters the normalized digest.
 */
public record CdObservedMediaIdentity(String definition, String normalizedSha256, FileHash cue,
                                       List<FileHash> binaryFiles, Optional<FileHash> originalContainer,
                                       List<TrackContent> tracks) {
    public static final String DEFINITION = "scd-cue-layout-content-v1";
    private static final int HASH_FRAMES = 1024;
    private static final Logger LOGGER = Logger.getLogger(CdObservedMediaIdentity.class.getName());

    public record FileHash(String path, long bytes, String sha256) { }
    public record TrackContent(int number, DiscTrack.Mode mode, long discIndex01Frame,
                               long programFrames, long storedPregapFrames, long syntheticPregapFrames,
                               String storedFramesSha256) { }

    public CdObservedMediaIdentity {
        binaryFiles = List.copyOf(binaryFiles);
        tracks = List.copyOf(tracks);
    }

    public static CdObservedMediaIdentity capture(DiscImage disc, Path descriptor,
                                                  Optional<Path> originalContainer) throws IOException {
        disc.requireDescriptor(descriptor);
        return capture(disc, originalContainer);
    }

    /** Observes only the layout bytes and stored-file handles already bound to this disc owner. */
    public static CdObservedMediaIdentity capture(DiscImage disc,
                                                  Optional<Path> originalContainer) throws IOException {
        return capture(disc, originalContainer, MediaCheckProgress.NONE);
    }

    /**
     * {@link #capture(DiscImage, Optional)} that also reports how far it has come. The listener only
     * hears: what is read, the digests and every refusal are the same with or without it.
     */
    public static CdObservedMediaIdentity capture(DiscImage disc, Optional<Path> originalContainer,
                                                  MediaCheckProgress progress) throws IOException {
        checkAll(disc);
        Work work = new Work(disc, originalContainer, java.util.Objects.requireNonNull(progress, "progress"));
        byte[] cueBytes = disc.readDescriptorBytes();
        FileHash cueHash = new FileHash(disc.descriptorPath().toString(), cueBytes.length, hex(sha256().digest(cueBytes)));
        List<FileHash> sources = new ArrayList<>();
        // One reused chunk buffer: the whole image streams through it rather than through a fresh
        // allocation per chunk.
        byte[] chunk = new byte[128 * 1024];
        for (DiscImage.SourceFile source : disc.sourceFiles()) {
            MessageDigest digest = sha256();
            long offset = 0;
            while (offset < source.bytes()) {
                int count = (int) Math.min(chunk.length, source.bytes() - offset);
                source.readInto(offset, chunk, 0, count);
                digest.update(chunk, 0, count);
                offset += count;
                work.stored(count);
            }
            sources.add(new FileHash(source.path().toString(), offset, hex(digest.digest())));
        }
        Optional<FileHash> container = originalContainer.isPresent()
                ? Optional.of(hashFile(originalContainer.get(), work)) : Optional.empty();
        List<TrackContent> tracks = new ArrayList<>();
        MessageDigest normalized = sha256();
        try (DataOutputStream layout = new DataOutputStream(
                new DigestOutputStream(OutputStream.nullOutputStream(), normalized))) {
            layout.writeUTF(DEFINITION);
            layout.writeInt(disc.tracks().size());
            byte[] frameBuffer = new byte[0];
            for (DiscTrack track : disc.tracks()) {
                MessageDigest content = sha256();
                int frameBytes = track.mode().frameBytes();
                if (frameBuffer.length < HASH_FRAMES * frameBytes) {
                    frameBuffer = new byte[HASH_FRAMES * frameBytes];
                }
                long first = -track.filePregapFrames();
                while (first < track.programFrames()) {
                    int frames = (int) Math.min(HASH_FRAMES, track.programFrames() - first);
                    try {
                        disc.readRawFramesInto(track.number(), first, frames, frameBuffer, 0);
                    } catch (ChdFormatException failure) {
                        // The stored-file pass already hashed this exact handle. Two CHDs of the
                        // same release can contain identical tracks but different compressed bytes.
                        if (sources.size() == 1) {
                            FileHash image = sources.getFirst();
                            LOGGER.warning("Sonic CD track " + track.number() + ", CHD " + image.bytes()
                                    + " bytes, SHA-256 " + image.sha256() + ": " + failure.getMessage());
                        }
                        throw failure;
                    }
                    content.update(frameBuffer, 0, frames * frameBytes);
                    first += frames;
                    work.decoded(disc, track, (long) frames * frameBytes);
                }
                byte[] digest = content.digest();
                tracks.add(new TrackContent(track.number(), track.mode(), track.discIndex01Frame(),
                        track.programFrames(), track.filePregapFrames(), track.syntheticPregapFrames(), hex(digest)));
                layout.writeInt(track.number());
                layout.writeUTF(track.mode().name());
                layout.writeLong(track.discIndex01Frame());
                layout.writeLong(track.programFrames());
                layout.writeLong(track.filePregapFrames());
                layout.writeLong(track.syntheticPregapFrames());
                layout.write(digest);
            }
        }
        checkAll(disc);
        work.finished();
        return new CdObservedMediaIdentity(DEFINITION, hex(normalized.digest()), cueHash,
                sources, container, tracks);
    }

    private static void checkAll(DiscImage disc) throws IOException {
        for (DiscTrack track : disc.tracks()) {
            disc.readRawFrames(track.number(), 0, 0);
        }
    }

    /**
     * The check's two passes as one measure of work: stored bytes read and hashed (the image files and
     * an original container), then every track's frames decoded and hashed. Each byte counts by its
     * measured cost ({@link #CHD_DATA_BYTE_COST}), so the fraction tracks elapsed time.
     */
    private static final class Work {
        private final MediaCheckProgress progress;
        private final double total;
        private double done;
        private double reported;

        Work(DiscImage disc, Optional<Path> originalContainer, MediaCheckProgress progress) throws IOException {
            this.progress = progress;
            double stored = 0;
            for (DiscImage.SourceFile source : disc.sourceFiles()) stored += source.bytes();
            if (originalContainer.isPresent()) stored += Files.size(originalContainer.get());
            double decoded = 0;
            for (DiscTrack track : disc.tracks()) {
                decoded += (double) (track.programFrames() + track.filePregapFrames()) * track.mode().frameBytes()
                        * cost(disc, track);
            }
            total = stored + decoded;
            progress.checked(0);
        }

        void stored(long bytes) { advance(bytes); }

        void decoded(DiscImage disc, DiscTrack track, long bytes) { advance(bytes * cost(disc, track)); }

        private static double cost(DiscImage disc, DiscTrack track) {
            if (!(disc instanceof com.openggf.data.cd.ChdDiscImage)) return 1;
            return track.mode().isMode1() ? CHD_DATA_BYTE_COST : CHD_AUDIO_BYTE_COST;
        }

        private void advance(double units) {
            done += units;
            // Sizes are read before the passes; a file that grows meanwhile is refused later, never shown past the end.
            double next = total <= 0 ? 0 : Math.min(MAX_BEFORE_FINISH, done / total);
            if (next > reported) {
                reported = next;
                progress.checked(next);
            }
        }

        void finished() { progress.checked(1); }
    }

    /**
     * Time to produce and hash one track byte from a CHD over time to read and hash one stored byte,
     * measured on the USA CHD with the file cached: data frames are decompressed and have their ECC
     * rebuilt, audio frames are only decompressed. A CUE's tracks are plain reads of the stored files,
     * costing the same as the first pass. These only pace the meter; nothing verified depends on them.
     */
    static final double CHD_DATA_BYTE_COST = 10;
    static final double CHD_AUDIO_BYTE_COST = 4.3;

    /** Below 1, so only a check that has passed its last step reports the end. */
    private static final double MAX_BEFORE_FINISH = Math.nextDown(1.0);

    private static FileHash hashFile(Path path, Work work) throws IOException {
        Path real = path.toRealPath();
        BasicFileAttributes before = Files.readAttributes(real, BasicFileAttributes.class);
        if (!before.isRegularFile()) {
            throw new IOException("Identity input is not a regular file");
        }
        MessageDigest digest = sha256();
        long size = 0;
        byte[] buffer = new byte[128 * 1024];
        try (var input = Files.newInputStream(real)) {
            int count;
            while ((count = input.read(buffer)) != -1) {
                digest.update(buffer, 0, count);
                size = Math.addExact(size, count);
                work.stored(count);
            }
        }
        BasicFileAttributes after = Files.readAttributes(real, BasicFileAttributes.class);
        if (size != before.size() || size != after.size()
                || !before.lastModifiedTime().equals(after.lastModifiedTime())
                || !java.util.Objects.equals(before.fileKey(), after.fileKey())) {
            throw new IOException("Identity input changed while hashing");
        }
        return new FileHash(real.toString(), size, hex(digest.digest()));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("JVM has no SHA-256", exception);
        }
    }

    private static String hex(byte[] bytes) { return HexBytes.format(bytes); }
}

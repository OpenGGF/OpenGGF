package com.openggf.mods;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.BitSet;

/**
 * Corrects the frame count a Vorbis decoder reports for an Ogg file.
 *
 * <p>Decoders report the last page's timestamp (granule position). That is the length only when
 * timestamps start at zero, and a file cut from a longer recording can start far above it. As in
 * libvorbisfile, the first audio page's timestamp minus the frames that page completes is where the
 * file starts. Packet block sizes give those frames without decoding any audio.
 */
final class OggFrameCount {
    private static final int CAPTURE_PATTERN = 0x5367674f; // "OggS"
    private static final int PAGE_HEADER_BYTES = 27;
    private static final int END_OF_STREAM = 4;
    private static final int MODE_BITS = 41; // Block flag 1, window type 16, transform type 16, mapping 8.
    private static final int MAX_HEADER_BYTES = 1 << 18; // Encoders write a few KiB.

    private int shortBlock;
    private int longBlock;
    private BitSet setup;
    private int modesStart;
    private int modeCount;

    private int previousBlock;
    private long contained;
    private long start = -1;
    private boolean whole;

    private OggFrameCount() { }

    /**
     * Returns the frames in {@code ogg}, never more than {@code declared}. When pages are missing the
     * count still includes their frames, so the decoder ends early and the caller can refuse the file.
     */
    static int correct(byte[] ogg, int declared) {
        OggFrameCount count = new OggFrameCount();
        count.readPages(ogg);
        // A start at or past the end is a bad timestamp, not an offset.
        long frames = count.start > 0 && count.start < declared ? declared - count.start : declared;
        // With every page present, timestamps that still run past the audio were rounded by a muxer.
        return (int) (count.whole ? Math.min(frames, count.contained) : frames);
    }

    private void readPages(byte[] ogg) {
        ByteBuffer in = ByteBuffer.wrap(ogg).order(ByteOrder.LITTLE_ENDIAN);
        ByteArrayOutputStream header = new ByteArrayOutputStream();
        int packet = 0;
        int packetBytes = 0;
        int firstByte = 0;
        int page = 0;
        int sequence = 0;
        boolean consecutive = true;
        long previousTimestamp = 0;
        long previousContained = 0;
        while (page + PAGE_HEADER_BYTES <= ogg.length && in.getInt(page) == CAPTURE_PATTERN) {
            int body = page + PAGE_HEADER_BYTES + (ogg[page + 26] & 0xff);
            if (body > ogg.length) return;
            boolean audioEnded = false;
            int at = body;
            for (int segment = page + PAGE_HEADER_BYTES; segment < body; segment++) {
                int size = ogg[segment] & 0xff;
                if (size > ogg.length - at) return;
                if (packet == 0 || packet == 2) {
                    header.write(ogg, at, size);
                    if (header.size() > MAX_HEADER_BYTES) return;
                } else if (packetBytes == 0 && size > 0) {
                    firstByte = ogg[at];
                }
                at += size;
                packetBytes += size;
                if (size == 255) continue; // The packet goes on in the next segment.

                if (packet == 0 && !readIdentification(header.toByteArray())) return;
                if (packet == 2 && !readModes(header.toByteArray())) return;
                if (packet > 2 && packetBytes > 0) {
                    addBlock(blockSize(firstByte));
                    audioEnded = true;
                }
                packet++;
                packetBytes = 0;
                header.reset();
            }
            consecutive &= in.getInt(page + 18) == sequence++;
            boolean last = (ogg[page + 5] & END_OF_STREAM) != 0;
            long timestamp = in.getLong(page + 6);
            if (audioEnded && timestamp != -1) { // -1 marks a page on which no packet ends.
                timestamp = Math.max(0, timestamp);
                if (start < 0) start = Math.max(0, timestamp - contained);
                // The last timestamp can cut the final block short.
                if (last) contained = previousContained + Math.min(contained - previousContained,
                        Math.max(0, timestamp - previousTimestamp));
                previousTimestamp = timestamp;
                previousContained = contained;
            }
            if (last) {
                whole = consecutive && packetBytes == 0 && at == ogg.length;
                return;
            }
            page = at;
        }
    }

    /** Each block after the first completes the frames between the two block centres. */
    private void addBlock(int block) {
        if (block == 0) return;
        if (previousBlock > 0) contained += (previousBlock + block) / 4;
        previousBlock = block;
    }

    private boolean readIdentification(byte[] packet) {
        if (packet.length < 30 || packet[0] != 1) return false;
        shortBlock = 1 << (packet[28] & 0x0f);
        longBlock = 1 << (packet[28] >> 4 & 0x0f);
        return true;
    }

    /**
     * The modes close the setup header, after codebooks of variable length. Read them back from the
     * framing bit until the six-bit count in front of them agrees, as FFmpeg and liboggz do.
     */
    private boolean readModes(byte[] packet) {
        if (packet.length == 0 || packet[0] != 5) return false;
        setup = BitSet.valueOf(packet); // Vorbis also numbers bits from the lowest of the first byte.
        int framingBit = setup.length() - 1;
        for (int count = 1; count <= 64; count++) {
            int mode = framingBit - count * MODE_BITS;
            if (mode < 6 || setup.nextSetBit(mode + 1) < mode + 33 // Both types are always zero.
                    || setup.get(mode + 39) || setup.get(mode + 40)) break; // At most 64 mappings.
            int declared = 1;
            for (int bit = 0; bit < 6; bit++) if (setup.get(mode - 6 + bit)) declared += 1 << bit;
            if (declared == count) {
                modeCount = count;
                modesStart = mode;
            }
        }
        return modeCount > 0;
    }

    /** The block size an audio packet's first byte selects, or 0 when a decoder would skip it. */
    private int blockSize(int firstByte) {
        int modeBits = Integer.SIZE - Integer.numberOfLeadingZeros(modeCount - 1);
        int mode = firstByte >> 1 & (1 << modeBits) - 1;
        if ((firstByte & 1) != 0 || mode >= modeCount) return 0;
        return setup.get(modesStart + mode * MODE_BITS) ? longBlock : shortBlock;
    }
}

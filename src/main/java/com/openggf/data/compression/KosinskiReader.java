package com.openggf.data.compression;

import com.openggf.data.RomByteReader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.ReadableByteChannel;
import java.nio.channels.SeekableByteChannel;
import java.util.Arrays;

/**
 * A thread-safe, statically callable Java implementation of the Kosinski decompression algorithm.
 */
public class KosinskiReader {

    // Maximum distance encoded by a long match
    private static final int SLIDING_WINDOW_SIZE = 0x2000; // 8192 bytes

    // Maximum decompressed output size (1MB - well above any Mega Drive data)
    private static final int MAX_OUTPUT_SIZE = 0x100000;
    private static final int KOSM_MODULE_SIZE = 0x1000;

    /** Exact consumed and produced spans for one standard Kosinski stream. */
    public record StandardArchiveInfo(int compressedLength, int decompressedLength) {
    }

    /**
     * Inspects one standard Kosinski stream beginning at its descriptor field.
     * Unlike KosM, standard streams carry neither a size header nor alignment.
     */
    public static StandardArchiveInfo inspectStandard(byte[] data, int offset)
            throws IOException {
        ResumableKosinskiDecoder decoder = new ResumableKosinskiDecoder(data, offset);
        while (!decoder.complete()) {
            decoder.step(1);
        }
        return new StandardArchiveInfo(
                decoder.compressedBytesConsumed(), decoder.output().length);
    }

    /** The window begins at the first descriptor and ends at the ROM boundary. */
    static StandardArchiveInfo inspectStandard(KosinskiInspectionWindow input) throws IOException {
        var count = new Output();
        int length = decode(new DescriptorInput(input, 0), count, false);
        return new StandardArchiveInfo(length, count.size);
    }

    /**
     * Decompresses data from the given ReadableByteChannel using the Kosinski algorithm.
     * This method is thread-safe and statically callable.
     *
     * @param inputChannel           The input channel to read compressed data from.
     * @param printDebugInformation  If true, debug information will be printed to standard error.
     * @return The decompressed data as a byte array.
     * @throws IOException If an I/O error occurs while reading from the input channel.
     */
    public static byte[] decompress(ReadableByteChannel inputChannel, boolean printDebugInformation) throws IOException {
        var output = new Output(1024);
        try (var input = new CompressionChannelInput(inputChannel)) {
            decode(new DescriptorInput(position -> input.read(), 0), output, printDebugInformation);
        }
        return Arrays.copyOf(output.bytes, output.size);
    }

    private static int decode(DescriptorInput input, Output output, boolean printDebugInformation)
            throws IOException {
        int start = input.position;
        input.refillDescriptor();

        // Main decompression loop
        while (true) {
            if (input.popDescriptor()) {
                // Literal byte
                int position = input.position - start;

                int value = input.read();

                if (printDebugInformation) {
                    System.err.printf("%X - Literal match: At %X, value %X%n", position, output.size, value);
                }

                if (output.bytes == null) {
                    output.countBytes(0, 1);
                } else {
                    output.write((byte) value);
                }
            } else {
                // Compressed sequence
                int distance;
                int count;

                if (input.popDescriptor()) {
                    // Full match
                    int position = input.position - start;

                    int lowByte = input.read();
                    int highByte = input.read();

                    distance = ((highByte & 0xF8) << 5) | lowByte;
                    // Kos_SeparateRLE sign-extends the encoded 13-bit offset:
                    // zero is -8192, rather than a reference to the write head.
                    distance = SLIDING_WINDOW_SIZE - distance;

                    count = highByte & 0x07;

                    if (count != 0) {
                        count += 2;

                        if (printDebugInformation) {
                            System.err.printf("%X - Full match: At %X, src %X, len %X%n",
                                    position, output.size, output.size - distance, count);
                        }
                    } else {
                        count = input.read() + 1;

                        if (count == 1) {
                            if (printDebugInformation) {
                                System.err.printf("%X - Terminator: At %X, src %X%n",
                                        position, output.size, output.size - distance);
                            }
                            break; // End of data
                        } else if (count == 2) {
                            if (printDebugInformation) {
                                System.err.printf("%X - 0xA000 boundary flag: At %X, src %X%n",
                                        position, output.size, output.size - distance);
                            }
                            continue; // Ignore and continue
                        } else {
                            if (printDebugInformation) {
                                System.err.printf("%X - Extended full match: At %X, src %X, len %X%n",
                                        position, output.size, output.size - distance, count);
                            }
                        }
                    }
                } else {
                    // Inline match
                    count = 2;

                    if (input.popDescriptor()) {
                        count += 2;
                    }
                    if (input.popDescriptor()) {
                        count += 1;
                    }

                    // Kos_RLE .loop2 starts d2 at -1 then replaces its low byte,
                    // so the full short-match range is -256 through -1.
                    distance = 0x100 - input.read();

                    if (printDebugInformation) {
                        System.err.printf("%X - Inline match: At %X, src %X, len %X%n",
                                input.position - start - 1, output.size, output.size - distance, count);
                    }
                }

                if (output.bytes == null) {
                    output.countBytes(distance, count);
                } else {
                    output.copy(distance, count);
                }
            }
        }

        return input.position;
    }

    /**
     * Decompresses data from the given ReadableByteChannel using the Kosinski algorithm.
     * This method is thread-safe and statically callable.
     *
     * @param inputChannel The input channel to read compressed data from.
     * @return The decompressed data as a byte array.
     * @throws IOException If an I/O error occurs while reading from the input channel.
     */
    public static byte[] decompress(ReadableByteChannel inputChannel) throws IOException {
        return decompress(inputChannel, false);
    }

    /**
     * Decompresses Kosinski Moduled data from a byte array at the given offset.
     * <p>
     * Kosinski Moduled format:
     * <ol>
     *   <li>2-byte big-endian header: total uncompressed size</li>
     *   <li>Module 1: standard Kosinski compressed data (up to 0x1000 bytes decompressed)</li>
     *   <li>Zero-byte padding to align the next module to a 16-byte boundary
     *       (relative to 2 bytes after the header start)</li>
     *   <li>Module 2, Module 3, ... until total decompressed bytes >= header size</li>
     * </ol>
     *
     * @param data   The byte array containing the compressed data.
     * @param offset The offset within the array where the moduled data begins.
     * @return The decompressed data as a byte array.
     * @throws IOException If an I/O error occurs during decompression.
     */
    public static byte[] decompressModuled(byte[] data, int offset) throws IOException {
        return decompressModuled(decodeModuledSize(data, offset), offset, data.length,
                pos -> data[pos] & 0xFF);
    }

    /**
     * Decompresses Kosinski Moduled data straight from a ROM reader. Each module
     * reads only its own bytes, so a caller need not copy a guessed window of the
     * ROM first; the result equals {@link #decompressModuled(byte[], int)} over
     * any array holding the same archive bytes.
     *
     * @param reader  The ROM reader holding the archive.
     * @param address The address of the archive's two-byte size header.
     * @return The decompressed data as a byte array.
     * @throws IOException If the archive is truncated or malformed.
     */
    public static byte[] decompressModuled(RomByteReader reader, int address) throws IOException {
        if (address < 0 || address + 2 > reader.size()) {
            throw new IOException("Not enough data for Kosinski Moduled header");
        }
        int fullSize = decodeModuledSize(reader.readU16BE(address));
        return decompressModuled(fullSize, address, reader.size(), reader::readU8);
    }

    private static byte[] decompressModuled(int fullSize, int offset, int limit, ReadByteFunction input)
            throws IOException {
        byte[] result = new byte[fullSize];
        if (fullSize == 0) {
            return result;
        }

        ReadByteFunction boundedInput = pos -> {
            if (pos >= limit) {
                throw new IOException("Unexpected end of input data");
            }
            return input.read(pos);
        };
        var module = new Output(Math.min(fullSize, KOSM_MODULE_SIZE));
        int pos = offset + 2;
        int written = 0;

        while (written < fullSize) {
            if (pos >= limit) {
                throw new IOException("Unexpected end of data in Kosinski Moduled stream");
            }

            module.size = 0;
            pos = decode(new DescriptorInput(boundedInput, pos), module, false);
            int count = Math.min(module.size, fullSize - written);
            System.arraycopy(module.bytes, 0, result, written, count);
            written += count;

            // Align relative to the first module, following the two-byte header.
            int relative = pos - (offset + 2);
            pos = offset + 2 + ((relative + 0xF) & ~0xF);
        }

        return result;
    }

    /**
     * Parses a complete KosM archive without guessing its compressed span.
     *
     * <p>The returned source length includes the two-byte archive header and
     * any inter-module alignment, but excludes bytes after the final module
     * terminator. This is the canonical span used by hardware submission
     * fingerprints.
     */
    public static ModuledArchiveInfo inspectModuled(byte[] data, int offset)
            throws IOException {
        return inspectModuled(decodeModuledSize(data, offset), offset, data.length, pos -> {
            ResumableKosinskiDecoder decoder =
                    new ResumableKosinskiDecoder(data, pos);
            while (!decoder.complete()) {
                decoder.step(256);
            }
            return decoder.compressedBytesConsumed();
        });
    }

    /** The queue's inspection limit includes the two-byte header. */
    static ModuledArchiveInfo inspectModuled(KosinskiInspectionWindow input) throws IOException {
        int limit = input.size();
        if (limit < 2) {
            throw new IOException("Not enough data for Kosinski Moduled header");
        }
        int fullSize = decodeModuledSize((input.readU8(0) << 8) | input.readU8(1));
        var count = new Output();
        return inspectModuled(fullSize, 0, limit, pos -> {
            count.size = 0;
            return decode(new DescriptorInput(input, pos), count, false) - pos;
        });
    }

    @FunctionalInterface
    private interface ModuleInspector {
        int compressedLength(int start) throws IOException;
    }

    private static ModuledArchiveInfo inspectModuled(int fullSize, int offset, int limit,
                                                     ModuleInspector inspector) throws IOException {
        int moduleCount = (fullSize + KOSM_MODULE_SIZE - 1) / KOSM_MODULE_SIZE;
        int pos = offset + 2;
        for (int module = 0; module < moduleCount; module++) {
            pos += inspector.compressedLength(pos);
            if (module + 1 < moduleCount) {
                int relative = pos - (offset + 2);
                pos = offset + 2 + ((relative + 0xF) & ~0xF);
                if (pos > limit) {
                    throw new IOException(
                            "Unexpected end of Kosinski Moduled alignment");
                }
            }
        }
        return new ModuledArchiveInfo(
                pos - offset,
                fullSize,
                moduleCount);
    }

    private static int decodeModuledSize(byte[] data, int offset)
            throws IOException {
        if (offset < 0 || offset + 2 > data.length) {
            throw new IOException("Not enough data for Kosinski Moduled header");
        }
        return decodeModuledSize(((data[offset] & 0xFF) << 8) | (data[offset + 1] & 0xFF));
    }

    private static int decodeModuledSize(int encoded) {
        // The original Queue_Kos_Module treats the wrapped $A000 header as
        // $8000 bytes before deriving the module count.
        return encoded == 0xA000 ? 0x8000 : encoded;
    }

    public record ModuledArchiveInfo(
            int compressedLength,
            int decompressedLength,
            int moduleCount) {
    }

    /**
     * Decompresses Kosinski Moduled data from a ReadableByteChannel.
     * This reads all available data from the channel into a byte array first.
     *
     * @param inputChannel The input channel to read compressed data from.
     * @return The decompressed data as a byte array.
     * @throws IOException If an I/O error occurs during decompression.
     */
    public static byte[] decompressModuled(ReadableByteChannel inputChannel) throws IOException {
        // Read all data from the channel
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        ByteBuffer readBuf = ByteBuffer.allocate(4096);
        while (inputChannel.read(readBuf) != -1) {
            readBuf.flip();
            buffer.write(readBuf.array(), 0, readBuf.limit());
            readBuf.clear();
        }
        return decompressModuled(buffer.toByteArray(), 0);
    }

    @FunctionalInterface
    private interface ReadByteFunction {
        int read(int position) throws IOException;
    }

    private static final class DescriptorInput {
        private final ReadByteFunction source;
        private final KosinskiInspectionWindow window;
        private int position;
        private int descriptor;
        private int bitsRemaining;

        private DescriptorInput(ReadByteFunction source, int position) {
            this.source = source;
            this.window = null;
            this.position = position;
        }

        private DescriptorInput(KosinskiInspectionWindow window, int position) {
            this.window = window;
            this.source = null;
            this.position = position;
        }

        private int read() throws IOException {
            return window == null ? source.read(position++) : window.readU8(position++);
        }

        private void refillDescriptor() throws IOException {
            int low = read();
            descriptor = low | (read() << 8);
            bitsRemaining = 16;
        }

        private boolean popDescriptor() throws IOException {
            boolean result = (descriptor & 1) != 0;
            descriptor >>>= 1;
            if (--bitsRemaining == 0) {
                refillDescriptor();
            }
            return result;
        }
    }

    private static final class Output {
        private byte[] bytes;
        private int size;

        // Inspection counts the valid prefix and rejects missing history.
        // Buffered decompression retains its original zero-filled window.
        private Output() {
            bytes = null;
        }

        private Output(int capacity) {
            bytes = new byte[capacity];
        }

        private void write(byte value) throws IOException {
            ensureCapacity(size + 1);
            bytes[size++] = value;
        }

        private void copy(int distance, int count) throws IOException {
            int end = size + count;
            ensureCapacity(end);
            int from = size - distance;
            if (from < 0) {
                // The old zero-filled window returned zero for references before module output.
                int zeroCount = Math.min(-from, count);
                Arrays.fill(bytes, size, size + zeroCount, (byte) 0);
                from += zeroCount;
                size += zeroCount;
            }
            while (size < end) {
                bytes[size++] = bytes[from++];
            }
        }

        private void countBytes(int distance, int length) throws IOException {
            // The first byte of an overlapping copy must already exist.
            if (distance > size) {
                throw new IOException("Kosinski backreference precedes output");
            }
            if (size + length > MAX_OUTPUT_SIZE) {
                throw new IOException("Kosinski decompression exceeded maximum output size");
            }
            size += length;
        }

        private void ensureCapacity(int required) throws IOException {
            if (required > MAX_OUTPUT_SIZE) {
                throw new IOException("Kosinski decompression exceeded maximum output size (" + MAX_OUTPUT_SIZE + " bytes)");
            }
            if (required > bytes.length) {
                bytes = Arrays.copyOf(bytes, Math.min(MAX_OUTPUT_SIZE, Math.max(required, bytes.length * 2)));
            }
        }
    }
}

/** Buffered reads for positioned input, with byte-exact reads for forward-only channels. */
final class CompressionChannelInput implements AutoCloseable {
    private static final int READ_AHEAD = 1024;

    private final ReadableByteChannel channel;
    private final SeekableByteChannel seekable;
    private final ByteBuffer buffer;

    CompressionChannelInput(ReadableByteChannel channel) {
        this.channel = channel;
        seekable = channel instanceof SeekableByteChannel positioned ? positioned : null;
        buffer = ByteBuffer.allocate(seekable == null ? 1 : READ_AHEAD);
        buffer.limit(0);
    }

    int read() throws IOException {
        if (!buffer.hasRemaining()) {
            buffer.clear();
            int count;
            try {
                count = channel.read(buffer);
            } finally {
                buffer.flip();
            }
            if (count <= 0) {
                throw new IOException("Unexpected end of input data");
            }
        }
        return buffer.get() & 0xFF;
    }

    @Override
    public void close() throws IOException {
        // Keep the caller's channel open and return any unread bytes, including on decode failure.
        if (seekable != null && buffer.hasRemaining()) {
            seekable.position(seekable.position() - buffer.remaining());
        }
    }
}

package com.openggf.game.crackers;

import com.openggf.data.RomByteReader;
import com.openggf.data.RomChannel;
import com.openggf.data.compression.EnigmaReader;
import com.openggf.data.compression.NemesisReader;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.ChunkDesc;
import com.openggf.level.LevelConstants;
import com.openggf.level.Pattern;

import java.io.IOException;
import java.nio.channels.SeekableByteChannel;
import java.util.Arrays;
import java.util.Objects;

/**
 * The April prototype's two side-scrolling stages. Names follow OpenGGF here:
 * Chunk is 16x16, Block is 128x128. See the pinned sonic.asm in the #1866 research note.
 */
enum CrackersStage {
    // loc_9C28, loc_9CB0. The next art pointers bound the last background stream:
    // TTZ_ArtLocs and the ARTUNC_TitleCardBGAndPause operand in sub_F328.
    SPEED_SLIDER("Speed Slider", 0x9C28, 0x9CA8),
    TECHNO_TOWER("Techno Tower", 0x9CB0, 0xF330);

    private static final int HEADER_BYTES = 18;
    private static final int BANK_BYTES = 0x400;
    final String title;
    private final int header;
    private final int nextArtPointer;

    CrackersStage(String title, int header, int nextArtPointer) {
        this.title = title;
        this.header = header;
        this.nextArtPointer = nextArtPointer;
    }

    // sub_9E84 loads each camera from the plane header. The spawn uses those
    // coordinates before Levels resets Speed Slider's current scroll to zero.
    record View(int x, int y, int minX, int maxX, int minY, int maxY) {
        int followX(int current, int target) {
            return Math.clamp(current + Math.clamp(target - current, -16, 16), minX, maxX);
        }

        int followY(int current, int target) {
            return Math.clamp(current + Math.clamp(target - current, -16, 16), minY, maxY);
        }
    }

    View view(RomByteReader rom, boolean background) {
        int offset = header + (background ? HEADER_BYTES + 16 : 0);
        return new View(rom.readU16BE(offset), rom.readU16BE(offset + 2),
                rom.readS16BE(offset + 12), rom.readS16BE(offset + 10),
                rom.readS16BE(offset + 16), rom.readS16BE(offset + 14));
    }

    record Layers(Layer foreground, Layer background, RomByteReader collisionBanks) {
        // sub_1BF6 adds an unsigned column to the row start. A player
        // left of X = 0 can still have a valid block several rows down.
        private int terrainIndex(int x, int y) {
            int column = (x & 0xFFFF) >> 7;
            int row = (y & 0xFFFF) >> 7;
            return (short) (row * foreground.stride + column);
        }

        boolean coversTerrain(int x, int y) {
            return coversIndex(terrainIndex(x, y));
        }

        private boolean coversIndex(int index) {
            return index >= -foreground.blocks.length * LevelConstants.BLOCK_SIZE_IN_ROM
                    && index < foreground.stride * foreground.capacity
                    && index < foreground.layout.length + background.chunks.length * Chunk.CHUNK_SIZE_IN_ROM;
        }

        Block terrainBlock(int x, int y) {
            int index = terrainIndex(x, y);
            if (index >= 0 && index < foreground.layout.length) {
                return foreground.blocks[Byte.toUnsignedInt(foreground.layout[index])];
            }
            if (!coversIndex(index)) return null;
            if (index < 0) {
                // The layout follows the 128x128 blocks. Above the top
                // row a signed offset can land in their descriptor words.
                int offset = foreground.blocks.length * LevelConstants.BLOCK_SIZE_IN_ROM + index;
                var block = foreground.blocks[offset / LevelConstants.BLOCK_SIZE_IN_ROM];
                int cell = (offset % LevelConstants.BLOCK_SIZE_IN_ROM) / 2;
                int side = block.getGridSide();
                int word = block.getChunkDesc(cell % side, cell / side).get();
                return blockFromByte(offset, word);
            }
            // loc_967C places the background's 16x16 pattern words directly
            // after the foreground layout (DecEniMapLocs). Speed Slider's
            // header allows four more rows. Sensors there pick a foreground
            // block with one byte of the adjacent word, high byte first.
            int offset = index - foreground.layout.length;
            int chunkIndex = offset / Chunk.CHUNK_SIZE_IN_ROM;
            var chunk = background.chunks[chunkIndex];
            int word = chunk.getPatternDesc((offset >> 1) & 1, (offset >> 2) & 1).get();
            return blockFromByte(offset, word);
        }

        private Block blockFromByte(int offset, int word) {
            int id = (offset & 1) == 0 ? word >>> 8 : word & 0xFF;
            return id < foreground.blocks.length ? foreground.blocks[id] : null;
        }
    }

    record Layer(int stride, int capacity, byte[] layout, int patternBase, byte[] art, Chunk[] chunks, Block[] blocks) {
        int patternCount() {
            return art.length / Pattern.PATTERN_SIZE_IN_ROM;
        }

        int rows() {
            return layout.length / stride;
        }

        Block blockAt(int column, int row) {
            Objects.checkIndex(column, stride);
            Objects.checkIndex(row, rows());
            return blocks[Byte.toUnsignedInt(layout[row * stride + column])];
        }
    }

    // sub_1B3E / sub_8F5384 toggle a flip bit *after* selecting the path's shape.
    // This affects the collision profile only. Keep the drawing descriptor unchanged.
    static int collisionFlips(ChunkDesc descriptor, int shape) {
        int flips = descriptor.get() & 0xC00;
        if (shape < 0xF0) {
            return flips;
        }
        return flips ^ ((shape & 1) == 0 ? 0x400 : 0x800);
    }

    Layers read(RomByteReader rom) throws IOException {
        // loc_967C / loc_9898: two art pointers, FG header + four pointers, BG header + three.
        if (rom.size() < Math.max(header + 2 * HEADER_BYTES + 28, nextArtPointer + 4)) {
            throw new IOException("Truncated " + title + " header or art pointer");
        }
        int foregroundArt = rom.readU32BE(header - 8);
        int backgroundArt = rom.readU32BE(header - 4);
        int collision = rom.readU32BE(header + HEADER_BYTES + 12);
        // sub_9DA2 copies two consecutive 1024-byte shape-index banks, regardless of chunk count.
        if (collision < 0 || backgroundArt < collision || backgroundArt > rom.size()
                || backgroundArt - collision != 2 * BANK_BYTES) {
            throw new IOException(title + " has invalid collision banks");
        }
        var banks = rom.window(collision, 2 * BANK_BYTES);
        return new Layers(
                layer(rom, header, foregroundArt, collision, banks),
                layer(rom, header + HEADER_BYTES + 16, backgroundArt, rom.readU32BE(nextArtPointer), null),
                banks);
    }

    private static Layer layer(RomByteReader rom, int header, int art, int end, RomByteReader banks)
            throws IOException {
        // sub_9E84 derives a row shift from the first dimension. The decoded row count can
        // be smaller than the power-of-two buffer height (Speed Slider FG stores 12 of 16).
        int stride = rom.readU8(header + 4);
        int capacity = rom.readU8(header + 5);
        int patternBase = rom.readU16BE(header + 8);
        int table = header + HEADER_BYTES;
        int chunkStart = rom.readU32BE(table);
        int blockStart = rom.readU32BE(table + 4);
        int layoutStart = rom.readU32BE(table + 8);

        byte[] tiles;
        // NemesisReader peeks eight bits even for a short final code. Techno Tower BG
        // has four bits left at its last three-bit code. Allow one ROM byte of lookahead.
        try (var channel = stream(rom, art, chunkStart, 1)) {
            tiles = NemesisReader.decompress(channel);
        }
        // Only the pattern extents are needed to validate the descriptors.
        if (tiles.length == 0 || tiles.length % Pattern.PATTERN_SIZE_IN_ROM != 0) {
            throw new IOException("Incomplete pattern art at $" + Integer.toHexString(art));
        }
        // DecEniMapLocs applies the art base to the first stream only. Each layout
        // word packs two independent, unsigned block IDs (sub_12C2 and sub_1BF6).
        byte[] chunkData = enigma(rom, chunkStart, blockStart, patternBase);
        byte[] blockData = enigma(rom, blockStart, layoutStart, 0);
        byte[] layout = enigma(rom, layoutStart, end, 0);
        if (Integer.bitCount(stride) != 1 || layout.length == 0 || layout.length % stride != 0
                || layout.length / stride > capacity) {
            throw new IOException("Invalid layout dimensions at $" + Integer.toHexString(header));
        }

        Chunk[] chunks = decodeChunks(chunkData, banks, patternBase, tiles.length / Pattern.PATTERN_SIZE_IN_ROM);
        Block[] blocks = decodeBlocks(blockData, chunks.length);
        for (byte cell : layout) {
            if (Byte.toUnsignedInt(cell) >= blocks.length) {
                throw new IOException("Layout references missing block " + Byte.toUnsignedInt(cell));
            }
        }
        return new Layer(stride, capacity, layout, patternBase, tiles, chunks, blocks);
    }

    private static Chunk[] decodeChunks(byte[] chunkData, RomByteReader banks, int patternBase, int patternCount)
            throws IOException {
        int chunkSize = Chunk.CHUNK_SIZE_IN_ROM;
        if (chunkData.length % chunkSize != 0 || chunkData.length / chunkSize > BANK_BYTES) {
            throw new IOException("Invalid 16x16 chunk data");
        }
        Chunk[] chunks = new Chunk[chunkData.length / chunkSize];
        for (int i = 0; i < chunks.length; i++) {
            Chunk chunk = new Chunk();
            // sub_1B3E selects bank 0 for bits 15..14 and bank 1 for bits 13..12.
            // ChunkDesc calls the lower field primary, so reverse the banks, keeping the raw word.
            chunk.fromSegaFormat(Arrays.copyOfRange(chunkData, i * chunkSize, (i + 1) * chunkSize),
                    banks == null ? 0 : banks.readU8(BANK_BYTES + i), banks == null ? 0 : banks.readU8(i));
            for (int j = 0; j < Chunk.PATTERNS_PER_CHUNK; j++) {
                int id = chunk.getPatternDesc(j % 2, j / 2).getPatternIndex();
                if (id < patternBase || id - patternBase >= patternCount) {
                    throw new IOException("Chunk " + i + " references missing pattern " + id);
                }
            }
            chunks[i] = chunk;
        }
        return chunks;
    }

    private static Block[] decodeBlocks(byte[] blockData, int chunkCount) throws IOException {
        int blockSize = LevelConstants.BLOCK_SIZE_IN_ROM;
        if (blockData.length % blockSize != 0 || blockData.length / blockSize > 256) {
            throw new IOException("Invalid 128x128 block data");
        }
        Block[] blocks = new Block[blockData.length / blockSize];
        for (int i = 0; i < blocks.length; i++) {
            Block block = new Block();
            block.fromSegaFormat(Arrays.copyOfRange(blockData, i * blockSize, (i + 1) * blockSize));
            for (int y = 0; y < block.getGridSide(); y++) {
                for (int x = 0; x < block.getGridSide(); x++) {
                    int id = block.getChunkDesc(x, y).getChunkIndex();
                    if (id >= chunkCount) {
                        throw new IOException("Block " + i + " references missing chunk " + id);
                    }
                }
            }
            blocks[i] = block;
        }
        return blocks;
    }

    private static byte[] enigma(RomByteReader rom, int start, int end, int artBase) throws IOException {
        try (var channel = stream(rom, start, end, 0)) {
            return EnigmaReader.decompress(channel, artBase);
        }
    }

    private static SeekableByteChannel stream(RomByteReader rom, int start, int end, int lookahead)
            throws IOException {
        if (start < 0 || start >= end || end > rom.size() - lookahead || ((start | end) & 1) != 0) {
            throw new IOException("Invalid map stream range $%X..$%X".formatted(start, end));
        }
        return RomChannel.at(rom.window(start, end - start + lookahead), 0);
    }
}

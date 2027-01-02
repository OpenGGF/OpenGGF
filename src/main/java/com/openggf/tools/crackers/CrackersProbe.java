package com.openggf.tools.crackers;

import com.openggf.data.RomByteReader;
import com.openggf.data.RomFingerprint;
import com.openggf.data.RomIdentityTable.KnownImage;
import com.openggf.level.Chunk;
import com.openggf.physics.TrigLookupTable;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.Locale;

/**
 * Read-only compatibility probe for #1866 and #1741. Takes one raw image or '-' for stdin.
 * Inspect the two Crackers stages and compare either game's ground projection with OpenGGF.
 * No catalogue registration, emulator, asset export or launcher dependencies.
 */
public final class CrackersProbe {
    private static final String USAGE =
            "Usage: CrackersProbe <crackers.gen | chaotix.32x | -> [--check <observations>]";
    private static final int SPEED = 0x600; // 6 pixels/frame in 8.8, isolated from other velocity and pull

    // Fingerprints and pinned disassembly labels are in the #1866 research note.
    // Chaotix's word_8F575C and unk_891B06 are in the fixed bank at $880000.
    // unk_92C000 uses switchable bank 2, which begins at file offset $200000.
    // Europe's link routine and its table move by $12. The other two tables stay put.
    enum Revision {
        CRACKERS(new KnownImage("Sonic Crackers (April prototype)", 0x100000,
                "7FADA88D", "05F460A6EBBC1F86EB40B5F762083A59FB29F3E2"), 0x3F2A, 0xCFD0, 0x1E14),
        CHAOTIX_JAPAN_USA(new KnownImage("Knuckles' Chaotix (Japan, USA)", 0x300000,
                "D0B0B842", "0C2FFF7BC79ED26507C08AC47464C3AF19F7CED7"), 0x7575C, 0x11B06, 0x22C000),
        CHAOTIX_EUROPE(new KnownImage("Knuckles' Chaotix (Europe)", 0x300000,
                "41D63572", "5C1A2E327A656217604D4BAE7E141764A7E59922"), 0x7575C, 0x11B18, 0x22C000);

        final KnownImage image;
        final int sine;
        final int pull;
        final int profiles;

        Revision(KnownImage image, int sine, int pull, int profiles) {
            this.image = image;
            this.sine = sine;
            this.pull = pull;
            this.profiles = profiles;
        }

        static Revision identify(RomFingerprint fingerprint) throws IOException {
            for (Revision revision : values()) {
                var known = revision.image;
                if (fingerprint.size() == known.size() && fingerprint.matches(known.crc32Hex(), known.sha1Hex())) {
                    return revision;
                }
            }
            throw new IOException("Unrecognised ROM (" + fingerprint + ")");
        }
    }

    private CrackersProbe() {}

    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("--help")) {
            System.out.println(USAGE);
            return;
        }
        if (args.length != 1 && !(args.length == 3 && args[1].equals("--check"))) {
            System.err.println(USAGE);
            System.exit(2);
        }
        try (InputStream input = args[0].equals("-") ? System.in : Files.newInputStream(Path.of(args[0]))) {
            System.out.print(inspect(input, args.length == 3 ? Path.of(args[2]) : null));
        } catch (IOException e) {
            System.err.println("CrackersProbe: " + e.getMessage());
            System.exit(1);
        }
    }

    static String inspect(InputStream input, Path observations) throws IOException {
        byte[] data = input.readNBytes(0x300000 + 1);
        if (data.length > 0x300000) {
            throw new IOException("Expected a raw image of at most 3 MiB");
        }
        // Some dumps have a second, unrelated MiB. Only a verified first MiB is usable.
        int length = data.length == 0x200000 ? 0x100000 : data.length;
        var fingerprint = RomFingerprint.of(data, 0, length);
        Revision revision = Revision.identify(fingerprint);
        var rom = RomByteReader.fromBytes(data, 0, length);
        StringBuilder out = new StringBuilder(revision.image.label()).append(" ").append(fingerprint).append('\n');
        if (data.length != length) {
            out.append("Only the first MiB verified. Ignoring the trailing MiB.\n");
        }

        var sine = rom.window(revision.sine, 320 * 2);
        var projection = compare(sine);
        var pull = PullTable.read(rom, revision.pull);
        out.append("Sine (320 words) ").append(RomFingerprint.of(sine.slice(0, sine.size()))).append('\n');
        out.append(String.format(Locale.ROOT,
                "Ground projection at 6 px/frame: %d/256 angles differ, max component delta %.8f px/frame%n",
                projection.differentAngles(), projection.maxDelta() / 65536.0));
        out.append("Default pull table: start %d px, cap %d px, raw pull %d..%d (8.8)\n"
                .formatted(pull.start(), pull.cap(), pull.at(pull.start()), pull.at(pull.cap())));

        // Two 16-byte profiles and one angle per shape, stored as three consecutive tables.
        out.append("Collision profiles (256 shapes) ")
                .append(RomFingerprint.of(data, revision.profiles, 256 * (16 + 16 + 1))).append('\n');

        if (revision == Revision.CRACKERS) {
            for (CrackersStage stage : CrackersStage.values()) {
                var layers = stage.read(rom);
                out.append(stage.title).append(" banks + maps SHA-1=").append(mapSha1(layers)).append('\n');
                describe(out, "FG", layers.foreground());
                describe(out, "BG", layers.background());
                var paths = paths(layers.foreground());
                out.append(("  FG collision: %d/%d used chunk IDs differ in shape, "
                        + "%d placements differ in mode, %d in collision flips\n")
                        .formatted(paths.differentShapes(), paths.usedChunks(),
                                paths.differentModes(), paths.differentFlips()));
            }
        }
        if (observations != null) {
            try (var reader = Files.newBufferedReader(observations)) {
                if (revision == Revision.CRACKERS) {
                    var result = new CrackersMotion(sine).compare(reader);
                    out.append("Matched %d movement calls, %d with precision beyond 8.8\n"
                            .formatted(result.calls(), result.usingLowBits()));
                } else {
                    var result = new ChaotixLink(pull).compare(reader, fingerprint.sha1Hex());
                    out.append("Matched %d link samples, %d segmented, %d capped\n"
                            .formatted(result.samples(), result.segmented(), result.capped()));
                }
            }
        }
        return out.toString();
    }

    // Match the byte order of the two bank copies and the six contiguous Enigma outputs.
    // Rebuild the words from OpenGGF's model so the native check covers descriptor loading too.
    static String mapSha1(CrackersStage.Layers layers) throws IOException {
        var data = new ByteArrayOutputStream();
        var banks = layers.collisionBanks();
        data.writeBytes(banks.slice(0, banks.size()));
        try (var out = new DataOutputStream(data)) {
            for (var plane : new CrackersStage.Layer[]{layers.foreground(), layers.background()}) {
                for (var chunk : plane.chunks()) {
                    // A saved chunk includes two shape IDs. RAM keeps those in the banks above.
                    for (int i = 0; i < Chunk.PATTERNS_PER_CHUNK; i++) {
                        out.writeShort(chunk.getPatternDesc(i % 2, i / 2).get());
                    }
                }
                for (var block : plane.blocks()) {
                    for (int y = 0; y < block.getGridSide(); y++) {
                        for (int x = 0; x < block.getGridSide(); x++) {
                            out.writeShort(block.getChunkDesc(x, y).get());
                        }
                    }
                }
                out.write(plane.layout());
            }
        }
        return RomFingerprint.of(data.toByteArray()).sha1Hex();
    }

    private static void describe(StringBuilder out, String name, CrackersStage.Layer layer) {
        out.append("  %s: %dx%d stored, %d blocks (128x128), %d chunks (16x16), %d patterns (8x8)\n"
                .formatted(name, layer.stride(), layer.rows(), layer.blocks().length,
                        layer.chunks().length, layer.patternCount()));
    }

    record Paths(int usedChunks, int differentShapes, int differentModes, int differentFlips) {}

    static Paths paths(CrackersStage.Layer layer) {
        BitSet used = new BitSet();
        int modes = 0;
        int flips = 0;
        for (byte cell : layer.layout()) {
            var block = layer.blocks()[Byte.toUnsignedInt(cell)];
            for (int y = 0; y < block.getGridSide(); y++) {
                for (int x = 0; x < block.getGridSide(); x++) {
                    var desc = block.getChunkDesc(x, y);
                    used.set(desc.getChunkIndex());
                    var chunk = layer.chunks()[desc.getChunkIndex()];
                    if (CrackersStage.collisionFlips(desc, chunk.getSolidTileIndex())
                            != CrackersStage.collisionFlips(desc, chunk.getSolidTileAltIndex())) {
                        flips++;
                    }
                    if (desc.getPrimaryCollisionMode() != desc.getSecondaryCollisionMode()) {
                        modes++;
                    }
                }
            }
        }
        int shapes = 0;
        for (int id = used.nextSetBit(0); id >= 0; id = used.nextSetBit(id + 1)) {
            var chunk = layer.chunks()[id];
            if (chunk.getSolidTileIndex() != chunk.getSolidTileAltIndex()) {
                shapes++;
            }
        }
        return new Paths(used.cardinality(), shapes, modes, flips);
    }

    // loc_CD80 and loc_891370: the table gives a magnitude before character-specific responses.
    record PullTable(int start, RomByteReader entries) {
        static PullTable read(RomByteReader rom, int offset) {
            int last = rom.readU16BE(offset + 2);
            return new PullTable(rom.readU16BE(offset), rom.window(offset + 4, last + 1));
        }

        int cap() {
            return start + entries.size() - 1;
        }

        int at(int distance) {
            if (distance < start) {
                return 0;
            }
            return (entries.readU8(Math.min(distance, cap()) - start) + 1) << 3;
        }
    }

    record Projection(int differentAngles, int maxDelta) {}

    static Projection compare(RomByteReader sine) {
        int different = 0;
        int max = 0;
        for (int angle = 0; angle < 256; angle++) {
            int x = delta(sine.readS16BE((angle + 64) * 2), TrigLookupTable.cosHex(angle));
            int y = delta(sine.readS16BE(angle * 2), TrigLookupTable.sinHex(angle));
            if (x != 0 || y != 0) {
                different++;
            }
            max = Math.max(max, Math.max(x, y));
        }
        return new Projection(different, max);
    }

    // sub_CBC0 / ObjPlayer_UpdateGroundPos vs PlayableSpriteMovement.calculateXYFromGSpeed.
    // Compare in 16.16 after each side's signed shift, retaining the lower eight bits.
    private static int delta(int sample, int mainlineSample) {
        int linked = CrackersMotion.component(SPEED, sample);
        int mainline = ((SPEED * mainlineSample) >> 8) << 8;
        return Math.abs(linked - mainline);
    }
}

package com.openggf.game.common;

import com.openggf.data.RomByteReader;
import com.openggf.data.RomFingerprint;
import com.openggf.data.RomIdentityTable.KnownImage;

import java.io.IOException;
import java.io.InputStream;

/** A verified ROM window shared by the inspector, movement check and interactive game. */
public record LinkedCartridge(Revision revision, RomByteReader rom, RomFingerprint fingerprint, boolean overdump) {
    // Fingerprints and pinned disassembly labels are in the #1866 research note.
    // Chaotix's word_8F575C and unk_891B06 are in the fixed bank at $880000.
    // unk_92C000 uses switchable bank 2, which begins at file offset $200000.
    // Europe's link routine and its table move by $12. The other two tables stay put.
    public enum Revision {
        CRACKERS(new KnownImage("Sonic Crackers (April prototype)", 0x100000,
                "7FADA88D", "05F460A6EBBC1F86EB40B5F762083A59FB29F3E2"), 0x3F2A, 0xCFD0, 0x1E14),
        CHAOTIX_JAPAN_USA(new KnownImage("Knuckles' Chaotix (Japan, USA)", 0x300000,
                "D0B0B842", "0C2FFF7BC79ED26507C08AC47464C3AF19F7CED7"), 0x7575C, 0x11B06, 0x22C000),
        CHAOTIX_EUROPE(new KnownImage("Knuckles' Chaotix (Europe)", 0x300000,
                "41D63572", "5C1A2E327A656217604D4BAE7E141764A7E59922"), 0x7575C, 0x11B18, 0x22C000);

        public final KnownImage image;
        public final int sine;
        public final int pull;
        public final int profiles;

        Revision(KnownImage image, int sine, int pull, int profiles) {
            this.image = image;
            this.sine = sine;
            this.pull = pull;
            this.profiles = profiles;
        }

        public static Revision identify(RomFingerprint fingerprint) throws IOException {
            for (Revision revision : values()) {
                var known = revision.image;
                if (fingerprint.size() == known.size() && fingerprint.matches(known.crc32Hex(), known.sha1Hex())) {
                    return revision;
                }
            }
            throw new IOException("Unrecognised ROM (" + fingerprint + ")");
        }
    }

    public static LinkedCartridge read(InputStream input) throws IOException {
        byte[] data = input.readNBytes(0x300000 + 1);
        if (data.length > 0x300000) {
            throw new IOException("Expected a raw image of at most 3 MiB");
        }
        // Some dumps have a second, unrelated MiB. Only a verified first MiB is usable.
        int length = data.length == 0x200000 ? 0x100000 : data.length;
        var fingerprint = RomFingerprint.of(data, 0, length);
        Revision revision = Revision.identify(fingerprint);
        var rom = RomByteReader.fromBytes(data, 0, length);
        return new LinkedCartridge(revision, rom, fingerprint, data.length != length);
    }

    public RomByteReader sine() {
        return rom.window(revision.sine, 320 * 2);
    }

    public PullTable pullTable() {
        return PullTable.read(rom, revision.pull);
    }

    public RomByteReader profiles() {
        return rom.window(revision.profiles, 256 * (16 + 16 + 1));
    }

    // loc_CD80 and loc_891370: the table gives a magnitude before character-specific responses.
    public record PullTable(int start, RomByteReader entries) {
        public static PullTable read(RomByteReader rom, int offset) {
            int last = rom.readU16BE(offset + 2);
            return new PullTable(rom.readU16BE(offset), rom.window(offset + 4, last + 1));
        }

        public int cap() {
            return start + entries.size() - 1;
        }

        public int at(int distance) {
            if (distance < start) {
                return 0;
            }
            return (entries.readU8(Math.min(distance, cap()) - start) + 1) << 3;
        }
    }
}

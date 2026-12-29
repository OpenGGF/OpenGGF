package com.openggf.game.internal;

/** Cartridge-owned Nemesis life icon location, in the donor's native palette. */
public interface DonorLifeArt {
    int lifeArtAddress(com.openggf.data.RomByteReader reader, String character);

    /** Cartridge icons are four column-major 8x8 patterns. */
    default com.openggf.level.Pattern[] lifeArt(com.openggf.data.RomByteReader reader, String character)
            throws java.io.IOException {
        int address = lifeArtAddress(reader, character);
        try (var channel = com.openggf.data.RomChannel.at(reader, address)) {
            return com.openggf.util.PatternDecompressor.fromBytes(
                    com.openggf.data.compression.NemesisReader.decompress(channel));
        }
    }

    /** Standalone board for a host without native character faces. No continue poses required. */
    default com.openggf.game.CharacterPresentation.SignFrame signBoard(
            com.openggf.data.RomByteReader reader, String character) throws java.io.IOException {
        return null;
    }

    /** The donor's sign board and two 16x24 continue poses, both in the character's colours. */
    record FinishArt(com.openggf.game.CharacterPresentation.SignFrame sign, Portrait continues) { }

    default FinishArt finishArt(com.openggf.data.RomByteReader reader, String character)
            throws java.io.IOException {
        return null;
    }

    record Portrait(com.openggf.level.Pattern[] tiles, com.openggf.level.Palette palette) { }
    java.util.Map<Character, com.openggf.game.CharacterPresentation.Image> nameFont(com.openggf.data.Rom rom)
            throws java.io.IOException;
}

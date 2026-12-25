package com.openggf.game.internal;

/** Cartridge-owned Nemesis life icon location, in the donor's native palette. */
public interface DonorLifeArt {
    int lifeArtAddress(String character);

    /** Cartridge icons are four column-major 8x8 patterns. */
    default com.openggf.level.Pattern[] lifeArt(com.openggf.data.RomByteReader reader, String character)
            throws java.io.IOException {
        int address = lifeArtAddress(character);
        try (var channel = com.openggf.data.RomChannel.at(reader, address)) {
            return com.openggf.util.PatternDecompressor.fromBytes(
                    com.openggf.data.compression.NemesisReader.decompress(channel));
        }
    }

    record Portrait(com.openggf.level.Pattern[] tiles, com.openggf.level.Palette palette) { }
    java.util.Map<Character, com.openggf.game.CharacterPresentation.Image> nameFont(com.openggf.data.Rom rom)
            throws java.io.IOException;
}

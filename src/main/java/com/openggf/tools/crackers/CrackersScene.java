package com.openggf.tools.crackers;

import com.openggf.data.RomByteReader;
import com.openggf.data.RomChannel;
import com.openggf.data.compression.NemesisReader;
import com.openggf.game.competition.NativeMenuRaster;
import com.openggf.graphics.PaletteFadePresentation;
import com.openggf.graphics.SpriteSatEntry;
import com.openggf.graphics.color.DisplayColorExpansion;
import com.openggf.graphics.color.DisplayColorProfile;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Compose the current 320 by 224 view from the cartridge, independent of presentation rate. */
final class CrackersScene {
    private final RomByteReader rom;
    private final Pattern[] patterns = new Pattern[2048];
    private final Palette[] colours = { new Palette(), new Palette(), new Palette(), new Palette() };
    private final PaletteFadePresentation noFade = new PaletteFadePresentation();
    private final CrackersSprites sprites;
    private final boolean tower;
    private final CrackersSession session;
    private List<SpriteSatEntry> displayed;

    CrackersScene(CrackersSession session) throws IOException {
        this.session = session;
        this.rom = session.image.rom();
        tower = session.stage == CrackersStage.TECHNO_TOWER;
        sprites = new CrackersSprites(rom, patterns);
        // Levels loads PAL_PrimaryColours. loc_8CE4 replaces the unused
        // Techno Tower palette. Normal 1P and 2P both clear the variant (loc_7512).
        int levelPalette = tower ? 0x8D08 : 0x9C68;
        for (int line = 0; line < 4; line++) {
            int start = line < 2 ? 0x8988 : levelPalette;
            colours[line].fromSegaFormat(rom.slice(start + (line & 1) * 32, 32));
        }
        patterns[0] = new Pattern(); // Cleared tile used by the gaps in loc_CF90.
        install(session.layers.foreground());
        install(session.layers.background());
        if (tower) {
            // word_8CBA gives the targets and streams for springs and spikes.
            for (int row = 0x8CBA; rom.readU16BE(row) != 0xFFFF; row += 6) {
                install(rom.readU16BE(row) / 32, NemesisReader.decompress(RomChannel.at(rom, rom.readU32BE(row + 2))));
            }
        }
        // loc_F0DE, then the tether and ring art entries in UnkData.
        install(0x500, rom.slice(rom.readU32BE(0xF0E4), 0x1000));
        for (int i : new int[] {13, 19, 20, 21, 22, 32, 33}) {
            int row = 0xFA6A + i * 8;
            install(0x580 + rom.readU16BE(row) / 32,
                    rom.slice(rom.readU32BE(row + 2), 2 * rom.readU16BE(row + 6)));
        }
    }

    private void install(CrackersStage.Layer layer) {
        install(layer.patternBase(), layer.art());
    }

    private void install(int first, byte[] data) {
        for (int i = 0; i < data.length; i += 32) {
            var pattern = new Pattern();
            pattern.fromSegaFormat(Arrays.copyOfRange(data, i, i + 32));
            patterns[first + i / 32] = pattern;
        }
    }

    void step(int primary, int partner) {
        if (session.finished()) return;
        session.step(primary, partner);
        // loc_89E0 prepares player art and scroll before the goal check.
        // loc_EC20 waits out the result without reaching sub_1640, so the
        // last sprite positions stay on screen even on a skipped draw.
        var next = prepareSprites();
        if (!session.finished() || displayed == null) displayed = next;
    }

    private List<SpriteSatEntry> prepareSprites() {
        var entries = new ArrayList<SpriteSatEntry>();
        hud(entries);
        // sub_1640 links the HUD to the first character piece at slot
        // 79. loc_17FC counts down through the pieces in insertion order.
        session.objects.append(session, sprites, entries);
        sprites.append(session, entries, displayed == null);
        session.objects.appendRings(session, sprites, entries);
        return entries;
    }

    int[] pixels(DisplayColorExpansion expansion) {
        if (tower) animate(session.ticks);
        var entries = displayed == null ? prepareSprites() : displayed;
        var picture = NativeMenuRaster.compose(
                plane(session.layers.foreground(), session.cameraX, session.cameraY),
                plane(session.layers.background(), session.backX, session.backY, session.openingColumns ? session.background : null),
                patterns, entries, false, 0x30);
        return picture.rgb(colours, noFade, DisplayColorProfile.RAW_RGB, expansion);
    }

    // Resolve only the visible tiles and the fractional edge. Both plane
    // dictionaries are local, even when their layout IDs happen to match.
    static NativeMenuRaster.Plane plane(CrackersStage.Layer layer, int x, int y) {
        return plane(layer, x, y, null);
    }

    private static NativeMenuRaster.Plane plane(CrackersStage.Layer layer, int x, int y,
                                                 CrackersStage.View initial) {
        int width = NativeMenuRaster.WIDTH / 8 + 1, height = NativeMenuRaster.HEIGHT / 8 + 1;
        int[] words = new int[width * height];
        for (int row = 0; row < height; row++) {
            int tileY = (y >> 3) + row;
            for (int col = 0; col < width; col++) {
                int tileX = (x >> 3) + col;
                // sub_9DC6 prepares 32 by 16 chunks. On entering Techno
                // Tower, sub_996A can move left several columns at once.
                // sub_9DFE replaces just the leading column and each new
                // row, leaving the other columns from the initial right edge.
                if (initial != null && (tileY >> 1) >= (initial.y() >> 4)
                        && (tileY >> 1) < (initial.y() >> 4) + 16
                        && (tileX >> 1) > (x >> 4) && (tileX >> 1) < (initial.x() >> 4)) {
                    tileX += 32 * 2;
                }
                var block = layer.blockAt(Math.floorMod(tileX >> 4, layer.stride()),
                        Math.floorMod(tileY >> 4, layer.rows()));
                var desc = block.getChunkDesc((tileX >> 1) & 7, (tileY >> 1) & 7);
                var chunk = layer.chunks()[desc.getChunkIndex()];
                int px = (tileX & 1) ^ (desc.getHFlip() ? 1 : 0);
                int py = (tileY & 1) ^ (desc.getVFlip() ? 1 : 0);
                words[row * width + col] = chunk.getPatternDesc(px, py).get() ^ ((desc.get() & 0xC00) << 1);
            }
        }
        return new NativeMenuRaster.Plane(width, height, words, -(x & 7), y & 7);
    }

    private int lastFan = -1, lastTurbine = -1;

    // loc_FA0C / TTZ_AniTileLocs. Derive the active frame from the
    // gameplay clock so skipped draws never hold back the animation.
    private void animate(int tick) {
        int fan = Math.max(0, tick - 1) / 4 % 2;
        int turbine = Math.max(0, tick - 2) / 2 % 4;
        if (tick >= 5 && lastFan != fan) {
            install(session.layers.foreground().patternBase() + rom.readU16BE(0xFA16) / 32,
                    rom.slice(rom.readU32BE(0xFA28 + fan * 4), 0x200));
            lastFan = fan;
        }
        // loc_F982 seeds each counter with the delay plus its start offset.
        // The base art stays visible until the first counter expiry.
        if (tick >= 4 && lastTurbine != turbine) {
            install(session.layers.background().patternBase() + rom.readU16BE(0xFA1C) / 32,
                    rom.slice(rom.readU32BE(0xFA34 + turbine * 4), 0x400));
            lastTurbine = turbine;
        }
        // loc_ED7C and loc_EF58 cycle two independent groups of colours.
        if (tick >= 4) colours[3].getColor(13).fromSegaFormat(rom.readU16BE(0xEDE4 + (tick / 4 % 8) * 2));
        if (tick >= 8) {
            int pair = (tick / 8 % 6) * 2;
            colours[3].getColor(14).fromSegaFormat(rom.readU16BE(0xEDF4 + pair));
            colours[3].getColor(15).fromSegaFormat(rom.readU16BE(0xEE00 + pair));
            for (int i = 0; i < 3; i++) {
                int entry = 0xEFA4 + i * 16 + pair;
                colours[2].getColor(10 + i).fromSegaFormat(rom.readU16BE(entry));
            }
        }
    }

    // loc_F00E and loc_EC62. The timer counts 64 gameplay ticks per displayed second.
    private void hud(List<SpriteSatEntry> entries) {
        int time = session.ticks;
        int seconds = time / 64;
        int fraction = rom.readU8(0xECE6 + (time & 63));
        int warning = tower ? 0x2580 : 0x780;
        for (int i = 0; i < 17; i++) {
            int row = 0xF00E + i * 8;
            int tile = rom.readU16BE(row + 4);
            int digit = switch (i) {
                case 3 -> seconds / 60;
                case 5 -> seconds / 10 % 6;
                case 6 -> seconds % 10;
                case 8 -> fraction >>> 4;
                case 9 -> fraction & 15;
                default -> -1;
            };
            if (digit >= 0) tile += digit * 2;
            if (i < 3 && time >= warning && (time & 16) == 0) tile ^= 0x2000;
            entries.add(CrackersSprites.piece(rom.readU16BE(row + 6) - 128, rom.readU16BE(row) - 128,
                    rom.readU8(row + 2), tile));
        }
    }
}

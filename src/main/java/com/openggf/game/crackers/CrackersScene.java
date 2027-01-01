package com.openggf.game.crackers;

import com.openggf.data.RomByteReader;
import com.openggf.game.competition.NativeMenuRaster;
import com.openggf.graphics.SpriteSatEntry;
import com.openggf.graphics.color.DisplayColorExpansion;
import com.openggf.level.Palette;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Compose the current 320 by 224 view from the cartridge, independent of presentation rate. */
final class CrackersScene {
    private final RomByteReader rom;
    private final CrackersArtwork art;
    private final Palette[] colours;
    private final CrackersSprites sprites;
    private final boolean tower;
    private final int variant;
    private final CrackersSession session;
    private List<SpriteSatEntry> displayed;

    CrackersScene(CrackersSession session) throws IOException {
        this(session, 0);
    }

    CrackersScene(CrackersSession session, int variant) throws IOException {
        this.session = session;
        this.variant = variant & 3;
        this.rom = session.image.rom();
        tower = session.stage == CrackersStage.TECHNO_TOWER;
        art = new CrackersArtwork(rom);
        colours = art.colours;
        sprites = new CrackersSprites(rom, art.patterns);
        // loc_7512 clears the variant. Select and field exits can change
        // both the palette in loc_8CE4 and the music chosen by Levels.
        art.palette(0, 0x8988, 32);
        art.palette(32, tower ? 0x8D08 + 64 * (variant & 3) : 0x9C68, 32);
        for (var layer : List.of(session.layers.foreground(), session.layers.background())) {
            art.install(layer.patternBase(), layer.art());
        }
        if (tower) {
            // word_8CBA gives the targets and streams for springs and spikes.
            for (int row = 0x8CBA; rom.readU16BE(row) != 0xFFFF; row += 6) {
                art.nemesis(rom.readU16BE(row) / 32, rom.readU32BE(row + 2));
            }
        }
        // loc_F0DE, then the tether and ring art entries in UnkData.
        art.install(0x500, rom.slice(rom.readU32BE(0xF0E4), 0x1000));
        art.common(0x580, 13, 19, 20, 21, 22, 32, 33);
    }

    CrackersScene(CrackersScene source, CrackersSession session) {
        this.session = session;
        art = new CrackersArtwork(source.art);
        colours = art.colours;
        rom = art.rom;
        sprites = new CrackersSprites(rom, art.patterns);
        tower = source.tower;
        variant = source.variant;
        lastFan = source.lastFan;
        lastTurbine = source.lastTurbine;
        // Published pieces are immutable. The next update replaces this
        // list, even when the host skips a draw during a rewind replay.
        displayed = source.displayed;
    }

    CrackersCard card() {
        return new CrackersCard(art);
    }

    int[] cardPixels(CrackersCard card, DisplayColorExpansion expansion) {
        var entries = new ArrayList<SpriteSatEntry>();
        if (card.hudVisible()) hud(entries, 0);
        if (session.tetherPhase != 0) {
            // sub_F538 waits inside the first scroll update. The pair
            // has moved but the normal stage and clock update is pending.
            sprites.append(session, entries);
        }
        var bg = plane(session.layers.background(), session.backX, session.backY, session);
        return art.draw(card.front(session), bg,
                entries, 0x30, false, expansion);
    }

    void begin(int primary, int partner, int display) {
        session.beginCard(primary, partner, display);
    }

    void complete(int display) {
        session.finishUpdate(display);
        publish();
    }

    void reposition(int primary, int partner, int display) {
        session.reposition(primary, partner, display);
        displayed = prepareSprites();
    }

    void step(int primary, int partner) {
        if (session.finished()) return;
        session.step(primary, partner);
        publish();
    }

    private void publish() {
        // loc_89E0 prepares player art and scroll before the goal check.
        // loc_EC20 waits out the result without reaching sub_1640, so the
        // last sprite positions stay on screen even on a skipped draw.
        var next = prepareSprites();
        if (!session.finished() || displayed == null) displayed = next;
    }

    private List<SpriteSatEntry> prepareSprites() {
        var entries = new ArrayList<SpriteSatEntry>();
        hud(entries, session.ticks);
        // sub_1640 links the HUD to the first character piece at slot
        // 79. loc_17FC counts down through the pieces in insertion order.
        session.objects.append(session, sprites, entries);
        sprites.append(session, entries);
        session.objects.appendRings(session, sprites, entries);
        return entries;
    }

    int[] pixels(DisplayColorExpansion expansion) {
        return pixels(expansion, 0, false, false);
    }

    int[] pixels(DisplayColorExpansion expansion, int pause, boolean label, boolean leftStrip) {
        if (tower) animate(session.ticks);
        var entries = displayed == null ? prepareSprites() : displayed;
        if (label || (tower && leftStrip)) {
            entries = new ArrayList<>(entries);
            // sub_F374 links in the two PAUSE sprites. The seven extra
            // left-edge pieces are disabled on Speed Slider by sub_EFD4.
            for (int i = label ? 17 : 19, slot = 17; i < (tower ? 26 : 19); i++, slot++) {
                int row = 0xF00E + i * 8;
                entries.add(slot, CrackersSprites.piece(rom.readU16BE(row + 6) - 128,
                        rom.readU16BE(row) - 128, rom.readU8(row + 2), rom.readU16BE(row + 4)));
            }
            if (tower && art.patterns[0x7F8] == null) {
                // loc_F0DE fills eight patterns with one solid colour.
                var border = new byte[8 * 32];
                java.util.Arrays.fill(border, (byte) rom.readU8(0xF100));
                art.install(0x7F8, border);
            }
        }
        return art.draw(
                plane(session.layers.foreground(), session.cameraX, session.cameraY),
                plane(session.layers.background(), session.backX, session.backY, session),
                entries, 0x30, false, expansion, pause);
    }

    // Resolve only the visible tiles and the fractional edge. Both plane
    // dictionaries are local, even when their layout IDs happen to match.
    static NativeMenuRaster.Plane plane(CrackersStage.Layer layer, int x, int y) {
        return plane(layer, x, y, null);
    }

    private static NativeMenuRaster.Plane plane(CrackersStage.Layer layer, int x, int y,
                                                 CrackersSession background) {
        var initial = background != null && background.openingColumns ? background.background : null;
        int width = NativeMenuRaster.WIDTH / 8 + 1, height = NativeMenuRaster.HEIGHT / 8 + 1;
        int[] words = new int[width * height];
        for (int row = 0; row < height; row++) {
            int tileY = (y >> 3) + row;
            if (background != null) tileY = background.backgroundTileY(tileY);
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
            art.install(session.layers.foreground().patternBase() + rom.readU16BE(0xFA16) / 32,
                    rom.slice(rom.readU32BE(0xFA28 + fan * 4), 0x200));
            lastFan = fan;
        }
        // loc_F982 seeds each counter with the delay plus its start offset.
        // The base art stays visible until the first counter expiry.
        if (tick >= 4 && lastTurbine != turbine) {
            art.install(session.layers.background().patternBase() + rom.readU16BE(0xFA1C) / 32,
                    rom.slice(rom.readU32BE(0xFA34 + turbine * 4), 0x400));
            lastTurbine = turbine;
        }
        // loc_ED36 selects one of four scripts. All variants also run loc_EF58.
        if (variant == 1) {
            art.colour(61, 6); // loc_EE0C
        } else if (tick >= 4) {
            int table = switch (variant) {
                case 0 -> 0xEDE4;
                case 2 -> 0xEEBA;
                default -> 0xEF38;
            };
            art.palette(61, table + (tick / 4 % 8) * 2, 1);
        }
        if (tick >= 8) {
            int table = switch (variant) {
                case 0 -> 0xEDF4;
                case 1 -> 0xEE4C;
                case 2 -> 0xEECA;
                default -> 0xEF48;
            };
            int period = variant == 0 ? 6 : 4;
            art.palette(62, table + (tick / 8 % period) * 2, 1);
            art.palette(63, table + (period + tick / 8 % period) * 2, 1);
            int pair = (tick / 8 % 6) * 2;
            for (int i = 0; i < 3; i++) {
                int entry = 0xEFA4 + i * 16 + pair;
                colours[2].getColor(10 + i).fromSegaFormat(rom.readU16BE(entry));
            }
        }
    }

    // loc_F00E and loc_EC62. The timer counts 64 gameplay ticks per displayed second.
    private void hud(List<SpriteSatEntry> entries, int time) {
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

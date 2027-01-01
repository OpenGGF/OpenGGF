package com.openggf.game.chaotix;

import com.openggf.data.RomByteReader;
import com.openggf.data.RomChannel;
import com.openggf.data.compression.NemesisReader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static com.openggf.game.chaotix.ChaotixIsland.STAGE;
import static com.openggf.game.chaotix.ChaotixRaster.WIDTH;

/** The two scrolling planes and stage colours of Isolated Island. */
final class ChaotixPlanes {
    private final ChaotixMap map;
    private final RomByteReader rom;
    private final int regionOffset;
    private final ChaotixMap.Visuals tiles;
    private final byte[] blocks;
    private final byte[] ringArt;
    private final int[] scroll = new int[32];
    private final int[] md = new int[64];
    private final int[] mars = new int[256];

    ChaotixPlanes(RomByteReader rom, ChaotixMap map) throws IOException {
        this.map = map;
        this.rom = rom;
        regionOffset = rom.readU8(0x1F0) == 'A' ? 0x12 : 0;
        tiles = ChaotixMap.visuals(rom, STAGE);
        if (tiles.background().size() != tiles.width() * tiles.height()) {
            throw new IOException("Inconsistent island background");
        }
        blocks = patterns(tiles.patterns(), art(rom));
        readScroll(rom);
        try (var source = RomChannel.at(rom, 0x22E40E)) {
            ringArt = NemesisReader.decompress(source);
        }
        int colours = STAGE.entry(rom, 0x2B32B0);
        for (int i = 0; i < md.length; i++) md[i] = planeColour(rom.readU16BE(colours + i * 2));

        // ConvMarsColorToMd (main.asm:4040-4066) expands the backdrop
        // through a separate curve for 32X entry zero.
        int sky = rom.readU16BE(colours);
        int red = rom.readU16BE(0x3182 + (sky & 14));
        int green = rom.readU16BE(0x3182 + ((sky >>> 4) & 14));
        int blue = rom.readU16BE(0x3182 + ((sky >>> 8) & 14));
        md[0] = rgb((red << 11) | (green << 6) | blue);
        // LoadGlobalMarsPalettes (main.asm:2191-2227) and LoadStageMarsPalette.
        colours(rom, 0x1924, 1, 18);
        colours(rom, ChaotixMap.pointer(rom, 0x18E4 + 4 * ChaotixCharacter.KNUCKLES), 19, 18);
        colours(rom, ChaotixMap.pointer(rom, 0x18E4 + 4 * ChaotixCharacter.MIGHTY), 37, 18);
        colours(rom, 0x12E06 + regionOffset, 60, 36);
        colours(rom, rom.readU32BE(0x2DD4) - 0x880000, 96, 32);
    }

    // loc_891752 (main.asm:32942-32973). Four colours change along
    // with the size of the links. A short band doesn't draw any.
    void band(int distance) {
        int index = Math.min(15, distance / 10 - 2);
        if (index < 0) return;
        int row = rom.readU16BE(0x117D6 + regionOffset + 2 * index);
        colours(rom, 0x11ABE + regionOffset + row, 55, 4);
    }

    // LoadStageArt (main.asm:88130-88168). All of the island's streams
    // belong to the shared bank, with no second base for the backdrop.
    private static byte[] art(RomByteReader rom) throws IOException {
        var pixels = new ByteArrayOutputStream();
        int index = STAGE.entry(rom, 0x22E584);
        for (int slot = index; slot < index + 64; slot += 4) {
            if (rom.readU32BE(slot) == -1) return pixels.toByteArray();
            int offset = ChaotixMap.pointer(rom, slot);
            try (var src = RomChannel.at(rom, offset)) {
                pixels.writeBytes(NemesisReader.decompress(src));
            }
        }
        throw new IOException("Unterminated island art list");
    }

    private static byte[] patterns(RomByteReader patterns, byte[] pixels) throws IOException {
        int count = patterns.size() / 8;
        byte[] result = new byte[count * 256];
        for (int i = 0; i < count * 4; i++) {
            int word = patterns.readU16BE(i * 2);
            int offset = (word & 2047) * 32;
            if (offset + 32 > pixels.length) throw new IOException("Missing island pattern " + (word & 2047));
            int flip = ((word & 0x800) != 0 ? 7 : 0) | ((word & 0x1000) != 0 ? 112 : 0);
            int base = (i >> 2) * 256 + (i & 1) * 8 + (i & 2) * 64;
            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 8; x++) {
                    int ink = (pixels[offset + 4 * y + x / 2] >>> ((1 - (x & 1)) * 4)) & 15;
                    if (ink == 0) continue;
                    int colour = ink | ((word >> 9) & 48) | ((word >> 8) & 128);
                    result[base + ((16 * y + x) ^ flip)] = (byte) colour;
                }
            }
        }
        return result;
    }

    // sub_888DD0 and loc_8895A4. Each group of eight rows selects
    // one of the multiples of -deltaX / 32. Accumulation is linear
    // from a cold entry at X=0, so round only after multiplication.
    private void readScroll(RomByteReader rom) throws IOException {
        int blocks = 0x2BD86A;
        int rows = blocks + rom.readS16BE(blocks + STAGE.level() * 8 + STAGE.time());
        int strips = 0x2BD8AA;
        for (int i = 0; i < scroll.length; i++) {
            int strip = strips + rom.readS16BE(strips + rom.readU16BE(rows + (i / 16) * 2));
            int table = ChaotixMap.pointer(rom, strip + 4);
            int slot = (rom.readU16BE(table + (i & 15) * 4 + 2) - 0xC25E) / 4;
            if (slot < 0 || slot > 21) throw new IOException("Invalid island scroll band");
            scroll[i] = slot < 18 ? slot + 1 : slot == 21 ? 22 : slot;
        }
    }

    private int pixel(int cell, int x, int y) {
        int pos = ((y & 15) << 4) | (x & 15);
        if ((cell & 0x400) != 0) pos ^= 15;
        if ((cell & 0x800) != 0) pos ^= 240;
        return blocks[((cell & 0x3FF) << 8) + pos] & 255;
    }

    void draw(int x, int y, byte[] sprites, int[] screen) {
        int cursor = 0;
        int columns = tiles.width();
        for (int row = 0; row < screen.length / WIDTH; row++) {
            int sx = x;
            int sy = row + y;
            int bx = (x * scroll[row >> 3] + 31) >> 5;
            int origin = ((row >> 7) & (tiles.height() - 1)) * columns;
            int fg = 0, bg = 0;
            for (int i = 0; i < WIDTH; i++, cursor++, sx++, bx++) {
                if (i == 0 || (sx & 15) == 0) fg = map.descriptor(sx, sy);
                if (i == 0 || (bx & 15) == 0) {
                    int block = tiles.background().readU8(origin + ((bx >> 7) & (columns - 1)));
                    bg = map.cell(block, bx, row);
                }
                int front = pixel(fg, sx, sy);
                int back = pixel(bg, bx, row);
                int ink = front == 0 || (back & 128) > (front & 128) ? back : front;
                int sprite = sprites[cursor] & 255;
                screen[cursor] = sprite == 0 || (sprite >= 128 && ink != 0) ? md[ink & 63] : mars[sprite];
            }
        }
    }

    // loc_8B1328, loc_8B153A and unk_9B9E44 (main.asm:86981-87044,
    // 193257). These three entries all cycle with the same six-step dwell.
    void water(int elapsed) {
        int slot = 0x2B9E0C + 8 * STAGE.level() + STAGE.time();
        int base = slot + rom.readS16BE(slot);
        for (int offset = 0; offset < 6; offset += 2) {
            int row = base + rom.readU16BE(base + offset);
            int index = rom.readU16BE(row) / 2;
            int dwell = rom.readU16BE(row + 4);
            int phase = (elapsed / dwell) % 3;
            md[index] = planeColour(rom.readU16BE(row + 2 + 4 * phase));
        }
    }

    // sub_880FE4 projects each ring from its centre, using the timer
    // stored by the HUD. Obj3_0018 (main.asm:76763-76793) plays
    // a sixteen-step, reverse-indexed sparkle on the same plane.
    void rings(ChaotixIsland game, int cameraX, byte[] sprites, int[] screen) {
        int shape = 0xFA4 + (game.timer & 28) * 2;
        for (var ring : game.objects.rings) {
            if (ring.collected >= 16) continue;
            int x = ring.x - cameraX, y = ring.y - game.ringCameraY;
            if (x < -16 || x >= WIDTH + 16) continue;
            int tile, width;
            if (ring.collected < 0) {
                if (y < 0 || y >= 256) continue;
                tile = rom.readU16BE(shape + 4);
                width = 8 + (rom.readU8(shape) >> 2) * 8;
                x += rom.readS16BE(shape + 6);
                y += rom.readS16BE(shape + 2);
            } else {
                int animation = 0x12794 + regionOffset;
                int pose = animation + rom.readU16BE(animation + 30 - 2 * ring.collected);
                tile = rom.readU16BE(pose + 2);
                width = 16;
                x += rom.readS16BE(pose + 4);
                // DrawMDSprite_NoFlip (main.asm:1769-1795) emits the sparkle
                // without sub_881044's centre check. Unlike a standing ring,
                // it remains visible across the wrap for the rest of its life.
                y = ((y + (byte) rom.readU8(pose + 1) + 128) & 511) - 128;
            }
            ring(screen, sprites, x, y, tile, width);
        }
    }

    private void ring(int[] screen, byte[] sprites, int x, int y, int tile, int width) {
        int base = ((tile & 2047) - 0x794) * 32;
        int palette = (tile >> 9) & 48;
        for (int j = 0; j < 16; j++) {
            if (y + j < 0 || y + j >= screen.length / WIDTH) continue;
            int v = (tile & 4096) == 0 ? j : 15 - j;
            for (int i = 0; i < width; i++) {
                if (x + i < 0 || x + i >= WIDTH) continue;
                int at = (y + j) * WIDTH + x + i;
                if (sprites[at] > 0) continue;
                int u = (tile & 2048) == 0 ? i : width - 1 - i;
                int pixel = ringArt[base + (u & 8) * 8 + v * 4 + ((u & 7) >> 1)];
                int ink = (pixel >> ((1 - (u & 1)) * 4)) & 15;
                if (ink != 0) screen[at] = md[ink | palette];
            }
        }
    }

    // Use the same RGB output as the reference captures. PicoDrive
    // expands the Mega Drive and 32X colours differently before
    // BizHawk 2.11's waterbox/picodrive/bizhawk.c expands the channels.
    static int planeColour(int word) {
        int colour = ((word & 14) << 12) | ((word & 224) << 3) | ((word & 3584) >>> 7);
        return rgb(colour | ((colour >>> 4) & 0x861));
    }

    private void colours(RomByteReader rom, int offset, int first, int count) {
        for (int i = 0; i < count; i++) {
            int word = rom.readU16BE(offset + 2 * i);
            int colour = ((word & 31) << 11) | ((word & 992) << 1) | ((word >>> 10) & 31);
            mars[first + i] = mars[first + i + 128] = rgb(colour);
        }
    }

    private static int rgb(int colour) {
        int red = (colour >>> 8 & 248) | (colour >>> 13 & 7);
        int green = (colour >>> 3 & 250) | (colour >>> 9 & 3);
        int blue = (colour << 3 & 248) | (colour >>> 2 & 7);
        return (red << 16) | (green << 8) | blue;
    }
}

package com.openggf.game.crackers;

import com.openggf.data.RomByteReader;
import com.openggf.graphics.SpriteSatEntry;
import com.openggf.level.Pattern;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** ROM animation, pattern lists and six-byte sprite pieces for the two linked players. */
final class CrackersSprites {
    private record Sheet(int index, int maps, int art) {}
    private record ArmPose(int index, int dx, int dy, int flips) {}

    private final RomByteReader rom;
    private final Pattern[] patterns;
    private final Map<Integer, Pattern> tiles = new HashMap<>();
    private final Sheet[] bodies = new Sheet[2], arms = new Sheet[2];

    CrackersSprites(RomByteReader rom, Pattern[] patterns) {
        this.rom = rom;
        this.patterns = patterns;
        for (int i = 0; i < 2; i++) {
            int entry = 0xC84A + i * 4;
            bodies[i] = new Sheet(rom.readU32BE(entry + 0x20), rom.readU32BE(entry + 0x60),
                    rom.readU32BE(entry + 0x40));
            // loc_B7DA / loc_BBF0 use a separate index for the nearer arm.
            int p = i == 0 ? 0xB7E0 : 0xBBF6;
            arms[i] = new Sheet(rom.readU32BE(p), rom.readU32BE(p + 6), rom.readU32BE(p + 12));
        }
    }

    void append(CrackersSession session, List<SpriteSatEntry> out) {
        var tether = Tether.from(session);
        player(session, session.first, tether, out);
        player(session, session.second, tether, out);
        int flags = (tether.stagger ? session.second.arm : session.first.arm).flips();
        tether(tether, session.tetherPhase, (flags & 0x80) != 0, session.cameraX, session.cameraY, out);
    }

    private void player(CrackersSession s, CrackersPlayer p, Tether tether, List<SpriteSatEntry> out) {
        int who = p.second ? 1 : 0;
        var arm = armPose(p.arm, p.second, tether);
        if (p.armVisible && arm != null) {
            int x = (p.arm.x() >> 16) - s.cameraX + ((arm.flips & 8) == 0 ? arm.dx : -arm.dx);
            int y = (p.arm.y() >> 16) - s.cameraY + ((arm.flips & 16) == 0 ? arm.dy : -arm.dy);
            append(out, arms[who], arm.index, x, y, arm.flips, who);
        }
        if (!p.bodyVisible) return;
        int x = p.centreX() - s.cameraX, y = p.centreY() - s.cameraY;
        append(out, bodies[who], p.frame * 4, x, y, p.flips, who);
        if (p.second) tail(s, p, out, p.tail.x() - s.cameraX, p.tail.y() - s.cameraY);
    }

    // word_B448 / word_B840 dispatch by the previous body animation. The
    // walking arm can point along the tether even when the body is mirrored.
    private ArmPose armPose(CrackersPlayer.Arm a, boolean second, Tether tether) {
        int pose = a.animation(), phase = a.index();
        int flips = a.flips();
        boolean odd = (phase & 1) != 0;
        if (pose == 0) {
            if (second) return phase == 2 ? new ArmPose(0x64, -7, -10, flips) : new ArmPose(0x5C, -12, -18, flips);
            return phase == 2 ? null : new ArmPose(0x14, -11, -6, flips);
        }
        if (pose >= 2 && pose <= 8) {
            if (a.pull() != 0) {
                int slot = ((a.angle() + 8) >> 3) & 0x1E;
                return new ArmPose(rom.readU16BE((second ? 0xB8D0 : 0xB4CC) + slot),
                        0, tether.armOffset(second, flips), 0);
            }
            return fromTable(armTable(second, pose), phase, flips);
        }
        if (pose >= 10 && pose <= 16) {
            return switch (pose) {
                case 10 -> second ? new ArmPose(0xA8, -16, -18, flips) : new ArmPose(0x6C, odd ? -15 : -14, -13, flips);
                case 12 -> second ? new ArmPose(0xAC, -16, -23, flips) : new ArmPose(0x70, odd ? -3 : -2, odd ? -9 : -10, flips);
                case 14 -> second ? new ArmPose(0xB0, -18, -16, flips) : new ArmPose(0x74, -13, odd ? -7 : -8, flips);
                default -> second ? new ArmPose(0xB4, -16, -24, flips) : new ArmPose(0x78, odd ? -2 : -3, odd ? -11 : -12, flips);
            };
        }
        if (pose == 0x14) {
            return second ? new ArmPose(0x5C, phase < 20 ? -12 : -13, -18, flips)
                    : new ArmPose(rom.readU16BE(0xB69A + phase * 2), -22, -12, flips);
        }
        if (pose == 0x16 || pose == 0x18) return fromTable(armTable(second, pose), phase, flips);
        if (pose >= 0x1C && pose <= 0x2C) {
            if (pose == 0x1C) return new ArmPose(0xBC, -3, second ? -5 : -13, flips);
            return switch ((pose - 0x1E) & 6) {
                case 0 -> new ArmPose(0xBC, odd ? -2 : 0, second ? -5 : -13, flips);
                case 2 -> new ArmPose(0xC0, odd ? 3 : 4, odd ? -24 : -25, flips);
                case 4 -> new ArmPose(0xC4, -5, odd ? -21 : -23, flips);
                default -> new ArmPose(0xC8, odd ? -17 : -18, odd ? -9 : -10, flips);
            };
        }
        return null;
    }

    // Walking and balancing entries both start with a relative pose table reference.
    private int armTable(boolean second, int pose) {
        int table = second ? 0xB840 : 0xB448;
        int address = table + rom.readS16BE(table + pose) + 2;
        return address + rom.readS16BE(address);
    }

    private ArmPose fromTable(int table, int phase, int flips) {
        int offset = table + phase * 8;
        return new ArmPose(rom.readU16BE(offset), rom.readS16BE(offset + 2), rom.readS16BE(offset + 4), flips);
    }

    private void tail(CrackersSession s, CrackersPlayer p, List<SpriteSatEntry> out, int x, int y) {
        // word_BC56. The normal walk frames already include the tails.
        int dx, dy, frame, flips = p.flips, anchor = p.flips;
        switch (p.animation) {
            case 0, 0x14, 0x16, 0x18, 0x1C -> {
                frame = 0x76 + (p.tailPhase >> 3);
                dx = -36;
                dy = -18;
            }
            case 10, 12, 14, 16, 0x26, 0x28, 0x2A, 0x2C -> {
                frame = 0x67;
                dx = -16;
                dy = 0;
                flips = p.phase < 256 ? 0 : 0x18;
            }
            case 0x12 -> {
                // sub_42CE rounds to a sixteenth using the same tangent
                // samples as sub_41AA. loc_BCF0 then rounds to an octant.
                int direction = (s.link.angle(p.tail.vx() >> 16, p.tail.vy() >> 16) + 8) & 0xF0;
                int octant = ((direction + 0x10) & 0xE0) >>> 2;
                int entry = 0xBD36 + octant;
                dx = rom.readS16BE(entry);
                dy = rom.readS16BE(entry + 2);
                int sequence = rom.readU16BE(entry + 4);
                flips = anchor = rom.readU16BE(entry + 6);
                frame = rom.readU16BE(0xBD76 + sequence + ((p.phase >>> 8) & 0x1E));
            }
            case 0x2E -> {
                frame = rom.readU16BE(0xBDFC + (p.phase >>> 8) * 2);
                dx = -32;
                dy = -4;
            }
            default -> { return; }
        }
        append(out, bodies[1], frame * 4, x + ((anchor & 8) == 0 ? dx : -dx),
                y + ((anchor & 16) == 0 ? dy : -dy), flips, 1);
    }

    // sub_8736 uses the same list format. Both field characters carry
    // their final pattern base in the list and in the sprite mapping.
    void field(List<SpriteSatEntry> out, int who, int frame, int x, int y, int flips) {
        int base = 0x87BC + 4 * who;
        var sheet = new Sheet(rom.readU32BE(base + 0x20), rom.readU32BE(base + 0x60),
                rom.readU32BE(base + 0x40));
        append(out, sheet, frame * 4, x, y, flips, 0);
    }

    // loc_C7E0 and sub_CA3C. Each list gives a little-endian word count,
    // source word address, destination byte offset and continuation word.
    private void append(List<SpriteSatEntry> out, Sheet sheet, int index, int x, int y, int flips, int who) {
        int shift = who * 0x21;
        int list = sheet.art + rom.readU16BE(sheet.index + index + 2);
        do {
            int count = rom.readU8(list) + (rom.readU8(list + 1) << 8);
            int source = (rom.readU32BE(list + 2) & 0x7FFFFF) * 2;
            int target = rom.readU16BE(list + 6) / 32 + shift;
            if ((count & 15) != 0) throw new IllegalStateException("Partial sprite pattern");
            for (int tile = 0; tile < count / 16; tile++) {
                patterns[target + tile] = tiles.computeIfAbsent(source + tile * 32, this::tile);
            }
            list += 10;
        } while (rom.readU16BE(list - 2) == 0);
        int map = sheet.maps + rom.readU16BE(sheet.index + index);
        mapping(out, map, x, y, flips, shift);
    }

    private Pattern tile(int address) {
        var tile = new Pattern();
        tile.fromSegaFormat(rom.slice(address, 32));
        return tile;
    }

    void mapping(List<SpriteSatEntry> out, int map, int x, int y, int flips, int shift) {
        // loc_17FC and its three mirrored variants.
        do {
            int size = rom.readU8(map);
            int dx = (byte) rom.readU8(map + 4), dy = (byte) rom.readU8(map + 1);
            if ((flips & 8) != 0) dx = -dx - ((size >> 2) + 1) * 8;
            if ((flips & 16) != 0) dy = -dy - ((size & 3) + 1) * 8;
            int word = (rom.readU16BE(map + 2) + shift) ^ (flips << 8);
            // loc_1828 keeps off-screen pieces off the sprite mask coordinate.
            int screenX = ((x + dx + 128) & 0x1FF) - 128;
            out.add(piece(screenX == -128 ? -127 : screenX, wrap(y + dy), size, word));
            map += 6;
        } while (rom.readU8(map - 1) == 0);
    }

    // loc_17FC submits signed centres in the native nine-bit sprite range.
    private static int wrap(int value) {
        return ((value + 128) & 0x1FF) - 128;
    }

    static SpriteSatEntry piece(int x, int y, int size, int word) {
        return SpriteSatEntry.of(x, y, (size >> 2) + 1, (size & 3) + 1, word & 0x7FF,
                (word >> 13) & 3, (word & 0x800) != 0, (word & 0x1000) != 0, (word & 0x8000) != 0, false);
    }

    // loc_CEF2 tests the display parity before sub_9514 waits on
    // the stage card (loc_9720 / loc_991E). Preserve that pose until
    // the next tether update, however long the card stays up.
    record Tether(int x, int y, int dx, int dy, boolean stagger) {
        static Tether from(CrackersSession s) {
            return between(s.startX, s.startY, s.endX, s.endY, s.stagger);
        }

        static Tether between(int x, int y, int endX, int endY, boolean stagger) {
            int dx = (endX - x) >> 3, dy = (endY - y) >> 3;
            return new Tether(x + (stagger ? dx >> 1 : 0), y + (stagger ? dy >> 1 : 0), dx, dy, stagger);
        }

        // loc_B4A2 jumps straight to loc_CA8A. Unlike loc_B8A2 it never
        // selects the body's flip flags. The vertical offset therefore
        // uses bit 4 of the fractional Y left after the eighth star.
        int armOffset(boolean second, int flips) {
            int anchor = second ? flips : y + 8 * dy;
            return (anchor & 16) == 0 ? -2 : 2;
        }
    }

    void tether(Tether line, int phase, boolean high, int cameraX, int cameraY, List<SpriteSatEntry> out) {
        int x = line.x, y = line.y;
        for (int i = 0; i < 8; i++) {
            int word = rom.readU16BE(0xCF90 + ((phase + i) % 14) * 2);
            if (high) word |= 0x8000;
            // loc_CF7E still submits the transparent phases. They count
            // against the sprite limit on lines crossed by scattered rings.
            int screenX = wrap((x >> 16) - cameraX - 4);
            out.add(piece(screenX == -128 ? -127 : screenX, wrap((y >> 16) - cameraY - 4), 0, word));
            x += line.dx;
            y += line.dy;
        }
    }
}

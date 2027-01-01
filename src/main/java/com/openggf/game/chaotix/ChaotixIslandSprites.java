package com.openggf.game.chaotix;

import com.openggf.data.RomByteReader;
import com.openggf.game.chaotix.ChaotixSprites.Actor;
import com.openggf.game.chaotix.ChaotixSprites.Scene;
import com.openggf.game.chaotix.ChaotixTether.Point;

import java.util.ArrayList;
import java.util.List;

/** Build the island's drawable list from the live pair, independently of the reference recorder. */
final class ChaotixIslandSprites {
    private static final int[] EMPTY = {};
    // ObjMightyArm and ObjKnucklesArm (main.asm:20160-20202, 21447-21489).
    // A row points to data, never to code. Motion is an even byte index.
    private static final int[] MIGHTY = {
            0xC17C, 0xC1B8, 0xC1FE, 0xC244, 0xC28A, 0xC2D0, 0xC302, 0xC334, 0xC366,
            0, 0, 0xC3D2, 0xC3F4, 0xC432, 0, 0xC464, 0xC492, 0xC4C0, 0xC4EE,
            0xC51C, 0xC53E, 0xC560, 0xC582, 0, 0, 0xC61E, 0, 0, 0xC17C, 0xC17C,
            0xC17C, 0xC17C, 0xC672
    };
    private static final int[] KNUCKLES = {
            0xC796, 0xC7FA, 0xC88E, 0xC922, 0xC9B6, 0xCA4A, 0xCA9E, 0xCAF2, 0xCB46,
            0, 0, 0, 0, 0, 0xC7D2, 0xC854, 0xC8E8, 0xC97C, 0xCA10, 0xCA7C, 0xCAD0,
            0xCB24, 0xCB78, 0, 0, 0, 0, 0, 0xC796, 0xC796, 0xC796, 0xC796, 0, 0, 0, 0, 0
    };

    private final RomByteReader rom;
    private final int armOffset;
    private final int linkOffset;

    ChaotixIslandSprites(RomByteReader rom) {
        this.rom = rom;
        boolean europe = rom.readU8(0x1F0) == 'A';
        armOffset = europe ? 0x3A : 0;
        linkOffset = europe ? 0x12 : 0;
    }

    Scene build(ChaotixIsland game, int tick) {
        var actors = new ArrayList<Actor>();
        player(actors, game.first);
        player(actors, game.second);
        if (game.showHold) {
            // loc_8916EA. The hand marker blinks above the CPU partner.
            actors.add(new Actor(52, game.linkB.x() + 24, game.linkB.y() - 32, 19, 0x2600, 256, 256, EMPTY));
        }
        if (game.band != null) band(actors, game, tick);
        game.objects.sprites(actors, game.cameraX, game.cameraY);
        game.dust.draw(actors);
        int items = game.first.showShoes() || game.second.showShoes() ? 2 : 0;
        var hud = new ChaotixHud(game.objects.score, game.timer, game.objects.balance & 0xFFFF, 0, items);
        return new Scene(game.cameraX, game.cameraY, game.first.type.sheet, game.second.type.sheet, hud, actors);
    }

    private void player(List<Actor> actors, ChaotixPlayer p) {
        int layer = p.layer;
        int sheet = p.type.sheet;
        actors.add(new Actor(layer, p.cx(), p.cy(), p.mapping, (sheet << 8) | p.flips, p.scale, p.scale, EMPTY));
        boolean knuckles = sheet == ChaotixCharacter.KNUCKLES;
        int frame = p.poseFrame;
        int flags = p.flips;
        int x, y, pose;
        boolean stretched = p.pull != 0;
        if (p.pose == 0x34) {
            // loc_88C642 / loc_88CC64. Both bracing poses point at the link.
            int grip = (knuckles ? 0xCC82 : 0xC660) + armOffset + (frame & 4);
            x = rom.readS16BE(grip);
            y = rom.readS16BE(grip + 2);
            pose = 0;
            stretched = true;
        } else if (p.pose == 0x14) {
            if (knuckles) {
                if ((frame & 8) == 0) return;
                int entry = 0xCBDE + armOffset + (p.idleArm & 14);
                x = -17;
                y = -7;
                flags = (flags & ~1) | rom.readU8(entry);
                pose = rom.readU8(entry + 1);
            } else {
                if (frame < 2) return;
                x = -10;
                y = -6;
                pose = rom.readU16BE(0xC3C0 + armOffset + ((frame - 2) & 3) * 2);
            }
            stretched = false;
        } else if (!knuckles && p.pose == 0x1C) {
            x = 10;
            y = -3;
            pose = 0xBC;
            stretched = false;
        } else {
            int[] tables = knuckles ? KNUCKLES : MIGHTY;
            int row = p.pose >>> 1;
            if (row >= tables.length || tables[row] == 0) return;
            if (!knuckles && (p.pose == 0 && (frame & 6) == 2 || p.pose == 0x1A && frame == 2)) return;
            // loc_928C5E uses a 10-byte row with two grips. sub_928CDE
            // has only the 6-byte pose, even if the band is under tension.
            boolean two = p.pose <= 16 || p.pose >= 0x38 && p.pose < 0x40;
            stretched &= two;
            int data = tables[row] + armOffset + frame * (two ? 10 : 6) + (two && !stretched ? 4 : 0);
            x = rom.readS16BE(data);
            y = rom.readS16BE(data + 2);
            pose = stretched ? 0 : rom.readU16BE(data + 4);
            flags ^= pose >>> 14;
            if (!knuckles && p.pose == 0x1A) flags ^= (pose >> 10) & 3;
        }
        // sub_928BEC adds the first piece's offsets, with the *body's*
        // orientation, before applying the directed grip vector.
        int piece = p.mapping - 0x2700000;
        x = (x + (byte) rom.readU8(piece + 1)) * 256 / p.scale;
        y = (y + (byte) rom.readU8(piece)) * 256 / p.scale;
        if ((p.flips & 1) != 0) x = -x;
        if ((p.flips & 2) != 0) y = -y;
        if (stretched) {
            int base = (knuckles ? 0xC704 : 0xC0D6) + armOffset + (((p.direction + 8) & 240) >> 1);
            x += rom.readS16BE(base) * 256 / p.scale;
            y += rom.readS16BE(base + 2) * 256 / p.scale;
            pose = rom.readU16BE(base + 4);
            flags = (flags & 4) | (pose >>> 14);
        }
        int animation = ((pose << 6) & 0xFF00) | flags;
        actors.add(new Actor(layer - 4, p.cx() + x, p.cy() + y, 0x108 + sheet, animation, p.scale, p.scale, EMPTY));
    }

    // loc_8917F6..loc_8919F0. The display list is built before player
    // movement. A straight line advances by an arithmetic eighth per bead.
    private void band(List<Actor> actors, ChaotixIsland game, int tick) {
        var update = game.band;
        int index = Math.min(15, update.link().distance() / 10 - 2);
        if (index < 0 || game.second.routine == ChaotixPlayer.RECALLING) return;
        int scale = rom.readU16BE(0x117B6 + linkOffset + index * 2);
        Point a = game.linkA, b = game.linkB;
        var route = update.tether().route();
        if (route.first() == null) {
            int dx = (b.x() - a.x()) >> 3;
            int dy = (b.y() - a.y()) >> 3;
            for (int i = 1; i <= 7; i++, tick += 8) {
                bead(actors, a.translated(i * dx, i * dy), tick, update.angles().first(), scale);
            }
        } else {
            Point c = route.first().point();
            Point d = route.second() == null ? c : route.second().point();
            bead(actors, midpoint(a, c), tick, update.angles().first(), scale);
            bead(actors, midpoint(c, d), tick + 8, -1, scale);
            bead(actors, midpoint(d, b), tick + 16, update.angles().second(), scale);
        }
    }

    private static Point midpoint(Point a, Point b) {
        return new Point((a.x() + b.x()) >> 1, (a.y() + b.y()) >> 1);
    }

    private void bead(List<Actor> actors, Point at, int tick, int angle, int scale) {
        int offset = angle < 0 ? -64 : ((angle + 32) & 64);
        int pose = rom.readU16BE(0x11A3E + linkOffset + offset + (tick & 62));
        actors.add(new Actor(60, at.x(), at.y(), 0x11D, pose, scale, scale, EMPTY));
    }
}

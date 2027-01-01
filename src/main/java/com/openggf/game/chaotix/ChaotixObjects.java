package com.openggf.game.chaotix;

import com.openggf.data.RomByteReader;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Static objects in the Isolated Island tutorial, in the order of the cartridge's object list. */
final class ChaotixObjects {
    // GetPointDistance and off_89AF62 (main.asm:50734-50752, 49715-49883).
    // Bit number = left | above << 1 | steeper-than-wide << 2.
    private static final int[] DIRECTIONS = {0xCC, 0x33, 0x0A, 0x05, 0xC8, 0xC4, 0x22, 0x11};
    private final List<Placement> objects = new ArrayList<>();
    private final RomByteReader rom;
    private final int springBase;
    private final int programOffset;
    private final int explosion;
    private int sign;
    final List<Ring> rings = new ArrayList<>();
    int balance;
    int score;

    boolean cleared() { return sign != 0; }

    static final class Ring {
        final int x, y;
        int collected = -1;

        Ring(int x, int y) {
            this.x = x;
            this.y = y;
        }

        boolean overlaps(ChaotixPlayer p) {
            return p.routine != ChaotixPlayer.RECALLING && Math.abs(p.cx() - x) < 8 + p.width
                    && Math.abs(p.cy() - y) < 8 + p.height;
        }
    }

    private static final class Placement {
        final int x, y, kind, subtype;
        int age = -1;
        int broken = -1;

        Placement(int x, int y, int kind, int subtype) {
            this.x = x;
            this.y = y;
            this.kind = kind;
            this.subtype = subtype;
        }

        int springType() {
            return kind == 0x308 ? 1 : subtype >>> 8;
        }
    }

    // GetStageObjLayout (main.asm:7202-7229) follows four tables. The first two
    // stay in the program bank, the last two may point into the data bank.
    ChaotixObjects(RomByteReader rom, ChaotixMap.Stage stage) throws IOException {
        this.rom = rom;
        boolean europe = rom.readU8(0x1F0) == 'A';
        programOffset = europe ? 0x86 : 0;
        explosion = europe ? 0x2C0E8 : 0x2C052;
        springBase = europe ? 0x2D9B0E : 0x2D9AFA;
        int attraction = pointer((europe ? 0x4F00 : 0x4EEA) + stage.attraction() * 4);
        int level = pointer(attraction + stage.level() * 4);
        int layout = pointer(pointer(level + stage.time() * 2));
        for (int i = 0; i < 256; i++, layout += 8) {
            int x = rom.readU16BE(layout);
            if (x == 0xFFFF) return;
            int y = rom.readU16BE(layout + 2);
            int kind = rom.readU16BE(layout + 4);
            int code = rom.readU16BE(layout + 6);
            if (kind != 0x24) {
                objects.add(new Placement(x, y, kind, code));
                continue;
            }
            // Obj2_0024 (main.asm:34006-34051). The low byte selects a
            // shape, the high nibble mask admits each of its four rings.
            int shape = (europe ? 0x121B6 : 0x121A4) + (code & 255) * 16;
            if ((code & 256) != 0) rings.add(new Ring(x, y));
            for (int bit = 512; bit <= 2048; bit <<= 1, shape += 4) {
                if ((code & bit) != 0) rings.add(new Ring(x + rom.readS16BE(shape), y + rom.readS16BE(shape + 2)));
            }
        }
        throw new IOException("Unterminated Chaotix object layout");
    }

    private int pointer(int slot) throws IOException {
        int p = rom.readU32BE(slot) & 0xFFFFFF;
        if (p < 0x880000 || p >= 0xA00000) throw new IOException("Invalid Chaotix object table");
        return p - (p < 0x900000 ? 0x880000 : 0x700000);
    }

    void step(ChaotixPlayer first, ChaotixPlayer second, int cameraX, int cameraY) {
        if (cleared()) sign++;
        // sub_892422 and sub_892740. The HUD sees a shared pickup only once.
        for (Ring ring : rings) {
            if (ring.collected >= 0) ring.collected++;
            else if (ring.overlaps(first) || ring.overlaps(second)) {
                ring.collected = 0;
                balance++;
            }
        }
        if (balance > 255) {
            score += 200 * (balance - 255);
            balance = 255;
        }
        for (var object : objects) {
            switch (object.kind) {
                // Obj2_0374 (main.asm:64655-64749). Both characters can hit
                // the sign, but it only awards one hit on the first contact.
                case 0x314 -> {
                    if (!cleared() && (reaches(object, first) || reaches(object, second))) sign = 1;
                }
                case 0x10C -> monitor(object, first, second, cameraX, cameraY);
                case 0x74, 0x78 -> {
                    switchPath(object, first);
                    switchPath(object, second);
                }
                case 0x164, 0x308 -> {
                    if (object.age >= 0 && springFrame(object, ++object.age) < 0) object.age = -1;
                    boolean hit = spring(object, first);
                    hit |= spring(object, second);
                    // StageObjects entry $308 is labelled Obj2_0368
                    // (main.asm:33988, 64529-64649). Its subtype changes both paths.
                    if (hit && object.age < 0) object.age = 0;
                    if (hit && object.kind == 0x308) {
                        first.path((object.subtype & 1) != 0);
                        second.path((object.subtype & 1) != 0);
                    }
                }
            }
        }
    }

    // Obj_Spring, Obj2_0368 and Obj2_0374. The slots are 32X mappings
    // even though the ring graphics come from a different plane.
    void sprites(List<ChaotixSprites.Actor> actors, int cameraX, int cameraY) {
        for (var o : objects) {
            if (o.kind == 0x10C) {
                monitorSprites(o, actors);
                continue;
            }
            if (o.x < cameraX - 64 || o.x > cameraX + 384 || o.y < cameraY - 64 || o.y > cameraY + 304) continue;
            int sprite, animation;
            if (o.kind == 0x164 || o.kind == 0x308) {
                int type = o.springType();
                int slot = springBase - 0x60 + 4 * type;
                if (o.age >= 0) {
                    slot = springBase + 0x120 + 4 * springFrame(o, o.age);
                }
                sprite = 0x1000000 | rom.readU32BE(slot);
                animation = 0x1100;
            } else if (o.kind == 0x314) {
                int index = 2 * o.subtype;
                sprite = sign == 0 ? 0x2E : sign == 1 ? 0x62E : 0x2F;
                animation = rom.readU16BE(programOffset + (sign < 2 ? 0x23AF4 : 0x23B7C) + index);
                if (sign > 21) {
                    int script = rom.readU32BE(programOffset + 0x23AE8 + index * 2) - 0x880000;
                    animation = frame(script, sign - 22) << 8;
                }
            } else continue;
            actors.add(new ChaotixSprites.Actor(128, o.x, o.y, sprite, animation, 256, 256, NO_EXTRA));
        }
    }

    private static final int[] NO_EXTRA = {};

    private int springFrame(Placement o, int age) {
        int script = rom.readU32BE(springBase + 0xC0 + 4 * o.springType()) - 0x700000;
        return frame(script, age);
    }

    // sub_89B982 / sub_89BA24. The scripts have duration and frame
    // pairs, followed by a notification (80) or a restart (81).
    private int frame(int start, int age) {
        int initial = age;
        for (int p = start; p < start + 128; p += 2) {
            int duration = rom.readU8(p);
            if (duration == 0x80) return -1;
            if (duration == 0) throw new IllegalStateException("Zero-length island animation");
            if (duration == 0x81) {
                if (p == start) throw new IllegalStateException("Empty island animation loop");
                age %= initial - age;
                p = start - 2;
                continue;
            }
            if (age < duration) return rom.readU8(p + 1);
            age -= duration;
        }
        throw new IllegalStateException("Unknown island animation");
    }

    private static boolean reaches(Placement o, ChaotixPlayer p) {
        return Math.abs(p.cx() - o.x) < p.width + 12 && Math.abs(p.cy() - o.y) < p.height + 32;
    }

    // Both tutorial monitors are speed shoes. sub_8B1786 and
    // CheckObjOnScreen admit the centre in a 640 x 448 window. A return
    // restarts the screen animation but keeps the broken shell.
    private static void monitor(Placement o, ChaotixPlayer a, ChaotixPlayer b, int cameraX, int cameraY) {
        if (o.broken >= 0) o.broken++;
        if (Math.abs(o.x - cameraX - 160) > 320 || Math.abs(o.y - cameraY - 112) > 224) {
            o.age = -1;
            return;
        }
        o.age++;
        if (o.broken < 0) hitMonitor(o, a);
        if (o.broken < 0) hitMonitor(o, b);
    }

    // ObjMonitor_CheckPlayer1, ObjMonitor_CheckPlayer2 (main.asm:39400-39467).
    // sub_8A304E bounces the attacker only in the two octants above the box.
    // GetPointDistance assigns a diagonal tie to the side.
    private static void hitMonitor(Placement o, ChaotixPlayer p) {
        int dx = p.cx() - o.x, dy = p.cy() - o.y;
        if (p.routine == ChaotixPlayer.RECALLING ||
                Math.abs(dx) >= p.width + 16 || Math.abs(dy) >= p.height + 16) return;
        if ((p.status & 16) == 0) {
            solid(o, p);
            return;
        }
        if (-dy > Math.abs(dx)) p.vy = launch(p.vy, -p.vy - 0x4000);
        // ObjMonitor_SpeedShoes and loc_8901A6. The timer is per player.
        p.shoes += 0x4B0;
        o.broken = 0;
    }

    // ObjMonitor (main.asm:39063-39178), ObjMonitorItem and Obj3_0048.
    // The icon outlives the monitor and moves independently for 60 steps.
    private void monitorSprites(Placement o, List<ChaotixSprites.Actor> actors) {
        if (o.age >= 0) {
            int slot = programOffset + 0x1490A + 11 * 4;
            if (o.broken < 0) {
                int table = rom.readU32BE(programOffset + 0x148DE + 4 * o.subtype) - 0x880000;
                slot = table + 4 * frame(programOffset + 0x14A1E, o.age);
            }
            actors.add(new ChaotixSprites.Actor(112, o.x, o.y, rom.readU32BE(slot) | 0x1000000,
                    0x1200, 256, 256, NO_EXTRA));
        }
        int age = o.broken;
        if (age < 0 || age > 70) return;
        int pose = age < 60 ? frame(programOffset + 0x2385C, age) << 8 : rom.readU16BE(programOffset + 0x237FC);
        actors.add(new ChaotixSprites.Actor(0, o.x, o.y - Math.min(age + 1, 60),
                age == 70 ? 0x612 : 0x12, pose, 256, 256, NO_EXTRA));
        int blast = frame(explosion, age);
        if (blast >= 0 && o.age >= 0) {
            actors.add(new ChaotixSprites.Actor(128, o.x, o.y, 0x1C, blast << 8, 256, 256, NO_EXTRA));
        }
    }

    // Obj_PathSwapperH +$08 and Obj_PathSwapperV, both tutorial variants.
    private static void switchPath(Placement o, ChaotixPlayer p) {
        if (Math.abs(p.cx() - o.x) >= 32 + p.width || Math.abs(p.cy() - o.y) >= 32 + p.height) return;
        p.path(o.kind == 0x74 ? p.cx() >= o.x : o.subtype == 2);
    }

    // sub_89B6A6, sub_88F980, Obj_Spring. Resolve the shallower axis
    // first, including its one-pixel Y bias, then test the launch face.
    private static boolean solid(Placement o, ChaotixPlayer p) {
        int dx = p.cx() - o.x, dy = p.cy() - o.y;
        int across = 16 + p.width - Math.abs(dx), down = 16 + p.height - Math.abs(dy);
        if (across <= 0 || down <= 0) return false;
        if (down < across) {
            if ((p.routine == ChaotixPlayer.JUMPING || p.routine == ChaotixPlayer.FALLING) && p.vy < 0) {
                return false;
            }
            p.y += ((dy > 0 ? down : -down) + 1) << 16;
            p.vy = p.angle = 0;
            p.status |= 0x401;
            if (p.routine != ChaotixPlayer.GROUND) p.landOn(0);
        } else {
            p.x += (dx > 0 ? across : -across) << 16;
            p.vx = p.speed = 0;
        }
        return true;
    }

    private boolean spring(Placement o, ChaotixPlayer p) {
        if (!solid(o, p)) return false;
        int dx = p.cx() - o.x, dy = p.cy() - o.y;
        int side = (dx < 0 ? 1 : 0) | (dy < 0 ? 2 : 0) | (Math.abs(dy) > Math.abs(dx) ? 4 : 0);
        int type = o.springType();
        if ((DIRECTIONS[type & 7] & (1 << side)) == 0) return false;
        int x = springBase + type * 4;
        p.vx = launch(p.vx, rom.readU32BE(x));
        p.vy = launch(p.vy, rom.readU32BE(x + 0x60));
        p.routine = ChaotixPlayer.FALLING;
        return true;
    }

    // sub_88FB26 (main.asm:30102-30165). Crossing zero discards the incoming speed.
    private static int launch(int speed, int impulse) {
        int result = speed + impulse;
        return Math.clamp((result ^ speed) < 0 ? impulse : result, -0x100000, 0x100000);
    }
}

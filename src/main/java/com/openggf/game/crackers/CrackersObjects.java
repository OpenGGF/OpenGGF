package com.openggf.game.crackers;

import com.openggf.data.RomByteReader;
import com.openggf.graphics.SpriteSatEntry;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** The two side-scrolling placement lists at off_8C20, in cartridge order. */
final class CrackersObjects {
    private final RomByteReader rom;
    private final List<Placement> placements = new ArrayList<>();
    private final List<Placement> active = new ArrayList<>();
    private final ArrayDeque<SpringCursor> free = new ArrayDeque<>();
    private final CrackersMotion motion;
    private final CrackersTerrain terrain;
    private final List<Ring> rings = new ArrayList<>();
    private final int capacity;

    CrackersObjects(RomByteReader rom, CrackersStage stage, CrackersTerrain terrain, CrackersMotion motion) {
        this.terrain = terrain;
        this.motion = motion;
        // sub_15D0 has 64 entries. sub_BE72 uses six for the pair,
        // sub_D1E0 eight for the link, sub_EFD4 one for the clock
        // and loc_ED36 two more for the tower palette cycles.
        capacity = 64 - 6 - 8 - 1 - (stage == CrackersStage.TECHNO_TOWER ? 2 : 0);
        this.rom = rom;
        int start = rom.readU32BE(stage == CrackersStage.SPEED_SLIDER ? 0x8C20 : 0x8C24);
        for (int pos = start; rom.readU16BE(pos) != 0xFFFF; pos += 8) {
            placements.add(new Placement(rom, pos));
        }
    }

    CrackersObjects(CrackersObjects source) {
        rom = source.rom;
        motion = source.motion;
        terrain = source.terrain;
        capacity = source.capacity;
        for (var obj : source.placements) placements.add(new Placement(obj));
        // Preserve activation order independently of placement order, and
        // the retired cursors in the exact order sub_1980 will reuse them.
        for (var obj : source.active) active.add(placements.get(obj.ordinal));
        for (var cursor : source.free) free.addLast(new SpringCursor(cursor));
        for (var ring : source.rings) rings.add(new Ring(ring));
    }

    // sub_F1CA / sub_F136 activate an inclusive two-screen rectangle
    // centred on the camera. sub_D20A runs after the two player updates.
    void update(CrackersSession session) {
        // sub_F136 appends arrivals before loc_F2D0 retires departures.
        for (var obj : placements) {
            if (active.size() + rings.size() >= capacity) break;
            if (obj.cursor == null && obj.inRange(session)) {
                obj.cursor = free.isEmpty() ? new SpringCursor() : free.pop();
                obj.map = obj.initialMap;
                obj.animating = false;
                active.add(obj);
            }
        }
        for (var it = active.iterator(); it.hasNext(); ) {
            var obj = it.next();
            obj.touch(session.first);
            obj.touch(session.second);
            if (obj.animating) obj.animate(rom);
            if (!obj.inRange(session)) {
                free.push(obj.cursor);
                obj.cursor = null;
                it.remove();
            }
        }
        for (var it = rings.iterator(); it.hasNext(); ) {
            var ring = it.next();
            if (--ring.life == 0) {
                it.remove();
                free.push(new SpringCursor());
                continue;
            }
            int dx = (ring.x >> 16) - session.cameraX, dy = (ring.y >> 16) - session.cameraY;
            ring.visible = dx >= -64 && dx < 384 && dy >= -64 && dy < 288;
            ring.advance(terrain);
        }
    }

    void append(CrackersSession session, CrackersSprites sprites, List<SpriteSatEntry> out) {
        for (var obj : active) {
            if (obj.map != 0) {
                sprites.mapping(out, obj.map, obj.x - session.cameraX, obj.y - session.cameraY,
                        (obj.attributes & 0xF800) >> 8, obj.attributes & 0x7FF);
            }
        }
    }

    // loc_CB90 / sub_CC5C scatter sixteen mirrored pairs in two
    // concentric groups. The centre loses its fraction on creation.
    private void hit(CrackersPlayer p) {
        p.hurt();
        for (int i = 0; i < 32 && active.size() + rings.size() < capacity; i++) {
            int angle = 0x88 + ((i >> 1) & 7) * 0x10;
            int shift = i < 16 ? 4 : 3;
            int vx = motion.sin(angle) << shift;
            int vy = motion.cos(angle) << shift;
            rings.add(new Ring(p.centreX() << 16, p.centreY() << 16, (i & 1) == 0 ? vx : -vx, vy));
            // The ring's lifetime replaces any retired spring cursor.
            free.pollFirst();
        }
    }

    // loc_E2BE runs newly appended rings in the same update as the hit.
    // Checks happen before gravity. Floor correction keeps the fraction.
    private static final class Ring {
        int x, y, vy, life = 255;
        final int vx;
        boolean visible;

        Ring(int x, int y, int vx, int vy) {
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
        }

        Ring(Ring source) {
            this(source.x, source.y, source.vx, source.vy);
            life = source.life;
            visible = source.visible;
        }

        void advance(CrackersTerrain terrain) {
            if (vy >= 0 && terrain.ringFloor(x >> 16, y >> 16)) {
                y = (y & ~(15 << 16)) - (1 << 16);
                vy = -vy - (-vy >> 2);
            }
            x += vx;
            vy += 0x1800;
            y += vy;
        }
    }

    int ringCount() {
        return rings.size();
    }

    // Same field order as CrackersLinkProbe.Record. No presentation state.
    int ringHash() {
        int hash = 1;
        for (var ring : rings) {
            hash = hash * 31 + ring.x;
            hash = hash * 31 + ring.y;
            hash = hash * 31 + ring.vx;
            hash = hash * 31 + ring.vy;
            hash = hash * 31 + ring.life;
        }
        return hash;
    }

    void appendRings(CrackersSession session, CrackersSprites sprites, List<SpriteSatEntry> out) {
        // loc_E2BE selects word_E334 with the free-running display clock.
        int map = 0xE334 + (session.displayTick & 12) * 2;
        for (var ring : rings) {
            if (ring.visible) {
                sprites.mapping(out, map, (ring.x >> 16) - session.cameraX,
                        (ring.y >> 16) - session.cameraY, 0, 0);
            }
        }
    }

    // sub_1980 reuses the most recent retirement first. sub_1918 and
    // sub_F136 initialise the new placement but leave the two animation
    // bytes at $26 intact. A different spring can resume at that offset
    // in its own script. Neither the old map nor the trigger survives.
    private static final class SpringCursor {
        int remaining, offset;

        SpringCursor() {}

        SpringCursor(SpringCursor source) {
            remaining = source.remaining;
            offset = source.offset;
        }
    }

    private final class Placement {
        final int ordinal = placements.size();
        final int x, y, kind, subtype, halfWidth, halfHeight;
        final int initialMap, attributes;
        int map;
        SpringCursor cursor;
        boolean animating;

        Placement(Placement source) {
            x = source.x;
            y = source.y;
            kind = source.kind;
            subtype = source.subtype;
            halfWidth = source.halfWidth;
            halfHeight = source.halfHeight;
            initialMap = source.initialMap;
            attributes = source.attributes;
            map = source.map;
            animating = source.animating;
            if (source.cursor != null) cursor = new SpringCursor(source.cursor);
        }

        Placement(RomByteReader rom, int row) {
            x = rom.readU16BE(row);
            y = rom.readU16BE(row + 2);
            kind = rom.readU16BE(row + 4);
            subtype = rom.readU8(row + 7);
            if (kind == 0x74 || kind == 0x78) {
                // loc_E356 and loc_E45A are invisible path switches.
                initialMap = attributes = 0;
                halfWidth = halfHeight = 32;
            } else {
                // All the placed springs and spikes in the April ROM share
                // these initialisation operands in the loc_D224 dispatch.
                int offset = 0xD226 + kind;
                int entry = offset + rom.readS16BE(offset);
                initialMap = rom.readU32BE(entry + 10);
                attributes = rom.readU16BE(entry + 18);
                halfWidth = rom.readU16BE(entry + 30);
                halfHeight = rom.readU16BE(entry + 36);
            }
        }

        boolean inRange(CrackersSession session) {
            return Math.abs(x - session.cameraX - 160) <= 320 && Math.abs(y - session.cameraY - 112) <= 224;
        }

        void touch(CrackersPlayer p) {
            int dx = p.centreX() - x, dy = p.centreY() - y;
            int overlapX = halfWidth + CrackersPlayer.HALF_WIDTH - Math.abs(dx);
            int overlapY = halfHeight + p.radiusY - Math.abs(dy);
            if (kind == 0x74 || kind == 0x78) {
                if (overlapX > 0 && overlapY > 0) switchPath(p, dx);
                return;
            }
            // sub_EA3E / loc_CAD4 resolve the shallower penetration. An
            // exact touch on that axis leaves the centre unchanged.
            if (overlapX <= 0 || overlapY <= 0) return;
            if (overlapX <= overlapY) {
                p.x += (dx > 0 ? overlapX : -overlapX) << 16;
            } else {
                p.y += (dy > 0 ? overlapY : -overlapY) << 16;
            }
            p.grounded = true;
            p.vx = p.vy = p.speed = 0;
            dx = p.centreX() - x;
            dy = p.centreY() - y;
            // sub_EB8C classifies the corrected point, with ties horizontal.
            int sector = (dx < 0 ? 1 : 0) | (dy < 0 ? 2 : 0) | (Math.abs(dy) > Math.abs(dx) ? 4 : 0);
            switch (kind) {
                case 0 -> { if (sector == 0 || sector == 2) launch(p, 0xF0000, 0); }
                case 8, 0x3C -> {
                    if (sector >= 6) launch(p, 0, kind == 8 ? -0xF0000 : -0xA0000);
                }
                case 0x14 -> {
                    if (sector == 0 || sector == 2 || sector >= 6) launch(p, 0xA8F98, -0xA8F98);
                }
                case 0x18 -> {
                    if (sector == 1 || sector == 3 || sector >= 6) launch(p, -0xA8F98, -0xA8F98);
                }
                case 0x54 -> { if (sector >= 6) hit(p); }
                case 0x58 -> { if (sector == 4 || sector == 5) hit(p); }
                case 0x64 -> { if (sector == 6 || sector == 2) hit(p); }
                default -> throw new IllegalStateException("Unexpected Techno Tower placement " + kind);
            }
        }

        // sub_E3A8 / sub_E4AC. Only the two split-X cases and the four
        // unconditional cases occur in Speed Slider's placement list.
        private void switchPath(CrackersPlayer p, int dx) {
            if (kind == 0x74) {
                boolean high = switch (subtype) {
                    case 0x20 -> dx < 0;
                    case 0x48 -> dx >= 0;
                    default -> throw new IllegalStateException("Unexpected split " + subtype);
                };
                p.secondBank = high;
                p.highPriority = high;
            } else {
                p.secondBank = (subtype & 2) != 0;
                p.highPriority = (subtype & 8) != 0;
            }
        }

        private void launch(CrackersPlayer p, int vx, int vy) {
            // loc_CB1C follows loc_CAD4, which already cleared both components.
            p.vx = vx;
            p.vy = vy;
            p.state = CrackersPlayer.State.FALL;
            animating = true;
        }

        // sub_EB22. $82 ends this hit after processing the following
        // entry. $80 returns to the first frame on the next activation.
        private void animate(RomByteReader rom) {
            if (--cursor.remaining > 0) return;
            if (cursor.remaining < 0) cursor.offset = 0;
            int group = kind == 0 ? 0 : kind == 8 || kind == 0x3C ? 1 : 2;
            int script = 0xE298 + group * 12;
            int action = rom.readU8(script + cursor.offset);
            if (action == 0x80) {
                cursor.offset = 0;
            } else if (action == 0x82) {
                animating = false;
                cursor.offset += 2;
            }
            int step = script + cursor.offset;
            cursor.remaining = rom.readU8(step);
            int table = 0x42358 + group * 6;
            map = table + rom.readS16BE(table + 2 * rom.readU8(step + 1));
            cursor.offset += 2;
        }
    }
}

// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.map;

import willitrun.Doom;
import willitrun.info.Sfx;
import willitrun.world.Defs;
import willitrun.world.Level;
import willitrun.world.Line;
import willitrun.world.Sector;
import willitrun.world.Side;

/** p_floor.c, and the donut from p_spec.c. */
final class Floors {
    /** floor_e. */
    static final int LOWER = 0, LOWER_TO_LOWEST = 1, TURBO_LOWER = 2, RAISE = 3, RAISE_TO_NEAREST = 4,
            RAISE_TO_TEXTURE = 5, LOWER_AND_CHANGE = 6, RAISE_24 = 7, RAISE_24_AND_CHANGE = 8, RAISE_CRUSH = 9,
            RAISE_TURBO = 10, DONUT_RAISE = 11, RAISE_512 = 12;
    private static final int SPEED = 1 << 16, UNIT = 1 << 16;

    private final Doom doom;
    private final Planes planes;

    Floors(Doom doom, Planes planes) {
        this.doom = doom;
        this.planes = planes;
    }

    /** T_MoveFloor. */
    final class Floor extends SectorThinker {
        int type, crush, direction, newspecial, texture, destination, speed;

        Floor(Sector sector) { super(sector); }

        @Override public int kind() { return FLOOR; }
        @Override public int[] state() {
            return new int[] {type, crush, direction, newspecial, texture, destination, speed};
        }
        @Override public void restore(int[] s) {
            type = s[0]; crush = s[1]; direction = s[2]; newspecial = s[3]; texture = s[4]; destination = s[5]; speed = s[6];
        }

        @Override public void think() {
            int result = planes.move(sector, speed, destination, crush, false, direction);
            if ((doom.game.leveltime & 7) == 0) doom.sound.start(sector, Sfx.sfx_stnmov);
            if (result != Planes.ARRIVED) return;
            sector.specialdata = null;
            if (direction == 1 && type == DONUT_RAISE || direction == -1 && type == LOWER_AND_CHANGE) {
                sector.special = newspecial;
                sector.floorpic = texture;
            }
            doom.game.level.thinkers.remove(this);
            doom.sound.start(sector, Sfx.sfx_pstop);
        }
    }

    private Floor add(Sector s, int type, int direction, int speed) {
        Floor floor = new Floor(s);
        doom.game.level.thinkers.add(floor);
        s.specialdata = floor;
        floor.type = type;
        floor.direction = direction;
        floor.speed = speed;
        return floor;
    }

    /** EV_DoFloor. {@code line} is only needed by RAISE_24_AND_CHANGE. */
    boolean start(int tag, Line line, int type) {
        boolean moved = false;
        for (int i = -1; (i = planes.nextTagged(tag, i)) >= 0; ) {
            Sector s = doom.game.level.sectors[i];
            if (s.specialdata != null) continue;
            moved = true;
            boolean down = type == LOWER || type == LOWER_TO_LOWEST || type == TURBO_LOWER || type == LOWER_AND_CHANGE;
            boolean fast = type == TURBO_LOWER || type == RAISE_TURBO;
            Floor floor = add(s, type, down ? -1 : 1, fast ? SPEED * 4 : SPEED);
            floor.destination = switch (type) {
                case LOWER -> Planes.highestFloor(s);
                case LOWER_TO_LOWEST, LOWER_AND_CHANGE -> Planes.lowestFloor(s);
                case TURBO_LOWER -> {
                    int height = Planes.highestFloor(s);
                    yield height != s.floorheight ? height + 8 * UNIT : height;
                }
                case RAISE, RAISE_CRUSH -> Math.min(Planes.lowestCeiling(s), s.ceilingheight)
                        - (type == RAISE_CRUSH ? 8 * UNIT : 0);
                case RAISE_TO_NEAREST, RAISE_TURBO -> Planes.nextHighestFloor(s);
                case RAISE_24, RAISE_24_AND_CHANGE -> s.floorheight + 24 * UNIT;
                case RAISE_512 -> s.floorheight + 512 * UNIT;
                case RAISE_TO_TEXTURE -> s.floorheight + shortestBottomTexture(s);
                default -> throw new IllegalArgumentException("floor type " + type);
            };
            if (type == RAISE_CRUSH) floor.crush = Planes.CRUSH;
            if (type == RAISE_24_AND_CHANGE) {
                s.floorpic = line.frontsector.floorpic;
                s.special = line.frontsector.special;
            }
            if (type == LOWER_AND_CHANGE) copyNeighbour(floor);
        }
        return moved;
    }

    private int shortestBottomTexture(Sector s) {
        int height = Integer.MAX_VALUE;
        for (Line l : s.lines) {
            if ((l.flags & Defs.ML_TWOSIDED) == 0) continue;
            for (int side : l.sidenum) {
                if (side < 0) continue;
                // "No texture" is number 0, a real texture whose height counts, as in the original.
                Side sd = doom.game.level.sides[side];
                height = Math.min(height, doom.materials.textureHeight(sd.bottomtexture));
            }
        }
        return height;
    }

    /**
     * Takes the floor and special of the first neighbour at the destination height. As in the original, trying a
     * neighbour also changes how many lines are looked at, which can run on into the following sectors' lines.
     */
    private void copyNeighbour(Floor floor) {
        Level level = doom.game.level;
        Sector from = floor.sector, tried = from;
        floor.texture = from.floorpic;
        for (int i = 0; i < tried.lines.length; i++) {
            Line l = lineFrom(level, from.index, i);
            if (l == null) return;
            if ((l.flags & Defs.ML_TWOSIDED) == 0 || l.backsector == null) continue;
            tried = l.frontsector == from ? l.backsector : l.frontsector;
            if (tried.floorheight == floor.destination) {
                floor.texture = tried.floorpic;
                floor.newspecial = tried.special;
                return;
            }
        }
    }

    private static Line lineFrom(Level level, int sector, int index) {
        for (; sector < level.sectors.length; sector++) {
            Line[] lines = level.sectors[sector].lines;
            if (index < lines.length) return lines[index];
            index -= lines.length;
        }
        return null;
    }

    /** EV_BuildStairs: each step starts the neighbour with the same floor picture, one step higher. */
    boolean buildStairs(int tag, int step, int speed) {
        Sector[] sectors = doom.game.level.sectors;
        boolean moved = false;
        for (int i = -1; (i = planes.nextTagged(tag, i)) >= 0; ) {
            Sector s = sectors[i];
            if (s.specialdata != null) continue;
            moved = true;
            int height = s.floorheight, picture = s.floorpic;
            while (s != null) {
                height += step;
                Floor floor = add(s, LOWER, 1, speed);
                floor.crush = Planes.STAIR_CRUSH;
                floor.destination = height;
                // The search for the next tagged sector carries on from the last step, as in the original.
                i = s.index;
                Sector next = null;
                for (Line l : s.lines) {
                    if ((l.flags & Defs.ML_TWOSIDED) == 0 || l.frontsector != s || l.backsector == null
                            || l.backsector.floorpic != picture) continue;
                    if (l.backsector.specialdata == null) {
                        next = l.backsector;
                        break;
                    }
                    // A step that is already moving still adds its height.
                    height += step;
                }
                s = next;
            }
        }
        return moved;
    }

    boolean buildSlowStairs(int tag) { return buildStairs(tag, 8 * UNIT, SPEED / 4); }
    boolean buildTurboStairs(int tag) { return buildStairs(tag, 16 * UNIT, SPEED * 4); }

    /** EV_DoDonut: lowers a pillar while the ring around it rises to the floor outside. */
    boolean donut(int tag) {
        boolean moved = false;
        for (int i = -1; (i = planes.nextTagged(tag, i)) >= 0; ) {
            Sector pillar = doom.game.level.sectors[i];
            if (pillar.specialdata != null) continue;
            moved = true;
            Sector ring = Planes.across(pillar.lines[0], pillar);
            if (ring == null) break;
            for (Line l : ring.lines) {
                Sector outside = l.backsector;
                if (outside == pillar) continue;
                // A one-sided ring line makes the original read address 0: on Windows 98, height 0 and flat 22.
                int height = outside == null ? 0 : outside.floorheight;
                Floor rise = add(ring, DONUT_RAISE, 1, SPEED / 2);
                rise.texture = outside == null ? 22 : outside.floorpic;
                rise.destination = height;
                add(pillar, LOWER, -1, SPEED / 2).destination = height;
                break;
            }
        }
        return moved;
    }
}

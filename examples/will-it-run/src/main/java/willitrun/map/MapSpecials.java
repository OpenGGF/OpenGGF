// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.map;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import willitrun.Doom;
import willitrun.api.Specials;
import willitrun.core.Fixed;
import willitrun.info.Sfx;
import willitrun.info.Things;
import willitrun.world.Defs;
import willitrun.world.Level;
import willitrun.world.Line;
import willitrun.world.Mobj;
import willitrun.world.Player;
import willitrun.world.Sector;
import willitrun.world.Thinker;

/** p_spec.c, p_telept.c and P_UseSpecialLine: what lines and sectors do. */
public final class MapSpecials implements Specials {
    private static final int FOG_DISTANCE = 20;

    private final Doom doom;
    private final Planes planes;
    private final Doors doors;
    private final Floors floors;
    private final Ceilings ceilings;
    private final Plats plats;
    private final Lights lights;
    /** These look textures up, so they wait for the first level. */
    private Switches switches;
    private Animations animations;
    /** Lines whose front wall scrolls. The original allows 64. */
    private final List<Line> scrollers = new ArrayList<>();

    public MapSpecials(Doom doom) {
        this.doom = doom;
        planes = new Planes(doom);
        doors = new Doors(doom, planes);
        floors = new Floors(doom, planes);
        ceilings = new Ceilings(doom, planes);
        plats = new Plats(doom, planes);
        lights = new Lights(doom, planes);
    }

    /** P_SpawnSpecials: after the things have spawned. */
    public void levelLoaded() {
        reset();
        for (Sector s : doom.game.level.sectors) {
            switch (s.special) {
                case 1 -> lights.lightFlash(s);
                case 2 -> lights.strobe(s, Lights.FAST_DARK, false);
                case 3 -> lights.strobe(s, Lights.SLOW_DARK, false);
                case 4 -> {
                    lights.strobe(s, Lights.FAST_DARK, false);
                    s.special = 4; // it also hurts
                }
                case 8 -> lights.glow(s);
                case 9 -> doom.game.totalSecret++;
                case 10 -> doors.closeIn30Seconds(s);
                case 12 -> lights.strobe(s, Lights.SLOW_DARK, true);
                case 13 -> lights.strobe(s, Lights.FAST_DARK, true);
                case 14 -> doors.raiseIn5Minutes(s);
                case 17 -> lights.fireFlicker(s);
                default -> { }
            }
        }
    }

    private void reset() {
        if (switches == null) {
            switches = new Switches(doom);
            animations = new Animations(doom);
        }
        switches.clear();
        Arrays.fill(ceilings.active, null);
        Arrays.fill(plats.active, null);
        scrollers.clear();
        for (Line l : doom.game.level.lines) if (l.special == 48) scrollers.add(l);
    }

    /** P_UpdateSpecials: animations, scrolling walls and buttons, after the thinkers have run. */
    public void update() {
        Level level = doom.game.level;
        animations.update(doom.game.leveltime);
        for (int i = 0; i < scrollers.size(); i++) {
            Line l = scrollers.get(i);
            if (l.special == 48) level.sides[l.sidenum[0]].textureoffset += Fixed.FRACUNIT;
        }
        switches.update();
    }

    @Override public void cross(Line line, int side, Mobj thing) {
        boolean player = thing.player != null;
        if (!player && !triggeredBy(thing.type, line.special)) return;
        int tag = line.tag;
        // Walk-over triggers that work once, then the same effects for lines that work every time.
        switch (line.special) {
            case 2, 86 -> doors.start(tag, Doors.OPEN);
            case 3, 75 -> doors.start(tag, Doors.CLOSE);
            case 4, 90 -> doors.start(tag, Doors.NORMAL);
            case 16, 76 -> doors.start(tag, Doors.CLOSE_30_THEN_OPEN);
            case 108, 105 -> doors.start(tag, Doors.BLAZE_RAISE);
            case 109, 106 -> doors.start(tag, Doors.BLAZE_OPEN);
            case 110, 107 -> doors.start(tag, Doors.BLAZE_CLOSE);
            case 5, 91 -> floors.start(tag, line, Floors.RAISE);
            case 19, 83 -> floors.start(tag, line, Floors.LOWER);
            case 30, 96 -> floors.start(tag, line, Floors.RAISE_TO_TEXTURE);
            case 36, 98 -> floors.start(tag, line, Floors.TURBO_LOWER);
            case 37, 84 -> floors.start(tag, line, Floors.LOWER_AND_CHANGE);
            case 38, 82 -> floors.start(tag, line, Floors.LOWER_TO_LOWEST);
            case 56, 94 -> floors.start(tag, line, Floors.RAISE_CRUSH);
            case 58, 92 -> floors.start(tag, line, Floors.RAISE_24);
            case 59, 93 -> floors.start(tag, line, Floors.RAISE_24_AND_CHANGE);
            case 119, 128 -> floors.start(tag, line, Floors.RAISE_TO_NEAREST);
            case 130, 129 -> floors.start(tag, line, Floors.RAISE_TURBO);
            case 8 -> floors.buildSlowStairs(tag);
            case 100 -> floors.buildTurboStairs(tag);
            case 6, 77 -> ceilings.start(tag, Ceilings.FAST_CRUSH_AND_RAISE);
            case 25, 73 -> ceilings.start(tag, Ceilings.CRUSH_AND_RAISE);
            case 44, 72 -> ceilings.start(tag, Ceilings.LOWER_AND_CRUSH);
            case 141 -> ceilings.start(tag, Ceilings.SILENT_CRUSH_AND_RAISE);
            case 57, 74 -> ceilings.stop(tag);
            case 40 -> {
                // The ceiling takes the sector first, so its floor never moves.
                ceilings.start(tag, Ceilings.RAISE_TO_HIGHEST);
                floors.start(tag, line, Floors.LOWER_TO_LOWEST);
            }
            case 10, 88 -> plats.start(line, Plats.DOWN_WAIT_UP_STAY, 0);
            case 22, 95 -> plats.start(line, Plats.RAISE_TO_NEAREST_AND_CHANGE, 0);
            case 53, 87 -> plats.start(line, Plats.PERPETUAL_RAISE, 0);
            case 121, 120 -> plats.start(line, Plats.BLAZE_DOWN_WAIT_UP_STAY, 0);
            case 54, 89 -> plats.stop(tag);
            case 12, 80 -> lights.turnOn(tag, 0);
            case 13, 81 -> lights.turnOn(tag, 255);
            case 35, 79 -> lights.turnOn(tag, 35);
            case 17 -> lights.startStrobes(tag);
            case 104 -> lights.turnOff(tag);
            case 39, 97 -> teleport(line, side, thing);
            case 125, 126 -> {
                if (player) return;
                teleport(line, side, thing);
            }
            case 52 -> doom.control.exitLevel();
            case 124 -> doom.control.secretExitLevel();
            default -> { }
        }
        if (worksOnce(line.special)) line.special = 0;
    }

    /** Monsters set off only teleporters, one kind of door and one kind of lift; projectiles set off nothing. */
    private static boolean triggeredBy(int type, int special) {
        return switch (type) {
            case Things.MT_ROCKET, Things.MT_PLASMA, Things.MT_BFG, Things.MT_TROOPSHOT, Things.MT_HEADSHOT,
                    Things.MT_BRUISERSHOT -> false;
            default -> switch (special) {
                case 39, 97, 125, 126, 4, 10, 88 -> true;
                default -> false;
            };
        };
    }

    private static boolean worksOnce(int special) {
        return switch (special) {
            case 2, 3, 4, 5, 6, 8, 10, 12, 13, 16, 17, 19, 22, 25, 30, 35, 36, 37, 38, 39, 40, 44, 53, 54, 56, 57, 58, 59,
                    100, 104, 108, 109, 110, 119, 121, 125, 130, 141 -> true;
            default -> false;
        };
    }

    @Override public void shoot(Mobj thing, Line line) {
        switch (line.special) {
            case 24 -> {
                if (thing.player == null) return;
                floors.start(line.tag, line, Floors.RAISE);
                switches.flip(line, false);
            }
            case 46 -> {
                doors.start(line.tag, Doors.OPEN);
                switches.flip(line, true);
            }
            case 47 -> {
                if (thing.player == null) return;
                plats.start(line, Plats.RAISE_TO_NEAREST_AND_CHANGE, 0);
                switches.flip(line, false);
            }
            default -> { }
        }
    }

    @Override public boolean use(Mobj thing, Line line, int side) {
        // Only the front of a line works, except for a sliding door that was never finished.
        if (side != 0 && line.special != 124) return false;
        if (thing.player == null) {
            if ((line.flags & Defs.ML_SECRET) != 0) return false;
            if (line.special != 1 && (line.special < 32 || line.special > 34)) return false;
        }
        int tag = line.tag;
        // Switches that work once, then buttons with the same effect.
        boolean flip = switch (line.special) {
            case 1, 26, 27, 28, 31, 32, 33, 34, 117, 118 -> {
                doors.use(line, thing);
                yield false;
            }
            case 7 -> floors.buildSlowStairs(tag);
            case 127 -> floors.buildTurboStairs(tag);
            case 9 -> floors.donut(tag);
            case 11 -> {
                switches.flip(line, false);
                doom.control.exitLevel();
                yield false;
            }
            case 51 -> {
                switches.flip(line, false);
                doom.control.secretExitLevel();
                yield false;
            }
            case 14, 67 -> plats.start(line, Plats.RAISE_AND_CHANGE, 32);
            case 15, 66 -> plats.start(line, Plats.RAISE_AND_CHANGE, 24);
            case 20, 68 -> plats.start(line, Plats.RAISE_TO_NEAREST_AND_CHANGE, 0);
            case 21, 62 -> plats.start(line, Plats.DOWN_WAIT_UP_STAY, 0);
            case 122, 123 -> plats.start(line, Plats.BLAZE_DOWN_WAIT_UP_STAY, 0);
            case 18, 69 -> floors.start(tag, line, Floors.RAISE_TO_NEAREST);
            case 23, 60 -> floors.start(tag, line, Floors.LOWER_TO_LOWEST);
            case 71, 70 -> floors.start(tag, line, Floors.TURBO_LOWER);
            case 55, 65 -> floors.start(tag, line, Floors.RAISE_CRUSH);
            case 101, 64 -> floors.start(tag, line, Floors.RAISE);
            case 102, 45 -> floors.start(tag, line, Floors.LOWER);
            case 131, 132 -> floors.start(tag, line, Floors.RAISE_TURBO);
            case 140 -> floors.start(tag, line, Floors.RAISE_512);
            case 41, 43 -> ceilings.start(tag, Ceilings.LOWER_TO_FLOOR);
            case 49 -> ceilings.start(tag, Ceilings.CRUSH_AND_RAISE);
            case 29, 63 -> doors.start(tag, Doors.NORMAL);
            case 50, 42 -> doors.start(tag, Doors.CLOSE);
            case 103, 61 -> doors.start(tag, Doors.OPEN);
            case 111, 114 -> doors.start(tag, Doors.BLAZE_RAISE);
            case 112, 115 -> doors.start(tag, Doors.BLAZE_OPEN);
            case 113, 116 -> doors.start(tag, Doors.BLAZE_CLOSE);
            case 133, 135, 137, 99, 134, 136 -> doors.startLocked(line, Doors.BLAZE_OPEN, thing);
            case 138 -> {
                lights.turnOn(tag, 255);
                yield true;
            }
            case 139 -> {
                lights.turnOn(tag, 35);
                yield true;
            }
            default -> false;
        };
        if (flip) switches.flip(line, isButton(line.special));
        return true;
    }

    private static boolean isButton(int special) {
        return switch (special) {
            case 42, 43, 45, 60, 61, 62, 63, 64, 65, 66, 67, 68, 69, 70, 99, 114, 115, 116, 123, 132, 134, 136, 138, 139 -> true;
            default -> false;
        };
    }

    /** EV_Teleport. The line's special is used up even when nothing moves. */
    private void teleport(Line line, int side, Mobj thing) {
        // Missiles never teleport, and crossing from the back lets you walk out of a teleporter.
        if ((thing.flags & Defs.MF_MISSILE) != 0 || side == 1) return;
        Level level = doom.game.level;
        for (int i = -1; (i = planes.nextTagged(line.tag, i)) >= 0; ) {
            for (Thinker t = level.thinkers.cap.next; t != level.thinkers.cap; t = t.next) {
                if (t.removed || !(t instanceof Mobj exit) || exit.type != Things.MT_TELEPORTMAN
                        || exit.subsector.sector.index != i) continue;
                int oldX = thing.x, oldY = thing.y, oldZ = thing.z;
                if (!doom.actors.teleportMove(thing, exit.x, exit.y)) return;
                thing.z = thing.floorz;
                if (thing.player != null) thing.player.viewz = thing.z + thing.player.viewheight;
                doom.sound.start(doom.actors.spawnMobj(oldX, oldY, oldZ, Things.MT_TFOG), Sfx.sfx_telept);
                Mobj fog = doom.actors.spawnMobj(exit.x + FOG_DISTANCE * doom.tables.cos(exit.angle),
                        exit.y + FOG_DISTANCE * doom.tables.sin(exit.angle), thing.z, Things.MT_TFOG);
                doom.sound.start(fog, Sfx.sfx_telept);
                if (thing.player != null) thing.reactiontime = 18; // stand still for a moment
                thing.angle = exit.angle;
                thing.momx = thing.momy = thing.momz = 0;
                jump(thing);
                return;
            }
        }
    }

    /** Stops the picture from sliding between the two places. */
    private static void jump(Mobj thing) {
        thing.prevX = thing.x;
        thing.prevY = thing.y;
        thing.prevZ = thing.z;
        thing.prevAngle = thing.angle;
        if (thing.player != null) thing.player.prevViewz = thing.player.viewz;
    }

    @Override public void playerInSector(Player p) {
        Sector s = p.mo.subsector.sector;
        if (p.mo.z != s.floorheight) return;
        boolean suit = p.powers[Defs.PW_IRONFEET] != 0, hurts = (doom.game.leveltime & 31) == 0;
        switch (s.special) {
            case 5 -> {
                if (!suit && hurts) doom.actors.damage(p.mo, null, null, 10);
            }
            case 7 -> {
                if (!suit && hurts) doom.actors.damage(p.mo, null, null, 5);
            }
            case 16, 4 -> {
                // A suit leaks now and then. The draw happens every tic one is worn.
                if ((!suit || doom.rng.play() < 5) && hurts) doom.actors.damage(p.mo, null, null, 20);
            }
            case 9 -> {
                p.secretcount++;
                s.special = 0;
            }
            case 11 -> {
                p.cheats &= ~Defs.CF_GODMODE;
                if (hurts) doom.actors.damage(p.mo, null, null, 20);
                if (p.health <= 10) doom.control.exitLevel();
            }
            // The original stops with an error on a number it does not know.
            default -> { }
        }
    }

    @Override public void lowerFloorToLowest(int tag) { floors.start(tag, null, Floors.LOWER_TO_LOWEST); }
    @Override public void raiseFloorToTexture(int tag) { floors.start(tag, null, Floors.RAISE_TO_TEXTURE); }
    @Override public void openDoor(int tag) { doors.start(tag, Doors.OPEN); }
    @Override public void openBlazingDoor(int tag) { doors.start(tag, Doors.BLAZE_OPEN); }

    /** For saved games: an empty thinker of a {@link SectorThinker} kind, to be restored. */
    public SectorThinker create(int kind, Sector sector) {
        return switch (kind) {
            case SectorThinker.DOOR -> doors.new Door(sector);
            case SectorThinker.FLOOR -> floors.new Floor(sector);
            case SectorThinker.CEILING -> ceilings.new Ceiling(sector);
            case SectorThinker.PLAT -> plats.new Plat(sector);
            case SectorThinker.FIRE_FLICKER -> lights.new FireFlicker(sector);
            case SectorThinker.LIGHT_FLASH -> lights.new LightFlash(sector);
            case SectorThinker.STROBE -> lights.new Strobe(sector);
            case SectorThinker.GLOW -> lights.new Glow(sector);
            default -> throw new IllegalArgumentException("thinker kind " + kind);
        };
    }

    /** What can be stopped, and the pressed buttons. {@code ids} numbers the level's thinkers. */
    public void save(DataOutputStream out, Map<Thinker, Integer> ids) throws IOException {
        writeActive(out, ids, ceilings.active);
        writeActive(out, ids, plats.active);
        for (Switches.Button b : switches.buttons) {
            out.writeInt(b.line == null ? -1 : b.line.index);
            out.writeInt(b.where);
            out.writeInt(b.texture);
            out.writeInt(b.timer);
        }
    }

    /** {@code all} holds the restored thinkers by number. */
    public void load(DataInputStream in, Thinker[] all) throws IOException {
        int count = in.readInt();
        for (int i = 0; i < count; i++) {
            int id = in.readInt();
            ceilings.active[i] = id < 0 ? null : (Ceilings.Ceiling) all[id];
        }
        plats.active = new Plats.Plat[in.readInt()];
        for (int i = 0; i < plats.active.length; i++) {
            int id = in.readInt();
            plats.active[i] = id < 0 ? null : (Plats.Plat) all[id];
        }
        for (Switches.Button b : switches.buttons) {
            int line = in.readInt();
            b.line = line < 0 ? null : doom.game.level.lines[line];
            b.where = in.readInt();
            b.texture = in.readInt();
            b.timer = in.readInt();
        }
    }

    private static void writeActive(DataOutputStream out, Map<Thinker, Integer> ids, SectorThinker[] active)
            throws IOException {
        out.writeInt(active.length);
        for (SectorThinker t : active) out.writeInt(t == null ? -1 : ids.get(t));
    }
}

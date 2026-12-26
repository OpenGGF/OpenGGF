// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.map;

import java.util.Arrays;
import willitrun.Doom;
import willitrun.api.Materials;
import willitrun.core.Fixed;
import willitrun.core.Wad;
import willitrun.world.Defs;
import willitrun.world.Level;
import willitrun.world.Line;
import willitrun.world.MapThing;
import willitrun.world.Mobj;
import willitrun.world.Node;
import willitrun.world.Sector;
import willitrun.world.Seg;
import willitrun.world.Side;
import willitrun.world.SubSector;
import willitrun.world.Vertex;

/** p_setup.c: turns a map's lumps into a {@link Level} and spawns its things. */
public final class LevelLoader {
    private static final int THINGS = 1, LINEDEFS = 2, SIDEDEFS = 3, VERTEXES = 4, SEGS = 5, SSECTORS = 6, NODES = 7,
            SECTORS = 8, REJECT = 9, BLOCKMAP = 10;
    /** A sector's block box reaches this far past it (MAXRADIUS), so things overlapping its edge are found. */
    private static final int MARGIN = 32 << Fixed.FRACBITS;
    private static final int BLOCKSHIFT = Fixed.FRACBITS + 7;

    private final Doom doom;
    private int totalLines;

    public LevelLoader(Doom doom) { this.doom = doom; }

    /** "E1M1" or, for Doom II, "MAP01". */
    public static String mapName(int mode, int episode, int map) {
        return mode == Defs.COMMERCIAL ? (map < 10 ? "MAP0" : "MAP") + map : "E" + episode + "M" + map;
    }

    /** P_SetupLevel up to the things. The order matters: things draw from the random table as they spawn. */
    public Level load(String map) {
        int lump = doom.wad.num(map);
        Level level = new Level();
        loadBlockmap(level, doom.wad.lump(lump + BLOCKMAP));
        loadVertexes(level, doom.wad.lump(lump + VERTEXES));
        loadSectors(level, doom.wad.lump(lump + SECTORS));
        loadSides(level, doom.wad.lump(lump + SIDEDEFS));
        loadLines(level, doom.wad.lump(lump + LINEDEFS));
        loadSubsectors(level, doom.wad.lump(lump + SSECTORS));
        loadNodes(level, doom.wad.lump(lump + NODES));
        loadSegs(level, doom.wad.lump(lump + SEGS));
        groupLines(level);
        loadReject(level, doom.wad.lump(lump + REJECT));
        loadThings(level, doom.wad.lump(lump + THINGS));
        requirePlayerStarts(level, map);
        doom.game.level = level;
        doom.actors.levelStarting();
        spawnThings(level);
        return level;
    }

    private static int fixed(byte[] b, int at) { return Wad.i16(b, at) << Fixed.FRACBITS; }

    private static void loadVertexes(Level level, byte[] b) {
        level.vertexes = new Vertex[b.length / 4];
        for (int i = 0; i < level.vertexes.length; i++) {
            Vertex v = level.vertexes[i] = new Vertex();
            v.x = fixed(b, i * 4);
            v.y = fixed(b, i * 4 + 2);
        }
    }

    private void loadSectors(Level level, byte[] b) {
        Materials materials = doom.materials;
        level.sectors = new Sector[b.length / 26];
        for (int i = 0; i < level.sectors.length; i++) {
            Sector s = level.sectors[i] = new Sector();
            int at = i * 26;
            s.index = i;
            s.floorheight = s.prevFloor = fixed(b, at);
            s.ceilingheight = s.prevCeiling = fixed(b, at + 2);
            s.floorpic = materials.flat(Wad.name(b, at + 4));
            s.ceilingpic = materials.flat(Wad.name(b, at + 12));
            s.lightlevel = Wad.i16(b, at + 20);
            s.special = Wad.i16(b, at + 22);
            s.tag = Wad.i16(b, at + 24);
        }
    }

    private void loadSides(Level level, byte[] b) {
        Materials materials = doom.materials;
        level.sides = new Side[b.length / 30];
        for (int i = 0; i < level.sides.length; i++) {
            Side s = level.sides[i] = new Side();
            int at = i * 30;
            s.textureoffset = fixed(b, at);
            s.rowoffset = fixed(b, at + 2);
            s.toptexture = materials.texture(Wad.name(b, at + 4));
            s.bottomtexture = materials.texture(Wad.name(b, at + 12));
            s.midtexture = materials.texture(Wad.name(b, at + 20));
            s.sector = level.sectors[Wad.u16(b, at + 28)];
        }
    }

    private static void loadLines(Level level, byte[] b) {
        level.lines = new Line[b.length / 14];
        for (int i = 0; i < level.lines.length; i++) {
            Line l = level.lines[i] = new Line();
            int at = i * 14;
            l.index = i;
            l.v1 = level.vertexes[Wad.u16(b, at)];
            l.v2 = level.vertexes[Wad.u16(b, at + 2)];
            l.flags = Wad.i16(b, at + 4);
            l.special = Wad.i16(b, at + 6);
            l.tag = Wad.i16(b, at + 8);
            l.dx = l.v2.x - l.v1.x;
            l.dy = l.v2.y - l.v1.y;
            if (l.dx == 0) l.slopetype = Defs.ST_VERTICAL;
            else if (l.dy == 0) l.slopetype = Defs.ST_HORIZONTAL;
            else l.slopetype = Fixed.div(l.dy, l.dx) > 0 ? Defs.ST_POSITIVE : Defs.ST_NEGATIVE;
            l.bbox[Defs.BOXLEFT] = Math.min(l.v1.x, l.v2.x);
            l.bbox[Defs.BOXRIGHT] = Math.max(l.v1.x, l.v2.x);
            l.bbox[Defs.BOXBOTTOM] = Math.min(l.v1.y, l.v2.y);
            l.bbox[Defs.BOXTOP] = Math.max(l.v1.y, l.v2.y);
            for (int side = 0; side < 2; side++) {
                int number = Wad.u16(b, at + 10 + 2 * side);
                l.sidenum[side] = number == 0xffff ? -1 : number;
            }
            l.frontsector = sectorOf(level, l.sidenum[0]);
            l.backsector = sectorOf(level, l.sidenum[1]);
        }
    }

    private static Sector sectorOf(Level level, int side) { return side < 0 ? null : level.sides[side].sector; }

    private static void loadSubsectors(Level level, byte[] b) {
        level.subsectors = new SubSector[b.length / 4];
        for (int i = 0; i < level.subsectors.length; i++) {
            SubSector s = level.subsectors[i] = new SubSector();
            s.numlines = Wad.u16(b, i * 4);
            s.firstline = Wad.u16(b, i * 4 + 2);
        }
    }

    private static void loadNodes(Level level, byte[] b) {
        level.nodes = new Node[b.length / 28];
        for (int i = 0; i < level.nodes.length; i++) {
            Node n = level.nodes[i] = new Node();
            int at = i * 28;
            n.x = fixed(b, at);
            n.y = fixed(b, at + 2);
            n.dx = fixed(b, at + 4);
            n.dy = fixed(b, at + 6);
            for (int child = 0; child < 2; child++) {
                for (int k = 0; k < 4; k++) n.bbox[child][k] = fixed(b, at + 8 + child * 8 + k * 2);
                n.children[child] = Wad.u16(b, at + 24 + child * 2);
            }
        }
    }

    private static void loadSegs(Level level, byte[] b) {
        level.segs = new Seg[b.length / 12];
        // A two-sided line without a second side (the "glass hack") shows a sector read from address 0 in the original.
        Sector nowhere = new Sector();
        nowhere.lines = new Line[0];
        for (int i = 0; i < level.segs.length; i++) {
            Seg s = level.segs[i] = new Seg();
            int at = i * 12;
            s.v1 = level.vertexes[Wad.u16(b, at)];
            s.v2 = level.vertexes[Wad.u16(b, at + 2)];
            s.angle = fixed(b, at + 4);
            s.linedef = level.lines[Wad.u16(b, at + 6)];
            int side = Wad.u16(b, at + 8);
            s.offset = fixed(b, at + 10);
            s.sidedef = level.sides[s.linedef.sidenum[side]];
            s.frontsector = s.sidedef.sector;
            if ((s.linedef.flags & Defs.ML_TWOSIDED) != 0) {
                Sector back = sectorOf(level, s.linedef.sidenum[side ^ 1]);
                s.backsector = back == null ? nowhere : back;
            }
        }
    }

    private static void loadBlockmap(Level level, byte[] b) {
        int[] map = level.blockmap = new int[b.length / 2];
        for (int i = 0; i < map.length; i++) map[i] = Wad.i16(b, i * 2);
        level.blockOriginX = map[0] << Fixed.FRACBITS;
        level.blockOriginY = map[1] << Fixed.FRACBITS;
        level.blockWidth = map[2];
        level.blockHeight = map[3];
        level.blocklinks = new Mobj[level.blockWidth * level.blockHeight];
    }

    /** P_GroupLines: which sector each subsector is in, and each sector's lines in line order. */
    private void groupLines(Level level) {
        for (SubSector s : level.subsectors) s.sector = level.segs[s.firstline].sidedef.sector;
        int[] count = new int[level.sectors.length];
        for (Line l : level.lines) {
            if (l.frontsector != null) count[l.frontsector.index]++;
            if (l.backsector != null && l.backsector != l.frontsector) count[l.backsector.index]++;
        }
        totalLines = 0;
        for (Sector s : level.sectors) {
            s.lines = new Line[count[s.index]];
            totalLines += count[s.index];
            count[s.index] = 0;
        }
        for (Line l : level.lines) {
            if (l.frontsector != null) l.frontsector.lines[count[l.frontsector.index]++] = l;
            if (l.backsector != null && l.backsector != l.frontsector) l.backsector.lines[count[l.backsector.index]++] = l;
        }
        for (Sector s : level.sectors) boundSector(level, s);
    }

    private static void boundSector(Level level, Sector s) {
        int[] box = {Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE};
        for (Line l : s.lines) {
            addToBox(box, l.v1);
            addToBox(box, l.v2);
        }
        int top = box[Defs.BOXTOP], bottom = box[Defs.BOXBOTTOM], left = box[Defs.BOXLEFT], right = box[Defs.BOXRIGHT];
        s.soundX = (right + left) / 2;
        s.soundY = (top + bottom) / 2;
        s.blockbox[Defs.BOXTOP] = Math.min(top - level.blockOriginY + MARGIN >> BLOCKSHIFT, level.blockHeight - 1);
        s.blockbox[Defs.BOXBOTTOM] = Math.max(bottom - level.blockOriginY - MARGIN >> BLOCKSHIFT, 0);
        s.blockbox[Defs.BOXRIGHT] = Math.min(right - level.blockOriginX + MARGIN >> BLOCKSHIFT, level.blockWidth - 1);
        s.blockbox[Defs.BOXLEFT] = Math.max(left - level.blockOriginX - MARGIN >> BLOCKSHIFT, 0);
    }

    /** M_AddToBox. A point that moves one edge never moves the opposite one, which matters for unclosed sectors. */
    private static void addToBox(int[] box, Vertex v) {
        if (v.x < box[Defs.BOXLEFT]) box[Defs.BOXLEFT] = v.x;
        else if (v.x > box[Defs.BOXRIGHT]) box[Defs.BOXRIGHT] = v.x;
        if (v.y < box[Defs.BOXBOTTOM]) box[Defs.BOXBOTTOM] = v.y;
        else if (v.y > box[Defs.BOXTOP]) box[Defs.BOXTOP] = v.y;
    }

    /** A lump that is too short is followed by what the original found after it: its own memory block header. */
    private void loadReject(Level level, byte[] lump) {
        int length = (level.sectors.length * level.sectors.length + 7) / 8;
        if (lump.length >= length) {
            level.reject = lump;
            return;
        }
        level.reject = Arrays.copyOf(lump, length);
        int[] header = {(totalLines * 4 + 3 & ~3) + 24, 0, 50, 0x1d4a11};
        for (int i = 0; i < 16 && lump.length + i < length; i++)
            level.reject[lump.length + i] = (byte) (header[i / 4] >> i % 4 * 8);
    }

    private static void loadThings(Level level, byte[] b) {
        level.things = new MapThing[b.length / 10];
        for (int i = 0; i < level.things.length; i++) {
            MapThing t = level.things[i] = new MapThing();
            t.x = Wad.i16(b, i * 10);
            t.y = Wad.i16(b, i * 10 + 2);
            t.angle = Wad.i16(b, i * 10 + 4);
            t.type = Wad.i16(b, i * 10 + 6);
            t.options = Wad.i16(b, i * 10 + 8);
        }
    }

    private void requirePlayerStarts(Level level, String map) {
        for (int i = 0; i < Defs.MAXPLAYERS && doom.game.deathmatch == 0; i++) {
            if (!doom.game.playerInGame[i]) continue;
            boolean found = false;
            for (int t = 0; t < spawnCount(level); t++) found |= level.things[t].type == i + 1;
            if (!found) throw new IllegalArgumentException(map + " has no start for player " + (i + 1));
        }
    }

    private void spawnThings(Level level) {
        int count = spawnCount(level);
        for (int i = 0; i < count; i++) doom.actors.spawnMapThing(level.things[i]);
    }

    /** In a Doom map the original stops at the first Doom II monster instead of skipping it. */
    private int spawnCount(Level level) {
        int count = 0;
        while (count < level.things.length
                && (doom.game.mode == Defs.COMMERCIAL || !isDoom2Monster(level.things[count].type))) count++;
        return count;
    }

    private static boolean isDoom2Monster(int type) {
        return type >= 64 && type <= 69 || type == 71 || type == 84 || type == 88 || type == 89;
    }
}

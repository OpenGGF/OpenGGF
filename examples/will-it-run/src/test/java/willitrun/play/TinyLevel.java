// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.play;

import static willitrun.core.Fixed.FRACUNIT;
import static willitrun.world.Defs.*;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import willitrun.Doom;
import willitrun.api.Materials;
import willitrun.api.Sound;
import willitrun.api.Specials;
import willitrun.api.Ui;
import willitrun.world.Level;
import willitrun.world.Line;
import willitrun.world.MapThing;
import willitrun.world.Mobj;
import willitrun.world.Node;
import willitrun.world.Player;
import willitrun.world.Sector;
import willitrun.world.Seg;
import willitrun.world.Side;
import willitrun.world.SubSector;
import willitrun.world.Vertex;

/**
 * A room built by hand: x -256..512, y -256..256, floor 0, ceiling 128. A line at x = 256 separates the west sector
 * from the east one, whose floor each test chooses. No WAD is involved.
 */
final class TinyLevel {
    final Doom doom;
    final Play play;
    final Level level = new Level();
    final Sector west = sector(0), east = sector(1);
    final Line step;
    /** Special lines that were crossed, in order. */
    final List<Line> crossed = new ArrayList<>();
    private final List<Line> lines = new ArrayList<>();
    private final List<Side> sides = new ArrayList<>();

    TinyLevel(int eastFloor) throws IOException {
        doom = new Doom(new byte[] {'I', 'W', 'A', 'D', 0, 0, 0, 0, 12, 0, 0, 0}, resource("tables.bin"),
                resource("info.bin"), null);
        doom.sound = quiet(Sound.class);
        doom.ui = quiet(Ui.class);
        doom.materials = quiet(Materials.class);
        doom.specials = (Specials) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {Specials.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("cross")) crossed.add((Line) args[0]);
                    return method.getReturnType() == boolean.class ? false : null;
                });
        doom.game.skill = 2;
        doom.game.playerInGame[0] = true;
        doom.game.level = level;
        east.floorheight = eastFloor * FRACUNIT;

        // Clockwise walls keep the room on each line's front (right-hand) side.
        wall(-256, 256, 256, 256, west);
        wall(256, 256, 512, 256, east);
        wall(512, 256, 512, -256, east);
        wall(512, -256, 256, -256, east);
        wall(256, -256, -256, -256, west);
        wall(-256, -256, -256, 256, west);
        step = line(256, 256, 256, -256, west, east);
        // A slanted wall across the south-west corner.
        wall(0, -256, -256, 0, west);

        level.sectors = new Sector[] {west, east};
        level.lines = lines.toArray(new Line[0]);
        level.sides = sides.toArray(new Side[0]);
        level.reject = new byte[1];
        for (Sector s : level.sectors)
            s.lines = lines.stream().filter(l -> l.frontsector == s || l.backsector == s).toArray(Line[]::new);
        divide();
        fileLines();
        play = new Play(doom);
        doom.actors = play;
        play.levelStarting();
    }

    private static byte[] resource(String name) throws IOException {
        try (InputStream in = TinyLevel.class.getResourceAsStream("/willitrun/" + name)) { return in.readAllBytes(); }
    }

    private static <T> T quiet(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) ->
                method.getReturnType() == int.class ? (Object) (-1)
                        : method.getReturnType() == boolean.class ? (Object) false : null));
    }

    private static Sector sector(int index) {
        Sector s = new Sector();
        s.index = index;
        s.ceilingheight = 128 * FRACUNIT;
        return s;
    }

    private void wall(int x1, int y1, int x2, int y2, Sector front) { line(x1, y1, x2, y2, front, null); }

    private Line line(int x1, int y1, int x2, int y2, Sector front, Sector back) {
        Line l = new Line();
        l.index = lines.size();
        l.v1 = vertex(x1, y1);
        l.v2 = vertex(x2, y2);
        l.dx = l.v2.x - l.v1.x;
        l.dy = l.v2.y - l.v1.y;
        l.slopetype = l.dx == 0 ? ST_VERTICAL : l.dy == 0 ? ST_HORIZONTAL : (l.dx ^ l.dy) >= 0 ? ST_POSITIVE : ST_NEGATIVE;
        l.bbox[BOXLEFT] = Math.min(l.v1.x, l.v2.x);
        l.bbox[BOXRIGHT] = Math.max(l.v1.x, l.v2.x);
        l.bbox[BOXBOTTOM] = Math.min(l.v1.y, l.v2.y);
        l.bbox[BOXTOP] = Math.max(l.v1.y, l.v2.y);
        l.frontsector = front;
        l.backsector = back;
        l.flags = back == null ? ML_BLOCKING : ML_TWOSIDED;
        l.sidenum[0] = side(front);
        l.sidenum[1] = back == null ? -1 : side(back);
        lines.add(l);
        return l;
    }

    private static Vertex vertex(int x, int y) {
        Vertex v = new Vertex();
        v.x = x * FRACUNIT;
        v.y = y * FRACUNIT;
        return v;
    }

    private int side(Sector sector) {
        Side s = new Side();
        s.sector = sector;
        sides.add(s);
        return sides.size() - 1;
    }

    /** One node along the step: its front (west) and back (east) are the two subsectors. */
    private void divide() {
        List<Seg> segs = new ArrayList<>();
        level.subsectors = new SubSector[] {subsector(west, segs), subsector(east, segs)};
        level.segs = segs.toArray(new Seg[0]);
        Node node = new Node();
        node.x = step.v1.x;
        node.y = step.v1.y;
        node.dy = step.dy;
        node.children[0] = Node.SUBSECTOR;
        node.children[1] = Node.SUBSECTOR | 1;
        level.nodes = new Node[] {node};
    }

    private SubSector subsector(Sector sector, List<Seg> segs) {
        SubSector sub = new SubSector();
        sub.sector = sector;
        sub.firstline = segs.size();
        for (Line l : lines) {
            if (l.frontsector != sector && l.backsector != sector) continue;
            Seg seg = new Seg();
            seg.linedef = l;
            seg.v1 = l.v1;
            seg.v2 = l.v2;
            seg.frontsector = sector;
            seg.backsector = l.frontsector == sector ? l.backsector : l.frontsector;
            segs.add(seg);
        }
        sub.numlines = segs.size() - sub.firstline;
        return sub;
    }

    /** Files every line in every block: slower than a real BLOCKMAP, with the same answers. */
    private void fileLines() {
        level.blockOriginX = level.blockOriginY = -264 * FRACUNIT;
        level.blockWidth = 7;
        level.blockHeight = 5;
        int cells = level.blockWidth * level.blockHeight;
        level.blockmap = new int[4 + cells + lines.size() + 1];
        for (int i = 0; i < cells; i++) level.blockmap[4 + i] = 4 + cells;
        for (int i = 0; i < lines.size(); i++) level.blockmap[4 + cells + i] = i;
        level.blockmap[4 + cells + lines.size()] = -1;
        level.blocklinks = new Mobj[cells];
    }

    Player spawnPlayer(int x, int y, int degrees) {
        MapThing start = new MapThing();
        start.type = 1;
        start.x = x;
        start.y = y;
        start.angle = degrees;
        doom.game.players[0].playerstate = PST_REBORN;
        play.spawnPlayer(start);
        return doom.game.players[0];
    }

    Mobj spawn(int x, int y, int type) {
        return play.spawnMobj(x * FRACUNIT, y * FRACUNIT, willitrun.api.Actors.ONFLOORZ, type);
    }

    /** P_Ticker for a level where only things and the player move. */
    void tic(int tics) {
        for (int i = 0; i < tics; i++) {
            play.playerThink(doom.game.players[0]);
            level.thinkers.run();
            doom.game.leveltime++;
            doom.game.gametic++;
        }
    }
}

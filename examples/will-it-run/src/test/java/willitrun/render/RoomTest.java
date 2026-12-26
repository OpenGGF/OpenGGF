// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.util.Arrays;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import willitrun.Doom;
import willitrun.api.Skin;
import willitrun.core.Fixed;
import willitrun.core.Screen;
import willitrun.info.Info;
import willitrun.info.Sprites;
import willitrun.info.State;
import willitrun.world.Defs;
import willitrun.world.Level;
import willitrun.world.Line;
import willitrun.world.Mobj;
import willitrun.world.Player;
import willitrun.world.Sector;
import willitrun.world.Seg;
import willitrun.world.Side;
import willitrun.world.SubSector;
import willitrun.world.Vertex;

/**
 * Draws a hand-built room: 512 units square and 128 high, the eye in the middle, looking along the x axis at a wall
 * 256 units away. Every surface is one plain colour. The test WAD's light tables add the light level to the colour, so
 * a colour and its shades share a range of 32.
 */
class RoomTest {
    private static final int UNIT = 1 << 16, FLOOR = 32, CEILING = 64, WALL = 96, THING = 128, GUN = 160, SKIN = 192;
    private static final int UNPAINTED = 255;

    private Doom doom;
    private View view;
    private Player player;
    private Sector room;

    @BeforeEach void build() {
        doom = new TinyWad().lump("F_START", new byte[0]).lump("F_SKY1", flat(1)).lump("GROUND", flat(FLOOR))
                .lump("ROOF", flat(CEILING)).lump("F_END", new byte[0])
                .lump("S_START", new byte[0]).lump("BAL1A0", block(THING, 16, 16, 8, 16))
                .lump("PISGA0", block(GUN, 40, 62, -140, -106)).lump("S_END", new byte[0])
                .lump("BRICK", block(WALL, 64, 128, 0, 0)).lump("HEAVEN", block(1, 256, 128, 0, 0))
                .texture("NONE", 64, 128, "BRICK", 0, 0).texture("WALL", 64, 128, "BRICK", 0, 0)
                .texture("SKY1", 256, 128, "HEAVEN", 0, 0).start();
        doom.game.level = square();
        room = doom.game.level.sectors[0];
        view = new View(doom);
        player = doom.game.players[0];
        player.mo = thing(256, 256);
        player.mo.snext = null;
        player.viewz = player.prevViewz = 41 * UNIT;
        view.levelLoaded();
    }

    private static byte[] flat(int colour) {
        byte[] pixels = new byte[4096];
        Arrays.fill(pixels, (byte) colour);
        return pixels;
    }

    private static byte[] block(int colour, int width, int height, int left, int top) {
        String[] rows = new String[height];
        Arrays.fill(rows, String.valueOf((char) colour).repeat(width));
        return TinyWad.picture(left, top, rows);
    }

    /** Doom's segs run clockwise, with the room on their right. One convex room needs no BSP nodes. */
    private Level square() {
        Level level = new Level();
        Sector s = new Sector();
        s.floorpic = doom.materials.flat("GROUND");
        s.ceilingpic = doom.materials.flat("ROOF");
        s.ceilingheight = s.prevCeiling = 128 * UNIT;
        s.lightlevel = 255;
        level.sectors = new Sector[] {s};
        int[][] corners = {{0, 0}, {0, 512}, {512, 512}, {512, 0}};
        level.vertexes = new Vertex[4];
        level.sides = new Side[4];
        level.segs = new Seg[4];
        level.lines = new Line[4];
        for (int i = 0; i < 4; i++) {
            level.vertexes[i] = new Vertex();
            level.vertexes[i].x = corners[i][0] * UNIT;
            level.vertexes[i].y = corners[i][1] * UNIT;
        }
        for (int i = 0; i < 4; i++) {
            Side side = level.sides[i] = new Side();
            side.sector = s;
            side.midtexture = doom.materials.texture("WALL");
            Line line = level.lines[i] = new Line();
            line.v1 = level.vertexes[i];
            line.v2 = level.vertexes[(i + 1) % 4];
            line.frontsector = s;
            line.sidenum[0] = i;
            line.sidenum[1] = -1;
            Seg seg = level.segs[i] = new Seg();
            seg.v1 = line.v1;
            seg.v2 = line.v2;
            seg.angle = Fixed.ANG90 - i * Fixed.ANG90;
            seg.sidedef = side;
            seg.linedef = line;
            seg.frontsector = s;
        }
        SubSector whole = new SubSector();
        whole.sector = s;
        whole.numlines = 4;
        level.subsectors = new SubSector[] {whole};
        level.nodes = new willitrun.world.Node[0];
        return level;
    }

    private Mobj thing(int x, int y) {
        Mobj m = new Mobj(null);
        m.x = m.prevX = x * UNIT;
        m.y = m.prevY = y * UNIT;
        m.sprite = Sprites.SPR_BAL1;
        m.subsector = doom.game.level.subsectors[0];
        m.snext = doom.game.level.sectors[0].thinglist;
        doom.game.level.sectors[0].thinglist = m;
        return m;
    }

    private Screen draw(int width, int height, int blocks, int frac) {
        Screen to = new Screen(width, height);
        Arrays.fill(to.pixels, (byte) UNPAINTED);
        view.view(player, to, blocks, frac);
        return to;
    }

    private static int at(Screen s, int x, int y) { return s.pixels[y * s.width + x] & 255; }

    /** The surface at a pixel, whatever its light. */
    private static int surface(Screen s, int x, int y) { return at(s, x, y) & ~31; }

    private static int count(Screen s, int surface) {
        int n = 0;
        for (byte b : s.pixels) if ((b & 255 & ~31) == surface) n++;
        return n;
    }

    @Test void everyWidthKeepsTheFocalLengthAndPaintsEveryPixelOfTheView() {
        for (int height : new int[] {200, 224}) for (int width : new int[] {320, 352, 400, 528, 800}) for (int blocks = 10; blocks <= 11; blocks++) {
            String size = width + "x" + height + " size " + blocks;
            Screen s = draw(width, height, blocks, UNIT);
            int rows = blocks == 11 ? height : height - 32, middle = rows / 2;
            for (int i = 0; i < s.pixels.length; i++)
                assertEquals(i >= rows * width, (s.pixels[i] & 255) == UNPAINTED, size + " pixel " + i % width + "," + i / width);
            // The far wall is 256 away: 87 units above the eye and 41 below it, at 160 pixels per unit of slope.
            int top = 0, bottom = rows - 1;
            while (surface(s, width / 2, top) == CEILING) top++;
            while (surface(s, width / 2, bottom) == FLOOR) bottom--;
            assertEquals(middle - 87 * 160 / 256.0, top, 1, size + " top of the wall");
            assertEquals(middle + 41 * 160 / 256.0, bottom, 1, size + " bottom of the wall");
            // The side wall 277 columns out is 148 ahead there, so its top is 94 rows up; the far wall's is 54 rows up.
            if (width == 800) assertEquals(WALL, surface(s, width / 2 + 277, middle - 80), size + " side wall");
        }
    }

    @Test void aWiderViewShowsTheSamePictureInTheMiddle() {
        thing(400, 270);
        Screen narrow = draw(320, 224, 10, UNIT), wide = draw(800, 224, 10, UNIT);
        for (int y = 0; y < 192; y++) for (int x = 0; x < 320; x++)
            assertEquals(surface(narrow, x, y), surface(wide, x + 240, y), "pixel " + x + "," + y);
    }

    /** The original drops a thing whose centre is more than four times as far to the side as ahead. */
    @Test void aThingAtTheEdgeOfAWideViewIsDrawn() {
        Mobj ball = thing(256 + 60, 256 - 140);
        assertEquals(0, count(draw(320, 200, 10, UNIT), THING));
        assertTrue(count(draw(800, 200, 10, UNIT), THING) > 50);
        // At eye height, 5 ahead and 20.25 to the side: the centre is outside the original's limit, the near edge 392 columns out.
        ball.x = ball.prevX = 261 * UNIT;
        ball.y = ball.prevY = 256 * UNIT - 81 * UNIT / 4;
        ball.z = ball.prevZ = 33 * UNIT;
        assertEquals(0, count(draw(320, 200, 10, UNIT), THING));
        assertTrue(count(draw(800, 200, 10, UNIT), THING) > 50);
    }

    @Test void theWeaponStaysCentredAndMeetsTheBottomOfTheView() {
        State pistol = new State();
        pistol.sprite = Sprites.SPR_PISG;
        player.psprites[0].state = pistol;
        player.psprites[0].sy = 32 * UNIT;
        // The picture spans columns 140-179 and rows 138-199 of the original's 320x200 screen, 16 rows lower at size 10.
        for (int width : new int[] {320, 400, 800}) for (int height : new int[] {200, 224}) for (int blocks = 10; blocks <= 11; blocks++) {
            Screen s = draw(width, height, blocks, UNIT);
            String size = width + "x" + height + " size " + blocks;
            int bottom = (blocks == 11 ? height : height - 32) - 1, tall = blocks == 11 ? 62 : 62 - 16;
            assertEquals(GUN, surface(s, width / 2 - 20, bottom), size);
            assertEquals(GUN, surface(s, width / 2 + 19, bottom), size);
            assertEquals(40 * tall, count(s, GUN), size);
        }
        player.psprites[0].state = null;
    }

    @Test void viewsBetweenTicsMoveTheEyeThingsAndFloorsPartOfTheWay() {
        Mobj ball = thing(400, 256);
        ball.prevY = 240 * UNIT;
        player.prevViewz = 21 * UNIT;
        player.mo.prevAngle = -Fixed.ANG45 / 4;
        room.prevFloor = -16 * UNIT;
        Screen between = draw(400, 224, 10, UNIT / 2);
        assertEquals(256 * UNIT, ball.y);
        assertEquals(240 * UNIT, ball.prevY);
        assertEquals(0, room.floorheight);

        ball.y = ball.prevY = 248 * UNIT;
        player.viewz = player.prevViewz = 31 * UNIT;
        player.mo.angle = player.mo.prevAngle = -Fixed.ANG45 / 8;
        room.floorheight = room.prevFloor = -8 * UNIT;
        assertArrayEquals(draw(400, 224, 10, UNIT).pixels, between.pixels);
    }

    @Test void aJumpIsNotBlended() {
        Mobj puff = thing(400, 256);
        puff.z = 20 * UNIT;
        Screen there = draw(400, 224, 10, UNIT);
        puff.prevZ = 120 * UNIT;
        assertArrayEquals(there.pixels, draw(400, 224, 10, UNIT / 4).pixels);
    }

    @Test void lightFollowsBrightFramesAndInvulnerability() {
        room.lightlevel = 0;
        Mobj ball = thing(480, 256);
        int x = 160, y = 84 + 30 * 160 / 224;
        assertTrue(at(draw(320, 200, 10, UNIT), x, y) > THING);
        ball.frame = Info.FF_FULLBRIGHT;
        assertEquals(THING, at(draw(320, 200, 10, UNIT), x, y));
        player.fixedcolormap = 32;
        assertEquals(THING + 32, at(draw(320, 200, 10, UNIT), x, y));
        player.fixedcolormap = 0;
        room.lightlevel = 255;
        room.thinglist = null;
        Screen empty = draw(320, 200, 10, UNIT);
        room.thinglist = ball;
        ball.flags = Defs.MF_SHADOW;
        // The fuzz effect darkens what is behind by six light levels instead of drawing the ball.
        Screen fuzzy = draw(320, 200, 10, UNIT);
        assertEquals(0, count(fuzzy, THING));
        assertTrue(at(fuzzy, x, y) >= at(empty, x, y) + 5, at(fuzzy, x, y) + " after " + at(empty, x, y));
    }

    /** Every surface in colour SKIN and later, with a taller sprite and a sky once round the horizon. */
    private Skin skin() {
        return new Skin() {
            @Override public byte[] lump(int lump) {
                return switch (doom.wad.name(lump)) {
                    case "BAL1A0" -> block(SKIN, 24, 40, 12, 40);
                    case "GROUND" -> flat(SKIN + 32);
                    default -> null;
                };
            }

            @Override public Wall wall(String texture, int width, int height) {
                if (texture.equals("NONE")) return null;
                int columns = texture.startsWith("SKY") ? 1024 : width;
                byte[] pixels = new byte[columns * 128];
                for (int x = 0; x < columns; x++) Arrays.fill(pixels, x * 128, x * 128 + 128, (byte) (columns == 1024 ? x >> 2 : SKIN));
                return new Wall(columns, pixels);
            }
        };
    }

    private void wear(Skin skin) {
        doom.wad.skin(skin);
        doom.materials.reload();
        doom.video.reload();
    }

    @Test void aSkinReplacesPicturesWhileTheLevelRunsAndComesOffCleanly() {
        thing(400, 256);
        Screen before = draw(400, 224, 10, UNIT);
        assertTrue(count(before, THING) > 0);
        int height = doom.materials.textureHeight(1);
        wear(skin());
        Screen worn = draw(400, 224, 10, UNIT);
        assertEquals(0, count(worn, THING) + count(worn, WALL) + count(worn, FLOOR));
        assertTrue(count(worn, SKIN) > 0 && count(worn, SKIN + 32) > 0);
        assertEquals(height, doom.materials.textureHeight(1));
        // As a middle texture each column is one post from top to bottom.
        Textures textures = (Textures) doom.materials;
        byte[] posts = textures.posts(1, 5);
        assertArrayEquals(new byte[] {0, (byte) 128, 0, (byte) SKIN}, Arrays.copyOf(posts, 4));
        assertEquals(-1, posts[128 + 4]);
        wear(null);
        assertArrayEquals(before.pixels, draw(400, 224, 10, UNIT).pixels);
    }

    @Test void aSkinsSkyMayGoOnceRoundTheHorizon() {
        room.ceilingpic = doom.materials.skyFlat();
        Screen plain = draw(320, 200, 10, UNIT);
        wear(skin());
        for (int turn = 0; turn < 4; turn++) {
            player.mo.angle = player.mo.prevAngle = turn * Fixed.ANG90;
            // Straight ahead is a quarter of the picture further on with each quarter turn; colours are columns / 4.
            assertEquals(turn * 64, at(draw(320, 200, 10, UNIT), 160, 2), 1);
        }
        player.mo.angle = player.mo.prevAngle = 0;
        wear(null);
        assertArrayEquals(plain.pixels, draw(320, 200, 10, UNIT).pixels);
    }

    @Test void aSmallViewIsCentredAboveTheStatusBar() {
        Screen s = draw(320, 200, 9, UNIT);
        for (int y = 0; y < 200; y++) for (int x = 0; x < 320; x++)
            assertEquals(x >= 16 && x < 304 && y >= 12 && y < 156, at(s, x, y) != UNPAINTED, "pixel " + x + "," + y);
    }

    @Test void drawingLeavesNoGarbage() {
        thing(400, 270);
        Screen s = new Screen(400, 224);
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long me = Thread.currentThread().threadId();
        for (int i = 0; i < 50; i++) view.view(player, s, 10, i << 10);
        long before = threads.getThreadAllocatedBytes(me);
        for (int i = 0; i < 1000; i++) view.view(player, s, 10, i << 6);
        assertTrue(threads.getThreadAllocatedBytes(me) - before < 1000 * 16, "less than one small object per view");
    }

    @Test void aDehackedLumpChangesStates() {
        State flash = doom.info.states[47];
        int sprite = flash.sprite;
        doom.info.patchStates("Patch File for DeHackEd v3.0\n\nFrame 47\nDuration = 4\nSprite subnumber = 32773\n\n# x\nThing 47\nDuration = 9\n");
        assertEquals(4, flash.tics);
        assertEquals(32773, flash.frame);
        assertEquals(sprite, flash.sprite);
    }
}

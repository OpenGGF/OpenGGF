// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.ui;

import static willitrun.core.Fixed.FRACBITS;
import static willitrun.core.Fixed.FRACUNIT;

import java.util.Arrays;
import willitrun.Doom;
import willitrun.api.Event;
import willitrun.core.Fixed;
import willitrun.core.Screen;
import willitrun.world.Defs;
import willitrun.world.Level;
import willitrun.world.Line;
import willitrun.world.Mobj;
import willitrun.world.Player;
import willitrun.world.Sector;
import willitrun.world.Vertex;

/** am_map.c: the map drawn as lines. It fills whatever the status bar leaves, at any screen size. */
final class Automap {
    private static final int REDS = 256 - 5 * 16, GREENS = 7 * 16, GRAYS = 6 * 16, BROWNS = 4 * 16, YELLOWS = 256 - 32 + 7,
            WHITE = 256 - 47, GRID = GRAYS + 8;
    private static final int MARKS = 10, PLAYERRADIUS = 16 * FRACUNIT, PAN = 4;
    /** Zoom factor per tic, in and out: doubles or halves in a second. */
    private static final int ZOOM_IN = (int) (1.02 * FRACUNIT), ZOOM_OUT = (int) (FRACUNIT / 1.02);
    private static final int LEFT = 1, RIGHT = 2, BOTTOM = 4, TOP = 8;
    /** Widest view in map units: beyond this, 16.16 map coordinates overflow on a very wide screen. */
    private static final int MAX_SPAN = 28000;

    private final Doom doom;
    private final Strings strings;
    /** Told when the map opens: the status bar redraws itself then. */
    private final Runnable opened;
    private final Cheats.Word reveal = new Cheats.Word("iddt", 0);
    private final int[] numbers = new int[MARKS];
    private final int[] markX = new int[MARKS], markY = new int[MARKS];
    private final int[] arrow, cheatArrow, triangle;
    /** The line being clipped, in screen pixels: ax, ay, bx, by. */
    private final int[] line = new int[4];

    private int nextMark, cheating, lastMap = -1, lastEpisode = -1;
    private boolean grid, follow = true, big;
    private int width = 320, height = 168;
    /** Bottom left corner and size of the view, in map units. */
    private int mapX, mapY, mapWidth, mapHeight;
    private int oldX, oldY, oldWidth, oldHeight;
    private int minX, minY, maxX, maxY, minScale, maxScale;
    /** Map units to pixels, and back. */
    private int toScreen = FRACUNIT / 5, toMap;
    private int panX, panY, zoom = FRACUNIT;
    private int followedX, followedY;

    Automap(Doom doom, Strings strings, Runnable opened) {
        this.doom = doom;
        this.strings = strings;
        this.opened = opened;
        for (int i = 0; i < MARKS; i++) numbers[i] = doom.wad.num("AMMNUM" + i);
        int r = 8 * PLAYERRADIUS / 7;
        arrow = new int[] {
            -r + r / 8, 0, r, 0,  r, 0, r - r / 2, r / 4,  r, 0, r - r / 2, -r / 4,
            -r + r / 8, 0, -r - r / 8, r / 4,  -r + r / 8, 0, -r - r / 8, -r / 4,
            -r + 3 * r / 8, 0, -r + r / 8, r / 4,  -r + 3 * r / 8, 0, -r + r / 8, -r / 4};
        cheatArrow = new int[] {
            -r + r / 8, 0, r, 0,  r, 0, r - r / 2, r / 6,  r, 0, r - r / 2, -r / 6,
            -r + r / 8, 0, -r - r / 8, r / 6,  -r + r / 8, 0, -r - r / 8, -r / 6,
            -r + 3 * r / 8, 0, -r + r / 8, r / 6,  -r + 3 * r / 8, 0, -r + r / 8, -r / 6,
            // "ddt" along the shaft
            -r / 2, 0, -r / 2, -r / 6,  -r / 2, -r / 6, -r / 2 + r / 6, -r / 6,  -r / 2 + r / 6, -r / 6, -r / 2 + r / 6, r / 4,
            -r / 6, 0, -r / 6, -r / 6,  -r / 6, -r / 6, 0, -r / 6,  0, -r / 6, 0, r / 4,
            r / 6, r / 4, r / 6, -r / 7,  r / 6, -r / 7, r / 6 + r / 32, -r / 7 - r / 32,
            r / 6 + r / 32, -r / 7 - r / 32, r / 6 + r / 10, -r / 7};
        int half = (int) (-.5 * FRACUNIT), low = (int) (-.7 * FRACUNIT), high = (int) (.7 * FRACUNIT);
        triangle = new int[] {half, low, FRACUNIT, 0,  FRACUNIT, 0, half, high,  half, high, half, low};
    }

    private int toMapUnits(int pixels) { return Fixed.mul(pixels << FRACBITS, toMap); }
    private int toPixels(int units) { return Fixed.mul(units, toScreen) >> FRACBITS; }
    private int screenX(int x) { return toPixels(x - mapX); }
    private int screenY(int y) { return height - toPixels(y - mapY); }

    /** Follows the picture's size; the original's never changed. */
    void resize(int width, int height) {
        if (this.width == width && this.height == height) return;
        this.width = width;
        this.height = height;
        if (doom.game.level == null || lastMap < 0) return;
        findLimits(doom.game.level);
        setScale(Math.clamp(toScreen, minScale, maxScale));
        aim();
        // A saved view belongs to the old size.
        big = false;
    }

    /** Leaves the map: also at every level start, intermission and finale. */
    void stop() {
        doom.game.automapActive = false;
        big = false;
    }

    /** AM_Start. The view, marks and zoom survive until another level's map is opened. */
    private void start() {
        if (lastMap != doom.game.map || lastEpisode != doom.game.episode) {
            Arrays.fill(markX, -1);
            nextMark = 0;
            findLimits(doom.game.level);
            toScreen = Fixed.div(minScale, (int) (0.7 * FRACUNIT));
            if (toScreen > maxScale) toScreen = minScale;
            toMap = Fixed.div(FRACUNIT, toScreen);
            lastMap = doom.game.map;
            lastEpisode = doom.game.episode;
        }
        doom.game.automapActive = true;
        followedX = Integer.MAX_VALUE;
        panX = panY = 0;
        zoom = FRACUNIT;
        mapWidth = toMapUnits(width);
        mapHeight = toMapUnits(height);
        Mobj mo = doom.game.console().mo;
        mapX = mo.x - mapWidth / 2;
        mapY = mo.y - mapHeight / 2;
        move();
        save();
        opened.run();
    }

    /** AM_findMinMaxBoundaries: how far to zoom out and in. */
    private void findLimits(Level level) {
        minX = minY = Integer.MAX_VALUE;
        maxX = maxY = -Integer.MAX_VALUE;
        for (Vertex v : level.vertexes) {
            if (v.x < minX) minX = v.x;
            else if (v.x > maxX) maxX = v.x;
            if (v.y < minY) minY = v.y;
            else if (v.y > maxY) maxY = v.y;
        }
        int across = Fixed.div(width << FRACBITS, maxX - minX), down = Fixed.div(height << FRACBITS, maxY - minY);
        minScale = Math.max(Math.min(across, down), Fixed.div(width << FRACBITS, MAX_SPAN << FRACBITS));
        maxScale = Math.max(minScale, Fixed.div(height << FRACBITS, 2 * PLAYERRADIUS));
    }

    private void save() {
        oldX = mapX;
        oldY = mapY;
        oldWidth = mapWidth;
        oldHeight = mapHeight;
    }

    /** AM_restoreScaleAndLoc. */
    private void restore() {
        mapWidth = oldWidth;
        mapHeight = oldHeight;
        Mobj mo = doom.game.console().mo;
        mapX = follow ? mo.x - mapWidth / 2 : oldX;
        mapY = follow ? mo.y - mapHeight / 2 : oldY;
        toScreen = Fixed.div(width << FRACBITS, mapWidth);
        toMap = Fixed.div(FRACUNIT, toScreen);
    }

    private void setScale(int scale) {
        toScreen = scale;
        toMap = Fixed.div(FRACUNIT, scale);
    }

    /** AM_activateNewScale: keeps the middle where it is. */
    private void aim() {
        mapX += mapWidth / 2;
        mapY += mapHeight / 2;
        mapWidth = toMapUnits(width);
        mapHeight = toMapUnits(height);
        mapX -= mapWidth / 2;
        mapY -= mapHeight / 2;
    }

    /** AM_changeWindowLoc: pans, keeping the middle inside the level. */
    private void move() {
        if (panX != 0 || panY != 0) {
            follow = false;
            followedX = Integer.MAX_VALUE;
        }
        mapX = Math.clamp(mapX + panX, minX - mapWidth / 2, maxX - mapWidth / 2);
        mapY = Math.clamp(mapY + panY, minY - mapHeight / 2, maxY - mapHeight / 2);
    }

    /** AM_Responder: true when the map used the key. */
    boolean responder(Event event) {
        int key = event.key();
        if (!doom.game.automapActive) {
            if (event.type() != Event.KEY_DOWN || key != Event.TAB || doom.game.console().mo == null) return false;
            start();
            return true;
        }
        if (event.type() == Event.KEY_UP) {
            if (!follow && (key == Event.LEFT || key == Event.RIGHT)) panX = 0;
            else if (!follow && (key == Event.UP || key == Event.DOWN)) panY = 0;
            else if (key == Event.EQUALS || key == Event.MINUS) zoom = FRACUNIT;
            return false;
        }
        boolean used = keyDown(key);
        if (reveal.typed(Cheats.letter(event))) {
            cheating = (cheating + 1) % 3;
            return false;
        }
        return used;
    }

    private boolean keyDown(int key) {
        Player player = doom.game.console();
        int step = toMapUnits(PAN);
        switch (key) {
            case Event.LEFT, Event.RIGHT, Event.UP, Event.DOWN -> {
                if (follow) return false;
                if (key == Event.LEFT || key == Event.RIGHT) panX = key == Event.LEFT ? -step : step;
                else panY = key == Event.DOWN ? -step : step;
            }
            case Event.EQUALS -> zoom = ZOOM_IN;
            case Event.MINUS -> zoom = ZOOM_OUT;
            case Event.TAB -> stop();
            case '0' -> {
                big = !big;
                if (big) {
                    save();
                    setScale(minScale);
                    aim();
                } else {
                    restore();
                }
            }
            case 'f' -> {
                follow = !follow;
                followedX = Integer.MAX_VALUE;
                player.message = strings.get(follow ? "AMSTR_FOLLOWON" : "AMSTR_FOLLOWOFF");
            }
            case 'g' -> {
                grid = !grid;
                player.message = strings.get(grid ? "AMSTR_GRIDON" : "AMSTR_GRIDOFF");
            }
            case 'm' -> {
                // The original's buffer holds 19 characters, so a longer replacement text loses the number.
                String marked = strings.get("AMSTR_MARKEDSPOT") + " " + nextMark;
                player.message = marked.substring(0, Math.min(marked.length(), 19));
                markX[nextMark] = mapX + mapWidth / 2;
                markY[nextMark] = mapY + mapHeight / 2;
                nextMark = (nextMark + 1) % MARKS;
            }
            case 'c' -> {
                Arrays.fill(markX, -1);
                nextMark = 0;
                player.message = strings.get("AMSTR_MARKSCLEARED");
            }
            default -> { return false; }
        }
        return true;
    }

    /** AM_Ticker. */
    void ticker() {
        if (!doom.game.automapActive) return;
        Mobj mo = doom.game.console().mo;
        if (follow && (followedX != mo.x || followedY != mo.y)) {
            // Whole pixels, so the lines do not shimmer as the player walks.
            mapX = toMapUnits(toPixels(mo.x)) - mapWidth / 2;
            mapY = toMapUnits(toPixels(mo.y)) - mapHeight / 2;
            followedX = mo.x;
            followedY = mo.y;
        }
        if (zoom != FRACUNIT) {
            setScale(Math.clamp(Fixed.mul(toScreen, zoom), minScale, maxScale));
            aim();
        }
        if (panX != 0 || panY != 0) move();
    }

    /** AM_Drawer. */
    void draw(Screen to) {
        doom.video.fill(to, 0, 0, width, height, 0);
        if (grid) drawGrid(to);
        drawWalls(to);
        Mobj mo = doom.game.console().mo;
        drawShape(to, cheating > 0 ? cheatArrow : arrow, FRACUNIT, mo, WHITE);
        if (cheating == 2)
            for (Sector sector : doom.game.level.sectors)
                for (Mobj thing = sector.thinglist; thing != null; thing = thing.snext)
                    drawShape(to, triangle, 16 << FRACBITS, thing, GREENS);
        to.pixels[width * (height + 1) / 2] = (byte) GRAYS;
        for (int i = 0; i < MARKS; i++) {
            if (markX[i] == -1) continue;
            int x = screenX(markX[i]), y = screenY(markY[i]);
            if (x >= 0 && x <= width - 5 && y >= 0 && y <= height - 6) doom.video.patch(to, x, y, numbers[i]);
        }
    }

    private void drawGrid(Screen to) {
        int block = 128 << FRACBITS;
        for (int x = firstGridLine(mapX, doom.game.level.blockOriginX, block); x < mapX + mapWidth; x += block)
            drawLine(to, x, mapY, x, mapY + mapHeight, GRID);
        for (int y = firstGridLine(mapY, doom.game.level.blockOriginY, block); y < mapY + mapHeight; y += block)
            drawLine(to, mapX, y, mapX + mapWidth, y, GRID);
    }

    private static int firstGridLine(int edge, int origin, int block) {
        int over = (edge - origin) % block;
        return over == 0 ? edge : edge + block - over;
    }

    private void drawWalls(Screen to) {
        boolean map = doom.game.console().powers[Defs.PW_ALLMAP] != 0;
        for (Line wall : doom.game.level.lines) {
            int colour = wallColour(wall, map);
            if (colour >= 0) drawLine(to, wall.v1.x, wall.v1.y, wall.v2.x, wall.v2.y, colour);
        }
    }

    /** -1 for a wall the player should not see. */
    private int wallColour(Line wall, boolean computerMap) {
        boolean hidden = (wall.flags & Defs.ML_DONTDRAW) != 0;
        if (cheating == 0 && (wall.flags & Defs.ML_MAPPED) == 0) return computerMap && !hidden ? GRAYS + 3 : -1;
        if (hidden && cheating == 0) return -1;
        if (wall.backsector == null) return REDS;
        if (wall.special == 39) return REDS + 8;
        if ((wall.flags & Defs.ML_SECRET) != 0) return REDS;
        if (wall.backsector.floorheight != wall.frontsector.floorheight) return BROWNS;
        if (wall.backsector.ceilingheight != wall.frontsector.ceilingheight) return YELLOWS;
        return cheating > 0 ? GRAYS : -1;
    }

    /** AM_drawLineCharacter. */
    private void drawShape(Screen to, int[] shape, int scale, Mobj at, int colour) {
        int sin = doom.tables.sin(at.angle), cos = doom.tables.cos(at.angle);
        for (int i = 0; i < shape.length; i += 4) {
            int ax = Fixed.mul(scale, shape[i]), ay = Fixed.mul(scale, shape[i + 1]);
            int bx = Fixed.mul(scale, shape[i + 2]), by = Fixed.mul(scale, shape[i + 3]);
            if (at.angle != 0) {
                int x = Fixed.mul(ax, cos) - Fixed.mul(ay, sin);
                ay = Fixed.mul(ax, sin) + Fixed.mul(ay, cos);
                ax = x;
                x = Fixed.mul(bx, cos) - Fixed.mul(by, sin);
                by = Fixed.mul(bx, sin) + Fixed.mul(by, cos);
                bx = x;
            }
            drawLine(to, ax + at.x, ay + at.y, bx + at.x, by + at.y, colour);
        }
    }

    private int outcode(int x, int y) {
        return (y < 0 ? TOP : y >= height ? BOTTOM : 0) | (x < 0 ? LEFT : x >= width ? RIGHT : 0);
    }

    /** AM_clipMline: Cohen-Sutherland. False when no part of the line shows; else {@link #line} holds the rest. */
    private boolean clip(int ax, int ay, int bx, int by) {
        int right = mapX + mapWidth, top = mapY + mapHeight;
        int a = ay > top ? TOP : ay < mapY ? BOTTOM : 0, b = by > top ? TOP : by < mapY ? BOTTOM : 0;
        if ((a & b) != 0) return false;
        a |= ax < mapX ? LEFT : ax > right ? RIGHT : 0;
        b |= bx < mapX ? LEFT : bx > right ? RIGHT : 0;
        if ((a & b) != 0) return false;
        line[0] = screenX(ax);
        line[1] = screenY(ay);
        line[2] = screenX(bx);
        line[3] = screenY(by);
        a = outcode(line[0], line[1]);
        b = outcode(line[2], line[3]);
        while ((a & b) == 0) {
            if ((a | b) == 0) return true;
            int outside = a != 0 ? a : b;
            int dx = line[2] - line[0], dy = line[3] - line[1], x, y;
            if ((outside & (TOP | BOTTOM)) != 0) {
                int past = (outside & TOP) != 0 ? line[1] : line[1] - height;
                x = line[0] + dx * past / -dy;
                y = (outside & TOP) != 0 ? 0 : height - 1;
            } else {
                x = (outside & RIGHT) != 0 ? width - 1 : 0;
                y = line[1] + dy * (x - line[0]) / dx;
            }
            int end = outside == a ? 0 : 2;
            line[end] = x;
            line[end + 1] = y;
            if (end == 0) a = outcode(x, y);
            else b = outcode(x, y);
        }
        return false;
    }

    /** AM_drawFline: Bresenham. */
    private void drawLine(Screen to, int ax, int ay, int bx, int by, int colour) {
        if (!clip(ax, ay, bx, by)) return;
        int x = line[0], y = line[1], endX = line[2], endY = line[3];
        int spanX = 2 * Math.abs(endX - x), spanY = 2 * Math.abs(endY - y);
        int stepX = endX < x ? -1 : 1, stepY = endY < y ? -1 : 1;
        boolean flat = spanX > spanY;
        int error = flat ? spanY - spanX / 2 : spanX - spanY / 2;
        while (true) {
            to.pixels[y * width + x] = (byte) colour;
            if (flat ? x == endX : y == endY) return;
            if (error >= 0) {
                if (flat) y += stepY;
                else x += stepX;
                error -= flat ? spanX : spanY;
            }
            if (flat) x += stepX;
            else y += stepY;
            error += flat ? spanY : spanX;
        }
    }
}

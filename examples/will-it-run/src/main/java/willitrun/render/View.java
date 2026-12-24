// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.render;

import willitrun.Doom;
import willitrun.api.Renderer;
import willitrun.api.Skin;
import willitrun.core.Fixed;
import willitrun.core.Screen;
import willitrun.core.Tables;
import willitrun.world.Defs;
import willitrun.world.GameState;
import willitrun.world.Level;
import willitrun.world.Mobj;
import willitrun.world.Player;
import willitrun.world.Sector;
import willitrun.world.Thinker;

/**
 * r_main.c: the camera, and the tables that depend on the picture's size. A wider picture keeps the original's focal
 * length, so it shows more to the sides instead of stretching; a taller one shows more above and below.
 */
public final class View implements Renderer {
    static final int LIGHTS = 16, SCALE_LIGHTS = 48, DISTANCE_LIGHTS = 128;
    private static final int STATUS_BAR = 32, DARKEST = 31, ORIGINAL_HEIGHT = 200, LONGEST_STEP = 32 << 16;

    private final Doom doom;
    private final Textures textures;
    private final SpriteFrames frames;
    private final Planes planes;
    private final Sprites sprites;
    private final Walls walls;
    final Tables tables;
    final Canvas canvas;
    final int skyFlat;
    int skyTexture;

    // Set when the picture's size changes.
    private int screenWidth, screenHeight, blocks;
    /** The view window. */
    int left, top, width, height, centerX, centerY;
    /** Pixels between the eye and the picture: half the original view's width. */
    int focal;
    /** Wider than the original view for its focal length. */
    boolean wide;
    /** Half the angle in view. */
    int clipAngle;
    /** Screen column by fine angle, a quarter turn right (0) to a quarter turn left. */
    final int[] angleToX = new int[Fixed.FINEANGLES / 2];
    int[] xToAngle, columnStretch, rowSlope;
    /** Weapons and sky: pixels per picture pixel, and the reverse. */
    int flatScale, flatStep;
    /** The picture rows of weapons and sky that lie on the view's centre line. */
    int weaponMiddle, skyMiddle;
    /** Positions in COLORMAP by light level, then by scale (walls, sprites) or distance (floors). */
    final int[][] scaleLight = new int[LIGHTS][SCALE_LIGHTS];
    final int[][] distanceLight = new int[LIGHTS][DISTANCE_LIGHTS];

    // Set for each frame.
    int x, y, z, angle, sin, cos, extraLight;
    /** One light for everything (night vision, invulnerability), or -1. */
    int fixedLight;
    final int[] fixedLights = new int[SCALE_LIGHTS];
    /** Floor and ceiling heights by sector, blended between tics. */
    int[] floors = {}, ceilings = {};
    private int frac;

    // The frame around a small view: lump numbers, in the order top, bottom, left, right, then corners.
    private final int[] edges;

    public View(Doom doom) {
        this.doom = doom;
        tables = doom.tables;
        textures = doom.materials instanceof Textures t ? t : new Textures(doom);
        frames = new SpriteFrames(doom);
        canvas = new Canvas();
        skyFlat = textures.skyFlat();
        planes = new Planes(this, textures);
        sprites = new Sprites(this, textures, frames);
        walls = new Walls(this, textures, planes, sprites);
        sprites.connect(walls);
        String[] names = {"T", "B", "L", "R", "TL", "TR", "BL", "BR"};
        edges = new int[names.length];
        for (int i = 0; i < names.length; i++) edges[i] = doom.wad.check("BRDR_" + names[i]);
        // R_InitLightTables: 160 is the full-size focal length, whatever the view's size.
        for (int light = 0; light < LIGHTS; light++)
            for (int i = 0; i < DISTANCE_LIGHTS; i++)
                distanceLight[light][i] = map(light, (Fixed.div(160 << 16, i + 1 << 20) >> 12) / 2);
    }

    /** The colormap for a light level, {@code brighter} steps nearer than the far distance. */
    private static int map(int light, int brighter) {
        return 256 * Math.max(0, Math.min((LIGHTS - 1 - light) * 4 - brighter, DARKEST));
    }

    /** Index into the light tables for a sector's light level, with the extra light of a gun flash. */
    int light(int level) { return Math.max(0, Math.min((level >> 4) + extraLight, LIGHTS - 1)); }

    /**
     * Doom 1.9 chose the sky only when a game started, so Doom II kept its first sky until a saved game was loaded.
     * This follows id's later fix and chooses it for every map.
     */
    @Override public void levelLoaded() {
        GameState game = doom.game;
        int sky = game.mode == Defs.COMMERCIAL ? game.map < 12 ? 1 : game.map < 21 ? 2 : 3
                : game.episode >= 1 && game.episode <= 4 ? game.episode : 1;
        skyTexture = textures.texture("SKY" + sky);
        Level level = game.level;
        floors = new int[level.sectors.length];
        ceilings = new int[level.sectors.length];
        textures.prepare(level, skyTexture);
        boolean[] ready = new boolean[doom.info.sprites.length];
        for (Thinker t = level.thinkers.cap.next; t != level.thinkers.cap; t = t.next) {
            if (!(t instanceof Mobj thing) || ready[thing.sprite]) continue;
            ready[thing.sprite] = true;
            frames.prepare(thing.sprite, textures);
        }
    }

    /** Rows of a full view (blocks 11), one above the status bar (10) or a smaller one in a frame (3-9). */
    private static int viewHeight(int screenHeight, int blocks) {
        if (blocks >= 11) return screenHeight;
        return blocks == 10 ? screenHeight - STATUS_BAR : blocks * (screenHeight - STATUS_BAR) / 10 & ~7;
    }

    private static int viewWidth(int screenWidth, int blocks) {
        return blocks >= 10 ? screenWidth : blocks * screenWidth / 10 & ~7;
    }

    /** R_ExecuteSetViewSize. At 320x200 every table equals the original's. */
    private void resize(Screen to, int size) {
        screenWidth = to.width;
        screenHeight = to.height;
        blocks = size;
        width = viewWidth(to.width, size);
        height = viewHeight(to.height, size);
        left = (to.width - width) / 2;
        top = size >= 10 ? 0 : (to.height - STATUS_BAR - height) / 2;
        centerX = width / 2;
        centerY = height / 2;
        focal = 16 * Math.min(size, 10);
        wide = width > 2 * focal;
        flatScale = Fixed.FRACUNIT * 2 * focal / 320;
        flatStep = Fixed.FRACUNIT * 320 / (2 * focal);
        // Weapons were drawn to meet the bottom of a 200-row screen: in a taller view, move them down with the edge.
        int lower = centerY - viewHeight(ORIGINAL_HEIGHT, size) / 2;
        weaponMiddle = (100 << 16) + Fixed.FRACUNIT / 2 - lower * flatStep;
        // The sky picture starts 100 rows above its horizon. A taller view would run off its top, so lower it.
        skyMiddle = Math.max(100 << 16, centerY * flatStep);
        mapAngles();

        columnStretch = new int[width];
        for (int i = 0; i < width; i++) columnStretch[i] = Fixed.div(Fixed.FRACUNIT, Math.abs(tables.cos(xToAngle[i])));
        rowSlope = new int[height];
        for (int i = 0; i < height; i++)
            rowSlope[i] = Fixed.div(focal << 16, Math.abs((i - height / 2 << 16) + Fixed.FRACUNIT / 2));
        for (int light = 0; light < LIGHTS; light++)
            for (int i = 0; i < SCALE_LIGHTS; i++) scaleLight[light][i] = map(light, i * 320 / (2 * focal) / 2);
        planes.resize();
        walls.resize();
    }

    /** R_InitTextureMapping: which column shows each direction, and which direction each column shows. */
    private void mapAngles() {
        int[] tangent = tables.finetangent;
        int length = Fixed.div(focal << 16, tangent[Fixed.FINEANGLES / 4 + Fixed.FINEANGLES / 8]);
        for (int i = 0; i < angleToX.length; i++) {
            long column = (centerX << 16) - ((long) tangent[i] * length >> 16) + Fixed.FRACUNIT - 1 >> 16;
            angleToX[i] = (int) Math.max(-1, Math.min(column, width + 1));
        }
        xToAngle = new int[width + 1];
        for (int column = 0, i = angleToX.length - 1; column <= width; column++) {
            while (i > 0 && angleToX[i - 1] <= column) i--;
            xToAngle[column] = (i << Fixed.ANGLETOFINESHIFT) - Fixed.ANG90;
        }
        for (int i = 0; i < angleToX.length; i++) angleToX[i] = Math.max(0, Math.min(angleToX[i], width));
        clipAngle = xToAngle[0];
    }

    /**
     * A position between last tic's and this one's. Nothing pushes itself more than 30 units in a tic, so a longer step
     * is a jump, not a movement: a bullet puff put back under the ceiling, or the eye on a level's first tic.
     */
    int blend(int before, int now) {
        return Math.abs((long) now - before) > LONGEST_STEP ? now : before + part(now - before);
    }

    private int part(int step) { return frac >= Fixed.FRACUNIT ? step : (int) ((long) step * frac >> 16); }

    @Override public void view(Player player, Screen to, int blocks, int frac) {
        blocks = Math.max(3, Math.min(blocks, 11));
        if (to.width != screenWidth || to.height != screenHeight || blocks != this.blocks) resize(to, blocks);
        this.frac = frac;
        Level level = doom.game.level;
        for (int i = 0; i < level.sectors.length; i++) {
            Sector s = level.sectors[i];
            floors[i] = blend(s.prevFloor, s.floorheight);
            ceilings[i] = blend(s.prevCeiling, s.ceilingheight);
        }
        // R_SetupFrame. Angles blend the short way round because their difference wraps.
        Mobj eye = player.mo;
        x = blend(eye.prevX, eye.x);
        y = blend(eye.prevY, eye.y);
        z = blend(player.prevViewz, player.viewz);
        angle = eye.prevAngle + part(eye.angle - eye.prevAngle);
        sin = tables.sin(angle);
        cos = tables.cos(angle);
        extraLight = player.extralight;
        fixedLight = player.fixedcolormap != 0 ? player.fixedcolormap * 256 : -1;
        java.util.Arrays.fill(fixedLights, fixedLight);

        canvas.target(to, left, top, height, textures.colormaps());
        planes.clear();
        sprites.clear(level.sectors.length);
        walls.draw(level);
        planes.draw();
        sprites.draw(player);
        Skin skin = doom.wad.skin();
        if (skin != null) skin.overView(to, left, top, width, height, player, fixedLight >= 0 ? fixedLight
                : scaleLight[light(eye.subsector.sector.lightlevel)][SCALE_LIGHTS - 1], doom.game.leveltime);
    }

    /** R_PointToDist: distance from the eye. */
    int distanceTo(int toX, int toY) {
        int dx = Math.abs(toX - x), dy = Math.abs(toY - y);
        int more = Math.max(dx, dy), less = Math.min(dx, dy);
        int slope = more != 0 ? Fixed.div(less, more) : 0;
        return Fixed.div(more, tables.sin(tables.tantoangle[slope >> 5] + Fixed.ANG90));
    }

    @Override public void border(Screen to, int blocks) {
        if (blocks >= 10) return;
        blocks = Math.max(3, blocks);
        int w = viewWidth(to.width, blocks), h = viewHeight(to.height, blocks), below = to.height - STATUS_BAR;
        int x = (to.width - w) / 2, y = (below - h) / 2;
        String flat = doom.game.mode == Defs.COMMERCIAL ? "GRNROCK" : "FLOOR7_2";
        doom.video.tile(to, 0, 0, to.width, y, flat);
        doom.video.tile(to, 0, y + h, to.width, below - y - h, flat);
        doom.video.tile(to, 0, y, x, h, flat);
        doom.video.tile(to, x + w, y, to.width - x - w, h, flat);
        for (int i = 0; i < w; i += 8) {
            edge(to, x + i, y - 8, 0);
            edge(to, x + i, y + h, 1);
        }
        for (int i = 0; i < h; i += 8) {
            edge(to, x - 8, y + i, 2);
            edge(to, x + w, y + i, 3);
        }
        edge(to, x - 8, y - 8, 4);
        edge(to, x + w, y - 8, 5);
        edge(to, x - 8, y + h, 6);
        edge(to, x + w, y + h, 7);
    }

    private void edge(Screen to, int x, int y, int piece) {
        if (edges[piece] >= 0) doom.video.patch(to, x, y, edges[piece]);
    }
}

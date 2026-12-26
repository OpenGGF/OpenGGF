// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.render;

import java.util.Arrays;
import willitrun.core.Fixed;
import willitrun.core.Wad;
import willitrun.info.Info;
import willitrun.world.Defs;
import willitrun.world.Mobj;
import willitrun.world.Player;
import willitrun.world.PspDef;
import willitrun.world.Sector;

/** The second half of r_things.c: things in the room, drawn far to near behind the walls that cover them. */
final class Sprites {
    /** In place of a light: draw the fuzz effect. */
    private static final int SHADOW = -1;
    private static final int NEAREST = 4 << 16;
    private static final int UNSET = -2;

    /** vissprite_t: one thing's picture, placed on the screen. */
    private static final class Shown {
        int x1, x2, x, y, z, top, firstColumn, scale, columnStep, middle, light, colours;
        byte[] picture;
    }

    private final View view;
    private final Textures textures;
    private final SpriteFrames frames;
    private Walls walls;
    private Shown[] shown = new Shown[128];
    private int count;
    private int[] order = new int[128];
    private final Shown weapon = new Shown();
    /** By sector: the frame in which its things were gathered. */
    private int[] gathered = {};
    private int frame;

    Sprites(View view, Textures textures, SpriteFrames frames) {
        this.view = view;
        this.textures = textures;
        this.frames = frames;
    }

    void connect(Walls walls) { this.walls = walls; }

    /** R_ClearSprites. */
    void clear(int sectors) {
        count = 0;
        if (gathered.length < sectors) gathered = new int[sectors];
        frame++;
    }

    /** R_AddSprites: called for every visible part of a sector, but its things are added once. */
    void gather(Sector room) {
        if (gathered[room.index] == frame) return;
        gathered[room.index] = frame;
        int[] lights = view.scaleLight[view.light(room.lightlevel)];
        for (Mobj thing = room.thinglist; thing != null; thing = thing.snext) place(thing, lights);
    }

    /** R_ProjectSprite. */
    private void place(Mobj thing, int[] lights) {
        int x = view.blend(thing.prevX, thing.x), y = view.blend(thing.prevY, thing.y);
        int dx = x - view.x, dy = y - view.y;
        int depth = Fixed.mul(dx, view.cos) + Fixed.mul(dy, view.sin);
        if (depth < NEAREST) return;
        int scale = Fixed.div(view.focal << 16, depth);
        int across = -(Fixed.mul(dy, view.cos) - Fixed.mul(dx, view.sin));
        // The original drops a thing far to the side by its centre. Its view was too narrow for anyone to notice.
        if (!view.wide && Math.abs(across) > depth << 2) return;

        int frameNumber = thing.frame & Info.FF_FRAMEMASK;
        if (!frames.has(thing.sprite, frameNumber)) return;
        int side = frames.turns(thing.sprite, frameNumber)
                ? view.tables.pointToAngle(view.x, view.y, x, y) - thing.angle + Fixed.ANG45 / 2 * 9 >>> 29 : 0;
        byte[] picture = textures.patch(frames.picture(thing.sprite, frameNumber, side));
        long left = (long) across - (Wad.i16(picture, 4) << 16);
        long x1 = column(left, scale);
        if (x1 > view.width) return;
        long x2 = column(left + (Wad.i16(picture, 0) << 16), scale) - 1;
        if (x2 < 0) return;

        if (count == shown.length) {
            shown = Arrays.copyOf(shown, 2 * count);
            order = new int[2 * count];
        }
        Shown s = shown[count];
        if (s == null) s = shown[count] = new Shown();
        count++;
        s.x = x;
        s.y = y;
        s.z = view.blend(thing.prevZ, thing.z);
        s.top = s.z + (Wad.i16(picture, 6) << 16);
        s.middle = s.top - view.z;
        s.scale = scale;
        s.colours = (thing.flags & Defs.MF_TRANSLATION) >>> Defs.MF_TRANSSHIFT;
        fit(s, (int) x1, (int) x2, picture, frames.flipped(thing.sprite, frameNumber, side), Fixed.div(Fixed.FRACUNIT, scale));
        if ((thing.flags & Defs.MF_SHADOW) != 0) s.light = SHADOW;
        else if (view.fixedLight >= 0) s.light = view.fixedLight;
        else if ((thing.frame & Info.FF_FULLBRIGHT) != 0) s.light = 0;
        else s.light = lights[Math.min(scale >> 12, View.SCALE_LIGHTS - 1)];
    }

    /** Screen column of a point {@code across} map units (fixed point) from the centre line. */
    private long column(long across, int scale) { return (view.centerX << 16) + (across * scale >> 16) >> 16; }

    /** Clips a picture to the view's sides and chooses its first column. */
    private void fit(Shown s, int x1, int x2, byte[] picture, boolean flipped, int step) {
        s.x1 = Math.max(x1, 0);
        s.x2 = Math.min(x2, view.width - 1);
        s.picture = picture;
        s.columnStep = flipped ? -step : step;
        s.firstColumn = (flipped ? (Wad.i16(picture, 0) << 16) - 1 : 0) + s.columnStep * (s.x1 - x1);
    }

    /** R_DrawMasked: sprites far to near, then the see-through walls no sprite needed, then the weapon. */
    void draw(Player player) {
        for (int i = 0; i < count; i++) {
            // R_SortVisSprites: smallest scale first; equal ones keep the order they were found in.
            int at = i;
            for (; at > 0 && shown[order[at - 1]].scale > shown[i].scale; at--) order[at] = order[at - 1];
            order[at] = i;
        }
        for (int i = 0; i < count; i++) drawBehindWalls(shown[order[i]]);
        for (int i = walls.drawnCount - 1; i >= 0; i--) {
            Walls.DrawSeg d = walls.drawn[i];
            if (d.masked != Walls.NONE) walls.drawMasked(d, d.x1, d.x2);
        }
        int[] lights = view.scaleLight[view.light(player.mo.subsector.sector.lightlevel)];
        for (PspDef layer : player.psprites) if (layer.state != null) drawWeapon(player, layer, lights);
    }

    /** R_DrawSprite: clips each column by the nearest wall in front of the sprite, nearest walls last in the list. */
    private void drawBehindWalls(Shown s) {
        int[] clips = walls.clips;
        int top = 2 * view.width, bottom = 3 * view.width;
        Arrays.fill(clips, top + s.x1, top + s.x2 + 1, UNSET);
        Arrays.fill(clips, bottom + s.x1, bottom + s.x2 + 1, UNSET);
        for (int i = walls.drawnCount - 1; i >= 0; i--) {
            Walls.DrawSeg d = walls.drawn[i];
            if (d.x1 > s.x2 || d.x2 < s.x1 || d.silhouette == 0 && d.masked == Walls.NONE) continue;
            int x1 = Math.max(d.x1, s.x1), x2 = Math.min(d.x2, s.x2);
            if (Math.max(d.scale1, d.scale2) < s.scale
                    || Math.min(d.scale1, d.scale2) < s.scale && !Walls.behind(s.x, s.y, d.seg)) {
                if (d.masked != Walls.NONE) walls.drawMasked(d, x1, x2);
                continue; // the wall is behind the sprite
            }
            if ((d.silhouette & Walls.SIL_BOTTOM) != 0 && s.z < d.bottomHeight)
                for (int x = x1; x <= x2; x++) if (clips[bottom + x] == UNSET) clips[bottom + x] = clips[d.bottomClip + x];
            if ((d.silhouette & Walls.SIL_TOP) != 0 && s.top > d.topHeight)
                for (int x = x1; x <= x2; x++) if (clips[top + x] == UNSET) clips[top + x] = clips[d.topClip + x];
        }
        for (int x = s.x1; x <= s.x2; x++) {
            if (clips[top + x] == UNSET) clips[top + x] = -1;
            if (clips[bottom + x] == UNSET) clips[bottom + x] = view.height;
        }
        draw(s, top, bottom);
    }

    /** R_DrawPSprite: the weapon or its flash, placed for a 320x200 screen. */
    private void drawWeapon(Player player, PspDef layer, int[] lights) {
        int sprite = layer.state.sprite, frameNumber = layer.state.frame & Info.FF_FRAMEMASK;
        if (!frames.has(sprite, frameNumber)) return;
        byte[] picture = textures.patch(frames.picture(sprite, frameNumber, 0));
        int left = layer.sx - (160 << 16) - (Wad.i16(picture, 4) << 16);
        int x1 = (int) column(left, view.flatScale);
        int x2 = (int) column(left + (Wad.i16(picture, 0) << 16), view.flatScale) - 1;
        if (x1 > view.width || x2 < 0) return;
        Shown s = weapon;
        s.middle = view.weaponMiddle - (layer.sy - (Wad.i16(picture, 6) << 16));
        s.scale = view.flatScale;
        s.colours = 0;
        fit(s, x1, x2, picture, frames.flipped(sprite, frameNumber, 0), view.flatStep);
        int hidden = player.powers[Defs.PW_INVISIBILITY];
        if (hidden > 4 * 32 || (hidden & 8) != 0) s.light = SHADOW;
        else if (view.fixedLight >= 0) s.light = view.fixedLight;
        else if ((layer.state.frame & Info.FF_FULLBRIGHT) != 0) s.light = 0;
        else s.light = lights[View.SCALE_LIGHTS - 1];
        draw(s, Walls.NO_ROOM, walls.fullHeight());
    }

    /** R_DrawVisSprite. The clips name lists in {@link Walls#clips}. */
    private void draw(Shown s, int topClip, int bottomClip) {
        byte[] picture = s.picture;
        int screenTop = (view.centerY << 16) - Fixed.mul(s.middle, s.scale);
        int step = Math.abs(s.columnStep), column = s.firstColumn;
        for (int x = s.x1; x <= s.x2; x++, column += s.columnStep)
            posts(x, picture, Wad.i32(picture, 8 + 4 * (column >> 16)), s.middle, step, s.scale, screenTop, s.light,
                    topClip, bottomClip, s.colours);
    }

    /**
     * R_DrawMaskedColumn: one screen column of a picture with holes. {@code middle} is the source row at the view's
     * centre line and {@code screenTop} the screen row of the picture's top, both in fixed point.
     */
    void posts(int x, byte[] data, int post, int middle, int step, int scale, int screenTop, int light, int topClip,
            int bottomClip, int colours) {
        int above = walls.clips[topClip + x], below = walls.clips[bottomClip + x];
        for (; data[post] != -1; post += Wad.u8(data, post + 1) + 4) {
            int row = Wad.u8(data, post);
            int from = screenTop + scale * row, to = from + scale * Wad.u8(data, post + 1);
            int top = Math.max(from + 0xffff >> 16, above + 1), bottom = Math.min(to - 1 >> 16, below - 1);
            if (top > bottom) continue;
            if (light == SHADOW) view.canvas.fuzz(x, top, bottom);
            else if (colours != 0)
                view.canvas.translated(x, top, bottom, data, post + 3, middle - (row << 16), step, light, colours);
            else view.canvas.column(x, top, bottom, data, post + 3, middle - (row << 16), step, light);
        }
    }
}

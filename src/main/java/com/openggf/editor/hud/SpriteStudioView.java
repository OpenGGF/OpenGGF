package com.openggf.editor.hud;

import com.openggf.editor.hud.EditorHudLayout.Rect;
import com.openggf.editor.sprite.SpriteStudioSession;
import com.openggf.editor.sprite.SpriteStudioSession.Area;
import com.openggf.editor.sprite.SpriteStudioSession.Mirror;
import com.openggf.editor.sprite.SpriteStudioSession.Tool;
import com.openggf.level.objects.creation.CreationPalette;

import static com.openggf.editor.hud.EditorHudTheme.*;

/**
 * Where the picture sits in the drawing area. A sprite pixel is always a whole number of screen
 * pixels, so every cell is the same size and edges stay sharp at any window size.
 */
public final class SpriteStudioView {
    private static final int MARGIN = 8, MAX_ZOOM = 64;

    private Rect area = new Rect(0, 0, 1, 1);
    private int scale = 1, width = 1, height = 1;
    /** Screen pixels per sprite pixel, and the picture's top left inside the area in screen pixels. */
    private int zoom = 1;
    private double left, top;
    private boolean fitted = true;
    public boolean grid = true;

    /** Moves a picture that is a window on something larger; returns how many of its pixels it really moved. */
    public interface Scroller { int by(int pixels); }
    /** Whole steps of a {@link Scroller}. */
    private static final int STEP = 16;
    private Scroller across, down;
    private int least = 1;

    /** Follows the drawing area for a window on something larger, which moves along so that it always fills the area. */
    public void place(Rect next, int uiScale, int windowWidth, int windowHeight, int mostWidth, int mostHeight, Scroller moveAcross, Scroller moveDown) {
        boolean first = across == null, changed = first || !next.equals(area) || uiScale != scale;
        double middleX = cellX(area.x() + area.w() / 2), middleY = cellY(area.y() + area.h() / 2);
        across = moveAcross;
        down = moveDown;
        width = windowWidth;
        height = windowHeight;
        if (!changed) return;
        area = next;
        scale = uiScale;
        fitted = false;
        least = Math.max(1, (int) Math.ceil(Math.max(area.w() * scale / mostWidth, area.h() * scale / mostHeight)));
        if (first) focus(width / 2.0, height / 2.0, 0);
        else focus(middleX, middleY, zoom);
    }

    /** Puts a pixel in the middle; a zoom of 0 is one at which shapes and pixels are both easy to see. */
    public void focus(double x, double y, int wanted) {
        zoom = Math.clamp(wanted == 0 ? Math.max(least, 2 * scale) : wanted, least, MAX_ZOOM);
        left = Math.floor(area.w() * scale / 2 - x * zoom);
        top = Math.floor(area.h() * scale / 2 - y * zoom);
        hold();
    }

    /** Follows the drawing area and the sprite's size; a fitted view stays fitted. */
    public void place(Rect next, int uiScale, int spriteWidth, int spriteHeight) {
        if (across != null) { across = down = null; least = 1; width = 0; }
        boolean changed = !next.equals(area) || uiScale != scale || spriteWidth != width || spriteHeight != height;
        if (!changed) return;
        if (spriteWidth != width || spriteHeight != height) fitted = true;
        area = next;
        scale = uiScale;
        width = spriteWidth;
        height = spriteHeight;
        if (fitted) fit();
        else hold();
    }

    /** The pixel in the middle of what is in sight. */
    public int middleX() { return cellX(area.x() + area.w() / 2); }
    public int middleY() { return cellY(area.y() + area.h() / 2); }

    public void fit() {
        if (across != null) { focus(middleX(), middleY(), least); return; }
        fitted = true;
        int roomX = (int) (area.w() * scale) - MARGIN * scale * 2, roomY = (int) (area.h() * scale) - MARGIN * scale * 2;
        zoom = Math.clamp(Math.min(roomX / width, roomY / height), 1, MAX_ZOOM);
        left = Math.floor((area.w() * scale - width * zoom) / 2);
        top = Math.floor((area.h() * scale - height * zoom) / 2);
    }

    /** Zooms by whole steps and keeps the sprite pixel under a point where it is. */
    public void zoom(int steps, double x, double y) {
        double px = (x - area.x()) * scale, py = (y - area.y()) * scale;
        double cellX = (px - left) / zoom, cellY = (py - top) / zoom;
        int next = zoom;
        for (int i = 0; i < Math.abs(steps); i++) next = steps > 0 ? next + Math.max(1, next / 4) : next - Math.max(1, next / 5);
        next = Math.clamp(next, least, MAX_ZOOM);
        if (next == zoom) return;
        zoom = next;
        left = Math.round(px - cellX * zoom);
        top = Math.round(py - cellY * zoom);
        fitted = false;
        hold();
    }

    public void zoom(int steps) { zoom(steps, area.x() + area.w() / 2, area.y() + area.h() / 2); }

    public void pan(double dx, double dy) {
        left += dx * scale;
        top += dy * scale;
        fitted = false;
        hold();
    }

    /** Keeps some of the picture in sight. */
    private void hold() {
        if (across != null) {
            left = covered(left, width, area.w(), across);
            top = covered(top, height, area.h(), down);
            return;
        }
        double edgeX = Math.min(width * zoom, area.w() * scale / 3), edgeY = Math.min(height * zoom, area.h() * scale / 3);
        left = Math.round(Math.clamp(left, edgeX - width * zoom, area.w() * scale - edgeX));
        top = Math.round(Math.clamp(top, edgeY - height * zoom, area.h() * scale - edgeY));
    }

    /** Moves the window under an area it would no longer fill, as far as there is more to show. */
    private double covered(double at, int size, float room, Scroller window) {
        double reach = size * zoom, space = room * scale;
        if (at > 0) at += (double) window.by(-(int) Math.ceil(at / zoom / STEP) * STEP) * zoom;
        else if (at + reach < space) at += (double) window.by((int) Math.ceil((space - at - reach) / zoom / STEP) * STEP) * zoom;
        return Math.round(reach >= space ? Math.clamp(at, space - reach, 0) : (space - reach) / 2);
    }

    /** Scrolls just enough to show a pixel, for a cursor moved by keys or a pad. */
    public void reveal(int x, int y) {
        double margin = Math.min(2 * zoom, Math.min(area.w(), area.h()) * scale / 4);
        double cellX = left + x * zoom, cellY = top + y * zoom;
        if (cellX < margin) left += margin - cellX;
        if (cellY < margin) top += margin - cellY;
        if (cellX + zoom > area.w() * scale - margin) left -= cellX + zoom - area.w() * scale + margin;
        if (cellY + zoom > area.h() * scale - margin) top -= cellY + zoom - area.h() * scale + margin;
        if (fitted && zoom * width <= area.w() * scale && zoom * height <= area.h() * scale) fit();
        else hold();
    }

    public int cellX(double x) { return (int) Math.floor(((x - area.x()) * scale - left) / zoom); }
    public int cellY(double y) { return (int) Math.floor(((y - area.y()) * scale - top) / zoom); }
    /** A sprite pixel's left and top edges in units. */
    public float x(double cell) { return area.x() + (float) (left + cell * zoom) / scale; }
    public float y(double cell) { return area.y() + (float) (top + cell * zoom) / scale; }
    public float cell() { return zoom / (float) scale; }
    public int percent() { return zoom * 100 / scale; }
    Rect area() { return area; }

    // ------------------------------------------------------------------ drawing

    /** {@code pointX/pointY} is the pixel under the pointer or cursor; {@code cursor} marks a key or pad cursor. */
    public void draw(SpriteStudioPainter ui, SpriteStudioSession session, boolean pointed, int pointX, int pointY, boolean cursor) {
        ui.rect(area.x(), area.y(), area.w(), area.h(), TILE, 1);
        if (!ui.drawing()) return;
        ui.clip(area);
        float x = x(0), y = y(0), w = width * cell(), h = height * cell(), thin = 1f / scale;
        ui.rect(x - 3, y - 2, w + 8, h + 7, SHADOW, .35f);
        ui.rect(x - 1, y - 1, w + 2, h + 2, LINE, 1);
        ui.image(ui.pictures().canvas(), x, y, w, h, 0, 0, width / 128f, height / 128f, 1);
        // The grid stops where it would hide the picture instead of helping.
        if (grid && cell() >= 4) for (int pass = 0; pass < 2; pass++) {
            int step = pass == 0 ? 1 : 8;
            float alpha = pass == 0 ? .16f : .34f;
            for (int i = step; i < width; i += step) if (pass == 1 || i % 8 != 0) ui.rect(x(i), y, thin, h, BACKDROP, alpha);
            for (int i = step; i < height; i += step) if (pass == 1 || i % 8 != 0) ui.rect(x, y(i), w, thin, BACKDROP, alpha);
        }
        mirrorAxes(ui, session, x, y, w, h);
        if (session.tool() == Tool.HITBOX) hitbox(ui, session, x, y, w, h);
        Area area = session.carriedArea();
        if (area != null) ants(ui, area);
        if (pointed) pointer(ui, session, pointX, pointY, cursor);
        ui.unclip();
    }

    private void mirrorAxes(SpriteStudioPainter ui, SpriteStudioSession session, float x, float y, float w, float h) {
        boolean both = session.mirror() == Mirror.BOTH;
        if (both || session.mirror() == Mirror.HORIZONTAL) dashes(ui, x(width / 2.0), y - 5, h + 10, true, 0xFF9ECF);
        if (both || session.mirror() == Mirror.VERTICAL) dashes(ui, x - 5, y(height / 2.0), w + 10, false, 0xFF9ECF);
    }

    private void dashes(SpriteStudioPainter ui, float x, float y, float length, boolean down, int rgb) {
        for (float at = 0; at < length; at += 6) {
            float run = Math.min(4, length - at);
            if (down) { ui.rect(x - 1, y + at, 2, run, SHADOW, .5f); ui.rect(x - .5f, y + at, 1, run, rgb, 1); }
            else { ui.rect(x + at, y - 1, run, 2, SHADOW, .5f); ui.rect(x + at, y - .5f, run, 1, rgb, 1); }
        }
    }

    private void hitbox(SpriteStudioPainter ui, SpriteStudioSession session, float x, float y, float w, float h) {
        var box = session.hitbox();
        float l = x(box.x()), t = y(box.y()), r = x(box.x() + box.width()), b = y(box.y() + box.height());
        ui.rect(x, y, w, t - y, BACKDROP, .55f);
        ui.rect(x, b, w, y + h - b, BACKDROP, .55f);
        ui.rect(x, t, l - x, b - t, BACKDROP, .55f);
        ui.rect(r, t, x + w - r, b - t, BACKDROP, .55f);
        ui.frame(new Rect(l - 2, t - 2, r - l + 4, b - t + 4), SHADOW, .8f);
        ui.frame(new Rect(l - 1, t - 1, r - l + 2, b - t + 2), GOOD, 1);
        for (float hx : new float[] {l, r}) for (float hy : new float[] {t, b}) handle(ui, hx, hy);
    }

    private void handle(SpriteStudioPainter ui, float x, float y) {
        ui.rect(x - 3, y - 3, 6, 6, SHADOW, 1);
        ui.rect(x - 2, y - 2, 4, 4, GOOD, 1);
    }

    /** Marching ants around the marked or carried pixels. */
    public void ants(SpriteStudioPainter ui, Area area) {
        float l = x(area.x()), t = y(area.y()), r = x(area.x() + area.width()), b = y(area.y() + area.height());
        int phase = (int) (ui.tick() / 6 % 8);
        for (float at = -phase; at < r - l; at += 4) {
            int rgb = Math.floorMod(Math.round((at + phase) / 4), 2) == 0 ? TEXT : SHADOW;
            float from = Math.max(0, at), to = Math.min(r - l, at + 4);
            if (to > from) { ui.rect(l + from, t - 1, to - from, 1, rgb, 1); ui.rect(r - to, b, to - from, 1, rgb, 1); }
        }
        for (float at = -phase; at < b - t; at += 4) {
            int rgb = Math.floorMod(Math.round((at + phase) / 4), 2) == 0 ? TEXT : SHADOW;
            float from = Math.max(0, at), to = Math.min(b - t, at + 4);
            if (to > from) { ui.rect(r, t + from, 1, to - from, rgb, 1); ui.rect(l - 1, b - to, 1, to - from, rgb, 1); }
        }
    }

    /** Shows exactly which pixels the brush will touch, in the colour it will leave. */
    private void pointer(SpriteStudioPainter ui, SpriteStudioSession session, int px, int py, boolean cursor) {
        Tool tool = session.tool();
        boolean brushes = tool == Tool.PENCIL || tool == Tool.ERASER || tool == Tool.LINE || tool == Tool.RECTANGLE || tool == Tool.ELLIPSE;
        int size = brushes ? session.brush() : 1, from = brushes ? -(size - 1) / 2 : 0;
        float x = x(px + from), y = y(py + from), span = size * cell();
        boolean inside = px >= 0 && py >= 0 && px < width && py < height;
        if (!inside && !cursor && (tool == Tool.FILL || tool == Tool.PICK || tool == Tool.REPLACE)) return;
        if (!session.stroking() && (tool == Tool.PENCIL || tool == Tool.FILL || tool == Tool.LINE || tool == Tool.RECTANGLE
                || tool == Tool.ELLIPSE || tool == Tool.REPLACE) && session.color() != 0)
            ui.rect(x, y, span, span, CreationPalette.rgb(session.colors()[session.color()]), .85f);
        ui.frame(new Rect(x - 2, y - 2, span + 4, span + 4), SHADOW, .7f);
        ui.frame(new Rect(x - 1, y - 1, span + 2, span + 2), cursor ? GOLD : TEXT, cursor ? .8f + .2f * (float) Math.sin(ui.tick() * .15) : 1);
    }
}

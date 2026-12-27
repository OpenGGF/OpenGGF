package com.openggf.editor.hud;

import com.openggf.editor.ground.GroundBall;
import com.openggf.editor.ground.GroundProfile;
import com.openggf.editor.ground.GroundSession;
import com.openggf.editor.ground.GroundSession.Mode;
import com.openggf.editor.ground.GroundSession.Reach;
import com.openggf.editor.ground.GroundSession.Shaper;
import com.openggf.editor.ground.GroundShape;
import com.openggf.editor.hud.EditorHudLayout.Rect;
import com.openggf.editor.sprite.SpriteStudioSession.Tool;

import java.util.Arrays;

import static com.openggf.editor.hud.EditorHudTheme.*;

/**
 * The level on the studio's canvas while its ground is painted: picture and solid shape, what the
 * tool in hand would do, the other places an edit reaches and the ball that rolls over the shape.
 * The HUD and a desktop window both draw it.
 */
public final class SpriteStudioGroundView {
    private static final int CELL = GroundSession.CELL, TILE = GroundSession.TILE, PAUSE = 40, BACK = EditorHudTheme.TILE;
    /** What the game redraws in play, on the canvas and in words. */
    public static final int MOVES = 0xFF9AD8;

    private final SpriteStudioView view;
    private SpriteStudioPainter ui;
    private GroundSession ground;
    private int pointX, pointY;
    private GroundBall ball;
    private long rolledOver;
    private int pause;
    /** What was last pointed at; it stays while the pointer is on the panel. */
    private int thing = -1, line = -1;
    private boolean moves;
    /** Corners of every place in the window that looks like {@link #thing}, as x and y in turn. */
    private int[] places = new int[0];
    private int placed, placedThing = -1, placedSize;
    private long placedRevision = -1;
    private GroundSession placedGround;

    public SpriteStudioGroundView(SpriteStudioView view) { this.view = view; }

    /** Forgets the ball and what was pointed at, for a new visit or another way of working. */
    public void restart() { ball = null; pause = 0; thing = line = -1; moves = false; }

    /** Notes the pixel of the window under the pointer or cursor. */
    public void point(GroundSession session, int x, int y) { thing = session.thing(x, y); line = session.line(x, y); moves = session.moves(x, y); }

    /** What was last pointed at, for {@link GroundSession#places}; -1 for nothing. */
    public int thing() { return thing; }
    /** The row of colours of the tile last pointed at; -1 for one that takes any. */
    public int line() { return line; }
    /** Whether the game redraws the tile last pointed at in play. */
    public boolean moves() { return moves; }

    /** One step of the ball, which rolls over the shape as it is now, again and again. */
    public void update(GroundSession session) {
        if (session == null || session.mode() != Mode.SHAPE || !session.ball() || session.stroking()) { ball = null; pause = PAUSE / 2; return; }
        if (session.revision() != rolledOver) { rolledOver = session.revision(); ball = null; pause = PAUSE / 2; }
        if (ball != null && !ball.done()) { ball.step(); return; }
        if (pause-- > 0) return;
        pause = PAUSE;
        ball = new GroundBall(session);
        int left = view.cellX(view.area().x()) + 6, top = Math.max(0, view.cellY(view.area().y()));
        if (session.chosen()) { left = Math.max(left, session.chosenColumn() * CELL - 3 * CELL); top = Math.max(top, session.chosenRow() * CELL - 4 * CELL); }
        ball.drop(left, top);
    }

    /** The window moved over the level; the ball stays where it is in the level. */
    public void scrolled(GroundSession session, int dx, int dy) { if (ball != null) ball.shift(-dx, -dy); rolledOver = session.revision(); }

    /** {@code x/y} is the pixel under the pointer or cursor; {@code cursor} marks a key or pad cursor. */
    public void draw(SpriteStudioPainter painter, GroundSession session, boolean pointed, int x, int y, boolean cursor) {
        ui = painter;
        ground = session;
        pointX = x;
        pointY = y;
        canvas(view.area(), pointed, cursor);
    }

    /** A ready piece as it would stand in the level, turned the way it is in hand. */
    public static void sketch(SpriteStudioPainter ui, GroundSession ground, GroundShape piece, Rect box, float largest) {
        int width = piece.columns() * CELL, height = piece.rows() * CELL;
        float size = Math.min(largest, Math.min(box.w() / width, box.h() / height)), thin = 1f / ui.scale();
        float left = ui.snap(box.x() + (box.w() - width * size) / 2), top = ui.snap(box.y() + (box.h() - height * size) / 2);
        columns(ground, piece, (x, from, to) -> {
            float at = left + x * size;
            ui.rect(ui.snap(at), top + from * size, ui.snap(at + size) - ui.snap(at) + (size < 1 ? thin : 0), (to - from) * size, ACCENT, 1);
            if (from > 0 || piece == GroundShape.FLAT) ui.rect(ui.snap(at), top + from * size, ui.snap(at + size) - ui.snap(at) + thin, Math.max(1, size), TEXT, 1);
        });
    }

    private interface Run { void at(int x, int from, int to); }

    /** The solid runs of a piece, column by column. */
    private static void columns(GroundSession ground, GroundShape piece, Run run) {
        int width = piece.columns() * CELL, height = piece.rows() * CELL;
        for (int x = 0; x < width; x++) {
            int from = -1;
            for (int y = 0; y <= height; y++) {
                boolean solid = y < height && piece.solid(x, y, ground.across(), ground.down());
                if (solid && from < 0) from = y;
                if (!solid && from >= 0) { run.at(x, from, y); from = -1; }
            }
        }
    }

    // ------------------------------------------------------------------ canvas

    private void canvas(Rect area, boolean pointed, boolean cursor) {
        boolean shape = ground.mode() == Mode.SHAPE;
        ui.rect(area.x(), area.y(), area.w(), area.h(), BACK, 1);
        if (!ui.drawing()) return;
        ui.clip(area);
        float x = view.x(0), y = view.y(0), w = ground.width() * view.cell(), h = ground.height() * view.cell();
        float u = SpriteStudioPictures.groundU(ground), v = SpriteStudioPictures.groundV(ground);
        ui.image(ui.pictures().ground(), x, y, w, h, 0, 0, u, v, 1);
        if (shape) ui.image(ui.pictures().solid(), x, y, w, h, 0, 0, u, v, 1);
        int left = Math.max(0, view.cellX(area.x())), right = Math.min(ground.width() - 1, view.cellX(area.right()));
        int top = Math.max(0, view.cellY(area.y())), bottom = Math.min(ground.height() - 1, view.cellY(area.bottom()));
        if (view.grid) grid(left, top, right, bottom, x, y, w, h);
        if (ground.shaped() && (shape || ground.guide())) outline(left, top, right, bottom, shape);
        if (!shape && ground.anyMoves()) moving(left, top, right, bottom);
        if (ground.reach() == Reach.EVERYWHERE) others(left, top, right, bottom, shape ? CELL : TILE);
        if (ground.carriedArea() != null) view.ants(ui, ground.carriedArea());
        if (shape && ground.chosen() && !ground.stroking()) chosen();
        if (pointed) { if (shape) aim(); else brush(cursor); }
        if (shape && ball != null) ball();
        ui.unclip();
    }

    private void grid(int left, int top, int right, int bottom, float x, float y, float w, float h) {
        float thin = 1f / ui.scale();
        int block = ground.blockSize();
        for (int step : new int[] {1, TILE, CELL, block}) {
            if (step == 1 && view.cell() < 4 || step == TILE && view.cell() < 1.5) continue;
            int rgb = step == block ? TEXT : BACKDROP;
            float alpha = step == 1 ? .12f : step == TILE ? .22f : step == CELL ? .3f : .35f;
            int shiftX = step == block ? Math.floorMod(-ground.originX(), step) : 0, shiftY = step == block ? Math.floorMod(-ground.originY(), step) : 0;
            for (int i = shiftX + Math.floorDiv(left - shiftX, step) * step; i <= right; i += step) if (i > 0) ui.rect(view.x(i), y, thin, h, rgb, alpha);
            for (int i = shiftY + Math.floorDiv(top - shiftY, step) * step; i <= bottom; i += step) if (i > 0) ui.rect(x, view.y(i), w, thin, rgb, alpha);
        }
    }

    /** The edge of everything solid, as thin lines between pixels. */
    private void outline(int left, int top, int right, int bottom, boolean strong) {
        float thick = strong ? 1 : 1f / ui.scale();
        int from = left / CELL * CELL, count = right - from + 2;
        int[] tops = new int[count], bottoms = new int[count];
        for (int row = top / CELL; row <= bottom / CELL; row++) {
            GroundProfile[] now = row(row, from, count), above = row == 0 ? null : row(row - 1, from, count), below = (row + 1) * CELL >= ground.height() ? null : row(row + 1, from, count);
            for (int i = 0; i < count; i++) {
                int column = now[i / CELL] == null ? 0 : now[i / CELL].column(i % CELL);
                tops[i] = column > 0 ? CELL - column : 0;
                bottoms[i] = column > 0 ? CELL : -column;
            }
            for (int i = 0, start; i < count; i = start) {
                start = i + 1;
                if (tops[i] == bottoms[i]) continue;
                boolean open = tops[i] > 0 || above != null && !solid(above, i, CELL - 1);
                while (start < count && tops[start] < bottoms[start] && tops[start] == tops[i] && (tops[start] > 0 || above != null && !solid(above, start, CELL - 1)) == open) start++;
                if (open) edge(view.x(from + i), view.y(row * CELL + tops[i]), (start - i) * view.cell(), thick, strong);
            }
            for (int i = 0; i < count; i++) if (tops[i] < bottoms[i] && (bottoms[i] < CELL || below != null && !solid(below, i, 0)))
                edge(view.x(from + i), view.y(row * CELL + bottoms[i]), view.cell(), thick, false);
            for (int i = 1; i < count; i++) {
                boolean was = tops[i - 1] < bottoms[i - 1], is = tops[i] < bottoms[i];
                if (was && is && tops[i - 1] < bottoms[i] && tops[i] < bottoms[i - 1]) {
                    upright(from + i, row, tops[i - 1], tops[i], thick, strong);
                    upright(from + i, row, bottoms[i - 1], bottoms[i], thick, false);
                } else {
                    if (was) upright(from + i, row, tops[i - 1], bottoms[i - 1], thick, false);
                    if (is) upright(from + i, row, tops[i], bottoms[i], thick, false);
                }
            }
        }
    }

    private GroundProfile[] row(int row, int from, int count) {
        var cells = new GroundProfile[(count + CELL - 1) / CELL];
        for (int i = 0; i < cells.length; i++) cells[i] = from + i * CELL < ground.width() ? ground.profile(from / CELL + i, row) : null;
        return cells;
    }

    private static boolean solid(GroundProfile[] cells, int x, int y) { return cells[x / CELL] != null && cells[x / CELL].solid(x % CELL, y); }

    private void upright(int x, int row, int from, int to, float thick, boolean strong) {
        if (from != to) edge(view.x(x), view.y(row * CELL + Math.min(from, to)), thick, Math.abs(to - from) * view.cell() + thick, strong);
    }

    private void edge(float x, float y, float w, float h, boolean strong) { ui.rect(x, y, w, h, strong ? TEXT : 0x9CC8FF, strong ? 1 : .75f); }

    /** Frames the areas that the game redraws in play. */
    private void moving(int left, int top, int right, int bottom) {
        float span = TILE * view.cell(), thin = Math.max(1f / ui.scale(), .75f);
        for (int y = top / TILE * TILE; y <= bottom; y += TILE) for (int x = left / TILE * TILE; x <= right; x += TILE) {
            if (!ground.moves(x, y)) continue;
            float at = view.x(x), down = view.y(y);
            if (!ground.moves(x, y - TILE)) ui.rect(at, down, span, thin, MOVES, 1);
            if (!ground.moves(x, y + TILE)) ui.rect(at, down + span - thin, span, thin, MOVES, 1);
            if (!ground.moves(x - TILE, y)) ui.rect(at, down, thin, span, MOVES, 1);
            if (!ground.moves(x + TILE, y)) ui.rect(at + span - thin, down, thin, span, MOVES, 1);
        }
    }

    /** Frames every other place in sight that changes together with the one pointed at. */
    private void others(int left, int top, int right, int bottom, int size) {
        if (thing < 0) return;
        if (thing != placedThing || size != placedSize || ground != placedGround || ground.revision() != placedRevision) find(size);
        float span = size * view.cell();
        for (int i = 0; i < placed; i += 2) if (places[i] + size > left && places[i] <= right && places[i + 1] + size > top && places[i + 1] <= bottom)
            ui.frame(new Rect(view.x(places[i]), view.y(places[i + 1]), span, span), GOLD, .85f);
    }

    /** Looks through the window only when it shows something else, not in every frame. */
    private void find(int size) {
        placedThing = thing;
        placedSize = size;
        placedGround = ground;
        placedRevision = ground.revision();
        placed = 0;
        for (int y = 0; y < ground.height(); y += size) for (int x = 0; x < ground.width(); x += size) if (ground.thing(x, y) == thing) {
            if (placed == places.length) places = Arrays.copyOf(places, Math.max(64, placed * 2));
            places[placed++] = x;
            places[placed++] = y;
        }
    }

    /** The cell the panel talks about, with the way it slopes. */
    private void chosen() {
        float x = view.x(ground.chosenColumn() * CELL), y = view.y(ground.chosenRow() * CELL), size = CELL * view.cell();
        ui.frame(new Rect(x - 1, y - 1, size + 2, size + 2), SHADOW, .8f);
        ui.frame(new Rect(x, y, size, size), GOLD, 1);
        int angle = ground.chosenAngle();
        double turn = angle == 0xFF ? 0 : angle * Math.PI / 128, dx = Math.cos(turn), dy = Math.sin(turn), reach = size * .75;
        for (double at = -reach; at <= reach; at += 1) ui.rect((float) (x + size / 2 + dx * at) - .5f, (float) (y + size / 2 + dy * at) - .5f, 1.5f, 1.5f, GOLD, 1);
    }

    private void brush(boolean cursor) {
        Tool tool = ground.tool();
        boolean brushes = tool != Tool.FILL && tool != Tool.PICK && tool != Tool.SELECT;
        int size = brushes ? ground.brush() : 1, from = brushes ? -(size - 1) / 2 : 0;
        float x = view.x(pointX + from), y = view.y(pointY + from), span = size * view.cell(), tile = TILE * view.cell();
        ui.frame(new Rect(view.x(pointX / TILE * TILE), view.y(pointY / TILE * TILE), tile, tile), TEXT, .4f);
        if (!ground.stroking() && brushes && tool != Tool.ERASER && ground.color() != 0) ui.rect(x, y, span, span, ground.rgb(ground.color()), .85f);
        ui.frame(new Rect(x - 2, y - 2, span + 4, span + 4), SHADOW, .7f);
        ui.frame(new Rect(x - 1, y - 1, span + 2, span + 2), cursor ? GOLD : TEXT, 1);
    }

    /** Where a ready piece would go, the cell another tool would change, or the point the surface is taken by. */
    private void aim() {
        if (ground.stroking()) return;
        if (ground.shaper() == Shaper.PIECE) {
            int left = ground.pieceColumn(pointX) * CELL, top = ground.pieceRow(pointY) * CELL;
            var piece = ground.piece();
            columns(ground, piece, (x, from, to) -> {
                ui.rect(view.x(left + x), view.y(top + from), view.cell(), (to - from) * view.cell(), ground.passable() ? GOLD : ACCENT, .7f);
                if (from > 0) ui.rect(view.x(left + x), view.y(top + from), view.cell(), Math.max(1, view.cell() / 2), TEXT, 1);
            });
            ui.frame(new Rect(view.x(left), view.y(top), piece.columns() * CELL * view.cell(), piece.rows() * CELL * view.cell()), GOLD, 1);
        } else if (ground.shaper() == Shaper.LINE) {
            float x = view.x(pointX + .5), y = view.y(pointY + .5);
            for (int side = -1; side <= 1; side += 2) {
                for (int i = 0; i < 5; i++) { int half = 3 - Math.max(0, i - 1); ui.rect(x - half - .5f, y + side * (4 + i) - .5f, 2 * half + 1, 1, SHADOW, .8f); }
                for (int i = 0; i < 3; i++) ui.rect(x - 2.5f + i, y + side * (5 + i) - .5f, 5 - 2 * i, 1, GOLD, 1);
            }
            ui.rect(x - 5, y - 1, 10, 2, SHADOW, .8f);
            ui.rect(x - 4, y - .5f, 8, 1, GOLD, 1);
        } else ui.frame(new Rect(view.x(pointX / CELL * CELL), view.y(pointY / CELL * CELL), CELL * view.cell(), CELL * view.cell()), GOLD, 1);
    }

    /** A gold ball with a white stripe that shows it turning. */
    private void ball() {
        float size = GroundBall.SIZE * view.cell(), radius = size / 2, x = view.x(ball.x()), y = view.y(ball.y()) - radius, step = 1f / ui.scale();
        double turn = ball.turned() * 2 * Math.PI, normalX = -Math.sin(turn), normalY = Math.cos(turn);
        for (float dy = -radius; dy < radius; dy += step) {
            float half = (float) Math.sqrt(Math.max(0, radius * radius - (dy + step / 2) * (dy + step / 2)));
            ui.rect(x - half, y + dy, 2 * half, step, SHADOW, 1);
            float inner = half - Math.max(step, view.cell() * .5f);
            if (inner <= 0 || Math.abs(dy) > radius - view.cell() * .5f) continue;
            ui.rect(x - inner, y + dy, 2 * inner, step, GOLD, 1);
            // The stripe is where a pixel lies near the ball's own axis.
            double stripe = radius * .28, middle = -dy * normalY, a = Math.abs(normalX) < 1e-3 ? Math.abs(middle) < stripe ? -radius : radius : (middle - stripe) / normalX,
                    b = Math.abs(normalX) < 1e-3 ? radius : (middle + stripe) / normalX;
            float from = (float) Math.max(-inner, Math.min(a, b)), to = (float) Math.min(inner, Math.max(a, b));
            if (to > from) ui.rect(x + from, y + dy, to - from, step, TEXT, 1);
        }
    }
}

package com.openggf.editor.hud;

import com.openggf.editor.ground.GroundBall;
import com.openggf.editor.ground.GroundProfile;
import com.openggf.editor.ground.GroundSession;
import com.openggf.editor.ground.GroundSession.Mode;
import com.openggf.editor.ground.GroundSession.Reach;
import com.openggf.editor.ground.GroundSession.Shaper;
import com.openggf.editor.ground.GroundShape;
import com.openggf.editor.hud.EditorHud.Glyph;
import com.openggf.editor.hud.EditorHud.Prompt;
import com.openggf.editor.hud.EditorHudLayout.Rect;
import com.openggf.editor.hud.SpriteStudioPictures.Icon;
import com.openggf.editor.sprite.SpriteStudioSession.Tool;
import com.openggf.editor.sprite.SpriteStudioText;
import com.openggf.i18n.UiMessages;

import java.util.List;
import java.util.Map;

import static com.openggf.editor.hud.EditorHudTheme.*;

/** Painting the ground: the level itself on the studio's canvas, once as a picture and once as a solid shape. */
final class SpriteStudioGround {
    private static final int CELL = GroundSession.CELL, TILE = GroundSession.TILE, LINES = 4, COLORS = 16, PAUSE = 40;

    private final SpriteStudioHud hud;
    private SpriteStudioUi ui;
    private GroundSession ground;
    private boolean compact, fresh = true;
    private GroundBall ball;
    private long rolledOver;
    private int pause;
    /** What was last pointed at; it stays while the pointer is on the panel. */
    private int thing = -1, line = -1;
    private boolean moves;

    SpriteStudioGround(SpriteStudioHud hud) { this.hud = hud; }

    /** A new visit starts at the spot it was opened on. */
    void enter() { fresh = true; restart(); }

    void restart() { ball = null; pause = 0; thing = line = -1; moves = false; }

    void build(SpriteStudioUi target, EditorHudLayout layout) {
        ui = target;
        ground = hud.ground();
        compact = SpriteStudioScreen.compact(layout);
        hud.screen.borrow(ui, compact);
        boolean shape = ground.mode() == Mode.SHAPE;
        float w = layout.width(), top = compact ? 20 : 22, bottom = layout.promptBar().y();
        float cell = compact ? 15 : 20, rail = cell * 2 + (compact ? 4 : 6), side = compact ? 82 : 156, dock = !shape ? 0 : compact ? 30 : 58;
        var stage = new Rect(rail, top, w - rail - side, bottom - top - dock);
        hud.view.place(stage, ui.scale, ground.width(), ground.height(), GroundSession.MAX_WIDTH, GroundSession.MAX_HEIGHT, hud::scrollX, hud::scrollY);
        if (fresh) { fresh = false; hud.view.focus(ground.focusX() + .5, ground.focusY() + .5, 0); hud.aim(ground.focusX(), ground.focusY()); }
        if (hud.pointed()) { thing = ground.thing(hud.cellX, hud.cellY); line = ground.line(hud.cellX, hud.cellY); moves = ground.moves(hud.cellX, hud.cellY); }
        if (ui.drawing()) canvas(stage);
        hud.screen.topBar(new Rect(0, 0, w, top));
        rail(new Rect(0, top, rail, bottom - top), cell, shape);
        if (shape) pieces(new Rect(rail, stage.bottom(), stage.w(), dock));
        panel(new Rect(w - side, top, side, bottom - top), shape);
    }

    // ------------------------------------------------------------------ input that belongs to this page

    /** Digits choose a ready piece in the shape view and a colour of the row in hand in the picture. */
    void digit(int digit) {
        var session = hud.ground();
        if (session.mode() == Mode.PICTURE) session.color(digit == 0 ? 0 : session.color() / COLORS * COLORS + digit);
        else if (digit >= 1 && digit <= GroundShape.values().length) session.piece(GroundShape.values()[digit - 1]);
    }

    String panelFocus(String first) { return hud.ground().mode() == Mode.PICTURE ? "panel.paint." + hud.ground().color() : first; }

    /** The ball rolls over the shape as it is now, again and again. */
    void update() {
        var session = hud.ground();
        if (session == null || session.mode() != Mode.SHAPE || !session.ball() || session.stroking()) { ball = null; pause = PAUSE / 2; return; }
        if (session.revision() != rolledOver) { rolledOver = session.revision(); ball = null; pause = PAUSE / 2; }
        if (ball != null && !ball.done()) { ball.step(); return; }
        if (pause-- > 0) return;
        pause = PAUSE;
        ball = new GroundBall(session);
        int left = hud.view.cellX(hud.view.area().x()) + 6, top = Math.max(0, hud.view.cellY(hud.view.area().y()));
        if (session.chosen()) { left = Math.max(left, session.chosenColumn() * CELL - 3 * CELL); top = Math.max(top, session.chosenRow() * CELL - 4 * CELL); }
        ball.drop(left, top);
    }

    /** The window moved over the level; the ball stays where it is in the level. */
    void scrolled(int dx, int dy) { if (ball != null) ball.shift(-dx, -dy); rolledOver = hud.ground().revision(); }

    List<Prompt> prompts(Prompt back, Prompt help, Prompt choose, boolean pointer) {
        var session = hud.ground();
        boolean shape = session.mode() == Mode.SHAPE;
        if (hud.ui().focus != null) return List.of(choose, new Prompt(null, hud.controller() ? "L3" : "Tab", UiMessages.text("editor.sprite_studio.prompt.canvas")), back, help);
        String doing = !shape ? SpriteStudioText.tool(session.tool()) : switch (session.shaper()) {
            case LINE -> UiMessages.text("editor.sprite_studio.ground.line");
            case PICTURE -> UiMessages.text("editor.sprite_studio.ground.follow");
            case REMOVE -> UiMessages.text("editor.sprite_studio.ground.remove");
            case PIECE -> SpriteStudioText.piece(session.piece());
        };
        var panel = new Prompt(null, hud.controller() ? "L3" : "Tab", UiMessages.text("editor.sprite_studio.prompt.panel"));
        if (hud.controller()) return List.of(new Prompt(Glyph.SOUTH, "", doing),
                new Prompt(Glyph.NORTH, "", shape ? UiMessages.text("editor.sprite_studio.ground.pieces") : UiMessages.text("editor.sprite_studio.prompt.tools")),
                new Prompt(Glyph.WEST, "", UiMessages.text("editor.sprite_studio.command.undo")),
                new Prompt(Glyph.BUMPERS, "", shape ? UiMessages.text("editor.sprite_studio.ground.next_piece") : UiMessages.text("editor.sprite_studio.prompt.color")), panel, back, help);
        if (!pointer) return List.of(new Prompt(null, "Enter", doing), panel, back, help);
        boolean erases = session.tool() != Tool.ERASER && session.tool() != Tool.FILL && session.tool() != Tool.PICK && session.tool() != Tool.SELECT;
        return List.of(new Prompt(null, UiMessages.text("editor.sprite_studio.help.right"), shape ? UiMessages.text("editor.sprite_studio.ground.remove")
                        : erases ? UiMessages.text("editor.sprite_studio.tool.eraser") : UiMessages.text("editor.sprite_studio.tool.pick")),
                new Prompt(null, UiMessages.text("editor.sprite_studio.help.wheel"), UiMessages.text("editor.sprite_studio.help.zoom")), back, help);
    }

    // ------------------------------------------------------------------ tools and ready pieces

    private void rail(Rect r, float cell, boolean shape) {
        ui.rect(r.x(), r.y(), r.w(), r.h(), PANEL, 1);
        ui.rect(r.right() - 1, r.y(), 1, r.h(), LINE, 1);
        float left = r.x() + (r.w() - 1 - 2 * cell) / 2, y = r.y() + 2;
        String[] ids = shape ? new String[] {"ground.line", "ground.follow", "ground.remove", null, "", "", "ground.across", "ground.down", "", "", "ground.ball", "view.grid", "view.fit", null}
                : new String[] {"tool.pencil", "tool.eraser", "tool.fill", "tool.line", "tool.rectangle", "tool.ellipse", "tool.pick", "tool.select", "", "", "option.filled", "ground.guide", "view.grid", "view.fit"};
        for (int i = 0; i < ids.length; i++) {
            if (ids[i] != null && ids[i].isEmpty()) { if (i % 2 == 0) y += hud.screen.divider(r, y); continue; }
            Icon icon = ids[i] == null || !ground.filled() ? null : ids[i].equals("tool.rectangle") ? Icon.RECTANGLE_FILLED : ids[i].equals("tool.ellipse") ? Icon.ELLIPSE_FILLED : null;
            if (ids[i] != null) hud.screen.command(ids[i], new Rect(left + i % 2 * cell + .5f, y + .5f, cell - 1, cell - 1), icon);
            if (i % 2 == 1) y += cell;
        }
        if (!shape) hud.screen.brushes(left, y + hud.screen.divider(r, y), cell);
    }

    private void pieces(Rect r) {
        ui.rect(r.x(), r.y(), r.w(), r.h(), PANEL, 1);
        ui.rect(r.x(), r.y(), r.w(), 1, LINE, 1);
        var all = GroundShape.values();
        float gap = compact ? 2 : 4, w = (float) Math.floor((r.w() - gap) / all.length) - gap;
        for (var piece : all) {
            String id = "piece." + piece, label = SpriteStudioText.piece(piece);
            var card = new Rect(r.x() + gap + piece.ordinal() * (w + gap), r.y() + 3, w, r.h() - 5);
            boolean chosen = ground.shaper() == Shaper.PIECE && ground.piece() == piece;
            ui.pill(card, chosen ? ACCENT_DARK : ui.hot(id) ? PANEL_HIGHLIGHT : PANEL_RAISED, 1);
            if (chosen) ui.frame(card, ACCENT, 1);
            float line = SpriteStudioUi.line() + 1, words = compact ? 0 : 2 * line + 1;
            if (ui.drawing()) sketch(piece, new Rect(card.x() + 3, card.y() + 3, w - 6, card.h() - words - 5));
            if (!compact) {
                int rows = SpriteStudioUi.rows(label, w - 4);
                ui.wrappedCentred(label, card.x() + 2, Math.round(card.bottom() - words + (words - rows * (SpriteStudioUi.line() + 2)) / 2), w - 4, chosen ? TEXT : TEXT_DIM);
            }
            if (ui.focused(id)) ui.focusFrame(card);
            var widget = ui.add(id, card).run(() -> { ground.piece(piece); ui.focus = null; });
            widget.tip(label, String.valueOf(piece.ordinal() + 1));
        }
    }

    /** A piece as it would stand in the level, turned the way it is in hand. */
    private void sketch(GroundShape piece, Rect box) {
        int width = piece.columns() * CELL, height = piece.rows() * CELL;
        float size = Math.min(.5f, Math.min(box.w() / width, box.h() / height)), thin = 1f / ui.scale;
        float left = ui.snap(box.x() + (box.w() - width * size) / 2), top = ui.snap(box.y() + (box.h() - height * size) / 2);
        columns(piece, (x, from, to) -> {
            float at = left + x * size;
            ui.rect(ui.snap(at), top + from * size, ui.snap(at + size) - ui.snap(at) + (size < 1 ? thin : 0), (to - from) * size, ACCENT, 1);
            if (from > 0 || piece == GroundShape.FLAT) ui.rect(ui.snap(at), top + from * size, ui.snap(at + size) - ui.snap(at) + thin, Math.max(1, size), TEXT, 1);
        });
    }

    private interface Run { void at(int x, int from, int to); }

    /** The solid runs of a piece, column by column. */
    private void columns(GroundShape piece, Run run) {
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

    // ------------------------------------------------------------------ side panel

    private void panel(Rect r, boolean shape) {
        ui.rect(r.x(), r.y(), r.w(), r.h(), PANEL, 1);
        ui.rect(r.x(), r.y(), 1, r.h(), LINE, 1);
        float pad = compact ? 4 : 7, x = r.x() + pad, w = r.w() - 2 * pad;
        // Where there is little room, how far an edit reaches stays in sight and only the rest scrolls.
        float pinned = compact ? 19 : 0;
        ui.scroll("panel." + ground.mode(), new Rect(x - 3, r.y() + 4, w + 3, r.h() - 6 - pinned), top -> reach(x, shape ? shape(x, (float) top, w) : colors(x, (float) top, w), w, shape));
        if (!compact) return;
        float here = 22;
        small("panel.here", new Rect(x, r.bottom() - 17, here, 15), Icon.ONE_PLACE, "", UiMessages.text("editor.sprite_studio.ground.here"), Reach.HERE);
        int places = ground.places(thing);
        small("panel.everywhere", new Rect(x + here + 2, r.bottom() - 17, w - here - 2, 15), Icon.EVERYWHERE, places > 0 ? String.valueOf(places) : "", UiMessages.text("editor.sprite_studio.ground.everywhere"), Reach.EVERYWHERE);
    }

    private void small(String id, Rect r, Icon icon, String count, String label, Reach reach) {
        boolean on = ground.reach() == reach;
        ui.pill(r, on ? ACCENT_DARK : ui.hot(id) ? PANEL_HIGHLIGHT : PANEL_RAISED, 1);
        if (on) ui.frame(r, ACCENT, 1);
        float wide = SpriteStudioPictures.ICON + (count.isEmpty() ? 0 : 3 + SpriteStudioUi.width(count)), left = Math.round(r.x() + (r.w() - wide) / 2);
        ui.icon(icon, left, r.y() + 1.5f, SpriteStudioPictures.ICON, 1);
        if (!count.isEmpty()) ui.digits(count, left + SpriteStudioPictures.ICON + 3, r.y() + 4, SpriteStudioUi.width(count), on ? TEXT : TEXT_DIM);
        if (ui.focused(id)) ui.focusFrame(r);
        ui.add(id, r).run(() -> ground.reach(reach)).tip(label, "A");
    }

    /** The level's own colours, row by row; the gold mark shows which row the tile under the pointer is drawn with. */
    private float colors(float x, float y, float w) {
        float cw = (float) Math.floor(w / 8), ch = compact ? 8 : 11, left = x + (float) Math.floor((w - 8 * cw) / 2);
        boolean clear = false;
        for (int row = 0; row < LINES; row++) {
            boolean any = false;
            for (int i = 1; i < COLORS; i++) any |= ground.usable(row * COLORS + i);
            if (!any) continue;
            for (int i = 0; i < COLORS; i++) {
                int value = i == 0 ? 0 : row * COLORS + i;
                if (i == 0 ? clear : !ground.usable(value)) continue;
                clear |= i == 0;
                String id = "panel.paint." + value;
                var cell = new Rect(left + i % 8 * cw, y + i / 8 * ch, cw, ch);
                if (i == 0) {
                    ui.checker(new Rect(cell.x() + 1, cell.y() + 1, cw - 2, ch - 2), 4);
                    ui.rect(cell.x() + 2, cell.y() + ch / 2 - .5f, cw - 4, 1, WARN, 1);
                } else ui.rect(cell.x() + 1, cell.y() + 1, cw - 2, ch - 2, ground.rgb(value), 1);
                if (value == ground.color()) { ui.frame(cell, TEXT, 1); ui.frame(cell.inset(1), SHADOW, 1); }
                else if (id.equals(ui.hover)) ui.frame(cell, TEXT_DIM, 1);
                if (ui.focused(id)) ui.focusFrame(cell);
                ui.add(id, cell).run(() -> pick(value)).tip(i == 0 ? UiMessages.text("editor.sprite_studio.color.clear")
                        : UiMessages.text("editor.sprite_studio.color.number", Map.of("number", String.valueOf(i))), i < 10 && value / COLORS == ground.color() / COLORS ? String.valueOf(i) : "");
            }
            if (row == line) ui.rect(left - 3, y + 1, 2, 2 * ch - 2, GOLD, 1);
            y += 2 * ch + 2;
        }
        // The line keeps its place, so nothing below jumps while the pointer moves.
        String own = UiMessages.text("editor.sprite_studio.ground.own_colors");
        if (compact && moves && ground.anyMoves()) ui.wrapped(moving(ground.reach()), x, y + 2, w, MOVES);
        else if (line >= 0 && ground.color() != 0 && ground.color() / COLORS != line) ui.wrapped(own, x, y + 2, w, GOLD);
        y += Math.max(SpriteStudioUi.rows(own, w), compact ? movingRows(w) : 0) * (SpriteStudioUi.line() + 2) + 5;
        String[] edits = {"edit.cut", "edit.copy", "edit.paste", "edit.clear"};
        float each = (float) Math.floor((w + 2) / edits.length), height = compact ? 15 : 20;
        for (int i = 0; i < edits.length; i++) hud.screen.command(edits[i], new Rect(x + i * each, y, each - 2, height), null);
        return y + height + 5;
    }

    private static String moving(Reach reach) {
        return reach == Reach.HERE ? UiMessages.text("editor.sprite_studio.ground.moving.here") : UiMessages.text("editor.sprite_studio.ground.moving.everywhere");
    }

    /** The room that the words about moving tiles take; none in a level without them. */
    private int movingRows(float w) {
        return ground.anyMoves() ? Math.max(SpriteStudioUi.rows(moving(Reach.HERE), w), SpriteStudioUi.rows(moving(Reach.EVERYWHERE), w)) : 0;
    }

    private void pick(int value) {
        ground.color(value);
        if (value != 0 && (ground.tool() == Tool.ERASER || ground.tool() == Tool.PICK)) ground.tool(Tool.PENCIL);
    }

    private float shape(float x, float y, float w) {
        if (!compact) y = ui.wrapped(UiMessages.text("editor.sprite_studio.ground.blue"), x, y, w, TEXT_DIM) + 3;
        y = settings(x, y, w);
        return compact ? ui.wrapped(UiMessages.text("editor.sprite_studio.ground.blue"), x, y, w, TEXT_DIM) + 3 : y;
    }

    private float settings(float x, float y, float w) {
        if (ground.chosen()) {
            int angle = ground.chosenAngle(), degrees = angle == 0xFF ? 0 : Math.round(Math.abs((byte) angle) * 360 / 256f);
            boolean own = ground.ownAngle();
            y = ui.stepper("panel.slope", x, y, w, UiMessages.text("editor.sprite_studio.ground.slope"), degrees + "°", -1, ground::turnAngle);
            if (own) y = button("panel.slope_auto", x, y, w, UiMessages.text("editor.sprite_studio.ground.automatic"), () -> ground.turnAngle(0));
        }
        y = ui.toggle("panel.passable", x, y, w, UiMessages.text("editor.sprite_studio.ground.passable"), ground.passable(), () -> ground.passable(!ground.passable()));
        if (ground.reach() == Reach.HERE)
            y = ui.toggle("panel.draws", x, y, w, UiMessages.text("editor.sprite_studio.ground.draws"), ground.drawsToo(), () -> ground.drawsToo(!ground.drawsToo()));
        if (!ground.twoTracks()) return y + 3;
        String track = switch (ground.tracks()) {
            case 1 -> UiMessages.text("editor.sprite_studio.ground.track.first");
            case 2 -> UiMessages.text("editor.sprite_studio.ground.track.second");
            default -> UiMessages.text("editor.sprite_studio.ground.track.both");
        };
        y = ui.stepper("panel.track", x, y, w, UiMessages.text("editor.sprite_studio.ground.track"), track, -1, by -> ground.tracks(Math.floorMod(ground.tracks() % 3 + by, 3) == 0 ? 3 : Math.floorMod(ground.tracks() % 3 + by, 3)));
        if (ground.tracks() != 3) y = ui.wrapped(UiMessages.text("editor.sprite_studio.ground.track.hint"), x, y, w, TEXT_DIM);
        return y + 3;
    }

    /** How far an edit reaches, with how many places that is, and how much more can be painted. */
    private float reach(float x, float y, float w, boolean shape) {
        int places = ground.places(thing);
        boolean moving = !shape && moves && ground.anyMoves();
        String now = moving ? moving(ground.reach()) : places == 0 ? UiMessages.text("editor.sprite_studio.ground.nothing") : shape
                ? UiMessages.text("editor.sprite_studio.ground.piece_places", Map.of("count", places)) : UiMessages.text("editor.sprite_studio.ground.tile_places", Map.of("count", places));
        ui.rect(x, y, w, 1, LINE, 1);
        // With little room the number of places stands on the button below, and moving tiles are explained under the colours.
        if (shape || !compact || !ground.anyMoves()) {
            ui.wrapped(now, x, y + 5, w, moving ? MOVES : TEXT);
            // Whatever is pointed at, the panel below stays where it is.
            int rows = Math.max(Math.max(2, SpriteStudioUi.rows(now, w)), shape ? 0 : movingRows(w));
            y += 7 + rows * (SpriteStudioUi.line() + 2);
        }
        if (!compact) {
            y = choice("panel.here", x, y, w, UiMessages.text("editor.sprite_studio.ground.here"), ground.reach() == Reach.HERE, Reach.HERE);
            y = choice("panel.everywhere", x, y, w, UiMessages.text("editor.sprite_studio.ground.everywhere"), ground.reach() == Reach.EVERYWHERE, Reach.EVERYWHERE);
        }
        String label = UiMessages.text("editor.sprite_studio.ground.room");
        y = ui.wrapped(label, x, y + 5, w, TEXT_DIM);
        float room = ground.room();
        ui.pill(new Rect(x, y, w, 5), LINE, 1);
        if (room > 0) ui.pill(new Rect(x, y, Math.max(3, w * room), 5), room > .15f ? GOOD : WARN, 1);
        return y + 8;
    }

    /** One of several answers, with a dot in the one that counts. */
    private float choice(String id, float x, float y, float w, String label, boolean on, Reach reach) {
        float height = Math.max(compact ? 15 : 18, SpriteStudioUi.rows(label, w - 22) * (SpriteStudioUi.line() + 2) + 5);
        var row = new Rect(x, y, w, height);
        ui.pill(row, on ? ACCENT_DARK : ui.hot(id) ? PANEL_HIGHLIGHT : PANEL_RAISED, 1);
        float dot = ui.rightToLeft() ? row.right() - 13 : x + 5, middle = ui.snap(y + height / 2);
        ui.pill(new Rect(dot, middle - 4, 8, 8), on ? TEXT : LINE, 1);
        ui.pill(new Rect(dot + 2, middle - 2, 4, 4), on ? ACCENT_DARK : PANEL, 1);
        ui.wrapped(label, ui.rightToLeft() ? x + 4 : x + 18, Math.round(y + (height - SpriteStudioUi.rows(label, w - 22) * (SpriteStudioUi.line() + 2) + 2) / 2), w - 22, on ? TEXT : TEXT_DIM);
        if (ui.focused(id)) ui.focusFrame(row);
        ui.add(id, row).run(() -> ground.reach(reach));
        return row.bottom() + 2;
    }

    private float button(String id, float x, float y, float w, String label, Runnable run) {
        float height = SpriteStudioScreen.buttonHeight(label, w);
        ui.button(id, new Rect(x, y, w, height), label, Icon.ONCE, false, true).run(run);
        return y + height + 3;
    }

    // ------------------------------------------------------------------ canvas

    private void canvas(Rect area) {
        var view = hud.view;
        boolean shape = ground.mode() == Mode.SHAPE;
        ui.rect(area.x(), area.y(), area.w(), area.h(), TILE_BACK, 1);
        ui.clip(area);
        float x = view.x(0), y = view.y(0), w = ground.width() * view.cell(), h = ground.height() * view.cell();
        float u = SpriteStudioPictures.groundU(ground), v = SpriteStudioPictures.groundV(ground);
        ui.canvas().image(ui.pictures().ground(), x, y, w, h, 0, 0, u, v, 1);
        if (shape) ui.canvas().image(ui.pictures().solid(), x, y, w, h, 0, 0, u, v, 1);
        int left = Math.max(0, view.cellX(area.x())), right = Math.min(ground.width() - 1, view.cellX(area.right()));
        int top = Math.max(0, view.cellY(area.y())), bottom = Math.min(ground.height() - 1, view.cellY(area.bottom()));
        if (view.grid) grid(left, top, right, bottom, x, y, w, h);
        if (ground.shaped() && (shape || ground.guide())) outline(left, top, right, bottom, shape);
        if (!shape && ground.anyMoves()) moving(left, top, right, bottom);
        if (ground.reach() == Reach.EVERYWHERE) others(left, top, right, bottom, shape ? CELL : TILE);
        if (ground.carriedArea() != null) view.ants(ui, ground.carriedArea());
        if (shape && ground.chosen() && !ground.stroking()) chosen();
        if (hud.pointed()) { if (shape) aim(); else brush(); }
        if (shape && ball != null) ball();
        ui.unclip();
    }

    /** What the game redraws in play, on the canvas and in words. */
    private static final int TILE_BACK = EditorHudTheme.TILE, MOVES = 0xFF9AD8;

    private void grid(int left, int top, int right, int bottom, float x, float y, float w, float h) {
        var view = hud.view;
        float thin = 1f / ui.scale;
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
        var view = hud.view;
        float thick = strong ? Math.max(1, 1) : 1f / ui.scale;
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
        if (from != to) edge(hud.view.x(x), hud.view.y(row * CELL + Math.min(from, to)), thick, Math.abs(to - from) * hud.view.cell() + thick, strong);
    }

    private void edge(float x, float y, float w, float h, boolean strong) { ui.rect(x, y, w, h, strong ? TEXT : 0x9CC8FF, strong ? 1 : .75f); }

    /** Frames the areas that the game redraws in play. */
    private void moving(int left, int top, int right, int bottom) {
        var view = hud.view;
        float span = TILE * view.cell(), thin = Math.max(1f / ui.scale, .75f);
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
        float span = size * hud.view.cell();
        for (int y = top / size * size; y <= bottom; y += size) for (int x = left / size * size; x <= right; x += size)
            if (ground.thing(x, y) == thing) ui.frame(new Rect(hud.view.x(x), hud.view.y(y), span, span), GOLD, .85f);
    }

    /** The cell the panel talks about, with the way it slopes. */
    private void chosen() {
        var view = hud.view;
        float x = view.x(ground.chosenColumn() * CELL), y = view.y(ground.chosenRow() * CELL), size = CELL * view.cell();
        ui.frame(new Rect(x - 1, y - 1, size + 2, size + 2), SHADOW, .8f);
        ui.frame(new Rect(x, y, size, size), GOLD, 1);
        int angle = ground.chosenAngle();
        double turn = angle == 0xFF ? 0 : angle * Math.PI / 128, dx = Math.cos(turn), dy = Math.sin(turn), reach = size * .75;
        for (double at = -reach; at <= reach; at += 1) ui.rect((float) (x + size / 2 + dx * at) - .5f, (float) (y + size / 2 + dy * at) - .5f, 1.5f, 1.5f, GOLD, 1);
    }

    private void brush() {
        var view = hud.view;
        Tool tool = ground.tool();
        boolean brushes = tool != Tool.FILL && tool != Tool.PICK && tool != Tool.SELECT;
        int size = brushes ? ground.brush() : 1, from = brushes ? -(size - 1) / 2 : 0;
        float x = view.x(hud.cellX + from), y = view.y(hud.cellY + from), span = size * view.cell(), tile = TILE * view.cell();
        ui.frame(new Rect(view.x(hud.cellX / TILE * TILE), view.y(hud.cellY / TILE * TILE), tile, tile), TEXT, .4f);
        if (!ground.stroking() && brushes && tool != Tool.ERASER && ground.color() != 0) ui.rect(x, y, span, span, ground.rgb(ground.color()), .85f);
        ui.frame(new Rect(x - 2, y - 2, span + 4, span + 4), SHADOW, .7f);
        ui.frame(new Rect(x - 1, y - 1, span + 2, span + 2), hud.cursorShown() ? GOLD : TEXT, 1);
    }

    /** Where a ready piece would go, the cell another tool would change, or the point the surface is taken by. */
    private void aim() {
        var view = hud.view;
        if (ground.stroking()) return;
        if (ground.shaper() == Shaper.PIECE) {
            int left = ground.pieceColumn(hud.cellX) * CELL, top = ground.pieceRow(hud.cellY) * CELL;
            var piece = ground.piece();
            columns(piece, (x, from, to) -> {
                ui.rect(view.x(left + x), view.y(top + from), view.cell(), (to - from) * view.cell(), ground.passable() ? GOLD : ACCENT, .7f);
                if (from > 0) ui.rect(view.x(left + x), view.y(top + from), view.cell(), Math.max(1, view.cell() / 2), TEXT, 1);
            });
            ui.frame(new Rect(view.x(left), view.y(top), piece.columns() * CELL * view.cell(), piece.rows() * CELL * view.cell()), GOLD, 1);
        } else if (ground.shaper() == Shaper.LINE) {
            float x = view.x(hud.cellX + .5), y = view.y(hud.cellY + .5);
            for (int i = 0; i < 4; i++) for (int side = -1; side <= 1; side += 2) {
                ui.rect(x - 3.5f + i, y + side * (10 - i) - .5f, 7 - 2 * i, 1, SHADOW, .8f);
                ui.rect(x - 2.5f + i, y + side * (9 - i) - .5f, Math.max(1, 5 - 2 * i), 1, GOLD, 1);
            }
            ui.rect(x - 5, y - 1, 10, 2, SHADOW, .8f);
            ui.rect(x - 4, y - .5f, 8, 1, GOLD, 1);
        } else ui.frame(new Rect(view.x(hud.cellX / CELL * CELL), view.y(hud.cellY / CELL * CELL), CELL * view.cell(), CELL * view.cell()), GOLD, 1);
    }

    /** A gold ball with a white stripe that shows it turning. */
    private void ball() {
        float size = GroundBall.SIZE * hud.view.cell(), radius = size / 2, x = hud.view.x(ball.x()), y = hud.view.y(ball.y()) - radius, step = 1f / ui.scale;
        double turn = ball.turned() * 2 * Math.PI, normalX = -Math.sin(turn), normalY = Math.cos(turn);
        for (float dy = -radius; dy < radius; dy += step) {
            float half = (float) Math.sqrt(Math.max(0, radius * radius - (dy + step / 2) * (dy + step / 2)));
            ui.rect(x - half, y + dy, 2 * half, step, SHADOW, 1);
            float inner = half - Math.max(step, hud.view.cell() * .5f);
            if (inner <= 0 || Math.abs(dy) > radius - hud.view.cell() * .5f) continue;
            ui.rect(x - inner, y + dy, 2 * inner, step, GOLD, 1);
            // The stripe is where a pixel lies near the ball's own axis.
            double stripe = radius * .28, middle = -dy * normalY, a = Math.abs(normalX) < 1e-3 ? Math.abs(middle) < stripe ? -radius : radius : (middle - stripe) / normalX,
                    b = Math.abs(normalX) < 1e-3 ? radius : (middle + stripe) / normalX;
            float from = (float) Math.max(-inner, Math.min(a, b)), to = (float) Math.min(inner, Math.max(a, b));
            if (to > from) ui.rect(x + from, y + dy, to - from, step, TEXT, 1);
        }
    }
}

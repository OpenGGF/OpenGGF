package com.openggf.editor.hud;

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
    private static final int LINES = 4, COLORS = 16;

    private final SpriteStudioHud hud;
    private SpriteStudioUi ui;
    private GroundSession ground;
    private final SpriteStudioGroundView canvas;
    private boolean compact, fresh = true;

    SpriteStudioGround(SpriteStudioHud hud) { this.hud = hud; canvas = new SpriteStudioGroundView(hud.view); }

    /** A new visit starts at the spot it was opened on. */
    void enter() { fresh = true; restart(); }

    void restart() { canvas.restart(); }

    void build(SpriteStudioUi target, EditorHudLayout layout) {
        ui = target;
        ground = hud.ground();
        compact = SpriteStudioScreen.compact(layout);
        hud.screen.borrow(ui, compact);
        boolean shape = ground.mode() == Mode.SHAPE;
        float w = layout.width(), top = compact ? 20 : 22, bottom = layout.promptBar().y();
        float cell = compact ? 15 : 20, rail = cell * 2 + (compact ? 4 : 6), side = compact ? 82 : 156, dock = !shape ? 0 : compact ? 30 : 58;
        var stage = new Rect(rail, top, w - rail - side, bottom - top - dock);
        hud.view.place(stage, ui.scale, ground.width(), ground.height(), ground.mostWidth(), ground.mostHeight(), hud::scrollX, hud::scrollY);
        if (fresh) { fresh = false; hud.view.focus(ground.focusX() + .5, ground.focusY() + .5, 0); hud.aim(ground.focusX(), ground.focusY()); }
        if (hud.pointed()) canvas.point(ground, hud.cellX, hud.cellY);
        canvas.draw(ui, ground, hud.pointed(), hud.cellX, hud.cellY, hud.cursorShown());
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

    void update() { canvas.update(hud.ground()); }

    /** The window moved over the level. */
    void scrolled(int dx, int dy) { canvas.scrolled(hud.ground(), dx, dy); }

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
            if (ui.drawing()) SpriteStudioGroundView.sketch(ui, ground, piece, new Rect(card.x() + 3, card.y() + 3, w - 6, card.h() - words - 5), .5f);
            if (!compact) {
                int rows = SpriteStudioUi.rows(label, w - 4);
                ui.wrappedCentred(label, card.x() + 2, Math.round(card.bottom() - words + (words - rows * (SpriteStudioUi.line() + 2)) / 2), w - 4, chosen ? TEXT : TEXT_DIM);
            }
            if (ui.focused(id)) ui.focusFrame(card);
            var widget = ui.add(id, card).run(() -> { ground.piece(piece); ui.focus = null; });
            widget.tip(label, String.valueOf(piece.ordinal() + 1));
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
        int places = ground.places(canvas.thing());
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
            if (row == canvas.line()) ui.rect(left - 3, y + 1, 2, 2 * ch - 2, GOLD, 1);
            y += 2 * ch + 2;
        }
        // With little room the buttons come first, so a long note never pushes them out of sight.
        if (compact) y = edits(x, y + 2, w);
        // The line keeps its place, so nothing below jumps while the pointer moves.
        String own = UiMessages.text("editor.sprite_studio.ground.own_colors");
        if (compact && canvas.moves() && ground.anyMoves()) ui.wrapped(moving(ground.reach()), x, y + 2, w, SpriteStudioGroundView.MOVES);
        else if (canvas.line() >= 0 && ground.color() != 0 && ground.color() / COLORS != canvas.line()) ui.wrapped(own, x, y + 2, w, GOLD);
        y += Math.max(SpriteStudioUi.rows(own, w), compact ? movingRows(w) : 0) * (SpriteStudioUi.line() + 2) + 5;
        return compact ? y : edits(x, y, w);
    }

    /** Cut, copy, paste and clear, side by side. */
    private float edits(float x, float y, float w) {
        String[] edits = {"edit.cut", "edit.copy", "edit.paste", "edit.clear"};
        float each = (float) Math.floor((w + 2) / edits.length), height = compact ? 15 : 20;
        for (int i = 0; i < edits.length; i++) hud.screen.command(edits[i], new Rect(x + i * each, y, each - 2, height), null);
        return y + height + (compact ? 2 : 5);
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
        int places = ground.places(canvas.thing());
        boolean moving = !shape && canvas.moves() && ground.anyMoves();
        String now = moving ? moving(ground.reach()) : places == 0 ? UiMessages.text("editor.sprite_studio.ground.nothing") : shape
                ? UiMessages.text("editor.sprite_studio.ground.piece_places", Map.of("count", places)) : UiMessages.text("editor.sprite_studio.ground.tile_places", Map.of("count", places));
        ui.rect(x, y, w, 1, LINE, 1);
        // With little room the number of places stands on the button below, and moving tiles are explained under the colours.
        if (shape || !compact || !ground.anyMoves()) {
            ui.wrapped(now, x, y + 5, w, moving ? SpriteStudioGroundView.MOVES : TEXT);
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
}

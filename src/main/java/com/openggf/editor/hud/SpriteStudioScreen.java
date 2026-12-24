package com.openggf.editor.hud;

import com.openggf.editor.hud.EditorHudCanvas.Size;
import com.openggf.editor.hud.EditorHudLayout.Rect;
import com.openggf.editor.hud.SpriteStudioCommands.Command;
import com.openggf.editor.hud.SpriteStudioHud.Page;
import com.openggf.editor.hud.SpriteStudioHud.Tab;
import com.openggf.editor.hud.SpriteStudioPictures.Icon;
import com.openggf.editor.hud.SpriteStudioPictures.Strip;
import com.openggf.editor.hud.SpriteStudioUi.Widget;
import com.openggf.editor.sprite.SpriteStudioAnimations;
import com.openggf.editor.sprite.SpriteStudioBehaviours;
import com.openggf.editor.sprite.SpriteStudioBehaviours.Choice;
import com.openggf.editor.sprite.SpriteStudioBehaviours.Family;
import com.openggf.editor.sprite.SpriteStudioPalettes;
import com.openggf.editor.sprite.SpriteStudioSession;
import com.openggf.editor.sprite.SpriteStudioSession.Tool;
import com.openggf.editor.sprite.SpriteStudioStarters;
import com.openggf.editor.sprite.SpriteStudioText;
import com.openggf.i18n.UiMessages;
import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationDefinition.Loop;
import com.openggf.level.objects.creation.CreationDefinition.Role;
import com.openggf.level.objects.creation.CreationPalette;

import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;

import static com.openggf.editor.hud.EditorHudTheme.*;

/** The one screen a sprite is made on: tools, canvas, colours, preview and filmstrip, with a tab for each job. */
final class SpriteStudioScreen {
    /** What the next colour picked in the Colours tab is for. */
    enum Blend { NONE, COPY, SWAP, RAMP }

    private static final int CHANNELS = 3;
    private final SpriteStudioHud hud;
    private SpriteStudioUi ui;
    private SpriteStudioSession session;
    private CreationDefinition creation;
    private boolean compact;
    Blend blend = Blend.NONE;
    /** The chosen animation step in the Animate tab. */
    int step;
    private float film;
    private int filmFrame = -1;
    /** Where the filmstrip's thumbnails are, for a frame being dragged. */
    private float filmLeft, filmPitch = 1;

    SpriteStudioScreen(SpriteStudioHud hud) { this.hud = hud; }

    static boolean compact(EditorHudLayout layout) { return layout.width() < 480 || layout.height() < 300; }

    void build(SpriteStudioUi target, EditorHudLayout layout) {
        ui = target;
        session = hud.session();
        creation = session.creation();
        compact = compact(layout);
        float w = layout.width(), top = compact ? 20 : 22, bottom = layout.promptBar().y();
        topBar(new Rect(0, 0, w, top));
        if (hud.tab == Tab.BEHAVIOUR) { behaviour(new Rect(0, top, w, bottom - top)); return; }
        float cell = compact ? 15 : 20, rail = cell * 2 + (compact ? 4 : 6), side = compact ? 82 : 156, dock = compact ? 36 : 56;
        float lane = hud.tab == Tab.ANIMATE ? compact ? 34 : 46 : 0;
        var stage = new Rect(rail, top, w - rail - side, bottom - top - dock - lane);
        hud.view.place(stage, ui.scale, creation.width(), creation.height());
        hud.view.draw(ui, session, hud.pointed(), hud.cellX, hud.cellY, hud.cursorShown());
        status(stage);
        rail(new Rect(0, top, rail, bottom - top - dock), cell);
        if (lane > 0) steps(new Rect(rail, stage.bottom(), stage.w(), lane));
        dock(new Rect(0, bottom - dock, w, dock));
        panel(new Rect(w - side, top, side, bottom - top - dock));
    }

    // ------------------------------------------------------------------ top bar

    /** The top bar, the tool buttons and the like are the same while the ground is painted. */
    void borrow(SpriteStudioUi target, boolean small) { ui = target; compact = small; }

    void topBar(Rect bar) {
        ui.rect(bar.x(), bar.y(), bar.w(), bar.h(), PANEL, 1);
        ui.rect(bar.x(), bar.bottom() - 1, bar.w(), 1, LINE, 1);
        float h = bar.h() - 4, x = bar.x() + 2, y = 2;
        boolean ground = hud.ground() != null;
        if (ground) ui.iconButton("ground.leave", new Rect(x, y, h, h), Icon.BACK, false, true).run(hud::leave).tip(UiMessages.text("editor.sprite_studio.leave"), "Esc");
        else command("sprite.all", new Rect(x, y, h, h), Icon.GALLERY);
        x += h + 3;

        // A sprite goes into the level next; a look is there already.
        boolean look = hud.look() != null || ground;
        String place = look ? UiMessages.text("editor.sprite_studio.leave") : UiMessages.text("editor.sprite_studio.command.place"), key = look ? "" : "Ctrl+Enter";
        Icon placeIcon = look ? Icon.PLAY : Icon.PLACE;
        Runnable done = look ? hud::leave : hud::place;
        float placeWidth = compact ? h + 4 : SpriteStudioUi.buttonWidth(place, placeIcon);
        float right = bar.right() - placeWidth - 3;
        var spot = new Rect(right, y, placeWidth, h);
        if (compact) {
            ui.pill(spot, ui.hot("top.place") ? 0xFFE08A : GOLD, 1);
            ui.icon(placeIcon, ui.snap(spot.x() + (spot.w() - 12) / 2), ui.snap(y + (h - 12) / 2), 12, 1);
            if (ui.focused("top.place")) ui.focusFrame(spot);
            ui.add("top.place", spot).run(done).tip(place, key);
        } else ui.button("top.place", spot, place, placeIcon, true, true).run(done).tip(place, key);
        right -= 4;
        for (String id : new String[] {"view.help", "view.menu", "edit.redo", "edit.undo"}) {
            right -= h;
            var r = new Rect(right, y, h, h);
            if (id.equals("view.menu")) ui.iconButton("top.menu", r, Icon.MENU, false, true).run(() -> hud.open(Page.MENU))
                    .tip(UiMessages.text("editor.sprite_studio.menu"), "");
            else command(id, r, null);
            right -= 1;
        }

        // Tabs show their names while there is room; the open one keeps its name longest.
        String[] tabs = ground ? hud.ground().shaped() ? new String[] {"ground.picture", "ground.shape"} : new String[] {"ground.picture"} : look ? new String[] {"tab.draw", "tab.colors"} : new String[] {"tab.draw", "tab.animate", "tab.colors", "tab.behaviour"};
        float nameWidth = compact ? 54 : 112, room = right - x - nameWidth - 10, every = 0;
        for (String id : tabs) every += tabWidth(id, true) + 2;
        boolean all = every <= room;
        boolean one = all || (tabs.length - 1) * (tabWidth(tabs[0], false) + 2) + widest(tabs) + 2 <= room;
        float used = 0;
        for (String id : tabs) used += tabWidth(id, all || one && hud.command(id).on().getAsBoolean()) + 2;
        float tabX = right - 6 - used;
        name(new Rect(x, y, Math.min(nameWidth + 40, tabX - x - 6), h));
        for (String id : tabs) {
            boolean words = all || one && hud.command(id).on().getAsBoolean();
            float width = tabWidth(id, words);
            tab(id, new Rect(tabX, y, width, h), words);
            tabX += width + 2;
        }
    }

    private float widest(String[] tabs) {
        float widest = 0;
        for (String id : tabs) widest = Math.max(widest, tabWidth(id, true));
        return widest;
    }

    private float tabWidth(String id, boolean words) { return 20 + (words ? SpriteStudioUi.width(hud.command(id).label()) + 6 : 0); }

    private void tab(String id, Rect r, boolean words) {
        Command command = hud.command(id);
        boolean on = command.on().getAsBoolean();
        ui.pill(r, on ? ACCENT_DARK : ui.hot(id) ? PANEL_HIGHLIGHT : PANEL, 1);
        if (on) ui.rect(r.x() + 2, r.bottom() - 1, r.w() - 4, 1, ACCENT, 1);
        float iconX = ui.rightToLeft() && words ? r.right() - 16 : r.x() + 4;
        ui.icon(command.icon(), ui.snap(iconX), ui.snap(r.y() + (r.h() - 12) / 2), 12, on ? 1 : .75f);
        if (words) ui.text(command.label(), ui.rightToLeft() ? r.x() + 5 : r.x() + 19, Math.round(r.y() + (r.h() - SpriteStudioUi.line()) / 2),
                r.w() - 24, on ? TEXT : TEXT_DIM);
        if (ui.focused(id)) ui.focusFrame(r);
        ui.add(id, r).run(command.run()).tip(command.label(), command.key());
    }

    private void name(Rect r) {
        if (hud.ground() != null) {
            String title = UiMessages.text("editor.sprite_studio.ground.title");
            if (SpriteStudioUi.width(title) <= r.w() - 6) ui.text(title, r.x() + 3, Math.round(r.y() + (r.h() - SpriteStudioUi.line()) / 2), r.w() - 6, TEXT);
            return;
        }
        if (hud.look() != null) {
            ui.name(hud.heading(creation), r.x() + 3, Math.round(r.y() + (r.h() - SpriteStudioUi.line()) / 2), r.w() - 6, Size.SMALL, TEXT);
            return;
        }
        boolean hot = ui.hot("top.name");
        if (hot) ui.pill(r, PANEL_HIGHLIGHT, 1);
        float room = r.w() - 6 - (hot ? 14 : 0);
        ui.name(creation.name(), r.x() + 3, Math.round(r.y() + (r.h() - SpriteStudioUi.line()) / 2), room, Size.SMALL, TEXT);
        if (hot) ui.icon(Icon.RENAME, ui.snap(r.right() - 14), ui.snap(r.y() + (r.h() - 12) / 2), 12, 1);
        if (ui.focused("top.name")) ui.focusFrame(r);
        ui.add("top.name", r).run(hud::rename).tip(UiMessages.text("editor.sprite_studio.command.rename"), "Ctrl+R");
    }

    /** An icon button that runs a command and explains it on hover or focus. */
    Widget command(String id, Rect r, Icon icon) {
        Command command = hud.command(id);
        return ui.iconButton(id, r, icon == null ? command.icon() : icon, command.on().getAsBoolean(), command.enabled().getAsBoolean())
                .run(command.run()).tip(command.label(), command.key());
    }

    // ------------------------------------------------------------------ tools

    private void rail(Rect r, float cell) {
        ui.rect(r.x(), r.y(), r.w(), r.h(), PANEL, 1);
        ui.rect(r.right() - 1, r.y(), 1, r.h(), LINE, 1);
        float left = r.x() + (r.w() - 1 - 2 * cell) / 2, y = r.y() + 2;
        String[] ids = {"tool.pencil", "tool.eraser", "tool.fill", "tool.replace", "tool.line", "tool.pick", "tool.rectangle", "tool.ellipse",
                "tool.select", "tool.move", "tool.hitbox", "option.filled", "", "", "option.mirror_h", "option.mirror_v", "view.grid", "view.fit"};
        // A look keeps the game's own touch area; the other tools close the gap.
        if (hud.look() != null) { ids[10] = ids[11]; ids[11] = null; }
        for (int i = 0; i < ids.length; i++) {
            if (ids[i] == null) { y += cell; continue; }
            if (ids[i].isEmpty()) { if (i % 2 == 0) y += divider(r, y); continue; }
            Icon icon = !session.filled() ? null : ids[i].equals("tool.rectangle") ? Icon.RECTANGLE_FILLED : ids[i].equals("tool.ellipse") ? Icon.ELLIPSE_FILLED : null;
            command(ids[i], new Rect(left + i % 2 * cell + .5f, y + .5f, cell - 1, cell - 1), icon);
            if (i % 2 == 1) y += cell;
        }
        brushes(left, y + divider(r, y), cell);
    }

    /** Brush size: the square between the arrows is the brush itself. */
    void brushes(float left, float y, float cell) {
        float third = 2 * cell / 3, height = compact ? 15 : 20;
        brushButton("option.brush_less", new Rect(left, y, third, height), true);
        brushButton("option.brush_more", new Rect(left + 2 * third, y, third, height), false);
        float dot = compact ? 2 : 3, span = hud.canvas().brush() * dot;
        ui.rect(ui.snap(left + cell - span / 2), ui.snap(y + (height - span) / 2), span, span, TEXT, 1);
    }

    float divider(Rect r, float y) {
        float gap = compact ? 3 : 7;
        ui.rect(r.x() + 4, y + (int) (gap / 2), r.w() - 9, 1, LINE, 1);
        return gap;
    }

    private void brushButton(String id, Rect r, boolean less) {
        Command command = hud.command(id);
        boolean enabled = command.enabled().getAsBoolean();
        if (enabled && ui.hot(id)) ui.pill(r, PANEL_HIGHLIGHT, 1);
        ui.icon(less ? Icon.MINUS : Icon.PLUS, ui.snap(r.x() + (r.w() - 12) / 2), ui.snap(r.y() + (r.h() - 12) / 2), 12, enabled ? 1 : .3f);
        if (ui.focused(id)) ui.focusFrame(r);
        ui.add(id, r).run(command.run()).enabled(enabled).tip(command.label(), command.key());
    }

    /** What the pointer is over, and how large the shape or selection in hand is. */
    private void status(Rect stage) {
        var area = session.carriedArea();
        String text = area != null ? area.width() + " x " + area.height()
                : hud.pointed() && hud.cellX >= 0 && hud.cellY >= 0 && hud.cellX < creation.width() && hud.cellY < creation.height()
                ? "\u200E" + hud.cellX + ", " + hud.cellY : creation.width() + " x " + creation.height();
        float w = Math.max(34, SpriteStudioUi.width(text) + 8), h = SpriteStudioUi.line() + 4;
        ui.pill(new Rect(stage.x() + 3, stage.bottom() - h - 3, w, h), PANEL, .85f);
        ui.centred(text, stage.x() + 3, stage.bottom() - h - 1, w, TEXT_DIM);
        if (!session.floating() || session.stroking() || compact) return;
        String help = UiMessages.text("editor.sprite_studio.hint.floating");
        float width = Math.min(stage.w() - 2 * w - 20, SpriteStudioUi.width(help) + 12);
        int rows = SpriteStudioUi.rows(help, width - 12);
        float height = rows * (SpriteStudioUi.line() + 2) + 4;
        ui.pill(new Rect(stage.x() + (stage.w() - width) / 2, stage.y() + 4, width, height), PANEL, .92f);
        ui.wrappedCentred(help, stage.x() + (stage.w() - width) / 2 + 6, stage.y() + 7, width - 12, TEXT);
    }

    // ------------------------------------------------------------------ filmstrip

    private Strip strip() { return hud.original() ? hud.originalStrip() : hud.strip(creation); }

    private int playingFrame() {
        var animation = session.animation();
        return hud.playing ? SpriteStudioAnimations.frameAt(animation, hud.playTick) : session.frame();
    }

    private void dock(Rect r) {
        ui.rect(r.x(), r.y(), r.w(), r.h(), PANEL, 1);
        ui.rect(r.x(), r.y(), r.w(), 1, LINE, 1);
        float button = compact ? 15 : 24, y = r.y() + (r.h() - 2 * button) / 2 + .5f;
        float x = r.x() + 4;
        Command play = hud.command("frame.play");
        ui.iconButton("frame.play", new Rect(x, y, button, button - 1), hud.playing ? Icon.PAUSE : Icon.PLAY, false, true).run(play.run()).tip(play.label(), play.key());
        command("frame.onion", new Rect(x, y + button, button, button - 1), null);
        float right = r.right() - 4 - 2 * button - 1;
        var look = hud.look();
        if (look != null) right = r.right() - 4;
        else {
            command("frame.add", new Rect(right, y, button, button - 1), null);
            command("frame.duplicate", new Rect(right + button + 1, y, button, button - 1), null);
            command("frame.delete", new Rect(right, y + button, button, button - 1), null);
            ui.iconButton("dock.speed", new Rect(right + button + 1, y + button, button, button - 1), Icon.ANIMATE, false, true)
                    .run(() -> hud.tab(hud.tab == Tab.ANIMATE ? Tab.DRAW : Tab.ANIMATE)).tip(UiMessages.text("editor.sprite_studio.tab.animate"), "Shift+2");
        }

        var strip = new Rect(x + button + 6, r.y() + 2, right - x - button - 12, r.h() - 3);
        float size = strip.h() - 2, pitch = size + 3;
        int count = creation.frames().size();
        float total = count * pitch - 3;
        if (filmFrame != session.frame()) {
            filmFrame = session.frame();
            film = Math.min(film, filmFrame * pitch - 8);
            film = Math.max(film, filmFrame * pitch + size + 8 - strip.w());
        }
        film = Math.clamp(film, 0, Math.max(0, total - strip.w()));
        filmLeft = strip.x() - film + (total < strip.w() ? (strip.w() - total) / 2 : 0);
        filmPitch = pitch;
        ui.clip(strip);
        int playing = playingFrame();
        for (int i = 0; i < count; i++) {
            int frame = i;
            var cell = new Rect(filmLeft + i * pitch, strip.y() + 1, size, size);
            if (cell.right() < strip.x() || cell.x() > strip.right()) continue;
            String id = "film." + i;
            boolean open = i == session.frame();
            ui.pill(cell, open ? ACCENT_DARK : ui.hot(id) ? PANEL_HIGHLIGHT : TILE, 1);
            var inside = cell.inset(compact ? 2 : 3);
            if (open && ui.drawing()) live(inside);
            else ui.thumbnail(strip(), i, inside, 2);
            if (open) ui.frame(cell, ACCENT, 1);
            String number = String.valueOf(i + 1);
            if (!compact || count > 1) {
                ui.rect(cell.x() + 1, cell.bottom() - 9, SpriteStudioUi.width(number) + 3, 8, BACKDROP, .8f);
                ui.digits(number, cell.x() + 1, cell.bottom() - 9, SpriteStudioUi.width(number) + 3, open ? TEXT : TEXT_DIM);
            }
            if (count > 1 && i == playing && hud.playing) ui.rect(cell.x() + 3, cell.y(), cell.w() - 6, 2, GOLD, 1);
            if (look != null && look.changed(creation, i)) mark(cell);
            if (ui.focused(id)) ui.focusFrame(cell);
            var widget = ui.add(id, cell).run(() -> hud.showFrame(frame)).tip(UiMessages.text("editor.sprite_studio.frame_number", Map.of("number", number)), "");
            if (look == null) widget.drag(this::dragFrame);
        }
        ui.unclip();
    }

    /** The corner that says a picture is the creator's own and no longer the game's. */
    private void mark(Rect cell) { mark(ui, cell); }

    static void mark(SpriteStudioUi ui, Rect cell) {
        for (int i = 0; i < 5; i++) ui.rect(cell.right() - 6 + i, cell.y() + 1 + i, 5 - i, 1, GOLD, 1);
    }

    /** Moves the open frame to wherever the pointer is; the whole drag is one undo step. */
    private void dragFrame(int x) {
        int to = Math.clamp((int) Math.floor((x - filmLeft) / filmPitch), 0, session.creation().frames().size() - 1);
        if (to == session.frame()) return;
        session.beginChange();
        session.moveFrame(session.frame(), to);
    }

    void scrollFilm(int notches) { film -= notches * filmPitch; }

    /** The open frame with the stroke in progress. */
    private void live(Rect box) {
        float size = ui.fitted(creation.width(), creation.height(), box, 2), w = creation.width() * size, h = creation.height() * size;
        ui.canvas().image(ui.pictures().live(), ui.snap(box.x() + (box.w() - w) / 2), ui.snap(box.y() + (box.h() - h) / 2), w, h,
                0, 0, creation.width() / 128f, creation.height() / 128f, 1);
    }

    // ------------------------------------------------------------------ side panel

    private void panel(Rect r) {
        ui.rect(r.x(), r.y(), r.w(), r.h(), PANEL, 1);
        ui.rect(r.x(), r.y(), 1, r.h(), LINE, 1);
        float pad = compact ? 4 : 7, x = r.x() + pad, w = r.w() - 2 * pad;
        float stage = compact ? 44 : hud.tab == Tab.COLORS ? 52 : hud.tab == Tab.DRAW ? Math.clamp(r.h() - 158, 78, 112) : 78;
        var preview = new Rect(x, r.y() + 4, w, stage);
        int frame = playingFrame();
        ui.frame(new Rect(preview.x() - 1, preview.y() - 1, preview.w() + 2, preview.h() + 2), LINE, 1);
        SpriteStudioScene.show(ui, preview, creation, strip(), frame, frame == session.frame());
        float y = preview.bottom() + 5;
        ui.scroll("panel." + hud.tab, new Rect(x, y, w, r.bottom() - y - 2), top -> switch (hud.tab) {
            case DRAW -> draw(x, (float) top, w);
            case ANIMATE -> animate(x, (float) top, w);
            case COLORS -> colors(x, (float) top, w);
            case BEHAVIOUR -> top;
        });
    }

    private float swatches(float x, float y, float w) {
        int[] words = session.colors();
        float cw = (float) Math.floor(w / 8), ch = compact ? 11 : 17, left = x + (float) Math.floor((w - 8 * cw) / 2);
        for (int i = 0; i < words.length; i++) {
            int index = i;
            String id = "panel.color." + i;
            var cell = new Rect(left + i % 8 * cw, y + i / 8 * ch, cw, ch);
            if (i == 0) {
                ui.checker(new Rect(cell.x() + 1, cell.y() + 1, cw - 2, ch - 2), 4);
                ui.rect(cell.x() + 2, cell.y() + ch / 2 - .5f, cw - 4, 1, WARN, 1);
            } else ui.rect(cell.x() + 1, cell.y() + 1, cw - 2, ch - 2, CreationPalette.rgb(words[i]), 1);
            if (i == session.color()) {
                ui.frame(cell, TEXT, 1);
                ui.frame(cell.inset(1), SHADOW, 1);
            } else if (ui.hover != null && ui.hover.equals(id)) ui.frame(cell, TEXT_DIM, 1);
            if (ui.focused(id)) ui.focusFrame(cell);
            ui.add(id, cell).run(() -> hud.chooseColor(index)).tip(i == 0 ? UiMessages.text("editor.sprite_studio.color.clear")
                    : UiMessages.text("editor.sprite_studio.color.number", Map.of("number", String.valueOf(i))), i < 10 ? String.valueOf(i) : "");
        }
        return y + 2 * ch + 4;
    }

    private float draw(float x, float y, float w) {
        y = swatches(x, y, w);
        if (session.tool() == Tool.HITBOX) {
            y = ui.wrapped(UiMessages.text("editor.sprite_studio.hint.hitbox"), x, y, w, TEXT_DIM) + 3;
            return button("panel.fit", x, y, w, UiMessages.text("editor.sprite_studio.fit_hitbox"), Icon.HITBOX, session::fitHitbox);
        }
        var look = hud.look();
        String[] ids = look == null ? new String[] {"edit.cut", "edit.copy", "edit.paste", "edit.clear", "sprite.size", "edit.flip_h", "edit.flip_v", "edit.rotate", "edit.all", "edit.deselect"}
                : new String[] {"edit.cut", "edit.copy", "edit.paste", "edit.clear", "edit.all", "edit.flip_h", "edit.flip_v", "edit.rotate", "sprite.import", "edit.deselect"};
        int columns = compact ? 4 : 5;
        float cell = (float) Math.floor((w + 2) / columns), height = compact ? 15 : 22;
        for (int i = 0; i < ids.length; i++) {
            if (compact && i > 7) break;
            command(ids[i], new Rect(x + i % columns * cell, y + i / columns * (height + 2), cell - 2, height), null);
        }
        y += 2 * (height + 2) + 2;
        if (look != null) return originals(x, y, w);
        return button("panel.colors", x, y, w, UiMessages.text("editor.sprite_studio.choose_palette"), Icon.COLORS, () -> hud.open(Page.PALETTES));
    }

    /** The game's own picture, to look at and to go back to. */
    private float originals(float x, float y, float w) {
        String show = UiMessages.text("editor.sprite_studio.look.show");
        Command restore = hud.command("look.restore");
        // A narrow panel has room for the two pictures only; their names come up on the help line.
        boolean narrow = w < 90;
        float height = narrow ? 18 : buttonHeight(show, w), each = narrow ? (w - 3) / 2 : w;
        ui.button("panel.original", new Rect(x, y, each, height), narrow ? "" : show, Icon.EYE, false, true).shows().tip(show, "A");
        if (!narrow) y += height + 3;
        if (!narrow) height = buttonHeight(restore.label(), w);
        ui.button("panel.restore", new Rect(narrow ? x + each + 3 : x, y, each, height), narrow ? "" : restore.label(), restore.icon(), false, restore.enabled().getAsBoolean())
                .run(restore.run()).tip(restore.label(), restore.key());
        return y + height + 3;
    }

    static float buttonHeight(String label, float w) { return Math.max(18, SpriteStudioUi.rows(label, w - 24) * (SpriteStudioUi.line() + 1) + 7); }

    private float button(String id, float x, float y, float w, String label, Icon icon, Runnable run) {
        float height = buttonHeight(label, w);
        ui.button(id, new Rect(x, y, w, height), label, icon, false, true).run(run);
        return y + height + 3;
    }

    // ------------------------------------------------------------------ colours

    private float colors(float x, float y, float w) {
        y = swatches(x, y, w);
        int index = session.color(), word = session.colors()[index];
        if (index == 0) y = ui.wrapped(UiMessages.text("editor.sprite_studio.hint.clear_color"), x, y, w, TEXT_DIM) + 3;
        else {
            for (int channel = 0; channel < CHANNELS; channel++) y = channel(x, y, w, channel, word);
            y += 1;
        }
        if (blend != Blend.NONE) y = ui.wrapped(switch (blend) {
            case SWAP -> UiMessages.text("editor.sprite_studio.hint.swap");
            case RAMP -> UiMessages.text("editor.sprite_studio.hint.ramp");
            default -> UiMessages.text("editor.sprite_studio.hint.copy");
        }, x, y, w, GOLD) + 2;
        boolean look = hud.look() != null;
        int kinds = look ? 2 : 3;
        float part = (float) Math.floor((w + 2) / kinds), height = compact ? 15 : 20;
        blend("panel.copy", new Rect(x, y, part - 2, height), Icon.COPY, Blend.COPY, UiMessages.text("editor.sprite_studio.color.copy"));
        // Swapping redraws every pose in the other numbers, which gains a look nothing.
        if (!look) blend("panel.swap", new Rect(x + part, y, part - 2, height), Icon.SWAP, Blend.SWAP, UiMessages.text("editor.sprite_studio.color.swap"));
        blend("panel.ramp", new Rect(x + (kinds - 1) * part, y, part - 2, height), Icon.RAMP, Blend.RAMP, UiMessages.text("editor.sprite_studio.color.ramp"));
        y += height + 3;
        if (look) {
            y = ui.wrapped(UiMessages.text("editor.sprite_studio.look.colors"), x, y, w, TEXT_DIM) + 2;
            return creation.usesCustomPalette() ? button("panel.level_colors", x, y, w, UiMessages.text("editor.sprite_studio.look.level_colors"), Icon.ONCE, hud::levelColors) : y;
        }
        y = button("panel.palettes", x, y, w, UiMessages.text("editor.sprite_studio.choose_palette"), Icon.COLORS, () -> hud.open(Page.PALETTES));
        int others = session.paletteUsers() - 1;
        if (!creation.usesCustomPalette()) return ui.wrapped(UiMessages.text("editor.sprite_studio.hint.level_palette"), x, y, w, TEXT_DIM);
        if (others == 0) return y;
        y = ui.wrapped(UiMessages.text("editor.sprite_studio.hint.shared_palette", Map.of("count", others)), x, y, w, TEXT_DIM) + 2;
        return button("panel.separate", x, y, w, UiMessages.text("editor.sprite_studio.separate_palette"), Icon.DUPLICATE, () -> session.separatePalette(hud.paletteName()));
    }

    /** One channel as the eight colours it can make, so what is chosen is what will show. */
    private float channel(float x, float y, float w, int channel, int word) {
        String id = "panel.channel." + channel;
        int level = SpriteStudioPalettes.level(word, channel);
        String label = channel == 0 ? UiMessages.text("editor.sprite_studio.channel.red")
                : channel == 1 ? UiMessages.text("editor.sprite_studio.channel.green") : UiMessages.text("editor.sprite_studio.channel.blue");
        float caption = compact ? 0 : SpriteStudioUi.line() + 1, height = compact ? 9 : 11;
        if (!compact) {
            ui.text(label, x, y, w - 12, TEXT_DIM);
            String value = String.valueOf(level);
            ui.text(value, ui.rightToLeft() ? x : x + w - SpriteStudioUi.width(value), y, SpriteStudioUi.width(value) + 1, TEXT);
        }
        var bar = new Rect(x, y + caption, w, height);
        float cell = w / 8;
        for (int i = 0; i < 8; i++) ui.rect(ui.snap(x + i * cell), bar.y(), ui.snap(cell) + .5f, height,
                CreationPalette.rgb(SpriteStudioPalettes.withLevel(word, channel, i)), 1);
        var chosen = new Rect(ui.snap(x + level * cell), bar.y() - 1, ui.snap(cell), height + 2);
        ui.frame(chosen, SHADOW, 1);
        ui.frame(new Rect(chosen.x() - 1, chosen.y() - 1, chosen.w() + 2, chosen.h() + 2), TEXT, 1);
        if (ui.focused(id)) ui.focusFrame(new Rect(x - 2, bar.y() - 3, w + 4, height + 6));
        ui.add(id, bar).adjust(by -> setLevel(channel, SpriteStudioPalettes.level(session.colors()[session.color()], channel) + by))
                .drag(at -> { session.beginChange(); setLevel(channel, (int) Math.floor((at - x) / cell)); }).tip(label, "");
        return bar.bottom() + (compact ? 4 : 5);
    }

    private void setLevel(int channel, int level) {
        int index = session.color();
        if (index != 0) session.editColor(index, SpriteStudioPalettes.withLevel(session.colors()[index], channel, level), hud.paletteName());
    }

    private void blend(String id, Rect r, Icon icon, Blend kind, String tip) {
        ui.iconButton(id, r, icon, blend == kind, session.color() != 0).run(() -> blend = blend == kind ? Blend.NONE : kind).tip(tip, "");
    }

    /** Finishes a copy, swap or blend; false when none was waiting for a second colour. */
    boolean blendWith(int index) {
        Blend waiting = blend;
        int from = session.color();
        blend = Blend.NONE;
        if (waiting == Blend.NONE || index == from || index == 0) return false;
        switch (waiting) {
            case COPY -> session.copyColor(from, index, hud.paletteName());
            case SWAP -> session.swapColors(from, index, hud.paletteName());
            default -> session.ramp(from, index, hud.paletteName());
        }
        return true;
    }

    // ------------------------------------------------------------------ animation

    private float animate(float x, float y, float w) {
        List<Role> roles = SpriteStudioAnimations.roles(creation.behaviour());
        for (Role role : roles) {
            String id = "panel.role." + role;
            boolean open = role == session.role(), own = session.hasAnimation(role);
            String label = SpriteStudioText.role(role);
            float height = Math.max(compact ? 14 : 16, SpriteStudioUi.rows(label, w - 18) * (SpriteStudioUi.line() + 1) + 5);
            var row = new Rect(x, y, w, height);
            ui.pill(row, open ? ACCENT_DARK : ui.hot(id) ? PANEL_HIGHLIGHT : PANEL_RAISED, 1);
            float dot = ui.rightToLeft() ? row.right() - 9 : x + 5;
            ui.rect(dot, y + (int) (height / 2) - 2, 4, 4, own ? GOOD : LINE, 1);
            ui.wrapped(label, ui.rightToLeft() ? x + 4 : x + 14, y + 3, w - 18, own || open ? TEXT : TEXT_DIM);
            if (ui.focused(id)) ui.focusFrame(row);
            ui.add(id, row).run(() -> hud.role(role));
            y += height + 1;
        }
        y += 3;
        if (!session.hasAnimation(session.role())) {
            y = ui.wrapped(UiMessages.text("editor.sprite_studio.hint.no_animation"), x, y, w, TEXT_DIM) + 2;
            return button("panel.animation_add", x, y, w, UiMessages.text("editor.sprite_studio.animation_add"), Icon.ADD, session::addAnimation);
        }
        var animation = session.animation();
        Loop[] loops = Loop.values();
        y = ui.stepper("panel.loop", x, y, w, "", SpriteStudioText.loop(animation.loop()), -1,
                by -> session.loop(loops[Math.floorMod(session.animation().loop().ordinal() + by, loops.length)]));
        int shown = Math.clamp(step, 0, animation.steps().size() - 1), duration = animation.steps().get(shown).duration();
        y = ui.stepper("panel.time", x, y, w, UiMessages.text("editor.sprite_studio.step_time"), seconds(duration), -1, by -> session.duration(shown, notch(duration, by)));
        y = button("panel.even", x, y, w, UiMessages.text("editor.sprite_studio.step_even"), Icon.ANIMATE, () -> session.speed(duration));
        if (session.role() != Role.IDLE) y = button("panel.animation_remove", x, y, w, UiMessages.text("editor.sprite_studio.animation_remove"), Icon.DELETE, session::removeAnimation);
        return y;
    }

    /** Times climb gently while short and faster once long. */
    static int notch(int duration, int direction) {
        int step = duration + (direction < 0 ? -1 : 0) < 12 ? 1 : duration + (direction < 0 ? -1 : 0) < 30 ? 3 : 10;
        return Math.clamp((direction > 0 ? duration / step + 1 : (duration + step - 1) / step - 1) * step, 1, 600);
    }

    /** Sixtieths of a second as a creator's number: frames while tiny, seconds with one or two places. */
    private static String seconds(int duration) {
        int hundredths = Math.round(duration * 100 / 60f);
        String value = hundredths / 100 + "." + (hundredths % 100 < 10 ? "0" : "") + hundredths % 100;
        return UiMessages.text("editor.sprite_studio.value.seconds", Map.of("count", value));
    }

    /** The steps of the chosen animation in playing order. */
    private void steps(Rect r) {
        ui.rect(r.x(), r.y(), r.w(), r.h(), BACKDROP, 1);
        ui.rect(r.x(), r.y(), r.w(), 1, LINE, 1);
        var animation = session.animation();
        int count = animation.steps().size();
        boolean own = session.hasAnimation(session.role());
        step = Math.clamp(step, 0, count - 1);
        float size = r.h() - 6, thumb = compact ? 22 : 32, cell = Math.max(thumb + 4, SpriteStudioUi.width("0.00") + 6), pitch = cell + 3;
        float buttons = own ? 2 * (compact ? 16 : 22) + 6 : 0;
        var lane = new Rect(r.x() + 4, r.y() + 3, r.w() - 8 - buttons, size);
        int now = hud.playing ? SpriteStudioAnimations.stepAt(animation, hud.playTick, true) : -1;
        float shift = Math.max(0, Math.min(Math.max(0, count * pitch - lane.w()), step * pitch - lane.w() / 2));
        ui.clip(lane);
        for (int i = 0; i < count; i++) {
            int index = i;
            var item = animation.steps().get(i);
            String id = "step." + i;
            var card = new Rect(lane.x() + i * pitch - shift, lane.y(), cell, size);
            if (card.right() < lane.x() || card.x() > lane.right()) continue;
            boolean open = own && i == step;
            ui.pill(card, open ? ACCENT_DARK : ui.hot(id) ? PANEL_HIGHLIGHT : PANEL_RAISED, own ? 1 : .5f);
            float words = 9;
            ui.thumbnail(strip(), item.frame(), new Rect(card.x() + 2, card.y() + 2, cell - 4, size - words - 3), 1);
            int hundredths = Math.round(item.duration() * 100 / 60f);
            ui.digits(hundredths / 100 + "." + (hundredths % 100 < 10 ? "0" : "") + hundredths % 100, card.x(), card.bottom() - words, cell, open ? GOLD : TEXT_DIM);
            if (i == now) ui.rect(card.x() + 2, card.y(), cell - 4, 2, GOLD, 1);
            if (ui.focused(id)) ui.focusFrame(card);
            ui.add(id, card).enabled(own).run(() -> { step = index; hud.showFrame(item.frame()); })
                    .secondary(() -> session.removeStep(index)).adjust(by -> { step = index; session.duration(index, notch(item.duration(), by)); })
                    .tip(UiMessages.text("editor.sprite_studio.step_number", Map.of("number", String.valueOf(i + 1))), "");
        }
        ui.unclip();
        if (!own) return;
        float button = compact ? 16 : 22, x = r.right() - buttons, half = (size - 2) / 2, y = r.y() + 3;
        ui.iconButton("step.add", new Rect(x, y, button, half), Icon.ADD, false, true).run(() -> { if (session.addStep()) step = Integer.MAX_VALUE; })
                .tip(UiMessages.text("editor.sprite_studio.step_add"), "");
        ui.iconButton("step.remove", new Rect(x + button + 2, y, button, half), Icon.DELETE, false, count > 1).run(() -> session.removeStep(step))
                .tip(UiMessages.text("editor.sprite_studio.step_remove"), "");
        ui.iconButton("step.earlier", new Rect(x, y + half + 2, button, half), Icon.BACK, false, step > 0)
                .run(() -> { session.moveStep(step, step - 1); step--; }).tip(UiMessages.text("editor.sprite_studio.step_earlier"), "");
        ui.iconButton("step.later", new Rect(x + button + 2, y + half + 2, button, half), Icon.FORWARD, false, step < count - 1)
                .run(() -> { session.moveStep(step, step + 1); step++; }).tip(UiMessages.text("editor.sprite_studio.step_later"), "");
    }

    // ------------------------------------------------------------------ behaviour

    /** Who acts out a choice on its card: one of the ready sprites, or a figure made for it. */
    private static CreationDefinition player(Choice choice) {
        String name = switch (choice) {
            case WALK -> "snail";
            case HOP -> "jelly";
            case FLY -> "cloud";
            case CHASE -> "ember";
            case HAZARD -> "thornbloom";
            case SPRING -> "frog";
            case SOLID -> "crate";
            case LIFT -> "lift";
            case CRUMBLE -> "cracked";
            case PICKUP -> "gem";
            case TALKER -> "robot";
            case SCENERY -> "flag";
            case SWITCH -> "cast-button";
            case MAKER -> "cast-cannon";
        };
        return (choice == Choice.SWITCH || choice == Choice.MAKER ? SpriteStudioStarters.cast() : SpriteStudioStarters.library()).find(name);
    }

    private static String family(Family family) {
        return switch (family) {
            case ENEMIES -> UiMessages.text("editor.sprite_studio.behaviours.enemies");
            case BLOCKS -> UiMessages.text("editor.sprite_studio.behaviours.blocks");
            case OTHERS -> UiMessages.text("editor.sprite_studio.behaviours.others");
        };
    }

    private void behaviour(Rect r) {
        ui.rect(r.x(), r.y(), r.w(), r.h(), BACKDROP, 1);
        float side = compact ? 122 : 226, pad = compact ? 4 : 8;
        cards(new Rect(r.x() + pad, r.y() + pad, r.w() - side - 2 * pad - 3, r.h() - 2 * pad));

        var panel = new Rect(r.right() - side, r.y(), side, r.h());
        ui.rect(panel.x(), panel.y(), side, panel.h(), PANEL, 1);
        ui.rect(panel.x(), panel.y(), 1, panel.h(), LINE, 1);
        float x = panel.x() + pad, w = side - 2 * pad - 3;
        var stage = new Rect(x, r.y() + pad, w, compact ? 56 : 104);
        Choice now = SpriteStudioBehaviours.of(creation.behaviour());
        ui.frame(new Rect(stage.x() - 1, stage.y() - 1, stage.w() + 2, stage.h() + 2), LINE, 1);
        SpriteStudioScene.act(ui, stage, creation, strip(), now, hud.tick, false, hud.sent(creation));
        float y = stage.bottom() + 5;
        ui.scroll("settings", new Rect(x, y, w, r.bottom() - y - 3), top -> settings(x, (float) top, w));
    }

    private float settings(float x, float y, float w) {
        CreationBehaviour behaviour = creation.behaviour();
        var library = session.library();
        Choice now = SpriteStudioBehaviours.of(behaviour);
        // Rarer settings that are in use stay on show, so that nothing works in secret.
        boolean kept = SpriteStudioBehaviours.usesMore(behaviour);
        var settings = SpriteStudioBehaviours.settings(creation, library, kept || hud.moreSettings);
        int index = 0;
        for (var setting : settings) {
            String id = "setting." + index++;
            switch (setting.control()) {
                case TOGGLE -> y = ui.toggle(id, x, y, w, setting.label(), setting.on(), () -> session.behaviour(setting.step().apply(1)));
                case TEXT -> y = message(id, x, y, w, setting);
                case SPRITE -> y = partner(id, x, y, w, setting);
                default -> y = ui.stepper(id, x, y, w, setting.label(), setting.value(), setting.control() == SpriteStudioBehaviours.Control.NUMBER ? setting.fill() : -1,
                        by -> session.behaviour(setting.step().apply(by)));
            }
        }
        if (!kept && SpriteStudioBehaviours.settings(creation, library, !hud.moreSettings).size() != settings.size())
            y = button("panel.more", x, y + 2, w, hud.moreSettings ? UiMessages.text("editor.sprite_studio.fewer_settings") : UiMessages.text("editor.sprite_studio.more_settings"),
                    hud.moreSettings ? Icon.MINUS : Icon.PLUS, () -> hud.moreSettings = !hud.moreSettings);
        // Decorations and makers do not touch the player.
        if (now == Choice.SCENERY || now == Choice.MAKER) return y;
        y = button("panel.hitbox", x, y + 2, w, UiMessages.text("editor.sprite_studio.edit_hitbox"), Icon.HITBOX, () -> { hud.tab(Tab.DRAW); hud.tool(Tool.HITBOX); });
        return y;
    }

    /** Another sprite of the project to throw, send out or make appear, by its picture and name. */
    private float partner(String id, float x, float y, float w, SpriteStudioBehaviours.Setting setting) {
        IntConsumer step = by -> session.behaviour(setting.step().apply(by));
        var chosen = session.library().find(setting.sprite());
        boolean ball = chosen == null && creation.behaviour() instanceof CreationBehaviour.Enemy && creation.behaviour().actions().has(CreationBehaviour.Option.ATTACK);
        float line = SpriteStudioUi.line() + 2, words = SpriteStudioUi.rows(setting.label(), w - 12) * line, picture = 24, names = w - picture - 48;
        float box = Math.max(picture + 4, SpriteStudioUi.rows(setting.value(), names) * line + 4);
        var row = new Rect(x, y, w, words + box + 8);
        ui.rowPlate(id, row);
        ui.wrapped(setting.label(), x + 6, y + 4, w - 12, TEXT);
        float top = row.bottom() - box - 2;
        ui.add(id, row).adjust(step).run(() -> step.accept(1));
        ui.chevrons(id, new Rect(x + 4, top, w - 8, box), step);
        var frame = new Rect(x + 21, Math.round(top + (box - picture) / 2), picture, picture);
        ui.checker(frame, 4);
        if (ui.drawing()) {
            var shown = ball ? SpriteStudioScene.ball(ui) : chosen == null ? null : new SpriteStudioScene.Sent(chosen, hud.strip(chosen));
            if (shown != null) ui.thumbnail(shown.strip(), SpriteStudioAnimations.frameAt(shown.sprite().animation(Role.IDLE), hud.tick), frame, 2);
        }
        ui.wrapped(setting.value(), frame.right() + 5, Math.round(top + (box - SpriteStudioUi.rows(setting.value(), names) * line) / 2) + 1, names, chosen == null && !ball ? TEXT_DIM : GOLD);
        if (ui.focused(id)) ui.focusFrame(row);
        y = row.bottom() + 2;
        if (chosen != null || ball) return y;
        return ui.wrapped(SpriteStudioBehaviours.partners(creation, session.library()).isEmpty() ? UiMessages.text("editor.sprite_studio.hint.no_partner")
                : UiMessages.text("editor.sprite_studio.hint.partner"), x + 6, y + 2, w - 12, TEXT) + 4;
    }

    private float message(String id, float x, float y, float w, SpriteStudioBehaviours.Setting setting) {
        float line = SpriteStudioUi.line() + 2;
        int rows = SpriteStudioUi.rows(setting.value(), w - 12);
        var row = new Rect(x, y, w, (SpriteStudioUi.rows(setting.label(), w - 26) + rows) * line + 9);
        ui.rowPlate(id, row);
        float next = ui.wrapped(setting.label(), ui.rightToLeft() ? x + 20 : x + 6, y + 4, w - 26, TEXT);
        ui.icon(Icon.RENAME, ui.snap(ui.rightToLeft() ? x + 4 : row.right() - 16), ui.snap(y + 3), 12, 1);
        ui.wrapped(setting.value(), x + 6, next + 2, w - 12, GOLD);
        if (ui.focused(id)) ui.focusFrame(row);
        ui.add(id, row).run(hud::editMessage);
        return row.bottom() + 2;
    }

    private void cards(Rect r) {
        int columns = compact ? 3 : 5, lines = 1, down = 0;
        float gap = compact ? 3 : 5, w = (float) Math.floor((r.w() - (columns - 1) * gap) / columns), line = SpriteStudioUi.line() + 2, heading = line + 4;
        for (Choice choice : Choice.values()) lines = Math.max(lines, SpriteStudioUi.rows(SpriteStudioText.behaviour(choice), w - 6));
        for (Family family : Family.values()) down += (family.choices.size() + columns - 1) / columns;
        float words = lines * line + 4;
        // All the choices at once where the window is tall enough for them.
        float h = Math.max(words + 48, Math.min(118, (float) Math.floor((r.h() - Family.values().length * heading) / down - gap)));
        Choice now = SpriteStudioBehaviours.of(creation.behaviour());
        ui.scroll("cards", r, top -> {
            float y = (float) top;
            for (Family family : Family.values()) {
                String title = family(family);
                ui.name(title, ui.rightToLeft() ? r.right() - Math.min(r.w(), SpriteStudioUi.width(title)) : r.x(), y + 1, r.w(), Size.SMALL, TEXT_DIM);
                y += heading;
                for (int i = 0; i < family.choices.size(); i++)
                    card(family.choices.get(i), new Rect(r.x() + i % columns * (w + gap), y + i / columns * (h + gap), w, h), words, now);
                y += (family.choices.size() + columns - 1) / columns * (h + gap);
            }
            return y - gap;
        });
    }

    private void card(Choice choice, Rect card, float words, Choice now) {
        String id = "choice." + choice, label = SpriteStudioText.behaviour(choice);
        boolean chosen = choice == now, hot = ui.hot(id);
        float w = card.w();
        ui.pill(card, chosen ? ACCENT_DARK : hot ? PANEL_HIGHLIGHT : PANEL_RAISED, 1);
        var stage = new Rect(card.x() + 2, card.y() + 2, w - 4, card.h() - words - 2);
        if (ui.drawing()) {
            var figure = player(choice);
            boolean made = choice == Choice.SWITCH || choice == Choice.MAKER;
            SpriteStudioScene.act(ui, stage, figure, made ? SpriteStudioScene.cast(ui, figure) : hud.starterStrip(figure), choice, hud.tick, !hot && !chosen, SpriteStudioScene.ball(ui));
        }
        float height = SpriteStudioUi.rows(label, w - 6) * (SpriteStudioUi.line() + 2) - 2;
        ui.wrappedCentred(label, card.x() + 3, Math.round(stage.bottom() + 1 + (words - height) / 2), w - 6, chosen || hot ? TEXT : TEXT_DIM);
        if (chosen) ui.frame(card, ACCENT, 1);
        if (ui.focused(id)) ui.focusFrame(card);
        ui.add(id, card).run(() -> hud.choose(choice));
    }
}

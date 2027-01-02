package com.openggf.editor.hud;

import com.openggf.editor.hud.EditorHud.Glyph;
import com.openggf.editor.hud.EditorHudCanvas.Size;
import com.openggf.editor.hud.EditorHudLayout.Rect;
import com.openggf.editor.hud.SpriteStudioCommands.Command;
import com.openggf.editor.hud.SpriteStudioCommands.Group;
import com.openggf.editor.hud.SpriteStudioPictures.Icon;
import com.openggf.editor.sprite.SpriteStudioAnimations;
import com.openggf.editor.sprite.SpriteStudioBehaviours;
import com.openggf.editor.sprite.SpriteStudioImport;
import com.openggf.editor.sprite.SpriteStudioLook;
import com.openggf.editor.sprite.SpriteStudioPalettes;
import com.openggf.editor.sprite.SpriteStudioSession;
import com.openggf.editor.sprite.SpriteStudioSession.Tool;
import com.openggf.editor.sprite.SpriteStudioStarters;
import com.openggf.editor.sprite.SpriteStudioStarters.Kind;
import com.openggf.editor.sprite.SpriteStudioText;
import com.openggf.editor.sprite.SpriteStudioWorkspace;
import com.openggf.i18n.UiMessages;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationDefinition.Role;
import com.openggf.level.objects.creation.CreationPalette;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.openggf.editor.hud.EditorHudTheme.*;

/** The studio's other pages: the gallery, where new sprites start, sheets, the menu, the cheat sheet and the tool wheel. */
final class SpriteStudioPages {
    private static final Tool[] WHEEL = {Tool.PENCIL, Tool.FILL, Tool.LINE, Tool.RECTANGLE, Tool.ELLIPSE, Tool.SELECT, Tool.MOVE, Tool.PICK, Tool.REPLACE, Tool.HITBOX, Tool.ERASER};

    private final SpriteStudioHud hud;
    private SpriteStudioUi ui;
    private boolean compact;
    Kind kind = Kind.ENEMY;
    int newWidth = Kind.ENEMY.width, newHeight = Kind.ENEMY.height;
    /** On a small screen the new-sprite page shows one half at a time. */
    boolean blank;
    int sizeWidth, sizeHeight, anchorX, anchorY = 1;
    boolean keepClose = true;

    SpriteStudioPages(SpriteStudioHud hud) { this.hud = hud; }

    void build(SpriteStudioUi target, EditorHudLayout layout) {
        ui = target;
        compact = SpriteStudioScreen.compact(layout);
        var all = new Rect(0, 0, layout.width(), layout.promptBar().y());
        switch (hud.page) {
            case OFFER -> offer(all);
            case GALLERY -> gallery(all);
            case NEW -> fresh(all);
            case LOOKS -> looks(all);
            case SIZE -> size(all);
            case PALETTES -> palettes(all);
            case HELP -> help(all);
            case MENU -> menu(all);
            case WHEEL -> wheel(all);
            case IMPORT -> bring(all);
            case CONFIRM -> confirm(all);
            case SOUND -> sounds(all);
            case STUDIO, GROUND -> { }
        }
    }

    /** A full page's title bar with its way back; returns the area below. */
    private Rect page(Rect all, String title, boolean leaves) {
        ui.rect(all.x(), all.y(), all.w(), all.h(), BACKDROP, 1);
        float h = compact ? 20 : 26;
        ui.rect(0, 0, all.w(), h, PANEL, 1);
        ui.rect(0, h - 1, all.w(), 1, LINE, 1);
        back(new Rect(2, 2, h - 4, h - 4), leaves);
        ui.text(title, h + 4, Math.round((h - EditorHudCanvas.lineHeight(Size.BODY)) / 2f), all.w() - 2 * h - 8, Size.BODY, TEXT, 1);
        return new Rect(0, h, all.w(), all.h() - h);
    }

    private void back(Rect r, boolean leaves) {
        ui.iconButton("page.back", r, Icon.BACK, false, true).run(hud::back)
                .tip(leaves ? UiMessages.text("editor.sprite_studio.leave") : UiMessages.text("editor.sprite_studio.back"), "Esc");
    }

    /** A sheet over the dimmed page with a title and a way back; returns the area for its content. */
    private Rect sheet(Rect all, float w, float h, String title) {
        w = Math.min(w, all.w() - 8);
        h = Math.min(h, all.h() - 6);
        ui.widgets.clear();
        ui.rect(all.x(), all.y(), all.w(), all.h(), BACKDROP, .72f);
        ui.add("page.shade", all).run(hud::back).pointerOnly();
        var r = new Rect(Math.round((all.w() - w) / 2), Math.round((all.h() - h) / 2), w, h);
        ui.panel(r, PANEL);
        ui.add("page.sheet", r).pointerOnly();
        float bar = 20;
        ui.rect(r.x() + 1, r.y() + bar, w - 2, 1, LINE, 1);
        back(new Rect(r.x() + 3, r.y() + 2, 16, 16), false);
        ui.text(title, r.x() + 25, Math.round(r.y() + (bar - EditorHudCanvas.lineHeight(Size.BODY)) / 2f) + 1, w - 32, Size.BODY, TEXT, 1);
        return new Rect(r.x() + 7, r.y() + bar + 6, w - 14, h - bar - 12);
    }

    // ------------------------------------------------------------------ no project

    private void offer(Rect all) {
        Rect r = page(all, UiMessages.text("editor.sprite_studio.title"), true);
        float w = Math.min(300, r.w() - 24), x = Math.round((r.w() - w) / 2), y = r.y() + (compact ? 14 : 40);
        var stage = new Rect(x, y, w, compact ? 70 : 104);
        var figure = SpriteStudioStarters.library().find("robot");
        ui.frame(new Rect(x - 1, y - 1, w + 2, stage.h() + 2), LINE, 1);
        if (ui.drawing()) SpriteStudioScene.act(ui, stage, figure, hud.starterStrip(figure), SpriteStudioBehaviours.Choice.TALKER, hud.tick, false);
        y = ui.wrappedCentred(hud.workspace().painting() ? UiMessages.text("editor.sprite_studio.ground.needs_project") : UiMessages.text("editor.sprite_studio.needs_project"), x, stage.bottom() + 10, w, TEXT) + 8;
        String label = UiMessages.text("editor.sprite_studio.make_project");
        float width = Math.min(w, SpriteStudioUi.buttonWidth(label, Icon.ADD) + 20);
        ui.button("offer.project", new Rect(Math.round((r.w() - width) / 2), y, width, 24), label, Icon.ADD, true, true).run(hud::makeProject);
    }

    // ------------------------------------------------------------------ gallery

    private void gallery(Rect all) {
        Rect r = page(all, hud.subject().title(), true);
        SpriteStudioSession session = hud.session();
        SpriteStudioLook look = hud.look();
        List<CreationDefinition> creations = look == null ? session.shown().creations() : look.pictures();
        CreationDefinition open = session.creation();
        // Two ways to begin come before the project's own sprites.
        int before = look == null ? 2 : 0;
        float side = compact ? 0 : 186, foot = compact ? Math.max(40, 2 * SpriteStudioUi.line() + 18) : 0, pad = compact ? 5 : 10, gap = compact ? 4 : 8;
        var area = new Rect(r.x() + pad, r.y() + pad, r.w() - side - 2 * pad - 4, r.h() - foot - 2 * pad);
        int columns = Math.max(2, (int) ((area.w() + gap) / (compact ? 72 : 100)));
        float w = (float) Math.floor((area.w() - (columns - 1) * gap) / columns), h = compact ? 62 : 88, pitch = h + gap;
        float words = SpriteStudioUi.line() + 7;
        ui.scroll("gallery", area, top -> {
            if (look == null) {
                begin("gallery.new", new Rect(area.x(), (float) top, w, h), hud.command("sprite.new"));
                begin("gallery.looks", new Rect(area.x() + w + gap, (float) top, w, h), hud.command("sprite.looks"));
            }
            for (int i = 0; i < creations.size(); i++) {
                CreationDefinition creation = creations.get(i);
                String id = "sprite." + creation.id();
                int at = i + before;
                var card = new Rect(area.x() + at % columns * (w + gap), (float) top + at / columns * pitch, w, h);
                boolean chosen = open != null && creation.id().equals(open.id());
                ui.pill(card, chosen ? ACCENT_DARK : ui.hot(id) ? PANEL_HIGHLIGHT : PANEL_RAISED, 1);
                var window = new Rect(card.x() + 3, card.y() + 3, w - 6, h - words - 3);
                ui.rect(window.x(), window.y(), window.w(), window.h(), TILE, 1);
                if (ui.drawing() && window.bottom() > area.y() && window.y() < area.bottom())
                    ui.thumbnail(hud.strip(creation), SpriteStudioAnimations.frameAt(creation.animation(moving(creation)), hud.tick), window.inset(2), 2);
                ui.name(hud.name(creation), card.x() + 4, card.bottom() - SpriteStudioUi.line() - 3, w - 8, Size.SMALL, chosen ? TEXT : TEXT_DIM);
                if (chosen) ui.frame(card, ACCENT, 1);
                if (look != null && look.changed(creation)) SpriteStudioScreen.mark(ui, window);
                if (ui.focused(id)) ui.focusFrame(card);
                ui.add(id, card).run(() -> hud.chooseSprite(creation.id()));
            }
            return top + (creations.size() + before + columns - 1) / columns * pitch - gap;
        });
        if (open == null) return;
        if (compact) { galleryBar(new Rect(0, r.bottom() - foot, r.w(), foot), open); return; }
        var panel = new Rect(r.right() - side, r.y(), side, r.h());
        ui.rect(panel.x(), panel.y(), side, panel.h(), PANEL, 1);
        ui.rect(panel.x(), panel.y(), 1, panel.h(), LINE, 1);
        float x = panel.x() + 8, width = side - 16, y = panel.y() + 9;
        var stage = new Rect(x, y, width, 92);
        ui.frame(new Rect(x - 1, y - 1, width + 2, 94), LINE, 1);
        if (ui.drawing() && look == null) SpriteStudioScene.act(ui, stage, open, hud.strip(open), SpriteStudioBehaviours.of(open.behaviour()), hud.tick, false, SpriteStudioScene.sent(ui, hud.session(), open));
        if (look != null) SpriteStudioScene.show(ui, stage, open, hud.strip(open), SpriteStudioAnimations.frameAt(open.animation(Role.IDLE), hud.tick), false);
        y = stage.bottom() + 6;
        ui.name(hud.name(open), x, y, width, Size.BODY, TEXT);
        y += EditorHudCanvas.lineHeight(Size.BODY) + 4;
        if (look != null) {
            y = ui.wrapped(UiMessages.text("editor.sprite_studio.look.facts"), x, y, width, TEXT_DIM) + 4;
            y = action("gallery.draw", x, y, width, UiMessages.text("editor.sprite_studio.draw"), Icon.PENCIL, true, () -> hud.open(SpriteStudioHud.Page.STUDIO));
            Command back = hud.command("look.restore_all");
            y = action("gallery.restore", x, y, width, back.label(), back.icon(), false, back.run(), back.enabled().getAsBoolean());
            action("gallery.looks", x, y, width, UiMessages.text("editor.sprite_studio.look.others"), Icon.GALLERY, false, () -> hud.open(SpriteStudioHud.Page.LOOKS));
            return;
        }
        y = ui.wrapped(SpriteStudioText.behaviour(SpriteStudioBehaviours.of(open.behaviour())), x, y, width, TEXT_DIM);
        y = ui.wrapped(UiMessages.text("editor.sprite_studio.facts", Map.of("width", String.valueOf(open.width()), "height", String.valueOf(open.height()),
                "count", open.frames().size())), x, y, width, TEXT_DIM) + 4;
        y = action("gallery.draw", x, y, width, UiMessages.text("editor.sprite_studio.draw"), Icon.PENCIL, true, () -> hud.open(SpriteStudioHud.Page.STUDIO));
        y = action("gallery.place", x, y, width, UiMessages.text("editor.sprite_studio.command.place"), Icon.PLACE, false, hud::place);
        y = action("gallery.duplicate", x, y, width, UiMessages.text("editor.sprite_studio.command.duplicate"), Icon.DUPLICATE, false, hud::duplicate);
        y = action("gallery.rename", x, y, width, UiMessages.text("editor.sprite_studio.command.rename"), Icon.RENAME, false, hud::rename);
        action("gallery.delete", x, y, width, UiMessages.text("editor.sprite_studio.command.delete"), Icon.DELETE, false, hud::delete);
    }

    private static Role moving(CreationDefinition creation) {
        return SpriteStudioAnimations.own(creation, Role.MOVE) != null ? Role.MOVE : Role.IDLE;
    }

    /** A card that begins something, before the pictures there are already. */
    private void begin(String id, Rect card, Command command) {
        boolean hot = ui.hot(id);
        ui.pill(card, hot ? ACCENT_DARK : PANEL_RAISED, 1);
        ui.frame(card.inset(2), hot ? ACCENT : LINE, 1);
        int rows = SpriteStudioUi.rows(command.label(), card.w() - 8);
        float words = rows * (SpriteStudioUi.line() + 2) + 4;
        ui.icon(command.icon(), ui.snap(card.x() + (card.w() - 24) / 2), ui.snap(card.y() + (card.h() - words - 24) / 2 + 1), 24, 1);
        ui.wrappedCentred(command.label(), card.x() + 4, card.bottom() - words, card.w() - 8, TEXT);
        if (ui.focused(id)) ui.focusFrame(card);
        ui.add(id, card).run(command.run());
    }

    private float action(String id, float x, float y, float w, String label, Icon icon, boolean primary, Runnable run) {
        return action(id, x, y, w, label, icon, primary, run, true);
    }

    private float action(String id, float x, float y, float w, String label, Icon icon, boolean primary, Runnable run, boolean enabled) {
        float h = Math.max(20, SpriteStudioUi.rows(label, w - 24) * (SpriteStudioUi.line() + 1) + 9);
        ui.button(id, new Rect(x, y, w, h), label, icon, primary, enabled).run(run);
        return y + h + 3;
    }

    private void galleryBar(Rect r, CreationDefinition open) {
        ui.rect(r.x(), r.y(), r.w(), r.h(), PANEL, 1);
        ui.rect(r.x(), r.y(), r.w(), 1, LINE, 1);
        ui.name(hud.name(open), r.x() + 6, r.y() + 4, r.w() - 12, Size.SMALL, TEXT);
        float y = r.y() + SpriteStudioUi.line() + 7, h = r.bottom() - y - 3, x = r.right() - 5;
        Object[][] small = {{"gallery.delete", Icon.DELETE, "sprite.delete"}, {"gallery.rename", Icon.RENAME, "sprite.rename"},
                {"gallery.duplicate", Icon.DUPLICATE, "sprite.duplicate"}, {"gallery.place", Icon.PLACE, "sprite.place"}};
        if (hud.look() != null) small = new Object[][] {{"gallery.restore", Icon.LOOP, "look.restore_all"}};
        for (Object[] item : small) {
            Command command = hud.command((String) item[2]);
            x -= 26;
            ui.iconButton((String) item[0], new Rect(x, y, 24, h), (Icon) item[1], false, command.enabled().getAsBoolean()).run(command.run()).tip(command.label(), command.key());
        }
        ui.button("gallery.draw", new Rect(r.x() + 5, y, x - r.x() - 10, h), UiMessages.text("editor.sprite_studio.draw"), Icon.PENCIL, true, true)
                .run(() -> hud.open(SpriteStudioHud.Page.STUDIO));
    }

    // ------------------------------------------------------------------ looks for what the game already has

    /** Every character and object whose look can change. */
    private void looks(Rect all) {
        Rect r = page(all, UiMessages.text("editor.sprite_studio.looks.title"), hud.workspace().looksFirst());
        List<SpriteStudioWorkspace.Lookable> things = hud.workspace().lookables();
        float pad = compact ? 5 : 10, gap = compact ? 4 : 8;
        var area = new Rect(r.x() + pad, r.y() + 6, r.w() - 2 * pad - 4, r.h() - 10);
        if (things.isEmpty()) { ui.wrappedCentred(UiMessages.text("editor.sprite_studio.looks.none"), area.x() + 20, area.y() + 40, area.w() - 40, TEXT_DIM); return; }
        int columns = Math.max(3, (int) ((area.w() + gap) / (compact ? 74 : 98)));
        float w = (float) Math.floor((area.w() - (columns - 1) * gap) / columns);
        int lines = 1;
        for (var thing : things) lines = Math.max(lines, SpriteStudioUi.rows(thing.name(), w - 6));
        float words = lines * (SpriteStudioUi.line() + 2) + 4, h = words + (compact ? 44 : 64);
        var changed = hud.workspace().changedLooks();
        ui.scroll("looks", area, start -> {
            float y = ui.wrapped(UiMessages.text("editor.sprite_studio.looks.intro"), area.x(), (float) start, area.w(), TEXT_DIM) + 2;
            for (boolean characters : new boolean[] {true, false}) {
                var section = things.stream().filter(thing -> thing.character() == characters).toList();
                if (section.isEmpty()) continue;
                y = caption(characters ? UiMessages.text("editor.sprite_studio.looks.characters") : UiMessages.text("editor.sprite_studio.looks.objects"), area.x(), y, area.w());
                for (int i = 0; i < section.size(); i++) {
                    var thing = section.get(i);
                    String id = "subject." + thing.key();
                    boolean hot = ui.hot(id);
                    var card = new Rect(area.x() + i % columns * (w + gap), y + i / columns * (h + gap), w, h);
                    ui.pill(card, hot ? ACCENT_DARK : PANEL_RAISED, 1);
                    var window = new Rect(card.x() + 3, card.y() + 3, w - 6, h - words - 3);
                    ui.rect(window.x(), window.y(), window.w(), window.h(), TILE, 1);
                    if (ui.drawing() && window.bottom() > area.y() && window.y() < area.bottom()) {
                        ui.thumbnail(hud.lookStrip(thing.key()), 0, window.inset(2), 2);
                        if (changed.contains(thing.key())) SpriteStudioScreen.mark(ui, window);
                    }
                    float height = SpriteStudioUi.rows(thing.name(), w - 6) * (SpriteStudioUi.line() + 2) - 2;
                    ui.wrappedCentred(thing.name(), card.x() + 3, Math.round(card.bottom() - (words + height) / 2), w - 6, hot ? TEXT : TEXT_DIM);
                    if (ui.focused(id)) ui.focusFrame(card);
                    ui.add(id, card).run(() -> hud.openLook(thing.key()));
                }
                y += (section.size() + columns - 1) / columns * (h + gap);
            }
            return y;
        });
    }

    // ------------------------------------------------------------------ new sprite

    private void fresh(Rect all) {
        Rect r = page(all, UiMessages.text("editor.sprite_studio.command.new"), hud.session().shown().creations().isEmpty());
        float pad = compact ? 5 : 10;
        if (!compact) {
            float side = 214;
            starters(new Rect(r.x() + pad, r.y() + 6, r.w() - side - 2 * pad - 4, r.h() - 10));
            ui.rect(r.right() - side, r.y(), side, r.h(), PANEL, 1);
            ui.rect(r.right() - side, r.y(), 1, r.h(), LINE, 1);
            blank(new Rect(r.right() - side + 9, r.y() + 6, side - 18, r.h() - 12));
            return;
        }
        float half = (r.w() - 2 * pad - 3) / 2;
        half("new.ready", new Rect(pad, r.y() + 3, half, 17), UiMessages.text("editor.sprite_studio.new_ready_short"), !blank, () -> blank = false);
        half("new.blank", new Rect(pad + half + 3, r.y() + 3, half, 17), UiMessages.text("editor.sprite_studio.new_blank_short"), blank, () -> blank = true);
        var body = new Rect(pad, r.y() + 24, r.w() - 2 * pad - 4, r.h() - 26);
        if (blank) blank(body);
        else starters(body);
    }

    private void half(String id, Rect r, String label, boolean on, Runnable run) {
        ui.pill(r, on ? ACCENT_DARK : ui.hot(id) ? PANEL_HIGHLIGHT : PANEL_RAISED, 1);
        if (on) ui.rect(r.x() + 2, r.bottom() - 1, r.w() - 4, 1, ACCENT, 1);
        ui.centred(label, r.x() + 2, Math.round(r.y() + (r.h() - SpriteStudioUi.line()) / 2), r.w() - 4, on ? TEXT : TEXT_DIM);
        if (ui.focused(id)) ui.focusFrame(r);
        ui.add(id, r).run(run);
    }

    private float gameStarters(Rect r) {
        var sheets = hud.workspace().gamePoses().sheets();
        if (sheets.isEmpty()) return r.y();
        float y = ui.wrapped(UiMessages.text("editor.pose.heading"), r.x(), r.y(), r.w(), TEXT_DIM) + 2;
        float gap = 4;
        float width = (r.w() - gap * (sheets.size() - 1)) / sheets.size();
        int lines = 1;
        for (var sheet : sheets) lines = Math.max(lines, SpriteStudioUi.rows(sheet.title(), width - 8));
        float height = lines * (SpriteStudioUi.line() + 2) + 7;
        for (int i = 0; i < sheets.size(); i++) {
            var sheet = sheets.get(i);
            var card = new Rect(r.x() + i * (width + gap), y, width, height);
            String id = "game." + sheet.id();
            ui.pill(card, ui.hot(id) ? ACCENT_DARK : PANEL_RAISED, 1);
            ui.wrappedCentred(sheet.title(), card.x() + 4, y + 4, width - 8, TEXT);
            if (ui.focused(id)) ui.focusFrame(card);
            ui.add(id, card).run(() -> hud.startFromGame(sheet)).tip(UiMessages.text("editor.pose.hint"), "");
        }
        return y + height + 5;
    }

    private void starters(Rect r) {
        float y = gameStarters(r);
        if (!compact) y = ui.wrapped(UiMessages.text("editor.sprite_studio.new_ready"), r.x(), y, r.w(), TEXT_DIM) + 3;
        List<CreationDefinition> all = SpriteStudioStarters.library().creations();
        float gap = compact ? 4 : 6;
        int columns = Math.max(3, (int) ((r.w() + gap) / (compact ? 74 : 82)));
        float w = (float) Math.floor((r.w() - (columns - 1) * gap) / columns);
        int lines = 1, down = (all.size() + columns - 1) / columns;
        for (var starter : all) lines = Math.max(lines, SpriteStudioUi.rows(SpriteStudioStarters.name(starter.id()), w - 6));
        float words = lines * (SpriteStudioUi.line() + 2) + 4;
        var view = new Rect(r.x(), y, r.w(), r.bottom() - y);
        float h = Math.max(words + (compact ? 40 : 52), (float) Math.floor((view.h() - (down - 1) * gap) / down));
        ui.scroll("starters", view, top -> {
            for (int i = 0; i < all.size(); i++) {
                var starter = all.get(i);
                String id = "starter." + starter.id();
                boolean hot = ui.hot(id);
                var card = new Rect(r.x() + i % columns * (w + gap), (float) top + i / columns * (h + gap), w, h);
                ui.pill(card, hot ? ACCENT_DARK : PANEL_RAISED, 1);
                var window = new Rect(card.x() + 2, card.y() + 2, w - 4, h - words - 2);
                if (ui.drawing() && window.bottom() > view.y() && window.y() < view.bottom()) {
                    if (hot) SpriteStudioScene.act(ui, window, starter, hud.starterStrip(starter), SpriteStudioBehaviours.of(starter.behaviour()), hud.tick, false);
                    else SpriteStudioScene.show(ui, window, starter, hud.starterStrip(starter), SpriteStudioAnimations.frameAt(starter.animation(Role.IDLE), hud.tick), false);
                }
                String name = SpriteStudioStarters.name(starter.id());
                float height = SpriteStudioUi.rows(name, w - 6) * (SpriteStudioUi.line() + 2) - 2;
                ui.wrappedCentred(name, card.x() + 3, Math.round(card.bottom() - (words + height) / 2), w - 6, TEXT);
                if (hot) ui.frame(card, ACCENT, 1);
                if (ui.focused(id)) ui.focusFrame(card);
                ui.add(id, card).run(() -> hud.start(starter));
            }
            return top + down * (h + gap) - gap;
        });
    }

    private void blank(Rect r) {
        ui.scroll("blank", r, start -> {
            float y = (float) start;
            if (!compact) y = ui.wrapped(UiMessages.text("editor.sprite_studio.new_blank"), r.x(), y, r.w(), TEXT_DIM) + 3;
            int columns = compact ? 4 : 2;
            float gap = 3, w = (float) Math.floor((r.w() - (columns - 1) * gap) / columns);
            int lines = 1;
            for (Kind each : Kind.values()) lines = Math.max(lines, SpriteStudioUi.rows(SpriteStudioStarters.name(each), compact ? w - 4 : w - 34));
            float text = lines * (SpriteStudioUi.line() + 2);
            float h = compact ? text + 28 : Math.max(32, text + 6);
            for (Kind each : Kind.values()) {
                String id = "kind." + each;
                int i = each.ordinal();
                boolean on = each == kind;
                var card = new Rect(r.x() + i % columns * (w + gap), y + i / columns * (h + gap), w, h);
                ui.pill(card, on ? ACCENT_DARK : ui.hot(id) ? PANEL_HIGHLIGHT : PANEL_RAISED, 1);
                if (on) ui.frame(card, ACCENT, 1);
                var figure = SpriteStudioStarters.figure(each);
                var window = compact ? new Rect(card.x() + 2, card.y() + 2, w - 4, 24)
                        : new Rect(ui.rightToLeft() ? card.right() - 32 : card.x() + 3, card.y() + 2, 28, h - 4);
                if (ui.drawing()) ui.thumbnail(hud.starterStrip(figure), 0, window, 1);
                String name = SpriteStudioStarters.name(each);
                float height = SpriteStudioUi.rows(name, compact ? w - 4 : w - 34) * (SpriteStudioUi.line() + 2) - 2;
                if (compact) ui.wrappedCentred(name, card.x() + 2, card.y() + 27, w - 4, on ? TEXT : TEXT_DIM);
                else ui.wrapped(name, ui.rightToLeft() ? card.x() + 2 : card.x() + 32, Math.round(card.y() + (h - height) / 2), w - 34, on ? TEXT : TEXT_DIM);
                if (ui.focused(id)) ui.focusFrame(card);
                ui.add(id, card).run(() -> { kind = each; newWidth = each.width; newHeight = each.height; });
            }
            y += (Kind.values().length + columns - 1) / columns * (h + gap) + 3;
            y = sizeRow("new.width", r.x(), y, r.w(), UiMessages.text("editor.sprite_studio.width"), newWidth, by -> newWidth = eighths(newWidth, by));
            y = sizeRow("new.height", r.x(), y, r.w(), UiMessages.text("editor.sprite_studio.height"), newHeight, by -> newHeight = eighths(newHeight, by));
            y = action("new.start", r.x(), y + 2, r.w(), UiMessages.text("editor.sprite_studio.start_drawing"), Icon.PENCIL, true, () -> hud.start(kind, newWidth, newHeight));
            for (String id : new String[] {"sprite.import", "sprite.looks"}) {
                var other = hud.command(id);
                y = action("new." + id, r.x(), y, r.w(), other.label(), other.icon(), false, other.run());
            }
            return y;
        });
    }

    private float sizeRow(String id, float x, float y, float w, String label, int value, java.util.function.IntConsumer step) {
        return ui.stepper(id, x, y, w, label, UiMessages.text("editor.sprite_studio.value.px", Map.of("count", String.valueOf(value))),
                value / (float) CreationDefinition.MAX_SIZE, step);
    }

    private static int eighths(int value, int by) { return Math.clamp(value + 8L * by, CreationDefinition.MIN_SIZE, CreationDefinition.MAX_SIZE); }

    // ------------------------------------------------------------------ pictures and shared sprites

    /** A picture or shared file as it will be, beside the choices about it. */
    private void bring(Rect all) {
        SpriteStudioImport picture = hud.picture;
        if (picture == null && hud.sharedFile == null) return;
        Rect r = sheet(all, 440, picture == null ? 220 : 250, UiMessages.text("editor.sprite_studio.import.title"));
        var library = picture != null ? picture.result() : hud.sharedFile.library();
        float side = Math.round(r.w() * (compact ? .42f : .46f)), x = r.x() + side + 7, w = r.w() - side - 7;
        var window = new Rect(r.x(), r.y(), side, r.h() - (compact ? 0 : SpriteStudioUi.line() + 6));
        ui.checker(window, 8);
        ui.frame(window, LINE, 1);
        List<CreationDefinition> sprites = library.creations();
        int columns = Math.min(3, (int) Math.ceil(Math.sqrt(sprites.size()))), rows = Math.min(3, (sprites.size() + columns - 1) / columns);
        float cw = window.w() / columns, ch = window.h() / rows;
        if (ui.drawing()) for (int i = 0; i < Math.min(sprites.size(), columns * rows); i++) {
            var sprite = sprites.get(i);
            int frame = SpriteStudioAnimations.frameAt(sprite.animation(moving(sprite)), hud.tick);
            ui.thumbnail(hud.importStrip(library, sprite), frame, new Rect(window.x() + i % columns * cw, window.y() + i / columns * ch, cw, ch).inset(5), 4);
        }
        var first = sprites.getFirst();
        String facts = picture != null ? UiMessages.text("editor.sprite_studio.facts", Map.of("width", String.valueOf(first.width()), "height", String.valueOf(first.height()),
                "count", first.frames().size())) : UiMessages.text("editor.sprite_studio.import.found", Map.of("count", sprites.size()));
        if (!compact) ui.centred(facts, r.x(), window.bottom() + 5, side, TEXT_DIM);
        var open = hud.session().creation();
        ui.scroll("import", new Rect(x, r.y(), w - 3, r.h()), top -> {
            float y = (float) top, width = w - 4;
            ui.name(picture != null ? picture.name() : first.name(), x, y, width, Size.BODY, TEXT);
            y += EditorHudCanvas.lineHeight(Size.BODY) + 5;
            if (picture == null && !hud.sharedFile.author().isEmpty())
                y = ui.wrapped(UiMessages.text("editor.sprite_studio.import.author", Map.of("name", hud.sharedFile.author())), x, y, width, TEXT_DIM) + 4;
            if (picture != null) {
                if (picture.hasBackground()) y = ui.toggle("import.clear", x, y, width, UiMessages.text("editor.sprite_studio.import.clear"), picture.clearing(), () -> picture.clearing(!picture.clearing()));
                y = ui.toggle("import.sheet", x, y, width, UiMessages.text("editor.sprite_studio.import.sheet"), picture.sheet(), () -> picture.sheet(!picture.sheet()));
                y = ui.toggle("import.dots", x, y, width, UiMessages.text("editor.sprite_studio.import.dots"), picture.dotted(), () -> picture.dotted(!picture.dotted()));
                y = ui.stepper("import.size", x, y, width, UiMessages.text("editor.sprite_studio.import.size"),
                        UiMessages.text("editor.sprite_studio.import.pixels", Map.of("width", String.valueOf(first.width()), "height", String.valueOf(first.height()))),
                        -1, by -> picture.reduction(picture.reduction() - by));
            }
            if (hud.look() == null) y = action("import.add", x, y + 3, width, picture != null ? UiMessages.text("editor.sprite_studio.import.add") : UiMessages.text("editor.sprite_studio.import.add_all"), Icon.ADD, true, () -> hud.addImport(false));
            if (picture != null && open != null)
                y = action("import.into", x, y, width, UiMessages.text("editor.sprite_studio.import.into", Map.of("name", hud.name(open))), Icon.PASTE, hud.look() != null, () -> hud.addImport(true));
            return y;
        });
    }

    /** One question with a safe answer, which has the focus. */
    private void confirm(Rect all) {
        SpriteStudioHud.Question question = hud.question;
        if (question == null) return;
        float width = Math.min(300, all.w() - 8), room = width - 14, line = SpriteStudioUi.line() + 2;
        float half = (room - 6) / 2, button = Math.max(22, line * Math.max(SpriteStudioUi.rows(question.no(), half - 8), SpriteStudioUi.rows(question.yes(), half - 30)) + 8);
        Rect r = sheet(all, width, SpriteStudioUi.rows(question.text(), room) * line + button + 48, question.title());
        ui.wrapped(question.text(), r.x(), r.y() + 2, r.w(), TEXT);
        ui.button("confirm.no", new Rect(r.x(), r.bottom() - button, half, button), question.no(), null, true, true).run(() -> hud.answer(false));
        ui.button("confirm.yes", new Rect(r.right() - half, r.bottom() - button, half, button), question.yes(), question.icon(), false, true).run(() -> hud.answer(true));
    }

    // ------------------------------------------------------------------ sounds

    /** Everything the sprite can sound like at one moment. A press only plays it; the button below takes it. */
    private void sounds(Rect all) {
        var behaviour = hud.session().creation().behaviour();
        var sounds = SpriteStudioBehaviours.sounds(behaviour, hud.moment);
        String take = UiMessages.text("editor.sprite_studio.sound.take"), hint = UiMessages.text("editor.sprite_studio.sound.hint");
        Rect r = sheet(all, 330, 286, SpriteStudioText.moment(behaviour, hud.moment));
        float y = ui.wrapped(hint, r.x(), r.y(), r.w(), TEXT_DIM) + 3, button = 22, gap = 3;
        ui.button("sound.take", new Rect(r.x(), r.bottom() - button, r.w(), button), take, null, true, true).run(hud::takeSound);
        var list = new Rect(r.x(), y, r.w(), r.bottom() - button - 5 - y);
        float w = (float) Math.floor((r.w() - 4 - gap) / 2);
        int lines = 1;
        for (var sound : sounds) lines = Math.max(lines, SpriteStudioUi.rows(SpriteStudioText.sound(behaviour, hud.moment, sound), w - 26));
        float h = Math.max(18, lines * (SpriteStudioUi.line() + 2) + 6);
        ui.scroll("sounds", list, top -> {
            for (int i = 0; i < sounds.size(); i++) {
                var sound = sounds.get(i);
                String id = "sound." + sound, name = SpriteStudioText.sound(behaviour, hud.moment, sound);
                boolean on = sound == hud.heard, mirrored = ui.rightToLeft();
                var row = new Rect(list.x() + i % 2 * (w + gap), (float) top + i / 2 * (h + 2), w, h);
                ui.pill(row, on ? ACCENT_DARK : ui.hot(id) ? PANEL_HIGHLIGHT : PANEL_RAISED, 1);
                if (on) ui.frame(row, ACCENT, 1);
                ui.icon(Icon.SOUND, ui.snap(mirrored ? row.right() - 16 : row.x() + 4), ui.snap(row.y() + (h - 12) / 2), 12, on || ui.hot(id) ? 1 : .6f);
                float height = SpriteStudioUi.rows(name, w - 26) * (SpriteStudioUi.line() + 2) - 2;
                ui.wrapped(name, mirrored ? row.x() + 5 : row.x() + 21, Math.round(row.y() + (h - height) / 2), w - 26, on ? TEXT : TEXT_DIM);
                if (ui.focused(id)) ui.focusFrame(row);
                ui.add(id, row).run(() -> hud.hear(sound)).heard();
            }
            return top + (sounds.size() + 1) / 2 * (h + 2) - 2;
        });
    }

    // ------------------------------------------------------------------ canvas size

    private void size(Rect all) {
        Rect r = sheet(all, 300, 196, UiMessages.text("editor.sprite_studio.command.size"));
        var creation = hud.session().creation();
        float left = compact ? r.w() - 92 : r.w() - 104, x = r.x(), y = r.y();
        float next = sizeRow("size.width", x, y, left, UiMessages.text("editor.sprite_studio.width"), sizeWidth, by -> sizeWidth = eighths(sizeWidth, by));
        next = sizeRow("size.height", x, next, left, UiMessages.text("editor.sprite_studio.height"), sizeHeight, by -> sizeHeight = eighths(sizeHeight, by));
        next = ui.wrapped(UiMessages.text("editor.sprite_studio.hint.anchor"), x, next + 4, left, TEXT_DIM) + 2;
        float cell = compact ? 15 : 18;
        for (int row = -1; row <= 1; row++) for (int column = -1; column <= 1; column++) {
            int ax = column, ay = row;
            String id = "anchor." + (row + 1) + (column + 1);
            var spot = new Rect(x + (column + 1) * (cell + 2), next + (row + 1) * (cell + 2), cell, cell);
            boolean on = ax == anchorX && ay == anchorY;
            ui.pill(spot, on ? ACCENT_DARK : ui.hot(id) ? PANEL_HIGHLIGHT : PANEL_RAISED, 1);
            if (on) ui.frame(spot, ACCENT, 1);
            ui.rect(spot.x() + cell / 2 - 1.5f, spot.y() + cell / 2 - 1.5f, 3, 3, on ? TEXT : TEXT_FAINT, 1);
            if (ui.focused(id)) ui.focusFrame(spot);
            ui.add(id, spot).run(() -> { anchorX = ax; anchorY = ay; });
        }
        // The new canvas with the picture where it will be; anything outside the frame is cut off.
        var window = new Rect(r.right() - (compact ? 86 : 98), r.y(), compact ? 86 : 98, r.h() - 26);
        ui.rect(window.x(), window.y(), window.w(), window.h(), TILE, 1);
        int w = Math.max(sizeWidth, creation.width()), h = Math.max(sizeHeight, creation.height());
        float scale = ui.fitted(w, h, window.inset(6), 2);
        float nx = ui.snap(window.x() + (window.w() - sizeWidth * scale) / 2), ny = ui.snap(window.y() + (window.h() - sizeHeight * scale) / 2);
        float dx = shift(sizeWidth - creation.width(), anchorX), dy = shift(sizeHeight - creation.height(), anchorY);
        ui.clip(window);
        ui.checker(new Rect(nx, ny, sizeWidth * scale, sizeHeight * scale), 4);
        if (ui.drawing()) {
            var strip = hud.strip(creation);
            ui.sprite(strip, hud.session().frame(), nx + dx * scale, ny + dy * scale, scale, false, .35f);
            ui.unclip();
            ui.clip(new Rect(nx, ny, sizeWidth * scale, sizeHeight * scale));
            ui.sprite(strip, hud.session().frame(), nx + dx * scale, ny + dy * scale, scale, false, 1);
        }
        ui.unclip();
        ui.frame(new Rect(nx - 1, ny - 1, sizeWidth * scale + 2, sizeHeight * scale + 2), GOLD, 1);
        String label = UiMessages.text("editor.sprite_studio.resize");
        float width = Math.max(98, SpriteStudioUi.buttonWidth(label, Icon.SIZE));
        ui.button("size.apply", new Rect(r.right() - width, r.bottom() - 21, width, 21), label, Icon.SIZE, true, true).run(hud::resize);
    }

    private static int shift(int growth, int anchor) { return anchor < 0 ? 0 : anchor > 0 ? growth : Math.floorDiv(growth, 2); }

    // ------------------------------------------------------------------ palettes

    private void palettes(Rect all) {
        Rect r = sheet(all, 430, 292, UiMessages.text("editor.sprite_studio.choose_palette"));
        SpriteStudioSession session = hud.session();
        var creation = session.creation();
        float side = compact ? 0 : 128, w = r.w() - side - 6;
        float y = creation.usesGameArt() ? r.y() : ui.toggle("palette.keep", r.x(), r.y(), w,
                UiMessages.text("editor.sprite_studio.keep_close"), keepClose, () -> keepClose = !keepClose) + 2;
        var list = new Rect(r.x(), y, w, r.bottom() - y);
        ui.scroll("palettes", list, start -> {
            float at = caption(UiMessages.text("editor.sprite_studio.palettes.ready"), list.x(), (float) start, w);
            for (var preset : SpriteStudioPalettes.Preset.values()) {
                String name = SpriteStudioText.preset(preset);
                at = colours("preset." + preset, list.x(), at, w, name, preset.words(), java.util.Arrays.equals(preset.words(), session.colors()) && creation.usesCustomPalette(),
                        () -> session.usePalette(new CreationPalette(name, preset.words()), keepClose));
            }
            var own = session.shown().palettes();
            if (!own.isEmpty()) at = caption(UiMessages.text("editor.sprite_studio.palettes.project"), list.x(), at + 3, w);
            for (int i = 0; i < own.size(); i++) {
                int palette = CreationDefinition.CUSTOM_PALETTE + i;
                at = colours("own." + i, list.x(), at, w, own.get(i).name(), own.get(i).colors(), creation.palette() == palette, () -> session.usePalette(palette, keepClose));
            }
            at = caption(UiMessages.text("editor.sprite_studio.palettes.level"), list.x(), at + 3, w);
            for (int i = 0; i < CreationDefinition.CUSTOM_PALETTE; i++) {
                int palette = i;
                at = colours("line." + i, list.x(), at, w, UiMessages.text("editor.sprite_studio.level_line", Map.of("number", String.valueOf(i + 1))),
                        session.colors(i), creation.palette() == i, () -> session.usePalette(palette, keepClose));
            }
            return compact ? ownPalette(list.x(), at + 6, w) : at;
        });
        if (compact) return;
        float x = r.right() - side + 4, width = side - 4;
        var stage = new Rect(x, r.y() + 1, width, 92);
        ui.frame(new Rect(x - 1, r.y(), width + 2, 94), LINE, 1);
        int frame = SpriteStudioAnimations.frameAt(session.animation(), hud.playTick);
        if (ui.drawing()) SpriteStudioScene.show(ui, stage, creation, hud.strip(creation), frame, false);
        ownPalette(x, stage.bottom() + 6, width);
    }

    /** What can be done with the sprite's own colours besides choosing them; returns where it ends. */
    private float ownPalette(float x, float y, float width) {
        var session = hud.session();
        var creation = session.creation();
        if (creation.usesCustomPalette()) y = action("palette.rename", x, y, width, UiMessages.text("editor.sprite_studio.rename_palette"), Icon.RENAME, false, hud::renamePalette);
        if (!creation.usesCustomPalette() || session.paletteUsers() > 1)
            y = action("palette.separate", x, y, width, UiMessages.text("editor.sprite_studio.separate_palette"), Icon.DUPLICATE, false, () -> session.separatePalette(hud.paletteName()));
        return y;
    }

    private float caption(String text, float x, float y, float w) {
        ui.text(text, x + 2, y + 2, w - 4, TEXT_FAINT);
        return y + SpriteStudioUi.line() + 5;
    }

    private float colours(String id, float x, float y, float w, String name, int[] words, boolean on, Runnable run) {
        float strip = compact ? 105 : 135, h = Math.max(15, SpriteStudioUi.line() + 6);
        var row = new Rect(x, y, w, h);
        ui.pill(row, on ? ACCENT_DARK : ui.hot(id) ? PANEL_HIGHLIGHT : PANEL_RAISED, 1);
        float left = ui.rightToLeft() ? x + 4 : row.right() - strip - 4;
        ui.name(name, ui.rightToLeft() ? left + strip + 6 : x + 5, Math.round(y + (h - SpriteStudioUi.line()) / 2), w - strip - 16, Size.SMALL, on ? TEXT : TEXT_DIM);
        for (int i = 1; i < words.length; i++) ui.rect(left + (i - 1) * strip / 15, y + 3, strip / 15, h - 6, CreationPalette.rgb(words[i]), 1);
        if (ui.focused(id)) ui.focusFrame(row);
        ui.add(id, row).run(run);
        return y + h + 2;
    }

    // ------------------------------------------------------------------ menu

    private void menu(Rect all) {
        Rect r = sheet(all, 624, 330, UiMessages.text("editor.sprite_studio.menu"));
        record Entry(String caption, Command command) { }
        var entries = new ArrayList<Entry>();
        for (Group group : new Group[] {Group.SPRITE, Group.PICTURE, Group.FRAMES, Group.VIEW, Group.TOOLS}) {
            var commands = hud.commands().stream().filter(command -> command.group() == group).toList();
            if (commands.isEmpty()) continue;
            entries.add(new Entry(group == Group.SPRITE && hud.ground() != null ? UiMessages.text("editor.sprite_studio.ground.project") : SpriteStudioCommands.name(group), null));
            for (Command command : commands) entries.add(new Entry(null, command));
        }
        int columns = compact ? 1 : 3;
        float gap = 8, w = (float) Math.floor((r.w() - (columns - 1) * gap - (compact ? 4 : 0)) / columns), row = Math.max(compact ? 16 : 14, SpriteStudioUi.line() + 5);
        ui.scroll("menu", new Rect(r.x(), r.y(), r.w() - 3, r.h()), top -> {
            // Columns break only between entries, never leaving a heading alone at the bottom.
            int perColumn = (entries.size() + columns - 1) / columns, column = 0, used = 0;
            float x = r.x(), y = (float) top, lowest = y;
            for (int i = 0; i < entries.size(); i++) {
                Entry entry = entries.get(i);
                if (column < columns - 1 && used >= perColumn - (entry.caption() != null ? 2 : 0)) { column++; used = 0; x += w + gap; y = (float) top; }
                used++;
                if (entry.caption() != null) { ui.text(entry.caption(), x + 2, y + (row - SpriteStudioUi.line()) / 2, w - 4, ACCENT); y += row; continue; }
                Command command = entry.command();
                String id = "menu." + command.id(), label = command.label();
                boolean enabled = command.enabled().getAsBoolean(), on = command.on().getAsBoolean();
                float cap = EditorHudPainter.keycapWidth(command.key());
                float height = Math.max(row, SpriteStudioUi.rows(label, w - cap - 26) * (SpriteStudioUi.line() + 2) + 3);
                var line = new Rect(x, y, w, height);
                if (ui.hot(id) || on) ui.pill(line, ui.hot(id) ? PANEL_HIGHLIGHT : ACCENT_DARK, 1);
                boolean mirrored = ui.rightToLeft();
                ui.icon(command.icon(), ui.snap(mirrored ? line.right() - 15 : x + 3), ui.snap(y + (height - 12) / 2), 12, enabled ? 1 : .35f);
                ui.wrapped(label, mirrored ? x + cap + 6 : x + 19, y + 3, w - cap - 26, enabled ? TEXT : TEXT_FAINT);
                if (ui.drawing()) EditorHudPainter.keycap(ui.canvas(), command.key(), mirrored ? x + 3 : line.right() - cap - 3, y + height / 2);
                if (ui.focused(id)) ui.focusFrame(line);
                ui.add(id, line).enabled(enabled).run(() -> hud.fromSheet(command.run()));
                y += height;
                lowest = Math.max(lowest, y);
            }
            return lowest;
        });
    }

    // ------------------------------------------------------------------ cheat sheet

    private record Hint(Glyph glyph, String key, String text) { }

    private void help(Rect all) {
        Rect r = sheet(all, 624, 330, UiMessages.text("editor.sprite_studio.command.help"));
        if (compact) {
            // A small screen has room for the device in hand.
            ui.scroll("help", new Rect(r.x(), r.y(), r.w() - 3, r.h()), top -> {
                if (hud.controller()) return hints(padHints(), UiMessages.text("editor.sprite_studio.help.pad"), r.x(), (float) top, r.w() - 6);
                float y = hints(mouseHints(), UiMessages.text("editor.sprite_studio.help.mouse"), r.x(), (float) top, r.w() - 6);
                return hints(keyHints(0), UiMessages.text("editor.sprite_studio.help.keys"), r.x(), y + 4, r.w() - 6);
            });
            return;
        }
        float gap = 12, w = (float) Math.floor((r.w() - 2 * gap) / 3);
        ui.scroll("help", new Rect(r.x(), r.y(), r.w() - 3, r.h()), top -> {
            float left = hints(mouseHints(), UiMessages.text("editor.sprite_studio.help.mouse"), r.x(), (float) top, w);
            left = hints(keyHints(1), UiMessages.text("editor.sprite_studio.help.tools"), r.x(), left + 6, w);
            float middle = hints(keyHints(2), UiMessages.text("editor.sprite_studio.help.keys"), r.x() + w + gap, (float) top, w);
            float right = hints(padHints(), UiMessages.text("editor.sprite_studio.help.pad"), r.x() + 2 * (w + gap), (float) top, w - 3);
            return Math.max(left, Math.max(middle, right));
        });
    }

    private float hints(List<Hint> hints, String title, float x, float y, float w) {
        ui.text(title, x, y, w, ACCENT);
        y += SpriteStudioUi.line() + 4;
        float caps = 0;
        for (Hint hint : hints) caps = Math.max(caps, capWidth(hint));
        for (Hint hint : hints) {
            float cap = capWidth(hint), room = w - caps - 8;
            int rows = SpriteStudioUi.rows(hint.text(), room);
            float height = Math.max(hint.glyph() == null ? 14 : 16, rows * (SpriteStudioUi.line() + 2) + 3);
            float capX = ui.rightToLeft() ? x + w - caps + (caps - cap) : x + caps - cap;
            if (ui.drawing()) {
                if (hint.glyph() != null) EditorHudPainter.glyph(ui.canvas(), hint.glyph(), capX, y + height / 2, hud.pad());
                else EditorHudPainter.keycap(ui.canvas(), hint.key(), capX, y + height / 2);
            }
            ui.wrapped(hint.text(), ui.rightToLeft() ? x : x + caps + 8, y + (height - rows * (SpriteStudioUi.line() + 2) + 2) / 2, room, TEXT);
            y += height;
        }
        return y;
    }

    private static float capWidth(Hint hint) { return hint.glyph() != null ? EditorHudPainter.glyphWidthOf(hint.glyph()) : EditorHudPainter.keycapWidth(hint.key()); }

    private List<Hint> mouseHints() {
        return List.of(new Hint(null, UiMessages.text("editor.sprite_studio.help.left"), UiMessages.text("editor.sprite_studio.help.draw")),
                new Hint(null, UiMessages.text("editor.sprite_studio.help.right"), UiMessages.text("editor.sprite_studio.help.erase")),
                new Hint(null, UiMessages.text("editor.sprite_studio.help.wheel"), UiMessages.text("editor.sprite_studio.help.zoom")),
                new Hint(null, UiMessages.text("editor.sprite_studio.help.middle"), UiMessages.text("editor.sprite_studio.help.pan")),
                new Hint(null, "Alt", UiMessages.text("editor.sprite_studio.help.pick")),
                new Hint(null, "Shift", UiMessages.text("editor.sprite_studio.help.straight")));
    }

    /** {@code part} 1 is the tools, 2 everything else and 0 both. */
    private List<Hint> keyHints(int part) {
        var hints = new ArrayList<Hint>();
        if (part != 2) for (Command command : hud.commands()) if (command.id().startsWith("tool.") || command.group() == Group.TOOLS && command.id().startsWith("ground."))
            hints.add(new Hint(null, command.key(), command.label()));
        if (part == 1) return hints;
        if (hud.offered("option.brush_more")) hints.add(new Hint(null, "[ ]", UiMessages.text("editor.sprite_studio.help.brush")));
        if (hud.offered("option.mirror_h")) hints.add(new Hint(null, "X Y", UiMessages.text("editor.sprite_studio.help.mirror")));
        if (hud.offered("color.next")) hints.add(new Hint(null, "Q W", UiMessages.text("editor.sprite_studio.help.color")));
        else hints.add(new Hint(null, "1-6", UiMessages.text("editor.sprite_studio.ground.pieces")));
        if (hud.offered("frame.next")) hints.add(new Hint(null, ", .", UiMessages.text("editor.sprite_studio.help.frame")));
        if (hud.look() != null) hints.add(new Hint(null, "A", UiMessages.text("editor.sprite_studio.look.show")));
        for (String id : new String[] {"look.restore", "frame.add", "frame.duplicate", "frame.play", "frame.onion", "edit.undo", "edit.redo", "edit.copy", "edit.paste", "edit.all", "sprite.place", "ground.picture", "ground.shape"}) {
            if (!hud.offered(id)) continue;
            Command command = hud.command(id);
            hints.add(new Hint(null, command.key(), command.label()));
        }
        hints.add(new Hint(null, UiMessages.text("editor.sprite_studio.help.arrows"), UiMessages.text("editor.sprite_studio.help.cursor")));
        hints.add(new Hint(null, "Enter", UiMessages.text("editor.sprite_studio.help.draw")));
        hints.add(new Hint(null, "Tab", UiMessages.text("editor.sprite_studio.help.panel")));
        hints.add(new Hint(null, "Esc", UiMessages.text("editor.sprite_studio.help.back")));
        return hints;
    }

    private List<Hint> padHints() {
        if (hud.ground() != null) return List.of(new Hint(Glyph.DPAD, "", UiMessages.text("editor.sprite_studio.help.cursor")),
                new Hint(Glyph.SOUTH, "", UiMessages.text("editor.sprite_studio.help.hold_draw")),
                new Hint(Glyph.NORTH, "", wheel().isEmpty() ? UiMessages.text("editor.sprite_studio.ground.pieces") : UiMessages.text("editor.sprite_studio.help.wheel_tools")),
                new Hint(Glyph.WEST, "", hud.command("edit.undo").label()),
                new Hint(null, "R3", hud.command("edit.redo").label()),
                new Hint(Glyph.BUMPERS, "", wheel().isEmpty() ? UiMessages.text("editor.sprite_studio.ground.next_piece") : UiMessages.text("editor.sprite_studio.help.color")),
                new Hint(Glyph.LT, "", hud.command("ground.picture").label()),
                new Hint(Glyph.RT, "", hud.command("ground.shape").label()),
                new Hint(null, "L3", UiMessages.text("editor.sprite_studio.help.panel")),
                new Hint(null, "RS", UiMessages.text("editor.sprite_studio.help.zoom")),
                new Hint(Glyph.MENU, "", UiMessages.text("editor.sprite_studio.help.menu")),
                new Hint(Glyph.VIEW, "", hud.command("view.help").label()),
                new Hint(Glyph.EAST, "", UiMessages.text("editor.sprite_studio.help.back")));
        return List.of(new Hint(Glyph.DPAD, "", UiMessages.text("editor.sprite_studio.help.cursor")),
                new Hint(Glyph.SOUTH, "", UiMessages.text("editor.sprite_studio.help.hold_draw")),
                new Hint(Glyph.NORTH, "", UiMessages.text("editor.sprite_studio.help.wheel_tools")),
                new Hint(Glyph.WEST, "", hud.command("edit.undo").label()),
                new Hint(null, "R3", hud.command("edit.redo").label()),
                new Hint(Glyph.BUMPERS, "", UiMessages.text("editor.sprite_studio.help.color")),
                new Hint(Glyph.LT, "", hud.command("frame.previous").label()),
                new Hint(Glyph.RT, "", hud.command("frame.next").label()),
                new Hint(null, "L3", UiMessages.text("editor.sprite_studio.help.panel")),
                new Hint(null, "RS", UiMessages.text("editor.sprite_studio.help.zoom")),
                new Hint(Glyph.MENU, "", UiMessages.text("editor.sprite_studio.help.menu")),
                new Hint(Glyph.VIEW, "", hud.command("view.help").label()),
                new Hint(Glyph.EAST, "", UiMessages.text("editor.sprite_studio.help.back")));
    }

    // ------------------------------------------------------------------ tool wheel

    /** The tools on the wheel; a look keeps the game's own touch area. */
    List<Tool> wheel() { return java.util.Arrays.stream(WHEEL).filter(tool -> hud.offered("tool." + tool.name().toLowerCase(java.util.Locale.ROOT))).toList(); }

    private void wheel(Rect all) {
        ui.widgets.clear();
        ui.rect(all.x(), all.y(), all.w(), all.h(), BACKDROP, .6f);
        ui.add("page.shade", all).run(hud::back).pointerOnly();
        float radius = compact ? 62 : 84, size = compact ? 26 : 34, cx = all.w() / 2, cy = all.h() / 2;
        Tool chosen = hud.canvas().tool();
        List<Tool> tools = wheel();
        for (int i = 0; i < tools.size(); i++) {
            Tool tool = tools.get(i);
            double angle = -Math.PI / 2 + i * 2 * Math.PI / tools.size();
            String id = "wheel." + tool;
            var spot = new Rect(Math.round(cx + radius * Math.cos(angle) - size / 2), Math.round(cy + radius * Math.sin(angle) - size / 2), size, size);
            boolean hot = ui.hot(id);
            ui.panel(spot, hot ? ACCENT_DARK : PANEL_RAISED);
            if (tool == chosen) ui.frame(spot, ACCENT, 1);
            ui.icon(Icon.valueOf(tool.name()), ui.snap(spot.x() + (size - 24) / 2), ui.snap(spot.y() + (size - 24) / 2), 24, 1);
            if (hot) ui.focusFrame(spot);
            ui.add(id, spot).run(() -> { hud.tool(tool); hud.back(); });
            if (hot) chosen = tool;
        }
        String name = SpriteStudioText.tool(chosen);
        float w = 2 * (radius - size / 2) - 10;
        int rows = SpriteStudioUi.rows(name, w);
        float height = rows * (SpriteStudioUi.line() + 2);
        ui.panel(new Rect(Math.round(cx - w / 2) - 4, Math.round(cy - height / 2) - 6, w + 8, height + 10), PANEL);
        ui.wrappedCentred(name, Math.round(cx - w / 2), Math.round(cy - height / 2), w, TEXT);
    }
}

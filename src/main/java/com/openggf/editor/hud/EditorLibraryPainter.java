package com.openggf.editor.hud;

import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.canvas.CanvasText;
import com.openggf.editor.hud.EditorHud.Glyph;
import com.openggf.editor.hud.EditorHud.LibraryKind;
import com.openggf.editor.hud.EditorHud.Modal;
import com.openggf.editor.hud.EditorHudCanvas.Size;
import com.openggf.editor.hud.EditorHudLayout.Rect;
import com.openggf.editor.render.EditorObjectPreviewCache;
import com.openggf.editor.stamp.Stamp;
import com.openggf.game.MenuStyle;
import com.openggf.i18n.UiMessages;
import com.openggf.level.MutableLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.openggf.editor.hud.EditorHudTheme.*;

/** Draws the library sheet: blocks, objects or stamps as pictures, with the highlighted one large beside them. */
final class EditorLibraryPainter implements AutoCloseable {
    private static final float CHIP = 13, CHIP_GAP = 3;
    /** Sheets narrower than this have no room for the highlighted thing beside the pictures. */
    private static final float NARROW = 400;

    private final EditorHudPainter painter;
    private final EditorObjectPreviewCache objectArt;
    private final EditorTileAtlas atlas;
    private final EditorStampPictures stamps = new EditorStampPictures();
    // What the offered object list was made from.
    private EditorStockObjectPalette offeredPalette;
    private int offeredArt = -1;
    private boolean offeredInternal;

    EditorLibraryPainter(EditorHudPainter painter, EditorObjectPreviewCache objectArt, EditorTileAtlas atlas) {
        this.painter = painter;
        this.objectArt = objectArt;
        this.atlas = atlas;
    }

    /** Tells the library which objects can be shown and placed here, whenever that may have changed. */
    void refresh(EditorHud hud, MutableLevel level) {
        stamps.refresh(level, atlas.artVersion() * 31 + objectArt.generation());
        LevelEditorController controller = hud.controller();
        var palette = controller.objectPaletteOrNull();
        if (palette == null || palette == offeredPalette && objectArt.generation() == offeredArt
                && hud.library.showInternalObjects == offeredInternal && hud.library.seeded()) return;
        offeredPalette = palette;
        offeredArt = objectArt.generation();
        offeredInternal = hud.library.showInternalObjects;
        var indices = new ArrayList<Integer>();
        var entries = palette.entries();
        for (int i = 0; i < entries.size(); i++) if (offeredInternal && (entries.get(i).objectKey() != null || controller.works(entries.get(i).stockObjectId()))
                || controller.isPlaceableObject(entries.get(i))
                && (entries.get(i).objectKey() != null || objectArt.available(entries.get(i)))) indices.add(i);
        hud.setObjectLibrary(indices);
    }

    void draw(EditorHudCanvas c, EditorHudLayout layout, EditorHud hud) {
        EditorHudPainter.dim(c, layout, .6f);
        EditorLibrary library = hud.library;
        Rect sheet = layout.sheet();
        c.panel(sheet.x(), sheet.y(), sheet.w(), sheet.h(), PANEL, .99f);
        painter.hit(sheet, sheet, Modal.LIBRARY, EditorHud.HIT_SHEET, 0);
        // A narrow window gives the whole width to the pictures; the prompts still say what can be done with them.
        boolean beside = sheet.w() >= NARROW;
        float detailW = beside ? Math.min(170, sheet.w() * .3f) : 84;
        Rect search = new Rect(sheet.right() - detailW - 10, sheet.y() + 9, detailW, 15);
        titles(c, sheet, search.x() - 8, hud);
        search(c, search, hud);
        float y = chips(c, sheet, beside ? search.x() - 8 : sheet.right() + 8, hud) + 5;
        Rect detail = new Rect(search.x(), sheet.y() + 30, detailW, sheet.bottom() - sheet.y() - 40);
        Rect grid = new Rect(sheet.x() + 10, y, (beside ? detail.x() - 6 : sheet.right()) - sheet.x() - 20, sheet.bottom() - 10 - y);
        if (library.count() == 0) {
            var lines = MenuStyle.wrap(library.empty(hud.controllerPrompts), (int) Math.min(340, sheet.w() - 40), Size.BODY.scale);
            int pitch = Math.max(14, EditorHudCanvas.lineHeight(Size.BODY));
            float ty = grid.y() + (grid.h() - lines.size() * pitch) / 2 - 12;
            for (String line : lines) {
                c.text(line, sheet.x() + (sheet.w() - EditorHudCanvas.textWidth(line, Size.BODY)) / 2, ty, Size.BODY, TEXT_DIM, 1);
                ty += pitch;
            }
            return;
        }
        grid(c, grid, hud);
        if (beside) detail(c, detail, hud);
    }

    // ------------------------------------------------------------------ head

    /** The kinds of thing, as large words; the current one is bright and underlined. */
    private void titles(EditorHudCanvas c, Rect sheet, float right, EditorHud hud) {
        var kinds = hud.library.kinds();
        boolean several = kinds.size() > 1;
        float x = sheet.x() + 12, centre = sheet.y() + 16, room = right - x, gap = 16;
        Size size = EditorHudCanvas.headingSize();
        if (titlesWidth(kinds, hud, Size.LARGE, gap) > room) size = Size.BODY;
        if (titlesWidth(kinds, hud, size, gap) > room) { size = Size.SMALL; gap = 7; }
        if (several && hud.controllerPrompts) x += EditorHudPainter.glyph(c, Glyph.LT, x, centre, hud) + 7;
        for (int i = 0; i < kinds.size(); i++) {
            boolean current = kinds.get(i) == hud.library.kind;
            float from = x;
            if (several && !hud.controllerPrompts) x += EditorHudPainter.keycap(c, Integer.toString(i + 1), x, centre) + 5;
            String title = EditorLibrary.title(kinds.get(i));
            float w = EditorHudCanvas.textWidth(title, size);
            c.middleText(title, x, centre + (size == Size.LARGE ? 2 : 0), size, current ? TEXT : TEXT_DIM, 1);
            if (current && several) c.rect(x, centre + 9 + Math.min(3, EditorHudCanvas.extraLine(size)), w, 2, GOLD, 1);
            if (several) painter.hit(new Rect(from, sheet.y() + 4, x + w - from + 6, 24), sheet, Modal.LIBRARY, EditorHud.HIT_KIND, i);
            x += w + gap;
        }
        if (several && hud.controllerPrompts) EditorHudPainter.glyph(c, Glyph.RT, x - Math.min(7, gap - 2), centre, hud);
    }

    private static float titlesWidth(List<LibraryKind> kinds, EditorHud hud, Size size, float gap) {
        boolean several = kinds.size() > 1;
        float width = !several ? 0 : hud.controllerPrompts ? 50 : 0;
        for (LibraryKind kind : kinds) width += EditorHudCanvas.textWidth(EditorLibrary.title(kind), size) + (!several ? 0 : hud.controllerPrompts ? gap : gap + 18);
        return width - (several ? gap : 0);
    }

    private void search(EditorHudCanvas c, Rect box, EditorHud hud) {
        EditorLibrary library = hud.library;
        c.rect(box.x(), box.y(), box.w(), box.h(), TILE, 1);
        c.frame(box.x(), box.y(), box.w(), box.h(), 1, library.typing ? GOLD : LINE, 1);
        float x = box.x() + 4, centre = box.y() + box.h() / 2;
        if (!library.typing) x += (hud.controllerPrompts ? EditorHudPainter.glyph(c, Glyph.MENU, x, centre, hud) : EditorHudPainter.keycap(c, "F", x, centre)) + 5;
        boolean blank = library.query.isEmpty();
        String text = blank ? library.typing ? "" : UiMessages.text(named(library.kind) ? "editor.canvas.library.find_by_name" : "editor.canvas.library.find_by_number") : library.query;
        float room = box.right() - x - 6;
        // The end of a long word is what is being typed.
        while (!blank && !text.isEmpty() && EditorHudCanvas.textWidth(text, Size.SMALL) > room) text = text.substring(text.offsetByCodePoints(0, 1));
        // A box too narrow for the hint shows it in parts.
        if (blank) text = MenuStyle.pageText(text, (int) room, Size.SMALL.scale, (int) hud.tick);
        c.middleText(EditorHudCanvas.fit(text, room, Size.SMALL), x, centre, Size.SMALL, blank ? TEXT_DIM : TEXT, 1);
        if (library.typing && hud.tick % 40 < 26) c.rect(x + EditorHudCanvas.textWidth(text, Size.SMALL) + 1, centre - 5, 1, 10, GOLD, 1);
        painter.hit(box, box, Modal.LIBRARY, EditorHud.HIT_SEARCH, 0);
    }

    /** The pages of a kind, in as many rows as they need; returns where they end. */
    private float chips(EditorHudCanvas c, Rect sheet, float right, EditorHud hud) {
        EditorLibrary library = hud.library;
        float left = sheet.x() + 12, y = sheet.y() + 32, height = Math.max(CHIP, EditorHudCanvas.lineHeight(Size.SMALL) + 1);
        if (library.filters.size() < 2) return y - 2;
        boolean pad = hud.controllerPrompts;
        float x = left;
        x += (pad ? EditorHudPainter.glyph(c, Glyph.LB, x, y + height / 2, hud) : EditorHudPainter.keycap(c, "[", x, y + height / 2)) + 4;
        for (int i = 0; i < library.filters.size(); i++) {
            var filter = library.filters.get(i);
            boolean current = filter == library.filter && library.query.isEmpty();
            String text = library.label(filter);
            float w = EditorHudCanvas.textWidth(text, Size.SMALL) + 10;
            if (x + w > right - 26 && x > left) { x = left; y += height + CHIP_GAP; }
            c.pill(x, y, w, height, current ? ACCENT : PANEL_RAISED, 1);
            c.middleText(text, x + 5, y + 7 + (int) (height - CHIP) / 2, Size.SMALL, current ? 0xFFFFFF : TEXT_DIM, 1);
            painter.hit(new Rect(x, y, w, height), sheet, Modal.LIBRARY, EditorHud.HIT_FILTER, i);
            x += w + CHIP_GAP;
        }
        if (pad) EditorHudPainter.glyph(c, Glyph.RB, x + 1, y + height / 2, hud);
        else EditorHudPainter.keycap(c, "]", x + 1, y + height / 2);
        return y + height;
    }

    // ------------------------------------------------------------------ pictures

    private void grid(EditorHudCanvas c, Rect grid, EditorHud hud) {
        EditorLibrary library = hud.library;
        float cellW = switch (library.kind) {
            case BLOCK -> 52;
            case CHUNK -> 40;
            case PATTERN -> 32;
            default -> 92;
        };
        float cellH = named(library.kind) ? 59 + nameBand() : cellW;
        int count = library.count(), columns = Math.max(1, (int) (grid.w() / cellW)), rows = Math.max(1, (int) (grid.h() / cellH));
        library.columns = columns;
        library.visibleRows = rows;
        int totalRows = (count + columns - 1) / columns, cursorRow = hud.libraryCursor / columns;
        float target = library.scroll;
        if (cursorRow < target + 1) target = cursorRow - 1;
        if (cursorRow > target + rows - 2) target = cursorRow - rows + 2;
        if (rows < 3) target = cursorRow - (rows - 1) / 2f;
        target = Math.max(0, Math.min(Math.max(0, totalRows - grid.h() / cellH), target));
        library.scroll += (target - library.scroll) * .35f;
        if (Math.abs(target - library.scroll) < .01f) library.scroll = target;
        float offsetX = grid.x() + (grid.w() - columns * cellW) / 2f;
        int[] bar = hud.hotbar.slots(library.kind);
        c.clip(grid);
        int lastRow = Math.min(totalRows - 1, (int) Math.ceil(library.scroll + grid.h() / cellH));
        for (int index = Math.max(0, (int) library.scroll) * columns; index < Math.min(count, (lastRow + 1) * columns); index++) {
            if (index == hud.libraryCursor) continue;
            float x = offsetX + index % columns * cellW, y = grid.y() + (index / columns - library.scroll) * cellH;
            tile(c, hud, library.value(index), x + 2, y + 2, cellW - 4, cellH - 4, bar);
            painter.hit(new Rect(x, y, cellW, cellH), grid, Modal.LIBRARY, EditorHud.HIT_LIBRARY, index);
        }
        c.unclip();
        float x = offsetX + hud.libraryCursor % columns * cellW, y = grid.y() + (cursorRow - library.scroll) * cellH, grow = 3;
        c.clip(grid.inset(-4));
        c.rect(x - grow + 3, y - grow + 4, cellW + 2 * grow - 4, cellH + 2 * grow - 4, SHADOW, .5f);
        tile(c, hud, library.value(hud.libraryCursor), x - grow + 2, y - grow + 2, cellW + 2 * grow - 4, cellH + 2 * grow - 4, bar);
        c.frame(x - grow, y - grow, cellW + 2 * grow, cellH + 2 * grow, 2, GOLD, .75f + .25f * (float) Math.sin(hud.tick * .12));
        Rect card = new Rect(x, y, cellW, cellH);
        painter.hit(card, grid, Modal.LIBRARY, EditorHud.HIT_LIBRARY, hud.libraryCursor);
        if (hud.over(card)) badges(c, card, grid, hud);
        c.unclip();
        float shown = grid.h() / cellH;
        if (totalRows > shown) {
            float trackX = grid.right() + 6, thumbH = Math.max(12, grid.h() * shown / totalRows);
            c.rect(trackX, grid.y(), 3, grid.h(), LINE, .6f);
            c.rect(trackX, grid.y() + (grid.h() - thumbH) * library.scroll / (totalRows - shown), 3, thumbH, ACCENT, 1);
        }
    }

    /** What else a mouse can do with the picture under it, on the picture: the way to a button elsewhere leads over others. */
    private void badges(EditorHudCanvas c, Rect card, Rect grid, EditorHud hud) {
        EditorLibrary library = hud.library;
        int value = library.selected();
        if (value == EditorLibrary.DRAW_NEW) return;
        boolean stamp = library.ownStamp(value);
        float x = card.right() + 1;
        if (stamp) x = badge(c, x, card.y() - 1, grid, hud, EditorHud.HIT_DELETE);
        if (library.keepsFavourites()) x = badge(c, x, card.y() - 1, grid, hud, EditorHud.HIT_FAVOURITE);
        if (stamp || library.drawing() != null) badge(c, x, card.y() - 1, grid, hud, stamp ? EditorHud.HIT_RENAME : EditorHud.HIT_EDIT);
    }

    private float badge(EditorHudCanvas c, float right, float y, Rect grid, EditorHud hud, int kind) {
        Rect area = new Rect(right - BADGE, y, BADGE, BADGE);
        boolean lit = hud.over(area);
        c.rect(area.x(), area.y(), BADGE, BADGE, lit ? ACCENT : PANEL, 1);
        c.frame(area.x(), area.y(), BADGE, BADGE, 1, LINE, 1);
        int color = lit ? 0xFFFFFF : TEXT;
        if (kind == EditorHud.HIT_FAVOURITE) EditorObjectIcons.star(c, area.x() + 5, area.y() + 5, hud.library.favourite(hud.library.selected()) ? GOLD : color);
        else if (kind == EditorHud.HIT_DELETE) EditorObjectIcons.bin(c, area.x(), area.y(), BADGE, color);
        else EditorObjectIcons.pencil(c, area.x(), area.y(), BADGE, BADGE, color);
        painter.hit(area, grid.inset(-4), Modal.LIBRARY, kind, 0);
        return area.x() + 1;
    }

    private static final int BADGE = 17;

    private static int linePitch() { return Math.max(10, EditorHudCanvas.lineHeight(Size.SMALL)); }

    /** Room for two lines of name under a picture. */
    private static int nameBand() { return 2 * linePitch() + 3; }

    private static boolean named(LibraryKind kind) { return kind == LibraryKind.OBJECT || kind == LibraryKind.STAMP; }

    private void tile(EditorHudCanvas c, EditorHud hud, int value, float x, float y, float w, float h, int[] bar) {
        LibraryKind kind = hud.library.kind;
        c.rect(x, y, w, h, TILE, 1);
        if (named(kind)) {
            int band = nameBand(), pitch = linePitch();
            picture(c, hud, value, x + 3, y + 3, w - 6, h - band - 5);
            c.rect(x, y + h - band, w, band, PANEL_RAISED, .9f);
            String name = name(hud, value);
            List<String> lines = MenuStyle.wrap(name, (int) w - 6, Size.SMALL.scale);
            float centre = lines.size() == 1 ? y + h - band / 2f : y + h - (band + 1) / 2 - pitch / 2f;
            for (int i = 0; i < Math.min(2, lines.size()); i++) {
                String line = i == 1 && lines.size() > 2 ? EditorHudCanvas.fit(String.join(" ", lines.subList(1, lines.size())), w - 6, Size.SMALL) : lines.get(i);
                c.middleText(line, x + (w - EditorHudCanvas.textWidth(line, Size.SMALL)) / 2, centre + i * pitch, Size.SMALL, TEXT, 1);
            }
        } else {
            painter.thumbnail(c, kind, value, x + 1, y + 1, w - 2, hud.controller());
            String label = EditorHudPainter.hex(value);
            c.rect(x, y + h - 9, EditorHudCanvas.textWidth(label, Size.SMALL) + 3, 9, SHADOW, .6f);
            c.cellText(label, x + 1, y + h - 8, Size.SMALL, TEXT, 1);
        }
        c.frame(x, y, w, h, 1, LINE, .8f);
        if (hud.library.favourite(value)) EditorObjectIcons.star(c, x + w - 10, y + 3, GOLD);
        for (int slot : bar) if (slot == value) c.rect(x + 3, y + 3, 4, 4, ACCENT, 1);
    }

    private void picture(EditorHudCanvas c, EditorHud hud, int value, float x, float y, float w, float h) {
        if (value == EditorLibrary.DRAW_NEW) { EditorObjectIcons.pencil(c, x, y, w, h, GOLD); return; }
        String own = hud.library.ownSprite(value);
        var moving = own == null ? null : objectArt.sprite(own, hud.tick);
        if (moving != null) { EditorHudPainter.fitted(c, moving, x, y, w, h); return; }
        if (hud.library.kind != LibraryKind.STAMP) { painter.objectPicture(c, value, x, y, w, h, hud.controller()); return; }
        Stamp stamp = hud.library.stamp(value);
        if (stamp != null) stamps.draw(c, stamp, objectArt, x, y, w, h);
    }

    private static String name(EditorHud hud, int value) {
        if (value == EditorLibrary.DRAW_NEW) return UiMessages.text("editor.canvas.library.draw_new");
        if (hud.library.kind != LibraryKind.STAMP) return EditorHudPainter.entryName(hud.library.kind, value, hud.controller());
        Stamp stamp = hud.library.stamp(value);
        return stamp == null ? "" : stamp.name();
    }

    // ------------------------------------------------------------------ the highlighted one

    private void detail(EditorHudCanvas c, Rect detail, EditorHud hud) {
        c.rect(detail.x(), detail.y(), detail.w(), detail.h(), PANEL_RAISED, 1);
        EditorLibrary library = hud.library;
        int value = library.selected();
        float side = Math.min(detail.w() - 20, Math.min(132, detail.h() - 90)), px = detail.x() + (detail.w() - side) / 2f, py = detail.y() + 10;
        c.rect(px - 2, py - 2, side + 4, side + 4, SHADOW, .7f);
        c.rect(px, py, side, side, TILE, 1);
        if (named(library.kind)) picture(c, hud, value, px + 4, py + 4, side - 8, side - 8);
        else painter.thumbnail(c, library.kind, value, px, py, side, hud.controller());
        float x = detail.x() + 10, y = py + side + 10, w = detail.w() - 20;
        var name = MenuStyle.wrap(name(hud, value), (int) w, Size.BODY.scale);
        for (String line : name.subList(0, Math.min(3, name.size()))) {
            c.text(line, x, y, Size.BODY, TEXT, 1);
            y += Math.max(13, EditorHudCanvas.lineHeight(Size.BODY));
        }
        y += 2;
        for (String text : facts(hud, value)) for (String line : MenuStyle.wrap(text, (int) w, Size.SMALL.scale)) {
            c.text(line, x, y, Size.SMALL, TEXT_DIM, 1);
            y += Math.max(11, EditorHudCanvas.lineHeight(Size.SMALL));
        }
        if (!library.keepsFavourites() || value == EditorLibrary.DRAW_NEW) return;
        float row = detail.bottom() - 18;
        String drawing = library.drawing();
        if (drawing != null) {
            float top = row - 24;
            if (y <= top) edit(c, new Rect(x, top, w, 17), detail, drawing, hud);
        }
        if (y > row) return;
        boolean favourite = library.favourite(value);
        c.rect(x, row - 4, w, 1, LINE, 1);
        EditorObjectIcons.star(c, x, row + 3, favourite ? GOLD : TEXT_FAINT);
        String keep = UiMessages.text(favourite ? "editor.canvas.library.is_favourite" : "editor.canvas.library.make_favourite");
        c.middleText(EditorHudCanvas.fit(keep, w - 12, Size.SMALL), x + 12, row + 7, Size.SMALL, favourite ? TEXT : TEXT_DIM, 1);
        painter.hit(new Rect(x, row - 2, w, 16), detail, Modal.LIBRARY, EditorHud.HIT_FAVOURITE, 0);
    }

    /** Opens the drawing itself. */
    private void edit(EditorHudCanvas c, Rect button, Rect detail, String text, EditorHud hud) {
        c.pill(button.x(), button.y(), button.w(), button.h(), ACCENT, 1);
        float cap = hud.controllerPrompts ? 12 : 11, room = button.w() - cap - 16;
        Size size = EditorHudCanvas.textWidth(text, Size.BODY) > room ? Size.SMALL : Size.BODY;
        float width = Math.min(room, EditorHudCanvas.textWidth(text, size));
        float x = button.x() + (button.w() - width - cap - 5) / 2, centre = button.y() + button.h() / 2;
        x += (hud.controllerPrompts ? EditorHudPainter.glyph(c, Glyph.WEST, x, centre, hud) : EditorHudPainter.keycap(c, "E", x, centre)) + 5;
        c.middleText(EditorHudCanvas.fit(text, room, size), x, centre, size, 0xFFFFFF, 1);
        painter.hit(button, detail, Modal.LIBRARY, EditorHud.HIT_EDIT, 0);
    }

    private static List<String> facts(EditorHud hud, int value) {
        EditorLibrary library = hud.library;
        if (value == EditorLibrary.DRAW_NEW) return List.of(UiMessages.text("editor.canvas.library.draw_new_about"));
        if (library.kind == LibraryKind.STAMP) {
            Stamp stamp = library.stamp(value);
            if (stamp == null) return List.of();
            var facts = new ArrayList<String>();
            if (stamp.area() != null) facts.add(UiMessages.text("editor.canvas.library.stamp_blocks",
                    Map.of("width", CanvasText.number(stamp.area().width()), "height", CanvasText.number(stamp.area().height()))));
            int act = hud.controller().shelf().act(stamp);
            if (act > 0) facts.addFirst(UiMessages.text("editor.ground.library.ready_made_from", Map.of("act", act)));
            if (stamp.placements() > 0) facts.add(UiMessages.text("editor.canvas.library.stamp_things", Map.of("count", stamp.placements())));
            return facts;
        }
        var facts = new ArrayList<String>();
        var entry = library.kind == LibraryKind.OBJECT ? hud.controller().objectPalette().entries().get(value) : null;
        String purpose = entry == null || entry.creationId() != null ? null : purpose(entry.objectKey());
        if (purpose != null) facts.add(purpose);
        int uses = library.uses(value);
        facts.add(uses == 0 ? UiMessages.text("editor.editor_hud_painter.not_used_yet_4jkl3m")
                : uses == 1 ? UiMessages.text("editor.editor_hud_painter.used_time_1vwvg2v", Map.of("value0", "1"))
                : UiMessages.text("editor.editor_hud_painter.used_times_19et99o", Map.of("value0", String.valueOf(uses))));
        if (entry != null && purpose == null && entry.creationId() == null) facts.add(entry.stockObjectId() == null ? entry.objectKey()
                : UiMessages.text("editor.canvas.library.object_number", Map.of("number", "$%02X".formatted(entry.stockObjectId()))));
        int[] bar = hud.hotbar.slots(library.kind);
        int slot = -1;
        for (int i = 0; i < bar.length; i++) if (bar[i] == value) slot = i;
        facts.add(slot >= 0 ? UiMessages.text("editor.editor_hud_painter.on_the_hotbar_slot_pl4grf", Map.of("value0", String.valueOf((slot + 1) % 10)))
                : UiMessages.text("editor.editor_hud_painter.replaces_the_highlighted_slot_1jctwnv"));
        return facts;
    }

    /** What the objects OpenGGF adds to every game do; null for anything else. */
    private static String purpose(String key) {
        return switch (key) {
            case "openggf:camera-zone" -> UiMessages.text("editor.canvas.library.camera_area");
            case "openggf:music-zone" -> UiMessages.text("editor.canvas.library.music_area");
            case "openggf:warp" -> UiMessages.text("editor.canvas.library.warp_area");
            case "openggf:stageplay-trigger" -> UiMessages.text("editor.canvas.library.stageplay_area");
            case "openggf:authored-goal" -> UiMessages.text("editor.canvas.library.goal_about");
            case null, default -> null;
        };
    }

    @Override public void close() { stamps.close(); }
}

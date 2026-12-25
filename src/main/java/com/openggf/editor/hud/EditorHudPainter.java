package com.openggf.editor.hud;

import com.openggf.i18n.UiMessages;
import com.openggf.editor.EditorLabels;
import java.util.Map;



import com.openggf.control.ControllerPromptStyle;
import com.openggf.editor.EditorHierarchyDepth;
import com.openggf.editor.EditorSpawnEditMode;
import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.hud.EditorHud.Glyph;
import com.openggf.editor.hud.EditorHud.Hit;
import com.openggf.editor.hud.EditorHud.LibraryKind;
import com.openggf.editor.hud.EditorHud.Modal;
import com.openggf.editor.hud.EditorHudCanvas.Size;
import com.openggf.editor.hud.EditorHudLayout.Rect;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.ChunkDesc;
import com.openggf.level.MutableLevel;
import com.openggf.level.PatternDesc;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.openggf.editor.hud.EditorHudTheme.*;
import com.openggf.editor.canvas.RingTool;

/** Draws the editor HUD for one frame and records pointer targets for the next update. */
final class EditorHudPainter implements AutoCloseable {
    private static final int SLOT = 40;
    private static final int SLOT_GAP = 4;
    /** Field-sheet row pitch: the light 8-unit face centred in a 16-unit selection band. */
    static final int SHEET_ROW = 18;
    static final float MENU_MIN_WIDTH = 240;
    static final float MENU_CAP_GAP = 16;
    static final float MENU_SCROLL_LANE = 6;
    private final EditorTileAtlas atlas = new EditorTileAtlas();
    /** The map pages last drawn; their pictures go with this painter. */
    private EditorOverview overview;
    private final EditorTileAtlas ghostAtlas = new EditorTileAtlas();
    private final com.openggf.editor.render.EditorObjectPreviewCache objectArt = new com.openggf.editor.render.EditorObjectPreviewCache();
    private List<Hit> hits;
    // Free span of the top bar between the breadcrumb and the chips, for status messages.
    private float topBarFreeLeft;
    private float topBarFreeRight;
    private final EditorLibraryPainter library = new EditorLibraryPainter(this, objectArt, atlas);
    private Rect topBarMenuRect;
    private Rect topBarUnsavedRect;
    private Rect hotbarRect;

    void draw(EditorHudCanvas c, EditorHudLayout layout, EditorHud hud) {
        hits = new ArrayList<>();
        LevelEditorController controller = hud.controller();
        MutableLevel level = controller.currentLevel();
        if (hud.contentChanged) {
            atlas.requestCheck();
            hud.contentChanged = false;
        }
        Integer patternRaw = controller.selectedPatternRaw();
        atlas.refresh(level, patternRaw == null ? 0 : (patternRaw >>> 13) & 3);
        objectArt.refresh(level, controller.objectPaletteOrNull());
        objectArt.lend(controller.placingStamp() == null ? null : controller.placingStamp().sprites());
        library.refresh(hud, level);
        boolean overLevel = layout.overLevel();
        if (overLevel) outsideLevel(c, layout, controller, level);
        else if (layout.workbenchCoversGame()) mat(c, 0, 0, layout.width(), layout.height());
        else {
            backdrop(c, layout);
            canvasFrame(c, layout.game(), hud.tick);
        }
        if (layout.workbench() == null) {
            placements(c, layout, controller);
            playtestTrailAndFlash(c, layout, controller);
        }
        if (layout.workbench() == null && level != null && hud.modal != Modal.MENU) worldCursor(c, layout, controller, level, hud.tick);
        if (level != null && layout.workbench() == null) region(c, layout, controller, level);
        if (!layout.bare()) topBar(c, layout, hud);
        else offerBars(c, layout, hud);
        hud.roomy = layout.width() >= EditorOverview.ROOMY;
        if (overview != hud.overview && overview != null) overview.close();
        overview = hud.overview;
        // The tour's cards point at the same corner.
        if (overLevel && !layout.bare() && level != null && (controller.projects() == null || !controller.projects().tour().isActive()))
            hud.overview.drawCorner(c, layout, hits);
        if (layout.workbench() != null && level != null) {
            if (!layout.workbenchCoversGame()) highlightEditedBlock(c, layout, controller, level);
            workbench(c, layout.workbench(), hud, controller, level);
        }
        if (!layout.bare()) dock(c, layout, hud, controller, level);
        if (layout.workbench() != null) toast(c, layout, hud);
        else if (level != null) helpLine(c, layout, hud);
        if (!layout.bare()) promptBar(c, layout, hud);
        boolean rtl = com.openggf.editor.welcome.WelcomeChrome.isRtl();
        var tourAnchors = new com.openggf.editor.welcome.EditorWelcomeOverlayPainter.TargetAnchors(
                layout.game(), hotbarRect != null ? hotbarRect : layout.dock(),
                topBarMenuRect != null ? topBarMenuRect : layout.topBar(),
                layout.promptBar(), topBarUnsavedRect != null ? topBarUnsavedRect : layout.topBar(), rtl);
        hud.celebrationRect = null;
        if (controller.projects() != null) {
            controller.projects().tour().tickCelebration();
            if (hud.modal == Modal.NONE) {
                hud.celebrationRect = com.openggf.editor.welcome.EditorWelcomeOverlayPainter.drawFirstClearCelebration(
                        port(c), layout, controller.projects().tour(), hud.tick);
            }
        }
        // With the bars away there is nothing for a tour step to point at; it is back when they are.
        hud.tourButtons = hud.modal == Modal.NONE && !layout.bare() && controller.projects() != null
                ? com.openggf.editor.welcome.EditorWelcomeOverlayPainter.drawGuidedTour(
                        port(c), layout, tourAnchors, controller.projects().tour(),
                        hud.controllerPrompts, ControllerPromptStyle.forName(hud.pad.deviceName()), hud.tick)
                : com.openggf.editor.welcome.EditorWelcomeOverlayPainter.TourButtons.NONE;
        switch (hud.modal) {
            case LIBRARY -> library.draw(c, layout, hud);
            case WHEEL -> wheel(c, layout, hud);
            case MENU -> menu(c, layout, hud);
            case PROPERTIES -> properties(c, layout, hud);
            case PALETTE -> palette(c, layout, hud);
            case SETTINGS -> settings(c, layout, hud);
            case OVERVIEW -> hud.overview.draw(c, layout, hits);
            case NONE -> { }
        }
        if (hud.reader.isOpen()) hud.reader.draw(c, layout);
        hud.hits = List.copyOf(hits);
    }

    // ------------------------------------------------------------------ frame

    private static void backdrop(EditorHudCanvas c, EditorHudLayout layout) {
        Rect g = layout.game();
        float w = layout.width(), h = layout.height();
        c.rect(0, 0, w, g.y(), BACKDROP, 1);
        c.rect(0, g.bottom(), w, h - g.bottom(), BACKDROP, 1);
        c.rect(0, g.y(), g.x(), g.h(), BACKDROP, 1);
        c.rect(g.right(), g.y(), w - g.right(), g.h(), BACKDROP, 1);
        // A faint dotted grid, echoing a cutting mat, keeps the empty stage from reading as a void.
        Rect stage = layout.stage();
        for (float y = stage.y() + 8; y < stage.bottom(); y += 16) {
            for (float x = stage.x() + 8; x < stage.right(); x += 16) {
                if (!g.inset(-6).contains(x, y)) c.rect(x, y, 1, 1, LINE, .55f);
            }
        }
    }

    /** The window beyond the edge of the map: the same cutting mat, never whatever the game would draw there. */
    private static void outsideLevel(EditorHudCanvas c, EditorHudLayout layout, LevelEditorController controller, MutableLevel level) {
        var editor = com.openggf.game.session.SessionManager.getCurrentEditorMode();
        if (level == null || editor == null || editor.getCamera() == null) return;
        Rect g = layout.game();
        float unit = levelUnit(layout, controller);
        int size = level.getBlockPixelSize();
        float right = g.x() + ((long) level.getMap().getWidth() * size - Short.toUnsignedInt(editor.getCamera().getXCopy())) * unit;
        float bottom = g.y() + ((long) level.getMap().getHeight() * size - editor.getCamera().getYCopy()) * unit;
        if (right < g.right()) mat(c, right, g.y(), g.right() - right, g.h());
        if (bottom < g.bottom()) mat(c, g.x(), bottom, Math.min(right, g.right()) - g.x(), g.bottom() - bottom);
    }

    private static void mat(EditorHudCanvas c, float x, float y, float w, float h) {
        c.rect(x, y, w, h, BACKDROP, 1);
        for (float dy = 8; dy < h; dy += 16) for (float dx = 8; dx < w; dx += 16) c.rect(x + dx, y + dy, 1, 1, LINE, .55f);
        c.rect(x, y, w > h ? w : 1, w > h ? 1 : h, LINE, 1);
    }

    /** HUD units one level pixel takes in the current view. */
    private static float levelUnit(EditorHudLayout layout, LevelEditorController controller) {
        return layout.gameScale() / (float) layout.uiScale() * controller.canvasView().zoom();
    }

    private static void canvasFrame(EditorHudCanvas c, Rect g, long tick) {
        c.frame(g.x() - 2, g.y() - 2, g.w() + 4, g.h() + 4, 2, SHADOW, .8f);
        c.frame(g.x() - 3, g.y() - 3, g.w() + 6, g.h() + 6, 1, LINE, 1);
        float len = 10;
        for (int corner = 0; corner < 4; corner++) {
            float x = (corner & 1) == 0 ? g.x() - 5 : g.right() + 3;
            float y = (corner & 2) == 0 ? g.y() - 5 : g.bottom() + 3;
            float hx = (corner & 1) == 0 ? x : x + 2 - len;
            float vy = (corner & 2) == 0 ? y : y + 2 - len;
            c.rect(hx, y, len, 2, ACCENT, 1);
            c.rect(x, vy, 2, len, ACCENT, 1);
        }
    }

    /** With the bars hidden, a mouse near the top of the window finds the button that brings them back. */
    private void offerBars(EditorHudCanvas c, EditorHudLayout layout, EditorHud hud) {
        hud.pointerOnLimits = false;
        if (hud.controller().reach().limited()) limits(c, 4, true, hud);
        if (!hud.pointerAtTop()) return;
        String label = UiMessages.text("editor.canvas.plate.show_bars");
        float w = plateWidth("F", label);
        live(plate(c, (layout.width() - w) / 2, w, "F", label), hud, EditorHud.Bar.SHOW_BARS);
    }

    /**
     * Says that something is hidden or locked, for as long as it is; a click brings everything back.
     * A crossed-out eye stands before the hidden kinds and a padlock before the number of locked things.
     * Returns the next free x.
     */
    private float limits(EditorHudCanvas c, float x, boolean brief, EditorHud hud) {
        var reach = hud.controller().reach();
        String hidden = brief ? "" : hiddenKinds(reach);
        float w = limitsWidth(hud, brief), h = chipHeight();
        Rect area = new Rect(x, CHIP_CENTRE - h / 2, w, h);
        boolean lit = hud.pointerOnLimits = live(area, hud, EditorHud.Bar.BRING_BACK);
        c.pill(area.x(), area.y(), area.w(), area.h(), lit ? PANEL_HIGHLIGHT : PANEL_RAISED, 1);
        float at = x + 6;
        if (!reach.hidden().isEmpty()) {
            c.mask(EditorHudGlyphs.HIDDEN, at, CHIP_CENTRE - 5.5f, GOLD, 1);
            at += EditorHudGlyphs.HIDDEN.w() + 4;
            if (!hidden.isEmpty()) {
                c.middleText(hidden, at, CHIP_CENTRE, Size.BODY, TEXT, 1);
                at += EditorHudCanvas.textWidth(hidden, Size.BODY) + 6;
            }
        }
        if (reach.lockedCount() > 0) {
            c.mask(EditorHudGlyphs.LOCKED, at, CHIP_CENTRE - 5, GOLD, 1);
            c.middleText(Integer.toString(reach.lockedCount()), at + EditorHudGlyphs.LOCKED.w() + 4, CHIP_CENTRE, Size.BODY, TEXT, 1);
        }
        return area.right() + CHIP_GAP;
    }

    private static float limitsWidth(EditorHud hud, boolean brief) {
        var reach = hud.controller().reach();
        float w = 8;
        if (!reach.hidden().isEmpty()) w += EditorHudGlyphs.HIDDEN.w() + 4 + (brief ? 0 : EditorHudCanvas.textWidth(hiddenKinds(reach), Size.BODY) + 6);
        if (reach.lockedCount() > 0) w += EditorHudGlyphs.LOCKED.w() + 4 + EditorHudCanvas.textWidth(Integer.toString(reach.lockedCount()), Size.BODY) + 4;
        return w;
    }

    private static String hiddenKinds(com.openggf.editor.canvas.EditorReach reach) {
        return tag(String.join(", ", reach.hidden().stream().map(EditorHud::name).toList()));
    }

    /** Makes a part of the top bar clickable; true while the pointer is on it. */
    private boolean live(Rect area, EditorHud hud, EditorHud.Bar part) {
        hits.add(new Hit(area, Modal.NONE, EditorHud.HIT_BAR, part.ordinal()));
        return hud.modal == Modal.NONE && hud.over(area);
    }

    private void topBar(EditorHudCanvas c, EditorHudLayout layout, EditorHud hud) {
        LevelEditorController controller = hud.controller();
        Rect bar = layout.topBar();
        c.rect(0, 0, bar.w(), bar.h(), PANEL, 1);
        c.rect(0, bar.h() - 1, bar.w(), 1, LINE, 1);
        float x = 6, chipH = chipHeight(), chipY = CHIP_CENTRE - chipH / 2;
        List<String> crumbs = new ArrayList<>();
        crumbs.add(UiMessages.text("editor.editor_hud_painter.world_1dvecy"));
        if (controller.depth() != EditorHierarchyDepth.WORLD) crumbs.add(UiMessages.text("editor.editor_hud_painter.block_qem7ee", Map.of("value0", String.valueOf(hex(controller.selection().selectedBlock())))));
        if (controller.depth() == EditorHierarchyDepth.CHUNK) crumbs.add(UiMessages.text("editor.editor_hud_painter.chunk_7hhbti", Map.of("value0", String.valueOf(hex(controller.selection().selectedChunk())))));
        for (int i = 0; i < crumbs.size(); i++) {
            boolean current = i == crumbs.size() - 1;
            String text = tag(crumbs.get(i));
            // The place on screen is the menu; the places before it lead back up.
            float lines = current ? 11 : 0, w = EditorHudCanvas.textWidth(text, Size.BODY) + 12 + lines;
            Rect crumb = new Rect(x, chipY, w, chipH);
            boolean lit = live(crumb, hud, current ? EditorHud.Bar.MENU : i == 0 ? EditorHud.Bar.WORLD : EditorHud.Bar.BLOCK);
            c.pill(x, chipY, w, chipH, current ? lit ? ACCENT_LIT : ACCENT : lit ? PANEL_HIGHLIGHT : PANEL_RAISED, 1);
            for (int line = 0; line < 3 && current; line++) c.rect(x + 6, CHIP_CENTRE - 3.5f + line * 3, 7, 1, 0xFFFFFF, 1);
            c.middleText(text, x + 6 + lines, CHIP_CENTRE, Size.BODY, current || lit ? 0xFFFFFF : TEXT_DIM, 1);
            if (current) topBarMenuRect = crumb;
            x += w + 3;
            if (!current) {
                chevron(c, x + 2, 8, TEXT_FAINT);
                x += 10;
            }
        }
        boolean modified = controller.isModified();
        Chip saved = Chip.of(modified ? UiMessages.text("editor.editor_hud_painter.unsaved_mxocq6") : UiMessages.text("editor.editor_hud_painter.saved_1bfcyv"), modified ? GOLD : GOOD, true);
        Chip layer = Chip.of(controller.activeLayer() == 0 ? UiMessages.text("editor.editor_hud_painter.fg_1q9") : UiMessages.text("editor.editor_hud_painter.bg_1mt"), TEXT, false);
        Chip zoom = Chip.of(UiMessages.text("editor.editor_hud_painter.zoom_x_1wqbs", Map.of("value0", controller.canvasView().zoomLabel())), TEXT, false);
        Chip solid = !controller.isCollisionOverlayEnabled() ? null
                : Chip.of(controller.collisionPath().name().startsWith("P") ? UiMessages.text("editor.editor_hud_painter.solid_a_1szbld8") : UiMessages.text("editor.editor_hud_painter.solid_b_1szbld9"), ACCENT, false);
        Chip mode = Chip.of(switch (controller.spawnEditMode()) {
            case OBJECTS -> UiMessages.text("editor.editor_hud_painter.objects_2z9is");
            case RINGS -> UiMessages.text("editor.editor_hud_painter.rings_1b0ieb");
            default -> UiMessages.text("editor.editor_hud_painter.terrain_3zm3o5");
        }, TEXT, false);
        // What is most worth knowing keeps its place; the rest goes, last first, when the window is too narrow for all.
        float room = bar.w() - 6 - x;
        room -= saved.width() + CHIP_GAP;
        hud.pointerOnLimits = false;
        if (controller.reach().limited()) {
            // In words when the usual chips still fit beside it, else as signs; it is never left out.
            boolean brief = room < limitsWidth(hud, false) + mode.width() + layer.width() + zoom.width() + 4 * CHIP_GAP;
            room -= limitsWidth(hud, brief) + CHIP_GAP;
            x = limits(c, x, brief, hud);
        }
        topBarFreeLeft = x + 6;
        if (room < mode.width() + CHIP_GAP) mode = null; else room -= mode.width() + CHIP_GAP;
        if (room < layer.width() + CHIP_GAP) layer = null; else room -= layer.width() + CHIP_GAP;
        if (solid != null) { if (room < solid.width() + CHIP_GAP) solid = null; else room -= solid.width() + CHIP_GAP; }
        if (room < zoom.width() + CHIP_GAP) zoom = null; else room -= zoom.width() + CHIP_GAP;
        float stageplayW = plateWidth(STAGEPLAY_KEY, UiMessages.text("editor.canvas.plate.stageplay")), routesW = plateWidth(null, UiMessages.text("editor.route_tape.hud_plate"));
        boolean stageplay = offersStageplay && room >= stageplayW + CHIP_GAP;
        if (stageplay) room -= stageplayW + CHIP_GAP;
        boolean routes = offersRoutes && room >= routesW + CHIP_GAP;
        if (routes) room -= routesW + CHIP_GAP;
        // The two buttons keep the corner whatever the chips beside them say.
        float right = bar.w() - 6;
        stageplayRect = stageplay ? plate(c, right - stageplayW, stageplayW, STAGEPLAY_KEY, UiMessages.text("editor.canvas.plate.stageplay")) : null;
        if (stageplay) right -= stageplayW + CHIP_GAP;
        routesRect = routes ? plate(c, right - routesW, routesW, null, UiMessages.text("editor.route_tape.hud_plate")) : null;
        if (routes) right -= routesW + CHIP_GAP;
        float savedRight = right;
        right = chip(c, right, saved, hud, EditorHud.Bar.SAVE);
        topBarUnsavedRect = new Rect(right + CHIP_GAP, chipY, savedRight - right - CHIP_GAP, chipH);
        right = chip(c, right, layer, hud, EditorHud.Bar.LAYER);
        right = chip(c, right, zoom, hud, EditorHud.Bar.ZOOM);
        right = chip(c, right, solid, hud, EditorHud.Bar.COLLISION);
        right = chip(c, right, mode, hud, EditorHud.Bar.MODE);
        var cursor = controller.worldCursor();
        String position = "X " + cursor.x() + "  Y " + cursor.y();
        float positionW = EditorHudCanvas.textWidth(position, Size.SMALL) + 4;
        if (positionW + 8 <= room) {
            right -= positionW;
            c.cellText(position, right, 8, Size.SMALL, TEXT_DIM, 1);
        }
        topBarFreeRight = right - 8;
    }

    private static final String STAGEPLAY_KEY = "F4";
    private boolean offersStageplay, offersRoutes;
    private Rect stageplayRect, routesRect;

    /** Which of the other workspaces the top bar has a button for. */
    void offer(boolean stageplay, boolean routes) {
        offersStageplay = stageplay;
        offersRoutes = routes;
    }

    /** Where the button to the cutscene workspace was last drawn, or null when it was not. */
    Rect stageplayPlate() { return stageplayRect; }

    Rect routesPlate() { return routesRect; }

    private static float plateWidth(String key, String label) {
        return EditorHudCanvas.textWidth(label, Size.SMALL) + 12 + (key == null ? 0 : keycapWidth(key) + 5);
    }

    private static Rect plate(EditorHudCanvas c, float x, float w, String key, String label) {
        Rect area = new Rect(x, 3, w, 16);
        c.panel(area.x(), area.y(), area.w(), area.h(), ACCENT_DARK, 1);
        c.middleText(label, x + 6, CHIP_CENTRE, Size.SMALL, TEXT, 1);
        if (key != null) keycap(c, key, area.right() - 6 - keycapWidth(key), CHIP_CENTRE);
        return area;
    }

    /** The line the top bar's chips are centred on. */
    private static final float CHIP_CENTRE = 11;

    private static float chipHeight() { return Math.clamp(EditorHudCanvas.lineHeight(Size.BODY), 14, 18); }

    private static final float CHIP_GAP = 4;

    private record Chip(String text, float width, int colour, boolean dot) {
        static Chip of(String label, int colour, boolean dot) {
            String text = tag(label);
            return new Chip(text, EditorHudCanvas.textWidth(text, Size.BODY) + 12 + (dot ? 8 : 0), colour, dot);
        }
    }

    /** Right-aligned chip ending at {@code right}, or nothing for one that was dropped; returns the next free right edge. */
    private float chip(EditorHudCanvas c, float right, Chip chip, EditorHud hud, EditorHud.Bar part) {
        if (chip == null) return right;
        float x = right - chip.width();
        Rect area = new Rect(x, CHIP_CENTRE - chipHeight() / 2, chip.width(), chipHeight());
        c.pill(area.x(), area.y(), area.w(), area.h(), live(area, hud, part) ? PANEL_HIGHLIGHT : PANEL_RAISED, 1);
        float tx = x + 6;
        if (chip.dot()) {
            c.rect(tx, 9, 4, 4, chip.colour(), 1);
            tx += 8;
        }
        c.middleText(chip.text(), tx, CHIP_CENTRE, Size.BODY, chip.dot() ? TEXT : chip.colour(), 1);
        return x - CHIP_GAP;
    }

    // ------------------------------------------------------------------ dock

    private void dock(EditorHudCanvas c, EditorHudLayout layout, EditorHud hud, LevelEditorController controller,
                      MutableLevel level) {
        Rect dock = layout.dock(), bar = layout.bar();
        if (bar != null) c.panel(bar.x(), bar.y(), bar.w(), bar.h(), PANEL, .92f);
        else {
            c.rect(0, dock.y(), dock.w(), dock.h(), PANEL, .97f);
            c.rect(0, dock.y(), dock.w(), 1, LINE, 1);
        }
        LibraryKind kind = hud.kind();
        boolean ringTools = layingRings(controller);
        int shown = ringTools ? RingTool.values().length : shownSlots(hud, layout.width());
        float barW = slotsWidth(shown);
        float x0 = bar == null ? (dock.w() - barW) / 2f : slotsX(bar, hud);
        float y0 = dock.y() + 16;
        hotbarRect = new Rect(x0, y0, barW, SLOT);
        if (ringTools) {
            ringTools(c, dock, x0, hud, controller);
            return;
        }
        if (kind == LibraryKind.NONE) {
            String text = UiMessages.text(hud.controllerPrompts
                    ? "editor.editor_hud_painter.rings_mode_south_places_a_ring_at_the_cursor_19yjmak"
                    : "editor.editor_hud_painter.rings_mode_space_places_a_ring_at_the_cursor_16d1zp");
            c.text(text, (dock.w() - EditorHudCanvas.textWidth(text, Size.SMALL)) / 2f, dock.y() + 26, Size.SMALL, TEXT_DIM, 1);
            return;
        }
        int[] slots = hud.hotbar.slots(kind);
        int selected = hud.hotbar.selected(kind);
        boolean ground = controller.groundBrush().active();
        float groundX = x0 - EditorGroundHud.room(controller, SLOT) - (hud.controllerPrompts ? BUMPER_ROOM : 0);
        if (EditorGroundHud.offered(controller) && bar != null) EditorGroundHud.button(c, new Rect(groundX, y0, SLOT, SLOT), hud, hits);
        // A narrow window shows the slots around the chosen one.
        int from = Math.max(0, Math.min(slots.length - shown, selected - shown / 2));
        for (int i = from; i < from + shown; i++) {
            if (i == selected && !ground) continue;
            float x = x0 + (i - from) * (SLOT + SLOT_GAP);
            slot(c, kind, slots[i], x, y0, SLOT, false, hud.tick, controller);
            c.rect(x + 1, y0 + SLOT - 10, 8, 9, SHADOW, .7f);
            c.cellText(Integer.toString((i + 1) % 10), x + 2, y0 + SLOT - 9, Size.SMALL, TEXT_DIM, 1);
            hits.add(new Hit(new Rect(x, y0, SLOT, SLOT), Modal.NONE, EditorHud.HIT_HOTBAR, i));
        }
        if (hud.controllerPrompts) {
            glyph(c, Glyph.LB, x0 - 31, y0 + SLOT / 2f, hud);
            glyph(c, Glyph.RB, x0 + barW + 8, y0 + SLOT / 2f, hud);
        }
        if (ground) {
            slotName(c, dock, UiMessages.text("editor.ground.name"), groundX + SLOT / 2f);
            return;
        }
        float sx = x0 + (selected - from) * (SLOT + SLOT_GAP);
        slot(c, kind, slots[selected], sx - 2, y0 - 3, SLOT + 4, true, hud.tick, controller);
        hits.add(new Hit(new Rect(sx, y0, SLOT, SLOT), Modal.NONE, EditorHud.HIT_HOTBAR, selected));
        String name = entryName(kind, slots[selected], controller);
        slotName(c, dock, name, sx + SLOT / 2f);
        // Over the level the brush is named above its slot and the help line says what the cursor is on.
        if (bar != null) return;
        // Left: what the brush is; right: what is under the cursor.
        float sideW = x0 - 44;
        if (sideW > 60) {
            float first = dock.y() + 14 - EditorHudCanvas.extraLine(Size.SMALL);
            float second = first + Math.max(11, EditorHudCanvas.lineHeight(Size.SMALL)), third = second + Math.max(14, EditorHudCanvas.lineHeight(Size.BODY));
            c.text(EditorLibrary.title(kind), 10, first, Size.SMALL, TEXT_FAINT, 1);
            c.fittedText(name, 10, second, sideW - 10, Size.BODY, TEXT, 1);
            c.fittedText(brushDetail(kind, controller), 10, third, sideW - 10, Size.SMALL, TEXT_DIM, 1);
            float rx = x0 + barW + 40;
            c.text((controller.isSpawnEditing() ? UiMessages.text("editor.editor_hud_painter.selection_hpfass") : UiMessages.text("editor.editor_hud_painter.under_cursor_8shfpa")), rx, first, Size.SMALL, TEXT_FAINT, 1);
            c.fittedText(underCursor(controller, level), rx, second, dock.w() - rx - 8, Size.BODY, TEXT, 1);
        }
    }

    /** The name of the chosen brush or tool, right above its slot. */
    private static void slotName(EditorHudCanvas c, Rect dock, String name, float centre) {
        int extra = EditorHudCanvas.extraLine(Size.SMALL);
        float w = EditorHudCanvas.textWidth(name, Size.SMALL) + 8, x = Math.max(4, Math.min(dock.w() - w - 4, centre - w / 2f));
        c.pill(x, dock.y() + 2 - extra, w, 10 + extra, GOLD, 1);
        c.middleText(name, x + 4, dock.y() + 7 - extra / 2f, Size.SMALL, 0x1A1300, 1);
    }

    private static boolean layingRings(LevelEditorController controller) {
        return controller.spawnEditMode() == EditorSpawnEditMode.RINGS && controller.depth() == EditorHierarchyDepth.WORLD;
    }

    private static float slotsWidth(int slots) { return slots * SLOT + (slots - 1) * SLOT_GAP; }

    /** Room for a bumper button at each end of the bar. */
    private static final float BUMPER_ROOM = 34;

    private static float slotsX(Rect bar, EditorHud hud) {
        return bar.x() + EditorHudLayout.BAR_PAD + EditorGroundHud.room(hud.controller(), SLOT) + (hud.controllerPrompts ? BUMPER_ROOM : 0);
    }

    /** How many slots of the hotbar fit across a window. */
    private static int shownSlots(EditorHud hud, float window) {
        float room = window - 8 - 2 * EditorHudLayout.BAR_PAD - EditorGroundHud.room(hud.controller(), SLOT) - (hud.controllerPrompts ? 2 * BUMPER_ROOM : 0);
        return Math.max(1, Math.min(EditorHudHotbar.SLOTS, (int) ((room + SLOT_GAP) / (SLOT + SLOT_GAP))));
    }

    /** How wide the floating hotbar is right now in a window {@code window} units wide. */
    static float barWidth(EditorHud hud, float window) {
        var controller = hud.controller();
        boolean rings = layingRings(controller);
        float width = slotsWidth(rings ? RingTool.values().length : shownSlots(hud, window)) + 2 * EditorHudLayout.BAR_PAD + EditorGroundHud.room(controller, SLOT);
        if (hud.controllerPrompts) width += 2 * BUMPER_ROOM;
        if (rings && controller.canvas().ringTool() != RingTool.ONE) {
            float detail = Math.max(56, EditorHudCanvas.textWidth(ringDetail(controller), Size.SMALL)) + 14;
            if (width + detail <= window) width += detail;
        }
        return width;
    }

    private static String ringDetail(LevelEditorController controller) {
        return UiMessages.text("editor.canvas.ring_detail", Map.of("spacing", controller.canvas().spacing()));
    }

    /** Four ways to lay rings, chosen like brushes: a small picture of each, its key and how far apart rings sit. */
    private void ringTools(EditorHudCanvas c, Rect dock, float x0, EditorHud hud, LevelEditorController controller) {
        var canvas = controller.canvas();
        RingTool[] tools = RingTool.values();
        float barW = slotsWidth(tools.length), y0 = dock.y() + 16;
        for (int i = 0; i < tools.length; i++) {
            boolean selected = tools[i] == canvas.ringTool();
            float grow = selected ? 2 : 0, x = x0 + i * (SLOT + SLOT_GAP) - grow, y = y0 - (selected ? 3 : 0), size = SLOT + 2 * grow;
            c.rect(x, y, size, size, TILE, 1);
            var ring = objectArt.ring();
            for (int[] point : tools[i].points(tools[i] == RingTool.CIRCLE ? 21 : tools[i] == RingTool.ONE ? 20 : tools[i] == RingTool.LINE ? 12 : 9,
                    tools[i] == RingTool.ARC ? 23 : tools[i] == RingTool.LINE ? 25 : 19,
                    tools[i] == RingTool.LINE ? 34 : tools[i] == RingTool.ARC ? 33 : 32, tools[i] == RingTool.ARC ? 23 : tools[i] == RingTool.LINE ? 9 : 19,
                    RING_ICON_SPACING, RingTool.DEFAULT_BEND)) {
                float px = x + grow + point[0], py = y + grow + point[1];
                if (ring != null) c.image(ring.texture(), px - 5, py - 5, 10, 10, 0, 0, 1, 1, 1);
                else c.frame(px - 4, py - 4, 8, 8, 2, GOLD, 1);
            }
            if (selected) c.frame(x - 1, y - 1, size + 2, size + 2, 2, GOLD, .75f + .25f * (float) Math.sin(hud.tick * .12));
            else c.frame(x, y, size, size, 1, LINE, 1);
            c.cellText(Integer.toString(i + 1), x + 2, y0 + SLOT - 9, Size.SMALL, TEXT_DIM, 1);
            hits.add(new Hit(new Rect(x0 + i * (SLOT + SLOT_GAP), y0, SLOT, SLOT), Modal.NONE, EditorHud.HIT_HOTBAR, i));
        }
        slotName(c, dock, com.openggf.editor.canvas.CanvasText.ringTool(canvas.ringTool()),
                x0 + canvas.ringTool().ordinal() * (SLOT + SLOT_GAP) + SLOT / 2f);
        if (hud.controllerPrompts) {
            glyph(c, Glyph.LB, x0 - 31, y0 + SLOT / 2f, hud);
            glyph(c, Glyph.RB, x0 + barW + 8, y0 + SLOT / 2f, hud);
        }
        float rx = x0 + barW + (hud.controllerPrompts ? BUMPER_ROOM : 0) + 10;
        // The help line says how far apart they are too, so a narrow window does without.
        if (canvas.ringTool() == RingTool.ONE || rx + EditorHudCanvas.textWidth(ringDetail(controller), Size.SMALL) > dock.w() - 8) return;
        int apart = EditorHudCanvas.extraLine(Size.SMALL) / 4;
        c.middleText(ringDetail(controller), rx, y0 + 14 - apart, Size.SMALL, TEXT, 1);
        float kx = rx, keys = y0 + 28 + apart;
        if (!hud.controllerPrompts) for (String key : new String[] {"[", "]"}) kx += keycap(c, key, kx, keys) + 3;
        else glyph(c, Glyph.BUMPERS, kx, keys, hud);
    }

    private static final int RING_ICON_SPACING = 12;

    /** What is happening, what the cursor is on or what to do next, always in the same place. */
    private static void helpLine(EditorHudCanvas c, EditorHudLayout layout, EditorHud hud) {
        if (hud.modal != Modal.NONE) return;
        EditorCanvasInfo.Line line = EditorCanvasInfo.line(hud);
        if (line.text().isEmpty() || layout.bare() && (line.tone() == EditorCanvasInfo.Tone.HINT || line.tone() == EditorCanvasInfo.Tone.THING)) return;
        Rect row = layout.helpLine();
        int colour = switch (line.tone()) { case BUSY -> GOLD; case NEWS, THING -> TEXT; case HINT -> TEXT_DIM; };
        String text = com.openggf.game.MenuStyle.pageText(line.text(), (int) row.w() - 28, Size.SMALL.scale, (int) hud.tick);
        float w = EditorHudCanvas.textWidth(text, Size.SMALL), x = (row.w() - w) / 2f, centre = row.y() + row.h() / 2;
        if (layout.overLevel()) c.pill(x - 14, row.y() - 1, w + 22, row.h() + 2, PANEL, .92f);
        c.rect(x - 9, centre - 2, 4, 4, switch (line.tone()) { case BUSY, NEWS -> GOLD; case THING -> ACCENT; case HINT -> LINE; }, 1);
        c.middleText(text, x, centre, Size.SMALL, colour, 1);
    }

    private void slot(EditorHudCanvas c, LibraryKind kind, int value, float x, float y, float size, boolean selected,
                      long tick, LevelEditorController controller) {
        if (selected) c.rect(x + 2, y + 3, size, size, SHADOW, .45f);
        c.rect(x, y, size, size, TILE, 1);
        if (value >= 0) thumbnail(c, kind, value, x + 2, y + 2, size - 4, controller);
        if (selected) {
            float pulse = .75f + .25f * (float) Math.sin(tick * .12);
            c.frame(x - 1, y - 1, size + 2, size + 2, 2, GOLD, pulse);
        } else {
            c.frame(x, y, size, size, 1, LINE, 1);
        }
    }

    void thumbnail(EditorHudCanvas c, LibraryKind kind, int value, float x, float y, float size,
                           LevelEditorController controller) {
        EditorTileAtlas.Kind atlasKind = switch (kind) {
            case BLOCK -> EditorTileAtlas.Kind.BLOCK;
            case CHUNK -> EditorTileAtlas.Kind.CHUNK;
            case PATTERN -> EditorTileAtlas.Kind.PATTERN;
            default -> null;
        };
        if (atlasKind != null) {
            EditorTileAtlas.Cell cell = atlas.cell(atlasKind, value);
            if (cell != null) c.image(cell.texture(), x, y, size, size, cell.u0(), cell.v0(), cell.u1(), cell.v1(), 1);
            return;
        }
        if (objectPicture(c, value, x + 1, y + 1, size - 2, size - 2, controller)) return;
        // Several of these on one bar would look the same, and only the highlighted slot shows its name.
        Integer id = controller.objectPalette().entries().get(value).stockObjectId();
        if (id == null) return;
        String number = hex(id);
        c.cellText(number, x + (size - EditorHudCanvas.textWidth(number, Size.SMALL)) / 2f, y + size / 2f - 4, Size.SMALL, TEXT_DIM, 1);
    }

    /** An object's own picture as large as the space allows, or a small sign and false for one that has none. */
    boolean objectPicture(EditorHudCanvas c, int value, float x, float y, float w, float h, LevelEditorController controller) {
        EditorStockObjectPalette palette = controller.objectPaletteOrNull();
        if (palette == null || value < 0 || value >= palette.entries().size()) return true;
        var entry = palette.entries().get(value);
        boolean selected = value == palette.selectedIndex();
        var sprite = objectArt.sprite(palette.previewSpawn(entry, selected ? palette.selectedSubtype() : 0,
                selected ? palette.renderFlags() : 0));
        if (sprite != null) fitted(c, sprite, x, y, w, h);
        else EditorObjectIcons.object(c, entry.objectKey(), x, y, w, h);
        return sprite != null;
    }

    /** A picture in the middle of a space, as large as fits. */
    static void fitted(EditorHudCanvas c, com.openggf.editor.render.EditorObjectPreviewCache.Sprite sprite, float x, float y, float w, float h) {
        float scale = Math.min(3, Math.min(w / sprite.width(), h / sprite.height()));
        float sw = sprite.width() * scale, sh = sprite.height() * scale;
        c.image(sprite.texture(), x + (w - sw) / 2, y + (h - sh) / 2, sw, sh, 0, 0, 1, 1, 1);
    }

    private void placements(EditorHudCanvas c, EditorHudLayout layout, LevelEditorController controller) {
        var editor = com.openggf.game.session.SessionManager.getCurrentEditorMode();
        if (editor == null) return;
        var g = layout.game();
        c.clip(g);
        try {
            float unit = levelUnit(layout, controller);
            com.openggf.editor.render.EditorPlacementScene.draw(controller, objectArt,
                    new com.openggf.editor.render.EditorPlacementScene.Painter() {
                public void image(com.openggf.editor.render.EditorObjectPreviewCache.Sprite sprite,
                                  float x, float y, float w, float h, float alpha) {
                    c.image(sprite.texture(), x, y, w, h, 0, 0, 1, 1, alpha);
                }
                public void rectangle(float x, float y, float w, float h, int color, float alpha, boolean fill) {
                    if (fill) c.rect(x, y, w, h, color, alpha);
                    else c.frame(x, y, w, h, 1, color, alpha);
                }
                public void chip(String label, float x, float y, int color, float alpha) {
                    String text = EditorHudCanvas.fit(label, g.w() - 20, Size.SMALL);
                    float w = EditorHudCanvas.textWidth(text, Size.SMALL) + 16;
                    float h = 14 + EditorHudCanvas.extraLine(Size.SMALL);
                    x = Math.max(g.x() + 2, Math.min(x, g.right() - w - 2));
                    y = Math.max(g.y() + 2, Math.min(y + 14 - h, g.bottom() - h - 2));
                    c.pill(x, y, w, h, PANEL, .94f * alpha);
                    c.rect(x + 4, y + h / 2 - 2, 3, 3, color, alpha);
                    c.middleText(text, x + 11, y + h / 2, Size.SMALL, TEXT, alpha);
                }
            }, g.x(), g.y(), g.w(), g.h(), unit, editor.getCamera().getXCopy(), editor.getCamera().getYCopy());
        } finally { c.unclip(); }
    }

    private void playtestTrailAndFlash(EditorHudCanvas c, EditorHudLayout layout, LevelEditorController controller) {
        var editor = com.openggf.game.session.SessionManager.getCurrentEditorMode();
        if (editor == null || editor.getCamera() == null) return;
        float unit = levelUnit(layout, controller);
        int camX = Short.toUnsignedInt(editor.getCamera().getXCopy());
        int camY = editor.getCamera().getYCopy();
        var port = port(c);
        if (controller.projects() != null) {
            com.openggf.editor.welcome.EditorWelcomeOverlayPainter.drawPlaytestTrail(
                    port, layout.game(), controller.projects().playtestTrail(), unit, camX, camY);
        }
        if (controller.hasFlashSpot()) {
            com.openggf.editor.welcome.EditorWelcomeOverlayPainter.drawFlashSpot(
                    port, layout.game(), controller.flashSpotX(), controller.flashSpotY(),
                    controller.flashSpotFrames(), unit, camX, camY);
            controller.tickFlashSpot();
        }
    }

    /** This canvas for what every front end draws the same way. */
    static com.openggf.editor.welcome.EditorWelcomeOverlayPainter.CanvasPort port(EditorHudCanvas c) {
        return new com.openggf.editor.welcome.EditorWelcomeOverlayPainter.CanvasPort() {
            public void rect(float x, float y, float w, float h, int rgb, float alpha) { c.rect(x, y, w, h, rgb, alpha); }
            public void frame(float x, float y, float w, float h, float t, int rgb, float alpha) { c.frame(x, y, w, h, t, rgb, alpha); }
            public void panel(float x, float y, float w, float h, int body, float alpha) { c.panel(x, y, w, h, body, alpha); }
            public void pill(float x, float y, float w, float h, int rgb, float alpha) { c.pill(x, y, w, h, rgb, alpha); }
            public void line(float x1, float y1, float x2, float y2, int rgb, float w) { c.line(x1, y1, x2, y2, rgb, w); }
            public void textSmall(String text, float x, float y, int rgb, float alpha) { c.text(text, x, y, Size.SMALL, rgb, alpha); }
            public void textBody(String text, float x, float y, int rgb, float alpha) { c.text(text, x, y, Size.BODY, rgb, alpha); }
            public void clip(Rect rect) { c.clip(rect); }
            public void unclip() { c.unclip(); }
        };
    }

    private void toast(EditorHudCanvas c, EditorHudLayout layout, EditorHud hud) {
        if (hud.toastFrames <= 0 || hud.toast == null || hud.modal != Modal.NONE) return;
        float alpha = Math.min(1f, hud.toastFrames / 30f);
        // Status sits in the top bar's free span, or below the bar over the level where the words need more room.
        Rect g = layout.workbenchCoversGame() ? layout.stage() : layout.game();
        float w = EditorHudCanvas.textWidth(hud.toast, Size.SMALL) + 26, span = topBarFreeRight - topBarFreeLeft;
        boolean fits = w <= span;
        List<String> lines = fits ? List.of(hud.toast) : com.openggf.game.MenuStyle.wrap(hud.toast, (int) g.w() - 34, Size.SMALL.scale);
        if (lines.size() > 1) w = g.w() - 8;
        int pitch = Math.max(10, EditorHudCanvas.lineHeight(Size.SMALL));
        float x = fits ? topBarFreeLeft + (span - w) / 2f : g.x() + (g.w() - w) / 2f, y = fits ? 3 : EditorHudLayout.TOP_BAR + 3;
        c.pill(x, y, w, 16 + (lines.size() - 1) * pitch, ACCENT_DARK, alpha);
        c.rect(x + 8, y + 6, 4, 4, GOLD, alpha);
        for (int i = 0; i < lines.size(); i++) c.middleText(lines.get(i), x + 18, y + 8 + i * pitch, Size.SMALL, TEXT, alpha);
    }

    private void promptBar(EditorHudCanvas c, EditorHudLayout layout, EditorHud hud) {
        float readerRoom = hud.modal == Modal.NONE ? 0 : readerHintWidth(hud.controllerPrompts, "F1");
        List<EditorHud.Prompt> prompts = hud.prompts();
        hud.shownPrompts = prompts;
        promptBar(c, layout.promptBar(), prompts, hud.controllerPrompts, hud.pad, readerRoom, (int) hud.tick, (index, area) -> {
            hits.add(new Hit(area, hud.modal, EditorHud.HIT_PROMPT, index));
            return prompts.get(index).action() != null && !hud.reader.isOpen() && hud.over(area);
        });
        if (readerRoom <= 0) return;
        Rect details = new Rect(0, layout.promptBar().y() + 1, readerRoom - 8, layout.promptBar().h() - 1);
        hits.add(new Hit(details, hud.modal, EditorHud.HIT_DETAILS, 0));
        if (!hud.reader.isOpen() && hud.over(details)) c.rect(details.x(), details.y(), details.w(), details.h(), PANEL_RAISED, 1);
        readerHint(c, layout.promptBar(), hud.controllerPrompts, "F1");
    }

    /** Takes note of where a prompt was drawn; true while the pointer is on one that can be clicked. */
    private interface PromptTargets { boolean add(int index, Rect area); }

    static float readerHintWidth(boolean controller, String key) {
        return keycapWidth(controller ? "R3" : key) + EditorHudCanvas.textWidth(tag(UiMessages.text("menu.path.details_caps")), Size.SMALL) + 24;
    }

    static void readerHint(EditorHudCanvas c, Rect bar, boolean controller, String key) {
        float centre = bar.y() + bar.h() / 2;
        float cap = keycap(c, controller ? "R3" : key, 6, centre);
        c.middleText(tag(UiMessages.text("menu.path.details_caps")), cap + 10, centre, Size.SMALL, GOLD, 1);
    }

    /**
     * The prompt bar: key caps (or pad glyphs) with their labels as written. Centred in the bar right of
     * {@code left} (a caller's mode chip), stepping down in size until every prompt fits.
     */
    static void promptBar(EditorHudCanvas c, Rect bar, List<EditorHud.Prompt> prompts, boolean controller,
                          EditorHudPad pad, float left) {
        promptBar(c, bar, prompts, controller, pad, left, 0);
    }

    static void promptBar(EditorHudCanvas c, Rect bar, List<EditorHud.Prompt> prompts, boolean controller,
                          EditorHudPad pad, float left, int ticks) {
        promptBar(c, bar, prompts, controller, pad, left, ticks, (index, area) -> false);
    }

    private static void promptBar(EditorHudCanvas c, Rect bar, List<EditorHud.Prompt> prompts, boolean controller,
                                  EditorHudPad pad, float left, int ticks, PromptTargets targets) {
        c.rect(0, bar.y(), bar.w(), bar.h(), BACKDROP, 1);
        c.rect(0, bar.y(), bar.w(), 1, LINE, 1);
        float room = bar.w() - left;
        PromptFit fit = promptFit(prompts, controller, room);
        float centre = bar.y() + bar.h() / 2f;
        if (fit.total() > room - 12) {
            record Fragment(EditorHud.Prompt prompt, int index, String label) { }
            List<List<Fragment>> pages = new ArrayList<>();
            List<Fragment> page = new ArrayList<>();
            float used = 0;
            for (int index = 0; index < prompts.size(); index++) {
                EditorHud.Prompt prompt = prompts.get(index);
                float cap = controller && prompt.glyph() != null ? glyphWidth(prompt.glyph()) : keycapWidth(prompt.key());
                int available = Math.max(1, (int) (room - cap - 16));
                for (String fragment : com.openggf.game.MenuStyle.wrap(prompt.label(), available, Size.SMALL.scale)) {
                    float width = cap + 4 + EditorHudCanvas.textWidth(fragment, Size.SMALL) + 8;
                    if (!page.isEmpty() && used + width > room - 12) {
                        pages.add(List.copyOf(page)); page.clear(); used = 0;
                    }
                    page.add(new Fragment(prompt, index, fragment)); used += width;
                }
            }
            if (!page.isEmpty()) pages.add(List.copyOf(page));
            if (pages.isEmpty()) return;
            float x = left + 6;
            for (Fragment fragment : pages.get(Math.floorMod(ticks / 150, pages.size()))) {
                EditorHud.Prompt prompt = fragment.prompt();
                float width = (controller && prompt.glyph() != null ? glyphWidth(prompt.glyph()) : keycapWidth(prompt.key()))
                        + 4 + EditorHudCanvas.textWidth(fragment.label(), Size.SMALL);
                boolean lit = promptLight(c, bar, x, width, targets, fragment.index());
                float cap = controller && prompt.glyph() != null ? glyph(c, prompt.glyph(), x, centre, pad) : keycap(c, prompt.key(), x, centre);
                c.middleText(fragment.label(), x + cap + 4, centre, Size.SMALL, lit ? TEXT : TEXT_DIM, 1);
                x += width + 8;
            }
            return;
        }
        float x = left + Math.max(6, (room - fit.total()) / 2f);
        for (int index = 0; index < prompts.size(); index++) {
            EditorHud.Prompt prompt = prompts.get(index);
            float width = promptWidth(prompt, controller, fit.size());
            boolean lit = promptLight(c, bar, x, width, targets, index);
            float gw = controller && prompt.glyph() != null ? glyph(c, prompt.glyph(), x, centre, pad) : keycap(c, prompt.key(), x, centre);
            c.middleText(prompt.label(), x + gw + 4, centre, fit.size(), lit ? TEXT : TEXT_DIM, 1);
            x += width + fit.gap();
        }
    }

    /** Lights up a prompt the pointer is on. */
    private static boolean promptLight(EditorHudCanvas c, Rect bar, float x, float width, PromptTargets targets, int index) {
        Rect area = new Rect(x - 4, bar.y() + 1, width + 8, bar.h() - 1);
        boolean lit = targets.add(index, area);
        if (lit) c.rect(area.x(), area.y(), area.w(), area.h(), PANEL_RAISED, 1);
        return lit;
    }

    /** Prompt-bar spacing: bold labels with wide gaps, then tighter gaps, then the light face, until all fit. */
    record PromptFit(Size size, float gap, float total) { }

    static PromptFit promptFit(List<EditorHud.Prompt> prompts, boolean controller, float barWidth) {
        PromptFit fit = null;
        for (Size size : new Size[] {Size.BODY, Size.SMALL}) {
            for (float gap : new float[] {14, 8}) {
                float total = 0;
                for (EditorHud.Prompt prompt : prompts) total += promptWidth(prompt, controller, size) + gap;
                fit = new PromptFit(size, gap, total - gap);
                if (fit.total() <= barWidth - 12) return fit;
            }
        }
        return fit;
    }

    static float glyphWidthOf(Glyph glyph) { return glyphWidth(glyph); }

    private static float promptWidth(EditorHud.Prompt prompt, boolean controller, Size size) {
        float glyph = controller && prompt.glyph() != null ? glyphWidth(prompt.glyph()) : keycapWidth(prompt.key());
        return glyph + 4 + EditorHudCanvas.textWidth(prompt.label(), size);
    }

    // ------------------------------------------------------------------ glyphs

    private enum Family { XBOX, PLAYSTATION }

    private static Family family(EditorHudPad pad) {
        return "Cross".equals(ControllerPromptStyle.forName(pad.deviceName()).confirm())
                ? Family.PLAYSTATION : Family.XBOX;
    }

    private static float glyphWidth(Glyph glyph) {
        return switch (glyph) {
            case SOUTH, EAST, WEST, NORTH, DPAD, LSTICK -> 15;
            case LB, RB, VIEW, MENU -> 23;
            case LT, RT -> 19;
            case BUMPERS -> 48;
        };
    }

    /** Draws a pad glyph vertically centred on {@code centre}; returns its width. */
    static float glyph(EditorHudCanvas c, Glyph glyph, float x, float centre, EditorHud hud) {
        return glyph(c, glyph, x, centre, hud.pad);
    }

    /** As {@link #glyph(EditorHudCanvas, Glyph, float, float, EditorHud)}, for a front end with its own pad. */
    static float glyph(EditorHudCanvas c, Glyph glyph, float x, float centre, EditorHudPad pad) {
        Family family = family(pad);
        int dark = 0x39466F;
        switch (glyph) {
            case SOUTH, EAST, WEST, NORTH -> {
                float y = centre - 7.5f;
                if (family == Family.PLAYSTATION) {
                    c.mask(EditorHudGlyphs.DISC, x, y, 0x232A42, 1);
                    EditorHudGlyphs.Mask shape = switch (glyph) {
                        case SOUTH -> EditorHudGlyphs.CROSS;
                        case EAST -> EditorHudGlyphs.CIRCLE;
                        case NORTH -> EditorHudGlyphs.TRIANGLE;
                        default -> EditorHudGlyphs.SQUARE;
                    };
                    int tint = switch (glyph) {
                        case SOUTH -> 0x8DB4FF;
                        case EAST -> 0xFF7A7A;
                        case NORTH -> 0x63D99A;
                        default -> 0xFF9BDD;
                    };
                    c.mask(shape, x + 3, y + 3, tint, 1);
                } else {
                    int tint = switch (glyph) {
                        case SOUTH -> 0x4CB050;
                        case EAST -> 0xE0464E;
                        case NORTH -> 0xF0B92A;
                        default -> 0x3E86F0;
                    };
                    c.mask(EditorHudGlyphs.DISC, x, y, tint, 1);
                    String letter = switch (glyph) {
                        case SOUTH -> "A";
                        case EAST -> "B";
                        case NORTH -> "Y";
                        default -> "X";
                    };
                    c.cellText(letter, x + 3, y + 3, Size.BODY, glyph == Glyph.NORTH ? 0x231A00 : 0xFFFFFF, 1);
                }
                return 15;
            }
            case LB, RB -> {
                float y = centre - 5.5f;
                c.mask(EditorHudGlyphs.BUMPER, x, y, dark, 1);
                String label = (family == Family.PLAYSTATION ? (glyph == Glyph.LB ? "L1" : "R1") : (glyph == Glyph.LB ? UiMessages.text("editor.editor_hud_painter.lb_1va") : UiMessages.text("editor.editor_hud_painter.rb_20g")));
                c.cellText(label, x + 6, y + 2, Size.SMALL, TEXT, 1);
                return 23;
            }
            case LT, RT -> {
                float y = centre - 6.5f;
                c.mask(EditorHudGlyphs.TRIGGER, x, y, dark, 1);
                String label = (family == Family.PLAYSTATION ? (glyph == Glyph.LT ? "L2" : "R2") : (glyph == Glyph.LT ? UiMessages.text("editor.editor_hud_painter.lt_1vs") : UiMessages.text("editor.editor_hud_painter.rt_20y")));
                c.cellText(label, x + 4, y + 3, Size.SMALL, TEXT, 1);
                return 19;
            }
            case BUMPERS -> {
                glyph(c, Glyph.LB, x, centre, pad);
                glyph(c, Glyph.RB, x + 25, centre, pad);
                return 48;
            }
            case VIEW, MENU -> {
                float y = centre - 6.5f;
                c.mask(EditorHudGlyphs.PILL, x, y, dark, 1);
                if (glyph == Glyph.VIEW) c.mask(EditorHudGlyphs.VIEW, x + 7, y + 2, TEXT, 1);
                else c.mask(EditorHudGlyphs.MENU, x + 7, y + 3, TEXT, 1);
                return 23;
            }
            case DPAD -> {
                c.mask(EditorHudGlyphs.PLUS, x, centre - 7.5f, dark, 1);
                c.rect(x + 6, centre - 1.5f, 3, 3, TEXT_DIM, 1);
                return 15;
            }
            case LSTICK -> {
                c.mask(EditorHudGlyphs.DISC, x, centre - 7.5f, dark, 1);
                c.mask(EditorHudGlyphs.RING, x, centre - 7.5f, TEXT_DIM, 1);
                c.cellText("L", x + 4, centre - 5, Size.BODY, TEXT, 1);
                return 15;
            }
        }
        return 0;
    }

    static float padCapWidth(EditorHud.PadCap cap) {
        return cap.glyph() != null ? glyphWidth(cap.glyph()) : keycapWidth(cap.text());
    }

    static float keycapWidth(String key) { return EditorHudCanvas.textWidth(capText(key), Size.SMALL) + 8; }

    /** Punctuation keys such as [ and ] would swap in a right-to-left language without a left-to-right mark. */
    private static String capText(String key) {
        for (int i = 0; i < key.length(); i++) if (Character.isLetter(key.charAt(i))) return key;
        return "\u200E" + key;
    }

    /** Draws a key cap vertically centred on {@code centre}; returns its width. */
    static float keycap(EditorHudCanvas c, String key, float x, float centre) {
        float w = keycapWidth(key);
        float y = centre - 6.5f;
        c.rect(x, y + 1, w, 13, SHADOW, .8f);
        c.pill(x, y, w, 12, PANEL_HIGHLIGHT, 1);
        c.cellText(capText(key), x + 4, y + 2, Size.SMALL, TEXT, 1);
        return w;
    }

    /** A window-resolution cursor over the game: the target block in terrain mode and a crosshair. */
    private static void worldCursor(EditorHudCanvas c, EditorHudLayout layout, LevelEditorController controller,
                                    MutableLevel level, long tick) {
        var editor = com.openggf.game.session.SessionManager.getCurrentEditorMode();
        if (editor == null || editor.getCamera() == null) return;
        Rect g = layout.game();
        float unitsPerPixel = levelUnit(layout, controller);
        var cursor = controller.worldCursor();
        float cx = g.x() + (cursor.x() - Short.toUnsignedInt(editor.getCamera().getXCopy())) * unitsPerPixel;
        float cy = g.y() + (cursor.y() - editor.getCamera().getYCopy()) * unitsPerPixel;
        float pulse = .7f + .3f * (float) Math.sin(tick * .12);
        c.clip(g);
        if (controller.groundBrush().active()) com.openggf.editor.render.EditorPlacementScene.groundBrush(port(c), g, unitsPerPixel,
                Short.toUnsignedInt(editor.getCamera().getXCopy()), editor.getCamera().getYCopy(), controller.groundBrush(), tick);
        else if (!controller.isSpawnEditing()) {
            int size = level.getBlockPixelSize();
            float bx = g.x() + (Math.floorDiv(cursor.x(), size) * size - Short.toUnsignedInt(editor.getCamera().getXCopy())) * unitsPerPixel;
            float by = g.y() + (Math.floorDiv(cursor.y(), size) * size - editor.getCamera().getYCopy()) * unitsPerPixel;
            float bs = size * unitsPerPixel;
            c.frame(bx - 1, by - 1, bs + 2, bs + 2, 1, SHADOW, .8f);
            c.frame(bx, by, bs, bs, 2, GOLD, pulse);
        }
        c.rect(cx - 7, cy - 1, 5, 2, SHADOW, .8f);
        c.rect(cx + 2, cy - 1, 5, 2, SHADOW, .8f);
        c.rect(cx - 1, cy - 7, 2, 5, SHADOW, .8f);
        c.rect(cx - 1, cy + 2, 2, 5, SHADOW, .8f);
        c.rect(cx - 6, cy - .5f, 4, 1, 0xFFFFFF, 1);
        c.rect(cx + 2, cy - .5f, 4, 1, 0xFFFFFF, 1);
        c.rect(cx - .5f, cy - 6, 1, 4, 0xFFFFFF, 1);
        c.rect(cx - .5f, cy + 2, 1, 4, 0xFFFFFF, 1);
        c.unclip();
    }

    private void region(EditorHudCanvas c, EditorHudLayout layout, LevelEditorController controller, MutableLevel level) {
        var editor = com.openggf.game.session.SessionManager.getCurrentEditorMode();
        if (editor == null || editor.getCamera() == null) return;
        Rect g = layout.game();
        float unit = levelUnit(layout, controller);
        int cameraX = Short.toUnsignedInt(editor.getCamera().getXCopy()), cameraY = editor.getCamera().getYCopy();
        int size = level.getBlockPixelSize();
        var rect = controller.regionSelection();
        c.clip(g);
        try {
            if (rect != null) c.frame(g.x() + (rect.x() * size - cameraX) * unit,
                    g.y() + (rect.y() * size - cameraY) * unit, rect.width() * size * unit, rect.height() * size * unit, 2, ACCENT, 1);
            if (!controller.isPastePreviewActive()) return;
            try {
                var ghost = controller.pastePreview();
                ghostAtlas.refresh(controller.clipboardLibrary(), 0);
                rect = ghost.rectangle();
                float cell = size * unit;
                for (int y = 0; y < rect.height(); y++) for (int x = 0; x < rect.width(); x++) {
                    float sx = g.x() + ((rect.x() + x) * size - cameraX) * unit;
                    float sy = g.y() + ((rect.y() + y) * size - cameraY) * unit;
                    if (sx >= g.right() || sy >= g.bottom() || sx + cell < g.x() || sy + cell < g.y()) continue;
                    var tile = ghostAtlas.cell(EditorTileAtlas.Kind.BLOCK, ghost.blocks().get(y * rect.width() + x));
                    if (tile != null) c.image(tile.texture(), sx, sy, cell, cell, tile.u0(), tile.v0(), tile.u1(), tile.v1(), .6f);
                    c.frame(sx, sy, cell, cell, 1, GOOD, .8f);
                }
                for (var object : ghost.objects()) {
                    var sprite = objectArt.sprite(object);
                    if (sprite != null) c.image(sprite.texture(),
                            g.x() + (object.x() - cameraX - sprite.originX()) * unit,
                            g.y() + (object.y() - cameraY - sprite.originY()) * unit,
                            sprite.width() * unit, sprite.height() * unit, 0, 0, 1, 1, .5f);
                }
                for (var ring : ghost.rings()) c.frame(g.x() + (ring.x() - cameraX) * unit - 3,
                        g.y() + (ring.y() - cameraY) * unit - 3, 6, 6, 1, GOLD, 1);
            } catch (IllegalArgumentException invalid) {
                c.text(UiMessages.text("editor.editor_hud_painter.paste_outside_bounds_or_incompatible_placement_jlmtnc"), g.x() + 8, g.y() + 8, Size.SMALL, GOLD, 1);
            }
        } finally { c.unclip(); }
    }

    // ------------------------------------------------------------------ workbench

    /** In Block/Chunk view, dims the world except the block being edited and outlines it. */
    private static void highlightEditedBlock(EditorHudCanvas c, EditorHudLayout layout, LevelEditorController controller,
                                             MutableLevel level) {
        var editor = com.openggf.game.session.SessionManager.getCurrentEditorMode();
        if (editor == null || editor.getCamera() == null) return;
        Rect g = layout.game();
        float unitsPerPixel = levelUnit(layout, controller);
        int size = level.getBlockPixelSize();
        var cursor = controller.worldCursor();
        float bx = g.x() + (Math.floorDiv(cursor.x(), size) * size - Short.toUnsignedInt(editor.getCamera().getXCopy())) * unitsPerPixel;
        float by = g.y() + (Math.floorDiv(cursor.y(), size) * size - editor.getCamera().getYCopy()) * unitsPerPixel;
        float bs = size * unitsPerPixel;
        c.clip(g);
        c.rect(g.x(), g.y(), g.w(), by - g.y(), SHADOW, .45f);
        c.rect(g.x(), by + bs, g.w(), g.bottom() - by - bs, SHADOW, .45f);
        c.rect(g.x(), by, bx - g.x(), bs, SHADOW, .45f);
        c.rect(bx + bs, by, g.right() - bx - bs, bs, SHADOW, .45f);
        c.frame(bx - 1, by - 1, bs + 2, bs + 2, 2, GOLD, 1);
        if (controller.depth() == EditorHierarchyDepth.CHUNK) {
            float cell = bs / controller.blockGridSide();
            c.frame(bx + controller.selectedBlockCellX() * cell, by + controller.selectedBlockCellY() * cell,
                    cell, cell, 1, ACCENT, 1);
        }
        c.unclip();
    }

    private void workbench(EditorHudCanvas c, Rect bench, EditorHud hud, LevelEditorController controller, MutableLevel level) {
        c.panel(bench.x(), bench.y(), bench.w(), bench.h(), PANEL, .98f);
        boolean blockDepth = controller.depth() == EditorHierarchyDepth.BLOCK;
        Integer blockIndex = controller.selection().selectedBlock();
        Integer chunkIndex = controller.selection().selectedChunk();
        String title = UiMessages.text(blockDepth ? "editor.editor_hud_painter.block_qem7ee" : "editor.editor_hud_painter.chunk_7hhbti",
                Map.of("value0", hex(blockDepth ? blockIndex : chunkIndex)));
        // A short window has no height for the heading's own rows or for one column of details.
        boolean low = bench.h() < 170;
        c.middleText(tag(title), bench.x() + 10, bench.y() + (low ? 14 : 18), low ? Size.BODY : EditorHudCanvas.headingSize(), TEXT, 1);
        String subtitle = blockDepth
                ? UiMessages.text("editor.editor_hud_painter.chunks_px_11l8zm7", Map.of("value0", controller.blockGridSide() + "x" + controller.blockGridSide(), "value1", Integer.toString(level.getBlockPixelSize())))
                : UiMessages.text("editor.editor_hud_painter.2x2_patterns_16_px_1ufm7lk");
        if (!low) c.middleText(subtitle, bench.x() + 11, bench.y() + 35, Size.SMALL, TEXT_DIM, 1);
        int side = blockDepth ? controller.blockGridSide() : 2;
        float top = bench.y() + (low ? 24 : 46);
        float infoW = 128;
        int cell = (int) Math.min((bench.bottom() - top - 10) / side, (bench.w() - 30 - infoW) / side);
        cell = Math.max(4, Math.min(blockDepth ? 40 : 96, cell));
        float gx = bench.x() + 10, gy = top;
        c.rect(gx - 2, gy - 2, side * cell + 4, side * cell + 4, SHADOW, .7f);
        c.rect(gx, gy, side * cell, side * cell, TILE, 1);
        int selX = blockDepth ? controller.selectedBlockCellX() : controller.selectedChunkCellX();
        int selY = blockDepth ? controller.selectedBlockCellY() : controller.selectedChunkCellY();
        Integer brushChunk = controller.chunkBrushIndex();
        if (blockDepth && blockIndex != null && blockIndex >= 0 && blockIndex < level.getBlockCount()) {
            Block block = level.getBlock(blockIndex);
            for (int y = 0; y < side; y++) for (int x = 0; x < side; x++) {
                ChunkDesc desc = block.getChunkDesc(x, y);
                EditorTileAtlas.Cell art = atlas.cell(EditorTileAtlas.Kind.CHUNK, desc.getChunkIndex());
                float px = gx + x * cell, py = gy + y * cell;
                if (art != null) {
                    float u0 = desc.getHFlip() ? art.u1() : art.u0(), u1 = desc.getHFlip() ? art.u0() : art.u1();
                    float v0 = desc.getVFlip() ? art.v1() : art.v0(), v1 = desc.getVFlip() ? art.v0() : art.v1();
                    c.image(art.texture(), px, py, cell, cell, u0, v0, u1, v1, 1);
                }
                if (brushChunk != null && desc.getChunkIndex() == brushChunk) c.frame(px + 1, py + 1, cell - 2, cell - 2, 1, ACCENT, .7f);
                hits.add(new Hit(new Rect(px, py, cell, cell), Modal.NONE, EditorHud.HIT_CELL, y << 8 | x));
            }
        } else if (!blockDepth && chunkIndex != null) {
            EditorTileAtlas.Cell art = atlas.cell(EditorTileAtlas.Kind.CHUNK, chunkIndex);
            for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) {
                float px = gx + x * cell, py = gy + y * cell;
                if (art != null) {
                    float du = (art.u1() - art.u0()) / 2, dv = (art.v1() - art.v0()) / 2;
                    c.image(art.texture(), px, py, cell, cell, art.u0() + x * du, art.v0() + y * dv,
                            art.u0() + (x + 1) * du, art.v0() + (y + 1) * dv, 1);
                }
                hits.add(new Hit(new Rect(px, py, cell, cell), Modal.NONE, EditorHud.HIT_CELL, y << 8 | x));
            }
        }
        for (int i = 1; i < side; i++) {
            c.rect(gx + i * cell, gy, 1, side * cell, SHADOW, .45f);
            c.rect(gx, gy + i * cell, side * cell, 1, SHADOW, .45f);
        }
        float pulse = .7f + .3f * (float) Math.sin(hud.tick * .12);
        c.frame(gx + selX * cell - 3, gy + selY * cell - 3, cell + 6, cell + 6, 1, SHADOW, .9f);
        c.frame(gx + selX * cell - 2, gy + selY * cell - 2, cell + 4, cell + 4, 2, GOLD, pulse);
        c.frame(gx + selX * cell, gy + selY * cell, cell, cell, 1, SHADOW, .6f);
        // Details of the selected cell, in two columns where the window is too low for one.
        float ix = gx + side * cell + 14, iy = top;
        float iw = bench.right() - ix - 8, second = low ? (iw + 8) / 2 : 0;
        if (low) iw = second - 8;
        if (blockDepth && blockIndex != null && blockIndex < level.getBlockCount()) {
            ChunkDesc desc = level.getBlock(blockIndex).getChunkDesc(selX, selY);
            iy = label(c, UiMessages.text("editor.editor_hud_painter.cell_1895u"), "X " + selX + "  Y " + selY, ix, iy, iw);
            iy = label(c, UiMessages.text("editor.editor_hud_painter.chunk_125zrh"), hex(desc.getChunkIndex()), ix, iy, iw);
            EditorTileAtlas.Cell art = atlas.cell(EditorTileAtlas.Kind.CHUNK, desc.getChunkIndex());
            if (art != null && !low) {
                c.rect(ix, iy, 36, 36, TILE, 1);
                c.image(art.texture(), ix + 2, iy + 2, 32, 32, art.u0(), art.v0(), art.u1(), art.v1(), 1);
                iy += 42;
            }
            iy = flags(c, ix, iy, iw, new String[] {UiMessages.text("editor.editor_hud_painter.flip_h_yugp6d"), UiMessages.text("editor.editor_hud_painter.flip_v_yugp6r")}, new boolean[] {desc.getHFlip(), desc.getVFlip()});
            if (low) { ix += second; iy = top; }
            iy = label(c, UiMessages.text("editor.editor_hud_painter.solid_a_1dbp6gc"), solidity(desc.get() >> 12), ix, iy, iw);
            iy = label(c, UiMessages.text("editor.editor_hud_painter.solid_b_1dbp6gd"), solidity(desc.get() >> 14), ix, iy, iw);
            if (desc.getChunkIndex() < level.getChunkCount()) {
                Chunk chunk = level.getChunk(desc.getChunkIndex());
                label(c, UiMessages.text("editor.editor_hud_painter.shape_1ayagx"), hex(chunk.getSolidTileIndex()) + " / " + hex(chunk.getSolidTileAltIndex()), ix, iy, iw);
            }
        } else if (!blockDepth && chunkIndex != null && chunkIndex < level.getChunkCount()) {
            PatternDesc desc = level.getChunk(chunkIndex).getPatternDesc(selX, selY);
            iy = label(c, UiMessages.text("editor.editor_hud_painter.cell_1895u"), "X " + selX + "  Y " + selY, ix, iy, iw);
            iy = label(c, UiMessages.text("editor.editor_hud_painter.pattern_1xtl3sg"), hex(desc.getPatternIndex()), ix, iy, iw);
            iy = flags(c, ix, iy, iw, new String[] {UiMessages.text("editor.editor_hud_painter.flip_h_yugp6d"), UiMessages.text("editor.editor_hud_painter.flip_v_yugp6r"), UiMessages.text("editor.editor_hud_painter.high_1c7gi")},
                    new boolean[] {desc.getHFlip(), desc.getVFlip(), desc.getPriority()});
            if (low) { ix += second; iy = top; }
            c.text(UiMessages.text("editor.editor_hud_painter.palette_line_ur41my", Map.of("value0", String.valueOf(desc.getPaletteIndex()))), ix, iy, Size.SMALL, TEXT_FAINT, 1);
            iy += 11;
            for (int i = 0; i < 16; i++) {
                float sx = ix + (i % 8) * 11, sy = iy + (i / 8) * 11;
                c.rect(sx, sy, 10, 10, SHADOW, 1);
                c.rect(sx + 1, sy + 1, 8, 8, EditorTileAtlas.paletteColor(level, desc.getPaletteIndex(), i), 1);
            }
        }
    }

    private static float label(EditorHudCanvas c, String title, String value, float x, float y, float w) {
        c.middleText(title, x, y + 4, Size.SMALL, TEXT_FAINT, 1);
        Size size = EditorHudCanvas.textWidth(value, Size.BODY) > w ? Size.SMALL : Size.BODY;
        c.middleText(EditorHudCanvas.fit(value, w, size), x, y + 15, size, TEXT, 1);
        return y + 26;
    }

    /** Small on and off labels side by side, in as many rows as the space needs; returns where the next row starts. */
    private static float flags(EditorHudCanvas c, float x, float y, float room, String[] names, boolean[] on) {
        float cx = x;
        for (int i = 0; i < names.length; i++) {
            float w = EditorHudCanvas.textWidth(names[i], Size.SMALL) + 8;
            int h = 11 + EditorHudCanvas.extraLine(Size.SMALL) / 2;
            if (cx > x && cx + w > x + room) { cx = x; y += h + 2; }
            c.pill(cx, y, w, h, on[i] ? ACCENT : PANEL_RAISED, 1);
            c.middleText(names[i], cx + 4, y + 6 + (h - 11) / 2, Size.SMALL, on[i] ? 0xFFFFFF : TEXT_FAINT, 1);
            cx += w + 3;
        }
        return y + 18;
    }

    private static String solidity(int bits) {
        return switch (bits & 3) {
            case 1 -> UiMessages.text("editor.editor_hud_painter.top_only_1j5qi7r");
            case 2 -> UiMessages.text("editor.editor_hud_painter.sides_and_bottom_11bs0ns");
            case 3 -> UiMessages.text("editor.editor_hud_painter.all_sides_1u7pgd");
            default -> UiMessages.text("editor.editor_hud_painter.none_1g5zs");
        };
    }

    // ------------------------------------------------------------------ wheel

    private void wheel(EditorHudCanvas c, EditorHudLayout layout, EditorHud hud) {
        dim(c, layout, .45f);
        // The middle of the window between the bars, whatever lies there.
        Rect g = new Rect(0, EditorHudLayout.TOP_BAR, layout.width(), layout.height() - EditorHudLayout.TOP_BAR - EditorHudLayout.PROMPT_BAR);
        float cx = g.x() + g.w() / 2f, cy = g.y() + g.h() / 2f;
        List<EditorHud.WheelItem> items = hud.wheelItems;
        int count = items.size();
        // One size for the whole ring: a single long name would otherwise look like a lesser tool.
        float longest = 0, small = 0;
        for (var item : items) {
            longest = Math.max(longest, EditorHudCanvas.textWidth(item.label(), Size.BODY) + 6);
            small = Math.max(small, Math.max(EditorHudCanvas.textWidth(item.label(), Size.SMALL), EditorHudCanvas.textWidth(item.detail(), Size.SMALL)) + 6);
        }
        Size size = longest <= WHEEL_TILE ? Size.BODY : Size.SMALL;
        // Tiles as wide as the words need and the window allows; what is still too long takes a second line.
        float tileW = Math.clamp(small, WHEEL_TILE, Math.max(WHEEL_TILE, Math.min(120, layout.width() / 5f)));
        int detailLines = 1;
        List<List<String>> details = new ArrayList<>();
        for (var item : items) {
            var lines = com.openggf.game.MenuStyle.wrap(item.detail(), (int) tileW - 4, Size.SMALL.scale);
            details.add(item.detail().isBlank() ? List.of() : lines.size() <= 2 ? lines : List.of(lines.get(0), EditorHudCanvas.fit(String.join(" ", lines.subList(1, lines.size())), tileW - 4, Size.SMALL)));
            detailLines = Math.max(detailLines, Math.min(2, lines.size()));
        }
        int labelH = EditorHudCanvas.lineHeight(Size.BODY), detailH = EditorHudCanvas.lineHeight(Size.SMALL);
        float tileH = Math.max(30, labelH + detailLines * detailH + 6);
        float maxX = g.w() / 2f - tileW / 2f - 6, maxY = g.h() / 2f - tileH / 2f - 6;
        if (wheelTouches(count, maxX, maxY, tileW + 2, tileH + 2)) {
            // A window too small for all that keeps the names; the hub says what the chosen tool does.
            details.replaceAll(all -> List.of());
            size = Size.SMALL;
            float names = 0;
            for (var item : items) names = Math.max(names, EditorHudCanvas.textWidth(item.label(), size) + 6);
            tileW = Math.clamp(names, 48, Math.max(48, Math.min(96, (g.w() - 20) / 3)));
            tileH = detailH + 8;
            maxX = g.w() / 2f - tileW / 2f - 4;
            maxY = g.h() / 2f - tileH / 2f - 3;
        }
        boolean brief = tileH < labelH + detailH;
        float radiusY = Math.min(100, maxY);
        float radiusX = Math.min(radiusY * (count <= 8 ? 1.6f : 1.85f), maxX);
        while (wheelTouches(count, radiusX, radiusY, tileW + 4, tileH + 4) && (radiusX < maxX || radiusY < maxY)) {
            radiusX = Math.min(maxX, radiusX + 4);
            radiusY = Math.min(maxY, radiusY + 2);
        }
        float[][] places = wheelTouches(count, radiusX, radiusY, tileW + 2, tileH + 2) && count > 5
                ? frame(count, maxX, maxY, tileW + 4) : ring(count, radiusX, radiusY);
        // Spokes from the hub to the highlighted tool.
        if (hud.wheelSlot >= 0 && hud.wheelSlot < count) for (int i = 2; i <= 5; i++) {
            float t = i / 7f;
            c.rect(cx + places[hud.wheelSlot][0] * t - 1.5f, cy + places[hud.wheelSlot][1] * t - 1.5f, 3, 3, GOLD, .9f);
        }
        for (int i = 0; i < count; i++) {
            float tx = cx + places[i][0] - tileW / 2f, ty = cy + places[i][1] - tileH / 2f;
            boolean selected = i == hud.wheelSlot;
            float grow = selected ? 3 : 0;
            c.panel(tx - grow, ty - grow, tileW + 2 * grow, tileH + 2 * grow, selected ? ACCENT : PANEL_RAISED, 1);
            EditorHud.WheelItem item = items.get(i);
            String label = com.openggf.game.MenuStyle.pageText(item.label(), (int) tileW - 6, size.scale, (int) hud.tick);
            List<String> detail = details.get(i);
            // The name and its lines sit together in the middle of the tile, three units apart in the menu font.
            float between = Math.max(0, Math.min(3, tileH - labelH - detail.size() * detailH));
            float line = ty + (tileH - labelH - between - detail.size() * detailH) / 2f + labelH / 2f;
            c.middleText(label, tx + (tileW - EditorHudCanvas.textWidth(label, size)) / 2f, line, size, selected ? 0xFFFFFF : TEXT, 1);
            line += labelH / 2f + between + detailH / 2f;
            for (String part : detail) {
                c.middleText(part, tx + (tileW - EditorHudCanvas.textWidth(part, Size.SMALL)) / 2f, line, Size.SMALL, selected ? 0xDDE8FF : TEXT_DIM, 1);
                line += detailH;
            }
            if (selected) c.frame(tx - grow - 1, ty - grow - 1, tileW + 2 * grow + 2, tileH + 2 * grow + 2, 2, GOLD, 1);
            hits.add(new Hit(new Rect(tx, ty, tileW, tileH), Modal.WHEEL, EditorHud.HIT_WHEEL, i));
        }
        float hubW = tileW, hubH = Math.max(30, labelH + detailH + 6);
        c.panel(cx - hubW / 2f, cy - hubH / 2f, hubW, hubH, PANEL, 1);
        String title = com.openggf.game.MenuStyle.pageText(UiMessages.text(hud.reachWheel ? "editor.canvas.wheel.reach" : "editor.editor_hud_painter.tools_1bmu9n"), (int) hubW - 6, Size.SMALL.scale, (int) hud.tick);
        c.middleText(title, cx - EditorHudCanvas.textWidth(title, Size.SMALL) / 2f, cy - labelH / 2f - 2, Size.SMALL, TEXT_FAINT, 1);
        if (hud.wheelSlot >= 0 && hud.wheelSlot < count) {
            var chosen = items.get(hud.wheelSlot);
            String name = com.openggf.game.MenuStyle.pageText(brief && !chosen.detail().isBlank() ? chosen.detail() : chosen.label(), (int) hubW - 6, size.scale, (int) hud.tick);
            c.middleText(name, cx - EditorHudCanvas.textWidth(name, size) / 2f, cy + detailH / 2f + 2, size, GOLD, 1);
        }
    }

    /** The least width of a tool on the wheel. */
    private static final float WHEEL_TILE = 84;

    /** Middles of the tools around the hub, clockwise from the top. */
    private static float[][] ring(int count, float radiusX, float radiusY) {
        float[][] places = new float[count][];
        for (int i = 0; i < count; i++) {
            double angle = i * 2 * Math.PI / count;
            places[i] = new float[] {(float) Math.sin(angle) * radiusX, (float) -Math.cos(angle) * radiusY};
        }
        return places;
    }

    /** The same order along the edges of a window too small for a ring: three above, two or three below, the rest at the sides. */
    private static float[][] frame(int count, float x, float y, float apart) {
        float[][] places = new float[count][];
        places[0] = new float[] {0, -y};
        boolean even = count % 2 == 0;
        if (even) places[count / 2] = new float[] {0, y};
        int below = even ? count / 2 - 1 : count / 2, sides = below - 2;
        for (int i = 1; i <= below; i++) {
            float px = i == 1 ? apart : i < below ? x : even ? apart : apart / 2;
            float py = i == 1 ? -y : i < below ? -y + 2 * y * (i - 1) / (sides + 1) : y;
            places[i] = new float[] {px, py};
            places[count - i] = new float[] {-px, py};
        }
        return places;
    }

    /** Whether neighbours on a ring of {@code count} boxes would touch. */
    private static boolean wheelTouches(int count, float radiusX, float radiusY, float w, float h) {
        double step = 2 * Math.PI / count;
        for (int i = 0; i < count; i++) {
            double dx = Math.abs(Math.sin(i * step) - Math.sin((i + 1) * step)) * radiusX;
            double dy = Math.abs(Math.cos(i * step) - Math.cos((i + 1) * step)) * radiusY;
            if (dx < w && dy < h) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ menu

    private void palette(EditorHudCanvas c, EditorHudLayout layout, EditorHud hud) {
        dim(c, layout, .6f);
        float gridX = 30, w = Math.min(gridX + 16 * 25 + 12, layout.width() - 24);
        // A narrow window has smaller colours, with the three channels under the chosen one.
        boolean narrow = w < 400;
        int swatch = Math.min(25, (int) ((w - gridX - 12) / 16));
        float h = narrow ? 34 + 4 * swatch + 86 : 216;
        float x = (layout.width() - w) / 2, y = (layout.height() - h) / 2;
        c.panel(x, y, w, h, PANEL, .99f);
        hits.add(new Hit(new Rect(x, y, w, h), Modal.PALETTE, EditorHud.HIT_SHEET, 0));
        c.text(UiMessages.text("editor.menu.editor_hud_painter.level_palette"), x + 12, y + 10, Size.BODY, TEXT, 1);
        if (!narrow) c.text(UiMessages.text("editor.menu.editor_hud_painter.genesis_9_bit_color_4_lines_of_16"), x + 18 + EditorHudCanvas.textWidth(UiMessages.text("editor.menu.editor_hud_painter.level_palette"), Size.BODY),
                y + 12, Size.SMALL, TEXT_DIM, 1);
        var level = hud.controller().currentLevel();
        int line = hud.paletteCell / 16, color = hud.paletteCell % 16;
        for (int row = 0; row < 4; row++) {
            float cy = y + 34 + row * swatch;
            c.text(Integer.toString(row), x + 14, cy + (swatch - 9) / 2, Size.SMALL, row == line ? GOLD : TEXT_FAINT, 1);
            for (int i = 0; i < 16; i++) {
                c.rect(x + gridX + i * swatch, cy, swatch - 2, swatch - 2, rgb(level, row, i), 1);
                hits.add(new Hit(new Rect(x + gridX + i * swatch, cy, swatch, swatch), Modal.PALETTE, EditorHud.HIT_SWATCH, row * 16 + i));
            }
        }
        float sx = x + gridX + color * swatch, sy = y + 34 + line * swatch;
        c.frame(sx - 2, sy - 2, swatch + 2, swatch + 2, 1, SHADOW, .9f);
        c.frame(sx - 1, sy - 1, swatch, swatch, 2, GOLD, 1);
        // The selected entry: a large swatch, where it lives and its three 0-7 hardware channels.
        float py = y + 34 + 4 * swatch + 10, sample = narrow ? 24 : 40;
        int value = rgb(level, line, color);
        c.rect(x + 12, py, sample, sample, SHADOW, .7f);
        c.rect(x + 13, py + 1, sample - 2, sample - 2, value, 1);
        boolean editable = hud.controller().isPaletteCellEditable(line, color);
        c.text(UiMessages.text("editor.menu.palette.color_of_line", Map.of("color", Integer.toString(color), "line", Integer.toString(line))), x + 62, py + 2, Size.SMALL, TEXT, 1);
        var projects = hud.controller().projects();
        // A colour that moves says so below the channels; a narrow window has no room there.
        boolean moves = editable && projects != null && projects.colorMoves(line, color);
        if (moves) c.text(com.openggf.game.MenuStyle.pageText(UiMessages.text("editor.palette.changes_in_play"), (int) w - (narrow ? 74 : 24), Size.SMALL.scale, (int) hud.tick),
                x + (narrow ? 62 : 12), py + (narrow ? 14 : 52), Size.SMALL, SpriteStudioGroundView.MOVES, 1);
        if (!moves || !narrow) c.text(editable ? UiMessages.text("editor.menu.editor_hud_painter.editable") : UiMessages.text("editor.menu.editor_hud_painter.host_owned_read_only"), x + 62, py + 14, Size.SMALL, editable ? TEXT_DIM : GOLD, 1);
        var entry = level.getPalette(line).getColor(color);
        int[] components = {Byte.toUnsignedInt(entry.r), Byte.toUnsignedInt(entry.g), Byte.toUnsignedInt(entry.b)};
        String[] names = {UiMessages.text("editor.editor_hud_painter.red_1rap"), UiMessages.text("editor.editor_hud_painter.green_154c0z"), UiMessages.text("editor.editor_hud_painter.blue_18g3e")};
        int[] tints = {0xFF6B6B, 0x5BD68A, ACCENT};
        float cellW = 82, cx0 = narrow ? x + (w - 3 * cellW) / 2 : x + w - 12 - 3 * cellW;
        if (narrow) py += 30;
        for (int i = 0; i < 3; i++) {
            float cx = cx0 + i * cellW;
            boolean selected = i == hud.paletteComponent;
            if (selected) selectionBand(c, cx, py - 2, cellW - 6, 44);
            int step = (components[i] * 7 + 127) / 255;
            c.text(names[i], cx + 8, py + 3, Size.SMALL, selected ? 0xFFFFFF : TEXT, 1);
            String number = Integer.toString(step);
            c.text(number, cx + cellW - 14 - EditorHudCanvas.textWidth(number, Size.SMALL), py + 3, Size.SMALL,
                    selected ? 0xFFFFFF : TEXT_DIM, 1);
            hits.add(new Hit(new Rect(cx, py - 2, cellW - 6, 44), Modal.PALETTE, EditorHud.HIT_ROW, i));
            for (int s = 0; s < 7; s++) {
                Rect strength = new Rect(cx + 7 + s * 9, py + 13, 9, 24);
                c.rect(strength.x() + 1, py + 16, 7, 10, s < step ? tints[i] : hud.over(strength) ? TEXT_FAINT : LINE, s < step ? 1 : .7f);
                hits.add(new Hit(strength, Modal.PALETTE, EditorHud.HIT_STRENGTH, i * 8 + s));
            }
        }
    }

    private static int rgb(MutableLevel level, int line, int color) {
        var rgb = level.getPalette(line).getColor(color);
        return Byte.toUnsignedInt(rgb.r) << 16 | Byte.toUnsignedInt(rgb.g) << 8 | Byte.toUnsignedInt(rgb.b);
    }

    private void settings(EditorHudCanvas c, EditorHudLayout layout, EditorHud hud) {
        var workspace = hud.controller().projects();
        if (workspace == null || workspace.document() == null) return;
        dim(c, layout, .6f);
        var rows = workspace.settingsRows();
        List<String> labels = new ArrayList<>(), values = new ArrayList<>();
        for (var row : rows) { labels.add(row.label()); values.add(row.value()); }
        formSheet(c, layout, UiMessages.text("editor.editor_hud_painter.level_settings_q9wkm7"), "", labels, values, hud.settingsIndex,
                UiMessages.text("editor.editor_hud_painter.each_change_is_undoable_playtest_applies_the_environmen_zaxdlv"), hud);
    }

    private void properties(EditorHudCanvas c, EditorHudLayout layout, EditorHud hud) {
        var spawn = hud.controller().selectedObjectSpawn();
        if (spawn == null) return;
        var schema = hud.controller().selectedObjectProperties();
        var gizmos = hud.controller().selectedGizmoFields();
        List<String> labels = new ArrayList<>(), values = new ArrayList<>();
        if (gizmos.isEmpty()) {
            for (var field : schema.editableFields()) {
                labels.add(com.openggf.editor.properties.ObjectPropertyText.label(schema, field));
                values.add(com.openggf.editor.properties.ObjectPropertyText.display(schema, field, spawn.subtype()));
            }
        } else {
            for (var gizmo : gizmos) { labels.add(gizmo.label()); values.add(gizmo.kind() == com.openggf.editor.properties.AuthoredGizmoPropertyFields.Kind.ENUM
                        || gizmo.kind() == com.openggf.editor.properties.AuthoredGizmoPropertyFields.Kind.BOOL
                        ? EditorLabels.value(String.valueOf(gizmo.value(spawn.authoredProperties())))
                        : String.valueOf(gizmo.value(spawn.authoredProperties()))); }
        }
        formSheet(c, layout, UiMessages.text("editor.editor_hud_painter.object_properties_1cbq7pw"), underCursor(hud.controller(), hud.controller().currentLevel()),
                labels, values, hud.propertyIndex, "", hud);
    }

    /**
     * A centred field sheet: a bold heading, light rows with values in one column after the widest
     * label, and arrows on the selected value to show that Left/Right, or a click on them, change it.
     */
    private void formSheet(EditorHudCanvas c, EditorHudLayout layout, String title, String subtitle,
                           List<String> labels, List<String> values, int index, String footnote, EditorHud hud) {
        int ticks = (int) hud.tick;
        int rowPitch = Math.max(SHEET_ROW, EditorHudCanvas.lineHeight(Size.SMALL) + 8);
        int footPitch = Math.max(10, EditorHudCanvas.lineHeight(Size.SMALL) + 2);
        float w = Math.min(460, layout.width() - 24);
        List<String> wrappedFoot = footnote.isEmpty()
                ? List.of()
                : com.openggf.graphics.text.HostText.shared().wrap(
                        footnote, Math.max(40, (int) w - 28),
                        com.openggf.graphics.text.TextFace.COMPACT,
                        com.openggf.graphics.text.HostTextContext.current());
        int footLines = Math.min(3, wrappedFoot.size());
        float footBlock = footLines == 0 ? 6 : (footLines * footPitch + 10);
        int count = labels.size();
        float safeTop = EditorHudLayout.TOP_BAR + 4;
        float safeBottom = layout.promptBar().y() - 4;
        float maxSheetH = Math.max(42 + rowPitch * 2 + footBlock, safeBottom - safeTop);
        int maxRowsHeight = Math.max(rowPitch * 2, (int) (maxSheetH - 42 - footBlock));
        int visible = Math.min(count, Math.max(2, maxRowsHeight / rowPitch));
        int first = Math.clamp(index - visible / 2, 0, Math.max(0, count - visible));
        float h = 42 + visible * rowPitch + footBlock;
        float x = (layout.width() - w) / 2;
        float y = Math.max(safeTop, safeTop + (safeBottom - safeTop - h) / 2f);
        c.panel(x, y, w, h, PANEL, .99f);
        hits.add(new Hit(new Rect(x, y, w, h), hud.modal, EditorHud.HIT_SHEET, 0));
        c.text(com.openggf.game.MenuStyle.pageText(title, (int) w - 24, Size.BODY.scale, ticks), x + 12, y + 10, Size.BODY, TEXT, 1);
        if (!subtitle.isEmpty()) {
            float sx = x + 20 + EditorHudCanvas.textWidth(title, Size.BODY);
            c.fittedText(subtitle, sx, y + 12, x + w - 12 - sx, Size.SMALL, TEXT_DIM, 1);
        }
        float labelWidth = 0;
        for (String label : labels) labelWidth = Math.max(labelWidth, EditorHudCanvas.textWidth(label, Size.SMALL));
        float valueX = x + 12 + Math.min(labelWidth + 24, w * .5f);
        float valueRoom = x + w - 30 - valueX;
        for (int i = first; i < first + visible; i++) {
            float rowY = y + 34 + (i - first) * rowPitch;
            boolean selected = i == index;
            if (selected) selectionBand(c, x + 6, rowY, w - 12, rowPitch - 2);
            // The arrow back is small; everything from the value to the end of the row goes forward.
            Rect less = new Rect(valueX - 8, rowY, 17, rowPitch), more = new Rect(less.right(), rowY, x + w - 12 - less.right(), rowPitch);
            hits.add(new Hit(new Rect(x + 6, rowY, less.x() - x - 6, rowPitch), hud.modal, EditorHud.HIT_ROW, i));
            hits.add(new Hit(less, hud.modal, EditorHud.HIT_LESS, i));
            hits.add(new Hit(more, hud.modal, EditorHud.HIT_MORE, i));
            c.text(com.openggf.game.MenuStyle.pageText(labels.get(i), Math.max(1, (int) (valueX - x - 26)), Size.SMALL.scale, ticks),
                    x + 14, rowY + 4, Size.SMALL, selected ? 0xFFFFFF : TEXT, 1);
            String value = com.openggf.game.MenuStyle.pageText(values.get(i), Math.max(1, (int) valueRoom - 20), Size.SMALL.scale, ticks);
            if (selected) {
                c.text("<", valueX, rowY + 4, Size.SMALL, hud.over(less) ? GOLD : ACCENT, 1);
                c.text(value, valueX + 10, rowY + 4, Size.SMALL, 0xFFFFFF, 1);
                c.text(">", valueX + 14 + EditorHudCanvas.textWidth(value, Size.SMALL), rowY + 4, Size.SMALL, hud.over(more) ? GOLD : ACCENT, 1);
            } else {
                c.text(value, valueX + 10, rowY + 4, Size.SMALL, TEXT_DIM, 1);
            }
        }
        scrollbar(c, x + w - 9, y + 34, visible * rowPitch - 2, first, visible, count);
        if (footLines > 0) {
            boolean rtl = com.openggf.editor.welcome.WelcomeChrome.isRtl();
            float footY = y + 38 + visible * rowPitch + 2;
            for (int i = 0; i < footLines; i++) {
                String line = wrappedFoot.get(i);
                float fx = rtl ? (x + w - 14 - EditorHudCanvas.textWidth(line, Size.SMALL)) : (x + 14);
                c.text(line, fx, footY + i * footPitch, Size.SMALL, TEXT_FAINT, 1);
            }
        }
    }

    /** Menu column widths: rows fit the widest label, then one left-aligned column of shortcut caps. */
    record MenuGeometry(float width, float labelRoom, float capColumn) { }

    static MenuGeometry menuGeometry(List<EditorHud.MenuItem> items, float layoutWidth) {
        float label = 0, caps = 0;
        for (EditorHud.MenuItem item : items) {
            if (item.header()) continue;
            label = Math.max(label, EditorHudCanvas.textWidth(item.label(), Size.SMALL));
            // One column for both presentations, so switching keyboard and pad never reflows the menu.
            if (!item.detail().isEmpty()) caps = Math.max(caps, keycapWidth(item.detail()));
            if (item.pad() != null) caps = Math.max(caps, padCapWidth(item.pad()));
        }
        float capColumn = caps == 0 ? 0 : caps + MENU_CAP_GAP;
        // List inset 6, row indent 10, label, the cap column, right inset 8 and the scrollbar lane.
        float wanted = 12 + 10 + label + capColumn + 8 + MENU_SCROLL_LANE;
        float width = Math.max(MENU_MIN_WIDTH, Math.min(layoutWidth - 40, (float) Math.ceil(wanted)));
        return new MenuGeometry(width, width - 12 - 10 - capColumn - 8 - MENU_SCROLL_LANE, caps);
    }

    private void menu(EditorHudCanvas c, EditorHudLayout layout, EditorHud hud) {
        dim(c, layout, .6f);
        float rowH = Math.max(15, EditorHudCanvas.lineHeight(Size.SMALL) + 5);
        List<EditorHud.MenuItem> items = hud.menuItems;
        MenuGeometry geometry = menuGeometry(items, layout.width());
        float w = geometry.width();
        float maxH = layout.height() - EditorHudLayout.TOP_BAR - EditorHudLayout.PROMPT_BAR - 24;
        float headerHeight = Math.max(36, EditorHudCanvas.lineHeight(Size.LARGE) + 16);
        int visible = Math.max(1, (int) ((maxH - headerHeight - 8) / rowH));
        int shown = Math.min(visible, items.size());
        float h = headerHeight + 8 + shown * rowH;
        float x = (layout.width() - w) / 2f, y = EditorHudLayout.TOP_BAR + 12 + (maxH - h) / 2f;
        c.panel(x, y, w, h, PANEL, .99f);
        hits.add(new Hit(new Rect(x, y, w, h), Modal.MENU, EditorHud.HIT_SHEET, 0));
        c.text(UiMessages.text(hud.menuSheet ? "editor.menu.main.all_commands_title" : "editor.editor_hud_painter.menu_1en33"), x + 12, y + 8, Size.LARGE, TEXT, 1);
        float target = hud.menuScroll;
        if (hud.menuIndex < target + 1) target = hud.menuIndex - 1;
        if (hud.menuIndex > target + shown - 2) target = hud.menuIndex - shown + 2;
        target = Math.max(0, Math.min(items.size() - shown, target));
        hud.menuScroll += (target - hud.menuScroll) * .35f;
        if (Math.abs(target - hud.menuScroll) < .01f) hud.menuScroll = target;
        Rect list = new Rect(x + 6, y + headerHeight, w - 12 - MENU_SCROLL_LANE, shown * rowH);
        float capX = list.right() - 6 - geometry.capColumn();
        c.clip(list);
        for (int i = Math.max(0, (int) hud.menuScroll); i < Math.min(items.size(), (int) hud.menuScroll + shown + 1); i++) {
            EditorHud.MenuItem item = items.get(i);
            float ry = list.y() + (i - hud.menuScroll) * rowH;
            if (item.header()) {
                String header = tag(item.label());
                c.text(header, list.x() + 6, ry + 4, Size.SMALL, TEXT_FAINT, 1);
                float lx = list.x() + 12 + EditorHudCanvas.textWidth(header, Size.SMALL);
                c.rect(lx, ry + 8, list.right() - lx - 6, 1, LINE, 1);
                continue;
            }
            boolean selected = i == hud.menuIndex;
            if (selected) selectionBand(c, list.x(), ry, list.w(), rowH - 1);
            c.text(com.openggf.game.MenuStyle.pageText(item.label(), Math.max(1, (int) geometry.labelRoom()), Size.SMALL.scale, (int) hud.tick),
                    list.x() + 10, ry + 3, Size.SMALL, selected ? 0xFFFFFF : TEXT, 1);
            if (hud.controllerPrompts) {
                if (item.pad() != null && item.pad().glyph() != null) glyph(c, item.pad().glyph(), capX, ry + rowH / 2, hud.pad);
                else if (item.pad() != null) keycap(c, item.pad().text(), capX, ry + rowH / 2 - .5f);
            } else if (!item.detail().isEmpty()) keycap(c, item.detail(), capX, ry + rowH / 2 - .5f);
            hit(new Rect(list.x(), ry, list.w(), rowH), list, Modal.MENU, EditorHud.HIT_MENU, i);
        }
        c.unclip();
        scrollbar(c, list.right() + 3, list.y(), list.h(), hud.menuScroll, shown, items.size());
    }

    private static void selectionBand(EditorHudCanvas c, float x, float y, float w, float h) {
        c.rect(x, y, w, h, ACCENT_DARK, 1);
        c.rect(x, y, 3, h, GOLD, 1);
    }

    /** A thin track and thumb beside a list that holds more rows than it shows. */
    private static void scrollbar(EditorHudCanvas c, float x, float y, float h, float first, int visible, int count) {
        if (count <= visible) return;
        c.rect(x, y, 2, h, LINE, .8f);
        float thumb = Math.max(10, h * visible / count);
        c.rect(x, y + (h - thumb) * Math.clamp(first / Math.max(1, count - visible), 0, 1), 2, thumb, ACCENT, 1);
    }

    /** A five-unit pixel chevron; {@code left} points it back. */
    private static void chevron(EditorHudCanvas c, float x, float y, int rgb, boolean left) {
        for (int i = 0; i < 3; i++) {
            float dx = left ? 2 - i : i;
            c.rect(x + dx, y + i, 1, 1, rgb, 1);
            if (i < 2) c.rect(x + dx, y + 4 - i, 1, 1, rgb, 1);
        }
    }

    private static void chevron(EditorHudCanvas c, float x, float y, int rgb) { chevron(c, x, y, rgb, false); }

    private static String tag(String text) { return text.toUpperCase(com.openggf.graphics.text.HostTextContext.current().locale()); }

    /** Authored enum constants (NONE, PLAYER_RIGHT) read as words; numbers and names are unchanged. */
    static String readable(Object value) {
        String text = String.valueOf(value);
        if (!text.matches("[A-Z]{2,}(_[A-Z0-9]+)*")) return text;
        String words = text.replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    // ------------------------------------------------------------------ helpers

    /** Records a pointer target, trimmed to the visible part of a scrolled list or grid. */
    void hit(Rect area, Rect visible, Modal modal, int kind, int index) {
        float left = Math.max(area.x(), visible.x()), top = Math.max(area.y(), visible.y());
        float right = Math.min(area.right(), visible.right()), bottom = Math.min(area.y() + area.h(), visible.y() + visible.h());
        if (right > left && bottom > top) hits.add(new Hit(new Rect(left, top, right - left, bottom - top), modal, kind, index));
    }

    static void dim(EditorHudCanvas c, EditorHudLayout layout, float alpha) {
        c.rect(0, EditorHudLayout.TOP_BAR, layout.width(), layout.height() - EditorHudLayout.TOP_BAR - EditorHudLayout.PROMPT_BAR,
                SHADOW, alpha);
    }

    static String entryName(LibraryKind kind, int value, LevelEditorController controller) {
        if (value < 0) return UiMessages.text("editor.library.empty_slot");
        return switch (kind) {
            case BLOCK -> UiMessages.text("editor.editor_hud_painter.block_qem7ee", Map.of("value0", String.valueOf(hex(value))));
            case CHUNK -> UiMessages.text("editor.editor_hud_painter.chunk_7hhbti", Map.of("value0", String.valueOf(hex(value))));
            case PATTERN -> UiMessages.text("editor.editor_hud_painter.pattern_1ia19oz", Map.of("value0", String.valueOf(hex(value))));
            case OBJECT -> (controller.objectPaletteOrNull() == null || value >= controller.objectPaletteOrNull().entries().size() ? UiMessages.text("editor.editor_hud_painter.object_12ydt9b") : com.openggf.editor.canvas.CanvasText.objectName(controller.objectPaletteOrNull().entries().get(value)));
            case STAMP, NONE -> "";
        };
    }

    private static String brushDetail(LibraryKind kind, LevelEditorController controller) {
        return switch (kind) {
            case BLOCK -> (controller.activeLayer() == 0 ? UiMessages.text("editor.editor_hud_painter.layer_fg_1el7r4g") : UiMessages.text("editor.editor_hud_painter.layer_bg_1el7r10"));
            case PATTERN -> {
                Integer raw = controller.selectedPatternRaw();
                yield raw == null ? "" : UiMessages.text("editor.library.palette_line", Map.of("index", (raw >>> 13) & 3));
            }
            case OBJECT -> (controller.objectPaletteOrNull() == null ? (("")) : String.valueOf((String.valueOf((UiMessages.text("editor.editor_hud_painter.subtype_s4rjc9", Map.of("value0", String.valueOf("%02X".formatted(controller.objectPaletteOrNull().selectedSubtype())))))))));
            default -> "";
        };
    }

    private static String underCursor(LevelEditorController controller, MutableLevel level) {
        if (level == null) return "";
        if (controller.depth() == EditorHierarchyDepth.BLOCK) {
            Integer block = controller.selection().selectedBlock();
            if (block == null || block >= level.getBlockCount()) return "";
            return UiMessages.text("editor.editor_hud_painter.chunk_7hhbti", Map.of("value0", String.valueOf(hex(level.getBlock(block).getChunkDesc(controller.selectedBlockCellX(), controller.selectedBlockCellY()).getChunkIndex()))));
        }
        if (controller.depth() == EditorHierarchyDepth.CHUNK) {
            Integer chunk = controller.selection().selectedChunk();
            if (chunk == null || chunk >= level.getChunkCount()) return "";
            return UiMessages.text("editor.editor_hud_painter.pattern_1ia19oz", Map.of("value0", String.valueOf(hex(level.getChunk(chunk).getPatternDesc(controller.selectedChunkCellX(), controller.selectedChunkCellY()).getPatternIndex()))));
        }
        if (controller.spawnEditMode() != EditorSpawnEditMode.TILES) {
            var selected = controller.selectedObjectSpawn();
            if (selected == null) return UiMessages.text("editor.editor_hud_painter.none_1g5zs");
            return controller.objectName(selected);
        }
        var cursor = controller.worldCursor();
        var map = level.getMap();
        int size = level.getBlockPixelSize();
        int mx = Math.max(0, Math.min(map.getWidth() - 1, cursor.x() / size));
        int my = Math.max(0, Math.min(map.getHeight() - 1, cursor.y() / size));
        return UiMessages.text("editor.editor_hud_painter.block_qem7ee", Map.of("value0", String.valueOf(hex(Byte.toUnsignedInt(map.getValue(controller.activeLayer(), mx, my))))));
    }

    private static boolean contains(int[] values, int value) {
        for (int v : values) if (v == value) return true;
        return false;
    }

    static String hex(Integer value) {
        return value == null ? "-" : "$" + Integer.toHexString(value).toUpperCase(Locale.ROOT);
    }

    @Override
    public void close() {
        library.close();
        if (overview != null) overview.close();
        atlas.close();
        ghostAtlas.close();
        objectArt.close();
    }
}

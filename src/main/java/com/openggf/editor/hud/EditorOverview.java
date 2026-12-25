package com.openggf.editor.hud;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.hud.EditorHud.Glyph;
import com.openggf.editor.hud.EditorHud.Hit;
import com.openggf.editor.hud.EditorHud.Modal;
import com.openggf.editor.hud.EditorHud.Prompt;
import com.openggf.editor.hud.EditorHudCanvas.Size;
import com.openggf.editor.hud.EditorHudLayout.Rect;
import com.openggf.editor.hud.LevelOverview.Entry;
import com.openggf.editor.hud.LevelOverview.View;
import com.openggf.i18n.UiMessages;

import java.util.ArrayList;
import java.util.List;

import static com.openggf.editor.hud.EditorHudPad.Button.*;
import static com.openggf.editor.hud.EditorHudTheme.*;
import static com.openggf.platform.Keys.*;

/**
 * The whole level on one page, for seeing how it all hangs together and going anywhere in it at once,
 * and a small copy in the corner of a roomy level view. The picture is only drawn again after an edit.
 */
final class EditorOverview implements AutoCloseable {
    /** Windows narrower than this keep the corner of the level view free, and its button small. */
    static final int ROOMY = 480;
    private static final int CORNER_WIDTH = 176, CORNER_HEIGHT = 60;
    /** An edit shows in the corner this many ticks later, so letting go of a brush never waits for it. */
    private static final int SETTLED = 12;

    private static final String[] MAP = {
            "XXXXXXXXXXXXX",
            "X...........X",
            "X..XXXX.....X",
            "X..X..X.....X",
            "X..XXXX..XX.X",
            "X.......X..XX",
            "X..XX..X....X",
            "XXX..XX.....X",
            "XXXXXXXXXXXXX"};
    private final EditorHud hud;
    private final LevelOverview page = new LevelOverview(), corner = new LevelOverview();
    /** The middle of the view the creator would go to. */
    private double aimX, aimY;
    private boolean held, cornerHeld;
    private int goal;

    EditorOverview(EditorHud hud) { this.hud = hud; }

    // ------------------------------------------------------------------ the page

    /** Starts at what the level view shows. */
    void open() {
        View now = LevelOverview.view(hud.controller());
        aimX = now.x() + now.w() / 2;
        aimY = now.y() + now.h() / 2;
        held = false;
        goal = -1;
        page.look(hud.controller(), hud.tick, 0);
    }

    void update(InputHandler input, EditorHudPad pad, boolean click) {
        Hit hit = hud.hitAt(Modal.OVERVIEW);
        boolean moved = hud.pointerMoved();
        if (click && hit == null) { hud.closeModal(); return; }
        if (click && hit.kind() == EditorHud.HIT_MAP) held = true;
        // The frame comes along with the pointer, held or not; letting go of it is arriving.
        if (held || moved && hit != null && hit.kind() == EditorHud.HIT_MAP) {
            aimX = page.worldX(hud.pointerX());
            aimY = page.worldY(hud.pointerY());
        }
        if (held) {
            if (!input.isMouseButtonDown(GLFW_MOUSE_BUTTON_LEFT)) go();
            return;
        }
        if (pad.pressed(SOUTH) || MenuInput.accept(input) || input.isKeyPressed(GLFW_KEY_SPACE)) { go(); return; }
        if (pad.pressed(EAST) || MenuInput.back(input) || input.isKeyPressed(GLFW_KEY_W)) { hud.closeModal(); return; }
        if (pad.pressed(LB) || input.isKeyPressed(GLFW_KEY_HOME)) toStart();
        if (pad.pressed(RB) || input.isKeyPressed(GLFW_KEY_END)) toGoal();
        if (pad.pressed(WEST) || input.isKeyPressed(GLFW_KEY_M)) hud.controller().canvasView().toggleCornerMap();
        float[] stick = pad.leftStick(), fast = pad.rightStick();
        double x = stick[0] + fast[0] * 2.5, y = stick[1] + fast[1] * 2.5;
        if (input.isKeyDown(GLFW_KEY_LEFT) || pad.held(DPAD_LEFT)) x--;
        if (input.isKeyDown(GLFW_KEY_RIGHT) || pad.held(DPAD_RIGHT)) x++;
        if (input.isKeyDown(GLFW_KEY_UP) || pad.held(DPAD_UP)) y--;
        if (input.isKeyDown(GLFW_KEY_DOWN) || pad.held(DPAD_DOWN)) y++;
        // From one end to the other in a second and a half, however long the level is.
        double speed = Math.max(page.width(), page.height()) / 90.0;
        aimX = Math.clamp(aimX + x * speed, 0, page.width());
        aimY = Math.clamp(aimY + y * speed, 0, page.height());
    }

    private void go() {
        held = false;
        hud.closeModal();
        page.go(hud.controller(), aimX, aimY);
    }

    private void toStart() {
        if (page.start() == null) return;
        aimX = page.start()[0];
        aimY = page.start()[1];
    }

    /** One goal after the other, where there are several. */
    private void toGoal() {
        var goals = page.goals();
        if (goals.isEmpty()) return;
        goal = (goal + 1) % goals.size();
        aimX = goals.get(goal).x();
        aimY = goals.get(goal).y();
    }

    List<Prompt> prompts(boolean roomy) {
        var prompts = new ArrayList<Prompt>(6);
        prompts.add(new Prompt(Glyph.LSTICK, EditorCanvasInfo.arrows(), UiMessages.text("editor.editor_hud.move_1fj75")));
        if (page.start() != null) prompts.add(new Prompt(Glyph.LB, "Home", UiMessages.text("editor.overview.start"), this::toStart));
        if (!page.goals().isEmpty()) prompts.add(new Prompt(Glyph.RB, "End", UiMessages.text("editor.overview.goal"), this::toGoal));
        if (roomy) prompts.add(new Prompt(Glyph.WEST, "M", hud.controller().canvasView().cornerMap() ? UiMessages.text("editor.overview.prompt.hide_corner")
                : UiMessages.text("editor.overview.prompt.show_corner"), hud.controller().canvasView()::toggleCornerMap));
        prompts.add(new Prompt(Glyph.SOUTH, "Enter", UiMessages.text("editor.overview.prompt.go"), this::go));
        prompts.add(new Prompt(Glyph.EAST, "Esc", UiMessages.text("editor.editor_hud.close_12tjh4"), hud::closeModal));
        return prompts;
    }

    void draw(EditorHudCanvas c, EditorHudLayout layout, List<Hit> hits) {
        Rect sheet = layout.sheet();
        EditorHudPainter.dim(c, layout, .6f);
        c.panel(sheet.x(), sheet.y(), sheet.w(), sheet.h(), PANEL, .99f);
        hits.add(new Hit(sheet, Modal.OVERVIEW, EditorHud.HIT_SHEET, 0));
        Size heading = layout.height() < 300 ? Size.BODY : EditorHudCanvas.headingSize();
        String title = UiMessages.text("editor.overview.title");
        float top = sheet.y() + 6 + EditorHudCanvas.lineHeight(heading), left = sheet.x() + 12;
        c.middleText(title, left, sheet.y() + 5 + EditorHudCanvas.lineHeight(heading) / 2f, heading, TEXT, 1);
        page.look(hud.controller(), hud.tick, 0);
        float right = left + EditorHudCanvas.textWidth(title, heading) + 16;
        String size = page.size();
        float room = sheet.right() - 12 - right, w = Math.min(room, EditorHudCanvas.textWidth(size, Size.SMALL));
        if (room > 40) c.middleText(EditorHudCanvas.fit(size, room, Size.SMALL), sheet.right() - 12 - w, sheet.y() + 5 + EditorHudCanvas.lineHeight(heading) / 2f, Size.SMALL, TEXT_DIM, 1);
        float bottom = legend(c, sheet) - 6;
        page.fit(new Rect(sheet.x() + 8, top + 6, sheet.w() - 16, Math.max(8, bottom - top - 6)), layout.uiScale(), false);
        picture(c, page, layout);
        Rect area = page.area();
        c.frame(area.x() - 1, area.y() - 1, area.w() + 2, area.h() + 2, 1, LINE, 1);
        page.marks(EditorHudPainter.port(c), 7);
        View now = LevelOverview.view(hud.controller());
        Rect here = page.frame(now), there = page.frame(new View(Math.clamp(aimX - now.w() / 2, 0, Math.max(0, page.width() - now.w())),
                Math.clamp(aimY - now.h() / 2, 0, Math.max(0, page.height() - now.h())), now.w(), now.h()));
        c.frame(here.x(), here.y(), here.w(), here.h(), 1, 0xFFFFFF, .7f);
        c.rect(there.x(), there.y(), there.w(), there.h(), GOLD, held ? .3f : .15f);
        c.frame(there.x() - 1, there.y() - 1, there.w() + 2, there.h() + 2, 1, SHADOW, .8f);
        c.frame(there.x(), there.y(), there.w(), there.h(), layout.width() < ROOMY ? 1 : 2, GOLD, .8f + .2f * (float) Math.sin(hud.tick * .12));
        // A little more than the picture, so its very edge can be reached.
        hits.add(new Hit(area.inset(-6), Modal.OVERVIEW, EditorHud.HIT_MAP, 0));
    }

    private static void picture(EditorHudCanvas c, LevelOverview level, EditorHudLayout layout) {
        Rect area = level.area();
        c.rect(area.x(), area.y(), area.w(), area.h(), TILE, 1);
        c.image(level.picture(layout.uiScale()), area.x(), area.y(), area.w(), area.h(), 0, 0, 1, 1, 1);
    }

    /** What the colours mean; returns where it begins. */
    private float legend(EditorHudCanvas c, Rect sheet) {
        var rows = new ArrayList<List<Entry>>();
        float room = sheet.w() - 24, used = room + 1;
        for (Entry entry : page.legend()) {
            float w = EditorHudCanvas.textWidth(entry.label(), Size.SMALL) + 22;
            if (used + w > room) { rows.add(new ArrayList<>()); used = 0; }
            rows.getLast().add(entry);
            used += w;
        }
        float pitch = EditorHudCanvas.lineHeight(Size.SMALL) + 3, top = sheet.bottom() - 6 - rows.size() * pitch;
        for (int i = 0; i < rows.size(); i++) {
            float width = -12, centre = top + i * pitch + pitch / 2;
            for (Entry entry : rows.get(i)) width += EditorHudCanvas.textWidth(entry.label(), Size.SMALL) + 22;
            float x = sheet.x() + (sheet.w() - width) / 2;
            for (Entry entry : rows.get(i)) {
                c.rect(x, centre - 2.5f, 5, 5, entry.colour(), 1);
                c.middleText(entry.label(), x + 9, centre, Size.SMALL, TEXT_DIM, 1);
                x += EditorHudCanvas.textWidth(entry.label(), Size.SMALL) + 22;
            }
        }
        return top;
    }

    // ------------------------------------------------------------------ the corner of the level view

    /** The button to the page and, where there is room, the small map: the view follows a press on it at once. */
    void drawCorner(EditorHudCanvas c, EditorHudLayout layout, List<Hit> hits) {
        LevelEditorController controller = hud.controller();
        float right = layout.width() - 6, top = EditorHudLayout.TOP_BAR + 5;
        boolean roomy = layout.width() >= ROOMY;
        if (roomy && controller.canvasView().cornerMap()) {
            corner.look(controller, hud.tick, SETTLED);
            corner.fit(new Rect(right - 4 - CORNER_WIDTH, top + 4, CORNER_WIDTH, CORNER_HEIGHT), layout.uiScale(), true);
            Rect panel = corner.area().inset(-4);
            c.panel(panel.x(), panel.y(), panel.w(), panel.h(), PANEL, .92f);
            picture(c, corner, layout);
            corner.marks(EditorHudPainter.port(c), 5);
            Rect here = corner.frame(LevelOverview.view(controller));
            c.frame(here.x() - 1, here.y() - 1, here.w() + 2, here.h() + 2, 1, SHADOW, .7f);
            c.frame(here.x(), here.y(), here.w(), here.h(), 1, cornerHeld ? GOLD : 0xFFFFFF, 1);
            hits.add(new Hit(panel, Modal.NONE, EditorHud.HIT_CORNER, 0));
            top = panel.bottom() + 3;
        }
        String label = UiMessages.text("editor.overview.title");
        float cap = hud.controllerPrompts ? EditorHudPainter.glyphWidthOf(Glyph.BUMPERS) + 2 + EditorHudPainter.glyphWidthOf(Glyph.NORTH) : EditorHudPainter.keycapWidth("W");
        float w = 6 + 13 + 5 + (roomy ? EditorHudCanvas.textWidth(label, Size.SMALL) + 6 : 0) + cap + 5;
        Rect button = new Rect(right - w, top, w, 17);
        c.panel(button.x(), button.y(), button.w(), button.h(), hud.modal == Modal.NONE && hud.over(button) ? PANEL_HIGHLIGHT : PANEL, .92f);
        float centre = button.y() + button.h() / 2, x = button.x() + 6;
        EditorObjectIcons.icon(c, MAP, x, centre - 4.5f, 13, 9, TEXT_DIM);
        x += 18;
        if (roomy) { c.middleText(label, x, centre, Size.SMALL, TEXT, 1); x += EditorHudCanvas.textWidth(label, Size.SMALL) + 6; }
        if (hud.controllerPrompts) EditorHudPainter.glyph(c, Glyph.NORTH, x + EditorHudPainter.glyph(c, Glyph.BUMPERS, x, centre, hud) + 2, centre, hud);
        else EditorHudPainter.keycap(c, "W", x, centre);
        hits.add(new Hit(button, Modal.NONE, EditorHud.HIT_OVERVIEW, 0));
    }

    /** Takes a press on the small map and keeps the view under the pointer until it is let go; true while it does. */
    boolean updateCorner(InputHandler input, Hit clicked) {
        if (clicked != null && clicked.kind() == EditorHud.HIT_CORNER) cornerHeld = input.isMouseButtonDown(GLFW_MOUSE_BUTTON_LEFT);
        else if (!cornerHeld) return false;
        if (!cornerHeld) return true;
        LevelOverview.show(hud.controller(), corner.worldX(hud.pointerX()), corner.worldY(hud.pointerY()));
        cornerHeld = input.isMouseButtonDown(GLFW_MOUSE_BUTTON_LEFT);
        return true;
    }

    @Override
    public void close() {
        page.close();
        corner.close();
    }
}

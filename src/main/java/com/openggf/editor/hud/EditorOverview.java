package com.openggf.editor.hud;

import com.openggf.camera.Camera;
import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.canvas.CanvasText;
import com.openggf.editor.canvas.EditorReach;
import com.openggf.editor.canvas.LevelMarks;
import com.openggf.editor.hud.EditorHud.Glyph;
import com.openggf.editor.hud.EditorHud.Hit;
import com.openggf.editor.hud.EditorHud.Modal;
import com.openggf.editor.hud.EditorHud.Prompt;
import com.openggf.editor.hud.EditorHudCanvas.Size;
import com.openggf.editor.hud.EditorHudLayout.Rect;
import com.openggf.editor.project.EditorLevelCheck;
import com.openggf.game.session.EditorCursorState;
import com.openggf.game.session.SessionManager;
import com.openggf.i18n.UiMessages;
import com.openggf.level.MutableLevel;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.graphics.PngTextureLoader;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.openggf.editor.hud.EditorHudPad.Button.*;
import static com.openggf.editor.hud.EditorHudTheme.*;
import static com.openggf.platform.Keys.*;

/**
 * The whole level on one page, for seeing how it all hangs together and going anywhere in it at once,
 * and a small copy in the corner of a roomy level view. The picture is only drawn again after an edit.
 */
final class EditorOverview implements AutoCloseable {
    private static final int START = GOOD, LIMIT = 0xFF9BDD, WATER = 0x4C9AFF, OBJECT = 0xFF9D5C, RING = 0xFFE27A;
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
    private static final String[] FLAG = {
            "XXXXX..",
            "XXXXXXX",
            "XXXXXXX",
            "XXXXX..",
            "X......",
            "X......",
            "X......"};
    private static final String[] FINISH = {
            "XXXXXXX",
            "XX.X.XX",
            "X.X.X.X",
            "XXXXXXX",
            "X......",
            "X......",
            "X......"};

    private final EditorHud hud;
    private final Sheet page = new Sheet(), corner = new Sheet();
    /** The middle of the view the creator would go to. */
    private double aimX, aimY;
    private boolean held, cornerHeld;
    private int goal;

    EditorOverview(EditorHud hud) { this.hud = hud; }

    // ------------------------------------------------------------------ what there is

    /** What the level view shows now, in pixels of the level. */
    private record View(double x, double y, double w, double h) { }

    private View view() {
        LevelEditorController controller = hud.controller();
        var navigation = controller.canvasView();
        double w = navigation.worldOffset(navigation.viewWidth()), h = navigation.worldOffset(navigation.clearHeight());
        var editor = SessionManager.getCurrentEditorMode();
        Camera camera = editor == null ? null : editor.getCamera();
        if (camera == null) return new View(controller.worldCursor().x() - w / 2, controller.worldCursor().y() - h / 2, w, h);
        return new View(Short.toUnsignedInt(camera.getXCopy()), camera.getYCopy(), w, h);
    }

    /** The marks of a level: what the camera shows, the water, where the player starts and every goal. */
    private record Places(int left, int top, int right, int bottom, Integer water, int[] start, List<ObjectSpawn> goals) { }

    private static Places places(LevelEditorController controller, MutableLevel level) {
        LevelMarks marks = controller.levelMarks();
        if (marks != null && controller.projects().document().level() == level) {
            var edges = marks.edges();
            return new Places(edges.x(), edges.y(), edges.right(), edges.bottom(), marks.water(),
                    new int[] {marks.startX(), marks.startY()}, EditorLevelCheck.findGoals(controller.projects().document()));
        }
        int size = level.getBlockPixelSize(), right = Math.min(level.getMap().getWidth() * size, level.getMaxX() + 320),
                bottom = Math.min(level.getMap().getHeight() * size, level.getMaxY() + 224);
        var world = SessionManager.getCurrentWorldSession();
        return new Places(Math.max(0, level.getMinX()), Math.max(0, level.getMinY()), right, bottom, null,
                world == null ? null : world.getGameModule().getZoneRegistry().getStartPosition(world.getCurrentZone(), world.getCurrentAct()),
                world == null ? List.of() : level.getObjects().stream()
                        .filter(spawn -> EditorLevelCheck.isGoal(world.getGameModule().getGameId(), spawn)).toList());
    }

    /** One picture of the level and where it lies in the window. */
    private static final class Sheet {
        private final LevelMapPicture tiles = new LevelMapPicture();
        private MutableLevel level;
        private int edits = -1, history = -1, across, down, texture;
        private long changed;
        private Places places;
        private boolean objects, rings, marked;
        private Set<EditorReach.Kind> hidden = Set.of();
        /** The part of the map that is shown, in pixels of the level. */
        private int width = 1, height = 1;
        private Rect area = new Rect(0, 0, 1, 1);

        /** Finds out where everything is after an edit; false while a recent one may still go on. */
        private boolean look(LevelEditorController controller, long tick, int patience) {
            MutableLevel now = controller.currentLevel();
            boolean fresh = now != level;
            // What a creator has hidden while building is not on the map either.
            var reach = controller.reach();
            boolean same = hidden.equals(reach.hidden());
            if (!fresh && same && edits == controller.editGeneration() && history == controller.historyRevision()) { changed = tick; return false; }
            if (!fresh && same && tick - changed < patience) return false;
            hidden = Set.copyOf(reach.hidden());
            level = now;
            edits = controller.editGeneration();
            history = controller.historyRevision();
            changed = tick;
            places = places(controller, level);
            var map = level.getMap();
            int size = level.getBlockPixelSize(), right = places.right(), bottom = places.bottom();
            for (int y = 0; y < map.getHeight(); y++) for (int x = 0; x < map.getWidth(); x++) if (map.getValue(0, x, y) != 0) {
                right = Math.max(right, (x + 1) * size);
                bottom = Math.max(bottom, (y + 1) * size);
            }
            for (var spawn : level.getObjects()) { right = Math.max(right, spawn.x() + 1); bottom = Math.max(bottom, spawn.y() + 1); }
            // The unused end of a roomy map would only make the rest smaller.
            width = Math.clamp(Math.ceilDiv(right, size), 1, map.getWidth()) * size;
            height = Math.clamp(Math.ceilDiv(bottom, size), 1, map.getHeight()) * size;
            objects = reach.shows(EditorReach.Kind.OBJECTS) && !level.getObjects().isEmpty();
            rings = reach.shows(EditorReach.Kind.RINGS) && !level.getRings().isEmpty();
            marked = reach.shows(EditorReach.Kind.MARKS);
            return true;
        }

        /** Fits the level into {@code room}, never larger than life, on whole pixels of the window. */
        private void fit(Rect room, int uiScale, boolean right) {
            float scale = Math.min(1f / uiScale, Math.min(room.w() / width, room.h() / height));
            float w = Math.max(1, Math.round(width * scale * uiScale)) / (float) uiScale, h = Math.max(1, Math.round(height * scale * uiScale)) / (float) uiScale;
            float x = right ? room.right() - w : room.x() + (room.w() - w) / 2, y = right ? room.y() : room.y() + (room.h() - h) / 2;
            area = new Rect(Math.round(x * uiScale) / (float) uiScale, Math.round(y * uiScale) / (float) uiScale, w, h);
        }

        private void draw(EditorHudCanvas c, int uiScale, boolean changedNow) {
            int w = Math.round(area.w() * uiScale), h = Math.round(area.h() * uiScale);
            if (changedNow || texture == 0 || w != across || h != down) {
                across = w;
                down = h;
                int size = level.getBlockPixelSize();
                byte[] picture = tiles.draw(level, width / size, height / size, w, h);
                int dot = Math.max(2, Math.round(uiScale * 1.5f));
                if (rings) for (var ring : level.getRings()) dot(picture, ring.x(), ring.y(), dot, RING);
                if (objects) for (var spawn : level.getObjects()) dot(picture, spawn.x(), spawn.y(), dot + 1, OBJECT);
                PngTextureLoader.deleteTexture(texture);
                texture = EditorHudCanvas.upload(w, h, picture);
            }
            c.rect(area.x(), area.y(), area.w(), area.h(), TILE, 1);
            c.image(texture, area.x(), area.y(), area.w(), area.h(), 0, 0, 1, 1, 1);
        }

        private void dot(byte[] picture, int x, int y, int size, int colour) {
            LevelMapPicture.dot(picture, across, down, (int) ((long) x * across / width), (int) ((long) y * down / height), size, colour);
        }

        private float x(double world) { return area.x() + (float) Math.clamp(world / width, 0, 1) * area.w(); }
        private float y(double world) { return area.y() + (float) Math.clamp(world / height, 0, 1) * area.h(); }
        private double worldX(double x) { return Math.clamp((x - area.x()) / area.w(), 0, 1) * width; }
        private double worldY(double y) { return Math.clamp((y - area.y()) / area.h(), 0, 1) * height; }

        /** Camera limits, water, start and goals over the picture. */
        private void marks(EditorHudCanvas c, float flag) {
            if (!marked) return;
            float left = x(places.left()), top = y(places.top()), right = x(places.right()), bottom = y(places.bottom());
            if (places.water() != null && places.water() < height) {
                float surface = y(places.water());
                c.rect(area.x(), surface, area.w(), area.bottom() - surface, WATER, .25f);
                c.rect(area.x(), surface, area.w(), 1, WATER, 1);
            }
            c.rect(area.x(), area.y(), area.w(), top - area.y(), SHADOW, .5f);
            c.rect(area.x(), bottom, area.w(), area.bottom() - bottom, SHADOW, .5f);
            c.rect(area.x(), top, left - area.x(), bottom - top, SHADOW, .5f);
            c.rect(right, top, area.right() - right, bottom - top, SHADOW, .5f);
            c.frame(left, top, right - left, bottom - top, 1, LIMIT, .8f);
            for (var spawn : places.goals()) flag(c, FINISH, x(spawn.x()), y(spawn.y()), flag, 0xFFFFFF);
            if (places.start() != null) flag(c, FLAG, x(places.start()[0]), y(places.start()[1]), flag, START);
        }

        /** Its pole stands on the spot. */
        private static void flag(EditorHudCanvas c, String[] rows, float x, float y, float size, int colour) {
            c.rect(x - 1, y - size - 1, size + 2, size + 2, SHADOW, .6f);
            EditorObjectIcons.icon(c, rows, x, y - size, size, size, colour);
        }

        /** The part of the level {@code at} covers, never too small to find. */
        private Rect frame(View at) {
            float left = x(at.x()), top = y(at.y()), right = x(at.x() + at.w()), bottom = y(at.y() + at.h());
            float w = Math.max(6, right - left), h = Math.max(5, bottom - top);
            return new Rect(Math.min((left + right - w) / 2, area.right() - w), Math.min((top + bottom - h) / 2, area.bottom() - h), w, h);
        }

        private void close() {
            PngTextureLoader.deleteTexture(texture);
            texture = 0;
        }
    }

    // ------------------------------------------------------------------ the page

    /** Starts at what the level view shows. */
    void open() {
        View now = view();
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
        double speed = Math.max(page.width, page.height) / 90.0;
        aimX = Math.clamp(aimX + x * speed, 0, page.width);
        aimY = Math.clamp(aimY + y * speed, 0, page.height);
    }

    private void go() {
        held = false;
        hud.closeModal();
        hud.controller().setWorldCursor(new EditorCursorState((int) Math.min(aimX, page.width - 1), (int) Math.min(aimY, page.height - 1)));
    }

    private void toStart() {
        if (page.places.start() == null) return;
        aimX = page.places.start()[0];
        aimY = page.places.start()[1];
    }

    /** One goal after the other, where there are several. */
    private void toGoal() {
        var goals = page.places.goals();
        if (goals.isEmpty()) return;
        goal = (goal + 1) % goals.size();
        aimX = goals.get(goal).x();
        aimY = goals.get(goal).y();
    }

    List<Prompt> prompts(boolean roomy) {
        var prompts = new ArrayList<Prompt>(6);
        prompts.add(new Prompt(Glyph.LSTICK, EditorCanvasInfo.arrows(), UiMessages.text("editor.editor_hud.move_1fj75")));
        if (page.places != null && page.places.start() != null) prompts.add(new Prompt(Glyph.LB, "Home", UiMessages.text("editor.overview.start"), this::toStart));
        if (page.places != null && !page.places.goals().isEmpty()) prompts.add(new Prompt(Glyph.RB, "End", UiMessages.text("editor.overview.goal"), this::toGoal));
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
        boolean changed = page.look(hud.controller(), hud.tick, 0);
        float right = left + EditorHudCanvas.textWidth(title, heading) + 16;
        String size = UiMessages.text("editor.overview.size", Map.of("width", CanvasText.number(page.width), "height", CanvasText.number(page.height)));
        float room = sheet.right() - 12 - right, w = Math.min(room, EditorHudCanvas.textWidth(size, Size.SMALL));
        if (room > 40) c.middleText(EditorHudCanvas.fit(size, room, Size.SMALL), sheet.right() - 12 - w, sheet.y() + 5 + EditorHudCanvas.lineHeight(heading) / 2f, Size.SMALL, TEXT_DIM, 1);
        float bottom = legend(c, sheet) - 6;
        page.fit(new Rect(sheet.x() + 8, top + 6, sheet.w() - 16, Math.max(8, bottom - top - 6)), layout.uiScale(), false);
        page.draw(c, layout.uiScale(), changed);
        Rect area = page.area;
        c.frame(area.x() - 1, area.y() - 1, area.w() + 2, area.h() + 2, 1, LINE, 1);
        page.marks(c, 7);
        View now = view();
        Rect here = page.frame(now), there = page.frame(new View(Math.clamp(aimX - now.w() / 2, 0, Math.max(0, page.width - now.w())),
                Math.clamp(aimY - now.h() / 2, 0, Math.max(0, page.height - now.h())), now.w(), now.h()));
        c.frame(here.x(), here.y(), here.w(), here.h(), 1, 0xFFFFFF, .7f);
        c.rect(there.x(), there.y(), there.w(), there.h(), GOLD, held ? .3f : .15f);
        c.frame(there.x() - 1, there.y() - 1, there.w() + 2, there.h() + 2, 1, SHADOW, .8f);
        c.frame(there.x(), there.y(), there.w(), there.h(), layout.width() < ROOMY ? 1 : 2, GOLD, .8f + .2f * (float) Math.sin(hud.tick * .12));
        // A little more than the picture, so its very edge can be reached.
        hits.add(new Hit(area.inset(-6), Modal.OVERVIEW, EditorHud.HIT_MAP, 0));
    }

    private record Entry(int colour, String label) { }

    /** What the colours mean, for what this level has; returns where it begins. */
    private float legend(EditorHudCanvas c, Rect sheet) {
        var entries = new ArrayList<Entry>(6);
        entries.add(new Entry(GOLD, UiMessages.text("editor.overview.legend.view")));
        if (page.marked && page.places.start() != null) entries.add(new Entry(START, UiMessages.text("editor.overview.start")));
        if (page.marked && !page.places.goals().isEmpty()) entries.add(new Entry(0xFFFFFF, UiMessages.text("editor.overview.goal")));
        if (page.marked) entries.add(new Entry(LIMIT, UiMessages.text("editor.overview.legend.camera")));
        if (page.objects) entries.add(new Entry(OBJECT, UiMessages.text("editor.editor_hud.objects_2z9is")));
        if (page.rings) entries.add(new Entry(RING, UiMessages.text("editor.editor_hud.rings_1b0ieb")));
        if (page.marked && page.places.water() != null) entries.add(new Entry(WATER, UiMessages.text("editor.overview.legend.water")));
        var rows = new ArrayList<List<Entry>>();
        float room = sheet.w() - 24, used = room + 1;
        for (Entry entry : entries) {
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
            boolean changed = corner.look(controller, hud.tick, SETTLED);
            corner.fit(new Rect(right - 4 - CORNER_WIDTH, top + 4, CORNER_WIDTH, CORNER_HEIGHT), layout.uiScale(), true);
            Rect area = corner.area, panel = area.inset(-4);
            c.panel(panel.x(), panel.y(), panel.w(), panel.h(), PANEL, .92f);
            corner.draw(c, layout.uiScale(), changed);
            corner.marks(c, 5);
            Rect here = corner.frame(view());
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
        View now = view();
        float zoom = hud.controller().canvasView().zoom();
        hud.controller().canvasView().panBy((corner.worldX(hud.pointerX()) - now.w() / 2 - now.x()) * zoom, (corner.worldY(hud.pointerY()) - now.h() / 2 - now.y()) * zoom);
        cornerHeld = input.isMouseButtonDown(GLFW_MOUSE_BUTTON_LEFT);
        return true;
    }

    @Override
    public void close() {
        page.close();
        corner.close();
    }
}

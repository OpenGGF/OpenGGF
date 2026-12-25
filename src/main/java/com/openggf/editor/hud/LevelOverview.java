package com.openggf.editor.hud;

import com.openggf.camera.Camera;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.canvas.CanvasText;
import com.openggf.editor.canvas.EditorReach;
import com.openggf.editor.canvas.LevelMarks;
import com.openggf.editor.hud.EditorHudLayout.Rect;
import com.openggf.editor.project.EditorLevelCheck;
import com.openggf.editor.welcome.EditorWelcomeOverlayPainter.CanvasPort;
import com.openggf.game.session.EditorCursorState;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.PngTextureLoader;
import com.openggf.i18n.UiMessages;
import com.openggf.level.MutableLevel;
import com.openggf.level.objects.ObjectSpawn;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.openggf.editor.hud.EditorHudTheme.*;

/**
 * A small picture of the whole level with what matters in it, where it lies on the screen, and the ways to go somewhere
 * by it. Every front end shows this one; the picture is only drawn again after an edit.
 */
public final class LevelOverview implements AutoCloseable {
    private static final int START = GOOD, LIMIT = 0xFF9BDD, WATER = 0x4C9AFF, OBJECT = 0xFF9D5C, RING = 0xFFE27A;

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

    /** A part of the level, in its pixels. */
    public record View(double x, double y, double w, double h) { }

    /** What a colour of the picture means. */
    public record Entry(int colour, String label) { }

    private final LevelMapPicture tiles = new LevelMapPicture();
    private MutableLevel level;
    private int edits = -1, history = -1, across, down, texture;
    private long changed;
    /** The picture no longer shows the level as it is. */
    private boolean stale;
    private Places places;
    private boolean objects, rings, marked;
    private Set<EditorReach.Kind> hidden = Set.of();
    /** The part of the map that is shown, in pixels of the level. */
    private int width = 1, height = 1;
    private Rect area = new Rect(0, 0, 1, 1);

    // ------------------------------------------------------------------ what there is

    /** What the level view shows now. */
    public static View view(LevelEditorController controller) {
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

    /**
     * Finds out where everything is after an edit; to be called before anything else here. {@code tick} counts the front
     * end's ticks: an edit is waited out for {@code patience} of them, so that letting go of a brush never waits for this.
     */
    public void look(LevelEditorController controller, long tick, int patience) {
        MutableLevel now = controller.currentLevel();
        boolean fresh = now != level;
        // What a creator has hidden while building is not on the map either.
        var reach = controller.reach();
        boolean same = hidden.equals(reach.hidden());
        if (!fresh && same && edits == controller.editGeneration() && history == controller.historyRevision()) { changed = tick; return; }
        if (!fresh && same && tick - changed < patience) return;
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
        stale = true;
    }

    /** The size of the level in words. */
    public String size() {
        return UiMessages.text("editor.overview.size", Map.of("width", CanvasText.number(width), "height", CanvasText.number(height)));
    }

    public int width() { return width; }
    public int height() { return height; }
    /** Where the player starts, or null where that is not known. */
    public int[] start() { return places == null ? null : places.start(); }
    public List<ObjectSpawn> goals() { return places == null ? List.of() : places.goals(); }

    /** What the colours mean, for what this level has. */
    public List<Entry> legend() {
        var entries = new ArrayList<Entry>(7);
        entries.add(new Entry(GOLD, UiMessages.text("editor.overview.legend.view")));
        if (marked && places.start() != null) entries.add(new Entry(START, UiMessages.text("editor.overview.start")));
        if (marked && !places.goals().isEmpty()) entries.add(new Entry(0xFFFFFF, UiMessages.text("editor.overview.goal")));
        if (marked) entries.add(new Entry(LIMIT, UiMessages.text("editor.overview.legend.camera")));
        if (objects) entries.add(new Entry(OBJECT, UiMessages.text("editor.editor_hud.objects_2z9is")));
        if (rings) entries.add(new Entry(RING, UiMessages.text("editor.editor_hud.rings_1b0ieb")));
        if (marked && places.water() != null) entries.add(new Entry(WATER, UiMessages.text("editor.overview.legend.water")));
        return entries;
    }

    // ------------------------------------------------------------------ on the screen

    /**
     * Fits the level into {@code room}, never larger than life, on whole pixels of the window; {@code pixels} of them
     * make one unit of the front end.
     */
    public void fit(Rect room, float pixels, boolean right) {
        float scale = Math.min(1 / pixels, Math.min(room.w() / width, room.h() / height));
        float w = Math.max(1, Math.round(width * scale * pixels)) / pixels, h = Math.max(1, Math.round(height * scale * pixels)) / pixels;
        float x = right ? room.right() - w : room.x() + (room.w() - w) / 2, y = right ? room.y() : room.y() + (room.h() - h) / 2;
        area = new Rect(Math.round(x * pixels) / pixels, Math.round(y * pixels) / pixels, w, h);
    }

    /** Where the level lies on the screen. */
    public Rect area() { return area; }

    /** The picture for {@link #area} as a texture, transparent where the level has nothing. */
    public int picture(float pixels) {
        int w = Math.round(area.w() * pixels), h = Math.round(area.h() * pixels);
        if (!stale && texture != 0 && w == across && h == down) return texture;
        stale = false;
        across = w;
        down = h;
        int size = level.getBlockPixelSize();
        byte[] picture = tiles.draw(level, width / size, height / size, w, h);
        int dot = Math.max(2, Math.round(pixels * 1.5f));
        if (rings) for (var ring : level.getRings()) dot(picture, ring.x(), ring.y(), dot, RING);
        if (objects) for (var spawn : level.getObjects()) dot(picture, spawn.x(), spawn.y(), dot + 1, OBJECT);
        PngTextureLoader.deleteTexture(texture);
        return texture = EditorHudCanvas.upload(w, h, picture);
    }

    private void dot(byte[] picture, int x, int y, int size, int colour) {
        LevelMapPicture.dot(picture, across, down, (int) ((long) x * across / width), (int) ((long) y * down / height), size, colour);
    }

    private float x(double world) { return area.x() + (float) Math.clamp(world / width, 0, 1) * area.w(); }
    private float y(double world) { return area.y() + (float) Math.clamp(world / height, 0, 1) * area.h(); }
    public double worldX(double x) { return Math.clamp((x - area.x()) / area.w(), 0, 1) * width; }
    public double worldY(double y) { return Math.clamp((y - area.y()) / area.h(), 0, 1) * height; }

    /** Camera limits, water, start and goals over the picture, with flags of the size {@code flag}. */
    public void marks(CanvasPort c, float flag) {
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
    private static void flag(CanvasPort c, String[] rows, float x, float y, float size, int colour) {
        c.rect(x - 1, y - size - 1, size + 2, size + 2, SHADOW, .6f);
        EditorObjectIcons.icon(c, rows, x, y - size, size, size, colour);
    }

    /** The part of the level {@code at} covers, never too small to find. */
    public Rect frame(View at) {
        float left = x(at.x()), top = y(at.y()), right = x(at.x() + at.w()), bottom = y(at.y() + at.h());
        float w = Math.max(6, right - left), h = Math.max(5, bottom - top);
        return new Rect(Math.min((left + right - w) / 2, area.right() - w), Math.min((top + bottom - h) / 2, area.bottom() - h), w, h);
    }

    // ------------------------------------------------------------------ going there

    /** Brings a place into the middle of the level view and leaves the cursor where it is in the window. */
    public static void show(LevelEditorController controller, double x, double y) {
        View now = view(controller);
        float zoom = controller.canvasView().zoom();
        controller.canvasView().panBy((x - now.w() / 2 - now.x()) * zoom, (y - now.h() / 2 - now.y()) * zoom);
    }

    /** Takes the cursor to a place, and the level view with it. */
    public void go(LevelEditorController controller, double x, double y) {
        controller.setWorldCursor(new EditorCursorState((int) Math.clamp(x, 0, width - 1), (int) Math.clamp(y, 0, height - 1)));
    }

    @Override
    public void close() {
        PngTextureLoader.deleteTexture(texture);
        texture = 0;
    }
}

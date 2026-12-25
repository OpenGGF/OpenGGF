package com.openggf.editor.hud;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.control.MouseWheel;
import com.openggf.editor.EditorHierarchyDepth;
import com.openggf.editor.EditorSpawnEditMode;
import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.canvas.CanvasText;
import com.openggf.editor.hud.EditorHud.LibraryKind;
import com.openggf.editor.hud.EditorHud.Modal;
import com.openggf.editor.project.EditorProjectMenu;
import com.openggf.editor.stamp.Stamp;
import com.openggf.game.MenuTextEditor;
import com.openggf.i18n.UiMessages;
import com.openggf.level.MutableLevel;
import com.openggf.level.objects.authored.AuthoredGizmos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.IntStream;

import static com.openggf.editor.hud.EditorHudPad.Button.*;
import static com.openggf.platform.Keys.*;

/**
 * What the library sheet shows: blocks, objects or stamps, which of them, and in what order. The
 * lists are worked out when the sheet opens or a choice in it changes, never while drawing.
 */
final class EditorLibrary {
    /** Which entries of a kind are listed. */
    enum Filter { MINE, ALL, READY, HERE, BESIDE, ENEMIES, AREAS, RECENT, FAVOURITES }

    /** The card that starts a new sprite, among the numbers of real entries. */
    static final int DRAW_NEW = Integer.MAX_VALUE;

    /** Ready-made pieces are numbered from here, after any stamps of the creator's own. */
    private static final int READY = 1 << 20;

    static final int MAX_QUERY = 32;

    private final EditorHud hud;
    private final LevelEditorController controller;
    private final Map<LibraryKind, Filter> lastFilter = new EnumMap<>(LibraryKind.class);
    LibraryKind kind = LibraryKind.NONE;
    Filter filter = Filter.ALL;
    List<Filter> filters = List.of(Filter.ALL);
    String query = "";
    /** Typed characters go to the search field. */
    boolean typing;
    boolean showInternalObjects;
    float scroll;
    int columns = 8, visibleRows = 4;
    /** Palette positions worth offering, from the front end that knows which objects have a picture; null until it says. */
    private List<Integer> placeable;
    private int[] values = {};
    private int[] uses = {};
    private List<Stamp> ready = List.of();
    private float stickRows;

    EditorLibrary(EditorHud hud) {
        this.hud = hud;
        controller = hud.controller();
    }

    // ------------------------------------------------------------------ contents

    boolean seeded() { return placeable != null; }
    List<Integer> placeable() { return placeable; }

    void offer(List<Integer> indices) {
        placeable = List.copyOf(indices);
        if (kind == LibraryKind.OBJECT) refresh();
    }

    int count() { return values.length; }
    int value(int index) { return index >= 0 && index < values.length ? values[index] : -1; }
    int selected() { return value(hud.libraryCursor); }
    /** How often an entry is used: blocks in the map, chunks in blocks, patterns in chunks, objects in the level. */
    int uses(int value) { return value >= 0 && value < uses.length ? uses[value] : 0; }
    Stamp stamp(int value) {
        if (value >= READY) return value - READY < ready.size() ? ready.get(value - READY) : null;
        var stamps = controller.shelf().contents().stamps();
        return value >= 0 && value < stamps.size() ? stamps.get(value) : null;
    }

    /** A stamp the creator made, which they can also rename and delete. */
    boolean ownStamp(int value) { return kind == LibraryKind.STAMP && value < READY && stamp(value) != null; }

    /** What the sheet can switch between here. */
    List<LibraryKind> kinds() {
        if (controller.depth() != EditorHierarchyDepth.WORLD) return List.of(hud.kind());
        return controller.objectPaletteOrNull() == null ? List.of(LibraryKind.BLOCK, LibraryKind.STAMP)
                : List.of(LibraryKind.BLOCK, LibraryKind.OBJECT, LibraryKind.STAMP);
    }

    void open(LibraryKind wanted) {
        if (!kinds().contains(wanted)) wanted = kinds().getFirst();
        kind = wanted;
        query = "";
        typing = false;
        show(lastFilter.getOrDefault(kind, kind == LibraryKind.OBJECT && ownSprites().findAny().isPresent() ? Filter.MINE : Filter.ALL));
        // A remembered page that has run empty would look like a broken library.
        if (values.length == 0 && filter != Filter.ALL) show(Filter.ALL);
    }

    void show(Filter wanted) {
        filter = wanted;
        refresh();
        lastFilter.put(kind, filter);
        int brush = hud.currentBrush(kind), at = -1;
        for (int i = 0; i < values.length; i++) if (values[i] == brush) at = i;
        hud.libraryCursor = at >= 0 ? at : kind == LibraryKind.OBJECT && filter == Filter.MINE && values.length > 1 ? 1 : 0;
        scroll = Math.max(0, hud.libraryCursor / Math.max(1, columns) - 1);
    }

    void search(String text) {
        query = text.length() > MAX_QUERY ? text.substring(0, MAX_QUERY) : text;
        filter = Filter.ALL;
        refresh();
        hud.libraryCursor = 0;
        scroll = 0;
    }

    /** Lists the entries again, keeping the highlight on the sheet. */
    void refresh() {
        MutableLevel level = controller.currentLevel();
        if (level == null) { values = new int[0]; return; }
        uses = uses(level);
        ready = kind == LibraryKind.STAMP ? controller.shelf().ready() : List.of();
        filters = filters();
        if (!filters.contains(filter)) filter = Filter.ALL;
        String[] words = query.strip().toLowerCase(Locale.ROOT).split("\\s+");
        values = entries(level).filter(value -> value == DRAW_NEW || matches(value, words)).toArray();
        hud.libraryCursor = Math.clamp(hud.libraryCursor, 0, Math.max(0, values.length - 1));
    }

    private boolean matches(int value, String[] words) {
        String name = (searchText(value)).toLowerCase(Locale.ROOT);
        for (String word : words) if (!name.contains(word)) return false;
        return true;
    }

    /** Names, and numbers for those who know them. */
    private String searchText(int value) {
        return switch (kind) {
            case OBJECT -> { var entry = entry(value); yield CanvasText.objectName(entry) + " " + entry.label() + " " + entry.id(); }
            case STAMP -> stamp(value).name();
            default -> EditorHudPainter.hex(value);
        };
    }

    private EditorStockObjectPalette.Entry entry(int value) { return controller.objectPalette().entries().get(value); }

    private List<Filter> filters() {
        return switch (kind) {
            case BLOCK -> List.of(Filter.ALL, Filter.HERE, Filter.BESIDE, Filter.RECENT, Filter.FAVOURITES);
            case OBJECT -> {
                var list = new ArrayList<>(List.of(Filter.ALL, Filter.HERE));
                boolean own = ownSprites().findAny().isPresent();
                if (own) list.addFirst(Filter.MINE);
                if (offered().anyMatch(this::enemy)) list.add(Filter.ENEMIES);
                if (offered().anyMatch(this::area)) list.add(Filter.AREAS);
                list.add(Filter.RECENT);
                list.add(Filter.FAVOURITES);
                if (!own && drawsSprites()) list.add(Filter.MINE);
                yield list;
            }
            case STAMP -> ready.isEmpty() || controller.shelf().contents().stamps().isEmpty() ? List.of(Filter.ALL)
                    : List.of(Filter.ALL, Filter.MINE, Filter.READY);
            default -> List.of(Filter.ALL);
        };
    }

    /** What has a picture here, and what the level already holds even where its game has no picture to show. */
    private IntStream offered() {
        var entries = controller.objectPalette().entries();
        if (placeable == null) return IntStream.range(0, entries.size()).filter(value -> controller.objectPalette().offers(entries.get(value)));
        return IntStream.concat(placeable.stream().mapToInt(Integer::intValue), IntStream.range(0, uses.length).filter(this::here)).distinct();
    }

    private IntStream ownSprites() {
        var palette = controller.objectPaletteOrNull();
        return palette == null ? IntStream.empty() : IntStream.range(palette.ownSprites(), palette.entries().size())
                .filter(value -> palette.offers(palette.entries().get(value)));
    }

    private boolean drawsSprites() { return controller.pictures().drawsSprites() && controller.objectPalette().takesSprites(); }

    /** The creator's own sprite at {@code value}, or null for anything else. */
    String ownSprite(int value) {
        return kind != LibraryKind.OBJECT || value < 0 || value == DRAW_NEW ? null : entry(value).creationId();
    }

    private boolean here(int value) { return uses(value) > 0 && controller.isPlaceableObject(entry(value)); }

    private boolean enemy(int value) {
        return controller.objectPalette().isEnemy(entry(value), Math.max(0, controller.currentLevel().getZoneIndex()));
    }

    private boolean area(int value) { return AuthoredGizmos.handlesKey(entry(value).objectKey()); }

    private IntStream entries(MutableLevel level) {
        var shelf = controller.shelf().contents();
        return switch (kind) {
            case BLOCK -> {
                int count = Math.min(256, level.getBlockCount());
                yield switch (filter) {
                    case HERE -> mostUsed(uses);
                    case BESIDE -> mostUsed(neighbours(level, controller.activeLayer(), hud.currentBrush(LibraryKind.BLOCK)));
                    case RECENT -> shelf.recentBlocks().stream().mapToInt(Integer::intValue).filter(block -> block < count);
                    case FAVOURITES -> shelf.favouriteBlocks().stream().mapToInt(Integer::intValue).filter(block -> block < count);
                    default -> IntStream.range(0, count);
                };
            }
            case CHUNK -> IntStream.range(0, Math.min(1024, level.getChunkCount()));
            case PATTERN -> IntStream.range(0, Math.min(0x800, level.getPatternCount()));
            case OBJECT -> controller.objectPaletteOrNull() == null ? IntStream.empty() : switch (filter) {
                case MINE -> IntStream.concat(drawsSprites() ? IntStream.of(DRAW_NEW) : IntStream.empty(), byName(ownSprites()));
                case HERE -> mostUsed(uses).filter(this::here);
                case ENEMIES -> byName(offered().filter(this::enemy));
                case AREAS -> byName(offered().filter(this::area));
                case RECENT -> positions(shelf.recentObjects());
                case FAVOURITES -> positions(shelf.favouriteObjects());
                default -> byName(offered());
            };
            case STAMP -> IntStream.concat(filter == Filter.READY ? IntStream.empty() : IntStream.range(0, shelf.stamps().size()),
                    filter == Filter.MINE ? IntStream.empty() : IntStream.range(READY, READY + ready.size()));
            case NONE -> IntStream.empty();
        };
    }

    private IntStream byName(IntStream objects) {
        return objects.boxed().sorted(Comparator.comparing((Integer value) -> CanvasText.objectName(entry(value)), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Comparator.naturalOrder())).mapToInt(Integer::intValue);
    }

    /** Palette positions of remembered objects this game still offers. */
    private IntStream positions(List<String> ids) {
        var entries = controller.objectPalette().entries();
        return ids.stream().mapToInt(id -> { for (int i = 0; i < entries.size(); i++) if (entries.get(i).id().equals(id)) return i; return -1; })
                .filter(index -> index >= 0 && controller.isPlaceableObject(entries.get(index)));
    }

    private static IntStream mostUsed(int[] uses) {
        return IntStream.range(0, uses.length).filter(value -> uses[value] > 0).boxed()
                .sorted(Comparator.comparingInt((Integer value) -> -uses[value]).thenComparing(Comparator.naturalOrder())).mapToInt(Integer::intValue);
    }

    /** How often each block touches {@code block} in one layer. */
    static int[] neighbours(MutableLevel level, int layer, int block) {
        int[] beside = new int[Math.min(256, level.getBlockCount())];
        if (block < 0) return beside;
        var map = level.getMap();
        for (int y = 0; y < map.getHeight(); y++) for (int x = 0; x < map.getWidth(); x++) {
            if (Byte.toUnsignedInt(map.getValue(layer, x, y)) != block) continue;
            for (int side = 0; side < 4; side++) {
                int nx = x + (side == 0 ? 1 : side == 1 ? -1 : 0), ny = y + (side == 2 ? 1 : side == 3 ? -1 : 0);
                if (nx < 0 || ny < 0 || nx >= map.getWidth() || ny >= map.getHeight()) continue;
                int other = Byte.toUnsignedInt(map.getValue(layer, nx, ny));
                // The empty block goes beside everything and helps nobody.
                if (other != 0 && other < beside.length) beside[other]++;
            }
        }
        return beside;
    }

    private int[] uses(MutableLevel level) {
        switch (kind) {
            case BLOCK -> {
                int[] count = new int[Math.min(256, level.getBlockCount())];
                var map = level.getMap();
                for (int layer = 0; layer < map.getLayerCount(); layer++) for (int y = 0; y < map.getHeight(); y++)
                    for (int x = 0; x < map.getWidth(); x++) add(count, Byte.toUnsignedInt(map.getValue(layer, x, y)));
                return count;
            }
            case CHUNK -> {
                int[] count = new int[Math.min(1024, level.getChunkCount())];
                for (int i = 0; i < Math.min(256, level.getBlockCount()); i++) {
                    var block = level.getBlock(i);
                    for (int y = 0; y < block.getGridSide(); y++) for (int x = 0; x < block.getGridSide(); x++)
                        add(count, block.getChunkDesc(x, y).getChunkIndex());
                }
                return count;
            }
            case PATTERN -> {
                int[] count = new int[Math.min(0x800, level.getPatternCount())];
                for (int i = 0; i < Math.min(1024, level.getChunkCount()); i++) for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++)
                    add(count, level.getChunk(i).getPatternDesc(x, y).getPatternIndex());
                return count;
            }
            case OBJECT -> { return controller.objectPaletteOrNull() == null ? new int[0] : objectUses(controller.objectPalette(), level); }
            default -> { return new int[0]; }
        }
    }

    /** How often each palette entry is placed. Objects that only stand for rings belong to the ring tools. */
    static int[] objectUses(EditorStockObjectPalette palette, MutableLevel level) {
        var entries = palette.entries();
        int[] count = new int[entries.size()];
        var rings = level.ringObjectPlacementMapping();
        for (var spawn : level.getObjects()) {
            if (rings.containsKey(spawn)) continue;
            if (spawn.objectKey() == null) { add(count, spawn.objectId()); continue; }
            String sprite = spawn.authoredProperties() instanceof com.openggf.level.objects.authored.AuthoredObjectProperties.Creation placed ? placed.creationId() : null;
            for (int i = 256; i < count.length; i++) if (spawn.objectKey().equals(entries.get(i).objectKey())
                    && java.util.Objects.equals(sprite, entries.get(i).creationId())) count[i]++;
        }
        return count;
    }

    private static void add(int[] count, int value) { if (value >= 0 && value < count.length) count[value]++; }

    boolean favourite(int value) {
        return switch (kind) {
            case BLOCK -> controller.shelf().isFavouriteBlock(value);
            case OBJECT -> value >= 0 && value != DRAW_NEW && controller.shelf().isFavourite(entry(value));
            default -> false;
        };
    }

    boolean keepsFavourites() { return kind == LibraryKind.BLOCK || kind == LibraryKind.OBJECT; }

    void toggleFavourite() {
        int value = selected();
        if (value < 0 || value == DRAW_NEW || !keepsFavourites()) return;
        if (kind == LibraryKind.BLOCK) controller.shelf().toggleFavouriteBlock(value);
        else controller.shelf().toggleFavourite(entry(value));
        if (filter == Filter.FAVOURITES) refresh();
    }

    // ------------------------------------------------------------------ input

    void update(InputHandler input, EditorHudPad pad, boolean click) {
        EditorHud.Hit hit = hud.hitAt(Modal.LIBRARY);
        if (typing && type(input)) return;
        if (click && hit != null) {
            switch (hit.kind()) {
                case EditorHud.HIT_KIND -> { open(kinds().get(hit.index())); return; }
                case EditorHud.HIT_FILTER -> { query = ""; show(filters.get(hit.index())); return; }
                case EditorHud.HIT_SEARCH -> { startTyping(input); return; }
                case EditorHud.HIT_FAVOURITE -> { toggleFavourite(); return; }
                case EditorHud.HIT_RENAME -> { renameStamp(); return; }
                case EditorHud.HIT_DELETE -> { deleteStamp(); return; }
                case EditorHud.HIT_EDIT -> { editDrawing(); return; }
                default -> { }
            }
        }
        if (pages(input, pad)) return;
        boolean plain = !input.isKeyDown(GLFW_KEY_LEFT_CONTROL) && !input.isKeyDown(GLFW_KEY_RIGHT_CONTROL);
        if (plain && input.isKeyPressed(GLFW_KEY_F)) { startTyping(input); return; }
        if (pad.pressed(MENU)) { askQuery(); return; }
        if (kind == LibraryKind.STAMP) { if (manageStamp(input, pad, plain)) return; }
        else {
            if (pad.pressed(VIEW) || plain && input.isKeyPressed(GLFW_KEY_S)) { toggleFavourite(); return; }
            if (drawing() != null && (pad.pressed(WEST) || plain && input.isKeyPressed(GLFW_KEY_E))) { editDrawing(); return; }
            if (kind == LibraryKind.OBJECT && (pad.pressed(WEST) || plain && input.isKeyPressed(GLFW_KEY_X))) {
                toggleInternal();
                return;
            }
        }
        move(input, pad);
        boolean over = hit != null && hit.kind() == EditorHud.HIT_LIBRARY;
        if (over && (hud.pointerMoved() || click)) hud.libraryCursor = hit.index();
        if ((pad.pressed(SOUTH) || MenuInput.accept(input) || click && over) && count() > 0) { hud.choose(kind, selected()); return; }
        if (pad.pressed(EAST) || pad.pressed(NORTH) || MenuInput.back(input) || input.isKeyPressed(GLFW_KEY_TAB)
                || click && hit == null) hud.closeModal();
    }

    /** Every object there is, or only those worth placing. */
    void toggleInternal() {
        // The front end answers with the wider or narrower list before the next frame is drawn.
        showInternalObjects = !showInternalObjects;
        hud.libraryCursor = 0;
        scroll = 0;
    }

    /** Takes the highlighted thing in hand. */
    void use() {
        typing = false;
        if (count() > 0) hud.choose(kind, selected());
    }

    /** One screenful on, and from the end back to the start. */
    void nextPage() {
        int last = count() - 1;
        hud.libraryCursor = hud.libraryCursor >= last ? 0 : Math.min(last, hud.libraryCursor + columns * Math.max(1, visibleRows));
    }

    void renameStamp() { if (ownStamp(selected())) controller.shelf().rename(stamp(selected())); }

    void deleteStamp() {
        if (!ownStamp(selected())) return;
        controller.shelf().delete(stamp(selected()));
        refresh();
    }

    void clearSearch() {
        typing = false;
        search("");
    }

    /** Switches between blocks, objects and stamps, and between their pages. */
    private boolean pages(InputHandler input, EditorHudPad pad) {
        var kinds = kinds();
        int turn = (pad.pressed(RT) ? 1 : 0) - (pad.pressed(LT) ? 1 : 0);
        if (kinds.size() > 1 && turn != 0) { open(kinds.get(Math.floorMod(kinds.indexOf(kind) + turn, kinds.size()))); return true; }
        for (int i = 0; kinds.size() > 1 && i < kinds.size(); i++) if (input.isKeyPressed(GLFW_KEY_1 + i)) { open(kinds.get(i)); return true; }
        if (filters.size() < 2) return false;
        turn = (pad.pressed(RB) || input.isKeyPressed(GLFW_KEY_RIGHT_BRACKET) ? 1 : 0) - (pad.pressed(LB) || input.isKeyPressed(GLFW_KEY_LEFT_BRACKET) ? 1 : 0);
        if (turn == 0) return false;
        query = "";
        show(filters.get(Math.floorMod(filters.indexOf(filter) + turn, filters.size())));
        return true;
    }

    private void move(InputHandler input, EditorHudPad pad) {
        int dx = pad.navX(), dy = pad.navY();
        if (MenuInput.left(input)) dx--;
        if (MenuInput.right(input)) dx++;
        if (MenuInput.up(input)) dy--;
        if (MenuInput.down(input)) dy++;
        dy -= MouseWheel.of(input).notches();
        stickRows += pad.rightStick()[1] * .4f;
        dy += (int) stickRows;
        stickRows -= (int) stickRows;
        int page = columns * Math.max(1, visibleRows), move = dx + dy * columns;
        boolean bumpersPage = filters.size() < 2;
        if (bumpersPage && pad.repeated(LB) || input.isKeyPressed(GLFW_KEY_PAGE_UP)) move -= page;
        if (bumpersPage && pad.repeated(RB) || input.isKeyPressed(GLFW_KEY_PAGE_DOWN)) move += page;
        if (move != 0) hud.libraryCursor = Math.clamp(hud.libraryCursor + move, 0, Math.max(0, count() - 1));
    }

    private boolean manageStamp(InputHandler input, EditorHudPad pad, boolean plain) {
        if (!ownStamp(selected())) return false;
        if (pad.pressed(WEST) || plain && input.isKeyPressed(GLFW_KEY_X)) renameStamp();
        else if (pad.pressed(VIEW) || input.isKeyPressed(GLFW_KEY_DELETE)) deleteStamp();
        else return false;
        return true;
    }

    /** What the button beside the highlighted thing calls opening its drawing, or null where there is none to open. */
    String drawing() {
        if (ownSprite(selected()) != null) return UiMessages.text("editor.canvas.library.edit_sprite");
        return kind == LibraryKind.BLOCK && selected() > 0 && controller.pictures().paintsGround() ? UiMessages.text("editor.canvas.wheel.paint") : null;
    }

    void editDrawing() {
        String sprite = ownSprite(selected());
        int value = selected();
        if (drawing() == null) return;
        hud.closeModal();
        if (sprite != null) controller.pictures().editSprite(sprite);
        else controller.pictures().paintBlock(value);
    }

    private void startTyping(InputHandler input) {
        typing = true;
        input.captureKeyboardText();
        // The key that opened the field is not part of the word.
        input.consumeTypedText();
    }

    /** One frame of typing; false hands the frame on to the grid. */
    private boolean type(InputHandler input) {
        input.captureKeyboardText();
        String typed = input.consumeTypedText();
        if (input.isCapturedKeyPressed(GLFW_KEY_BACKSPACE) && !query.isEmpty())
            search(query.substring(0, query.offsetByCodePoints(query.length(), -1)));
        else if (!typed.isEmpty()) search(query + typed);
        if (input.isKeyPressed(GLFW_KEY_ESCAPE)) { clearSearch(); return true; }
        if (input.isCapturedKeyPressed(GLFW_KEY_ENTER) || input.isCapturedKeyPressed(GLFW_KEY_KP_ENTER)) { use(); return true; }
        for (int key : new int[] {GLFW_KEY_DOWN, GLFW_KEY_UP, GLFW_KEY_TAB}) if (input.isCapturedKeyPressed(key)) { typing = false; return true; }
        return false;
    }

    /** A pad has no letters; the project form brings its on-screen keyboard. */
    private void askQuery() {
        if (controller.projects() == null) return;
        controller.projects().menu().showForm(UiMessages.text("editor.canvas.library.find"), List.of(new EditorProjectMenu.Field("name",
                UiMessages.text("editor.canvas.stamp.name"), query, MenuTextEditor.Mode.TEXT, MAX_QUERY)),
                UiMessages.text("editor.canvas.library.find"), answer -> search(answer.get("name").strip()));
    }

    // ------------------------------------------------------------------ words

    static String title(LibraryKind kind) {
        return switch (kind) {
            case BLOCK -> UiMessages.text("editor.editor_hud_painter.blocks_wydtpi");
            case CHUNK -> UiMessages.text("editor.editor_hud_painter.chunks_xdcbt2");
            case PATTERN -> UiMessages.text("editor.editor_hud_painter.patterns_lobrb7");
            case OBJECT -> UiMessages.text("editor.editor_hud_painter.objects_2z9is");
            case STAMP -> UiMessages.text("editor.canvas.library.stamps");
            case NONE -> "";
        };
    }

    String label(Filter filter) {
        return switch (filter) {
            case MINE -> UiMessages.text(kind == LibraryKind.STAMP ? "editor.ground.library.my_stamps" : "editor.canvas.library.my_sprites");
            case READY -> UiMessages.text("editor.ground.library.ready_made");
            case ALL -> UiMessages.text(kind == LibraryKind.OBJECT && showInternalObjects ? "editor.canvas.library.everything" : "editor.canvas.library.all");
            case HERE -> UiMessages.text("editor.canvas.library.here");
            case BESIDE -> UiMessages.text("editor.canvas.library.beside", Map.of("block", EditorHudPainter.hex(Math.max(0, hud.currentBrush(LibraryKind.BLOCK)))));
            case ENEMIES -> UiMessages.text("editor.canvas.library.enemies");
            case AREAS -> UiMessages.text("editor.canvas.library.areas");
            case RECENT -> UiMessages.text("editor.canvas.library.recent");
            case FAVOURITES -> UiMessages.text("editor.canvas.library.favourites");
        };
    }

    /** What to do about a page with nothing on it. */
    String empty(boolean pad) {
        if (!query.isBlank()) return UiMessages.text("editor.canvas.library.nothing_found", Map.of("word", query.strip()));
        if (kind == LibraryKind.STAMP) return UiMessages.text(!controller.shelf().keepsStamps() ? "editor.canvas.error.stamps_need_project"
                : pad ? "editor.canvas.library.no_stamps_pad" : "editor.canvas.error.no_stamps");
        return switch (filter) {
            case BESIDE -> UiMessages.text("editor.canvas.library.nothing_beside");
            case RECENT -> UiMessages.text("editor.canvas.library.nothing_recent");
            case FAVOURITES -> UiMessages.text(pad ? "editor.canvas.library.no_favourites_pad" : "editor.canvas.library.no_favourites");
            default -> UiMessages.text("editor.canvas.library.nothing_here");
        };
    }
}

package com.openggf;

import com.openggf.control.HubMenuInput;
import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.control.MenuInput;
import com.openggf.control.TouchMenuPointer;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.text.HostText;
import com.openggf.graphics.text.HostTextContext;
import com.openggf.graphics.text.TextFace;
import com.openggf.game.MasterTitlePointer;
import com.openggf.game.MasterTitleScreen;
import com.openggf.game.MenuChrome;
import com.openggf.game.MenuFeedback;
import com.openggf.game.MenuStyle;
import com.openggf.game.MenuTextEditor;
import com.openggf.game.preview.TitlePreviewProvider.Image;
import com.openggf.i18n.UiMessages;
import com.openggf.mods.ui.ModManagerScreen;

import com.openggf.mods.marketplace.ModShelf;
import com.openggf.platform.PickedModPackage;
import com.openggf.game.MenuPathBrowser;

import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;

/** Root composition adapter between engine input/rendering and the neutral mod UI. */
public final class ModManagerScreenHost implements MasterTitleScreen.ModManagerView {
    private static final Logger LOG = Logger.getLogger(ModManagerScreenHost.class.getName());
    private ModManagerScreen screen;
    private final PixelFont font;
    private final ModShelf shelf;
    private MenuPathBrowser picker;
    private CompletableFuture<PickedModPackage> selection;
    private MenuTextEditor searchEditor;
    private CompletableFuture<String> searchResult;
    private boolean closed;
    private final Future<?> ready;
    private final Supplier<ModManagerScreen> screenBuilder;
    private String loadingError;
    private Pointer pointer = Pointer.NONE;
    private String pendingGameFilter;
    private Map<String, Boolean> pendingCartridgeAvailability;
    private Set<String> pendingModCards;
    private String pendingFocusInstalled;
    private boolean pendingSuppressInput;
    private boolean loadingCloseRequested;
    private boolean loadingSuppressUntilNeutral;
    private boolean loadingPreviousBack;
    private boolean loadingPreviousEscape;
    private String loadingBackLabel = "Esc";
    private boolean loadingController;
    private int loadingTicks;

    /** One frame of the mouse in the manager's 320x224 page; x is negative without a mouse. */
    private record Pointer(int x, int y, boolean moved, boolean click, boolean backClick, int wheel) {
        static final Pointer NONE = new Pointer(-1, -1, false, false, false, 0);
    }

    public ModManagerScreenHost(ModManagerScreen screen) {
        this(screen, null, null);
    }

    ModManagerScreenHost(ModManagerScreen screen, PixelFont font, ModShelf shelf) {
        this.screen = Objects.requireNonNull(screen, "screen");
        this.font = font;
        this.shelf = shelf;
        connectShelf(screen);
        this.ready = null;
        this.screenBuilder = null;
    }

    private ModManagerScreenHost(PixelFont font, Future<?> ready,
                                 Supplier<ModManagerScreen> screenBuilder, ModShelf shelf) {
        this.screen = null;
        this.shelf = shelf;
        this.font = font;
        this.ready = Objects.requireNonNull(ready, "ready");
        this.screenBuilder = Objects.requireNonNull(screenBuilder, "screenBuilder");
    }

    static ModManagerScreenHost loading(PixelFont font, Future<?> ready,
                                        Supplier<ModManagerScreen> screenBuilder, ModShelf shelf) {
        return new ModManagerScreenHost(font, ready, screenBuilder, shelf);
    }

    private void connectShelf(ModManagerScreen built) {
        if (shelf != null) built.connectShelf(shelf, null, font, this::choosePackage, this::editSearch);
    }

    private CompletableFuture<String> editSearch(String initial) {
        searchEditor = new MenuTextEditor(UiMessages.text("menu.mods.discover.search"),
                initial == null ? "" : initial, 64);
        searchResult = new CompletableFuture<>();
        return searchResult;
    }

    private void finishSearch(String value) {
        searchEditor = null;
        CompletableFuture<String> pending = searchResult;
        searchResult = null;
        if (pending != null) pending.complete(value);
        if (screen != null) screen.suppressInputUntilNeutral();
    }

    private CompletableFuture<PickedModPackage> choosePackage() {
        var platform = com.openggf.platform.PlatformRuntime.host();
        if (platform != null) {
            var nativePicker = platform.pickModPackage();
            if (nativePicker != null) return nativePicker;
        }
        picker = new MenuPathBrowser(null, true, UiMessages.text("hub.ui.import_content"),
                UiMessages.text("import.ui.browse_import_content"));
        selection = new CompletableFuture<>();
        return selection;
    }

    private void finishPicker(Path file) {
        picker.cancel();
        picker = null;
        selection.complete(file == null ? null : () -> file);
        selection = null;
        screen.suppressInputUntilNeutral();
    }

    boolean isLoading() {
        return !closed && screen == null && loadingError == null && ready != null;
    }

    String loadingError() {
        return loadingError;
    }

    private void awaitAndPromote(boolean block) {
        if (closed || loadingCloseRequested || screen != null || loadingError != null || ready == null) return;
        if (!block && !ready.isDone()) return;
        try {
            ready.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            loadingError = UiMessages.text("menu.mods.catalogue.unavailable");
            return;
        } catch (ExecutionException failed) {
            Throwable cause = failed.getCause();
            if (cause instanceof VirtualMachineError fatal) throw fatal;
            LOG.log(Level.WARNING, "Unable to prepare mod manager", cause);
            loadingError = UiMessages.text("menu.mods.catalogue.unavailable");
            return;
        }
        ModManagerScreen built = Objects.requireNonNull(screenBuilder.get(), "mod manager screen");
        connectShelf(built);
        if (pendingGameFilter != null) built.setGameFilter(pendingGameFilter);
        if (pendingCartridgeAvailability != null) built.setCartridgeAvailability(pendingCartridgeAvailability);
        if (pendingModCards != null) built.setModCards(pendingModCards);
        if (pendingFocusInstalled != null) built.focusInstalled(pendingFocusInstalled);
        if (pendingSuppressInput) built.suppressInputUntilNeutral();
        screen = built;
    }

    private void promoteWhenReady() {
        awaitAndPromote(false);
    }

    @Override
    public void update(InputHandler input) {
        Objects.requireNonNull(input, "input");
        Pointer frame = pointer;
        pointer = Pointer.NONE;
        if (picker != null) {
            picker.update(input);
            if (picker.cancelled()) finishPicker(null);
            else if (picker.selected() != null) finishPicker(Path.of(picker.selected()));
            return;
        }
        if (searchEditor != null) {
            MasterTitlePointer mouse = frame.x() >= 0
                    ? new MasterTitlePointer(frame.x(), frame.y(), frame.moved(), frame.click(), frame.backClick(), frame.wheel())
                    : null;
            searchEditor.update(input, mouse);
            switch (searchEditor.consumeResult()) {
                case ACCEPTED -> finishSearch(searchEditor.value());
                case CANCELLED -> finishSearch(null);
                case NONE -> { }
            }
            return;
        }
        promoteWhenReady();
        if (screen != null) {
            screen.update(menuInput(input, frame),
                    event -> MenuFeedback.emit(MenuFeedback.Cue.valueOf(event.name())));
            return;
        }
        loadingTicks++;
        loadingBackLabel = MenuInput.backLabel(input);
        loadingController = MenuInput.controller(input);
        boolean escape = input.isKeyPressed(GLFW_KEY_ESCAPE);
        boolean back = MenuInput.back(input);
        if (loadingSuppressUntilNeutral) {
            if (!escape && !back && !frame.backClick()) {
                loadingSuppressUntilNeutral = false;
            }
            loadingPreviousEscape = escape;
            loadingPreviousBack = back;
            return;
        }
        boolean backEdge = (escape && !loadingPreviousEscape)
                || (back && !loadingPreviousBack)
                || frame.backClick();
        loadingPreviousEscape = escape;
        loadingPreviousBack = back;
        if (backEdge) {
            loadingCloseRequested = true;
            MenuFeedback.emit(MenuFeedback.Cue.CANCEL);
        }
    }

    @Override
    public void pointer(int x, int y, boolean moved, boolean click, boolean backClick, int wheel) {
        if (picker != null) {
            picker.pointer(x, y, moved, click, backClick, wheel);
            return;
        }
        pointer = new Pointer(x, y, moved, click, backClick, wheel);
    }

    @Override public void render() {
        promoteWhenReady();
        if (screen != null) {
            if (picker != null) picker.render(font, 320);
            else if (searchEditor != null) searchEditor.render(font, 320);
            else screen.render();
            return;
        }
        if (font == null) return;
        font.beginMegaBatch();
        try {
            MenuChrome.page(font, W, UiMessages.text("menu.mods.ui.mod_manager_caps"), null, null);
            MenuChrome.fill(font, 8, 52, W - 16, 120, MenuChrome.NAVY, .96f);
            MenuChrome.outline(font, 8, 52, W - 16, 120, MenuChrome.EDGE, 1f, 1);
            String label = loadingError != null ? loadingError : UiMessages.text("menu.mods.catalogue.loading");
            float[] tone = loadingError != null ? MenuChrome.RED : MenuChrome.MUTED;
            int width = MenuChrome.compactWidth(label);
            MenuChrome.compact(font, label, Math.max(16, (W - width) / 2), 104, tone);
            MenuChrome.footer(font, W, null,
                    List.of(MenuChrome.hint(loadingBackLabel, UiMessages.text("menu.mods.ui.back"))),
                    loadingController, loadingTicks);
        } finally {
            font.endMegaBatch();
        }
    }

    @Override public void close() {
        closed = true;
        if (picker != null) finishPicker(null);
        if (searchEditor != null) finishSearch(null);
        if (screen != null) screen.close();
    }
    @Override public boolean showingCover() { return picker == null && searchEditor == null && screen != null && screen.showingCover(); }
    @Override public Image screenshot() { return picker != null || searchEditor != null || screen == null ? null : screen.screenshot(); }
    @Override public String reloadSelection() { return screen == null ? null : screen.reloadSelection(); }
    @Override public void focusInstalled(String id) {
        if (screen != null) screen.focusInstalled(id);
        else pendingFocusInstalled = id;
    }
    @Override public void setGameFilter(String gameId) {
        if (screen != null) screen.setGameFilter(gameId);
        else pendingGameFilter = gameId;
    }
    @Override public void setCartridgeAvailability(Map<String, Boolean> availability) {
        if (screen != null) screen.setCartridgeAvailability(availability);
        else pendingCartridgeAvailability = availability;
    }
    @Override public void setModCards(Set<String> ids) {
        if (screen != null) screen.setModCards(ids);
        else pendingModCards = ids;
    }
    @Override public String consumeCardRequest() {
        return screen == null ? null : screen.consumeCardRequest();
    }
    @Override public String consumeLocateRomRequest() {
        return screen == null ? null : screen.consumeLocateRomRequest();
    }
    /** The neutral screen this host adapts; waits for background materialization when called directly in tests. */
    ModManagerScreen screen() {
        if (screen == null && loadingError == null && ready != null) {
            awaitAndPromote(true);
        }
        return screen;
    }
    @Override public boolean consumeCloseRequested() {
        if (screen != null) return screen.consumeCloseRequested();
        boolean requested = loadingCloseRequested;
        loadingCloseRequested = false;
        return requested;
    }
    @Override public void suppressInputUntilNeutral() {
        if (screen != null) screen.suppressInputUntilNeutral();
        else {
            pendingSuppressInput = true;
            loadingSuppressUntilNeutral = true;
        }
    }
    @Override public boolean consumeActivationRequested() {
        return screen != null && screen.consumeActivationRequested();
    }
    @Override public void activationFailed(String message) {
        if (screen != null) screen.activationFailed(message);
    }

    static ModManagerScreen.MenuInput menuInput(InputHandler input) {
        return menuInput(input, Pointer.NONE);
    }

    private static ModManagerScreen.MenuInput menuInput(InputHandler input, Pointer pointer) {
        var logical = input.logical();
        boolean escape = input.isKeyPressed(GLFW_KEY_ESCAPE);
        // Mod UI retains this object as its previous frame; never close over mutable input.
        boolean up = MenuInput.up(input);
        boolean down = MenuInput.down(input);
        boolean left = MenuInput.left(input);
        boolean right = MenuInput.right(input);
        boolean details = MenuInput.details(input);
        String detailsLabel = MenuInput.detailsLabel(input);
        boolean search = HubMenuInput.search(input);
        boolean accept = MenuInput.accept(input);
        boolean back = MenuInput.back(input);
        String confirmLabel = MenuInput.confirmLabel(input);
        String backLabel = MenuInput.backLabel(input);
        String directionLabel = MenuInput.directionLabel(input);
        String horizontalKey = MenuChrome.horizontalKey(input);
        String verticalKey = MenuChrome.verticalKey(input);
        int swipe = TouchMenuPointer.horizontalSwipe(input);
        boolean touch = InputHandlerInternalAccess.touchPresentation(input);
        boolean controllerInput = MenuInput.controller(input);

        return new ModManagerScreen.MenuInput() {
            @Override public boolean menuUp() { return up; }
            @Override public boolean menuDown() { return down; }
            @Override public boolean menuLeft() { return left; }
            @Override public boolean menuRight() { return right; }
            @Override public boolean menuDetails() { return details; }
            @Override public String detailsLabel() { return detailsLabel; }
            @Override public boolean menuSearch() { return search; }
            @Override public boolean menuAccept() { return accept; }
            @Override public boolean menuBack() { return back; }
            @Override public boolean startHeld() { return logical.player1().startHeld(); }
            @Override public boolean escape() { return escape; }
            @Override public String confirmLabel() { return confirmLabel; }
            @Override public String backLabel() { return backLabel; }
            @Override public String directionLabel() { return directionLabel; }
            @Override public String horizontalKey() { return horizontalKey; }
            @Override public String verticalKey() { return verticalKey; }
            @Override public boolean touch() { return touch; }
            @Override public int horizontalSwipe() { return swipe; }
            @Override public boolean controller() { return controllerInput; }
            @Override public int pointerX() { return pointer.x(); }
            @Override public int pointerY() { return pointer.y(); }
            @Override public boolean pointerMoved() { return pointer.moved(); }
            @Override public boolean pointerClick() { return pointer.click(); }
            @Override public boolean pointerBack() { return pointer.backClick(); }
            @Override public int wheel() { return pointer.wheel(); }
        };
    }

    private static final int W = 320;

    private static float[] color(ModManagerScreen.Tone tone) {
        return switch (tone) {
            case GOOD -> MenuChrome.GREEN;
            case WARNING -> MenuChrome.AMBER;
            case ERROR -> MenuChrome.RED;
            case INFO -> MenuChrome.CYAN;
            case MUTED -> MenuChrome.MUTED;
        };
    }

    public static ModManagerScreen.TextSink textSink(PixelFont font) {
        Objects.requireNonNull(font, "font");
        int[] ticks = new int[1];
        return new ModManagerScreen.TextSink() {
            @Override public void begin() { ticks[0]++; font.beginMegaBatch(); }
            @Override public void draw(String text, int x, int y, float scale,
                                       float r, float g, float b, float a) {
                font.drawText(text, x, y, scale, r, g, b, a);
            }
            @Override public void end() { font.endMegaBatch(); }
            @Override public void page(String title, String subtitle) { MenuChrome.page(font, W, title, null, subtitle); }
            @Override public void icon(MenuChrome.Icon icon, int x, int y, int scale, ModManagerScreen.Tone tone) {
                MenuChrome.icon(font, icon, x, y, color(tone), 1f, scale);
            }
            @Override public void panel(int x, int y, int width, int height) {
                MenuChrome.fill(font, x, y, width, height, MenuChrome.NAVY, .96f);
                MenuChrome.outline(font, x, y, width, height, MenuChrome.EDGE, 1f, 1);
            }
            @Override public void focus(int x, int y, int width, int height) {
                MenuChrome.focus(font, x + 2, y + 2, width - 4, height - 4, ticks[0]);
            }
            @Override public int primaryTextY(int rowTop, int rowHeight) { return MenuStyle.textY(rowTop, rowHeight, 1); }
            @Override public void footer(String first, String second, int ticks) {
                MenuStyle.footer(font, 320, first, second, ticks);
            }
            @Override public void footer(String first, String second) {
                MenuChrome.footer(font, W, null, List.of(MenuChrome.hint("?", first + " " + second)), false);
            }
            @Override public void footer(List<ModManagerScreen.Hint> hints, boolean controller, int ticks) {
                MenuChrome.footer(font, W, null, hints.stream().map(h -> MenuChrome.hint(h.key(), h.label())).toList(), controller, ticks);
            }
            @Override public void footer(List<ModManagerScreen.Hint> hints, boolean controller) {
                MenuChrome.footer(font, W, null, hints.stream().map(h -> MenuChrome.hint(h.key(), h.label())).toList(),
                        controller);
            }
            @Override public void toggle(int x, int y, boolean on, boolean enabled) {
                MenuChrome.toggle(font, x, y, on, enabled);
            }
            @Override public int gameBadge(int x, int y, String gameId) { return MenuChrome.gameBadge(font, x, y, gameId); }
            @Override public int gameBadge(int x, int y, String gameId, int minWidth) {
                return MenuChrome.gameBadge(font, x, y, gameId, minWidth);
            }
            @Override public int tag(int x, int y, String text, ModManagerScreen.Tone tone) {
                return MenuChrome.tag(font, x, y, text, color(tone));
            }
            @Override public int tagWidth(String text) { return MenuChrome.tagWidth(text); }
            @Override public int width(String text, float scale) { return font.measureWidth(text, scale); }
            @Override public void status(String text, int x, int y, ModManagerScreen.Tone tone) {
                MenuChrome.Icon icon = switch (tone) {
                    case GOOD -> MenuChrome.Icon.CHECK;
                    case WARNING, ERROR -> MenuChrome.Icon.WARNING;
                    case INFO, MUTED -> MenuChrome.Icon.INFO;
                };
                float[] c = color(tone);
                MenuChrome.icon(font, icon, x, y, c);
                MenuChrome.compact(font, MenuStyle.pageText(text, W - x - 20, MenuStyle.COMPACT, ticks[0]), x + 11, y, tone == ModManagerScreen.Tone.GOOD
                        ? MenuChrome.MUTED : c);
            }
            @Override public void button(int x, int y, int width, int height, String label, boolean focused, boolean primary) {
                MenuChrome.button(font, x, y, width, height, label, focused, primary, ticks[0]);
            }
            @Override public void lead(String value, int x, int y, boolean lock, ModManagerScreen.Tone tone) {
                MenuChrome.icon(font, lock ? MenuChrome.Icon.LOCK : MenuChrome.Icon.WARNING, x, y, color(tone));
                MenuChrome.compact(font, value, x + 11, y, color(tone));
            }
            @Override public void readingLine(String value, int x, int y, ModManagerScreen.ReadingStyle style,
                                               ModManagerScreen.Tone tone) {
                switch (style) {
                    case TITLE -> MenuChrome.compact(font, value, x, y, MenuChrome.GOLD);
                    case SECTION -> MenuChrome.section(font, value, x, y, 296);
                    case FIELD -> {
                        int start = ModManagerScreen.fieldValue(value);
                        if (start == 0) MenuChrome.compact(font, value, x, y, MenuChrome.TEXT);
                        else {
                            String label = value.substring(0, start);
                            String content = value.substring(start);
                            // Arabic and Urdu read label first from the right, so their value stands to its left.
                            boolean fromRight = HostText.shared().shape(label, TextFace.COMPACT, HostTextContext.current()).rightToLeft();
                            MenuChrome.compact(font, label, fromRight ? x + MenuChrome.compactWidth(content) : x, y, MenuChrome.DIM);
                            MenuChrome.compact(font, content, fromRight ? x : x + MenuChrome.compactWidth(label), y, MenuChrome.TEXT);
                        }
                    }
                    case FINDING -> {
                        MenuChrome.icon(font, tone == ModManagerScreen.Tone.INFO ? MenuChrome.Icon.INFO
                                : MenuChrome.Icon.WARNING, x, y, color(tone));
                        MenuChrome.compact(font, value, x + 11, y, color(tone));
                    }
                    case CONTINUATION -> MenuChrome.compact(font, value, x + 11, y, MenuChrome.MUTED);
                    case FIELD_VALUE -> MenuChrome.compact(font, value, x, y, MenuChrome.TEXT);
                    case BODY -> MenuChrome.compact(font, value, x, y, MenuChrome.MUTED);
                }
            }
            @Override public void readingField(String value, int x, int y, int column, ModManagerScreen.Tone tone) {
                int start = ModManagerScreen.fieldValue(value);
                String label = value.substring(0, start).stripTrailing();
                // The aligned column already separates label from value, so the drawn label drops the
                // colon, as Settings details and the playback failure page do; the line keeps it.
                MenuChrome.compact(font, label.substring(0, label.length() - 1), x, y, MenuChrome.DIM);
                MenuChrome.compact(font, value.substring(start), x + column, y, MenuChrome.TEXT);
            }
            @Override public void scrollbar(int x, int top, int height, int first, int visible, int total) {
                MenuChrome.scrollbar(font, x, top, height, first, visible, total);
            }
        };
    }
}

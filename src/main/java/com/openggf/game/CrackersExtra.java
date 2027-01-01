package com.openggf.game;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.ButtonPrompts;
import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.control.ThreeButtonControls;
import com.openggf.game.crackers.CrackersConsole;
import com.openggf.game.crackers.CrackersGame;
import com.openggf.game.preview.TitlePreviewProvider.Image;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.PngTextureLoader;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.graphics.color.DisplayColorExpansion;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.PlatformHost;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;

import static com.openggf.configuration.SonicConfiguration.*;
import static com.openggf.game.competition.NativeMenuRaster.HEIGHT;
import static com.openggf.game.competition.NativeMenuRaster.WIDTH;
import static com.openggf.game.MenuDetailsScreen.*;
import static com.openggf.platform.Keys.GLFW_KEY_ESCAPE;

/** A self-contained desktop Extra. No stock cartridge, save slot or active module changes hands. */
final class CrackersExtra implements AutoCloseable {
    private final ThreeButtonControls controls;
    private final SonicConfigurationService config;
    private final PlatformHost.CartridgeFiles files;
    private final DisplayColorExpansion expansion;
    private MenuDetailsScreen details;
    private MenuPathBrowser browser;
    private MenuLoadTask<CrackersGame> loading;
    private CrackersGame game;
    private CrackersConsole console;
    private Path selected;
    private boolean waitForRelease;
    private int viewportWidth;
    private int texture;
    private final Image display = new Image(WIDTH, HEIGHT, new byte[WIDTH * HEIGHT * 4]);

    CrackersExtra(SonicConfigurationService config, PlatformHost.CartridgeFiles files, InputHandler input,
                  Path previous, int viewportWidth) {
        controls = input == null ? null : new ThreeButtonControls(input);
        this.config = config;
        this.viewportWidth = viewportWidth;
        this.files = files;
        selected = previous;
        expansion = DisplayColorExpansion.parse(config.getString(DISPLAY_COLOR_EXPANSION));
        details = instructions(input);
    }

    Path selected() { return selected; }
    boolean playing() { return game != null; }

    private MenuDetailsScreen instructions(InputHandler input) {
        var rows = new ArrayList<Row>();
        control(rows, input, ButtonPrompts.Button.START, UiMessages.text("menu.crackers.start"));
        control(rows, input, ButtonPrompts.Button.A, UiMessages.text("menu.crackers.action"));
        if (config.getBoolean(LIVE_REWIND_ENABLED)) {
            control(rows, input, ButtonPrompts.Button.REWIND, UiMessages.text("menu.crackers.rewind"));
        }
        control(rows, input, ButtonPrompts.Button.B, UiMessages.text("menu.crackers.back"));
        rows.add(new Row(UiMessages.text("menu.crackers.exit"), UiMessages.text("menu.crackers.exitKeys")));
        var actions = new ArrayList<Action>();
        if (selected != null) actions.add(new Action(UiMessages.text("menu.crackers.play"), () -> load(selected), true));
        actions.add(new Action(UiMessages.text("menu.crackers.choose"), this::browse, selected == null));
        return new MenuDetailsScreen(new Content(UiMessages.text("menu.crackers.title"),
                UiMessages.text("menu.crackers.intro"), UiMessages.text("menu.crackers.how"), Tone.INFO,
                List.of(new Section(UiMessages.text("menu.crackers.controls"), rows, false)),
                "", actions, UiMessages.text("menu.crackers.formats")), viewportWidth);
    }

    private void control(List<Row> rows, InputHandler input, ButtonPrompts.Button button, String action) {
        if (input == null) return;
        var prompt = controls == null ? ButtonPrompts.label(input, 0, button) : controls.label(input, button);
        prompt.ifPresent(label -> rows.add(new Row(action, label)));
    }

    private void browse() {
        String initial = selected == null ? config.getString(ROMS_DIRECTORY) : selected.toString();
        browser = MenuPathBrowser.cartridge(initial, UiMessages.text("menu.crackers.title"),
                UiMessages.text("menu.crackers.formats"));
    }

    void load(Path path) {
        loading = new MenuLoadTask<>(() -> {
            try (var input = files.open(path)) {
                return CrackersGame.open(input);
            }
        });
        selected = path;
    }

    /** True closes the extra and restores the chooser at the same row. */
    boolean update(InputHandler input, MasterTitlePointer pointer) {
        if (loading != null) {
            if (MenuInput.back(input) || pointer != null && pointer.backClick()) {
                loading.cancel();
                loading = null;
                selected = null;
                details = instructions(input);
            } else if (loading.done()) finishLoad();
            return false;
        }
        if (browser != null) {
            if (pointer != null) browser.pointer(pointer.x(), pointer.y(), pointer.moved(),
                    pointer.click(), pointer.backClick(), pointer.wheel());
            browser.update(input);
            if (browser.cancelled()) browser = null;
            else if (browser.selected() != null) {
                load(Path.of(browser.selected()));
                browser = null;
            }
            return false;
        }
        if (game == null) return details.update(input);
        if (input.isKeyPressed(GLFW_KEY_ESCAPE) || input.isGamepadBackButtonPressed()
                || pointer != null && pointer.backClick()) return true;
        var pads = input.logical();
        var one = controls == null ? pads.player1() : controls.read(input);
        if (waitForRelease) {
            if (one.startHeld() || one.actionHeldMask() != 0) return false;
            waitForRelease = false;
        }
        try {
            console.step(one, pads.player2(), config.getBoolean(LIVE_REWIND_ENABLED) && input.isRewindHeld());
        } catch (IOException e) {
            fail(e);
        }
        return false;
    }

    private void finishLoad() {
        try {
            game = loading.result();
            int volume = config.getBoolean(AUDIO_ENABLED) ? config.getInt(AUDIO_MUSIC_VOLUME) : 0;
            int history = config.getBoolean(LIVE_REWIND_ENABLED) ? config.getInt(REWIND_HISTORY_SECONDS) : 0;
            console = new CrackersConsole(game, volume, history);
            waitForRelease = true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail(e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof Error error) throw error;
            if (e.getCause() instanceof RuntimeException bug) throw bug;
            fail(e.getCause() == null ? e : e.getCause());
        } finally {
            loading = null;
        }
    }

    private void fail(Throwable failure) {
        close();
        selected = null;
        var reason = new Row(UiMessages.text("menu.crackers.error"), String.valueOf(failure.getMessage()));
        details = new MenuDetailsScreen(new Content(UiMessages.text("menu.crackers.title"),
                UiMessages.text("menu.crackers.failure"), UiMessages.text("menu.crackers.retry"), Tone.ERROR,
                List.of(new Section("", List.of(reason), false)), "",
                List.of(new Action(UiMessages.text("menu.crackers.choose"), this::browse, true)), ""), viewportWidth);
    }

    void drawMenu(PixelFont font, int width, InputHandler input) {
        viewportWidth = width;
        if (loading != null) {
            MenuChrome.page(font, width, UiMessages.text("menu.crackers.title"), "",
                    UiMessages.text("menu.rom.checking_rom"));
            MenuChrome.footer(font, width, "", List.of(MenuChrome.hint(MenuChrome.backKey(input),
                    UiMessages.text("hub.ui.cancel_caps"))), MenuChrome.controller(input));
        } else if (browser != null) browser.render(font, width);
        else details.render(font, width);
    }

    void drawGame(TexturedQuadRenderer renderer, PixelFont font, InputHandler input) {
        int[] rgb = game.pixels(expansion);
        byte[] pixels = display.rgba();
        for (int i = 0, at = 0; i < rgb.length; i++) {
            pixels[at++] = (byte) (rgb[i] >> 16);
            pixels[at++] = (byte) (rgb[i] >> 8);
            pixels[at++] = (byte) rgb[i];
            pixels[at++] = (byte) 255;
        }
        if (texture == 0) texture = MasterTitleRomPreview.uploadTexture(display);
        else MasterTitleRomPreview.updateTexture(texture, display);
        renderer.drawTexture(texture, 0, 0, WIDTH, HEIGHT);
        if (game.awaitingStart()) {
            var start = ButtonPrompts.label(input, 0, ButtonPrompts.Button.START);
            start.ifPresent(key -> MenuChrome.keyCap(font, (WIDTH - MenuChrome.keyCapWidth(key)) / 2,
                    184, key, MenuChrome.controller(input)));
        } else if (game.emptySlot() || game.outsideMap()) {
            String text = game.emptySlot() ? UiMessages.text("menu.crackers.unsupported")
                    : UiMessages.text("menu.crackers.outside");
            MenuChrome.chip(font, (WIDTH - MenuChrome.chipWidth(text)) / 2, 200, text, true);
        }
    }

    @Override public void close() {
        if (loading != null) loading.cancel();
        if (browser != null) browser.cancel();
        if (console != null) console.close();
        if (texture != 0) PngTextureLoader.deleteTexture(texture);
        texture = 0;
        loading = null;
        browser = null;
        console = null;
        game = null;
    }
}

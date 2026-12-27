// Copyright (C) 2026 OpenGGF contributors. GPL-2.0-or-later, see LICENSE.
package willitrun.host;

import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneImage;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import willitrun.Doom;
import willitrun.api.Event;
import willitrun.core.Screen;
import willitrun.game.DoomApp;
import willitrun.skin.SonicLook;
import willitrun.world.Defs;

/** One visit: find the player's WAD, show the controls, then run Doom until the player quits. */
final class DoomScene implements ModScene, Controls.Game {
    private enum Page { NO_WAD, CHOOSE, CONTROLS, LOADING, PLAYING, LEAVING, FAILED }

    private final byte[] tables, info;
    private final WadFinder finder;
    private final MenuKeys keys = new MenuKeys();
    private final Controls controls = new Controls();
    private final Pace pace = new Pace();
    private Pages pages;
    private Page page;
    private List<WadFinder.Found> wads = List.of();
    private int cursor;

    private DoomApp app;
    private Screen screen;
    private int[] pixels;
    private SceneImage picture;
    private String failure, failureDetail;

    DoomScene(byte[] tables, byte[] info, WadFinder finder) {
        this.tables = tables;
        this.info = info;
        this.finder = finder;
    }

    @Override public void enter(SceneContext ctx) {
        ctx.audio().stopMusic();
        pages = new Pages(ctx.messages(), keys);
        search();
    }

    private void search() {
        wads = finder.find();
        cursor = Math.min(cursor, Math.max(0, wads.size() - 1));
        page = wads.isEmpty() ? Page.NO_WAD : wads.size() == 1 ? Page.CONTROLS : Page.CHOOSE;
    }

    /** Letters are for cheats and save names, not for OpenGGF's display shortcuts. */
    @Override public boolean capturesTextInput() { return page == Page.PLAYING; }

    @Override public void update(SceneContext ctx) {
        pace.watch(System.nanoTime());
        if (page == Page.PLAYING) {
            play(ctx);
            return;
        }
        keys.read(ctx);
        switch (page) {
            case NO_WAD -> {
                if (keys.back) ctx.exitToMasterTitle();
                else if (keys.accept) search();
            }
            case CHOOSE -> {
                cursor = Math.floorMod(cursor + keys.down, wads.size());
                if (keys.back) ctx.exitToMasterTitle();
                else if (keys.accept) page = Page.CONTROLS;
            }
            case CONTROLS -> {
                if (keys.accept) page = Page.LOADING;
                else if (keys.back) leavePage(ctx);
            }
            case LOADING -> load(ctx);
            case FAILED -> {
                if (keys.back || keys.accept) leavePage(ctx);
            }
            default -> { }
        }
    }

    /** Back to the list of games, or out when there is only one. */
    private void leavePage(SceneContext ctx) {
        if (page == Page.FAILED) search();
        else if (wads.size() > 1) page = Page.CHOOSE;
        else ctx.exitToMasterTitle();
    }

    private void load(SceneContext ctx) {
        WadFinder.Found wad = wads.get(cursor);
        byte[] data;
        try {
            data = WadFinder.read(wad.path());
        } catch (IOException e) {
            fail(ctx, "failed.read", wad, e);
            return;
        }
        EngineSound sound = new EngineSound(ctx.audio());
        try {
            app = new DoomApp(data, tables, info, new SaveFolder(ctx.storage()), sound);
        } catch (RuntimeException e) {
            // Whatever is wrong with the player's file, it shows as a failure to make sense of it.
            fail(ctx, "failed.wad", wad, e);
            return;
        }
        SonicLook.install(app.doom(), new RomArt(ctx.art()), sound);
        screen = new Screen(ctx.width(), ctx.height());
        pixels = new int[screen.pixels.length];
        picture = SceneImage.streaming(screen.width, screen.height);
        controls.clear();
        page = Page.PLAYING;
        play(ctx);
    }

    private void fail(SceneContext ctx, String message, WadFinder.Found wad, Exception reason) {
        // The page has room for one line, so whoever has to mend it finds the rest in the log.
        System.getLogger("will-it-run").log(System.Logger.Level.WARNING, "Doom stopped", reason);
        if (app != null) app.doom().sound.stopMusic();
        app = null;
        failure = ctx.messages().text(message, Map.of("file", wad.path().getFileName().toString()));
        failureDetail = reason.getMessage() != null ? reason.getMessage() : reason.toString();
        page = Page.FAILED;
    }

    private void play(SceneContext ctx) {
        try {
            controls.read(ctx, this);
            boolean tic = pace.tic();
            if (tic) {
                controls.fill(app.doom().pad);
                app.tic();
            }
            if (tic || app.doom().options.smooth) paint();
        } catch (RuntimeException e) {
            // A damaged level or picture is found only when it is used.
            fail(ctx, "failed.game", wads.get(cursor), e);
            return;
        }
        if (app.doom().control.quitRequested()) {
            app.doom().sound.stopMusic();
            page = Page.LEAVING;
            ctx.exitToMasterTitle();
        }
    }

    private void paint() {
        Doom doom = app.doom();
        app.draw(screen, pace.frac());
        int[] colours = doom.video.argb(screen.palette, doom.options.gamma);
        byte[] from = screen.pixels;
        for (int i = 0; i < from.length; i++) pixels[i] = colours[from[i] & 255];
        picture.update(pixels);
    }

    @Override public boolean event(Event event) { return app.event(event); }
    @Override public boolean menuOpen() { return app.doom().game.menuActive; }
    @Override public boolean playing() {
        return app.doom().game.state == Defs.GS_LEVEL && !app.doom().game.demoPlayback && !menuOpen();
    }

    @Override public void focusLost(SceneContext ctx) { if (page == Page.PLAYING) controls.releaseAll(this); }

    /** However the scene closes, the settings are kept. */
    @Override public void exit(SceneContext ctx) { if (app != null) app.doom().control.quit(); }

    @Override public void draw(SceneContext ctx, SceneCanvas canvas) {
        switch (page) {
            case NO_WAD -> pages.noWad(canvas, finder);
            case CHOOSE -> pages.choose(canvas, wads, cursor);
            case CONTROLS -> pages.controls(ctx, canvas, wads.get(cursor).title());
            case LOADING -> pages.loading(canvas, wads.get(cursor).title());
            case PLAYING, LEAVING -> canvas.draw(picture, 0, 0);
            case FAILED -> pages.failed(canvas, failure, failureDetail);
        }
    }
}

package tractor;

import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;

import java.util.EnumMap;

/** One master-title visit owns the tour, including the intervals between games. */
final class TractorScene implements ModScene {
    enum Page { TITLE, SHED, BOOKMARK, DRIVING, INSPECTION, NEXT, FINISHED, FAILED }
    static final int HIT = 55, END = 184;

    private final Controls keys = new Controls();
    private final EnumMap<Route.Game, Tractor> fleet = new EnumMap<>(Route.Game.class);
    private Workshop view;
    private Itinerary tour;
    private Itinerary.Bookmark bookmark;
    private boolean resume;
    private Crew crew;
    private BarnBand band;
    private Page page = Page.SHED;
    private TractorRun run;
    private int tick, inspection, pauseRow;

    @Override public void enter(SceneContext ctx) {
        view = new Workshop(ctx.messages());
        var available = ctx.gameplay().availableGames();
        tour = new Itinerary(available);
        bookmark = tour.read(ctx.storage());
        crew = new Crew(ctx.art(), available);
        band = new BarnBand(ctx.audio());
        if (!tour.fields.isEmpty()) page = Page.TITLE;
        preview(ctx);
    }

    private Tractor tractor(SceneContext ctx) {
        var game = tour.current().game();
        var machine = fleet.get(game);
        if (machine != null) return machine;
        var art = ctx.art().rom(game.code);
        if (art == null) return null;
        machine = new Tractor(art.character("sonic"), art.characterPalette("sonic"));
        fleet.put(game, machine);
        return machine;
    }

    private void preview(SceneContext ctx) {
        if (tour.fields.isEmpty()) return;
        var machine = tractor(ctx);
        if (machine == null) return;
        int slot = tick / 120;
        int level = (slot + (tick % 120 >= Garage.FIT ? 1 : 0)) % 7;
        if (page == Page.TITLE) level = 3;
        machine.preview(level, (slot / 7 & 1) == 0 ? 42 : 21, tick, false, false);
    }

    @Override public void update(SceneContext ctx) {
        tick++;
        keys.read(ctx);
        if (page == Page.TITLE || page == Page.SHED || page == Page.BOOKMARK || page == Page.FINISHED) {
            band.menu(keys.dx != 0 || keys.dy != 0 || keys.accept);
        }
        switch (page) {
            case TITLE -> {
                if (keys.back) ctx.exitToMasterTitle();
                else {
                    if (keys.accept || keys.dx != 0 || keys.dy != 0) {
                        tick = 0;
                        page = Page.SHED;
                    }
                    preview(ctx);
                }
            }
            case SHED -> {
                if (keys.back || keys.accept && tour.fields.isEmpty()) {
                    ctx.exitToMasterTitle();
                    return;
                }
                if (tour.fields.isEmpty()) return;
                tour.cursor = Math.floorMod(tour.cursor + keys.dy, 4);
                if (keys.dx != 0) {
                    tour.change(keys.dx);
                    if (tour.cursor == 2) bookmark = tour.read(ctx.storage());
                }
                preview(ctx);
                if (keys.accept) {
                    if (bookmark != null) {
                        resume = true;
                        page = Page.BOOKMARK;
                    } else {
                        tour.begin();
                        drive(ctx);
                    }
                }
            }
            case BOOKMARK -> {
                if (keys.dy != 0 || keys.dx != 0) resume = !resume;
                if (keys.back) page = Page.SHED;
                else if (keys.accept) {
                    if (resume) tour.resume(bookmark);
                    else tour.begin();
                    drive(ctx);
                }
            }
            case DRIVING -> driving();
            case NEXT -> drive(ctx);
            case INSPECTION -> inspect(ctx);
            case FINISHED -> {
                if (keys.accept || keys.back) shed(ctx);
            }
            case FAILED -> {
                if (keys.back) shed(ctx);
                else if (keys.dx != 0 && tour.stops() > 1) advance(ctx);
                else if (keys.accept) drive(ctx);
            }
        }
    }

    private void drive(SceneContext ctx) {
        var machine = tractor(ctx);
        if (machine == null) {
            page = Page.FAILED;
            return;
        }
        pauseRow = 0;
        run = new TractorRun(machine, tour.manual, band);
        page = Page.DRIVING;
        run.handle = ctx.gameplay().launchBehind(tour.current().spec(), run);
    }

    private void driving() {
        if (run.garage == null || !run.handle.isActive()) return;
        boolean wasInMenu = run.paused || run.garage.choosing();
        if (run.paused) {
            pauseRow = Math.floorMod(pauseRow + keys.dy, tour.stops() > 1 ? 4 : 3);
            if (keys.back) run.paused = false;
            else if (keys.accept) {
                run.paused = false;
                if (pauseRow == 1) run.handle.retry();
                else if (pauseRow > 1) {
                    run.skipping = pauseRow == 2 && tour.stops() > 1;
                    run.handle.leave();
                }
            }
        } else if (run.garage.choosing()) {
            if (keys.back) pause();
            else choose();
        } else if (keys.pause) {
            pause();
        }
        run.controls(keys.held, keys.boost, wasInMenu);
    }

    private void pause() {
        run.paused = true;
        pauseRow = 0;
    }

    private void choose() {
        if (keys.dx != 0) run.garage.toggle();
        if (keys.accept) run.garage.confirm();
    }

    @Override public void focusLost(SceneContext ctx) {
        if (page == Page.DRIVING && run.garage != null) pause();
    }

    @Override public void resumed(SceneContext ctx, RunEndReason reason) {
        switch (reason) {
            case ACT_COMPLETED -> {
                tour.clears++;
                tour.harvest += run.garage.collected();
                page = Page.INSPECTION;
                inspection = 0;
                park();
            }
            case LOAD_FAILED -> page = Page.FAILED;
            case LEFT -> {
                if (run.skipping) advance(ctx);
                else shed(ctx);
            }
            case ABORTED -> shed(ctx);
        }
    }

    private void inspect(SceneContext ctx) {
        var garage = run.garage;
        if (garage.choosing()) {
            choose();
        } else if (keys.back) {
            // Keep the clear even if the player heads straight back to the shed.
            advance(ctx);
            shed(ctx);
            return;
        } else if (garage.visiting() || garage.waiting()) {
            garage.service(tick);
            band.visit(garage);
        } else {
            inspection++;
            band.inspection(inspection - HIT);
            if (inspection >= END || (inspection >= HIT + 36 && keys.accept)) {
                advance(ctx);
                return;
            }
        }
        park();
    }

    private void park() {
        var garage = run.garage;
        boolean broken = inspection >= HIT;
        run.tractor.preview(garage.installed(), garage.guards(), tick, true, broken);
    }

    private void advance(SceneContext ctx) {
        page = tour.advance() ? Page.NEXT : Page.FINISHED;
        tour.save(ctx.storage());
    }

    private void shed(SceneContext ctx) {
        page = Page.SHED;
        bookmark = tour.read(ctx.storage());
        run = null;
        preview(ctx);
    }

    @Override public void draw(SceneContext ctx, SceneCanvas c) {
        switch (page) {
            case TITLE -> view.title(c, keys, fleet.get(tour.current().game()), tick);
            case SHED, BOOKMARK -> {
                view.shed(c, keys, tour, tour.fields.isEmpty() ? null : fleet.get(tour.current().game()), crew,
                        tick, bookmark != null);
                if (page == Page.BOOKMARK) view.resume(c, keys, tour, bookmark, resume);
            }
            case DRIVING -> {
                if (run.garage != null) view.drive(c, keys, tour, run, crew, pauseRow);
            }
            case INSPECTION -> view.inspection(c, keys, tour, run, crew, tick, inspection);
            case NEXT, FINISHED, FAILED -> view.report(c, keys, tour, page, tick);
        }
    }
}

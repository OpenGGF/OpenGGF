package openggf.bossrush;

import com.openggf.control.ButtonPrompts;
import com.openggf.control.PhysicalInputEvent;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneKeys;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.SceneMenuChrome;

import java.util.List;

import static com.openggf.mods.ui.MenuTheme.*;

final class BossRushScene implements ModScene {
    private static final int ROW_HEIGHT = 18;
    private static final int START_ROW = 8;
    private BossRushSettings settings = BossRushSettings.defaults();
    private List<BossRushGames> choices = List.of();
    private List<BossRushEncounter> route = List.of();
    private BossRushRun run;
    private BossRushRecords records;
    private BossRushRecords.Bests previousBests;
    private BossRushRun.Result result;
    private BossRushTally tally;
    private int resultSelection;
    private int resultPage;
    private boolean saved;
    private int selected = START_ROW;
    private boolean controller;
    private boolean loadFailed;

    @Override
    public void enter(SceneContext ctx) {
        choices = BossRushGames.available(ctx.gameplay().availableGames());
        if (!choices.isEmpty()) {
            settings = settings.withGames(choices.getFirst());
            route = settings.route();
        }
        records = new BossRushRecords(ctx.storage());
    }

    @Override
    public void update(SceneContext ctx) {
        if (run != null) return;
        for (PhysicalInputEvent event : ctx.physicalInput().events()) {
            if (event.pressed()) {
                if (event.kind() == PhysicalInputEvent.Kind.BUTTON) controller = true;
                if (event.kind() == PhysicalInputEvent.Kind.KEY) controller = false;
            }
        }
        boolean escapeConfirms = bound(ctx, ButtonPrompts.Button.A, SceneKeys.ESCAPE)
                || bound(ctx, ButtonPrompts.Button.C, SceneKeys.ESCAPE)
                || bound(ctx, ButtonPrompts.Button.START, SceneKeys.ESCAPE);
        boolean back = ctx.input().menuBack() || ctx.keyPressed(SceneKeys.ESCAPE) && !escapeConfirms;
        boolean confirm = ctx.input().menuAccept()
                || ctx.keyPressed(SceneKeys.ENTER) && !bound(ctx, ButtonPrompts.Button.B, SceneKeys.ENTER)
                || ctx.keyPressed(SceneKeys.KP_ENTER) && !bound(ctx, ButtonPrompts.Button.B, SceneKeys.KP_ENTER);
        if (result != null) {
            int pages = BossRushPresentation.resultPages(result);
            boolean vertical = ctx.input().menuUp() || ctx.input().menuDown();
            if (pages > 1 && vertical) {
                resultPage = Math.floorMod(resultPage + (ctx.input().menuUp() ? -1 : 1), pages);
            } else if (vertical || ctx.input().menuLeft() || ctx.input().menuRight()) {
                resultSelection = 1 - resultSelection;
            }
            if (back || confirm && resultSelection == 1) {
                result = null;
            } else if (confirm) {
                start(ctx);
            }
            return;
        }
        if (back) {
            ctx.exitToMasterTitle();
            return;
        }
        if (choices.isEmpty()) return;

        if (ctx.buttonRepeated(SceneButtons.UP)) move(-1);
        if (ctx.buttonRepeated(SceneButtons.DOWN)) move(1);
        if (ctx.buttonRepeated(SceneButtons.LEFT)) adjust(-1);
        if (ctx.buttonRepeated(SceneButtons.RIGHT)) adjust(1);
        if (confirm && selected == START_ROW) {
            start(ctx);
        }
    }

    private void move(int direction) {
        selected = Math.floorMod(selected + direction, START_ROW + 1);
    }

    private void start(SceneContext ctx) {
        loadFailed = false;
        result = null;
        previousBests = records.load(settings, route);
        run = new BossRushRun(settings, route, previousBests);
        run.launch(ctx.gameplay());
    }

    private static boolean bound(SceneContext ctx, ButtonPrompts.Button button, int key) {
        return ButtonPrompts.keyName(key).filter(name -> ctx.buttonLabel(button, false).orElse("").equals(name))
                .isPresent();
    }

    private void adjust(int delta) {
        var rings = settings.rings();
        var lives = settings.lives();
        var lifeLoss = settings.lifeLoss();
        var character = settings.character();
        var pitStops = settings.pitStops();
        var supplies = settings.restStopSupplies();
        var carry = settings.finalCarry();
        var games = settings.games();
        switch (selected) {
            case 0 -> games = next(games, choices, delta);
            case 1 -> rings = Math.clamp(rings + delta, 0, 50);
            case 2 -> lives = Math.clamp(lives + delta, 0, 99);
            case 3 -> lifeLoss = next(lifeLoss, List.of(BossRushSettings.LifeLoss.values()), delta);
            case 4 -> character = next(character, games.characters(), delta);
            case 5 -> pitStops = next(pitStops, List.of(BossRushSettings.PitStops.values()), delta);
            case 6 -> supplies = next(supplies, List.of(BossRushSettings.RestStopSupplies.values()), delta);
            case 7 -> carry = next(carry, List.of(BossRushSettings.Carry.values()), delta);
            default -> { return; }
        }
        boolean refresh = games != settings.games() || character != settings.character();
        settings = games != settings.games() ? settings.withGames(games)
                : new BossRushSettings(rings, lives, lifeLoss, character, supplies, carry, games, pitStops);
        if (refresh) route = settings.route();
        loadFailed = false;
    }

    private static <T> T next(T value, List<T> values, int delta) {
        return values.get(Math.floorMod(values.indexOf(value) + delta, values.size()));
    }

    @Override
    public void resumed(SceneContext ctx, RunEndReason reason) {
        if (run != null && run.chainFrom(ctx.gameplay(), reason)) {
            return;
        }
        if (reason == RunEndReason.LEFT && run != null && run.result() != null) {
            result = run.result();
            saved = records.save(settings, result);
            tally = BossRushTally.load(ctx.art(), run);
            resultSelection = 0;
            resultPage = 0;
        }
        run = null;
        loadFailed = reason == RunEndReason.LOAD_FAILED;
    }

    @Override
    public void draw(SceneContext ctx, SceneCanvas canvas) {
        if (run != null) {
            return;
        }
        String back = ctx.buttonLabel(ButtonPrompts.Button.B, controller).orElse(controller ? "B" : "ESC");
        String confirm = ctx.buttonLabel(ButtonPrompts.Button.A, controller).orElse(controller ? "A" : "ENTER");
        if (result != null) {
            BossRushPresentation.drawResults(canvas, result, previousBests, saved, resultSelection,
                    resultPage, confirm, back, tally);
            return;
        }
        SceneMenuChrome.page(canvas, "BOSS RUSH");
        if (choices.isEmpty()) {
            SceneMenuChrome.notice(canvas, SceneMenuChrome.Tone.INFO,
                    "Add Sonic 1, Sonic 2 or Sonic 3 & Knuckles from the title screen to play Boss Rush.",
                    MARGIN, BODY_TOP, canvas.width() - 2 * MARGIN);
            SceneMenuChrome.footer(canvas, List.of(SceneMenuChrome.hint(back, "Back")));
            return;
        }
        row(canvas, 0, "Games", settings.games().label);
        row(canvas, 1, "Starting rings", Integer.toString(settings.rings()));
        row(canvas, 2, "Lives", settings.lives() == 0 ? "None" : Integer.toString(settings.lives()));
        row(canvas, 3, "Life loss", settings.lifeLoss().label);
        row(canvas, 4, "Character", settings.character().label);
        row(canvas, 5, "Pit stops", settings.pitStops().label);
        row(canvas, 6, "Rest stop supplies", settings.restStopSupplies().label);
        row(canvas, 7, "Carry into Final Boss", settings.finalCarry().label);
        row(canvas, START_ROW, "Start run", loadFailed ? "Load failed" : route.size() + " fights");
        var action = selected == START_ROW ? SceneMenuChrome.hint(confirm, "Start")
                : SceneMenuChrome.hint(ARROWS_LR, "Change");
        var move = SceneMenuChrome.hint("UP/DOWN", "Select");
        var leave = SceneMenuChrome.hint(back, "Back");
        var hints = selected != START_ROW && !adjustable(selected)
                ? List.of(move, leave) : List.of(move, action, leave);
        SceneMenuChrome.footer(canvas, SceneMenuChrome.hintsWidth(hints) <= canvas.width() - 2 * MARGIN
                ? hints : hints.subList(1, hints.size()));
    }

    private boolean adjustable(int index) {
        return switch (index) {
            case 0 -> choices.size() > 1;
            case 4 -> settings.games().characters().size() > 1;
            default -> index != START_ROW;
        };
    }

    private void row(SceneCanvas canvas, int index, String label, String value) {
        int y = BODY_TOP + index * ROW_HEIGHT;
        int width = canvas.width() - 2 * MARGIN;
        boolean dependent = index == 6;
        boolean dimmed = dependent && settings.pitStops() == BossRushSettings.PitStops.OFF;
        if (index == selected) SceneMenuChrome.focus(canvas, MARGIN, y, width, 17);
        if (index == START_ROW) {
            canvas.text(label, MARGIN + 9, y + 4, GOLD);
        } else {
            NameFont.draw(canvas, label, MARGIN + (dependent ? 17 : 9), y + 2, dimmed ? MUTED : TEXT);
        }
        int left = MARGIN + width / 2 + 2;
        boolean enabled = adjustable(index);
        if (index == selected && enabled) {
            SceneMenuChrome.arrow(canvas, left - 10, y + 5, -1);
            SceneMenuChrome.arrow(canvas, left + NameFont.width(value) + 6, y + 5, 1);
        }
        int colour = index == START_ROW ? (loadFailed ? RED : GOLD) : (enabled && !dimmed ? TEXT : MUTED);
        NameFont.draw(canvas, value, left, y + 2, colour);
    }
}

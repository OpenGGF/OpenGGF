package openggf.bossrush;

import com.openggf.control.ButtonPrompts;
import com.openggf.control.PhysicalInputEvent;
import com.openggf.mods.ModMessages;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneKeys;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.SceneMenuChrome;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.openggf.mods.ui.MenuTheme.*;

final class BossRushScene implements ModScene {
    private static final int ROW_HEIGHT = 18;
    private static final int START_ROW = 8;
    private BossRushSettings settings = BossRushSettings.defaults();
    private BossRushSettings beforeTrial;
    private List<String> installed = List.of();
    private List<BossRushGames> choices = List.of();
    private List<BossRushEncounter> route = List.of();
    private BossRushCustomRoute.LoadedRoutes savedCustomRoutes;
    private BossRushRoutePicker picker;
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
    private boolean routeSaveFailed;

    @Override
    public void enter(SceneContext ctx) {
        if (beforeTrial != null) {
            settings = beforeTrial;
            beforeTrial = null;
        }
        installed = List.copyOf(ctx.gameplay().availableGames());
        choices = BossRushGames.available(installed);
        savedCustomRoutes = BossRushCustomRoute.loadAll(ctx.storage());
        routeSaveFailed = false;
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
        if (picker != null) {
            var action = picker.update(ctx, confirm, back);
            if (action == BossRushRoutePicker.Action.START) {
                if (picker.dirty()) {
                    commitCustomRoute(ctx, picker.route(), picker.catalog());
                }
                picker = null;
                if (!route.isEmpty()) {
                    start(ctx);
                }
            } else if (action == BossRushRoutePicker.Action.CLOSE) {
                if (picker.dirty()) {
                    commitCustomRoute(ctx, picker.route(), picker.catalog());
                }
                picker = null;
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
        if (confirm && selected == 0 && settings.isCustomRoute()) {
            openPicker();
        } else if (confirm && selected == START_ROW) {
            if (settings.isCustomRoute() && route.isEmpty()) {
                openPicker();
            } else {
                start(ctx);
            }
        }
    }

    private void move(int direction) {
        do {
            selected = Math.floorMod(selected + direction, START_ROW + 1);
        } while (settings.hardTrial() && selected != 0 && selected != START_ROW);
    }

    private void openPicker() {
        var catalog = BossRushCustomRoute.catalog(installed, settings.character());
        var current = BossRushCustomRoute.resolve(savedCustomRoutes.routes().get(settings.character()), catalog);
        picker = new BossRushRoutePicker(catalog, current);
        loadFailed = false;
        routeSaveFailed = false;
    }

    private void commitCustomRoute(SceneContext ctx, List<BossRushCustomRoute.Unit> units,
                                   List<BossRushCustomRoute.Unit> catalog) {
        var merged = BossRushCustomRoute.mergePreservingUnavailable(
                savedCustomRoutes.routes().get(settings.character()), units, catalog);
        if (merged.isEmpty()) {
            savedCustomRoutes.routes().remove(settings.character());
        } else {
            savedCustomRoutes.routes().put(settings.character(), merged);
        }
        routeSaveFailed = !savedCustomRoutes.save(ctx.storage());
        var expanded = BossRushCustomRoute.expand(units);
        settings = settings.withCustomRoute(expanded);
        route = settings.route();
        loadFailed = false;
    }

    private List<BossRushEncounter> resolvedCustomEncounters(BossRushSettings.Character character) {
        var catalog = BossRushCustomRoute.catalog(installed, character);
        var resolved = BossRushCustomRoute.resolve(savedCustomRoutes.routes().get(character), catalog);
        return BossRushCustomRoute.expand(resolved);
    }

    private void start(SceneContext ctx) {
        if (route.isEmpty()) return;
        loadFailed = false;
        result = null;
        previousBests = records.load(settings, route);
        run = new BossRushRun(settings, route, previousBests, ctx.messages());
        run.launch(ctx.gameplay());
    }

    private static boolean bound(SceneContext ctx, ButtonPrompts.Button button, int key) {
        return ButtonPrompts.keyName(key).filter(name -> ctx.buttonLabel(button, false).orElse("").equals(name))
                .isPresent();
    }

    private void changeGames(int delta) {
        int custom = choices.size();
        int current = settings.isCustomRoute() ? custom : choices.indexOf(settings.games());
        int next = Math.floorMod(current + delta, custom + 1);
        // Insert the trial immediately after Sonic 2, in either direction.
        // Custom and Sonic 3 & Knuckles stay neighbours when both are present.
        int sonic2 = choices.indexOf(BossRushGames.SONIC_2);
        if (!settings.hardTrial() && sonic2 >= 0 && (delta > 0 ? current : next) == sonic2) {
            beforeTrial = settings;
            settings = BossRushSettings.emeraldHillHard();
        } else {
            if (settings.hardTrial()) {
                // The trial shares Sonic 2's index. Left returns to that cartridge.
                if (delta < 0) next = sonic2;
                settings = beforeTrial;
                beforeTrial = null;
            }
            settings = next == custom
                    ? settings.withCustomRoute(resolvedCustomEncounters(settings.character()))
                    : settings.withGames(choices.get(next));
        }
        route = settings.route();
        loadFailed = false;
    }

    private void adjust(int delta) {
        if (selected == 0) {
            changeGames(delta);
            return;
        }
        if (settings.hardTrial()) return;
        var rings = settings.rings();
        var lives = settings.lives();
        var lifeLoss = settings.lifeLoss();
        var character = settings.character();
        var pitStops = settings.pitStops();
        var supplies = settings.restStopSupplies();
        var carry = settings.finalCarry();
        var games = settings.games();
        boolean custom = settings.isCustomRoute();
        switch (selected) {
            case 1 -> rings = Math.clamp(rings + delta, 0, 50);
            case 2 -> lives = Math.clamp(lives + delta, 0, 99);
            case 3 -> lifeLoss = next(lifeLoss, List.of(BossRushSettings.LifeLoss.values()), delta);
            case 4 -> character = next(character, availableCharacters(), delta);
            case 5 -> pitStops = next(pitStops, List.of(BossRushSettings.PitStops.values()), delta);
            case 6 -> supplies = next(supplies, List.of(BossRushSettings.RestStopSupplies.values()), delta);
            case 7 -> carry = next(carry, List.of(BossRushSettings.Carry.values()), delta);
            default -> { return; }
        }
        boolean runnerChanged = character != settings.character();
        if (custom) {
            var customEncounters = runnerChanged
                    ? resolvedCustomEncounters(character) : settings.route();
            settings = new BossRushSettings(rings, lives, lifeLoss, character, supplies, carry, games, pitStops,
                    customEncounters);
            route = settings.route();
        } else {
            settings = new BossRushSettings(rings, lives, lifeLoss, character, supplies, carry, games, pitStops);
            if (runnerChanged) route = settings.route();
        }
        loadFailed = false;
    }

    private List<BossRushSettings.Character> availableCharacters() {
        return settings.isCustomRoute() ? BossRushCustomRoute.characters(installed) : settings.games().characters();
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
        ModMessages messages = ctx.messages();
        String back = ctx.buttonLabel(ButtonPrompts.Button.B, controller).orElse(controller ? "B" : "ESC");
        String confirm = ctx.buttonLabel(ButtonPrompts.Button.A, controller).orElse(controller ? "A" : "ENTER");
        if (result != null) {
            BossRushPresentation.drawResults(canvas, result, previousBests, saved, resultSelection,
                    resultPage, confirm, back, tally, messages);
            return;
        }
        if (picker != null) {
            picker.draw(canvas, confirm, back, settings.character(), messages);
            return;
        }
        SceneMenuChrome.page(canvas, BossRushText.msg(messages, "menu.title", "BOSS RUSH"));
        if (choices.isEmpty()) {
            BossRushText.notice(canvas, SceneMenuChrome.Tone.INFO,
                    BossRushText.msg(messages, "menu.no_games",
                            "Add Sonic 1, Sonic 2 or Sonic 3 & Knuckles from the title screen to play Boss Rush."),
                    MARGIN, BODY_TOP, canvas.width() - 2 * MARGIN, BossRushText.languageTag(messages));
            BossRushText.footer(canvas, List.of(SceneMenuChrome.hint(back, BossRushText.msg(messages, "hint.back", "Back"))));
            return;
        }
        String gamesValue = settings.hardTrial()
                ? BossRushText.msg(messages, "menu.value.ehz_hard", "Emerald Hill Hard")
                : settings.isCustomRoute()
                ? (routeSaveFailed
                ? BossRushText.msg(messages, "menu.value.custom_save_failed", "Custom (save failed)")
                : BossRushText.msg(messages, "menu.value.custom", "Custom"))
                : settings.games().label;
        row(canvas, 0, BossRushText.msg(messages, "menu.row.games", "Games"), gamesValue);
        row(canvas, 1, BossRushText.msg(messages, "menu.row.starting_rings", "Starting rings"),
                Integer.toString(settings.rings()));
        row(canvas, 2, BossRushText.msg(messages, "menu.row.lives", "Lives"),
                settings.lives() == 0 ? BossRushText.msg(messages, "menu.value.none", "None")
                        : Integer.toString(settings.lives()));
        row(canvas, 3, BossRushText.msg(messages, "menu.row.life_loss", "Life loss"), settings.lifeLoss().label(messages));
        row(canvas, 4, BossRushText.msg(messages, "menu.row.character", "Character"), settings.character().label);
        row(canvas, 5, BossRushText.msg(messages, "menu.row.pit_stops", "Pit stops"), settings.pitStops().label(messages));
        row(canvas, 6, BossRushText.msg(messages, "menu.row.rest_stop_supplies", "Rest stop supplies"),
                settings.hardTrial() ? "-" : settings.restStopSupplies().label(messages));
        row(canvas, 7, BossRushText.msg(messages, "menu.row.carry_final", "Carry into Final Boss"),
                settings.hardTrial() ? "-" : settings.finalCarry().label(messages));
        String startValue = loadFailed ? BossRushText.msg(messages, "menu.value.load_failed", "Load failed")
                : settings.hardTrial() ? BossRushText.msg(messages, "menu.value.hard_rules", "10 hits · 1.5×")
                : settings.isCustomRoute() && route.isEmpty()
                ? BossRushText.msg(messages, "menu.value.choose_bosses", "Choose bosses")
                : BossRushText.msg(messages, "common.fights_count", Map.of("count", route.size()),
                route.size() == 1 ? "1 fight" : route.size() + " fights");
        row(canvas, START_ROW, BossRushText.msg(messages, "menu.row.start_run", "Start run"), startValue);
        var hints = new ArrayList<SceneMenuChrome.Hint>();
        hints.add(SceneMenuChrome.hint("UP/DOWN", BossRushText.msg(messages, "hint.select", "Select")));
        if (selected == 0 && settings.isCustomRoute()) {
            hints.add(SceneMenuChrome.hint(ARROWS_LR, BossRushText.msg(messages, "hint.change", "Change")));
            hints.add(SceneMenuChrome.hint(confirm, BossRushText.msg(messages, "hint.edit_route", "Edit route")));
        } else if (selected == START_ROW) {
            hints.add(SceneMenuChrome.hint(confirm, settings.isCustomRoute() && route.isEmpty()
                    ? BossRushText.msg(messages, "hint.choose", "Choose")
                    : BossRushText.msg(messages, "hint.start", "Start")));
        } else if (adjustable(selected)) {
            hints.add(SceneMenuChrome.hint(ARROWS_LR, BossRushText.msg(messages, "hint.change", "Change")));
        }
        hints.add(SceneMenuChrome.hint(back, BossRushText.msg(messages, "hint.back", "Back")));
        int budget = canvas.width() - 2 * MARGIN;
        while (hints.size() > 1 && BossRushText.hintsWidth(canvas, hints) > budget) {
            hints.removeFirst();
        }
        BossRushText.footer(canvas, hints);
    }

    private boolean adjustable(int index) {
        if (settings.hardTrial()) return index == 0;
        return switch (index) {
            case 0 -> !choices.isEmpty();
            case 4 -> availableCharacters().size() > 1;
            default -> index != START_ROW;
        };
    }

    private void row(SceneCanvas canvas, int index, String label, String value) {
        int y = BODY_TOP + index * ROW_HEIGHT;
        int width = canvas.width() - 2 * MARGIN;
        boolean dependent = index == 6;
        boolean dimmed = dependent && settings.pitStops() == BossRushSettings.PitStops.OFF;
        if (index == selected) SceneMenuChrome.focus(canvas, MARGIN, y, width, 17);
        int left = MARGIN + width / 2 + 2;
        int labelX = MARGIN + (dependent ? 17 : 9);
        int labelBudget = Math.max(24, left - labelX - 14);
        if (index == START_ROW) {
            String fittedLabel = BossRushText.fitName(canvas, label, labelBudget);
            int th = canvas.textHeight(fittedLabel);
            int ty = th <= 10 ? y + 4 : y + Math.max(1, (17 - th) / 2);
            canvas.text(fittedLabel, MARGIN + 9, ty, GOLD);
        } else {
            BossRushText.drawName(canvas, BossRushText.fitName(canvas, label, labelBudget),
                    labelX, y + 2, dimmed ? MUTED : TEXT);
        }
        boolean enabled = adjustable(index);
        int valueBudget = Math.max(24, MARGIN + width - left - (enabled ? 14 : 6));
        String fittedValue = BossRushText.fitName(canvas, value, valueBudget);
        if (index == selected && enabled) {
            SceneMenuChrome.arrow(canvas, left - 10, y + 5, -1);
            SceneMenuChrome.arrow(canvas, left + BossRushText.nameWidth(canvas, fittedValue) + 6, y + 5, 1);
        }
        int colour = index == START_ROW
                ? (loadFailed ? RED : settings.isCustomRoute() && route.isEmpty() ? CYAN : GOLD)
                : index == 0 && settings.isCustomRoute() && routeSaveFailed ? AMBER
                : (enabled && !dimmed ? TEXT : MUTED);
        BossRushText.drawName(canvas, fittedValue, left, y + 2, colour);
    }
}

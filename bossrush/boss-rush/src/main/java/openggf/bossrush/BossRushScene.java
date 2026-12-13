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
    private static final int ROW_HEIGHT = 20;
    private static final int START_ROW = 6;
    private BossRushSettings settings = BossRushSettings.defaults();
    private final List<BossRushEncounter> route = BossRushEncounter.sonic2();
    private BossRushRun run;
    private BossRushRecords records;
    private BossRushRecords.Bests previousBests;
    private BossRushRun.Result result;
    private int resultSelection;
    private int resultPage;
    private boolean saved;
    private int selected = START_ROW;
    private boolean available;
    private boolean controller;
    private boolean loadFailed;

    @Override
    public void enter(SceneContext ctx) {
        available = ctx.gameplay().availableGames().contains(BossRushSettings.GAME_SET);
        records = new BossRushRecords(ctx.storage());
    }

    @Override
    public void update(SceneContext ctx) {
        if (run != null) {
            run.updateRestStop(ctx.input());
            return;
        }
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
        if (!available) return;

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
        var supplies = settings.restStopSupplies();
        var carry = settings.finalCarry();
        settings = switch (selected) {
            case 0 -> new BossRushSettings(Math.clamp(rings + delta, 0, 50), lives, lifeLoss, character, supplies, carry);
            case 1 -> new BossRushSettings(rings, Math.clamp(lives + delta, 0, 99), lifeLoss, character, supplies, carry);
            case 2 -> new BossRushSettings(rings, lives, next(lifeLoss, BossRushSettings.LifeLoss.values(), delta),
                    character, supplies, carry);
            case 3 -> new BossRushSettings(rings, lives, lifeLoss,
                    next(character, BossRushSettings.Character.forRoute(route), delta), supplies, carry);
            case 4 -> new BossRushSettings(rings, lives, lifeLoss, character,
                    next(supplies, BossRushSettings.RestStopSupplies.values(), delta), carry);
            case 5 -> new BossRushSettings(rings, lives, lifeLoss, character, supplies,
                    next(carry, BossRushSettings.Carry.values(), delta));
            default -> settings;
        };
    }

    private static <T extends Enum<T>> T next(T value, T[] values, int delta) {
        return values[Math.floorMod(value.ordinal() + delta, values.length)];
    }

    @Override
    public void resumed(SceneContext ctx, RunEndReason reason) {
        if (run != null && run.chainFrom(ctx.gameplay(), reason)) {
            return;
        }
        if (reason == RunEndReason.LEFT && run != null && run.result() != null) {
            result = run.result();
            saved = records.save(settings, result);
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
                    resultPage, confirm, back);
            return;
        }
        SceneMenuChrome.page(canvas, "BOSS RUSH");
        if (!available) {
            SceneMenuChrome.notice(canvas, SceneMenuChrome.Tone.INFO,
                    "Add your Sonic 2 ROM from the title screen to play Boss Rush.",
                    MARGIN, BODY_TOP, canvas.width() - 2 * MARGIN);
            SceneMenuChrome.footer(canvas, List.of(SceneMenuChrome.hint(back, "Back")));
            return;
        }
        row(canvas, 0, "Starting rings", Integer.toString(settings.rings()));
        row(canvas, 1, "Lives", settings.lives() == 0 ? "None" : Integer.toString(settings.lives()));
        row(canvas, 2, "Life loss", settings.lifeLoss().label);
        row(canvas, 3, "Character", settings.character().label);
        row(canvas, 4, "Rest stop supplies", settings.restStopSupplies().label);
        row(canvas, 5, "Carry into Final Boss", settings.finalCarry().label);
        row(canvas, START_ROW, "Start run", "");
        if (loadFailed) {
            SceneMenuChrome.notice(canvas, SceneMenuChrome.Tone.ERROR, "The encounter could not be loaded.",
                    MARGIN, BODY_TOP + (START_ROW + 1) * ROW_HEIGHT + 8, canvas.width() - 2 * MARGIN);
        }
        var action = selected == START_ROW ? SceneMenuChrome.hint(confirm, "Start")
                : SceneMenuChrome.hint(ARROWS_LR, "Change");
        SceneMenuChrome.footer(canvas, List.of(action, SceneMenuChrome.hint(back, "Back")));
    }

    private void row(SceneCanvas canvas, int index, String label, String value) {
        int y = BODY_TOP + index * ROW_HEIGHT;
        int width = canvas.width() - 2 * MARGIN;
        if (index == selected) SceneMenuChrome.focus(canvas, MARGIN, y, width, 19);
        if (index == START_ROW) {
            canvas.text(label, MARGIN + 9, y + 5, GOLD);
        } else {
            NameFont.draw(canvas, label, MARGIN + 9, y + 5, TEXT);
            NameFont.draw(canvas, value, MARGIN + 154, y + 5, TEXT);
        }
    }
}

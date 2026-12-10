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
    private static final int ROW_HEIGHT = 23;
    private static final int START_ROW = 4;
    private BossRushSettings settings = BossRushSettings.defaults();
    private BossRushRun run;
    private int selected = START_ROW;
    private boolean available;
    private boolean controller;
    private boolean loadFailed;

    @Override
    public void enter(SceneContext ctx) {
        available = ctx.gameplay().availableGames().contains("s2");
    }

    @Override
    public void update(SceneContext ctx) {
        for (PhysicalInputEvent event : ctx.physicalInput().events()) {
            if (event.pressed()) {
                if (event.kind() == PhysicalInputEvent.Kind.BUTTON) controller = true;
                if (event.kind() == PhysicalInputEvent.Kind.KEY) controller = false;
            }
        }
        boolean escapeConfirms = bound(ctx, ButtonPrompts.Button.A, SceneKeys.ESCAPE)
                || bound(ctx, ButtonPrompts.Button.C, SceneKeys.ESCAPE)
                || bound(ctx, ButtonPrompts.Button.START, SceneKeys.ESCAPE);
        if (ctx.input().menuBack() || ctx.keyPressed(SceneKeys.ESCAPE) && !escapeConfirms) {
            ctx.exitToMasterTitle();
            return;
        }
        if (!available) return;

        if (ctx.buttonRepeated(SceneButtons.UP)) selected = Math.floorMod(selected - 1, START_ROW + 1);
        if (ctx.buttonRepeated(SceneButtons.DOWN)) selected = (selected + 1) % (START_ROW + 1);
        if (ctx.buttonRepeated(SceneButtons.LEFT)) adjust(-1);
        if (ctx.buttonRepeated(SceneButtons.RIGHT)) adjust(1);
        boolean confirm = ctx.input().menuAccept()
                || ctx.keyPressed(SceneKeys.ENTER) && !bound(ctx, ButtonPrompts.Button.B, SceneKeys.ENTER)
                || ctx.keyPressed(SceneKeys.KP_ENTER) && !bound(ctx, ButtonPrompts.Button.B, SceneKeys.KP_ENTER);
        if (confirm && selected == START_ROW) {
            loadFailed = false;
            run = new BossRushRun(settings, BossRushEncounter.sonic2());
            run.launch(ctx.gameplay());
        }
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
        settings = switch (selected) {
            case 0 -> new BossRushSettings(Math.clamp(rings + delta, 0, 50), lives, lifeLoss, character);
            case 1 -> new BossRushSettings(rings, Math.clamp(lives + delta, 0, 99), lifeLoss, character);
            case 2 -> new BossRushSettings(rings, lives, next(lifeLoss, BossRushSettings.LifeLoss.values(), delta), character);
            case 3 -> new BossRushSettings(rings, lives, lifeLoss, next(character, BossRushSettings.Character.values(), delta));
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
        run = null;
        loadFailed = reason == RunEndReason.LOAD_FAILED;
    }

    @Override
    public void draw(SceneContext ctx, SceneCanvas canvas) {
        SceneMenuChrome.page(canvas, "BOSS RUSH");
        String back = ctx.buttonLabel(ButtonPrompts.Button.B, controller).orElse(controller ? "B" : "ESC");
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
        row(canvas, START_ROW, "Start run", "");
        if (loadFailed) {
            SceneMenuChrome.notice(canvas, SceneMenuChrome.Tone.ERROR, "The encounter could not be loaded.",
                    MARGIN, BODY_TOP + 5 * ROW_HEIGHT + 8, canvas.width() - 2 * MARGIN);
        }
        String confirm = ctx.buttonLabel(ButtonPrompts.Button.A, controller).orElse(controller ? "A" : "ENTER");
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
            NameFont.draw(canvas, value, MARGIN + 125, y + 5, TEXT);
        }
    }
}

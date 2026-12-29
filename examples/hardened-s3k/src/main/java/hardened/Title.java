package hardened;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.audio.AudioManager;
import com.openggf.graphics.GraphicsManager;
import com.openggf.game.TitleScreenProvider;
import com.openggf.mods.ModMessages;
import java.util.Map;

/** Animated encounter lesson and title; selection is held by its session module. */
public final class Title implements TitleScreenProvider {
    private static final int RISE_TICKS = 24, LESSON_TOP = 86, MENU_TOP = 92;
    private final Canvas canvas;
    private final Runnable launch;
    private final ModMessages messages;
    private final String unavailable;
    private State state = State.INACTIVE;
    private int ticks;
    private boolean lesson;
    private int selected;
    /** Rows since the lesson page opened or closed; drives its short page slide. */
    private int pageTicks;

    Title(Canvas canvas, Runnable launch, ModMessages messages, String unavailable) {
        this.canvas = canvas;
        this.launch = launch;
        this.messages = messages;
        this.unavailable = unavailable;
    }
    private String t(String id) { return messages != null ? messages.text(id) : id; }
    private String t(String id, Map<String, ?> args) { return messages != null ? messages.text(id, args) : id; }
    @Override public void initialize() {
        state = State.ACTIVE; ticks = 0; lesson = false; selected = 0; pageTicks = RISE_TICKS;
    }
    @Override public void update(InputHandler input) { update(input, null); }
    @Override public void update(InputHandler input, AudioManager audio) {
        if (unavailable != null) return;
        // The host supplies audio on the first update, after the title has been installed.
        if (ticks == 0 && state == State.ACTIVE && audio != null) audio.playMusic(0x0F); // S&K MHZ1.
        ticks++; pageTicks++;
        if (state != State.ACTIVE || input == null) return;
        canvas.refreshPrompts(input);
        boolean replay = input.hasLogicalOverride();
        var logical = input.logical();
        boolean back = replay ? logical.menuBack() : MenuInput.back(input);
        boolean up = replay ? logical.menuUp() : MenuInput.up(input);
        boolean down = replay ? logical.menuDown() : MenuInput.down(input);
        boolean accept = replay ? logical.menuAccept() : MenuInput.accept(input);
        if (back) {
            if (lesson) {
                lesson = false;
                pageTicks = 0;
                if (audio != null) audio.playSfx(0x5B);
            }
            return;
        }
        if (!lesson && (up || down)) {
            selected = 1 - selected;
            if (audio != null) audio.playSfx(0x5B); // Native switch cue.
        }
        if (accept) {
            if (!lesson && selected == 1) {
                lesson = true;
                pageTicks = 0;
                if (audio != null) audio.playSfx(0x33);
            } else {
                launch.run();
                if (audio != null) audio.playSfx(0x63); // Native starpost cue accompanies the entry fade.
                state = State.EXITING;
            }
        }
    }
    @Override public void draw() { /* A presentation host supplies the drawing surface. */ }
    @Override public void draw(GraphicsManager graphics) {
        if (state != State.INACTIVE) canvas.draw(graphics, this::drawTitle);
    }
    private void drawTitle() {
        canvas.rect(0, 0, Canvas.WIDTH, Canvas.HEIGHT, 0x0B191E);
        // Soft canopy columns and drifting spores belong only to menu presentation.
        for (int band = 0; band < 7; band++) {
            int x = Math.floorMod(band * 53 - ticks / 4, 371) - 40;
            canvas.rect(x, 0, 26, Canvas.HEIGHT, 0x14302B, .55f);
            canvas.rect(x + 9, 0, 8, Canvas.HEIGHT, 0x1B3D35, .45f);
        }
        for (int spore = 0; spore < 16; spore++) {
            int x = Math.floorMod(spore * 71 + ticks / (3 + spore % 3) - spore * spore, Canvas.WIDTH);
            int y = Canvas.HEIGHT - Math.floorMod(spore * 43 + ticks * (1 + spore % 2) / 3, Canvas.HEIGHT + 16);
            canvas.rect(x, y, 2, 2, Canvas.GOLD, .28f + spore % 3 * .1f);
        }
        canvas.rect(0, 0, Canvas.WIDTH, 3, 0xFFCF74);
        canvas.rect(0, Canvas.HEIGHT - 3, Canvas.WIDTH, 3, 0xFFCF74);
        canvas.headline(t("title.heading"), 13, Canvas.GOLD);
        canvas.center(t("title.zone"), 39, Canvas.SAGE);
        if (unavailable != null) {
            canvas.headline(t("result.unavailable.title"), 80, Canvas.AMBER);
            canvas.centerWrapped(t(unavailable), 112, Canvas.MINT, 5);
            return;
        }
        canvas.warning(160, 70 + (ticks / 20 % 2), ticks, true);
        int rise = Math.max(0, RISE_TICKS - ticks) * 4;
        // Lesson and menu pages share one panel; switching nudges the page up into place.
        int page = Math.max(0, 6 - pageTicks) * 3;
        if (lesson) {
            int top = LESSON_TOP + rise + page;
            canvas.panel(top, 118);
            canvas.center(t("lesson.heading"), top + 6, Canvas.AMBER);
            canvas.label(t("lesson.step1"), 16, top + 24, Canvas.MINT);
            // Shape, motion and sound carry each rule; colour only reinforces them.
            canvas.label(t("lesson.step2"), 16, top + 38, Canvas.MINT);
            canvas.label(t("lesson.step3"), 16, top + 52, Canvas.MINT);
            canvas.label(t("lesson.step4"), 16, top + 66, Canvas.MINT);
            canvas.center(t("lesson.tip"), top + 82, Canvas.AMBER);
            canvas.center(t("lesson.controls", Map.of("confirm", canvas.confirmPrompt(), "back", canvas.backPrompt())),
                    top + 100, Canvas.SAGE);
        } else {
            int top = MENU_TOP + rise + page;
            canvas.panel(top, 104);
            canvas.center(t("menu.subtitle"), top + 8, Canvas.SAGE);
            for (int row = 0; row < 2; row++) {
                canvas.option(t(row == 0 ? "menu.begin" : "menu.how_to_play"), top + 31 + row * 21, row == selected, ticks);
            }
            canvas.center(t("menu.controls", Map.of("direction", canvas.directionPrompt(), "confirm", canvas.confirmPrompt())),
                    top + 86, Canvas.SAGE);
        }
        if (rise == 0) canvas.center(t("title.retry_hint", Map.of("start", canvas.startPrompt())), 207, Canvas.SAGE);
    }
    @Override public void setClearColor() { }
    @Override public void reset() { state = State.INACTIVE; }
    @Override public State getState() { return state; }
    @Override public boolean isExiting() { return state == State.EXITING; }
    @Override public boolean isActive() { return state != State.INACTIVE; }
    @Override public TitleScreenAction consumeExitAction() { return TitleScreenAction.ONE_PLAYER; }
    @Override public int startZoneIndex() { return 7; }
    @Override public int startActIndex() { return 0; }
}

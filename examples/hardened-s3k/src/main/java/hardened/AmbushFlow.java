package hardened;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.camera.Camera;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.LevelManager;
import com.openggf.game.mode.CourseControl;
import com.openggf.game.mode.GameplayFrameController;
import com.openggf.game.mode.GameplayFrameDisposition;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.level.Level;
import com.openggf.mods.ModMessages;
import java.util.Map;

/** Session-owned presentation holds around ordinary native gameplay and checkpoint reloads. */
public final class AmbushFlow implements GameplayFrameController, RewindSnapshottable<AmbushFlow.Snapshot> {
    public enum Screen { ENTRY, PLAY, CAUGHT, PAUSED, CLEAR, FAILED, RETRY, EXIT }
    public record Snapshot(Screen screen, int presentationTicks, int selected, boolean titleRequest, boolean freshRetry) { }
    /** Panel slide in/out, in presentation rows (entry) or admitted gameplay ticks (release). */
    static final int SLIDE_TICKS = 16;
    /**
     * Longest native death fall shown before the result panel. S3K routine 6 restarts the
     * level once the corpse passes Camera_Y_pos+$100 (sonic3k.asm:24541); this hold ends
     * at the bottom of the 224-row view, well before that, so the native restart, life
     * loss and game-over owners never run. Our retry menu owns what happens next.
     */
    static final int CAUGHT_MAX_TICKS = 120, CAUGHT_VIEW_BOTTOM = 224 + 4;
    private static final float RESULT_DIM = .56f;
    private final EncounterState encounter;
    private final Canvas canvas;
    private final ModMessages messages;
    private final String unavailable;
    private Level installedLevel;
    private Screen screen = Screen.ENTRY;
    private int presentationTicks;
    private int selected;
    private boolean titleRequest;
    private boolean freshRetry;
    private InputHandler liveInput;

    AmbushFlow(EncounterState encounter, Canvas canvas, ModMessages messages, String unavailable) {
        this.encounter = encounter;
        this.canvas = canvas;
        this.messages = messages;
        this.unavailable = unavailable;
    }
    private String t(String id) { return messages != null ? messages.text(id) : id; }
    private String t(String id, Map<String, ?> args) { return messages != null ? messages.text(id, args) : id; }
    public Screen screen() { return screen; }
    void attachInput(InputHandler input) { liveInput = input; canvas.refreshPrompts(input); }
    boolean ownsMenuInput(InputHandler input) { return screen != Screen.PLAY || input.logical().menuStart(); }
    void newLaunch() {
        installedLevel = null; titleRequest = false; freshRetry = false; liveInput = null;
        encounter.resetForLoad(); change(Screen.ENTRY);
    }
    private boolean hasPhysicalPost(LevelManager levelManager) {
        var post = levelManager.getCheckpointState();
        return post.isActive() && post.getLastCheckpointIndex() == EncounterPlan.POST_INDEX;
    }
    private void change(Screen next) { screen = next; presentationTicks = 0; selected = 0; }

    @Override public boolean beforeTick(CourseControl course, LogicalInputSnapshot input) {
        var services = course.objectServices();
        var level = services.levelManager().getCurrentLevel();
        if (installedLevel != level) {
            installedLevel = level;
            encounter.resetForLoad();
            boolean nativePost = level != null && level.getObjects().stream().anyMatch(spawn ->
                    spawn.objectId() == 0x34 && spawn.subtype() == EncounterPlan.POST_INDEX
                    && spawn.x() == EncounterPlan.POST_X && spawn.y() == EncounterPlan.POST_Y);
            // Launchers may skip the title. Keep an unsupported session out of play there too.
            if (unavailable != null) {
                encounter.abort(unavailable);
                change(Screen.FAILED);
            } else if (nativePost) change(Screen.ENTRY);
            else {
                encounter.abort("result.abort.checkpoint");
                change(Screen.FAILED);
            }
        }
        presentationTicks++;
        if (screen == Screen.ENTRY) {
            // Cover an initial request published by a deferred entry as well.
            course.finishInitialPresentation();
            // Neutral ordinary rows let the native fade, terrain and enemy-art
            // owners finish. Releasing input happens only after the completed row.
            return true;
        }
        if (screen == Screen.PLAY) {
            if (input.menuStart()) { change(Screen.PAUSED); return false; }
            return true;
        }
        // The native death arc keeps running on neutral rows, so the hit that ended the
        // run is visible before the result panel covers the world.
        if (screen == Screen.CAUGHT) return true;
        if (screen == Screen.RETRY) {
            if (presentationTicks >= 18) {
                // Native Level: re-entry consumes the actual physically saved starpost.
                // No fabricated checkpoint, position patch or outgoing-world rollback.
                if (freshRetry) course.loadLevel(7, 0);
                else course.restartFromCheckpoint();
                // ControlledFrameRuntime can adopt the card in this very row.
                // Our panel owns entry, but native teardown still loads the enemy art.
                course.finishInitialPresentation();
                encounter.resetForLoad(); change(Screen.ENTRY);
                // The reload invalidates the previous level visit and its services.
                course.objectServices().fadeManager().startFadeFromBlack(null);
            }
            return false;
        }
        if (screen == Screen.EXIT) {
            if (presentationTicks >= 18) titleRequest = true;
            return false;
        }
        boolean localMenu = liveInput != null && !liveInput.hasLogicalOverride();
        boolean back = localMenu ? MenuInput.back(liveInput) : input.menuBack();
        boolean up = localMenu ? MenuInput.up(liveInput) : input.menuUp();
        boolean down = localMenu ? MenuInput.down(liveInput) : input.menuDown();
        boolean accept = localMenu ? MenuInput.accept(liveInput) : input.menuAccept();
        if (back) {
            if (screen == Screen.PAUSED) change(Screen.PLAY);
            else change(Screen.EXIT);
            return false;
        }
        if (up || down) {
            selected = Math.floorMod(selected + (down ? 1 : -1), screen == Screen.PAUSED ? 3 : 2);
            services.playSfx(0x5B);
        }
        if (accept && presentationTicks > 8) {
            if (screen == Screen.PAUSED && selected == 0) change(Screen.PLAY);
            else if ((screen == Screen.PAUSED && selected == 1) || (screen != Screen.PAUSED && selected == 0)) {
                freshRetry = !hasPhysicalPost(services.levelManager());
                services.playSfx(0x63); change(Screen.RETRY);
            } else change(Screen.EXIT);
        }
        return false;
    }
    @Override public void afterTick(CourseControl course, boolean advanced) {
        if (!advanced) return;
        if (screen == Screen.ENTRY) {
            if (presentationTicks >= 45 && course.presentationReady()
                    && course.levelEntryArtReady()) {
                encounter.begin(); change(Screen.PLAY);
            }
            return;
        }
        var services = course.objectServices();
        if (screen == Screen.CAUGHT) {
            var player = services.playerQuery().mainPlayerOrNull();
            int below = player == null ? CAUGHT_VIEW_BOTTOM : player.getCentreY() - services.camera().getY();
            if (below >= CAUGHT_VIEW_BOTTOM || presentationTicks >= CAUGHT_MAX_TICKS) change(Screen.FAILED);
            return;
        }
        if (screen != Screen.PLAY) return;
        encounter.afterGameplayTick(services.playerQuery().mainPlayerOrNull(),
                hasPhysicalPost(services.levelManager()));
        if (encounter.failed()) change(encounter.aborted() ? Screen.FAILED : Screen.CAUGHT);
        else if (encounter.cleared()) {
            services.playSfx(0x6A); // Native goal cue; this is an encounter, not act results.
            change(Screen.CLEAR);
        }
    }
    @Override public boolean requiresExclusiveControl() { return true; }

    @Override public GameplayFrameDisposition beforeFrame(CourseControl course, LogicalInputSnapshot input) {
        if (!beforeTick(course, input)) return GameplayFrameDisposition.HOLD;
        // Choose after screen transitions, before the native row. Only the
        // row after entry completion can start moving the player.
        return screen == Screen.PLAY ? GameplayFrameDisposition.ADVANCE_NATIVE_INPUT
                : GameplayFrameDisposition.ADVANCE_CONTROLLED;
    }
    // The world holds in menus; the ambient ROM music and navigation cues continue.
    // Independent host pause still selects native silent presentation.
    @Override public boolean presentationPaused() { return false; }
    @Override public boolean consumeTitleRequest() {
        boolean requested = titleRequest; titleRequest = false; return requested;
    }
    @Override public void drawOverlay(GraphicsManager graphics, Camera camera, LevelManager level) {
        canvas.draw(graphics, () -> drawPanel(camera, level));
    }
    private void drawPanel(Camera camera, LevelManager level) {
        switch (screen) {
            case PLAY -> {
                drawStatus();
                drawCoach(coachLine(), coachColour());
                drawExitMarker(camera);
                // The entry card slides away over the first released ticks; movement is live.
                if (encounter.ticks() < SLIDE_TICKS) drawEntryCard(encounter.ticks() * 5);
            }
            case ENTRY -> drawEntryCard(Math.max(0, SLIDE_TICKS - presentationTicks) * 5);
            case CAUGHT -> {
                // A short red wash marks the fatal contact, then the native fall reads clearly.
                if (presentationTicks < 10) canvas.rect(0, 0, Canvas.WIDTH, Canvas.HEIGHT, 0xC0201A,
                        .32f * (10 - presentationTicks) / 10f);
                drawStatus();
                drawCoach(t("hud.caught"), Canvas.ALERT);
            }
            // Continue from the result panel's dim backdrop to black, with no brightness pop.
            case RETRY, EXIT -> canvas.rect(0, 0, Canvas.WIDTH, Canvas.HEIGHT, 0x000000,
                    RESULT_DIM + (1 - RESULT_DIM) * Math.min(1, presentationTicks / 18f));
            default -> drawResult(level);
        }
    }

    /** Top-right volley pips, clear of the native SCORE/TIME/RINGS digits. */
    private void drawStatus() {
        String label = t("hud.volleys");
        int labelWidth = canvas.width(label, 1);
        int pipsWidth = EncounterPlan.VOLLEY_COUNT * 12 + 4;
        int boxWidth = Math.max(98, labelWidth + pipsWidth + 16);
        int left = Canvas.WIDTH - 8 - boxWidth;
        int height = Canvas.fitsCompact(label) ? 16 : 20;
        canvas.rect(left, 6, boxWidth, height, Canvas.INK, .86f);
        canvas.border(left, 6, boxWidth, height, 0x4E7A66);
        canvas.label(label, left + 6, Canvas.fitsCompact(label) || Canvas.tall(label) ? 9 : 7, Canvas.SAGE);
        int pipStart = left + boxWidth - pipsWidth;
        for (int volley = 0; volley < EncounterPlan.VOLLEY_COUNT; volley++) {
            int x = pipStart + volley * 12;
            boolean spent = encounter.volleys() > volley;
            canvas.rect(x - 1, 9, 10, 10, 0x061012);
            canvas.rect(x, 10, 8, 8, spent ? Canvas.AMBER : 0x2C4A40);
        }
    }

    /** One short coaching line driven by the encounter's published phase. */
    private String coachLine() {
        var state = encounter;
        boolean post = state.checkpointTouched();
        return t(switch (state.phase()) {
            case WAITING -> post ? "coach.walk_in" : "coach.touch_starpost";
            case TELL -> "coach.wait_lock";
            case LOCKED -> "coach.locked_move";
            case VOLLEY_ONE -> "coach.volley_one";
            case VOLLEY_TWO -> "coach.volley_two";
            case RECOVERY -> "coach.recovery";
            // Clear also requires the physical post (EncounterState.afterGameplayTick).
            case RESTING -> post ? "coach.go_exit" : "coach.touch_post_exit";
        });
    }
    private int coachColour() {
        return switch (encounter.phase()) {
            case LOCKED -> presentationTicks / 4 % 2 == 0 ? Canvas.ALERT : Canvas.GOLD;
            case VOLLEY_ONE, VOLLEY_TWO -> Canvas.ALERT;
            case RESTING -> encounter.checkpointTouched() ? Canvas.CLEAR : Canvas.MINT;
            default -> Canvas.MINT;
        };
    }
    /** Bottom bar that starts right of the native lives icon (x 16..60). */
    private void drawCoach(String line, int colour) {
        boolean compact = Canvas.fitsCompact(line);
        int y = compact ? 198 : 194;
        int h = compact ? 17 : 22;
        int w = canvas.width(line, 1);
        int barX = w > 236 ? 8 : 68;
        int barW = w > 236 ? 304 : 244;
        canvas.rect(barX, y, barW, h, Canvas.INK, .86f);
        canvas.rect(barX, y, barW, 1, 0x4E7A66);
        canvas.label(line, barX + Math.max(4, (barW - w) / 2), compact ? 202 : Canvas.tall(line) ? 198 : 196, colour);
    }
    private void drawExitMarker(Camera camera) {
        boolean open = encounter.volleys() >= EncounterPlan.VOLLEY_COUNT && encounter.checkpointTouched()
                && encounter.phase() == EncounterState.Phase.RESTING;
        int x = EncounterPlan.EXIT_X - camera.getX();
        int y = EncounterPlan.EXIT_Y - camera.getY() - 42;
        if (x < 24 || x >= 300 || y < 30 || y >= 184) return;
        int colour = open ? Canvas.CLEAR : 0x9FB4AA;
        int nudge = open ? presentationTicks / 8 % 3 : 0;
        // Outlined arrow pointing along the shelf, with its state word above.
        canvas.rect(x - 13 + nudge, y - 1, 22, 5, 0x061012);
        canvas.rect(x + 3 + nudge, y - 4, 5, 11, 0x061012);
        canvas.rect(x - 12 + nudge, y, 20, 3, colour);
        canvas.rect(x + 4 + nudge, y - 3, 3, 9, colour);
        canvas.rect(x + 7 + nudge, y - 1, 2, 5, colour);
        String word = t(open ? "marker.exit" : "marker.wait");
        canvas.label(word, x - canvas.width(word, 1) / 2, Canvas.fitsCompact(word) ? y - 14 : y - 18, colour);
    }

    private void drawEntryCard(int drop) {
        if (drop >= 80) return;
        canvas.panel(142 + drop, 70);
        canvas.headline(t("title.heading"), 150 + drop, Canvas.GOLD);
        canvas.center(t("entry.line1"), 176 + drop, Canvas.MINT);
        canvas.center(t("entry.line2"), 192 + drop, Canvas.MINT);
    }

    private void drawResult(LevelManager level) {
        var state = encounter;
        int rise = Math.max(0, SLIDE_TICKS - presentationTicks) * 2;
        canvas.rect(0, 0, Canvas.WIDTH, Canvas.HEIGHT, 0x071319, RESULT_DIM);
        int top = 46 + rise;
        canvas.panel(top, 140);
        boolean aborted = state.aborted();
        boolean post = hasPhysicalPost(level);
        String title = t(screen == Screen.CLEAR ? "result.clear.title" : aborted ? "result.unavailable.title"
                : screen == Screen.FAILED ? "hud.caught" : "result.paused.title");
        int titleColour = screen == Screen.CLEAR ? Canvas.CLEAR : screen == Screen.FAILED && !aborted
                ? Canvas.ALERT : Canvas.GOLD;
        canvas.headline(title, top + 9, titleColour);
        if (screen == Screen.CLEAR) {
            canvas.center(t("result.clear.subtitle"), top + 34, Canvas.MINT);
            // Admitted gameplay ticks since movement was released; the native HUD
            // TIME also counts the entry hold, so this is labelled as seconds.
            int centis = state.ticks() * 100 / 60;
            var player = level.getObjectManager().getObjectServices().playerQuery().mainPlayerOrNull();
            int rings = player == null ? 0 : player.getRingCount();
            String seconds = String.format(java.util.Locale.ROOT, "%d.%02d", centis / 100, centis % 100);
            canvas.center(t("result.clear.stats", Map.of("seconds", seconds, "rings", rings)), top + 50, Canvas.SAGE);
        } else if (aborted) {
            String reason = state.failureReason();
            String display = reason.startsWith("result.abort.") ? t(reason) : reason;
            canvas.centerWrapped(display, top + 34, Canvas.MINT, 2);
        } else if (screen == Screen.FAILED) {
            canvas.center(t("result.failed.tip"), top + 34, Canvas.MINT);
            canvas.center(t(post ? "result.failed.with_post" : "result.failed.no_post"),
                    top + 50, Canvas.SAGE);
        } else {
            canvas.center(t("result.paused.subtitle"), top + 34, Canvas.MINT);
            canvas.center(t(post ? "result.paused.with_post" : "result.paused.no_post"),
                    top + 50, Canvas.SAGE);
        }
        int count = screen == Screen.PAUSED ? 3 : 2;
        for (int row = 0; row < count; row++) {
            String text = t(screen == Screen.PAUSED && row == 0 ? "result.option.resume"
                    : row == count - 1 ? "result.option.return_title"
                    : post ? "result.option.retry_post" : "result.option.start_fresh");
            canvas.option(text, top + 72 + row * 17, row == selected, presentationTicks);
        }
        canvas.center(t("menu.controls", Map.of("direction", canvas.directionPrompt(), "confirm", canvas.confirmPrompt())),
                top + 124, Canvas.SAGE);
    }
    @Override public String key() { return "hardened-s3k:flow"; }
    @Override public Snapshot capture() { return new Snapshot(screen, presentationTicks, selected, titleRequest, freshRetry); }
    @Override public void restore(Snapshot saved) {
        screen = saved.screen(); presentationTicks = saved.presentationTicks(); selected = saved.selected();
        titleRequest = saved.titleRequest(); freshRetry = saved.freshRetry();
    }
    @Override public void resetForMissingSnapshot() { newLaunch(); }
    @Override public void close() { encounter.abort("result.abort.closed"); }
}

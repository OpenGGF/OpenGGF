package com.openggf.testmode;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.game.MenuChrome;
import com.openggf.game.MasterTitlePointer;
import com.openggf.game.MenuFeedback;
import com.openggf.game.MenuFieldLines;
import com.openggf.game.MenuStyle;
import com.openggf.graphics.PixelFont;
import com.openggf.trace.catalog.TraceEntry;
import com.openggf.game.playback.PlaybackEntry;
import com.openggf.game.playback.PlaybackFacts;
import com.openggf.i18n.UiMessages;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.openggf.game.MenuFeedback.Cue.*;

/** Loading and held diagnostics for a trace selected in the playback browser. */
public final class TracePlaybackFeedback {
    public enum Result { NONE, LAUNCH, BACK }

    private static final int W = 320;
    private static final int BODY_TOP = 68;
    private static final int LINES_PER_PAGE = 11;
    /** Failure pages give their first line to the headline. */
    private static int fieldPitch() { return Math.max(11, MenuChrome.compactLineHeight() + 2); }
    private static int fieldTop() { return BODY_TOP + fieldPitch() + 2; }
    private static int fieldRows() { return Math.max(1, Math.min(LINES_PER_PAGE - 1, (196 - fieldTop()) / fieldPitch())); }

    private final TraceEntry selected;
    private final PixelFont font;
    private InputHandler input;
    private Result pendingResult = Result.NONE;
    private boolean loadingPresented;
    private boolean launchIssued;
    private boolean stopped;
    private boolean failureAnnounced;
    private int failurePage;
    private List<MenuChrome.FooterTarget> footerTargets = List.of();
    private boolean footerHasPages;

    public TracePlaybackFeedback(TraceEntry selected, PixelFont font) {
        this.selected = selected;
        this.font = font;
    }

    public void update(InputHandler input) { update(input, null); }

    public void update(InputHandler input, MasterTitlePointer pointer) {
        this.input = input;
        if (stopped) return;
        if (hasHeldFailure() && !failureAnnounced) { MenuFeedback.emit(ERROR); failureAnnounced = true; }
        if (pointer != null && (input.hasLogicalOverride() || !pointer.over(0, 0, W, 224))) pointer = null;
        if (pointer != null && pointer.backClick()) { acknowledge(true); return; }
        if (pointer != null && pointer.click()) {
            for (MenuChrome.FooterTarget target : footerTargets) {
                if (!target.contains(pointer)) continue;
                if (hasHeldFailure() && footerHasPages && target.index() == 0) {
                    int direction = pointer.x() < target.directionSplit() ? -1 : 1;
                    page(direction);
                } else acknowledge(!hasHeldFailure());
                return;
            }
        }
        if (pointer != null && pointer.wheel() != 0 && hasHeldFailure()) { page(-pointer.wheel()); return; }
        if (hasHeldFailure()) {
            int before = failurePage;
            if (MenuInput.left(input)) failurePage = Math.max(0, failurePage - 1);
            if (MenuInput.right(input)) failurePage = Math.min(pageCount() - 1, failurePage + 1);
            if (before != failurePage) MenuFeedback.emit(NAVIGATE);
            if (MenuInput.accept(input) || MenuInput.back(input)) acknowledge(MenuInput.back(input));
            return;
        }
        if (MenuInput.back(input)) {
            MenuFeedback.emit(CANCEL);
            finish();
        } else if (selected != null && loadingPresented && !launchIssued) {
            launchIssued = true;
            pendingResult = Result.LAUNCH;
        }
    }

    private void page(int direction) {
        int before = failurePage;
        failurePage = Math.clamp(failurePage + direction, 0, pageCount() - 1);
        if (before != failurePage) MenuFeedback.emit(NAVIGATE);
    }

    private void acknowledge(boolean cancel) {
        if (hasHeldFailure()) {
            TraceLaunchStatus.clear();
            TraceRunFailureStatus.clear();
        }
        MenuFeedback.emit(cancel ? CANCEL : CONFIRM);
        finish();
    }

    private void footer(List<MenuChrome.Hint> hints) {
        footerTargets = MenuChrome.footerLayout(W, null, hints, 0).targets();
        MenuChrome.footer(font, W, null, hints, controller());
        com.openggf.game.TouchMenuFooter.pointerOwned();
    }

    public void render() {
        if (font == null) return;
        font.beginMegaBatch();
        try {
            MenuChrome.page(font, W, UiMessages.text("menu.trace_feedback.title_caps"), UiMessages.text("menu.trace_feedback.subtitle_caps"),
                    UiMessages.text("menu.trace_feedback.summary"));
            if (hasHeldFailure()) {
                renderFailure();
            } else if (selected != null && !stopped) {
                renderLoading();
                loadingPresented = true;
            }
        } finally {
            font.endMegaBatch();
        }
    }

    /**
     * The loading card names the trace as the library row did (kind tag, game badge, identity),
     * repeats the facts that told it apart, then lists the launch steps in order: the selection
     * is done, preparation is under way and the replay starts by itself.
     */
    private void renderLoading() {
        MenuChrome.descriptionBox(font, 9, 52, W - 18, 92, List.of(), List.of());
        MenuChrome.label(font, UiMessages.text("menu.trace_feedback.loading_caps"), 17, 59, MenuChrome.GOLD);
        int x = 17 + MenuChrome.tag(font, 17, 75, UiMessages.text("menu.trace_feedback.trace_tag"), MenuChrome.CYAN) + 4;
        x += MenuChrome.gameBadge(font, x, 75, selected.gameId()) + 6;
        MenuChrome.compact(font, MenuChrome.fitCompact(identity(selected), W - 17 - x), x, 76, MenuChrome.WHITE);
        MenuChrome.compact(font, MenuChrome.fitCompact(facts(selected), W - 34), 17, 89, MenuChrome.MUTED);
        MenuChrome.fill(font, 17, 102, W - 34, 1, MenuChrome.EDGE, .8f);
        MenuChrome.icon(font, MenuChrome.Icon.CHECK, 17, 108, MenuChrome.GREEN);
        MenuChrome.compact(font, UiMessages.text("menu.trace_feedback.step_selected"), 29, 108, MenuChrome.TEXT);
        MenuChrome.triangle(font, 19, 120, 3, 'R', MenuChrome.GOLD, 1f);
        MenuChrome.compact(font, UiMessages.text("menu.trace_feedback.step_preparing"), 29, 119, MenuChrome.GOLD);
        MenuChrome.fill(font, 19, 133, 3, 3, MenuChrome.DIM);
        MenuChrome.compact(font, UiMessages.text("menu.trace_feedback.step_autostart"), 29, 130, MenuChrome.DIM);
        MenuChrome.icon(font, MenuChrome.Icon.INFO, 12, 156, MenuChrome.CYAN);
        MenuChrome.compact(font, UiMessages.text("menu.trace_feedback.details_tip"), 23, 156, MenuChrome.MUTED);
        footerHasPages = false;
        footer(List.of(MenuChrome.hint(backHint(), UiMessages.text("menu.trace_feedback.cancel_caps"))));
    }

    private static String identity(TraceEntry entry) {
        return entry.isRun() ? entry.runManifest().runId() : entry.dir().getFileName().toString();
    }

    /** One-based zone/act (or special stage / run size), team and exact length, as in the library summary. */
    private static String facts(TraceEntry entry) {
        List<String> facts = new ArrayList<>();
        // Start, team and length come from metadata through the playback catalogue owner, never from the label.
        facts.add(PlaybackFacts.traceStart(entry));
        if (entry.team() != null && entry.team().mainCharacter() != null)
            facts.add(PlaybackFacts.team(entry.team().mainCharacter(), entry.team().sidekicks()));
        if (entry.frameCount() > 0) facts.add(PlaybackFacts.length(entry.isRun()
                ? new PlaybackEntry.Extent.RunTraceFrames(entry.frameCount())
                : new PlaybackEntry.Extent.TraceFrames(entry.frameCount())));
        return String.join("   ", facts);
    }

    private void renderFailure() {
        List<MenuFieldLines.Line> lines = failureLines();
        int pages = Math.max(1, (lines.size() + fieldRows() - 1) / fieldRows());
        failurePage = Math.min(failurePage, pages - 1);
        String title = TraceRunFailureStatus.current().isPresent() ? UiMessages.text("menu.trace_feedback.failed_caps")
                : UiMessages.text("menu.trace_feedback.launch_failed_caps");
        MenuChrome.icon(font, MenuChrome.Icon.WARNING, 12, 50, MenuChrome.RED);
        MenuChrome.compact(font, title, 23, 50, MenuChrome.RED);
        if (pages > 1) {
            String page = UiMessages.text("menu.trace_feedback.page", Map.of("page", failurePage + 1, "pages", pages));
            MenuChrome.compact(font, page, W - 12 - MenuChrome.compactWidth(page), 50, MenuChrome.DIM);
        }
        MenuChrome.descriptionBox(font, 9, 62, W - 18, 136, List.of(), List.of());
        // One plain line says what happened; the exact diagnostic follows in its own labelled field.
        MenuChrome.compact(font, MenuStyle.pageText(failureHeadline(), W - 32, MenuStyle.COMPACT, failurePage * 90), 16, BODY_TOP + MenuChrome.compactMetrics().above(), MenuChrome.WHITE);
        MenuFieldLines.draw(font, lines, failurePage * fieldRows(), fieldRows(), 16, fieldTop() + MenuChrome.compactMetrics().above(), fieldPitch(),
                labelWidth());
        List<MenuChrome.Hint> hints = new ArrayList<>();
        if (pages > 1) hints.add(MenuChrome.leftRight(input, UiMessages.text("menu.trace_feedback.page_caps")));
        // Either key clears the failure and returns to the Playback list with the same row selected.
        hints.add(MenuChrome.hint(confirmHint(), UiMessages.text("menu.trace_feedback.back_to_list_caps")));
        footerHasPages = pages > 1;
        footer(hints);
    }

    private static List<MenuFieldLines.Field> failureFields() {
        List<MenuFieldLines.Field> fields = new ArrayList<>();
        var run = TraceRunFailureStatus.current();
        if (run.isPresent()) {
            var failure = run.get();
            fields.add(new MenuFieldLines.Field(UiMessages.text("menu.trace_feedback.field.segment"), Long.toString(failure.segmentIndex())));
            if (failure.isComparison()) {
                fields.add(new MenuFieldLines.Field(UiMessages.text("menu.trace_feedback.field.expected"), failure.expectedIdentity(), MenuChrome.GREEN));
                fields.add(new MenuFieldLines.Field(UiMessages.text("menu.trace_feedback.field.actual"), failure.actualIdentity(), MenuChrome.RED));
            } else fields.add(new MenuFieldLines.Field(UiMessages.text("menu.trace_feedback.field.error"), failure.reason(), MenuChrome.WHITE));
            fields.add(new MenuFieldLines.Field(UiMessages.text("menu.trace_feedback.field.cursor"), Long.toString(failure.cursor())));
            fields.add(new MenuFieldLines.Field(UiMessages.text("menu.trace_feedback.field.steps"), Long.toString(failure.stepCount())));
        } else TraceLaunchStatus.current().ifPresent(failure -> {
            fields.add(new MenuFieldLines.Field(UiMessages.text("menu.trace_feedback.field.trace"), failure.traceLabel()));
            fields.add(new MenuFieldLines.Field(UiMessages.text("menu.trace_feedback.field.error"), failure.reason(), MenuChrome.WHITE));
        });
        return fields;
    }

    private static int labelWidth() { return MenuFieldLines.labelWidth(failureFields()); }

    /** Complete diagnostic values wrapped by measured width, paged rather than shortened. */
    private static List<MenuFieldLines.Line> failureLines() {
        List<MenuFieldLines.Field> fields = failureFields();
        int labelWidth = MenuFieldLines.labelWidth(fields);
        return MenuFieldLines.layout(fields, labelWidth, W - 34 - labelWidth);
    }

    /** The plain-language summary: by failure class for a launch, by kind for a replay. */
    static String failureHeadline() {
        var run = TraceRunFailureStatus.current();
        if (run.isPresent()) return run.get().isComparison()
                ? UiMessages.text("menu.trace_feedback.stopped_matching") : UiMessages.text("menu.trace_feedback.stopped_early");
        return TraceLaunchStatus.current().map(TraceLaunchStatus.Failure::headline).orElse("");
    }

    private static boolean hasHeldFailure() {
        return TraceLaunchStatus.current().isPresent() || TraceRunFailureStatus.current().isPresent();
    }

    private int pageCount() {
        return Math.max(1, (failureLines().size() + fieldRows() - 1) / fieldRows());
    }

    private void finish() { stopped = true; pendingResult = Result.BACK; }
    private String confirmHint() { return MenuChrome.confirmKey(input); }
    private String backHint() { return MenuChrome.backKey(input); }
    private boolean controller() { return MenuChrome.controller(input); }

    public Result consumeResult() {
        Result result = pendingResult;
        pendingResult = Result.NONE;
        return result;
    }

    public TraceEntry selectedEntry() { return selected; }
    public void launchFailed() { loadingPresented = false; launchIssued = true; }
    public void markFailureFeedbackAnnounced() { failureAnnounced = true; }
}

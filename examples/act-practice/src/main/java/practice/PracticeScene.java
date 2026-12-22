package practice;

import com.openggf.mods.ui.SceneMenuChrome;
import static com.openggf.mods.ui.MenuTheme.*;

import com.openggf.control.ButtonPrompts;
import com.openggf.control.PhysicalInputEvent;
import com.openggf.mods.ModMessages;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunSpec;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneKeys;
import com.openggf.mods.scene.SceneStorage;
import com.openggf.mods.ui.CompactFont;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Picks a game's first act and practises it. The run keeps special stages and rewind (unlike a
 * timed attack) but returns here when the act is complete; the host races your previous attempt.
 *
 * <p>The page echoes the engine's menus with the public canvas and fonts only ({@link SceneMenuChrome}):
 * a navy page under a gold-ruled header, the choice as one focused card with its best time, a
 * result line whose icon and colour say what happened, and a footer of key caps that name the
 * keyboard or the controller, whichever was pressed last. As in every scene, A, C or Start (Enter
 * on a keyboard) confirms and B (Escape) goes back.
 */
public final class PracticeScene implements ModScene {
    private static final String COMPACT_EXTRA = " .:-_/+><=!?%[]()*, '&;@$#";
    private static final int CARD_H = 38;
    private List<String> games = List.of();
    private int selected;
    private final PracticeHost host = new PracticeHost();
    private final Map<String, Integer> bests = new HashMap<>();
    private ModMessages messages;
    private SceneMenuChrome.Tone resultTone;
    private String resultId = "";
    private int resultTime = -1;
    /** Key caps name controller buttons after a pad press, keyboard keys after a key press. */
    private boolean pad;
    /**
     * The confirm and back keys as this tick names them: Enter and Escape on a keyboard (or the bound
     * keys when those are rebound to the opposite button), and on a controller the physical buttons
     * that produce Genesis A and B on the player's pad family (from the host's live bindings, the
     * Genesis names without live input). An empty key is left out of the footer.
     */
    private String confirmKey = "ENTER";
    private String backKey = "ESC";

    /** Practice keeps stages and rewind but hands control back when the act is done. */
    static GameplayRunPolicy practicePolicy() {
        return new GameplayRunPolicy(true, true, GameplayRunPolicy.ActCompletion.RETURN_TO_HOST, true, false,
                GameplayRunPolicy.DeathRestart.STOCK, true, true);
    }

    @Override
    public void enter(SceneContext ctx) {
        messages = ctx.messages();
        games = ctx.gameplay().availableGames();
        SceneStorage storage = ctx.storage();
        for (String game : games) bests.put(game, PracticeHost.storedBest(storage, game));
    }

    @Override
    public void update(SceneContext ctx) {
        messages = ctx.messages();
        pad = controller(ctx, pad);
        // Enter confirms and Escape goes back beside the Genesis buttons, unless the player bound one of
        // those keys to the opposite button: then the binding decides, so no press does both.
        boolean enterBacks = bound(ctx, ButtonPrompts.Button.B, SceneKeys.ENTER);
        boolean keypadEnterBacks = bound(ctx, ButtonPrompts.Button.B, SceneKeys.KP_ENTER);
        boolean escapeConfirms = bound(ctx, ButtonPrompts.Button.A, SceneKeys.ESCAPE)
                || bound(ctx, ButtonPrompts.Button.C, SceneKeys.ESCAPE) || bound(ctx, ButtonPrompts.Button.START, SceneKeys.ESCAPE);
        boolean accept = ctx.buttonPressed(SceneButtons.START | SceneButtons.A | SceneButtons.C)
                || ctx.keyPressed(SceneKeys.ENTER) && !enterBacks || ctx.keyPressed(SceneKeys.KP_ENTER) && !keypadEnterBacks;
        boolean back = ctx.buttonPressed(SceneButtons.B) || ctx.keyPressed(SceneKeys.ESCAPE) && !escapeConfirms;
        confirmKey = pad ? ctx.buttonLabel(ButtonPrompts.Button.A, true).orElse("A")
                : enterBacks ? ctx.buttonLabel(ButtonPrompts.Button.A, false).orElse("") : "ENTER";
        backKey = pad ? ctx.buttonLabel(ButtonPrompts.Button.B, true).orElse("B")
                : escapeConfirms ? ctx.buttonLabel(ButtonPrompts.Button.B, false).orElse("") : "ESC";
        if (back || games.isEmpty() && accept) {
            ctx.exitToMasterTitle();
            return;
        }
        if (games.isEmpty()) {
            return;
        }
        if (ctx.buttonRepeated(SceneButtons.LEFT)) selected = Math.floorMod(selected - 1, games.size());
        if (ctx.buttonRepeated(SceneButtons.RIGHT)) selected = Math.floorMod(selected + 1, games.size());
        if (accept) {
            String game = games.get(selected);
            host.prepare(game, ctx.storage(), messages);
            host.attach(ctx.gameplay().launch(new RunSpec(game, 0, 0, "sonic", practicePolicy()), host));
        }
    }

    /** True when the player bound {@code key} itself to {@code button}: compared by the host's own key names. */
    private static boolean bound(SceneContext ctx, ButtonPrompts.Button button, int key) {
        var name = ButtonPrompts.keyName(key);
        return name.isPresent() && ctx.buttonLabel(button, false).equals(name);
    }

    /** True once the last button or key press came from a controller; unchanged on a quiet tick. */
    private static boolean controller(SceneContext ctx, boolean previous) {
        boolean result = previous;
        for (PhysicalInputEvent event : ctx.physicalInput().events()) {
            if (!event.pressed()) continue;
            if (event.kind() == PhysicalInputEvent.Kind.KEY) result = false;
            else if (event.kind() == PhysicalInputEvent.Kind.BUTTON) result = true;
        }
        return result;
    }

    @Override
    public void resumed(SceneContext ctx, RunEndReason reason) {
        messages = ctx.messages();
        host.retrySave();
        String game = host.game();
        int before = bests.getOrDefault(game, -1);
        if (!game.isEmpty() && host.bestFrames() >= 0) bests.put(game, host.bestFrames());
        switch (reason) {
            case ACT_COMPLETED -> {
                int time = host.lastTimeFrames();
                boolean record = time >= 0 && (before < 0 || time < before);
                resultTone = SceneMenuChrome.Tone.GOOD;
                resultTime = time;
                resultId = record ? "result.complete_best" : "result.complete";
            }
            case LOAD_FAILED -> {
                resultTone = SceneMenuChrome.Tone.ERROR;
                resultTime = -1;
                resultId = "result.load_failed";
            }
            default -> {
                resultTone = null;
                resultTime = -1;
                resultId = "";
            }
        }
    }

    @Override
    public void draw(SceneContext ctx, SceneCanvas canvas) {
        ModMessages text = ctx.messages();
        messages = text;
        String lang = text != null ? text.languageTag() : "en";
        int width = canvas.width();
        SceneMenuChrome.page(canvas, t("scene.title"));
        int x = MARGIN + 6;
        int maxW = width - 2 * x;
        if (games.isEmpty()) {
            // An empty choice is information, not a warning: what is missing, then the next step.
            int y = BODY_TOP + 6;
            SceneMenuChrome.icon(canvas, SceneMenuChrome.Tone.INFO, x, y + 3);
            String heading = t("empty.heading");
            canvas.text(heading, x + 10, y, TEXT);
            drawParagraph(canvas, t("empty.body"), x + 10, y + canvas.textHeight(heading) + 2, maxW - 10, MUTED, lang);
            drawFooter(canvas, hints());
            return;
        }
        int y = drawParagraph(canvas, t("intro.body"), x, BODY_TOP, maxW, MUTED, lang);
        // The retry key is the keyboard's R in the act, so it is said here rather than offered as a key cap.
        y = drawParagraph(canvas, t("intro.retry"), x, y + 2, maxW, DIM, lang);
        // The choice: one focused card, the game between arrows and its best time under it.
        int best = bests.getOrDefault(games.get(selected), -1);
        String note = best >= 0
                ? t("card.best", Map.of("time", PracticeHost.format(best)))
                : t("card.no_best");
        String game = PracticeNames.gameName(games.get(selected));
        int noteH = canvas.textHeight(note);
        int cardH = Math.max(CARD_H, 22 + noteH + 4);
        int cardY = y + 6;
        int cardX = MARGIN;
        int cardW = width - 2 * MARGIN;
        SceneMenuChrome.focus(canvas, cardX, cardY, cardW, cardH);
        canvas.text(game, (width - canvas.textWidth(game)) / 2, cardY + 5, GOLD);
        canvas.text(note, Math.max(cardX + 16, (width - canvas.textWidth(note)) / 2), cardY + 19, TEXT);
        if (games.size() > 1) {
            SceneMenuChrome.arrow(canvas, cardX + 8, cardY + (cardH - 7) / 2, -1);
            SceneMenuChrome.arrow(canvas, cardX + cardW - 12, cardY + (cardH - 7) / 2, 1);
            SceneMenuChrome.dots(canvas, width / 2, cardY + cardH + 5, games.size(), selected);
        }
        y = cardY + cardH + 12;
        if (resultTone != null) y = drawNotice(canvas, resultTone, formatResult(), x, y, maxW, lang) + 2;
        String notice = host.persistenceNotice();
        if (!notice.isEmpty()) {
            y = drawNotice(canvas, SceneMenuChrome.Tone.WARNING, notice, x, y, maxW, lang) + 2;
        }
        drawFooter(canvas, hints());
    }

    private static int drawParagraph(SceneCanvas canvas, String text, int x, int y, int maxWidth, int argb, String lang) {
        for (String line : wrapText(canvas, text, maxWidth, lang)) {
            canvas.text(line, x, y, argb);
            y += canvas.textHeight(line) + 1;
        }
        return y;
    }

    private static int drawNotice(SceneCanvas canvas, SceneMenuChrome.Tone tone, String text,
                                  int x, int y, int maxWidth, String lang) {
        SceneMenuChrome.icon(canvas, tone, x, y + 3);
        return drawParagraph(canvas, text, x + 10, y, maxWidth - 10, SceneMenuChrome.colour(tone), lang);
    }

    private static void drawFooter(SceneCanvas canvas, List<SceneMenuChrome.Hint> hints) {
        int width = canvas.width();
        canvas.fill(0, FOOTER_Y, width, canvas.height() - FOOTER_Y, INK);
        canvas.fill(0, FOOTER_Y, width, 1, 0xFF1C2960);
        int total = 0;
        for (SceneMenuChrome.Hint hint : hints) {
            if (total > 0) total += 10;
            total += SceneMenuChrome.capWidth(hint.key()) + 4 + measureHintLabel(canvas, hint.label());
        }
        int x = Math.max(MARGIN, width - MARGIN - total);
        int y = FOOTER_Y + 4;
        for (SceneMenuChrome.Hint hint : hints) {
            x += SceneMenuChrome.cap(canvas, x, y, hint.key());
            String label = hint.label();
            if (fitsCompact(label)) {
                String upper = label.toUpperCase(Locale.ROOT);
                CompactFont.draw(canvas, upper, x + 4, y + 2, 1, TEXT);
                x += 4 + CompactFont.width(upper, 1) + 10;
            } else {
                int h = canvas.textHeight(label);
                int top = h <= 12 ? y + (12 - h) / 2
                        : Math.max(FOOTER_Y + 1, FOOTER_Y + (canvas.height() - FOOTER_Y - h) / 2);
                canvas.text(label, x + 4, top, TEXT);
                x += 4 + canvas.textWidth(label) + 10;
            }
        }
    }

    private static int measureHintLabel(SceneCanvas canvas, String label) {
        return fitsCompact(label) ? CompactFont.width(label.toUpperCase(Locale.ROOT), 1) : canvas.textWidth(label);
    }

    private static boolean fitsCompact(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            boolean asciiAlnum = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9');
            if (!asciiAlnum && COMPACT_EXTRA.indexOf(c) < 0) return false;
        }
        return true;
    }

    private static List<String> wrapText(SceneCanvas canvas, String text, int maxWidth, String lang) {
        List<String> lines = new ArrayList<>();
        for (String paragraph : text.split("\n", -1)) {
            if (paragraph.isEmpty()) {
                lines.add("");
                continue;
            }
            BreakIterator breaks = BreakIterator.getLineInstance(Locale.forLanguageTag(lang));
            breaks.setText(paragraph);
            StringBuilder current = new StringBuilder();
            int start = breaks.first();
            for (int end = breaks.next(); end != BreakIterator.DONE; start = end, end = breaks.next()) {
                String token = paragraph.substring(start, end);
                String candidate = (current.toString() + token).stripTrailing();
                if (!current.isEmpty() && canvas.textWidth(candidate) > maxWidth) {
                    lines.add(current.toString().stripTrailing());
                    current.setLength(0);
                    current.append(token.stripLeading());
                } else {
                    current.append(token);
                }
            }
            if (!current.isEmpty()) lines.add(current.toString().stripTrailing());
        }
        return lines;
    }

    private String t(String id) { return messages != null ? messages.text(id) : id; }
    private String t(String id, Map<String, ?> args) { return messages != null ? messages.text(id, args) : id; }

    private String formatResult() {
        if (resultId.isEmpty()) return "";
        if (resultId.equals("result.load_failed")) return t(resultId);
        return t(resultId, Map.of("time", PracticeHost.format(resultTime)));
    }

    /** What the keys do here, named for the device pressed last (Start and C confirm too). */
    private List<SceneMenuChrome.Hint> hints() {
        List<SceneMenuChrome.Hint> hints = new java.util.ArrayList<>();
        if (games.size() > 1) hints.add(SceneMenuChrome.hint(ARROWS_LR, t("hint.game")));
        if (!games.isEmpty() && !confirmKey.isEmpty()) hints.add(SceneMenuChrome.hint(confirmKey, t("hint.practise")));
        if (!backKey.isEmpty()) hints.add(SceneMenuChrome.hint(backKey, t("hint.back")));
        return hints;
    }

    @Override public void exit(SceneContext ctx) { host.retrySave(); }

    PracticeHost hostForTest() {
        return host;
    }

    /** The footer's key caps as {@code KEY label} pairs, for the device pressed last (tests). */
    List<String> hintsForTest() {
        return hints().stream().map(hint -> hint.key() + " " + hint.label()).toList();
    }

    /** The result line and its tone, or empty (tests). */
    String resultForTest() { return resultTone == null ? "" : resultTone + ": " + formatResult(); }
}

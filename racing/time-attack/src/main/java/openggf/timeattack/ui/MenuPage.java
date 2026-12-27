package openggf.timeattack.ui;

import com.openggf.control.ButtonPrompts;
import com.openggf.control.PhysicalInputEvent;
import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneKeys;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.PixelCanvas;
import com.openggf.mods.ui.TextLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Time Attack pages' shared look, drawn only through the public scene canvas and fonts: a
 * header band with the bold title and an optional scope chip, light {@link NameFont} rows and
 * prose wrapped by measured width, a gold-edged focus band, and a footer of key caps.
 * {@link LocalizedText} picks the face for each text, so every OpenGGF locale renders cleanly.
 */
public final class MenuPage {
    private MenuPage() { }

    public static final int INK = 0xFF02081C;
    public static final int NAVY = 0xFF05123B;
    public static final int HEAD = 0xFF0A245C;
    public static final int BUTTON = 0xFF0D2961;
    public static final int EDGE = 0xFF2B4F9E;
    public static final int FOCUS_FILL = 0xFF1C4AA8;
    public static final int GOLD = 0xFFFFD64D;
    public static final int CYAN = 0xFF80E8FF;
    public static final int AMBER = 0xFFFFB840;
    public static final int RED = 0xFFFF6B6B;
    public static final int GREEN = 0xFF73EB94;
    public static final int TEXT = 0xFFE8EDFF;
    public static final int MUTED = 0xFFB8C4E6;
    public static final int DIM = 0xFF8794BD;
    public static final int FAINT = 0xFF56628A;

    private static final int BACKGROUND = 0x030A26;
    private static final int CHECKER = 0x14000000 | 0x3A5BA8;
    private static final int BODY = 0xB805123B;
    private static final int CAP_FACE = 0xFF1A2B5E;
    private static final int CAP_EDGE = 0xFFC9D4F5;
    private static final int CAP_SHADOW = 0xFF00050F;

    public static final int HEADER_H = 29;
    /** Height of a {@link #tag} or {@link #segments} whose labels are all in the compact font. */
    public static final int TAG_H = 11;
    /** Rows from the top of that box to its capitals. */
    private static final int LABEL_TOP = 2;
    /** Where a {@link #tag} sits in the header band: its middle. */
    public static final int HEADER_TAG_Y = (HEADER_H - 2 - TAG_H) / 2;
    public static final int FOOTER_Y = 205;
    /** First row of the page body (under the header and its subtitle). */
    public static final int BODY_TOP = 48;
    /** Height of a light row: one {@link NameFont} line box (its accent space sits above the letters). */
    public static final int ROW_H = NameFont.LINE_HEIGHT;
    public static final int MARGIN = 8;

    /** Keyboard arrow pairs drawn as triangles inside a cap. */
    public static final String ARROWS_LR = "LEFT/RIGHT";
    public static final String ARROWS_UD = "UP/DOWN";

    /**
     * One footer hint: a key cap and what it does here. A shortcut repeats an action the page also
     * offers as a row (J for Join by code), so a narrow footer leaves it out before the others.
     */
    public record Hint(String key, String label, boolean shortcut) {
        public Hint {
            // An empty key (a key the player left unbound) is a hint footers leave out.
            key = key == null ? "" : key;
            label = label == null ? "" : label;
        }

        public Hint(String key, String label) { this(key, label, false); }
    }

    public static Hint hint(String key, String label) { return new Hint(key, label); }

    /** A hint for a key that repeats one of the page's rows; see {@link Hint}. */
    public static Hint shortcut(String key, String label) { return new Hint(key, label, true); }

    /**
     * Which device names the keys: true once the last button or key press this view saw came from a
     * controller, false after a keyboard press; unchanged on a quiet tick.
     */
    public static boolean controller(ViewInput input, boolean previous) {
        boolean result = previous;
        var physical = input.physicalInput();
        if (physical == null) return result;
        for (PhysicalInputEvent event : physical.events()) {
            if (!event.pressed()) continue;
            if (event.kind() == PhysicalInputEvent.Kind.KEY) result = false;
            else if (event.kind() == PhysicalInputEvent.Kind.BUTTON) result = true;
        }
        return result;
    }

    /** The keys a page names this tick, for the device pressed last ({@link #controller}). */
    public record Keys(boolean pad, String confirm, String back, String start, String select, String details) {
        public Keys(boolean pad, String confirm, String back, String start, String select) {
            this(pad, confirm, back, start, select, pad ? "R3" : "F1");
        }

        /** Before any input: the keyboard's own keys. */
        public static Keys keyboard() { return new Keys(false, "ENTER", "ESC", "ENTER", ""); }

        public static Keys of(ViewInput input, Keys previous) {
            if (input.touchPad()) return new Keys(true, "A", "B", "START", "A", "C");
            boolean pad = controller(input, previous == null ? false : previous.pad());
            ButtonPrompts.Button a = ButtonPrompts.Button.A;
            ButtonPrompts.Button c = ButtonPrompts.Button.C;
            if (pad) {
                String confirm = label(input, a, true, "A");
                return new Keys(true, confirm, label(input, ButtonPrompts.Button.B, true, "B"),
                        label(input, ButtonPrompts.Button.START, true, "START"), confirm);
            }
            String select = label(input, a, false, label(input, c, false, ""));
            boolean enterBack = input.enterGoesBack(SceneKeys.ENTER);
            String confirm = enterBack ? (select.isEmpty() ? label(input, ButtonPrompts.Button.START, false, "")
                    : select) : "ENTER";
            String back = input.escapeConfirms() ? label(input, ButtonPrompts.Button.B, false, "") : "ESC";
            String start = enterBack ? label(input, ButtonPrompts.Button.START, false, "") : "ENTER";
            return new Keys(false, confirm, back, start, select);
        }

        private static String label(ViewInput input, ButtonPrompts.Button button, boolean controller, String fallback) {
            return input.buttonLabel(button, controller).orElse(fallback);
        }
    }

    // ------------------------------------------------------------------ page

    /** The page background, header band with {@code title}, optional scope chip and subtitle. */
    public static void page(SceneCanvas canvas, String title, String scope, String subtitle) {
        canvas.clear(BACKGROUND);
        int width = canvas.width();
        for (int y = 0; y < 224; y += 32) {
            for (int x = ((y / 32) % 2) * 32; x < width; x += 64) {
                canvas.fill(x, y, Math.min(32, width - x), Math.min(32, 224 - y), CHECKER);
            }
        }
        canvas.fill(0, HEADER_H, width, FOOTER_Y - HEADER_H, BODY);
        header(canvas, title, scope);
        subtitle(canvas, subtitle);
    }

    /**
     * As {@link #page}, with the scope chip in {@code scopeColour}: amber where the chip is a
     * warning about the page's contents (an UNVERIFIED results board), not just its scope.
     */
    public static void page(SceneCanvas canvas, String title, String scope, int scopeColour, String subtitle) {
        page(canvas, title, null, subtitle);
        if (scope != null && !scope.isEmpty()) {
            int tw = tagWidth(canvas, scope);
            int x = canvas.width() - MARGIN - tw;
            canvas.fill(x - 8, 0, tw + 8, HEADER_H - 2, HEAD);
            tag(canvas, x, HEADER_TAG_Y, scope, scopeColour);
        }
    }

    /** As {@link #page}, without the opaque background: the page is drawn over a running level. */
    public static void overlay(SceneCanvas canvas, String title, String scope, String subtitle) {
        canvas.clear(BACKGROUND);
        header(canvas, title, scope);
        subtitle(canvas, subtitle);
    }

    private static void header(SceneCanvas canvas, String title, String scope) {
        int width = canvas.width();
        canvas.fill(0, 0, width, HEADER_H, HEAD);
        canvas.fill(0, HEADER_H - 2, width, 1, GOLD);
        canvas.fill(0, HEADER_H - 1, width, 1, 0xFF664405);
        int scopeWidth = scope == null || scope.isEmpty() ? 0 : tagWidth(canvas, scope) + 8;
        String shown = TextLayout.ellipsis(title, Math.max(0, width - 2 * MARGIN - scopeWidth), canvas::textWidth);
        int th = canvas.textHeight(shown);
        int ty = th <= 10 ? 10 : Math.max(2, (HEADER_H - 2 - th) / 2);
        canvas.text(shown, MARGIN + 1, ty, GOLD);
        if (scopeWidth > 0) tag(canvas, width - MARGIN - tagWidth(canvas, scope), HEADER_TAG_Y, scope, CYAN);
    }

    private static void subtitle(SceneCanvas canvas, String subtitle) {
        if (subtitle == null || subtitle.isBlank()) return;
        String shown = LocalizedText.fitBody(canvas, subtitle, canvas.width() - 2 * MARGIN, "en");
        int y = HEADER_H + (LocalizedText.needsShaping(shown) ? 1 : 3);
        LocalizedText.drawBody(canvas, shown, MARGIN + 1, y, MUTED);
    }

    /**
     * First body Y below {@code subtitle}: {@link #BODY_TOP}, or a little lower under a taller script
     * (Arabic, Thai, Hindi, Bengali, Urdu) so the subtitle never meets the first row's focus border.
     */
    public static int bodyTop(String subtitle) {
        return subtitle == null || subtitle.isBlank() || !LocalizedText.needsShaping(subtitle) ? BODY_TOP
                : Math.max(BODY_TOP, HEADER_H + 1 + LocalizedText.bodyHeight(subtitle) + 4);
    }

    // ------------------------------------------------------------------ rows

    /** Row pitch for a list of {@code labels}: the tallest one's. */
    public static int rowHeight(String... labels) {
        int height = ROW_H;
        for (String label : labels) height = Math.max(height, LocalizedText.bodyHeight(label));
        return height;
    }

    /** The focus band: a blue fill with a one-pixel gold edge whose corners stay open. */
    public static void focus(PixelCanvas canvas, int x, int y, int w, int h) {
        canvas.fill(x, y, w, h, FOCUS_FILL);
        canvas.fill(x + 1, y - 1, w - 2, 1, GOLD);
        canvas.fill(x + 1, y + h, w - 2, 1, GOLD);
        canvas.fill(x - 1, y + 1, 1, h - 2, GOLD);
        canvas.fill(x + w, y + 1, 1, h - 2, GOLD);
    }

    /** Width of the label column for {@code labels}: the widest label and a gap. */
    public static int labelColumn(List<String> labels) {
        return labelColumn(null, labels);
    }

    /** Script-aware width of the label column for {@code labels}. */
    public static int labelColumn(PixelCanvas canvas, List<String> labels) {
        int widest = 0;
        for (String label : labels) widest = Math.max(widest, LocalizedText.bodyWidth(canvas, label));
        return widest + 12;
    }

    /**
     * A light field row at {@code y}: the label, then from {@code valueX} the value. A stepper
     * shows triangles either side of the value (gold while focused). Returns the value's x.
     */
    public static int field(SceneCanvas canvas, int y, int valueX, String label, String value, int valueColour,
                            boolean focused, boolean stepper) {
        return field(canvas, y, ROW_H, valueX, label, value, valueColour, focused, stepper);
    }

    /** As {@link #field} with an explicit row height for taller scripts. */
    public static int field(SceneCanvas canvas, int y, int rowH, int valueX, String label, String value, int valueColour,
                            boolean focused, boolean stepper) {
        int width = canvas.width();
        if (focused) focus(canvas, MARGIN, y, width - 2 * MARGIN, rowH);
        LocalizedText.drawBodyInRow(canvas, label, MARGIN + 6, y, rowH, focused ? TEXT : MUTED);
        int room = width - MARGIN - 6 - valueX - (stepper ? 18 : 0);
        String shown = LocalizedText.fitBody(canvas, value, Math.max(0, room), "en");
        int x = valueX;
        int triY = y + Math.max(2, (rowH - 7) / 2);
        if (stepper) {
            triangle(canvas, x, triY, 'L', focused ? GOLD : DIM);
            x += 9;
        }
        LocalizedText.drawBodyInRow(canvas, shown, x, y, rowH, valueColour);
        if (stepper) triangle(canvas, x + LocalizedText.bodyWidth(canvas, shown) + 5, triY, 'R', focused ? GOLD : DIM);
        return x;
    }

    /**
     * Tags drawn after a focused {@link #field}'s value and its right-hand triangle, left to right.
     * A tag that would run past the row's right edge is left out with every tag after it, so the
     * value is never covered. Returns how many were drawn.
     */
    public static int fieldBadges(SceneCanvas canvas, int y, int rowH, int valueX, String value, List<String> badges) {
        int right = canvas.width() - MARGIN - 4;
        int room = right - valueX - 18;
        String shown = LocalizedText.fitBody(canvas, value, Math.max(0, room), "en");
        int x = valueX + 9 + LocalizedText.bodyWidth(canvas, shown) + 5 + 6 + 4;
        int drawn = 0;
        for (String badge : badges) {
            int bw = tagWidth(canvas, badge);
            if (x + bw > right) break;
            x += tagInRow(canvas, x, y, rowH, badge, drawn == 0 ? CYAN : DIM) + 3;
            drawn++;
        }
        return drawn;
    }

    /**
     * The first of {@code visible} rows to show so row {@code focus} of {@code count} is in view,
     * keeping {@code previousFirst} when it already is (lists scroll only when the focus leaves them).
     */
    public static int scrollFirst(int previousFirst, int focus, int count, int visible) {
        if (count <= visible) return 0;
        int first = Math.clamp(previousFirst, 0, count - visible);
        if (focus < first) first = focus;
        if (focus >= first + visible) first = focus - visible + 1;
        return Math.clamp(first, 0, count - visible);
    }

    /** A light action row: a chevron and the label; disabled rows are faint. */
    public static void action(SceneCanvas canvas, int y, String label, boolean focused, boolean enabled) {
        action(canvas, y, ROW_H, label, focused, enabled);
    }

    /** As {@link #action} with an explicit row height for taller scripts. */
    public static void action(SceneCanvas canvas, int y, int rowH, String label, boolean focused, boolean enabled) {
        int width = canvas.width();
        if (focused) focus(canvas, MARGIN, y, width - 2 * MARGIN, rowH);
        chevron(canvas, MARGIN + 6, y + Math.max(2, (rowH - 7) / 2), focused ? GOLD : enabled ? DIM : FAINT);
        String shown = LocalizedText.fitBody(canvas, label, width - 2 * MARGIN - 20, "en");
        LocalizedText.drawBodyInRow(canvas, shown, MARGIN + 14, y, rowH, enabled ? (focused ? TEXT : MUTED) : FAINT);
    }

    /** Height of {@link #button}. */
    public static final int BUTTON_H = 16;

    /** Height of {@link #button} for {@code label}. */
    public static int buttonHeight(String label) {
        return Math.max(BUTTON_H, LocalizedText.bodyHeight(label) + 2);
    }

    /** A framed button with a centred label. */
    public static void button(SceneCanvas canvas, int x, int y, int w, String label, boolean focused,
                              boolean primary) {
        int h = buttonHeight(label);
        if (focused) focus(canvas, x, y, w, h);
        else {
            canvas.fill(x, y, w, h, BUTTON);
            outline(canvas, x, y, w, h, primary ? 0xFFB59A3F : EDGE);
        }
        if (primary && !LocalizedText.needsShaping(label)) {
            String shown = TextLayout.ellipsis(label, Math.max(0, w - 8), canvas::textWidth);
            canvas.text(shown, x + (w - canvas.textWidth(shown)) / 2, y + Math.min(3, (h - canvas.textHeight(shown)) / 2),
                    GOLD);
        } else {
            String text = LocalizedText.compactCovers(label) ? sentence(label) : label;
            String shown = LocalizedText.fitBody(canvas, text, Math.max(0, w - 8), "en");
            LocalizedText.drawBody(canvas, shown, x + (w - LocalizedText.bodyWidth(canvas, shown)) / 2,
                    y + LocalizedText.rowInset(h, LocalizedText.bodyHeight(shown)), primary ? GOLD : focused ? TEXT : MUTED);
        }
    }

    /** A two-way switch at {@code right}: compact labels, the chosen side lit. Returns its left x. */
    public static int segments(PixelCanvas canvas, int right, int y, String first, String second,
                               boolean secondChosen, boolean focused) {
        boolean names = LocalizedText.anyNames(first, second);
        int secondWidth = LocalizedText.compactWidth(canvas, second, names) + 10;
        int firstWidth = LocalizedText.compactWidth(canvas, first, names) + 10;
        int[] box = labelBox(names, first, second);
        int top = y + box[0];
        int secondX = right - secondWidth;
        int firstX = secondX - 1 - firstWidth;
        int lit = focused ? GOLD : CYAN;
        canvas.fill(firstX, top, firstWidth, box[1], secondChosen ? INK : 0xFF24418A);
        canvas.fill(secondX, top, secondWidth, box[1], secondChosen ? 0xFF24418A : INK);
        outline(canvas, firstX, top, firstWidth + 1 + secondWidth, box[1], EDGE);
        LocalizedText.drawCompact(canvas, first, firstX + 5, y + LABEL_TOP, secondChosen ? DIM : lit, names);
        LocalizedText.drawCompact(canvas, second, secondX + 5, y + LABEL_TOP, secondChosen ? lit : DIM, names);
        return firstX;
    }

    /**
     * The outlined box around compact labels whose capitals start {@link #LABEL_TOP} below its nominal
     * top: {@code {top, height}}, with the top relative to the nominal one. Accents, tails and other
     * scripts widen it on the side that needs it, so the text keeps its place and stays inside.
     */
    private static int[] labelBox(boolean names, String... labels) {
        int above = 0;
        int below = 0;
        for (String label : labels) {
            int[] rows = LocalizedText.compactRows(label, names);
            above = Math.max(above, rows[0]);
            below = Math.max(below, rows[1]);
        }
        int top = Math.min(0, LABEL_TOP - 1 - above);
        return new int[] {top, Math.max(TAG_H, LABEL_TOP + below + 1) - top};
    }

    /** A thin scroll bar from {@code top} spanning {@code height}. */
    public static void scrollbar(PixelCanvas canvas, int x, int top, int height, int first, int visible, int total) {
        if (total <= visible) return;
        canvas.fill(x, top, 2, height, 0xFF1A2B5E);
        int thumb = Math.max(6, height * visible / total);
        int y = top + (height - thumb) * first / Math.max(1, total - visible);
        canvas.fill(x, y, 2, thumb, CYAN);
    }

    // ------------------------------------------------------------------ text

    /** {@link NameFont} lines no wider than {@code width}; a word too wide is split between graphemes. */
    public static List<String> wrap(String text, int width) {
        return wrap(null, text, width, "en");
    }

    /** Locale-aware wrapped lines for {@code canvas} using {@link LocalizedText#wrap}. */
    public static List<String> wrap(PixelCanvas canvas, String text, int width, String languageTag) {
        if (text == null || text.isEmpty()) return List.of("");
        boolean shaped = LocalizedText.needsShaping(text);
        if (!shaped && isSpaceDelimitedTag(languageTag)) {
            List<String> lines = new ArrayList<>();
            for (String line : TextLayout.wrap(text, width, NameFont::width)) {
                if (NameFont.width(line) <= width) lines.add(line);
                else lines.addAll(TextEntry.wrapPixels(line, width));
            }
            return lines;
        }
        return LocalizedText.wrap(text, width, s -> LocalizedText.bodyWidth(canvas, s, shaped), languageTag);
    }

    private static boolean isSpaceDelimitedTag(String tag) {
        if (tag == null || tag.isBlank()) return true;
        String lower = tag.toLowerCase(Locale.ROOT);
        return !lower.startsWith("ja") && !lower.startsWith("zh") && !lower.startsWith("th");
    }

    /** Draws wrapped text from {@code y}, at most {@code maxLines}; returns the next y. */
    public static int paragraph(PixelCanvas canvas, String text, int x, int y, int width, int maxLines, int argb) {
        return paragraph(canvas, text, x, y, width, maxLines, argb, "en");
    }

    /** Draws locale-aware wrapped text from {@code y}, at most {@code maxLines}; returns the next y. */
    public static int paragraph(PixelCanvas canvas, String text, int x, int y, int width, int maxLines, int argb,
                                String languageTag) {
        boolean shaped = LocalizedText.needsShaping(text);
        List<String> lines = wrap(canvas, text, width, languageTag);
        int pitch = LocalizedText.bodyHeight(text);
        for (int i = 0; i < Math.min(maxLines, lines.size()); i++) {
            String line = lines.get(i);
            if (i == maxLines - 1 && lines.size() > maxLines) {
                line = LocalizedText.fitBody(canvas, line + " " + lines.get(i + 1), width, languageTag, shaped);
            }
            LocalizedText.drawBody(canvas, line, x, y, argb, shaped);
            y += pitch;
        }
        return y;
    }

    /** What a {@link #notice} reports, which picks its icon and colour. */
    public enum Tone { INFO, GOOD, WARNING, ERROR }

    /** An icon and wrapped sentence (at most two lines) from {@code y}; returns the next y. */
    public static int notice(PixelCanvas canvas, Tone tone, String text, int x, int y, int width) {
        return notice(canvas, tone, text, x, y, width, "en");
    }

    /** Locale-aware notice with icon and wrapped text. */
    public static int notice(PixelCanvas canvas, Tone tone, String text, int x, int y, int width, String languageTag) {
        return notice(canvas, tone, text, x, y, width, languageTag, 2);
    }

    /** As {@link #notice(PixelCanvas, Tone, String, int, int, int, String)}, of at most {@code maxLines} lines. */
    public static int notice(PixelCanvas canvas, Tone tone, String text, int x, int y, int width, String languageTag,
                             int maxLines) {
        if (text == null || text.isBlank()) return y;
        int colour = colour(tone);
        icon(canvas, tone, x, iconTop(text, y));
        return paragraph(canvas, text, x + 10, y, width - 10, maxLines, tone == Tone.INFO ? MUTED : colour, languageTag);
    }

    /** Top of an {@link #icon} beside the body line {@code text} whose row starts at {@code y}. */
    public static int iconTop(String text, int y) {
        return y + (LocalizedText.bodyHeight(text) - 7) / 2;
    }

    public static int colour(Tone tone) {
        return switch (tone) {
            case INFO -> CYAN;
            case GOOD -> GREEN;
            case WARNING -> AMBER;
            case ERROR -> RED;
        };
    }

    /** Lines a notice of {@code text} takes at {@code width}. */
    public static int noticeLines(String text, int width) {
        return text == null || text.isBlank() ? 0 : Math.min(2, wrap(text, width - 10).size());
    }

    /** A section caption: compact cyan text and a rule to {@code width}. */
    public static void section(PixelCanvas canvas, String text, int x, int y, int width) {
        String shown = LocalizedText.compactCovers(text) ? text.toUpperCase(Locale.ROOT) : text;
        LocalizedText.drawCompact(canvas, shown, x, y, CYAN);
        int start = x + LocalizedText.compactWidth(canvas, shown) + 5;
        if (start < x + width) canvas.fill(start, y + 3, x + width - start, 1, 0xFF24418A);
    }

    /**
     * A compact label in an outlined box, {@link #TAG_H} high at {@code y}, or taller around the same
     * place when its accents or script need it. Returns its width.
     */
    public static int tag(PixelCanvas canvas, int x, int y, String text, int argb) {
        String shown = LocalizedText.compactCovers(text) ? text.toUpperCase(Locale.ROOT) : text;
        int w = tagWidth(canvas, shown);
        int[] box = labelBox(false, shown);
        canvas.fill(x, y + box[0], w, box[1], INK);
        outline(canvas, x, y + box[0], w, box[1], argb);
        LocalizedText.drawCompact(canvas, shown, x + 4, y + LABEL_TOP, argb);
        return w;
    }

    /** A {@link #tag} on the baseline of the row {@code rowH} high that starts at {@code y}. Returns its width. */
    public static int tagInRow(PixelCanvas canvas, int x, int y, int rowH, String text, int argb) {
        return tag(canvas, x, y + LocalizedText.rowInset(rowH, ROW_H) + 1, text, argb);
    }

    /** The rows a {@link #tag} at {@code y = 0} covers: {@code {top, height}}, the top zero or negative. */
    public static int[] tagBox(String text) {
        return labelBox(false, text);
    }

    public static int tagWidth(String text) { return tagWidth(null, text); }

    public static int tagWidth(PixelCanvas canvas, String text) {
        return LocalizedText.compactWidth(canvas, text) + 8;
    }

    /** A label as a sentence-case value: "Full Chat" or "FULL CHAT" to "Full chat". */
    public static String sentence(String text) {
        if (text == null || text.isEmpty()) return text == null ? "" : text;
        String lower = text.toLowerCase(Locale.ROOT);
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    /** Catalogue capitals as words ({@code GREEN HILL 1} reads Green Hill 1); other text unchanged. */
    public static String words(String text) {
        if (text == null || text.isEmpty() || !text.equals(text.toUpperCase(Locale.ROOT))) return text;
        StringBuilder out = new StringBuilder(text.length());
        boolean start = true;
        for (char c : text.toLowerCase(Locale.ROOT).toCharArray()) {
            out.append(start ? Character.toUpperCase(c) : c);
            start = c == ' ' || c == '-' || c == '/';
        }
        return out.toString();
    }

    /** A game's display name for its id ({@code s1}, {@code s2}, {@code s3k}). */
    public static String gameName(String gameId) {
        return switch (gameId == null ? "" : gameId.toLowerCase(Locale.ROOT)) {
            case "s1" -> "Sonic 1";
            case "s2" -> "Sonic 2";
            case "s3k" -> "Sonic 3 & Knuckles";
            default -> gameId == null ? "" : gameId.toUpperCase(Locale.ROOT);
        };
    }

    // ------------------------------------------------------------------ footer

    /** Width {@link #hints} needs. */
    public static int hintsWidth(List<Hint> hints) {
        return hintsWidth(null, hints);
    }

    /** Script-aware width {@link #hints} needs on {@code canvas}. */
    public static int hintsWidth(PixelCanvas canvas, List<Hint> hints) {
        boolean names = anyNames(hints);
        int width = 0;
        for (Hint hint : hints) {
            if (hint.key().isEmpty()) continue;
            if (width > 0) width += 10;
            width += capWidth(hint.key());
            if (!hint.label().isEmpty()) width += 4 + LocalizedText.compactWidth(canvas, hint.label(), names);
        }
        return width;
    }

    private static boolean anyNames(List<Hint> hints) {
        return LocalizedText.anyNames(hints.stream().map(Hint::label).toArray(String[]::new));
    }

    /** Draws hints left to right from {@code x}. */
    public static void hints(PixelCanvas canvas, int x, int y, List<Hint> hints, int labelColour) {
        boolean names = anyNames(hints);
        int cursor = x;
        for (Hint hint : hints) {
            if (hint.key().isEmpty()) continue;
            cursor += cap(canvas, cursor, y, hint.key());
            if (!hint.label().isEmpty()) {
                LocalizedText.drawCompact(canvas, hint.label(), cursor + 4, y + 2, labelColour, names);
                cursor += 4 + LocalizedText.compactWidth(canvas, hint.label(), names);
            }
            cursor += 10;
        }
    }

    /** The footer band: an optional status on the left and key hints at the right. */
    public static void footer(PixelCanvas canvas, String status, int statusColour, List<Hint> hints) {
        int width = canvas.width();
        canvas.fill(0, FOOTER_Y, width, 224 - FOOTER_Y, INK);
        canvas.fill(0, FOOTER_Y, width, 1, 0xFF1C2960);
        int statusRoom = status == null || status.isEmpty() ? 0
                : Math.min(LocalizedText.bodyWidth(canvas, status) + 12, width / 2);
        List<Hint> shown = fitHints(canvas, hints, width - 2 * MARGIN - statusRoom);
        int hintsX = width - MARGIN - hintsWidth(canvas, shown);
        hints(canvas, hintsX, FOOTER_Y + 4, shown, TEXT);
        if (statusRoom > 0) {
            String fitted = LocalizedText.fitBody(canvas, status, Math.max(0, hintsX - MARGIN - 8), "en");
            LocalizedText.drawBody(canvas, fitted, MARGIN, FOOTER_Y + (LocalizedText.needsShaping(fitted) ? 1 : 3),
                    statusColour);
        }
    }

    /** The hints that fit in {@code room}, in their order. */
    public static List<Hint> fitHints(List<Hint> hints, int room) {
        return fitHints(null, hints, room);
    }

    /** Script-aware hint fitting for {@code canvas}. */
    public static List<Hint> fitHints(PixelCanvas canvas, List<Hint> hints, int room) {
        List<Hint> shown = new ArrayList<>(hints);
        shown.removeIf(hint -> hint.key().isEmpty());
        List<java.util.function.Predicate<Hint>> optional = List.of(hint -> hint.key().equals(ARROWS_UD),
                Hint::shortcut, hint -> hint.key().equals(ARROWS_LR));
        for (var drop : optional) {
            if (hintsWidth(canvas, shown) <= room) return shown;
            shown.removeIf(drop);
        }
        while (!shown.isEmpty() && hintsWidth(canvas, shown) > room) shown.remove(0);
        return shown;
    }

    /** Adds the details action beside Back, where narrow footers keep it visible. */
    public static void footerWithDetails(PixelCanvas canvas, Keys keys, String status, int statusColour,
                                         List<Hint> hints) {
        footer(canvas, status, statusColour, withDetails(keys, hints));
    }

    /** Localized overload adding the Details hint from {@code messages}. */
    public static void footerWithDetails(PixelCanvas canvas, Keys keys, String status, int statusColour,
                                         List<Hint> hints, ModMessages messages) {
        footer(canvas, status, statusColour, withDetails(keys, hints, messages));
    }

    /** {@code hints} with the details action before the last (Back) hint. */
    public static List<Hint> withDetails(Keys keys, List<Hint> hints) {
        return withDetails(keys, hints, null);
    }

    /** {@code hints} with the localized details action before the last (Back) hint. */
    public static List<Hint> withDetails(Keys keys, List<Hint> hints, ModMessages messages) {
        List<Hint> complete = new ArrayList<>(hints);
        String label = messages == null ? "Details" : messages.text("common.details");
        complete.add(Math.max(0, complete.size() - 1), hint(keys.details(), label));
        return complete;
    }

    /** Width of a key cap. */
    public static int capWidth(String key) {
        if (ARROWS_LR.equals(key) || ARROWS_UD.equals(key)) return 19;
        return Math.max(11, CompactFont.width(key.toUpperCase(Locale.ROOT), 1) + 6);
    }

    /** Draws a key cap, 11 pixels tall, with its top-left at (x, y); returns its width. */
    public static int cap(PixelCanvas canvas, int x, int y, String key) {
        int w = capWidth(key);
        canvas.fill(x, y + 1, w, 10, CAP_SHADOW);
        canvas.fill(x, y, w, 10, CAP_FACE);
        outline(canvas, x, y, w, 10, CAP_EDGE);
        if (ARROWS_LR.equals(key)) {
            triangle(canvas, x + 3, y + 2, 'L', 0xFFFFFFFF);
            triangle(canvas, x + w - 7, y + 2, 'R', 0xFFFFFFFF);
        } else if (ARROWS_UD.equals(key)) {
            triangle(canvas, x + 3, y + 2, 'U', 0xFFFFFFFF);
            triangle(canvas, x + w - 9, y + 3, 'D', 0xFFFFFFFF);
        } else {
            String text = key.toUpperCase(Locale.ROOT);
            CompactFont.draw(canvas, text, x + (w - CompactFont.width(text, 1)) / 2, y + 2, 1, 0xFFFFFFFF);
        }
        return w;
    }

    // ------------------------------------------------------------------ icons

    public static void outline(PixelCanvas canvas, int x, int y, int w, int h, int argb) {
        canvas.fill(x, y, w, 1, argb);
        canvas.fill(x, y + h - 1, w, 1, argb);
        canvas.fill(x, y + 1, 1, h - 2, argb);
        canvas.fill(x + w - 1, y + 1, 1, h - 2, argb);
    }

    /** A solid triangle in a 4x7 (left/right) or 7x4 (up/down) box. */
    public static void triangle(PixelCanvas canvas, int x, int y, char direction, int argb) {
        for (int i = 0; i < 4; i++) {
            int span = 7 - 2 * i;
            switch (direction) {
                case 'L' -> canvas.fill(x + 3 - i, y + i, 1, span, argb);
                case 'R' -> canvas.fill(x + i, y + i, 1, span, argb);
                case 'U' -> canvas.fill(x + i, y + 3 - i, span, 1, argb);
                default -> canvas.fill(x + i, y + i, span, 1, argb);
            }
        }
    }

    /** A three-pixel chevron pointing right, 4x7. */
    public static void chevron(PixelCanvas canvas, int x, int y, int argb) {
        for (int i = 0; i < 4; i++) {
            canvas.fill(x + i, y + i, 1, 1, argb);
            canvas.fill(x + i, y + 6 - i, 1, 1, argb);
        }
    }

    /** A 7x7 status icon: i (info), a check (good), ! (warning) or a cross (error). */
    public static void icon(PixelCanvas canvas, Tone tone, int x, int y) {
        int c = colour(tone);
        switch (tone) {
            case INFO -> {
                outline(canvas, x, y, 7, 7, c);
                canvas.fill(x + 3, y + 2, 1, 1, c);
                canvas.fill(x + 3, y + 4, 1, 2, c);
            }
            case GOOD -> {
                canvas.fill(x, y + 3, 1, 2, c);
                canvas.fill(x + 1, y + 4, 1, 2, c);
                canvas.fill(x + 2, y + 5, 1, 2, c);
                for (int i = 0; i < 4; i++) canvas.fill(x + 3 + i, y + 4 - i, 1, 2, c);
            }
            case WARNING -> {
                for (int i = 0; i < 4; i++) canvas.fill(x + 3 - i, y + i * 2, 1 + 2 * i, 2, c);
                canvas.fill(x + 3, y + 2, 1, 3, INK);
                canvas.fill(x + 3, y + 6, 1, 1, INK);
            }
            case ERROR -> {
                for (int i = 0; i < 7; i++) {
                    canvas.fill(x + i, y + i, 1, 1, c);
                    canvas.fill(x + 6 - i, y + i, 1, 1, c);
                }
            }
        }
    }

    /** A 7x8 padlock. */
    public static void lock(PixelCanvas canvas, int x, int y, int argb) {
        canvas.fill(x + 2, y, 3, 1, argb);
        canvas.fill(x + 1, y + 1, 1, 3, argb);
        canvas.fill(x + 5, y + 1, 1, 3, argb);
        canvas.fill(x, y + 3, 7, 5, argb);
        canvas.fill(x + 3, y + 5, 1, 2, INK);
    }

    /** An 8x8 check box, filled when {@code on}. */
    public static void checkbox(PixelCanvas canvas, int x, int y, boolean on, int argb) {
        outline(canvas, x, y, 8, 8, argb);
        if (on) canvas.fill(x + 2, y + 2, 4, 4, argb);
    }
}

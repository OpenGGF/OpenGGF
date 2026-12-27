package openggf.timeattack.ui;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneKeys;
import com.openggf.mods.ui.NameFont;

import java.text.BreakIterator;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

/**
 * The racing menus' details page: the complete text a compact page can only preview, opened with
 * F1 (R3 on a controller) and read-only. It echoes the engine's details screens: the owning page's
 * title with a DETAILS chip, facts as a label column (every value starts after the widest short
 * label and wraps under itself), section captions, and sentences wrapped at spaces by measured
 * width. A word wider than a line breaks after a path or address separator when it has one, else
 * between graphemes. Wrapping never drops or adds a character, so the rows read in order are the
 * exact text; code points the bundled fonts cannot draw keep their identity as {@code [U+XXXX]}.
 * Every label and value is drawn in the face its own script needs ({@link LocalizedText}).
 */
public final class FullTextReader {
    /** What a details page says, in order. Blank values and sentences are left out. */
    public static final class Text {
        private final String title;
        private final String context;
        private final List<Entry> entries = new ArrayList<>();

        private Text(String title, String context) {
            this.title = title == null || title.isBlank() ? "DETAILS" : title;
            this.context = context == null ? "" : context;
        }

        /** A page titled {@code title} (the owning page's title, in capitals). */
        public static Text of(String title) { return new Text(title, ""); }

        /** As {@link #of(String)}, with a line under the title saying what the page is about. */
        public static Text of(String title, String context) { return new Text(title, context); }

        /** A caption over the entries that follow; a caption with nothing under it is not shown. */
        public Text section(String caption) {
            if (caption != null && !caption.isBlank()) entries.add(new Entry(Kind.SECTION, caption, ""));
            return this;
        }

        /** A fact: a short label and its complete value. */
        public Text field(String label, String value) {
            if (value != null && !value.isBlank()) entries.add(new Entry(Kind.FIELD, label == null ? "" : label, value));
            return this;
        }

        /** A sentence or a typed line, wrapped across the page. */
        public Text line(String text) {
            if (text != null && !text.isBlank()) entries.add(new Entry(Kind.LINE, "", text));
            return this;
        }

        public String title() { return title; }

        public String context() { return context; }

        /** Every caption, label, value and sentence in order (tests and logs). */
        public String plain() {
            StringBuilder out = new StringBuilder(title);
            if (!context.isEmpty()) out.append(" | ").append(context);
            for (Entry entry : entries) {
                out.append(" | ");
                if (entry.kind() == Kind.FIELD) out.append(entry.label()).append(": ");
                out.append(entry.kind() == Kind.SECTION ? entry.label() : entry.value());
            }
            return out.toString();
        }
    }

    private enum Kind { SECTION, FIELD, LINE }

    private record Entry(Kind kind, String label, String value) { }

    /** One drawn row: a caption, a field's label (on its first row) and value text, or sentence text. */
    private record Row(Kind kind, Part label, Part text) {
        String plain() { return label.text() + text.text(); }
    }

    /** What one row shows of a text. {@code shaped} is the whole text's, so all its rows share a face. */
    private record Part(String text, boolean shaped) {
        static Part none() { return new Part("", false); }
    }

    private static final int LEFT = MenuPage.MARGIN + 6;
    private static final int LABEL_GAP = 10;

    private final ModMessages messages;
    private Supplier<Text> content;
    private int offset;
    private MenuPage.Keys keys = MenuPage.Keys.keyboard();
    private int capacity = 9;
    private int lineCount;
    private List<String> visible = List.of();

    public FullTextReader() { this(null); }

    public FullTextReader(ModMessages messages) { this.messages = messages; }

    private String t(String id, String fallback) { return messages == null ? fallback : messages.text(id); }

    private String t(String id, Map<String, ?> args, String fallback) {
        return messages == null ? fallback : messages.text(id, args);
    }

    public boolean isOpen() { return content != null; }

    public void open(Supplier<Text> source) {
        content = source;
        offset = 0;
    }

    public void close() { content = null; }

    /**
     * Consumes the entire tick while open (the closing confirm included) and the opening press, so
     * no menu action sees either. Up/Down move a line, Left/Right a page; Back, confirm, Escape and
     * the details key close it.
     */
    public boolean handle(ViewInput input, Supplier<Text> source) {
        keys = MenuPage.Keys.of(input, keys);
        if (!isOpen()) {
            if (!input.details()) return false;
            open(source);
            return true;
        }
        if (input.back() || input.accept() || input.keyPressed(SceneKeys.ESCAPE) || input.details()) {
            close();
            return true;
        }
        int step = input.up() || input.keyPressed(SceneKeys.UP) ? -1
                : input.down() || input.keyPressed(SceneKeys.DOWN) ? 1
                : input.left() || input.keyPressed(SceneKeys.LEFT) ? -capacity
                : input.right() || input.keyPressed(SceneKeys.RIGHT) ? capacity : 0;
        offset = Math.clamp(offset + step, 0, Math.max(0, lineCount - capacity));
        return true;
    }

    /** Plain lines under a plain title, for callers without fields (each string is one sentence). */
    public boolean handleLines(ViewInput input, Supplier<List<String>> source) {
        return handle(input, () -> {
            Text text = Text.of(t("common.details_title", "DETAILS"));
            for (String line : source.get()) text.line(line);
            return text;
        });
    }

    public boolean draw(SceneCanvas canvas, MenuPage.Keys sceneKeys) {
        keys = sceneKeys;
        return draw(canvas);
    }

    public boolean draw(SceneCanvas canvas) {
        if (!isOpen()) return false;
        Text text = content.get();
        int width = canvas.width();
        String detailsChip = t("common.details", "Details");
        // The context line sits under the title when it fits there; a longer one opens the body.
        boolean underTitle = LocalizedText.bodyWidth(canvas, text.context()) <= width - 2 * MenuPage.MARGIN;
        MenuPage.page(canvas, text.title(), detailsChip, underTitle ? text.context() : null);
        List<Row> rows = new ArrayList<>();
        if (!underTitle) {
            for (Part line : lines(canvas, text.context(), room(width))) rows.add(new Row(Kind.LINE, Part.none(), line));
        }
        int column = labelColumn(canvas, text, width);
        rows.addAll(layout(canvas, text, width, column));
        // One pitch for every row, so scrolling by rows stays even.
        int above = 0;
        int below = NameFont.LINE_HEIGHT;
        boolean shaped = false;
        for (Row row : rows) {
            for (Part part : List.of(row.label(), row.text())) {
                if (part.shaped()) {
                    shaped = true;
                } else {
                    int[] extent = NameFont.extent(part.text());
                    above = Math.max(above, -extent[0]);
                    below = Math.max(below, extent[1] + 1);
                }
            }
        }
        int pitch = Math.max(above + below, shaped ? LocalizedText.SHAPED_LINE : 0);
        int nameTop = LocalizedText.rowInset(pitch, above + below) + above;
        int shapedTop = LocalizedText.rowInset(pitch, LocalizedText.SHAPED_LINE);
        int bodyTop = text.context().isBlank() || !underTitle
                ? MenuPage.HEADER_H + 6
                : MenuPage.bodyTop(text.context());
        int bodyBottom = MenuPage.FOOTER_Y - 4;
        capacity = Math.max(1, (bodyBottom - bodyTop) / pitch);
        lineCount = rows.size();
        offset = Math.clamp(offset, 0, Math.max(0, lineCount - capacity));
        List<Row> shown = rows.subList(offset, Math.min(rows.size(), offset + capacity));
        visible = shown.stream().map(Row::plain).toList();
        int valueX = LEFT + column;
        int y = bodyTop;
        // A mark over the first line's tallest letter, or under the last line's, may leave its row.
        canvas.clip(MenuPage.MARGIN, bodyTop - 2, Math.max(1, width - 2 * MenuPage.MARGIN), capacity * pitch + 4);
        for (Row row : shown) {
            Part label = row.label();
            Part value = row.text();
            int labelY = y + (label.shaped() ? shapedTop : nameTop);
            int valueY = y + (value.shaped() ? shapedTop : nameTop);
            switch (row.kind()) {
                case SECTION -> MenuPage.section(canvas, value.text(), LEFT, y + nameTop + 3, room(width));
                case FIELD -> {
                    LocalizedText.drawBody(canvas, label.text(), LEFT, labelY, MenuPage.MUTED, label.shaped());
                    LocalizedText.drawBody(canvas, value.text(), valueX, valueY, MenuPage.TEXT, value.shaped());
                }
                case LINE -> LocalizedText.drawBody(canvas, value.text(), LEFT, valueY, MenuPage.TEXT, value.shaped());
            }
            y += pitch;
        }
        canvas.unclip();
        MenuPage.scrollbar(canvas, width - MenuPage.MARGIN - 2, bodyTop, capacity * pitch, offset, capacity, lineCount);
        List<MenuPage.Hint> hints = new ArrayList<>();
        boolean scrolls = lineCount > capacity;
        if (scrolls) {
            hints.add(MenuPage.hint(MenuPage.ARROWS_UD, t("common.scroll", "Scroll")));
            hints.add(MenuPage.hint(MenuPage.ARROWS_LR, t("common.page", "Page")));
        }
        hints.add(MenuPage.hint(keys.back(), t("common.close", "Close")));
        String position = scrolls ? t("common.range_of",
                Map.of("start", offset + 1, "end", offset + shown.size(), "total", lineCount),
                (offset + 1) + "-" + (offset + shown.size()) + " of " + lineCount) : "";
        MenuPage.footer(canvas, position, MenuPage.DIM, hints);
        return true;
    }

    /** Text width the rows may use: the margins and the scroll bar's lane stay clear. */
    private static int room(int width) {
        return width - LEFT - MenuPage.MARGIN - 8;
    }

    private String readableHere(String value) {
        return readable(value, messages == null ? "en" : messages.languageTag());
    }

    /** The value column: the widest field label and a gap, at most two fifths of the row. */
    private int labelColumn(SceneCanvas canvas, Text text, int width) {
        int widest = 0;
        for (Entry entry : text.entries) {
            if (entry.kind() == Kind.FIELD) {
                widest = Math.max(widest, LocalizedText.bodyWidth(canvas, readableHere(entry.label())));
            }
        }
        return widest == 0 ? 0 : Math.min(widest + LABEL_GAP, room(width) * 2 / 5);
    }

    private List<Row> layout(SceneCanvas canvas, Text text, int width, int column) {
        int room = room(width);
        List<Row> rows = new ArrayList<>();
        for (int index = 0; index < text.entries.size(); index++) {
            Entry entry = text.entries.get(index);
            switch (entry.kind()) {
                case SECTION -> {
                    boolean followed = index + 1 < text.entries.size()
                            && text.entries.get(index + 1).kind() != Kind.SECTION;
                    if (followed) rows.add(new Row(Kind.SECTION, Part.none(),
                            new Part(entry.label(), LocalizedText.needsShaping(entry.label()))));
                }
                case FIELD -> {
                    String label = readableHere(entry.label());
                    Part first = new Part(label, LocalizedText.needsShaping(label));
                    // User-authored labels (such as pool names) need the same lossless fallback
                    // and wrapping as values, including when fallback notation widens a name.
                    if (LocalizedText.bodyWidth(canvas, label) + LABEL_GAP > column) {
                        for (Part line : lines(canvas, entry.label(), room)) rows.add(new Row(Kind.FIELD, line, Part.none()));
                        first = Part.none();
                    }
                    for (Part line : lines(canvas, entry.value(), room - column)) {
                        rows.add(new Row(Kind.FIELD, first, line));
                        first = Part.none();
                    }
                }
                case LINE -> {
                    for (Part line : lines(canvas, entry.value(), room)) rows.add(new Row(Kind.LINE, Part.none(), line));
                }
            }
        }
        return rows;
    }

    /** {@code value} as rows no wider than {@code width} in the face its script needs. */
    private List<Part> lines(SceneCanvas canvas, String value, int width) {
        String text = readableHere(value);
        boolean shaped = LocalizedText.needsShaping(text);
        List<Part> lines = new ArrayList<>();
        for (String paragraph : text.split("\\R", -1)) {
            for (String line : wrap(paragraph, width, s -> LocalizedText.bodyWidth(canvas, s, shaped))) {
                lines.add(new Part(line, shaped));
            }
        }
        return lines;
    }

    /**
     * {@link NameFont} rows no wider than {@code width}, broken after the spaces between words (the
     * space stays at the end of its row, so the rows joined are exactly {@code text}). A word wider
     * than a row breaks after its last fitting separator ({@code / . - _ : ? & = #}) or grapheme.
     */
    public static List<String> wrap(String text, int width) {
        return wrap(text, width, NameFont::width);
    }

    private static List<String> wrap(String text, int width, ToIntFunction<String> measure) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        int index = 0;
        while (index < text.length()) {
            int end = index;
            while (end < text.length() && text.charAt(end) != ' ') end++;
            while (end < text.length() && text.charAt(end) == ' ') end++;
            String token = text.substring(index, end);
            if (measure.applyAsInt(line + token) <= width) {
                line.append(token);
            } else if (measure.applyAsInt(token) <= width) {
                lines.add(line.toString());
                line.setLength(0);
                line.append(token);
            } else {
                if (line.length() > 0) lines.add(line.toString());
                line.setLength(0);
                List<String> pieces = breakWord(token, width, measure);
                lines.addAll(pieces.subList(0, pieces.size() - 1));
                line.append(pieces.getLast());
            }
            index = end;
        }
        lines.add(line.toString());
        return lines;
    }

    private static final String SEPARATORS = "/.-_:?&=#";

    /** Splits one word into rows of at most {@code width}, after a separator where one fits. */
    private static List<String> breakWord(String word, int width, ToIntFunction<String> measure) {
        List<String> pieces = new ArrayList<>();
        BreakIterator graphemes = BreakIterator.getCharacterInstance();
        graphemes.setText(word);
        int start = 0;
        int lastSeparator = -1;
        int previous = 0;
        for (int end = graphemes.next(); end != BreakIterator.DONE; previous = end, end = graphemes.next()) {
            String cluster = word.substring(previous, end);
            if (previous > start && measure.applyAsInt(word.substring(start, end)) > width) {
                // Prefer the last separator in the second half of the row, so short heads stay whole.
                int cut = lastSeparator > start && measure.applyAsInt(word.substring(start, lastSeparator)) >= width / 2
                        ? lastSeparator : previous;
                pieces.add(word.substring(start, cut));
                start = cut;
                lastSeparator = -1;
            }
            if (cluster.length() == 1 && SEPARATORS.indexOf(cluster.charAt(0)) >= 0) lastSeparator = end;
        }
        pieces.add(word.substring(start));
        return pieces;
    }

    /** Missing glyphs keep their exact identity in this bitmap-font reader. */
    public static String readable(String value) {
        return readable(value, "en");
    }

    /**
     * As {@link #readable(String)}, for a page in {@code languageTag}. Invisible characters that belong
     * to correct spelling stay as they are: joiners between the letters of a shaped script, and in a
     * right-to-left language the direction marks and the isolate pair the host puts around each value
     * it inserts in a message. Anywhere else they show their identity.
     */
    public static String readable(String value, String languageTag) {
        int[] codePoints = value.codePoints().toArray();
        boolean[] spelling = spelling(codePoints, languageTag);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < codePoints.length; i++) {
            int cp = codePoints[i];
            if (spelling[i] || cp == '\n' || cp == '\r' || NameFont.covers(cp)
                    && !Character.isISOControl(cp) && Character.getType(cp) != Character.FORMAT)
                out.appendCodePoint(cp);
            else out.append("[U+").append(Integer.toHexString(cp).toUpperCase(java.util.Locale.ROOT)).append(']');
        }
        return out.toString();
    }

    /** Which of {@code codePoints} are invisible but part of the spelling; see {@link #readable(String, String)}. */
    private static boolean[] spelling(int[] codePoints, String languageTag) {
        boolean rightToLeft = LocalizedText.rightToLeft(languageTag);
        boolean[] kept = new boolean[codePoints.length];
        Deque<Integer> open = new ArrayDeque<>();
        for (int i = 0; i < codePoints.length; i++) {
            switch (codePoints[i]) {
                case 0x200C, 0x200D -> kept[i] = i > 0 && i + 1 < codePoints.length
                        && LocalizedText.needsShaping(Character.toString(codePoints[i - 1]))
                        && LocalizedText.needsShaping(Character.toString(codePoints[i + 1]));
                case 0x200E, 0x200F -> kept[i] = rightToLeft;
                case 0x2066, 0x2067, 0x2068 -> open.push(i);
                case 0x2069 -> {
                    if (!open.isEmpty()) kept[open.pop()] = kept[i] = rightToLeft;
                }
                default -> { }
            }
        }
        return kept;
    }

    public int firstVisibleLine() { return offset; }

    /** The exact complete strings sent to the font on the last drawn page (label and value per row). */
    public List<String> visibleLines() { return visible; }
}

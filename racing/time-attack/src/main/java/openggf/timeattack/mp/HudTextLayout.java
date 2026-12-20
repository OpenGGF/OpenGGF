package openggf.timeattack.mp;

import com.openggf.mods.ModMessages;
import openggf.timeattack.TimeAttackTimeFormat;
import openggf.timeattack.ui.LocalizedText;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.PixelCanvas;
import com.openggf.mods.ui.NameFont;
import com.openggf.net.protocol.ControlMessage;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Pure text composition for the multiplayer HUD. */
public final class HudTextLayout {
    /** Widest right-hand panel: 21 compact-font columns, about 44% of a native 320-pixel view. */
    public static final int PANEL_WIDTH = 140;
    public static final int LINE_HEIGHT = 9;
    /** Rows that show a player's name use the name font's taller line, so any script fits. */
    public static final int NAME_LINE_HEIGHT = NameFont.LINE_HEIGHT;
    /**
     * The room panel's top: the top-right corner, now that Time Attack's own clock panel has moved
     * under the native HUD rows (the game's TIME shows the attempt's clock).
     */
    public static final int ROOM_TOP = 4;
    /**
     * Native HUD x of its row labels; a left-anchored panel's text lines up with them when the
     * panel starts {@link #TEXT_INSET} pixels to the left.
     */
    public static final int NATIVE_LABEL_X = 16;
    public static final int WHITE = 0xFFF5F8FF;
    public static final int MUTED = 0xFFB9CADC;
    public static final int ACCENT = 0xFF67DDF5;
    public static final int GOLD = 0xFFFFDD67;
    /** Warnings: the Competition cutoff and the UNVERIFIED board label. */
    public static final int AMBER = 0xFFFFB840;
    /** Translucent enough to keep the level readable behind the white text. */
    public static final int FILL = 0xC8122032;
    public static final int TEXT_INSET = 6;
    private static final int TEXT_TOP = 3;

    /**
     * One panel row in the compact font. A name row also shows a player's name in the name font
     * and their colour after {@code text}, with {@code suffix} (a time or AHEAD/BEHIND) right-aligned
     * in the compact font, so the column stays put whatever script or length the name has.
     *
     * @param name      the player's name, or null for a plain row
     * @param nameColor the name's {@code 0xAARRGGBB}
     */
    public record Line(String text, int color, String name, int nameColor, String suffix, int suffixColor) {
        public Line(String text, int color) {
            this(text, color, null, 0, "");
        }

        /** A row whose suffix shares the row's colour. */
        public Line(String text, int color, String name, int nameColor, String suffix) {
            this(text, color, name, nameColor, suffix, color);
        }

        public Line {
            suffix = suffix == null ? "" : suffix;
        }

        /** A plain compact row with {@code suffix} right-aligned in its own colour (an amber UNVERIFIED). */
        public static Line split(String text, int color, String suffix, int suffixColor) {
            return new Line(text, color, null, 0, suffix, suffixColor);
        }

        /** A row showing {@code prefix}, then {@code name} in {@code nameColor}, then {@code suffix} on the right. */
        public static Line named(String prefix, String name, int nameColor, String suffix, int color) {
            return new Line(prefix, color, name.replaceAll("[\\r\\n\\t]", " "), nameColor, suffix);
        }

        public boolean hasName() {
            return name != null;
        }

        public int height() {
            return height(false);
        }

        public int height(boolean forcePlainCanvas) {
            boolean tallCompact = (!hasName() && forcePlainCanvas) || !LocalizedText.compactCovers(text, true)
                    || (!suffix.isEmpty() && !LocalizedText.compactCovers(suffix, true));
            if (hasName()) {
                if (LocalizedText.needsShaping(name) || LocalizedText.needsShaping(text)
                        || LocalizedText.needsShaping(suffix)) return 22;
                return tallCompact ? Math.max(NAME_LINE_HEIGHT, 16) : NAME_LINE_HEIGHT;
            }
            if (!tallCompact) return LINE_HEIGHT;
            return LocalizedText.needsShaping(text) || LocalizedText.needsShaping(suffix) ? 22 : 16;
        }

        /** Everything the row shows, as one string (tests and logs). */
        public String plain() {
            return (hasName() ? text + name : text) + (suffix.isEmpty() ? "" : " " + suffix);
        }

        /** Pixels the row needs, with a gap before a right-aligned suffix. */
        public int width() {
            return width(false);
        }

        public int width(boolean forcePlainCanvas) {
            if (!hasName()) return compactTextWidth(text, forcePlainCanvas)
                    + (suffix.isEmpty() ? 0 : SUFFIX_GAP + compactTextWidth(suffix, forcePlainCanvas));
            int width = text.isEmpty() ? 0 : compactTextWidth(text, false) + 1;
            width += bodyTextWidth(name);
            return suffix.isEmpty() ? width : width + SUFFIX_GAP + compactTextWidth(suffix, false);
        }
    }

    private static boolean plainLinesNeedCanvas(List<Line> lines) {
        for (Line line : lines) {
            if (!line.hasName() && (!LocalizedText.compactCovers(line.text(), true)
                    || (!line.suffix().isEmpty() && !LocalizedText.compactCovers(line.suffix(), true)))) {
                return true;
            }
        }
        return false;
    }

    private static int compactTextWidth(String text) {
        return compactTextWidth(text, false);
    }

    private static int compactTextWidth(String text, boolean forceCanvas) {
        if (text == null || text.isEmpty()) return 0;
        if (!forceCanvas && LocalizedText.compactCovers(text, true)) return CompactFont.width(text, 1);
        return Math.max(NameFont.width(text), new PixelCanvas() {
            @Override public int width() { return 0; }
            @Override public int height() { return 0; }
            @Override public void fill(int x, int y, int width, int height, int argb) { }
        }.textWidth(text));
    }

    private static int bodyTextWidth(String text) {
        if (text == null || text.isEmpty()) return 0;
        if (!LocalizedText.needsShaping(text)) return NameFont.width(text);
        return new PixelCanvas() {
            @Override public int width() { return 0; }
            @Override public int height() { return 0; }
            @Override public void fill(int x, int y, int width, int height, int argb) { }
        }.textWidth(text);
    }

    private static final int SUFFIX_GAP = 6;

    /** Right-anchored, measured panel. Every text line is fitted before drawing. */
    public record Panel(int x, int y, int width, int height, List<Line> lines, int accent) {
        public Panel { lines = List.copyOf(lines); }
    }

    /** Shrinks to the widest fitted line, never wider than {@code desiredWidth}. */
    public static Panel panel(int viewportWidth, int top, int desiredWidth,
                              List<Line> lines, int accent) {
        // Reserve the left 100 pixels for the stock SCORE/TIME/RINGS and lives HUD.
        int maximum = Math.max(1, Math.min(desiredWidth, viewportWidth - 104));
        boolean uniformCanvas = plainLinesNeedCanvas(lines);
        List<Line> fitted = lines.stream().map(line -> fit(line, maximum - 12, uniformCanvas)).toList();
        int text = fitted.stream().mapToInt(l -> l.width(uniformCanvas)).max().orElse(0);
        int width = Math.min(maximum, text + 12);
        return new Panel(viewportWidth - width - 4, top, width,
                4 + fitted.stream().mapToInt(l -> l.height(uniformCanvas)).sum(), fitted, accent);
    }

    /** A panel whose left edge is {@code x}, as wide as its widest line (at most {@code maxWidth}). */
    public static Panel panelAt(int x, int top, int maxWidth, List<Line> lines, int accent) {
        boolean uniformCanvas = plainLinesNeedCanvas(lines);
        List<Line> fitted = lines.stream().map(line -> fit(line, maxWidth - 12, uniformCanvas)).toList();
        int text = fitted.stream().mapToInt(l -> l.width(uniformCanvas)).max().orElse(0);
        return new Panel(x, top, Math.min(maxWidth, text + 12),
                4 + fitted.stream().mapToInt(l -> l.height(uniformCanvas)).sum(), fitted, accent);
    }

    /** Fits a row into {@code pixels}: plain rows by characters, name rows by cutting the name (whole graphemes). */
    private static Line fit(Line line, int pixels, boolean forcePlainCanvas) {
        if (!line.hasName()) {
            int suffix = line.suffix().isEmpty() ? 0 : SUFFIX_GAP + compactTextWidth(line.suffix(), forcePlainCanvas);
            if (suffix > 0 && compactTextWidth(line.text(), forcePlainCanvas) + suffix <= pixels) return line;
            String fitted = !forcePlainCanvas && LocalizedText.compactCovers(line.text(), true)
                    ? CompactFont.fit(line.text(), pixels, 1)
                    : LocalizedText.fit(line.text(), pixels, s -> compactTextWidth(s, forcePlainCanvas), "en");
            return new Line(fitted, line.color());
        }
        String prefix = LocalizedText.compactCovers(line.text(), true)
                ? CompactFont.fit(line.text(), pixels, 1)
                : LocalizedText.fit(line.text(), pixels, HudTextLayout::compactTextWidth, "en");
        String suffix = line.suffix();
        int fixed = (prefix.isEmpty() ? 0 : compactTextWidth(prefix) + 1)
                + (suffix.isEmpty() ? 0 : SUFFIX_GAP + compactTextWidth(suffix));
        if (fixed > pixels) {
            suffix = "";
            fixed = prefix.isEmpty() ? 0 : compactTextWidth(prefix) + 1;
        }
        String fittedName = !LocalizedText.needsShaping(line.name())
                ? NameFont.fit(line.name(), Math.max(0, pixels - fixed))
                : LocalizedText.fit(line.name(), Math.max(0, pixels - fixed), HudTextLayout::bodyTextWidth, "en");
        return new Line(prefix, line.color(), fittedName,
                line.nameColor(), suffix, line.suffixColor());
    }

    public static int panelHeight(int lines) {
        return 4 + LINE_HEIGHT * lines;
    }

    /** Top of the one-line strip the run clock collapses to after the act is cleared. */
    public static int finishStripTop(int viewportHeight) {
        return viewportHeight - 4 - panelHeight(1);
    }

    /** Top of a panel stacked just above the finish strip, clear of the stock act-clear card. */
    public static int aboveFinishStrip(int viewportHeight, int lines) {
        return finishStripTop(viewportHeight) - 3 - panelHeight(lines);
    }

    /** {@link #aboveFinishStrip(int, int)} for rows of mixed height (name rows are taller). */
    public static int aboveFinishStrip(int viewportHeight, List<Line> lines) {
        boolean uniformCanvas = plainLinesNeedCanvas(lines);
        return finishStripTop(viewportHeight) - 3 - (4 + lines.stream().mapToInt(l -> l.height(uniformCanvas)).sum());
    }

    public static void drawPanel(PixelCanvas canvas, Panel panel) {
        canvas.fill(panel.x(), panel.y(), panel.width(), panel.height(), FILL);
        canvas.fill(panel.x(), panel.y(), 2, panel.height(), panel.accent());
        boolean uniformCanvas = plainLinesNeedCanvas(panel.lines());
        int y = panel.y() + TEXT_TOP;
        for (Line line : panel.lines()) {
            int x = panel.x() + TEXT_INSET;
            int lh = line.height(uniformCanvas);
            if (!line.hasName()) {
                compact(canvas, line.text(), x, y, line.color(), uniformCanvas);
                if (!line.suffix().isEmpty()) {
                    int sw = !uniformCanvas && LocalizedText.compactCovers(line.suffix(), true)
                            ? CompactFont.width(line.suffix(), 1) : canvas.textWidth(line.suffix());
                    compact(canvas, line.suffix(), panel.x() + panel.width() - TEXT_INSET - sw, y,
                            line.suffixColor(), uniformCanvas);
                }
                y += lh;
                continue;
            }
            // The name's baseline (row 10 of its 13-row box) lines up with the compact glyphs' last row.
            int boxTop = y - 1;
            int compactY = lh > NAME_LINE_HEIGHT ? y : boxTop + NameFont.BASELINE - 7;
            if (!line.text().isEmpty()) {
                compact(canvas, line.text(), x, compactY, line.color());
                int pw = LocalizedText.compactCovers(line.text(), true)
                        ? CompactFont.width(line.text(), 1) : canvas.textWidth(line.text());
                x += pw + 1;
            }
            LocalizedText.drawBody(canvas, line.name(), x, boxTop, line.nameColor());
            if (!line.suffix().isEmpty()) {
                int sw = LocalizedText.compactCovers(line.suffix(), true)
                        ? CompactFont.width(line.suffix(), 1) : canvas.textWidth(line.suffix());
                compact(canvas, line.suffix(), panel.x() + panel.width() - TEXT_INSET - sw, compactY, line.suffixColor());
            }
            y += lh;
        }
    }

    /** The swap mark between the two names of a teleport swap ({@code SWAP ⇄ NAME}). */
    public static final char SWAP_MARK = '\u21C4';

    /**
     * Compact capitals, plus {@code "} and {@link #SWAP_MARK}; non-ASCII text falls back to
     * {@link PixelCanvas#text} so every script renders legibly.
     */
    public static void compact(PixelCanvas canvas, String text, int x, int y, int argb) {
        compact(canvas, text, x, y, argb, false);
    }

    private static void compact(PixelCanvas canvas, String text, int x, int y, int argb, boolean forceCanvas) {
        if (forceCanvas || !LocalizedText.compactCovers(text, true)) {
            canvas.text(text, x, y, argb);
            return;
        }
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != '"' && c != SWAP_MARK) continue;
            if (i > start) CompactFont.draw(canvas, text.substring(start, i), x + start * 6, y, 1, argb);
            int cell = x + i * 6;
            if (c == '"') {
                // Two of CompactFont's apostrophe strokes, two pixels apart.
                for (int mark : new int[] {0, 2}) {
                    canvas.fill(cell + mark + 1, y, 2, 1, argb);
                    canvas.fill(cell + mark + 2, y + 1, 1, 1, argb);
                }
            } else {
                // A right arrow over a left arrow, in the 5x7 cell.
                canvas.fill(cell + 3, y, 1, 1, argb);
                canvas.fill(cell, y + 1, 5, 1, argb);
                canvas.fill(cell + 3, y + 2, 1, 1, argb);
                canvas.fill(cell + 1, y + 4, 1, 1, argb);
                canvas.fill(cell, y + 5, 5, 1, argb);
                canvas.fill(cell + 1, y + 6, 1, 1, argb);
            }
            start = i + 1;
        }
        if (start < text.length()) CompactFont.draw(canvas, text.substring(start), x + start * 6, y, 1, argb);
    }

    public static String clock(long millis) {
        long seconds = Math.max(0, millis) / 1000;
        return "%d:%02d".formatted(seconds / 60, seconds % 60);
    }

    public static List<ControlMessage.StandingsRow> nearbyStandings(
            List<ControlMessage.StandingsRow> standings, int localRank) {
        if (localRank < 1) return List.of();
        List<ControlMessage.StandingsRow> sorted = standings.stream()
                .sorted(java.util.Comparator.comparingInt(ControlMessage.StandingsRow::rank)).toList();
        int index = 0;
        while (index < sorted.size() && sorted.get(index).rank() < localRank) index++;
        int start = Math.max(0, Math.min(index - 1, sorted.size() - 3));
        return sorted.subList(start, Math.min(sorted.size(), start + 3));
    }

    private HudTextLayout() {
    }

    public static String characterBadge(String policy, String character) {
        if (!"OPEN".equals(policy)) {
            return "";
        }
        return character == null || character.isBlank() ? "[?] "
                : "[" + Character.toUpperCase(character.charAt(0)) + "] ";
    }

    public static String standingsLine(ControlMessage.StandingsRow row, String policy) {
        String verification = switch (row.verifyState()) {
            case "PENDING" -> " ..";
            case "VERIFIED" -> " *";
            default -> "";
        };
        return "%2d %-8s %s%s%s".formatted(row.rank(), row.displayName(),
                characterBadge(policy, row.character()),
                TimeAttackTimeFormat.frames(row.bestTimeFrames()), verification);
    }

    public static List<String> podiumLines(List<ControlMessage.StandingsRow> podiumRows,
                                           int localRank,
                                           List<ControlMessage.StandingsRow> standings,
                                           int localSlot, String policy) {
        return podiumLines(podiumRows, localRank, standings, localSlot, policy, null);
    }

    public static List<String> podiumLines(List<ControlMessage.StandingsRow> podiumRows,
                                           int localRank,
                                           List<ControlMessage.StandingsRow> standings,
                                           int localSlot, String policy, ModMessages messages) {
        List<String> lines = new ArrayList<>();
        lines.add(messages == null ? "ROUND OVER" : messages.text("hud.mp.round_over_only"));
        podiumRows.stream().limit(3).map(row -> standingsLine(row, policy))
                .forEach(lines::add);
        lines.add("");
        if (localRank < 0) {
            lines.add(messages == null ? "YOU: no time" : messages.text("hud.mp.podium_you_none"));
        } else {
            ControlMessage.StandingsRow local = standings.stream()
                    .filter(row -> localSlot >= 0 ? row.slot() == localSlot
                            : row.rank() == localRank)
                    .findFirst().orElse(null);
            if (local == null) {
                lines.add(messages == null ? "YOU: #" + localRank
                        : messages.text("hud.mp.podium_you_rank", Map.of("rank", localRank)));
            } else {
                String time = TimeAttackTimeFormat.frames(local.bestTimeFrames());
                lines.add(messages == null ? "YOU: #" + localRank + " " + time
                        : messages.text("hud.mp.podium_you_rank_time", Map.of("rank", localRank, "time", time)));
            }
        }
        return List.copyOf(lines);
    }

    public static List<String> voteLines(List<String> options,
                                         List<ControlMessage.VoteCount> counts,
                                         long remainingMillis,
                                         Function<String, String> labeler) {
        return voteLines(options, counts, remainingMillis, labeler, null);
    }

    public static List<String> voteLines(List<String> options,
                                         List<ControlMessage.VoteCount> counts,
                                         long remainingMillis,
                                         Function<String, String> labeler,
                                         ModMessages messages) {
        List<String> lines = new ArrayList<>();
        long seconds = Math.max(0, remainingMillis / 1000);
        lines.add(messages == null ? "NEXT TRACK - VOTE 1-3 (" + seconds + "s)"
                : messages.text("hud.mp.next_track_vote", Map.of("seconds", (int) seconds)));
        for (int index = 0; index < options.size(); index++) {
            String key = options.get(index);
            int votes = counts.stream().filter(count -> count.trackKey().equals(key))
                    .mapToInt(ControlMessage.VoteCount::votes).findFirst().orElse(0);
            String track = labeler.apply(key);
            lines.add(messages == null ? (index + 1) + " " + track + "   " + votes + " votes"
                    : messages.text("hud.mp.vote_option_line",
                            Map.of("number", index + 1, "track", track, "votes", votes)));
        }
        return List.copyOf(lines);
    }

    public static String voteResultLine(String key, Function<String, String> labeler) {
        return voteResultLine(key, labeler, null);
    }

    public static String voteResultLine(String key, Function<String, String> labeler, ModMessages messages) {
        if (key == null) return "";
        String track = labeler.apply(key);
        return messages == null ? "NEXT: " + track : messages.text("hud.mp.next_result", Map.of("track", track));
    }
}

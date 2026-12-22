package paradise.ui;

import com.openggf.graphics.GraphicsManager;
import com.openggf.mods.ModMessages;
import paradise.model.GolfRules;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Read-only UI values supplied by the authoritative adapter or guest presentation.
 * Layout: score chips across the top, a shot panel that slides up while the golfer has
 * choices to make and away while the ball moves, and a scorecard that tallies like the
 * Sonic 2 results screen. Animation values arrive in {@link Motion}; nothing here keeps time.
 */
public final class GolfOverlay {
    public static final int SONIC_BLUE = 0x3C78E6, TAILS_ORANGE = 0xF4A23C, RED = 0xE5484D,
            ORANGE = 0xF59B3A, WHITE = 0xFFFFFF, NIGHT = 0x0B2230, MUTED = 0x9DB7C4;

    public record PlayerScore(String name, int strokes, int penalties, boolean finished, boolean dnf) {
        public PlayerScore {
            Objects.requireNonNull(name, "name");
            if (strokes < 0 || penalties < 0) throw new IllegalArgumentException("Negative score");
        }
        public int total() { return Math.addExact(strokes, penalties); }
    }

    public record View(String mode, String stage, int elevationDegrees, int direction, int power,
                       int spin, int targetSpin, int meterValue, int activePlayer,
                       List<PlayerScore> players, int actIndex, String message, String compactMessage,
                       boolean paused, boolean results, boolean showShotControls) {
        public View(String mode, String stage, int elevationDegrees, int direction, int power,
                    int spin, int targetSpin, int meterValue, int activePlayer,
                    List<PlayerScore> players, int actIndex, String message, boolean paused, boolean results) {
            this(mode, stage, elevationDegrees, direction, power, spin, targetSpin, meterValue, activePlayer,
                    players, actIndex, message, message, paused, results, true);
        }
        public View(String mode, String stage, int elevationDegrees, int direction, int power,
                    int spin, int targetSpin, int meterValue, int activePlayer,
                    List<PlayerScore> players, int actIndex, String message, boolean paused, boolean results,
                    boolean showShotControls) {
            this(mode, stage, elevationDegrees, direction, power, spin, targetSpin, meterValue, activePlayer,
                    players, actIndex, message, message, paused, results, showShotControls);
        }
        public View {
            Objects.requireNonNull(mode, "mode"); Objects.requireNonNull(stage, "stage");
            Objects.requireNonNull(message, "message"); Objects.requireNonNull(compactMessage, "compactMessage");
            players = List.copyOf(players);
            if (players.isEmpty() || players.size() > 2 || activePlayer < 0 || activePlayer >= players.size()
                    || actIndex < 0 || actIndex > 1 || elevationDegrees < 0 || elevationDegrees > 90
                    || (direction != -1 && direction != 1) || power < 0 || power > 1000
                    || spin < -100 || spin > 100 || targetSpin < -100 || targetSpin > 100
                    || meterValue < (stage.equals("SPIN") ? -100 : 0)
                    || meterValue > (stage.equals("SPIN") ? 100 : 1000)) throw new IllegalArgumentException("Invalid golf view");
        }
    }

    /** Per-frame animation values; {@link #still} draws a settled frame for previews and tests. */
    public record Motion(float hudShown, float lockFlash, float pop0, float pop1, long clock, int shake,
                         int tally, boolean tallyDone, long resultsAge, String watchDetail, Progress progress,
                         boolean pill) {
        // resultsAge counts from the scorecard's drop; negative while a finish celebration plays.
        public Motion { Objects.requireNonNull(watchDetail); }
        public static Motion still(View view) {
            int most = view.players().stream().mapToInt(PlayerScore::total).max().orElse(0);
            return new Motion(controlStage(view) ? 1 : 0, 0, 0, 0, 0, 0, most, true, 1000, "", null, true);
        }
    }
    /** Course x positions for the hole chip's progress line; a negative lie is unknown. */
    public record Progress(int startX, int finishX, List<Integer> lies) {
        public Progress { lies = List.copyOf(lies); }
    }

    private GolfOverlay() { }

    public static int characterColour(String name) {
        return name.equalsIgnoreCase("TAILS") ? TAILS_ORANGE : SONIC_BLUE;
    }

    /** The shot panel belongs on screen only while the viewer is choosing or locking a shot. */
    public static boolean controlStage(View view) {
        return view.showShotControls() && !view.paused() && !view.results() && switch (view.stage()) {
            case "AIM", "SPIN", "POWER", "FEEDBACK", "PRE_RELEASE" -> true;
            default -> false;
        };
    }

    public static void draw(GraphicsManager graphics, int logicalWidth, View view) {
        draw(graphics, logicalWidth, view, GolfMessages.fallback());
    }

    public static void draw(GraphicsManager graphics, int logicalWidth, View view, ModMessages messages) {
        Objects.requireNonNull(view, "view");
        draw(new GolfCanvas(graphics, Math.clamp(logicalWidth, 320, 800), 224), view, Motion.still(view), messages);
    }

    public static void draw(GolfCanvas canvas, View view, Motion motion) {
        draw(canvas, view, motion, GolfMessages.fallback());
    }

    public static void draw(GolfCanvas c, View view, Motion motion, ModMessages messages) {
        Objects.requireNonNull(view, "view"); Objects.requireNonNull(motion, "motion");
        ModMessages m = messages == null ? GolfMessages.fallback() : messages;
        topBar(c, view, motion, m);
        if (view.results()) { scorecard(c, view, motion, m); return; }
        if (view.paused()) return; // GolfOverlay.pause draws the menu over a dimmed course.
        float shown = motion.hudShown();
        if (shown > 0.001f) controls(c.offset(0, Math.round((1 - shown) * 56)), view, motion, m);
        if (shown < 0.999f && motion.pill()) watchPill(c.fade(1 - shown), view, motion, m);
    }

    // ---- top bar ------------------------------------------------------------------------
    private static String modeLabel(String mode, ModMessages m) {
        return switch (mode) {
            case "PRACTICE" -> m.text("hud.mode.practice");
            case "LOCAL" -> m.text("hud.mode.local");
            case "HOST" -> m.text("hud.mode.host");
            case "JOIN" -> m.text("hud.mode.join");
            default -> mode;
        };
    }

    /** Rows of a score chip whose two lines are each {@code line} rows high. */
    private static int chipHeight(int line) { return line <= 7 ? 25 : Math.max(25, 4 + line + 1 + line + 5); }

    /** How much lower the score chips reach than in English; whatever stands below them moves by as much. */
    public static int chipDrop(GolfCanvas c) {
        return c.lettering().capitals() ? 0 : chipHeight(c.lettering().shapedLine()) - chipHeight(7);
    }

    private static void topBar(GolfCanvas c, View view, Motion motion, ModMessages m) {
        String hole = m.text("hud.hole", Map.of("hole", view.actIndex() + 1));
        String mode = modeLabel(view.mode(), m);
        int holeH = c.textHeight(hole, 1);
        int modeH = c.textHeight(mode, 1);
        int lineH = Math.max(holeH, modeH);
        int chipH = chipHeight(lineH);
        int row2Y = lineH <= 7 ? 16 : 6 + lineH + 1;
        int left = 6, maxLeftChip = Math.max(96, c.width() / 2 - 20);
        int chipWidth = Math.min(maxLeftChip, Math.max(c.textWidth(hole, 1), c.textWidth(mode, 1)) + 16);
        c.panel(left, 4, chipWidth, chipH, NIGHT, 0.86f, GolfText.GOLD);
        c.rect(left, 4, 3, chipH, GolfText.GOLD);
        c.text(c.fit(hole, chipWidth - 12, 1), left + 8, 6, 1, GolfText.GOLD);
        c.text(c.fit(mode, chipWidth - 12, 1), left + 8, row2Y, 1, MUTED);
        var progress = motion.progress();
        if (progress != null && !view.results()) {
            int[] lies = progress.lies().stream().mapToInt(Integer::intValue).toArray();
            String[] names = view.players().stream().map(PlayerScore::name).toArray(String[]::new);
            if (lies.length == names.length)
                GolfCards.progress(c, left + 8, chipWidth - 14, 4 + chipH - 3, progress.startX(), progress.finishX(), lies, names,
                        view.activePlayer(), motion.clock());
        }

        int count = view.players().size();
        int available = c.width() - (left + chipWidth + 8) - 6;
        int chip = Math.min(108, Math.max(68, (available - (count - 1) * 4) / count));
        int x = c.width() - 6 - count * chip - (count - 1) * 4;
        for (int i = 0; i < count; i++, x += chip + 4) {
            var golfer = view.players().get(i);
            boolean active = i == view.activePlayer() && !view.results();
            float pop = i == 0 ? motion.pop0() : motion.pop1();
            int lift = Math.round(GolfMotion.easeOut(pop) * 2);
            c.panel(x, 4, chip, chipH, active ? 0x173A4F : NIGHT, 0.86f, active ? GolfText.GOLD : 0x2E5568);
            c.rect(x, 4, 3, chipH, characterColour(golfer.name()));
            String name = c.fit(m.text("hud.player_chip", Map.of("player", i + 1, "name", golfer.name())), chip - 12, 1);
            c.text(name, x + 7, 6, 1, active ? GolfText.CREAM : MUTED);
            String total = Integer.toString(golfer.total());
            int numberColour = pop > 0 ? GolfMotion.mix(GolfText.GOLD, WHITE, pop) : golfer.finished() ? 0x7BE0A2 : GolfText.GOLD;
            int totalY = lineH <= 7 ? 17 : row2Y + Math.max(0, (lineH - 7) / 2);
            c.shadowed(total, x + 7, totalY - lift, 1, golfer.dnf() ? RED : numberColour);
            String detail;
            if (golfer.penalties() > 0) {
                var penArgs = Map.of("count", golfer.penalties());
                detail = golfer.dnf() ? m.text("hud.penalty_dnf", penArgs)
                        : golfer.finished() ? m.text("hud.penalty_done", penArgs)
                        : m.text("hud.penalty_short", penArgs);
            } else if (golfer.dnf()) {
                detail = m.text("hud.status.dnf");
            } else if (golfer.finished()) {
                detail = m.text("hud.status.done");
            } else {
                detail = m.text("hud.strokes_unit", Map.of("count", golfer.total()));
            }
            detail = c.fit(detail, Math.max(20, chip - 16 - c.textWidth(total, 1)), 1);
            int detailY = lineH <= 7 ? 17 : row2Y;
            c.text(detail, x + chip - 5 - c.textWidth(detail, 1), detailY, 1, golfer.penalties() > 0 ? 0xFFA0A0 : MUTED);
            if (active && count > 1) {
                // Active-golfer marker bobs under its chip.
                int bob = Math.round(GolfMotion.pulse(motion.clock(), 40) * 2), mid = x + chip / 2;
                int arrowY = 4 + chipH + 2;
                c.rect(mid - 3, arrowY + bob, 7, 1, GolfText.GOLD); c.rect(mid - 2, arrowY + 1 + bob, 5, 1, GolfText.GOLD);
                c.rect(mid - 1, arrowY + 2 + bob, 3, 1, GolfText.GOLD); c.rect(mid, arrowY + 3 + bob, 1, 1, GolfText.GOLD);
            }
        }
    }

    // ---- shot panel ---------------------------------------------------------------------
    private static int stageColour(String stage) {
        return switch (stage) {
            case "AIM", "SPIN" -> GolfText.CYAN;
            case "POWER" -> GolfText.PINK;
            case "FEEDBACK", "PRE_RELEASE", "CHARGING" -> ORANGE;
            default -> GolfText.GOLD;
        };
    }

    private static void controls(GolfCanvas c, View view, Motion motion, ModMessages m) {
        int width = c.width();
        String aim = view.elevationDegrees() == 0
                ? m.text(view.direction() < 0 ? "hud.shot.putt_left" : "hud.shot.putt_right")
                : m.text(view.direction() < 0 ? "hud.shot.chip_left" : "hud.shot.chip_right",
                        Map.of("degrees", view.elevationDegrees()));
        String stageRaw = GolfHud.stageLabel(view.stage(), m);
        String msgRaw = view.message();
        int topH = Math.max(c.textHeight(aim, 1), c.textHeight(stageRaw, 1));
        int hintH = c.textHeight(msgRaw, 1);
        boolean compact = topH <= 7 && hintH <= 7;
        int panelH = compact ? 38 : 4 + topH + 3 + 10 + 3 + hintH + 4;
        int bottom = compact ? 180 : Math.max(150, 224 - 6 - panelH);
        c.panel(6, bottom, width - 12, panelH, NIGHT, 0.9f, GolfText.GOLD);
        int stageMax = Math.max(60, width - 36 - Math.min(c.textWidth(aim, 1), width / 2));
        String stage = c.fit(stageRaw, stageMax, 1);
        int stageWidth = c.textWidth(stage, 1) + 8, colour = stageColour(view.stage());
        String fittedAim = c.fit(aim, Math.max(40, width - 28 - stageWidth), 1);
        c.text(fittedAim, 12, bottom + (compact ? 5 : 4), 1, GolfText.GOLD);
        int badgeH = compact ? 11 : topH + 2;
        c.rect(width - 12 - stageWidth, bottom + 3, stageWidth, badgeH, colour, 0.22f);
        c.text(stage, width - 8 - stageWidth, bottom + (compact ? 5 : 4), 1, colour);

        boolean spinStage = view.stage().equals("SPIN"), powerStage = view.stage().equals("POWER");
        int maximum = spinStage ? 200 : 1000;
        int value = spinStage ? view.meterValue() + 100 : powerStage ? view.meterValue() : view.power();
        String meter = spinStage
                ? m.text("hud.meter.spin", Map.of("value", (view.meterValue() > 0 ? "+" : "") + view.meterValue()))
                : m.text("hud.meter.power", Map.of("percent", value / 10));
        int meterW = Math.min(width / 3, c.textWidth(meter, 1));
        int barWidth = compact ? width - 112 : Math.max(80, width - 32 - meterW);
        int inner = barWidth - 2, fill = inner * value / maximum;
        int y = compact ? bottom + 16 : bottom + 4 + topH + 3;
        c.rect(12, y, barWidth, 8, 0x0F2733);
        if (spinStage) {
            c.rect(13, y + 1, inner, 6, GolfText.BLUE);
            int low = Math.max(-100, view.targetSpin() - GolfRules.NEUTRAL_SPIN_WINDOW);
            int high = Math.min(100, view.targetSpin() + GolfRules.NEUTRAL_SPIN_WINDOW);
            int l = inner * (low + 100) / 200, r = inner * (high + 100) / 200;
            float glow = 0.7f + 0.3f * GolfMotion.pulse(motion.clock(), 24);
            c.rect(13 + l, y + 1, Math.min(r - l + 1, inner - l), 6, GolfText.CYAN, glow);
            c.rect(13 + inner / 2, y + 1, 1, 6, GolfText.CREAM, 0.35f);
        } else {
            boolean full = value == GolfRules.MAX_POWER;
            // Gold rises through orange to pink; a full sweep is solid, pulsing pink.
            int goldEnd = Math.min(fill, inner * 6 / 10), orangeEnd = Math.min(fill, inner * 9 / 10);
            if (full) {
                c.rect(13, y + 1, inner, 6, GolfText.PINK);
                c.rect(13, y + 1, inner, 2, WHITE, 0.25f + 0.25f * GolfMotion.pulse(motion.clock(), 16));
            } else {
                c.rect(13, y + 1, goldEnd, 6, GolfText.GOLD);
                if (orangeEnd > goldEnd) c.rect(13 + goldEnd, y + 1, orangeEnd - goldEnd, 6, ORANGE);
                if (fill > orangeEnd) c.rect(13 + orangeEnd, y + 1, fill - orangeEnd, 6, GolfText.PINK);
                if (fill > 0) c.rect(13, y + 1, fill, 2, WHITE, 0.22f);
            }
            if (motion.lockFlash() > 0) c.rect(13, y + 1, Math.max(1, fill), 6, WHITE, 0.85f * motion.lockFlash());
        }
        for (int q = 1; q < 4; q++) c.rect(13 + inner * q / 4, y + 5, 1, 2, NIGHT, 0.8f);
        c.frame(12, y, barWidth, 8, GolfText.CREAM);
        if (spinStage || powerStage) {
            int marker = 13 + (barWidth - 3) * value / maximum;
            c.rect(marker, y - 2, 1, 12, WHITE);
            c.rect(marker - 1, y - 3, 3, 1, WHITE);
        }
        String fittedMeter = c.fit(meter, width - 12 - (12 + barWidth + 8), 1);
        int meterX = compact ? width - 92 : width - 12 - c.textWidth(fittedMeter, 1);
        int meterY = compact ? bottom + 17 : y + Math.max(-2, (8 - c.textHeight(fittedMeter, 1)) / 2);
        c.text(fittedMeter, meterX, meterY, 1, !spinStage && value == GolfRules.MAX_POWER ? GolfText.PINK : GolfText.CREAM);
        if (view.elevationDegrees() > 0 && (spinStage || powerStage)) drawHitPanel(c, view, motion, m, bottom);
        int hintY = compact ? bottom + 29 : y + 11;
        c.text(c.fit(msgRaw, width - 24, 1), 12, hintY, 1, GolfText.CREAM);
    }

    /** Contact-point diagram is code drawn; the golfer itself remains ROM-backed native art. */
    private static void drawHitPanel(GolfCanvas c, View view, Motion motion, ModMessages m, int shotPanelTop) {
        String topLabel = m.text("hud.spin.top");
        String backLabel = m.text("hud.spin.back");
        int labelH = Math.max(c.textHeight(topLabel, 1), c.textHeight(backLabel, 1));
        int panelW = Math.max(60, Math.min(100, Math.max(c.textWidth(topLabel, 1), c.textWidth(backLabel, 1)) + 16));
        int panelH = labelH <= 7 ? 53 : 28 + labelH * 2 + 8;
        int panelTop = Math.max(36, Math.min(112, shotPanelTop - panelH - 12));
        int left = c.width() - panelW - 6, centreX = left + panelW / 2;
        int radius = 12, centreY = panelTop + (labelH <= 7 ? 28 : labelH + 4 + radius);
        c.panel(left, panelTop, panelW, panelH, NIGHT, 0.92f, GolfText.GOLD);
        c.frame(left, panelTop, panelW, panelH, GolfText.GOLD);
        c.text(c.fit(topLabel, panelW - 8, 1), left + (panelW - Math.min(panelW - 8, c.textWidth(topLabel, 1))) / 2, panelTop + 3, 1, GolfText.CREAM);
        c.text(c.fit(backLabel, panelW - 8, 1), left + (panelW - Math.min(panelW - 8, c.textWidth(backLabel, 1))) / 2,
                panelTop + panelH - labelH - 2, 1, GolfText.CREAM);
        for (int y = -radius; y <= radius; y++) {
            int dx = (int) Math.round(Math.sqrt(radius * radius - y * y));
            c.rect(centreX - dx, centreY + y, 1, 1, GolfText.GOLD);
            c.rect(centreX + dx, centreY + y, 1, 1, GolfText.GOLD);
        }
        int target = view.stage().equals("SPIN") ? view.targetSpin() : view.spin();
        int targetY = centreY - radius * target / 100;
        c.rect(centreX - radius - 4, targetY - 1, 2 * radius + 9, 3, GolfText.CYAN, 0.8f);
        int marker = view.stage().equals("SPIN") ? view.meterValue() : view.spin();
        int markerY = centreY - radius * marker / 100;
        c.rect(centreX - radius - 8, markerY, 6, 1, GolfText.CREAM);
        c.rect(centreX + radius + 3, markerY, 6, 1, GolfText.CREAM);
        // Two dots orbit the ball in the chosen spin's direction (top = forward roll).
        int spin = view.stage().equals("SPIN") ? view.targetSpin() : view.spin();
        if (spin != 0) {
            double turn = motion.clock() * 0.12 * Math.signum(spin) * view.direction();
            for (int k = 0; k < 2; k++) {
                double angle = turn + k * Math.PI;
                c.rect(centreX + (int) Math.round(Math.cos(angle) * (radius - 4)) - 1,
                        centreY + (int) Math.round(Math.sin(angle) * (radius - 4)) - 1, 2, 2, GolfText.CREAM);
            }
        }
    }

    /** While the ball moves the panel steps aside; a compact pill keeps the stage and hint. */
    private static void watchPill(GolfCanvas c, View view, Motion motion, ModMessages m) {
        String stage = GolfHud.stageLabel(view.stage(), m);
        String wide = view.message();
        String compact = view.compactMessage();
        boolean shot = view.power() > 0 || view.stage().equals("WATCH");
        String lockedText = view.elevationDegrees() == 0
                ? m.text("hud.pill.putt", Map.of("percent", view.power() / 10))
                : m.text("hud.pill.chip", Map.of("degrees", view.elevationDegrees(), "percent", view.power() / 10));
        int stageWidth = c.textWidth(stage, 1) + 10;
        int lockedWidth = shot && view.showShotControls() ? c.textWidth(lockedText, 1) + 10 : 0;
        int hintRoom = Math.max(24, c.width() - 12 - stageWidth - lockedWidth - 14);
        // A hint too long for the room beside the shot takes a line of its own below it.
        boolean below = c.textWidth(wide, 1) > hintRoom && c.textWidth(compact, 1) > hintRoom;
        String fitted = below ? c.fit(c.textWidth(wide, 1) <= c.width() - 22 ? wide : compact, c.width() - 22, 1)
                : c.textWidth(wide, 1) <= hintRoom ? wide : compact;
        int textH = Math.max(c.textHeight(stage, 1), Math.max(below ? 7 : c.textHeight(fitted, 1), lockedWidth > 0 ? c.textHeight(lockedText, 1) : 7));
        int pillH = textH <= 7 ? 16 : textH + 6;
        int hintH = below ? (c.textHeight(fitted, 1) <= 7 ? 13 : c.textHeight(fitted, 1) + 3) : 0;
        int width = Math.min(c.width() - 12, below ? Math.max(stageWidth + lockedWidth, c.textWidth(fitted, 1) + 10)
                : stageWidth + lockedWidth + c.textWidth(fitted, 1) + 14);
        int x = 6, y = 224 - 6 - pillH - hintH;
        c.panel(x, y, width, pillH + hintH, NIGHT, 0.88f, stageColour(view.stage()));
        int colour = stageColour(view.stage());
        boolean blink = view.stage().equals("REWIND") && !GolfMotion.blink(motion.clock(), 20);
        int stageY = y + (pillH - c.textHeight(stage, 1)) / 2;
        if (!blink) c.text(stage, x + 5, stageY, 1, colour);
        int cursor = x + stageWidth;
        if (lockedWidth > 0) {
            boolean full = view.power() == GolfRules.MAX_POWER;
            int badgeH = pillH - 6;
            c.rect(cursor - 2, y + 3, lockedWidth - 4, badgeH, full ? GolfText.PINK : GolfText.BLUE, full ? 0.9f : 0.8f);
            c.text(lockedText, cursor + 2, y + (pillH - c.textHeight(lockedText, 1)) / 2, 1, full ? WHITE : GolfText.CREAM);
            cursor += lockedWidth;
        }
        if (below) c.text(fitted, x + 5, y + pillH, 1, GolfText.CREAM);
        else c.text(fitted, cursor + 2, y + (pillH - c.textHeight(fitted, 1)) / 2, 1, GolfText.CREAM);
    }

    // ---- results ------------------------------------------------------------------------
    private static void scorecard(GolfCanvas c, View view, Motion motion, ModMessages m) {
        if (motion.resultsAge() < 0) return; // A finish celebration plays before the card drops.
        int width = c.width(), panelWidth = Math.min(width - 16, 336), left = (width - panelWidth) / 2;
        float drop = GolfMotion.easeOutBack(GolfMotion.progress(motion.resultsAge(), GolfFeedback.CARD_DROP));
        String title = view.players().stream().anyMatch(PlayerScore::dnf) ? m.text("results.title.over")
                : view.players().size() > 1 ? m.text("results.title.match") : m.text("results.title.hole");
        String golferHead = m.text("results.col.golfer");
        String strokesHead = m.text("results.col.strokes");
        String penHead = m.text("results.col.pen");
        String totalHead = m.text("results.col.total");
        int headerH = c.textHeight(golferHead, 1);
        int titleScale = c.scale(title, 2, panelWidth - 16);
        int titleRise = (titleScale - 1) * c.accents();
        int titleBarH = Math.max(20, c.textHeight(title, titleScale) + 4) + titleRise;
        int rowPitch = headerH <= 7 ? 18 : Math.min(22, headerH + 2);
        int headerY = 40 + titleBarH + 3;
        int rowsStart = headerY + Math.max(12, headerH + 2);
        int rowsEnd = rowsStart + view.players().size() * rowPitch;
        int footerH = headerH <= 7 ? 34 : Math.max(34, headerH * 2 + 8);
        int height = rowsEnd + footerH - 40;
        int minTop = Math.min(58, Math.max(32, 4 + chipHeight(headerH) + 2));
        int baseTop = Math.max(minTop, Math.min(58, (224 - height) / 2));
        if (baseTop + height > 222) baseTop = Math.max(32, 222 - height);
        int top = GolfMotion.lerp(-height - 10, baseTop, drop);
        c.rect(0, 0, width, 224, NIGHT, 0.35f * Math.min(1, motion.resultsAge() / 20f));
        var card = c.offset(0, top - 40);
        card.panel(left, 40, panelWidth, height, NIGHT, 0.95f, GolfText.GOLD);
        card.frame(left, 40, panelWidth, height, GolfText.GOLD);
        card.rect(left, 40, panelWidth, titleBarH, 0xAC2638, 0.95f);
        card.centeredShadowed(card.fit(title, panelWidth - 16, titleScale),
                40 + Math.max(1, (titleBarH + titleRise - card.textHeight(title, titleScale)) / 2), titleScale, GolfText.GOLD);
        int winner = winner(view.players());
        int totalColW = Math.max(40, Math.min(68, card.textWidth(totalHead, 1) + 4));
        int penColW = Math.max(34, Math.min(56, card.textWidth(penHead, 1) + 4));
        int strokesColW = Math.max(50, Math.min(78, card.textWidth(strokesHead, 1) + 4));
        int totalRight = left + panelWidth - 10;
        int penRight = totalRight - totalColW - 8;
        int strokesRight = penRight - penColW - 8;
        int golferMax = Math.max(76, strokesRight - strokesColW - (left + 16) - 6);
        String fittedTotalH = card.fit(totalHead, totalColW, 1);
        String fittedPenH = card.fit(penHead, penColW, 1);
        String fittedStrokesH = card.fit(strokesHead, strokesColW, 1);
        card.text(card.fit(golferHead, golferMax, 1), left + 12, headerY, 1, MUTED);
        card.text(fittedStrokesH, strokesRight - card.textWidth(fittedStrokesH, 1), headerY, 1, MUTED);
        card.text(fittedPenH, penRight - card.textWidth(fittedPenH, 1), headerY, 1, MUTED);
        card.text(fittedTotalH, totalRight - card.textWidth(fittedTotalH, 1), headerY, 1, MUTED);
        int strokesCenter = strokesRight - card.textWidth(fittedStrokesH, 1) / 2;
        int penCenter = penRight - card.textWidth(fittedPenH, 1) / 2;
        int totalCenter = totalRight - card.textWidth(fittedTotalH, 1) / 2;
        for (int i = 0; i < view.players().size(); i++) {
            var golfer = view.players().get(i);
            int rowY = rowsStart + i * rowPitch;
            boolean win = motion.tallyDone() && i == winner && view.players().size() > 1;
            if (win) card.rect(left + 6, rowY - 2, panelWidth - 12, rowPitch - 2, GolfText.GOLD, GolfMotion.blink(motion.clock(), 30) ? 0.3f : 0.18f);
            card.rect(left + 8, rowY - 1, 3, Math.min(15, rowPitch - 4), characterColour(golfer.name()));
            String playerLabel = card.fit(m.text("hud.player_chip", Map.of("player", i + 1, "name", golfer.name())), golferMax, 1);
            int labelY = rowY + Math.max(0, (rowPitch - 4 - card.textHeight(playerLabel, 1)) / 2);
            card.text(playerLabel, left + 16, labelY, 1, GolfText.CREAM);
            int counted = Math.min(golfer.total(), motion.tally());
            String sText = Integer.toString(Math.min(golfer.strokes(), counted));
            String pText = Integer.toString(golfer.penalties());
            int numY = rowY + Math.max(0, (rowPitch - 4 - card.textHeight(sText, 1)) / 2);
            card.text(sText, strokesCenter - card.textWidth(sText, 1) / 2, numY, 1, GolfText.CREAM);
            card.text(pText, penCenter - card.textWidth(pText, 1) / 2, numY, 1, golfer.penalties() > 0 ? 0xFFA0A0 : GolfText.CREAM);
            String total = golfer.dnf() ? m.text("hud.status.dnf") : Integer.toString(counted);
            int totalScale = c.scale(total, 2, totalColW + 12);
            int totY = rowY + Math.max(-1, (rowPitch - 4 - card.textHeight(total, totalScale)) / 2);
            int totalW = card.textWidth(total, totalScale);
            card.shadowed(total, Math.min(totalCenter - totalW / 2, left + panelWidth - 6 - totalW), totY, totalScale,
                    golfer.dnf() ? RED : GolfText.GOLD);
        }
        String verdict = !motion.tallyDone() ? "" : view.players().size() == 1
                ? (view.players().getFirst().dnf() ? m.text("results.verdict.conceded")
                        : m.text("results.verdict.solo", Map.of("strokes", view.players().getFirst().total())))
                : winner < 0 ? m.text("results.verdict.draw")
                : m.text("results.verdict.winner", Map.of("player", winner + 1, "name", view.players().get(winner).name()));
        int verdictY = rowsEnd + 3;
        if (!verdict.isEmpty()) card.centeredShadowed(card.fit(verdict, panelWidth - 16, 1), verdictY, 1, GolfText.GOLD);
        String prompt = view.message().isEmpty() ? m.text("results.prompt.menu") : view.message();
        int promptY = verdictY + Math.max(13, card.textHeight(verdict, 1) + 2);
        if (motion.tallyDone() && GolfMotion.blink(motion.clock(), 40))
            card.centered(card.fit(prompt, panelWidth - 16, 1), promptY, 1, GolfText.CREAM);
    }

    private static int winner(List<PlayerScore> players) {
        if (players.size() == 1) return 0;
        if (players.get(0).dnf() != players.get(1).dnf()) return players.get(0).dnf() ? 1 : 0;
        return Integer.compare(players.get(0).total(), players.get(1).total()) < 0 ? 0
                : players.get(0).total() > players.get(1).total() ? 1 : -1;
    }

    /** Start menu over a dimmed, frozen course. Unavailable items stay visible but muted. */
    public static void pause(GolfCanvas c, List<String> items, List<Boolean> enabled, int row, String detail, long age) {
        pause(c, items, enabled, row, detail, age, GolfMessages.fallback());
    }

    public static void pause(GolfCanvas c, List<String> items, List<Boolean> enabled, int row, String detail, long age, ModMessages messages) {
        ModMessages m = messages == null ? GolfMessages.fallback() : messages;
        float t = GolfMotion.easeOut(GolfMotion.progress(age, 10));
        c.rect(0, 0, c.width(), 224, NIGHT, 0.5f * t);
        String title = m.text("pause.title");
        int itemH = 7;
        for (String item : items) itemH = Math.max(itemH, c.textHeight(item, 1));
        int detailH = c.textHeight(detail, 1);
        int rowPitch = Math.max(14, itemH + 3);
        int titleH = Math.max(14, c.textHeight(title, 1));
        int panelH = itemH <= 7 && detailH <= 7 ? 112 : 12 + titleH + 8 + items.size() * rowPitch + 8 + detailH + 8;
        int panelTop = Math.max(24, (224 - panelH) / 2);
        int panelWidth = Math.min(c.width() - 24, 240), left = (c.width() - panelWidth) / 2;
        var panel = c.offset(0, GolfMotion.lerp(-24, 0, t)).fade(t);
        panel.panel(left, panelTop, panelWidth, panelH, NIGHT, 0.95f, GolfText.GOLD);
        panel.frame(left, panelTop, panelWidth, panelH, GolfText.GOLD);
        int titleScale = panel.scale(title, 2, panelWidth - 16);
        panel.centeredShadowed(panel.fit(title, panelWidth - 16, titleScale), panelTop + 8, titleScale, GolfText.GOLD);
        int firstRow = itemH <= 7 ? panelTop + 31 : panelTop + 12 + titleH + 8;
        for (int i = 0; i < items.size(); i++) {
            int y = firstRow + i * rowPitch;
            boolean on = enabled.get(i), selected = i == row;
            if (selected) panel.rect(left + 10, y - 2, panelWidth - 20, rowPitch - 1, 0xAC2638, 0.95f);
            String label = panel.fit((selected ? "> " : "  ") + items.get(i), panelWidth - 32, 1);
            panel.text(label, left + 18, y, 1, !on ? 0x6C8794 : selected ? GolfText.GOLD : GolfText.CREAM);
        }
        int detailY = itemH <= 7 && detailH <= 7 ? panelTop + 98 : firstRow + items.size() * rowPitch + 6;
        panel.centered(panel.fit(detail, panelWidth - 16, 1), detailY, 1, MUTED);
    }
}

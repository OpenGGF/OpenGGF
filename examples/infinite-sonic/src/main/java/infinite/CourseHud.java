package infinite;

import com.openggf.mods.ModMessages;
import com.openggf.mods.ui.BitmapFont;
import com.openggf.mods.ui.LevelOverlayCanvas;
import com.openggf.mods.ui.TextLayout;
import com.openggf.level.objects.ObjectServices;
import java.util.Locale;
import java.util.Map;

/** Tiny code-drawn HUD glyphs; no external art or GPU-owned state to restore. */
public final class CourseHud {
    CourseHud() { }
    private static final String ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ.-:>!,;";
    private static final String GLYPHS =
            "111101101101111"
            + "010110010010111"
            + "111001111100111"
            + "111001111001111"
            + "101101111001001"
            + "111100111001111"
            + "111100111101111"
            + "111001010010010"
            + "111101111101111"
            + "111101111001111"
            + "010101111101101"
            + "110101110101110"
            + "111100100100111"
            + "110101101101110"
            + "111100110100111"
            + "111100110100100"
            + "111100101101111"
            + "101101111101101"
            + "111010010010111"
            + "001001001101111"
            + "101101110101101"
            + "100100100100111"
            + "101111111101101"
            + "101111111111101"
            + "111101101101111"
            + "111101111100100"
            + "111101101111001"
            + "110101110101101"
            + "111100111001111"
            + "111010010010010"
            + "101101101101111"
            + "101101101101010"
            + "101101111111101"
            + "101101010101101"
            + "101101010010010"
            + "111001010100111"
            + "000000000000010"
            + "000000111000000"
            + "000010000010000"
            + "100010001010100"
            + "010010010000010"
            + "000000000010100"
            + "000010000010100";
    private final BitmapFont font = BitmapFont.binary(ALPHABET, GLYPHS, 3, 5, 4);
    public static String speedText(CourseController course) {
        return String.format(Locale.ROOT, "SPEED %.2fX", course.speedMultiplier());
    }
    public static String countdownText(CourseController course) {
        return course.speedMultiplier() >= 32 ? "MAX SPEED" : "NEXT " + course.secondsRemaining();
    }
    public static String warningText(CourseController course) {
        return !course.gameOver() && course.resumePhase() == CourseController.RESUME_NONE && course.speedMultiplier() < 32 && course.secondsRemaining() <= 5
                ? "SPEED UP IN " + course.secondsRemaining() : "";
    }
    /** Shown over the run while it overtakes the zone's top score, and on the death screen for one. */
    public static final String TOP_SCORE = "NEW TOP SCORE!";
    /** The death screen's congratulation: a new top score, or the run's place in the zone's top 10. */
    public static String rankText(CourseController course) {
        int rank = course.rank();
        return rank == 1 ? TOP_SCORE : rank > 1 ? "RANK " + rank + " OF " + Leaderboard.SIZE : "";
    }
    /** One line of the top-10 board: place, score and the speed the run reached. */
    public static String boardLine(int place, Leaderboard.Entry entry) {
        return entry == null ? String.format(Locale.ROOT, "%2d %7s", place, "-")
                : String.format(Locale.ROOT, "%2d %7d %5.2fX", place, entry.score(), entry.speed());
    }
    public void draw(ObjectServices services, CourseController course) {
        ModMessages messages = services.gameService(ModMessages.class);
        String topLine = msg(messages, "hud.top", Map.of("score", course.topScore()), topText(course));
        String scoreLine = msg(messages, "hud.score", Map.of("score", services.gameState().getScore()),
                "SCORE " + services.gameState().getScore());
        String speedVal = String.format(Locale.ROOT, "%.2f", course.speedMultiplier());
        String speedLine = course.speedMultiplier() >= 32
                ? msg(messages, "hud.speed_max", Map.of("speed", speedVal), speedText(course) + "  " + countdownText(course))
                : msg(messages, "hud.speed_next", Map.of("speed", speedVal, "seconds", course.secondsRemaining()),
                        speedText(course) + "  " + countdownText(course));
        String rings = msg(messages, "hud.rings", Map.of("rings", services.levelGamestate().getRings()),
                "RINGS " + services.levelGamestate().getRings());
        String lives = msg(messages, "hud.lives", Map.of("lives", course.displayLives()),
                "LIVES " + course.displayLives());
        int livesX = 16 + measure(services, rings, 2) + 12, ringsY = 56;
        float board = course.openingBoardAlpha();
        if (board > 0) drawBoard(services, course, board, messages, livesX + measure(services, lives, 2));
        text(services, topLine, 16, 8, true);
        text(services, scoreLine, 16, 24, true);
        text(services, speedLine, 16, 40, true);
        if (ringsFlashing(course)) {
            // In danger the ring count flashes red, as the stock counter does at zero.
            if (fitsFont(rings)) {
                glyphs(services, rings, 17, ringsY + 1, 2, 0f, 0f, 0f, 1f);
            }
            glyphs(services, rings, 16, ringsY, 2, 1f, 0.15f, 0.1f, 1f);
        } else {
            text(services, rings, 16, ringsY, true);
        }
        text(services, lives, livesX, ringsY, true);
        if (!course.gameOver() && course.resumePhase() == CourseController.RESUME_NONE
                && course.speedMultiplier() < 32 && course.secondsRemaining() <= 5) {
            String warning = msg(messages, "hud.speed_up_in", Map.of("seconds", course.secondsRemaining()),
                    warningText(course));
            text(services, warning, Math.max(4, (services.camera().getWidth() - measure(services, warning, 3)) / 2),
                    72, true, 3);
        }
        int speedUp = course.speedUpFrames();
        if (speedUp > 0) {
            // The new speed takes the countdown's place, fading over its last quarter second.
            String announced = msg(messages, "hud.speed", Map.of("speed", speedVal), speedText(course));
            int ax = Math.max(4, (services.camera().getWidth() - measure(services, announced, 3)) / 2);
            if (fitsFont(announced)) {
                glyphs(services, announced, ax + 1, 73, 3, 0f, 0f, 0f, Math.min(1f, speedUp / 15f));
            }
            glyphs(services, announced, ax, 72, 3, 1f, 0.82f, 0.19f, Math.min(1f, speedUp / 15f));
        }
        if (course.celebrating() && course.celebrateFrames() / 6 % 2 == 0) {
            String topScore = msg(messages, "hud.new_top_score", TOP_SCORE);
            glyphs(services, topScore, Math.max(4, (services.camera().getWidth() - measure(services, topScore, 3)) / 2), 88, 3,
                    1f, 0.82f, 0.19f, 1f);
        }
        if (course.resumePhase() == CourseController.RESUME_READY) {
            String ready = msg(messages, "hud.ready", "READY");
            glyphs(services, ready, Math.max(4, (services.camera().getWidth() - measure(services, ready, 3)) / 2), 88, 3,
                    1f, 0.82f, 0.19f, 1f);
            centred(services, msg(messages, "hud.ready_hint", "RIGHT OR JUMP TO GO"), 116);
        } else if (course.goFrames() > 0) {
            String go = msg(messages, "hud.go", "GO!");
            glyphs(services, go, Math.max(4, (services.camera().getWidth() - measure(services, go, 4)) / 2), 84, 4,
                    1f, 0.82f, 0.19f, Math.min(1f, course.goFrames() / 10f));
        }
        // CONTINUE's rewind passes back through the death; its menu stays down.
        if (!course.gameOver() || course.rewinding()) return;
        int rankNum = course.rank();
        String rank = rankNum == 1 ? msg(messages, "hud.new_top_score", TOP_SCORE)
                : rankNum > 1 ? msg(messages, "hud.rank", Map.of("rank", rankNum, "total", Leaderboard.SIZE), rankText(course))
                : "";
        if (!rank.isEmpty()) {
            int scale = rankNum == 1 ? 3 : 2;
            glyphs(services, rank, Math.max(4, (services.camera().getWidth() - measure(services, rank, scale)) / 2), 70, scale,
                    1f, 0.82f, 0.19f, 1f);
        }
        centred(services, course.canContinue()
                ? msg(messages, "hud.lives_left", Map.of("lives", course.displayLives()), "LIVES LEFT " + course.displayLives())
                : msg(messages, "hud.game_over", "GAME OVER"), 88);
        int top = 112;
        if (!course.restartReady()) return;
        String selected = course.menuSelection();
        var options = course.menuOptions();
        var lines = new java.util.ArrayList<String>(options.size());
        int maxW = 0;
        for (String option : options) {
            String label = menuOptionLabel(messages, option);
            String row = (option.equals(selected) ? "> " : "  ") + label;
            lines.add(row);
            maxW = Math.max(maxW, measure(services, row, 2));
        }
        int rowStep = lines.stream().allMatch(CourseHud::fitsFont) ? 16 : 20;
        int x = Math.max(4, (services.camera().getWidth() - maxW) / 2);
        for (int i = 0; i < lines.size(); i++) text(services, lines.get(i), x, top + i * rowStep, true);
        centred(services, msg(messages, "hud.press_space", "PRESS SPACE"), Math.min(206, top + lines.size() * rowStep + 8));
    }

    private static String menuOptionLabel(ModMessages messages, String option) {
        return switch (option) {
            case CourseController.CONTINUE -> msg(messages, "menu.continue", option);
            case CourseController.RESTART -> msg(messages, "menu.restart", option);
            case CourseController.EXIT -> msg(messages, "menu.exit", option);
            default -> option;
        };
    }

    private static String msg(ModMessages messages, String id, String fallback) {
        return messages != null ? messages.text(id) : fallback;
    }

    private static String msg(ModMessages messages, String id, Map<String, ?> args, String fallback) {
        return messages != null ? messages.text(id, args) : fallback;
    }

    private static boolean fitsFont(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = Character.toUpperCase(text.charAt(i));
            // Some languages group a number's digits with a no-break space.
            if (!Character.isSpaceChar(c) && ALPHABET.indexOf(c) < 0) return false;
        }
        return true;
    }
    /** Arabic, Devanagari, Bengali and Thai: the host draws their joined or stacked letters in a taller line. */
    static boolean tall(String text) {
        return text.chars().anyMatch(c -> c >= 0x0600 && c <= 0x06FF || c >= 0x0900 && c <= 0x09FF
                || c >= 0x0E00 && c <= 0x0E7F);
    }

    private int measure(ObjectServices services, String text, int scale) {
        if (fitsFont(text)) return text.length() * 4 * scale;
        return canvas(services).textWidth(text);
    }
    /** The zone's top score, above the run's own score. */
    public static String topText(CourseController course) {
        return "TOP " + course.topScore();
    }
    /** The ring count flashes red (eight updates on, eight off) while Sonic is in danger. */
    public static boolean ringsFlashing(CourseController course) {
        return course.inDanger() && course.dangerFrames() / 8 % 2 == 0;
    }
    public static String livesText(ObjectServices services, CourseController course) {
        return "RINGS " + services.levelGamestate().getRings() + "  LIVES " + course.displayLives();
    }
    /** CONTINUE (with a spare life), RESTART and EXIT; the cursor marks the choice SPACE (button A) confirms. */
    public static java.util.List<String> menuLines(CourseController course) {
        String selected = course.menuSelection();
        return course.menuOptions().stream().map(option -> (option.equals(selected) ? "> " : "  ") + option).toList();
    }
    private void centred(ObjectServices services, String text, int y) {
        text(services, text, Math.max(4, (services.camera().getWidth() - measure(services, text, 2)) / 2), y, true);
    }
    private void text(ObjectServices services, String text, int x, int y, boolean shadow) {
        text(services, text, x, y, shadow, 2);
    }
    /** The zone's top 10, top right, over a translucent panel that fades as the run gets going. */
    private void drawBoard(ObjectServices services, CourseController course, float alpha, ModMessages messages, int countsEnd) {
        var top = services.gameService(Leaderboard.class).top(course.zone());
        String heading = msg(messages, "board.top_ten_scores", "TOP 10 SCORES");
        int width = Math.max(168, measure(services, heading, 2) + 16);
        // On a narrow screen it starts below the ring and life counts.
        int left = services.camera().getWidth() - width - 8, y = countsEnd < left ? 56 : 72;
        int headerH = fitsFont(heading) ? 22 : 26, places = Leaderboard.SIZE, noticeTop = 0;
        String noticeId = services.gameService(Leaderboard.class).persistenceNotice();
        java.util.List<String> notice = java.util.List.of();
        if (noticeId != null) {
            String words = noticeId.startsWith("save.") ? msg(messages, noticeId, noticeId) : noticeId;
            notice = TextLayout.wrap(words, services.camera().getWidth() - 16, row -> measure(services, row, 1));
            noticeTop = services.camera().getHeight() - (fitsFont(words) ? 12 : 20) - (notice.size() - 1) * 11;
            // The board leaves out the last places where they would stand on the notice.
            places = Math.min(places, (noticeTop - 1 - y - headerH) / 12);
        }
        canvas(services).fill(left, y, width, headerH + 4 + places * 12, colour(0.04f, 0.06f, 0.2f, 0.7f * alpha));
        glyphs(services, heading, left + 8, y + 6, 2, 1f, 0.82f, 0.19f, alpha);
        for (int i = 0; i < notice.size(); i++) text(services, notice.get(i), 8, noticeTop + i * 11, true, 1);
        for (int i = 0; i < places; i++) {
            String line = boardLine(i + 1, i < top.size() ? top.get(i) : null);
            glyphs(services, line, left + 8, y + headerH + i * 12, 2, 1f, 1f, 1f, alpha);
        }
    }

    private void text(ObjectServices services, String text, int x, int y, boolean shadow, int scale) {
        if (shadow && fitsFont(text)) text(services, text, x + 1, y + 1, false, scale);
        if (shadow) glyphs(services, text, x, y, scale, 1f, 1f, 0.5f, 1f);
        else glyphs(services, text, x, y, scale, 0f, 0f, 0f, 1f);
    }

    /** Draws {@code text} in one colour; below full opacity it blends over the scene. */
    private void glyphs(ObjectServices services, String text, int x, int y, int scale,
                               float r, float g, float b, float alpha) {
        LevelOverlayCanvas overlay = canvas(services);
        int argb = colour(r, g, b, alpha);
        if (fitsFont(text)) {
            font.draw(overlay, text.toUpperCase(Locale.ROOT), x, y, scale, argb);
        } else {
            // A tall line starts higher, so it stands on about the same row as the others.
            overlay.text(text, x, tall(text) ? y - 4 : y, argb);
        }
    }

    private LevelOverlayCanvas canvas(ObjectServices services) {
        return new LevelOverlayCanvas(services.graphicsManager(), services.camera().getWidth(), services.camera().getHeight());
    }
    private static int colour(float r, float g, float b, float alpha) {
        return Math.round(Math.clamp(alpha, 0f, 1f) * 255) << 24
                | Math.round(Math.clamp(r, 0f, 1f) * 255) << 16
                | Math.round(Math.clamp(g, 0f, 1f) * 255) << 8
                | Math.round(Math.clamp(b, 0f, 1f) * 255);
    }
}

package typinghog.play;

import com.openggf.camera.Camera;
import com.openggf.graphics.GraphicsManager;
import com.openggf.mods.ui.LevelOverlayCanvas;
import com.openggf.mods.ui.PixelCanvas;
import typinghog.art.KeyboardPack;
import typinghog.art.PlateFont;
import typinghog.art.Plates;
import typinghog.core.Scorecard;
import typinghog.core.TypingField;

/**
 * Everything the course draws over the level: word plates and the lock-on reticle, sparks and
 * letter-rings, the score panel, banners, the pause menu and the act tally. Screen-space fills
 * only; presentation timers advance on every presented row (including held ones) so banners and
 * the tally animate while the world is held.
 */
public final class Hud {
    static final int GOLD = 0xFFFFD000;
    static final int WHITE = 0xFFFFFFFF;
    static final int SHADOW = 0xFF000000;
    static final int RING = 0xFFFFC020;
    static final int RING_DARK = 0xFFB07000;
    static final int CYAN = 0xFF80F0FF;
    private final String[] pauseItems = {"RESUME", "RETRY", "QUIT"};
    private final String[] pauseKeys = {"hud.pause.resume", "hud.pause.retry", "hud.pause.quit"};
    static final int TALLY_ROWS = 420;
    static final int CALLOUT_ROWS = 90;

    private final CourseAssets assets;
    private final com.openggf.mods.ModMessages messages;
    private final Plates plates;
    private final KeyboardPack keyboard = new KeyboardPack();
    private final PlateFont font;
    private String banner = "";
    private boolean ready;
    private int bannerColour;
    private int bannerRows;
    private String callout = "";
    private String calloutSub = "";
    private int calloutRows;
    private int flashColour;
    private int flashRows;
    private int shakeRows;
    private int pauseIndex;
    private Scorecard.Tally tally;
    private int presented;
    private Character.UnicodeScript foreign;
    private int foreignRows;

    Hud(CourseAssets assets, com.openggf.mods.ModMessages messages) {
        this.assets = assets;
        this.messages = messages;
        this.plates = assets.plates();
        this.font = assets.font();
    }

    private String msg(String id) { return messages != null ? messages.text(id) : id; }

    private String msg(String id, java.util.Map<String, ?> args) { return messages != null ? messages.text(id, args) : id; }

    private String languageTag() { return messages != null ? messages.languageTag() : "en"; }

    private boolean coversAll(String... texts) {
        for (String t : texts) if (!font.covers(t)) return false;
        return true;
    }

    private static final String HOST_MARKER = "\u2060";

    private static String hostString(String text) {
        if (text == null || text.isEmpty()) return "";
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) >= 0x80) return text;
        return text + HOST_MARKER;
    }

    private int textWidth(PixelCanvas canvas, String text, int scale, boolean own) {
        if (text == null || text.isEmpty()) return 0;
        return own ? font.width(text) * scale : canvas.textWidth(hostString(text));
    }

    private void drawText(PixelCanvas canvas, String text, int x, int y, int colour, boolean own) {
        if (text == null || text.isEmpty()) return;
        if (own) font.shadowed(canvas, text, x, y, colour, SHADOW);
        else canvas.text(hostString(text), x, y, colour);
    }

    private int fallbackLineHeight() {
        String lang = java.util.Locale.forLanguageTag(languageTag()).getLanguage();
        if (lang.equals("ar") || lang.equals("ur") || lang.equals("hi") || lang.equals("bn") || lang.equals("th")) return 18;
        if (lang.equals("ja") || lang.equals("zh") || lang.equals("ko")) return 15;
        return 13;
    }

    void banner(String text, int colour) {
        banner = text;
        bannerColour = colour;
        bannerRows = 90;
    }

    /** Short callout for PERFECT x10/x20/... tiers; kept independent of wave/boss banners. */
    void perfectCallout(int combo, int bonus) {
        callout = msg("hud.perfect_callout", java.util.Map.of("combo", combo));
        calloutSub = msg("hud.perfect_bonus", java.util.Map.of("bonus", bonus));
        calloutRows = CALLOUT_ROWS;
    }

    /** The player's layout, which Sonic's keyboard lights. */
    void keyboardLayout(typinghog.core.KeyLayout layout) { keyboard.layout(layout); }

    /**
     * The keyboard typed letters of another script (a Cyrillic or Arabic layout, an IME): show
     * the switch-layout notice for the next four seconds. Those letters are never misses.
     */
    void foreignScript(Character.UnicodeScript script) {
        if (script == null) return;
        foreign = script;
        foreignRows = 240;
    }

    /** Travel cue lasts for the RUN phase; fights and warnings clear it immediately. */
    void ready(boolean visible) { ready = visible; }

    void flash(int colour, int rows) {
        flashColour = colour;
        flashRows = rows;
    }

    void shake() { shakeRows = 6; }

    void beginTally(Course course) {
        tally = course.card().tally(Math.max(0, course.rings()));
        rankCalled = false;
        course.say(typinghog.audio.VoiceLine.ANNOUNCER_ACT_CLEAR);
    }

    private boolean rankCalled;

    boolean tallyDone(int rows) { return rows >= TALLY_ROWS; }

    private final StringBuilder pauseTyped = new StringBuilder();

    /** Arrows or a typed prefix pick an item; Enter chooses it. */
    void pauseInput(Course course, String typed, boolean enter, boolean up, boolean down) {
        if (up || down) pauseTyped.setLength(0);
        if (up) pauseIndex = Math.floorMod(pauseIndex - 1, pauseItems.length);
        if (down) pauseIndex = Math.floorMod(pauseIndex + 1, pauseItems.length);
        pauseTyped.append(typed.strip().toUpperCase());
        if (pauseTyped.length() > 8) pauseTyped.delete(0, pauseTyped.length() - 8);
        for (int i = 0; i < pauseItems.length; i++) {
            if (pauseTyped.length() > 0 && pauseItems[i].startsWith(pauseTyped.toString())) pauseIndex = i;
        }
        if (enter) {
            pauseTyped.setLength(0);
            choose(course);
        }
    }

    private void choose(Course course) {
        switch (pauseIndex) {
            case 1 -> course.retryStand();
            case 2 -> course.quit();
            default -> { }
        }
    }

    // ---- drawing --------------------------------------------------------------------------------

    void draw(Course course, GraphicsManager graphics, Camera camera) {
        if (graphics == null || camera == null) return;
        presented++;
        int width = camera.getWidth();
        int height = camera.getHeight();
        PixelCanvas canvas = new LevelOverlayCanvas(graphics, width, height);
        int cameraX = camera.getX(), cameraY = camera.getY();
        Encounter encounter = course.encounter();
        if (encounter != null) {
            drawRings(canvas, encounter.effects(), cameraX, cameraY);
            drawPlates(canvas, course, encounter, cameraX, cameraY);
            drawSparks(canvas, encounter.effects(), cameraX, cameraY);
            if (encounter.bossFight() != null) drawBoss(canvas, course, encounter.bossFight(), width, cameraX, cameraY);
        }
        drawBackpack(canvas, course, camera, cameraX, cameraY);
        drawPanel(canvas, course, width);
        drawCues(canvas, course.countdownBeat() != null);
        if (course.phase() != Course.Phase.TALLY && course.countdownBeat() == null) drawCallout(canvas, course, width);
        if (course.phase() == Course.Phase.TALLY && tally != null) drawTally(canvas, course, width, course.phaseRows());
        drawCountdown(canvas, course, width);
        if (course.paused()) drawPause(canvas, width, height);
        drawForeignNotice(canvas, width);
        if (course.intent().demo() && (presented / 32) % 2 == 0) {
            String demo = msg("hud.demo");
            boolean own = font.covers(demo);
            drawText(canvas, demo, Math.max(4, (width - textWidth(canvas, demo, 1, own)) / 2), own ? 206 : 202, GOLD, own);
        }
        if (flashRows > 0) {
            flashRows--;
            canvas.fill(0, 0, width, height, (flashColour & 0x00FFFFFF) | ((flashRows * 18) << 24));
        }
        if (shakeRows > 0) shakeRows--;
    }

    /** One line (two when narrow) over the bottom of the screen: switch to a Latin layout. */
    private void drawForeignNotice(PixelCanvas canvas, int width) {
        if (foreignRows <= 0 || foreign == null) return;
        foreignRows--;
        String text = messages != null
                ? typinghog.ModText.foreignScript(messages, foreign)
                : typinghog.core.KeyboardText.foreignScript(foreign);
        boolean own = font.covers(text);
        int lineH = own ? 11 : fallbackLineHeight();
        java.util.List<String> lines = typinghog.ModText.wrap(text, width - 16, s -> textWidth(canvas, s, 1, own), languageTag());
        int h = lines.size() * lineH + 6, y = 186 - h;
        canvas.fill(0, y, width, h, 0xE0101830);
        canvas.fill(0, y, width, 1, 0xFFFF6050);
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            drawText(canvas, line, Math.max(4, (width - textWidth(canvas, line, 1, own)) / 2), y + 4 + i * lineH, WHITE, own);
        }
    }

    /** Countdown/start, transient banner, then travel cue: one owner per presented row. */
    private void drawCues(PixelCanvas canvas, boolean countdown) {
        if (countdown || startRows > 0) return;
        if (bannerRows > 0) {
            bannerRows--;
            int y = 72 - Math.max(0, bannerRows - 80) * 3;
            drawBanner(canvas, banner, y, bannerColour);
        } else if (ready) {
            drawBanner(canvas, msg("hud.get_ready"), 48, (presented / 24) % 2 == 0 ? GOLD : WHITE);
        }
    }

    private void drawBanner(PixelCanvas canvas, String text, int y, int colour) {
        boolean own = font.covers(text);
        int scale = own && font.width(text) * 2 <= canvas.width() - 16 ? 2 : 1;
        int w = textWidth(canvas, text, scale, own);
        int textH = own ? PlateFont.HEIGHT * scale : fallbackLineHeight();
        // The travel cue sits beneath the score panel, above Sonic and the terrain.
        canvas.fill(0, y - 4, canvas.width(), textH + 8, 0x90000000);
        int x = Math.max(4, (canvas.width() - w) / 2);
        if (own) drawScaled(canvas, text, x, y, scale, colour);
        else canvas.text(text, x, y, colour);
    }

    private void drawCallout(PixelCanvas canvas, Course course, int width) {
        if (calloutRows <= 0) return;
        calloutRows--;
        boolean own = coversAll(callout, calloutSub);
        int mainScale = own && font.width(callout) * 2 + font.width(calloutSub) + 28 <= width ? 2 : 1;
        int mainW = textWidth(canvas, callout, mainScale, own);
        int subW = calloutSub.isEmpty() ? 0 : textWidth(canvas, calloutSub, 1, own) + 6;
        int boxW = Math.min(width - 8, mainW + subW + 16);
        int boxH = (own ? PlateFont.HEIGHT * mainScale : fallbackLineHeight()) + 8;
        int x = (width - boxW) / 2;
        boolean bossQuestion = course.encounter() != null && course.encounter().bossFight() != null
                && !course.encounter().bossFight().question().isEmpty();
        int baseY = bannerRows > 0 ? 38 : bossQuestion ? 174 : 44;
        int y = baseY - Math.max(0, calloutRows - (CALLOUT_ROWS - 8));
        canvas.fill(x, y, boxW, boxH, 0xD0101828);
        canvas.fill(x, y, boxW, 1, GOLD);
        canvas.fill(x, y + boxH - 1, boxW, 1, GOLD);
        int colour = calloutRows > CALLOUT_ROWS - 16 && (calloutRows & 2) != 0 ? WHITE : GOLD;
        if (own) {
            drawScaled(canvas, callout, x + 8, y + 4, mainScale, colour);
            if (!calloutSub.isEmpty()) {
                font.shadowed(canvas, calloutSub, x + 8 + mainW + 6, y + boxH - 4 - PlateFont.HEIGHT, CYAN, SHADOW);
            }
        } else {
            canvas.text(callout, x + 8, y + 3, colour);
            if (!calloutSub.isEmpty()) {
                canvas.text(calloutSub, x + 8 + mainW + 6, y + 3, CYAN);
            }
        }
    }

    private void drawPlates(PixelCanvas canvas, Course course, Encounter encounter, int cameraX, int cameraY) {
        TypingField field = course.field();
        boolean punctuation = course.intent().punctuation();
        for (Pickup pickup : encounter.pickups()) {
            var target = field.target(pickup.targetId);
            if (target == null) continue;
            boolean locked = field.locked() == pickup.targetId;
            boolean parked = field.parked() == pickup.targetId;
            Plates.Style style = locked ? Plates.Style.LOCKED : parked ? Plates.Style.PARKED : switch (pickup.kind) {
                case DECOY -> Plates.Style.DECOY;
                case RESCUE -> Plates.Style.RESCUE;
                default -> Plates.Style.POWER;
            };
            int sx = pickup.visual.x - cameraX, sy = pickup.visual.y - cameraY - 18;
            if (pickup.kind.monitor() && !pickup.visual.visible) {
                // No ROM monitor art mapped for this game yet: a plain box stands in.
                canvas.fill(sx - 8, sy + 2, 16, 16, 0xFF808898);
                canvas.fill(sx - 6, sy + 4, 12, 10, style.rimColour());
            }
            plates.draw(canvas, target.prompt(), target.progress(), style, sx, sy, punctuation, 0);
        }
        for (Enemy enemy : encounter.enemies()) {
            for (Enemy.Part part : enemy.parts()) {
                var target = part.targetId() >= 0 ? field.target(part.targetId()) : null;
                if (target == null || !target.typeable()) continue;
                int sx = part.visual.x - cameraX;
                int sy = part.visual.y - cameraY - enemy.species().halfHeight() - 4;
                Plates.Style style = encounter.styleFor(course, enemy, part);
                boolean locked = field.locked() == part.targetId();
                plates.draw(canvas, target.prompt(), target.progress(), style, sx, sy, punctuation,
                        locked && shakeRows > 0 ? (shakeRows % 2 == 0 ? 2 : -2) : 0);
                if (locked) Plates.reticle(canvas, sx, part.visual.y - cameraY,
                        Math.max(enemy.species().halfWidth(), enemy.species().halfHeight()) + 4, presented, GOLD);
            }
        }
    }

    /**
     * Sonic's keyboard backpack (the Dreamcast nod), worn on his back while he stands or runs and
     * hidden while he is a spinning ball. Drawn as runs of fills from the shipped pixel art.
     */
    private void drawBackpack(PixelCanvas canvas, Course course, Camera camera, int cameraX, int cameraY) {
        keyboard.tick();
        if (!(camera.getFocusedSprite() instanceof com.openggf.sprites.playable.AbstractPlayableSprite sonic)) return;
        if (sonic.getRolling() || sonic.getAir() || sonic.isHidden()) return;
        boolean left = sonic.getDirection() == com.openggf.physics.Direction.LEFT;
        // Strapped along his back, its top at his head, its bottom near his knees, with a strap
        // across his chest.
        int cx = sonic.getCentreX() - cameraX, cy = sonic.getCentreY() - cameraY;
        int x = cx + (left ? 10 : -10 - KeyboardPack.WIDTH);
        int y = cy - 20;
        keyboard.draw(canvas, x, y, left);
        int strapTop = left ? x : x + KeyboardPack.WIDTH - 1;
        for (int i = 0; i < 12; i++) {
            int sx = strapTop + (left ? -i : i);
            canvas.fill(sx, y + 3 + i, 1, 1, 0xFF201810);
        }
    }

    /** The "3, 2, 1" start, each count shrinking from large as its beat runs, then START! into the run. */
    private void drawCountdown(PixelCanvas canvas, Course course, int width) {
        int[] countdown = course.countdownBeat();
        if (countdown != null) {
            int beat = countdown[0];
            int into = countdown[1];
            if (beat > 2) return;
            String count = Integer.toString(3 - beat);
            int scale = into < 6 ? 8 - into / 2 : 6;
            int w = font.width(count) * scale, h = PlateFont.HEIGHT * scale;
            drawScaled(canvas, count, (width - w) / 2, (canvas.height() - h) / 2 - 16, scale, into < 6 ? WHITE : GOLD);
        } else if (startRows > 0) {
            startRows--;
            String start = msg("hud.start");
            boolean own = font.covers(start);
            int scale = own && font.width(start) * 4 <= width - 16 ? 4 : own ? 2 : 1;
            int w = textWidth(canvas, start, scale, own);
            int h = own ? PlateFont.HEIGHT * scale : fallbackLineHeight();
            if ((startRows / 4) % 2 == 0 || startRows > 24) {
                int sx = Math.max(4, (width - w) / 2), sy = (canvas.height() - h) / 2 - 16;
                if (own) drawScaled(canvas, start, sx, sy, scale, GOLD);
                else canvas.text(start, sx, sy, GOLD);
            }
        }
    }

    /** Shows START! as the run begins. */
    void start() { startRows = 50; }

    private int startRows;

    /** A key the player pressed lights on Sonic's keyboard. */
    void keyPressed(int codePoint, boolean hit) { keyboard.press(codePoint, hit); }

    /** Vertical margin between stacked boss/dodge plates so rims and pointers never collide. */
    static final int PLATE_CLEARANCE = 5;

    /**
     * Resolves a dodge plate's bottom Y so it never overlaps any other open boss plate and stays
     * inside {@code [minTop + Plates.HEIGHT, maxBottom]}. Prefers its natural anchor when clear,
     * else the nearest non-colliding offset above (preferred on ties) or below the colliding plate.
     */
    static int resolveDodgeBottom(int dodgeCx, int dodgeW, int dodgeBottom, int[] otherCx, int[] otherW,
                                  int[] otherBottom, int viewW, int minTop, int maxBottom) {
        int minBottom = minTop + Plates.HEIGHT;
        int clamped = Math.max(minBottom, Math.min(maxBottom, dodgeBottom));
        if (otherCx.length == 0) return clamped;
        int dx = Math.max(4, Math.min(viewW - dodgeW - 4, dodgeCx - dodgeW / 2));
        int step = Plates.HEIGHT + 2 + PLATE_CLEARANCE;
        if (!plateOverlapsAny(dx, dodgeW, clamped, otherCx, otherW, otherBottom, viewW, step)) return clamped;

        java.util.List<Integer> candidates = new java.util.ArrayList<>();
        for (int ob : otherBottom) {
            for (int k = 1; k <= 3; k++) {
                candidates.add(ob - k * step);
                candidates.add(ob + k * step);
            }
        }
        candidates.add(minBottom);
        candidates.add(maxBottom);

        int best = clamped;
        int bestDist = Integer.MAX_VALUE;
        for (int cand : candidates) {
            if (cand < minBottom || cand > maxBottom) continue;
            if (plateOverlapsAny(dx, dodgeW, cand, otherCx, otherW, otherBottom, viewW, step)) continue;
            int dist = Math.abs(cand - dodgeBottom);
            if (dist < bestDist || (dist == bestDist && cand < best)) {
                bestDist = dist;
                best = cand;
            }
        }
        return best;
    }

    private static boolean plateOverlapsAny(int dx, int dodgeW, int dBottom, int[] otherCx, int[] otherW,
                                            int[] otherBottom, int viewW, int verticalSpan) {
        for (int i = 0; i < otherCx.length; i++) {
            int ox = Math.max(4, Math.min(viewW - otherW[i] - 4, otherCx[i] - otherW[i] / 2));
            boolean xOverlap = dx - 2 < ox + otherW[i] && ox < dx + dodgeW + 2;
            boolean yOverlap = Math.abs(dBottom - otherBottom[i]) < verticalSpan;
            if (xOverlap && yOverlap) return true;
        }
        return false;
    }

    private void drawBoss(PixelCanvas canvas, Course course, BossFight boss, int width, int cameraX, int cameraY) {
        TypingField field = course.field();
        boolean punctuation = course.intent().punctuation();
        int[] targets = boss.openTargets();
        int questionBottom = 42;
        if (!boss.question().isEmpty()) {
            // Below the score panel, wrapped to the screen: trivia can run longer than the viewport.
            String q = boss.question();
            boolean qOwn = font.covers(q);
            java.util.List<String> lines = typinghog.ModText.wrap(q, width - 32, s -> textWidth(canvas, s, 1, qOwn), languageTag());
            int lineHeight = qOwn ? PlateFont.HEIGHT + 3 : fallbackLineHeight();
            int top = 46;
            int boxH = lines.size() * lineHeight + 6;
            canvas.fill(10, top - 4, width - 20, boxH, 0xC0201040);
            questionBottom = top - 4 + boxH;
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                drawText(canvas, line, Math.max(12, (width - textWidth(canvas, line, 1, qOwn)) / 2), top + i * lineHeight, WHITE, qOwn);
            }
        }
        int n = targets.length;
        TypingField.Target[] live = new TypingField.Target[n];
        int[] cxs = new int[n];
        int[] ws = new int[n];
        int[] bottoms = new int[n];
        int otherCount = 0;
        for (int i = 0; i < n; i++) {
            var target = field.target(targets[i]);
            if (target == null) continue;
            live[i] = target;
            cxs[i] = boss.targetX(targets[i], i, n) - cameraX;
            ws[i] = plates.width(target.prompt());
            bottoms[i] = boss.targetBottom(targets[i], i, n) - cameraY;
            if (!target.interrupt()) otherCount++;
        }
        if (otherCount > 0) {
            int[] otherCx = new int[otherCount];
            int[] otherW = new int[otherCount];
            int[] otherBottom = new int[otherCount];
            int k = 0;
            for (int i = 0; i < n; i++) {
                if (live[i] != null && !live[i].interrupt()) {
                    otherCx[k] = cxs[i];
                    otherW[k] = ws[i];
                    otherBottom[k] = bottoms[i];
                    k++;
                }
            }
            int minTop = questionBottom + 4;
            int maxBottom = canvas.height() - 24;
            for (int i = 0; i < n; i++) {
                if (live[i] != null && live[i].interrupt()) {
                    bottoms[i] = resolveDodgeBottom(cxs[i], ws[i], bottoms[i], otherCx, otherW, otherBottom,
                            width, minTop, maxBottom);
                }
            }
        }
        // Draw parked/inactive plates first so the locked active plate (e.g. a dodge word) renders on top.
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < n; i++) {
                var target = live[i];
                if (target == null) continue;
                int id = targets[i];
                boolean locked = field.locked() == id;
                if ((pass == 1) != locked) continue;
                Plates.Style style = locked ? Plates.Style.LOCKED
                        : field.parked() == id ? Plates.Style.PARKED
                        : target.interrupt() ? Plates.Style.DODGE
                        : Plates.Style.BOSS;
                plates.draw(canvas, target.prompt(), target.progress(), style, cxs[i], bottoms[i], punctuation,
                        locked && shakeRows > 0 ? (shakeRows % 2 == 0 ? 2 : -2) : 0);
            }
        }
        if (boss.windowRows() > 0 && targets.length > 0) {
            int bar = Math.min(width - 40, boss.windowRows() / 2);
            canvas.fill(20, 214, bar, 3, boss.windowRows() < 90 ? 0xFFFF4040 : GOLD);
        }
        for (int i = 0; i < boss.hitCount(); i++) {
            canvas.fill(width - 12 - i * 8, 20, 6, 6, i < boss.hitCount() - boss.hits() ? 0xFFFF4060 : 0x60FFFFFF);
        }
    }

    /** Greedy word wrap of {@code text} to lines no wider than {@code max} pixels. */
    private java.util.List<String> wrap(String text, int max) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && font.width(candidate) > max) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(candidate);
            }
        }
        if (!line.isEmpty()) lines.add(line.toString());
        return lines;
    }

    private void drawSparks(PixelCanvas canvas, Effects effects, int cameraX, int cameraY) {
        for (Effects.Spark spark : effects.sparks) {
            int t = spark.age;
            int x = spark.x0 + (spark.x1 - spark.x0) * t / Effects.SPARK_ROWS - cameraX;
            int y = spark.y0 + (spark.y1 - spark.y0) * t / Effects.SPARK_ROWS - cameraY;
            canvas.fill(x - 1, y - 1, 3, 3, RING);
            canvas.fill(x, y, 1, 1, WHITE);
        }
    }

    private void drawRings(PixelCanvas canvas, Effects effects, int cameraX, int cameraY) {
        for (Effects.LetterRing ring : effects.rings) {
            if (ring.life < 60 && (ring.life & 4) != 0) continue;
            int x = ring.px() - cameraX, y = ring.py() - cameraY;
            canvas.fill(x - 4, y - 7, 8, 1, RING);
            canvas.fill(x - 4, y + 6, 8, 1, RING_DARK);
            canvas.fill(x - 6, y - 5, 1, 10, RING);
            canvas.fill(x + 5, y - 5, 1, 10, RING_DARK);
            canvas.fill(x - 5, y - 6, 10, 12, 0xA0000000);
            font.glyph(canvas, ring.letter, x - 2, y - 5, WHITE);
        }
    }

    private void drawPanel(PixelCanvas canvas, Course course, int width) {
        Scorecard card = course.card();
        String scoreLbl = msg("hud.score");
        String ringsLbl = msg("hud.rings");
        String wpmLbl = msg("hud.wpm");
        boolean lblOwn = coversAll(scoreLbl, ringsLbl, wpmLbl);
        int maxLblW = Math.max(textWidth(canvas, scoreLbl, 1, lblOwn),
                Math.max(textWidth(canvas, ringsLbl, 1, lblOwn), textWidth(canvas, wpmLbl, 1, lblOwn)));
        int numX = Math.max(60, 12 + maxLblW + 8);
        int step = lblOwn ? 12 : Math.min(15, Math.max(12, fallbackLineHeight() - 2));
        drawText(canvas, scoreLbl, 12, 8, GOLD, lblOwn);
        number(canvas, Long.toString(card.score()), numX, 8);
        drawText(canvas, ringsLbl, 12, 8 + step, GOLD, lblOwn);
        number(canvas, Integer.toString(Math.max(0, course.rings())),
                numX, 8 + step, course.rings() <= 0 && (presented & 16) != 0 ? 0xFFFF4040 : WHITE);
        drawText(canvas, wpmLbl, 12, 8 + step * 2, GOLD, lblOwn);
        number(canvas, Integer.toString((int) Math.round(card.wpm())), numX, 8 + step * 2);
        String chain = card.chain() >= 2 ? msg("hud.chain", java.util.Map.of("chain", card.chain(),
                "mult", String.format(java.util.Locale.ROOT, "%.2f", Scorecard.multiplier(card.chain())))) : "";
        if (!chain.isEmpty()) {
            boolean cOwn = font.covers(chain);
            drawText(canvas, chain, width - textWidth(canvas, chain, 1, cOwn) - 12, 8, GOLD, cOwn);
        }
        if (card.perfectCombo() >= 2) {
            String perfect = msg("hud.perfect", java.util.Map.of("combo", card.perfectCombo()));
            boolean pOwn = font.covers(perfect);
            boolean boss = course.encounter() != null && course.encounter().bossFight() != null;
            drawText(canvas, perfect, width - textWidth(canvas, perfect, 1, pOwn) - 12, boss ? 30 : 20, CYAN, pOwn);
        }
        String lives = msg("hud.lives", java.util.Map.of("lives", Math.max(0, course.lives())));
        boolean lOwn = font.covers(lives);
        drawText(canvas, lives, 12, lOwn ? 206 : 202, WHITE, lOwn);
        String accuracy = Math.round(card.accuracy() * 100) + "%";
        font.shadowed(canvas, accuracy, width - font.width(accuracy) - 12, 206, WHITE, SHADOW);
    }

    private void label(PixelCanvas canvas, String text, int x, int y) {
        font.shadowed(canvas, text, x, y, GOLD, SHADOW);
    }

    private void number(PixelCanvas canvas, String text, int right, int y) {
        number(canvas, text, right, y, WHITE);
    }

    private void number(PixelCanvas canvas, String text, int x, int y, int colour) {
        font.shadowed(canvas, text, x, y, colour, SHADOW);
    }

    /** Text at double scale for banners and the tally title. */
    private void drawBig(PixelCanvas canvas, String text, int x, int y, int colour) {
        drawScaled(canvas, text, x, y, 2, colour);
    }

    /** {@code text} at {@code scale} times the plate font, top-left at {@code x, y}, with a drop shadow. */
    private void drawScaled(PixelCanvas canvas, String text, int x, int y, int scale, int colour) {
        var big = new PixelCanvas() {
            int ink;
            @Override public int width() { return canvas.width(); }
            @Override public int height() { return canvas.height(); }
            @Override public void fill(int fx, int fy, int w, int h, int argb) {
                canvas.fill(x + (fx - x) * scale, y + (fy - y) * scale, w * scale, h * scale, ink);
            }
        };
        big.ink = SHADOW;
        font.draw(big, text, x + 1, y + 1, SHADOW);
        big.ink = colour;
        font.draw(big, text, x, y, colour);
    }

    private void drawTally(PixelCanvas canvas, Course course, int width, int rows) {
        String title = msg("hud.tally.title");
        String[] labels = {msg("hud.tally.speed_bonus"), msg("hud.tally.accuracy_bonus"),
                msg("hud.tally.ring_bonus"), msg("hud.tally.rescue_bonus"), msg("hud.tally.perfect_bonus")};
        String bestLbl = msg("hud.tally.best_perfect");
        boolean own = coversAll(labels) && coversAll(title, bestLbl);
        int panelTop = own ? 40 : 32;
        int panelH = own ? 150 : 168;
        canvas.fill(0, panelTop, width, panelH, 0xB0000020);
        int titleScale = own && font.width(title) * 2 <= width - 16 ? 2 : 1;
        int titleX = Math.max(4, (width - textWidth(canvas, title, titleScale, own)) / 2);
        if (own) drawScaled(canvas, title, titleX, panelTop + 6, titleScale, GOLD);
        else canvas.text(title, titleX, panelTop + 4, GOLD);
        long[] values = {tally.speedBonus(), tally.accuracyBonus(), tally.ringBonus(), tally.rescueBonus(), tally.perfectBonus()};
        int step = own ? 12 : Math.min(15, Math.max(12, fallbackLineHeight() - 2));
        int listTop = own ? 72 : 56;
        int leftX = Math.max(12, width / 2 - (own ? 110 : 124));
        int rightX = Math.min(width - 12, width / 2 + (own ? 110 : 124));
        for (int i = 0; i < labels.length; i++) {
            if (rows < 40 + i * 30) break;
            int y = listTop + i * step;
            drawText(canvas, labels[i], leftX, y, GOLD, own);
            long shown = Math.min(values[i], Math.max(0, (rows - 40 - i * 30)) * Math.max(1, values[i] / 30));
            String v = Long.toString(shown);
            font.shadowed(canvas, v, rightX - font.width(v), y, WHITE, SHADOW);
        }
        int bestY = listTop + labels.length * step + 4;
        if (rows >= 190) {
            drawText(canvas, bestLbl, leftX, bestY, CYAN, own);
            String best = Integer.toString(course.card().bestPerfectCombo());
            font.shadowed(canvas, best, rightX - font.width(best), bestY, WHITE, SHADOW);
        }
        if (rows > 220) {
            if (!rankCalled) {
                rankCalled = true;
                course.say(switch (tally.grade()) {
                    case "S" -> typinghog.audio.VoiceLine.ANNOUNCER_RANK_S;
                    case "A" -> typinghog.audio.VoiceLine.ANNOUNCER_RANK_A;
                    case "B" -> typinghog.audio.VoiceLine.ANNOUNCER_RANK_B;
                    case "C" -> typinghog.audio.VoiceLine.ANNOUNCER_RANK_C;
                    case "D" -> typinghog.audio.VoiceLine.ANNOUNCER_RANK_D;
                    default -> typinghog.audio.VoiceLine.ANNOUNCER_RANK_E;
                });
                if (tally.perfectBonus() > 0) course.say(typinghog.audio.VoiceLine.ANNOUNCER_PERFECT);
            }
            String grade = msg("hud.tally.rank", java.util.Map.of("grade", tally.grade()));
            boolean gOwn = font.covers(grade);
            int gScale = gOwn && font.width(grade) * 2 <= width - 16 ? 2 : 1;
            int gx = Math.max(4, (width - textWidth(canvas, grade, gScale, gOwn)) / 2);
            int gy = Math.min(panelTop + panelH - 22, bestY + step + 6);
            int colour = tally.grade().equals("S") ? GOLD : WHITE;
            if (gOwn) drawScaled(canvas, grade, gx, gy, gScale, colour);
            else canvas.text(grade, gx, gy, colour);
        }
    }

    private void drawPause(PixelCanvas canvas, int width, int height) {
        canvas.fill(0, 0, width, height, 0x90000000);
        boolean bilingual = !"en".equalsIgnoreCase(languageTag());
        String pausedTitle = msg("hud.pause.title");
        String[] labels = new String[pauseKeys.length];
        for (int i = 0; i < pauseKeys.length; i++) labels[i] = msg(pauseKeys[i]);
        String hint = msg("hud.pause.hint");
        boolean titleOwn = font.covers(pausedTitle);
        int titleScale = titleOwn ? 2 : 1;
        int tx = Math.max(4, (width - textWidth(canvas, pausedTitle, titleScale, titleOwn)) / 2);
        if (titleOwn) drawScaled(canvas, pausedTitle, tx, 70, titleScale, WHITE);
        else drawText(canvas, pausedTitle, tx, 68, WHITE, false);
        int itemStep = bilingual ? Math.max(16, fallbackLineHeight()) : 14;
        if (!bilingual) {
            int maxItemW = 0;
            String[] rows = new String[pauseItems.length];
            for (int i = 0; i < pauseItems.length; i++) {
                rows[i] = (i == pauseIndex ? "> " : "  ") + pauseItems[i];
                maxItemW = Math.max(maxItemW, font.width(rows[i]));
            }
            int itemX = Math.max(8, (width - maxItemW) / 2);
            for (int i = 0; i < rows.length; i++) {
                font.shadowed(canvas, rows[i], itemX, 104 + i * itemStep, i == pauseIndex ? GOLD : WHITE, SHADOW);
            }
        } else {
            boolean glossOwn = coversAll(labels);
            int maxKwW = 0;
            int maxGlossW = 0;
            String[] kws = new String[pauseItems.length];
            for (int i = 0; i < pauseItems.length; i++) {
                kws[i] = (i == pauseIndex ? "> " : "  ") + pauseItems[i];
                maxKwW = Math.max(maxKwW, font.width(kws[i]));
                if (!labels[i].equalsIgnoreCase(pauseItems[i])) {
                    maxGlossW = Math.max(maxGlossW, textWidth(canvas, labels[i], 1, glossOwn));
                }
            }
            int gap = maxGlossW > 0 ? 12 : 0;
            int totalW = maxKwW + gap + maxGlossW;
            int itemX = Math.max(8, (width - totalW) / 2);
            int glossX = itemX + maxKwW + gap;
            for (int i = 0; i < pauseItems.length; i++) {
                int y = 100 + i * itemStep;
                boolean on = i == pauseIndex;
                int kwY = y + Math.max(0, (itemStep - PlateFont.HEIGHT) / 2);
                font.shadowed(canvas, kws[i], itemX, kwY, on ? GOLD : WHITE, SHADOW);
                if (!labels[i].equalsIgnoreCase(pauseItems[i])) {
                    int gh = glossOwn ? PlateFont.HEIGHT : fallbackLineHeight();
                    int gy = glossOwn ? kwY : y + Math.max(0, (itemStep - gh) / 2);
                    drawText(canvas, labels[i], glossX, gy, on ? 0xFFD8E6FF : 0xFFA8BCE0, glossOwn);
                }
            }
        }
        boolean hintOwn = font.covers(hint);
        int hintY = Math.min(height - 24, (bilingual ? 100 : 104) + pauseItems.length * itemStep + 14);
        drawText(canvas, hint, Math.max(4, (width - textWidth(canvas, hint, 1, hintOwn)) / 2),
                hintY, hintOwn ? 0xFF9090A0 : 0xFFC0D0EA, hintOwn);
    }
}

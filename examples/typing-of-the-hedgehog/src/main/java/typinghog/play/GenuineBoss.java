package typinghog.play;

import com.openggf.game.mode.CourseControl;
import com.openggf.physics.Direction;
import java.util.ArrayList;
import java.util.List;
import typinghog.audio.VoiceLine;
import typinghog.core.Prompt;
import typinghog.core.TypingField;

/**
 * The stock boss of a forward rail's endpoint, fought by typing. The native world keeps running
 * through the fight, so the boss object is the game's own: its art, animation scripts, attacks,
 * child objects, palette hit flash, hit sound, invulnerability window, hit count, explosions and
 * escape all come from its native routine. The typing layer decides only Sonic's side:
 *
 * <ul>
 * <li>a typed word (weak point, talk-back or quiz) sends Sonic's homing strike at the boss's live
 * attackable touch box; on arrival the course arms one {@link CourseControl#directAttack()} row,
 * so the hit (or a miss, while the boss is invulnerable) is the native touch response's;</li>
 * <li>a hazard or the boss body closing on Sonic's spot raises a dodge word; typed, Sonic hops
 * clear until it passes, otherwise its contact costs the mod's rings (Sonic is held, so native
 * contact never hurts him).</li>
 * </ul>
 *
 * <p>Words, dodge ranges and durations are typing-design values, not ROM timers. Hit pips show the
 * boss's own remaining hits ({@link CourseControl#bosses()}).
 */
final class GenuineBoss implements BossFight {
    /** Rows before the first word, while the boss makes its native entrance. */
    static final int ENTRY_ROWS = 90;
    /** Most rows to wait for the stock boss to report itself before the fight starts anyway. */
    static final int ARRIVAL_LIMIT = 900;
    /** Rows between a closed word and the next. */
    static final int RECOVER_ROWS = 24;
    /** A threat this close to Sonic's box (pixels, horizontally) raises a dodge word. */
    static final int DODGE_RANGE_X = 72;
    static final int DODGE_RANGE_Y = 40;
    /** Rows after a counted hit in which further contact does not count again. */
    static final int GRACE_ROWS = 120;
    /** Longest a typed evasion holds Sonic clear of a hazard. */
    static final int EVADE_HOLD_ROWS = 150;
    /** Rows a beaten boss's native defeat presentation may run before the tally starts anyway. */
    static final int DEFEAT_LIMIT = 900;
    /** Sonic's ROM touch half-width (TouchResponse: x_pos - 8, width $10). */
    static final int SONIC_HALF_WIDTH = 8;

    /** Dodge words, space separated (static state must be a literal constant). */
    private static final String DODGE_WORDS = "duck hop jump leap dash clear vault evade skip bound spring swerve";

    private final Boss.Style style;
    private final Course course;
    private int row;
    private int stateRow;
    private boolean started;
    private boolean introduced;

    private int bossSlot = -1;
    private int hitCount;
    private int lastRemaining = -1;
    private int bossX;
    private int bossY;
    private boolean bossSeen;
    /** The primary boss as its routine reported it this row (null before it appears). */
    private CourseControl.BossState primary;

    private List<CourseControl.TouchBox> boxes = List.of();
    private CourseControl.TouchBox aim;

    private int wordId = -1;
    private int[] answerIds = new int[0];
    private int correctId = -1;
    private String question = "";
    private int windowRows;

    private int dodgeId = -1;
    private java.util.Map<Integer, Integer> lastGaps = new java.util.HashMap<>();
    /** Rows the dodge word has stayed open without a closing threat. */
    private int openRows;
    /** Rows a dodge word stays open after its threat stops closing in. */
    static final int DODGE_LINGER_ROWS = 30;
    private CourseControl.TouchBox threat;
    private int graceRows;

    private boolean strikePending;
    private int strikeRow = -1;
    private int strikeRemaining;

    private boolean beaten;
    private int defeatRows;

    /** Walk-in state: walking right until the camera stops at the arena wall, then coasting. */
    private enum Entrance { WALK, COAST, DONE }
    private Entrance entrance = Entrance.WALK;
    private int entranceRows;
    private int lastCameraX = Integer.MIN_VALUE;
    private int cameraStillRows;
    /** Stock bosses still to come in this act after the current one (DEZ: Mecha Sonic, then the robot). */
    private int bossesAfter;
    /** Bosses already beaten in this act's chain (their slots are not the next primary). */
    private final java.util.Set<Integer> beatenSlots = new java.util.HashSet<>();

    /** Rows of held right before the walk-in gives up. */
    static final int WALK_LIMIT = 900;
    /** Rows the camera must stand still while Sonic walks for the arena wall to count as reached. */
    static final int WALL_ROWS = 8;
    /** A live boss this close ahead of Sonic ends the walk-in before he reaches it. */
    static final int WALK_STOP_DISTANCE = 112;
    /** Most rows Sonic coasts to a stop after letting go of right. */
    static final int COAST_LIMIT = 90;

    GenuineBoss(Course course) {
        this.course = course;
        var intent = course.intent();
        style = switch (Math.floorMod(intent.zone() * 7 + intent.act(), 3)) {
            case 0 -> Boss.Style.WEAK_POINT;
            case 1 -> Boss.Style.TALK_BACK;
            default -> Boss.Style.QUIZ;
        };
        // LevEvents_DEZ_Routine1..4 (s2.asm:21698-21742): Silver Sonic (ObjAF) guards the first
        // room; once he is beaten the walls open on to the Death Egg Robot's $680 arena.
        bossesAfter = intent.game().equals("s2") && intent.zone() == 10 ? 1 : 0;
    }

    // ---- BossFight --------------------------------------------------------------------------

    @Override public boolean defeated() {
        if (!beaten || bossesAfter > 0 || course.homing().busy()) return false;
        if (defeatRows > DEFEAT_LIMIT) return true;
        return defeatRows > 60 && !defeatPlaying();
    }

    @Override public boolean owns(int target) {
        if (target == dodgeId || target == wordId) return true;
        for (int id : answerIds) if (id == target) return true;
        return false;
    }

    @Override public int correctTarget() { return dodgeId >= 0 ? dodgeId : correctId >= 0 ? correctId : wordId; }

    @Override public int[] openTargets() {
        List<Integer> out = new ArrayList<>();
        if (dodgeId >= 0) out.add(dodgeId);
        if (wordId >= 0) out.add(wordId);
        for (int id : answerIds) out.add(id);
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    @Override public String question() { return question; }
    @Override public int windowRows() { return windowRows; }
    @Override public int hitCount() { return Math.min(hitCount, 16); }
    @Override public int hits() { return lastRemaining < 0 ? 0 : Math.max(0, Math.min(hitCount, 16) - Math.min(lastRemaining, 16)); }

    @Override public int targetX(int target, int ordinal, int total) {
        if (target == dodgeId && threat != null) return clampX(threat.x());
        if (answerIds.length > 1) return camX + camW * (ordinal + 1) / (total + 1);
        return clampX(aim != null ? aim.x() : bossX);
    }

    @Override public int targetBottom(int target, int ordinal, int total) {
        int cy = camY;
        int top;
        if (target == dodgeId && threat != null) top = threat.y() - threat.heightRadius();
        else if (answerIds.length > 1) return cy + 120;
        else top = aim != null ? aim.y() - aim.heightRadius() : bossY - 24;
        return Math.max(cy + 80, Math.min(cy + 190, top - 10));
    }

    private int clampX(int x) {
        return Math.max(camX + 40, Math.min(camX + camW - 40, x));
    }

    /** The view as of the last fight row: the HUD reads prompt anchors outside the frame. */
    private int camX;
    private int camY;
    private int camW = 320;
    private int camH = 224;

    // ---- per row -------------------------------------------------------------------------------

    @Override public void advance(Course course, Encounter encounter) {
        row++;
        stateRow++;
        if (graceRows > 0) graceRows--;
        CourseControl control = course.activeCourse();
        var camera = course.camera();
        camX = camera.getX();
        camY = camera.getY();
        camW = camera.getWidth();
        camH = camera.getHeight();
        boxes = control.touchBoxes();
        observeBoss(control);
        aim = beaten ? null : strikeAim(primary, boxes, camX, camY, camW, camH, course.anchorX(), course.anchorY());
        if (entrance != Entrance.DONE) {
            walkIn(course, camera.getX());
            return;
        }
        if (beaten) {
            defeatRows++;
            if (bossesAfter > 0 && defeatRows > 60 && !defeatPlaying() && !course.homing().busy()) nextBoss();
            return;
        }
        if (!started) {
            if (bossSeen && !introduced) introduce(course);
            if ((bossSeen && stateRow >= ENTRY_ROWS) || stateRow >= ARRIVAL_LIMIT) {
                started = true;
                stateRow = RECOVER_ROWS;
            }
            faceBoss(course);
            return;
        }
        faceBoss(course);
        watchStrike(course);
        watchThreats(course);
        if (wordId < 0 && answerIds.length == 0 && !strikePending && !course.homing().busy()
                && stateRow >= RECOVER_ROWS) {
            openWindow(course);
        } else if (windowRows > 0 && --windowRows == 0) {
            closeWords(course);
            stateRow = 0;
        }
        if (strikePending && aim != null && !course.homing().busy()) launchStrike(course);
    }

    /** The primary boss: the first live one reporting hits; its count is the highest it showed. */
    private void observeBoss(CourseControl control) {
        CourseControl.BossState primary = null;
        for (var boss : control.bosses()) {
            if (beatenSlots.contains(boss.slot()) && boss.slot() != bossSlot) continue;
            if (boss.slot() == bossSlot) { primary = boss; break; }
            if (primary == null && !boss.defeated()) primary = boss;
        }
        this.primary = primary;
        if (primary == null) {
            if (bossSeen && !beaten && lastRemaining == 0) beat(course);
            return;
        }
        bossSeen = true;
        bossSlot = primary.slot();
        bossX = primary.x();
        bossY = primary.y();
        int remaining = Math.max(0, primary.hitsRemaining() & 0xFF);
        if (primary.defeated()) remaining = 0;
        if (remaining > hitCount && !primary.defeated() && remaining < 0x40) hitCount = remaining;
        if (lastRemaining >= 0 && remaining < lastRemaining && started) landed(course, lastRemaining - remaining);
        lastRemaining = remaining;
        if (primary.defeated() && !beaten) beat(course);
    }

    private boolean defeatPlaying() {
        for (var boss : course.activeCourse().bosses()) {
            if (boss.slot() == bossSlot) return boss.defeatPlaying();
        }
        return false;
    }

    /** Highest above Sonic's spot a boss body without a touch box may be and still be struck (a jump's reach). */
    static final int BODY_REACH_UP = 112;
    /** Lowest below Sonic's spot such a body may be (he strikes from the floor, not through it). */
    static final int BODY_REACH_DOWN = 16;
    /** A body strike arrives this far from the body's centre, on Sonic's side, so it meets its flank. */
    static final int BODY_FLANK = 24;
    /** Half-extent a body struck without a touch box must keep inside the view. */
    static final int BODY_HALF = 32;
    /** A target must sit this far inside every edge of the view: no leaps at a boss off screen. */
    static final int VIEW_MARGIN = 8;

    /**
     * Where Sonic's strike may go this row, or null while the boss cannot be struck. The boss's own
     * routine decides first: while it reports no attack window ({@link CourseControl.BossState#attackReady()},
     * false through its post-hit flash, entry, escape and any collision-off phase) a completed word
     * waits. The target must then be inside the view: the nearest live boss touch box, or, for a
     * boss struck through its solid body (no boss touch box at all), its flank within a jump.
     */
    static CourseControl.TouchBox strikeAim(CourseControl.BossState boss, List<CourseControl.TouchBox> boxes,
            int camX, int camY, int camW, int camH, int anchorX, int anchorY) {
        if (boss == null || boss.defeated() || !boss.attackReady()) return null;
        CourseControl.TouchBox best = null;
        boolean anyBossBox = false;
        for (var box : boxes) {
            if (box.role() != CourseControl.TouchRole.BOSS) continue;
            anyBossBox = true;
            if (!inView(box.x(), box.y(), box.widthRadius(), box.heightRadius(), camX, camY, camW, camH)) continue;
            if (best == null || Math.abs(box.x() - anchorX) + Math.abs(box.y() - anchorY)
                    < Math.abs(best.x() - anchorX) + Math.abs(best.y() - anchorY)) best = box;
        }
        if (best != null || anyBossBox) return best;
        // A boss struck through its solid body (S1 Final Zone's Eggman, BossFinal_Eggman_Crush)
        // shows no touch box: aim at its flank while it is in view and within a jump of his spot.
        int rise = anchorY - boss.y();
        if (rise > BODY_REACH_UP || rise < -BODY_REACH_DOWN
                || !inView(boss.x(), boss.y(), BODY_HALF, BODY_HALF, camX, camY, camW, camH)) return null;
        return new CourseControl.TouchBox(boss.slot(), CourseControl.TouchRole.BOSS,
                flankX(boss.x(), anchorX), boss.y(), 16, 16);
    }

    static boolean inView(int x, int y, int halfW, int halfH, int camX, int camY, int camW, int camH) {
        return x - halfW >= camX + VIEW_MARGIN && x + halfW <= camX + camW - VIEW_MARGIN
                && y - halfH >= camY + VIEW_MARGIN && y + halfH <= camY + camH - VIEW_MARGIN;
    }

    static int flankX(int bodyX, int anchorX) {
        return bodyX + (anchorX >= bodyX ? BODY_FLANK : -BODY_FLANK);
    }

    private int bodyFlankX() {
        return flankX(bossX, course.anchorX());
    }

    /** True while {@link #aim} is a boss body struck through its solid contact rather than a touch box. */
    private boolean aimBody() {
        return aim != null && primary != null && aim.slot() == primary.slot() && aim.widthRadius() == 16
                && boxes.stream().noneMatch(b -> b.role() == CourseControl.TouchRole.BOSS);
    }

    private void introduce(Course course) {
        introduced = true;
        course.say(switch (style) {
            case QUIZ -> VoiceLine.ROBOTNIK_INTRO_QUIZ;
            case TALK_BACK -> VoiceLine.ROBOTNIK_TALK_BACK;
            case WEAK_POINT -> new VoiceLine[] {VoiceLine.ROBOTNIK_INTRO_A, VoiceLine.ROBOTNIK_INTRO_B,
                    VoiceLine.ROBOTNIK_INTRO_C}[course.random().nextInt(3)];
        });
    }

    /**
     * Walks Sonic into the stock arena on native input: right until the camera stops at the
     * arena wall (or a live boss is close ahead), then he lets go and coasts to a stop, and the
     * course holds him there for the fight.
     */
    private void walkIn(Course course, int cameraX) {
        entranceRows++;
        cameraStillRows = cameraX == lastCameraX ? cameraStillRows + 1 : 0;
        lastCameraX = cameraX;
        var player = course.activeCourse().playerState();
        if (entrance == Entrance.WALK) {
            boolean bossAhead = false;
            for (var box : boxes) {
                if (box.x() > player.x() && box.x() - box.widthRadius() - player.x() < WALK_STOP_DISTANCE) bossAhead = true;
            }
            // The camera stands still while he runs on past the middle of the view: the arena wall.
            boolean wall = cameraStillRows >= WALL_ROWS && player.groundSpeed() > 0
                    && player.x() - cameraX > camW / 2 + 16;
            if (wall || bossAhead || entranceRows > WALK_LIMIT) {
                entrance = Entrance.COAST;
                entranceRows = 0;
                course.walk(Course.Walk.COAST);
            } else {
                course.walk(Course.Walk.RIGHT);
            }
            return;
        }
        if ((!player.airborne() && player.groundSpeed() == 0) || entranceRows > COAST_LIMIT) {
            entrance = Entrance.DONE;
            course.walk(Course.Walk.HELD);
            stateRow = 0;
        }
    }

    /** The act's next stock boss: walk on into its arena and fight it afresh. */
    private void nextBoss() {
        bossesAfter--;
        beatenSlots.add(bossSlot);
        bossSlot = -1;
        hitCount = 0;
        lastRemaining = -1;
        bossSeen = false;
        beaten = false;
        started = false;
        introduced = true;
        defeatRows = 0;
        threat = null;
        entrance = Entrance.WALK;
        entranceRows = 0;
        cameraStillRows = 0;
        lastCameraX = Integer.MIN_VALUE;
        stateRow = 0;
    }

    private void faceBoss(Course course) {
        if (!bossSeen) return;
        int x = aim != null ? aim.x() : bossX;
        course.homing().face(course.camera(), x < course.anchorX() ? Direction.LEFT : Direction.RIGHT);
    }

    // ---- dodges -------------------------------------------------------------------------------

    /** Sonic's touch box half-height at his stand spot (ROM: y_radius - 3). */
    private int sonicHalfHeight() {
        return Math.max(1, course.activeCourse().playerState().radius() - 3);
    }

    private boolean overlaps(CourseControl.TouchBox box, int margin) {
        int sx = course.anchorX(), sy = course.anchorY();
        return Math.abs(box.x() - sx) < box.widthRadius() + SONIC_HALF_WIDTH + margin
                && Math.abs(box.y() - sy) < box.heightRadius() + sonicHalfHeight() + margin;
    }

    private void watchThreats(Course course) {
        var homing = course.homing();
        boolean striking = homing.busy() && !homing.evading();
        CourseControl.TouchBox closest = null;
        int closestGap = Integer.MAX_VALUE;
        int sx = course.anchorX(), sy = course.anchorY();
        java.util.Map<Integer, Integer> gaps = new java.util.HashMap<>();
        CourseControl.TouchBox touching = null;
        for (var box : boxes) {
            int gapX = Math.abs(box.x() - sx) - box.widthRadius() - SONIC_HALF_WIDTH;
            int gapY = Math.abs(box.y() - sy) - box.heightRadius() - sonicHalfHeight();
            if (gapY > DODGE_RANGE_Y || gapX > DODGE_RANGE_X) continue;
            int gap = Math.max(gapX, 0) + Math.max(gapY, 0);
            if (gap == 0) touching = box;
            gaps.merge(box.slot(), gap, Math::min);
            // Only a threat that is closing on his spot (or already on it) asks for a dodge.
            Integer before = lastGaps.get(box.slot());
            boolean closing = gap == 0 || (before != null && gap < before);
            if (closing && gap < closestGap) { closestGap = gap; closest = box; }
        }
        lastGaps = gaps;
        if (closest == null && touching != null) closest = touching;
        if (closest != null) openRows = 0; else if (dodgeId >= 0 && ++openRows < DODGE_LINGER_ROWS) {
            return;
        }
        if (closest != null) threat = closest;
        // Contact on Sonic's spot, while he is neither hopping clear nor away on a strike.
        if (!homing.busy() && graceRows == 0 && closest != null && overlaps(closest, 0)) {
            graceRows = GRACE_ROWS;
            removeDodge(course);
            course.hitSonic();
            return;
        }
        if (dodgeId < 0 && closest != null && !striking && !homing.evading()) {
            String[] words = DODGE_WORDS.split(" ");
            String word = words[course.random().nextInt(words.length)];
            dodgeId = course.field().add(Prompt.of(word, course.intent().capitals(), false), 60);
        } else if (dodgeId >= 0 && closest == null) {
            removeDodge(course);
        }
    }

    private void removeDodge(Course course) {
        if (dodgeId >= 0) course.field().remove(dodgeId);
        dodgeId = -1;
    }

    private void evade(Course course) {
        CourseControl.TouchBox from = threat;
        if (from == null) return;
        int sx = course.anchorX(), sy = course.anchorY();
        int half = sonicHalfHeight();
        int dx;
        int rise;
        if (from.y() + from.heightRadius() < sy - half) {
            // From above (a dropped bomb, a falling plasma ball, a landing robot): step aside.
            int away = from.x() < sx ? 1 : -1;
            dx = away * (from.widthRadius() + SONIC_HALF_WIDTH + 24);
            int dest = Math.max(camX + 24, Math.min(camX + camW - 24, sx + dx));
            if (Math.abs(dest - sx) < 16) dest = sx - away * (from.widthRadius() + SONIC_HALF_WIDTH + 24);
            dx = dest - sx;
            rise = 24;
        } else {
            // Along the floor or at his height: hop over it and stay clear until it has passed.
            dx = 0;
            rise = Math.max(40, Math.min(112, (sy + half) - (from.y() - from.heightRadius()) + 12));
        }
        final int slot = from.slot();
        course.homing().evade(new Homing.Evade(dx, rise, () -> stillOver(slot), EVADE_HOLD_ROWS));
    }

    /** True while a box of the evaded object is still over (or closing on) Sonic's spot. */
    private boolean stillOver(int slot) {
        int sx = course.anchorX();
        for (var box : boxes) {
            if (box.slot() != slot) continue;
            if (Math.abs(box.x() - sx) < box.widthRadius() + SONIC_HALF_WIDTH + 12) return true;
        }
        return false;
    }

    // ---- strikes ------------------------------------------------------------------------------

    private void launchStrike(Course course) {
        strikePending = false;
        final int[] last = {aim.x(), aim.y()};
        final boolean body = aimBody();
        course.homing().strike(() -> {
            if (body) {
                // Follow the body itself: it moves with its cylinder and shows no touch box.
                int rise = course.anchorY() - bossY;
                if (!beaten && bossSeen && rise <= BODY_REACH_UP && rise >= -BODY_REACH_DOWN) {
                    last[0] = bodyFlankX();
                    last[1] = bossY;
                }
                return last[0];
            }
            var now = nearestTo(last[0], last[1]);
            if (now != null) { last[0] = now.x(); last[1] = now.y(); }
            return last[0];
        }, () -> last[1], () -> {
            // Arrival: this row's native touch pass resolves the attack (or the miss) itself.
            course.activeCourse().directAttack();
            strikeRow = row;
            strikeRemaining = lastRemaining;
        });
    }

    private CourseControl.TouchBox nearestTo(int x, int y) {
        CourseControl.TouchBox best = null;
        for (var box : boxes) {
            if (box.role() != CourseControl.TouchRole.BOSS) continue;
            if (best == null || Math.abs(box.x() - x) + Math.abs(box.y() - y)
                    < Math.abs(best.x() - x) + Math.abs(best.y() - y)) best = box;
        }
        return best;
    }

    /** A strike that found the boss invulnerable (or gone) lands nothing: Robotnik laughs. */
    private void watchStrike(Course course) {
        if (strikeRow < 0 || row - strikeRow < 3) return;
        if (lastRemaining >= strikeRemaining && !beaten) course.say(VoiceLine.ROBOTNIK_LAUGH);
        strikeRow = -1;
    }

    /** The boss's own hit count fell: one of its hits (its flash and sound are its own). */
    private void landed(Course course, int count) {
        strikeRow = -1;
        course.card().add(1000 * count);
        if (style == Boss.Style.QUIZ) course.say(VoiceLine.ROBOTNIK_QUIZ_RIGHT);
        else course.say(new VoiceLine[] {VoiceLine.ROBOTNIK_HURT_A, VoiceLine.ROBOTNIK_HURT_B,
                VoiceLine.ROBOTNIK_HURT_C, VoiceLine.ROBOTNIK_HURT_D}[course.random().nextInt(4)]);
        stateRow = 0;
    }

    private void beat(Course course) {
        beaten = true;
        defeatRows = 0;
        lastRemaining = 0;
        closeWords(course);
        removeDodge(course);
        course.say(VoiceLine.ANNOUNCER_BOSS_DEFEATED);
        course.say(new VoiceLine[] {VoiceLine.ROBOTNIK_DEFEAT_A, VoiceLine.ROBOTNIK_DEFEAT_B,
                VoiceLine.ROBOTNIK_DEFEAT_C}[course.random().nextInt(3)]);
        course.hud().banner("BOSS DEFEATED!", 0xFFFFD000);
    }

    // ---- words --------------------------------------------------------------------------------

    private void openWindow(Course course) {
        var intent = course.intent();
        var field = course.field();
        var lexicon = course.assets().lexicon();
        int baseRows = (int) (480 / intent.difficulty().speed);
        question = "";
        switch (style) {
            case WEAK_POINT -> {
                String phrase = course.picker().pick(List.of("phrases"), 8, 26, lead -> true);
                wordId = field.add(Prompt.of(phrase == null ? "spin attack" : phrase, intent.capitals(),
                        intent.punctuation()), baseRows);
                windowRows = baseRows;
            }
            case TALK_BACK -> {
                var taunts = lexicon.taunts().stream()
                        .filter(t -> t.tag().equals("any") || t.tag().equals(intent.game())).toList();
                var voiced = taunts.stream().filter(t -> VoiceLine.taunt(t.text()) != null).toList();
                var pool = !voiced.isEmpty() && course.random().nextInt(4) != 0 ? voiced : taunts;
                String text = pool.isEmpty() ? "You will never win, hedgehog!"
                        : pool.get(course.random().nextInt(pool.size())).text();
                course.say(VoiceLine.taunt(text));
                question = text;
                wordId = field.add(Prompt.of(Boss.echo(text), intent.capitals(), intent.punctuation()), baseRows);
                windowRows = baseRows;
            }
            case QUIZ -> {
                var questions = lexicon.trivia().stream()
                        .filter(t -> t.game().equals("any") || t.game().equals(intent.game())).toList();
                if (questions.isEmpty()) {
                    wordId = field.add(Prompt.of("chaos emerald", intent.capitals(), intent.punctuation()), baseRows);
                    windowRows = baseRows;
                    return;
                }
                var q = questions.get(course.random().nextInt(questions.size()));
                question = q.question();
                String[] answers = {q.correct(), q.wrong1(), q.wrong2()};
                int shift = course.random().nextInt(3);
                answerIds = new int[3];
                for (int i = 0; i < 3; i++) {
                    String answer = answers[(i + shift) % 3];
                    answerIds[i] = field.add(Prompt.of(answer, intent.capitals(), intent.punctuation()), baseRows * 2);
                    if (answer.equals(q.correct())) correctId = answerIds[i];
                }
                windowRows = baseRows * 2;
            }
        }
    }

    private void closeWords(Course course) {
        var field = course.field();
        if (wordId >= 0) field.remove(wordId);
        for (int id : answerIds) field.remove(id);
        wordId = -1;
        answerIds = new int[0];
        correctId = -1;
        question = "";
        windowRows = 0;
    }

    @Override public void onKey(Course course, TypingField.Event event) { }

    @Override public void onComplete(Course course, Encounter encounter, int target) {
        if (target == dodgeId) {
            dodgeId = -1;
            if (!course.homing().busy()) evade(course);
            return;
        }
        boolean right = target == wordId || target == correctId;
        closeWords(course);
        stateRow = 0;
        if (!right) {
            if (style == Boss.Style.QUIZ) course.say(VoiceLine.ROBOTNIK_QUIZ_WRONG);
            return;
        }
        strikePending = true;
        if (aim != null && !course.homing().busy()) launchStrike(course);
    }
}

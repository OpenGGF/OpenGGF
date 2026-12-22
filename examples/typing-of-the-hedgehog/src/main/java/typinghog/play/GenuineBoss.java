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
 * <li>a hazard or the boss body closing on Sonic's spot raises a dodge word; typed, Sonic runs
 * away from it on native input, toward open arena and never past the boss, and stops once it is
 * clear (only with no room left does he jump in place, landing where he took off). Otherwise its
 * contact costs the mod's rings (Sonic is held, so native contact never hurts him). One dodge per
 * boss attack: after an evade no dodge word opens until the boss's own routine starts its next
 * attack ({@link CourseControl.BossState#attackCycle()}).</li>
 * <li>while the Death Egg Robot is above the view, the dodge word is its jet-stomp escape:
 * Sonic charges a native spindash and rolls out from under the drop, the one attack he may
 * escape to the boss's far side. A constant-velocity hazard falling near him sends him to the
 * spot farthest from every predicted landing.</li>
 * <li>between attacks Sonic walks back to his fight spot, re-picked each attack cycle from the
 * boss's position so he has retreat room on both sides.</li>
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
    /**
     * A threat closing within this of Sonic's box (pixels, horizontally) raises a dodge word: far
     * enough out that a typed word still leaves him time to run before it arrives.
     */
    static final int DODGE_RANGE_X = 112;
    static final int DODGE_RANGE_Y = 40;
    /**
     * A threat further out than {@link #DODGE_RANGE_X} still raises the dodge word once, at its
     * closing speed, it would reach him within this many rows: a fast charge (the EHZ drill car)
     * gives the typist as long as a slow walk does.
     */
    static final int DODGE_LEAD_ROWS = 110;
    /** Rows after a counted hit in which further contact does not count again. */
    static final int GRACE_ROWS = 120;
    /** Longest a typed evasion holds Sonic clear of a hazard. */
    static final int EVADE_HOLD_ROWS = 150;
    /** Rows a beaten boss's native defeat presentation may run before the tally starts anyway. */
    static final int DEFEAT_LIMIT = 900;
    /** Sonic's ROM touch half-width (TouchResponse: x_pos - 8, width $10). */
    static final int SONIC_HALF_WIDTH = 8;

    /**
     * Dodge words, space separated (static state must be a literal constant): the shortest that
     * read as a move, because a stock boss's attack gives a second or less from its first sign.
     */
    private static final String DODGE_WORDS = "run hop zip dip";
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
    /** The boss's centre y on the previous row: a boss falling on Sonic's spot. */
    private int lastBossY;
    /** A stomp escape has just ended: the walk back to a fight spot need not wait for the next attack. */
    private boolean returnAfterStomp;
    /** The boss has been seen inside the view since it arrived. */
    private boolean bossInView;
    /** The dodge word open now was raised by a boss leaving the view above (its stomp). */
    private boolean stompWord;
    /** Where the boss dropped from, for the roll out from under it. */
    private int dropX;
    /** The fight spot picked for the boss's current attack cycle ({@link #NO_SPOT} until picked). */
    private int spotX = NO_SPOT;
    private int spotCycle;
    private static final int NO_SPOT = Integer.MIN_VALUE;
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
    /** The boss attack cycle the open dodge word answers; it stays up until that attack ends. */
    private int dodgeCycle = -1;
    private java.util.Map<Integer, Integer> lastGaps = new java.util.HashMap<>();
    /** Each touch box's centre x on the previous row, by slot: how fast a threat is closing. */
    private java.util.Map<Integer, Integer> lastBoxX = new java.util.HashMap<>();
    private java.util.Map<Integer, Integer> boxX = new java.util.HashMap<>();
    /** Each touch box's centre two rows back, by slot: a hazard falling at a steady speed. */
    private java.util.Map<Integer, Integer> prevBoxX = new java.util.HashMap<>();
    private java.util.Map<Integer, Integer> prevBoxY = new java.util.HashMap<>();
    /** Each touch box's centre y on the previous row, by slot: a hazard coming down on him. */
    private java.util.Map<Integer, Integer> lastBoxY = new java.util.HashMap<>();
    private java.util.Map<Integer, Integer> boxY = new java.util.HashMap<>();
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
    private enum Entrance { WALK, BRAKE, COAST, DONE }
    private Entrance entrance = Entrance.WALK;

    /**
     * Sonic on native input between fight spots: running, braking, then coasting to a stop; or,
     * under a boss that has left the view above, crouched revving a spindash (CHARGE) until it
     * drops, then rolling out from under it (ROLL).
     */
    private enum Move { NONE, RUN, BRAKE, COAST, CHARGE, ROLL }
    private Move move = Move.NONE;
    private int moveDir;
    private int moveLimit;
    private int moveFrom;
    private int moveRows;
    /** The evaded threat's slot (or -1 for a walk back to the fight spot). */
    private int moveThreat = -1;
    /** A typed dodge word waiting for Sonic to finish a strike before he evades. */
    private boolean evadePending;
    private final DodgeLock dodgeLock = new DodgeLock();
    /** A typed jump waiting for its threat to arrive: the threat's slot (-1: none), rise and rows waited. */
    private int jumpSlot = -1;
    private int jumpRise;
    private int jumpWait;
    /** A typed jump leaves the ground when its threat is this many rows (at its closing speed) away. */
    static final int JUMP_LEAD_ROWS = 10;
    /** Rows a waiting jump's threat must keep moving away before the jump is called off. */
    static final int JUMP_AWAY_ROWS = 8;
    private int jumpAway;
    /** The move under way is a walk back to the fight spot: it gives way to an incoming attack. */
    private boolean walkingBack;
    /** A walk back gave way to an attack: its word may open while he stops. */
    private boolean walkAborted;
    /** A typed dodge watching falling hazards for the rest of the attack it answered. */
    private boolean landingWatch;
    private int landingCycle;
    /** The threat the last evade (or hit) answered, and rows it has since moved off from him. */
    private int evadedSlot = -1;
    private int evadedAway;
    /**
     * Columns (x) where the boss has been seen above or below Sonic's level, out of his way: it
     * comes down or up through them (Final Zone's crushing cylinders), so a spot keeps out from
     * under them.
     */
    private List<Integer> bossColumns = new ArrayList<>();
    /**
     * Furthest any touch box at Sonic's level has reached from the boss's centre (its arm, drill or
     * ball, plus the box's own half-width): the fight spot keeps out of it.
     */
    private int bossReach;

    /** Set when a jump takes off: once down he walks back to his fight spot without waiting. */
    private boolean returnAfterJump;
    /** False while a typed evade watches a threat that has not started toward him yet. */
    private boolean jumpDecided;
    /** Rows a watched threat must keep coming before its pace decides run or jump. */
    static final int WATCH_ROWS = 3;
    private int watchRows;
    private int watchClosing;
    /** Longest a typed jump waits for a threat that stops coming. */
    static final int JUMP_WAIT_LIMIT = 120;
    private int entranceRows;
    private int lastCameraX = Integer.MIN_VALUE;
    private int cameraStillRows;
    /** Stock bosses still to come in this act after the current one (DEZ: Mecha Sonic, then the robot). */
    private int bossesAfter;
    /** Bosses already beaten in this act's chain (their slots are not the next primary). */
    private final java.util.Set<Integer> beatenSlots = new java.util.HashSet<>();

    /** An evasive run or walk back keeps this far inside the view's edge. */
    static final int EDGE_MARGIN = 24;
    /** An evasive run needs at least this much room; with less, Sonic jumps in place. */
    static final int MIN_RUN_ROOM = 40;
    /** A run toward the boss's side of the arena stops this far short of the boss's centre. */
    static final int BOSS_CLEAR = 48;
    /** An evasive run goes at least this far before it may stop. */
    static final int RUN_MIN = 48;
    /** The run stops once the evaded threat is this far clear of Sonic's box, horizontally. */
    static final int RUN_CLEAR = 40;
    /**
     * A threat closing on him faster than this (pixels a row, horizontally) cannot be outrun from a
     * standing start (Sonic's ground acceleration is $C/256 px a frame per frame): he jumps instead.
     */
    static final int OUTRUN_SPEED = 2;
    /** The fight spot keeps this much arena behind Sonic to retreat into. */
    static final int RETREAT_ROOM = 112;
    /** The fight spot is never nearer the boss's centre than this. */
    static final int FIGHT_GAP = 88;
    /** Sonic walks back to his fight spot only when he is further from it than this. */
    static final int RETURN_SLACK = 24;
    /** Ground speed (1/256 px a frame) below which a brake lets go and he coasts to a stop. */
    static final int BRAKE_SPEED = 0x100;
    /** Most rows of a run, a brake and a coast. */
    static final int RUN_LIMIT = 150;
    static final int BRAKE_LIMIT = 30;

    /** Rows of held right before the walk-in gives up. */
    static final int WALK_LIMIT = 900;
    /** Rows the camera must stand still while Sonic walks for the arena wall to count as reached. */
    static final int WALL_ROWS = 8;
    /** A live boss this close ahead of Sonic ends the walk-in before he reaches it. */
    static final int WALK_STOP_DISTANCE = 112;
    /** Most rows Sonic coasts to a stop after letting go of right. */
    static final int COAST_LIMIT = 90;
    /** Rows of a spindash charge before it may be let go (turn, settle, crouch, first rev). */
    static final int CHARGE_READY_ROWS = 8;
    /** Last rev row of a charge; he then holds the crouch. */
    static final int CHARGE_REV_ROWS = 16;
    /** Most rows he holds a charge waiting for the boss to come down. */
    static final int CHARGE_LIMIT = 600;
    /** A boss falling at least this fast (pixels a row) within {@link #DROP_REACH} of him is dropping on him. */
    static final int DROP_SPEED = 4;
    static final int DROP_REACH = 48;
    /** Distance from the drop point at which the roll is clear of the landing boss. */
    static final int STOMP_CLEAR = 104;
    /** Most rows of the roll before he brakes. */
    static final int ROLL_LIMIT = 60;
    /** Scan step for the spot farthest from falling hazards' landing points. */
    static final int LANDING_STEP = 8;
    /** A boss centre more than this above Sonic (or {@link #BOSS_BELOW} below) is out of his way. */
    static final int BOSS_OVERHEAD = 160;
    static final int BOSS_BELOW = 64;
    /** A falling hazard landing at least this far from Sonic misses him. */
    static final int LANDING_CLEAR = 40;
    /** A spot keeps this far from a column the boss comes through (its body's half-width and Sonic's). */
    static final int COLUMN_CLEAR = 56;
    /** Rows a homing strike takes there and back: a charge arriving sooner waits it out first. */
    static final int STRIKE_ROWS = 40;
    /**
     * A box further than this from the boss's centre is not one of its limbs (the Death Egg
     * Robot's punch carries its arm about 270 pixels out).
     */
    static final int REACH_LIMIT = 288;
    /** Sonic's fight spot keeps this far beyond the boss's reach. */
    static final int REACH_MARGIN = 16;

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
        if (!beaten || bossesAfter > 0 || course.homing().busy() || move != Move.NONE || jumpSlot >= 0) return false;
        if (defeatRows > DEFEAT_LIMIT) return true;
        return defeatRows > 60 && !defeatPlaying();
    }

    @Override public boolean owns(int target) {
        if (target == dodgeId || target == wordId) return true;
        for (int id : answerIds) if (id == target) return true;
        return false;
    }

    @Override public int dodgeTarget() { return dodgeId; }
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
        prevBoxX = lastBoxX;
        prevBoxY = lastBoxY;
        lastBoxX = boxX;
        boxX = new java.util.HashMap<>();
        for (var box : boxes) boxX.merge(box.slot(), box.x(), (a, b) -> a);
        lastBoxY = boxY;
        boxY = new java.util.HashMap<>();
        for (var box : boxes) boxY.merge(box.slot(), box.y(), (a, b) -> a);
        observeBoss(control);
        trackReach(course.anchorY());
        aim = beaten ? null : strikeAim(primary, boxes, camX, camY, camW, camH, course.anchorX(), course.anchorY());
        if (entrance != Entrance.DONE) {
            walkIn(course, camera.getX());
            return;
        }
        if (move != Move.NONE) advanceMove(course);
        if (jumpSlot >= 0) awaitJump(course);
        if (evadePending) evadeWhenFree(course);
        if (landingWatch && (primary == null || primary.attackCycle() != landingCycle)) landingWatch = false;
        if (landingWatch && move == Move.NONE && !course.homing().busy() && jumpSlot < 0 && !dodgeLandings(course)) {
            // Nothing landing on him, but something at his level coming at him (the Death Egg
            // Robot's punch after a stomp lands): that is what the word answers.
            var coming = incoming(course.anchorX());
            if (coming != null) {
                Integer was = lastBoxX.get(coming.slot());
                int sx = course.anchorX();
                landingWatch = false;
                threat = coming;
                runOrJump(course, coming, was == null ? 0 : Math.abs(was - sx) - Math.abs(coming.x() - sx));
            }
        }
        if (primary != null) dodgeLock.observe(primary.attackCycle());
        if (beaten) {
            defeatRows++;
            if (bossesAfter > 0 && defeatRows > 60 && !defeatPlaying() && !course.homing().busy()
                    && move == Move.NONE) nextBoss();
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
        if (move == Move.NONE || walkAborted) watchThreats(course);
        if (move == Move.NONE) returnToFightSpot(course);
        if (wordId < 0 && answerIds.length == 0 && !strikePending && !course.homing().busy()
                && stateRow >= RECOVER_ROWS) {
            openWindow(course);
        } else if (windowRows > 0 && --windowRows == 0) {
            closeWords(course);
            stateRow = 0;
        }
        if (strikePending && aim != null && walkingBack && move == Move.RUN && jumpSlot < 0 && !course.homing().busy()) {
            // A strike ready to go takes over from a walk back: it carries him to the boss anyway.
            move = Move.NONE;
            walkingBack = false;
            course.walk(Course.Walk.HELD);
        }
        if (strikePending && aim != null && move == Move.NONE && jumpSlot < 0 && !course.homing().busy()
                && !chargeArriving()) launchStrike(course);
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
        lastBossY = bossSeen ? bossY : primary.y();
        bossY = primary.y();
        if (bossY >= camY && bossY < camY + camH) bossInView = true;
        int remaining = Math.max(0, primary.hitsRemaining() & 0xFF);
        if (primary.defeated()) remaining = 0;
        if (remaining > hitCount && !primary.defeated() && remaining < 0x40) hitCount = remaining;
        if (lastRemaining >= 0 && remaining < lastRemaining && started) landed(course, lastRemaining - remaining);
        lastRemaining = remaining;
        if (primary.defeated() && !beaten) beat(course);
    }

    /** Widens {@link #bossReach} by this row's boxes at Sonic's level near the boss. */
    private void trackReach(int sy) {
        if (!bossSeen) return;
        if (!bossInWay(sy) && !beaten && bossX >= camX && bossX < camX + camW) {
            boolean known = false;
            for (int c : bossColumns) if (Math.abs(c - bossX) <= LANDING_STEP) known = true;
            if (!known) bossColumns.add(bossX);
        }
        if (!bossInWay(sy)) return;
        for (var box : boxes) {
            if (Math.abs(box.y() - sy) > box.heightRadius() + DODGE_RANGE_Y) continue;
            int r = Math.abs(box.x() - bossX) + box.widthRadius();
            if (r <= REACH_LIMIT) bossReach = Math.max(bossReach, r);
        }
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
            // A boss already standing in its arena with its collision still off (the Death Egg
            // Robot while Eggman boards it) shows no box yet: he stops short of its body too, so
            // the fight starts on his own side of it rather than behind it.
            if (primary != null && !primary.defeated() && primary.x() > player.x()
                    && primary.x() - player.x() < WALK_STOP_DISTANCE + BODY_HALF) bossAhead = true;
            // The camera stands still while he runs on past the middle of the view: the arena wall.
            boolean wall = cameraStillRows >= WALL_ROWS && player.groundSpeed() > 0
                    && player.x() - cameraX > camW / 2 + 16;
            if (bossAhead) {
                // Stopping short of a boss: brake (hold left) rather than coast on into it.
                entrance = Entrance.BRAKE;
                entranceRows = 0;
                course.walk(Course.Walk.LEFT);
            } else if (wall || entranceRows > WALK_LIMIT) {
                entrance = Entrance.COAST;
                entranceRows = 0;
                course.walk(Course.Walk.COAST);
            } else {
                course.walk(Course.Walk.RIGHT);
            }
            return;
        }
        if (entrance == Entrance.BRAKE) {
            if (player.groundSpeed() > BRAKE_SPEED && entranceRows < BRAKE_LIMIT) {
                course.walk(Course.Walk.LEFT);
                return;
            }
            entrance = Entrance.COAST;
            entranceRows = 0;
            course.walk(Course.Walk.COAST);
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
        bossInView = false;
        spotX = NO_SPOT;
        bossReach = 0;
        bossColumns = new ArrayList<>();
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
        // On native control (a run, a charge or a roll) the pad sets his facing.
        if (move != Move.NONE) return;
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
        // A boss that has flown out of the view above (the Death Egg Robot's jet jump) is coming
        // down on him: raise the dodge word while it is still up there.
        if (aloft()) {
            if (dodgeId < 0 && !striking && !homing.evading() && jumpSlot < 0 && !evadePending && dodgeLock.mayOpen()) {
                openDodge(course);
                stompWord = true;
            }
            return;
        }
        CourseControl.TouchBox closest = null;
        int closestGap = Integer.MAX_VALUE;
        boolean evadedMovedOff = false, evadedComing = false;
        int sx = course.anchorX(), sy = course.anchorY();
        java.util.Map<Integer, Integer> gaps = new java.util.HashMap<>();
        CourseControl.TouchBox touching = null;
        for (var box : boxes) {
            int gapX = Math.abs(box.x() - sx) - box.widthRadius() - SONIC_HALF_WIDTH;
            int gapY = Math.abs(box.y() - sy) - box.heightRadius() - sonicHalfHeight();
            Integer seen = lastBoxX.get(box.slot());
            int closingX = seen == null ? 0 : Math.abs(seen - sx) - Math.abs(box.x() - sx);
            boolean soon = closingX > 0 && gapX <= closingX * DODGE_LEAD_ROWS;
            // A hazard coming down on him from above (Final Zone's plasma, Green Hill's swinging
            // ball) counts by its time to reach his height too, so the word opens while there is
            // time to type it.
            // A box moving off from beside him (Green Hill's ball swinging back up) is no threat.
            if (box.slot() == evadedSlot && closingX < 0) evadedMovedOff = true;
            if (box.slot() == evadedSlot && closingX > 0) evadedComing = true;
            if (!dodgeLock.mayOpen() && freshAttack(evadedAway, gapY, closingX)) {
                // The attack he evaded has drawn back and another comes at him (the Death Egg
                // Robot's second arm, Silver Sonic dashing back): it gets its own word.
                dodgeLock.release();
                evadedSlot = -1;
            }
            Integer seenY = lastBoxY.get(box.slot());
            int closingY = seenY == null ? 0 : box.y() - seenY;
            if (movingOff(gapX, closingX, gapY, box.y() < sy, closingY)) continue;
            boolean descending = box.role() == CourseControl.TouchRole.HAZARD && box.y() < sy
                    && closingY > 0 && gapY <= closingY * DODGE_LEAD_ROWS
                    && fallsNear(sx, box.x(), box.widthRadius(), seen == null ? 0 : box.x() - seen, sy - box.y(), closingY);
            if ((gapY > DODGE_RANGE_Y && !descending) || (gapX > DODGE_RANGE_X && !soon)) continue;
            int gap = Math.max(gapX, 0) + Math.max(gapY, 0);
            if (gap == 0) touching = box;
            gaps.merge(box.slot(), gap, Math::min);
            // Only a threat that is closing on his spot (or already on it) asks for a dodge.
            Integer before = lastGaps.get(box.slot());
            boolean closing = gap == 0 || (before != null && gap < before);
            if (closing && gap < closestGap) { closestGap = gap; closest = box; }
        }
        lastGaps = gaps;
        // Rows it has drawn back; at rest it keeps them, coming again it starts over.
        if (evadedMovedOff) evadedAway++; else if (evadedComing) evadedAway = 0;
        if (closest == null && touching != null) closest = touching;
        if (closest != null) openRows = 0; else if (dodgeId >= 0 && ++openRows < DODGE_LINGER_ROWS) {
            return;
        }
        if (closest != null) threat = closest;
        // Contact on Sonic's spot, while he is neither hopping clear nor away on a strike.
        if (!homing.busy() && graceRows == 0 && closest != null && overlaps(closest, 0)) {
            graceRows = GRACE_ROWS;
            removeDodge(course);
            // The hit answers this attack: no second dodge word until the boss's next one.
            if (primary != null) dodgeLock.evaded(primary.attackCycle());
            evadedSlot = closest.slot();
            evadedAway = 0;
            course.hitSonic();
            // Struck, he gets out from under it (a boss standing on his spot would strike again):
            // away from what hit him, never past the boss.
            jumpSlot = -1;
            int limit = evadeLimit(sx, closest.x(), bossInWay(sy) ? bossX : closest.x(), camX, camW);
            Integer was = lastBoxX.get(closest.slot());
            int travel = was == null ? 0 : closest.x() - was;
            // A charge passing through him (Silver Sonic's dash) carries on the way he would run:
            // running ahead of it would end pinned where it stops, so he lets it pass.
            if (limit != sx && !escapeAhead(Integer.signum(limit - sx), travel)) {
                startMove(course, Integer.signum(limit - sx), limit, closest.slot());
            }
            return;
        }
        // One dodge at a time: none while a typed jump is still waiting for its threat.
        if (dodgeId < 0 && closest != null && !striking && !homing.evading() && jumpSlot < 0 && !evadePending
                && dodgeLock.mayOpen()) {
            openDodge(course);
        } else if (dodgeId >= 0 && closest == null
                && (primary == null || primary.attackCycle() != dodgeCycle)) {
            // A threat drifting out of range mid-attack (Final Zone's plasma volley regrouping)
            // keeps its word: swapping it for a fresh one would make the player start over.
            removeDodge(course);
        }
    }

    /** Whether an escape run in direction {@code dir} would run ahead of a hitter travelling {@code travel} a row. */
    static boolean escapeAhead(int dir, int travel) {
        return travel != 0 && Integer.signum(travel) == dir;
    }

    /**
     * Whether a box at {@code x} falling {@code fallY} a row while moving {@code vx} across, still
     * {@code drop} above his level, comes down on Sonic's box at {@code sx} on that course (within
     * {@link #LANDING_CLEAR}): Final Zone's plasma does, Green Hill's ball sweeping down toward
     * the bottom of its swing under the ship does not.
     */
    static boolean fallsNear(int sx, int x, int halfWidth, int vx, int drop, int fallY) {
        int land = x + vx * drop / Math.max(1, fallY);
        return Math.abs(land - sx) - halfWidth - SONIC_HALF_WIDTH < LANDING_CLEAR;
    }

    /**
     * Whether a box {@code gapY} from his height, closing at {@code closingX} a row, is a fresh
     * attack once the one he last evaded has moved off from him for {@code awayRows} rows: a charge
     * at his level too fast to outrun.
     */
    static boolean freshAttack(int awayRows, int gapY, int closingX) {
        return awayRows >= JUMP_AWAY_ROWS && gapY <= DODGE_RANGE_Y && closingX >= OUTRUN_SPEED;
    }

    /**
     * True for a box moving off from Sonic this row: beside him and moving away across the arena,
     * or clear above him and rising (Green Hill's ball at either end of its swing, which is the
     * top of it). It raises no dodge word; one coming back raises it then.
     */
    static boolean movingOff(int gapX, int closingX, int gapY, boolean above, int fallY) {
        if (above && gapY > 0 && fallY < 0) return true;
        return gapX > 0 && closingX < 0;
    }

    /**
     * Evades for a typed dodge word once Sonic is free: a walk back to his fight spot gives way at
     * once, a strike or an evade already under way finishes first.
     */
    private void evadeWhenFree(Course course) {
        if (course.homing().busy() || jumpSlot >= 0 || (move != Move.NONE && moveThreat >= 0)) return;
        evadePending = false;
        if (move != Move.NONE) {
            move = Move.NONE;
            course.walk(Course.Walk.HELD);
        }
        if (stompWord) {
            stompWord = false;
            stomp(course);
            return;
        }
        evade(course);
    }

    /**
     * The evade for a boss coming down from above, the one attack he may escape to its far side:
     * it lands where he stands, so he crouches and revs a spindash facing the open side while it is
     * up, and lets go the moment it drops (native spindash physics), rolling clear before it lands.
     * If it is already falling he runs for it.
     */
    private void stomp(Course course) {
        if (primary != null) dodgeLock.evaded(primary.attackCycle());
        int sx = course.anchorX();
        int dir = stompDir(sx, camX, camW);
        if (!aloft()) {
            startMove(course, dir, dir > 0 ? camX + camW - EDGE_MARGIN : camX + EDGE_MARGIN, -1);
            return;
        }
        move = Move.CHARGE;
        walkingBack = false;
        walkAborted = false;
        moveDir = dir;
        moveFrom = sx;
        moveRows = 0;
        moveThreat = -1;
        course.walk(dir > 0 ? Course.Walk.RIGHT : Course.Walk.LEFT, true); // one step to face the open side
    }

    /** Where each hazard now falling steadily toward his level will reach it, from its motion. */
    private int[] landings(int sy) {
        List<Integer> out = new ArrayList<>();
        for (var box : boxes) {
            if (box.role() != CourseControl.TouchRole.HAZARD || box.y() >= sy) continue;
            Integer lastY = lastBoxY.get(box.slot()), lastX = lastBoxX.get(box.slot());
            Integer prevY = prevBoxY.get(box.slot()), prevX = prevBoxX.get(box.slot());
            if (lastY == null || lastX == null || prevY == null || prevX == null || box.y() <= lastY) continue;
            int vy = box.y() - lastY, vx = box.x() - lastX;
            // Only a steady fall can be extrapolated (a swinging ball's path is not a line).
            if (Math.abs(vy - (lastY - prevY)) > 1 || Math.abs(vx - (lastX - prevX)) > 1) continue;
            out.add(box.x() + vx * (sy - box.y()) / vy);
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    /**
     * The x in {@code [lo, hi]} farthest from every landing point (ties to the one nearest
     * {@code sx}), scanned every {@link #LANDING_STEP} pixels.
     */
    static int safestSpot(int sx, int[] landings, int lo, int hi) {
        int best = sx, bestScore = Integer.MIN_VALUE;
        for (int x = lo; x <= hi; x += LANDING_STEP) {
            int score = Integer.MAX_VALUE;
            for (int l : landings) score = Math.min(score, Math.abs(x - l));
            if (score > bestScore || (score == bestScore && Math.abs(x - sx) < Math.abs(best - sx))) {
                best = x;
                bestScore = score;
            }
        }
        return best;
    }

    /**
     * Sonic's spot while the boss is out of his way overhead or below: nearest the view's middle
     * {@code mid} among the spots in {@code [lo, hi]} at least {@link #COLUMN_CLEAR} from every
     * column the boss comes through, reached without passing under one (a column he stands under
     * already does not count). With none, the spot farthest from every column.
     */
    static int clearSpot(int sx, int[] columns, int lo, int hi, int mid) {
        int best = Integer.MIN_VALUE;
        for (int x = lo; x <= hi; x += LANDING_STEP) {
            boolean ok = true;
            for (int c : columns) {
                if (Math.abs(x - c) < COLUMN_CLEAR) ok = false;
                if (Math.abs(sx - c) >= COLUMN_CLEAR && c > Math.min(sx, x) && c < Math.max(sx, x)) ok = false;
            }
            if (ok && (best == Integer.MIN_VALUE || Math.abs(x - mid) < Math.abs(best - mid))) best = x;
        }
        return best != Integer.MIN_VALUE ? best : safestSpot(sx, columns, lo, hi);
    }

    /** The open side for a stomp escape: whichever way the view has more room. */
    static int stompDir(int sx, int camX, int camW) {
        return camX + camW - sx >= sx - camX ? 1 : -1;
    }

    private void openDodge(Course course) {
        String word = BossFight.pickDodgeWord(course.field(), course.random(), DODGE_WORDS, course.intent().capitals());
        dodgeId = course.field().addInterrupt(Prompt.of(word, course.intent().capitals(), false), 60);
        dodgeCycle = primary != null ? primary.attackCycle() : -1;
        stompWord = false;
    }

    /**
     * True while the live boss, seen inside the view earlier, has risen out of it above and still
     * carries its own boss touch box: it has jumped and will come down (the Death Egg Robot's jet
     * jump). A boss arriving from above, or one that leaves the view without a touch box of its own
     * (Final Zone's Eggman in the ceiling), is not.
     */
    private boolean aloft() {
        if (primary == null || primary.defeated() || beaten || !bossInView || primary.y() >= camY) return false;
        for (var box : boxes) if (box.role() == CourseControl.TouchRole.BOSS && box.y() < camY) return true;
        return false;
    }

    private void removeDodge(Course course) {
        if (dodgeId >= 0) course.field().remove(dodgeId);
        dodgeId = -1;
        stompWord = false;
    }

    private void evade(Course course) {
        CourseControl.TouchBox from = threat;
        if (from == null) return;
        if (primary != null) dodgeLock.evaded(primary.attackCycle());
        evadedSlot = from.slot();
        evadedAway = 0;
        int sx = course.anchorX(), sy = course.anchorY();
        // Hazards falling to his level (Final Zone's plasma volley, each ball aimed at him as it
        // drops, BossPlasma_Drop): run to wherever is farthest from every ball's landing point.
        if (from.role() == CourseControl.TouchRole.HAZARD && from.y() < sy - DODGE_RANGE_Y) {
            // A hazard still hovering, or falling wide of him for now, may yet be aimed at him
            // (each plasma ball takes his x as it drops): he watches it through this attack.
            landingWatch = true;
            landingCycle = primary != null ? primary.attackCycle() : -1;
            dodgeLandings(course);
            return;
        }
        Integer before = lastBoxX.get(from.slot());
        int closing = before == null ? 0 : Math.abs(before - sx) - Math.abs(from.x() - sx);
        if (closing <= 0) {
            // Not coming yet (Silver Sonic winding up a dash): watch it, and choose run or jump
            // by how fast it comes once it moves.
            int half = sonicHalfHeight();
            jumpRise = Math.max(40, Math.min(112, (sy + half) - (from.y() - from.heightRadius()) + 12));
            jumpSlot = from.slot();
            jumpWait = 0;
            jumpAway = 0;
            jumpDecided = false;
            watchRows = 0;
            watchClosing = 0;
            return;
        }
        runOrJump(course, from, closing);
    }

    /** A threat coming at {@code closing} pixels a row: outrun it if he can, else jump it in place. */
    private void runOrJump(Course course, CourseControl.TouchBox from, int closing) {
        evadedSlot = from.slot();
        evadedAway = 0;
        int sx = course.anchorX(), sy = course.anchorY();
        int limit = evadeLimit(sx, from.x(), bossInWay(sy) ? bossX : from.x(), camX, camW);
        if (closing >= OUTRUN_SPEED) limit = sx; // a charge he cannot outrun: jump it in place
        if (limit != sx) {
            startMove(course, Integer.signum(limit - sx), limit, from.slot());
            return;
        }
        // No room to outrun it (pinned against the arena edge), or a charge too fast to outrun:
        // jump in place as it arrives, wait it out above and land where he took off.
        int half = sonicHalfHeight();
        jumpRise = Math.max(40, Math.min(112, (sy + half) - (from.y() - from.heightRadius()) + 12));
        jumpSlot = from.slot();
        jumpWait = 0;
        jumpAway = 0;
        jumpDecided = true;
    }

    /**
     * While a typed dodge watches falling hazards: once one will land within {@link #LANDING_CLEAR}
     * of him, runs to the spot farthest from every landing, never under or past a boss at his
     * level. True when he set off (the watch is over).
     */
    private boolean dodgeLandings(Course course) {
        int sx = course.anchorX(), sy = course.anchorY();
        int[] landings = landings(sy);
        if (landings.length == 0) return false;
        int near = Integer.MAX_VALUE;
        for (int l : landings) near = Math.min(near, Math.abs(l - sx));
        if (near >= LANDING_CLEAR) return false; // none lands near him: he holds his ground
        int lo = camX + EDGE_MARGIN, hi = camX + camW - EDGE_MARGIN;
        if (bossInWay(sy)) {
            if (bossX < sx) lo = Math.max(lo, bossX + BOSS_CLEAR); else hi = Math.min(hi, bossX - BOSS_CLEAR);
        }
        int spot = lo <= hi ? safestSpot(sx, landings, lo, hi) : sx;
        landingWatch = false;
        if (Math.abs(spot - sx) < LANDING_STEP) return true;
        startMove(course, Integer.signum(spot - sx), spot, -1);
        return true;
    }

    /** Takes a typed jump off once its threat is about to reach him (or has stopped coming). */
    private void awaitJump(Course course) {
        if (aloft()) {
            // The boss has jumped out of view while he waited: this attack is its stomp.
            jumpSlot = -1;
            stomp(course);
            return;
        }
        int sx = course.anchorX();
        if (!jumpDecided) {
            // Watching one threat while another comes at him (the robot's arm punching while its
            // body stands still): the word answers that one.
            var coming = incoming(sx);
            if (coming != null && coming.slot() != jumpSlot) jumpSlot = coming.slot();
        }
        CourseControl.TouchBox box = null;
        for (var b : boxes) if (b.slot() == jumpSlot && (box == null || Math.abs(b.x() - sx) < Math.abs(box.x() - sx))) box = b;
        if (box == null) { jumpSlot = -1; return; }
        int gapX = Math.max(0, Math.abs(box.x() - sx) - box.widthRadius() - SONIC_HALF_WIDTH);
        Integer seen = lastBoxX.get(box.slot());
        int closing = seen == null ? 0 : Math.abs(seen - sx) - Math.abs(box.x() - sx);
        if (!jumpDecided) {
            watchRows = closing > 0 ? watchRows + 1 : 0;
            watchClosing = closing > 0 ? Math.max(watchClosing, closing) : 0;
            if (watchRows >= WATCH_ROWS || (closing > 0 && gapX <= 8)) {
                // The watched threat is on its way: now pick the evade by its pace.
                jumpSlot = -1;
                threat = box;
                runOrJump(course, box, watchClosing);
                return;
            }
        }
        jumpAway = closing < 0 ? jumpAway + 1 : 0;
        if (gapX > 8 && (jumpAway >= JUMP_AWAY_ROWS || jumpWait >= JUMP_WAIT_LIMIT)) {
            // It turned back (Green Hill's ball at the end of its swing) or never came: no jump
            // needed. The word is done without a move, and the attack's dodge is not used up: if
            // it comes on after all (the robot walking in), it gets a word.
            jumpSlot = -1;
            dodgeLock.release();
            return;
        }
        if (!jumpDecided || gapX > Math.max(8, closing * JUMP_LEAD_ROWS)) { jumpWait++; return; }
        final int slot = jumpSlot;
        jumpSlot = -1;
        // An attack he cannot outrun passes under the jump, as in the stock fight; once down he
        // walks straight back to a fight spot on his side of the boss before its next attack.
        returnAfterJump = true;
        spotX = NO_SPOT;
        course.homing().evade(new Homing.Evade(0, jumpRise, () -> stillOver(slot), EVADE_HOLD_ROWS));
    }

    /**
     * How far an evasive run from {@code sx} may go: away from the threat (from a threat straight
     * above, away from the boss), toward open arena, stopping {@link #EDGE_MARGIN} inside the view
     * and never closer than {@link #BOSS_CLEAR} to the boss's centre, so he never runs at, under or
     * past it. Returns {@code sx} when that leaves less than {@link #MIN_RUN_ROOM}: jump in place.
     */
    static int evadeLimit(int sx, int threatX, int bossX, int camX, int camW) {
        int away = Integer.signum(sx - threatX);
        if (away == 0) away = Integer.signum(sx - bossX);
        if (away == 0) away = sx < camX + camW / 2 ? 1 : -1;
        int limit = away > 0 ? camX + camW - EDGE_MARGIN : camX + EDGE_MARGIN;
        if (Integer.signum(bossX - sx) == away) {
            limit = away > 0 ? Math.min(limit, bossX - BOSS_CLEAR) : Math.max(limit, bossX + BOSS_CLEAR);
        }
        return (limit - sx) * away >= MIN_RUN_ROOM ? limit : sx;
    }

    /**
     * Sonic's fight spot: on his own side of the boss, midway between the nearest he may stand to
     * it ({@link #FIGHT_GAP}) and the view edge behind him, so he has as much room to retreat as to
     * give ground either way. With no arena left on his side clear of the boss, where he stands.
     */
    static int fightSpot(int sx, int bossX, int camX, int camW) {
        return fightSpot(sx, bossX, 0, camX, camW);
    }

    /**
     * The fight spot for a boss whose limbs reach {@code reach} pixels from its centre: as above,
     * but the nearest he may stand is outside that reach (the Death Egg Robot's arm flies about
     * 270 pixels out on a punch). With no room for that on his side, where he stands: an arena
     * gate may stand inside the view edge.
     */
    static int fightSpot(int sx, int bossX, int reach, int camX, int camW) {
        int side = sx >= bossX ? 1 : -1;
        int edge = side > 0 ? camX + camW - EDGE_MARGIN : camX + EDGE_MARGIN;
        int nearest = bossX + side * Math.max(FIGHT_GAP, reach + SONIC_HALF_WIDTH + REACH_MARGIN);
        if ((edge - nearest) * side < 0) {
            return sx;
        }
        return (nearest + edge) / 2;
    }

    /**
     * Between attacks: once the attack he evaded is over, Sonic walks back to his fight spot
     * (toward the boss only as far as {@link #fightSpot}), never while a threat is closing, a
     * dodge or a strike is on, or the boss's routine is still in the attack he ran from.
     */
    private void returnToFightSpot(Course course) {
        if (primary == null || !bossSeen || dodgeId >= 0 || jumpSlot >= 0 || course.homing().busy()
                || !mayReturn(dodgeLock.mayOpen(), returnAfterStomp, returnAfterJump) || aloft()
                || (returnAfterJump ? threatHolding() : threatNear())) return;
        int sx = course.anchorX(), sy = course.anchorY();
        // A typed strike waiting for the boss's attack window holds him where he is, unless the
        // boss has settled right beside him (Emerald Hill's car landing before its first charge).
        boolean crowded = bossInWay(sy) && Math.abs(sx - bossX) < FIGHT_GAP;
        if (strikePending && !crowded) return;
        // Picked once per boss attack from where the boss is, and again if the boss has moved
        // across him (the EHZ car passing under a jump): always on his own side. A boss out of his
        // way (Final Zone's Eggman up in the ceiling) leaves the whole view: the middle of it.
        int cycle = primary.attackCycle();
        boolean inWay = bossInWay(sy);
        // A boss settling beside him (Emerald Hill's car landing before its first charge) moves
        // his spot too.
        if (spotX == NO_SPOT || cycle != spotCycle
                || (inWay && Integer.signum(spotX - bossX) != Integer.signum(sx - bossX))
                || crowded) {
            spotX = inWay ? fightSpot(sx, bossX, bossReach, camX, camW)
                    : clearSpot(sx, bossColumns.stream().mapToInt(Integer::intValue).toArray(),
                            camX + EDGE_MARGIN, camX + camW - EDGE_MARGIN, camX + camW / 2);
            spotCycle = cycle;
        }
        int spot = spotX;
        returnAfterStomp = false;
        returnAfterJump = false;
        if (Math.abs(spot - sx) <= RETURN_SLACK) return;
        startMove(course, Integer.signum(spot - sx), spot, -1);
        walkingBack = true;
    }

    /**
     * Whether Sonic may walk back to his fight spot: once the boss's attack is over, or straight
     * after a stomp escape or a jump the attack passed under (he never waits behind the boss).
     */
    static boolean mayReturn(boolean attackOver, boolean afterStomp, boolean afterJump) {
        return attackOver || afterStomp || afterJump;
    }

    /**
     * True while the boss's body is at Sonic's level, where he must not run under or past it. A
     * boss far overhead (Final Zone's Eggman in the ceiling) or below the floor is not in his way.
     */
    private boolean bossInWay(int sy) {
        return bossSeen && bossY > sy - BOSS_OVERHEAD && bossY < sy + BOSS_BELOW;
    }

    /**
     * True while a touch box within dodge range of Sonic is not moving off from him: after a jump
     * the attack that passed under him is, but a boss winding up beside him (Silver Sonic before
     * its dash) holds him where he landed.
     */
    private boolean threatHolding() {
        int sx = course.anchorX(), sy = course.anchorY();
        for (var box : boxes) {
            Integer seen = lastBoxX.get(box.slot());
            int gapX = Math.abs(box.x() - sx) - box.widthRadius() - SONIC_HALF_WIDTH;
            int gapY = Math.abs(box.y() - sy) - box.heightRadius() - sonicHalfHeight();
            int closingX = seen == null ? 0 : Math.abs(seen - sx) - Math.abs(box.x() - sx);
            if (gapX <= DODGE_RANGE_X && gapY <= DODGE_RANGE_Y && closingX >= 0) return true;
        }
        return false;
    }

    /** True while any touch box is within dodge range of Sonic's spot. */
    private boolean threatNear() {
        int sx = course.anchorX(), sy = course.anchorY();
        for (var box : boxes) {
            int gapX = Math.abs(box.x() - sx) - box.widthRadius() - SONIC_HALF_WIDTH;
            int gapY = Math.abs(box.y() - sy) - box.heightRadius() - sonicHalfHeight();
            if (gapX <= DODGE_RANGE_X && gapY <= DODGE_RANGE_Y) return true;
        }
        return false;
    }

    private void startMove(Course course, int dir, int limit, int threatSlot) {
        move = Move.RUN;
        walkingBack = false;
        walkAborted = false;
        moveDir = dir;
        moveLimit = limit;
        moveFrom = course.anchorX();
        moveRows = 0;
        moveThreat = threatSlot;
        course.walk(dir > 0 ? Course.Walk.RIGHT : Course.Walk.LEFT, true);
    }

    /**
     * One row of a run on native input: hold the direction until the threat is clear (or the
     * limit is near enough that the brake stops him on it), hold the other way to brake, then let
     * go and coast to a stop, where the course holds him again on his new spot.
     */
    private void advanceMove(Course course) {
        var p = course.activeCourse().playerState();
        moveRows++;
        int toward = moveDir > 0 ? 1 : -1;
        switch (move) {
            case RUN -> {
                var coming = walkingBack ? incoming(p.x()) : null;
                if (coming != null) {
                    // A new attack is coming at him (Silver Sonic turning to dash back): the walk
                    // back gives way, and the attack gets its own dodge word. Walking away from it
                    // already, he keeps going while the word is up.
                    walkingBack = false;
                    walkAborted = true;
                    dodgeLock.release();
                    if (Integer.signum(coming.x() - p.x()) != toward) {
                        course.walk(toward > 0 ? Course.Walk.RIGHT : Course.Walk.LEFT, true);
                        return;
                    }
                    move = Move.BRAKE;
                    moveRows = 0;
                    course.walk(toward > 0 ? Course.Walk.LEFT : Course.Walk.RIGHT, true);
                    return;
                }
                int px = Math.abs(p.groundSpeed()) >> 8;
                int remaining = (moveLimit - p.x()) * toward;
                boolean clear = moveThreat >= 0 && (p.x() - moveFrom) * toward >= RUN_MIN && threatClear(p.x());
                // A wall the view did not show (an arena gate) stops him: no pushing against it.
                boolean blocked = moveRows > 8 && p.groundSpeed() == 0;
                if (clear || blocked || remaining <= px * px + 8 || moveRows > RUN_LIMIT) {
                    move = Move.BRAKE;
                    moveRows = 0;
                    course.walk(toward > 0 ? Course.Walk.LEFT : Course.Walk.RIGHT, true);
                } else {
                    course.walk(toward > 0 ? Course.Walk.RIGHT : Course.Walk.LEFT, true);
                }
            }
            case BRAKE -> {
                if (p.groundSpeed() * toward > BRAKE_SPEED && moveRows < BRAKE_LIMIT) {
                    course.walk(toward > 0 ? Course.Walk.LEFT : Course.Walk.RIGHT, true);
                } else {
                    move = Move.COAST;
                    moveRows = 0;
                    course.walk(Course.Walk.COAST, true);
                }
            }
            case COAST -> {
                if ((!p.airborne() && p.groundSpeed() == 0) || moveRows > COAST_LIMIT) {
                    move = Move.NONE;
                    course.walk(Course.Walk.HELD);
                } else {
                    course.walk(Course.Walk.COAST, true);
                }
            }
            case CHARGE -> {
                boolean dropping = bossY - lastBossY >= DROP_SPEED && Math.abs(bossX - p.x()) <= DROP_REACH;
                if (moveRows >= CHARGE_READY_ROWS && (dropping || moveRows > CHARGE_LIMIT)) {
                    // Let go of down: the native spindash launches him toward the open side.
                    move = Move.ROLL;
                    moveRows = 0;
                    dropX = p.x();
                    course.walk(Course.Walk.COAST, true);
                } else if (moveRows == 1) {
                    course.walk(Course.Walk.COAST, true); // settle to a stop: he crouches only standing still
                } else {
                    boolean rev = moveRows >= 4 && moveRows <= CHARGE_REV_ROWS && moveRows % 4 == 0;
                    course.walk(rev ? Course.Walk.REV : Course.Walk.CROUCH, true);
                }
            }
            case ROLL -> {
                // A game without a spindash leaves him standing: run for it instead.
                if (moveRows == 6 && p.groundSpeed() == 0) {
                    startMove(course, toward, toward > 0 ? camX + camW - EDGE_MARGIN : camX + EDGE_MARGIN, -1);
                    return;
                }
                boolean clear = Math.abs(p.x() - dropX) >= STOMP_CLEAR;
                boolean stopped = moveRows > 6 && p.groundSpeed() == 0 && !p.airborne();
                if (!(clear || stopped || moveRows > ROLL_LIMIT)) {
                    course.walk(Course.Walk.COAST, true);
                } else if (!stopped && p.groundSpeed() * toward > BRAKE_SPEED && moveRows <= ROLL_LIMIT * 3) {
                    // Clear of the landing: brake the roll (native rolling deceleration).
                    course.walk(toward > 0 ? Course.Walk.LEFT : Course.Walk.RIGHT, true);
                } else {
                    move = Move.COAST;
                    moveRows = 0;
                    course.walk(Course.Walk.COAST, true);
                    // The stomp has landed behind him: he may walk back to a fight spot before the
                    // robot's next attack, rather than wait at the wall the roll carried him to.
                    returnAfterStomp = true;
                }
            }
            case NONE -> { }
        }
    }

    /** A touch box coming at Sonic at {@code x} from within dodge range, or null. */
    private CourseControl.TouchBox incoming(int x) {
        for (var box : boxes) {
            Integer seen = lastBoxX.get(box.slot());
            if (seen == null) continue;
            int gapX = Math.abs(box.x() - x) - box.widthRadius() - SONIC_HALF_WIDTH;
            int gapY = Math.abs(box.y() - course.anchorY()) - box.heightRadius() - sonicHalfHeight();
            if (gapY <= DODGE_RANGE_Y && walkBackGivesWay(gapX, Math.abs(seen - x) - Math.abs(box.x() - x))) return box;
        }
        return null;
    }

    /**
     * Whether a walk back gives way to a box {@code gapX} pixels from Sonic that came
     * {@code closingX} pixels nearer him this row by its own motion: one coming at him within
     * dodge range (or soon to be, at its pace).
     */
    static boolean walkBackGivesWay(int gapX, int closingX) {
        return closingX > 0 && gapX <= Math.max(DODGE_RANGE_X, closingX * DODGE_LEAD_ROWS);
    }

    /** True once no box of the evaded threat is closing within {@link #RUN_CLEAR} of Sonic at {@code x}. */
    private boolean threatClear(int x) {
        for (var box : boxes) {
            if (box.slot() != moveThreat) continue;
            if (Math.abs(box.x() - x) - box.widthRadius() - SONIC_HALF_WIDTH < RUN_CLEAR) return false;
        }
        return true;
    }

    /**
     * One dodge per boss attack: an evade locks dodge words until the boss's own attack cycle
     * ({@link CourseControl.BossState#attackCycle()}) moves on from the one it was evading.
     */
    static final class DodgeLock {
        private boolean locked;
        private int cycle;

        void evaded(int attackCycle) { locked = true; cycle = attackCycle; }
        void observe(int attackCycle) { if (locked && attackCycle != cycle) locked = false; }
        boolean mayOpen() { return !locked; }
        /** A new attack came at him before the boss's cycle moved on: it gets its own word. */
        void release() { locked = false; }
    }

    /**
     * True while a box of the evaded object, or of any other part beside it (the EHZ car's body
     * behind its drill), is still over (or closing on) Sonic's spot: he stays up until all of it
     * has passed.
     */
    private boolean stillOver(int slot) {
        int sx = course.anchorX();
        for (var box : boxes) {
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

    /** True while a box at his level charges at him fast enough to arrive before a strike is back. */
    private boolean chargeArriving() {
        int sx = course.anchorX(), sy = course.anchorY();
        for (var box : boxes) {
            Integer seen = lastBoxX.get(box.slot());
            if (seen == null) return true; // just appeared: see which way it moves first
            int gapX = Math.abs(box.x() - sx) - box.widthRadius() - SONIC_HALF_WIDTH;
            int gapY = Math.abs(box.y() - sy) - box.heightRadius() - sonicHalfHeight();
            if (gapY <= DODGE_RANGE_Y && arrivesFirst(gapX, Math.abs(seen - sx) - Math.abs(box.x() - sx))) return true;
        }
        return false;
    }

    /**
     * Whether a box {@code gapX} pixels off, closing at {@code closingX} a row, is a charge (too
     * fast to outrun) that reaches him within a strike's {@link #STRIKE_ROWS}: he would come back
     * from the strike into it.
     */
    static boolean arrivesFirst(int gapX, int closingX) {
        return closingX >= OUTRUN_SPEED && gapX <= closingX * STRIKE_ROWS;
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
        evadePending = false;
        defeatRows = 0;
        lastRemaining = 0;
        closeWords(course);
        removeDodge(course);
        course.say(VoiceLine.ANNOUNCER_BOSS_DEFEATED);
        course.say(new VoiceLine[] {VoiceLine.ROBOTNIK_DEFEAT_A, VoiceLine.ROBOTNIK_DEFEAT_B,
                VoiceLine.ROBOTNIK_DEFEAT_C}[course.random().nextInt(3)]);
        course.hud().banner(course.msg("hud.banner.boss_defeated"), 0xFFFFD000);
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
            evadePending = true;
            evadeWhenFree(course);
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

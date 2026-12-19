package typinghog.play;

import java.util.SplittableRandom;
import typinghog.core.Prompt;
import typinghog.core.TypingField;

/**
 * Behavioral checks for Typing of the Hedgehog's dodge ball-hop ({@link Homing}) and all five
 * {@link BossMotion.Kind} anchor/attack contracts at 320px and 400px viewports.
 */
public final class BossAndHomingChecks {
    public static void main(String[] args) {
        dodgeCurlsDuringHopsAndStandsOnGround();
        evadeStaysCurledWhileHeldAndLandsStanding();
        strikeWaitsForTheBossesOwnAttackWindowOnScreen();
        allFiveBossKindsFrameAndImpactAt320And400();
        finalZoneAlignsStockChamberAndScalesElsewhere();
        evadeRunsAwayFromTheThreatAndNeverPastTheBoss();
        fightSpotStaysOnHisSideWithRoomToRetreat();
        oneDodgePerBossAttackCycle();
        evadeFromFallingHazardsIsFarthestFromEveryLanding();
        dodgeWordSelectionIsShortAndAvoidsLockedNextAndLeadsInUse();
        dodgePlateOffsetsClearOfParkedBossPlate();
        System.out.println("11 boss and homing checks passed");
    }

    private static void yes(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static void eq(boolean expected, boolean actual, String what) {
        if (expected != actual) throw new AssertionError(what + ": expected " + expected + " got " + actual);
    }

    private static void eq(int expected, int actual, String what) {
        if (expected != actual) throw new AssertionError(what + ": expected " + expected + " got " + actual);
    }

    /** DODGE curls into a ball on both outbound and return hops, stands while waiting and on landing. */
    public static void dodgeCurlsDuringHopsAndStandsOnGround() {
        Homing homing = new Homing();
        homing.anchor(null, 100, 160);
        int hazardRows = 80;
        homing.dodge(-40, hazardRows);
        yes(homing.busy(), "dodge queued");

        for (int row = 1; row < Homing.BOUNCE_ROWS; row++) {
            homing.advance(null);
            yes(homing.rolling(), "outbound hop row " + row + " should curl into a ball");
        }
        for (int row = Homing.BOUNCE_ROWS; row <= hazardRows; row++) {
            homing.advance(null);
            yes(!homing.rolling(), "grounded wait row " + row + " should stand");
        }
        int total = hazardRows + Homing.BOUNCE_ROWS;
        for (int row = hazardRows + 1; row < total; row++) {
            homing.advance(null);
            yes(homing.rolling(), "return hop row " + row + " should curl into a ball");
        }
        homing.advance(null);
        yes(!homing.busy(), "dodge finished on final row");
        yes(!homing.rolling(), "landed standing after dodge");
    }

    /** A typed evasion against a stock boss's hazard rises curled, holds while the hazard is over
     * Sonic's spot (bounded), falls curled and lands standing on his spot. */
    public static void evadeStaysCurledWhileHeldAndLandsStanding() {
        Homing homing = new Homing();
        homing.anchor(null, 100, 160);
        int[] overRows = {40};
        homing.evade(new Homing.Evade(0, 48, () -> overRows[0]-- > 0, 150));
        yes(homing.busy(), "evade queued");
        int rows = 0;
        while (homing.busy() && rows < 400) {
            homing.advance(null);
            rows++;
            if (rows == 1) yes(homing.evading(), "first row is the evade leg");
            if (homing.busy()) yes(homing.rolling(), "evade row " + rows + " should stay curled");
        }
        yes(!homing.busy(), "evade finished");
        yes(!homing.rolling(), "landed standing after evade");
        yes(rows >= Homing.EVADE_RISE_ROWS + 40 && rows <= Homing.EVADE_RISE_ROWS + 41 + Homing.EVADE_FALL_ROWS + 1,
                "evade held while the hazard stayed over him, then fell: " + rows + " rows");

        // A hazard that never passes is still let go after maxRows.
        homing.evade(new Homing.Evade(24, 40, () -> true, 30));
        rows = 0;
        while (homing.busy() && rows < 400) { homing.advance(null); rows++; }
        yes(rows <= Homing.EVADE_RISE_ROWS + 31 + Homing.EVADE_FALL_ROWS + 1, "evade hold is bounded: " + rows);
    }

    /**
     * A word completed while the stock boss is flashing (its routine reports no attack window) or
     * off screen does not launch the strike; it launches on the first row the window clears and the
     * boss is in view. A boss struck through its body (no touch box) is aimed only in its own window.
     */
    public static void strikeWaitsForTheBossesOwnAttackWindowOnScreen() {
        int camX = 1000, camY = 200, camW = 400, camH = 224, homeX = 1300, homeY = 360;
        var box = new com.openggf.game.mode.CourseControl.TouchBox(16,
                com.openggf.game.mode.CourseControl.TouchRole.BOSS, 1100, 340, 24, 16);
        var offBox = new com.openggf.game.mode.CourseControl.TouchBox(16,
                com.openggf.game.mode.CourseControl.TouchRole.BOSS, camX + 10, 340, 24, 16);
        java.util.function.IntFunction<com.openggf.game.mode.CourseControl.BossState> boss = row ->
                new com.openggf.game.mode.CourseControl.BossState(16, 1100, 340, 7, false, false, row >= 32, 0);

        // Rows 0-31: the boss flashes after a hit (collision off); rows 32-39: it is ready but has
        // driven to the edge of the view; from row 40 it is ready and in view.
        boolean pending = true; // the word completed on row 0
        int launchRow = -1;
        for (int row = 0; row < 60 && launchRow < 0; row++) {
            var live = row < 40 ? offBox : box;
            var aim = GenuineBoss.strikeAim(boss.apply(row), java.util.List.of(live), camX, camY, camW, camH, homeX, homeY);
            if (pending && aim != null) { launchRow = row; pending = false; }
        }
        eq(40, launchRow, "strike waits out the flash and the off-screen stretch, then launches");
        yes(GenuineBoss.strikeAim(boss.apply(0), java.util.List.of(box), camX, camY, camW, camH, homeX, homeY) == null,
                "no strike at an in-view boss during its own invulnerability");

        // Body-struck boss (no touch box): only in its window, in view and within a jump.
        var eggman = new com.openggf.game.mode.CourseControl.BossState(33, 1150, 300, 8, false, false, true, 0);
        var cooling = new com.openggf.game.mode.CourseControl.BossState(33, 1150, 300, 7, false, false, false, 0);
        var aim = GenuineBoss.strikeAim(eggman, java.util.List.of(), camX, camY, camW, camH, homeX, homeY);
        yes(aim != null && aim.x() == 1150 + GenuineBoss.BODY_FLANK, "body strike meets the flank on Sonic's side");
        yes(GenuineBoss.strikeAim(cooling, java.util.List.of(), camX, camY, camW, camH, homeX, homeY) == null,
                "no body strike while the boss's hit flash runs");
        var high = new com.openggf.game.mode.CourseControl.BossState(33, 1150, homeY - 200, 8, false, false, true, 0);
        yes(GenuineBoss.strikeAim(high, java.util.List.of(), camX, camY, camW, camH, homeX, homeY) == null,
                "no body strike out of a jump's reach");
        // A touch-box boss whose box went off screen is never struck at its body instead.
        yes(GenuineBoss.strikeAim(boss.apply(40), java.util.List.of(offBox), camX, camY, camW, camH, homeX, homeY) == null,
                "an off-screen box is not replaced by a body strike");
    }

    /** Every boss kind fits inside 320 and 400 viewports, grounds properly, and triggers attack impact. */
    public static void allFiveBossKindsFrameAndImpactAt320And400() {
        BossRig groundedRig = BossRig.parse("5 hover - 0 4 grounded\n5 eggman sbz2_eggman 0 0 *=15:0\n").get("5");
        BossRig hoverRig = BossRig.parse("* hover - 6 72\n* ship eggman 0 0 *=15:0\n").get("*");
        SplittableRandom rng = new SplittableRandom(7);

        for (int camW : new int[] {320, 400}) {
            int camX = 1000, camY = 200;
            int anchorY = camY + 164; // feet at camY + 183
            for (int side : new int[] {1, -1}) {
                int anchorX = side > 0 ? camX + Math.max(84, camW / 4) : camX + camW - Math.max(84, camW / 4);
                for (BossMotion.Kind kind : BossMotion.Kind.values()) {
                    BossMotion m = new BossMotion(kind);
                    BossRig rig = kind == BossMotion.Kind.SHIP ? hoverRig : null;
                    m.anchor(camX, camY, camW, anchorX, anchorY, side, rig);

                    if (kind == BossMotion.Kind.DEATH_EGG) {
                        // Foot sole at y + 92 matches Sonic's feet at anchorY + 19; jetpack 68px behind clear of edge.
                        eq(anchorY - 73, m.homeY, "DEATH_EGG grounded Y w=" + camW);
                        int rearX = m.homeX + side * 68;
                        yes(rearX >= camX + 16 && rearX <= camX + camW - 16,
                                "DEATH_EGG jetpack in view w=" + camW + " side=" + side + " rear=" + rearX);
                    } else if (kind == BossMotion.Kind.EMERALD_HILL) {
                        eq(anchorY - 17, m.homeY, "EMERALD_HILL wheel ground Y w=" + camW);
                        int rearX = m.homeX + side * 48;
                        yes(rearX >= camX + 16 && rearX <= camX + camW - 16,
                                "EMERALD_HILL rear in view w=" + camW + " side=" + side);
                    } else if (kind == BossMotion.Kind.GREEN_HILL) {
                        yes(m.homeY >= camY + 52 && m.homeY <= camY + 80, "GREEN_HILL hover Y w=" + camW);
                    }

                    int cycles = kind == BossMotion.Kind.DEATH_EGG ? 4 : kind == BossMotion.Kind.FINAL_ZONE ? 2 : 1;
                    for (int c = 0; c < cycles; c++) {
                        m.cycle = c;
                        m.begin(camX, camY, camW, anchorX, anchorY, rng);
                        if (kind == BossMotion.Kind.EMERALD_HILL) {
                            // Drill tip (70px ahead) must stop with daylight ahead of Sonic.
                            int tipGap = Math.abs(m.chargeEndX - anchorX) - 70;
                            yes(tipGap >= 18, "EMERALD_HILL drill daylight w=" + camW + " tipGap=" + tipGap);
                            yes(m.chargeRows() >= Homing.BOUNCE_ROWS, "EMERALD_HILL charge runway w=" + camW);
                        }
                        boolean done = false;
                        for (int step = 0; step < 300 && !done; step++) {
                            done = m.advance(camX, camY, camW, anchorX, anchorY);
                        }
                        yes(done, kind + " cycle " + c + " finishes w=" + camW);
                        yes(m.impact, kind + " cycle " + c + " triggers impact w=" + camW);
                    }
                }
                // Grounded SHIP rig respects rig.height() instead of floating at -72.
                BossMotion groundedShip = new BossMotion(BossMotion.Kind.SHIP);
                groundedShip.anchor(camX, camY, camW, anchorX, anchorY, side, groundedRig);
                eq(anchorY - 4, groundedShip.homeY, "grounded SHIP honors rig.height() w=" + camW);
            }
        }
    }

    /** Final Zone uses exact EggmanCylinder_PosData bays in the stock chamber and scales elsewhere. */
    public static void finalZoneAlignsStockChamberAndScalesElsewhere() {
        BossMotion fz = new BossMotion(BossMotion.Kind.FINAL_ZONE);
        for (int camX : new int[] {0x2410, 0x2450}) {
            fz.anchor(camX, 0x510, camX == 0x2410 ? 400 : 320, 0x2450 + 0x38, 0x510 + 156, 1, null);
            yes(fz.inStockFzArena(), "stock FZ arena recognized at camX=0x" + Integer.toHexString(camX));
            eq(0x2450 + 0x80, fz.pillarX(0), "FZ pillar 0 ROM X");
            eq(0x2450 + 0x100, fz.pillarX(1), "FZ pillar 1 ROM X");
            eq(0x2450 + 0x40, fz.pillarX(2), "FZ pillar 2 ROM X");
            eq(0x2450 + 0xC0, fz.pillarX(3), "FZ pillar 3 ROM X");
            eq(0x2450 + 0x138, fz.launcherX(), "FZ launcher ROM X");
        }
        fz.anchor(0, 0x510, 400, 96, 0x510 + 156, 1, null);
        yes(!fz.inStockFzArena(), "Boss Rush act-start FZ uses viewport scaling");
        eq(80, fz.pillarX(2), "scaled lane 1");
        eq(320, fz.pillarX(1), "scaled lane 4");
    }

    /**
     * An evasive run goes away from the threat (from one straight above, away from the boss) and
     * stays on Sonic's side of the boss for its whole length; with no room it is a jump in place.
     */
    public static void evadeRunsAwayFromTheThreatAndNeverPastTheBoss() {
        int runs = 0;
        int jumps = 0;
        for (int camW : new int[] {320, 400}) {
            int camX = 1000;
            for (int sx = camX + 8; sx <= camX + camW - 8; sx += 6) {
                for (int bossX = camX - 40; bossX <= camX + camW + 40; bossX += 10) {
                    for (int threatX = camX - 40; threatX <= camX + camW + 40; threatX += 14) {
                        int limit = GenuineBoss.evadeLimit(sx, threatX, bossX, camX, camW);
                        if (limit == sx) { jumps++; continue; }
                        runs++;
                        int dir = Integer.signum(limit - sx);
                        String at = " (sx " + sx + ", threat " + threatX + ", boss " + bossX + ", width " + camW + ")";
                        if (threatX != sx) yes(dir == Integer.signum(sx - threatX), "evade runs away from the threat" + at);
                        else if (bossX != sx) yes(dir == Integer.signum(sx - bossX), "evade from above runs away from the boss" + at);
                        // The run is a straight line from sx to limit: it never reaches or crosses the boss.
                        if (bossX != sx) {
                            int side = Integer.signum(sx - bossX);
                            yes(Integer.signum(limit - bossX) == side
                                    && Math.abs(limit - bossX) >= Math.min(Math.abs(sx - bossX), GenuineBoss.BOSS_CLEAR),
                                    "evade never reaches or crosses the boss" + at);
                        }
                        yes(limit >= camX + GenuineBoss.EDGE_MARGIN && limit <= camX + camW - GenuineBoss.EDGE_MARGIN,
                                "evade stays inside the view" + at);
                        yes(Math.abs(limit - sx) >= GenuineBoss.MIN_RUN_ROOM, "a run has room" + at);
                    }
                }
            }
        }
        yes(runs > 0 && jumps > 0, "both runs and pinned jumps were exercised");
        // Pinned against the left edge with the robot closing from the right: jump in place.
        eq(1010, GenuineBoss.evadeLimit(1010, 1060, 1070, 1000, 320), "pinned evade is a jump in place");
        // Robot closing from the right with open arena behind: run left to the edge margin.
        eq(1000 + GenuineBoss.EDGE_MARGIN, GenuineBoss.evadeLimit(1200, 1260, 1270, 1000, 320), "run to open arena");
    }

    /** The fight spot keeps Sonic on his own side of the boss, clear of it, with arena behind him. */
    public static void fightSpotStaysOnHisSideWithRoomToRetreat() {
        for (int camW : new int[] {320, 400}) {
            int camX = 2000;
            for (int sx = camX + 8; sx <= camX + camW - 8; sx += 4) {
                for (int bossX = camX; bossX <= camX + camW; bossX += 8) {
                    if (bossX == sx) continue;
                    int spot = GenuineBoss.fightSpot(sx, bossX, camX, camW);
                    int side = Integer.signum(sx - bossX);
                    String at = " (sx " + sx + ", boss " + bossX + ", width " + camW + ")";
                    yes(Integer.signum(spot - bossX) == side, "fight spot is on his side of the boss" + at);
                    if (spot == sx) continue; // no arena on his side: he stays put
                    yes(spot >= camX + GenuineBoss.EDGE_MARGIN && spot <= camX + camW - GenuineBoss.EDGE_MARGIN,
                            "fight spot is inside the view" + at);
                    int behind = side > 0 ? camX + camW - GenuineBoss.EDGE_MARGIN - spot : spot - camX - GenuineBoss.EDGE_MARGIN;
                    int ahead = Math.abs(spot - bossX) - GenuineBoss.FIGHT_GAP;
                    yes(ahead >= 0, "fight spot keeps clear of the boss" + at);
                    // Room both ways: as much behind him (to retreat) as toward the boss (to give ground).
                    yes(Math.abs(behind - ahead) <= 1, "fight spot has room on both sides" + at);
                }
            }
        }
        eq(2222, GenuineBoss.fightSpot(2290, 2060, 2000, 320), "pinned at the right edge, the fight spot is back off the wall");
        eq(1750, GenuineBoss.fightSpot(1725, 1900, 1664, 320), "pinned at the left gate, the fight spot is back off the gate");
        eq(1, GenuineBoss.stompDir(1725, 1664, 320), "a stomp escape heads for the open side");
        eq(-1, GenuineBoss.stompDir(1900, 1664, 320), "a stomp escape heads for the open side");
        eq(true, GenuineBoss.mayReturn(false, false, true), "after a jump he walks back before the next attack");
        eq(false, GenuineBoss.mayReturn(false, false, false), "mid-attack, with no evade done, he holds his spot");
        // A walk back gives way to an attack coming at him, never to one moving off or far away.
        eq(true, GenuineBoss.walkBackGivesWay(50, 3), "a walk back gives way to a dash coming at him");
        eq(false, GenuineBoss.walkBackGivesWay(50, -3), "a walk back carries on past an attack moving away");
        eq(false, GenuineBoss.walkBackGivesWay(300, 1), "a slow box far off does not stop a walk back");
        eq(true, GenuineBoss.walkBackGivesWay(200, 3), "a fast charge from across the arena stops a walk back");
        // The fight spot keeps out of the boss's reach (the Death Egg Robot's arm), or he stays put (an arena gate may stand inside the view).
        for (int boss = 1760; boss <= 2040; boss += 8) {
            int spot = GenuineBoss.fightSpot(1700, boss, 144, 1664, 400);
            if (!(boss - spot >= 144 + 8 || spot == 1700))
                throw new AssertionError("fight spot " + spot + " is inside the reach of a boss at " + boss);
        }
        eq(1710, GenuineBoss.fightSpot(1700, 1900, 144, 1664, 400), "fight spot outside the arm, room both sides");
        // No dodge word for a box moving off from beside him (Green Hill's ball at either end of its swing).
        eq(true, GenuineBoss.movingOff(10, -2, 30, true, 1), "a box moving off across the arena is no threat");
        eq(true, GenuineBoss.movingOff(10, 2, 30, true, -3), "a box swinging back up beside him is no threat");
        eq(true, GenuineBoss.movingOff(0, 0, 24, true, -2), "the ball rising over his head at the end of its swing is no threat");
        eq(false, GenuineBoss.movingOff(0, -2, 0, false, 0), "a box on him still is");
        eq(false, GenuineBoss.movingOff(10, 2, 30, true, 3), "a box coming down at him still is");
        eq(false, GenuineBoss.movingOff(10, 2, 0, false, -1), "a charge at his height still is");
        // With the boss overhead, his spot keeps out from under every column it has come through,
        // and he never walks under one to reach it (Final Zone's crushing cylinders, 9360 and 9488).
        eq(9544, GenuineBoss.clearSpot(9607, new int[] {9360, 9488}, 9288, 9616, 9464), "spot clear of the cylinders on his side");
        eq(9432, GenuineBoss.clearSpot(9420, new int[] {9360, 9488}, 9288, 9616, 9464), "between the columns he stays between them");
        eq(9464, GenuineBoss.clearSpot(9607, new int[0], 9288, 9616, 9464), "with no column seen, the middle of the view");
        // A strike waits while a charge would reach him before it is back (Emerald Hill's drill car).
        eq(true, GenuineBoss.arrivesFirst(60, 2), "a charge 30 rows off arrives before the strike is back");
        eq(false, GenuineBoss.arrivesFirst(120, 2), "one 60 rows off does not");
        eq(false, GenuineBoss.arrivesFirst(20, 1), "a walk is no charge");
        // Once the attack he evaded has drawn back, a second charge at his level gets its own word
        // (the Death Egg Robot's second arm); while the first is still coming, it does not.
        eq(true, GenuineBoss.freshAttack(GenuineBoss.JUMP_AWAY_ROWS, 0, 8), "the second arm gets its own word");
        eq(false, GenuineBoss.freshAttack(GenuineBoss.JUMP_AWAY_ROWS - 1, 0, 8), "not while the first attack is still on him");
        eq(false, GenuineBoss.freshAttack(GenuineBoss.JUMP_AWAY_ROWS, 0, 1), "a walk is no fresh attack");
        eq(false, GenuineBoss.freshAttack(GenuineBoss.JUMP_AWAY_ROWS, 80, 8), "nor a box passing high above him");
        // Hit by a passing dash, he never runs ahead of it into the corner where it stops.
        eq(true, GenuineBoss.escapeAhead(-1, -8), "running left ahead of a dash going left");
        eq(false, GenuineBoss.escapeAhead(-1, 8), "running left away from a dash going right");
        eq(false, GenuineBoss.escapeAhead(-1, 0), "out from under a boss standing on him");
        // A hazard coming down raises a word only if its fall lands on him.
        eq(true, GenuineBoss.fallsNear(9500, 9510, 8, 0, 100, 4), "a plasma ball dropping on him");
        eq(true, GenuineBoss.fallsNear(9500, 9420, 8, 3, 100, 4), "a plasma ball angling in on him");
        eq(false, GenuineBoss.fallsNear(10623, 10864, 16, -1, 103, 3), "the ball sweeping down under the ship");
    }

    /** Falling hazards: he runs to the spot farthest from every landing point, never nearer to any. */
    public static void evadeFromFallingHazardsIsFarthestFromEveryLanding() {
        java.util.Random random = new java.util.Random(7);
        for (int trial = 0; trial < 400; trial++) {
            int lo = 9288, hi = 9640;
            int sx = lo + random.nextInt(hi - lo + 1);
            int[] landings = new int[1 + random.nextInt(4)];
            for (int i = 0; i < landings.length; i++) landings[i] = lo - 40 + random.nextInt(hi - lo + 80);
            int spot = GenuineBoss.safestSpot(sx, landings, lo, hi);
            String at = " (sx " + sx + ", landings " + java.util.Arrays.toString(landings) + ")";
            yes(spot >= lo && spot <= hi, "falling-hazard evade stays in the arena" + at);
            int before = Integer.MAX_VALUE, after = Integer.MAX_VALUE;
            for (int l : landings) { before = Math.min(before, Math.abs(sx - l)); after = Math.min(after, Math.abs(spot - l)); }
            yes(after + GenuineBoss.LANDING_STEP >= before, "falling-hazard evade never ends nearer a landing" + at);
        }
        eq(9640, GenuineBoss.safestSpot(9400, new int[] {9380, 9420}, 9288, 9640), "two balls landing on him: the far wall is safest");
    }

    /** After an evade no dodge reopens until the boss's own attack cycle moves on: one per attack. */
    public static void oneDodgePerBossAttackCycle() {
        int[] cycles = {0x0C00, 0x0C00, 0x0C00, 0x0C00, 0x0C00, 0x0A00, 0x0C01, 0x0C01, 0x0C01, 0x0C02, 0x0C02};
        var lock = new GenuineBoss.DodgeLock();
        java.util.Map<Integer, Integer> perCycle = new java.util.HashMap<>();
        int opened = 0;
        for (int cycle : cycles) {
            lock.observe(cycle);
            // A threat is closing on every row: the dodge word opens whenever the lock allows it, and is typed at once.
            if (lock.mayOpen()) {
                opened++;
                perCycle.merge(cycle, 1, Integer::sum);
                lock.evaded(cycle);
            }
        }
        for (var entry : perCycle.entrySet()) {
            yes(entry.getValue() <= 1, "at most one dodge in attack cycle 0x" + Integer.toHexString(entry.getKey()));
        }
        eq(4, opened, "one dodge for each attack cycle the boss started");
    }

    /** Dodge words stay 3-5 letters and avoid the locked phrase's next char and leads in use. */
    public static void dodgeWordSelectionIsShortAndAvoidsLockedNextAndLeadsInUse() {
        for (String word : BossFight.DODGE_WORDS.split(" ")) {
            yes(word.length() >= 3 && word.length() <= 5, "dodge word length 3..5: " + word);
        }
        var field = new TypingField(false);
        field.add(Prompt.of("spin dash", false, false), 100);
        field.add(Prompt.of("hop", false, false), 90);
        field.type("spin "); // locked next char is 'd'; 'h' is leadInUse
        var rng = new SplittableRandom(7);
        for (int i = 0; i < 40; i++) {
            String picked = BossFight.pickDodgeWord(field, rng, "duck", false);
            yes(picked.length() >= 3 && picked.length() <= 5, "picked length 3..5: " + picked);
            int lead = Prompt.of(picked, false, false).lead();
            yes(lead != 'd', "picked dodge word avoids locked next char 'd': " + picked);
            yes(lead != 'h', "picked dodge word avoids leadInUse 'h': " + picked);
        }
        for (int i = 0; i < 40; i++) {
            String picked = BossFight.pickDodgeWord(field, rng, "run hop zip dip", false);
            yes(picked.equals("run") || picked.equals("zip"), "3-letter pool avoids 'd' and 'h': " + picked);
        }
    }

    /** A dodge plate sharing an anchor with a parked boss plate shifts clear and stays on screen. */
    public static void dodgePlateOffsetsClearOfParkedBossPlate() {
        int minTop = 64, maxBottom = 200, viewW = 400;
        int minSpan = typinghog.art.Plates.HEIGHT + 2 + Hud.PLATE_CLEARANCE;

        // Same anchor as parked phrase (e.g. boss body is both aim and threat): shifts above with clearance.
        int resolved = Hud.resolveDodgeBottom(300, 30, 128, new int[] {300}, new int[] {84}, new int[] {128},
                viewW, minTop, maxBottom);
        yes(resolved >= minTop + typinghog.art.Plates.HEIGHT && resolved <= maxBottom,
                "dodge plate stays in vertical bounds: " + resolved);
        yes(Math.abs(resolved - 128) >= minSpan, "dodge plate clears parked plate: " + resolved);
        yes(resolved < 128, "prefers above when clear of HUD/question box: " + resolved);

        // Parked phrase right below question box: dodge cannot go above, so it shifts below instead.
        int below = Hud.resolveDodgeBottom(200, 30, 82, new int[] {200}, new int[] {84}, new int[] {82},
                viewW, minTop, maxBottom);
        yes(below >= minTop + typinghog.art.Plates.HEIGHT && below <= maxBottom,
                "below fallback stays on screen: " + below);
        yes(below - 82 >= minSpan, "below fallback clears parked plate: " + below);

        // Horizontally separated plates keep their natural anchor untouched.
        int separated = Hud.resolveDodgeBottom(100, 30, 128, new int[] {300}, new int[] {84}, new int[] {128},
                viewW, minTop, maxBottom);
        eq(128, separated, "non-overlapping dodge keeps natural bottom");
    }
}

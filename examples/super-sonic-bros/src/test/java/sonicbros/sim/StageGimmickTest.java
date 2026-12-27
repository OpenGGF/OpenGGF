package sonicbros.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.openggf.game.OscillationManager;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import sonicbros.content.Roster;
import sonicbros.content.StageLayouts;
import sonicbros.content.Stages;

/**
 * The stage gimmicks on their own, without a ROM: riders are carried by moving platforms,
 * bouncing platforms throw on the zone object's beat, bumpers throw away from their centre,
 * water slows and splashes, the hazards switch turns them off, and CPUs survive every stage.
 */
class StageGimmickTest {
    private final Roster roster = new Roster();
    private final List<Event> heard = new ArrayList<>();

    private Match match(Arena arena, Rules rules) {
        Match m = new Match(rules, arena, List.of(new Match.Entrant(roster.byId("sonic"), 0, 0, 0),
                new Match.Entrant(roster.byId("knuckles"), 0, 1, 0)), 1);
        while (m.countdown > 0) step(m, Pad.none());
        // Park Knuckles far away on the island so only Sonic meets the gimmick.
        m.fighters.get(1).x = 130;
        return m;
    }

    private void step(Match m, Pad p1) {
        m.step(new Pad[] {p1, Pad.none()});
        heard.addAll(m.events);
    }

    private boolean sounded(int sfx) {
        for (Event e : heard) if (e.type() == Event.SOUND && e.a() == sfx) return true;
        return false;
    }

    /** Drops Sonic from just above platform {@code i} and waits for him to land on it. */
    private Fighter dropOn(Match m, int i, double above, double speed) { return dropOn(m, i, above, speed, 0); }

    private Fighter dropOn(Match m, int i, double above, double speed, double launch) {
        Arena.Platform p = m.arena.platforms.get(i);
        Fighter f = m.fighters.get(0);
        f.x = (p.left(m.frame) + p.right(m.frame)) / 2;
        f.y = p.top(m.frame) - above;
        f.vx = 0;
        f.vy = speed;
        f.ly = launch;
        f.ground = -1;
        f.state = Fighter.State.AIR;
        for (int t = 0; t < 120 && f.ground != i + 1; t++) step(m, Pad.none());
        assertEquals(i + 1, f.ground, "Sonic lands on platform " + i);
        return f;
    }

    @Test void aLaserOpeningAnEggmanMonitorTriggersTheTrapOnTheShooter() {
        Match m = match(Arena.flat(288, true), new Rules());
        Fighter opener = m.fighters.getFirst();
        opener.spawn(-80, 1);
        var trap = new Item(Item.EGGMAN, 20, opener.y);
        m.items.add(trap);
        var laser = new Projectile.Def(Projectile.K_LASER, 7, 0, 0, 44, 5,
                Hit.of(0, 0, 0, 0, 5, 5, 25, 25, 20), null, 0, false, true, 2, false);
        m.projectiles.add(new Projectile(laser, opener, 13, opener.y - 10, 1));
        step(m, Pad.none());
        assertTrue(trap.dead);
        assertEquals(14.0, opener.damage, .001);
        assertEquals(0.0, m.fighters.get(1).damage, .001);
    }

    @Test void movingPlatformsCarryTheirRiderWithoutSlipping() {
        List<Motion> motions = List.of(new Motion.Swing(0x0A, 0x20, false, false), new Motion.Swing(0x1E, 0x40, false, true),
                new Motion.Swing(0x0A, 0x20, true, false), new Motion.Circle(64, 64, 1));
        for (Motion motion : motions) {
            Arena arena = Arena.flat(288, List.of(new Arena.Platform(-24, 24, -150, motion, null, false)), List.of(), null);
            Match m = match(arena, new Rules());
            Fighter f = dropOn(m, 0, 20, 0);
            Arena.Platform p = m.arena.platforms.get(0);
            double offset = f.x - p.left(m.frame);
            double minX = f.x, maxX = f.x, minY = f.y, maxY = f.y;
            for (int t = 0; t < 600; t++) {
                step(m, Pad.none());
                assertEquals(1, f.ground, motion + ": still riding at frame " + m.frame);
                assertEquals(p.top(m.frame), f.y, 1e-9, motion + ": feet on the surface at frame " + m.frame);
                assertEquals(offset, f.x - p.left(m.frame), 1e-9, motion + ": no slip at frame " + m.frame);
                minX = Math.min(minX, f.x);
                maxX = Math.max(maxX, f.x);
                minY = Math.min(minY, f.y);
                maxY = Math.max(maxY, f.y);
            }
            // The rider really travelled the object's path.
            assertTrue(maxX - minX > 40 || maxY - minY > 40, motion + " moved its rider " + (maxX - minX) + " x " + (maxY - minY));
        }
    }

    @Test void theSharedOscillatorsMatchTheEngines() {
        Oscillation mine = new Oscillation();
        OscillationManager.reset();
        try {
            for (int frame = 0; frame < 3000; frame++) {
                if (frame > 0) OscillationManager.update(frame);
                for (int i = 0; i < 16; i++) {
                    assertEquals(OscillationManager.getByte(i * 4), mine.at(2 + i * 4, frame), "oscillator " + i + " frame " + frame);
                }
            }
        } finally {
            OscillationManager.reset();
        }
        // Oscillating_table+$0A swings 64 pixels end to end, +$1E 128.
        int lo = 255, hi = 0;
        for (int frame = 0; frame < 2000; frame++) {
            lo = Math.min(lo, mine.at(0x0A, frame));
            hi = Math.max(hi, mine.at(0x0A, frame));
        }
        assertTrue(hi - lo >= 60 && hi - lo <= 66, "+$0A swing " + lo + ".." + hi);
    }

    @Test void stationaryFloatingPlatformDipsUnderItsRider() {
        Arena arena = Arena.flat(288, List.of(new Arena.Platform(-32, 32, -100, new Motion.Still(), null, true)), List.of(), null);
        Match m = match(arena, new Rules());
        Fighter f = dropOn(m, 0, 10, 0);
        for (int t = 0; t < 30; t++) step(m, Pad.none());
        // Platform_Stationary: $3A climbs to $40, the platform sits sin($40) >> 6 = 4 lower.
        assertEquals(-96, f.y, 1e-9, "the rider sank with the platform");
        f.y -= 40;
        f.ground = -1;
        f.state = Fighter.State.AIR;
        f.vy = -3;
        for (int t = 0; t < 4; t++) step(m, Pad.none());
        assertTrue(m.arena.platforms.get(0).sag < 4, "it rises again when left");
    }

    @Test void mushroomCapThrowsOnItsSixthFrameAndHarderAfterAFastFall() {
        Arena arena = Arena.flat(288, StageLayouts.parts(Stages.Layout.CAPS).platforms(), List.of(), null);
        Match m = match(arena, new Rules());
        Fighter f = dropOn(m, 0, 4, 1);
        double landed = f.y;
        int frames = 0;
        while (f.ground == 1) {
            step(m, Pad.none());
            frames++;
            if (f.ground == 1) assertEquals(landed + 10, f.y, 1e-9, "squashed: the rider sinks 10");
        }
        assertEquals(6, frames, "thrown on the sixth frame");
        assertTrue(sounded(Sfx.MUSHROOM_BOUNCE), "sfx_MushroomBounce");
        double top = f.y;
        while (f.vy + f.ly < 0) { step(m, Pad.none()); top = Math.min(top, f.y); }
        double gentle = landed - top;

        heard.clear();
        Match fast = match(Arena.flat(288, StageLayouts.parts(Stages.Layout.CAPS).platforms(), List.of(), null), new Rules());
        // Fighters fall no faster than about 4 pixels a frame, so only a knock down onto the
        // cap lands faster than $660: here a launch of 8.
        Fighter g = dropOn(fast, 0, 4, 1, 8);
        double gl = g.y;
        while (g.ground == 1) step(fast, Pad.none());
        double gt = g.y;
        while (g.vy + g.ly < 0) { step(fast, Pad.none()); gt = Math.min(gt, g.y); }
        assertTrue(gentle > 60, "a gentle landing is thrown " + gentle + " px");
        assertTrue(gl - gt > gentle + 20, "a fast fall is thrown higher: " + (gl - gt) + " vs " + gentle);
    }

    @Test void bouncyCloudHoldsItsRiderThenGivesBackTheirSpeed() {
        Arena arena = Arena.flat(288, StageLayouts.parts(Stages.Layout.CLOUDS).platforms(), List.of(), null);
        Match m = match(arena, new Rules());
        Arena.Platform p = m.arena.platforms.get(0);
        Fighter f = m.fighters.get(0);
        f.x = (p.left(m.frame) + p.right(m.frame)) / 2 - 20;
        f.y = p.top(m.frame) - 4;
        f.vx = 0.5;
        f.vy = 1;
        f.ground = -1;
        f.state = Fighter.State.AIR;
        while (f.ground != 1) step(m, Pad.none());
        assertEquals(0, f.vx, 1e-9, "the cloud stops its rider");
        double top = p.y();
        List<Double> sink = new ArrayList<>();
        while (f.ground == 1) {
            step(m, Pad.none());
            if (f.ground == 1) sink.add(f.y - top);
        }
        // byte_4669F's $A, then byte_46698 by the countdown: $12, $16, $17, $16, $12; the throw
        // comes on the seventh frame (its $A).
        assertEquals(List.of(10.0, 18.0, 22.0, 23.0, 22.0, 18.0), sink, "the cloud sinks under its rider");
        assertTrue(sounded(Sfx.BOUNCY), "sfx_Bouncy");
        assertTrue(f.vx > 0.4, "the run speed comes back: " + f.vx);
        assertTrue(f.vy < -6, "thrown at $700: " + f.vy);
    }

    @Test void bumpersThrowAwayFromTheirCentreAtSevenPixelsAFrame() {
        Arena arena = Arena.flat(288, List.of(), List.of(new Arena.Bumper(0, -80, 0, 0, 1)), null);
        Match m = match(arena, new Rules());
        Fighter f = m.fighters.get(0);
        f.x = 14;
        f.y = -80 + f.height() / 2 + 6;
        f.vx = f.vy = 0;
        f.ground = -1;
        f.state = Fighter.State.AIR;
        step(m, Pad.none());
        assertTrue(sounded(Sfx.BUMPER), "sfx_Bumper");
        assertEquals(7.0, Math.hypot(f.lx, f.ly), 0.2, "thrown at $700");
        assertTrue(f.lx > 0, "thrown away (right): " + f.lx);
        heard.clear();
        for (int t = 0; t < 30; t++) step(m, Pad.none());
        assertTrue(f.x > 60, "carried clear of the bumper: " + f.x);
        // An orbiting bumper circles its home 64 pixels out.
        Arena.Bumper orbit = new Arena.Bumper(0, -124, 64, 0, 1);
        assertEquals(64, orbit.x(0), 1e-9);
        assertEquals(-124 + 64, orbit.y(64), 1e-9);
    }

    @Test void waterHalvesTheRunAndSplashesOnTheWayIn() {
        Arena.Water deep = new Arena.Water(-60, -60, 600, 600, 1);
        double dry = runSpeed(Arena.flat(288, List.of(), List.of(), null));
        double wet = runSpeed(Arena.flat(288, List.of(), List.of(), deep));
        assertEquals(dry / 2, wet, dry * 0.05, "Sonic_InWater halves top speed");

        heard.clear();
        Match m = match(Arena.flat(288, List.of(), List.of(), new Arena.Water(-30, -30, 600, 600, 1)), new Rules());
        Fighter f = m.fighters.get(0);
        f.x = 0;
        f.y = -120;
        f.vy = 4;
        f.ground = -1;
        f.state = Fighter.State.AIR;
        while (!f.underwater) step(m, Pad.none());
        assertTrue(sounded(Sfx.SPLASH), "sfx_Splash on the way in");
        assertTrue(f.vy < 2, "the fall is quartered: " + f.vy);
    }

    @Test void waterRisesAfterAWarningAndDrainsAgain() {
        Arena.Water w = StageLayouts.parts(Stages.Layout.FLOOD).water();
        assertEquals(56, w.level(0), 1e-9, "calm below the floor");
        assertTrue(w.warns(w.calm() - w.warn()), "a warning before it rises");
        assertEquals(56 - 30, w.level(w.calm() + 30), 1e-9, "one pixel a frame");
        assertEquals(-24, w.level(w.calm() + 80 + 10), 1e-9, "up over the floor");
        assertEquals(56, w.level(w.period()), 1e-9, "and back down");
    }

    @Test void hazardsOffLeavesTheMovingPlatformsButNoBumpersWaterOrBounces() {
        Rules rules = new Rules();
        rules.stageHazards = false;
        for (Stages.Layout layout : Stages.Layout.values()) {
            StageLayouts.Parts parts = StageLayouts.parts(layout);
            Match m = match(Arena.flat(288, parts.platforms(), parts.bumpers(), parts.water()), rules);
            assertTrue(m.arena.bumpers.isEmpty(), layout + " bumpers");
            assertNull(m.arena.water, layout + " water");
            for (Arena.Platform p : m.arena.platforms) assertNull(p.bounce(), layout + " bounce");
            assertEquals(parts.platforms().size(), m.arena.platforms.size(), layout + " platforms stay");
        }
    }

    /**
     * Level-9 CPUs on every layout with hazards on: self-destructs (falls nobody caused) stay
     * as rare as on a plain stage, and every match ends.
     */
    @Test void cpusSurviveEveryGimmick() {
        for (Stages.Layout layout : Stages.Layout.values()) {
            StageLayouts.Parts parts = StageLayouts.parts(layout);
            int falls = 0;
            int sds = 0;
            int met = 0;
            for (int g = 0; g < 6; g++) {
                Rules rules = new Rules();
                rules.itemFrequency = 0;
                rules.stocks = 2;
                String[] ids = {"sonic", "tails", "knuckles", "robotnik", "mecha", "eggrobo", "rhinobot"};
                Match m = new Match(rules, Arena.flat(288, parts.platforms(), parts.bumpers(), parts.water()),
                        List.of(new Match.Entrant(roster.byId(ids[g % ids.length]), 0, 0, 9),
                                new Match.Entrant(roster.byId(ids[(g + 2) % ids.length]), 0, 1, 9)), 7919L * g + layout.ordinal());
                Pad[] pads = {Pad.none(), Pad.none()};
                int f = 0;
                while (!m.over && f < 60 * 60 * 8) {
                    m.step(pads);
                    f++;
                    for (Event e : m.events) {
                        if (e.type() == Event.BUMP || e.type() == Event.SOUND && (e.a() == Sfx.MUSHROOM_BOUNCE || e.a() == Sfx.BOUNCY)) met++;
                    }
                    for (Fighter fi : m.fighters) if (fi.underwater && fi.grounded()) met++;
                }
                assertTrue(m.over, layout + " match " + g + " finished");
                for (Fighter fi : m.fighters) { falls += fi.falls; sds += fi.selfDestructs; }
            }
            System.out.printf("%-12s falls %3d self-destructs %2d gimmick meetings %5d%n", layout, falls, sds, met);
            if (!parts.bumpers().isEmpty() || parts.water() != null || parts.platforms().stream().anyMatch(p -> p.bounce() != null)) {
                assertTrue(met > 10, layout + ": the CPUs met the gimmick (" + met + ")");
            }
            assertTrue(sds <= Math.max(1, falls * 0.1), layout + ": self-destructs " + sds + " of " + falls + " falls");
        }
    }

    private double runSpeed(Arena arena) {
        heard.clear();
        Match m = match(arena, new Rules());
        Fighter f = m.fighters.get(0);
        f.x = -120;
        double best = 0;
        for (int t = 0; t < 60; t++) {
            step(m, new Pad(Pad.RIGHT, 0));
            best = Math.max(best, Math.abs(f.vx));
        }
        return best;
    }

    @Test void throwsReleaseInTheChosenDirectionFromEitherSide() {
        for (int facing : new int[]{-1, 1}) for (int direction : new int[]{-1, 1}) {
            var m = match(Arena.flat(288, false), new Rules());
            Fighter f = m.fighters.getFirst(), victim = m.fighters.getLast();
            f.facing = facing;
            f.grab(victim);
            f.timer = 7;
            f.step(new Pad(direction < 0 ? Pad.LEFT : Pad.RIGHT, 0));
            for (int i = 0; i < 60 && f.holding != null; i++) f.step(Pad.none());
            assertNull(f.holding);
            assertEquals(direction, victim.pendingLaunchDirection);
        }
    }

    @Test void attackBufferedWhileDownSurvivesUntilGetUp() {
        Fighter f = match(Arena.flat(288, false), new Rules()).fighters.getFirst();
        f.state = Fighter.State.LYING;
        f.timer = 7;
        f.step(new Pad(Pad.ATTACK, Pad.ATTACK));
        for (int i = 0; i < 3; i++) f.step(Pad.none());
        assertEquals(FighterDef.Slot.GETUP_ATTACK, f.moveSlot);
    }

    @Test void climbAndRollVacateTheLedge() {
        for (int button : new int[]{Pad.RIGHT, Pad.SHIELD}) {
            var m = match(Arena.flat(288, false), new Rules());
            Fighter f = m.fighters.getFirst();
            m.ledgeOwner[0] = f;
            f.state = Fighter.State.LEDGE;
            f.ledgeSide = -1;
            f.timer = 9;
            f.step(new Pad(button, button));
            assertEquals(button == Pad.RIGHT ? Fighter.State.LEDGE_CLIMB : Fighter.State.LEDGE_ROLL, f.state);
            assertNull(m.ledgeOwner[0]);
        }
    }

    @Test void secondSpinDashGetsItsOwnAirTime() {
        Fighter f = match(Arena.flat(288, false), new Rules()).fighters.getFirst();
        for (int attempt = 0; attempt < 2; attempt++) {
            f.spawn(0, 1);
            f.startMove(FighterDef.Slot.SSPEC);
            f.moveFrame = f.move.loopTo;
            f.ground = -1;
            f.y = -140;
            f.step(Pad.none());
            assertTrue(f.rolling);
            for (int i = 1; i <= 14; i++) f.step(Pad.none());
            assertEquals(Fighter.State.AIR, f.state);
        }
    }
}

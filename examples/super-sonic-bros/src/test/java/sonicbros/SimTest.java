package sonicbros;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import sonicbros.content.Roster;
import sonicbros.sim.Arena;
import sonicbros.sim.Event;
import sonicbros.sim.Fighter;
import sonicbros.sim.FighterDef;
import sonicbros.sim.Knockback;
import sonicbros.sim.Match;
import sonicbros.sim.Pad;
import sonicbros.sim.Rules;

/** The fight simulation on its own, without a ROM: determinism, launches, KOs and the modes. */
class SimTest {
    private final Roster roster = new Roster();

    private Match cpuMatch(String a, String b, Rules rules, long seed) {
        return new Match(rules, Arena.flat(288, true), List.of(new Match.Entrant(roster.byId(a), 0, 0, 9),
                new Match.Entrant(roster.byId(b), 0, 1, 9)), seed);
    }

    private static int run(Match m, int limit) {
        Pad[] pads = new Pad[m.fighters.size()];
        java.util.Arrays.fill(pads, Pad.none());
        int f = 0;
        while (!m.over && f < limit) { m.step(pads); f++; }
        return f;
    }

    @Test void sameSeedSameMatch() {
        Rules rules = new Rules();
        rules.stocks = 1;
        Match a = cpuMatch("sonic", "knuckles", rules, 42);
        Match b = cpuMatch("sonic", "knuckles", rules, 42);
        int fa = run(a, 60 * 60 * 6);
        int fb = run(b, 60 * 60 * 6);
        assertEquals(fa, fb, "frames to decide");
        for (int i = 0; i < 2; i++) {
            assertEquals(a.fighters.get(i).damage, b.fighters.get(i).damage, 1e-9);
            assertEquals(a.fighters.get(i).placement, b.fighters.get(i).placement);
        }
    }

    @Test void countdownSoundsLikeTheDeathEggTunnelLauncher() {
        Match m = cpuMatch("sonic", "knuckles", new Rules(), 1);
        Pad[] pads = {Pad.none(), Pad.none()};
        java.util.List<String> heard = new java.util.ArrayList<>();
        while (m.countdown > 0) {
            m.step(pads);
            for (Event e : m.events) {
                if (e.type() == Event.SOUND) heard.add(m.countdown + ":" + Integer.toHexString(e.a()));
            }
        }
        // sfx_LaunchReady ($A7) on 3, 2 and 1, sfx_LaunchGo ($AD) on GO
        assertEquals(List.of("160:a7", "110:a7", "60:a7", "10:ad"), heard);
    }

    @Test void knockbackGrowsWithDamageAndShrinksWithWeight() {
        double low = Knockback.of(12, 20, 100, 30, 100);
        double high = Knockback.of(12, 120, 100, 30, 100);
        double heavy = Knockback.of(12, 120, 130, 30, 100);
        assertTrue(high > low * 1.8, "damage makes launches bigger");
        assertTrue(heavy < high, "weight resists");
    }

    @Test void everyFighterHasEveryMove() {
        for (FighterDef d : roster.all()) {
            for (FighterDef.Slot s : FighterDef.Slot.values()) {
                assertTrue(d.move(s) != null, d.id + " has " + s);
            }
            assertTrue(d.forwardThrow != null && d.backThrow != null && d.upThrow != null && d.downThrow != null);
        }
    }

    @Test void humanCanWalkJumpAndAttack() {
        Rules rules = new Rules();
        rules.itemFrequency = 0;
        Match m = new Match(rules, Arena.flat(288, true), List.of(new Match.Entrant(roster.byId("sonic"), 0, 0, 0),
                new Match.Entrant(roster.byId("knuckles"), 0, 1, 0)), 1);
        Pad[] idle = {Pad.none(), Pad.none()};
        while (m.countdown > 0) m.step(idle);
        Fighter s = m.fighters.get(0);
        double x0 = s.x;
        Pad p = Pad.none();
        for (int i = 0; i < 30; i++) { p = p.then(Pad.RIGHT); m.step(new Pad[] {p, Pad.none()}); }
        assertTrue(s.x > x0 + 40, "ran right");
        p = p.then(Pad.JUMP);
        m.step(new Pad[] {p, Pad.none()});
        for (int i = 0; i < 10; i++) { p = p.then(Pad.JUMP); m.step(new Pad[] {p, Pad.none()}); }
        assertTrue(s.y < -30, "jumped");
        for (int i = 0; i < 80; i++) { p = p.then(0); m.step(new Pad[] {p, Pad.none()}); }
        assertTrue(s.grounded(), "landed");
        p = p.then(Pad.ATTACK);
        m.step(new Pad[] {p, Pad.none()});
        assertEquals(Fighter.State.ATTACK, s.state, "attacked");
    }

    @Test void stocksRunOutAndTheMatchEnds() {
        Rules rules = new Rules();
        rules.stocks = 2;
        rules.itemFrequency = 2;
        Match m = cpuMatch("tails", "robotnik", rules, 7);
        int kos = 0;
        Pad[] pads = {Pad.none(), Pad.none()};
        for (int f = 0; f < 60 * 60 * 8 && !m.over; f++) {
            m.step(pads);
            for (Event e : m.events) if (e.type() == Event.KO || e.type() == Event.STAR_KO) kos++;
        }
        assertTrue(m.over, "a two-stock match ends");
        assertTrue(kos >= 2, "at least two KOs");
        assertEquals(1, m.winners().size());
    }

    @Test void finalFallCountsBeforeTimePlacements() {
        Rules rules = new Rules();
        rules.mode = Rules.Mode.TIME;
        Match m = new Match(rules, Arena.flat(288, false), List.of(
                new Match.Entrant(roster.byId("sonic"), 0, 0, 0),
                new Match.Entrant(roster.byId("tails"), 0, 1, 0)), 3);
        m.countdown = 0;
        m.framesLeft = 1;
        Fighter leader = m.fighters.getFirst();
        Fighter rival = m.fighters.getLast();
        rival.score = -1;
        leader.x = m.arena.blastLeft + 1;
        leader.ground = -1;
        leader.state = Fighter.State.AIR;
        leader.vx = -3;
        m.step(new Pad[] {Pad.none(), Pad.none()});
        assertEquals(-1, leader.score);
        assertTrue(m.suddenDeath);
        assertEquals(Match.COUNTDOWN, m.countdown);
        assertEquals(300.0, leader.damage);
    }

    @Test void timeModeScoresKos() {
        Rules rules = new Rules();
        rules.mode = Rules.Mode.TIME;
        rules.minutes = 2;
        Match m = cpuMatch("sonic", "mecha", rules, 3);
        run(m, 60 * 60 * 5);
        assertTrue(m.over, "time runs out (or sudden death decides)");
        Fighter w = m.winners().get(0);
        assertEquals(1, w.placement);
    }

    @Test void timeTieDiscardsPendingLaunch() {
        Rules rules = new Rules();
        rules.mode = Rules.Mode.TIME;
        Match m = new Match(rules, Arena.flat(288, false), List.of(
                new Match.Entrant(roster.byId("sonic"), 0, 0, 0),
                new Match.Entrant(roster.byId("tails"), 0, 1, 0)), 7);
        Fighter f = m.fighters.getFirst();
        f.state = Fighter.State.HITSTUN;
        f.hitlag = 4;
        f.frozenUntilLaunch = 1;
        f.pendingKb = 100;
        f.pendingAngle = 60;
        f.pendingLaunchDirection = 1;
        f.lastHitBy = m.fighters.getLast();
        m.countdown = 0;
        m.framesLeft = 1;
        m.step(new Pad[] {Pad.none(), Pad.none()});
        assertTrue(m.suddenDeath);
        assertEquals(0, f.hitlag);
        assertEquals(0, f.frozenUntilLaunch);
        assertTrue(f.lastHitBy == null);
        run(m, Match.COUNTDOWN + 6);
        assertTrue(f.grounded());
        assertEquals(0.0, f.ly);
    }

    @Test void staminaModeEndsAtZero() {
        Rules rules = new Rules();
        rules.mode = Rules.Mode.STAMINA;
        rules.stamina = 60;
        Match m = cpuMatch("knuckles", "eggrobo", rules, 5);
        run(m, 60 * 60 * 6);
        assertTrue(m.over);
    }

    @Test void suddenDeathPreservesNonFinalistScores() {
        for (int fourth : new int[] {-1, -2}) {
            Rules rules = new Rules();
            rules.mode = Rules.Mode.TIME;
            Match m = new Match(rules, Arena.flat(288, false), List.of(
                    new Match.Entrant(roster.byId("sonic"), 0, 0, 0),
                    new Match.Entrant(roster.byId("tails"), 0, 1, 0),
                    new Match.Entrant(roster.byId("robotnik"), 0, 2, 0),
                    new Match.Entrant(roster.byId("eggrobo"), 0, 3, 0)), 11);
            m.fighters.get(2).score = -2;
            m.fighters.get(3).score = fourth;
            m.countdown = 0;
            m.framesLeft = 1;
            run(m, 1);
            assertTrue(m.suddenDeath);
            m.countdown = 0;
            Fighter runnerUp = m.fighters.get(1);
            runnerUp.state = Fighter.State.AIR;
            runnerUp.ground = -1;
            runnerUp.x = m.arena.blastLeft - 10;
            run(m, 1);
            assertTrue(m.over);
            assertEquals(1, m.fighters.get(0).placement);
            assertEquals(2, runnerUp.placement);
            assertEquals(3, m.fighters.get(3).placement);
            assertEquals(fourth == -2 ? 3 : 4, m.fighters.get(2).placement);
        }
    }

    @Test void fourFighterTeamBattle() {
        Rules rules = new Rules();
        rules.teams = true;
        rules.stocks = 1;
        Match m = new Match(rules, Arena.flat(288, true), List.of(
                new Match.Entrant(roster.byId("sonic"), 0, 0, 7), new Match.Entrant(roster.byId("tails"), 0, 0, 7),
                new Match.Entrant(roster.byId("robotnik"), 0, 1, 7), new Match.Entrant(roster.byId("eggrobo"), 0, 1, 7)), 11);
        run(m, 60 * 60 * 8);
        assertTrue(m.over);
        int team = m.winners().get(0).team;
        for (Fighter f : m.winners()) assertEquals(team, f.team, "a whole team wins together");
    }
}

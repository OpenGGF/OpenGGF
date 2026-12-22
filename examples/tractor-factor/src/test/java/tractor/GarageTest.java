package tractor;

import com.openggf.game.ShieldType;
import com.openggf.mods.run.RunHandle;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class GarageTest {
    static RunHandle.PlayerMotion motion(int angle, boolean air) {
        return new RunHandle.PlayerMotion(angle & 255, 0x600, 0, 0, 19, air, false, false, false, false, false, false);
    }

    @Test void onlyAnUnbrokenGroundedLoopPaysOutInEitherDirection() {
        var p = new Player();
        var g = new Garage(false, 0);
        for (int sign : new int[]{1, -1}) {
            for (int i = 0; i <= 32; i++) g.step(p, i, motion(sign * i * 8, false));
            assertEquals(1, g.circleBonus());
        }
        for (int i = 0; i <= 96; i++) {
            g.step(p, i, motion(i * 8, i % 32 == 15));
        }
        for (int i = -15; i <= 15; i++) g.step(p, i, motion((15 - Math.abs(i)) * 8, false));
        for (int i : new int[]{0, 64, 128, 192, 0}) g.step(p, i, motion(i, false));
        // An asteroid can spin a flying player through several turns with the air flag clear.
        for (int i = 0; i <= 32; i++) {
            var spin = new RunHandle.PlayerMotion(i * 16 & 255, 0x1000, 0, 0, 19,
                    false, false, false, false, false, true, true);
            g.step(p, i, spin);
        }
        assertEquals(2, p.rings);
        assertEquals(0, g.circleBonus());
        assertEquals(0, g.collected(), "machine bonuses cannot buy upgrades");
    }

    static final class Player implements RunHandle {
        int rings, requests;
        boolean canBoost = true;
        ShieldType shield;
        @Override public boolean boostPlayer() { requests++; return canBoost; }
        @Override public int playerRings() { return rings; }
        @Override public ShieldType playerShield() { return shield; }
        @Override public void setPlayerLoadout(int n, ShieldType s) { rings = n; shield = s; }
        @Override public boolean isActive() { return true; }
        @Override public void retry() { fail("unexpected restart"); }
        @Override public void spectate(boolean active, int dx, int dy) { fail("unexpected spectator"); }
        @Override public void leave() { fail("unexpected leave"); }
    }

    @Test void onlyPoweredStepsSpendFuelAndOnlyRealPickupsTopItUp() {
        var player = new Player();
        var g = new Garage(true, 0);
        var tank = g.nitro;
        var flat = motion(0, false);
        tank.controls(false, false);
        tank.controls(true, false);
        for (int i = 0; i < 30; i++) {
            tank.request(player, false);
            g.step(player, i, flat);
        }
        assertEquals(180, tank.fuel());
        player.rings = 5;
        tank.request(player, false);
        g.step(player, 30, flat);
        assertEquals(222, tank.fuel());
        assertTrue(tank.active());
        tank.controls(false, false);
        for (int i = 31; i < 71; i++) {
            tank.request(player, false);
            g.step(player, i, flat);
            if (g.choosing()) {
                if (g.cover()) g.toggle();
                g.confirm();
            }
        }
        assertEquals(10, player.rings, "the corn drill pays five bonus rings");
        assertEquals(262, tank.fuel(), "only passive refill since the pickup");
        assertEquals(5, g.collected());
    }

    @Test void releaseToRestartAfterMenusFocusLossOrAnEmptyTank() {
        var player = new Player();
        var tank = new Nitro();
        for (boolean menu : new boolean[]{true, false}) {
            tank.controls(false, false);
            tank.controls(true, menu);
            tank.request(player, !menu);
            tank.controls(true, false);
            tank.request(player, false);
            tank.step(0);
            assertFalse(tank.active());
            assertTrue(tank.lift());
            assertEquals(0, player.requests);
        }
        tank.controls(false, false);
        tank.controls(true, false);
        tank.request(player, false);
        assertEquals(Nitro.CAPACITY, tank.fuel(), "admission is not an executed step");
        player.canBoost = false;
        tank.request(player, false);
        tank.step(0);
        assertFalse(tank.active());
        player.canBoost = true;
        for (int i = 0; i < 90; i++) {
            tank.request(player, false);
            tank.step(0);
            assertTrue(tank.active());
        }
        assertEquals(0, tank.fuel());
        assertTrue(tank.lift());
        for (int i = 0; i < 270; i++) {
            tank.controls(true, false);
            tank.request(player, false);
            tank.step(0);
            assertFalse(tank.active());
        }
        assertEquals(Nitro.CAPACITY, tank.fuel());
        tank.controls(false, false);
        tank.controls(true, false);
        tank.request(player, false);
        tank.step(0);
        assertEquals(1, tank.firing());
    }

    @Test void oneBigPickupStillGetsEveryVisitAndEveryCombination() {
        Set<Integer> builds = new HashSet<>();
        for (int mask = 0; mask < 64; mask++) {
            var player = new Player();
            var g = new Garage(true, 0);
            player.rings = 75;
            int arrivals = 0, salutes = 0;
            for (int t = 0; t < 6 * (Garage.GONE + 1); t++) {
                g.step(player, t, motion(0, false));
                if (g.choosing()) {
                    arrivals++;
                    assertEquals(Garage.ARRIVE, g.time());
                    assertFalse(g.service(t));
                    assertEquals(Garage.ARRIVE, g.time());
                    if (g.cover() != ((mask & (1 << g.installed())) != 0)) g.toggle();
                    g.confirm();
                }
                if (g.time() == Garage.THUMBS) {
                    salutes++;
                    assertEquals(salutes, g.installed(), "salute follows the fit");
                }
            }
            assertFalse(g.visiting());
            assertEquals(6, arrivals);
            assertEquals(6, salutes);
            assertEquals(7, g.level());
            assertEquals(75, g.collected());
            assertEquals(75 + 5 * (6 - Integer.bitCount(mask)), player.rings);
            assertEquals(Math.max(0, Integer.bitCount(mask) - 1), g.spares());
            assertEquals(mask, g.guards());
            builds.add(g.guards());
        }
        assertEquals(64, builds.size());
    }

    @Test void spillsDoNotRemoveProgressAndBonusesDoNotBuyTheNextUpgrade() {
        var p = new Player();
        var g = new Garage(true, 20);
        p.rings = 24;
        g.step(p, 0, motion(0, false));
        p.rings = 0;
        g.step(p, 1, motion(0, false));
        assertFalse(g.visiting());
        assertEquals(4, g.collected());
        p.rings = 1;
        for (int t = 0; t <= Garage.GONE; t++) {
            g.step(p, t, motion(0, false));
            if (g.choosing()) {
                if (g.cover()) g.toggle();
                g.confirm();
            }
        }
        assertEquals(5, g.collected());
        assertEquals(6, p.rings);
        p.rings += 5;
        g.step(p, 99, motion(0, false));
        assertEquals(10, g.collected());
        assertEquals(12, p.rings);
        g.step(p, 100, motion(0, false));
        assertEquals(10, g.collected());
        assertFalse(g.visiting());
        assertEquals(1, g.installed());
    }

    @Test void aNativeShieldIsNeverReplacedAndSparesDeployOneAtATime() {
        var p = new Player();
        var g = new Garage(true, 0);
        p.shield = ShieldType.FIRE;
        p.rings = 12;
        for (int t = 0; t < 2 * (Garage.GONE + 1); t++) {
            g.step(p, t, motion(0, false));
            if (g.choosing()) {
                if (!g.cover()) g.toggle();
                g.confirm();
            }
        }
        assertEquals(ShieldType.FIRE, p.shield);
        assertEquals(2, g.spares());
        p.shield = null;
        g.step(p, 200, motion(0, false));
        g.step(p, 201, motion(0, false));
        assertEquals(1, g.spares());
        assertEquals(ShieldType.BASIC, p.shield);
        p.shield = null;
        g.step(p, 202, motion(0, false));
        assertEquals(0, g.spares());
        assertEquals(ShieldType.BASIC, p.shield);
    }

    @Test void theLastRingsStillGetServicedAfterTheActHasReturned() {
        var p = new Player();
        var g = new Garage(false, 0);
        p.rings = 22;
        g.step(p, 0, motion(0, false));
        for (int t = 1; t < 500; t++) g.service(t);
        assertEquals(3, g.installed());
        assertFalse(g.visiting());
        assertFalse(g.waiting());
        assertEquals(22, p.rings);
    }
}

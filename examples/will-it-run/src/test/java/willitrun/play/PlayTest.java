// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.play;

import static org.junit.jupiter.api.Assertions.*;
import static willitrun.core.Fixed.FRACUNIT;
import static willitrun.info.Things.*;
import static willitrun.world.Defs.*;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;
import willitrun.info.States;
import willitrun.world.Mobj;
import willitrun.world.Player;

/** Movement, combat and items in a hand-built room. The demos in the game package prove exactness. */
class PlayTest {
    private static final int RUN = 50;

    @Test void walksUpALowStepButNotAHighOne() throws IOException {
        TinyLevel low = new TinyLevel(24);
        low.step.special = 1;
        Player player = low.spawnPlayer(128, 100, 0);
        player.cmd.forwardmove = RUN;
        low.tic(35);
        assertSame(low.east, player.mo.subsector.sector);
        assertEquals(24 * FRACUNIT, player.mo.z);
        assertEquals(List.of(low.step), low.crossed);

        TinyLevel high = new TinyLevel(25);
        high.step.special = 1;
        player = high.spawnPlayer(128, 100, 0);
        player.cmd.forwardmove = RUN;
        high.tic(35);
        assertSame(high.west, player.mo.subsector.sector);
        assertTrue(player.mo.x <= (256 - 16) * FRACUNIT, "stops a radius short of the step");
        assertTrue(high.crossed.isEmpty());
    }

    @Test void slidesAlongASlantedWall() throws IOException {
        TinyLevel room = new TinyLevel(0);
        Player player = room.spawnPlayer(-100, 0, 270); // walks south into the corner's slant
        player.cmd.forwardmove = RUN;
        room.tic(35);
        assertTrue(player.mo.x > -60 * FRACUNIT, "pushed east along the wall, x=" + player.mo.x / FRACUNIT);
        // The wall runs along x + y = -256; the player's box keeps its corner in front of it.
        assertTrue(player.mo.x + player.mo.y >= (-256 + 32) * FRACUNIT);
    }

    @Test void aPistolShotHurtsWakesAndKills() throws IOException {
        TinyLevel room = new TinyLevel(0);
        Player player = room.spawnPlayer(-100, 100, 0);
        Mobj zombie = room.spawn(200, 100, MT_POSSESSED);
        room.tic(40); // the pistol comes up
        player.cmd.buttons = BT_ATTACK;
        room.tic(8);
        assertEquals(49, player.ammo[AM_CLIP]);
        assertTrue(zombie.health < 20 && zombie.health >= 5, "one accurate bullet does 5-15, health=" + zombie.health);
        assertSame(player.mo, zombie.target);

        room.tic(35 * 10);
        assertTrue(zombie.health <= 0);
        assertEquals(1, player.killcount);
        assertEquals(0, zombie.flags & (MF_SHOOTABLE | MF_SOLID));
        assertTrue(finds(room, MT_CLIP), "a zombieman drops his clip");
    }

    @Test void picksUpWhatItNeedsAndLeavesTheRest() throws IOException {
        TinyLevel room = new TinyLevel(0);
        Player player = room.spawnPlayer(0, 100, 0);
        room.spawn(60, 100, MT_MISC10); // a stimpack
        room.spawn(120, 100, MT_SHOTGUN);
        player.cmd.forwardmove = RUN;
        room.tic(20);
        assertTrue(finds(room, MT_MISC10), "a healthy player leaves the stimpack");
        assertFalse(finds(room, MT_SHOTGUN));
        assertTrue(player.weaponowned[WP_SHOTGUN]);
        assertEquals(8, player.ammo[AM_SHELL]);
        assertEquals("You got the shotgun!", player.message);
    }

    @Test void aRocketHurtsEveryoneNearIt() throws IOException {
        TinyLevel room = new TinyLevel(0);
        Player player = room.spawnPlayer(-200, 100, 0);
        Mobj first = room.spawn(100, 100, MT_BRUISER), second = room.spawn(100, 160, MT_BRUISER);
        room.play.mobjs.spawnPlayerMissile(player.mo, MT_ROCKET);
        room.tic(20);
        assertTrue(first.health < 1000 - 128, "hit and blast, health=" + first.health);
        assertTrue(second.health < 1000 && second.health > 1000 - 128, "blast only, health=" + second.health);
        assertEquals(100, player.health);
    }

    @Test void aSnugCeilingCrushes() throws IOException {
        TinyLevel room = new TinyLevel(0);
        room.west.blockbox[BOXTOP] = room.level.blockHeight - 1;
        room.west.blockbox[BOXRIGHT] = room.level.blockWidth - 1;
        Player player = room.spawnPlayer(0, 100, 0);
        room.west.ceilingheight = 56 * FRACUNIT;
        assertFalse(room.play.changeSector(room.west, true));
        room.west.ceilingheight = 55 * FRACUNIT;
        assertTrue(room.play.changeSector(room.west, true));
        assertEquals(90, player.health);
    }

    @Test void dyingClosesTheMap() throws IOException {
        TinyLevel room = new TinyLevel(0);
        Player player = room.spawnPlayer(0, 100, 0);
        room.doom.game.automapActive = true;
        room.play.damage(player.mo, null, null, 99);
        assertTrue(room.doom.game.automapActive);
        room.play.damage(player.mo, null, null, 1);
        assertEquals(PST_DEAD, player.playerstate);
        assertFalse(room.doom.game.automapActive);
    }

    @Test void nightmareSpeedIsUndoneByTheNextGame() throws IOException {
        TinyLevel room = new TinyLevel(0);
        int tics = room.doom.info.states[States.S_SARG_RUN1].tics, speed = room.doom.info.things[MT_TROOPSHOT].speed;
        room.doom.game.skill = 4;
        room.play.levelStarting();
        room.play.levelStarting();
        assertEquals(tics / 2, room.doom.info.states[States.S_SARG_RUN1].tics);
        assertEquals(20 * FRACUNIT, room.doom.info.things[MT_TROOPSHOT].speed);
        room.doom.game.skill = 2;
        room.play.levelStarting();
        assertEquals(tics, room.doom.info.states[States.S_SARG_RUN1].tics);
        assertEquals(speed, room.doom.info.things[MT_TROOPSHOT].speed);
    }

    private static boolean finds(TinyLevel room, int type) {
        for (var t = room.level.thinkers.cap.next; t != room.level.thinkers.cap; t = t.next)
            if (t instanceof Mobj m && !m.removed && m.type == type) return true;
        return false;
    }
}

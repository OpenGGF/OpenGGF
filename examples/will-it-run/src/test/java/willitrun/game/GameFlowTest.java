// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import willitrun.api.Event;
import willitrun.core.Fixed;
import willitrun.core.Screen;
import willitrun.world.Defs;
import willitrun.world.GameState;

/** What happens between and around levels, with every picture drawn along the way. */
class GameFlowTest {
    private final Runs.MemoryStore files = new Runs.MemoryStore();
    private final Screen small = new Screen(320, 200), wide = new Screen(528, 224);
    private DoomApp app;
    private GameState game;
    private int tics;

    @BeforeEach
    void start() {
        app = Runs.app(Runs.wad(), files);
        game = app.doom().game;
    }

    private void tic() {
        app.tic();
        // One size at a time: a change of size ends a melt.
        if (tics++ % 4 == 0) app.draw(tics % 4000 < 2000 ? wide : small, Fixed.FRACUNIT / 2);
    }

    private void until(String what, int limit, BooleanSupplier done) {
        for (int i = 0; i < limit; i++) {
            if (done.getAsBoolean()) return;
            tic();
        }
        assertTrue(done.getAsBoolean(), what + " did not happen in " + limit + " tics");
    }

    private void newGame(int episode, int map) {
        app.doom().control.newGame(2, episode, map);
        until("a new game", 200, () -> game.state == Defs.GS_LEVEL && game.leveltime > 0 && !app.doom().ui.wiping());
    }

    @Test
    void theTitleLoopShowsEveryPageAndDemoAndStartsAgain() {
        List<String> seen = new ArrayList<>();
        String last = "";
        for (int i = 0; i < 60_000 && !(seen.size() > 1 && last.equals("TITLEPIC") && seen.size() > 6); i++) {
            tic();
            String now = game.state == Defs.GS_DEMOSCREEN ? game.page : game.demoPlayback ? "a demo" : last;
            if (!now.equals(last)) seen.add(now);
            last = now;
        }
        String third = game.mode == Defs.COMMERCIAL ? "TITLEPIC" : game.mode == Defs.RETAIL ? "CREDIT" : "HELP2";
        assertEquals(List.of("TITLEPIC", "a demo", "CREDIT", "a demo", third, "a demo", "TITLEPIC"), seen);
    }

    @Test
    void everyExitLeadsToTheRightMap() {
        if (game.mode == Defs.COMMERCIAL) {
            newGame(1, 1);
            for (int map = 2; map <= 15; map++) leave(false, 1, map);
            leave(true, 1, 31);
            leave(true, 1, 32);
            for (int map = 16; map <= 30; map++) leave(false, 1, map);
            app.doom().control.exitLevel();
            until("the last text", 6000, () -> impatient(game.state == Defs.GS_FINALE));
            for (int i = 0; i < 3000; i++) impatient(tics % 40 < 20);
            assertEquals(Defs.GS_FINALE, game.state);
            return;
        }
        int[] secretFrom = {0, 3, 5, 6, 2};
        for (int episode = 1; episode <= 4 && app.doom().wad.check("E" + episode + "M1") >= 0; episode++) {
            newGame(episode, 1);
            for (int map = 1; map < 8; map++) {
                if (map == secretFrom[episode]) {
                    leave(true, episode, 9);
                    assertTrue(game.console().didsecret);
                }
                leave(false, episode, map + 1);
                assertEquals(map >= secretFrom[episode], game.console().didsecret);
            }
            app.doom().control.exitLevel();
            until("the finale", 200, () -> game.state == Defs.GS_FINALE);
            for (int i = 0; i < 3000; i++) tic();
            assertEquals(Defs.GS_FINALE, game.state);
        }
    }

    private void leave(boolean secret, int episode, int map) {
        int health = game.console().health = 57;
        if (secret) app.doom().control.secretExitLevel();
        else app.doom().control.exitLevel();
        until("the tally", 5, () -> game.state == Defs.GS_INTERMISSION);
        until("E" + episode + "M" + map, 6000, () -> impatient(game.state == Defs.GS_LEVEL));
        app.doom().pad.use = false;
        assertEquals(List.of(episode, map), List.of(game.episode, game.map));
        assertEquals(health, game.console().health);
        until("the melt to end", 200, () -> !app.doom().ui.wiping());
    }

    /** Presses use now and then to hurry the tally and the texts. */
    private boolean impatient(boolean done) {
        app.doom().pad.use = tics / 8 % 2 == 0;
        if (!done) return false;
        app.doom().pad.use = false;
        return true;
    }

    @Test
    void pauseAndMenuStopTheLevelButNotADemo() {
        newGame(1, 1);
        assertTrue(app.event(Event.down(Event.PAUSE, 0)));
        tic();
        tic();
        assertTrue(game.paused);
        int still = game.leveltime;
        for (int i = 0; i < 20; i++) tic();
        assertEquals(still, game.leveltime);
        app.event(Event.down(Event.PAUSE, 0));
        for (int i = 0; i < 3; i++) tic();
        assertFalse(game.paused);
        assertTrue(game.leveltime > still);

        app.event(Event.down(Event.ESCAPE, 0));
        assertTrue(game.menuActive);
        still = game.leveltime;
        for (int i = 0; i < 20; i++) tic();
        assertEquals(still, game.leveltime);

        app.doom().control.endGame();
        app.event(Event.down(Event.ESCAPE, 0));
        until("the first demo", 1000, () -> game.demoPlayback && game.leveltime > 10 && !app.doom().ui.wiping());
        app.event(Event.down(Event.SPACE, ' '));
        assertTrue(game.menuActive, "any key opens the menu during a demo");
        still = game.leveltime;
        for (int i = 0; i < 20; i++) tic();
        assertEquals(still + 20, game.leveltime);
    }

    @Test
    void savingAfterAnExitDoesNotFollowThePreviousMapsAttacker() {
        newGame(1, 1);
        var body = game.console().mo;
        app.doom().actors.damage(body, null, body, 5);
        assertTrue(game.console().attacker == body);
        leave(false, 1, 2);
        assertTrue(app.game().saveNow(0, "SECOND MAP"));
        assertTrue(app.game().loadNow(0));
        assertEquals(2, game.map);
    }

    @Test
    void aDeadPlayerStartsTheLevelAgain() {
        newGame(1, 1);
        app.doom().actors.damage(game.console().mo, null, null, 1000);
        for (int i = 0; i < 60; i++) tic();
        assertEquals(Defs.PST_DEAD, game.console().playerstate);
        int before = game.leveltime;
        app.doom().pad.use = true;
        until("a new life", 10, () -> game.leveltime < before);
        assertEquals(Defs.PST_LIVE, game.console().playerstate);
        assertEquals(100, game.console().health);
    }

    @Test
    void optionsAreKeptForTheNextSession() {
        app.doom().options.musicVolume = 3;
        app.doom().options.screenBlocks = 7;
        app.doom().options.smooth = !app.doom().options.smooth;
        for (int i = 0; i < 40; i++) tic();
        DoomApp next = Runs.app(Runs.wad(), files);
        assertEquals(3, next.doom().options.musicVolume);
        assertEquals(7, next.doom().options.screenBlocks);
        assertEquals(app.doom().options.smooth, next.doom().options.smooth);

        files.files.replaceAll((name, data) -> "music_volume 99\nnonsense\nscreenblocks x\n".getBytes(StandardCharsets.US_ASCII));
        next = Runs.app(Runs.wad(), files);
        assertEquals(15, next.doom().options.musicVolume);
        assertEquals(Runs.app(Runs.wad(), new Runs.MemoryStore()).doom().options.screenBlocks, next.doom().options.screenBlocks);
    }

    @Test
    void thePadBecomesTheOriginalsCommands() {
        newGame(1, 1);
        var pad = app.doom().pad;
        var cmd = game.console().cmd;
        pad.forward = pad.turnLeft = pad.fire = true;
        tic();
        assertEquals(List.of(25, 320, Defs.BT_ATTACK), List.of(cmd.forwardmove, (int) cmd.angleturn, cmd.buttons));
        pad.run = true;
        pad.fire = false;
        for (int i = 0; i < 6; i++) tic();
        assertEquals(List.of(50, 1280, 0), List.of(cmd.forwardmove, (int) cmd.angleturn, cmd.buttons));
        pad.move = 1;
        pad.back = pad.strafeRight = true;
        pad.turnLeft = pad.forward = false;
        pad.turn = .5f;
        pad.weapon = 3;
        tic();
        assertEquals(List.of(0, 40, -160, Defs.BT_CHANGE | 2 << Defs.BT_WEAPONSHIFT),
                List.of(cmd.forwardmove, cmd.sidemove, (int) cmd.angleturn, cmd.buttons));
        tic();
        assertEquals(0, cmd.buttons, "one press changes the weapon once");
        // From the pistol, the next weapon the player owns is the fist.
        pad.weapon = -2;
        tic();
        assertEquals(Defs.BT_CHANGE, cmd.buttons);
    }
}

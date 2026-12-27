package starpost.museum;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import starpost.core.Game;
import starpost.core.Inventory;
import starpost.core.Skills;
import starpost.scene.Actor;
import starpost.scene.PersistenceTest;
import starpost.scene.PlayScreen;

class DigDeliveryTest {

    @Test void fullMonitorsLeaveTheCropOnThePlotUntilItCanBeDelivered() throws Exception {
        var shell = PersistenceTest.festivalShell();
        var play = new PlayScreen(shell);
        Game game = shell.game;
        fill(game);
        var plot = game.farm.plot(0, 0);
        plot.crop = "ring_radish";
        var crop = game.catalog.crop(plot.crop);
        plot.age = crop.days();
        var skills = game.section(Skills.class);
        int xp = skills.xp(Skills.FARMING);
        var work = play.farm().getClass().getDeclaredMethod("work", Game.class, plot.getClass(), int.class, int.class);
        work.setAccessible(true);
        work.invoke(play.farm(), game, plot, 0, 0);
        assertTrue(game.farm.ripe(game.catalog, plot));
        assertEquals(xp, skills.xp(Skills.FARMING));
        game.inventory.set(0, null, 0);
        work.invoke(play.farm(), game, plot, 0, 0);
        assertEquals(crop.yield(), game.inventory.total(crop.produce()));
        assertTrue(skills.xp(Skills.FARMING) > xp);
    }

    private static void fill(Game game) {
        for (int i = 0; i < game.inventory.size(); i++) game.inventory.set(i, "marble_chip", Inventory.MAX_STACK);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void aBlockedDigKeepsTheWholeFindAndTheGlint(int space) {
        var shell = PersistenceTest.festivalShell();
        Game game = shell.game;
        var play = new PlayScreen(shell);
        var dig = play.actors.stream().filter(a -> a instanceof DigSpot && a.view() == Actor.FARM)
                .map(a -> (DigSpot) a).findFirst().orElseThrow();
        int[] rc = DigSpots.farm(game).getFirst();
        var plot = game.farm.plot(rc[0], rc[1]);
        fill(game);
        game.inventory.set(0, "marble_chip", Inventory.MAX_STACK - space);
        int momentum = game.momentum;
        for (int seed = 1; seed <= 1000; seed++) {
            game.rng.reset(seed);
            if (!Finds.spot(game).equals("marble_chip:3")) continue;
            game.rng.reset(seed);
            long before = game.rng.snapshot();
            assertTrue(dig.interact(shell, play));
            assertEquals(momentum, game.momentum);
            assertFalse(plot.tilled);
            assertTrue(dig.live(game));
            assertEquals(Inventory.MAX_STACK - space, game.inventory.count(0));
            assertEquals(before, game.rng.snapshot());
            game.inventory.set(0, null, 0);
            assertTrue(dig.interact(shell, play));
            assertEquals(3, game.inventory.count(0));
            assertTrue(plot.tilled);
            assertFalse(dig.live(game));
            return;
        }
        fail("missing three-chip dig seed");
    }

    @Test void theCapAndCoconutNeedRoomTogether() {
        var shell = PersistenceTest.festivalShell();
        Game game = shell.game;
        game.flags.add(Museum.MISSING);
        var play = new PlayScreen(shell);
        var dig = play.actors.stream().filter(a -> a instanceof DigSpot && a.x() == DigSpots.CAP_X)
                .map(a -> (DigSpot) a).findFirst().orElseThrow();
        fill(game);
        game.inventory.set(0, null, 0);
        assertTrue(dig.interact(shell, play));
        assertTrue(dig.live(game));
        assertEquals(0, game.inventory.total(MuseumContent.CAP));
        game.inventory.set(1, null, 0);
        assertTrue(dig.interact(shell, play));
        assertEquals(1, game.inventory.total(MuseumContent.CAP));
        assertEquals(1, game.inventory.total("palm_coconut"));
        assertFalse(dig.live(game));
    }

    @Test void townShowsTheDigOutcomeAfterRelaunch() {
        var shell = PersistenceTest.festivalShell();
        var game = shell.game;
        var play = new PlayScreen(shell);
        var town = new starpost.realtown.TownSession();
        int x = DigSpots.valleyX(game, play.valley().valley.width());
        fill(game);
        for (int seed = 1; seed <= 1000; seed++) {
            game.rng.reset(seed);
            if (!Finds.spot(game).equals("marble_chip:3")) continue;
            game.rng.reset(seed);
            for (String message : new String[]{"shop.no_room", "museum.dug_up"}) {
                starpost.realtown.TownBridge.resume(town, shell, play, new starpost.realtown.TownSession.HandBack("dig", null, x, 0));
                starpost.realtown.TownBridge.prepare(town, shell, play);
                assertEquals(message, town.notice());
                game.inventory.set(0, null, 0);
            }
            return;
        }
        fail("missing three-chip dig seed");
    }

    @Test void theNativeTownReturnsToTheDigOnlyWithinReach() {
        var shell = PersistenceTest.festivalShell();
        Game game = shell.game;
        game.flags.add(Museum.MISSING);
        var play = new PlayScreen(shell);
        var town = new starpost.realtown.TownSession();
        game.inventory.set(0, null, 0);
        game.inventory.set(1, null, 0);
        for (int x : new int[]{0, DigSpots.CAP_X, DigSpots.CAP_X}) {
            starpost.realtown.TownBridge.resume(town, shell, play, new starpost.realtown.TownSession.HandBack("dig", null, x, 0));
            assertEquals(x == 0 ? 0 : 1, game.inventory.total(MuseumContent.CAP));
            assertEquals(x == 0 ? 0 : 1, game.inventory.total("palm_coconut"));
        }
    }
}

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
}

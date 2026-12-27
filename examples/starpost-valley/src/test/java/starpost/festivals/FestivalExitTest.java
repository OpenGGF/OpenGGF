package starpost.festivals;

import com.openggf.game.ActExit;
import com.openggf.game.ZoneKey;
import com.openggf.mods.scene.ActResult;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import starpost.scene.PersistenceTest;
import starpost.scene.PlayScreen;
import starpost.scene.Shell;
import static org.junit.jupiter.api.Assertions.*;

class FestivalExitTest {
    @ParameterizedTest
    @CsvSource({"race, valley_race", "hunt, ring_hunt", "snowboard, ice_cap", "lake, ice_cap"})
    void earlyExitCannotAwardAWin(String kind, String id) throws Exception {
        Shell shell = PersistenceTest.festivalShell();
        var play = new PlayScreen(shell);
        var festivals = shell.game.section(Festivals.class);
        var constructor = FestivalSystem.class.getDeclaredConstructor(Shell.class, PlayScreen.class, Festivals.class);
        constructor.setAccessible(true);
        var sys = constructor.newInstance(shell, play, festivals);
        var festival = festivals.book.get(id);
        var destination = new ZoneKey.Mod("starpost-valley", kind);
        var state = Map.of("activity.kind", kind, "activity.points", "9999", "activity.rings", "35",
                "activity.champion", "0", "activity.place", "1", "activity.ticks", "660");
        int rings = shell.game.rings;
        for (ActExit exit : new ActExit[]{ActExit.ABORTED, kind.equals("lake") ? ActExit.TIME_UP : ActExit.COMPLETED}) {
            FestivalScreen screen = switch (kind) {
                case "hunt" -> new RingHuntScreen(sys, festival);
                case "race" -> new RaceScreen(sys, festival);
                default -> new IceCapScreen(sys, festival);
            };
            var result = screen.getClass().getDeclaredMethod("result", ActResult.class);
            result.setAccessible(true);
            result.invoke(screen, new ActResult(destination, exit, 0, 660, state));
            if (exit == ActExit.ABORTED) {
                assertEquals(rings, shell.game.rings);
                assertFalse(festivals.joined(id, 1));
            } else {
                assertTrue(festivals.joined(id, 1));
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"race, valley_race", "snowboard, ice_cap"})
    void twoMinuteLimitStillShowsResultsAndPaysThePurse(String kind, String id) throws Exception {
        var shell = PersistenceTest.festivalShell();
        var sys = FestivalSystem.forPlay(new PlayScreen(shell));
        var festival = sys.festivals.book.get(id);
        boolean race = kind.equals("race");
        FestivalScreen screen = race ? new RaceScreen(sys, festival) : new IceCapScreen(sys, festival);
        var destination = new ZoneKey.Mod("starpost-valley", kind);
        var rivals = Race.rivals(shell.game).stream().map(who -> new Race.Rival(who, 0, 192)).toList();
        var state = Map.of("activity.kind", kind, "activity.points", "350", "activity.rings", "7",
                "activity.place", Integer.toString(Race.place(-1, rivals)), "activity.ticks", "7200");
        int rings = shell.game.rings;
        var result = screen.getClass().getDeclaredMethod("result", ActResult.class);
        result.setAccessible(true);
        result.invoke(screen, new ActResult(destination, ActExit.TIME_UP, 0, 7200, state));
        assertTrue(screen.showingResults());
        assertEquals(race ? rivals.size() + 1 : 2, sys.festivals.place(id, 1));
        int purse = rivals.size() == 2 ? Race.THIRD_PURSE : Race.LAST_PURSE;
        assertEquals(rings + (race ? purse : 7 * Snowboard.RINGS_EACH), shell.game.rings);
    }

    @org.junit.jupiter.api.Test void aSkipPressReachesTheParadeButNotTheTown() throws Exception {
        for (boolean confirm : new boolean[]{true, false}) {
            var shell = PersistenceTest.festivalShell();
            var play = new PlayScreen(shell);
            var sys = FestivalSystem.forPlay(play);
            var parade = new ParadeScreen(sys, sys.festivals.book.get(FestivalBook.PARADE));
            var phase = ParadeScreen.class.getDeclaredField("phase");
            phase.setAccessible(true);
            phase.setInt(parade, 1);
            parade.t = 121;
            shell.in.confirm = confirm;
            shell.in.act = !confirm;
            parade.step();
            assertEquals(2, phase.getInt(parade));
            assertFalse(shell.in.confirm || shell.in.act);
        }
    }

    @org.junit.jupiter.api.Test void aBellPrizeCanBeWonAfterFreeingSpace() throws Exception {
        var shell = PersistenceTest.festivalShell();
        var play = new PlayScreen(shell);
        var sys = FestivalSystem.forPlay(play);
        var fair = new FairScreen(sys, sys.festivals.book.get(FestivalBook.FAIR));
        var bag = shell.game.inventory;
        for (int i = 0; i < bag.size(); i++) bag.set(i, "marble_chip", 999);
        for (int attempt = 0; attempt < 3; attempt++) {
            if (attempt == 1) bag.set(0, null, 0);
            var bell = new StrengthScreen(fair);
            for (String name : new String[]{"flying", "rang"}) {
                var flag = StrengthScreen.class.getDeclaredField(name);
                flag.setAccessible(true);
                flag.setBoolean(bell, true);
            }
            bell.update(shell);
            assertEquals(Math.min(attempt, 1), bag.total("chili_dog"));
        }
    }
}

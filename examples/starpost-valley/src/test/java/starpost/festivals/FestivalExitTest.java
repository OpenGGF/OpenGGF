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
}

package starpost.realtown;

import starpost.scene.PlayScreen;
import starpost.scene.Shell;
import starpost.people.PeopleSystem;
import starpost.festivals.FestivalSystem;

/** Phase-2 glue without guessed engine APIs. The E1 owner calls prepare before startAct and
 * resume once after consuming requestActExit. Return to this same PlayScreen before relaunch. */
public final class TownBridge {
    private TownBridge() {}
    public static void prepare(TownSession town,Shell shell,PlayScreen play) {
        town.messages(shell.messages());
        town.bind(shell.game,starpost.realvalley.TownTerrain.layout(play.valley().valley),
            new TownPresentation(shell.art,FestivalSystem.forPlay(play),play,shell));
    }
    public static void resume(TownSession town,Shell shell,PlayScreen play,TownSession.HandBack result) {
        if (result==null) return;
        shell.music.parkForAct();
        shell.clearToasts();   // scene toasts wait out the act on a stopped clock: they are stale now
        play.placeInValley(result.returnX());
        play.awaitAct();   // the act, not the scene's own valley, is what shows here
        shell.goNow(play);
        switch (result.place()) {
            case "dig" -> {
                var spot = play.valleyDigAt(shell.game, result.returnX());
                if (spot != null) spot.dig(shell, town::showNotice);
            }
            case "farm_gate" -> { play.returnToFarm(); play.chooseMusic(shell); shell.music.update(); }
            case "festival" -> FestivalSystem.forPlay(play).startAcceptedInvitation();
            case "heart_event" -> PeopleSystem.of(play).startHeartEvent(result.event());
            case "inventory" -> shell.push(new starpost.scene.InventoryMenu());
            // 2:00 in the valley is passing out as much as fainting is (README; the farm's own path).
            case "time_up", "fainted" -> shell.endActDay(true);
            default -> {
                var handler=play.places.get(result.place());
                if (handler==null) throw new IllegalArgumentException("Unregistered town door: "+result.place());
                handler.accept(shell);
            }
        }
    }
}

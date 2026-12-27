package starpost.festivals;

import com.openggf.game.ActExit;
import com.openggf.mods.scene.ActResult;
import java.util.ArrayList;

/** Two native Green Hill circuit laps; rewards are applied once on scene resume. */
final class RaceScreen extends RealFestivalScreen {
    RaceScreen(FestivalSystem sys,Festival festival) { super(sys,festival); }
    String activity() { return "race"; }
    void result(ActResult result) {
        if (result.reason() != ActExit.COMPLETED && result.reason() != ActExit.TIME_UP) { leave(); return; }
        int place=value(result,"place"),ticks=value(result,"ticks");
        var lines=new ArrayList<String>();
        lines.add(shell.t("fest.race.place_time", java.util.Map.of("place", ordinalLocal(place), "time", clock(ticks))));
        lines.addAll(Race.reward(shell.game,festivals,place,ticks,shell.messages()));
        finish(placeWordLocal(place),lines);
    }
}

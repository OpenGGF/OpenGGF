package starpost.festivals;

import com.openggf.mods.scene.ActResult;
import java.util.ArrayList;

/** The year's Ring Hunt on the same real town terrain, with shared champion/pickup ownership. */
final class RingHuntScreen extends RealFestivalScreen {
    RingHuntScreen(FestivalSystem sys,Festival festival) { super(sys,festival); }
    String activity() { return "hunt"; }
    void result(ActResult result) {
        if (result.reason() != com.openggf.game.ActExit.COMPLETED) { leave(); return; }
        int farmer=value(result,"rings"),champion=value(result,"champion");
        boolean won=RingHunt.farmerWins(farmer,champion);
        var lines=new ArrayList<String>();
        lines.add(shell.t("fest.hunt.score_line", java.util.Map.of("yours", farmer, "champion", champion)));
        lines.addAll(RingHunt.reward(shell.game,festivals,farmer,champion,shell.messages()));
        Prizes.friendship(shell.game,RingHunt.champion(shell.game),won?60:30);
        finish(shell.t(won?"fest.hunt.head.win":"fest.hunt.head.lose"),lines);
    }
}

package starpost.festivals;

import com.openggf.mods.scene.*;
import java.util.ArrayList;
import java.util.List;

/** Frost's choice/verdict are scenes; the snowboard and fishing contests use real levels. */
final class IceCapScreen extends FestivalScreen {
    static final int CONTEST_SECONDS=120;
    static final int BOARD_FLAT=1;
    private boolean launched;
    IceCapScreen(FestivalSystem sys,Festival festival) { super(sys,festival); }
    void begin() { shell.music.want("s3k",0x0B); }
    void step() {
        if(launched) return; launched=true;
        shell.push(new Choose(shell.t("fest.icecap.choose_title"),
            List.of(shell.t("fest.icecap.fishing"), shell.t("fest.icecap.snowboard")), null,
            choice->{ if(choice<0) { launched=false; return; }
                shell.startActivity(play,choice==0?"lake":"snowboard",choice==0?CONTEST_SECONDS:0,this::result); }));
    }
    private void result(ActResult result) {
        if (result.reason() != com.openggf.game.ActExit.COMPLETED && !(result.reason() == com.openggf.game.ActExit.TIME_UP && "lake".equals(result.state().get("activity.kind")))) { leave(); return; }
        boolean fishing=result.state().get("activity.kind").equals("lake");
        int score=RealFestivalScreen.value(result,"points"),rings=RealFestivalScreen.value(result,"rings");
        int target=fishing?FishingContest.FROST_CATCH:Snowboard.FROST_RECORD;
        boolean won=Snowboard.beats(score,target);
        var lines=new ArrayList<String>();
        lines.add(shell.t("fest.icecap.score_line", java.util.Map.of("yours", score, "frost", target)));
        lines.addAll(fishing?Snowboard.fishingReward(shell.game,festivals,score,FishingContest.FROST_CATCH,shell.messages())
            :Snowboard.reward(shell.game,festivals,score,rings,won,shell.messages()));
        finish(shell.t(won?"fest.icecap.head.win":"fest.icecap.head.lose"),lines);
    }
    void paint(SceneCanvas canvas) { play.draw(shell,canvas); }
}

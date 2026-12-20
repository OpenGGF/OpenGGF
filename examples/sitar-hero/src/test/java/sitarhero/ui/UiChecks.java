package sitarhero.ui;

import com.openggf.mods.scene.SceneCanvas;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import sitarhero.controls.ControlSettings;
import sitarhero.model.Chart;
import sitarhero.model.ChartNote;
import sitarhero.model.RhythmSession;

/** Presentation checks compiled with the external example, like RhythmChecks. */
public final class UiChecks {
    public static void main(String[] args) {
        menuTextKeepsClausesAndSpellsPercent(); missFlashesTheMissedLanesTargets();
        System.out.println("2 external UI checks passed");
    }

    /** The game's menu font has no semicolon or percent sign: hints keep their full stop. */
    private static void menuTextKeepsClausesAndSpellsPercent() {
        eq("TOUR EVERY INSTALLED GAME. MAIN ACTS OPEN THE NEXT WORLD",
                NativeType.menuText("Tour every installed game; main acts open the next world"));
        eq("RENDERING ROM MUSIC 42 PERCENT", NativeType.menuText("Rendering ROM music 42%"));
        eq("SONIC  SITAR", NativeType.menuText("Sonic / Sitar"));
    }

    /** A missed note's targets go dark for a moment; the other lanes and a later tick keep their colour. */
    private static void missFlashesTheMissedLanesTargets() {
        var session = new RhythmSession(new Chart(List.of(new ChartNote(1_000, 1_000, 2, false, -1, 0),
                new ChartNote(5_000, 5_000, 1, false, -1, 0)), 10_000, 500), false, 1_000);
        var view = new HighwayView();
        view.observe(session, 0);
        session.advance(1_200);
        eq(1, session.misses());
        view.observe(session, 10);
        List<int[]> targets = new ArrayList<>();
        var canvas = (SceneCanvas) Proxy.newProxyInstance(UiChecks.class.getClassLoader(), new Class<?>[] {SceneCanvas.class},
                (proxy, method, values) -> {
                    if (method.getName().equals("fill") && (int) values[2] == 13 && (int) values[3] == 13)
                        targets.add(new int[] {(int) values[0], (int) values[4]});
                    return method.getReturnType() == int.class ? 0 : null;
                });
        view.draw(canvas, session, 1_200, 1_000, new ControlSettings(), false, 4, 0, 20, 200, 160, 11);
        eq(4, targets.size());
        eq(HighwayView.MISSED_TARGET, targets.get(1)[1]);
        for (int lane : new int[] {0, 2, 3}) yes(targets.get(lane)[1] != HighwayView.MISSED_TARGET, "only the missed lane goes dark");
        targets.clear();
        view.draw(canvas, session, 1_200, 1_000, new ControlSettings(), false, 4, 0, 20, 200, 160, 30);
        for (int[] target : targets) yes(target[1] != HighwayView.MISSED_TARGET, "the flash is brief");
    }

    private static void eq(Object expected, Object actual) {
        yes(expected.equals(actual), expected + " != " + actual);
    }
    private static void yes(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}

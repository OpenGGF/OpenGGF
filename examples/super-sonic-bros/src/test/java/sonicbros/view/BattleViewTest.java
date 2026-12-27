package sonicbros.view;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneImage;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import sonicbros.content.Roster;
import sonicbros.sim.*;
import static org.junit.jupiter.api.Assertions.*;

class BattleViewTest {
    @Test void timerAlwaysUsesBitmapDigits() {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"));
            assertEquals("1:05", MatchView.timerText(65));
        } finally {
            Locale.setDefault(original);
        }
    }

    @Test void waterSplitRespectsAndRestoresThePickupClip() {
        var clips = new ArrayList<String>();
        var canvas = (SceneCanvas) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{SceneCanvas.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "width", "height" -> 32;
                    case "clip" -> { clips.add(java.util.Arrays.toString(args)); yield null; }
                    case "unclip" -> { clips.add("unclip"); yield null; }
                    case "draw" -> null;
                    default -> throw new AssertionError(method);
                });
        var water = new WaterCanvas(new StageBuilder.Recolour(new int[16], new int[16]));
        water.target(canvas, 12);
        water.clip(3, 10, 8, 4);
        water.draw(new SceneImage(32, 32, new int[1024]), 0, 0);
        assertEquals(List.of("[3, 10, 8, 4]", "[3, 10, 8, 2]", "[3, 12, 8, 2]", "[3, 10, 8, 4]"), clips);
    }

    @Test void redrawAndHitlagDoNotEmitAnotherSlam() throws Exception {
        var roster = new Roster();
        var arena = Arena.flat(288, false);
        var match = new Match(new Rules(), arena, List.of(new Match.Entrant(roster.byId("sonic"), 0, 0, 0),
                new Match.Entrant(roster.byId("knuckles"), 0, 1, 0)), 1);
        var view = new MatchView(null, null, new StageBuilder.Built(null, arena, null, 0, 0, List.of(), null), match);
        Fighter f = match.fighters.getFirst();
        f.state = Fighter.State.ATTACK;
        f.move = Move.of("slam", "Slam", 10).hit(Hit.of(0, 1, 0, 0, 5, 10, 45, 50, 50)
                .groundOnly().fx(Hit.FX_EXPLOSION)).build();
        var draw = MatchView.class.getDeclaredMethod("drawMoveProps", SceneCanvas.class, Fighter.class, boolean.class);
        draw.setAccessible(true);
        var field = MatchView.class.getDeclaredField("particles");
        field.setAccessible(true);
        var particles = (List<?>) field.get(view);
        view.update(List.of(), 400, 224, true);
        draw.invoke(view, null, f, false);
        assertEquals(7, particles.size());
        draw.invoke(view, null, f, false);
        f.hitlag = 2;
        view.update(List.of(), 400, 224, true);
        draw.invoke(view, null, f, false);
        assertEquals(7, particles.size());
    }
}

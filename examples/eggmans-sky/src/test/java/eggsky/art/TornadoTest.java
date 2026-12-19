package eggsky.art;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneSprite;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TornadoTest {
    private record Draw(int frame, float x, float y) {
    }

    /** Draws the plane through a canvas that records each sprite's frame and position. */
    private static List<Draw> draw(SceneDraw style, long tick) {
        List<SceneSprite> sprites = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            sprites.add(new SceneSprite(new SceneImage(1, 1, new int[] {0xFFFFFFFF}), 0, 0));
        }
        List<Draw> out = new ArrayList<>();
        SceneCanvas canvas = (SceneCanvas) Proxy.newProxyInstance(SceneCanvas.class.getClassLoader(),
                new Class<?>[] {SceneCanvas.class}, (proxy, method, args) -> {
                    if (method.getName().equals("draw") && args[0] instanceof SceneSprite s) {
                        out.add(new Draw(sprites.indexOf(s), (float) args[1], (float) args[2]));
                    }
                    return null;
                });
        Tornado.draw(sprites::get, canvas, 100, 50, style, tick);
        return out;
    }

    @Test
    void propellerSitsOnTheNoseAtTheRomChildOffset() {
        // ChildObjDat_AIZIntroBoosters: Booster1 at +$38,+$04, Booster2 at +$18,+$18.
        assertEquals(List.of(new Draw(0, 100, 50), new Draw(1, 100 + 0x38, 54), new Draw(5, 100 + 0x18, 50 + 0x18)),
                draw(SceneDraw.plain(), 0));
    }

    @Test
    void mirroredPlaneKeepsThePropellerInFront() {
        assertEquals(List.of(new Draw(0, 100, 50), new Draw(1, 100 - 0x38, 54), new Draw(5, 100 - 0x18, 50 + 0x18)),
                draw(SceneDraw.plain().withFlipX(true), 0));
    }

    @Test
    void offsetsScaleWithTheSprite() {
        List<Draw> d = draw(SceneDraw.plain().withScale(0.5f).withFlipX(true), 0);
        assertEquals(new Draw(1, 100 - 0x38 * 0.5f, 52), d.get(1));
    }

    @Test
    void romAnimationCycles() {
        int[] prop = new int[12];
        int[] boost = new int[4];
        for (int t = 0; t < prop.length; t++) {
            prop[t] = Tornado.propellerFrame(t);
        }
        for (int t = 0; t < boost.length; t++) {
            boost[t] = Tornado.boosterFrame(t);
        }
        assertArrayEquals(new int[] {1, 2, 3, 4, 3, 2, 1, 2, 3, 4, 3, 2}, prop);
        assertArrayEquals(new int[] {5, 6, 5, 6}, boost);
    }
}

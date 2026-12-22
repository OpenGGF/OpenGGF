package eggsky.surface;

import com.openggf.mods.scene.SceneAccessoryPose;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.scene.SceneSprite;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HeroTailTest {
    private static final int TAILS_FLY = 0x20;
    private static final int TAILS_HURT = 0x1A;

    private record Asked(int animation, boolean facingLeft) {
    }

    private record Drawn(float x, float y, boolean flipX, boolean flipY) {
    }

    private final SceneSprite tailSprite = new SceneSprite(new SceneImage(1, 1, new int[] {0xFFFFFFFF}), 0, 0);
    private final List<Asked> asked = new ArrayList<>();
    private final List<Drawn> drawn = new ArrayList<>();

    /** ROM art whose tail model draws a tail only while flying, flipped with the requested facing. */
    private SceneRomArt rom() {
        return (SceneRomArt) Proxy.newProxyInstance(SceneRomArt.class.getClassLoader(), new Class<?>[] {SceneRomArt.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("characterAccessoryPose")) {
                        int animation = (int) args[1];
                        boolean facingLeft = (boolean) args[4];
                        asked.add(new Asked(animation, facingLeft));
                        return animation == TAILS_FLY ? new SceneAccessoryPose(tailSprite, facingLeft, false) : null;
                    }
                    return null;
                });
    }

    private SceneCanvas canvas() {
        return (SceneCanvas) Proxy.newProxyInstance(SceneCanvas.class.getClassLoader(), new Class<?>[] {SceneCanvas.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("draw") && args[0] == tailSprite) {
                        SceneDraw style = (SceneDraw) args[3];
                        drawn.add(new Drawn((float) args[1], (float) args[2], style.flipX(), style.flipY()));
                    }
                    return null;
                });
    }

    @Test
    void tailsFliesUntilHurtOrRetreating() {
        Hero tails = new Hero(Hero.TAILS, 0, 0, 1);
        assertEquals(TAILS_FLY, tails.bodyAnimation());
        tails.state = 4; // RETREAT after being repelled
        assertEquals(TAILS_HURT, tails.bodyAnimation());
    }

    @Test
    void tailFollowsTheBodysAnimationOriginAndFacing() {
        SceneRomArt rom = rom();
        SceneCanvas c = canvas();
        Hero.drawTail(rom, c, TAILS_FLY, 120, 80, SceneDraw.plain().withFlipX(true), 7, -1, 0);
        Hero.drawTail(rom, c, TAILS_FLY, 60, 40, SceneDraw.plain(), 8, 1, 0);
        Hero.drawTail(rom, c, TAILS_HURT, 60, 40, SceneDraw.plain(), 9, 0, -3);
        assertEquals(List.of(new Asked(TAILS_FLY, true), new Asked(TAILS_FLY, false), new Asked(TAILS_HURT, false)), asked);
        // Drawn at the body's own origin and facing; a hurt body has no tail (AniTails_Tail00).
        assertEquals(List.of(new Drawn(120, 80, true, false), new Drawn(60, 40, false, false)), drawn);
    }
}

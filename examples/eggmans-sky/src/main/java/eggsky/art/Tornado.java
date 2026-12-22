package eggsky.art;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSprite;
import java.util.function.IntFunction;

/**
 * The Tornado as the AIZ intro builds it: the plane body (Map_AIZIntroPlane frame 0) plus two
 * child objects from ChildObjDat_AIZIntroBoosters (sonic3k.asm:136056-136061), each placed by
 * Refresh_ChildPosition (sonic3k.asm:177372-177384) at a fixed offset from the plane.
 * The ROM plane always faces right, so that routine never negates the X offset; this mod also
 * flies it left, so a mirrored plane mirrors the offsets around its origin as well.
 */
public final class Tornado {
    /** AIZPlaneIntro_Booster1 (the propeller): child offset +$38,+$04. */
    public static final int PROPELLER_DX = 0x38;
    public static final int PROPELLER_DY = 0x04;
    /** AIZPlaneIntro_Booster2: child offset +$18,+$18. */
    public static final int BOOSTER_DX = 0x18;
    public static final int BOOSTER_DY = 0x18;
    /**
     * AniRaw_AIZIntroBooster1 (sonic3k.asm:136079-136080): delay 0, frames 1,2,3,4,3,2, $FC.
     * Animate_RawNoSST (sonic3k.asm:177432-177454) steps a delay-0 script every frame and the
     * $FC restart (AnimateRaw_Restart) shows the first frame again, giving a six-frame cycle.
     */
    private static final String PROPELLER_FRAMES = "123432";
    /** AniRaw_AIZIntroBooster2 (sonic3k.asm:136081-136082): delay 0, frames 5,6, $FC. */
    private static final String BOOSTER_FRAMES = "56";

    private Tornado() {
    }

    public static int propellerFrame(long tick) {
        return PROPELLER_FRAMES.charAt((int) Math.floorMod(tick, (long) PROPELLER_FRAMES.length())) - '0';
    }

    public static int boosterFrame(long tick) {
        return BOOSTER_FRAMES.charAt((int) Math.floorMod(tick, (long) BOOSTER_FRAMES.length())) - '0';
    }

    /** A child's screen offset from the plane's origin at {@code scale}, mirrored with the plane. */
    public static float childX(int dx, float scale, boolean flipX) {
        return (flipX ? -dx : dx) * scale;
    }

    public static float childY(int dy, float scale) {
        return dy * scale;
    }

    /**
     * Draws the plane with its origin at (x, y). The children share the body's priority ($280)
     * and are created after it, so they draw over it in slot order.
     */
    public static void draw(Art art, SceneCanvas c, float x, float y, SceneDraw style, long tick) {
        draw(frame -> art.frame("tornado", frame), c, x, y, style, tick);
    }

    static void draw(IntFunction<SceneSprite> frames, SceneCanvas c, float x, float y, SceneDraw style, long tick) {
        SceneSprite body = frames.apply(0);
        SceneSprite propeller = frames.apply(propellerFrame(tick));
        SceneSprite booster = frames.apply(boosterFrame(tick));
        float sx = style.scaleX();
        float sy = style.scaleY();
        boolean flip = style.flipX();
        if (body != null) {
            c.draw(body, x, y, style);
        }
        if (propeller != null) {
            c.draw(propeller, x + childX(PROPELLER_DX, sx, flip), y + childY(PROPELLER_DY, sy), style);
        }
        if (booster != null) {
            c.draw(booster, x + childX(BOOSTER_DX, sx, flip), y + childY(BOOSTER_DY, sy), style);
        }
    }
}

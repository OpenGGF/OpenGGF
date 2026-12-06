package com.openggf.game.sonic3k.objects;

import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectDrawInternalAccess;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RenderFlagPassTestSupport;
import com.openggf.level.objects.StubObjectServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * loc_2D3CC gives a bonus star width_pixels=$08 and no height_pixels
 * (sonic3k.asm:61877-61898). Render_Sprites tests those bytes when it writes
 * render_flags bit 7 (sonic3k.asm:36376-36410), the bit the Super Tails Flickies
 * read in check_if_object_valid (sonic3k.asm:35365-35367).
 */
class TestS3kBonusStarRenderFlagWidth {
    private static final int CAMERA_LEFT = 0x3200;
    private static final int CAMERA_TOP = 0x100;

    @AfterEach
    void resetCamera() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @Test
    void starTwelvePixelsLeftOfTheScreenIsOffScreen() throws ReflectiveOperationException {
        assertFalse(renderedOnScreen(CAMERA_LEFT - 12, CAMERA_TOP + 0x60));
    }

    @Test
    void starWithinItsWidthOfTheLeftEdgeIsOnScreen() throws ReflectiveOperationException {
        assertTrue(renderedOnScreen(CAMERA_LEFT - 4, CAMERA_TOP + 0x60));
    }

    @Test
    void starAboveTheScreenTopIsOffScreen() throws ReflectiveOperationException {
        assertFalse(renderedOnScreen(CAMERA_LEFT + 0xA0, CAMERA_TOP - 4));
    }

    private static boolean renderedOnScreen(int x, int y) throws ReflectiveOperationException {
        AbstractObjectInstance.updateCameraBounds(CAMERA_LEFT, CAMERA_TOP,
                CAMERA_LEFT + 320, CAMERA_TOP + 224, 0);
        var post = new Sonic3kStarPostObjectInstance(
                new ObjectSpawn(CAMERA_LEFT + 0xA0, CAMERA_TOP + 0x90, 0x34, 0, 0, false, 0));
        var star = new Sonic3kStarPostBonusStarChild(post, 0,
                Sonic3kStarPostObjectInstance.BonusStarVariant.YELLOW);
        star.setServices(new StubObjectServices());
        setInt(star, "currentX", x);
        setInt(star, "currentY", y);
        RenderFlagPassTestSupport.pass(star, true);
        return ObjectDrawInternalAccess.completedSpritePassOnScreen(star);
    }

    private static void setInt(Sonic3kStarPostBonusStarChild star, String name, int value)
            throws ReflectiveOperationException {
        var field = Sonic3kStarPostBonusStarChild.class.getDeclaredField(name);
        field.setAccessible(true);
        field.setInt(star, value);
    }
}

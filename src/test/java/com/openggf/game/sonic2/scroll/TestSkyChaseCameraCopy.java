package com.openggf.game.sonic2.scroll;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.render.AdvancedRenderModeContext;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.badniks.BadnikProjectileInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestSkyChaseCameraCopy {
    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void projectileOnTheCopiedLeftEdgeGetsOneMoreObjectPass() {
        var fixture = skyChase();
        var camera = fixture.camera();
        var objects = fixture.gameplayMode().getLevelManager().getObjectManager();
        var edge = shot(objects, camera.getX() - 2);
        var outside = shot(objects, camera.getX() - 3);

        // After initialization and one move, the 4-pixel half width reaches
        // the copied left edge exactly. BuildSprites (s2.asm:30567-30578)
        // rejects the neighbour, then Obj98_Main (s2.asm:74794-74799) deletes it.
        fixture.stepIdleFrames(2);
        assertEquals(camera.getXCopy() - 4, edge.getX());
        assertEquals(camera.getX() - 5, edge.getX());
        fixture.stepIdleFrames(1);
        assertFalse(edge.isDestroyed());
        assertTrue(outside.isDestroyed());
        fixture.stepIdleFrames(1);
        assertTrue(edge.isDestroyed());
    }

    private static BadnikProjectileInstance shot(ObjectManager objects, int x) {
        // Turtloid's loc_37AF2 (s2.asm:75175-75187).
        return objects.createDynamicObject(() -> new BadnikProjectileInstance(
                new ObjectSpawn(x, 80, Sonic2ObjectIds.PROJECTILE, 0x1C, 0, false, 0),
                BadnikProjectileInstance.ProjectileType.TURTLOID_SHOT, x, 80, -0x100, 0, false, false));
    }

    private static HeadlessTestFixture skyChase() {
        return HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic2ZoneConstants.ZONE_SCZ, 0)
                .withFreshLevelStartLifecycle()
                .build();
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void descendingForegroundUsesLiveHorizontalScrollAndPublishedVerticalScroll() {
        var fixture = skyChase();
        var camera = fixture.camera();
        // On the first descending step the foreground still starts at Y=0,
        // while its horizontal scroll word already uses the new camera X.
        camera.setX((short) 0x1180);
        fixture.stepIdleFrames(1);
        var parallax = fixture.gameplayMode().getParallaxManager();
        assertEquals(0x117F, camera.getX());
        assertEquals(1, camera.getY());
        assertEquals(0x1180, camera.getXCopy());
        assertEquals(0, camera.getYCopy());
        assertEquals(-0x117F, parallax.getHScroll()[0] >> 16);
        assertEquals(0, parallax.getVscrollFactorFG());
        var level = fixture.gameplayMode().getLevelManager();
        var draw = fixture.gameplayMode().getAdvancedRenderModeController().resolve(
                new AdvancedRenderModeContext(camera, fixture.frameCount(), level,
                        level.getFeatureZoneId(), level.getFeatureActId(), camera.getX()));
        assertTrue(draw.enablePerLineForegroundScroll(),
                "Plane A must draw from the horizontal scroll words, preserving the sprite camera");
    }

    @Test
    void turnAndDescentPublishBothCoordinatesAndRepeatAfterRewind() {
        var camera = new Camera(SonicConfigurationService.createStandalone());
        var scroll = new SwScrlScz();
        scroll.init();
        camera.setX((short) 0x117F);
        camera.setY((short) 0x04FF);
        advance(scroll, camera, 0x1180, 0x04FF);
        var beforeTurn = camera.capture();
        var beforeTurnScroll = scroll.captureRewindState();
        advance(scroll, camera, 0x117F, 0x0500);
        advance(scroll, camera, 0x1180, 0x0500);

        camera.restore(beforeTurn);
        scroll.restoreRewindState(beforeTurnScroll);
        assertEquals(0x117F, camera.getXCopy());
        assertEquals(0x04FF, camera.getYCopy());
        advance(scroll, camera, 0x117F, 0x0500);
        advance(scroll, camera, 0x1180, 0x0500);

        camera.setX((short) 0x13FF);
        advance(scroll, camera, 0x1400, 0x0500);
        advance(scroll, camera, 0x1400, 0x0500);
    }

    private static void advance(SwScrlScz scroll, Camera camera, int expectedX, int expectedY) {
        int beforeX = camera.getX();
        int beforeY = camera.getY();
        assertTrue(scroll.advanceCameraForFrame(camera, 0));
        assertEquals(expectedX, camera.getX());
        assertEquals(expectedY, camera.getY());
        assertEquals(beforeX, camera.getXCopy());
        assertEquals(beforeY, camera.getYCopy());
    }
}

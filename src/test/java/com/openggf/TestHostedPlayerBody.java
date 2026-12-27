package com.openggf;

import com.openggf.game.CharacterPresentation;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.game.sonic1.objects.Sonic1SignpostObjectInstance;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PaletteFadePresentation;
import com.openggf.graphics.PaletteUploadPresentation;
import com.openggf.graphics.RgbaImage;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.mods.run.GhostPose;
import com.openggf.mods.run.PlayerPose;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunSpec;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.render.HostedSignpost;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Layer, lifetime and snapshot semantics through the actual hosted level drawer. */
class TestHostedPlayerBody extends BossRushSceneFixture {
    private RunHandle handle;
    private int loads;

    private void start(String code, int zone) throws Exception {
        start(code, zone, true, GameplayRunPolicy.isolatedAct().withFastRestarts());
    }

    private void start(String code, int zone, boolean graphics, GameplayRunPolicy policy) throws Exception {
        boot(graphics, List.of(code));
        launch(new ModScene() {
            @Override public void enter(SceneContext ctx) {
                var spec = new RunSpec(code, zone, 0, "sonic", policy);
                handle = ctx.gameplay().launchBehind(spec, new RunHost() {
                    @Override public void onLevelReady(RunLevelStart start) { loads++; }
                });
            }
            @Override public void draw(SceneContext ctx, SceneCanvas canvas) { }
            @Override public void update(SceneContext ctx) { }
        }, () -> loads == 1);
        waitForLevel();
    }

    @Test @RequiresRom(SonicGame.SONIC_1)
    void rewindableActsCanObserveMotionButKeepTheNativeBody() throws Exception {
        start("s1", 0, false, GameplayRunPolicy.stock());
        assertNotNull(handle.playerMotion());
        assertThrows(IllegalStateException.class, () -> handle.setPlayerSprite(magentaSprite(8, 8)));
        assertThrows(IllegalStateException.class, () -> handle.setSignpostFace(whiteBoard()));
        handle.setPlayerSprite(null);
        handle.setSignpostFace(null);
        assertTrue(handle.isActive());
    }

    private static CharacterPresentation.SignFrame whiteBoard() {
        byte[] pixels = new byte[48 * 32];
        Arrays.fill(pixels, (byte) 6);
        return new CharacterPresentation.SignFrame(new CharacterPresentation.Image(48, 32, pixels), null);
    }

    @Test @RequiresRom(SonicGame.SONIC_1)
    void hostedSignReplacesOnlyTheWinnersBoard() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(WIDTH, HEIGHT,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            try {
                start("s1", 0);
                // Keep the real sign's camera lock at this viewport and let it run its own spin.
                var camera = GameServices.camera();
                camera.setMaxX(camera.getX());
                int x = player().getCentreX(), y = camera.getY() + 88;
                var sign = new Sonic1SignpostObjectInstance(
                        new ObjectSpawn(x, y, Sonic1ObjectIds.SIGNPOST, 0, 0, false, y));
                GameServices.level().getObjectManager().addDynamicObject(sign);
                tick();
                var eggman = drawGameplay();
                handle.setSignpostFace(whiteBoard());
                assertArrayEquals(eggman.pixels(), drawGameplay().pixels(), "leave Eggman's face alone");
                for (int i = 0; i < 130; i++) tick();
                handle.setPlayerSprite(null);
                var custom = drawGameplay();
                handle.setSignpostFace(null);
                var stock = drawGameplay();
                var view = handle.viewport();
                int changed = 0;
                for (int row = 0; row < HEIGHT; row++) {
                    for (int col = 0; col < WIDTH; col++) {
                        if (custom.argb(col, row) == stock.argb(col, row)) continue;
                        int dx = col + view.left() - x, dy = row + view.top() - y;
                        assertTrue(dx >= -24 && dx < 24 && dy >= -16 && dy < 16,
                                "the pole and surrounding scene stay native");
                        changed++;
                    }
                }
                assertTrue(changed > 1000, "a full board of character-palette white must replace Sonic");
            } finally {
                close();
                GraphicsManager.getInstance().cleanup();
            }
        }
    }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void doomsdayPublishesWholePosesWhileTheNextOneReusesTheirTiles() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(WIDTH, HEIGHT,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            try {
                start("s3k", 12);
                advanceUntil(() -> handle.playerMotion().powered() && player().getRenderCentreX()
                        - handle.viewport().left() >= 120, 180, "Sonic enters flight");
                assertTrue(handle.playerMotion().objectDriven());
                // One full tile versus two thin ones. A strip drawn with the next pose's
                // bank has either 16 or 80 lit pixels. Neither is an intact picture.
                var square = magentaSprite(8, 8);
                var bar = magentaSprite(16, 2);
                handle.setPlayerSprite(square);
                advanceUntil(() -> magenta(drawGameplay()) == 64, 20, "first pose published");
                boolean sawBar = false;
                for (int i = 0; i < 8; i++) {
                    handle.setPlayerSprite((i & 1) == 0 ? bar : square);
                    tick();
                    int count = magenta(drawGameplay());
                    assertTrue(count == 32 || count == 64, "mixed poses lit " + count + " pixels");
                    sawBar |= count == 32;
                }
                assertTrue(sawBar, "the next pose must reach the screen");
            } finally {
                close();
                GraphicsManager.getInstance().cleanup();
            }
        }
    }

    private static SceneSprite magentaSprite(int width, int height) {
        int[] pixels = new int[width * height];
        Arrays.fill(pixels, 0xffff00ff);
        return new SceneSprite(new SceneImage(width, height, pixels), width / 2, height / 2);
    }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void iceCapCarriesTheBodyThroughTheSnowboardAndBackToThePlayer() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(WIDTH, HEIGHT,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            try {
                start("s3k", 5);
                advanceUntil(() -> player().isHidden() && player().isObjectMappingFrameControl(),
                        360, "snowboard owns Sonic's picture");
                var sprite = magentaSprite(24, 24);
                handle.setPlayerSprite(sprite);
                // The board passes behind trees. Check for visible rider pixels during the
                // descent without assuming any one update clears the foreground.
                advanceUntil(() -> magenta(drawGameplay()) > 100, 40, "hosted body on the board");
                assertTrue(player().isHidden());
                handle.setPlayerSprite(null);
                tick();
                assertTrue(player().isHidden());
                assertEquals(0, magenta(drawGameplay()), "release restores the stock snowboard");
                handle.setPlayerSprite(sprite);
                advanceUntil(() -> !player().isHidden(), 1400, "the snowboard crashes");
                assertFalse(player().isObjectMappingFrameControl());
                advanceUntil(() -> magenta(drawGameplay()) > 100, 40, "hosted body after dismount");
            } finally {
                close();
                GraphicsManager.getInstance().cleanup();
            }
        }
    }

    @Test @RequiresRom(SonicGame.SONIC_1)
    void privateBodyTracksMotionAndKeepsTheGreenHillLoopInFront() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(WIDTH, HEIGHT,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            try {
                start("s1", 0);
                var motion = handle.playerMotion();
                assertEquals(player().getAngle() & 255, motion.angle());
                assertEquals(player().getYRadius(), motion.yRadius());
                assertFalse(motion.airborne());

                int[] pixels = new int[41 * 35];
                Arrays.fill(pixels, 0xffff00ff);
                var image = SceneImage.streaming(41, 35);
                image.update(pixels);
                var sprite = new SceneSprite(image, 20, 17);
                var stock = drawGameplay();
                handle.setPlayerSprite(sprite);
                Arrays.fill(pixels, 0xff00ffff);
                image.update(pixels);
                var first = drawGameplay();
                assertEquals(41 * 35, magenta(first), "non-tile edges and the submitted snapshot");
                assertEquals(motion, handle.playerMotion());
                var view = handle.viewport();
                int left = player().getCentreX() - view.left() - 20;
                int top = player().getCentreY() - view.top() - 17;
                assertEquals(0xffff00ff, first.argb(left, top));
                assertEquals(0xffff00ff, first.argb(left + 40, top + 34));
                assertPrivatePaletteFades(left, top);

                assertThrows(IllegalArgumentException.class,
                        () -> handle.setPlayerSprite(new SceneSprite(image, image.width(), 0)));
                assertThrows(IllegalArgumentException.class,
                        () -> handle.setPlayerSprite(SceneSprite.of(SceneImage.streaming(97, 1))));
                assertThrows(IllegalArgumentException.class,
                        () -> handle.setPlayerSprite(SceneSprite.of(new SceneImage(1, 1, new int[]{0x800000ff}))));
                int[] tooMany = new int[16];
                Arrays.setAll(tooMany, i -> 0xff000000 | i);
                assertThrows(IllegalArgumentException.class,
                        () -> handle.setPlayerSprite(SceneSprite.of(new SceneImage(16, 1, tooMany))));
                assertArrayEquals(first.pixels(), drawGameplay().pixels(), "invalid submissions leave the last frame intact");
                handle.setPlayerSprite(sprite);
                assertEquals(0, magenta(drawGameplay()), "a new submission replaces the resident patterns");
                handle.setPlayerSprite(null);
                assertArrayEquals(stock.pixels(), drawGameplay().pixels(), "explicit release restores the native body");

                Arrays.fill(pixels, 0xffff00ff);
                image.update(pixels);
                handle.setPlayerSprite(sprite);
                var camera = GameServices.camera();
                camera.setX((short) 5520);
                camera.setY((short) 550);
                // The foreground scroll is latched separately from the live camera.
                GameServices.level().recomputeParallaxOnlyForCurrentFrame();
                camera.captureRenderCopy();
                NativePositionOps.writeYPosResetSubpixel(player(), 680);
                int visible = 0, covered = 0;
                for (int x : List.of(5580, 5680, 5740, 5800)) {
                    NativePositionOps.writeXPosResetSubpixel(player(), x);
                    player().setHighPriority(false);
                    int behind = magenta(drawGameplay());
                    player().setHighPriority(true);
                    int front = magenta(drawGameplay());
                    visible += behind;
                    covered += front - behind;
                }
                assertTrue(visible > 100, "the picture must still be drawn");
                assertTrue(covered > 100, "the foreground must occlude the low-priority body");
                var owner = player().getSpriteRenderer();
                handle.setSignpostFace(whiteBoard());
                handle.retry();
                advanceUntil(() -> loads == 2, 180, "reload");
                waitForLevel();
                assertEquals(0, magenta(drawGameplay()), "a retry must shed the picture");
                assertNull(HostedSignpost.faceOf(owner), "release the previous renderer on retry");
                var next = player().getSpriteRenderer();
                assertNull(HostedSignpost.faceOf(next));
                var face = whiteBoard();
                handle.setSignpostFace(face);
                handle.setPlayerSprite(magentaSprite(8, 8));
                handle.leave();
                advanceUntil(() -> !handle.isActive(), 100, "retire handle");
                assertThrows(IllegalStateException.class, handle::playerMotion);
                assertThrows(IllegalStateException.class, () -> handle.setPlayerSprite(sprite));
                assertThrows(IllegalStateException.class, () -> handle.setSignpostFace(whiteBoard()));
                // The old handle is powerless. Only its last pictures survive the return fade.
                assertSame(face, HostedSignpost.faceOf(next));
                assertEquals(64, magenta(drawGameplay()));
                advanceUntil(() -> loop.getCurrentGameMode() == GameMode.MOD_SCENE, 64, "fade to scene");
                assertNull(HostedSignpost.faceOf(next), "release the renderer at black");
            } finally {
                close();
                GraphicsManager.getInstance().cleanup();
            }
        }
    }

    /** A one-pixel badge whose source changes as soon as the run ends. */
    private final class BadgeScene implements ModScene, RunHost {
        final SceneImage badge = SceneImage.streaming(1, 1);
        int draws, focusLosses, textPolls;
        boolean typing;

        @Override public void enter(SceneContext ctx) {
            badge.update(new int[] {0xffff00ff});
            var spec = new RunSpec("s1", 0, 0, "sonic", GameplayRunPolicy.isolatedAct());
            handle = ctx.gameplay().launchBehind(spec, this);
        }
        @Override public void onLevelReady(RunLevelStart start) { loads++; }
        @Override public void onRunEnded(RunEndReason reason) { badge.update(new int[] {0xff00ff00}); }
        @Override public List<GhostPose> ghosts() {
            var pose = new PlayerPose(player().getCentreX() + 64, player().getCentreY(), 1, false, false, 2, false);
            return List.of(new GhostPose("previous", "sonic", pose, "LAST", 1f));
        }
        @Override public boolean capturesTextInput() { textPolls++; return typing; }
        @Override public void focusLost(SceneContext ctx) { focusLosses++; }
        @Override public void update(SceneContext ctx) { }
        @Override public void draw(SceneContext ctx, SceneCanvas canvas) {
            draws++;
            canvas.draw(badge, 5, 5);
        }
    }

    private BadgeScene startBadgeScene() throws Exception {
        boot(true, List.of("s1"));
        var scene = new BadgeScene();
        launch(scene, () -> loads == 1);
        waitForLevel();
        handle.setSignpostFace(whiteBoard());
        return scene;
    }

    @Test @RequiresRom(SonicGame.SONIC_1)
    void returnFadeUsesDisplayedPixelsOnlyUntilCancelled() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(WIDTH, HEIGHT,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            try {
                var scene = startBadgeScene();
                handle.setPlayerSprite(magentaSprite(8, 8));
                var owner = player().getSpriteRenderer();
                var live = drawGameplay();
                assertEquals(64, magenta(live));
                loop.renderHostedRunOverlay();
                live.setArgb(5, 5, 0xffff00ff);
                assertFalse(Arrays.equals(live.pixels(), captureViewport().pixels()), "ghost name visible beside badge");
                int draws = scene.draws;
                scene.typing = true;
                assertTrue(loop.modSceneHost.prepareTextInput(input));
                int polls = scene.textPolls;

                loop.endHostedRun(RunEndReason.ACT_COMPLETED);
                assertFalse(handle.isActive());
                assertEquals(0xff00ff00, scene.badge.pixel(0, 0));
                var level = drawGameplay();
                assertEquals(64, magenta(level));
                loop.renderHostedRunOverlay();
                level.setArgb(5, 5, 0xffff00ff);
                assertArrayEquals(level.pixels(), captureViewport().pixels(), "replay only the original badge");
                assertEquals(draws, scene.draws, "no more calls to draw after retirement");

                loop.pause();
                loop.modSceneHost.windowFocusChanged(false);
                assertAll(
                        () -> assertFalse(loop.modSceneHost.prepareTextInput(input)),
                        () -> assertEquals(polls, scene.textPolls),
                        () -> assertEquals(0, scene.focusLosses));
                loop.resolveFadeManager().cancel();
                assertNull(HostedSignpost.faceOf(owner), "cancel retires art without another game tick");
                assertEquals(0, magenta(drawGameplay()));
                loop.renderHostedRunOverlay();
                assertEquals(0, magenta(captureViewport()));
                assertFalse(loop.modSceneHost.isOpen(), "a cancelled return cannot strand the launcher");
                assertFalse(loop.modSceneHost.isSuspended());
            } finally {
                close();
                GraphicsManager.getInstance().cleanup();
            }
        }
    }

    @ParameterizedTest @ValueSource(booleans = {false, true}) @RequiresRom(SonicGame.SONIC_1)
    void tallyNeverResubmitsACoveredOrExplicitlyAbandonedFrame(boolean covered) throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(WIDTH, HEIGHT,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            try {
                startBadgeScene();
                var owner = player().getSpriteRenderer();
                handle.setLevelCovered(covered);
                drawGameplay();
                loop.renderHostedRunOverlay();
                assertEquals(1, magenta(captureViewport()));

                handle.setLevelCovered(false);
                if (!covered) handle.leave();
                var reason = loop.hostedRuns.resolveActCompletion();
                assertEquals(RunEndReason.ACT_COMPLETED, reason);
                loop.endHostedRun(reason);
                var level = drawGameplay();
                loop.renderHostedRunOverlay();
                assertArrayEquals(level.pixels(), captureViewport().pixels(), "the previous menu must not come back");
                assertNotNull(HostedSignpost.faceOf(owner));
                loop.resolveFadeManager().startFadeToWhite(() -> { });
                assertNull(HostedSignpost.faceOf(owner), "a different pending fade cannot own the sign");
                assertFalse(loop.modSceneHost.isOpen(), "the replacement has no use for the launcher");
            } finally {
                close();
                GraphicsManager.getInstance().cleanup();
            }
        }
    }

    private void assertPrivatePaletteFades(int x, int y) {
        var graphics = GameServices.graphics();
        try {
            graphics.setPaletteFadePresentation(PaletteFadePresentation.Mode.FROM_BLACK, 0,
                    PaletteFadePresentation.LINES_1_TO_3);
            PaletteUploadPresentation.publishAndLatch(graphics);
            assertEquals(0xffff00ff, drawGameplay().argb(x, y), "the masked opening leaves the driver visible");
            for (var mode : PaletteFadePresentation.Mode.values()) {
                if (mode == PaletteFadePresentation.Mode.NONE) continue;
                for (int step : new int[] {0, 5, 11, PaletteFadePresentation.COLOR_STEPS}) {
                    graphics.setPaletteFadePresentation(mode, step, PaletteFadePresentation.ALL_LINES);
                    PaletteUploadPresentation.publishAndLatch(graphics);
                    int expected = PaletteFadePresentation.fadeRgb(255, 0, 255, mode, step);
                    assertEquals(0xff000000 | expected, drawGameplay().argb(x, y), mode + " at " + step);
                }
            }
        } finally {
            graphics.clearPaletteFadePresentation();
            PaletteUploadPresentation.release(graphics);
        }
    }

    private void waitForLevel() throws Exception {
        advanceUntil(() -> loop.getCurrentGameMode() == GameMode.LEVEL, 300, "title card");
        // Let the native palette fade up before comparing the body against the terrain.
        for (int i = 0; i < 40; i++) tick();
    }

    private static int magenta(RgbaImage frame) {
        int count = 0;
        for (int c : frame.pixels()) if (c == 0xffff00ff) count++;
        return count;
    }
}

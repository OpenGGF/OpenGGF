package com.openggf;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.ShieldType;
import com.openggf.graphics.RgbaImage;
import com.openggf.level.RunwayBackgroundProbe;
import com.openggf.game.sonic3k.objects.Fbz2SubbossInstance;
import com.openggf.game.sonic3k.objects.FbzMinibossInstance;
import com.openggf.game.sonic3k.objects.FlyingBatteryTestContacts;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.LevelFrameRuntimeAccess;
import com.openggf.level.LevelManager;
import com.openggf.level.PreparedLevelWorkerTestSync;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.TouchResponseAttackable;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.boss.InstagibBossTarget;
import com.openggf.mods.run.RunEndReason;
import com.openggf.tests.TestSessionOutputPaths;
import com.openggf.tools.PresentationOffscreenTestContext;
import openggf.bossrush.BossRushTestDriver;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static com.openggf.sprites.playable.AbstractPlayableSprite.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** The host must cross each real arena edge and publish the next one with a single launch. */
class TestBossRushIsland extends BossRushSceneFixture {
    private Path output;
    private String segment;
    private boolean captured;
    private int expectedLoads = 1;
    private boolean retry;

    @ParameterizedTest
    @ValueSource(strings = {"sonic", "tails", "knuckles"})
    void uninterrupted(String character) throws Exception {
        exercise(character, BossRushTestDriver.island(character), false);
    }

    @ParameterizedTest
    @CsvSource({"sonic,AIZ1+AIZ2", "knuckles,AIZ1K+AIZ2K", "tails,CNZ2+ICZ1",
            "sonic,LBZ1+LBZ2+BEAM", "knuckles,LBZ1K+LBZ2K+BIGARM", "sonic,FBZ1+FBZ2+HANG+AIZ1"})
    void retryWithRestStopShield(String character, String ids) throws Exception {
        exercise(character, BossRushTestDriver.cartridges(character, ids.split("[+]")), true);
    }

    private void exercise(String character, BossRushTestDriver run, boolean retry) throws Exception {
        this.retry = retry;
        screenWidth = Integer.getInteger("openggf.test.trackWidth", WIDTH);
        boolean render = PresentationOffscreenTestContext.requested();
        try (var context = render ? PresentationOffscreenTestContext.openConfigured(screenWidth, HEIGHT,
                PresentationOffscreenTestContext.LegacyProfile.CORE_41) : null) {
            try {
                boot(render, List.of("s3k"));
                if (render) {
                    output = TestSessionOutputPaths.diagnostics(Path.of("target"), "boss-rush-island-" + screenWidth);
                    Files.createDirectories(output);
                }
                var route = run.encounterIds();
                open(run);
                for (int index = 0; index < route.size(); index++) {
                    String id = route.get(index);
                    segment = (retry ? "retry-" : "") + character + "-" + id;
                    approach(id);
                    save("entered");
                    if (retry && expectedLoads == 1 && (run.linkedEncounter(index) || route.size() == 2 && index == 1)) {
                        assertEquals(ShieldType.BUBBLE, driver.handle.playerShield(), "the supplied shield arrived");
                        buttons(0);
                        killPlayer();
                        int failed = loop.hostedRuns.hudTimeFrames();
                        advanceUntil(() -> driver.loads == 2, 750, id + " retry");
                        expectedLoads++;
                        assertEquals(ShieldType.BUBBLE, driver.handle.playerShield(), "reload the arrival loadout");
                        assertEquals(failed, loop.hostedRuns.hudTimeFrames());
                        assertEquals(1, driver.splitFrames().size(), "linked retries restart the pair");
                        index = 0;
                        continue;
                    }
                    resolve(id, index + 1);
                    if (index + 1 < route.size()) leave(run.linkedEncounter(index + 1));
                }
                advanceUntil(() -> driver.ended == RunEndReason.LEFT, 160, "return to results");
                assertTrue(driver.result().cleared());
                assertEquals(retry ? 2 : 1, driver.loads);
                assertEquals(retry ? 1 : 0, driver.result().retries());
                assertEquals(route.size(), driver.splitFrames().size());
                assertTrue(driver.splitFrames().stream().allMatch(t -> t > 0));
                int splits = driver.splitFrames().stream().mapToInt(Integer::intValue).sum();
                if (retry) assertTrue(splits < driver.result().totalFrames(), "keep failed attempt time");
                else assertEquals(splits, driver.result().totalFrames());
            } finally {
                if (render) {
                    close();
                    GraphicsManager.getInstance().cleanup();
                }
            }
        }
    }

    private void approach(String id) throws Exception {
        input.handleKeyEvent(right, GLFW_PRESS);
        int start = loop.hostedRuns.hudTimeFrames();
        FlyingBatteryApproach flight = id.equals("HANG") ? new FlyingBatteryApproach() : null;
        for (int i = 0; i < 4500; i++) {
            if (driver.step != null && driver.step.bossArenaActive() && !driver.step.bossDefeated()) {
                buttons(INPUT_RIGHT);
                trace(id + " entrance " + i);
                assertEquals(start, loop.hostedRuns.hudTimeFrames(), "entrance is off the clock");
                save(id + "-trigger");
                return;
            }
            if (id.equals("BEAM") || id.equals("HANG")) {
                if (i % 120 == 119) {
                    trace(id + " corridor " + i);
                    if (i == 119 || i == 479 || i == 1199) save(id + "-corridor-" + i);
                }
                if (flight != null) buttons(flight.next(player()));
                else input.handleKeyEvent(jump, i % 83 >= 20 && i % 83 < 64 ? GLFW_PRESS : GLFW_RELEASE);
            }
            assertEquals(start, loop.hostedRuns.hudTimeFrames(), "approach is off the clock");
            stepProtected();
        }
        fail(status(id + " never triggered"));
    }

    private void buttons(int mask) {
        var config = GameServices.configuration();
        input.handleKeyEvent(right, (mask & INPUT_RIGHT) != 0 ? GLFW_PRESS : GLFW_RELEASE);
        input.handleKeyEvent(jump, (mask & INPUT_JUMP) != 0 ? GLFW_PRESS : GLFW_RELEASE);
        input.handleKeyEvent(config.getInt(SonicConfiguration.LEFT), (mask & INPUT_LEFT) != 0 ? GLFW_PRESS : GLFW_RELEASE);
        input.handleKeyEvent(config.getInt(SonicConfiguration.UP), (mask & INPUT_UP) != 0 ? GLFW_PRESS : GLFW_RELEASE);
        input.handleKeyEvent(config.getInt(SonicConfiguration.DOWN), (mask & INPUT_DOWN) != 0 ? GLFW_PRESS : GLFW_RELEASE);
    }

    private void resolve(String id, int expected) throws Exception {
        captured = false;
        boolean braking = id.equals("CNZ1") || id.equals("CNZ2") || id.startsWith("LBZ1");
        for (int i = 0; i < 4000; i++) {
            if (driver.step.bossDefeated()) {
                if (id.equals(System.getProperty("openggf.probe.exit"))) {
                    var level = GameServices.level().getCurrentLevel();
                    int x = player().getCentreX(), y = player().getCentreY();
                    com.openggf.tools.BossRushTerrainProbe.inspectCurrent(Math.max(0, x - 1024), Math.max(0, y - 128),
                            Math.min(level.getLayerWidthBlocks(0) * level.getBlockPixelSize(), x + 1024),
                            Math.min(level.getLayerHeightBlocks(0) * level.getBlockPixelSize(), y + 128));
                }
                trace(id + " resolved " + i);
                if (id.equals("CNZ1") || id.startsWith("HCZ2") || id.equals("HANG") || id.equals("BIGARM")) {
                    assertFalse(driver.step.bossArenaActive(), id + " releases its hosted arena on defeat");
                }
                assertEquals(expected, driver.splitFrames().size());
                return;
            }
            if (braking && !player().getAir()) {
                // Stay in the room. The machines can follow the player all
                // the way to the wall and hide the body outside the mask.
                braking = player().getGSpeed() > 0 || player().getCentreX() - GameServices.camera().getX() > 225;
                buttons(braking ? INPUT_LEFT : 0);
            }
            if (id.equals("MGZ2") && output != null) {
                renderGameplay(LevelManager.LevelRenderOptions.gameplay());
                if (i % 120 == 119) trace(id + " drill " + i);
            }
            for (var object : GameServices.level().getObjectManager().getActiveObjects()) {
                if (object instanceof FbzMinibossInstance cage) {
                    boolean climbing = cage.phaseName().equals("CAMERA_APPROACH") && player().getCentreX() >= 0x2E90;
                    input.handleKeyEvent(jump, climbing ? GLFW_PRESS : GLFW_RELEASE);
                    if (!cage.isDefeated()) duringObjectPass(() -> FlyingBatteryTestContacts.driveCage(cage));
                } else if (object instanceof InstagibBossTarget target && object instanceof TouchResponseProvider touch
                        && object instanceof TouchResponseAttackable hit && touch.getCollisionFlags() != 0
                        && (touch.getCollisionFlags() & 0xC0) != 0x80 && touch.getCollisionProperty() > 0
                        // Give the sprite list time to publish the vulnerable
                        // machine, with its body inside the native arena.
                        && i >= 3 && object.getX() >= GameServices.camera().getX() + 24
                        && object.getX() < GameServices.camera().getX() + WIDTH - 40
                        && object.getY() >= GameServices.camera().getY() + (id.equals("CNZ1") ? 12 : 32)
                        && object.getY() < GameServices.camera().getY() + HEIGHT - 48
                        && player().getCentreY() < GameServices.camera().getY() + HEIGHT) {
                    if (!captured) {
                        save(id + "-contact");
                        var join = driver.handle.runwayJoin();
                        assertTrue(join == null || join.x() < -20,
                                () -> status("outgoing scene still in arena " + join));
                        trace(id + " contact " + i);
                        captured = true;
                    }
                    duringObjectPass(() -> {
                        target.collapseToFinalHit();
                        hit.onPlayerAttack(player(), null);
                    });
                    break;
                }
            }
            if (i % 500 == 499) trace(id + " fight " + i);
            stepProtected();
        }
        fail(status(id + " no resolution"));
    }

    private void leave(boolean linked) throws Exception {
        buttons(INPUT_RIGHT);
        int stopped = loop.hostedRuns.hudTimeFrames();
        var source = GameServices.level();
        for (int t = 0; t <= 20 && !driver.restStopVisible(); t++) stepProtected();
        assertTrue(driver.restStopVisible(), () -> status("no rest"));
        if (!linked) assertFalse(player().isOnObject(), () -> status("retired mount"));
        trace("rest");
        int frame = source.getFrameCounter();
        int centre = player().getCentreX();
        for (int i = 0; i < (linked ? 360 : 30); i++) {
            if (!linked && i == 4) PreparedLevelWorkerTestSync.awaitSubmittedWork();
            if (i == 25) {
                trace("card");
                save(linked ? "linked" : "runway");
            }
            stepProtected();
            assertEquals(stopped, loop.hostedRuns.hudTimeFrames());
            assertSame(source, GameServices.level());
        }
        if (linked) {
            assertEquals(frame, source.getFrameCounter(), "the unskippable sequence waits for Continue");
            assertEquals(centre, player().getCentreX());
        } else if (retry && driver.splitFrames().size() == 1) {
            buttons(0);
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
            assertEquals("SHIELD", driver.restStopFocus());
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_LEFT);
            save("bubble");
            pressPad(GLFW_GAMEPAD_BUTTON_X);
            assertEquals(ShieldType.BUBBLE, driver.handle.playerShield());
            pressPad(GLFW_GAMEPAD_BUTTON_DPAD_UP);
            assertEquals("CONTINUE", driver.restStopFocus());
            buttons(INPUT_RIGHT);
        }
        pressPad(GLFW_GAMEPAD_BUTTON_X);
        assertFalse(driver.restStopVisible());
        if (linked) {
            assertSame(source, GameServices.level());
            return;
        }
        RgbaImage previous = null;
        for (int i = 0; i < 1400; i++) {
            stepProtected();
            if (output != null && GameServices.level() == source) {
                renderGameplay(LevelManager.LevelRenderOptions.gameplay());
                assertFalse(loop.resolveFadeManager().isActive());
                if (i == 35) RunwayBackgroundProbe.verifyRunwayFloor(
                        ScreenshotCapture.captureFramebuffer(screenWidth, HEIGHT), segment);
                loop.renderHostedRunOverlay();
                previous = ScreenshotCapture.captureFramebuffer(screenWidth, HEIGHT);
            }
            if (i % 300 == 299) trace("leaving " + i);
            assertEquals(stopped, loop.hostedRuns.hudTimeFrames());
            if (source != GameServices.level()) {
                assertFalse(LevelFrameRuntimeAccess.onRunwayStrip(GameServices.level()));
                trace("publish " + i);
                assertFalse(driver.step.bossArenaActive());
                assertTrue(LevelFrameRuntimeAccess.runwayHoldsClock(GameServices.level()));
                if (output != null) {
                    assertFalse(loop.resolveFadeManager().isActive());
                    assertNotNull(previous);
                    ScreenshotCapture.savePNG(previous, output.resolve(segment + "-before.png"));
                    save("publish");
                    var first = ScreenshotCapture.captureFramebuffer(screenWidth, HEIGHT);
                    assertFalse(java.util.Arrays.equals(previous.pixels(), first.pixels()), segment + " repeated a frame");
                    assertTrue(driver.handle.runwayJoin().x() >= GameServices.camera().getWidth());
                }
                for (int f = 1; f <= 23 && !driver.step.bossArenaActive(); f++) stepProtected();
                save("join");
                return;
            }
        }
        fail(status("no transfer"));
    }

    private void stepProtected() throws Exception {
        player().setInvulnerableFrames(180);
        tick();
        assertNull(driver.ended, () -> status("unexpected exit " + driver.ended));
        assertEquals(expectedLoads, driver.loads, () -> status("unexpected restart"));
        assertFalse(player().getDead(), () -> status("death"));
    }

    private void save(String suffix) throws Exception {
        if (output == null) return;
        renderGameplay(LevelManager.LevelRenderOptions.gameplay());
        if (suffix.equals("runway")) {
            RunwayBackgroundProbe.verifyRunwayFloor(
                    ScreenshotCapture.captureFramebuffer(screenWidth, HEIGHT), segment);
        }
        loop.renderHostedRunOverlay();
        ScreenshotCapture.savePNG(ScreenshotCapture.captureFramebuffer(screenWidth, HEIGHT),
                output.resolve(segment + "-" + suffix + ".png"));
    }

    private void trace(String phase) {
        if (Boolean.getBoolean("openggf.test.trackFrames")) System.out.println(status(phase));
    }

    private String status(String phase) {
        if (GameServices.cameraOrNull() == null || GameServices.camera().getFocusedSprite() == null) return segment + " " + phase;
        var camera = GameServices.camera();
        return "Island %s %s p=%04X/%03X cam=%04X/%03X bounds=%04X-%04X/%03X-%03X %s".formatted(
                segment, phase, player().getCentreX(), player().getCentreY(), camera.getX(), camera.getY(), camera.getMinX(),
                camera.getMaxX(), camera.getMinY(), camera.getMaxY(), GameServices.level().getObjectManager().getActiveObjects()
                        .stream().filter(o -> o instanceof InstagibBossTarget || o instanceof Fbz2SubbossInstance
                                || o instanceof FbzMinibossInstance).map(TestBossRushIsland::describe).limit(2).toList())
                + " v=%d/%d/%d air=%s ctrl=%s/%s cpu=%s".formatted(player().getGSpeed(), player().getXSpeed(),
                        player().getYSpeed(), player().getAir(), player().isControlLocked(), player().isObjectControlled(),
                        GameServices.sprites().getSidekicks().stream().map(s -> "%04x/%03x".formatted(s.getCentreX(),s.getCentreY())).toList());
    }

    private static String describe(ObjectInstance obj) {
        var s = obj.getClass().getSimpleName() + "@%04X/%03X".formatted(obj.getX(), obj.getY());
        if (obj instanceof Fbz2SubbossInstance laser) s += "-" + laser.phaseName();
        if (obj instanceof FbzMinibossInstance cage) s += "-" + cage.phaseName();
        if (obj instanceof TouchResponseProvider body) s += " #%02X/%d".formatted(body.getCollisionFlags(), body.getCollisionProperty());
        return s;
    }
}
